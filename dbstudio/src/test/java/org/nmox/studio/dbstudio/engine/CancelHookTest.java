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
        long began = System.nanoTime(); // the limit runs from the press, which a loaded machine can leave well behind
        cancel.start();
        assertThat(sent.await(20, TimeUnit.SECONDS)).isTrue();
        hook.cancel(); // pressed again: nothing to add, and this thread is not held up
        assertThat(second).hasSize(1);
        assertThat(hook.unanswered()).as("not yet").isFalse();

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

    /** A connection that answers nothing but {@code abort}, which it counts down. */
    private static java.sql.Connection owned(CountDownLatch aborted) {
        return (java.sql.Connection) Proxy.newProxyInstance(CancelHookTest.class.getClassLoader(),
                new Class<?>[]{java.sql.Connection.class}, (p, method, args) -> {
                    if (method.getName().equals("abort")) {
                        aborted.countDown();
                    }
                    return null;
                });
    }

    @Test
    @Timeout(30)
    @DisplayName("the limit starts when Cancel is pressed: a statement that is not back by then has its connection aborted under it, answered Cancel or not; one that is back is left alone")
    void theLimitStartsWithThePress() throws Exception {
        CountDownLatch aborted = new CountDownLatch(1);
        JdbcCore.CancelHook hook = new JdbcCore.CancelHook(400);
        hook.owns(owned(aborted));
        hook.park(statement(() -> null)); // the server answers the Cancel at once, and the statement stays away
        assertThat(aborted.await(700, TimeUnit.MILLISECONDS)).as("a long statement nobody cancelled").isFalse();
        long pressed = System.nanoTime();
        hook.cancel();
        assertThat(hook.unanswered()).isFalse();
        assertThat(aborted.await(15, TimeUnit.SECONDS)).as("aborted").isTrue();
        assertThat(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - pressed)).isGreaterThanOrEqualTo(395);
        hook.unpark();
        assertThat(hook.takeUnanswered()).as("and the script is told").isTrue();

        CountDownLatch spared = new CountDownLatch(1);
        JdbcCore.CancelHook slow = new JdbcCore.CancelHook(1_500);
        slow.owns(owned(spared));
        slow.park(statement(() -> {
            Thread.sleep(600);
            return null;
        }));
        slow.cancel();
        slow.unpark();
        slow.park(statement(() -> null)); // the next statement, which nobody cancels
        assertThat(spared.await(1_600, TimeUnit.MILLISECONDS)).as("slow, answered, back").isFalse();
        assertThat(slow.unanswered()).isFalse();
    }

    @Test
    @Timeout(30)
    @DisplayName("a statement that is back does not end the wait for its Cancel: that one missing its limit has the connection aborted too")
    void anUndeliveredCancelIsHeldToTheLimit() throws Exception {
        CountDownLatch aborted = new CountDownLatch(1);
        CountDownLatch never = new CountDownLatch(1);
        CountDownLatch sent = new CountDownLatch(1);
        JdbcCore.CancelHook hook = new JdbcCore.CancelHook(400);
        hook.owns(owned(aborted));
        hook.park(statement(() -> {
            sent.countDown();
            return never.await(25, TimeUnit.SECONDS);
        }));
        Thread cancel = new Thread(hook::cancel, "Cancel");
        cancel.start();
        assertThat(sent.await(15, TimeUnit.SECONDS)).isTrue();
        hook.unpark();
        assertThat(hook.unanswered()).isTrue();
        assertThat(aborted.await(15, TimeUnit.SECONDS)).isTrue();
        never.countDown();
        cancel.join();
    }

    @Test
    @Timeout(30)
    @DisplayName("the thread that ran the statement goes on when the connection is aborted and not before, so what it asks next never runs beside the Cancel")
    void theAbortIsWaitedFor() throws Exception {
        CountDownLatch began = new CountDownLatch(1);
        java.util.concurrent.atomic.AtomicBoolean done = new java.util.concurrent.atomic.AtomicBoolean();
        JdbcCore.CancelHook hook = new JdbcCore.CancelHook(200);
        hook.owns(DriverTransactionStateTest.mariaClient(null, () -> {
            began.countDown();
            Thread.sleep(400);
            done.set(true);
            return null;
        }));
        hook.park(statement(() -> null));
        hook.cancel();
        assertThat(began.await(15, TimeUnit.SECONDS)).isTrue(); // which is what brings the statement back
        hook.unpark();
        assertThat(done).isTrue();

        CountDownLatch again = new CountDownLatch(1); // and the same of a listing, which parks nothing
        done.set(false);
        hook.owns(DriverTransactionStateTest.mariaClient(null, () -> {
            again.countDown();
            Thread.sleep(400);
            done.set(true);
            return null;
        }));
        long listing = hook.begin();
        hook.cancel();
        assertThat(again.await(15, TimeUnit.SECONDS)).isTrue();
        hook.end(listing);
        assertThat(done).isTrue();
    }

    @Test
    @Timeout(30)
    @DisplayName("pressed while an Apply asks something between two statements, the answer has the same limit; pressed with nothing running, there is nothing to hold to it")
    void aPressBetweenTwoStatements() throws Exception {
        CountDownLatch aborted = new CountDownLatch(1);
        JdbcCore.CancelHook hook = new JdbcCore.CancelHook(300);
        hook.owns(owned(aborted));
        hook.cancel();
        assertThat(aborted.await(700, TimeUnit.MILLISECONDS)).as("no Apply, no statement").isFalse();

        hook.arm();
        hook.cancel();
        hook.disarm();
        assertThat(aborted.await(700, TimeUnit.MILLISECONDS)).as("the Apply ended in time").isFalse();
        assertThat(hook.unanswered()).isFalse();

        hook.arm();
        hook.cancel();
        assertThat(hook.cancelRequested()).isTrue();
        assertThat(aborted.await(15, TimeUnit.SECONDS)).as("its question was never answered").isTrue();
        assertThat(hook.unanswered()).isTrue();
    }

    @Test
    @DisplayName("pgJDBC gives up on a Cancel without a word after a limit of its own, so that one ends after ours")
    void theDriversOwnLimitEndsLater() {
        String url = DbClient.connectionUrl(new org.nmox.studio.dbstudio.model.ConnectionSpec("c", "c",
                org.nmox.studio.dbstudio.model.DbEngine.POSTGRES, "h", 5432, "d", "u", "", false));
        java.util.Properties said = org.postgresql.Driver.parseURL(url, null);
        String seconds = said.getProperty("cancelSignalTimeout");
        assertThat(Integer.parseInt(seconds) * 1000).isGreaterThan(JdbcCore.CancelHook.WAIT_MILLIS);
        assertThat(said.getProperty("loginTimeout")).as("a login that asks a directory server can take 12 seconds")
                .isEqualTo("30");
        assertThat(said.getProperty("socketTimeout")).as("which ends the thread loginTimeout leaves behind").isEqualTo("30");
    }

    @Test
    @Timeout(30)
    @DisplayName("an abort the driver takes its time over is not waited for: the MariaDB driver's socket is closed under it")
    void anAbortThatHangs() throws Exception {
        CountDownLatch never = new CountDownLatch(1);
        try (java.net.ServerSocket door = new java.net.ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress());
             java.net.Socket line = new java.net.Socket(door.getInetAddress(), door.getLocalPort())) {
            java.sql.Connection stuck = DriverTransactionStateTest.mariaClient(line, () -> never.await(25, TimeUnit.SECONDS));
            long began = System.nanoTime();
            JdbcCore.abort(stuck);
            assertThat(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - began)).isBetween(790L, 10_000L);
            assertThat(line.isClosed()).isTrue();
        } finally {
            never.countDown();
        }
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

    /**
     * A Cancel pressed in the instant a statement is closed, which is
     * what an ordinary Cancel of a script of short statements often is
     * (seventh review: 15 of 60 on healthy servers lost the connection
     * and the open transaction).
     */
    @Test
    @DisplayName("a statement is taken back before it is closed, a console's and an Apply's: a Cancel pressed while it closes finds nothing to cancel")
    void aStatementIsTakenBackBeforeItIsClosed() throws Exception {
        List<String> order = new CopyOnWriteArrayList<>();
        JdbcCore.CancelHook hook = new JdbcCore.CancelHook();
        java.util.concurrent.atomic.AtomicBoolean counted = new java.util.concurrent.atomic.AtomicBoolean();
        Statement one = (Statement) Proxy.newProxyInstance(CancelHookTest.class.getClassLoader(),
                new Class<?>[]{Statement.class}, (p, method, args) -> switch (method.getName()) {
                    case "execute", "getMoreResults" -> false;
                    case "getUpdateCount" -> counted.getAndSet(!counted.get()) ? -1 : 1;
                    case "close" -> {
                        order.add("closing");
                        hook.cancel();
                        yield null;
                    }
                    case "cancel" -> {
                        order.add("cancelled while it closes");
                        yield null;
                    }
                    default -> throw new UnsupportedOperationException(method.getName());
                });
        java.sql.Connection connection = (java.sql.Connection) Proxy.newProxyInstance(
                CancelHookTest.class.getClassLoader(), new Class<?>[]{java.sql.Connection.class},
                (p, method, args) -> {
                    assertThat(method.getName()).isEqualTo("createStatement");
                    return one;
                });

        List<QueryResult> ran = JdbcCore.runStatements(connection, List.of("UPDATE t SET v = 1"), 10, hook, () -> false, 1);
        assertThat(ran).singleElement().satisfies(result -> assertThat(result.error()).isNull());
        assertThat(order).as("the console").containsExactly("closing");
        counted.set(false);
        assertThat(JdbcCore.executeEdit(connection, "UPDATE t SET v = 1", hook).count()).isEqualTo(1);
        assertThat(order).as("an Apply").containsExactly("closing", "closing");
        assertThat(hook.unanswered()).isFalse();
    }

    /** What the shipped driver says when asked to cancel a statement that is closed; no server is needed for it. */
    private static java.sql.SQLException mariaDbsWordForAClosedStatement() throws Exception {
        java.lang.reflect.InvocationHandler nobody = (p, method, args) -> method.getReturnType() == boolean.class
                ? false : method.getReturnType() == int.class ? (Object) 0 : null;
        ClassLoader loader = org.mariadb.jdbc.Statement.class.getClassLoader();
        Object version = Proxy.newProxyInstance(loader, new Class<?>[]{org.mariadb.jdbc.client.ServerVersion.class}, nobody);
        Object context = Proxy.newProxyInstance(loader, new Class<?>[]{org.mariadb.jdbc.client.Context.class},
                (p, method, args) -> method.getName().equals("getVersion") ? version : nobody.invoke(p, method, args));
        org.mariadb.jdbc.Configuration conf = org.mariadb.jdbc.Configuration.parse("jdbc:mariadb://h/d");
        org.mariadb.jdbc.client.Client client = (org.mariadb.jdbc.client.Client) Proxy.newProxyInstance(loader,
                new Class<?>[]{org.mariadb.jdbc.client.Client.class}, (p, method, args) -> switch (method.getName()) {
                    case "getExceptionFactory" -> new org.mariadb.jdbc.export.ExceptionFactory(conf, null);
                    case "getContext" -> context;
                    default -> nobody.invoke(p, method, args);
                });
        org.mariadb.jdbc.client.util.ClosableLock lock = new org.mariadb.jdbc.client.util.ClosableLock();
        Statement closed = new org.mariadb.jdbc.Statement(new org.mariadb.jdbc.Connection(conf, lock, client), lock,
                0, 0, 0, 0);
        closed.close();
        assertThat(closed.isClosed()).isTrue();
        try {
            closed.cancel();
        } catch (java.sql.SQLException e) {
            return e;
        }
        throw new AssertionError("the driver cancelled a closed statement");
    }

    @Test
    @DisplayName("a Cancel the driver refused because the statement was closed was never sent, and says nothing against the connection; a silence does, closed or not")
    void aClosedStatementIsNotASilentServer() throws Exception {
        java.sql.SQLException refused = mariaDbsWordForAClosedStatement();
        assertThat((Throwable) refused).hasMessageContaining("closed statement").hasNoCause();
        assertThat(afterACancelThatFailed(refused, () -> true)).as("the shipped MariaDB driver's refusal").isFalse();
        assertThat(afterACancelThatFailed(refused, () -> false)).as("the same words, of a statement still open").isTrue();
        assertThat(afterACancelThatFailed(refused, () -> {
            throw new java.sql.SQLException("it will not say");
        })).isTrue();
        assertThat(afterACancelThatFailed(new java.sql.SQLException("Socket error", "08000"), () -> true)).isTrue();
        assertThat(afterACancelThatFailed(new java.sql.SQLException("no answer"), () -> true)).isTrue();
        assertThat(afterACancelThatFailed(new java.sql.SQLException("no answer", "HY000",
                new java.net.SocketTimeoutException("Read timed out")), () -> true)).isTrue();
        assertThat(afterACancelThatFailed(new IllegalStateException("anything"), () -> true)).isTrue();
    }

    /** Whether the hook holds a failed Cancel against the connection. */
    private static boolean afterACancelThatFailed(Exception failure, java.util.concurrent.Callable<Boolean> isClosed) {
        JdbcCore.CancelHook hook = new JdbcCore.CancelHook();
        hook.park((Statement) Proxy.newProxyInstance(CancelHookTest.class.getClassLoader(),
                new Class<?>[]{Statement.class}, (p, method, args) -> {
                    if (method.getName().equals("isClosed")) {
                        return isClosed.call();
                    }
                    throw failure;
                }));
        hook.cancel();
        hook.unpark();
        return hook.unanswered();
    }

    /** SQLite forgets an interrupt that comes before the statement has begun; its driver's abort does nothing. */
    @Test
    @Timeout(30)
    @DisplayName("at the limit a statement that is still running is cancelled once more where an abort leaves the connection open, and not where it closed it")
    void theStatementIsCancelledOnceMoreBeforeTheClose() throws Exception {
        for (boolean abortCloses : new boolean[]{false, true}) {
            List<String> order = new CopyOnWriteArrayList<>();
            CountDownLatch over = new CountDownLatch(1);
            JdbcCore.CancelHook hook = new JdbcCore.CancelHook(200);
            hook.owns((java.sql.Connection) Proxy.newProxyInstance(CancelHookTest.class.getClassLoader(),
                    new Class<?>[]{java.sql.Connection.class}, (p, method, args) -> {
                        if (method.getName().equals("isClosed")) {
                            if (abortCloses) {
                                over.countDown();
                            }
                            return abortCloses;
                        }
                        order.add(method.getName());
                        if (method.getName().equals("close")) {
                            over.countDown();
                        }
                        return null;
                    }));
            hook.park(statement(() -> order.add("cancel")));
            hook.cancel();
            assertThat(over.await(15, TimeUnit.SECONDS)).isTrue();
            hook.unpark();
            assertThat(order).containsExactly(abortCloses
                    ? new String[]{"cancel", "abort"} : new String[]{"cancel", "abort", "cancel", "close"});
        }
    }

    @Test
    @Timeout(30)
    @DisplayName("a connect that ends in any Error is answered with it: whoever is waiting does not wait for ever")
    void aConnectThatEndsInAnError() {
        JdbcCore.CancelHook hook = new JdbcCore.CancelHook();
        for (Error error : List.of(new NoClassDefFoundError("the driver"), new StackOverflowError(), new AssertionError("no"))) {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> hook.dial(() -> {
                throw error;
            })).isInstanceOf(java.sql.SQLException.class).hasCause(error);
        }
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
                + " The next query opens a new one, without anything that was SET in the old session. Changes that were not committed there are undone.";
        try (DbClient client = client(dir)) {
            client.runConsole("CREATE TABLE t (id INTEGER PRIMARY KEY, v TEXT); INSERT INTO t VALUES (1, 'a')", 10);
            sendACancelNobodyAnswers(client);
            List<QueryResult> results = client.runConsole("SELECT * FROM t; UPDATE t SET v = 'b'; SELECT 2", 10);

            assertThat(results).hasSize(2);
            assertThat(results.get(0).rows()).as("what was read is shown").containsExactly(List.of("1", "a"));
            assertThat(results.get(1).error()).isEqualTo(
                    "The server did not answer the Cancel, or the statement did not stop in time. Nothing after this"
                    + " statement was run, but the statement itself may still take effect on the server." + closed);
            assertThat(client.gaveUp()).as("the script has said it").isNull();
            assertThat(client.isOpen()).isFalse();
            assertThat(EditGate.Source.of(client).stillOn(results.get(0).session())).isFalse();

            QueryResult grid = client.runConsole("SELECT * FROM t", 10).get(0);
            assertThat(grid.rows()).as("the UPDATE behind it never ran").containsExactly(List.of("1", "a"));
            sendACancelNobodyAnswers(client);
            org.nmox.studio.dbstudio.model.TableInfo t = new org.nmox.studio.dbstudio.model.TableInfo("", "", "t", "TABLE");
            ApplyOutcome outcome = client.applyEdits(t, List.of("UPDATE t SET v = 'c' WHERE id = 1"), true,
                    () -> true, grid.session());
            assertThat(outcome).isEqualTo(new ApplyOutcome(ApplyOutcome.State.NOTHING_CHANGED, "Apply was cancelled at"
                    + " statement 1 of 1. Nothing was changed: the transaction was rolled back. The server did not answer"
                    + " the Cancel, or did not stop in time." + closed, true));
            assertThat(client.isOpen()).isFalse();
            assertThat(client.gaveUp()).as("the Apply has said it").isNull();
        }
    }

    /** The sixth review: a table expanded on a silent route, and three presses did nothing in 39 seconds. */
    @Test
    @Timeout(30)
    @DisplayName("pressed during a listing or a question of the edit gate, that has the same limit, and so has what waits behind it; what begins after the press is not cancelled by it")
    void aPressDuringOtherWork() throws Exception {
        CountDownLatch aborted = new CountDownLatch(1);
        JdbcCore.CancelHook hook = new JdbcCore.CancelHook(400);
        hook.owns(owned(aborted));
        long run = hook.begin(); // the run, and inside it the question the server does not answer
        long question = hook.begin();
        assertThat(hook.pressed()).isFalse();
        hook.cancel();
        assertThat(hook.pressed()).isTrue();
        hook.end(question);
        long next = hook.begin();
        assertThat(hook.pressed()).as("the run it was pressed during goes on, and its next question is not to be asked").isTrue();
        assertThat(aborted.await(15, TimeUnit.SECONDS)).as("at the limit, with one question over and another begun").isTrue();
        hook.end(next);
        hook.end(run);
        assertThat(hook.pressed()).isFalse();
        assertThat(hook.takeUnanswered()).as("and the backend hears of it").isTrue();

        CountDownLatch spared = new CountDownLatch(1);
        hook.owns(owned(spared));
        long quick = hook.begin();
        hook.cancel();
        long later = hook.begin();
        hook.end(quick);
        assertThat(hook.pressed()).as("pressed for the one before").isFalse();
        assertThat(spared.await(800, TimeUnit.MILLISECONDS)).as("which was over in time").isFalse();
        hook.end(later);
        assertThat(hook.takeUnanswered()).isFalse();

        CountDownLatch behindToo = new CountDownLatch(1);
        hook.owns(owned(behindToo));
        long ahead = hook.begin();
        long behind = hook.begin();
        hook.cancel();
        hook.end(ahead);
        assertThat(hook.pressed()).as("what waited behind it was there when it was pressed").isTrue();
        assertThat(behindToo.await(15, TimeUnit.SECONDS)).as("and has the same limit").isTrue();
        hook.end(behind);
        assertThat(hook.takeUnanswered()).isTrue();
    }

    @Test
    @Timeout(30)
    @DisplayName("a connect is let go of the moment Cancel is pressed, and the connection it brings later is closed")
    void aConnectIsLetGoOf() throws Exception {
        CountDownLatch dialling = new CountDownLatch(1);
        CountDownLatch answers = new CountDownLatch(1);
        CountDownLatch closed = new CountDownLatch(1);
        JdbcCore.CancelHook hook = new JdbcCore.CancelHook();
        long work = hook.begin();
        Thread cancel = new Thread(() -> {
            try {
                dialling.await(20, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                return;
            }
            hook.cancel();
        }, "Cancel");
        cancel.start();
        long began = System.nanoTime();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> hook.dial(() -> {
            dialling.countDown();
            answers.await(25, TimeUnit.SECONDS);
            return owned(closed);
        })).isInstanceOf(JdbcCore.CancelHook.DialCancelled.class);
        assertThat(TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - began)).as("not the ten seconds").isLessThan(8);
        cancel.join();
        assertThat(closed.getCount()).isEqualTo(1);
        answers.countDown();
        assertThat(closed.await(15, TimeUnit.SECONDS)).isTrue();
        hook.end(work);

        long another = hook.begin();
        java.sql.Connection made = owned(new CountDownLatch(1));
        assertThat(hook.dial(() -> made)).as("the next connect is nobody's Cancel").isSameAs(made);
        java.sql.SQLException refused = new java.sql.SQLException("refused");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> hook.dial(() -> {
            throw refused;
        })).isSameAs(refused);
        hook.end(another);
    }

    /** A line whose close hangs, as {@code SSLSocket.close} does behind a write that is stuck, and that says how it was asked. */
    private static final class StuckLine extends java.net.Socket {
        private final CountDownLatch never = new CountDownLatch(1);
        private final CountDownLatch asked = new CountDownLatch(1);
        private volatile boolean lingers = true;

        @Override
        public void setSoLinger(boolean on, int linger) {
            lingers = !(on && linger == 0);
        }

        @Override
        public void close() {
            asked.countDown();
            try {
                never.await(25, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /** The sixth review's {@code Tls6}: 60 MB being written over TLS, not back after 25 seconds. */
    @Test
    @Timeout(30)
    @DisplayName("nothing an abort does outlasts its second: not the driver, and not the socket's own close")
    void anAbortIsNeverWaitedFor() throws Exception {
        StuckLine line = new StuckLine();
        java.sql.Connection stuck = DriverTransactionStateTest.mariaClient(line, () -> line.never.await(25, TimeUnit.SECONDS));
        try {
            long began = System.nanoTime();
            JdbcCore.abort(stuck);
            assertThat(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - began)).isBetween(790L, 5_000L);
            assertThat(line.asked.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(line.lingers).as("it is not to say goodbye first, which is what waits for the write").isFalse();
        } finally {
            line.never.countDown();
        }
    }

    @Test
    @Timeout(30)
    @DisplayName("a connection that will not be closed is aborted after a second, so closing one hangs nobody either")
    void aCloseThatHangs() {
        CountDownLatch never = new CountDownLatch(1);
        CountDownLatch aborted = new CountDownLatch(1);
        java.sql.Connection stuck = (java.sql.Connection) Proxy.newProxyInstance(CancelHookTest.class.getClassLoader(),
                new Class<?>[]{java.sql.Connection.class}, (p, method, args) -> switch (method.getName()) {
                    case "close" -> {
                        never.await(25, TimeUnit.SECONDS);
                        yield null;
                    }
                    case "abort" -> {
                        aborted.countDown();
                        yield null;
                    }
                    default -> true; // isClosed: the abort was enough
                });
        long began = System.nanoTime();
        JdbcCore.close(stuck);
        assertThat(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - began)).isBetween(990L, 8_000L);
        assertThat(aborted.getCount()).isZero();
        never.countDown();
    }
}
