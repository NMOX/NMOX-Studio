package org.nmox.studio.apiclient.ui;

import com.sun.net.httpserver.HttpServer;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.api.MemoryKeyring;
import org.nmox.studio.apiclient.api.SecretVariables;
import org.nmox.studio.apiclient.api.SecretVariables.Op;
import org.nmox.studio.apiclient.api.VariableEdits;
import org.nmox.studio.apiclient.api.WorkspaceIO;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Collection;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Pair;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;
import org.nmox.studio.core.util.PersonalState;
import org.nmox.studio.core.util.SaveLane;
import org.openide.util.RequestProcessor;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Secret variables, driven through the REAL window against a real in-JVM
 * server: Send, the refusal, Copy as cURL, the Variables dialog's OK, an
 * environment's delete, and what a load says about an older workspace.
 *
 * <p>Every test plants one unmistakable value in the in-memory keychain
 * ({@link MemoryKeyring}; no test touches the OS keychain) and then reads
 * everything the window wrote or showed for it: the project folder, the
 * personal state folder, the strip, the panes, the clipboard text.
 */
class SecretVariablesWindowTest {

    private static final String MARKER = "MARKER-51c7e0aa-window";

    private static HttpServer server;
    private static int port;
    private static final List<String> SEEN = new ArrayList<>();

    @TempDir
    Path personal;

    private boolean keyringWas;

    @BeforeAll
    static void serve() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> {
            synchronized (SEEN) {
                SEEN.add(ex.getRequestURI() + " | " + ex.getRequestHeaders().getFirst("X-Api-Key"));
            }
            byte[] body = "{\"ok\":true}".getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "application/json");
            ex.sendResponseHeaders(200, body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });
        // a debug endpoint: sends the request's key straight back
        server.createContext("/echo", ex -> {
            byte[] body = ("{\"you sent\":\"" + ex.getRequestHeaders().getFirst("X-Api-Key") + "\"}")
                    .getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("X-Echo", ex.getRequestHeaders().getFirst("X-Api-Key"));
            ex.sendResponseHeaders(200, body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });
        server.start();
        port = server.getAddress().getPort();
    }

    @AfterAll
    static void stop() {
        server.stop(0);
    }

    @BeforeEach
    void isolate() {
        PersonalState.setBaseForTest(personal);
        keyringWas = MemoryKeyring.force();
        synchronized (SEEN) {
            SEEN.clear();
        }
    }

    @AfterEach
    void restore() {
        PersonalState.setBaseForTest(null);
        MemoryKeyring.restore(keyringWas);
    }

    // ---- the fixture ----

    /** A workspace file with one request that names a secret in its URL and a header. */
    private static Environment workspaceOnDisk(File dir, String path) throws Exception {
        Workspace w = new Workspace();
        Collection c = new Collection();
        c.name = "Pets";
        Request r = new Request();
        r.name = "List";
        r.method = "GET";
        r.url = "{{base_url}}" + path + "?key={{api_key}}";
        r.headers.add(new Pair("X-Api-Key", "{{api_key}}"));
        c.requests.add(r);
        w.collections.add(c);
        Environment e = new Environment();
        e.name = "Local";
        e.variables.put("base_url", "http://127.0.0.1:" + port);
        e.secrets.add("api_key");
        w.environments.add(e);
        WorkspaceIO.save(dir, w);
        return e;
    }

    private static Object field(Object target, String name) throws Exception {
        Field f = ApiClientTopComponent.class.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(target);
    }

    private static void call(Object target, String name) throws Exception {
        Method m = ApiClientTopComponent.class.getDeclaredMethod(name);
        m.setAccessible(true);
        m.invoke(target);
    }

    private static void flushSaveLane() throws Exception {
        ((SaveLane) field(null, "SAVES")).flush(5, TimeUnit.SECONDS);
    }

    /** The window bound to {@code dir} and loaded; what the plain-credentials notice said lands in {@code said}. */
    private static ApiClientTopComponent loaded(File dir, List<String> said) throws Exception {
        String home = System.getProperty("user.home");
        System.setProperty("user.home", dir.getAbsolutePath());
        try {
            ApiClientTopComponent[] made = new ApiClientTopComponent[1];
            SwingUtilities.invokeAndWait(() -> {
                made[0] = new ApiClientTopComponent();
                made[0].credentialsNotice = (title, detail) -> said.add(title + " | " + detail);
                try {
                    call(made[0], "loadWorkspace");
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
            flushSaveLane();
            return made[0];
        } finally {
            System.setProperty("user.home", home);
        }
    }

    private static void onEdt(ApiClientTopComponent window, Runnable body) throws Exception {
        SwingUtilities.invokeAndWait(body);
        SwingUtilities.invokeAndWait(() -> {
            try {
                ((Timer) field(window, "saveDebounce")).stop();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
    }

    /** Presses Send and waits for the worker and the EDT delivery behind it. */
    private static void send(ApiClientTopComponent window) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            try {
                call(window, "send");
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        RequestProcessor.Task task = (RequestProcessor.Task) field(window, "inFlight");
        assertThat(task.waitFinished(15_000)).as("the send finished").isTrue();
        SwingUtilities.invokeAndWait(() -> { });
        flushSaveLane();
    }

    private static String strip(ApiClientTopComponent window) throws Exception {
        return ((JLabel) field(window, "statusLabel")).getText();
    }

    private static List<String> seen() {
        synchronized (SEEN) {
            return new ArrayList<>(SEEN);
        }
    }

    /** Every byte under a folder, as text: what a commit, a backup or a support bundle would carry. */
    private static String everythingUnder(Path root) throws Exception {
        StringBuilder all = new StringBuilder();
        try (Stream<Path> walk = Files.walk(root)) {
            for (Path p : (Iterable<Path>) walk.filter(Files::isRegularFile)::iterator) {
                all.append(p.getFileName()).append('\n')
                        .append(new String(Files.readAllBytes(p), StandardCharsets.UTF_8)).append('\n');
            }
        }
        return all.toString();
    }

    // ---- Send ----

    @Test
    @DisplayName("Send reads the secret from the keychain, the server gets it, and nothing the window wrote or shows holds it")
    void sendResolvesAndLeavesNoTrace(@TempDir File dir) throws Exception {
        Environment e = workspaceOnDisk(dir, "/pets");
        SecretVariables.run(dir, e.id, List.of(Op.save("api_key", MARKER)));
        ApiClientTopComponent window = loaded(dir, new ArrayList<>());

        send(window);
        onEdt(window, () -> {
            try {
                call(window, "save");
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
        });
        flushSaveLane();

        assertThat(seen()).as("the value arrived where {{api_key}} was typed")
                .containsExactly("/pets?key=" + MARKER + " | " + MARKER);
        assertThat(strip(window)).contains("200").doesNotContain(MARKER);

        Workspace w = (Workspace) field(window, "workspace");
        assertThat(w.history).as("the send was recorded").hasSize(1);
        assertThat(w.history.get(0).url).as("as authored").contains("{{api_key}}").doesNotContain(MARKER);
        assertThat(w.history.get(0).headers.get(0).value).isEqualTo("{{api_key}}");
        assertThat(w.active().variables).doesNotContainKey("api_key");

        assertThat(everythingUnder(dir.toPath())).as("the project folder: the file, any .bak, any temp")
                .contains("\"secrets\"").doesNotContain(MARKER);
        assertThat(everythingUnder(personal)).as("this person's state: the history")
                .contains("{{api_key}}").doesNotContain(MARKER);
        for (String pane : new String[] {"responseBody", "responseHeaders", "urlField"}) {
            assertThat(((javax.swing.text.JTextComponent) field(window, pane)).getText()).as(pane)
                    .doesNotContain(MARKER);
        }
    }

    @Test
    @DisplayName("a secret with no value on this machine: Send is refused in words, nothing reaches the server, nothing is recorded")
    void aMissingSecretIsRefused(@TempDir File dir) throws Exception {
        workspaceOnDisk(dir, "/pets"); // a teammate's clone: the name, and no value
        ApiClientTopComponent window = loaded(dir, new ArrayList<>());

        send(window);

        assertThat(strip(window)).isEqualTo("Not sent — no value on this machine for {{api_key}}."
                + " A secret variable’s value is kept in each person’s own keychain, never in the shared file:"
                + " set yours in Variables…");
        assertThat(seen()).as("not as an empty string, not as {{api_key}}: not at all").isEmpty();
        assertThat(((Workspace) field(window, "workspace")).history).as("nothing was sent").isEmpty();
    }

    @Test
    @DisplayName("a server that echoes the key: the pane shows its answer, and what Explain would send says {{api_key}}")
    void anEchoIsRedactedForExplain(@TempDir File dir) throws Exception {
        Environment e = workspaceOnDisk(dir, "/echo");
        SecretVariables.run(dir, e.id, List.of(Op.save("api_key", MARKER)));
        ApiClientTopComponent window = loaded(dir, new ArrayList<>());

        send(window);

        assertThat(window.armedResponse().body()).as("the server's answer is the user's to read").contains(MARKER);
        String disclosed = org.nmox.studio.apiclient.api.ResponseDisclosure.body(
                "GET", "{{base_url}}/echo?key={{api_key}}", window.explainable());
        assertThat(disclosed).contains("{{api_key}}").doesNotContain(MARKER);
        assertThat(window.explainable().headers().entrySet().stream()
                .filter(h -> "x-echo".equalsIgnoreCase(h.getKey())).findFirst().orElseThrow().getValue())
                .containsExactly("{{api_key}}");
        SwingUtilities.invokeAndWait(window::clearResponse);
        assertThat(window.explainable()).as("a re-aim forgets it with the response").isNull();
    }

    // ---- Copy ----

    @Test
    @DisplayName("Copy as cURL and Copy as fetch keep {{api_key}} as written, and the strip says which secrets were left")
    void copyKeepsThePlaceholder(@TempDir File dir) throws Exception {
        Environment e = workspaceOnDisk(dir, "/pets");
        SecretVariables.run(dir, e.id, List.of(Op.save("api_key", MARKER)));
        ApiClientTopComponent window = loaded(dir, new ArrayList<>());
        List<String> copied = java.util.Collections.synchronizedList(new ArrayList<>());
        window.clipboard = copied::add;

        int expected = 0;
        for (String gesture : new String[] {"copyAsCurl", "copyAsFetch"}) {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    call(window, gesture);
                } catch (Exception ex) {
                    throw new IllegalStateException(ex);
                }
            });
            expected++;
            for (long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
                    copied.size() < expected && System.nanoTime() < until;) {
                Thread.sleep(10);
            }
            SwingUtilities.invokeAndWait(() -> { });
            assertThat(strip(window)).as(gesture)
                    .endsWith(" Secret variables are copied as written, not filled in: {{api_key}}.");
        }

        assertThat(copied).hasSize(2);
        assertThat(copied.get(0)).startsWith("curl ")
                .contains("http://127.0.0.1:" + port + "/pets?key={{api_key}}")
                .contains("X-Api-Key: {{api_key}}").doesNotContain(MARKER);
        assertThat(copied.get(1)).contains("fetch(").contains("{{api_key}}").doesNotContain(MARKER);
    }

    @Test
    @DisplayName("the copy status: 'includes the auth secret' only when a token was written; an Auth field that is a secret variable was not")
    void copyStatusTellsTheTruth() {
        Request r = new Request();
        r.url = "https://x/{{plain}}";
        assertThat(ApiClientTopComponent.copyStatus(true, r, java.util.Set.of("api_key")))
                .as("no secret named: the old line, alone").isEqualTo("curl command copied.");

        r.authType = AuthType.BEARER;
        r.authToken = "{{api_key}}";
        assertThat(ApiClientTopComponent.copyStatus(true, r, java.util.Set.of("api_key")))
                .isEqualTo("curl command copied. Secret variables are copied as written, not filled in: {{api_key}}.");
        assertThat(ApiClientTopComponent.copyStatus(false, r, java.util.Set.of("api_key")))
                .startsWith("fetch() snippet copied. Secret variables are copied as written");

        r.authToken = "typed-token";
        assertThat(ApiClientTopComponent.copyStatus(true, r, java.util.Set.of("api_key")))
                .as("a typed token IS in the text").isEqualTo("curl command copied — includes the auth secret.");
        assertThat(ApiClientTopComponent.copyVariables(null)).isEmpty();
    }

    // ---- the Variables dialog's OK ----

    @Test
    @DisplayName("marking a plain variable secret: the keychain has the value before the file loses it, and the next Send still works")
    void markingMovesTheValue(@TempDir File dir) throws Exception {
        Environment onDisk = workspaceOnDisk(dir, "/pets");
        ApiClientTopComponent window = loaded(dir, new ArrayList<>());
        Workspace w = (Workspace) field(window, "workspace");
        Environment env = w.active();
        assertThat(env.id).isEqualTo(onDisk.id);

        // "token" starts plain, in the file
        onEdt(window, () -> {
            env.variables.put("token", MARKER);
            try {
                call(window, "save");
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
        });
        flushSaveLane();
        assertThat(everythingUnder(dir.toPath())).contains(MARKER);

        // the dialog: tick Secret on it, and give api_key a value
        List<VariableEdits.Row> rows = VariableEdits.rows(env);
        rows.stream().filter(r -> "token".equals(r.name)).findFirst().orElseThrow().secret = true;
        rows.stream().filter(r -> "api_key".equals(r.name)).findFirst().orElseThrow().value = "typed-in-dialog";
        onEdt(window, () -> {
            window.applyVariableEdits(env, VariableEdits.plan(env, rows));
            try {
                call(window, "save");
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
        });
        flushSaveLane();

        assertThat(env.secrets).containsExactlyInAnyOrder("api_key", "token");
        assertThat(SecretVariables.read(dir, env.id, List.of("token", "api_key")))
                .containsExactly(Map.entry("token", MARKER), Map.entry("api_key", "typed-in-dialog"));
        assertThat(Files.readString(new File(dir, WorkspaceIO.FILENAME).toPath()))
                .as("removed from the file at the next save").doesNotContain(MARKER).contains("\"token\"");

        send(window);
        assertThat(seen()).containsExactly("/pets?key=typed-in-dialog | typed-in-dialog");
    }

    @Test
    @DisplayName("unmarking writes the value back to the file and empties the keychain slot")
    void unmarkingMovesItBack(@TempDir File dir) throws Exception {
        Environment onDisk = workspaceOnDisk(dir, "/pets");
        SecretVariables.run(dir, onDisk.id, List.of(Op.save("api_key", MARKER)));
        ApiClientTopComponent window = loaded(dir, new ArrayList<>());
        Environment env = ((Workspace) field(window, "workspace")).active();

        List<VariableEdits.Row> rows = VariableEdits.rows(env);
        VariableEdits.Row row = rows.get(rows.size() - 1);
        row.secret = false; // the panel does this only after the confirmation
        row.value = MARKER; // ... and after fetching it
        onEdt(window, () -> {
            window.applyVariableEdits(env, VariableEdits.plan(env, rows));
            try {
                call(window, "save");
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
        });
        flushSaveLane();

        assertThat(env.secrets).isEmpty();
        assertThat(Files.readString(new File(dir, WorkspaceIO.FILENAME).toPath())).contains(MARKER);
        assertThat(SecretVariables.read(dir, env.id, List.of("api_key"))).containsEntry("api_key", "");
    }

    // ---- an environment's delete ----

    @Test
    @DisplayName("deleting an environment takes its secrets out of the keychain")
    void deletingAnEnvironmentForgetsItsSecrets(@TempDir File dir) throws Exception {
        Environment onDisk = workspaceOnDisk(dir, "/pets");
        SecretVariables.run(dir, onDisk.id, List.of(Op.save("api_key", MARKER)));
        ApiClientTopComponent window = loaded(dir, new ArrayList<>());
        Workspace w = (Workspace) field(window, "workspace");
        Environment env = w.active();

        onEdt(window, () -> window.removeEnvironment(env));
        flushSaveLane();

        assertThat(w.environments).isEmpty();
        assertThat(SecretVariables.read(dir, onDisk.id, List.of("api_key"))).containsEntry("api_key", "");
    }

    // ---- an older workspace ----

    private static final String OLD = "{\"version\":1,\"collections\":[{\"name\":\"C\",\"requests\":["
            + "{\"id\":\"r1\",\"name\":\"List\",\"method\":\"GET\",\"url\":\"{{base_url}}/x\",\"authType\":\"NONE\"}]}],"
            + "\"environments\":[{\"name\":\"Local\",\"variables\":{\"base_url\":\"http://localhost:3000\","
            + "\"api_key\":\"old-plain-key\",\"auth_url\":\"https://login.example.com\"}}]}";

    @Test
    @DisplayName("an older workspace's plain api_key is NOT moved by a load: it is said once, by name, and the file is untouched")
    void anOlderWorkspaceIsSaidNotMoved(@TempDir File dir) throws Exception {
        File file = new File(dir, WorkspaceIO.FILENAME);
        Files.writeString(file.toPath(), OLD, StandardCharsets.UTF_8);
        List<String> said = new ArrayList<>();

        ApiClientTopComponent window = loaded(dir, said);

        assertThat(said).containsExactly(
                "Variables that look like credentials are in .nmoxapi.json as plain text"
                + " | Click to open Variables… and tick Secret to move a value to this machine’s keychain:"
                + " api_key, auth_url.");
        Environment env = ((Workspace) field(window, "workspace")).active();
        assertThat(env.variables).as("still plain, still there").containsEntry("api_key", "old-plain-key");
        assertThat(env.secrets).isEmpty();
        assertThat(Files.readString(file.toPath())).as("a load writes nothing to the file").isEqualTo(OLD);
        assertThat(SecretVariables.read(dir, env.id, List.of("api_key")))
                .as("and nothing to a keychain").containsEntry("api_key", "");

        // once per name, per person: the next launch does not raise it again
        List<String> again = new ArrayList<>();
        loaded(dir, again);
        assertThat(again).isEmpty();
    }

    @Test
    @DisplayName("a workspace bound read-only says nothing about its variables: nothing in it can be changed")
    void aReadOnlyWorkspaceIsNotNagged(@TempDir File dir) throws Exception {
        Files.writeString(new File(dir, WorkspaceIO.FILENAME).toPath(),
                OLD.replace("\"version\":1", "\"version\":" + (WorkspaceIO.FORMAT_VERSION + 1)),
                StandardCharsets.UTF_8);
        List<String> said = new ArrayList<>();
        ApiClientTopComponent window = loaded(dir, said);
        assertThat((boolean) field(window, "workspaceReadOnly")).isTrue();
        assertThat(said).isEmpty();
    }
}
