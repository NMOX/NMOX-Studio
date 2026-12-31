package org.nmox.studio.dbstudio.ui;

import java.awt.Component;
import java.awt.event.MouseEvent;
import java.nio.file.Path;
import java.util.List;
import javax.swing.JLabel;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTree;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.TreePath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.core.spi.KvasirAsk;
import org.nmox.studio.dbstudio.model.ColumnInfo;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.nmox.studio.dbstudio.model.DbEngine;
import org.nmox.studio.dbstudio.model.TableInfo;

import static org.assertj.core.api.Assertions.assertThat;

/** The tree of connections and the results beside it, as a person uses them. */
class ConnectionsTreeTest {

    @TempDir
    Path project;
    @TempDir
    Path personal;
    private DbWindowFixture f;
    private JTree tree;
    private JTabbedPane tabs;

    @BeforeEach
    void setUp() throws Exception {
        f = new DbWindowFixture(project, personal);
        tree = f.window.connections.tree;
        tabs = f.field("resultsTabs");
    }

    @AfterEach
    void restore() throws Exception {
        f.close();
    }

    private DefaultMutableTreeNode node(String id) throws Exception {
        return (DefaultMutableTreeNode) f.press("findConnectionNode", id);
    }

    private static Object first(DefaultMutableTreeNode node) {
        return ((DefaultMutableTreeNode) node.getChildAt(0)).getUserObject();
    }

    private String painted(Object userObject) throws Exception {
        return f.onEdt(() -> {
            Component c = tree.getCellRenderer().getTreeCellRendererComponent(
                    tree, new DefaultMutableTreeNode(userObject), false, false, false, 0, false);
            return ((JLabel) c).getText();
        });
    }

    @Test
    @DisplayName("Enter opens a connection, then its table shows its rows; both are read when they are opened")
    void enterOpensAndPeeks() throws Exception {
        f.sqlite("shop");
        f.press("enterOnTree");
        f.until("the tables are listed", () -> first(node(f, "shop")) instanceof TableInfo);
        f.press("selectTable", "shop", "t");
        DefaultMutableTreeNode table = (DefaultMutableTreeNode) node("shop").getChildAt(0);
        f.onEdt(() -> {
            tree.expandPath(new TreePath(table.getPath()));
            return null;
        });
        f.until("the columns are listed", () -> first(table) instanceof ColumnInfo);

        f.press("enterOnTree");
        assertThat(f.window.console.getText()).contains("SELECT * FROM").contains("\"t\"").contains("LIMIT 200");
        f.untilIdle();
        assertThat(DbWindowFixture.find(tabs.getComponentAt(0), JTable.class).getValueAt(0, 1)).isEqualTo("shop");

        f.press("selectConnection", "shop");
        f.press("enterOnTree");
        assertThat(tree.isExpanded(new TreePath(node("shop").getPath()))).as("Enter again closes it").isFalse();
    }

    private static DefaultMutableTreeNode node(DbWindowFixture f, String id) {
        return f.window.connections.findConnectionNode(id);
    }

    @Test
    @DisplayName("a second click on a table peeks at it, and one while a statement runs leaves the console alone")
    void doubleClick() throws Exception {
        f.sqlite("shop");
        f.press("enterOnTree");
        f.until("the tables are listed", () -> first(node(f, "shop")) instanceof TableInfo);
        f.press("selectTable", "shop", "t");
        for (boolean running : new boolean[]{true, false}) {
            f.onEdt(() -> {
                f.window.running = running;
                f.window.console.setText("typed");
                tree.setSize(400, 400);
                java.awt.Rectangle at = tree.getPathBounds(tree.getSelectionPath());
                MouseEvent press = new MouseEvent(tree, MouseEvent.MOUSE_PRESSED, 0, 0, at.x + 2, at.y + 2, 2, false);
                for (var listener : tree.getMouseListeners()) {
                    if (listener.getClass().getName().startsWith(ConnectionsTree.class.getName())) {
                        listener.mousePressed(press);
                    }
                }
                return null;
            });
            if (running) {
                assertThat(f.window.console.getText()).isEqualTo("typed");
            }
        }
        f.untilIdle();
        assertThat(f.window.console.getText()).contains("\"t\"");
    }

    @Test
    @DisplayName("a CouchDB database the connection does not name is explained, not queried")
    void anotherDatabase() throws Exception {
        f.add(new ConnectionSpec("couch", "couch", DbEngine.COUCHDB, "db.example", 5984, "orders", "", ""));
        f.press("peek", new TableInfo("", "", "invoices", "DATABASE"));
        assertThat(f.window.running).isFalse();
        assertThat(f.window.backends).as("nothing was dialled").isEmpty();
        assertThat(f.status()).contains("orders").contains("invoices");
    }

    @Test
    @DisplayName("names from a server are text in the tree, never markup")
    void namesAreText() throws Exception {
        assertThat(painted(new TableInfo("", "", "<img src=x>", "VIEW"))).contains("&lt;img").contains("(view)");
        assertThat(painted(new ColumnInfo("<b>id", "INT", 0, false, true))).contains("&lt;b&gt;id").contains("[PK]");
        ConnectionSpec spec = new ConnectionSpec("x", "<i>x", DbEngine.SQLITE, "", 0, "", "", "x.sqlite");
        assertThat(painted(spec)).contains("&lt;i").doesNotContain("<b>");
        assertThat(painted("Loading")).contains("<i>");
    }

    /** What the tree shows when the mouse rests on a row, asked the way the tree asks its rows. */
    private String tooltip(Object userObject) throws Exception {
        return f.onEdt(() -> ((JLabel) tree.getCellRenderer().getTreeCellRendererComponent(
                tree, new DefaultMutableTreeNode(userObject), false, false, false, 0, false)).getToolTipText());
    }

    @Test
    @DisplayName("a connection says on the tree what it does about TLS, and the whole of it in its tooltip")
    void theTlsModeIsOnTheTree() throws Exception {
        ConnectionSpec postgres = new ConnectionSpec("p", "p", DbEngine.POSTGRES, "db.example", 5432, "d", "u", "");
        assertThat(painted(postgres)).contains("PostgreSQL \u00b7 TLS if the server offers it");
        assertThat(tooltip(postgres)).contains(Bundle.TlsWords_ifOffered());
        assertThat(painted(new ConnectionSpec("m", "m", DbEngine.MYSQL, "h", 1, "d", "u", ""))).contains("MySQL \u00b7 no TLS");
        ConnectionSpec mysql = new ConnectionSpec("m", "m", DbEngine.MYSQL, "h", 1, "d", "u", "", true);
        assertThat(painted(mysql)).contains("MySQL \u00b7 TLS, proof by certificate or password");
        assertThat(tooltip(mysql)).contains(Bundle.TlsWords_proven());
        assertThat(painted(new ConnectionSpec("c", "c", DbEngine.COUCHDB, "h", 1, "d", "u", "", true))).contains("(CouchDB \u00b7 TLS)");
        ConnectionSpec file = new ConnectionSpec("s", "s", DbEngine.SQLITE, "", 0, "", "", "s.sqlite");
        assertThat(painted(file)).contains("(SQLite)");
        assertThat(tooltip(file)).isNull();
        assertThat(tooltip(postgres)).isNotNull();
        assertThat(tooltip(new TableInfo("", "", "t", "TABLE"))).as("nothing is left over from the row before").isNull();
        assertThat(tree.getMouseListeners()).as("the tree shows tooltips at all")
                .contains(javax.swing.ToolTipManager.sharedInstance());
    }

    @Test
    @DisplayName("a connection of the Services window says that NetBeans made it and that DB Studio's checks do not cover it")
    void aServicesConnectionSaysWhoMadeIt() throws Exception {
        for (DbEngine engine : new DbEngine[]{DbEngine.POSTGRES, null}) { // null: Derby, Oracle and the like
            ConnectionSpec spec = new ConnectionSpec("nb:theirs", "theirs", engine, "h", 1, "d", "u", null);
            assertThat(painted(spec)).contains("made by NetBeans, not checked by DB Studio")
                    .as("what its driver does is not ours to say").doesNotContain("TLS");
            assertThat(tooltip(spec)).contains(Bundle.TlsWords_services()).contains("NetBeans made this connection");
        }
    }

    @Test
    @DisplayName("a typed cell is tinted, Revert takes the tint and the value back")
    void aTypedCellIsTinted() throws Exception {
        f.sqlite("shop");
        f.press("runText", "SELECT * FROM t;");
        f.untilIdle();
        JTable table = DbWindowFixture.find(tabs.getComponentAt(0), JTable.class);
        java.awt.Color plain = f.onEdt(() -> table.prepareRenderer(table.getCellRenderer(0, 1), 0, 1).getBackground());
        f.onEdt(() -> {
            table.setValueAt("typed", 0, 1);
            return null;
        });
        assertThat(f.onEdt(() -> table.prepareRenderer(table.getCellRenderer(0, 1), 0, 1).getBackground()))
                .isNotEqualTo(plain);
        f.click(DbWindowFixture.button(tabs.getComponentAt(0), "Revert"));
        assertThat(table.getValueAt(0, 1)).isEqualTo("shop");
        assertThat(f.onEdt(() -> table.prepareRenderer(table.getCellRenderer(0, 1), 0, 1).getBackground()))
                .isEqualTo(plain);
    }

    @Test
    @DisplayName("Explain sends the statement, the driver's message and the engine, and nothing of the connection")
    void whatIsDisclosed() throws Exception {
        List<KvasirAsk.Disclosure> sent = new java.util.ArrayList<>();
        f.serve((KvasirAsk) disclosure -> {
            sent.add(disclosure);
            return false;
        });
        ConnectionSpec spec = f.sqlite("shop");
        var failed = new org.nmox.studio.dbstudio.engine.QueryResult(
                List.of(), List.of(), 0, -1, false, 3, "no such table: nowhere", "SELECT * FROM nowhere;");
        f.press("showResults", spec, List.of(new StatementRuns.TabContent(failed, null)), 3L);
        assertThat(DbWindowFixture.find(tabs.getComponentAt(0), JTextArea.class).getText()).contains("nowhere");
        f.click(DbWindowFixture.button(tabs.getComponentAt(0), Bundle.DbStudioTopComponent_explain()));

        assertThat(sent).hasSize(1);
        assertThat(sent.get(0).kind()).isEqualTo("db.error");
        assertThat(sent.get(0).body()).contains("SELECT * FROM nowhere;").contains("no such table").contains("sqlite")
                .doesNotContain(project.toString());
        assertThat(f.status()).as("declined, and it says so").isEqualTo(Bundle.DbStudioTopComponent_kvasirDidNotRun());
    }
}
