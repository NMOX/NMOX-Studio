package org.nmox.studio.dbstudio.engine;

import org.nmox.studio.core.http.CleartextHttp;
import org.nmox.studio.core.http.LoopbackUrls;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.json.JSONArray;
import org.json.JSONObject;
import org.nmox.studio.core.http.HttpClientFactory;
import org.nmox.studio.core.util.JsonUtil;
import org.nmox.studio.dbstudio.model.ColumnInfo;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.nmox.studio.dbstudio.model.DbEngine;
import org.openide.util.NbBundle.Messages;
import org.nmox.studio.dbstudio.model.TableInfo;

/**
 * The CouchDB {@link DbBackend} — no driver at all, just CouchDB's
 * plain HTTP API over the IDE's shared {@link HttpClientFactory}
 * client with {@value #TIMEOUT_SECONDS}s per-request timeouts and
 * Basic auth when the spec has a user. Same contract as
 * {@link DbClient}: synchronous, nothing thrown, failures as strings
 * or inside {@link QueryResult#error()}; thread-safe (the only state
 * is one volatile flag). Never call from the EDT.
 *
 * <p><b>Vocabulary mapping:</b> containers are the server's databases
 * ({@code GET /_all_dbs}), reported as {@code TableInfo("", "", db,
 * "DATABASE")}; system databases (leading {@code _}) are skipped
 * unless {@link ConnectionSpec#database()} names one. Console input is
 * a Mango query — either a full {@code {"selector": ...}} body or a
 * bare selector, which gets wrapped — POSTed to
 * {@code /{database}/_find}. One convenience: the exact text
 * {@code _all_dbs} returns the database list as a one-column grid,
 * handy while the spec has no database chosen yet.
 *
 * <p>HTTP is stateless, so {@link #open()} means "the server answered
 * just now" and {@link #isOpen()} "the last open() succeeded and no
 * close() since" — there is no held connection to break.
 *
 * <p>All response parsing goes through package-private static
 * String-input seams ({@link #parseWelcome}, {@link #parseAllDbs},
 * {@link #parseFindDocs}, ...) so tests feed canned JSON without a
 * server — the {@code DigitalOceanClient} idiom.
 */
@Messages({
    // chrome (shift-2970): the reasons this backend speaks to the user.
    "CouchBackend_noDatabase=No database set \u2014 CouchDB queries need a database name in the connection settings (query \"_all_dbs\" to list what the server has).",
    "CouchBackend_notCouchDb=The server answered but does not look like CouchDB (no welcome document)",
    "CouchBackend_notMango=Not a Mango query (expected a JSON selector): {0}",
    "CouchBackend_cancelled=Cancelled \u2014 the request was stopped before it finished."
})
public final class CouchBackend implements DbBackend {

    private static final Logger LOG = Logger.getLogger(CouchBackend.class.getName());

    private static final int TIMEOUT_SECONDS = 5;

    /**
     * Response-body cap. {@code ofString()} buffered the whole body
     * unbounded; a {@code _find} against a huge collection (or a
     * hostile endpoint) could OOM the IDE. The grid's row cap bounds
     * document COUNT, not byte size, so the read itself must be
     * bounded — the apiclient v1.99.0 fix, here.
     */
    static final int MAX_RESPONSE_BYTES = 8 * 1024 * 1024;

    /** The whole-body deadline: the request timeout ends at the headers. */
    static final Duration BODY_DEADLINE = Duration.ofSeconds(30);

    /** The request in flight, for {@link #cancel()}; null between requests. */
    private volatile java.util.concurrent.Future<?> inFlightSend;
    /** The body being read, for {@link #cancel()}; closing it frees the read. */
    private volatile java.io.InputStream inFlightBody;
    private volatile boolean cancelRequested;
    private volatile boolean consoleRunning;

    private static final String NO_DATABASE = Bundle.CouchBackend_noDatabase();

    private final ConnectionSpec spec;
    private final char[] password;

    private volatile boolean open;

    /**
     * @param spec     the connection to speak to; must be a
     *                 {@link DbEngine#COUCHDB} spec
     * @param password the secret from {@link Passwords#read}, or null;
     *                 the array is copied, the caller may wipe its own
     */
    public CouchBackend(ConnectionSpec spec, char[] password) {
        this.spec = Objects.requireNonNull(spec, "spec");
        if (spec.engine() != DbEngine.COUCHDB) {
            throw new IllegalArgumentException("CouchBackend speaks CouchDB only, not "
                    + spec.engine().displayName());
        }
        this.password = password == null ? null : password.clone();
    }

    @Override
    public ConnectionSpec spec() {
        return spec;
    }

    /**
     * {@code GET /} and checks for CouchDB's welcome document. Null
     * when a CouchDB answered, else a human-readable reason (including
     * "answered, but isn't CouchDB").
     */
    @Override
    public String test() {
        if (DbClient.hostCarriesUrlSyntax(spec.host())) {
            return Bundle.DbClient_carriesOptions();
        }
        try {
            String body = get("/");
            if (parseWelcome(body) == null) {
                return Bundle.CouchBackend_notCouchDb();
            }
            return null;
        } catch (java.io.IOException e) {
            return MissingPassword.explain(spec, password, humanize(e));
        }
    }

    /**
     * Validates reachability with {@link #test()} and remembers the
     * verdict — stateless HTTP has nothing to actually hold open.
     */
    @Override
    public String open() {
        String error = test();
        if (error == null && !open) {
            session = SessionIds.next();
        }
        open = error == null;
        return error;
    }

    /** The last {@link #open()} that found the backend closed ({@link SessionIds}). */
    private volatile long session = SessionIds.NONE;

    /**
     * See {@link DbBackend#session()}. HTTP holds nothing open, so this
     * is the stretch between one {@link #open()} and the next
     * {@link #close()} (or an open that failed).
     */
    @Override
    public long session() {
        return open ? session : SessionIds.NONE;
    }

    /** True when the last {@link #open()} succeeded and {@link #close()} hasn't run since. */
    @Override
    public boolean isOpen() {
        return open;
    }

    /** Forgets the last successful {@link #open()}; nothing to release. */
    @Override
    public void close() {
        open = false;
    }

    /**
     * The server's databases ({@code GET /_all_dbs}), one
     * {@code TableInfo("", "", db, "DATABASE")} each. System databases
     * (leading {@code _}) are skipped unless the spec's database names
     * one. Failure contract as {@link DbClient#listTables()}: empty
     * list plus a log line; the reason is {@link #open()}'s return.
     */
    @Override
    public List<TableInfo> listContainers() {
        List<TableInfo> containers = new ArrayList<>();
        try {
            for (String db : parseAllDbs(get("/_all_dbs"))) {
                if (db.startsWith("_") && !db.equals(spec.database())) {
                    continue; // system database (_users, _replicator, ...)
                }
                containers.add(new TableInfo("", "", db, "DATABASE"));
            }
        } catch (java.io.IOException e) {
            LOG.log(Level.WARNING, "listContainers: cannot list databases of {0}: {1}",
                    new Object[]{spec.name(), humanize(e)});
        }
        return containers;
    }

    /**
     * An honest SHAPE SAMPLE, not a schema: CouchDB documents have
     * none, so this fetches ONE document
     * ({@code POST /{db}/_find {"selector":{},"limit":1}}) and reports
     * its top-level fields as pseudo-columns — name, JSON type name,
     * size 0, nullable true, {@code _id} flagged as the primary key. A
     * different document may have different fields; an empty database
     * reports no columns.
     */
    @Override
    public List<ColumnInfo> columns(TableInfo container) {
        if (container == null) {
            return new ArrayList<>();
        }
        try {
            String body = post("/" + encodePath(container.name()) + "/_find",
                    "{\"selector\":{},\"limit\":1}");
            return shapeSample(parseFindDocs(body));
        } catch (java.io.IOException e) {
            LOG.log(Level.WARNING, "columns failed for " + container.name(), e);
            return new ArrayList<>();
        }
    }

    /**
     * Runs the console text as a Mango query against
     * {@code /{database}/_find} — always exactly one
     * {@link QueryResult} (none for blank input). A body without
     * {@code "selector"} is treated as a bare selector and wrapped;
     * when the user set no {@code "limit"}, {@code rowLimit + 1} is
     * injected (one probe row past the cap keeps the truncated flag
     * honest). The exact text {@code _all_dbs} instead returns the
     * database list as a one-column grid. Parse errors, the
     * missing-database case, HTTP failures and CouchDB error replies
     * all land in {@link QueryResult#error()}.
     */
    @Override
    public List<QueryResult> runConsole(String text, int rowLimit) {
        return runConsole(text, rowLimit, () -> false);
    }

    /** See {@link DbBackend#runConsole(String, int, java.util.function.BooleanSupplier)}. */
    @Override
    public List<QueryResult> runConsole(String text, int rowLimit, java.util.function.BooleanSupplier cancelled) {
        cancelRequested = false; // a Cancel belongs to the run it was pressed during
        consoleRunning = true;
        if (cancelled.getAsBoolean()) {
            cancelRequested = true; // pressed for this run before cancel() could see it running
        }
        try {
            long readOn = session();
            return runConsoleNow(text, rowLimit).stream().map(r -> r.onSession(readOn)).toList();
        } finally {
            consoleRunning = false;
            cancelRequested = false;
        }
    }

    private List<QueryResult> runConsoleNow(String text, int rowLimit) {
        List<QueryResult> results = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return results;
        }
        long start = System.nanoTime();
        String trimmed = text.trim();
        if ("_all_dbs".equals(trimmed)) {
            try {
                results.add(allDbsResult(parseAllDbs(get("/_all_dbs")), elapsedMs(start), trimmed));
            } catch (java.io.IOException e) {
                results.add(errorResult(trimmed, elapsedMs(start), humanize(e)));
            }
            return results;
        }
        if (blank(spec.database())) {
            results.add(errorResult(trimmed, elapsedMs(start), NO_DATABASE));
            return results;
        }
        String mango;
        try {
            mango = mangoBody(trimmed, rowLimit);
        } catch (RuntimeException e) {
            results.add(errorResult(trimmed, elapsedMs(start),
                    Bundle.CouchBackend_notMango(humanize(e))));
            return results;
        }
        try {
            List<JSONObject> docs = parseFindDocs(
                    post("/" + encodePath(spec.database()) + "/_find", mango));
            DocumentGrid.Grid grid = DocumentGrid.fromJsonObjects(docs, rowLimit);
            results.add(new QueryResult(grid.columnNames(), grid.rows(), grid.rows().size(),
                    -1, grid.truncated(), elapsedMs(start), null, trimmed));
        } catch (java.io.IOException e) {
            results.add(errorResult(trimmed, elapsedMs(start), humanize(e)));
        }
        return results;
    }

    /**
     * Stops the request in flight. It used to be a no-op on the reasoning
     * that the {@value #TIMEOUT_SECONDS}s request timeout "is the
     * cancellation" — but that timeout ends when the HEADERS arrive, so a
     * server that stalled mid-body held the console forever and Cancel did
     * nothing (3.4, measured). Now it cancels a request still waiting for
     * its headers and CLOSES a body being read, which is the only thing that
     * frees a blocked read; the run answers "Cancelled".
     */
    @Override
    public void cancel() {
        if (!consoleRunning) {
            return; // Cancel stops a console run; nothing else listens for it
        }
        cancelRequested = true;
        java.util.concurrent.Future<?> sending = inFlightSend;
        if (sending != null) {
            sending.cancel(true);
        }
        java.io.InputStream reading = inFlightBody;
        if (reading != null) {
            try {
                reading.close();
            } catch (java.io.IOException | RuntimeException closeFailed) {
                LOG.log(Level.FINE, "closing a cancelled CouchDB body", closeFailed);
            }
        }
    }

    private static java.io.IOException cancelledIo() {
        return new java.io.IOException(Bundle.CouchBackend_cancelled());
    }

    // ---- parsing seams (static, String-in, no server needed) --------

    /**
     * CouchDB's root welcome, e.g.
     * {@code {"couchdb":"Welcome","version":"3.4.2",...}} — returns a
     * short "CouchDB 3.4.2" description, or null when the body isn't a
     * CouchDB welcome.
     */
    static String parseWelcome(String json) {
        if (!JsonUtil.looksJson(json)) {
            return null;
        }
        try {
            JSONObject root = new JSONObject(json);
            if (!root.has("couchdb")) {
                return null;
            }
            String version = root.optString("version", "");
            return version.isBlank() ? "CouchDB" : "CouchDB " + version;
        } catch (RuntimeException notJson) {
            return null;
        }
    }

    /** {@code GET /_all_dbs}' body — a JSON array of names — as a list. */
    static List<String> parseAllDbs(String json) {
        List<String> dbs = new ArrayList<>();
        JSONArray array = new JSONArray(json);
        for (int i = 0; i < array.length(); i++) {
            dbs.add(array.getString(i));
        }
        return dbs;
    }

    /**
     * The documents of a {@code _find} reply
     * ({@code {"docs":[...], ...}}). A CouchDB error body
     * ({@code {"error":..., "reason":...}}) throws with the server's
     * reason so callers surface it verbatim.
     *
     * <p>An {@link java.io.IOException} rather than a runtime one: the
     * callers report a caught exception as the connection's verdict, so the
     * checked type is what keeps a genuine bug — a NullPointerException under
     * this parser — from being shown to the user as the reason their database
     * is unreachable.
     */
    static List<JSONObject> parseFindDocs(String json) throws java.io.IOException {
        JSONObject root = new JSONObject(json);
        if (root.has("error")) {
            throw new java.io.IOException(errorSummary(root));
        }
        List<JSONObject> docs = new ArrayList<>();
        JSONArray array = root.optJSONArray("docs");
        if (array != null) {
            for (int i = 0; i < array.length(); i++) {
                docs.add(array.getJSONObject(i));
            }
        }
        return docs;
    }

    /**
     * Builds the {@code _find} body from console text: already a
     * {@code {"selector": ...}} body → used as-is; anything else is
     * treated as a bare selector and wrapped. When the text set no
     * {@code "limit"} and {@code rowLimit > 0}, injects
     * {@code rowLimit + 1} — the one extra row is the truncation
     * probe; {@link DocumentGrid} caps the grid at {@code rowLimit}.
     * Malformed JSON throws (a {@code JSONException}) for the caller
     * to wrap.
     */
    static String mangoBody(String text, int rowLimit) {
        JSONObject parsed = new JSONObject(text);
        JSONObject mango = parsed.has("selector")
                ? parsed
                : new JSONObject().put("selector", parsed);
        if (!mango.has("limit") && rowLimit > 0) {
            mango.put("limit", rowLimit + 1);
        }
        return mango.toString();
    }

    /** Shape-samples the first document; see {@link #columns}. No documents → no columns. */
    static List<ColumnInfo> shapeSample(List<JSONObject> docs) {
        List<ColumnInfo> columns = new ArrayList<>();
        if (docs == null || docs.isEmpty()) {
            return columns;
        }
        JSONObject first = docs.get(0);
        for (String key : first.keySet()) {
            columns.add(new ColumnInfo(key, jsonTypeName(first.get(key)),
                    0, true, "_id".equals(key)));
        }
        return columns;
    }

    /** The JSON type name of one parsed value: string/number/boolean/object/array/null. */
    static String jsonTypeName(Object value) {
        if (value == null || value == JSONObject.NULL) {
            return "null";
        }
        if (value instanceof String) {
            return "string";
        }
        if (value instanceof Number) {
            return "number";
        }
        if (value instanceof Boolean) {
            return "boolean";
        }
        if (value instanceof JSONObject) {
            return "object";
        }
        if (value instanceof JSONArray) {
            return "array";
        }
        return value.getClass().getSimpleName();
    }

    /** The {@code _all_dbs} convenience grid: one {@code database} column. */
    static QueryResult allDbsResult(List<String> dbs, long elapsedMs, String statement) {
        List<List<String>> rows = new ArrayList<>(dbs.size());
        for (String db : dbs) {
            rows.add(List.of(db));
        }
        return new QueryResult(List.of("database"), rows, rows.size(),
                -1, false, elapsedMs, null, statement);
    }

    /**
     * The Basic auth header value for a spec's credentials, or null
     * when there is no user (CouchDB in admin-party mode needs none).
     */
    static String basicAuth(String user, char[] password) {
        if (user == null || user.isBlank()) {
            return null;
        }
        String credentials = user + ":" + (password == null ? "" : new String(password));
        return "Basic " + Base64.getEncoder()
                .encodeToString(credentials.getBytes(StandardCharsets.UTF_8));
    }

    /** A CouchDB error body as one line: {@code not_found: Database does not exist.} */
    static String errorSummary(JSONObject errorBody) {
        String error = errorBody.optString("error", "error");
        String reason = errorBody.optString("reason", "");
        return reason.isBlank() ? error : error + ": " + reason;
    }

    // ---- HTTP plumbing ----------------------------------------------

    private String get(String path) throws java.io.IOException {
        return send(request(path).GET().build());
    }

    private String post(String path, String body) throws java.io.IOException {
        return send(request(path)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build());
    }

    private HttpRequest.Builder request(String path) throws java.io.IOException {
        if (DbClient.hostCarriesUrlSyntax(spec.host())) {
            // every request passes here, so nothing is dialed and no credential
            // header is built for a host that is more than a name (ledger 142)
            throw new java.io.IOException(Bundle.DbClient_carriesOptions());
        }
        // v1.260.0: localhost couch reached on whichever loopback stack
        // it bound (HttpClient dials only the first resolved address)
        HttpRequest.Builder builder = CleartextHttp.pinVersion(HttpRequest.newBuilder(
                URI.create(LoopbackUrls.resolve(baseUrl() + path))), baseUrl())
                .timeout(Duration.ofSeconds(TIMEOUT_SECONDS));
        String auth = basicAuth(spec.user(), password);
        if (auth != null) {
            builder.header("Authorization", auth);
        }
        return builder;
    }

    /**
     * Sends and returns the body; a status {@code >= 400} throws with
     * the status and, when the body is CouchDB's error JSON, its
     * reason.
     */
    private String send(HttpRequest request) throws java.io.IOException {
        try {
            // async so Cancel can abort a request still waiting for its
            // headers; the sync send had no handle to cancel
            java.util.concurrent.CompletableFuture<HttpResponse<java.io.InputStream>> pending =
                    HttpClientFactory.shared().sendAsync(request,
                            HttpResponse.BodyHandlers.ofInputStream());
            inFlightSend = pending;
            if (cancelRequested) {
                pending.cancel(true);
            }
            HttpResponse<java.io.InputStream> response;
            try {
                response = pending.get();
            } catch (java.util.concurrent.CancellationException stopped) {
                throw cancelledIo();
            } catch (java.util.concurrent.ExecutionException failed) {
                Throwable cause = failed.getCause();
                if (cancelRequested) {
                    throw cancelledIo();
                }
                if (cause instanceof java.io.IOException io) {
                    throw io;
                }
                throw new java.io.IOException(cause == null ? failed : cause);
            } finally {
                inFlightSend = null;
            }
            String body;
            boolean truncated;
            try (java.io.InputStream in = response.body()) {
                inFlightBody = in;
                if (cancelRequested) {
                    in.close(); // a Cancel that landed between the headers and here
                }
                var capped = org.nmox.studio.core.http.HttpBodies
                        .readUtf8(in, MAX_RESPONSE_BYTES, BODY_DEADLINE);
                truncated = capped.truncated(); // closing aborts the rest of the transfer
                body = capped.text();
            } catch (java.io.IOException readFailed) {
                if (cancelRequested) {
                    throw cancelledIo();
                }
                throw readFailed;
            } finally {
                inFlightBody = null;
            }
            if (response.statusCode() >= 400) {
                String detail = "";
                if (JsonUtil.looksJson(body)) {
                    try {
                        detail = " — " + errorSummary(new JSONObject(body));
                    } catch (RuntimeException notJson) {
                        // status alone will have to do
                    }
                }
                throw new java.io.IOException("HTTP " + response.statusCode() + detail);
            }
            if (truncated) {
                // a _find/_all_docs against a huge collection (or a
                // wrong/hostile endpoint) could stream gigabytes;
                // ofString() would have buffered it all and OOM'd the
                // IDE (the apiclient v1.99.0 bug class). Refuse rather
                // than return a JSON fragment DocumentGrid can't parse.
                throw new java.io.IOException("Response over "
                        + (MAX_RESPONSE_BYTES / (1024 * 1024)) + "MB — narrow the query"
                        + " (add a limit or a selector).");
            }
            return body;
        } catch (InterruptedException e) {
            // keep the flag AND narrow the type: this method used to declare
            // `throws Exception` for this one branch alone, which forced every
            // caller to catch Exception — and test() turns a caught exception
            // into the connection's verdict, so a NullPointerException under
            // the parser was reported to the user as "NullPointerException"
            // being the reason their database was unreachable. A bug is not a
            // verdict.
            Thread.currentThread().interrupt();
            throw new java.io.InterruptedIOException(e.getMessage());
        }
    }

    /** Package-private for the TLS test (ledger 54 L2). */
    String baseUrl() {
        int port = spec.port() > 0 ? spec.port() : spec.engine().defaultPort();
        // TLS opt-in (ledger 54 L2): the spec's secure flag picks https so
        // CouchDB credentials stop traversing cleartext when the server
        // supports it; false keeps the pre-v1.122.0 behavior
        String scheme = spec.secure() ? "https://" : "http://";
        return scheme + DbClient.urlHost(spec.host()) + ":" + port;
    }

    /** Encodes one path segment (CouchDB db names may contain {@code +/$...}). */
    private static String encodePath(String segment) {
        return URLEncoder.encode(segment == null ? "" : segment, StandardCharsets.UTF_8)
                .replace("+", "%20");
    }

    private static QueryResult errorResult(String statement, long elapsedMs, String error) {
        return new QueryResult(List.of(), List.of(), 0, -1, false, elapsedMs, error, statement);
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    private static String humanize(Throwable t) {
        String message = t.getMessage();
        if (message == null || message.isBlank()) {
            message = t.getClass().getSimpleName();
        }
        return message.trim();
    }

    private static long elapsedMs(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000L;
    }
}
