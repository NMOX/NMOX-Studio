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
}
