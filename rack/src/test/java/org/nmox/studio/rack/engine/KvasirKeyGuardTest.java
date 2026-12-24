package org.nmox.studio.rack.engine;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.rack.engine.KvasirClient.CodeQuestion;
import org.nmox.studio.rack.engine.KvasirClient.Turn;
import org.nmox.studio.rack.engine.KvasirProvider.Depth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * A key the JDK will not put in a header never reaches a log, a balloon or
 * a sentence.
 *
 * <p>Measured on 2026-12-23: a key with a zero-width space in it (pasted
 * from a web page, invisible in a password field) made
 * {@code HttpRequest.Builder.header} throw
 * {@code IllegalArgumentException: invalid header value: "Bearer <the key>"}.
 * The engines catch {@code IOException} only, so it went to the uncaught
 * handler: {@code messages.log} and the exception balloon carried the key.
 * Test Connection swallowed it and said the server "answered, but not the
 * way an OpenAI-compatible chat endpoint does" about a server that had
 * been sent nothing. The same shape was there for the three hosted
 * providers.
 *
 * <p>A hosted provider's real address is given ONLY keys the JDK itself
 * refuses, so that even with the guard broken no request could leave this
 * machine. The one hosted case with a key the JDK would send is aimed at
 * this test's own loopback server.
 */
class KvasirKeyGuardTest {

    /** Zero-width space in the middle: what a copy from a web page leaves. */
    private static final String INVISIBLE = "sk-SECRET\u200BKEY";
    private static final String SENTENCE = "The key holds a character an HTTP header cannot carry: "
            + "a space in the middle, or one that is not plain ASCII (often invisible, pasted from a web page). "
            + "Type or paste the key again.";

    private HttpServer server;
    private final List<String> auths = new CopyOnWriteArrayList<>();
    private final List<String> logged = new CopyOnWriteArrayList<>();
    private Handler handler;
    private Level rootLevelBefore;

    @BeforeEach
    void start() throws IOException {
        KvasirProvider.resetForTest();
        server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        server.createContext("/", exchange -> {
            exchange.getRequestBody().readAllBytes();
            auths.add(String.valueOf(exchange.getRequestHeaders().getFirst("Authorization")));
            byte[] out = "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"OK\"}}]}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, out.length);
            exchange.getResponseBody().write(out);
            exchange.close();
        });
        server.start();
        // everything any logger says while a test runs, with whatever it carries
        handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                StringBuilder all = new StringBuilder(String.valueOf(record.getMessage()));
                if (record.getParameters() != null) {
                    for (Object p : record.getParameters()) {
                        all.append(' ').append(p);
                    }
                }
                for (Throwable t = record.getThrown(); t != null; t = t.getCause()) {
                    all.append(' ').append(t);
                }
                logged.add(all.toString());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        handler.setLevel(Level.ALL);
        Logger root = Logger.getLogger("");
        rootLevelBefore = root.getLevel();
        root.setLevel(Level.ALL);
        root.addHandler(handler);
    }

    @AfterEach
    void stop() {
        Logger root = Logger.getLogger("");
        root.removeHandler(handler);
        root.setLevel(rootLevelBefore);
        server.stop(0);
        KvasirProvider.resetForTest();
    }

    private String base() {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
    }

    private void nothingHeldTheKey(String... texts) {
        for (String text : texts) {
            assertThat(text).doesNotContain("sk-SECRET").doesNotContain("\u200B").doesNotContain("Bearer");
        }
        assertThat(logged).as("no log record holds the key, in its message, its parameters or its exception")
                .noneMatch(line -> line.contains("sk-SECRET") || line.contains("invalid header value"));
    }

    @Test
    @DisplayName("the guard itself: visible ASCII only, edges trimmed, blank is 'no key', and the sentence never repeats the key")
    void theGuard() {
        assertThat(KvasirLocal.keyRefusal(null)).isEmpty();
        assertThat(KvasirLocal.keyRefusal(new char[0])).isEmpty();
        assertThat(KvasirLocal.keyRefusal("sk-plain_KEY.123~".toCharArray())).isEmpty();
        assertThat(KvasirLocal.sendableKey("  sk-edges\r\n".toCharArray())).isEqualTo("sk-edges");
        assertThat(KvasirLocal.sendableKey(null)).isEmpty();
        assertThat(KvasirLocal.sendableKey("\tsk-edges\u0000".toCharArray()))
                .as("the edges are trimmed the way String.trim does it").isEqualTo("sk-edges");
        for (String bad : List.of(INVISIBLE, "sk two", "sk\ttab", "sk\u00E9", "sk\u0000nul", "sk\u007F", "sk\uFEFFbom",
                "\u200Bsk-leading")) {
            assertThat(KvasirLocal.keyRefusal(bad.toCharArray())).as(bad.replace("\u200B", "<U+200B>"))
                    .contains(SENTENCE);
            assertThat(KvasirLocal.sendableKey(bad.toCharArray())).isNull();
        }
        assertThat(SENTENCE).doesNotContain("sk-");
    }

    @Test
    @DisplayName("A SEND with an unsendable key to the user's own server: our sentence, nothing sent, and no log record holds the key")
    void anUnsendableKeyIsNeverSentOrLogged() {
        assertThat(KvasirLocal.save(base(), "m", "")).isEmpty();
        KvasirClient client = new KvasirClient(KvasirClient.httpTransport(), () -> KvasirProvider.LOCAL);
        List<Turn> question = List.of(new Turn("user", "why?"));

        for (String bad : List.of(INVISIBLE, "sk-SECRET KEY")) {
            assertThat(client.setupRefusal(bad.toCharArray())).contains(SENTENCE);
            assertThatThrownBy(() -> client.converse(question, "m", bad.toCharArray()))
                    .isInstanceOf(IOException.class).hasMessage(SENTENCE).hasNoCause();
        }
        assertThat(auths).as("the server was sent nothing, least of all half a key").isEmpty();
        nothingHeldTheKey(SENTENCE);
    }

    @Test
    @DisplayName("the same guard for Claude, ChatGPT and Gemini: an unsendable key is refused in our words before any request exists")
    void theHostedProvidersAreGuardedToo() {
        for (KvasirProvider hosted : List.of(KvasirProvider.ANTHROPIC, KvasirProvider.OPENAI, KvasirProvider.GOOGLE)) {
            KvasirClient client = new KvasirClient(KvasirClient.httpTransport(), () -> hosted);
            assertThat(client.setupRefusal(INVISIBLE.toCharArray())).as(hosted.name()).contains(SENTENCE);
            // INVISIBLE only: the JDK refuses it too, so nothing can be sent whatever this code does
            assertThatThrownBy(() -> client.converse(List.of(new Turn("user", "why?")),
                    hosted.model(Depth.FAST), INVISIBLE.toCharArray()))
                    .as(hosted.name()).isInstanceOf(IOException.class).hasMessage(SENTENCE).hasNoCause();
            // and a key the JDK WOULD send (a space inside it), through the same
            // hosted post but aimed at this test's own loopback server, so that
            // with the guard broken the header lands here and nowhere else
            assertThatThrownBy(() -> KvasirClient.httpTransport().post(hosted, base() + "/chat", "{}",
                    "sk-SECRET KEY".toCharArray()))
                    .as(hosted.name()).isInstanceOf(IOException.class).hasMessage(SENTENCE).hasNoCause();
            // and a key of nothing but spaces, which trims to an empty header
            // value: refused as "no key", again aimed only at this test's server
            assertThatThrownBy(() -> KvasirClient.httpTransport().post(hosted, base() + "/chat", "{}",
                    "   ".toCharArray()))
                    .as(hosted.name()).isInstanceOf(IOException.class)
                    .hasMessageStartingWith("No API key for " + hosted.label() + ".").hasNoCause();
            assertThat(auths).as("%s: nothing was sent", hosted.name()).isEmpty();
        }
        nothingHeldTheKey(SENTENCE);
    }

    @Test
    @DisplayName("the engines say it as a refusal, not as a crash: Ask returns the sentence and never throws")
    void theEngineRefusesInWords() {
        assertThat(KvasirLocal.save(base(), "m", "")).isEmpty();
        KvasirClient client = new KvasirClient(KvasirClient.httpTransport(), () -> KvasirProvider.LOCAL);
        AskKvasirEngine engine = new AskKvasirEngine(client, INVISIBLE::toCharArray, convo -> true);
        AskKvasirEngine.Result result = engine.converse(
                new KvasirConversation(new CodeQuestion("A.java", "text/x-java", "int a;", "why?")), "why?", "m");
        assertThat(result.status()).isEqualTo(AskKvasirEngine.Status.NO_KEY);
        assertThat(result.text()).isEqualTo(SENTENCE);
        assertThat(auths).isEmpty();
        nothingHeldTheKey(result.text());
    }

    @Test
    @DisplayName("TEST CONNECTION says the key is the problem (it used to blame the server's answer, having sent nothing)")
    void testConnectionNamesTheKey() {
        // the second key is one the JDK would SEND (it allows a space inside a
        // header value): only our own guard stands between it and the wire,
        // and the wire here is this test's own loopback server
        for (String bad : List.of(INVISIBLE, "sk-SECRET KEY")) {
            KvasirClient.LocalProbe probe = KvasirClient.testLocal(base(), "m", bad.toCharArray());
            assertThat(probe.ok()).as(bad).isFalse();
            assertThat(probe.sentence()).isEqualTo(SENTENCE);
            assertThat(auths).as("nothing was sent, with or without a header").isEmpty();
            nothingHeldTheKey(probe.sentence());
        }
    }

    @Test
    @DisplayName("a key with a stray space or line end around it is sent trimmed, as the key")
    void edgesAreTrimmed() throws IOException {
        assertThat(KvasirLocal.save(base(), "m", "")).isEmpty();
        KvasirClient client = new KvasirClient(KvasirClient.httpTransport(), () -> KvasirProvider.LOCAL);
        assertThat(client.converse(List.of(new Turn("user", "why?")), "m", "  sk-pasted\n".toCharArray()))
                .isEqualTo("OK");
        assertThat(auths).containsExactly("Bearer sk-pasted");
    }

    @Test
    @DisplayName("THE LAST LINE: if a header value still reaches the JDK and it objects, what comes out is our sentence, not its message")
    void theJdksOwnRefusalNeverSurfaces() {
        assertThatThrownBy(() -> KvasirClient.request("http://127.0.0.1:9/v1/chat/completions", "{}",
                Map.of("Authorization", "Bearer " + INVISIBLE), 5))
                .isInstanceOf(IOException.class).hasMessage(SENTENCE).hasNoCause();
        nothingHeldTheKey(SENTENCE);
    }
}
