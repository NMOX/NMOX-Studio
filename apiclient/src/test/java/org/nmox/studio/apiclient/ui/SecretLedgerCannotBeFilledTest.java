package org.nmox.studio.apiclient.ui;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JPasswordField;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.api.ApiSecrets;
import org.nmox.studio.apiclient.api.SecretLedger;
import org.nmox.studio.apiclient.api.StoredSecrets;
import org.nmox.studio.apiclient.api.VariableEdits;
import org.nmox.studio.apiclient.api.WorkspaceIO;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;
import org.nmox.studio.core.util.PersonalState;

import static org.assertj.core.api.Assertions.assertThat;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.field;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.strip;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.workspace;

/**
 * The shared file cannot fill the ledger, and a ledger that cannot be
 * written is said, once, and never means a send without a question.
 *
 * <p>A review put ten request ids of a hundred kilobytes in a file. The
 * ledger grew to its limit, every later write failed in silence, a value
 * the person set read "no value on this machine", and three sends to one
 * host asked three times.
 */
class SecretLedgerCannotBeFilledTest {

    private static final String LEDGER = "api-secrets";

    @TempDir
    Path personal;
    @TempDir
    File dir;

    private SecretWindowFixture fx;

    @BeforeEach
    void isolate() throws Exception {
        fx = new SecretWindowFixture(personal);
    }

    @AfterEach
    void restore() {
        StoredSecrets.forgetUnwritten();
        fx.close();
    }

    private long ledgerBytes() throws Exception {
        String text = PersonalState.read(dir, LEDGER);
        return text == null ? 0 : text.length();
    }

    private void setKey(ApiClientTopComponent window, String value) throws Exception {
        Environment env = workspace(window).environments.get(0);
        List<VariableEdits.Row> rows = VariableEdits.rows(env);
        rows.stream().filter(r -> r.name.equals("api_key")).forEach(r -> r.value = value);
        fx.onEdt(window, () -> window.applyVariableEdits(env, VariableEdits.plan(env, rows)));
        fx.settle(window);
    }

    private void bearer(ApiClientTopComponent window, String path, String token) throws Exception {
        Request r = SecretWindowFixture.first(window);
        JPasswordField auth = (JPasswordField) field(window, "authField");
        fx.onEdt(window, () -> {
            r.url = fx.host() + path;
            r.headers.clear();
            r.authType = AuthType.BEARER;
            auth.setText(token);
        });
        fx.settle(window);
    }

    @Test
    @DisplayName("q5, s1: ten request ids of a hundred kilobytes, one of them typed a token for: the ledger stays small, a value set is there, and a host is asked about once")
    void hugeIdsDoNotFillIt() throws Exception {
        fx.workspaceOnDisk(dir, "/pets");
        Workspace w = WorkspaceIO.load(dir);
        for (int i = 0; i < 10; i++) {
            Request r = new Request();
            r.name = "x" + i;
            r.id = i + "x".repeat(104_700);
            w.collections.get(0).requests.add(r);
        }
        WorkspaceIO.save(dir, w);
        ApiClientTopComponent window = fx.loaded(dir);

        assertThat(ledgerBytes()).as("ten ids, each a hash").isPositive().isLessThan(4_000);
        setKey(window, "FAKE-VALUE-12345");
        for (int i = 0; i < 3; i++) {
            fx.send(window);
        }
        assertThat(fx.seen).hasSize(3).allMatch(line -> line.contains("| FAKE-VALUE-12345 |"));
        assertThat(fx.asked).as("three sends to one host").hasSize(1);

        fx.asked.clear();
        bearer(window, "/t", "FAKE-TOKEN-12345");
        for (int i = 0; i < 3; i++) {
            fx.send(window);
        }
        assertThat(fx.asked).as("a token, three sends to one host").hasSize(1);
        assertThat(fx.seen).hasSize(6);
        assertThat(fx.noticed).isEmpty();
        assertThat(ledgerBytes()).isLessThan(4_000);
    }

    @Test
    @DisplayName("huge environment ids and variable names are hashed too, and are still told apart")
    void hugeNamesAreHashed() throws Exception {
        String env = "e".repeat(200_000);
        String one = "n".repeat(200_000) + "1";
        String two = "n".repeat(200_000) + "2";
        StoredSecrets.written(dir, env, List.of(
                org.nmox.studio.apiclient.api.SecretVariables.Op.save(one, "v1")));
        StoredSecrets.allow(dir, env, one, fx.host());

        assertThat(SecretLedger.defined(dir, env, List.of(one, two))).containsExactly(one);
        assertThat(StoredSecrets.hosts(dir, env, one)).containsExactly(fx.host());
        assertThat(StoredSecrets.hosts(dir, env, two)).isEmpty();
        assertThat(ledgerBytes()).isLessThan(1_000);
    }

    @Test
    @DisplayName("a host name no real host has is not recorded: such a request with a secret is refused, not asked about")
    void aHugeHostIsNotRecorded() {
        assertThat(SecretLedger.originOf("https://" + "a".repeat(100_000) + ".example.com/")).isNull();
        assertThat(SecretLedger.originOf("https://" + "a.".repeat(100) + "example.com/")).isNotNull();
    }

    @Test
    @DisplayName("thousands of tokens written into the file's requests do not push out a place a token has been, or a variable's")
    void manyTokensInTheFileStayBounded() throws Exception {
        StoredSecrets.written(dir, "e", List.of(
                org.nmox.studio.apiclient.api.SecretVariables.Op.save("mine", "v")));
        SecretLedger.allowToken(dir, "mine", fx.host());
        List<String> planted = new ArrayList<>();
        for (int i = 0; i < 20_000; i++) {
            planted.add("planted-request-" + i);
        }

        SecretLedger.settle(dir, planted);

        assertThat(SecretLedger.tokenHosts(dir, "mine")).containsExactly(fx.host());
        assertThat(StoredSecrets.defined(dir, "e")).containsExactly("mine");
        assertThat(new org.json.JSONObject(PersonalState.read(dir, LEDGER)).getJSONObject("requests").length())
                .isLessThanOrEqualTo(501);
    }

    @Test
    @DisplayName("a ledger already at the limit is cut to what fits: what has been nowhere goes, a variable's name stays, and the write succeeds")
    void aFullLedgerIsCutToFit() throws Exception {
        org.json.JSONObject requests = new org.json.JSONObject();
        for (int i = 0; i < 9; i++) {
            requests.put(i + "x".repeat(116_000), new org.json.JSONObject().put("hosts", new org.json.JSONArray()));
        }
        requests.put("been", new org.json.JSONObject().put("hosts", new org.json.JSONArray().put(fx.host())));
        String full = new org.json.JSONObject().put("version", 3).put("requests", requests).put("environments",
                new org.json.JSONObject().put("e", new org.json.JSONObject().put("api_key",
                        new org.json.JSONObject().put("hosts", new org.json.JSONArray())))).toString();
        assertThat(PersonalState.fits(full)).as("the fixture is one that can be read").isTrue();
        assertThat(PersonalState.fits(full + "z".repeat(30_000))).as("and nearly full").isFalse();
        PersonalState.write(dir, LEDGER, full);

        List<String> ids = new ArrayList<>();
        for (int i = 0; i < 500; i++) {
            ids.add(i + "-" + "i".repeat(58));
        }
        SecretLedger.knownIds(dir, ids);
        SecretLedger.allowToken(dir, "another", fx.otherHost());

        assertThat(fx.noticed).isEmpty();
        assertThat(StoredSecrets.defined(dir, "e")).containsExactly("api_key");
        assertThat(SecretLedger.tokenHosts(dir, "been")).containsExactly(fx.host());
        assertThat(SecretLedger.tokenHosts(dir, "another")).containsExactly(fx.otherHost());
    }

    // ---- a ledger that cannot be written ----

    /** The ledger's own file is a folder with something in it: no write can replace it. */
    private void makeUnwritable() throws Exception {
        Path file = PersonalState.fileFor(dir, LEDGER);
        Files.deleteIfExists(file);
        Files.createDirectories(file.resolve("in-the-way"));
    }

    @Test
    @DisplayName("it cannot be written: told ONCE, with what it means; every new host is still asked about; a yes holds until the IDE closes, and is asked for again after")
    void aLedgerThatCannotBeWrittenIsSaidOnce() throws Exception {
        fx.workspaceOnDisk(dir, "/pets");
        ApiClientTopComponent window = fx.loaded(dir);
        makeUnwritable();
        bearer(window, "/t", "FAKE-TOKEN-12345");

        fx.send(window);
        fx.send(window);

        assertThat(fx.asked).as("asked, and once").hasSize(1);
        assertThat(fx.seen).hasSize(2);
        assertThat(fx.noticed).as("told once").hasSize(1);
        assertThat(fx.noticed.get(0)).startsWith("API Studio cannot record where this project’s secrets were sent | The"
                + " file " + PersonalState.fileFor(dir, LEDGER)).endsWith(" could not be written. Until it can, a host"
                + " you agree to is remembered only while NMOX Studio is open, and a new value that replaces a saved"
                + " token or secret variable is not saved in the keychain: you would have to type it again after a"
                + " restart. Check the free space on the disk and who may write to that folder.");

        Request r = SecretWindowFixture.first(window);
        fx.onEdt(window, () -> r.url = fx.otherHost() + "/elsewhere");
        fx.answer = false;
        fx.send(window);
        assertThat(fx.asked).as("another host asks").hasSize(2);
        assertThat(fx.otherSeen).isEmpty();

        // the IDE closed and opened: nothing was recorded, so it asks
        fx.save(window);
        StoredSecrets.forgetUnwritten();
        fx.asked.clear();
        ApiClientTopComponent again = fx.loaded(dir);
        Request mine = SecretWindowFixture.first(again);
        fx.onEdt(again, () -> mine.url = fx.host() + "/t");
        fx.send(again);
        assertThat(fx.asked).hasSize(1);
    }

    @Test
    @org.junit.jupiter.api.condition.DisabledOnOs(value = org.junit.jupiter.api.condition.OS.WINDOWS,
            disabledReason = "NOT_PORTED(163): Java cannot make a folder read-only there, and the test does it that way")
    @DisplayName("what is on disk still says where the OLD token may go: the new one is not put in its slot, is asked about, and goes there once the ledger can be written")
    void aReplacementIsNotStoredWhileTheOldApprovalsStand() throws Exception {
        fx.workspaceOnDisk(dir, "/pets");
        ApiClientTopComponent window = fx.loaded(dir);
        bearer(window, "/t", "OLD-TOKEN-0001");
        fx.send(window);
        fx.save(window);
        String id = SecretWindowFixture.first(window).id;
        Path file = PersonalState.fileFor(dir, LEDGER);
        File folder = file.getParent().toFile();
        fx.asked.clear();
        org.junit.jupiter.api.Assumptions.assumeTrue(folder.setWritable(false) && !folder.canWrite(),
                "a folder this account cannot be kept out of");
        try {
            JPasswordField auth = (JPasswordField) field(window, "authField");
            Request r = SecretWindowFixture.first(window);
            fx.onEdt(window, () -> {
                r.url = fx.otherHost() + "/t"; // typed for another place than the old one's
                auth.setText("NEW-TOKEN-0002");
                r.url = fx.host() + "/t";
            });
            fx.save(window);
            assertThat(ApiSecrets.readToken(dir, id).equals("OLD-TOKEN-0001")).as("the slot keeps the old one").isTrue();

            fx.send(window);
            fx.send(window);
            assertThat(fx.asked).as("the new value, though the old one had been there; and once").hasSize(1);
            assertThat(fx.asked.get(0).token().been()).isEmpty();
            assertThat(fx.seen.get(2)).endsWith("Bearer NEW-TOKEN-0002");
            assertThat(fx.noticed).hasSize(1);
        } finally {
            assertThat(folder.setWritable(true)).isTrue();
        }
        fx.save(window);
        assertThat(ApiSecrets.readToken(dir, id).equals("NEW-TOKEN-0002")).isTrue();
        assertThat(SecretLedger.tokenHosts(dir, id)).as("nothing of the old one's").isEmpty();
    }

    @Test
    @org.junit.jupiter.api.condition.DisabledOnOs(value = org.junit.jupiter.api.condition.OS.WINDOWS,
            disabledReason = "NOT_PORTED(163): Java cannot make a folder read-only there, and the test does it that way")
    @DisplayName("a secret variable that replaces one whose approvals are on disk is not stored either, and the strip says the edit was not applied")
    void aVariableIsNotReplacedWhileTheOldApprovalsStand() throws Exception {
        Environment onDisk = fx.workspaceOnDisk(dir, "/pets");
        ApiClientTopComponent window = fx.loaded(dir);
        setKey(window, "OLD-KEY-0001");
        fx.send(window);
        File folder = PersonalState.fileFor(dir, LEDGER).getParent().toFile();
        org.junit.jupiter.api.Assumptions.assumeTrue(folder.setWritable(false) && !folder.canWrite(),
                "a folder this account cannot be kept out of");
        try {
            setKey(window, "NEW-KEY-0002");
            assertThat(StoredSecrets.slot(dir, onDisk.id, "api_key").equals("OLD-KEY-0001")).isTrue();
            assertThat(strip(window)).isNotBlank().doesNotContain("KEY-000");
            assertThat(fx.noticed).anyMatch(n -> n.startsWith("API Studio cannot record"));
        } finally {
            assertThat(folder.setWritable(true)).isTrue();
        }
    }
}
