package org.nmox.studio.dbstudio.engine;

import com.mongodb.ConnectionString;
import com.mongodb.MongoClientSettings;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.mongodb.client.MongoDatabase;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bson.BsonRegularExpression;
import org.bson.BsonTimestamp;
import org.bson.Document;
import org.bson.types.Binary;
import org.bson.types.Decimal128;
import org.bson.types.ObjectId;
import org.nmox.studio.dbstudio.model.ColumnInfo;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.nmox.studio.dbstudio.model.DbEngine;
import org.openide.util.NbBundle.Messages;
import org.nmox.studio.dbstudio.model.TableInfo;

/**
 * The MongoDB {@link DbBackend}, wrapping the official sync driver:
 * one backend per connection spec, holding at most one live
 * {@code MongoClient}. Same contract as {@link DbClient} — every
 * method synchronous, nothing thrown, failures as strings or inside
 * {@link QueryResult#error()}; connection state guarded by this
 * object's monitor. Never call from the EDT.
 *
 * <p><b>Vocabulary mapping:</b> containers are the collections of
 * {@link ConnectionSpec#database()} (which is REQUIRED — a friendly
 * error says so when blank), reported as
 * {@code TableInfo(catalog "", schema database, name collection,
 * type "COLLECTION")}. Console input is ONE MongoDB Extended-JSON
 * command document (e.g. {@code {"find": "users", "filter": {...},
 * "limit": 50}}) executed via {@code runCommand}; a reply carrying
 * {@code cursor.firstBatch} is flattened to a grid by
 * {@link DocumentGrid}, any other reply renders as a single flattened
 * row. The cursor is followed with {@code getMore} up to the grid's row
 * cap and released with {@code killCursors} when abandoned — see
 * {@link MongoCursorPager} for the rules; a capped read is marked
 * truncated, never shown as the whole set.
 *
 * <p><b>Cancel</b> kills the running operation on the server
 * ({@code killOp}, found through this backend's unique application
 * name, see {@link MongoServerCancel}) and interrupts the thread for the
 * waits that respond to that ({@link MongoCancel}). The result says it was
 * cancelled, and the client stays open for the next command.
 *
 * <p>The connection string carries URL-encoded credentials and is
 * never logged.
 */
@Messages({
    // chrome (shift-2970): the reasons this backend speaks to the user.
    "MongoBackend_noDatabase=No database set \u2014 MongoDB connections need a database name in the connection settings.",
    "MongoBackend_notACommand=Not a MongoDB command document: {0}",
    "MongoBackend_couldNotOpen=Could not open connection: {0}",
    "MongoBackend_cancelled=Cancelled — the command was stopped before it finished."
})
public final class MongoBackend implements DbBackend {

    private static final Logger LOG = Logger.getLogger(MongoBackend.class.getName());

    /** Connect and server-selection timeout, as connection-string options. */
    private static final int TIMEOUT_MS = 5_000;

    private static final String NO_DATABASE = Bundle.MongoBackend_noDatabase();

    private final ConnectionSpec spec;
    private final char[] password;

    private MongoClient client; // guarded by this

    /** The cross-thread cancel seam; deliberately not this object's monitor. */
    private final MongoCancel cancel = new MongoCancel();

    /**
     * This backend's application name, unique per instance, so a
     * cancel's {@code currentOp} can match only its own operations.
     */
    private final String appName = "NMOX Studio DB " + UUID.randomUUID();

    /** The open client as {@link #cancel()} sees it without taking the monitor. */
    private volatile MongoClient liveClient;

    /**
     * @param spec     the connection to speak to; must be a
     *                 {@link DbEngine#MONGODB} spec
     * @param password the secret from {@link Passwords#read}, or null;
     *                 the array is copied, the caller may wipe its own
     */
    public MongoBackend(ConnectionSpec spec, char[] password) {
        this.spec = Objects.requireNonNull(spec, "spec");
        if (spec.engine() != DbEngine.MONGODB) {
            throw new IllegalArgumentException("MongoBackend speaks MongoDB only, not "
                    + spec.engine().displayName());
        }
        this.password = password == null ? null : password.clone();
    }

    @Override
    public ConnectionSpec spec() {
        return spec;
    }

    /**
     * Probes the deployment without keeping the client: connects, runs
     * {@code ping} (against the spec's database, or {@code admin} when
     * none is set — test() alone doesn't need one), closes. Null on
     * success, else a human-readable reason within
     * {@value #TIMEOUT_MS}ms.
     */
    @Override
    public String test() {
        if (DbClient.hostCarriesUrlSyntax(spec.host())) {
            return Bundle.DbClient_carriesOptions();
        }
        try (MongoClient probe = MongoClients.create(connectionString())) {
            String database = blank(spec.database()) ? "admin" : spec.database();
            probe.getDatabase(database).runCommand(new Document("ping", 1));
            return null;
        } catch (RuntimeException e) {
            return MissingPassword.explain(spec, password, humanize(e));
        }
    }

    /**
     * Opens the held client if not already open and proves it with a
     * {@code ping} (the driver connects lazily — creating a client
     * against a dead host "succeeds"). Requires
     * {@link ConnectionSpec#database()}: everything downstream
     * (tree, console) is database-scoped, so a blank one fails here,
     * once, with the friendly message.
     */
    @Override
    public synchronized String open() {
        if (client != null) {
            return null;
        }
        if (DbClient.hostCarriesUrlSyntax(spec.host())) {
            return Bundle.DbClient_carriesOptions();
        }
        if (blank(spec.database())) {
            return NO_DATABASE;
        }
        MongoClient fresh = null;
        try {
            fresh = MongoClients.create(MongoClientSettings.builder()
                    .applyConnectionString(new ConnectionString(connectionString()))
                    .applicationName(appName)
                    .build());
            fresh.getDatabase(spec.database()).runCommand(new Document("ping", 1));
            client = fresh;
            liveClient = fresh;
            session = SessionIds.next();
            return null;
        } catch (RuntimeException e) {
            if (fresh != null) {
                fresh.close();
            }
            return MissingPassword.explain(spec, password, humanize(e));
        }
    }

    /**
     * True while the held client is open (last {@link #open()} succeeded).
     * Deliberately NOT synchronized: the connection tree's renderer and the
     * console toolbar ask this on the EDT while {@link #runConsole} holds the
     * monitor for the whole command. A synchronized read froze all of DB
     * Studio for the length of a slow query, Cancel included (the v2.155.0
     * walk, thread dump in hand). It reads the volatile mirror instead.
     */
    @Override
    public boolean isOpen() {
        return liveClient != null;
    }

    /** Which client {@link #liveClient} is ({@link SessionIds}); written under the monitor, read without it. */
    private volatile long session = SessionIds.NONE;

    /** See {@link DbBackend#session()}. Not synchronized, like {@link #isOpen()}. */
    @Override
    public long session() {
        return session;
    }

    /** Closes the held client; safe to call when already closed. */
    @Override
    public synchronized void close() {
        if (client != null) {
            liveClient = null;
            session = SessionIds.NONE;
            client.close();
            client = null;
        }
    }

    /**
     * The collections of the spec's database, one
     * {@code TableInfo("", database, collection, "COLLECTION")} each.
     * Failure contract as {@link DbClient#listTables()}: empty list
     * plus a log line; the reason is {@link #open()}'s return value.
     */
    @Override
    public synchronized List<TableInfo> listContainers() {
        List<TableInfo> containers = new ArrayList<>();
        String openError = open();
        if (openError != null) {
            LOG.log(Level.WARNING, "listContainers: cannot open {0}: {1}",
                    new Object[]{spec.name(), openError});
            return containers;
        }
        try {
            for (String name : client.getDatabase(spec.database()).listCollectionNames()) {
                containers.add(new TableInfo("", spec.database(), name, "COLLECTION"));
            }
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "listContainers failed for " + spec.name(), e);
        }
        return containers;
    }

    /**
     * An honest SHAPE SAMPLE, not a schema: MongoDB collections have
     * none, so this fetches ONE document ({@code find().first()}) and
     * reports its top-level fields as pseudo-columns — name, BSON type
     * name, size 0, nullable true, {@code _id} flagged as the primary
     * key. A different document may have different fields; an empty
     * collection reports no columns.
     */
    @Override
    public synchronized List<ColumnInfo> columns(TableInfo container) {
        if (container == null || open() != null) {
            return new ArrayList<>();
        }
        try {
            Document first = client.getDatabase(spec.database())
                    .getCollection(container.name()).find().first();
            return shapeSample(first);
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "columns failed for " + container.name(), e);
            return new ArrayList<>();
        }
    }

    /**
     * Runs the console text as ONE Extended-JSON command document via
     * {@code runCommand} — always exactly one {@link QueryResult}
     * (none for blank input). A cursor reply is paged up to
     * {@code rowLimit} ({@link MongoCursorPager}). Parse errors, the
     * missing-database case, connection failures, server errors and a
     * cancel all land in {@link QueryResult#error()}.
     */
    @Override
    public List<QueryResult> runConsole(String text, int rowLimit) {
        return runConsole(text, rowLimit, () -> false);
    }

    /** See {@link DbBackend#runConsole(String, int, BooleanSupplier)}. */
    @Override
    public synchronized List<QueryResult> runConsole(String text, int rowLimit, BooleanSupplier cancelled) {
        List<QueryResult> results = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return results;
        }
        long start = System.nanoTime();
        Document command;
        try {
            command = Document.parse(text);
        } catch (RuntimeException e) {
            results.add(errorResult(text, elapsedMs(start),
                    Bundle.MongoBackend_notACommand(humanize(e))));
            return results;
        }
        cancel.begin(); // from here on a press is recorded; one made before it is asked for below
        try {
            String openError = cancelled.getAsBoolean() ? null : open();
            if (cancel.requested() || cancelled.getAsBoolean()) {
                results.add(cancelledResult(text, elapsedMs(start)));
            } else if (openError != null) {
                results.add(errorResult(text, elapsedMs(start),
                        Bundle.MongoBackend_couldNotOpen(openError)));
            } else {
                results.add(execute(command, text, rowLimit,
                        transport(client.getDatabase(spec.database()), cancel),
                        cancel::requested, start).onSession(session));
            }
        } finally {
            cancel.end();
        }
        return results;
    }

    /**
     * Cancels the command {@link #runConsole} is running, from any
     * thread: records the request (paging stops before the next
     * {@code getMore}, and the error reads "Cancelled"), kills this
     * backend's operation on the server ({@link MongoServerCancel}), then
     * interrupts the running thread. A no-op when idle. The kill makes
     * server calls, so call this off the EDT, as the console already does.
     */
    @Override
    public void cancel() {
        if (!cancel.request()) {
            return;
        }
        MongoClient live = liveClient;
        if (live != null) {
            MongoDatabase admin = live.getDatabase("admin");
            MongoServerCancel.kill(admin::runCommand, appName);
        }
        cancel.interruptRunner();
    }

    /**
     * One command through a transport: run it, page a cursor reply, map
     * to a result. A requested cancel wins over whatever the interrupted
     * call threw, so the console says "cancelled", not a driver message.
     */
    static QueryResult execute(Document command, String text, int rowLimit,
            MongoCursorPager.Transport transport, BooleanSupplier cancelled, long startNanos) {
        if (cancelled.getAsBoolean()) {
            return cancelledResult(text, elapsedMs(startNanos));
        }
        try {
            Document reply = transport.run(command);
            MongoCursorPager.Page page = MongoCursorPager.follow(reply, rowLimit, cancelled, transport);
            if (page != null && page.cancelled()) {
                return cancelledResult(text, elapsedMs(startNanos));
            }
            return toResult(reply, page, elapsedMs(startNanos), text);
        } catch (RuntimeException e) {
            if (cancelled.getAsBoolean()) {
                return cancelledResult(text, elapsedMs(startNanos));
            }
            return errorResult(text, elapsedMs(startNanos), humanize(e));
        }
    }

    /** The real transport: {@code runCommand} on the database; release un-interrupts first. */
    private static MongoCursorPager.Transport transport(MongoDatabase database, MongoCancel cancel) {
        return new MongoCursorPager.Transport() {
            @Override
            public Document run(Document command) {
                return database.runCommand(command);
            }

            @Override
            public Document release(Document killCursors) {
                cancel.stopInterrupting(); // a cancel's interrupt would refuse the release itself
                return database.runCommand(killCursors);
            }
        };
    }

    // ---- internals (static seams, testable without a server) -------

    /**
     * {@code mongodb://[user:password@]host:port/?timeouts} with
     * URL-encoded credentials. Built on demand and handed only to the
     * driver — never logged.
     */
    private String connectionString() {
        int port = spec.port() > 0 ? spec.port() : spec.engine().defaultPort();
        return connectionString(spec.user(), password, spec.host(), port);
    }

    static String connectionString(String user, char[] password, String host, int port) {
        if (DbClient.hostCarriesUrlSyntax(host)) {
            // test() and open() refuse in the user's words before they get here;
            // this is the backstop that keeps such a string from being built at all
            throw new IllegalArgumentException("host carries URL syntax");
        }
        StringBuilder url = new StringBuilder("mongodb://");
        if (user != null && !user.isBlank()) {
            url.append(urlEncode(user));
            if (password != null && password.length > 0) {
                url.append(':').append(urlEncode(new String(password)));
            }
            url.append('@');
        }
        url.append(DbClient.urlHost(host)).append(':').append(port)
                .append("/?connectTimeoutMS=").append(TIMEOUT_MS)
                .append("&serverSelectionTimeoutMS=").append(TIMEOUT_MS);
        return url.toString();
    }

    /** Shape-samples one document; see {@link #columns}. Null (empty collection) → no columns. */
    static List<ColumnInfo> shapeSample(Document first) {
        List<ColumnInfo> columns = new ArrayList<>();
        if (first == null) {
            return columns;
        }
        for (Map.Entry<String, Object> field : first.entrySet()) {
            columns.add(new ColumnInfo(field.getKey(), bsonTypeName(field.getValue()),
                    0, true, "_id".equals(field.getKey())));
        }
        return columns;
    }

    /** The BSON type name (as {@code $type} spells it) of one decoded value. */
    static String bsonTypeName(Object value) {
        if (value == null) {
            return "null";
        }
        if (value instanceof String) {
            return "string";
        }
        if (value instanceof Integer) {
            return "int";
        }
        if (value instanceof Long) {
            return "long";
        }
        if (value instanceof Double) {
            return "double";
        }
        if (value instanceof Boolean) {
            return "bool";
        }
        if (value instanceof ObjectId) {
            return "objectId";
        }
        if (value instanceof Date) {
            return "date";
        }
        if (value instanceof Decimal128) {
            return "decimal";
        }
        if (value instanceof Binary || value instanceof byte[]) {
            return "binData";
        }
        if (value instanceof BsonTimestamp) {
            return "timestamp";
        }
        if (value instanceof BsonRegularExpression) {
            return "regex";
        }
        if (value instanceof Map) {
            return "object";
        }
        if (value instanceof List) {
            return "array";
        }
        return value.getClass().getSimpleName();
    }

    /**
     * Maps a single {@code runCommand} reply to a result with no server
     * to page against: a {@code cursor.firstBatch} reply flattens that
     * batch (capped at {@code rowLimit}; truncated when more were in the
     * batch or the cursor was still open); anything else renders as the
     * reply itself, one flattened row.
     */
    static QueryResult toResult(Document reply, int rowLimit, long elapsedMs, String statement) {
        MongoCursorPager.Page page = MongoCursorPager.follow(reply, rowLimit, () -> true,
                command -> {
                    throw new IllegalStateException("no server to page against");
                });
        return toResult(reply, page, elapsedMs, statement);
    }

    /** A paged cursor becomes its documents; no page means the raw reply as one row. */
    private static QueryResult toResult(Document reply, MongoCursorPager.Page page,
            long elapsedMs, String statement) {
        DocumentGrid.Grid grid = page != null
                ? DocumentGrid.fromMaps(page.documents(), 0)
                : DocumentGrid.fromMaps(List.of(reply), 0);
        boolean truncated = page != null && page.truncated();
        return new QueryResult(grid.columnNames(), grid.rows(), grid.rows().size(),
                -1, truncated, elapsedMs, null, statement);
    }

    private static QueryResult cancelledResult(String statement, long elapsedMs) {
        return errorResult(statement, elapsedMs, Bundle.MongoBackend_cancelled());
    }

    private static QueryResult errorResult(String statement, long elapsedMs, String error) {
        return new QueryResult(List.of(), List.of(), 0, -1, false, elapsedMs, error, statement);
    }

    private static String urlEncode(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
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
