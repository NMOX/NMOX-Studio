package org.nmox.studio.apiclient.api;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.core.util.PersonalState;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * This machine's record of a workspace's secret variables: which names it
 * holds a value for and which hosts each has been sent to. Personal state,
 * never the shared file; names and hosts, never a value.
 */
class SecretLedgerTest {

    @TempDir
    Path personal;
    @TempDir
    File dir;

    @BeforeEach
    void isolate() {
        PersonalState.setBaseForTest(personal);
    }

    @AfterEach
    void restore() {
        PersonalState.setBaseForTest(null);
    }

    /** A yes for the secret as a credential: the place most of these tests are not about. */
    private static void allow(File dir, String environmentId, String name, String origin) {
        SecretLedger.allow(dir, environmentId, name, origin, java.util.EnumSet.of(SecretLedger.Place.CREDENTIAL));
    }

    // ---- the origin ----

    @Test
    @DisplayName("originOf: scheme://host:port, lower-cased, with the scheme's own port written out")
    void originOfNormalises() {
        assertThat(SecretLedger.originOf("https://API.Example.com/v1/pets?k=1")).isEqualTo("https://api.example.com:443");
        assertThat(SecretLedger.originOf("https://api.example.com:443/")).isEqualTo("https://api.example.com:443");
        assertThat(SecretLedger.originOf("HTTP://api.example.com")).isEqualTo("http://api.example.com:80");
        assertThat(SecretLedger.originOf("http://api.example.com:8080/x")).isEqualTo("http://api.example.com:8080");
        assertThat(SecretLedger.originOf("  http://127.0.0.1:3000/x ")).isEqualTo("http://127.0.0.1:3000");
        assertThat(SecretLedger.originOf("wss://Stream.example.com/feed")).isEqualTo("wss://stream.example.com:443");
        assertThat(SecretLedger.originOf("https://user:pw@api.example.com/x")).as("userinfo is not the host")
                .isEqualTo("https://api.example.com:443");
        assertThat(SecretLedger.originOf("http://[::1]:8080/x")).isEqualTo("http://[::1]:8080");
    }

    @Test
    @DisplayName("originOf: no scheme or no host is null, never a guess")
    void originOfNothing() {
        assertThat(SecretLedger.originOf(null)).isNull();
        assertThat(SecretLedger.originOf("")).isNull();
        assertThat(SecretLedger.originOf("/relative/path?k=1")).isNull();
        assertThat(SecretLedger.originOf("//api.example.com/x")).as("no scheme: nothing says how it would travel").isNull();
        assertThat(SecretLedger.originOf("not a url at all")).isNull();
        assertThat(SecretLedger.originOf("https:///nohost")).isNull();
        assertThat(SecretLedger.originOf("{{base_url}}/pets")).as("an unresolved variable").isNull();
    }

    @Test
    @DisplayName("the key is the origin: the same host over http is not the place a yes to https was given for")
    void theSchemeIsPartOfTheKey() {
        // the review's pair: one key under host:port, so cleartext went unasked after an https yes
        assertThat(SecretLedger.originOf("http://api.example.com:443/x"))
                .isNotEqualTo(SecretLedger.originOf("https://api.example.com/x"));
        assertThat(SecretLedger.originOf("http://127.0.0.1:3000/")).isNotEqualTo(SecretLedger.originOf("http://127.0.0.1:3001/"));
        assertThat(SecretLedger.originOf("http://example.com/")).isNotEqualTo(SecretLedger.originOf("https://example.com/"));
        assertThat(SecretLedger.originOf("https://example.com/a/b?c=d")).as("the path is not part of it")
                .isEqualTo(SecretLedger.originOf("https://example.com/z"));

        SecretLedger.define(dir, "e", "k");
        allow(dir,"e", "k", SecretLedger.originOf("https://api.example.com/x"));
        assertThat(SecretLedger.hosts(dir, "e", "k"))
                .doesNotContain(SecretLedger.originOf("http://api.example.com:443/x"));
    }

    @Test
    @DisplayName("cleartext off this machine: plain http to anything but a loopback name or address")
    void cleartextOffLoopback() {
        assertThat(SecretLedger.cleartextOffLoopback("http://api.example.com:80")).isTrue();
        assertThat(SecretLedger.cleartextOffLoopback("http://192.168.1.20:8080")).isTrue();
        assertThat(SecretLedger.cleartextOffLoopback("ws://stream.example.com:80")).isTrue();
        assertThat(SecretLedger.cleartextOffLoopback("http://localhost.example.com:80")).as("not a loopback name").isTrue();
        assertThat(SecretLedger.cleartextOffLoopback("http://127.0.0.1.example.com:80")).isTrue();
        assertThat(SecretLedger.cleartextOffLoopback("https://api.example.com:443")).isFalse();
        assertThat(SecretLedger.cleartextOffLoopback("http://localhost:3000")).isFalse();
        assertThat(SecretLedger.cleartextOffLoopback("http://app.localhost:3000")).isFalse();
        assertThat(SecretLedger.cleartextOffLoopback("http://127.0.0.1:3000")).isFalse();
        assertThat(SecretLedger.cleartextOffLoopback("http://127.8.9.10:80")).isFalse();
        assertThat(SecretLedger.cleartextOffLoopback("http://[::1]:8080")).isFalse();
        assertThat(SecretLedger.cleartextOffLoopback(null)).isFalse();
    }

    // ---- what is remembered ----

    @Test
    @DisplayName("a host is remembered only for a secret this machine holds, per environment and per name")
    void allowIsForDefinedNamesOnly() {
        allow(dir,"env-1", "api_key", "https://api.example.com:443");
        assertThat(SecretLedger.hosts(dir, "env-1", "api_key")).as("not defined: nothing to remember it for").isEmpty();
        assertThat(SecretLedger.defined(dir, "env-1")).isEmpty();

        SecretLedger.define(dir, "env-1", "api_key");
        SecretLedger.define(dir, "env-2", "api_key");
        allow(dir,"env-1", "api_key", "https://api.example.com:443");
        allow(dir,"env-1", "api_key", "https://api.example.com:443");
        allow(dir,"env-1", "api_key", null);

        assertThat(SecretLedger.hosts(dir, "env-1", "api_key")).containsExactly("https://api.example.com:443");
        assertThat(SecretLedger.hosts(dir, "env-2", "api_key")).as("another environment's secret has been nowhere")
                .isEmpty();
        assertThat(SecretLedger.hosts(dir, "env-1", "token")).isEmpty();
    }

    @Test
    @DisplayName("the host list is bounded: the newest thirty-two are kept, and an older one is asked about again")
    void theHostListIsBounded() {
        SecretLedger.define(dir, "e", "k");
        for (int i = 0; i < SecretLedger.MAX_HOSTS + 5; i++) {
            allow(dir,"e", "k", "https://h" + i + ".example.com:443");
        }
        List<String> hosts = SecretLedger.hosts(dir, "e", "k");
        assertThat(hosts).hasSize(SecretLedger.MAX_HOSTS).hasSize(32)
                .doesNotContain("https://h0.example.com:443", "https://h4.example.com:443")
                .startsWith("https://h5.example.com:443").endsWith("https://h36.example.com:443");
        // a host used again moves to the newest end instead of being dropped next
        allow(dir,"e", "k", "https://h5.example.com:443");
        assertThat(SecretLedger.hosts(dir, "e", "k")).hasSize(32).endsWith("https://h5.example.com:443");
    }

    @Test
    @DisplayName("a retyped value keeps where the secret has been; forgetting the name forgets it; a rename carries it")
    void defineForgetCopy() {
        SecretLedger.define(dir, "e", "k");
        allow(dir,"e", "k", "https://a.example.com:443");
        SecretLedger.define(dir, "e", "k");
        assertThat(SecretLedger.hosts(dir, "e", "k")).containsExactly("https://a.example.com:443");

        SecretLedger.copy(dir, "e", "k", "renamed");
        assertThat(SecretLedger.hosts(dir, "e", "renamed")).containsExactly("https://a.example.com:443");
        assertThat(SecretLedger.defined(dir, "e")).containsExactlyInAnyOrder("k", "renamed");

        SecretLedger.forget(dir, "e", "k");
        assertThat(SecretLedger.defined(dir, "e")).containsExactly("renamed");
        assertThat(SecretLedger.hosts(dir, "e", "k")).isEmpty();
        SecretLedger.forget(dir, "e", "renamed");
        assertThat(SecretLedger.defined(dir, "e")).isEmpty();
    }

    // ---- a name the file stops listing ----

    @Test
    @DisplayName("reconcile: unlisted is marked gone, listed again is kept, thirty days gone is handed back and forgotten")
    void reconcileRetiresWhatStaysGone() {
        SecretLedger.define(dir, "e", "kept");
        SecretLedger.define(dir, "e", "leaves");
        SecretLedger.define(dir, "other-env", "x");
        long day = 24L * 60 * 60 * 1000;

        assertThat(SecretLedger.reconcile(dir, Map.of("e", Set.of("kept")), 1_000)).isEmpty();
        assertThat(SecretLedger.defined(dir, "e")).as("gone is not forgotten").contains("leaves");
        assertThat(SecretLedger.reconcile(dir, Map.of("e", Set.of("kept")), 1_000 + 30 * day - 1))
                .as("one millisecond short of thirty days").isEmpty();

        Map<String, List<String>> expired = SecretLedger.reconcile(dir, Map.of("e", Set.of("kept")), 1_000 + 30 * day);

        assertThat(expired).containsOnlyKeys("e", "other-env");
        assertThat(expired.get("e")).containsExactly("leaves");
        assertThat(expired.get("other-env")).as("an environment the file no longer has at all").containsExactly("x");
        assertThat(SecretLedger.defined(dir, "e")).containsExactly("kept");
        assertThat(SecretLedger.defined(dir, "other-env")).isEmpty();
    }

    @Test
    @DisplayName("reconcile: a name listed again before its time starts a fresh clock the next time it goes")
    void listedAgainStartsOver() {
        SecretLedger.define(dir, "e", "k");
        long day = 24L * 60 * 60 * 1000;
        SecretLedger.reconcile(dir, Map.of(), 0);                         // gone at day 0
        SecretLedger.reconcile(dir, Map.of("e", Set.of("k")), 29 * day);  // back at day 29
        SecretLedger.reconcile(dir, Map.of(), 31 * day);                  // gone again at day 31
        assertThat(SecretLedger.reconcile(dir, Map.of(), 60 * day)).as("29 days into its second absence").isEmpty();
        assertThat(SecretLedger.reconcile(dir, Map.of(), 61 * day).get("e")).containsExactly("k");
    }

    // ---- the document ----

    @Test
    @DisplayName("the ledger is one small document in personal state: names and hosts, nothing in the project folder")
    void whereItIsKept() throws Exception {
        SecretLedger.define(dir, "e", "api_key");
        allow(dir,"e", "api_key", "https://api.example.com:443");

        try (Stream<Path> project = Files.list(dir.toPath())) {
            assertThat(project).as("nothing is written beside the shared file").isEmpty();
        }
        List<Path> written = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(personal)) {
            walk.filter(Files::isRegularFile).forEach(written::add);
        }
        assertThat(written).hasSize(1);
        assertThat(written.get(0).toString()).contains(SecretLedger.STUDIO);
        assertThat(Files.readString(written.get(0))).contains("\"api_key\"").contains("https://api.example.com:443");
    }

    @Test
    @DisplayName("a ledger that cannot be parsed is an empty one: every name reads as not defined, which refuses and asks again")
    void aCorruptLedgerIsEmpty() throws Exception {
        SecretLedger.define(dir, "e", "api_key");
        PersonalState.write(dir, SecretLedger.STUDIO, "{ this is not json");
        assertThat(SecretLedger.defined(dir, "e")).isEmpty();
        assertThat(SecretLedger.hosts(dir, "e", "api_key")).isEmpty();
        SecretLedger.define(dir, "e", "again");
        assertThat(SecretLedger.defined(dir, "e")).containsExactly("again");
    }

    // ---- a request's Auth-tab credential ----

    @Test
    @DisplayName("a request's saved token has its own list, per request id, and needs no secret variable to exist")
    void aTokenRemembersItsOrigins() {
        assertThat(SecretLedger.tokenHosts(dir, "req-1")).isEmpty();
        SecretLedger.allowToken(dir, "req-1", "https://api.example.com:443");
        SecretLedger.allowToken(dir, "req-1", "https://api.example.com:443");
        SecretLedger.allowToken(dir, "req-1", null);
        SecretLedger.allowToken(dir, null, "https://api.example.com:443");

        assertThat(SecretLedger.tokenHosts(dir, "req-1")).containsExactly("https://api.example.com:443");
        assertThat(SecretLedger.tokenHosts(dir, "req-2")).as("another request has been nowhere").isEmpty();
        assertThat(SecretLedger.defined(dir, "req-1")).as("a request id is not an environment").isEmpty();
    }

    @Test
    @DisplayName("reconcile never retires a request's entry: the file lists variables, and a token is not one")
    void reconcileLeavesTokensAlone() {
        SecretLedger.allowToken(dir, "req-1", "https://api.example.com:443");
        SecretLedger.define(dir, "e", "k");
        long day = 24L * 60 * 60 * 1000;
        SecretLedger.reconcile(dir, Map.of(), 0);
        assertThat(SecretLedger.reconcile(dir, Map.of(), 31 * day)).containsOnlyKeys("e");
        assertThat(SecretLedger.tokenHosts(dir, "req-1")).containsExactly("https://api.example.com:443");
    }

    // ---- renames, and the cap ----

    @Test
    @DisplayName("two secrets that swap names keep their own approvals: the renames of one edit are one step")
    void aSwapIsAPermutation() {
        SecretLedger.define(dir, "e", "a");
        SecretLedger.define(dir, "e", "b");
        allow(dir,"e", "a", "https://a.example.com:443");
        allow(dir,"e", "b", "https://b.example.com:443");

        SecretLedger.copyAll(dir, "e", Map.of("a", "b", "b", "a"));

        assertThat(SecretLedger.hosts(dir, "e", "b")).as("what was a").containsExactly("https://a.example.com:443");
        assertThat(SecretLedger.hosts(dir, "e", "a")).as("what was b").containsExactly("https://b.example.com:443");
    }

    @Test
    @DisplayName("past the cap the LEAST RECENTLY USED name goes, not the one whose name sorts or hashes first")
    void theCapDropsTheLeastRecentlyUsed() throws Exception {
        // a full environment, written in one go (two thousand defines are two thousand file writes)
        org.json.JSONObject env = new org.json.JSONObject();
        for (int i = 0; i < SecretLedger.MAX_NAMES; i++) {
            env.put("name" + i, new org.json.JSONObject().put("hosts", new org.json.JSONArray()).put("used", i + 1));
        }
        PersonalState.write(dir, SecretLedger.STUDIO, new org.json.JSONObject().put("version", 2)
                .put("tick", SecretLedger.MAX_NAMES)
                .put("environments", new org.json.JSONObject().put("e", env)).toString());
        assertThat(SecretLedger.defined(dir, "e")).hasSize(SecretLedger.MAX_NAMES);
        // name0 is the oldest; using it makes name1 the oldest
        SecretLedger.used(dir, "e", List.of("name0"), null);
        SecretLedger.define(dir, "e", "one-more");

        Set<String> defined = SecretLedger.defined(dir, "e");
        assertThat(defined).hasSize(SecretLedger.MAX_NAMES).contains("name0", "one-more", "name2")
                .doesNotContain("name1");
    }

    @Test
    @DisplayName("used() writes only when the order changes: a run of sends of one request is one write")
    void usedIsQuietWhenNothingChanges() throws Exception {
        SecretLedger.define(dir, "e", "a");
        SecretLedger.define(dir, "e", "b");
        SecretLedger.used(dir, "e", List.of("a"), null);
        String once = PersonalState.read(dir, SecretLedger.STUDIO);
        SecretLedger.used(dir, "e", List.of("a"), null);
        assertThat(PersonalState.read(dir, SecretLedger.STUDIO)).isEqualTo(once);
    }
}
