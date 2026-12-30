package org.nmox.studio.dbstudio.ui;

import java.awt.Component;
import java.awt.Container;
import java.awt.event.ActionListener;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import javax.swing.AbstractButton;
import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import org.nmox.studio.core.util.PersonalState;
import org.nmox.studio.core.util.SaveLane;
import org.nmox.studio.dbstudio.engine.DbBackend;
import org.nmox.studio.dbstudio.engine.Passwords;
import org.nmox.studio.dbstudio.io.DbWorkspaceIO;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.nmox.studio.dbstudio.model.DbEngine;
import org.openide.DialogDescriptor;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.awt.Notification;
import org.openide.awt.NotificationDisplayer;
import org.openide.util.Lookup;
import org.openide.util.lookup.Lookups;
import org.openide.util.lookup.ProxyLookup;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The real window over a project in a temporary folder, with SQLite files
 * for databases. No keychain (the in-memory store stands in), no server, and
 * a dialog nobody announced fails the test that raised it.
 */
final class DbWindowFixture implements AutoCloseable {

    final Path project;
    final DbStudioTopComponent window;
    /** What the dialogs answer, in order. */
    final Deque<Function<NotifyDescriptor, Object>> answers = new ArrayDeque<>();
    final List<NotifyDescriptor> asked = new ArrayList<>();
    /** The clicks of the balloons that were raised, and what each said. */
    final List<ActionListener> clicks = new ArrayList<>();
    final List<String> balloons = new ArrayList<>();
    /** Every connection the window was seen to hold, also those that have left it. */
    private final java.util.Set<DbBackend> held = java.util.Collections.synchronizedSet(
            java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>()));
    /** Every connection's lane the window was seen to have, for the same reason. */
    private final java.util.Set<org.openide.util.RequestProcessor> lanesSeen = java.util.Collections.synchronizedSet(
            java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>()));
    private final List<Object> services = new ArrayList<>();
    private final String home = System.getProperty("user.home");

    DbWindowFixture(Path project, Path personal) throws Exception {
        this.project = project;
        PersonalState.setBaseForTest(personal);
        System.setProperty("user.home", project.toString());
        keyring(false);
        services.add(new DialogDisplayer() {
            @Override
            public Object notify(NotifyDescriptor descriptor) {
                assertThat(SwingUtilities.isEventDispatchThread()).as("asked on the event thread").isTrue();
                asked.add(descriptor);
                assertThat(answers).as("a dialog nobody announced: %s", descriptor.getTitle()).isNotEmpty();
                return answers.poll().apply(descriptor);
            }

            @Override
            public java.awt.Dialog createDialog(DialogDescriptor descriptor) {
                throw new UnsupportedOperationException();
            }
        });
        services.add(new NotificationDisplayer() {
            @Override
            public Notification notify(String title, Icon icon, String details, ActionListener click, Priority priority) {
                balloons.add(title + " " + details);
                clicks.add(click);
                return shown();
            }

            @Override
            public Notification notify(String title, Icon icon, JComponent balloon, JComponent popup, Priority priority) {
                balloons.add(title);
                return shown();
            }
        });
        DbStudioTopComponent[] made = new DbStudioTopComponent[1];
        SwingUtilities.invokeAndWait(() -> made[0] = new DbStudioTopComponent());
        window = made[0];
        set("boundDir", project.toFile());
    }

    private static Notification shown() {
        return new Notification() {
            @Override
            public void clear() {
            }
        };
    }

    /** One more service this window finds by lookup. */
    void serve(Object service) {
        services.add(service);
    }

    private static void keyring(boolean usable) throws Exception {
        Field f = Passwords.class.getDeclaredField("keyringUsable");
        f.setAccessible(true);
        f.set(null, usable);
    }

    @SuppressWarnings("unchecked")
    <T> T field(String name) throws Exception {
        Object holder = WindowSource.holder(window, name);
        Field f = holder.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return (T) f.get(holder);
    }

    void set(String name, Object value) throws Exception {
        Object holder = WindowSource.holder(window, name);
        Field f = holder.getClass().getDeclaredField(name);
        f.setAccessible(true);
        f.set(holder, value);
    }

    /** On the event thread, with this fixture's dialogs and balloons. */
    <T> T onEdt(Callable<T> gesture) throws Exception {
        List<T> answer = new ArrayList<>();
        List<Throwable> thrown = new ArrayList<>();
        Lookup lookup = new ProxyLookup(Lookups.fixed(services.toArray()), Lookup.getDefault());
        SwingUtilities.invokeAndWait(() -> Lookups.executeWith(lookup, () -> {
            note();
            try {
                answer.add(gesture.call());
            } catch (Throwable t) {
                thrown.add(t);
            }
        }));
        if (!thrown.isEmpty()) {
            if (thrown.get(0) instanceof Error e) {
                throw e;
            }
            throw (Exception) thrown.get(0);
        }
        return answer.get(0);
    }

    /** A gesture of the window or of one of its parts, by name, on the event thread. */
    Object press(String name, Object... args) throws Exception {
        return onEdt(() -> {
            Object holder = WindowSource.holder(window, name);
            for (Method m : holder.getClass().getDeclaredMethods()) {
                if (m.getName().equals(name) && m.getParameterCount() == args.length) {
                    m.setAccessible(true);
                    try {
                        return m.invoke(holder, args);
                    } catch (InvocationTargetException e) {
                        if (e.getCause() instanceof Error error) {
                            throw error;
                        }
                        throw (Exception) e.getCause();
                    }
                }
            }
            throw new AssertionError("no " + name + " with " + args.length + " arguments");
        });
    }

    /** EDT, also inside a dialog: the window is bound to {@code dir}, as the end of a re-aim does it. */
    void apply(File dir) throws Exception {
        Method apply = DbStudioTopComponent.class.getDeclaredMethod("applyReloadedWorkspace", File.class,
                DbWorkspaceIO.LoadOutcome.class, org.nmox.studio.dbstudio.io.ExternalEdits.Stamp.class, List.class);
        apply.setAccessible(true);
        note(); // they leave here
        System.setProperty("user.home", dir.getPath()); // the aim, where there is no rack
        org.nmox.studio.dbstudio.io.ExternalEdits.Stamp seen = org.nmox.studio.dbstudio.io.ExternalEdits.Stamp.of(
                new File(dir, DbWorkspaceIO.FILENAME));
        apply.invoke(window, dir, DbWorkspaceIO.loadWorkspaceGuarded(dir), seen, null);
    }

    /** Until every task posted to the window's lane, which has three places, is done. */
    static void laneIdle() throws Exception {
        java.util.concurrent.CyclicBarrier full = new java.util.concurrent.CyclicBarrier(4);
        for (int i = 0; i < 3; i++) {
            DbStudioTopComponent.RP.post(() -> {
                try {
                    full.await(20, TimeUnit.SECONDS);
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
        }
        full.await(20, TimeUnit.SECONDS);
    }

    void click(AbstractButton button) throws Exception {
        assertThat(button.isEnabled()).as("%s is enabled", button.getText()).isTrue();
        onEdt(() -> {
            button.doClick(0);
            return null;
        });
    }

    private void note() {
        held.addAll(window.backends.values());
        try {
            java.util.Map<String, org.openide.util.RequestProcessor> lanes = field("lanes");
            lanesSeen.addAll(lanes.values());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * What was queued off the event thread by now has had its turn. A
     * connection's lane does one thing at a time, so an empty task behind it
     * is enough; the window's own does three and has to be filled.
     */
    private void throughTheLanes() throws Exception {
        for (org.openide.util.RequestProcessor lane : List.copyOf(lanesSeen)) {
            assertThat(lane.post(() -> { }).waitFinished(20_000)).as("a connection's lane is free").isTrue();
        }
        laneIdle();
    }

    void until(String what, Callable<Boolean> holds) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (!onEdt(holds)) {
            assertThat(System.nanoTime()).as(what).isLessThan(deadline);
            throughTheLanes();
        }
    }

    void untilIdle() throws Exception {
        until("the run or the Apply has reported", () -> !window.running);
    }

    /** A connection to an SQLite file with one row, on the tree. */
    ConnectionSpec sqlite(String name) throws Exception {
        File file = project.resolve(name + ".sqlite").toFile();
        execute(name, "CREATE TABLE t (id INTEGER PRIMARY KEY, v TEXT)", "INSERT INTO t VALUES (1, '" + name + "')");
        return add(new ConnectionSpec(name, name, DbEngine.SQLITE, "", 0, "", "", file.getPath()));
    }

    ConnectionSpec add(ConnectionSpec spec) throws Exception {
        onEdt(() -> window.specs.add(spec));
        press("rebuildTree");
        press("selectConnection", spec.id());
        return spec;
    }

    void execute(String name, String... statements) throws Exception {
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + project.resolve(name + ".sqlite"));
             Statement st = c.createStatement()) {
            for (String statement : statements) {
                st.execute(statement);
            }
        }
    }

    /** The value in the row, read on a connection of this test's own. */
    String stored(String name) throws Exception {
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + project.resolve(name + ".sqlite"));
             Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT v FROM t WHERE id = 1")) {
            return rs.next() ? rs.getString(1) : null;
        }
    }

    String status() throws Exception {
        JLabel label = field("statusLabel");
        return onEdt(label::getText);
    }

    /** Waits for the write that was queued, and gives the shared file's text. */
    String saved() throws Exception {
        flush();
        Path file = project.resolve(DbWorkspaceIO.FILENAME);
        return Files.exists(file) ? Files.readString(file) : "";
    }

    private void flush() throws Exception {
        SwingUtilities.invokeAndWait(() -> { });
        ((SaveLane) field("SAVES")).flush(15, TimeUnit.SECONDS);
        SwingUtilities.invokeAndWait(() -> { });
    }

    static <T extends Component> T find(Component in, Class<T> type) {
        return find(in, type, c -> true);
    }

    static <T extends Component> T find(Component in, Class<T> type, java.util.function.Predicate<T> which) {
        if (type.isInstance(in) && which.test(type.cast(in))) {
            return type.cast(in);
        }
        if (in instanceof Container container) {
            for (Component child : container.getComponents()) {
                T found = find(child, type, which);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    static AbstractButton button(Component in, String startsWith) {
        return find(in, AbstractButton.class, b -> b.getText() != null && b.getText().startsWith(startsWith));
    }

    @Override
    public void close() throws Exception {
        // a connection still being opened is open and handed over, and what
        // any of this gave the event thread to do is done
        for (int round = 0; round < 2; round++) {
            onEdt(() -> null);
            throughTheLanes();
        }
        onEdt(() -> null); // the last report has had its turn, and what is held now is noted
        // One that left the window is closed on a thread of the window's own.
        // A second close waits for that one, and Windows deletes no open file.
        held.forEach(DbBackend::close);
        flush();
        PersonalState.setBaseForTest(null);
        System.setProperty("user.home", home);
        keyring(true);
    }
}
