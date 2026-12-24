package org.nmox.studio.apiclient.api;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.apiclient.api.SecretVariables.Op;
import org.nmox.studio.apiclient.api.VariableEdits.Plan;
import org.nmox.studio.apiclient.api.VariableEdits.Row;
import org.nmox.studio.apiclient.model.ApiModel.Environment;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What the Variables dialog's OK means for the model and for the keychain,
 * row by row. Pure: the plan is data, so each rule is read off it.
 */
class VariableEditsTest {

    private static Environment env() {
        Environment e = new Environment();
        e.name = "Local";
        e.variables.put("base_url", "http://localhost:3000");
        e.variables.put("api_key", "plain-k");
        e.secrets.add("token");
        e.secrets.add("password");
        return e;
    }

    private static Row row(List<Row> rows, String name) {
        return rows.stream().filter(r -> name.equals(r.name)).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("the rows: plain variables with their values, then secrets with NO value loaded")
    void rowsHoldNoSecretValue() {
        List<Row> rows = VariableEdits.rows(env());
        assertThat(rows).extracting(r -> r.name).containsExactly("base_url", "api_key", "token", "password");
        assertThat(row(rows, "api_key").value).isEqualTo("plain-k");
        assertThat(row(rows, "token").value).as("opening the dialog reads no keychain").isNull();
        assertThat(row(rows, "token").hidden()).isTrue();
        assertThat(row(rows, "api_key").hidden()).isFalse();
    }

    @Test
    @DisplayName("OK with nothing changed: the same environment, and the keychain is not touched")
    void untouchedIsANoOp() {
        Environment e = env();
        Plan plan = VariableEdits.plan(e, VariableEdits.rows(e));
        assertThat(plan.plain()).containsExactly(
                Map.entry("base_url", "http://localhost:3000"), Map.entry("api_key", "plain-k"));
        assertThat(plan.secrets()).containsExactly("token", "password");
        assertThat(plan.ops()).isEmpty();
    }

    @Test
    @DisplayName("marking a plain variable secret: its value is saved to the keychain and leaves the plain map")
    void markingMovesTheValueToTheKeychain() {
        Environment e = env();
        List<Row> rows = VariableEdits.rows(e);
        row(rows, "api_key").secret = true;

        Plan plan = VariableEdits.plan(e, rows);

        assertThat(plan.plain()).containsOnlyKeys("base_url");
        assertThat(plan.plain().values()).doesNotContain("plain-k");
        assertThat(plan.secrets()).containsExactly("api_key", "token", "password");
        assertThat(plan.ops()).containsExactly(Op.save("api_key", "plain-k"));

        VariableEdits.apply(e, plan);
        assertThat(e.variables).containsOnlyKeys("base_url");
        assertThat(e.secrets).containsExactly("api_key", "token", "password");
        assertThat(WorkspaceIO.toJson(workspace(e))).doesNotContain("plain-k");
    }

    private static org.nmox.studio.apiclient.model.ApiModel.Workspace workspace(Environment e) {
        var w = new org.nmox.studio.apiclient.model.ApiModel.Workspace();
        w.environments.add(e);
        return w;
    }

    @Test
    @DisplayName("a secret made plain: its fetched value goes into the plain map and the keychain entry is deleted")
    void unmarkingWritesTheValueBack() {
        Environment e = env();
        List<Row> rows = VariableEdits.rows(e);
        Row token = row(rows, "token");
        token.secret = false;
        token.value = "fetched-from-keychain";

        Plan plan = VariableEdits.plan(e, rows);

        assertThat(plan.plain()).containsEntry("token", "fetched-from-keychain");
        assertThat(plan.secrets()).containsExactly("password");
        assertThat(plan.ops()).containsExactly(Op.delete("token"));
    }

    @Test
    @DisplayName("a secret retyped is saved; shown and left alone it is not written again")
    void retypedIsSavedShownIsNot() {
        Environment e = env();
        List<Row> rows = VariableEdits.rows(e);
        Row token = row(rows, "token");
        token.value = "new-t";
        Row password = row(rows, "password");
        password.loaded = "seen";
        password.value = "seen";

        assertThat(VariableEdits.plan(e, rows).ops()).containsExactly(Op.save("token", "new-t"));

        password.value = "edited-after-seeing";
        assertThat(VariableEdits.plan(e, rows).ops())
                .containsExactly(Op.save("token", "new-t"), Op.save("password", "edited-after-seeing"));
    }

    @Test
    @DisplayName("a secret renamed carries its value; renamed AND retyped, the old slot is emptied and the new one saved")
    void renamesMoveTheValue() {
        Environment e = env();
        List<Row> rows = VariableEdits.rows(e);
        row(rows, "token").name = "access_token";
        Plan moved = VariableEdits.plan(e, rows);
        assertThat(moved.secrets()).containsExactly("access_token", "password");
        assertThat(moved.ops()).containsExactly(Op.move("token", "access_token"));

        Row renamed = row(rows, "access_token");
        renamed.value = "typed";
        assertThat(VariableEdits.plan(e, rows).ops())
                .containsExactly(Op.delete("token"), Op.save("access_token", "typed"));
    }

    @Test
    @DisplayName("a removed secret is deleted from the keychain; a removed plain variable owes it nothing")
    void removedSecretsAreForgotten() {
        Environment e = env();
        List<Row> rows = VariableEdits.rows(e);
        rows.remove(row(rows, "token"));
        rows.remove(row(rows, "api_key"));

        Plan plan = VariableEdits.plan(e, rows);

        assertThat(plan.plain()).containsOnlyKeys("base_url");
        assertThat(plan.secrets()).containsExactly("password");
        assertThat(plan.ops()).containsExactly(Op.delete("token"));
    }

    @Test
    @DisplayName("a new secret row saves its value; with no value its slot is emptied, so nothing left there becomes its")
    void newSecretRows() {
        Environment e = env();
        List<Row> rows = VariableEdits.rows(e);
        Row fresh = new Row(null, false, "v-new");
        fresh.name = "client_secret";
        fresh.secret = true;
        rows.add(fresh);
        Row empty = new Row(null, false, "");
        empty.name = "later";
        empty.secret = true;
        rows.add(empty);

        Plan plan = VariableEdits.plan(e, rows);

        assertThat(plan.secrets()).containsExactly("token", "password", "client_secret", "later");
        // a secret added with no value EMPTIES its slot: whatever an older
        // variable of that name left there must not become this one's value
        assertThat(plan.ops()).containsExactly(Op.save("client_secret", "v-new"), Op.clear("later"));
        assertThat(plan.touchesSecrets(e)).isTrue();
        assertThat(VariableEdits.plan(e, VariableEdits.rows(e)).touchesSecrets(e))
                .as("an OK that changed nothing touches no secret").isFalse();
    }

    @Test
    @DisplayName("a row with no name is not a variable, and of two rows with one name the first is kept")
    void namelessAndDuplicateRows() {
        Environment e = new Environment();
        Row blank = new Row(null, false, "orphan");
        blank.name = "   ";
        Row first = new Row(null, false, "one");
        first.name = " host ";
        Row second = new Row(null, false, "two");
        second.name = "host";
        second.secret = true;

        Plan plan = VariableEdits.plan(e, List.of(blank, first, second));

        assertThat(plan.plain()).containsExactly(Map.entry("host", "one"));
        assertThat(plan.secrets()).isEmpty();
        assertThat(plan.ops()).as("the second row's value goes nowhere, least of all the keychain").isEmpty();
    }

    @Test
    @DisplayName("removing a secret and adding a new one of the same name: the new value wins (delete, then save)")
    void replaceUnderOneName() {
        Environment e = env();
        List<Row> rows = VariableEdits.rows(e);
        rows.remove(row(rows, "token"));
        Row again = new Row(null, false, "second-life");
        again.name = "token";
        again.secret = true;
        rows.add(again);

        Plan plan = VariableEdits.plan(e, rows);

        assertThat(plan.ops()).containsExactlyInAnyOrder(Op.save("token", "second-life"), Op.delete("token"));
        // and SecretVariables.store writes the new value and leaves the name
        // out of what is emptied after the file write, whatever the order
        // (SecretVariablesTest.swapAndReplaceInOneBatch)
    }
}
