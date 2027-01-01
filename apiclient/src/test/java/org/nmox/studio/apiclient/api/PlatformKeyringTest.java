package org.nmox.studio.apiclient.api;

import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.api.RecordingKeyring.Call;
import org.nmox.studio.apiclient.api.SecretVariables.Op;
import org.nmox.studio.apiclient.api.SecretVariables.Pending;
import org.nmox.studio.apiclient.api.SecretVariables.Resolved;
import org.nmox.studio.apiclient.api.SecretVariables.Snapshot;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.core.util.PersonalState;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The same doors with the keyring ON: {@code ApiSecrets} calling the
 * platform's own {@code org.netbeans.api.keyring.Keyring}, which finds
 * {@link RecordingKeyring} through the Lookup exactly as it finds the OS
 * keychain in the app. Every other test forces the in-memory fallback, so
 * without this one the real call shape (the key a secret variable is filed
 * under, the description beside it, read and delete on that same key)
 * never ran before a person's keychain was the first to see it.
 */
class PlatformKeyringTest {

    @TempDir
    Path personal;
    @TempDir
    File dir;
    private boolean was;

    @BeforeEach
    void keyringOn() {
        was = ApiSecrets.keyringUsable;
        ApiSecrets.keyringUsable = true;
        PersonalState.setBaseForTest(personal);
        RecordingKeyring.reset();
    }

    @AfterEach
    void restore() {
        RecordingKeyring.reset();
        PersonalState.setBaseForTest(null);
        ApiSecrets.keyringUsable = was;
    }

    private String key(String environmentId, String name) {
        return "nmox.api.var." + PersonalState.key(dir) + "." + environmentId + "." + name;
    }

    @Test
    @DisplayName("a secret variable is saved, read and deleted through the platform Keyring under one key: nmox.api.var.<folder>.<environment>.<name>")
    void aVariableGoesThroughThePlatformKeyring() {
        Environment env = new Environment();
        env.name = "Local";
        env.secrets.add("api_key");

        Pending pending = SecretVariables.store(dir, env.id, List.of(Op.save("api_key", "sk-live-0001")));
        SecretVariables.finish(pending);

        assertThat(ApiSecrets.keyringUsable).as("no call threw: the keyring was not given up on").isTrue();
        assertThat(RecordingKeyring.stored(key(env.id, "api_key"))).isEqualTo("sk-live-0001");
        assertThat(RecordingKeyring.calls()).contains(
                new Call("save", key(env.id, "api_key"), "NMOX Studio API Studio secret variable"));
        assertThat(pending.toString()).doesNotContain("sk-live-0001");

        RecordingKeyring.Call readCall = new Call("read", key(env.id, "api_key"), null);
        Request r = new Request();
        r.method = "GET";
        r.url = "https://api.example.com/?k={{api_key}}";
        Resolved resolved = SecretVariables.resolve(Snapshot.of(dir, env), r);
        assertThat(resolved.vars()).containsEntry("api_key", "sk-live-0001");
        assertThat(RecordingKeyring.calls()).contains(readCall);
        assertThat(SecretVariables.read(dir, env.id, List.of("api_key"))).isEqualTo(Map.of("api_key", "sk-live-0001"));

        SecretVariables.finish(SecretVariables.store(dir, env.id, List.of(Op.delete("api_key"))));
        assertThat(RecordingKeyring.calls()).contains(new Call("delete", key(env.id, "api_key"), null));
        assertThat(RecordingKeyring.stored(key(env.id, "api_key"))).isNull();
        assertThat(ApiSecrets.keyringUsable).isTrue();
    }

    @Test
    @DisplayName("a secret is read only when a request names it, and only for a name this machine defined")
    void nothingIsReadThatIsNotNeeded() {
        Environment env = new Environment();
        env.secrets.add("api_key");
        env.secrets.add("unused");
        env.secrets.add("from_the_file_only");
        SecretVariables.finish(SecretVariables.store(dir, env.id,
                List.of(Op.save("api_key", "sk-live-0001"), Op.save("unused", "never-asked-for"))));
        // what something else left under a name this machine never defined
        ApiSecrets.saveVariable(SecretVariables.slot(dir, env.id, "from_the_file_only"), "OLD-ORPHAN");
        RecordingKeyring.forgetCalls();

        Request r = new Request();
        r.method = "GET";
        r.url = "https://api.example.com/?k={{api_key}}&o={{from_the_file_only}}";
        Resolved resolved = SecretVariables.resolve(Snapshot.of(dir, env), r);

        assertThat(resolved.missing()).containsExactly("from_the_file_only");
        assertThat(RecordingKeyring.calls().stream().filter(c -> c.kind().equals("read")).map(Call::key))
                .as("one read: not the unused secret, not the undefined one")
                .containsExactly(key(env.id, "api_key"));
    }

    @Test
    @DisplayName("a request's token goes through the platform Keyring under nmox.api.<request id>, and the request door never touches a variable's key")
    void theRequestDoor() {
        ApiSecrets.save("req-1", "Bearer abc");
        assertThat(RecordingKeyring.calls()).containsExactly(
                new Call("save", "nmox.api.req-1", "NMOX Studio API Studio auth token"));
        assertThat(ApiSecrets.read("req-1")).isEqualTo("Bearer abc");
        ApiSecrets.delete("req-1");
        assertThat(RecordingKeyring.stored("nmox.api.req-1")).isNull();

        String slot = SecretVariables.slot(dir, "env-1", "api_key");
        ApiSecrets.saveVariable(slot, "sk-live-0001");
        int before = RecordingKeyring.calls().size();

        assertThat(ApiSecrets.read(slot)).as("a variable's slot is not a request").isEmpty();
        ApiSecrets.save(slot, "overwritten");
        ApiSecrets.delete(slot);

        assertThat(RecordingKeyring.calls()).as("the request door made no call at all").hasSize(before);
        assertThat(RecordingKeyring.stored("nmox.api." + slot)).isEqualTo("sk-live-0001");
        // and the variable door refuses a request's id the same way
        ApiSecrets.save("req-2", "tok");
        assertThat(ApiSecrets.readVariable("req-2")).isEmpty();
        ApiSecrets.deleteVariable("req-2");
        assertThat(RecordingKeyring.stored("nmox.api.req-2")).isEqualTo("tok");
        ApiSecrets.delete("req-2");
    }

    @Test
    @DisplayName("the platform's save only queues the write: store reads each value back, so the keychain holds it BEFORE the file is written")
    void storeReturnsWithTheValueInTheKeychain() {
        Environment env = new Environment();
        env.secrets.add("api_key");

        SecretVariables.store(dir, env.id, List.of(Op.save("api_key", "sk-live-0001")));

        // no settle: read the provider's calls as they stand the moment store returned
        List<Call> seen = RecordingKeyring.callsNow();
        assertThat(seen).as("the save had reached the keychain, and was read back")
                .containsSubsequence(
                        new Call("save", key(env.id, "api_key"), "NMOX Studio API Studio secret variable"),
                        new Call("read", key(env.id, "api_key"), null));
    }

    @Test
    @DisplayName("a keychain that did not keep the value is known in store, by the variable's name, before any file is written without it")
    void aKeychainThatKeptNothingIsKnownBeforeTheFile() {
        Environment env = new Environment();
        env.variables.put("api_key", "sk-live-0001");
        RecordingKeyring.dropSaves = true;

        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> SecretVariables.store(dir, env.id, List.of(Op.save("api_key", "sk-live-0001"))))
                .isInstanceOf(SecretVariables.NotStoredException.class)
                .hasMessage("secret variable not kept by the keychain: api_key")
                .hasMessageNotContaining("sk-live-0001");
    }

    @Test
    @DisplayName("a blank value is a delete in the keyring too: 'no value on this machine' has one spelling")
    void blankIsADelete() {
        String slot = SecretVariables.slot(dir, "env-1", "api_key");
        ApiSecrets.saveVariable(slot, "sk-live-0001");
        ApiSecrets.saveVariable(slot, "");
        assertThat(RecordingKeyring.stored("nmox.api." + slot)).isNull();
        assertThat(RecordingKeyring.calls()).extracting(Call::kind).as("the last one looks whether it is gone").containsExactly("save", "delete", "read");
        assertThat(ApiSecrets.readVariable(slot)).isEmpty();
    }
}
