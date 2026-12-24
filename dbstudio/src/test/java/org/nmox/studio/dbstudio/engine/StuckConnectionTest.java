package org.nmox.studio.dbstudio.engine;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLTimeoutException;
import java.sql.Statement;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.nmox.studio.dbstudio.model.DbEngine;
import org.nmox.studio.dbstudio.model.TableInfo;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What a client does when its server, or its file, does not let it go:
 * the sixth review's {@code Gate6} (a server that accepts and never
 * speaks; a Cancel pressed while Run was connecting) and {@code Lite7} (a
 * SQLite file locked until the IDE was restarted). What needs a live
 * server is in {@link TenSeconds}.
 */
class StuckConnectionTest {

    private static final String CANCELLED = "Cancelled: this statement and any after it were not run.";

    /** A server that accepts, and says nothing. */
    private static final class Silent implements AutoCloseable {
        private final ServerSocket door;
        private final List<Socket> callers = new CopyOnWriteArrayList<>();

        Silent() throws java.io.IOException {
            door = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
            Thread accepts = new Thread(() -> {
                try {
                    while (true) {
                        callers.add(door.accept());
                    }
                } catch (java.io.IOException e) {
                    // the door is closed
                }
            }, "a silent server");
            accepts.setDaemon(true);
            accepts.start();
        }

        DbClient client(DbEngine engine) {
            return new DbClient(new ConnectionSpec("c", "c", engine, "127.0.0.1", door.getLocalPort(), "db", "u", "",
                    false), "x".toCharArray());
        }

        void awaitCaller(int number) throws InterruptedException {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
            while (callers.size() < number) {
                assertThat(System.nanoTime()).as("caller %s", number).isLessThan(deadline);
                Thread.sleep(10);
            }
        }

        @Override
        public void close() throws java.io.IOException {
            door.close();
            for (Socket caller : callers) {
                caller.close();
            }
        }
    }

    @Test
    @Timeout(60)
    @DisplayName("a server that accepts and never speaks: Cancel lets a connect, a Test and a Run go at once, Disconnect a connect, and the Run's statement is not sent later")
    void aConnectIsLetGoOf() throws Exception {
        ExecutorService pool = Executors.newCachedThreadPool();
        try (Silent server = new Silent()) {
            for (DbEngine engine : List.of(DbEngine.POSTGRES, DbEngine.MARIADB, DbEngine.MYSQL)) {
                try (DbClient client = server.client(engine)) {
                    int callers = server.callers.size();
                    Future<String> open = pool.submit(client::open);
                    server.awaitCaller(callers + 1);
                    client.cancel();
                    assertThat(open.get(4, TimeUnit.SECONDS)).as("%s", engine).isEqualTo("Cancelled while connecting.");

                    Future<String> test = pool.submit(client::test);
                    server.awaitCaller(callers + 2);
                    client.cancel();
                    assertThat(test.get(4, TimeUnit.SECONDS)).as("%s", engine).isEqualTo("Cancelled while connecting.");

                    Future<List<QueryResult>> run = pool.submit(() -> client.runConsole("UPDATE t SET v = 1; SELECT 1", 10));
                    server.awaitCaller(callers + 3);
                    client.cancel();
                    assertThat(run.get(4, TimeUnit.SECONDS)).as("%s", engine).singleElement()
                            .satisfies(r -> assertThat(r.error()).isEqualTo(CANCELLED))
                            .satisfies(r -> assertThat(r.statement()).startsWith("UPDATE t"));

                    Future<List<TableInfo>> listing = pool.submit(client::listTables);
                    server.awaitCaller(callers + 4);
                    client.close();
                    assertThat(listing.get(4, TimeUnit.SECONDS)).as("%s", engine).isEmpty();
                    assertThat(client.gaveUp()).as("nothing was held, so nothing was given up").isNull();
                    assertThat(server.callers).as("%s: and none of it dialled again", engine).hasSize(callers + 4);
                }
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @Timeout(60)
    @DisplayName("nothing dials for work that has been cancelled, nor for work a close is waiting for")
    void nothingDialsAfterThat() throws Exception {
        try (Silent server = new Silent(); DbClient client = server.client(DbEngine.POSTGRES)) {
            try (DbBackend.Work whole = client.working()) {
                client.cancel();
                assertThat(client.open()).isEqualTo("Cancelled while connecting.");
            }
            Thread close = new Thread(client::close, "Disconnect");
            synchronized (client) { // as the work under way holds it; what comes next is queued with the close
                close.start();
                while (close.getState() != Thread.State.BLOCKED) {
                    Thread.sleep(5);
                }
                assertThat(client.open()).isEqualTo("Cancelled while connecting.");
            }
            close.join();
            Thread.sleep(200); // a connect let go of would be at the door by now
            assertThat(server.callers).isEmpty();
        }
    }

    private static DbClient client(Path file) {
        return new DbClient(new ConnectionSpec("c", "c", DbEngine.SQLITE, "", 0, "", "", file.toString()), null);
    }

    private static String only(DbClient client, String sql) {
        List<QueryResult> results = client.runConsole(sql, 10);
        assertThat(results.get(results.size() - 1).error()).isNull();
        return results.get(results.size() - 1).rows().get(0).get(0);
    }

    @Test
    @DisplayName("a run whose Cancel was pressed before it reached the connection sends nothing, on DB Studio's own connection and on a backend that knows only runConsole")
    void aCancelFromBeforeTheRun(@TempDir Path dir) {
        try (DbClient client = client(dir.resolve("a.db"))) {
            client.runConsole("CREATE TABLE t (v TEXT); INSERT INTO t VALUES ('a')", 10);
            assertThat(client.runConsole("UPDATE t SET v = 'b'; UPDATE t SET v = 'c'", 10, () -> true)).singleElement()
                    .extracting(QueryResult::error).isEqualTo(CANCELLED);
            assertThat(only(client, "SELECT v FROM t")).isEqualTo("a");
            List<QueryResult> results = client.runConsole("UPDATE t SET v = 'b'; UPDATE t SET v = 'c'; SELECT 1", 10,
                    () -> only(dir.resolve("a.db"), "SELECT v FROM t").equals("b")); // pressed after the first one
            assertThat(results).extracting(QueryResult::error).as("the script stops there").containsExactly(null, CANCELLED);
            assertThat(only(client, "SELECT v FROM t")).isEqualTo("b");
        }
    }

    private static String only(Path file, String sql) {
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + file); Statement st = c.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            return rs.getString(1);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Object held(Object owner, String name) throws Exception {
        Field f = owner.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(owner);
    }

    private static void put(Object owner, String name, Object value) throws Exception {
        Field f = owner.getClass().getDeclaredField(name);
        f.setAccessible(true);
        f.set(owner, value);
    }

    /** Leaves the hook as a statement does whose Cancel was sent and not answered. */
    private static void sendACancelNobodyAnswers(Object backend) throws Exception {
        JdbcCore.CancelHook hook = (JdbcCore.CancelHook) held(backend, "cancelHook");
        hook.park((Statement) Proxy.newProxyInstance(StuckConnectionTest.class.getClassLoader(),
                new Class<?>[]{Statement.class}, (p, method, args) -> {
                    throw new SQLTimeoutException("no answer");
                }));
        hook.cancel();
        hook.unpark();
    }

    /** The sixth review's {@code Lite7}: "database is locked" for everyone, until the IDE was restarted. */
    @Test
    @Timeout(60)
    @DisplayName("a SQLite COMMIT given up at the Cancel's limit leaves no lock: another program writes, and so does the next run")
    void theSqliteFileIsNotLeftLocked(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("leak.db");
        ExecutorService pool = Executors.newCachedThreadPool();
        try (Connection other = DriverManager.getConnection("jdbc:sqlite:" + file); Statement st = other.createStatement();
             DbClient client = client(file)) {
            st.execute("PRAGMA busy_timeout=300");
            st.execute("CREATE TABLE t (id INTEGER PRIMARY KEY, v TEXT)");
            st.execute("INSERT INTO t VALUES (1, 'a')");
            JdbcCore.CancelHook hook = (JdbcCore.CancelHook) held(client, "cancelHook");
            put(hook, "waitMillis", 500L);
            client.runConsole("PRAGMA busy_timeout=3000", 10);
            st.execute("BEGIN");
            st.executeQuery("SELECT * FROM t").close(); // a reader, which a COMMIT waits for
            Future<List<QueryResult>> run = pool.submit(
                    () -> client.runConsole("BEGIN IMMEDIATE; UPDATE t SET v = 'mine'; COMMIT; SELECT 1", 10));
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
            // until the COMMIT is what waits: a reader that comes now is turned away
            while (!"COMMIT".equals(statementRunning(hook))) {
                assertThat(System.nanoTime()).isLessThan(deadline);
                Thread.sleep(5);
            }
            Thread.sleep(100);
            client.cancel();
            List<QueryResult> results = run.get(30, TimeUnit.SECONDS);
            assertThat(results.get(results.size() - 1).error()).startsWith("The server did not answer the Cancel, or the"
                    + " statement did not stop in time. Nothing after this statement was run, but the statement itself may"
                    + " still take effect on the server.");
            assertThat(client.isOpen()).isFalse();
            st.execute("COMMIT"); // the reader is done

            st.execute("PRAGMA busy_timeout=5000"); // the close is not waited for by anyone, but it is on its way
            st.execute("UPDATE t SET v = 'the other program'");
            assertThat(only(client, "UPDATE t SET v = v || ', and again'; SELECT v FROM t"))
                    .isEqualTo("the other program, and again");
        } finally {
            pool.shutdownNow();
        }
    }

    /** Which statement of the script above the hook holds, by asking for its SQL; null when none. */
    private static String statementRunning(JdbcCore.CancelHook hook) throws Exception {
        Object statement = held(hook, "inFlight");
        if (statement == null) {
            return null;
        }
        for (Class<?> type = statement.getClass(); type != null; type = type.getSuperclass()) {
            try {
                Field sql = type.getDeclaredField("sql");
                sql.setAccessible(true);
                return (String) sql.get(statement);
            } catch (NoSuchFieldException e) {
                // a wider type has it
            }
        }
        throw new IllegalStateException("sqlite-jdbc keeps its SQL elsewhere now");
    }

    /** The sixth review's W10. */
    @Test
    @DisplayName("a new connection is outside a transaction, whatever the last one was in: the first grid read on it takes edits")
    void aNewConnectionStartsAfresh(@TempDir Path dir) {
        try (DbClient client = client(dir.resolve("w10.db"))) {
            client.runConsole("CREATE TABLE t (id INTEGER PRIMARY KEY, v TEXT); INSERT INTO t VALUES (1, 'a'); BEGIN", 10);
            client.close();
            QueryResult grid = client.runConsole("SELECT * FROM t", 10).get(0);
            assertThat(grid.session()).as("nothing ended between its rows and now").isEqualTo(client.session());
        }
    }

    /** The sixth review's {@code Tree6}, without a server. */
    @Test
    @Timeout(60)
    @DisplayName("a listing that is not answered within the limit takes its connection with it, and the client says so once; the next listing has a new one")
    void aListingGivenUpTakesItsConnection(@TempDir Path dir) throws Exception {
        ExecutorService pool = Executors.newCachedThreadPool();
        try (DbClient client = client(dir.resolve("tree.db"))) {
            client.runConsole("CREATE TABLE t (id INTEGER PRIMARY KEY)", 10);
            put(held(client, "cancelHook"), "waitMillis", 300L);
            Connection real = (Connection) held(client, "connection");
            java.util.concurrent.CountDownLatch asked = new java.util.concurrent.CountDownLatch(1);
            java.util.concurrent.CountDownLatch aborted = new java.util.concurrent.CountDownLatch(1);
            Connection silent = (Connection) Proxy.newProxyInstance(StuckConnectionTest.class.getClassLoader(),
                    new Class<?>[]{Connection.class}, (p, method, args) -> {
                        if (method.getName().equals("getMetaData")) {
                            asked.countDown();
                            assertThat(aborted.await(20, TimeUnit.SECONDS)).isTrue();
                            throw new SQLException("Socket closed");
                        }
                        if (method.getName().equals("abort")) {
                            aborted.countDown();
                        }
                        return JdbcApplyTest.invoke(real, method, args);
                    });
            put(client, "connection", silent);
            put(client, "liveConnection", silent);
            ((JdbcCore.CancelHook) held(client, "cancelHook")).owns(silent);
            Future<List<TableInfo>> listing = pool.submit(client::listTables);
            assertThat(asked.await(20, TimeUnit.SECONDS)).isTrue();
            client.cancel();
            assertThat(listing.get(20, TimeUnit.SECONDS)).isEmpty();
            assertThat(client.isOpen()).isFalse();
            assertThat(held(client, "connection")).as("let go of").isNull();
            assertThat(client.gaveUp()).startsWith("The server did not answer the Cancel, or did not stop in time.")
                    .contains("DB Studio closed this connection");
            assertThat(client.gaveUp()).as("said once").isNull();
            assertThat(client.listTables()).extracting(TableInfo::name).containsExactly("t");
        } finally {
            pool.shutdownNow();
        }
    }

    /** The sixth review's W15: a close waits its turn behind what the Cancel may still be doing there. */
    @Test
    @DisplayName("after an Apply whose Cancel got no answer the connection is aborted, not closed")
    void anApplyAbortsWhatDidNotAnswer(@TempDir Path dir) throws Exception {
        List<String> asked = new CopyOnWriteArrayList<>();
        try (DbClient client = client(dir.resolve("w15.db"))) {
            client.runConsole("CREATE TABLE t (id INTEGER PRIMARY KEY, v TEXT); INSERT INTO t VALUES (1, 'a')", 10);
            Connection real = (Connection) held(client, "connection");
            put(client, "connection", Proxy.newProxyInstance(StuckConnectionTest.class.getClassLoader(),
                    new Class<?>[]{Connection.class}, (p, method, args) -> {
                        if (List.of("close", "abort").contains(method.getName())) {
                            asked.add(method.getName());
                        }
                        return JdbcApplyTest.invoke(real, method, args);
                    }));
            sendACancelNobodyAnswers(client);
            ApplyOutcome outcome = client.applyEdits(new TableInfo("", "", "t", "TABLE"),
                    List.of("UPDATE t SET v = 'b' WHERE id = 1"), true, () -> true, client.session());
            assertThat(outcome.sessionEnded()).isTrue();
            assertThat(asked).startsWith("abort");
        }
    }

    /** The sixth review's W21. */
    @Test
    @DisplayName("on a Services connection an unanswered Cancel stops the script it was pressed for, and not the next one")
    void aServicesConnectionForgetsIt(@TempDir Path dir) throws Exception {
        java.net.URL jar = org.sqlite.JDBC.class.getProtectionDomain().getCodeSource().getLocation();
        org.netbeans.api.db.explorer.DatabaseConnection shared = org.netbeans.api.db.explorer.DatabaseConnection.create(
                org.netbeans.api.db.explorer.JDBCDriver.create("sqlite", "SQLite (test)", "org.sqlite.JDBC",
                        new java.net.URL[]{jar}), "jdbc:sqlite:" + dir.resolve("w21.db"), "dbstudio", null, "", false);
        org.netbeans.api.db.explorer.ConnectionManager manager = org.netbeans.api.db.explorer.ConnectionManager.getDefault();
        manager.addConnection(shared);
        try {
            ServicesBackend backend = new ServicesBackend(shared);
            assertThat(backend.open()).isNull();
            assertThat(backend.runConsole("SELECT 1; SELECT 2", 10, () -> true)).extracting(QueryResult::error)
                    .as("pressed before it began").containsExactly(CANCELLED);
            sendACancelNobodyAnswers(backend);
            assertThat(backend.runConsole("SELECT 1; SELECT 2", 10)).extracting(QueryResult::error).last().asString()
                    .startsWith("The server did not answer the Cancel");
            assertThat(backend.runConsole("SELECT 1; SELECT 2", 10)).extracting(QueryResult::error)
                    .containsExactly(null, null);
        } finally {
            manager.disconnect(shared);
            manager.removeConnection(shared);
        }
    }
}
