package org.nmox.studio.apiclient.ui;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.api.ImportMerge;
import org.nmox.studio.apiclient.api.SecretLedger;
import org.nmox.studio.apiclient.api.SecretVariables;
import org.nmox.studio.apiclient.api.SecretVariables.Op;
import org.nmox.studio.apiclient.api.StoredSecrets;
import org.nmox.studio.apiclient.api.VariableEdits;
import org.nmox.studio.apiclient.api.WorkspaceIO;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.MARKER;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.everythingUnder;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.file;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.first;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.strip;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.workspace;

/**
 * The IDE dies in the middle of an edit to a secret.
 *
 * <p>Such an edit is three steps: the keychain takes what is new, the file
 * is written, the keychain gives up what the file no longer names. A write
 * that is refused or fails has its own words and its own way back
 * ({@link SecretEditsWindowTest}); a crash has neither, because nothing is
 * left running to take it. So each test stops the edit dead between two
 * steps, opens a new window over the same folder, and asks two things: is a
 * value in a file it was not in before, and is any value LOST?
 *
 * <p>The price of the second is an entry the keychain keeps and no file
 * names. That is chosen: the IDE deletes no value nobody asked it to.
 */
class SecretCrashTest {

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
        fx.close();
    }

    /** The IDE starts again over the same folder, twice. */
    private void restartTwice() throws Exception {
        fx.loaded(dir);
        fx.loaded(dir);
    }

    private String fileText() throws Exception {
        return Files.readString(file(dir), StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("a crash after the keychain has a plain variable's value and before the file drops it: the file is what it was, Send works as before, and the keychain's copy stays")
    void markingAPlainVariableSecret() throws Exception {
        Environment onDisk = fx.workspaceOnDisk(dir, "/pets");
        Workspace w = WorkspaceIO.load(dir);
        Environment env = w.environments.get(0);
        env.secrets.clear();
        env.secrets.add("other"); // a secret of its own: the file records the environment's id
        env.variables.put("api_key", MARKER);
        WorkspaceIO.save(dir, w);
        String before = fileText();
        List<VariableEdits.Row> rows = VariableEdits.rows(env);
        rows.stream().filter(r -> "api_key".equals(r.name)).findFirst().orElseThrow().secret = true;

        SecretVariables.store(dir, env.id, VariableEdits.plan(env, rows).ops()); // and the IDE dies here

        assertThat(env.id).isEqualTo(onDisk.id);
        assertThat(StoredSecrets.slot(dir, env.id, "api_key")).isEqualTo(MARKER);
        assertThat(fileText()).isEqualTo(before);
        ApiClientTopComponent again = fx.loaded(dir);
        fx.send(again);
        assertThat(fx.seen).as("still the plain variable it was").containsExactly("/pets?key=" + MARKER + " | "
                + MARKER + " | null");

        restartTwice();
        assertThat(StoredSecrets.slot(dir, env.id, "api_key")).as("nobody deleted it").isEqualTo(MARKER);
        assertThat(StoredSecrets.defined(dir, env.id)).as("and the ledger says it is there").containsExactly("api_key");
    }

    @Test
    @DisplayName("a crash before the file has an environment's FIRST secret: the value is in no file, and the keychain entry, under an id the file never got, stays")
    void anEnvironmentsFirstSecret() throws Exception {
        fx.workspaceOnDisk(dir, "/pets");
        Workspace w = WorkspaceIO.load(dir);
        w.environments.get(0).secrets.clear();
        WorkspaceIO.save(dir, w);
        assertThat(fileText()).as("the fixture: no secret, so no id").doesNotContain("\"secrets\"");
        Environment env = WorkspaceIO.load(dir).environments.get(0);

        SecretVariables.store(dir, env.id, List.of(Op.save("api_key", MARKER))); // and the IDE dies here

        ApiClientTopComponent again = fx.loaded(dir);
        assertThat(workspace(again).environments.get(0).id).as("the id is minted again: nothing names the old slot")
                .isNotEqualTo(env.id);
        assertThat(everythingUnder(dir.toPath()) + everythingUnder(personal)).doesNotContain(MARKER);
        assertThat(StoredSecrets.slot(dir, env.id, "api_key")).isEqualTo(MARKER);

        restartTwice();
        assertThat(StoredSecrets.slot(dir, env.id, "api_key")).isEqualTo(MARKER);
    }

    @Test
    @DisplayName("a crash after the file is written and before the keychain lets go (removed, renamed, unticked): what the file still names works, and no entry it no longer names is lost")
    void afterTheFileAndBeforeTheDeletes() throws Exception {
        Environment onDisk = fx.workspaceOnDisk(dir, "/pets");
        StoredSecrets.written(dir, onDisk.id, List.of(Op.save("api_key", MARKER), Op.save("removed", "removed-value-1"),
                Op.save("renamed", "renamed-value-2"), Op.save("unticked", "unticked-value-3")));
        StoredSecrets.allow(dir, onDisk.id, "api_key", fx.host());

        SecretVariables.store(dir, onDisk.id, List.of(Op.delete("removed"), Op.move("renamed", "now_called"),
                Op.delete("unticked")));
        Workspace w = WorkspaceIO.load(dir);
        w.environments.get(0).secrets.add("now_called");
        w.environments.get(0).variables.put("unticked", "unticked-value-3"); // the person asked for it in the file
        WorkspaceIO.save(dir, w); // and the IDE dies here

        ApiClientTopComponent again = fx.loaded(dir);
        fx.send(again);
        assertThat(fx.seen).hasSize(1);
        assertThat(fx.asked).isEmpty();
        assertThat(StoredSecrets.slot(dir, onDisk.id, "now_called")).isEqualTo("renamed-value-2");
        for (String left : List.of("removed", "renamed", "unticked")) {
            assertThat(StoredSecrets.slot(dir, onDisk.id, left)).as(left).isNotEmpty();
        }
        assertThat(everythingUnder(dir.toPath())).doesNotContain(MARKER).doesNotContain("removed-value-1")
                .doesNotContain("renamed-value-2");

        restartTwice();
        for (String left : List.of("removed", "renamed", "unticked")) {
            assertThat(StoredSecrets.slot(dir, onDisk.id, left)).as(left).isNotEmpty();
        }
        assertThat(StoredSecrets.slot(dir, onDisk.id, "api_key")).as("still listed: kept").isEqualTo(MARKER);
        assertThat(StoredSecrets.slot(dir, onDisk.id, "now_called")).isEqualTo("renamed-value-2");
    }

    @Test
    @DisplayName("a crash in the middle of an import that brings secrets: neither the file nor this person's state has a value, and the keychain entries stay")
    void anImport() throws Exception {
        fx.workspaceOnDisk(dir, "/pets");
        String before = fileText();
        Workspace model = WorkspaceIO.load(dir);
        ImportMerge.Outcome merged = ImportMerge.environment(model, "Staging",
                Map.of("base_url", "https://staging.example.com", "client_secret", "IMPORTED-VALUE-77"), Set.of());

        SecretVariables.store(dir, merged.target().id, merged.ops()); // and the IDE dies here

        assertThat(fileText()).isEqualTo(before);
        assertThat(everythingUnder(dir.toPath()) + everythingUnder(personal)).doesNotContain("IMPORTED-VALUE-77");
        assertThat(StoredSecrets.slot(dir, merged.target().id, "client_secret")).isEqualTo("IMPORTED-VALUE-77");

        restartTwice();
        assertThat(StoredSecrets.slot(dir, merged.target().id, "client_secret")).isEqualTo("IMPORTED-VALUE-77");
    }

    @Test
    @DisplayName("the same import twice: the second overwrites no secret, stores nothing, and leaves no value in the file")
    void theSameImportTwice() throws Exception {
        fx.workspaceOnDisk(dir, "/pets");
        ApiClientTopComponent window = fx.loaded(dir);
        for (String value : new String[]{"IMPORTED-VALUE-77", "SECOND-VALUE-88"}) {
            Request r = new Request();
            r.name = "I";
            r.url = "{{base_url}}/pets?k={{client_secret}}";
            fx.onEdt(window, () -> window.importExport.applyCollectionImport("Shop", new ArrayList<>(List.of(r)),
                    Map.of("client_secret", value), List.of(), false));
            fx.settle(window);
        }

        List<Environment> holding = workspace(window).environments.stream()
                .filter(e -> e.secrets.contains("client_secret")).toList();
        List<String> kept = new ArrayList<>();
        for (Environment e : holding) {
            kept.add(StoredSecrets.slot(dir, e.id, "client_secret"));
            assertThat(e.variables).doesNotContainKey("client_secret");
        }
        assertThat(kept).as("the first import's value is untouched; the second's went to its own environment")
                .containsExactly("IMPORTED-VALUE-77", "SECOND-VALUE-88");
        assertThat(everythingUnder(dir.toPath()) + everythingUnder(personal)).doesNotContain("IMPORTED-VALUE-77")
                .doesNotContain("SECOND-VALUE-88");
    }

    @Test
    @DisplayName("a crash between a typed token's keychain entry and the file: the token is in no file, and the request the file does hold still finds it")
    void aTypedToken() throws Exception {
        fx.workspaceOnDisk(dir, "/pets");
        ApiClientTopComponent window = fx.loaded(dir);
        Request r = first(window);
        String[] inKeychainAtTheWrite = {null};
        window.fileWriter = (target, content) -> {
            inKeychainAtTheWrite[0] = org.nmox.studio.apiclient.api.ApiSecrets.readToken(dir, r.id);
            assertThat(content).doesNotContain("typed-token-123456");
            throw new java.io.IOException("the IDE died here");
        };
        fx.onEdt(window, () -> {
            r.url = "{{base_url}}/pets";
            r.headers.clear();
            r.authType = org.nmox.studio.apiclient.model.ApiModel.AuthType.BEARER;
            r.authToken = "typed-token-123456";
        });
        fx.save(window);

        assertThat(inKeychainAtTheWrite[0]).as("the keychain first, then the file").isEqualTo("typed-token-123456");
        assertThat(everythingUnder(dir.toPath()) + everythingUnder(personal)).doesNotContain("typed-token-123456");
        ApiClientTopComponent again = fx.loaded(dir);
        fx.onEdt(again, () -> {
            try {
                Request same = first(again);
                same.url = "{{base_url}}/pets";
                same.headers.clear();
                same.authType = org.nmox.studio.apiclient.model.ApiModel.AuthType.BEARER;
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        fx.send(again);
        assertThat(fx.seen).as(strip(again)).containsExactly("/pets | null | Bearer typed-token-123456");
    }
}
