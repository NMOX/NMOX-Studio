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
    void memoryKeyring(@TempDir java.nio.file.Path personal) {
        was = MemoryKeyring.force();
        // the ledger of what this machine holds is personal state: keep it in the test's own folder
        org.nmox.studio.core.util.PersonalState.setBaseForTest(personal);
    }

    @AfterEach
    void restore() {
        org.nmox.studio.core.util.PersonalState.setBaseForTest(null);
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
        StoredSecrets.written(a, e.id, List.of(Op.save("api_key", "value-of-a")));
        StoredSecrets.written(b, e.id, List.of(Op.save("api_key", "value-of-b")));

        assertThat(SecretVariables.slot(a, e.id, "api_key")).isNotEqualTo(SecretVariables.slot(b, e.id, "api_key"));
        assertThat(stored(a, e, "api_key")).isEqualTo("value-of-a");
        assertThat(stored(b, e, "api_key")).isEqualTo("value-of-b");
        StoredSecrets.written(a, e.id, List.of(Op.delete("api_key")));
        assertThat(stored(b, e, "api_key")).as("deleting one project's leaves the other's").isEqualTo("value-of-b");
        StoredSecrets.written(b, e.id, List.of(Op.delete("api_key")));
    }

    @Test
    @DisplayName("two environments of one project keep two values under one name")
    void twoEnvironmentsDoNotCollide(@TempDir File dir) {
        Environment local = env("Local", "token");
        Environment prod = env("Prod", "token");
        StoredSecrets.written(dir, local.id, List.of(Op.save("token", "local-t")));
        StoredSecrets.written(dir, prod.id, List.of(Op.save("token", "prod-t")));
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
    @DisplayName("the separator is encoded: environment A with the name B.C and environment A.B with the name C are two slots, and two values")
    void aDotInAnEnvironmentIdIsNotASeparator(@TempDir File dir) {
        assertThat(SecretVariables.slot(dir, "A", "B.C")).isNotEqualTo(SecretVariables.slot(dir, "A.B", "C"));
        assertThat(SecretVariables.slot(dir, "A.B", "C")).endsWith(".A%2EB.C");
        assertThat(SecretVariables.slot(dir, "A%2EB", "C")).as("an id that already holds the escape is not the dotted one")
                .isNotEqualTo(SecretVariables.slot(dir, "A.B", "C")).endsWith(".A%252EB.C");
        assertThat(SecretVariables.slot(dir, null, "C")).as("no id: the empty one").endsWith("..C");
        // the values, not only the keys
        ApiSecrets.saveVariable(SecretVariables.slot(dir, "A", "B.C"), "first-value-123");
        ApiSecrets.saveVariable(SecretVariables.slot(dir, "A.B", "C"), "second-value-456");
        assertThat(ApiSecrets.readVariable(SecretVariables.slot(dir, "A", "B.C"))).isEqualTo("first-value-123");
        assertThat(ApiSecrets.readVariable(SecretVariables.slot(dir, "A.B", "C"))).isEqualTo("second-value-456");
        // an id this build mints has no dot and no percent: nothing stored before moves
        Environment e = env("Local", "k");
        assertThat(e.id).doesNotContain(".").doesNotContain("%");
        assertThat(SecretVariables.slot(dir, e.id, "k")).endsWith("." + e.id + ".k");
    }

    @Test
    @DisplayName("renaming an environment moves nothing and strands nothing: the value is filed under its id")
    void renamedEnvironmentKeepsItsValues(@TempDir File dir) {
        Workspace w = new Workspace();
        Environment e = env("Staging", "api_key");
        w.environments.add(e);
        w.activeEnvironment = "Staging";
        StoredSecrets.written(dir, e.id, List.of(Op.save("api_key", "s3cr3t")));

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
        StoredSecrets.written(dir, gone.id, List.of(Op.save("api_key", "a"), Op.save("token", "t")));
        StoredSecrets.written(dir, kept.id, List.of(Op.save("api_key", "k")));

        StoredSecrets.written(dir, gone.id, SecretVariables.forgetAll(gone));

        assertThat(stored(dir, gone, "api_key")).isEmpty();
        assertThat(stored(dir, gone, "token")).isEmpty();
        assertThat(stored(dir, kept, "api_key")).isEqualTo("k");
    }

    // ---- writes ----

    @Test
    @DisplayName("a rename carries the value to the new name and empties the old slot")
    void moveCarriesTheValue(@TempDir File dir) {
        Environment e = env("Local", "key");
        StoredSecrets.written(dir, e.id, List.of(Op.save("key", "v")));
        StoredSecrets.written(dir, e.id, List.of(Op.move("key", "api_key")));
        assertThat(stored(dir, e, "key")).as("the old name holds nothing").isEmpty();
        assertThat(stored(dir, e, "api_key")).isEqualTo("v");
    }

    @Test
    @DisplayName("two secrets can swap names in one batch, and a new value can replace a deleted name")
    void swapAndReplaceInOneBatch(@TempDir File dir) {
        Environment e = env("Local", "a", "b");
        StoredSecrets.written(dir, e.id, List.of(Op.save("a", "was-a"), Op.save("b", "was-b")));

        StoredSecrets.written(dir, e.id, List.of(Op.move("a", "b"), Op.move("b", "a")));
        assertThat(stored(dir, e, "a")).isEqualTo("was-b");
        assertThat(stored(dir, e, "b")).isEqualTo("was-a");

        // the dialog's plan for "remove a, add a new secret called a":
        // the save is listed BEFORE the delete, and must still win
        StoredSecrets.written(dir, e.id, List.of(Op.save("a", "fresh"), Op.delete("a")));
        assertThat(stored(dir, e, "a")).isEqualTo("fresh");
    }

    @Test
    @DisplayName("two secrets that swap names swap where they have been too: each keeps its own approvals, and a refused write puts both back")
    void aSwapSwapsWhereEachHasBeen(@TempDir File dir) {
        Environment e = env("Local", "a", "b");
        StoredSecrets.written(dir, e.id, List.of(Op.save("a", "was-a"), Op.save("b", "was-b")));
        StoredSecrets.allow(dir, e.id, "a", "https://a.example.com:443");
        StoredSecrets.allow(dir, e.id, "b", "https://b.example.com:443");
        List<Op> swap = List.of(Op.move("a", "b"), Op.move("b", "a"));

        // refused first: the names in the file did not change, so nothing else may have
        SecretVariables.Pending refused = SecretVariables.store(dir, e.id, swap);
        SecretVariables.undo(refused);
        assertThat(stored(dir, e, "a")).isEqualTo("was-a");
        assertThat(stored(dir, e, "b")).isEqualTo("was-b");
        assertThat(StoredSecrets.hosts(dir, e.id, "a")).containsExactly("https://a.example.com:443");
        assertThat(StoredSecrets.hosts(dir, e.id, "b")).containsExactly("https://b.example.com:443");

        StoredSecrets.written(dir, e.id, swap);

        assertThat(stored(dir, e, "a")).isEqualTo("was-b");
        assertThat(stored(dir, e, "b")).isEqualTo("was-a");
        // applied one after the other, both ended with a's approvals: the value that was b's
        // could then go to a.example.com without a question
        assertThat(StoredSecrets.hosts(dir, e.id, "a")).as("the value that was b's, and where b had been")
                .containsExactly("https://b.example.com:443");
        assertThat(StoredSecrets.hosts(dir, e.id, "b")).containsExactly("https://a.example.com:443");
    }

    @Test
    @DisplayName("discard takes back what a store put in the keychain and the ledger, and names what is gone")
    void discardTakesTheStoreBack(@TempDir File dir) {
        Environment e = env("Local", "api_key", "token");

        SecretVariables.Pending pending = SecretVariables.store(dir, e.id,
                List.of(Op.save("api_key", "first-value"), Op.save("token", "second-value")));
        assertThat(stored(dir, e, "api_key")).isEqualTo("first-value");
        assertThat(SecretLedger.defined(dir, e.id)).containsExactlyInAnyOrder("api_key", "token");

        assertThat(SecretVariables.discard(pending)).containsExactlyInAnyOrder("api_key", "token");

        assertThat(stored(dir, e, "api_key")).isEmpty();
        assertThat(stored(dir, e, "token")).isEmpty();
        assertThat(SecretLedger.defined(dir, e.id)).as("and the ledger no longer says this machine holds them")
                .isEmpty();
    }

    @Test
    @DisplayName("a discard whose delete did not take names nothing as gone: it reads the slot back before it says so")
    void aDiscardThatDoesNotTakeSaysSo(@TempDir File dir) {
        RecordingKeyring.reset();
        MemoryKeyring.restore(true); // the platform keyring, over the recording provider
        try {
            Environment e = env("Local", "api_key");
            SecretVariables.Pending pending = SecretVariables.store(dir, e.id,
                    List.of(Op.save("api_key", "first-value")));
            String key = "nmox.api." + SecretVariables.slot(dir, e.id, "api_key");
            assertThat(RecordingKeyring.stored(key)).isEqualTo("first-value");
            RecordingKeyring.dropDeletes = true;

            assertThat(SecretVariables.discard(pending)).as("still there, so not reported as taken out").isEmpty();

            assertThat(RecordingKeyring.stored(key)).isEqualTo("first-value");
            RecordingKeyring.dropDeletes = false;
            assertThat(SecretVariables.discard(pending)).containsExactly("api_key");
            assertThat(RecordingKeyring.stored(key)).isNull();
        } finally {
            RecordingKeyring.reset();
            MemoryKeyring.force();
        }
    }

    @Test
    @DisplayName("saving a blank value is a delete: 'no value on this machine' has one spelling")
    void blankSaveClears(@TempDir File dir) {
        Environment e = env("Local", "k");
        StoredSecrets.written(dir, e.id, List.of(Op.save("k", "v")));
        StoredSecrets.written(dir, e.id, List.of(Op.save("k", "")));
        assertThat(stored(dir, e, "k")).isEmpty();
        assertThat(SecretVariables.resolve(Snapshot.of(dir, e), get("{{k}}")).missing()).containsExactly("k");
    }

    // ---- resolution ----

    @Test
    @DisplayName("a send gets the plain variables and the value of each secret the request names")
    void resolvesWhatTheRequestNames(@TempDir File dir) {
        Environment e = env("Local", "api_key", "unused");
        e.variables.put("base_url", "https://api.example.com");
        StoredSecrets.written(dir, e.id, List.of(Op.save("api_key", "k-1"), Op.save("unused", "u-1")));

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
        StoredSecrets.written(dir, e.id, List.of(Op.save("token", "t")));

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

    // ---- the order: add, write the file, only then remove ----

    @Test
    @DisplayName("making a secret plain deletes nothing until the file is written: a refused write leaves the value")
    void untickDeletesOnlyAfterTheWrite(@TempDir File dir) {
        Environment e = env("Local", "api_key");
        StoredSecrets.written(dir, e.id, List.of(Op.save("api_key", "the-only-copy")));

        SecretVariables.Pending pending = SecretVariables.store(dir, e.id, List.of(Op.delete("api_key")));

        assertThat(stored(dir, e, "api_key")).as("the file is not written yet").isEqualTo("the-only-copy");
        assertThat(pending.leaving()).containsExactly("api_key");
        // the write was refused: finish is never called, undo is
        SecretVariables.undo(pending);
        assertThat(stored(dir, e, "api_key")).isEqualTo("the-only-copy");
        assertThat(SecretVariables.resolve(Snapshot.of(dir, e), get("{{api_key}}")).vars())
                .as("the reloaded secret still sends").containsEntry("api_key", "the-only-copy");
    }

    @Test
    @DisplayName("a rename copies first and empties the old name only after the write")
    void renameKeepsTheOldNameUntilTheWrite(@TempDir File dir) {
        Environment e = env("Local", "key");
        StoredSecrets.written(dir, e.id, List.of(Op.save("key", "v")));
        StoredSecrets.allow(dir, e.id, "key", "https://api.example.com:443");

        SecretVariables.Pending pending = SecretVariables.store(dir, e.id, List.of(Op.move("key", "api_key")));

        assertThat(stored(dir, e, "key")).as("still there: the file still names it").isEqualTo("v");
        assertThat(stored(dir, e, "api_key")).isEqualTo("v");
        assertThat(StoredSecrets.hosts(dir, e.id, "api_key")).as("where it has been goes with it")
                .containsExactly("https://api.example.com:443");
        SecretVariables.finish(pending);
        assertThat(stored(dir, e, "key")).isEmpty();
        assertThat(StoredSecrets.hosts(dir, e.id, "key")).isEmpty();
    }

    @Test
    @DisplayName("removing a secret, or its whole environment, deletes nothing until the file is written")
    void removeDeletesOnlyAfterTheWrite(@TempDir File dir) {
        Environment e = env("Local", "a", "b");
        StoredSecrets.written(dir, e.id, List.of(Op.save("a", "va"), Op.save("b", "vb")));

        SecretVariables.Pending row = SecretVariables.store(dir, e.id, List.of(Op.delete("a")));
        assertThat(stored(dir, e, "a")).isEqualTo("va");
        SecretVariables.Pending all = SecretVariables.store(dir, e.id, SecretVariables.forgetAll(e));
        assertThat(stored(dir, e, "a")).isEqualTo("va");
        assertThat(stored(dir, e, "b")).isEqualTo("vb");

        SecretVariables.finish(row);
        assertThat(stored(dir, e, "a")).isEmpty();
        assertThat(stored(dir, e, "b")).isEqualTo("vb");
        SecretVariables.finish(all);
        assertThat(stored(dir, e, "b")).isEmpty();
    }

    @Test
    @DisplayName("a name that is renamed away and reused in one edit gets its old value back when the write is refused")
    void aReusedNameIsRestoredOnRefusal(@TempDir File dir) {
        Environment e = env("Local", "a");
        StoredSecrets.written(dir, e.id, List.of(Op.save("a", "old-a")));

        SecretVariables.Pending pending = SecretVariables.store(dir, e.id,
                List.of(Op.move("a", "b"), Op.save("a", "new-a")));
        assertThat(stored(dir, e, "a")).isEqualTo("new-a");
        assertThat(stored(dir, e, "b")).isEqualTo("old-a");
        assertThat(pending.leaving()).as("a was written again: it is not emptied afterwards").isEmpty();

        SecretVariables.undo(pending);
        assertThat(stored(dir, e, "a")).as("the file still says a, and a has its value").isEqualTo("old-a");
    }

    @Test
    @DisplayName("a refused rename over another secret: that one gets back its value AND where it had been agreed to, places included; nothing is left under a third name")
    void aRefusedRenameGivesBackThePlaces(@TempDir File dir) {
        Environment e = env("Local", "a", "b");
        StoredSecrets.written(dir, e.id, List.of(Op.save("a", "value-of-a"), Op.save("b", "value-of-b")));
        StoredSecrets.allow(dir, e.id, "a", "https://a.example.com:443", SecretLedger.Place.BODY);
        StoredSecrets.allow(dir, e.id, "b", "https://b.example.com:443", SecretLedger.Place.CREDENTIAL);

        // one edit: b is removed and a is renamed to b
        SecretVariables.Pending pending = SecretVariables.store(dir, e.id,
                List.of(Op.delete("b"), Op.move("a", "b")));
        assertThat(stored(dir, e, "b")).as("mid-edit: b holds what a held").isEqualTo("value-of-a");
        assertThat(SecretLedger.places(dir, e.id, "b")).as("and a's approvals").containsOnlyKeys("https://a.example.com:443");

        SecretVariables.undo(pending); // the file write was refused: the file still lists a and b as they were

        assertThat(stored(dir, e, "a")).isEqualTo("value-of-a");
        assertThat(stored(dir, e, "b")).isEqualTo("value-of-b");
        assertThat(SecretLedger.places(dir, e.id, "b")).as("b is b again: its own origin, in its own place")
                .containsOnlyKeys("https://b.example.com:443");
        assertThat(SecretLedger.places(dir, e.id, "b").get("https://b.example.com:443"))
                .containsExactly(SecretLedger.Place.CREDENTIAL);
        assertThat(SecretLedger.places(dir, e.id, "a").get("https://a.example.com:443"))
                .containsExactly(SecretLedger.Place.BODY);
        assertThat(SecretLedger.defined(dir, e.id)).containsExactlyInAnyOrder("a", "b");
    }

    // ---- a name this machine did not define ----

    @Test
    @DisplayName("a secret name this machine never stored a value for is NOT read, whatever its slot holds")
    void anUndefinedNameAdoptsNothing(@TempDir File dir) {
        Environment e = env("Local", "token");
        StoredSecrets.orphan(dir, e.id, "token", "OLD-ORPHAN");

        Resolved got = SecretVariables.resolve(Snapshot.of(dir, e), get("https://x/?t={{token}}"));

        assertThat(got.missing()).containsExactly("token");
        assertThat(got.vars()).doesNotContainKey("token");
        assertThat(SecretVariables.read(dir, e.id, List.of("token")).get("token"))
                .as("the dialog's reader does not show it either").isNull();
    }

    @Test
    @DisplayName("a secret that arrives with no value empties its slot before it exists")
    void aValuelessNewSecretStartsEmpty(@TempDir File dir) {
        Environment e = env("Local", "token");
        StoredSecrets.written(dir, e.id, List.of(Op.save("token", "left-behind")));

        // the file no longer lists it; later an import brings the name back, valueless
        SecretVariables.Pending pending = SecretVariables.store(dir, e.id, List.of(Op.clear("token")));

        assertThat(pending.isEmpty()).isTrue();
        assertThat(stored(dir, e, "token")).isEmpty();
        assertThat(SecretLedger.defined(dir, e.id)).doesNotContain("token");
        assertThat(SecretVariables.resolve(Snapshot.of(dir, e), get("{{token}}")).missing())
                .containsExactly("token");
    }

    // ---- a name the file stops listing ----

    @Test
    @DisplayName("a name the file no longer lists keeps its value for thirty days, then loses it; listed again, it is kept")
    void reconcileRemovesOnlyWhatStayedGone(@TempDir File dir) {
        Environment e = env("Local", "api_key", "token");
        StoredSecrets.written(dir, e.id, List.of(Op.save("api_key", "k"), Op.save("token", "t")));
        Workspace other = new Workspace(); // another branch's file: no secrets at all
        Workspace mine = new Workspace();
        mine.environments.add(e);
        long day = 24L * 60 * 60 * 1000;
        long[] now = {1_000_000L};
        StoredSecrets.clock(() -> now[0]);
        try {
            assertThat(SecretVariables.reconcile(dir, other)).as("a checkout is not a delete").isZero();
            assertThat(stored(dir, e, "api_key")).isEqualTo("k");

            now[0] += 29 * day;
            Environment back = env("Local", "api_key"); // the branch comes back, without token
            back.id = e.id;
            Workspace again = new Workspace();
            again.environments.add(back);
            assertThat(SecretVariables.reconcile(dir, again)).isZero();
            assertThat(SecretVariables.resolve(Snapshot.of(dir, back), get("{{api_key}}")).vars())
                    .containsEntry("api_key", "k");

            now[0] += 2 * day; // token has now been gone 31 days; api_key was listed again
            assertThat(SecretVariables.reconcile(dir, again)).isEqualTo(1);
            assertThat(stored(dir, e, "token")).isEmpty();
            assertThat(stored(dir, e, "api_key")).isEqualTo("k");

            now[0] += 40 * day;
            assertThat(SecretVariables.reconcile(dir, other)).as("gone again: the clock starts again").isZero();
            assertThat(stored(dir, e, "api_key")).isEqualTo("k");
        } finally {
            StoredSecrets.clock(null);
        }
    }

    // ---- what a log or a debugger prints ----

    @Test
    @DisplayName("the records that carry a value print names and never the value")
    void toStringNeverPrintsAValue(@TempDir File dir) {
        Environment e = env("Local", "api_key");
        String value = "MARKER-VALUE-1";
        Op save = Op.save("api_key", value);
        StoredSecrets.written(dir, e.id, List.of(Op.save("api_key", "first-value")));
        SecretVariables.Pending pending = SecretVariables.store(dir, e.id,
                List.of(Op.move("api_key", "b"), Op.save("api_key", value)));
        assertThat(pending.overwritten()).as("the fixture holds a value to print").containsEntry("api_key", "first-value");
        Resolved resolved = new Resolved(Map.of("api_key", value), List.of(), Map.of("api_key", value));
        e.variables.put("was_secret", value);
        VariableEdits.Plan plan = new VariableEdits.Plan(Map.of("was_secret", value), Set.of("api_key"), List.of(save));
        VariableEdits.Row row = new VariableEdits.Row("api_key", true, value);
        ImportMerge.Outcome outcome = new ImportMerge.Outcome(e, 1, false, false, List.of(),
                Map.of("api_key", value), List.of());
        PostmanCodec.ImportedEnvironment imported = new PostmanCodec.ImportedEnvironment("E",
                Map.of("api_key", value), Set.of("api_key"), List.of());
        PostmanCodec.Imported collection = new PostmanCodec.Imported("C", List.of(),
                Map.of("api_key", value), Set.of("api_key"), List.of());

        for (Object carrier : List.of(save, pending, resolved, plan, row, outcome, imported, collection)) {
            assertThat(carrier.toString()).as(carrier.getClass().getSimpleName())
                    .doesNotContain(value).doesNotContain("first-value").contains("api_key");
        }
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
