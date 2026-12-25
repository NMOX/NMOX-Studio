package org.nmox.studio.apiclient.ui;

import java.awt.event.ActionEvent;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.api.CookieJar;
import org.nmox.studio.apiclient.api.WorkspaceIO;
import org.nmox.studio.apiclient.model.ApiModel.Collection;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;
import org.openide.util.NbPreferences;

import static org.assertj.core.api.Assertions.assertThat;

/** Cookies in the real window: kept between sends, shown without their values, and nowhere on disk. */
class CookieWindowTest {

    private static final String SESSION = "MARKER-session-77aa";

    @TempDir
    Path personal;
    @TempDir
    File project;
    @TempDir
    File another;

    @AfterEach
    void on() {
        NbPreferences.forModule(CookiePanel.class).remove("keepCookies");
    }

    private static void edt(SecretWindowFixtureBody body) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            try {
                body.run();
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
        });
    }

    private interface SecretWindowFixtureBody {
        void run() throws Exception;
    }

    private static void send(SecretWindowFixture f, ApiClientTopComponent window) throws Exception {
        edt(() -> SecretWindowFixture.call(window, "send"));
        f.await("the send ends", () -> "Send".equals(
                ((JButton) SecretWindowFixture.field(window, "sendButton")).getText()));
        f.settle(window);
    }

    private static String body(ApiClientTopComponent window) throws Exception {
        return ((javax.swing.text.JTextComponent) SecretWindowFixture.field(window, "responseBody")).getText();
    }

    @Test
    @DisplayName("log in, and the next request is logged in; the list has the name and not the value, no file has either, and another project starts with none")
    void session() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            f.own.createContext("/login", ex -> {
                ex.getResponseHeaders().add("Set-Cookie", "sid=" + SESSION + "; Path=/; Max-Age=3600");
                ex.sendResponseHeaders(204, -1);
                ex.close();
            });
            Workspace w = new Workspace();
            Collection c = new Collection();
            c.name = "Shop";
            for (String path : List.of("login", "headers")) {
                Request r = new Request();
                r.name = path;
                r.url = f.host() + "/" + path;
                c.requests.add(r);
            }
            w.collections.add(c);
            WorkspaceIO.save(project, w);
            WorkspaceIO.save(another, w);
            ApiClientTopComponent window = f.loaded(project);
            Request login = SecretWindowFixture.workspace(window).collections.get(0).requests.get(0);
            Request headers = SecretWindowFixture.workspace(window).collections.get(0).requests.get(1);

            edt(() -> window.showInTree(login));
            send(f, window);
            assertThat(SecretWindowFixture.strip(window)).startsWith("204").doesNotContain("Cookies");
            edt(() -> {
                assertThat(window.cookiePanel.list.getModel().getSize()).isEqualTo(1);
                CookieJar.Shown one = window.cookiePanel.list.getModel().getElementAt(0);
                JLabel cell = (JLabel) window.cookiePanel.list.getCellRenderer()
                        .getListCellRendererComponent(window.cookiePanel.list, one, 0, false, false);
                assertThat(cell.getText()).contains("sid").contains("127.0.0.1/").contains("until ")
                        .doesNotContain(SESSION);
                window.showInTree(headers);
            });

            send(f, window);
            assertThat(body(window)).contains("sid=" + SESSION);
            assertThat(SecretWindowFixture.strip(window)).startsWith("200").endsWith("Cookies sent: 1.");

            // off: the next send carries none, and the jar is as it was
            edt(() -> window.cookiePanel.keep.doClick());
            send(f, window);
            assertThat(body(window)).doesNotContain(SESSION);
            edt(() -> {
                assertThat(new CookiePanel().keep.isSelected()).as("the choice is kept").isFalse();
                window.cookiePanel.keep.doClick();
            });
            send(f, window);
            assertThat(body(window)).contains(SESSION);

            for (Path root : List.of(project.toPath(), personal)) {
                try (Stream<Path> files = Files.walk(root)) {
                    for (Path file : files.filter(Files::isRegularFile).toList()) {
                        assertThat(new String(Files.readAllBytes(file), StandardCharsets.ISO_8859_1))
                                .as("%s", file).doesNotContain(SESSION);
                    }
                }
            }

            edt(() -> {
                CookieJar before = window.cookiePanel.jar();
                window.cookiePanel.aim(project);
                assertThat(window.cookiePanel.jar()).as("the same project read again").isSameAs(before);
                window.cookiePanel.aim(another);
                assertThat(window.cookiePanel.list.getModel().getSize()).isZero();
                before.take(f.host(), List.of("late=1"));
                assertThat(window.cookiePanel.jar().shown()).as("a late answer lands in the old jar").isEmpty();
            });
        }
    }

    @Test
    @DisplayName("Delete takes the selected cookie, by either key, and Clear takes them all")
    void delete() throws Exception {
        edt(() -> {
            CookiePanel p = new CookiePanel();
            p.jar().take("http://h.test/", List.of("a=1", "b=1", "c=1", "d=1"));
            p.refresh();
            for (String key : List.of("DELETE", "BACK_SPACE")) {
                p.list.setSelectedIndex(1);
                p.list.getActionMap().get(p.list.getInputMap().get(KeyStroke.getKeyStroke(key)))
                        .actionPerformed(new ActionEvent(p.list, 0, ""));
            }
            assertThat(p.jar().shown()).extracting(CookieJar.Shown::name).containsExactly("a", "d");
            p.list.setSelectedIndex(1);
            p.jar().take("http://h.test/", List.of("0=1"));
            p.refresh();
            assertThat(p.list.getSelectedValue().name()).as("the selection stays on its cookie").isEqualTo("d");
            ((javax.swing.JMenuItem) p.list.getComponentPopupMenu().getComponent(1)).doClick();
            assertThat(p.jar().shown()).isEmpty();
            assertThat(p.list.getModel().getSize()).isZero();
        });
    }
}
