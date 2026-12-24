package org.nmox.studio.rack.engine;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.rack.engine.KvasirEndpoint.Refusal;
import org.nmox.studio.rack.engine.KvasirEndpoint.Verdict;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The URL law of KVASIR's own-model provider, case by case. Each refusal
 * has its own test, so a mutant that drops one refusal fails one test by
 * name; no test here opens a socket or resolves a name.
 */
class KvasirEndpointTest {

    private static Refusal refusalOf(String typed) {
        Verdict v = KvasirEndpoint.parse(typed);
        assertThat(v.ok()).as("%s must be refused", typed).isFalse();
        assertThat(v.sentence()).as("a refusal speaks: %s", typed).isNotBlank();
        return v.refusal();
    }

    private static KvasirEndpoint accepted(String typed) {
        Verdict v = KvasirEndpoint.parse(typed);
        assertThat(v.refusal()).as("%s must be accepted", typed).isNull();
        assertThat(v.sentence()).isEmpty();
        return v.endpoint();
    }

    // ---- accepted ----------------------------------------------------------

    @Test
    @DisplayName("https is accepted to any host, and says it is another machine")
    void httpsAnywhere() {
        KvasirEndpoint e = accepted("https://models.example.com/v1");
        assertThat(e.https()).isTrue();
        assertThat(e.onThisMachine()).isFalse();
        assertThat(e.authority()).isEqualTo("models.example.com:443");
        assertThat(e.chatCompletionsUrl()).isEqualTo("https://models.example.com/v1/chat/completions");
        assertThat(accepted("https://10.0.0.7:8443/v1").authority()).isEqualTo("10.0.0.7:8443");
        assertThat(accepted("HTTPS://Models.Example.COM/v1").normalised())
                .as("scheme and host are lower-cased").isEqualTo("https://models.example.com/v1");
    }

    @Test
    @DisplayName("plain http is accepted for every literal loopback form")
    void plainHttpOnThisMachine() {
        for (String ok : List.of(
                "http://localhost:11434/v1", "http://LOCALHOST:11434/v1",
                "http://127.0.0.1:1234/v1", "http://127.8.9.10:8080", "http://127.255.255.255/v1",
                "http://[::1]:8080/v1", "http://[0:0:0:0:0:0:0:1]:8080/v1",
                "http://[0000:0000:0000:0000:0000:0000:0000:0001]/v1",
                "http://[::ffff:127.0.0.1]:8080/v1", "http://[::FFFF:127.0.0.1]:8080/v1")) {
            KvasirEndpoint e = accepted(ok);
            assertThat(e.onThisMachine()).as(ok).isTrue();
            assertThat(e.https()).isFalse();
        }
        assertThat(accepted("http://[::1]:8080/v1").authority()).isEqualTo("[::1]:8080");
        assertThat(accepted("https://localhost:8443/v1").onThisMachine())
                .as("https to this machine is still this machine").isTrue();
    }

    // ---- refused, one law each ---------------------------------------------

    @Test
    @DisplayName("REFUSED: plain http to another machine, and the refusal names the host")
    void plainHttpElsewhereIsRefused() {
        for (String leak : List.of(
                "http://models.example.com/v1", "http://10.0.0.7:11434/v1", "http://192.168.1.20:1234/v1",
                "http://0.0.0.0:11434/v1", "http://128.0.0.1/v1", "http://126.0.0.1/v1",
                "http://[::2]:8080/v1", "http://[fe80::1]:8080/v1", "http://[2001:db8::1]/v1")) {
            assertThat(refusalOf(leak)).as(leak).isEqualTo(Refusal.PLAIN_HTTP_ELSEWHERE);
        }
        Verdict v = KvasirEndpoint.parse("http://Models.Example.com:8080/v1");
        assertThat(v.host()).isEqualTo("models.example.com");
        assertThat(v.sentence()).contains("models.example.com").contains("https://")
                .contains("localhost").contains("127.0.0.1").contains("[::1]");
    }

    @Test
    @DisplayName("THE REFUSAL SAYS ONLY WHAT IS KNOWN: an address that may well BE this machine, written another way, is not called another machine")
    void theRefusalSaysOnlyWhatIsKnown() {
        // measured 2026-12-23: each of these was told "The host … is another
        // machine", which nothing here had established (three of them are
        // this machine by any resolver's reading). What is known is that the
        // address is not WRITTEN in an accepted form
        assertThat(KvasirEndpoint.parse("http://foo.localhost:11434/v1").sentence())
                .isEqualTo("Plain http:// is accepted only for this machine, written as localhost, 127.0.0.1, "
                        + "[::1]. foo.localhost is not one of those, so your code and key could cross the "
                        + "network unencrypted. If the server is on this machine, write its address one of "
                        + "those ways; otherwise use https://.");
        for (String typed : List.of("http://foo.localhost:11434/v1", "http://localhost.:11434/v1",
                "http://[0::1]:11434/v1", "http://[::1%lo0]:11434/v1", "http://0.0.0.0:11434/v1",
                "http://2130706433:11434/v1", "http://192.168.1.20:1234/v1", "http://models.example.com/v1")) {
            Verdict v = KvasirEndpoint.parse(typed);
            assertThat(v.ok()).as(typed).isFalse();
            assertThat(v.sentence()).as(typed).isNotBlank()
                    .doesNotContain("another machine").doesNotContain("would cross");
        }
    }

    @Test
    @DisplayName("REFUSED over plain http: a name or shorthand that only RESOLVES to loopback (no lookup is made)")
    void onlyTheLiteralFormsCount() {
        for (String notLiteral : List.of(
                "http://localhost.:11434/v1",          // a trailing dot is another name
                "http://my.localhost:11434/v1",        // a resolver's convention, not a literal
                "http://localhost.example.com/v1",     // an attacker's subdomain
                "http://127.0.0.1.example.com/v1",     // a name that starts like an address
                "http://[0::1]:8080/v1",               // legal, and not one of the listed forms
                "http://[::ffff:10.0.0.7]:8080/v1")) { // mapped, and not loopback
            assertThat(refusalOf(notLiteral)).as(notLiteral).isEqualTo(Refusal.PLAIN_HTTP_ELSEWHERE);
        }
        // the shorthand a resolver would turn into 127.0.0.1. Whether URI
        // reads each as a host at all is the JDK's business; either way it
        // is refused, and never treated as this machine
        for (String shorthand : List.of(
                "http://127.1:11434/v1", "http://2130706433:11434/v1", "http://0x7f.0.0.1/v1",
                "http://127.0.0.256/v1", "http://127.0.0.1.:11434/v1")) {
            assertThat(refusalOf(shorthand)).as(shorthand)
                    .isIn(Refusal.PLAIN_HTTP_ELSEWHERE, Refusal.UNREADABLE);
        }
        assertThat(KvasirEndpoint.isLoopbackLiteral("localhost")).isTrue();
        assertThat(KvasirEndpoint.isLoopbackLiteral("127.0.0.1")).isTrue();
        assertThat(KvasirEndpoint.isLoopbackLiteral("[::1]")).isTrue();
        assertThat(KvasirEndpoint.isLoopbackLiteral("::1")).as("a v6 literal comes bracketed").isFalse();
        assertThat(KvasirEndpoint.isLoopbackLiteral(null)).isFalse();
        // asked of the check itself, not of parse(): today's URI never hands
        // back a host with an octet above 255 (it reads 127.0.0.256 as no
        // host at all), so through parse() the octet range cannot be seen to
        // matter. The law must not lean on that
        assertThat(KvasirEndpoint.isLoopbackLiteral("127.0.0.256")).isFalse();
        assertThat(KvasirEndpoint.isLoopbackLiteral("127.999.0.1")).isFalse();
        assertThat(KvasirEndpoint.isLoopbackLiteral("[::ffff:127.0.0.256]")).isFalse();
        assertThat(KvasirEndpoint.isLoopbackLiteral("127.255.255.255")).isTrue();
        assertThat(KvasirEndpoint.isLoopbackLiteral("128.0.0.1")).isFalse();
        assertThat(KvasirEndpoint.isLoopbackLiteral("[::ffff:127.0.0.1]")).isTrue();
    }

    @Test
    @DisplayName("REFUSED: a user name or password in the address, on any scheme and any host")
    void userInfoIsRefused() {
        assertThat(refusalOf("http://user:pass@localhost:11434/v1")).isEqualTo(Refusal.USERINFO);
        assertThat(refusalOf("https://user:pass@models.example.com/v1")).isEqualTo(Refusal.USERINFO);
        assertThat(refusalOf("https://token@models.example.com/v1")).isEqualTo(Refusal.USERINFO);
        assertThat(refusalOf("https://sk-secret:@models.example.com/v1")).isEqualTo(Refusal.USERINFO);
        assertThat(refusalOf("https://user:pass@under_score.example.com/v1"))
                .as("asked of the raw authority: URI reports no user info for a host it cannot read")
                .isEqualTo(Refusal.USERINFO);
        assertThat(KvasirEndpoint.parse("https://user:hunter2@models.example.com/v1").sentence())
                .as("the refusal never repeats the secret").doesNotContain("hunter2").doesNotContain("user:");
    }

    @Test
    @DisplayName("REFUSED: a query string")
    void queryIsRefused() {
        assertThat(refusalOf("http://localhost:11434/v1?key=abc")).isEqualTo(Refusal.QUERY);
        assertThat(refusalOf("https://models.example.com/v1?api-version=2")).isEqualTo(Refusal.QUERY);
        assertThat(refusalOf("http://localhost:11434/v1?")).as("an empty query is still a query")
                .isEqualTo(Refusal.QUERY);
    }

    @Test
    @DisplayName("REFUSED: a fragment")
    void fragmentIsRefused() {
        assertThat(refusalOf("http://localhost:11434/v1#top")).isEqualTo(Refusal.FRAGMENT);
        assertThat(refusalOf("https://models.example.com/v1#")).isEqualTo(Refusal.FRAGMENT);
    }

    @Test
    @DisplayName("REFUSED: any scheme but http and https, and no scheme at all")
    void otherSchemesAreRefused() {
        for (String other : List.of(
                "ftp://localhost/v1", "file:///etc/passwd", "ws://localhost:11434/v1",
                "javascript:alert(1)", "localhost:11434/v1", "//localhost:11434/v1",
                "localhost", "127.0.0.1:11434", "/v1", "http:localhost", "https:/models.example.com",
                "htp://localhost:11434/v1")) {
            assertThat(refusalOf(other)).as(other).isEqualTo(Refusal.SCHEME);
        }
        assertThat(KvasirEndpoint.parse("ftp://localhost/v1").sentence())
                .contains("https://").contains("http://");
    }

    @Test
    @DisplayName("REFUSED: a port that is not 1 to 65535")
    void badPortsAreRefused() {
        for (String bad : List.of(
                "http://localhost:0/v1", "http://localhost:65536/v1", "http://localhost:99999/v1",
                "http://localhost:abc/v1", "http://localhost:99999999999/v1", "https://models.example.com:-1/v1")) {
            assertThat(refusalOf(bad)).as(bad).isEqualTo(Refusal.PORT);
        }
        assertThat(accepted("http://localhost:1/v1").port()).isEqualTo(1);
        assertThat(accepted("http://localhost:65535/v1").port()).isEqualTo(65535);
    }

    @Test
    @DisplayName("REFUSED: nothing typed")
    void blankIsRefused() {
        assertThat(refusalOf("")).isEqualTo(Refusal.BLANK);
        assertThat(refusalOf("   ")).isEqualTo(Refusal.BLANK);
        assertThat(refusalOf(null)).isEqualTo(Refusal.BLANK);
        assertThat(KvasirEndpoint.parse("").sentence()).contains(KvasirEndpoint.EXAMPLE);
    }

    @Test
    @DisplayName("REFUSED: text that is not a URL with a host")
    void unreadableIsRefused() {
        for (String junk : List.of(
                "http://", "http:///v1", "https://:8443/v1", "http://my server/v1",
                "http://under_score.example.com/v1", "http://[::1/v1",
                "http://local host:11434", "https://exa mple.com")) {
            assertThat(refusalOf(junk)).as(junk).isEqualTo(Refusal.UNREADABLE);
        }
    }

    @Test
    @DisplayName("every refusal has its own sentence, and no two say the same thing")
    void everyRefusalSpeaksDifferently() {
        Set<String> sentences = new HashSet<>();
        Set<Refusal> seen = EnumSet.noneOf(Refusal.class);
        for (String typed : List.of("", "http://", "ftp://x", "https://u:p@x.example", "https://x.example/?q",
                "https://x.example/#f", "https://x.example:0", "http://x.example")) {
            Verdict v = KvasirEndpoint.parse(typed);
            seen.add(v.refusal());
            sentences.add(v.sentence());
        }
        assertThat(seen).as("the list above reaches every refusal").containsExactlyInAnyOrder(Refusal.values());
        assertThat(sentences).hasSize(Refusal.values().length);
    }

    // ---- the request URL ---------------------------------------------------

    @Test
    @DisplayName("the request URL never doubles /v1 or /chat/completions, whatever the trailing slash")
    void chatCompletionsUrlNeverDoubles() {
        String want = "http://localhost:11434/v1/chat/completions";
        for (String typed : List.of(
                "http://localhost:11434", "http://localhost:11434/", "http://localhost:11434/v1",
                "http://localhost:11434/v1/", "http://localhost:11434/v1///",
                "http://localhost:11434/v1/chat/completions", "http://localhost:11434/v1/chat/completions/",
                "  http://localhost:11434/v1  ")) {
            assertThat(accepted(typed).chatCompletionsUrl()).as(typed).isEqualTo(want);
        }
    }

    @Test
    @DisplayName("a path the user typed is theirs: /chat/completions goes after it and /v1 is not invented")
    void aTypedPathIsKept() {
        assertThat(accepted("https://gateway.example.com/openai").chatCompletionsUrl())
                .isEqualTo("https://gateway.example.com/openai/chat/completions");
        assertThat(accepted("https://openrouter.example/api/v1/").chatCompletionsUrl())
                .isEqualTo("https://openrouter.example/api/v1/chat/completions");
        assertThat(accepted("http://127.0.0.1:8080/chat/completions").chatCompletionsUrl())
                .as("llama.cpp also serves it without /v1; as typed").isEqualTo("http://127.0.0.1:8080/chat/completions");
    }

    @Test
    @DisplayName("the stored form drops the trailing slash and a port that is the scheme's own; the authority always has a port")
    void normalisedForm() {
        assertThat(accepted("http://localhost:11434/v1/").normalised()).isEqualTo("http://localhost:11434/v1");
        assertThat(accepted("https://models.example.com:443/v1").normalised()).isEqualTo("https://models.example.com/v1");
        assertThat(accepted("http://localhost:80").normalised()).isEqualTo("http://localhost");
        assertThat(accepted("http://localhost").authority()).isEqualTo("localhost:80");
        assertThat(accepted("https://models.example.com").authority()).isEqualTo("models.example.com:443");
        assertThat(accepted("http://localhost:11434/v1").toString()).isEqualTo("http://localhost:11434/v1");
        KvasirEndpoint again = accepted(accepted("HTTP://LocalHost:11434/v1//").normalised());
        assertThat(again.normalised()).as("normalising twice changes nothing").isEqualTo("http://localhost:11434/v1");
    }

    @Test
    @DisplayName("THE SCOPE IS SCHEME, HOST AND PORT, ALWAYS ALL THREE: what a consent and a key are bound to tells http from https on the same host and port, and ignores the path and the case typed")
    void theScopeCarriesTheScheme() {
        assertThat(accepted("https://localhost:8443/v1").scope()).isEqualTo("https://localhost:8443");
        assertThat(accepted("http://localhost:8443/v1").scope()).isEqualTo("http://localhost:8443");
        assertThat(accepted("https://localhost:8443/v1").authority())
                .as("the name a sentence uses is the same for both").isEqualTo(accepted("http://localhost:8443").authority());
        assertThat(accepted("https://models.example.com/openai").scope())
                .as("the scheme's own port is written out").isEqualTo("https://models.example.com:443");
        assertThat(accepted("http://localhost").scope()).isEqualTo("http://localhost:80");
        assertThat(accepted("HTTPS://LocalHost:8443/a/b/").scope()).isEqualTo("https://localhost:8443");
    }

    @Test
    @DisplayName("an old host:port value is given the scheme of the address in force when it names that address, and nothing when it names another")
    void anOldScopeIsReadAsTheSchemeInForce() {
        KvasirEndpoint.Verdict https = KvasirEndpoint.parse("https://localhost:8443/v1");
        assertThat(KvasirLocal.withScheme("localhost:8443", https)).isEqualTo("https://localhost:8443");
        assertThat(KvasirLocal.withScheme("localhost:8443", KvasirEndpoint.parse("http://localhost:8443")))
                .isEqualTo("http://localhost:8443");
        assertThat(KvasirLocal.withScheme("localhost:9999", https)).as("another server: not guessed").isEmpty();
        assertThat(KvasirLocal.withScheme("localhost:8443", KvasirEndpoint.parse("not an address"))).isEmpty();
        assertThat(KvasirLocal.withScheme("localhost:8443", null)).isEmpty();
        assertThat(KvasirLocal.withScheme("http://localhost:8443", https))
                .as("a value that has its scheme is left as it is").isEqualTo("http://localhost:8443");
        assertThat(KvasirLocal.withScheme("", https)).isEmpty();
        assertThat(KvasirLocal.withScheme(null, https)).isEmpty();
    }
}
