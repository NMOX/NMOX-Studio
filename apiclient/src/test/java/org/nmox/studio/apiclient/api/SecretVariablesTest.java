package org.nmox.studio.apiclient.api;

import java.io.File;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.api.SecretVariables.Op;
import org.nmox.studio.apiclient.api.SecretVariables.Resolved;
import org.nmox.studio.apiclient.api.SecretVariables.Snapshot;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Pair;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A secret variable's value: where it is kept, what a send gets, what a
 * rename and a delete do to it. The keychain here is the in-memory one
 * ({@link MemoryKeyring}); no test touches the OS keychain.
 */
class SecretVariablesTest {

    private boolean was;

    @BeforeEach
    void memoryKeyring() {
        was = MemoryKeyring.force();
    }

    @AfterEach
    void restore() {
        MemoryKeyring.restore(was);
    }

    private static Environment env(String name, String... secrets) {
        Environment e = new Environment();
        e.name = name;
        e.secrets.addAll(List.of(secrets));
        return e;
    }

    private static Request get(String url) {
        Request r = new Request();
        r.method = "GET";
        r.url = url;
        return r;
    }

    private static String stored(File dir, Environment e, String name) {
        return ApiSecrets.readVariable(SecretVariables.slot(dir, e.id, name));
    }

    // ---- the slot ----

    @Test
    @DisplayName("two project folders with the SAME environment id and name keep two values")
    void twoProjectsDoNotCollide(@TempDir File a, @TempDir File b) {
        // a cloned repository copies the file, ids and all: the folder is
        // the half of the slot a file cannot supply
        Environment e = env("Local", "api_key");
        SecretVariables.run(a, e.id, List.of(Op.save("api_key", "value-of-a")));
        SecretVariables.run(b, e.id, List.of(Op.save("api_key", "value-of-b")));

        assertThat(SecretVariables.slot(a, e.id, "api_key")).isNotEqualTo(SecretVariables.slot(b, e.id, "api_key"));
        assertThat(stored(a, e, "api_key")).isEqualTo("value-of-a");
        assertThat(stored(b, e, "api_key")).isEqualTo("value-of-b");
        SecretVariables.run(a, e.id, List.of(Op.delete("api_key")));
        assertThat(stored(b, e, "api_key")).as("deleting one project's leaves the other's").isEqualTo("value-of-b");
        SecretVariables.run(b, e.id, List.of(Op.delete("api_key")));
    }

    @Test
    @DisplayName("two environments of one project keep two values under one name")
    void twoEnvironmentsDoNotCollide(@TempDir File dir) {
        Environment local = env("Local", "token");
        Environment prod = env("Prod", "token");
        SecretVariables.run(dir, local.id, List.of(Op.save("token", "local-t")));
        SecretVariables.run(dir, prod.id, List.of(Op.save("token", "prod-t")));
        assertThat(stored(dir, local, "token")).isEqualTo("local-t");
        assertThat(stored(dir, prod, "token")).isEqualTo("prod-t");
    }

    @Test
    @DisplayName("a slot is a variable's, never a request's: it starts with the prefix no request id may carry")
    void slotCarriesTheVariablePrefix(@TempDir File dir) {
        Environment e = env("Local", "k");
        assertThat(SecretVariables.slot(dir, e.id, "k"))
                .startsWith(ApiSecrets.VARIABLE)
                .endsWith("." + e.id + ".k");
    }

    @Test
    @DisplayName("renaming an environment moves nothing and strands nothing: the value is filed under its id")
    void renamedEnvironmentKeepsItsValues(@TempDir File dir) {
        Workspace w = new Workspace();
        Environment e = env("Staging", "api_key");
        w.environments.add(e);
        w.activeEnvironment = "Staging";
        SecretVariables.run(dir, e.id, List.of(Op.save("api_key", "s3cr3t")));

        assertThat(EnvironmentEdits.rename(w, e, "Pre-production")).isTrue();

        Resolved got = SecretVariables.resolve(Snapshot.of(dir, e), get("https://x/?k={{api_key}}"));
        assertThat(got.missing()).isEmpty();
        assertThat(got.vars()).containsEntry("api_key", "s3cr3t");
        // and it survives the file: the id is what the file carries
        Workspace back = WorkspaceIO.fromJson(WorkspaceIO.toJson(w));
        assertThat(back.environments.get(0).name).isEqualTo("Pre-production");
        assertThat(SecretVariables.resolve(Snapshot.of(dir, back.environments.get(0)),
                get("{{api_key}}")).vars()).containsEntry("api_key", "s3cr3t");
    }

    @Test
    @DisplayName("deleting an environment forgets every secret it had, and no other environment's")
    void deletedEnvironmentLeavesNothingBehind(@TempDir File dir) {
        Environment gone = env("Old", "api_key", "token");
        Environment kept = env("Kept", "api_key");
        SecretVariables.run(dir, gone.id, List.of(Op.save("api_key", "a"), Op.save("token", "t")));
        SecretVariables.run(dir, kept.id, List.of(Op.save("api_key", "k")));

        SecretVariables.run(dir, gone.id, SecretVariables.forgetAll(gone));

        assertThat(stored(dir, gone, "api_key")).isEmpty();
        assertThat(stored(dir, gone, "token")).isEmpty();
        assertThat(stored(dir, kept, "api_key")).isEqualTo("k");
    }

    // ---- writes ----

    @Test
    @DisplayName("a rename carries the value to the new name and empties the old slot")
    void moveCarriesTheValue(@TempDir File dir) {
        Environment e = env("Local", "key");
        SecretVariables.run(dir, e.id, List.of(Op.save("key", "v")));
        SecretVariables.run(dir, e.id, List.of(Op.move("key", "api_key")));
        assertThat(stored(dir, e, "key")).as("the old name holds nothing").isEmpty();
        assertThat(stored(dir, e, "api_key")).isEqualTo("v");
    }

    @Test
    @DisplayName("two secrets can swap names in one batch, and a new value can replace a deleted name")
    void swapAndReplaceInOneBatch(@TempDir File dir) {
        Environment e = env("Local", "a", "b");
        SecretVariables.run(dir, e.id, List.of(Op.save("a", "was-a"), Op.save("b", "was-b")));

        SecretVariables.run(dir, e.id, List.of(Op.move("a", "b"), Op.move("b", "a")));
        assertThat(stored(dir, e, "a")).isEqualTo("was-b");
        assertThat(stored(dir, e, "b")).isEqualTo("was-a");

        // the dialog's plan for "remove a, add a new secret called a":
        // the save is listed BEFORE the delete, and must still win
        SecretVariables.run(dir, e.id, List.of(Op.save("a", "fresh"), Op.delete("a")));
        assertThat(stored(dir, e, "a")).isEqualTo("fresh");
    }

    @Test
    @DisplayName("saving a blank value is a delete: 'no value on this machine' has one spelling")
    void blankSaveClears(@TempDir File dir) {
        Environment e = env("Local", "k");
        SecretVariables.run(dir, e.id, List.of(Op.save("k", "v")));
        SecretVariables.run(dir, e.id, List.of(Op.save("k", "")));
        assertThat(stored(dir, e, "k")).isEmpty();
        assertThat(SecretVariables.resolve(Snapshot.of(dir, e), get("{{k}}")).missing()).containsExactly("k");
    }

    // ---- resolution ----

    @Test
    @DisplayName("a send gets the plain variables and the value of each secret the request names")
    void resolvesWhatTheRequestNames(@TempDir File dir) {
        Environment e = env("Local", "api_key", "unused");
        e.variables.put("base_url", "https://api.example.com");
        SecretVariables.run(dir, e.id, List.of(Op.save("api_key", "k-1"), Op.save("unused", "u-1")));

        Resolved got = SecretVariables.resolve(Snapshot.of(dir, e), get("{{base_url}}/pets?key={{api_key}}"));

        assertThat(got.missing()).isEmpty();
        assertThat(got.vars()).containsEntry("base_url", "https://api.example.com").containsEntry("api_key", "k-1");
        assertThat(got.vars()).as("a secret the request does not name is not read into the send")
                .doesNotContainKey("unused");
        assertThat(got.secretValues()).containsExactly(Map.entry("api_key", "k-1"));
    }

    @Test
    @DisplayName("a secret with no value on this machine is MISSING: not an empty string, not left for the wire")
    void aSecretWithNoValueIsMissing(@TempDir File dir) {
        Environment e = env("Local", "api_key", "token");
        SecretVariables.run(dir, e.id, List.of(Op.save("token", "t")));

        Resolved got = SecretVariables.resolve(Snapshot.of(dir, e), get("https://x/?a={{api_key}}&b={{token}}"));

        assertThat(got.missing()).containsExactly("api_key");
        assertThat(got.vars()).doesNotContainKey("api_key");
        assertThat(SecretVariables.braced(got.missing())).isEqualTo("{{api_key}}");
    }

    @Test
    @DisplayName("every place a {{name}} can be typed is read: url, params, headers, body, and Auth while it is on")
    void namedReadsEveryField() {
        Set<String> secrets = Set.of("u", "pn", "pv", "hn", "hv", "b", "a", "off");
        Request r = get("https://{{u}}/");
        r.params.add(new Pair("{{pn}}", "{{pv}}"));
        Pair disabled = new Pair("X", "{{off}}");
        disabled.enabled = false;
        r.headers.add(new Pair("{{hn}}", "{{hv}}"));
        r.headers.add(disabled);
        r.body = "{\"k\":\"{{b}}\"}";
        r.authToken = "{{a}}";

        assertThat(SecretVariables.named(r, secrets)).as("Auth is off: its text is not on screen")
                .containsExactly("u", "pn", "pv", "hn", "hv", "off", "b");
        r.authType = AuthType.BEARER;
        assertThat(SecretVariables.named(r, secrets)).containsExactly("u", "pn", "pv", "hn", "hv", "off", "b", "a");
        assertThat(SecretVariables.named(r, Set.of())).isEmpty();
        assertThat(SecretVariables.named(null, secrets)).isEmpty();
    }

    @Test
    @DisplayName("a name the model holds both ways is a secret to a send: the plain copy does not shadow it")
    void snapshotNeverShadowsASecret(@TempDir File dir) {
        Environment e = env("Local", "api_key");
        e.variables.put("api_key", "stale-plain");
        Snapshot s = Snapshot.of(dir, e);
        assertThat(s.plain()).doesNotContainKey("api_key");
        assertThat(SecretVariables.resolve(s, get("{{api_key}}")).missing()).containsExactly("api_key");
        assertThat(Snapshot.of(dir, null).secrets()).isEmpty();
    }

    // ---- redaction ----

    @Test
    @DisplayName("a failure text gets {{name}} back for the value, as typed and as a query string carries it")
    void redactPutsThePlaceholderBack() {
        Resolved r = new Resolved(Map.of(), List.of(), Map.of("api_key", "p@ss word", "t", "abc"));
        assertThat(r.redact("Illegal character in query at index 31: https://x/?k=p@ss word&t=abc"))
                .isEqualTo("Illegal character in query at index 31: https://x/?k={{api_key}}&t={{t}}");
        assertThat(r.redact("https://x/?k=p%40ss+word")).isEqualTo("https://x/?k={{api_key}}");
        assertThat(r.redact((String) null)).isNull();
        assertThat(Resolved.plain(Map.of("a", "b")).redact("a b")).isEqualTo("a b");
    }

    @Test
    @DisplayName("the longer value is redacted first, so one secret inside another leaves no tail")
    void redactLongestFirst() {
        Resolved r = new Resolved(Map.of(), List.of(), new java.util.LinkedHashMap<>(Map.of("short", "abc")));
        r.secretValues().put("long", "abcdef");
        assertThat(r.redact("x abcdef y")).isEqualTo("x {{long}} y");
    }

    @Test
    @DisplayName("a response's error is redacted; a logged exception keeps its stack and loses the value")
    void redactResponseAndThrowable() {
        Resolved r = new Resolved(Map.of(), List.of(), Map.of("api_key", "MARKER-1"));
        ApiResponse failed = ApiResponse.failure(12, "bad URL https://x/MARKER-1");
        assertThat(r.redact(failed).error()).isEqualTo("bad URL https://x/{{api_key}}");
        assertThat(r.redact(failed).millis()).isEqualTo(12);

        IllegalArgumentException thrown = new IllegalArgumentException("no: MARKER-1",
                new RuntimeException("cause quoting MARKER-1"));
        Throwable safe = r.redact(thrown);
        assertThat(safe.getMessage()).contains("{{api_key}}").doesNotContain("MARKER-1");
        assertThat(safe.getCause()).as("a cause may quote the same text").isNull();
        assertThat(safe.getStackTrace()).isEqualTo(thrown.getStackTrace());
        assertThat(Resolved.plain(Map.of()).redact(thrown)).isSameAs(thrown);
    }

    // ---- what an older workspace holds ----

    @Test
    @DisplayName("plain variables named like credentials are found, each once; secrets and ordinary names are not")
    void plainCredentialsAreNamed() {
        Workspace w = new Workspace();
        Environment a = env("A", "client_secret");
        a.variables.put("base_url", "http://localhost");
        a.variables.put("api_key", "k");
        Environment b = env("B");
        b.variables.put("api_key", "k2");
        b.variables.put("password", "p");
        w.environments.add(a);
        w.environments.add(b);
        assertThat(SecretVariables.plainCredentials(w)).containsExactly("api_key", "password");
        assertThat(SecretVariables.plainCredentials(null)).isEmpty();
    }
}
