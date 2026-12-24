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

    // ---- the host ----

    @Test
    @DisplayName("hostOf: host:port, lower-cased, with the scheme's own port written out")
    void hostOfNormalises() {
        assertThat(SecretLedger.hostOf("https://API.Example.com/v1/pets?k=1")).isEqualTo("api.example.com:443");
        assertThat(SecretLedger.hostOf("https://api.example.com:443/")).isEqualTo("api.example.com:443");
        assertThat(SecretLedger.hostOf("http://api.example.com")).isEqualTo("api.example.com:80");
        assertThat(SecretLedger.hostOf("http://api.example.com:8080/x")).isEqualTo("api.example.com:8080");
        assertThat(SecretLedger.hostOf("  http://127.0.0.1:3000/x ")).isEqualTo("127.0.0.1:3000");
        assertThat(SecretLedger.hostOf("wss://Stream.example.com/feed")).isEqualTo("stream.example.com:443");
        assertThat(SecretLedger.hostOf("https://user:pw@api.example.com/x")).as("userinfo is not the host")
                .isEqualTo("api.example.com:443");
        assertThat(SecretLedger.hostOf("http://[::1]:8080/x")).isEqualTo("[::1]:8080");
    }

    @Test
    @DisplayName("hostOf: no host is null, never a guess")
    void hostOfNothing() {
        assertThat(SecretLedger.hostOf(null)).isNull();
        assertThat(SecretLedger.hostOf("")).isNull();
        assertThat(SecretLedger.hostOf("/relative/path?k=1")).isNull();
        assertThat(SecretLedger.hostOf("not a url at all")).isNull();
        assertThat(SecretLedger.hostOf("https:///nohost")).isNull();
        assertThat(SecretLedger.hostOf("{{base_url}}/pets")).as("an unresolved variable").isNull();
    }

    @Test
    @DisplayName("two hosts that differ only in port are two hosts")
    void aPortIsPartOfTheHost() {
        assertThat(SecretLedger.hostOf("http://127.0.0.1:3000/")).isNotEqualTo(SecretLedger.hostOf("http://127.0.0.1:3001/"));
        assertThat(SecretLedger.hostOf("http://example.com/")).isNotEqualTo(SecretLedger.hostOf("https://example.com/"));
    }

    // ---- what is remembered ----

    @Test
    @DisplayName("a host is remembered only for a secret this machine holds, per environment and per name")
    void allowIsForDefinedNamesOnly() {
        SecretLedger.allow(dir, "env-1", "api_key", "api.example.com:443");
        assertThat(SecretLedger.hosts(dir, "env-1", "api_key")).as("not defined: nothing to remember it for").isEmpty();
        assertThat(SecretLedger.defined(dir, "env-1")).isEmpty();

        SecretLedger.define(dir, "env-1", "api_key");
        SecretLedger.define(dir, "env-2", "api_key");
        SecretLedger.allow(dir, "env-1", "api_key", "api.example.com:443");
        SecretLedger.allow(dir, "env-1", "api_key", "api.example.com:443");
        SecretLedger.allow(dir, "env-1", "api_key", null);

        assertThat(SecretLedger.hosts(dir, "env-1", "api_key")).containsExactly("api.example.com:443");
        assertThat(SecretLedger.hosts(dir, "env-2", "api_key")).as("another environment's secret has been nowhere")
                .isEmpty();
        assertThat(SecretLedger.hosts(dir, "env-1", "token")).isEmpty();
    }

    @Test
    @DisplayName("the host list is bounded: the newest thirty-two are kept, and an older one is asked about again")
    void theHostListIsBounded() {
        SecretLedger.define(dir, "e", "k");
        for (int i = 0; i < SecretLedger.MAX_HOSTS + 5; i++) {
            SecretLedger.allow(dir, "e", "k", "h" + i + ".example.com:443");
        }
        List<String> hosts = SecretLedger.hosts(dir, "e", "k");
        assertThat(hosts).hasSize(SecretLedger.MAX_HOSTS).hasSize(32)
                .doesNotContain("h0.example.com:443", "h4.example.com:443")
                .startsWith("h5.example.com:443").endsWith("h36.example.com:443");
        // a host used again moves to the newest end instead of being dropped next
        SecretLedger.allow(dir, "e", "k", "h5.example.com:443");
        assertThat(SecretLedger.hosts(dir, "e", "k")).hasSize(32).endsWith("h5.example.com:443");
    }

    @Test
    @DisplayName("a retyped value keeps where the secret has been; forgetting the name forgets it; a rename carries it")
    void defineForgetCopy() {
        SecretLedger.define(dir, "e", "k");
        SecretLedger.allow(dir, "e", "k", "a.example.com:443");
        SecretLedger.define(dir, "e", "k");
        assertThat(SecretLedger.hosts(dir, "e", "k")).containsExactly("a.example.com:443");

        SecretLedger.copy(dir, "e", "k", "renamed");
        assertThat(SecretLedger.hosts(dir, "e", "renamed")).containsExactly("a.example.com:443");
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
        SecretLedger.allow(dir, "e", "api_key", "api.example.com:443");

        try (Stream<Path> project = Files.list(dir.toPath())) {
            assertThat(project).as("nothing is written beside the shared file").isEmpty();
        }
        List<Path> written = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(personal)) {
            walk.filter(Files::isRegularFile).forEach(written::add);
        }
        assertThat(written).hasSize(1);
        assertThat(written.get(0).toString()).contains(SecretLedger.STUDIO);
        assertThat(Files.readString(written.get(0))).contains("\"api_key\"").contains("api.example.com:443");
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
}
