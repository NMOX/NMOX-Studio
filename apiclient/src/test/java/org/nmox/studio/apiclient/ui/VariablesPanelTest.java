package org.nmox.studio.apiclient.ui;

import java.awt.Component;
import java.awt.Container;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javax.swing.AbstractButton;
import javax.swing.JPasswordField;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import javax.swing.text.JTextComponent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.apiclient.api.SecretVariables.Op;
import org.nmox.studio.apiclient.api.VariableEdits;
import org.nmox.studio.apiclient.api.VariableEdits.Row;
import org.nmox.studio.apiclient.model.ApiModel.Environment;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The Variables dialog's panel and its table: what a secret looks like,
 * what reading one takes, and what unticking Secret asks first. The
 * keychain is a map in the test; the panel never reads one itself.
 */
class VariablesPanelTest {

    private static final String VALUE = "MARKER-0d4b-dialog";

    private static Environment env() {
        Environment e = new Environment();
        e.name = "Local";
        e.variables.put("base_url", "http://localhost:3000");
        e.variables.put("api_key", "plain-k");
        e.secrets.add("token");
        return e;
    }

    /** A panel over {@link #env}, its keychain reads and its questions recorded. */
    private static final class Fixture {
        final Environment env = env();
        final List<List<String>> reads = new ArrayList<>();
        final List<String> asked = new ArrayList<>();
        boolean answer = true;
        VariablesPanel panel;

        Fixture() throws Exception {
            SwingUtilities.invokeAndWait(() -> panel = new VariablesPanel(VariableEdits.rows(env),
                    (names, back) -> {
                        reads.add(List.copyOf(names));
                        back.accept(Map.of("token", VALUE));
                    },
                    name -> {
                        asked.add(name);
                        return answer;
                    }));
        }

        VariablesTableModel model() {
            return panel.model();
        }

        int rowOf(String name) {
            for (int i = 0; i < model().getRowCount(); i++) {
                if (name.equals(model().getValueAt(i, VariablesTableModel.NAME))) {
                    return i;
                }
            }
            throw new AssertionError("no row " + name);
        }

        void onEdt(Runnable body) throws Exception {
            SwingUtilities.invokeAndWait(body);
            SwingUtilities.invokeAndWait(() -> { }); // the deferred question
        }
    }

    private static void collect(Container c, List<Component> out) {
        for (Component child : c.getComponents()) {
            out.add(child);
            if (child instanceof Container cc) {
                collect(cc, out);
            }
        }
    }

    // ---- what is shown ----

    @Test
    @DisplayName("three columns, Name, Value and Secret; a secret's value is drawn as the mask and nothing was read to draw it")
    void aSecretIsMasked() throws Exception {
        Fixture f = new Fixture();
        VariablesTableModel m = f.model();
        assertThat(List.of(m.getColumnName(0), m.getColumnName(1), m.getColumnName(2)))
                .containsExactly("Name", "Value", "Secret");
        assertThat(m.getColumnClass(VariablesTableModel.SECRET)).isEqualTo(Boolean.class);
        assertThat(m.getValueAt(f.rowOf("api_key"), VariablesTableModel.VALUE)).isEqualTo("plain-k");
        assertThat(m.getValueAt(f.rowOf("token"), VariablesTableModel.VALUE)).isEqualTo(VariablesTableModel.MASK);
        assertThat(m.getValueAt(f.rowOf("token"), VariablesTableModel.SECRET)).isEqualTo(true);
        assertThat(f.reads).as("opening the dialog asks no keychain for anything").isEmpty();
    }

    @Test
    @DisplayName("the panel says where a secret is kept, in one line of plain text")
    void thePanelSaysWhereSecretsAreKept() throws Exception {
        Fixture f = new Fixture();
        List<Component> all = new ArrayList<>();
        collect(f.panel, all);
        assertThat(all).filteredOn(c -> c instanceof JTextComponent && !(c instanceof JPasswordField))
                .extracting(c -> ((JTextComponent) c).getText())
                .contains("The value of a secret variable is kept in this machine’s keychain, never in"
                        + " .nmoxapi.json: the file records its name only, and each teammate sets their own.");
    }

    @Test
    @DisplayName("every control carries an accessible name: the table, each button, the reveal box, each Secret checkbox by variable")
    void everyControlIsNamed() throws Exception {
        Fixture f = new Fixture();
        List<Component> all = new ArrayList<>();
        collect(f.panel, all);
        List<String> unnamed = new ArrayList<>();
        int buttons = 0;
        for (Component c : all) {
            if (c instanceof AbstractButton b && !b.getClass().getName().startsWith("javax.swing.plaf")) {
                buttons++;
                String name = b.getAccessibleContext().getAccessibleName();
                if (name == null || name.isBlank()) {
                    unnamed.add(b.getText());
                }
            }
        }
        assertThat(buttons).as("Add, Remove, Show secret values").isGreaterThanOrEqualTo(3);
        assertThat(unnamed).isEmpty();
        JTable table = f.panel.table();
        assertThat(table.getAccessibleContext().getAccessibleName()).isEqualTo("Environment variables");
        assertThat(f.panel.revealBox().getAccessibleContext().getAccessibleName()).isEqualTo("Show secret values");

        // the name an accessible cell reads: the renderer's own component
        int row = f.rowOf("token");
        Component tick = table.getCellRenderer(row, VariablesTableModel.SECRET).getTableCellRendererComponent(
                table, true, false, false, row, VariablesTableModel.SECRET);
        assertThat(tick.getAccessibleContext().getAccessibleName()).isEqualTo("Secret: token");
        int plain = f.rowOf("api_key");
        Component other = table.getCellRenderer(plain, VariablesTableModel.SECRET).getTableCellRendererComponent(
                table, false, false, false, plain, VariablesTableModel.SECRET);
        assertThat(other.getAccessibleContext().getAccessibleName()).isEqualTo("Secret: api_key");
    }

    @Test
    @DisplayName("a masked cell edits in a password field that starts EMPTY; a plain cell edits as text")
    void theMaskedEditorHoldsNothing() throws Exception {
        Fixture f = new Fixture();
        f.onEdt(() -> {
            JTable table = f.panel.table();
            int row = f.rowOf("token");
            Component editor = table.getCellEditor(row, VariablesTableModel.VALUE).getTableCellEditorComponent(
                    table, table.getValueAt(row, VariablesTableModel.VALUE), true, row, VariablesTableModel.VALUE);
            assertThat(editor).isInstanceOf(JPasswordField.class);
            assertThat(((JPasswordField) editor).getPassword()).as("neither the mask nor the value").isEmpty();
            assertThat(editor.getAccessibleContext().getAccessibleName()).isEqualTo("Value");

            int plain = f.rowOf("api_key");
            Component text = table.getCellEditor(plain, VariablesTableModel.VALUE).getTableCellEditorComponent(
                    table, "plain-k", true, plain, VariablesTableModel.VALUE);
            assertThat(text).isNotInstanceOf(JPasswordField.class);
        });
    }

    // ---- edits ----

    @Test
    @DisplayName("an empty commit in a masked cell changes nothing; typed text replaces the value")
    void typingInAMaskedCell() throws Exception {
        Fixture f = new Fixture();
        f.onEdt(() -> {
            int row = f.rowOf("token");
            f.model().setValueAt("", row, VariablesTableModel.VALUE);
            assertThat(f.model().row(row).hidden()).as("a stray double-click cannot blank a credential").isTrue();
            assertThat(f.model().plan(f.env).ops()).isEmpty();

            f.model().setValueAt("retyped", row, VariablesTableModel.VALUE);
            assertThat(f.model().getValueAt(row, VariablesTableModel.VALUE)).as("still drawn as the mask")
                    .isEqualTo(VariablesTableModel.MASK);
            assertThat(f.model().plan(f.env).ops()).containsExactly(Op.save("token", "retyped"));
        });
    }

    @Test
    @DisplayName("ticking Secret on a plain variable masks it and plans its move to the keychain, with no question asked")
    void tickingSecret() throws Exception {
        Fixture f = new Fixture();
        f.onEdt(() -> f.model().setValueAt(true, f.rowOf("api_key"), VariablesTableModel.SECRET));
        assertThat(f.asked).isEmpty();
        assertThat(f.model().getValueAt(f.rowOf("api_key"), VariablesTableModel.VALUE))
                .isEqualTo(VariablesTableModel.MASK);
        VariableEdits.Plan plan = f.model().plan(f.env);
        assertThat(plan.plain()).doesNotContainKey("api_key");
        assertThat(plan.ops()).containsExactly(Op.save("api_key", "plain-k"));
    }

    @Test
    @DisplayName("unticking Secret asks first, naming the variable; a No leaves it a secret and reads nothing")
    void untickingAsksAndNoKeepsTheSecret() throws Exception {
        Fixture f = new Fixture();
        f.answer = false;
        f.onEdt(() -> f.model().setValueAt(false, f.rowOf("token"), VariablesTableModel.SECRET));

        assertThat(f.asked).containsExactly("token");
        assertThat(f.reads).as("no yes, no read").isEmpty();
        assertThat(f.model().getValueAt(f.rowOf("token"), VariablesTableModel.SECRET)).isEqualTo(true);
        assertThat(f.model().plan(f.env).ops()).isEmpty();
        assertThat(f.model().plan(f.env).plain().values()).doesNotContain(VALUE);
    }

    @Test
    @DisplayName("unticking Secret and answering Yes fetches that one value and plans it into the file")
    void untickingWithYesMovesTheValueBack() throws Exception {
        Fixture f = new Fixture();
        f.onEdt(() -> f.model().setValueAt(false, f.rowOf("token"), VariablesTableModel.SECRET));

        assertThat(f.asked).containsExactly("token");
        assertThat(f.reads).containsExactly(List.of("token"));
        VariableEdits.Plan plan = f.model().plan(f.env);
        assertThat(plan.plain()).containsEntry("token", VALUE);
        assertThat(plan.secrets()).isEmpty();
        assertThat(plan.ops()).containsExactly(Op.delete("token"));
    }

    @Test
    @DisplayName("a variable ticked and unticked in one sitting goes back without a question: its value never left the file")
    void aChangeOfMindIsNotAQuestion() throws Exception {
        Fixture f = new Fixture();
        f.onEdt(() -> f.model().setValueAt(true, f.rowOf("api_key"), VariablesTableModel.SECRET));
        f.onEdt(() -> f.model().setValueAt(false, f.rowOf("api_key"), VariablesTableModel.SECRET));
        assertThat(f.asked).isEmpty();
        assertThat(f.model().plan(f.env).plain()).containsEntry("api_key", "plain-k");
        assertThat(f.model().plan(f.env).ops()).isEmpty();
    }

    // ---- reveal ----

    @Test
    @DisplayName("Show secret values is the explicit read: it asks for the hidden names, shows them, and hides them again unchanged")
    void revealAndMaskAgain() throws Exception {
        Fixture f = new Fixture();
        f.onEdt(() -> f.panel.setRevealed(true));
        assertThat(f.reads).containsExactly(List.of("token"));
        assertThat(f.model().getValueAt(f.rowOf("token"), VariablesTableModel.VALUE)).isEqualTo(VALUE);
        assertThat(f.model().plan(f.env).ops()).as("seeing is not changing").isEmpty();

        f.onEdt(() -> f.panel.setRevealed(false));
        assertThat(f.model().getValueAt(f.rowOf("token"), VariablesTableModel.VALUE))
                .isEqualTo(VariablesTableModel.MASK);
        f.onEdt(() -> f.panel.setRevealed(true));
        assertThat(f.reads).as("already loaded: not read twice").hasSize(1);
    }

    @Test
    @DisplayName("a value typed before the reveal is the user's and survives it")
    void aTypedValueSurvivesTheReveal() throws Exception {
        Fixture f = new Fixture();
        f.onEdt(() -> {
            f.model().setValueAt("typed-first", f.rowOf("token"), VariablesTableModel.VALUE);
            f.panel.setRevealed(true);
        });
        assertThat(f.reads).as("nothing hidden is left to read").isEmpty();
        assertThat(f.model().getValueAt(f.rowOf("token"), VariablesTableModel.VALUE)).isEqualTo("typed-first");
    }

    // ---- names ----

    @Test
    @DisplayName("a second variable of one name is refused as it is typed, and the panel says so")
    void duplicateNamesAreRefused() throws Exception {
        Fixture f = new Fixture();
        List<String> problems = new ArrayList<>();
        Consumer<String> sink = problems::add;
        f.onEdt(() -> {
            f.model().onProblem(sink);
            f.model().setValueAt(" token ", f.rowOf("api_key"), VariablesTableModel.NAME);
        });
        assertThat(f.model().getValueAt(1, VariablesTableModel.NAME)).isEqualTo("api_key");
        assertThat(problems).containsExactly(null,
                "A variable named \"token\" already exists — the name was not changed.");
    }

    @Test
    @DisplayName("OK pressed before the keychain answered an untick WAITS for it: the untick is in the plan, not dropped")
    void okWaitsForTheKeychainsAnswer() throws Exception {
        Environment env = env();
        List<Consumer<Map<String, String>>> unanswered = new ArrayList<>();
        VariablesPanel[] panel = new VariablesPanel[1];
        List<VariableEdits.Plan> closedWith = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            // a keychain that has not answered yet: the answer is held
            panel[0] = new VariablesPanel(VariableEdits.rows(env), (names, back) -> unanswered.add(back), name -> true);
            VariablesTableModel model = panel[0].model();
            model.setValueAt(false, 2, VariablesTableModel.SECRET);
            assertThat(model.getValueAt(2, VariablesTableModel.NAME)).isEqualTo("token");
        });
        // the untick's question and its read are one event later (the panel
        // defers them out of the table's own commit); OK is a later event still
        SwingUtilities.invokeAndWait(() -> {
            VariablesTableModel model = panel[0].model();
            assertThat(model.getValueAt(2, VariablesTableModel.SECRET))
                    .as("still ticked: the value is not here yet").isEqualTo(true);

            // OK, now, before the answer
            panel[0].commitEdit();
            panel[0].whenAnswered(() -> closedWith.add(panel[0].model().plan(env)));
            assertThat(closedWith).as("OK did not read the rows with the tick still on").isEmpty();

            // the keychain answers
            assertThat(unanswered).hasSize(1);
            unanswered.get(0).accept(Map.of("token", VALUE));
        });

        assertThat(closedWith).hasSize(1);
        VariableEdits.Plan plan = closedWith.get(0);
        assertThat(plan.secrets()).as("the untick is in what OK applied").isEmpty();
        assertThat(plan.plain()).containsEntry("token", VALUE);
        assertThat(plan.ops()).containsExactly(Op.delete("token"));
    }

    @Test
    @DisplayName("with nothing asked of the keychain, OK runs at once; with two reads out, it runs after the second")
    void okRunsWhenEveryReadIsBack() throws Exception {
        Environment env = env();
        env.secrets.add("password");
        List<Consumer<Map<String, String>>> unanswered = new ArrayList<>();
        List<String> ran = new ArrayList<>();
        VariablesPanel[] made = new VariablesPanel[1];
        SwingUtilities.invokeAndWait(() -> {
            made[0] = new VariablesPanel(VariableEdits.rows(env),
                    (names, back) -> unanswered.add(back), name -> true);
            made[0].whenAnswered(() -> ran.add("at once"));
            assertThat(ran).containsExactly("at once");

            made[0].model().setValueAt(false, 2, VariablesTableModel.SECRET);
            made[0].model().setValueAt(false, 3, VariablesTableModel.SECRET);
        });
        SwingUtilities.invokeAndWait(() -> {
            VariablesPanel panel = made[0];
            assertThat(unanswered).hasSize(2);
            panel.whenAnswered(() -> ran.add("after both"));
            unanswered.get(0).accept(Map.of("token", VALUE));
            assertThat(ran).as("one answer of two").containsExactly("at once");
            unanswered.get(1).accept(Map.of("password", "p"));
            assertThat(ran).containsExactly("at once", "after both");
        });
    }

    @Test
    @DisplayName("Add makes an empty plain row; Remove takes a row out, and a removed secret is planned out of the keychain")
    void addAndRemove() throws Exception {
        Fixture f = new Fixture();
        f.onEdt(() -> {
            int at = f.model().add();
            f.model().setValueAt("region", at, VariablesTableModel.NAME);
            f.model().setValueAt("eu", at, VariablesTableModel.VALUE);
            f.model().remove(f.rowOf("token"));
            f.model().remove(99); // out of range: nothing
        });
        VariableEdits.Plan plan = f.model().plan(f.env);
        assertThat(plan.plain()).containsEntry("region", "eu");
        assertThat(plan.secrets()).isEmpty();
        assertThat(plan.ops()).containsExactly(Op.delete("token"));
    }

    @Test
    @DisplayName("a secret with no value on this machine says so in place of the dots, until one is typed; showing the values and an open edit are left alone")
    void noValueHere() throws Exception {
        Fixture f = new Fixture();
        f.onEdt(() -> {
            VariablesTableModel m = f.model();
            int token = f.rowOf("token");
            int plain = f.rowOf("api_key");
            assertThat(m.getValueAt(token, VariablesTableModel.VALUE)).as("before it is known").isEqualTo(VariablesTableModel.MASK);
            JTable table = f.panel.table();
            table.setRowSelectionInterval(plain, plain);
            table.editCellAt(plain, VariablesTableModel.VALUE);
            ((JTextComponent) table.getEditorComponent()).setText("half-typ");
            m.noValue(java.util.Set.of("token", "api_key"));
            assertThat(table.isEditing()).as("the answer arrives while somebody types").isTrue();
            assertThat(table.getSelectedRow()).isEqualTo(plain);
            table.getCellEditor().cancelCellEditing();
            assertThat(m.getValueAt(token, VariablesTableModel.VALUE)).isEqualTo("Not set on this machine");
            assertThat(m.getValueAt(plain, VariablesTableModel.VALUE)).isEqualTo("plain-k");
            table.editCellAt(token, VariablesTableModel.VALUE);
            assertThat(((JPasswordField) table.getEditorComponent()).getPassword()).as("the words are not a value").isEmpty();
            table.getCellEditor().stopCellEditing();
            assertThat(m.row(token).value).isNull();
            m.setValueAt("renamed", token, VariablesTableModel.NAME);
            assertThat(m.getValueAt(token, VariablesTableModel.VALUE)).isEqualTo("Not set on this machine");
            m.reveal(Map.of());
            assertThat(m.getValueAt(token, VariablesTableModel.VALUE)).as("shown, there is nothing to edit but nothing").isEqualTo("");
            m.mask();
            m.setValueAt(VALUE, token, VariablesTableModel.VALUE);
            assertThat(m.getValueAt(token, VariablesTableModel.VALUE)).isEqualTo(VariablesTableModel.MASK);
        });
        assertThat(f.reads).isEmpty();
    }
}
