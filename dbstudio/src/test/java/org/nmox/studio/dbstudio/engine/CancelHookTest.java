package org.nmox.studio.dbstudio.engine;

import java.lang.reflect.Proxy;
import java.sql.Statement;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A Cancel belongs to the statement it was pressed for. On MySQL and
 * MariaDB the driver delivers it as {@code KILL QUERY} on a second
 * connection, and the server kills whatever the session runs when that
 * ARRIVES: a kill still on its way when Apply returned landed in the
 * next Apply's first question, which was then refused as "already inside
 * a transaction" when it was not (9 of 16,500 rounds, MySQL 8.4).
 */
class CancelHookTest {

    @Test
    @Timeout(30)
    @DisplayName("a statement does not come back while a Cancel for it is still on its way, so nothing sent next can be what it kills")
    void theNextStatementWaitsForTheKill() throws Exception {
        List<String> order = new CopyOnWriteArrayList<>();
        CountDownLatch onItsWay = new CountDownLatch(1);
        CountDownLatch arrives = new CountDownLatch(1);
        Statement running = (Statement) Proxy.newProxyInstance(CancelHookTest.class.getClassLoader(),
                new Class<?>[]{Statement.class}, (p, method, args) -> {
                    assertThat(method.getName()).isEqualTo("cancel");
                    onItsWay.countDown();
                    assertThat(arrives.await(20, TimeUnit.SECONDS)).isTrue();
                    order.add("the kill has arrived");
                    return null;
                });
        JdbcCore.CancelHook hook = new JdbcCore.CancelHook();
        hook.park(running);
        Thread cancel = new Thread(hook::cancel, "Cancel");
        cancel.start();
        assertThat(onItsWay.await(20, TimeUnit.SECONDS)).isTrue();

        Thread worker = new Thread(() -> {
            hook.unpark();
            order.add("the next statement is sent");
        }, "Apply");
        worker.start();
        // until the worker waits for the kill, or (without the fix) is through already
        while (worker.getState() != Thread.State.TIMED_WAITING && worker.getState() != Thread.State.TERMINATED) {
            Thread.onSpinWait();
        }
        arrives.countDown();
        worker.join();
        cancel.join();

        assertThat(order).containsExactly("the kill has arrived", "the next statement is sent");
        assertThat(hook.cancelRequested()).as("and the Cancel is still known to the ones not run yet").isTrue();
        assertThat(hook.takeUnanswered()).as("the kill was answered").isFalse();
        hook.cancel(); // nothing is parked: the finished statement is not cancelled again
        assertThat(order).hasSize(2);
    }

    /** A statement whose Cancel does what {@code cancel} does, and nothing else. */
    private static Statement statement(java.util.concurrent.Callable<?> cancel) {
        return (Statement) Proxy.newProxyInstance(CancelHookTest.class.getClassLoader(),
                new Class<?>[]{Statement.class}, (p, method, args) -> cancel.call());
    }

    /** The fourth review's {@code Kill killcut}: still waiting after 45 seconds. */
    @Test
    @Timeout(30)
    @DisplayName("a Cancel that is never answered holds the statement up for the limit and no longer, and the connection is then not to be trusted")
    void theWaitForTheKillEnds() throws Exception {
        assertThat(JdbcCore.CancelHook.WAIT_MILLIS).isEqualTo(10_000);
        CountDownLatch never = new CountDownLatch(1);
        CountDownLatch sent = new CountDownLatch(1);
        List<String> second = new CopyOnWriteArrayList<>();
        JdbcCore.CancelHook hook = new JdbcCore.CancelHook(300);
        hook.park(statement(() -> {
            second.add("sent");
            sent.countDown();
            return never.await(25, TimeUnit.SECONDS);
        }));
        Thread cancel = new Thread(hook::cancel, "Cancel");
        cancel.start();
        assertThat(sent.await(20, TimeUnit.SECONDS)).isTrue();
        hook.cancel(); // pressed again: nothing to add, and this thread is not held up
        assertThat(second).hasSize(1);
        assertThat(hook.unanswered()).as("not yet").isFalse();

        long began = System.nanoTime();
        Thread.currentThread().interrupt(); // an interrupt is not an answer either
        hook.unpark();
        long waited = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - began);

        assertThat(Thread.interrupted()).as("the interrupt is handed on").isTrue();
        assertThat(waited).isBetween(290L, 15_000L);
        assertThat(hook.unanswered()).isTrue();
        assertThat(hook.takeUnanswered()).isTrue();
        assertThat(hook.takeUnanswered()).as("asked once").isFalse();

        never.countDown();
        cancel.join();
        assertThat(hook.unanswered()).as("the late end of a Cancel given up on says nothing of the next connection").isFalse();
        hook.park(statement(() -> second.add("next")));
        hook.cancel();
        hook.unpark();
        assertThat(second).as("and the next statement can be cancelled").containsExactly("sent", "next");
        assertThat(hook.unanswered()).isFalse();
    }

    @Test
    @DisplayName("a Cancel that failed is still on its way only if it may have been sent: a silence, not a refused connection or the server's own error")
    void whichFailuresLeaveAKillOnItsWay() {
        java.util.Map<Exception, Boolean> failures = new java.util.LinkedHashMap<>();
        failures.put(new java.sql.SQLTimeoutException("no answer", new java.net.SocketTimeoutException("Read timed out")), true);
        failures.put(new java.sql.SQLException("Socket error", "08000", new java.net.SocketException("Connection reset")), true);
        failures.put(new IllegalStateException("anything"), true);
        failures.put(new java.sql.SQLException("no", "08000", new java.net.ConnectException("Connection refused")), false);
        failures.put(new java.sql.SQLException("Too many connections", "08004", 1040), false);
        failures.forEach((failure, onItsWay) -> {
            JdbcCore.CancelHook hook = new JdbcCore.CancelHook();
            hook.park(statement(() -> {
                throw failure;
            }));
            hook.cancel();
            hook.unpark();
            assertThat(hook.unanswered()).as(failure.toString()).isEqualTo(onItsWay);
        });
    }

    private static DbClient client(java.nio.file.Path dir) {
        return new DbClient(new org.nmox.studio.dbstudio.model.ConnectionSpec("c", "c",
                org.nmox.studio.dbstudio.model.DbEngine.SQLITE, "", 0, "", "", dir.resolve("c.db").toString()), null);
    }

    /** Leaves the client as a statement does whose Cancel was sent and not answered. */
    private static void sendACancelNobodyAnswers(DbClient client) throws Exception {
        java.lang.reflect.Field f = DbClient.class.getDeclaredField("cancelHook");
        f.setAccessible(true);
        JdbcCore.CancelHook hook = (JdbcCore.CancelHook) f.get(client);
        hook.park(statement(() -> {
            throw new java.sql.SQLTimeoutException("no answer");
        }));
        hook.cancel();
        hook.unpark();
    }

    /** Review four, R01 and R02: either one held the other's place when it was taken out alone. */
    @Test
    @DisplayName("a grid read on a connection that has been closed, by DB Studio or under it, runs nothing and says so")
    void aClosedConnectionRunsNothing(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws Exception {
        org.nmox.studio.dbstudio.model.TableInfo t = new org.nmox.studio.dbstudio.model.TableInfo("", "", "t", "TABLE");
        List<String> edit = List.of("UPDATE t SET v = 'c' WHERE id = 1");
        ApplyOutcome gone = ApplyOutcome.sessionGone("This grid was read on a connection that has since been closed or"
                + " changed, so nothing was run. Re-run the query to edit.");
        try (DbClient closed = client(dir); DbClient lost = client(dir)) {
            closed.runConsole("CREATE TABLE t (id INTEGER PRIMARY KEY, v TEXT); INSERT INTO t VALUES (1, 'a')", 10);
            long readOn = closed.runConsole("SELECT * FROM t", 10).get(0).session();
            assertThat(readOn).isNotEqualTo(SessionIds.NONE).isEqualTo(closed.session());
            closed.close();
            assertThat(closed.session()).as("a closed connection is nobody's session").isEqualTo(SessionIds.NONE);
            assertThat(closed.applyEdits(t, edit, true, () -> false, readOn)).isEqualTo(gone);

            long before = lost.runConsole("SELECT * FROM t", 10).get(0).session();
            java.lang.reflect.Field held = DbClient.class.getDeclaredField("connection");
            held.setAccessible(true);
            ((java.sql.Connection) held.get(lost)).close();
            assertThat(lost.session()).as("nobody has noticed yet").isEqualTo(before);
            assertThat(lost.applyEdits(t, edit, true, () -> false, before)).isEqualTo(gone);
        }
    }

    /** Review four, R18. */
    @Test
    @DisplayName("what a rollback can undo is unknown, not 'all of it', when the connection will not open to be asked")
    void aConnectionThatWillNotOpenPromisesNothing() throws Exception {
        int nobody;
        try (java.net.ServerSocket s = new java.net.ServerSocket(0)) {
            nobody = s.getLocalPort();
        }
        try (DbClient client = new DbClient(new org.nmox.studio.dbstudio.model.ConnectionSpec("c", "c",
                org.nmox.studio.dbstudio.model.DbEngine.MARIADB, "127.0.0.1", nobody, "db", "u", "", false),
                "x".toCharArray())) {
            assertThat(client.undo(new org.nmox.studio.dbstudio.model.TableInfo("db", "", "t", "TABLE")))
                    .isEqualTo(new Undo(Undo.Promise.UNKNOWN, ""));
        }
    }

    @Test
    @DisplayName("the script stops there and says so, the connection is closed, and a grid read on it is not edited any more")
    void theConnectionIsDropped(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws Exception {
        String closed = " DB Studio closed this connection, because it could not vouch for the state it was left in."
                + " The next query opens a new one, without anything that was SET in the old session.";
        try (DbClient client = client(dir)) {
            client.runConsole("CREATE TABLE t (id INTEGER PRIMARY KEY, v TEXT); INSERT INTO t VALUES (1, 'a')", 10);
            sendACancelNobodyAnswers(client);
            List<QueryResult> results = client.runConsole("SELECT * FROM t; UPDATE t SET v = 'b'; SELECT 2", 10);

            assertThat(results).hasSize(2);
            assertThat(results.get(0).rows()).as("what was read is shown").containsExactly(List.of("1", "a"));
            assertThat(results.get(1).error()).isEqualTo(
                    "The server did not answer the Cancel, so nothing after this statement was run." + closed);
            assertThat(client.isOpen()).isFalse();
            assertThat(EditGate.Source.of(client).stillOn(results.get(0).session())).isFalse();

            QueryResult grid = client.runConsole("SELECT * FROM t", 10).get(0);
            assertThat(grid.rows()).as("the UPDATE behind it never ran").containsExactly(List.of("1", "a"));
            sendACancelNobodyAnswers(client);
            org.nmox.studio.dbstudio.model.TableInfo t = new org.nmox.studio.dbstudio.model.TableInfo("", "", "t", "TABLE");
            ApplyOutcome outcome = client.applyEdits(t, List.of("UPDATE t SET v = 'c' WHERE id = 1"), true,
                    () -> true, grid.session());
            assertThat(outcome).isEqualTo(new ApplyOutcome(ApplyOutcome.State.NOTHING_CHANGED, "Apply was cancelled at"
                    + " statement 1 of 1. Nothing was changed: the transaction was rolled back." + closed, true));
            assertThat(client.isOpen()).isFalse();
        }
    }
}
