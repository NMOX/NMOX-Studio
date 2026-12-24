package org.nmox.studio.apiclient.api;

import com.sun.net.httpserver.HttpServer;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.api.SecretVariables.Op;
import org.nmox.studio.apiclient.api.SecretVariables.Resolved;
import org.nmox.studio.apiclient.api.SecretVariables.Snapshot;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Collection;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Pair;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;
import org.nmox.studio.apiclient.model.SendHistory;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The census: a secret variable's value is in the keychain and, for the
 * length of one send, on the wire. Nowhere else.
 *
 * <p>Two populations, both read off the code, so that a class written next
 * year is in them before anyone remembers this test:
 * <ol>
 * <li><b>Every text made from the model</b>: each static method of the
 *     {@code api} and {@code model} packages that returns a String, or
 *     writes under a folder, from a request, a collection, a workspace, an
 *     environment, a response, a history row or a variable map. Found by
 *     reflection over the classes the source folders list. Each must be in
 *     {@link #PROBES}: run on the fixture and its output searched for the
 *     marker, or excused with a reason. A new exporter fails
 *     {@link #everyTextMadeFromTheModelIsProbed} until it is one or the
 *     other.</li>
 * <li><b>Every place a value is read back out</b>: each source line of the
 *     module that reads a variable's keychain slot or takes the resolved
 *     map. The count per file is pinned ({@link #READERS}), so a new reader
 *     (which is what an exporter that fills secrets in would have to add)
 *     fails {@link #everyReaderOfAValueIsKnown} until someone has decided
 *     where its output goes.</li>
 * </ol>
 * The fixture is not hand-built with the value "left out": the value goes
 * in the way a user's does, through an import, through the Variables
 * dialog's plan, and through a real send against an in-JVM server, and
 * only then is everything serialized and searched. The keychain is the
 * in-memory one.
 */
class SecretNeverLeaksCensusTest {

    /** Unmistakable, and safe to search for raw and URL-encoded. */
    private static final String IMPORTED = "MARKER-9a41c7-imported";
    private static final String MARKED = "MARKER-2be8f0-marked";
    private static final List<String> MARKERS = List.of(IMPORTED, MARKED);

    private static final Path MAIN = Path.of("src", "main", "java", "org", "nmox", "studio", "apiclient");

    /** The model types a text can be made from. */
    private static final Set<Class<?>> MODEL = Set.of(Request.class, Collection.class, Workspace.class,
            Environment.class, ApiResponse.class, SendHistory.Entry.class, Map.class, Resolved.class,
            Snapshot.class);

    /** What the probes run on: built by {@link #fixture}. */
    private record Fixture(File dir, Workspace workspace, Environment env, Request request,
            ApiResponse response, Resolved resolved) {
    }

    /** One classified method: its output for the fixture, or why it has none worth searching. */
    private record Probe(Function<Fixture, String> output, String excuse) {

        static Probe run(Function<Fixture, String> output) {
            return new Probe(output, null);
        }

        static Probe excused(String why) {
            return new Probe(null, why);
        }
    }

    private static final Map<String, Probe> PROBES = new TreeMap<>();

    static {
        // ---- the committable file, and one person's state ----
        PROBES.put("WorkspaceIO.toJson(Workspace)", Probe.run(f -> WorkspaceIO.toJson(f.workspace())));
        PROBES.put("WorkspaceIO.personalJson(Workspace)", Probe.run(f -> WorkspaceIO.personalJson(f.workspace())));
        PROBES.put("WorkspaceIO.save(File,Workspace)", Probe.run(f -> {
            try {
                WorkspaceIO.save(f.dir(), f.workspace());
                WorkspaceIO.save(f.dir(), f.workspace()); // twice: a .bak or a temp file would show now
                return everythingUnder(f.dir().toPath());
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }));
        // ---- the copies and the export: given what the window gives them ----
        PROBES.put("CurlCodec.render(Request,Map)", Probe.run(f ->
                CurlCodec.render(f.request(), Snapshot.of(f.dir(), f.env()).plain())));
        PROBES.put("FetchCodec.render(Request,Map)", Probe.run(f ->
                FetchCodec.render(f.request(), Snapshot.of(f.dir(), f.env()).plain())));
        PROBES.put("HttpFileCodec.render(Collection)", Probe.run(f ->
                HttpFileCodec.render(f.workspace().collections.get(0))));
        // ---- what Explain sends to an AI service ----
        PROBES.put("ResponseDisclosure.body(String,String,ApiResponse)", Probe.run(f ->
                ResponseDisclosure.body(f.request().method, f.request().url,
                        f.resolved().redactEcho(f.response()))));
        PROBES.put("ResponseDisclosure.what(ApiResponse)", Probe.run(f -> ResponseDisclosure.what(f.response())));
        // ---- excused, in writing ----
        PROBES.put("Variables.resolve(String,Map)", Probe.excused(
                "the resolver: its output holds what its map holds. Who may hand it a secret's value is the"
                + " readers census below"));
        PROBES.put("ApiClient.appendParams(String,List,Map)", Probe.excused(
                "builds the URL a send puts on the wire; returned to build() and to nothing that keeps it"));
        PROBES.put("BaseUrlOffer.keyFor(Environment)", Probe.excused("returns a variable's NAME"));
        PROBES.put("BaseUrlOffer.shouldOffer(List,File,Workspace,Set)", Probe.excused(
                "decides whether to offer a running server's URL: reads variable NAMES and plain base URLs,"
                + " compares the folder, writes nothing"));
        PROBES.put("Snapshot.of(File,Environment)", Probe.excused(
                "copies an environment's PLAIN variables and its secrets' NAMES for a worker thread; the"
                + " folder is carried, not written to"));
    }

    /**
     * Every source line that gets a variable's value back out, by file:
     * {@code token -> file -> occurrences}. Anything else that wants a
     * value has to add a line here, in a diff a reviewer reads.
     */
    private static final Map<String, Map<String, Integer>> READERS = new LinkedHashMap<>();

    static {
        // the keychain door, and its three callers in SecretVariables: a
        // send's resolve, the dialog's read, and a rename's carry
        READERS.put("readVariable(", Map.of("api/ApiSecrets.java", 1, "api/SecretVariables.java", 3));
        // Send, on the send worker
        READERS.put("SecretVariables.resolve(", Map.of("ui/ApiClientTopComponent.java", 1));
        // the Variables dialog: Show secret values, and making one plain
        READERS.put("SecretVariables.read(", Map.of("ui/ApiClientTopComponent.java", 1));
        // the resolved map: the send's refusal check, and the send itself
        READERS.put(".vars()", Map.of("ui/ApiClientTopComponent.java", 1, "api/ApiClient.java", 1));
        // name -> value pairs in flight: Resolved's own redaction, an
        // import's hand-off to the keychain (ImportMerge makes it, the
        // window's two import paths pass it straight to keepSecrets)
        READERS.put("secretValues", Map.of("api/SecretVariables.java", 7, "api/ImportMerge.java", 6,
                "ui/ApiClientTopComponent.java", 2));
    }

    private boolean was;
    private HttpServer server;
    private final List<String> logged = new ArrayList<>();
    private Handler capture;

    @BeforeEach
    void start() throws Exception {
        was = MemoryKeyring.force();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        // a debug endpoint: the request comes straight back, key and all
        server.createContext("/", ex -> {
            String key = ex.getRequestHeaders().getFirst("X-Api-Key");
            byte[] body = ("{\"uri\":\"" + ex.getRequestURI() + "\",\"key\":\"" + key + "\"}")
                    .getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("X-Echo", String.valueOf(key));
            ex.sendResponseHeaders(200, body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });
        server.start();
        capture = new Handler() {
            @Override
            public void publish(LogRecord record) {
                StringBuilder line = new StringBuilder(String.valueOf(record.getMessage()));
                if (record.getParameters() != null) {
                    for (Object p : record.getParameters()) {
                        line.append(' ').append(p);
                    }
                }
                for (Throwable t = record.getThrown(); t != null; t = t.getCause()) {
                    line.append(' ').append(t);
                }
                synchronized (logged) {
                    logged.add(line.toString());
                }
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        capture.setLevel(Level.ALL);
        Logger.getLogger("").addHandler(capture);
    }

    @AfterEach
    void stop() {
        Logger.getLogger("").removeHandler(capture);
        server.stop(0);
        MemoryKeyring.restore(was);
    }

    // ---- the fixture: the value arrives the way a user's does ----

    private Fixture fixture(File dir) {
        Workspace w = new Workspace();
        Collection c = new Collection();
        c.name = "Pets";
        Request r = new Request();
        r.name = "List";
        r.method = "POST";
        r.url = "{{base_url}}/pets?key={{api_key}}";
        r.params.add(new Pair("also", "{{client_secret}}"));
        r.headers.add(new Pair("X-Api-Key", "{{api_key}}"));
        r.body = "{\"secret\":\"{{client_secret}}\"}";
        r.authType = AuthType.BEARER;
        r.authToken = "{{api_key}}";
        c.requests.add(r);
        w.collections.add(c);

        // 1. an import brings api_key: ImportMerge names it, the window's
        //    keepSecrets stores the value (SecretVariables.run, here)
        Map<String, String> incoming = new LinkedHashMap<>();
        incoming.put("base_url", "http://127.0.0.1:" + server.getAddress().getPort());
        incoming.put("api_key", IMPORTED);
        ImportMerge.Outcome merged = ImportMerge.variables(w, "Pets", incoming);
        Environment env = merged.target();
        List<Op> ops = new ArrayList<>();
        merged.secretValues().forEach((name, value) -> ops.add(Op.save(name, value)));
        SecretVariables.run(dir, env.id, ops);
        assertThat(String.join("\n", merged.notes())).as("an import's report names variables, never values")
                .contains("api_key").doesNotContain(IMPORTED);

        // 2. the Variables dialog: client_secret is typed plain, then ticked Secret
        env.variables.put("client_secret", MARKED);
        List<VariableEdits.Row> rows = VariableEdits.rows(env);
        rows.stream().filter(row -> "client_secret".equals(row.name)).findFirst().orElseThrow().secret = true;
        VariableEdits.Plan plan = VariableEdits.plan(env, rows);
        VariableEdits.apply(env, plan);
        SecretVariables.run(dir, env.id, plan.ops());

        // 3. a real send, and the history row the window records for it
        Resolved resolved = SecretVariables.resolve(Snapshot.of(dir, env), r);
        assertThat(resolved.missing()).isEmpty();
        ApiResponse response = new ApiClient().send(r, resolved);
        assertThat(response.status()).isEqualTo(200);
        assertThat(response.body()).as("the fixture is live: both values really went out and came back")
                .contains(IMPORTED).contains(MARKED);
        SendHistory.record(w.history, SendHistory.of(System.currentTimeMillis(), r, response.status(),
                response.millis()));

        // 4. a failed send too: an exception that quotes the resolved URL
        Request broken = new Request();
        broken.name = "Broken";
        broken.method = "GET";
        broken.url = "{{base_url}}/a b/{{api_key}}";
        c.requests.add(broken);
        ApiResponse failed = new ApiClient().send(broken, SecretVariables.resolve(Snapshot.of(dir, env), broken));
        assertThat(failed.reached()).isFalse();
        assertThat(failed.error()).as("the failure text is shown in the strip and the response pane")
                .contains("{{api_key}}").doesNotContain(IMPORTED);
        SendHistory.record(w.history, SendHistory.of(System.currentTimeMillis(), broken, 0, 0));
        return new Fixture(dir, w, env, r, response, resolved);
    }

    private static String everythingUnder(Path root) throws IOException {
        StringBuilder all = new StringBuilder();
        try (Stream<Path> walk = Files.walk(root)) {
            for (Path p : (Iterable<Path>) walk.filter(Files::isRegularFile)::iterator) {
                all.append(p.getFileName()).append('\n')
                        .append(new String(Files.readAllBytes(p), StandardCharsets.UTF_8)).append('\n');
            }
        }
        return all.toString();
    }

    // ---- population 1: every text made from the model ----

    private static List<Class<?>> classesOf(String pkg) throws Exception {
        List<Class<?>> classes = new ArrayList<>();
        File[] sources = MAIN.resolve(pkg).toFile().listFiles((d, n) -> n.endsWith(".java")
                && !n.equals("package-info.java"));
        assertThat(sources).as("run from the module directory: " + MAIN.resolve(pkg)).isNotNull().isNotEmpty();
        for (File f : sources) {
            Class<?> top = Class.forName("org.nmox.studio.apiclient." + pkg + "."
                    + f.getName().replace(".java", ""), false, SecretNeverLeaksCensusTest.class.getClassLoader());
            collect(top, classes);
        }
        return classes;
    }

    private static void collect(Class<?> c, List<Class<?>> into) {
        into.add(c);
        for (Class<?> nested : c.getDeclaredClasses()) {
            collect(nested, into);
        }
    }

    private static String signature(Method m) {
        List<String> params = new ArrayList<>();
        for (Class<?> p : m.getParameterTypes()) {
            params.add(p.getSimpleName());
        }
        return m.getDeclaringClass().getSimpleName() + "." + m.getName() + "(" + String.join(",", params) + ")";
    }

    /** A static, non-private method that makes a text, or writes under a folder, from the model. */
    private static boolean makesTextFromTheModel(Method m) {
        if (!Modifier.isStatic(m.getModifiers()) || Modifier.isPrivate(m.getModifiers()) || m.isSynthetic()) {
            return false;
        }
        boolean model = false;
        boolean folder = false;
        for (Class<?> p : m.getParameterTypes()) {
            model |= MODEL.contains(p);
            folder |= p == File.class;
        }
        return model && (m.getReturnType() == String.class || folder);
    }

    private static Set<String> population() throws Exception {
        Set<String> found = new TreeSet<>();
        List<Class<?>> classes = new ArrayList<>(classesOf("api"));
        classes.addAll(classesOf("model"));
        for (Class<?> c : classes) {
            for (Method m : c.getDeclaredMethods()) {
                if (makesTextFromTheModel(m)) {
                    found.add(signature(m));
                }
            }
        }
        return found;
    }

    @Test
    @DisplayName("every method that makes a text from the model is classified: probed, or excused in writing")
    void everyTextMadeFromTheModelIsProbed() throws Exception {
        Set<String> found = population();
        assertThat(found).as("the reflection found the serializers at all")
                .contains("WorkspaceIO.toJson(Workspace)", "CurlCodec.render(Request,Map)",
                        "HttpFileCodec.render(Collection)");
        Set<String> unclassified = new TreeSet<>(found);
        unclassified.removeAll(PROBES.keySet());
        assertThat(unclassified).as("a new text made from the model: add it to PROBES, with a probe that runs it on"
                + " the fixture, or an excuse a reviewer can read").isEmpty();
        Set<String> stale = new TreeSet<>(PROBES.keySet());
        stale.removeAll(found);
        assertThat(stale).as("classified, but no longer in the code: a renamed method is no longer watched").isEmpty();
    }

    @Test
    @DisplayName("no probed text holds either value: the file, its backups, the history, cURL, fetch, .http, and what Explain sends")
    void noSerializerHoldsAValue(@TempDir File dir) {
        Fixture f = fixture(dir);
        int probed = 0;
        for (Map.Entry<String, Probe> p : PROBES.entrySet()) {
            if (p.getValue().output() == null) {
                assertThat(p.getValue().excuse()).as(p.getKey()).isNotBlank();
                continue;
            }
            String text = p.getValue().output().apply(f);
            assertThat(text).as(p.getKey() + " produced something to search").isNotBlank();
            for (String marker : MARKERS) {
                assertThat(text).as(p.getKey()).doesNotContain(marker);
            }
            probed++;
        }
        assertThat(probed).isGreaterThanOrEqualTo(8);

        // and the texts say what they kept instead
        assertThat(WorkspaceIO.toJson(f.workspace())).contains("\"secrets\"").contains("api_key")
                .contains("client_secret").contains("{{api_key}}");
        assertThat(WorkspaceIO.personalJson(f.workspace())).as("the history holds the request as authored")
                .contains("{{base_url}}/pets?key={{api_key}}").contains("{{client_secret}}");
        assertThat(CurlCodec.render(f.request(), Snapshot.of(dir, f.env()).plain()))
                .contains("key={{api_key}}").contains("X-Api-Key: {{api_key}}");
        assertThat(ResponseDisclosure.body("POST", f.request().url, f.resolved().redactEcho(f.response())))
                .as("the server echoed both; Explain is told their names").contains("{{api_key}}")
                .contains("{{client_secret}}");
    }

    @Test
    @DisplayName("the model itself holds neither value after an import, a marking and two sends")
    void theModelHoldsNoValue(@TempDir File dir) {
        Fixture f = fixture(dir);
        StringBuilder model = new StringBuilder();
        for (Environment e : f.workspace().environments) {
            model.append(e.name).append(e.id).append(e.variables).append(e.secrets);
        }
        for (Collection c : f.workspace().collections) {
            for (Request r : c.requests) {
                model.append(r.name).append(r.url).append(r.body).append(r.authToken);
                r.params.forEach(p -> model.append(p.name).append(p.value));
                r.headers.forEach(p -> model.append(p.name).append(p.value));
            }
        }
        for (SendHistory.Entry e : f.workspace().history) {
            model.append(e.name).append(e.url).append(e.body);
            e.params.forEach(p -> model.append(p.name).append(p.value));
            e.headers.forEach(p -> model.append(p.name).append(p.value));
        }
        for (String marker : MARKERS) {
            assertThat(model.toString()).doesNotContain(marker);
        }
        assertThat(f.env().secrets).containsExactlyInAnyOrder("api_key", "client_secret");
        // while the keychain does hold them, or none of this proves anything
        assertThat(SecretVariables.read(dir, f.env().id, List.of("api_key", "client_secret")))
                .containsEntry("api_key", IMPORTED).containsEntry("client_secret", MARKED);
    }

    @Test
    @DisplayName("nothing logged during an import, a marking, a send and a failed send holds a value")
    void noLogRecordHoldsAValue(@TempDir File dir) {
        fixture(dir);
        List<String> lines;
        synchronized (logged) {
            lines = new ArrayList<>(logged);
        }
        for (String marker : MARKERS) {
            assertThat(lines).as("log records").noneMatch(line -> line.contains(marker));
        }
    }

    // ---- population 2: every place a value is read back out ----

    @Test
    @DisplayName("every source line that gets a secret's value back out is one of the known ones")
    void everyReaderOfAValueIsKnown() throws Exception {
        Map<String, Map<String, Integer>> found = new LinkedHashMap<>();
        READERS.keySet().forEach(token -> found.put(token, new TreeMap<>()));
        try (Stream<Path> walk = Files.walk(MAIN)) {
            for (Path p : (Iterable<Path>) walk.filter(q -> q.toString().endsWith(".java"))::iterator) {
                String source = Files.readString(p, StandardCharsets.UTF_8);
                String name = MAIN.relativize(p).toString().replace(File.separatorChar, '/');
                for (String token : READERS.keySet()) {
                    int count = source.split(java.util.regex.Pattern.quote(token), -1).length - 1;
                    if (count > 0) {
                        found.get(token).put(name, count);
                    }
                }
            }
        }
        for (String token : READERS.keySet()) {
            assertThat(found.get(token)).as("\"" + token + "\": a line that reads a secret variable's value was"
                    + " added or removed. Decide where its output can go, then update READERS")
                    .isEqualTo(new TreeMap<>(READERS.get(token)));
        }
    }
}
