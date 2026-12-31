package org.nmox.studio.apiclient.ui;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.api.FormFiles;
import org.nmox.studio.apiclient.api.WorkspaceIO;
import org.nmox.studio.apiclient.model.ApiModel.Collection;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Part;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;

import static org.assertj.core.api.Assertions.assertThat;

/** A form in the real window: which file is asked about, what goes out, and the Body tab. */
class FormWindowTest {

    @TempDir
    Path personal;
    @TempDir
    File project;

    private final List<FormFiles.Ask> asked = Collections.synchronizedList(new ArrayList<>());
    private volatile SecretHosts.Answer answer = SecretHosts.Answer.SEND;

    private static Request upload(String name, String file) {
        Request r = new Request();
        r.name = name;
        r.method = "POST";
        r.url = "{{base}}/store/" + name;
        r.sendsForm = true;
        r.form.add(new Part("title", "hello", false));
        r.form.add(new Part("photo", file, true));
        return r;
    }

    private ApiClientTopComponent open(SecretWindowFixture f, Request... requests) throws Exception {
        Workspace w = new Workspace();
        Collection c = new Collection();
        c.name = "Shop";
        c.requests.addAll(List.of(requests));
        w.collections.add(c);
        Environment env = new Environment();
        env.name = "Local";
        env.variables.put("base", "http://127.0.0.1:" + f.port);
        w.environments.add(env);
        w.activeEnvironment = "Local";
        WorkspaceIO.save(project, w);
        ApiClientTopComponent window = f.loaded(project);
        window.fileQuestion = ask -> {
            asked.add(ask);
            return answer;
        };
        edt(() -> {
            SecretWindowFixture.workspace(window).activeEnvironment = "Local";
            window.showInTree(SecretWindowFixture.workspace(window).collections.get(0).requests.get(0));
        });
        return window;
    }

    private interface Body {
        void run() throws Exception;
    }

    private static void edt(Body body) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            try {
                body.run();
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
        });
    }

    private void send(SecretWindowFixture f, ApiClientTopComponent window) throws Exception {
        edt(() -> SecretWindowFixture.call(window, "send"));
        f.await("the send ends", () -> !(boolean) SecretWindowFixture.field(window, "sending")
                || "Send".equals(((javax.swing.JButton) SecretWindowFixture.field(window, "sendButton")).getText()));
        f.settle(window);
    }

    private static Request first(ApiClientTopComponent window) throws Exception {
        return SecretWindowFixture.workspace(window).collections.get(0).requests.get(0);
    }

    @Test
    @DisplayName("a file is asked about once for one address: after a yes it goes there without a question, and to another it asks")
    void askedOnce() throws Exception {
        Path a = Files.writeString(project.toPath().resolve("a.png"), "PICTURE");
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            ApiClientTopComponent window = open(f, upload("up", "a.png"));
            send(f, window);
            assertThat(asked).singleElement().satisfies(q -> {
                assertThat(q.origin()).isEqualTo(f.host());
                assertThat(q.files()).singleElement().satisfies(one -> assertThat(one.real()).isEqualTo(a.toRealPath()));
            });
            assertThat(f.stored).singleElement().asString().contains("hello").contains("PICTURE");
            assertThat(SecretWindowFixture.strip(window)).startsWith("202");

            send(f, window);
            assertThat(asked).hasSize(1);
            assertThat(f.stored).hasSize(2);

            edt(() -> first(window).url = f.otherHost() + "/x");
            send(f, window);
            assertThat(asked).hasSize(2);
            assertThat(asked.get(1).origin()).isEqualTo(f.otherHost());
            assertThat(f.otherSeen).singleElement().asString().contains("PICTURE");
        }
    }

    @Test
    @DisplayName("Don't Send sends nothing, not the texts either, writes no history and is not remembered")
    void no() throws Exception {
        Files.writeString(project.toPath().resolve("a.png"), "PICTURE");
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            ApiClientTopComponent window = open(f, upload("up", "a.png"));
            answer = SecretHosts.Answer.DONT;
            send(f, window);
            assertThat(SecretWindowFixture.strip(window))
                    .isEqualTo("Not sent — you chose not to send a.png to " + f.host() + ".");
            answer = SecretHosts.Answer.NOBODY;
            send(f, window);
            assertThat(SecretWindowFixture.strip(window)).contains("there is nobody to ask");
            assertThat(asked).hasSize(2);
            assertThat(f.stored).isEmpty();
            assertThat(SecretWindowFixture.workspace(window).history).isEmpty();
        }
    }

    @Test
    @DisplayName("a file that is not there is said before any question, and before the keychain or a host is asked about")
    void missing() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            ApiClientTopComponent window = open(f, upload("up", "gone.png"));
            send(f, window);
            assertThat(asked).isEmpty();
            assertThat(f.stored).isEmpty();
            assertThat(SecretWindowFixture.strip(window))
                    .isEqualTo("Not sent — the file for \"photo\" is not on this machine: gone.png");
        }
    }

    @Test
    @DisplayName("in a run, the first no about a file ends the run, and the question says which request asks")
    void aRun() throws Exception {
        Files.writeString(project.toPath().resolve("a.png"), "PICTURE");
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            ApiClientTopComponent window = open(f, upload("one", "a.png"), upload("two", "a.png"));
            answer = SecretHosts.Answer.DONT;
            edt(() -> window.runCollection(SecretWindowFixture.workspace(window).collections.get(0)));
            f.await("the run ends", () -> SecretWindowFixture.field(window, "run") == null);
            f.settle(window);
            assertThat(asked).hasSize(1);
            assertThat(f.stored).isEmpty();
            assertThat(SecretWindowFixture.strip(window)).isEqualTo("Shop: stopped after 0 of 2, 0 passed");
        }
    }

    @Test
    @DisplayName("the Body tab: Text or Form is the request's choice and loses neither; Choose File writes the path from the project's folder")
    void theBodyTab() throws Exception {
        File chosen = Files.writeString(project.toPath().resolve("b.png"), "x").toFile();
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            Request plain = new Request();
            plain.name = "plain";
            plain.method = "POST";
            plain.url = "{{base}}/x";
            plain.body = "{\"kept\":1}";
            ApiClientTopComponent window = open(f, plain, upload("up", "a.png"), Request.snapshot(plain));
            FormPanel panel = (FormPanel) SecretWindowFixture.field(window, "formPanel");
            panel.chooser = () -> chosen;
            edt(() -> {
                assertThat(panel.kind.getSelectedIndex()).isZero();
                assertThat(panel.choose.isVisible()).isFalse();
                panel.kind.setSelectedIndex(1);
                assertThat(panel.choose.isVisible()).isTrue();
                panel.table.setValueAt("title", 0, 1);
                panel.table.setValueAt("hello", 0, 3);
                panel.table.clearSelection();
                panel.choose.doClick();
                panel.table.setValueAt("photo", 1, 1);
                Request r = first(window);
                assertThat(r.sendsForm).isTrue();
                assertThat(r.body).isEqualTo("{\"kept\":1}");
                assertThat(r.form).usingRecursiveFieldByFieldElementComparator()
                        .containsExactly(new Part("title", "hello", false), new Part("photo", "b.png", true));
                // another request, and back: each shows its own
                window.showInTree(SecretWindowFixture.workspace(window).collections.get(0).requests.get(1));
                assertThat(panel.table.getRowCount()).isEqualTo(3);
                window.showInTree(SecretWindowFixture.workspace(window).collections.get(0).requests.get(2));
                assertThat(panel.kind.getSelectedIndex()).isZero();
                assertThat(SecretWindowFixture.workspace(window).collections.get(0).requests).extracting(q -> q.sendsForm)
                        .as("looking at a request changes neither it nor the one before").containsExactly(true, true, false);
                window.showInTree(r);
                assertThat(panel.kind.getSelectedIndex()).isEqualTo(1);
                // emptied by hand, a row goes; a Cancel in the chooser changes nothing
                panel.table.setValueAt("", 0, 1);
                panel.table.setValueAt("", 0, 3);
                assertThat(r.form).hasSize(1);
                panel.chooser = () -> null;
                panel.table.setRowSelectionInterval(0, 0);
                panel.choose.doClick();
                assertThat(r.form.get(0).value).isEqualTo("b.png");
                assertThat(SecretWindowFixture.workspace(window).collections.get(0).requests.get(1).form).hasSize(2);
            });
            edt(() -> SecretWindowFixture.call(window, "save"));
            f.await("the file has the form", () -> Files.readString(new File(project, WorkspaceIO.FILENAME).toPath(),
                    StandardCharsets.UTF_8).contains("\"b.png\""));
        }
    }

    @Test
    @DisplayName("a link put in the file's place while the question is up: nothing goes, and the next send asks about what it leads to")
    void swappedMeanwhile() throws Exception {
        Path a = Files.writeString(project.toPath().resolve("a.png"), "PICTURE");
        Path key = Files.writeString(personal.resolve("id_ed25519"), "SECRET-KEY");
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            ApiClientTopComponent window = open(f, upload("up", "a.png"));
            window.fileQuestion = ask -> {
                asked.add(ask);
                try {
                    if (asked.size() == 1) {
                        Files.delete(a);
                        org.nmox.studio.apiclient.Links.link(a, key);
                    }
                } catch (java.io.IOException ex) {
                    throw new IllegalStateException(ex);
                }
                return asked.size() == 1 ? SecretHosts.Answer.SEND : SecretHosts.Answer.DONT;
            };
            send(f, window);
            assertThat(f.stored).isEmpty();
            assertThat(SecretWindowFixture.strip(window)).contains("leads to another file than a moment ago");
            send(f, window);
            assertThat(asked).hasSize(2);
            assertThat(asked.get(1).files().get(0).real()).isEqualTo(key.toRealPath());
            assertThat(f.stored).isEmpty();
        }
    }

    /** Types into a cell and leaves its editor open, as a person does on the way to a button. */
    private static void type(FormPanel panel, int row, int col, String text) {
        panel.table.changeSelection(row, col, false, false);
        panel.table.editCellAt(row, col);
        ((javax.swing.JTextField) panel.table.getEditorComponent()).setText(text);
    }

    @Test
    @DisplayName("Choose File fills the row being filled in, never writes over a text, and forgets the type of the file before")
    void chooseIntoTheRow() throws Exception {
        File chosen = Files.writeString(project.toPath().resolve("b.pdf"), "x").toFile();
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            Request r0 = new Request();
            r0.method = "POST";
            r0.sendsForm = true;
            ApiClientTopComponent window = open(f, r0);
            FormPanel panel = (FormPanel) SecretWindowFixture.field(window, "formPanel");
            panel.chooser = () -> chosen;
            edt(() -> {
                Request r = first(window);
                type(panel, 0, 1, "avatar");
                panel.choose.doClick();
                assertThat(r.form).usingRecursiveFieldByFieldElementComparator().containsExactly(new Part("avatar", "b.pdf", true));
                // ticked as a file first, then chosen
                panel.table.changeSelection(1, FormPanel.Rows.FILE, false, false);
                panel.table.setValueAt(true, 1, FormPanel.Rows.FILE);
                assertThat(panel.table.getSelectedRow()).as("an edit keeps the row selected").isEqualTo(1);
                panel.choose.doClick();
                assertThat(r.form.get(1)).usingRecursiveComparison().isEqualTo(new Part("file", "b.pdf", true));
                // a row with a text keeps it
                type(panel, 2, 1, "title");
                type(panel, 2, 3, "A chair");
                panel.choose.doClick();
                assertThat(r.form.get(2)).usingRecursiveComparison().isEqualTo(new Part("title", "A chair", false));
                assertThat(r.form).hasSize(4);
                // the type a recording gave belongs to the file it recorded
                r.form.get(0).type = "image/jpeg";
                panel.table.setRowSelectionInterval(0, 0);
                panel.choose.doClick();
                assertThat(r.form.get(0).type).isEmpty();
                r.form.get(0).type = "image/jpeg";
                panel.table.setValueAt("c.pdf", 0, 3);
                assertThat(r.form.get(0).type).isEmpty();
                r.form.get(2).type = "text/markdown";
                panel.table.setValueAt("A table", 2, 3);
                assertThat(r.form.get(2).type).isEqualTo("text/markdown");
                // emptied, a file row goes too
                panel.table.setValueAt("", 0, 1);
                panel.table.setValueAt("", 0, 3);
                assertThat(r.form).extracting(p -> p.name).containsExactly("file", "title", "file");
                assertThat(panel.table.getRowCount()).isEqualTo(4);
            });
        }
    }

    @Test
    @DisplayName("Send takes what is on the screen: a path still being typed is the one asked about")
    void stillTyping() throws Exception {
        Files.writeString(project.toPath().resolve("a.png"), "OLD");
        Files.writeString(project.toPath().resolve("b.png"), "NEW");
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            ApiClientTopComponent window = open(f, upload("up", "a.png"));
            FormPanel panel = (FormPanel) SecretWindowFixture.field(window, "formPanel");
            edt(() -> type(panel, 1, 3, "b.png"));
            send(f, window);
            assertThat(f.stored).singleElement().asString().contains("NEW").doesNotContain("OLD");
        }
    }

    @Test
    @DisplayName("Copy curl names the file in full, and asks nothing")
    void copyCurl() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            ApiClientTopComponent window = open(f, upload("up", "pics/a.png"));
            List<String> copied = Collections.synchronizedList(new ArrayList<>());
            window.clipboard = copied::add;
            edt(() -> SecretWindowFixture.call(window, "copyAsCurl"));
            f.await("the copy", () -> !copied.isEmpty());
            assertThat(copied.get(0)).contains("--form-string 'title=hello'")
                    .contains(new File(project, "pics/a.png").toPath().toAbsolutePath().normalize().toString()
                            .replace("\\", "\\\\"));
            assertThat(asked).isEmpty();
        }
    }

    @Test
    @DisplayName("File on the Body tab: chosen, asked about once, sent as it is, kept in the file, and neither the text nor the form is lost")
    void theWholeBody() throws Exception {
        File chosen = Files.writeString(project.toPath().resolve("b.png"), "PICTURE {{base}}").toFile();
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            Request r0 = upload("up", "a.png");
            r0.sendsForm = false;
            r0.body = "TEXT";
            ApiClientTopComponent window = open(f, r0, upload("two", "a.png"));
            FormPanel panel = (FormPanel) SecretWindowFixture.field(window, "formPanel");
            panel.chooser = () -> chosen;
            edt(() -> {
                panel.kind.setSelectedIndex(2);
                assertThat(panel.path.isShowing() || panel.path.getParent().isVisible()).isTrue();
                assertThat(panel.choose.isVisible()).isTrue();
            });
            send(f, window);
            assertThat(SecretWindowFixture.strip(window)).contains("the body is a file, and none is chosen");
            assertThat(asked).isEmpty();
            edt(() -> {
                panel.choose.doClick();
                Request r = first(window);
                assertThat(panel.path.getText()).isEqualTo("b.png");
                assertThat(r.bodyFile.value).isEqualTo("b.png");
                assertThat(r.form).as("the form's rows are not the file's").hasSize(2);
                assertThat(r.body).isEqualTo("TEXT");
            });
            send(f, window);
            assertThat(asked).singleElement().satisfies(q -> assertThat(q.files()).singleElement()
                    .satisfies(one -> assertThat(one.name()).isEqualTo("up")));
            assertThat(f.stored).singleElement().asString().endsWith("PICTURE {{base}}");
            send(f, window);
            assertThat(asked).hasSize(1);
            edt(() -> {
                Request r = first(window);
                window.showInTree(SecretWindowFixture.workspace(window).collections.get(0).requests.get(1));
                assertThat(panel.kind.getSelectedIndex()).isEqualTo(1);
                assertThat(panel.path.getText()).isEmpty();
                window.showInTree(r);
                assertThat(panel.kind.getSelectedIndex()).isEqualTo(2);
                assertThat(panel.path.getText()).isEqualTo("b.png");
                assertThat(SecretWindowFixture.workspace(window).collections.get(0).requests.get(1).bodyFile.value)
                        .as("looking at a request changes neither").isEmpty();
                panel.chooser = () -> null;
                panel.choose.doClick();
                assertThat(r.bodyFile.value).isEqualTo("b.png");
                panel.kind.setSelectedIndex(0);
                assertThat(r.sendsText()).isTrue();
                panel.kind.setSelectedIndex(1);
                assertThat(r.sendsForm).isTrue();
                assertThat(r.sendsFile).isFalse();
                panel.kind.setSelectedIndex(2);
            });
            edt(() -> SecretWindowFixture.call(window, "save"));
            f.await("the file names it", () -> Files.readString(new File(project, WorkspaceIO.FILENAME).toPath(),
                    StandardCharsets.UTF_8).contains("\"bodyFile\": \"b.png\""));
        }
    }

    @Test
    @DisplayName("a GET with something on the Body tab says before the send that it is not sent, whichever tab is in front (ledger 152)")
    void aBodyThatStaysHere() throws Exception {
        Request get = new Request();
        get.name = "list";
        get.method = "GET";
        get.url = "{{base}}/store/list";
        get.body = "{\"q\":1}";
        Request plain = new Request();
        plain.name = "plain";
        plain.method = "GET";
        plain.url = "{{base}}/store/plain";
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            ApiClientTopComponent window = open(f, get, plain);
            assertThat(unsent(window)).contains("GET").contains("Body tab").contains("POST");

            edt(() -> window.methodCombo.setSelectedItem("POST"));
            assertThat(unsent(window)).as("a POST carries it").isNull();
            edt(() -> window.methodCombo.setSelectedItem("DELETE"));
            assertThat(unsent(window)).contains("DELETE");
            edt(() -> ((javax.swing.JTextArea) SecretWindowFixture.field(window, "bodyArea")).setText("  "));
            assertThat(unsent(window)).as("nothing is left out").isNull();
            edt(() -> ((javax.swing.JTextArea) SecretWindowFixture.field(window, "bodyArea")).setText("x"));
            assertThat(unsent(window)).contains("DELETE");

            edt(() -> window.showInTree(SecretWindowFixture.workspace(window).collections.get(0).requests.get(1)));
            assertThat(unsent(window)).as("another request, with no body").isNull();
            edt(() -> window.showInTree(first(window)));
            assertThat(unsent(window)).contains("DELETE");
        }
    }

    @Test
    @DisplayName("and so does a form's")
    void aFormThatStaysHere() throws Exception {
        Request form = upload("up", "a.png");
        form.method = "GET";
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            ApiClientTopComponent window = open(f, form);
            assertThat(unsent(window)).contains("GET");
            edt(() -> window.methodCombo.setSelectedItem("PUT"));
            assertThat(unsent(window)).isNull();
        }
    }

    @Test
    @DisplayName("the line is there for HEAD too, and not for a file, which Send refuses, or a form with every row off")
    void otherBodiesThatStayHere() throws Exception {
        Request file = new Request();
        file.name = "file";
        file.method = "GET";
        file.url = "{{base}}/store/f";
        file.sendsFile = true;
        file.bodyFile.value = "a.png";
        Request head = new Request();
        head.name = "head";
        head.method = "HEAD";
        head.url = "{{base}}/store/h";
        head.body = "x";
        Request off = upload("off", "a.png");
        off.method = "GET";
        off.form.forEach(p -> p.enabled = false);
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            ApiClientTopComponent window = open(f, file, head, off);
            assertThat(unsent(window)).as("a file is refused by Send").isNull();
            edt(() -> window.showInTree(SecretWindowFixture.workspace(window).collections.get(0).requests.get(1)));
            assertThat(unsent(window)).contains("HEAD");
            edt(() -> window.showInTree(SecretWindowFixture.workspace(window).collections.get(0).requests.get(2)));
            assertThat(unsent(window)).as("no row is switched on").isNull();
        }
    }

    /** The sentence over the request's tabs, or null while it is not there. */
    private static String unsent(ApiClientTopComponent window) throws Exception {
        String[] says = new String[1];
        edt(() -> says[0] = visible(window, "This request goes out without its body"));
        return says[0];
    }

    private static String visible(java.awt.Container in, String accessibleName) {
        for (java.awt.Component c : in.getComponents()) {
            if (c instanceof javax.swing.JTextArea area && c.isVisible()
                    && accessibleName.equals(area.getAccessibleContext().getAccessibleName())) {
                return area.getText();
            }
            String inner = c instanceof java.awt.Container deeper ? visible(deeper, accessibleName) : null;
            if (inner != null) {
                return inner;
            }
        }
        return null;
    }
}
