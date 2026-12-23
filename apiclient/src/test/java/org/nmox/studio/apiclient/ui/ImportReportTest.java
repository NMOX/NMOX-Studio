package org.nmox.studio.apiclient.ui;

import java.awt.Component;
import java.awt.Container;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The import report: what an import could not bring across whole, kept on
 * screen until the user closes it. It replaced notes joined into a strip
 * that clears after 2.5 seconds.
 */
class ImportReportTest {

    private static <T extends Component> List<T> all(Container root, Class<T> type) {
        List<T> out = new ArrayList<>();
        for (Component c : root.getComponents()) {
            if (type.isInstance(c)) {
                out.add(type.cast(c));
            }
            if (c instanceof Container cc) {
                out.addAll(all(cc, type));
            }
        }
        return out;
    }

    @Test
    @DisplayName("the strip says a report exists and how many notes it holds, and carries none of them")
    void theStripCarriesNoNotes() {
        String summary = "Imported \"Pet API\": 12 requests.";
        assertThat(ImportReport.stripLine(summary, List.of())).isEqualTo(summary);
        assertThat(ImportReport.stripLine(summary, List.of("Me: pre-request script not run.")))
                .isEqualTo(summary + " Import report: 1 note.");
        assertThat(ImportReport.stripLine(summary, List.of("a", "b", "c")))
                .isEqualTo(summary + " Import report: 3 notes.");
    }

    @Test
    @DisplayName("one note per line, after the summary; a note's own line break does not make a second line")
    void oneNotePerLine() {
        String text = ImportReport.text("Imported 2 requests.",
                List.of("first", "A request\r\n   named on two lines: pre-request script not run.", "third"));
        assertThat(text.split("\n", -1)).containsExactly(
                "Imported 2 requests.",
                "",
                "• first",
                "• A request named on two lines: pre-request script not run.",
                "• third");
    }

    @Test
    @DisplayName("the notes are shown as text in a named, read-only area: imported markup is never rendered")
    void importedTextIsNeverMarkup() throws Exception {
        JPanel[] made = new JPanel[1];
        String hostile = "<html><img src=\"http://attacker.example/x.png\"><b>Me</b>: pre-request script not run.";
        SwingUtilities.invokeAndWait(() -> made[0] = ImportReport.panel("<html>Imported.", List.of(hostile, "second")));
        List<JTextArea> areas = all(made[0], JTextArea.class);
        assertThat(areas).hasSize(1);
        JTextArea area = areas.get(0);
        assertThat(area.getText()).isEqualTo("<html>Imported.\n\n• " + hostile + "\n• second");
        assertThat(area.isEditable()).isFalse();
        assertThat(area.getAccessibleContext().getAccessibleName()).isEqualTo("Import report");
        assertThat(all(made[0], JLabel.class)).as("a label would render a leading <html>").isEmpty();
    }

    @Test
    @DisplayName("a long report scrolls instead of growing off the screen")
    void aLongReportScrolls() throws Exception {
        List<String> many = new ArrayList<>();
        for (int i = 0; i < 300; i++) {
            many.add("Request " + i + ": pre-request script not run.");
        }
        JPanel[] made = new JPanel[1];
        SwingUtilities.invokeAndWait(() -> made[0] = ImportReport.panel("Imported.", many));
        JTextArea area = all(made[0], JTextArea.class).get(0);
        assertThat(area.getRows()).isEqualTo(ImportReport.MAX_ROWS);
        assertThat(area.getLineCount()).as("and every note is in it").isEqualTo(302);
        assertThat(all(made[0], javax.swing.JScrollPane.class)).hasSize(1);
    }

    @Test
    @DisplayName("Copy is there, and named for assistive technology by what it copies")
    void copyIsNamed() throws Exception {
        JPanel[] made = new JPanel[1];
        SwingUtilities.invokeAndWait(() -> made[0] = ImportReport.panel("Imported.", List.of("a note")));
        List<JButton> buttons = all(made[0], JButton.class).stream()
                .filter(b -> !b.getClass().getName().startsWith("javax.swing.plaf")).toList();
        assertThat(buttons).hasSize(1);
        assertThat(buttons.get(0).getText()).isEqualTo("Copy");
        assertThat(buttons.get(0).getAccessibleContext().getAccessibleName()).isEqualTo("Copy the import report");
        assertThat(buttons.get(0).getActionListeners()).hasSize(1);
    }
}
