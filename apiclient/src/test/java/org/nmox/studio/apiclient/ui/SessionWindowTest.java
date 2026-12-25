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
class SessionWindowTest {

    private static final String SESSION = "MARKER-session-77aa";

    @TempDir
    Path personal;
    @TempDir
    File project;
    @TempDir
    File another;

    @AfterEach
    void on() {
        NbPreferences.forModule(SessionPanel.class).remove("keepCookies");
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
                assertThat(window.session.list.getModel().getSize()).isEqualTo(1);
                Object one = window.session.list.getModel().getElementAt(0);
                JLabel cell = (JLabel) window.session.list.getCellRenderer()
                        .getListCellRendererComponent(window.session.list, one, 0, false, false);
                assertThat(cell.getText()).contains("sid").contains("127.0.0.1/").contains("until ")
                        .doesNotContain(SESSION);
                window.showInTree(headers);
            });

            send(f, window);
            assertThat(body(window)).contains("sid=" + SESSION);
            assertThat(SecretWindowFixture.strip(window)).startsWith("200").endsWith("Cookies sent: 1.");

            // off: the next send carries none, and the jar is as it was
            edt(() -> window.session.keep.doClick());
            send(f, window);
            assertThat(body(window)).doesNotContain(SESSION);
            edt(() -> {
                assertThat(new SessionPanel(id -> null).keep.isSelected()).as("the choice is kept").isFalse();
                window.session.keep.doClick();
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
                CookieJar before = window.session.jar();
                window.session.aim(project);
                assertThat(window.session.jar()).as("the same project read again").isSameAs(before);
                window.session.aim(another);
                assertThat(window.session.list.getModel().getSize()).isZero();
                before.take(f.host(), List.of("late=1"));
                assertThat(window.session.jar().shown()).as("a late answer lands in the old jar").isEmpty();
            });
        }
    }

    private final List<org.nmox.studio.apiclient.api.KeptValues.Ask> asked =
            java.util.Collections.synchronizedList(new java.util.ArrayList<>());
    private volatile SecretHosts.Answer answer = SecretHosts.Answer.SEND;

    @Test
    @DisplayName("a login's token goes back to its own server without a question and to another only after one; it never chooses a host, and it is in no file")
    void token() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            f.own.createContext("/login", ex -> {
                byte[] b = ("{\"data\":{\"token\":\"" + SESSION + "\",\"home\":\"" + f.otherHost() + "\"}}")
                        .getBytes(StandardCharsets.UTF_8);
                ex.sendResponseHeaders(200, b.length);
                ex.getResponseBody().write(b);
                ex.close();
            });
            Workspace w = new Workspace();
            Collection c = new Collection();
            c.name = "Shop";
            Request login = new Request();
            login.name = "Log in";
            login.url = f.host() + "/login";
            login.keeps.add(new org.nmox.studio.apiclient.model.ApiModel.Keep("token", "data.token", false));
            login.keeps.add(new org.nmox.studio.apiclient.model.ApiModel.Keep("home", "data.home", false));
            Request me = new Request();
            me.name = "Me";
            me.url = f.host() + "/headers";
            me.headers.add(new org.nmox.studio.apiclient.model.ApiModel.Pair("X-Api-Key", "{{token}}"));
            c.requests.addAll(List.of(login, me));
            w.collections.add(c);
            for (String name : List.of("Local", "Live")) {
                org.nmox.studio.apiclient.model.ApiModel.Environment e =
                        new org.nmox.studio.apiclient.model.ApiModel.Environment();
                e.name = name;
                w.environments.add(e);
            }
            w.activeEnvironment = "Local";
            WorkspaceIO.save(project, w);
            ApiClientTopComponent window = f.loaded(project);
            window.keptQuestion = ask -> {
                asked.add(ask);
                return answer;
            };
            Workspace live = SecretWindowFixture.workspace(window);
            Request first = live.collections.get(0).requests.get(0);
            Request second = live.collections.get(0).requests.get(1);
            edt(() -> {
                ((javax.swing.JComboBox<?>) SecretWindowFixture.field(window, "envCombo")).setSelectedItem("Local");
                window.showInTree(second);
            });

            send(f, window);
            assertThat(SecretWindowFixture.strip(window)).isEqualTo(
                    "Not sent — {{token}} comes from the answer to \"Log in\". Send that request first.");

            edt(() -> window.showInTree(first));
            send(f, window);
            edt(() -> {
                JLabel cell = (JLabel) window.session.list.getCellRenderer().getListCellRendererComponent(
                        window.session.list, window.session.list.getModel().getElementAt(0), 0, false, false);
                assertThat(cell.getText()).contains("{{token}}").contains("from " + f.host()).contains("(Local)")
                        .doesNotContain(SESSION);
                window.showInTree(second);
            });
            send(f, window);
            assertThat(body(window)).containsIgnoringCase("X-Api-Key: " + SESSION);
            assertThat(asked).as("its own server").isEmpty();

            edt(() -> second.url = f.otherHost() + "/x");
            answer = SecretHosts.Answer.DONT;
            send(f, window);
            assertThat(asked).singleElement().satisfies(a -> {
                assertThat(a.to()).isEqualTo(f.otherHost());
                assertThat(a.from()).containsExactly(java.util.Map.entry("token", f.host()));
            });
            assertThat(SecretWindowFixture.strip(window))
                    .isEqualTo("Not sent — you chose not to send {{token}} to " + f.otherHost() + ".");
            assertThat(f.otherSeen).isEmpty();
            answer = SecretHosts.Answer.SEND;
            send(f, window);
            send(f, window);
            assertThat(asked).as("a no is not remembered, a yes is").hasSize(2);
            assertThat(f.otherSeen).hasSize(2).allMatch(x -> x.contains(SESSION));

            edt(() -> second.url = "{{home}}/x");
            send(f, window);
            assertThat(SecretWindowFixture.strip(window)).startsWith("Not sent — {{home}} was kept from an answer");
            edt(() -> {
                second.url = f.host() + "/headers";
                second.headers.add(new org.nmox.studio.apiclient.model.ApiModel.Pair("{{token}}", "1"));
            });
            send(f, window);
            assertThat(SecretWindowFixture.strip(window)).contains("cannot be the name of a header");
            assertThat(f.otherSeen).hasSize(2);

            // the Auth tab, and another environment
            edt(() -> {
                second.headers.clear();
                second.authType = org.nmox.studio.apiclient.model.ApiModel.AuthType.BEARER;
                second.authToken = "{{token}}";
            });
            send(f, window);
            assertThat(body(window)).contains("Bearer " + SESSION);
            edt(() -> ((javax.swing.JComboBox<?>) SecretWindowFixture.field(window, "envCombo")).setSelectedItem("Live"));
            send(f, window);
            assertThat(SecretWindowFixture.strip(window)).as("kept for Local").startsWith("Not sent — {{token}} comes from");

            for (Path root : List.of(project.toPath(), personal)) {
                try (Stream<Path> files = Files.walk(root)) {
                    for (Path file : files.filter(Files::isRegularFile).toList()) {
                        assertThat(new String(Files.readAllBytes(file), StandardCharsets.ISO_8859_1))
                                .as("%s", file).doesNotContain(SESSION);
                    }
                }
            }
        }
    }

    @Test
    @DisplayName("two notes on the strip stay two in a right-to-left language")
    void notesApart() {
        assertThat(ApiClientTopComponent.besides(List.of("a: 1.", "b: 2."), false)).isEqualTo("a: 1.  ·  b: 2.");
        assertThat(ApiClientTopComponent.besides(List.of("a: 1.", "b: 2."), true))
                .isEqualTo("\u2068a: 1.\u2069  ·  \u2068b: 2.\u2069");
    }

    @Test
    @DisplayName("the Keep tab: a blank last row adds, looking does not, and emptying a row takes it away")
    void keepTab() throws Exception {
        edt(() -> {
            List<org.nmox.studio.apiclient.model.ApiModel.Keep> rows = new java.util.ArrayList<>();
            int[] changed = {0};
            KeepTableModel m = new KeepTableModel(rows, () -> changed[0]++);
            m.setValueAt("", 0, 1);
            m.setValueAt("JSON body", 0, KeepTableModel.WHERE);
            assertThat(rows).isEmpty();
            assertThat(changed[0]).isZero();
            m.setValueAt("token", 0, 1);
            m.setValueAt(" data.token ", 0, 3);
            m.setValueAt("Header", 1, KeepTableModel.WHERE);
            m.setValueAt("Location", 1, 3);
            m.setValueAt(false, 1, 0);
            assertThat(rows).extracting(k -> k.name + "|" + k.from + "|" + k.header + "|" + k.enabled)
                    .containsExactly("token|data.token|false|true", "|Location|true|false");
            m.setValueAt("", 1, 3);
            assertThat(rows).hasSize(1);
            assertThat(m.getRowCount()).isEqualTo(2);
        });
    }

    @Test
    @DisplayName("Delete takes the selected cookie, by either key, and Clear takes them all")
    void delete() throws Exception {
        edt(() -> {
            SessionPanel p = new SessionPanel(id -> null);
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
            assertThat(((CookieJar.Shown) p.list.getSelectedValue()).name()).as("the selection stays on its cookie").isEqualTo("d");
            ((javax.swing.JMenuItem) p.list.getComponentPopupMenu().getComponent(1)).doClick();
            assertThat(p.jar().shown()).isEmpty();
            assertThat(p.list.getModel().getSize()).isZero();
        });
    }
}
