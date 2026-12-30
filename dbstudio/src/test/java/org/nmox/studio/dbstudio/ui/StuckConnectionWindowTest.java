package org.nmox.studio.dbstudio.ui;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JTabbedPane;
import javax.swing.SwingUtilities;
import javax.swing.tree.DefaultMutableTreeNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.core.util.PersonalState;
import org.nmox.studio.dbstudio.engine.DbBackend;
import org.nmox.studio.dbstudio.engine.Passwords;
import org.nmox.studio.dbstudio.engine.QueryResult;
import org.nmox.studio.dbstudio.model.ColumnInfo;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.nmox.studio.dbstudio.model.DbEngine;
import org.nmox.studio.dbstudio.model.TableInfo;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The window beside a connection that does not answer. The origin is the
 * sixth review's {@code Tree6}: two tables expanded on a server that had
 * gone silent held the window's three threads, and 25 seconds after the
 * press neither the Cancel nor the Disconnect had begun, no query ran on
 * any other connection, and Run stayed disabled.
 */
@Timeout(120)
class StuckConnectionWindowTest {

    private static final String LOADING = "Loading\u2026";

    @TempDir
    Path dir;
    @TempDir
    Path personal;
    private String home;
    private DbStudioTopComponent window;

    /** A backend that waits where it is told to, until it is cancelled or closed. */
    private static final class Stuck implements DbBackend {
        private final ConnectionSpec spec;
        private final String waitsIn;
        private final CountDownLatch waiting = new CountDownLatch(1);
        private final CountDownLatch letGo = new CountDownLatch(1);
        private final List<String> log = Collections.synchronizedList(new ArrayList<>());
        private volatile boolean open;
        /** Neither a cancel nor a close ends its wait. */
        private volatile boolean deaf;
        private volatile String gaveUp;
        /** What a run comes back with, or null for one update that went well. */
        private volatile List<QueryResult> answers;
        /** Why it cannot be opened, or null when it can. */
        private volatile String refuses;
        private volatile List<ColumnInfo> has = List.of();

        Stuck(ConnectionSpec spec, String waitsIn) {
            this.spec = spec;
            this.waitsIn = waitsIn;
            this.open = !waitsIn.equals("open");
        }

        private void at(String where) {
            log.add(where);
            if (where.equals(waitsIn)) {
                waiting.countDown();
                try {
                    letGo.await(60, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }

        @Override
        public ConnectionSpec spec() {
            return spec;
        }

        @Override
        public String test() {
            return null;
        }

        @Override
        public String open() {
            if (!open) {
                at("open");
                open = refuses == null;
            }
            return refuses;
        }

        @Override
        public boolean isOpen() {
            return open;
        }

        @Override
        public long session() {
            return 1;
        }

        @Override
        public void close() {
            log.add("close");
            end();
            try {
                letGo.await(60, TimeUnit.SECONDS); // it waits its turn, as a real one does
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        @Override
        public void cancel() {
            log.add("cancel");
            end();
        }

        private void end() {
            if (!deaf) {
                letGo.countDown();
            }
        }

        @Override
        public List<TableInfo> listContainers() {
            at("listContainers");
            return List.of(new TableInfo("", "", "some_of_them", "TABLE"));
        }

        @Override
        public List<ColumnInfo> columns(TableInfo container) {
            at("columns");
            return has;
        }

        @Override
        public List<QueryResult> runConsole(String text, int rowLimit) {
            at("run " + text);
            return answers != null ? answers : List.of(new QueryResult(List.of(), List.of(), 0, 1, false, 1, null, text));
        }

        @Override
        public String gaveUp() {
            String said = gaveUp;
            gaveUp = null;
            return said;
        }

        void awaitWaiting() throws InterruptedException {
            assertThat(waiting.await(20, TimeUnit.SECONDS)).as("%s waits in %s", spec.name(), waitsIn).isTrue();
        }
    }

    @BeforeEach
    void setUp() throws Exception {
        PersonalState.setBaseForTest(personal);
        home = System.getProperty("user.home");
        System.setProperty("user.home", dir.toString());
        keyring(false);
        SwingUtilities.invokeAndWait(() -> window = new DbStudioTopComponent());
        Field bound = DbStudioTopComponent.class.getDeclaredField("boundDir");
        bound.setAccessible(true);
        bound.set(window, dir.toFile());
    }

    @AfterEach
    void restore() throws Exception {
        for (DbBackend backend : backends().values()) {
            if (backend instanceof Stuck stuck) {
                stuck.letGo.countDown();
            }
            backend.close();
        }
        // a run's history is written behind it, into a directory that is about to go
        SwingUtilities.invokeAndWait(() -> { });
        ((org.nmox.studio.core.util.SaveLane) field("SAVES")).flush(15, TimeUnit.SECONDS);
        PersonalState.setBaseForTest(null);
        System.setProperty("user.home", home);
        keyring(true);
    }

    private static void keyring(boolean usable) throws Exception {
        Field f = Passwords.class.getDeclaredField("keyringUsable");
        f.setAccessible(true);
        f.set(null, usable);
    }

    @SuppressWarnings("unchecked")
    private <T> T field(String name) throws Exception {
        Object holder = WindowSource.holder(window, name);
        Field f = holder.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return (T) f.get(holder);
    }

    private Map<String, DbBackend> backends() throws Exception {
        return field("backends");
    }

    private Object call(String name, Class<?>[] types, Object... args) throws Exception {
        Object holder = WindowSource.holder(window, name);
        Method m = holder.getClass().getDeclaredMethod(name, types);
        m.setAccessible(true);
        try {
            return m.invoke(holder, args);
        } catch (InvocationTargetException e) {
            throw e.getCause() instanceof Exception cause ? cause : e;
        }
    }

    private static <T> T onEdt(Callable<T> gesture) throws Exception {
        if (SwingUtilities.isEventDispatchThread()) {
            return gesture.call();
        }
        List<Object> answer = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                answer.add(gesture.call());
            } catch (Exception e) {
                answer.add(e);
            }
        });
        if (answer.get(0) instanceof Exception e) {
            throw e;
        }
        @SuppressWarnings("unchecked")
        T given = (T) answer.get(0);
        return given;
    }

    private static void until(String what, Callable<Boolean> holds) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (!onEdt(holds)) {
            assertThat(System.nanoTime()).as(what).isLessThan(deadline);
            Thread.sleep(10);
        }
    }

    private ConnectionSpec spec(String id, DbEngine engine) throws Exception {
        ConnectionSpec spec = new ConnectionSpec(id, "connection " + id, engine, engine == DbEngine.SQLITE ? "" : "h", 1,
                "", "", engine == DbEngine.SQLITE ? dir.resolve(id + ".sqlite").toString() : "");
        List<ConnectionSpec> specs = field("specs");
        specs.add(spec);
        return spec;
    }

    /** A connection of the window's that waits in {@code waitsIn}. */
    private Stuck stuck(String id, String waitsIn) throws Exception {
        Stuck stuck = new Stuck(spec(id, DbEngine.SQLITE), waitsIn);
        backends().put(id, stuck);
        return stuck;
    }

    private void showTree() throws Exception {
        onEdt(() -> call("rebuildTree", new Class<?>[0]));
    }

    private DefaultMutableTreeNode node(ConnectionSpec spec) throws Exception {
        return onEdt(() -> (DefaultMutableTreeNode) call("findConnectionNode", new Class<?>[]{String.class}, spec.id()));
    }

    private void connect(ConnectionSpec spec) throws Exception {
        DefaultMutableTreeNode node = node(spec);
        onEdt(() -> call("connect", new Class<?>[]{ConnectionSpec.class, DefaultMutableTreeNode.class, boolean.class},
                spec, node, true));
    }

    private void run(ConnectionSpec spec, String text) throws Exception {
        Field active = DbStudioTopComponent.class.getDeclaredField("activeSpecId");
        active.setAccessible(true);
        onEdt(() -> {
            active.set(window, spec.id());
            return call("runText", new Class<?>[]{String.class}, text);
        });
    }

    /** The press itself, on the button a person presses: a dark one does nothing. */
    private void press() throws Exception {
        JButton cancel = field("cancelButton");
        onEdt(() -> {
            cancel.doClick();
            return null;
        });
    }

    private boolean lit() throws Exception {
        JButton cancel = field("cancelButton");
        return onEdt(cancel::isEnabled);
    }

    private boolean running() throws Exception {
        return field("running");
    }

    private String status() throws Exception {
        JLabel label = field("statusLabel");
        return label.getText();
    }

    private String firstTab() throws Exception {
        JTabbedPane tabs = field("resultsTabs");
        return words(tabs.getComponentAt(0));
    }

    private static String words(java.awt.Component c) {
        StringBuilder all = new StringBuilder();
        if (c instanceof JLabel label) {
            all.append(label.getText()).append('\n');
        } else if (c instanceof javax.swing.text.JTextComponent area) {
            all.append(area.getText()).append('\n');
        }
        if (c instanceof java.awt.Container container) {
            for (java.awt.Component child : container.getComponents()) {
                all.append(words(child));
            }
        }
        return all.toString();
    }

    @Test
    @DisplayName("four connections whose listing never answers do not hold up a query on a fifth; Cancel is lit for them, ends them all, and shows none of the tables as all of them")
    void aStuckListingHoldsUpNobodyElse() throws Exception {
        assertThat(lit()).as("nothing to cancel yet").isFalse();
        List<Stuck> all = new ArrayList<>();
        for (int i = 1; i <= 4; i++) {
            all.add(stuck("s" + i, "listContainers"));
        }
        ConnectionSpec healthy = spec("healthy", DbEngine.SQLITE);
        showTree();
        for (Stuck one : all) {
            connect(one.spec());
            one.awaitWaiting();
        }
        assertThat(lit()).isTrue();

        run(healthy, "SELECT 'an answer'");
        until("the query on the healthy connection", () -> !running());
        assertThat(((JTabbedPane) field("resultsTabs")).getTabCount()).isEqualTo(2); // its grid, and the history
        assertThat(status()).startsWith("1 statement");
        assertThat(lit()).as("the listings are still under way").isTrue();
        assertThat(all).allSatisfy(one -> assertThat(one.log).doesNotContain("cancel"));

        all.get(0).gaveUp = "It was given up.";
        press();
        until("no listing is left", () -> ((Map<?, ?>) field("connecting")).isEmpty());
        assertThat(all).allSatisfy(one -> assertThat(one.log).contains("cancel"));
        assertThat(lit()).isFalse();
        Map<String, List<TableInfo>> cached = field("containerCache");
        for (Stuck one : all) {
            assertThat(cached).as("not all of the tables").doesNotContainKey(one.spec().id());
            assertThat(node(one.spec()).getChildCount()).isEqualTo(1);
            assertThat(node(one.spec()).getFirstChild()).as("opening it again reads them").hasToString(LOADING);
        }
        assertThat(status()).isIn("It was given up.", "Cancelled before \"connection s2\" was read.",
                "Cancelled before \"connection s3\" was read.", "Cancelled before \"connection s4\" was read.");
    }

    @Test
    @DisplayName("Cancel is for the run first and leaves what is read elsewhere alone; pressed again, it is for that")
    void theRunFirst() throws Exception {
        Stuck listing = stuck("listing", "listContainers");
        Stuck run = stuck("run", "run SELECT 1");
        showTree();
        connect(listing.spec());
        listing.awaitWaiting();
        run(run.spec(), "SELECT 1");
        run.awaitWaiting();

        press();
        until("the run", () -> !running());
        assertThat(run.log).contains("cancel");
        assertThat(listing.log).doesNotContain("cancel");
        assertThat(lit()).isTrue();

        press();
        until("the listing", () -> !lit());
        assertThat(listing.log).contains("cancel");
        assertThat(status()).isEqualTo("Cancelled before \"connection listing\" was read.");
    }

    @Test
    @DisplayName("a run waiting behind a listing of its own connection is cancelled with it, and nothing of it is sent")
    void theRunBehindAListing() throws Exception {
        Stuck one = stuck("one", "listContainers");
        showTree();
        connect(one.spec());
        one.awaitWaiting();
        run(one.spec(), "UPDATE t SET v = 1");
        assertThat(lit()).isTrue();

        press();
        until("both", () -> !running() && !lit());

        assertThat(one.log).as("never sent").doesNotContain("run UPDATE t SET v = 1");
        assertThat(firstTab()).contains("Cancelled: this statement and any after it were not run.");
    }

    /**
     * Seen in the 3.16 walk, on PostgreSQL gone silent: the tab in front
     * said "An I/O error occurred while sending to the backend", the one
     * behind it that the UPDATE may still take effect, and it had.
     */
    @Test
    @DisplayName("a cancelled run opens on its last tab, which says what became of the script; any other opens on its first")
    void aCancelledRunOpensOnItsLastWord() throws Exception {
        Stuck one = stuck("one", "run UPDATE t SET v = 1");
        QueryResult driver = new QueryResult(List.of(), List.of(), 0, -1, false, 1, "the driver's word", "UPDATE t SET v = 1");
        QueryResult ours = new QueryResult(List.of(), List.of(), 0, -1, false, 0, "it may still take effect", "UPDATE t SET v = 1");
        one.answers = List.of(driver, ours);
        JTabbedPane tabs = field("resultsTabs");
        showTree();
        run(one.spec(), "UPDATE t SET v = 1");
        one.awaitWaiting();
        press();
        until("the cancelled run", () -> !running());
        assertThat(words(onEdt(tabs::getSelectedComponent))).contains("it may still take effect");

        run(one.spec(), "UPDATE t SET v = 2");
        until("the next run", () -> !running());
        assertThat(words(onEdt(tabs::getSelectedComponent))).contains("the driver's word");
    }

    /** The sixth review: Cancel pressed while Run was still connecting was forgotten, and the UPDATE ran. */
    @Test
    @DisplayName("a Cancel pressed while Run is still connecting is kept: the statement is not sent")
    void aCancelWhileTheRunConnects() throws Exception {
        Stuck one = stuck("one", "open");
        showTree();
        run(one.spec(), "UPDATE t SET v = 1");
        one.awaitWaiting();
        press();
        until("the run", () -> !running());

        assertThat(one.log).contains("cancel").doesNotContain("run UPDATE t SET v = 1");
        assertThat(firstTab()).contains("Cancelled: this statement and any after it were not run.");
        assertThat(lit()).isFalse();
    }

    @Test
    @DisplayName("Disconnect ends a stuck connection without waiting for what holds it, and neither Connect afterwards nor a Cancel elsewhere is behind it")
    void disconnectWaitsForNobody() throws Exception {
        Stuck one = stuck("one", "listContainers");
        one.deaf = true; // even one that nothing ends
        Stuck two = stuck("two", "listContainers");
        showTree();
        connect(one.spec());
        one.awaitWaiting();
        JButton connect = field("connectButton");
        onEdt(() -> {
            window.selectConnection("one");
            return null;
        });
        until("the button that ends it", () -> connect.getText().equals("Disconnect"));
        onEdt(() -> {
            connect.doClick();
            return null;
        });
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (!one.log.contains("close")) {
            assertThat(System.nanoTime()).as("closed").isLessThan(deadline);
            Thread.sleep(10);
        }
        assertThat(onEdt(connect::getText)).isEqualTo("Connect");

        onEdt(() -> {
            connect.doClick(); // the same settings, a real file this time
            return null;
        });
        until("connected again", () -> status().startsWith("Connected: "));
        assertThat(backends().get("one")).isNotSameAs(one);
        connect(two.spec());
        two.awaitWaiting();
        press();
        until("a Cancel elsewhere is not behind that close", () -> two.log.contains("cancel"));
        assertThat(one.letGo.getCount()).as("the old one is as stuck as it was").isEqualTo(1);
        one.letGo.countDown();
        until("it is over at last", () -> !lit());
        assertThat(((Map<?, ?>) field("containerCache")).get("one")).as("what it had read is not shown").isEqualTo(List.of());
    }

    @Test
    @DisplayName("a table's columns: Cancel is lit, the table can be opened again, and with a connection given up its open grids are done with")
    void theColumnsOfATable() throws Exception {
        ConnectionSpec real = spec("one", DbEngine.SQLITE);
        showTree();
        run(real, "CREATE TABLE t (id INTEGER PRIMARY KEY, v TEXT); INSERT INTO t VALUES (1, 'a')");
        until("seeded", () -> !running());
        connect(real);
        until("listed", () -> status().startsWith("Connected: "));
        run(real, "SELECT * FROM t");
        until("read", () -> !running());
        JTabbedPane tabs = field("resultsTabs");
        assertThat(firstTab()).doesNotContain("connection was closed");

        Stuck one = new Stuck(real, "columns");
        backends().put("one", one).close();
        DefaultMutableTreeNode table = (DefaultMutableTreeNode) node(real).getFirstChild();
        onEdt(() -> call("loadColumns", new Class<?>[]{ConnectionSpec.class, TableInfo.class, DefaultMutableTreeNode.class},
                real, table.getUserObject(), table));
        one.awaitWaiting();
        assertThat(lit()).isTrue();
        one.gaveUp = "It was given up.";
        press();
        until("over", () -> !lit());

        assertThat(table.getFirstChild()).hasToString(LOADING);
        assertThat(status()).isEqualTo("It was given up.");
        assertThat(words(tabs.getComponentAt(0))).contains("Its connection was closed or changed: re-run the query to edit");
    }

    /** The seventh review: "(no columns)" was said of a table after its connection had been given up. */
    @Test
    @DisplayName("a table opened again after its connection was closed is read on a new one, or it is said why not; it is never shown to have no columns")
    void theColumnsAfterTheConnectionWasClosed() throws Exception {
        Stuck one = stuck("one", "nowhere");
        one.has = List.of(new ColumnInfo("id", "INTEGER", 10, false, true));
        showTree();
        connect(one.spec());
        until("listed", () -> status().startsWith("Connected: "));
        DefaultMutableTreeNode table = (DefaultMutableTreeNode) node(one.spec()).getFirstChild();
        Callable<Object> open = () -> call("loadColumns", new Class<?>[]{ConnectionSpec.class, TableInfo.class,
            DefaultMutableTreeNode.class}, one.spec(), table.getUserObject(), table);

        one.open = false;
        one.refuses = "the server is away";
        onEdt(open);
        until("refused", () -> !lit());
        assertThat(table.getFirstChild()).as("opening it again asks again").hasToString(LOADING);
        assertThat(status()).isEqualTo("Connect failed: the server is away");

        one.refuses = null;
        onEdt(open);
        until("read", () -> !lit());
        assertThat(((DefaultMutableTreeNode) table.getFirstChild()).getUserObject()).isEqualTo(one.has.get(0));
    }

    @Test
    @DisplayName("pressed while the edit gate asks about the first grid, Cancel spares the server the questions about the others")
    void aCancelDuringTheGatesQuestions() throws Exception {
        Stuck one = stuck("one", "columns");
        QueryResult first = new QueryResult(List.of("id"), List.of(List.of("1")), 1, -1, false, 1, null, "SELECT * FROM t");
        QueryResult second = new QueryResult(List.of("id"), List.of(List.of("1")), 1, -1, false, 1, null, "SELECT * FROM u");
        one.answers = List.of(first, second);
        JTabbedPane tabs = field("resultsTabs");
        showTree();
        run(one.spec(), "SELECT * FROM t; SELECT * FROM u");
        one.awaitWaiting();
        press();
        until("the run", () -> !running());
        assertThat(one.log.stream().filter("columns"::equals)).hasSize(1);
        assertThat(words(tabs.getComponentAt(1))).contains("Cancel was pressed before DB Studio had checked this grid");
    }

    @Test
    @DisplayName("a question of the edit gate that was given up is said after the run it belonged to")
    void aRunWhoseConnectionWasGivenUp() throws Exception {
        Stuck one = stuck("one", "nowhere");
        one.gaveUp = "It was given up.";
        showTree();
        run(one.spec(), "SELECT 1");
        until("the run", () -> !running());
        assertThat(status()).isEqualTo("It was given up.");
    }

    @Test
    @DisplayName("a Test of a server that accepts and never speaks is ended by Cancel")
    void aTestIsCancelled() throws Exception {
        try (ServerSocket silent = new ServerSocket(0, 50, InetAddress.getLoopbackAddress())) {
            ConnectionSpec spec = new ConnectionSpec("t", "connection t", DbEngine.POSTGRES, "127.0.0.1",
                    silent.getLocalPort(), "db", "u", "");
            List<ConnectionSpec> specs = field("specs");
            specs.add(spec);
            showTree();
            onEdt(() -> {
                window.selectConnection("t");
                return call("testSelected", new Class<?>[0]);
            });
            assertThat(lit()).isTrue();
            silent.accept(); // it is connecting
            long pressed = System.nanoTime();
            press();
            until("over", () -> !lit());
            assertThat(TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - pressed)).isLessThan(5);
            assertThat(status()).isEqualTo("Cancelled before \"connection t\" was read.");
        }
    }

    /** The Test's connection is its own and not among those that leave with a project: nothing told it to stop. */
    @Test
    @DisplayName("pointing DB Studio at another project ends a Test, whose connection is not the window's, and what is being read")
    void aReAimEndsWhatIsBeingRead() throws Exception {
        try (ServerSocket silent = new ServerSocket(0, 50, InetAddress.getLoopbackAddress())) {
            ConnectionSpec spec = new ConnectionSpec("t", "connection t", DbEngine.POSTGRES, "127.0.0.1",
                    silent.getLocalPort(), "db", "u", "");
            List<ConnectionSpec> specs = field("specs");
            specs.add(spec);
            Stuck one = stuck("one", "listContainers");
            showTree();
            connect(one.spec());
            one.awaitWaiting();
            onEdt(() -> {
                window.selectConnection("t");
                return call("testSelected", new Class<?>[0]);
            });
            silent.accept(); // it is connecting
            long left = System.nanoTime();
            onEdt(() -> {
                List<ConnectionSpec> leaving = List.copyOf(specs);
                specs.clear();
                return call("closeAllBackends", new Class<?>[]{List.class}, leaving);
            });
            until("both are over", () -> !lit());
            assertThat(TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - left)).isLessThan(5);
            // the Test and the listing end side by side, and the later one has the last word
            assertThat(status()).as("neither reports to the project that came").isIn(
                    "Cancelled before \"connection t\" was read.",
                    "This connection was edited, disconnected or removed while it was in use.");
            assertThat((Map<?, ?>) field("containerCache")).as("nor leaves its tables there").isEmpty();
        }
    }

    @Test
    @DisplayName("Cancel is not offered where it would do nothing: the listing of a document database")
    void noCancelThatDoesNothing() throws Exception {
        ConnectionSpec mongo = spec("mongo", DbEngine.MONGODB);
        Stuck one = new Stuck(mongo, "listContainers");
        backends().put("mongo", one);
        showTree();
        connect(mongo);
        one.awaitWaiting();
        assertThat(lit()).isFalse();
        press();
        assertThat(one.log).doesNotContain("cancel");
        one.letGo.countDown();
        until("listed", () -> ((Map<?, ?>) field("containerCache")).containsKey("mongo"));
    }
}
