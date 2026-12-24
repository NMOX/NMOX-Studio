package org.nmox.studio.apiclient.api;

import com.sun.net.httpserver.HttpServer;
import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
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
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.spi.ToolProvider;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.api.SecretRedaction.Disclosable;
import org.nmox.studio.apiclient.api.SecretVariables.Resolved;
import org.nmox.studio.apiclient.api.SecretVariables.Snapshot;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Collection;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Pair;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;
import org.nmox.studio.apiclient.model.SendHistory;
import org.nmox.studio.core.util.PersonalState;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The census: a secret variable's value is in the keychain and, for the
 * length of one send, on the wire. Nowhere else.
 *
 * <p>Two populations, both read off what was BUILT, so that a class
 * written next year is in them before anyone remembers this test:
 * <ol>
 * <li><b>Every text made from the model</b>: each static method of the
 *     {@code api} and {@code model} packages that returns a String, or
 *     writes under a folder, from a request, a collection, a workspace, an
 *     environment, a response, a history row or a variable map. Found by
 *     reflection. Each must be in {@link #PROBES}: run on the fixture and
 *     its output searched for the marker, or excused with a reason.</li>
 * <li><b>Every method that reads a value</b>: from the compiled classes of
 *     the WHOLE module, each method whose bytecode calls a value accessor
 *     ({@link #ACCESSORS}: the keychain doors, the resolved map, an
 *     environment's variables, the value components of the records that
 *     carry one). Each is a row in {@link #READERS} with the reason its
 *     output cannot leave the machine, and a caller that is not a row
 *     fails the build.
 *
 *     <p>The first cut counted five literal strings in the source. A
 *     review added a {@code ui/DebugDump.java} that read every secret
 *     through the public {@code ApiSecrets.read(SecretVariables.slot(..))}
 *     and the count stayed green: the count was of spellings, and that
 *     spelling was not one of them. The bytecode has no spellings. It is
 *     read with {@code javap} (the JDK's own disassembler, through {@code
 *     ToolProvider}), not with a pattern over source.</li>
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
    private static final Path CLASSES = Path.of("target", "classes");
    private static final String MODULE = "org/nmox/studio/apiclient/";

    /** The model types a text can be made from. */
    private static final Set<Class<?>> MODEL = Set.of(Request.class, Collection.class, Workspace.class,
            Environment.class, ApiResponse.class, SendHistory.Entry.class, Map.class, Resolved.class,
            Snapshot.class, Disclosable.class);

    /** What the probes run on: built by {@link #fixture}. */
    private record Fixture(File dir, Workspace workspace, Environment env, Request request,
            ApiResponse response, Resolved resolved) {

        Disclosable disclosable() {
            return resolved.redaction(request).disclosable(response);
        }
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
        PROBES.put("ApiClient.appendParamsForCopy(String,List,Map)", Probe.run(f ->
                ApiClient.appendParamsForCopy(f.request().url, f.request().params,
                        Snapshot.of(f.dir(), f.env()).plain())));
        // ---- what Explain sends to an AI service: the response a server echoed both values into ----
        PROBES.put("ResponseDisclosure.body(String,String,Disclosable)", Probe.run(f ->
                ResponseDisclosure.body(f.request().method, f.request().url, f.disclosable())));
        PROBES.put("ResponseDisclosure.body(String,String,ApiResponse)", Probe.run(f ->
                ResponseDisclosure.body(f.request().method, f.request().url, f.disclosable().response())));
        // ---- this machine's own record of its secrets ----
        PROBES.put("SecretVariables.reconcile(File,Workspace)", Probe.run(f -> {
            SecretVariables.reconcile(f.dir(), f.workspace());
            return PersonalState.read(f.dir(), SecretLedger.STUDIO);
        }));
        // ---- excused, in writing ----
        PROBES.put("SecretVariables.reconcile(File,Map)", Probe.excused(
                "the same reconcile, given names by environment: probed through the Workspace overload"));
        PROBES.put("SecretLedger.reconcile(File,Map,long)", Probe.excused(
                "the ledger's half of that reconcile: takes and returns NAMES, writes the ledger probed above"));
        PROBES.put("Variables.resolve(String,Map)", Probe.excused(
                "the resolver: its output holds what its map holds. Who may hand it a secret's value is the"
                + " readers census below"));
        PROBES.put("ApiClient.appendParams(String,List,Map)", Probe.excused(
                "builds the URL a send puts on the wire; returned to build() and resolvedUrl() and to nothing"
                + " that keeps it"));
        PROBES.put("ApiClient.resolvedUrl(Request,Map)", Probe.excused(
                "the URL a send dials, for the host question and the redirect verdict: read for its host, and"
                + " shown only after SecretRedaction.text (the window's send)"));
        PROBES.put("ApiClient.redirectTarget(String,ApiResponse)", Probe.excused(
                "a Location header resolved against the URL that was asked; the window shows it only after"
                + " SecretRedaction.text, because a server can put a key in it"));
        PROBES.put("BaseUrlOffer.keyFor(Environment)", Probe.excused("returns a variable's NAME"));
        PROBES.put("BaseUrlOffer.shouldOffer(List,File,Workspace,Set)", Probe.excused(
                "decides whether to offer a running server's URL: reads variable NAMES and plain base URLs,"
                + " compares the folder, writes nothing"));
        PROBES.put("Snapshot.of(File,Environment)", Probe.excused(
                "copies an environment's PLAIN variables and its secrets' NAMES for a worker thread; the"
                + " folder is carried, not written to"));
    }

    // ---- population 2: what counts as reading a value, and who may ----

    /**
     * The accessors, as the bytecode names them ({@code owner.member}): a
     * method that calls one of these, or reads one of these fields, can
     * hold a secret variable's value in its hands.
     */
    private static final Set<String> ACCESSORS = Set.of(
            // the keychain's doors
            "org/netbeans/api/keyring/Keyring.read",
            MODULE + "api/ApiSecrets.fetch",
            MODULE + "api/ApiSecrets.read",
            MODULE + "api/ApiSecrets.readVariable",
            // the two readers above them, and what a send resolved
            MODULE + "api/SecretVariables.resolve",
            MODULE + "api/SecretVariables.read",
            MODULE + "api/SecretVariables$Resolved.vars",
            MODULE + "api/SecretVariables$Resolved.secretValues",
            // an edit on its way to the keychain
            MODULE + "api/SecretVariables$Op.value",
            MODULE + "api/SecretVariables$Pending.overwritten",
            MODULE + "api/VariableEdits$Plan.plain",
            MODULE + "api/VariableEdits$Row.value",
            MODULE + "api/VariableEdits$Row.loaded",
            // an import on its way to the keychain
            MODULE + "api/ImportMerge$Outcome.secretValues",
            MODULE + "api/PostmanCodec$ImportedEnvironment.values",
            MODULE + "api/PostmanCodec$Imported.variables",
            MODULE + "api/HttpFileCodec$Imported.variables",
            MODULE + "api/InsomniaCodec$Imported.variables",
            MODULE + "api/OpenApiCodec$Imported.variables",
            // an environment's variables: plain by the model's rule, and where a value is while it is being made plain
            MODULE + "model/ApiModel$Environment.variables");

    private static final String TO_MERGE = "hands the import's variables to applyCollectionImport, which gives them"
            + " to ImportMerge: a credential-named one goes to the keychain, the rest into the plain map";
    private static final String NAMES_ONLY = "reads variable NAMES (keySet, containsKey, size); no value leaves it";

    /**
     * {@code Class.method -> Accessor}: every method of the module that
     * reads a value, and why what it reads goes no further than the
     * keychain, the wire or the screen of the person whose value it is.
     */
    private static final Map<String, String> READERS = new TreeMap<>();

    static {
        // ---- the keychain's doors ----
        READERS.put("ApiSecrets.fetch -> Keyring.read",
                "THE read: the only call to the platform keyring for this studio. Returns to read and"
                + " readVariable, below");
        READERS.put("ApiSecrets.read -> ApiSecrets.fetch",
                "a request's Auth token; refuses an id that names a variable's slot, so it cannot return a"
                + " secret variable (ApiSecretsTest.theRequestDoorRefusesAVariableSlot)");
        READERS.put("ApiSecrets.readVariable -> ApiSecrets.fetch",
                "a secret variable's value; its callers are the three SecretVariables rows below");
        READERS.put("ApiClientTopComponent.hydrateAuthNow -> ApiSecrets.read",
                "a request's own Auth token into its Auth field, off the EDT, for the Send or Copy the user"
                + " asked for. Not a variable: the door refuses a variable's slot");
        // ---- the three readers of a variable's slot ----
        READERS.put("SecretVariables.resolve -> ApiSecrets.readVariable",
                "a send: the values of the secrets this one request names, into Resolved, for this one send");
        READERS.put("SecretVariables.read -> ApiSecrets.readVariable",
                "the Variables dialog, when the user asks to SEE values or makes one plain");
        READERS.put("SecretVariables.store -> ApiSecrets.readVariable",
                "a rename: the value is read to be written under the new name, keychain to keychain; and the"
                + " value a reused name held, kept in Pending so a refused write can put it back");
        READERS.put("ApiClientTopComponent.send -> SecretVariables.resolve",
                "Send, on the send worker, after the host question");
        READERS.put("ApiClientTopComponent.secretReader -> SecretVariables.read",
                "the Variables dialog's reader: off the EDT, answered into the dialog's own rows");
        // ---- what a send resolved ----
        READERS.put("ApiClient.send -> SecretVariables.Resolved.vars",
                "the send itself: the values go on the wire, to the host the user approved, through a client"
                + " that follows no redirect");
        READERS.put("ApiClient.send -> SecretVariables.Resolved.secretValues",
                "asks only whether the map is empty, to choose the client that follows no redirect");
        READERS.put("ApiClientTopComponent.send -> SecretVariables.Resolved.vars",
                "for the credential refusal, the resolved URL (host question, redirect verdict: shown through"
                + " SecretRedaction.text) and the sender");
        READERS.put("ApiClientTopComponent.send -> SecretVariables.Resolved.secretValues",
                "asks only whether the map is empty, before reporting a redirect that was not followed");
        READERS.put("SecretHosts.refusalAfterKeychain -> SecretVariables.Resolved.vars",
                "resolves the URL to read its HOST, which is asked about and remembered; the URL is dropped");
        READERS.put("SecretRedaction.of -> SecretVariables.Resolved.secretValues",
                "builds the forms to take OUT of any text: this is the redaction");
        READERS.put("SecretRedaction.wireForms -> SecretVariables.Resolved.secretValues",
                "the secrets' names, to find the request fields that used one");
        READERS.put("SecretRedaction.wireForms -> SecretVariables.Resolved.vars",
                "resolves each field as it went on the wire, to take that text out of what Explain is given");
        // ---- an edit on its way to the keychain ----
        READERS.put("SecretVariables.store -> SecretVariables.Op.value",
                "writes it to the keychain; the only reader of an Op's value");
        READERS.put("SecretVariables.undo -> SecretVariables.Pending.overwritten",
                "puts a value back in the keychain slot it came from");
        READERS.put("SecretVariables.storedAnyway -> SecretVariables.Pending.overwritten",
                "reads the NAMES (keySet) for the words a not-written edit says");
        READERS.put("VariableEdits.plan -> VariableEdits.Row.value",
                "the dialog's OK: a secret row's value becomes an Op for the keychain, a plain row's goes into"
                + " the plain map, by the user's own tick");
        READERS.put("VariableEdits.plan -> VariableEdits.Row.loaded",
                "compares with what the keychain held, to skip a save of an unchanged value");
        READERS.put("VariableEdits.apply -> VariableEdits.Plan.plain",
                "the plain variables into the model; a value is in this map only because the user made it plain");
        READERS.put("VariablesPanel.unmark -> VariableEdits.Row.value",
                "Secret unticked on a row whose value is already on screen or was typed: it stays in the row");
        READERS.put("VariablesTableModel.getValueAt -> VariableEdits.Row.value",
                "the dialog's Value cell: a secret's is drawn masked unless the user chose Show secret values");
        READERS.put("VariablesTableModel.reveal -> VariableEdits.Row.value",
                "Show secret values: keeps a value the user typed rather than overwrite it with the keychain's");
        // ---- an import on its way to the keychain ----
        READERS.put("ApiClientTopComponent.applyEnvironmentImport -> PostmanCodec.ImportedEnvironment.values",
                "hands a Postman environment's values to ImportMerge (credential-named and marked ones go to"
                + " the keychain), and asks which names those are to refuse a read-only workspace");
        READERS.put("ApiClientTopComponent.importPostman -> PostmanCodec.Imported.variables", TO_MERGE);
        READERS.put("ApiClientTopComponent.applyHttpImport -> HttpFileCodec.Imported.variables", TO_MERGE);
        READERS.put("ApiClientTopComponent.importInsomnia -> InsomniaCodec.Imported.variables", TO_MERGE);
        READERS.put("ApiClientTopComponent.importOpenApi -> OpenApiCodec.Imported.variables", TO_MERGE);
        // ---- an environment's plain variables ----
        READERS.put("WorkspaceIO.toJson -> ApiModel.Environment.variables",
                "writes the PLAIN variables to the committable file, which is what plain means; probed above"
                + " for the two markers");
        READERS.put("WorkspaceIO.environment -> ApiModel.Environment.variables",
                "parse: fills the plain map from the file");
        READERS.put("ApiModel.Workspace.starter -> ApiModel.Environment.variables",
                "the starter workspace: puts its sample base_url");
        READERS.put("SecretVariables.Snapshot.of -> ApiModel.Environment.variables",
                "copies the plain variables for a worker thread, leaving out any name that is a secret");
        READERS.put("SecretVariables.plainCredentials -> ApiModel.Environment.variables", NAMES_ONLY);
        READERS.put("VariableEdits.rows -> ApiModel.Environment.variables",
                "the Variables dialog's rows: the plain variables, which the file already shows");
        READERS.put("VariableEdits.apply -> ApiModel.Environment.variables",
                "the dialog's OK: replaces the plain map");
        READERS.put("ImportMerge.place -> ApiModel.Environment.variables",
                "an import's PLAIN variables into the plain map; the credential-named ones were routed to"
                + " secretValues first and never reach this put");
        READERS.put("ImportMerge.disputed -> ApiModel.Environment.variables",
                "compares an imported plain value with the one already there; returns the NAMES that differ");
        READERS.put("BaseUrlOffer.hasBaseUrl -> ApiModel.Environment.variables", NAMES_ONLY);
        READERS.put("BaseUrlOffer.keyFor -> ApiModel.Environment.variables", NAMES_ONLY);
        READERS.put("ApiClientTopComponent.applyOffer -> ApiModel.Environment.variables",
                "puts a running dev server's URL under base_url; reads no value");
        READERS.put("ApiClientTopComponent.deleteEnvironment -> ApiModel.Environment.variables",
                "counts them for the delete confirmation");
        READERS.put("ApiClientTopComponent.editPlainCredentials -> ApiModel.Environment.variables", NAMES_ONLY);
    }

    private boolean was;
    private HttpServer server;

    @BeforeEach
    void start(@TempDir Path personal) throws Exception {
        was = MemoryKeyring.force();
        PersonalState.setBaseForTest(personal);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        // a debug endpoint: the request comes straight back, key and all
        server.createContext("/", ex -> {
            String key = ex.getRequestHeaders().getFirst("X-Api-Key");
            byte[] body = ("{\"uri\":\"" + ex.getRequestURI() + "\",\"key\":\"" + key + "\",\"auth\":\""
                    + ex.getRequestHeaders().getFirst("Authorization") + "\"}").getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "application/json");
            ex.getResponseHeaders().set("X-Echo", String.valueOf(key));
            ex.sendResponseHeaders(200, body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
        PersonalState.setBaseForTest(null);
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
        r.authType = AuthType.BASIC;
        r.authToken = "deploy:{{api_key}}";
        c.requests.add(r);
        w.collections.add(c);

        // 1. an import brings api_key: ImportMerge names it, and the window
        //    stores what ImportMerge hands it (store, the write, finish)
        Map<String, String> incoming = new LinkedHashMap<>();
        incoming.put("base_url", "http://127.0.0.1:" + server.getAddress().getPort());
        incoming.put("api_key", IMPORTED);
        ImportMerge.Outcome merged = ImportMerge.variables(w, "Pets", incoming);
        Environment env = merged.target();
        StoredSecrets.written(dir, env.id, merged.ops());
        assertThat(String.join("\n", merged.notes())).as("an import's report names variables, never values")
                .contains("api_key").doesNotContain(IMPORTED);

        // 2. the Variables dialog: client_secret is typed plain, then ticked Secret
        env.variables.put("client_secret", MARKED);
        List<VariableEdits.Row> rows = VariableEdits.rows(env);
        rows.stream().filter(row -> "client_secret".equals(row.name)).findFirst().orElseThrow().secret = true;
        VariableEdits.Plan plan = VariableEdits.plan(env, rows);
        VariableEdits.apply(env, plan);
        StoredSecrets.written(dir, env.id, plan.ops());
        StoredSecrets.allow(dir, env.id, "api_key", "127.0.0.1:" + server.getAddress().getPort());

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
    @DisplayName("no probed text holds either value: the file, its backups, the history, cURL, fetch, .http, this machine's ledger, and what Explain sends")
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
        assertThat(probed).isGreaterThanOrEqualTo(10);

        // and the texts say what they kept instead
        assertThat(WorkspaceIO.toJson(f.workspace())).contains("\"secrets\"").contains("api_key")
                .contains("client_secret").contains("{{api_key}}");
        assertThat(WorkspaceIO.personalJson(f.workspace())).as("the history holds the request as authored")
                .contains("{{base_url}}/pets?key={{api_key}}").contains("{{client_secret}}");
        assertThat(CurlCodec.render(f.request(), Snapshot.of(dir, f.env()).plain()))
                .contains("key={{api_key}}").contains("also={{client_secret}}").contains("X-Api-Key: {{api_key}}");
        // the echo held both values, and the Basic credential as base64: Explain is told their names
        String wire = java.util.Base64.getEncoder().encodeToString(
                ("deploy:" + IMPORTED).getBytes(StandardCharsets.UTF_8));
        assertThat(f.response().body()).as("the echo really carried the base64 credential").contains(wire);
        assertThat(ResponseDisclosure.body("POST", f.request().url, f.disclosable()))
                .contains("{{api_key}}").contains("{{client_secret}}").contains("Basic deploy:{{api_key}}")
                .doesNotContain(wire);
        assertThat(PersonalState.read(dir, SecretLedger.STUDIO)).as("the ledger: names and hosts")
                .contains("api_key").contains("client_secret").contains("127.0.0.1:");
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

    // ---- population 2: every method that reads a value, off the compiled classes ----

    private static final Pattern INSTRUCTION = Pattern.compile(
            "^\\s*\\d+: (invoke\\w+|getfield|getstatic)\\s+#\\d+(?:,\\s*\\d+)?\\s+// (Method|InterfaceMethod|Field) (\\S+?):(\\S+)$");
    /** A method reference ({@code Resolved::vars}) is a constant, not an instruction in the caller's code. */
    private static final Pattern HANDLE = Pattern.compile(
            "^\\s*#\\d+ = MethodHandle\\s+\\d+:#\\d+\\s+// REF_(\\w+) (\\S+?):(\\S+)$");
    private static final Pattern LAMBDA = Pattern.compile("^lambda\\$(.+)\\$\\d+$");

    private static String simple(String internalName) {
        return internalName.substring(internalName.lastIndexOf('/') + 1).replace('$', '.');
    }

    /** The method a lambda's body was written in: {@code lambda$send$12} is {@code send}. */
    private static String enclosing(String method) {
        Matcher lambda = LAMBDA.matcher(method);
        String name = lambda.matches() ? lambda.group(1) : method;
        return name.equals("static") ? "<clinit>" : name.equals("new") ? "<init>" : name;
    }

    /**
     * {@code Class.method -> Accessor} for every use of an accessor in the
     * class files under {@code root}. A class's reads of its OWN fields are
     * not rows (a record's accessor, equals and hashCode all read them);
     * its calls to its own accessor methods are.
     */
    static Set<String> readersIn(Path root) throws IOException {
        ToolProvider javap = ToolProvider.findFirst("javap").orElseThrow(
                () -> new AssertionError("no javap: this census needs a JDK, not a JRE"));
        Set<String> rows = new TreeSet<>();
        List<Path> classFiles;
        // root is a classes directory: a class's name is its path from there
        try (Stream<Path> walk = Files.walk(root.resolve(MODULE))) {
            classFiles = walk.filter(p -> p.toString().endsWith(".class")).sorted().toList();
        }
        assertThat(classFiles).as("compiled classes under " + root.toAbsolutePath()).hasSizeGreaterThan(50);
        for (Path file : classFiles) {
            String owner = root.relativize(file).toString().replace(File.separatorChar, '/').replace(".class", "");
            StringWriter out = new StringWriter();
            StringWriter err = new StringWriter();
            int exit = javap.run(new PrintWriter(out), new PrintWriter(err), "-p", "-c", "-v", file.toString());
            assertThat(exit).as("javap " + file + ": " + err).isZero();
            String[] lines = out.toString().split("\\R");
            String method = null;
            for (int i = 0; i < lines.length; i++) {
                String line = lines[i];
                if (line.startsWith("  ") && !line.startsWith("   ") && i + 1 < lines.length
                        && lines[i + 1].startsWith("    descriptor: (")) {
                    int paren = line.indexOf('(');
                    if (paren < 0) {
                        method = "<clinit>";
                    } else {
                        String head = line.substring(0, paren).trim();
                        String name = head.substring(head.lastIndexOf(' ') + 1);
                        method = name.contains(".") ? "<init>" : name;
                    }
                    continue;
                }
                String reference;
                String caller;
                boolean field;
                Matcher instruction = INSTRUCTION.matcher(line);
                Matcher handle = HANDLE.matcher(line);
                if (instruction.matches()) {
                    reference = instruction.group(3);
                    caller = enclosing(String.valueOf(method));
                    field = instruction.group(2).equals("Field");
                } else if (handle.matches()) {
                    reference = handle.group(2);
                    caller = "(method reference)";
                    field = handle.group(1).startsWith("get");
                } else {
                    continue;
                }
                String full = reference.contains(".") ? reference : owner + "." + reference;
                String target = full.substring(0, full.lastIndexOf('.'));
                if (!ACCESSORS.contains(full) || (field && target.equals(owner))) {
                    continue;
                }
                rows.add(simple(owner) + "." + caller + " -> " + simple(target)
                        + "." + full.substring(full.lastIndexOf('.') + 1));
            }
        }
        return rows;
    }

    @Test
    @DisplayName("every method in the module that reads a secret's value, by its bytecode, is a row in the ledger with its reason")
    void everyReaderOfAValueIsKnown() throws Exception {
        Set<String> found = readersIn(CLASSES);

        assertThat(found).as("the scan reads bytecode at all: the door, the send, a field read and a lambda's body")
                .contains("ApiSecrets.fetch -> Keyring.read",
                        "ApiClientTopComponent.send -> SecretVariables.resolve",
                        "VariableEdits.plan -> VariableEdits.Row.value",
                        "ApiClientTopComponent.secretReader -> SecretVariables.read");
        Set<String> unlisted = new TreeSet<>(found);
        unlisted.removeAll(READERS.keySet());
        assertThat(unlisted).as("a method that reads a secret variable's value (or an environment's variables) is"
                + " not in READERS. Decide where what it reads can go, then add the row with that reason")
                .isEmpty();
        Set<String> stale = new TreeSet<>(READERS.keySet());
        stale.removeAll(found);
        assertThat(stale).as("in READERS, but no longer in the bytecode: remove the row").isEmpty();
        READERS.forEach((row, reason) -> assertThat(reason).as(row).hasSizeGreaterThan(20));
    }

    @Test
    @DisplayName("the scan sees what the first census missed: a class that reads a secret through the public keychain door, and a method reference")
    void theScanSeesADebugDump(@TempDir Path out) throws Exception {
        // the review's probe, compiled here: a new class nobody listed
        Path pkg = Files.createDirectories(out.resolve("src").resolve("org/nmox/studio/apiclient/ui"));
        Files.writeString(pkg.resolve("DebugDump.java"), String.join("\n",
                "package org.nmox.studio.apiclient.ui;",
                "import org.nmox.studio.apiclient.api.ApiSecrets;",
                "import org.nmox.studio.apiclient.api.SecretVariables;",
                "final class DebugDump {",
                "    static String everything(java.io.File dir, String env, java.util.List<String> names) {",
                "        StringBuilder all = new StringBuilder();",
                "        for (String name : names) {",
                "            all.append(ApiSecrets.read(SecretVariables.slot(dir, env, name)));",
                "        }",
                "        return all.toString();",
                "    }",
                "    static java.util.function.Function<SecretVariables.Resolved, java.util.Map<String, String>> byReference() {",
                "        return SecretVariables.Resolved::vars;",
                "    }",
                "    static Runnable inALambda(SecretVariables.Resolved r, StringBuilder into) {",
                "        return () -> into.append(r.secretValues());",
                "    }",
                "}"), StandardCharsets.UTF_8);
        Path classes = Files.createDirectories(out.resolve("classes"));
        javax.tools.JavaCompiler javac = javax.tools.ToolProvider.getSystemJavaCompiler();
        assertThat(javac).as("a JDK").isNotNull();
        StringWriter said = new StringWriter();
        int exit = javac.run(null, new java.io.OutputStream() {
            @Override
            public void write(int b) {
                said.write(b);
            }
        }, new java.io.OutputStream() {
            @Override
            public void write(int b) {
                said.write(b);
            }
        }, "-proc:none", "-cp", System.getProperty("java.class.path"), "-d", classes.toString(),
                pkg.resolve("DebugDump.java").toString());
        assertThat(exit).as("the probe compiles: " + said).isZero();
        // enough class files for the scan's own floor: the module's, beside the probe
        Path merged = Files.createDirectories(out.resolve("merged").resolve(MODULE));
        try (Stream<Path> walk = Files.walk(CLASSES.resolve(MODULE))) {
            for (Path p : (Iterable<Path>) walk.filter(q -> q.toString().endsWith(".class"))::iterator) {
                Path to = merged.resolve(CLASSES.resolve(MODULE).relativize(p).toString());
                Files.createDirectories(to.getParent());
                Files.copy(p, to);
            }
        }
        Files.copy(classes.resolve(MODULE).resolve("ui/DebugDump.class"), merged.resolve("ui/DebugDump.class"));

        Set<String> unlisted = new TreeSet<>(readersIn(out.resolve("merged")));
        unlisted.removeAll(READERS.keySet());

        assertThat(unlisted).containsExactly(
                "DebugDump.(method reference) -> SecretVariables.Resolved.vars",
                "DebugDump.everything -> ApiSecrets.read",
                "DebugDump.inALambda -> SecretVariables.Resolved.secretValues");
    }
}
