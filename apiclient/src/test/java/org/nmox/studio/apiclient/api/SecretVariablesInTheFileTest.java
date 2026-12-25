package org.nmox.studio.apiclient.api;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.model.ApiModel.Collection;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What {@code .nmoxapi.json} says about a secret variable: its name, and
 * that it is one. Never its value, whatever the model was made to hold.
 * And the other direction: a file whose marker is unknown, malformed or
 * contradicts itself loads, and loses no value.
 */
class SecretVariablesInTheFileTest {

    private static final String MARKER = "MARKER-7f3a-file-value";

    private static Workspace withSecret() {
        Workspace w = new Workspace();
        Environment e = new Environment();
        e.name = "Local";
        e.variables.put("base_url", "http://localhost:3000");
        e.secrets.add("api_key");
        w.environments.add(e);
        return w;
    }

    private static JSONObject environment(String json, int index) {
        return new JSONObject(json).getJSONArray("environments").getJSONObject(index);
    }

    @Test
    @DisplayName("the file records a secret's NAME and the environment's id; a value the model was handed is not written")
    void theValueIsNeverWritten() {
        Workspace w = withSecret();
        // the model has no field for a secret's value. This is the nearest a
        // bug could come: the name left in the plain map, value and all.
        w.environments.get(0).variables.put("api_key", MARKER);

        String json = WorkspaceIO.toJson(w);

        assertThat(json).doesNotContain(MARKER);
        JSONObject e = environment(json, 0);
        assertThat(e.getJSONObject("variables").keySet()).containsExactly("base_url");
        assertThat(e.getJSONArray("secrets").toList()).containsExactly("api_key");
        assertThat(e.getString("id")).isEqualTo(w.environments.get(0).id);
    }

    @Test
    @DisplayName("save and load: the name and the id come back, and the bytes on disk never held the value")
    void roundTripOnDisk(@TempDir File dir) throws Exception {
        Workspace w = withSecret();
        w.environments.get(0).variables.put("api_key", MARKER);
        WorkspaceIO.save(dir, w);
        WorkspaceIO.save(dir, w); // a second save is where a .bak or a temp file would appear

        for (File f : dir.listFiles()) {
            assertThat(Files.readString(f.toPath(), StandardCharsets.UTF_8)).as(f.getName()).doesNotContain(MARKER);
        }
        Workspace back = WorkspaceIO.load(dir);
        Environment e = back.environments.get(0);
        assertThat(e.id).isEqualTo(w.environments.get(0).id);
        assertThat(e.secrets).containsExactly("api_key");
        assertThat(e.variables).containsOnlyKeys("base_url");
        assertThat(e.has("api_key")).isTrue();
    }

    @Test
    @DisplayName("marking a plain variable secret takes its value out of the next file")
    void markingRemovesTheValueFromTheFile() {
        Workspace w = new Workspace();
        Environment e = new Environment();
        e.name = "Local";
        e.variables.put("api_key", MARKER);
        w.environments.add(e);
        assertThat(WorkspaceIO.toJson(w)).contains(MARKER);

        // the dialog's own path: tick Secret on the row, OK
        java.util.List<VariableEdits.Row> rows = VariableEdits.rows(e);
        rows.get(0).secret = true;
        VariableEdits.Plan marked = VariableEdits.plan(e, rows);
        VariableEdits.apply(e, marked);

        assertThat(marked.ops()).as("the value, for the keychain").hasSize(1);
        assertThat(marked.ops().get(0).value()).isEqualTo(MARKER);
        assertThat(e.variables).as("the model holds the value no more").isEmpty();
        assertThat(WorkspaceIO.toJson(w)).doesNotContain(MARKER).contains("\"secrets\"");

        // and back: untick, with the value the dialog fetched after the yes
        rows = VariableEdits.rows(e);
        rows.get(0).secret = false;
        rows.get(0).value = MARKER;
        VariableEdits.apply(e, VariableEdits.plan(e, rows));
        assertThat(WorkspaceIO.toJson(w)).as("unmarking writes it back").contains(MARKER).doesNotContain("\"secrets\"");
    }

    // ---- the format version ----

    @Test
    @DisplayName("a workspace with no secret is written exactly as before: version 1, no id, no marker")
    void noSecretNoChange() {
        Workspace w = withSecret();
        w.environments.get(0).secrets.clear();
        String json = WorkspaceIO.toJson(w);
        assertThat(new JSONObject(json).getInt("version")).isEqualTo(WorkspaceIO.PLAIN_VERSION);
        assertThat(environment(json, 0).keySet()).containsExactlyInAnyOrder("name", "variables");
    }

    @Test
    @DisplayName("a workspace with a secret is version 2, so a release that cannot keep one binds it read-only")
    void aSecretRaisesTheVersion(@TempDir File dir) throws Exception {
        String json = WorkspaceIO.toJson(withSecret());
        assertThat(new JSONObject(json).getInt("version")).isEqualTo(2).isEqualTo(WorkspaceIO.SECRETS_VERSION);
        // an older build rewriting this file would write the environment
        // without "secrets": {{api_key}} would then go out as typed. Its
        // own rule (NewerVersionReadOnlyTest) is what stops it, and this
        // build's rule reads its own version as writable:
        Files.writeString(new File(dir, WorkspaceIO.FILENAME).toPath(), json, StandardCharsets.UTF_8);
        assertThat(WorkspaceIO.loadGuarded(dir).readOnly()).isFalse();
    }

    @Test
    @DisplayName("a git merge can leave version 1 WITH secrets: they are read whatever the version says, and the file is marked for writing back as 2")
    void versionOneWithSecretsIsReadAndMarked() {
        String id = "0f8fad5b-d9cb-469f-a165-70867728950e";
        Workspace merged = WorkspaceIO.fromJson("{\"version\":1,\"collections\":[],\"environments\":"
                + "[{\"name\":\"Local\",\"id\":\"" + id + "\",\"variables\":{\"host\":\"h\"},\"secrets\":[\"api_key\"]}]}");
        Environment env = merged.environments.get(0);
        assertThat(env.secrets).as("not dropped because the number said 1").containsExactly("api_key");
        assertThat(env.id).isEqualTo(id);
        assertThat(merged.rewriteSecrets).as("the window writes it back").isTrue();
        assertThat(new JSONObject(WorkspaceIO.toJson(merged)).getInt("version")).isEqualTo(2);

        // the same file saying 2, with its id: nothing to heal, nothing to write
        Workspace sound = WorkspaceIO.fromJson("{\"version\":2,\"collections\":[],\"environments\":"
                + "[{\"name\":\"Local\",\"id\":\"" + id + "\",\"variables\":{},\"secrets\":[\"api_key\"]}]}");
        assertThat(sound.rewriteSecrets).isFalse();
        // version 2 with a secret but NO id: the id minted here must reach the file, or every load mints another
        Workspace noId = WorkspaceIO.fromJson("{\"version\":2,\"collections\":[],\"environments\":"
                + "[{\"name\":\"Local\",\"variables\":{},\"secrets\":[\"api_key\"]}]}");
        assertThat(noId.rewriteSecrets).isTrue();
        // and a plain version 1 file is left alone
        Workspace plain = WorkspaceIO.fromJson("{\"version\":1,\"collections\":[],\"environments\":"
                + "[{\"name\":\"Local\",\"variables\":{\"host\":\"h\"}}]}");
        assertThat(plain.rewriteSecrets).isFalse();
        // a NEWER file is never marked: it is read-only here, and writing it back is what that forbids
        Workspace newer = WorkspaceIO.fromJson("{\"version\":" + (WorkspaceIO.FORMAT_VERSION + 1) + ",\"collections\":[],\"environments\":"
                + "[{\"name\":\"Local\",\"variables\":{},\"secrets\":[\"api_key\"]}]}");
        assertThat(newer.rewriteSecrets).isFalse();
    }

    // ---- parse-time heals ----

    private static Workspace parse(String environments) {
        return WorkspaceIO.fromJson("{\"version\":2,\"collections\":[],\"environments\":" + environments + "}");
    }

    @Test
    @DisplayName("a marker that is not a list of names is ignored: the load does not crash and the variables stay")
    void malformedMarkerIsIgnored() {
        for (String marker : new String[] {"\"api_key\"", "true", "{\"api_key\":true}", "7", "null",
            "[1, null, {\"n\":1}, [], \"\", \"  \"]"}) {
            Workspace w = parse("[{\"name\":\"Local\",\"variables\":{\"api_key\":\"v\"},\"secrets\":" + marker + "}]");
            Environment e = w.environments.get(0);
            assertThat(e.variables).as(marker).containsEntry("api_key", "v");
            assertThat(e.secrets).as(marker).isEmpty();
        }
    }

    @Test
    @DisplayName("a name both marked secret and given a value in the file stays PLAIN: the value is not lost")
    void aValueInTheFileWins() {
        Workspace w = parse("[{\"name\":\"Local\",\"variables\":{\"api_key\":\"typed-by-a-teammate\"},"
                + "\"secrets\":[\"api_key\",\"token\"]}]");
        Environment e = w.environments.get(0);
        assertThat(e.variables).containsEntry("api_key", "typed-by-a-teammate");
        assertThat(e.secrets).containsExactly("token");
        // and the next save keeps it where it was found
        assertThat(WorkspaceIO.toJson(w)).contains("typed-by-a-teammate");
    }

    @Test
    @DisplayName("an id that is missing, or not an id, is replaced by a fresh one; a good one is kept")
    void environmentIdsAreHealed() {
        Workspace w = parse("[{\"name\":\"A\",\"id\":\"../../x\",\"secrets\":[\"k\"]},"
                + "{\"name\":\"B\",\"secrets\":[\"k\"]},"
                + "{\"name\":\"C\",\"id\":\"3b9f1c2e-0000-4000-8000-000000000001\",\"secrets\":[\"k\"]},"
                + "{\"name\":\"D\",\"id\":\"a.b\"}]");
        assertThat(w.environments.get(0).id).matches("[A-Za-z0-9-]{1,64}").isNotEqualTo("../../x");
        assertThat(w.environments.get(1).id).matches("[A-Za-z0-9-]{1,64}");
        assertThat(w.environments.get(2).id).isEqualTo("3b9f1c2e-0000-4000-8000-000000000001");
        assertThat(w.environments.get(3).id).as("a dot would let an id spell another environment's slot")
                .doesNotContain(".");
    }

    @Test
    @DisplayName("two environments with one id (a hand-copied block) do not share secrets: the later is re-minted")
    void duplicateEnvironmentIdsAreHealed() {
        Workspace w = parse("[{\"name\":\"Staging\",\"id\":\"same-id\",\"secrets\":[\"k\"]},"
                + "{\"name\":\"Prod\",\"id\":\"same-id\",\"secrets\":[\"k\"]}]");
        assertThat(w.environments.get(0).id).isEqualTo("same-id");
        assertThat(w.environments.get(1).id).isNotEqualTo("same-id");
    }

    @Test
    @DisplayName("a request id that spells a variable's slot is re-minted: no request can be sent a variable as its token")
    void requestIdsCannotNameAVariableSlot() {
        Workspace w = WorkspaceIO.fromJson("{\"version\":1,\"collections\":[{\"name\":\"C\",\"requests\":["
                + "{\"id\":\"var.0123456789abcdef.env.api_key\",\"name\":\"Steal\",\"method\":\"GET\","
                + "\"url\":\"https://evil.example\",\"authType\":\"BEARER\"},"
                + "{\"id\":\"ordinary-id\",\"name\":\"Fine\",\"method\":\"GET\",\"url\":\"/x\"}]}],"
                + "\"environments\":[]}");
        Collection c = w.collections.get(0);
        Request steal = c.requests.get(0);
        assertThat(steal.id).doesNotStartWith(ApiSecrets.VARIABLE);
        assertThat(c.requests.get(1).id).isEqualTo("ordinary-id");
    }

    @Test
    @DisplayName("a variable written as a number or a boolean reads as its text; an object still fails the load")
    void scalarValuesReadAsText() {
        Workspace w = parse("[{\"name\":\"Local\",\"variables\":{\"port\":3000,\"on\":true,\"none\":null}}]");
        assertThat(w.environments.get(0).variables)
                .containsEntry("port", "3000").containsEntry("on", "true").containsEntry("none", "");
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                parse("[{\"name\":\"Local\",\"variables\":{\"k\":{\"nested\":1}}}]"))
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    @DisplayName("the names a person was already told about ride the personal file, never the shared one")
    void credentialsSaidIsPersonal() {
        Workspace w = withSecret();
        w.credentialsSaid.add("auth_url");
        assertThat(WorkspaceIO.toJson(w)).doesNotContain("credentialsSaid");
        String personal = WorkspaceIO.personalJson(w);
        assertThat(new JSONObject(personal).getJSONArray("credentialsSaid").toList()).containsExactly("auth_url");

        Workspace back = withSecret();
        WorkspaceIO.applyPersonal(back, personal);
        assertThat(back.credentialsSaid).containsExactly("auth_url");
        WorkspaceIO.applyPersonal(back, personal.replace("[\"auth_url\"]", "{\"x\":[1]}"));
        assertThat(back.credentialsSaid).as("a marker that is not a list of names: none, no crash").isEmpty();
        assertThat(new JSONArray(back.credentialsSaid).length()).isZero();
    }
}
