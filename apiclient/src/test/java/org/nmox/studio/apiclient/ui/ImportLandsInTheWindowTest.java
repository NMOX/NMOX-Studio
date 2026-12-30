package org.nmox.studio.apiclient.ui;

import java.awt.Component;
import java.awt.Container;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.api.PostmanCodec;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;
import org.nmox.studio.core.util.PersonalState;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * An import, driven through the REAL window: what the selector shows
 * afterwards, what the strip says, and where the notes went.
 *
 * <p>Read before this test existed: an imported Postman environment was added to the
 * model and never to the selector, so it could not be picked until the
 * workspace was reloaded; and every importer joined its notes into a strip
 * that clears after 2.5 seconds. The dialog itself needs a screen, so the
 * window's {@code reportDialog} seam stands in for it here; that every
 * importer reaches the seam is {@link ImportReportWiringTest}'s half.
 */
class ImportLandsInTheWindowTest {

    @TempDir
    Path personal;

    private boolean keyringWas;

    @BeforeEach
    void personalStateInTemp() {
        PersonalState.setBaseForTest(personal);
        // an import can store a secret variable now: never in the OS keychain
        keyringWas = org.nmox.studio.apiclient.api.MemoryKeyring.force();
    }

    @AfterEach
    void restore() {
        PersonalState.setBaseForTest(null);
        org.nmox.studio.apiclient.api.MemoryKeyring.restore(keyringWas);
    }

    private static Object field(Object target, String name) throws Exception {
        Field f = ApiClientTopComponent.class.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(target);
    }

    /** The window bound to an empty {@code dir} (so: the starter workspace), dialogs captured. */
    private static ApiClientTopComponent loaded(File dir, List<List<String>> reports) throws Exception {
        String home = System.getProperty("user.home");
        System.setProperty("user.home", dir.getAbsolutePath());
        try {
            ApiClientTopComponent[] made = new ApiClientTopComponent[1];
            SwingUtilities.invokeAndWait(() -> {
                made[0] = new ApiClientTopComponent();
                made[0].reportDialog = (summary, notes) -> {
                    List<String> report = new ArrayList<>();
                    report.add(summary);
                    report.addAll(notes);
                    reports.add(report);
                };
                try {
                    Method load = ApiClientTopComponent.class.getDeclaredMethod("loadWorkspace");
                    load.setAccessible(true);
                    load.invoke(made[0]);
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
            return made[0];
        } finally {
            System.setProperty("user.home", home);
        }
    }

    /** Runs on the EDT, lets the deferred dialog dispatch, and stops the autosave the edit armed. */
    private static void onEdt(ApiClientTopComponent window, Runnable body) throws Exception {
        SwingUtilities.invokeAndWait(body);
        // An import that brings a secret is not finished when the body
        // returns: the keychain lane stores, hands the file write to the
        // event thread, and that goes to the save lane. Left running, it
        // wrote into the @TempDir while JUnit was deleting it (seen once in
        // a full reactor run: "Failed to delete temp directory ... api").
        Field saves = ApiClientTopComponent.class.getDeclaredField("SAVES");
        saves.setAccessible(true);
        for (int round = 0; round < 3; round++) {
            window.awaitSecrets();
            SwingUtilities.invokeAndWait(() -> { });
            ((org.nmox.studio.core.util.SaveLane) saves.get(null)).flush(5, java.util.concurrent.TimeUnit.SECONDS);
            SwingUtilities.invokeAndWait(() -> { });
        }
        SwingUtilities.invokeAndWait(() -> {
            try {
                ((Timer) field(window, "saveDebounce")).stop();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
    }

    private static List<String> shown(JComboBox<?> combo) {
        List<String> names = new ArrayList<>();
        for (int i = 0; i < combo.getItemCount(); i++) {
            names.add(String.valueOf(combo.getItemAt(i)));
        }
        return names;
    }

    private static Map<String, String> vars(String... kv) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put(kv[i], kv[i + 1]);
        }
        return m;
    }

    @Test
    @DisplayName("an imported environment is in the selector at once, selected — no reload")
    void importedEnvironmentIsSelectable(@TempDir File dir) throws Exception {
        List<List<String>> reports = new ArrayList<>();
        ApiClientTopComponent window = loaded(dir, reports);
        JComboBox<?> combo = (JComboBox<?>) field(window, "envCombo");
        assertThat(shown(combo)).as("the starter workspace").containsExactly("Local");

        PostmanCodec.ImportedEnvironment got = PostmanCodec.parseEnvironment("""
                {"name":"Staging","values":[{"key":"host","value":"https://staging.example.com","enabled":true}]}""");
        onEdt(window, () -> window.importExport.applyEnvironmentImport(got));

        assertThat(shown(combo)).containsExactly("Local", "Staging");
        assertThat(combo.getSelectedItem()).isEqualTo("Staging");
        Workspace w = (Workspace) field(window, "workspace");
        assertThat(w.activeEnvironment).isEqualTo("Staging");
        assertThat(((JLabel) field(window, "statusLabel")).getText())
                .isEqualTo("Created environment \"Staging\": 1 variable.");
        assertThat(reports).as("nothing was lost, so nothing interrupts").isEmpty();
    }

    @Test
    @DisplayName("an import's notes go to the report, whole; the strip only says the report exists")
    void notesGoToTheReportNotTheStrip(@TempDir File dir) throws Exception {
        List<List<String>> reports = new ArrayList<>();
        ApiClientTopComponent window = loaded(dir, reports);
        PostmanCodec.Imported got = PostmanCodec.parse("""
                {"info":{"name":"Pet API"},
                 "variable":[{"key":"base_url","value":"https://api.example.com"},{"key":"api_key","value":"k"}],
                 "item":[{"name":"List","event":[{"listen":"prerequest","script":{"exec":["x();"]}}],
                          "request":{"method":"GET","url":"{{base_url}}/pets"}}]}""");
        onEdt(window, () -> window.importExport.applyCollectionImport(got.name(), got.requests(), got.variables(), got.notes(), false));

        JComboBox<?> combo = (JComboBox<?>) field(window, "envCombo");
        assertThat(shown(combo)).as("the disputed base_url brought the collection its own environment")
                .containsExactly("Local", "Pet API");
        assertThat(combo.getSelectedItem()).isEqualTo("Pet API");
        String strip = ((JLabel) field(window, "statusLabel")).getText();
        assertThat(strip).isEqualTo("Imported \"Pet API\": 1 request, 2 variables into Pet API. Import report: 3 notes.");
        assertThat(reports).hasSize(1);
        assertThat(reports.get(0)).hasSize(4);
        assertThat(reports.get(0).get(0)).isEqualTo("Imported \"Pet API\": 1 request, 2 variables into Pet API.");
        assertThat(reports.get(0).get(1)).as("where the variables went leads")
                .startsWith("\"Local\" already gives a different value to: base_url.");
        assertThat(reports.get(0).get(2)).as("3.14.0 said: imported as plain text, a variable has no keychain slot")
                .isEqualTo("Stored as secret variables: api_key. Their values are in this machine's keychain,"
                        + " not in .nmoxapi.json. The file records the names only: each teammate sets their own"
                        + " in Variables…");
        assertThat(reports.get(0).get(3)).isEqualTo("List: pre-request script not run — the Postman sandbox does not run here.");

        // and it is so: the model holds the name, the keychain the value
        Workspace w = (Workspace) field(window, "workspace");
        org.nmox.studio.apiclient.model.ApiModel.Environment pet = w.active();
        assertThat(pet.variables).containsOnlyKeys("base_url");
        assertThat(pet.secrets).containsExactly("api_key");
        Field saves = ApiClientTopComponent.class.getDeclaredField("SAVES");
        saves.setAccessible(true);
        ((org.nmox.studio.core.util.SaveLane) saves.get(null)).flush(5, java.util.concurrent.TimeUnit.SECONDS);
        assertThat(org.nmox.studio.apiclient.api.SecretVariables.read(dir, pet.id, List.of("api_key")))
                .containsEntry("api_key", "k");
    }

    @Test
    @DisplayName("the door to a second environment sits in the toolbar, named")
    void theEnvironmentsDoorIsThere(@TempDir File dir) throws Exception {
        ApiClientTopComponent window = loaded(dir, new ArrayList<>());
        List<JButton> doors = new ArrayList<>();
        collect(window, doors);
        assertThat(doors).extracting(JButton::getText).contains("Environments…");
        JButton door = doors.stream().filter(b -> "Environments…".equals(b.getText())).findFirst().orElseThrow();
        assertThat(door.getAccessibleContext().getAccessibleName()).isEqualTo("Add, rename or delete an environment");
        assertThat(door.getActionListeners()).hasSize(1);
    }

    private static void collect(Container c, List<JButton> out) {
        for (Component child : c.getComponents()) {
            if (child instanceof JButton b) {
                out.add(b);
            }
            if (child instanceof Container cc) {
                collect(cc, out);
            }
        }
    }
}
