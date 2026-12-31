package org.nmox.studio.dbstudio.ui;

import java.awt.Component;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import javax.swing.JTabbedPane;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.core.util.PersonalState;
import org.nmox.studio.dbstudio.engine.ApplyOutcome;
import org.nmox.studio.dbstudio.engine.DbBackend;
import org.nmox.studio.dbstudio.engine.EditSession;
import org.nmox.studio.dbstudio.engine.Passwords;
import org.nmox.studio.dbstudio.engine.QueryResult;
import org.nmox.studio.dbstudio.io.DbWorkspaceIO;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.nmox.studio.dbstudio.model.DbEngine;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A grid and the connection it was read on, in the real window: the
 * grids, the map of live connections and the gestures that take one out
 * of it.
 *
 * <p>Measured in the third review of 3.14, with this window's own
 * methods: a grid read on {@code staging}, the connection then edited to
 * name {@code prod}, and Apply on the tab that was still open changed the
 * row in prod. And the other way about: an Apply before anyone had
 * browsed the edited connection put a connection to staging back under
 * its id, and the next console run went there while the tree said prod.
 */
class ReplacedConnectionTest {

    @TempDir
    Path dir;
    @TempDir
    Path personal;
    private String home;
    private DbStudioTopComponent window;
    private ConnectionSpec staging;
    private ConnectionSpec prod;
    /** Every backend a test was handed, those that have left the window included. */
    private final List<DbBackend> opened = new java.util.concurrent.CopyOnWriteArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        PersonalState.setBaseForTest(personal);
        home = System.getProperty("user.home");
        System.setProperty("user.home", dir.toString());
        keyring(false);
        staging = new ConnectionSpec("c1", "my database", DbEngine.SQLITE, "", 0, "", "", seeded("staging"));
        prod = staging.withFilePath(seeded("prod"));
        SwingUtilities.invokeAndWait(() -> window = new DbStudioTopComponent());
        Field bound = DbStudioTopComponent.class.getDeclaredField("boundDir");
        bound.setAccessible(true);
        bound.set(window, dir.toFile());
        specs().add(staging);
    }

    @AfterEach
    void restore() throws Exception {
        backends().values().forEach(DbBackend::close);
        // one that left the window is closed behind the gesture, and Windows deletes
        // no file that is still open; a second close returns when the first is done
        opened.forEach(DbBackend::close);
        // a run's history is written behind it, into a directory that is about to go
        SwingUtilities.invokeAndWait(() -> { });
        ((org.nmox.studio.core.util.SaveLane) field("SAVES")).flush(15, java.util.concurrent.TimeUnit.SECONDS);
        PersonalState.setBaseForTest(null);
        System.setProperty("user.home", home);
        keyring(true);
    }

    private static void keyring(boolean usable) throws Exception {
        Field f = Passwords.class.getDeclaredField("keyringUsable");
        f.setAccessible(true);
        f.set(null, usable);
    }

    private String seeded(String name) throws Exception {
        File file = dir.resolve(name + ".sqlite").toFile();
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + file); Statement st = c.createStatement()) {
            st.execute("CREATE TABLE t (id INTEGER PRIMARY KEY, v TEXT)");
            st.execute("INSERT INTO t VALUES (1, '" + name + "')");
        }
        return file.getPath();
    }

    private String stored(String name) throws Exception {
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + dir.resolve(name + ".sqlite"));
             Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT v FROM t")) {
            return rs.next() ? rs.getString(1) : null;
        }
    }

    @SuppressWarnings("unchecked")
    private <T> T field(String name) throws Exception {
        Object holder = WindowSource.holder(window, name);
        Field f = holder.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return (T) f.get(holder);
    }

    private List<ConnectionSpec> specs() throws Exception {
        return field("specs");
    }

    private Map<String, DbBackend> backends() throws Exception {
        return field("backends");
    }

    @SuppressWarnings("unchecked")
    private <T> T call(String name, Class<?>[] types, Object... args) throws Exception {
        Object holder = WindowSource.holder(window, name);
        Method m = holder.getClass().getDeclaredMethod(name, types);
        m.setAccessible(true);
        try {
            return (T) m.invoke(holder, args);
        } catch (InvocationTargetException e) {
            throw e.getCause() instanceof Exception cause ? cause : e;
        }
    }

    private static void onEdt(Callable<?> gesture) throws Exception {
        Exception[] thrown = new Exception[1];
        SwingUtilities.invokeAndWait(() -> {
            try {
                gesture.call();
            } catch (Exception e) {
                thrown[0] = e;
            }
        });
        if (thrown[0] != null) {
            throw thrown[0];
        }
    }

    private DbBackend backendFor(ConnectionSpec spec) throws Exception {
        DbBackend backend = call("backendFor", new Class<?>[]{java.io.File.class, ConnectionSpec.class}, window.boundDir(), spec);
        if (backend != null) {
            opened.add(backend);
        }
        return backend;
    }

    /** RUN: the window's own worker lines, and its results tabs. */
    private EditableResultsModel run(ConnectionSpec spec) throws Exception {
        return run(spec, "SELECT * FROM t;");
    }

    private EditableResultsModel run(ConnectionSpec spec, String script) throws Exception {
        DbBackend backend = backendFor(spec);
        List<QueryResult> results = backend.runConsole(script, 100);
        List<?> tabs = call("gateAll", new Class<?>[]{DbBackend.class, ConnectionSpec.class, List.class,
            java.util.function.BooleanSupplier.class}, backend, spec, results, (java.util.function.BooleanSupplier) () -> false);
        onEdt(() -> call("showResults", new Class<?>[]{ConnectionSpec.class, List.class, long.class}, spec, tabs, 1L));
        return shownModel();
    }

    /** The model of the first results tab's grid. */
    private EditableResultsModel shownModel() throws Exception {
        JTabbedPane tabs = field("resultsTabs");
        return modelIn(tabs.getComponentAt(0));
    }

    private static EditableResultsModel modelIn(Component c) {
        if (c instanceof javax.swing.JTable table && table.getModel() instanceof EditableResultsModel model) {
            return model;
        }
        if (c instanceof java.awt.Container container) {
            for (Component child : container.getComponents()) {
                EditableResultsModel model = modelIn(child);
                if (model != null) {
                    return model;
                }
            }
        }
        return null;
    }

    private static boolean says(Component c, String text) {
        if (c instanceof javax.swing.JLabel label && text.equals(label.getText())) {
            return true;
        }
        if (c instanceof javax.swing.text.JTextComponent area && text.equals(area.getText())) {
            return true;
        }
        if (c instanceof java.awt.Container container) {
            for (Component child : container.getComponents()) {
                if (says(child, text)) {
                    return true;
                }
            }
        }
        return false;
    }

    private void edit() throws Exception {
        onEdt(() -> call("editConfirmed", new Class<?>[]{ConnectionSpec.class, ConnectionSpec.class}, staging, prod));
    }

    @Test
    @DisplayName("a grid read on one database is not applied to the one its connection was edited to name, browsed or not")
    void aGridIsNotAppliedToTheDatabaseTheConnectionNamesNow() throws Exception {
        for (boolean browsedAfterTheEdit : new boolean[]{true, false}) {
            EditableResultsModel model = run(staging);
            assertThat(model).as("the grid is editable when it is read").isNotNull();
            EditSession session = model.session();
            onEdt(() -> {
                model.setValueAt("typed into the staging grid", 0, 1);
                return null;
            });
            List<String> statements = session.statements(DbEngine.SQLITE);

            edit();
            if (browsedAfterTheEdit) {
                backendFor(prod).listContainers();
            }
            // the Apply worker's own lines: the backend the window holds, or none
            ApplyOutcome outcome = session.applyTo(backends().get(staging.id()), statements);

            assertThat(outcome.state()).isEqualTo(ApplyOutcome.State.SESSION_GONE);
            assertThat(outcome.message()).isEqualTo("This grid was read on a connection that has since been closed or"
                    + " changed, so nothing was run. Re-run the query to edit.");
            assertThat(stored("staging")).isEqualTo("staging");
            assertThat(stored("prod")).as("browsed after the edit: %s", browsedAfterTheEdit).isEqualTo("prod");

            backends().values().forEach(DbBackend::close);
            backends().clear();
            specs().clear();
            specs().add(staging);
        }
    }

    /** Review four, R20: a walk over the map's keys does not see an entry that is still being made. */
    @Test
    @DisplayName("a connection that is being opened as the project changes leaves with the others, once it is there")
    void aConnectionStillBeingMadeLeavesToo() throws Exception {
        DbBackend made = DbBackend.create(staging, null);
        java.util.concurrent.CountDownLatch making = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch go = new java.util.concurrent.CountDownLatch(1);
        Map<String, DbBackend> held = backends();
        Thread worker = new Thread(() -> held.computeIfAbsent(staging.id(), id -> {
            making.countDown();
            try {
                go.await(20, java.util.concurrent.TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return made;
        }), "opening");
        worker.start();
        assertThat(making.await(20, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        assertThat(held.keySet()).as("the map does not list it").isEmpty();
        Thread closer = new Thread(() -> {
            try {
                onEdt(() -> call("closeAllBackends", new Class<?>[]{List.class}, List.of(staging)));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }, "closing");
        closer.start();
        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(300);
        while (closer.isAlive() && System.nanoTime() < deadline) {
            Thread.sleep(10); // until it waits for the maker, or (without the line) is through already
        }
        go.countDown();
        worker.join(20_000);
        closer.join(20_000);
        assertThat(held).as("nothing of the project that was left stays behind").isEmpty();
    }

    @Test
    @DisplayName("even a grid nobody told is refused, by the session's own number")
    void theSessionNumberAloneRefuses() throws Exception {
        DbBackend first = backendFor(staging);
        QueryResult read = first.runConsole("SELECT * FROM t;", 100).get(0);
        EditSession session = org.nmox.studio.dbstudio.engine.EditGate.decide(DbEngine.SQLITE, first.kind(), read,
                List.of(), org.nmox.studio.dbstudio.engine.EditGate.Source.of(first)).session();
        session.edit(0, 1, "typed");
        List<String> statements = session.statements(DbEngine.SQLITE);
        first.close();
        first.open(); // the same backend, dialed again: another session

        assertThat(org.nmox.studio.dbstudio.engine.EditGate.decide(DbEngine.SQLITE, first.kind(), read,
                List.of(), org.nmox.studio.dbstudio.engine.EditGate.Source.of(first)).reason())
                .as("rows read before the second dial are not armed after it").isEqualTo(
                "Read-only \u2014 this grid was read on a connection that has since been closed or changed;"
                + " run the query again to edit it");
        assertThat(session.applyTo(first, statements).state()).isEqualTo(ApplyOutcome.State.SESSION_GONE);
        assertThat(stored("staging")).isEqualTo("staging");
        assertThat(session.stale()).isTrue();
    }

    /**
     * The fourth review's {@code Win}: Run, type, Apply, and "Applied" of
     * the real table when the grid had shown the temporary one, and the
     * other way about.
     */
    @Test
    @DisplayName("a grid read before a later statement could give its table's name away is read-only and says so; one read after it is not")
    void aGridReadBeforeALaterStatementIsNotEdited() throws Exception {
        String make = "CREATE TEMPORARY TABLE t (id INTEGER PRIMARY KEY, v TEXT); INSERT INTO t VALUES (1, 'temp');";
        String why = "Read-only \u2014 run the query again to edit: a later statement on this connection may have"
                + " changed which table a name means or how a value reads";
        JTabbedPane tabs = field("resultsTabs");
        assertThat(run(staging, "SELECT * FROM t; " + make)).as("read, then a temporary one is made").isNull();
        assertThat(says(tabs.getComponentAt(0), why)).as("the strip gives the reason").isTrue();
        run(staging, "SELECT * FROM t; DROP TABLE t;");
        assertThat(modelIn(tabs.getComponentAt(0))).as("read, then the temporary one is dropped").isNull();
        assertThat(run(staging, "SELECT * FROM t; INSERT INTO t VALUES (2, 'b');")).as("rows only").isNotNull();
        assertThat(stored("staging")).isEqualTo("staging");
    }

    @Test
    @DisplayName("an open grid is told when a statement on its connection ends it, and a grid of another connection is not")
    void anOpenGridIsToldOfALaterStatement() throws Exception {
        EditableResultsModel model = run(staging);
        DbBackend backend = backendFor(staging);
        Class<?>[] types = {ConnectionSpec.class, DbBackend.class};
        backend.runConsole("SELECT 1; UPDATE t SET v = v;", 10);
        onEdt(() -> call("ranOn", types, staging, backend));
        assertThat(model.session().stale()).isFalse();

        backend.runConsole("CREATE TEMPORARY TABLE t (id INTEGER PRIMARY KEY, v TEXT);", 10);
        ConnectionSpec another = new ConnectionSpec("c2", "another", DbEngine.SQLITE, "", 0, "", "", prod.filePath());
        onEdt(() -> call("ranOn", types, another, backend));
        assertThat(model.session().stale()).as("it is not that connection's grid").isFalse();

        onEdt(() -> call("ranOn", types, staging, backend));

        assertThat(model.session().stale()).isTrue();
        assertThat(model.isCellEditable(0, 1)).isFalse();
        JTabbedPane tabs = field("resultsTabs");
        assertThat(says(tabs.getComponentAt(0),
                "A later statement may have changed what it shows: re-run the query to edit")).isTrue();
    }

    /** Answers the preview the way a press of its Apply does. */
    private static final class PressesApply extends org.openide.DialogDisplayer {
        @Override
        public Object notify(org.openide.NotifyDescriptor descriptor) {
            return descriptor.getOptions()[0];
        }

        @Override
        public java.awt.Dialog createDialog(org.openide.DialogDescriptor descriptor) {
            throw new UnsupportedOperationException();
        }
    }

    /**
     * An Apply runs its grid's query again, and that query need not be one
     * that is known to keep the names: SQLite reads {@code /*!} as any
     * comment, MySQL runs what is in it, and DB Studio takes it for the
     * second everywhere.
     */
    @Test
    @DisplayName("the query an Apply runs again ends the other open grids when it is one that could change a name")
    void theRefreshAfterAnApplyTellsTheOtherGrids() throws Exception {
        run(staging, "SELECT * FROM t /*! again */; SELECT id, v FROM t;");
        JTabbedPane tabs = field("resultsTabs");
        EditableResultsModel applied = modelIn(tabs.getComponentAt(0));
        EditableResultsModel other = modelIn(tabs.getComponentAt(1));
        assertThat(applied).as("each was read after anything that could move the names").isNotNull();
        assertThat(other.session().stale()).isFalse();
        java.util.concurrent.atomic.AtomicReference<javax.swing.AbstractButton> apply =
                new java.util.concurrent.atomic.AtomicReference<>();
        onEdt(() -> {
            applied.setValueAt("typed", 0, 1);
            apply.set(button(tabs.getComponentAt(0), "Apply"));
            org.openide.util.Lookup yes = new org.openide.util.lookup.ProxyLookup(
                    org.openide.util.lookup.Lookups.singleton(new PressesApply()), org.openide.util.Lookup.getDefault());
            org.openide.util.lookup.Lookups.executeWith(yes, apply.get()::doClick);
            return null;
        });
        untilItReported();

        assertThat(stored("staging")).as("applied").isEqualTo("typed");
        assertThat(other.session().laterStatement()).as("the other grid was told").isTrue();
        assertThat(modelIn(tabs.getComponentAt(0)).session().stale()).as("the refreshed one takes edits").isFalse();
    }

    /**
     * The seventh review: Cancel pressed right after the COMMIT, on a
     * server that had gone silent, and the refresh of the grid connected
     * again and waited there, with no Cancel that could reach it.
     */
    @Test
    @DisplayName("a Cancel too late for the Apply, which took the connection with it, connects to nothing again; one that left it lets the grid be read again")
    void theRefreshAfterACancelThatTookTheConnection() throws Exception {
        for (boolean taken : new boolean[]{true, false}) {
            DbBackend real = backendFor(staging);
            String typed = "typed, taken " + taken;
            List<String> since = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
            backends().put(staging.id(), (DbBackend) java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{DbBackend.class}, (proxy, method, args) -> {
                        since.add(method.getName());
                        Object answer = method.invoke(real, args);
                        if (method.getName().equals("applyEdits") && args.length > 3) { // committed, and then the press
                            ((org.nmox.studio.dbstudio.engine.ApplyTicket) field("applyTicket")).cancel();
                            if (taken) {
                                real.close();
                            }
                            since.clear();
                        }
                        return answer;
                    }));
            JTabbedPane tabs = field("resultsTabs");
            EditableResultsModel model = run(staging);
            onEdt(() -> {
                model.setValueAt(typed, 0, 1);
                org.openide.util.Lookup yes = new org.openide.util.lookup.ProxyLookup(
                        org.openide.util.lookup.Lookups.singleton(new PressesApply()), org.openide.util.Lookup.getDefault());
                org.openide.util.lookup.Lookups.executeWith(yes, button(tabs.getComponentAt(0), "Apply")::doClick);
                return null;
            });
            untilItReported();

            assertThat(stored("staging")).as("applied").isEqualTo(typed);
            assertThat(real.isOpen()).as("connected again after %s", since).isEqualTo(!taken);
            assertThat(((javax.swing.JLabel) field("statusLabel")).getText()).startsWith("Applied");
            assertThat(modelIn(tabs.getComponentAt(0)) != null).as("the grid is read again").isEqualTo(!taken);
            backends().remove(staging.id());
            real.close();
        }
    }

    /**
     * Until the Apply has said how it ended. The window takes back
     * "running" first and writes its line later in the same event, so
     * the flag is read on the window's thread: read from here, it could
     * be seen between the two (one soak build of twenty, on Windows).
     */
    private void untilItReported() throws Exception {
        boolean[] running = {true};
        for (int i = 0; i < 400 && running[0]; i++) {
            Thread.sleep(25);
            onEdt(() -> running[0] = field("running"));
        }
        assertThat(running[0]).as("still running after ten seconds").isFalse();
    }

    private static javax.swing.AbstractButton button(Component c, String startsWith) {
        if (c instanceof javax.swing.AbstractButton b && b.getText() != null && b.getText().startsWith(startsWith)) {
            return b;
        }
        if (c instanceof java.awt.Container container) {
            for (Component child : container.getComponents()) {
                javax.swing.AbstractButton found = button(child, startsWith);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    @Test
    @DisplayName("a caller that carried the old settings across the edit gets no connection, and the id keeps the new one")
    void theOldSettingsAreNotPutBackUnderTheId() throws Exception {
        edit();

        assertThat(backendFor(staging)).as("not browsed yet").isNull();
        assertThat(backends()).doesNotContainKey(staging.id());
        DbBackend now = backendFor(prod);
        assertThat(now.spec().filePath()).isEqualTo(prod.filePath());
        assertThat(backendFor(staging)).as("and not the new one's either: it was not asked for that").isNull();
        assertThat(backends().get(staging.id())).isSameAs(now);
    }

    @Test
    @DisplayName("editing, disconnecting and removing a connection each take its open grids out of editing, and say so on them")
    void everyWayOutTakesTheGridsWithIt() throws Exception {
        String chip = "Its connection was closed or changed: re-run the query to edit";
        Map<String, Callable<?>> waysOut = new java.util.LinkedHashMap<>();
        waysOut.put("edit", () -> call("editConfirmed", new Class<?>[]{ConnectionSpec.class, ConnectionSpec.class},
                staging, prod));
        waysOut.put("remove", () -> call("removeConfirmed", new Class<?>[]{ConnectionSpec.class}, staging));
        waysOut.put("disconnect", () -> {
            window.selectConnection(staging.id());
            return call("toggleConnect", new Class<?>[0]);
        });
        for (Map.Entry<String, Callable<?>> way : waysOut.entrySet()) {
            specs().clear();
            specs().add(staging);
            onEdt(() -> call("rebuildTree", new Class<?>[0]));
            EditableResultsModel model = run(staging);
            JTabbedPane tabs = field("resultsTabs");
            Component tab = tabs.getComponentAt(0);
            assertThat(model.isCellEditable(0, 1)).isTrue();
            assertThat(says(tab, chip)).isFalse();

            onEdt(way.getValue());

            assertThat(model.session().stale()).as(way.getKey()).isTrue();
            assertThat(model.isCellEditable(0, 1)).as(way.getKey()).isFalse();
            assertThat(says(tab, chip)).as("%s: the strip says it", way.getKey()).isTrue();
            assertThat(backends()).as(way.getKey()).doesNotContainKey(staging.id());
        }
    }

    @Test
    @DisplayName("a grid of another connection keeps its edits when this one leaves; a new project takes them all")
    void onlyTheGridsReadThroughItAreTaken() throws Exception {
        EditableResultsModel model = run(staging);
        onEdt(() -> call("connectionGone", new Class<?>[]{String.class}, "another"));
        assertThat(model.session().stale()).isFalse();

        DbWorkspaceIO.LoadOutcome empty = DbWorkspaceIO.loadWorkspaceGuarded(dir.toFile());
        onEdt(() -> call("applyReloadedWorkspace", new Class<?>[]{File.class, DbWorkspaceIO.LoadOutcome.class,
                org.nmox.studio.dbstudio.io.ExternalEdits.Stamp.class, List.class}, dir.toFile(), empty, null, null));

        assertThat(model.session().stale()).as("an Apply already on its way is told too").isTrue();
        assertThat(backends()).isEmpty();
        assertThat(backendFor(staging)).as("the old project's settings make no connection in the new one").isNull();
    }
}
