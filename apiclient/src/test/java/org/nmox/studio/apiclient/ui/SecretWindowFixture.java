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
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import org.nmox.studio.apiclient.api.MemoryKeyring;
import org.nmox.studio.apiclient.api.WorkspaceIO;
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
 * What the secret-variable window tests share: two real in-JVM servers
 * (the request's own host, and ANOTHER host a secret must not reach
 * unasked), the REAL window bound to a temp folder, the in-memory keychain
 * ({@link MemoryKeyring}; no test touches the OS keychain), this person's
 * state in the test's own folder, and stand-ins that record what the
 * window would have put in front of the user: the host question, the
 * notices, the import report.
 */
final class SecretWindowFixture implements AutoCloseable {

    /** What a workspace with a secret variable and no form is written as. */
    private static final int SECRETS = 2;

    static final String MARKER = "MARKER-51c7e0aa-window";

    final HttpServer own;
    final int port;
    /** {@code uri | X-Api-Key | Authorization} of every request the request's own host received. */
    final List<String> seen = Collections.synchronizedList(new ArrayList<>());
    final HttpServer other;
    final int otherPort;
    /** Everything the OTHER host received: its uri, its headers that matter and its body. */
    final List<String> otherSeen = Collections.synchronizedList(new ArrayList<>());

    /** Each host question the window put, in order. */
    final List<SecretHosts.Ask> asked = Collections.synchronizedList(new ArrayList<>());
    /** What the user answers to a host question: true is "Send to host". */
    volatile boolean answer = true;
    /** True when there is nobody to answer it (no display): the question's own answer for that. */
    volatile boolean nobody;
    /** {@code method uri | X-Api-Key | Authorization | body} of every request the request's own host received under {@code /store}. */
    final List<String> stored = Collections.synchronizedList(new ArrayList<>());
    /** {@code title | detail} of each notice about secret variables. */
    final List<String> noticed = Collections.synchronizedList(new ArrayList<>());
    /** {@code title | detail} of the plain-credentials notice. */
    final List<String> said = Collections.synchronizedList(new ArrayList<>());
    /** Each import report's notes. */
    final List<List<String>> reported = Collections.synchronizedList(new ArrayList<>());
    /** Each first question Explain put: its words, and whether Include the Response… was offered. */
    final List<String> explainAsked = Collections.synchronizedList(new ArrayList<>());
    /** What the user answers to it. */
    volatile ExplainResponse.ExplainChoice explainAnswer = ExplainResponse.ExplainChoice.WITHOUT;
    /** Each text the preview showed. */
    final List<String> previewed = Collections.synchronizedList(new ArrayList<>());
    /** What the user answers to the preview: true is Send This. */
    volatile boolean previewAnswer = true;
    /** Everything that was handed to the AI provider's door: what would have left the machine. */
    final List<org.nmox.studio.core.spi.KvasirAsk.Disclosure> explained =
            Collections.synchronizedList(new ArrayList<>());

    private final Path personal;
    private final boolean keyringWas;
    /** Every window {@link #loaded} made: {@link #close} waits for what each still writes. */
    private final List<ApiClientTopComponent> windows = new ArrayList<>();

    SecretWindowFixture(Path personal) throws Exception {
        this.personal = personal;
        own = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        other = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        own.createContext("/", ex -> {
            seen.add(ex.getRequestURI() + " | " + ex.getRequestHeaders().getFirst("X-Api-Key")
                    + " | " + ex.getRequestHeaders().getFirst("Authorization"));
            byte[] body = "{\"ok\":true}".getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "application/json");
            ex.sendResponseHeaders(200, body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });
        // a debug endpoint: sends the request's key straight back
        own.createContext("/echo", ex -> {
            byte[] body = ("{\"you sent\":\"" + ex.getRequestHeaders().getFirst("X-Api-Key") + "\"}")
                    .getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "application/json");
            ex.getResponseHeaders().set("X-Echo", String.valueOf(ex.getRequestHeaders().getFirst("X-Api-Key")));
            ex.sendResponseHeaders(200, body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });
        // every request header, as it arrived
        own.createContext("/headers", ex -> {
            StringBuilder all = new StringBuilder();
            ex.getRequestHeaders().forEach((name, values) -> all.append(name).append(": ")
                    .append(String.join(", ", values)).append('\n'));
            byte[] body = all.toString().getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "text/plain");
            ex.sendResponseHeaders(200, body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });
        other.createContext("/", ex -> {
            otherSeen.add(ex.getRequestURI() + " | " + ex.getRequestHeaders().getFirst("X-Api-Key")
                    + " | " + new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            ex.sendResponseHeaders(200, 2);
            ex.getResponseBody().write("{}".getBytes(StandardCharsets.UTF_8));
            ex.close();
        });
        own.start();
        other.start();
        port = own.getAddress().getPort();
        otherPort = other.getAddress().getPort();
        // a 307 keeps the method and the body: the redirect that carries the most
        own.createContext("/moved", ex -> {
            seen.add(ex.getRequestURI() + " | " + ex.getRequestHeaders().getFirst("X-Api-Key") + " | redirecting");
            ex.getRequestBody().readAllBytes();
            ex.getResponseHeaders().set("Location", "http://127.0.0.1:" + otherPort + "/landed");
            ex.sendResponseHeaders(307, -1);
            ex.close();
        });
        // an honest handler: the query as every framework hands it over, decoded (+ is a space)
        own.createContext("/decoded", ex -> {
            byte[] body = java.net.URLDecoder.decode(ex.getRequestURI().getRawQuery(), StandardCharsets.UTF_8)
                    .getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "text/plain");
            ex.sendResponseHeaders(200, body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });
        // a directory asked for without its slash: a redirect that stays on this origin
        own.createContext("/dir", ex -> {
            seen.add(ex.getRequestURI() + " | " + ex.getRequestHeaders().getFirst("X-Api-Key")
                    + " | " + ex.getRequestHeaders().getFirst("Authorization"));
            if (ex.getRequestURI().getPath().equals("/dir")) {
                ex.getResponseHeaders().set("Location", "/dir/");
                ex.sendResponseHeaders(301, -1);
            } else {
                byte[] body = "{\"ok\":true}".getBytes(StandardCharsets.UTF_8);
                ex.getResponseHeaders().set("Content-Type", "application/json");
                ex.sendResponseHeaders(200, body.length);
                ex.getResponseBody().write(body);
            }
            ex.close();
        });
        // an endpoint that KEEPS what it is sent (a mail API, a paste, a webhook relay): its body is the point
        own.createContext("/store", ex -> {
            stored.add(ex.getRequestMethod() + " " + ex.getRequestURI() + " | "
                    + ex.getRequestHeaders().getFirst("X-Api-Key") + " | "
                    + ex.getRequestHeaders().getFirst("Authorization") + " | "
                    + new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] body = "{\"queued\":true}".getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "application/json");
            ex.sendResponseHeaders(202, body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });
        // a login bounce that writes the key it was sent into where it points
        own.createContext("/bounce", ex -> {
            ex.getResponseHeaders().set("Location", "http://127.0.0.1:" + otherPort + "/login?next="
                    + java.net.URLEncoder.encode(String.valueOf(ex.getRequestHeaders().getFirst("X-Api-Key")),
                            StandardCharsets.UTF_8));
            ex.sendResponseHeaders(302, -1);
            ex.close();
        });
        PersonalState.setBaseForTest(personal);
        org.nmox.studio.apiclient.api.StoredSecrets.ledgerNotices(noticed::add);
        keyringWas = MemoryKeyring.force();
    }

    @Override
    public void close() {
        // Nothing a window started may outlive the test. Its history is
        // written behind a send, and its save waits 800 ms after an edit;
        // where either goes is asked when it is written. So one left over
        // wrote into the folder JUnit was deleting (a CI Mac, 3.23.1), or
        // into the next test's
        try {
            awaitSenders();
        } catch (Exception e) {
            throw new IllegalStateException("a send did not end", e);
        } finally {
            // after the sends: a server stopped while one is being connected
            // can leave it an open connection with nobody behind it, and it
            // then waits out its own 30 s (a CI Windows, 3.23.5)
            own.stop(0);
            other.stop(0);
        }
        for (ApiClientTopComponent window : windows) {
            try {
                onEdt(window, () -> { });
                awaitReaders(); // an export writes a file, a load reads one
                settle(window);
            } catch (Exception e) {
                throw new IllegalStateException("what the window started did not end", e);
            }
        }
        PersonalState.setBaseForTest(null);
        org.nmox.studio.apiclient.api.StoredSecrets.ledgerNotices(null);
        MemoryKeyring.restore(keyringWas);
    }

    /** The request's own origin, as the question and the ledger spell it. */
    String host() {
        return "http://127.0.0.1:" + port;
    }

    String otherHost() {
        return "http://127.0.0.1:" + otherPort;
    }

    /** Presses Explain… and waits for the event thread: what it handed over is in {@link #explained}. */
    void explain(ApiClientTopComponent window) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            try {
                call(window, "explainResponse");
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
    }

    // ---- the workspace ----

    /** A workspace file with one request that names a secret in its URL and a header. */
    Environment workspaceOnDisk(File dir, String path) throws Exception {
        return workspaceOnDisk(dir, path, SECRETS);
    }

    /** ... written as {@code version}: one above this build's makes the window bind it read-only. */
    Environment workspaceOnDisk(File dir, String path, int version) throws Exception {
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
        if (version != SECRETS) {
            Path file = file(dir);
            String json = Files.readString(file, StandardCharsets.UTF_8);
            String stamped = json.replaceFirst("\"version\"\\s*:\\s*" + SECRETS,
                    "\"version\": " + version);
            assertThat(stamped).as("the fixture restamped the version").isNotEqualTo(json);
            Files.writeString(file, stamped, StandardCharsets.UTF_8);
        }
        return e;
    }

    static Path file(File dir) {
        return new File(dir, WorkspaceIO.FILENAME).toPath();
    }

    // ---- the window ----

    static Object field(Object target, String name) throws Exception {
        Field f = ApiClientTopComponent.class.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(target);
    }

    static void call(Object target, String name) throws Exception {
        Method m = ApiClientTopComponent.class.getDeclaredMethod(name);
        m.setAccessible(true);
        m.invoke(target);
    }

    static Workspace workspace(ApiClientTopComponent window) throws Exception {
        return (Workspace) field(window, "workspace");
    }

    /** The window looks a request's token up on a lane with two places: both are taken at once, so neither is at work. */
    private static void lookUpsEnded() {
        if (org.nmox.studio.apiclient.api.RecordingKeyring.beforeRead != null) {
            return; // the test itself holds the keychain, and with it a look-up
        }
        java.util.concurrent.CyclicBarrier both = new java.util.concurrent.CyclicBarrier(2);
        Runnable place = () -> {
            try {
                both.await(30, TimeUnit.SECONDS);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        };
        RequestProcessor.Task one = ApiClientTopComponent.RP.post(place);
        ApiClientTopComponent.RP.post(place).waitFinished();
        one.waitFinished();
    }

    private static void flushSaveLane() throws Exception {
        ((SaveLane) field(null, "SAVES")).flush(10, TimeUnit.SECONDS);
    }

    /**
     * Returns when no send is under way, one the window has forgotten (a
     * dropped run's) included: the window's four senders are met all at
     * once, so each has ended what it was doing.
     */
    private static void awaitSenders() throws Exception {
        int senders = 4;
        java.util.concurrent.CountDownLatch met = new java.util.concurrent.CountDownLatch(senders);
        for (int i = 0; i < senders; i++) {
            ((RequestProcessor) field(null, "SEND_RP")).post(() -> {
                met.countDown();
                try {
                    met.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
        }
        assertThat(met.await(10, TimeUnit.SECONDS)).as("every sender is free").isTrue();
    }

    /** The window bound to {@code dir} and loaded, with this fixture answering for the user. */
    ApiClientTopComponent loaded(File dir) throws Exception {
        String home = System.getProperty("user.home");
        System.setProperty("user.home", dir.getAbsolutePath());
        try {
            ApiClientTopComponent[] made = new ApiClientTopComponent[1];
            SwingUtilities.invokeAndWait(() -> {
                made[0] = new ApiClientTopComponent();
                made[0].credentialsNotice = (title, detail) -> said.add(title + " | " + detail);
                made[0].secretNotice = (title, detail) -> noticed.add(title + " | " + detail);
                made[0].reportDialog = (summary, notes) -> reported.add(List.copyOf(notes));
                made[0].hostQuestion = ask -> {
                    asked.add(ask);
                    return nobody ? SecretHosts.Answer.NOBODY
                            : answer ? SecretHosts.Answer.SEND : SecretHosts.Answer.DONT;
                };
                made[0].explainQuestion = (text, mayInclude) -> {
                    explainAsked.add(text + " | include offered: " + mayInclude);
                    return explainAnswer;
                };
                made[0].explainPreview = text -> {
                    previewed.add(text);
                    return previewAnswer;
                };
                made[0].explainer = () -> disclosure -> {
                    explained.add(disclosure);
                    return true;
                };
                try {
                    call(made[0], "loadWorkspace");
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
            windows.add(made[0]);
            settle(made[0]);
            return made[0];
        } finally {
            System.setProperty("user.home", home);
        }
    }

    /** Runs {@code body} on the event thread; the debounce is stopped so only what the body asked for is written. */
    void onEdt(ApiClientTopComponent window, Runnable body) throws Exception {
        SwingUtilities.invokeAndWait(body);
        SwingUtilities.invokeAndWait(() -> {
            try {
                ((Timer) field(window, "saveDebounce")).stop();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
    }

    /**
     * Returns when nothing the window started is still under way: the
     * keychain lane (which waits for its own file write), the save lane,
     * and whatever either handed back to the event thread.
     */
    void settle(ApiClientTopComponent window) throws Exception {
        for (int round = 0; round < 3; round++) {
            window.awaitSecrets();
            lookUpsEnded();
            SwingUtilities.invokeAndWait(() -> { });
            flushSaveLane();
            SwingUtilities.invokeAndWait(() -> { });
        }
    }

    /** The ordinary save: the debounce's, asked for now. */
    void save(ApiClientTopComponent window) throws Exception {
        onEdt(window, () -> {
            try {
                call(window, "save");
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
        });
        settle(window);
    }

    /** Presses Send and waits for the worker and the EDT delivery behind it. */
    void send(ApiClientTopComponent window) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            try {
                call(window, "send");
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        RequestProcessor.Task task = (RequestProcessor.Task) field(window, "inFlight");
        assertThat(task.waitFinished(45_000)).as("the send finished").isTrue();
        SwingUtilities.invokeAndWait(() -> { });
        settle(window);
    }

    /**
     * Returns when every read the window has begun has ended: its two
     * readers are met at once. May be called on the event thread, where what
     * a read hands back then still waits its turn.
     */
    static void awaitReaders() {
        int readers = 2;
        java.util.concurrent.CountDownLatch met = new java.util.concurrent.CountDownLatch(readers);
        try {
            for (int i = 0; i < readers; i++) {
                ((RequestProcessor) field(null, "RP")).post(() -> {
                    met.countDown();
                    try {
                        met.await(10, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                });
            }
            assertThat(met.await(10, TimeUnit.SECONDS)).as("every reader is free").isTrue();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Waits, briefly, for something a background task of the window's own
     * pool does (a duplicate's token copy, the line under the Auth field):
     * that pool has no lane to drain. The condition is the task's RESULT,
     * and the caller asserts it again afterwards.
     *
     * <p>It is read from this thread, so it can hold half way through the
     * event that brings it about. That event is over when this returns: a
     * test went on when the other project was there and the run not yet
     * dropped, and the cancel then met the send the test had let go.
     */
    void await(String what, java.util.concurrent.Callable<Boolean> done) throws Exception {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!done.call()) {
            assertThat(System.nanoTime()).as("still waiting for: %s", what).isLessThan(until);
            Thread.sleep(10);
            SwingUtilities.invokeAndWait(() -> { });
        }
        SwingUtilities.invokeAndWait(() -> { });
    }

    /** The first request of the first collection: the fixture's one. */
    static Request first(ApiClientTopComponent window) throws Exception {
        return workspace(window).collections.get(0).requests.get(0);
    }

    static String strip(ApiClientTopComponent window) throws Exception {
        return ((JLabel) field(window, "statusLabel")).getText();
    }

    /** Every byte under a folder, as text: what a commit, a backup or a support bundle would carry. */
    static String everythingUnder(Path root) throws Exception {
        StringBuilder all = new StringBuilder();
        try (Stream<Path> walk = Files.walk(root)) {
            for (Path p : (Iterable<Path>) walk.filter(Files::isRegularFile)::iterator) {
                all.append(p.getFileName()).append('\n')
                        .append(new String(Files.readAllBytes(p), StandardCharsets.UTF_8)).append('\n');
            }
        }
        return all.toString();
    }

    Path personal() {
        return personal;
    }
}
