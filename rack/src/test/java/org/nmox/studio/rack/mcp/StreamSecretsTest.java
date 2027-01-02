package org.nmox.studio.rack.mcp;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeout;

/** A run's output is sent line by line, and a credential lies across lines (3.24.28). */
class StreamSecretsTest {

    private final StreamSecrets secrets = new StreamSecrets();

    private List<String> told(boolean err, String... lines) {
        List<String> out = new ArrayList<>();
        for (String line : lines) {
            out.add(secrets.heard("VERITAS", line, err).get());
        }
        return out;
    }

    @Test
    @DisplayName("a key in a command and in a line is taken out, and an ordinary line is told as it was printed")
    void inOneLine() {
        assertThat(told(false, "$ deploy --token abcd1234efgh", "listening on http://localhost:5173/",
                "API_KEY=hunter2-secret", "3 tests passed"))
                .containsExactly("$ deploy [redacted]", "listening on http://localhost:5173/", "[redacted]", "3 tests passed");
    }

    /** Another run: each reads its output on a thread of its own. */
    private List<String> toldByAnotherRun(String... lines) {
        return java.util.concurrent.CompletableFuture.supplyAsync(() -> told(false, lines),
                run -> org.nmox.studio.core.util.Threads.daemon(run, "another run").start()).join();
    }

    @Test
    @DisplayName("a value on the line after its name is taken out, also over empty lines, and only on its own stream")
    void onTheNextLine() {
        assertThat(told(false, "password:")).containsExactly("password:");
        assertThat(told(true, "hunter2-other")).containsExactly("hunter2-other");
        assertThat(toldByAnotherRun("hunter2-third")).as("another run of the same name").containsExactly("hunter2-third");
        assertThat(told(false, "hunter2-secret", "ready")).containsExactly("[redacted]", "ready");
        assertThat(told(false, "\"token\"", ":", "", "  \"hunter2-secret\",", "ready"))
                .containsExactly("\"token\"", ":", "", "[redacted],", "ready");
        assertThat(told(false, "x".repeat(5_000) + " password:", "hunter2-secret").getLast())
                .as("the end of a long line is what counts").isEqualTo("[redacted]");
    }

    @Test
    @DisplayName("each cookie of a list over many lines is taken out, and the list ends where it is closed")
    void aListOfCookies() {
        List<String> out = told(false, "  'set-cookie': [", "    'sid=hunter2-a; Path=/',", "    'csrf=hunter2-b',", "    'x=hunter2-c'",
                "  ],", "  'content-length': 12");
        assertThat(String.join("\n", out)).doesNotContain("hunter2").endsWith("  'content-length': 12");
        List<String> open = new ArrayList<>(told(false, "cookie: ["));
        for (int i = 0; i < 300; i++) {
            open.addAll(told(false, "a line of the run that came after " + i));
        }
        assertThat(open).as("a list nobody closes ends by itself").endsWith("a line of the run that came after 299");
    }

    @Test
    @DisplayName("nothing of a private key is told from its first line to its last, and the run is heard again after it")
    void aPrivateKey() {
        List<String> out = new ArrayList<>(told(false, "here: -----BEGIN RSA PRIVATE KEY-----"));
        for (int i = 0; i < 180; i++) {
            out.addAll(told(false, "MIIEpAIBAAKCAQEA" + i));
            assertThat(told(true, "warning " + i)).as("the other stream goes on").containsExactly("warning " + i);
        }
        out.addAll(told(false, "-----END RSA PRIVATE KEY-----"));
        assertThat(String.join("", out).replace("[redacted]", "")).isEqualTo("here: ");
        assertThat(told(false, "done")).containsExactly("done");
    }

    @Test
    @DisplayName("two keys with no line break between them are both taken out")
    void twoKeys() {
        List<String> out = told(false, "-----BEGIN PRIVATE KEY-----", "MIIEfirst", "-----END PRIVATE KEY----------BEGIN PRIVATE KEY-----",
                "MIIEsecond", "-----END PRIVATE KEY-----", "ready");
        assertThat(String.join("", out)).doesNotContain("MIIE").endsWith("ready");
    }

    @Test
    @DisplayName("another run of the same name that ends does not end the silence, nor is it silenced")
    void anotherRunEnds() {
        told(false, "-----BEGIN PRIVATE KEY-----");
        assertThat(toldByAnotherRun("next run", "[exit 143] stopped")).containsExactly("next run", "[exit 143] stopped");
        assertThat(told(false, "MIIEsecret")).containsExactly("[redacted]");
    }

    @Test
    @DisplayName("a key that begins and never ends silences its run for a bounded time")
    void aKeyWithoutAnEnd() {
        List<String> after = new ArrayList<>(told(false, "-----BEGIN PRIVATE KEY-----"));
        for (int i = 0; i < 300; i++) {
            after.addAll(told(false, "line " + i));
        }
        assertThat(after).startsWith("[redacted]", "[redacted]").endsWith("line 299");
    }

    @Test
    @DisplayName("a hundred runs at a time do not make a key forgotten")
    void manyRuns() {
        told(false, "-----BEGIN PRIVATE KEY-----");
        for (int i = 0; i < 100; i++) {
            secrets.heard("device " + i, "hello", false);
        }
        assertThat(told(false, "MIIEsecret")).containsExactly("[redacted]");
    }

    @Test
    @DisplayName("a key that begins and ends in one line leaves the next line alone")
    void aKeyInOneLine() {
        assertThat(told(false, "KEY -----BEGIN PRIVATE KEY-----abc-----END PRIVATE KEY----- set", "next"))
                .containsExactly("KEY [redacted] set", "next");
    }

    @Test
    @DisplayName("the longest line the pump hands on is read in time, and a run of them")
    void inTime() {
        String longest = "a".repeat(200_000);
        assertTimeout(Duration.ofSeconds(5), () -> {
            for (int i = 0; i < 5; i++) {
                told(false, longest);
            }
        });
    }
}
