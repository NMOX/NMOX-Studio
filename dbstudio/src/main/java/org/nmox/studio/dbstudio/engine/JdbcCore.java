package org.nmox.studio.dbstudio.engine;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.nmox.studio.core.util.Threads;
import org.nmox.studio.dbstudio.model.ColumnInfo;
import org.nmox.studio.dbstudio.model.DbEngine;
import org.nmox.studio.dbstudio.model.TableInfo;
import org.openide.util.NbBundle.Messages;

/**
 * The shared JDBC core: everything DB Studio does with a live
 * {@link Connection} — run a statement script, list tables and views,
 * describe columns — as static methods that take the connection as a
 * parameter. Extracted verbatim from {@link DbClient} so the same code
 * serves both a connection DB Studio opened itself (DbClient) and one
 * the NetBeans Database Explorer manages ({@link ServicesBackend}).
 *
 * <p>Stateless and thread-agnostic: callers own the connection's
 * locking (both backends serialize on their own monitor). Failure
 * contract matches the {@link DbBackend} one — metadata methods catch,
 * log and return what they gathered; script execution folds errors
 * into per-statement {@link QueryResult}s and never throws.
 *
 * <p><b>Deliberate design:</b> the console executes exactly the SQL the
 * user typed via {@code Statement.execute} — that is the product (a SQL
 * console, like every DB tool), not an injection surface; there is no
 * server-side trust boundary being crossed on the user's own machine.
 * The corresponding find-sec-bugs exclusion is scoped to this class in
 * {@code config/spotbugs-exclude.xml}.
 */
@Messages({
    // a TLS refusal in the user's words: the driver's own advice names a URL
    // option this product never shows; the checkbox is what they can reach (3.9.0)
    "JdbcCore_tlsNotOffered=This server offers no TLS. Untick \u201cUse TLS\u201d to connect in the clear, or turn TLS on at the server. The driver said: {0}",
    "JdbcCore_tlsCertificate=The server offers TLS, but its certificate could not be verified. The driver said: {0}",
    "JdbcCore_tlsPublicKey=MySQL will not accept this password over a plain connection to a remote server. Tick \u201cUse TLS\u201d. The driver said: {0}",
    // chrome (shift-2970): the honest markers an oversize cell carries.
    // {n,number,0} keeps the digits ungrouped, as the concatenation printed them.
    "JdbcCore_cellTruncated={0} \u2026[{1,number,0} chars, truncated]",
    "JdbcCore_binaryCell=[{0,number,0} bytes]",
    // 3.14, fourth, fifth and sixth reviews: a script stops where a Cancel missed its limit
    "JdbcCore_cancelTooLate=The server did not answer the Cancel, or the statement did not stop in time. Nothing after this statement was run, but the statement itself may still take effect on the server.",
    // sixth review: Cancel pressed before this statement was sent
    "JdbcCore_cancelledBefore=Cancelled: this statement and any after it were not run."
})
final class JdbcCore {

    private static final Logger LOG = Logger.getLogger(JdbcCore.class.getName());

    private JdbcCore() {
    }

    /**
     * The cross-thread cancellation seam: {@link #runScript} parks the
     * in-flight {@link Statement} here so a concurrent {@link #cancel()}
     * can interrupt it while the executing thread holds its backend's
     * monitor. One hook per backend instance — exactly the volatile
     * {@code inFlight} field DbClient always had, now shareable.
     */
    static final class CancelHook {

        /**
         * The statement a Cancel would interrupt. Parked and taken back
         * under {@link #boundary} ({@link #park}, {@link #unpark}); read
         * by {@link #cancel()} under it too.
         */
        private volatile Statement inFlight;

        /**
         * Held by a Cancel for as long as its interrupt is on its way to
         * the server, and taken for an instant by the executing thread
         * each time a statement begins or has ended.
         *
         * <p><b>Why.</b> A Cancel on MySQL and MariaDB is not aimed at a
         * statement. MariaDB Connector/J 4.0.0 opens a second connection
         * and sends {@code KILL QUERY <thread>}, which kills whatever the
         * session is running when it ARRIVES, and it sends it for every
         * {@code Statement.cancel()}, with a query in flight or not (read
         * from its bytecode: {@code Statement.cancel} calls
         * {@code Connection.cancelCurrentQuery} whatever
         * {@code tryLock} answered). Opening that connection took 0.2 to
         * 1 ms here; by then the cancelled statement had come back, the
         * Apply had rolled back and returned, and the kill landed in the
         * NEXT Apply's first questions (the server's general log,
         * 2026-12-24, MySQL 8.4: {@code UPDATE}, {@code ROLLBACK},
         * {@code set autocommit=1}, {@code SELECT @@autocommit}, then the
         * other connection's {@code KILL QUERY}, in that order). That
         * Apply was refused as "already inside a transaction" when it was
         * not: 9 of 16,500 cancelled rounds on MySQL, 4 of 6,500 on
         * MariaDB. So the executing thread does not leave a statement
         * while a Cancel for it is still being delivered: the kill has
         * been answered by the server before anything else is sent.
         *
         * <p><b>For at most {@link #waitMillis}, from the press.</b> The
         * second connection can open and then never answer (a dropped
         * route, a proxy that holds on), and the wait was then as long as
         * that: measured in the fourth review, still waiting after 45
         * seconds with the statement long over. The limit it was given
         * began when the statement came back, and on a route that has
         * gone silent the statement does not (fifth review: still running
         * after 35 seconds, and closing the connection hung behind it). So
         * a {@link Press} has its limit from the moment it is made, and a
         * thread of its own that holds it ({@link #watch}): a Cancel not
         * answered by then, or a statement not back, and the connection is
         * aborted under it, which is what brings the statement back.
         * Nothing is sent on that connection again:
         * {@link #takeUnanswered}.
         *
         * <p><b>Whatever is under way, not only a statement.</b> A tree
         * listing, the questions the edit gate asks after a Run and a
         * connect talk to the server too, and a Cancel pressed during one
         * did nothing, for ever (sixth review: a table expanded on a route
         * that had gone silent, and Run, Cancel and Disconnect all queued
         * behind it after 25 seconds). So the backend says when it begins
         * and ends a piece of work ({@link #begin}, {@link #end}), and a
         * press lasts until every piece it found under way is over.
         */
        private final Object boundary = new Object();

        /** How long after Cancel is pressed it has to be answered and the work to be over. */
        static final int WAIT_MILLIS = 10_000;

        private final long waitMillis;

        /** One press of Cancel. */
        private static final class Press {
            /** Which statement or question it found running; see {@link CancelHook#step}. */
            private final long step;
            /** The newest piece of work it found under way, or 0: then {@link #step} says when it is over. */
            private final long work;
            private final long until;

            Press(long step, long work, long waitMillis) {
                this.step = step;
                this.work = work;
                this.until = System.nanoTime() + waitMillis * 1_000_000L;
            }

            /** Milliseconds left of the limit, rounded up; 0 or less when it is over. */
            long left() {
                return (until - System.nanoTime() + 999_999L) / 1_000_000L;
            }
        }

        /** The Cancel on its way to the server, or null; guarded by {@link #boundary}. */
        private Press delivering;

        /** True once a Cancel missed its limit, or failed in silence; guarded by {@link #boundary}. */
        private boolean unanswered;

        /** True from a missed limit until the connection is aborted; guarded by {@link #boundary}. */
        private boolean aborting;

        /** Counts what the executing thread begins and ends; guarded by {@link #boundary}. */
        private long step;

        /** True while an Apply runs, whose questions between two statements are waited for too; guarded likewise. */
        private boolean applying;

        /** True when a Cancel was sent for the statement last parked; guarded by {@link #boundary}. */
        private boolean struck;

        /** The connection to abort at the limit, or null when it is not this backend's own; guarded likewise. */
        private Connection own;

        /** The connection a missed limit is about to abort: {@link #own} as it was then; guarded likewise. */
        private Connection condemned;

        /** The statement that was still running then, or null; guarded likewise. */
        private Statement stuck;

        /** The pieces of work under way, by number, oldest first; guarded likewise. */
        private final java.util.TreeSet<Long> under = new java.util.TreeSet<>();

        /** The number of the last piece of work begun; guarded likewise. */
        private long lastWork;

        /** The newest piece of work under way when Cancel was last pressed; guarded likewise. */
        private long pressedDuring;

        CancelHook() {
            this(WAIT_MILLIS);
        }

        /** With another limit, for the tests of it. */
        CancelHook(long waitMillis) {
            this.waitMillis = waitMillis;
        }

        /**
         * The connection the statements run on, when the backend dialled it
         * itself: only such a one is aborted. Null when there is none, and
         * never set for one shared with the rest of the IDE.
         */
        void owns(Connection connection) {
            synchronized (boundary) {
                own = connection;
            }
        }

        /**
         * A piece of work begins that may talk to the server: a console
         * script, an Apply, a listing, a question of the edit gate, a
         * connect. Called before the backend's monitor is waited for, so
         * that what is queued behind a stuck one is cancelled with it.
         * They may nest, and the outermost is the one a press waits for.
         *
         * @return its number, for {@link #end}
         */
        long begin() {
            synchronized (boundary) {
                under.add(++lastWork);
                return lastWork;
            }
        }

        /** That piece of work is over; waits for an abort that is just being done under it. */
        void end(long work) {
            boolean interrupted = false;
            synchronized (boundary) {
                under.remove(work);
                boundary.notifyAll();
                while (aborting) {
                    try {
                        boundary.wait(ABORT_MILLIS);
                    } catch (InterruptedException e) {
                        interrupted = true;
                    }
                }
            }
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }

        /** Whether Cancel was pressed while the work now under way was: it starts nothing new. */
        boolean pressed() {
            synchronized (boundary) {
                return lasts(pressedDuring);
            }
        }

        /** Whether any work a press found under way, up to number {@code work}, still is; under {@link #boundary}. */
        private boolean lasts(long work) {
            return !under.isEmpty() && under.first() <= work;
        }

        /** What {@link #dial} throws when a Cancel let the connecting go. */
        static final class DialCancelled extends Exception {
            private static final long serialVersionUID = 1L;
        }

        /** What came of one connect; guarded by {@link #boundary}. */
        private static final class Dial {
            private Connection made;
            private Exception failed;
            private boolean over;
            private boolean abandoned;
        }

        /**
         * Connects, on a thread of its own, so that a Cancel pressed
         * meanwhile need not wait for it: there is no connection yet that
         * could be aborted, and a server that accepts and never speaks
         * keeps a driver until its own limits, one after another. A
         * connect let go of ends by those limits, and what it may still
         * bring is closed.
         */
        Connection dial(java.util.concurrent.Callable<Connection> connect) throws Exception {
            Dial dial = new Dial();
            Threads.startDaemon(() -> {
                Connection made = null;
                Exception failed = null;
                try {
                    made = connect.call();
                } catch (Exception e) {
                    failed = e;
                } catch (Error e) {
                    failed = new SQLException(e); // a driver that will not load, or anything else: the caller is waiting
                }
                synchronized (boundary) {
                    dial.made = made;
                    dial.failed = failed;
                    dial.over = true;
                    boundary.notifyAll();
                    if (!dial.abandoned) {
                        return;
                    }
                }
                if (made != null) {
                    abort(made);
                }
            }, "DB Studio connect");
            boolean interrupted = false;
            try {
                synchronized (boundary) {
                    while (!dial.over && !lasts(pressedDuring)) {
                        try {
                            boundary.wait();
                        } catch (InterruptedException e) {
                            interrupted = true; // the driver would not have noticed either
                        }
                    }
                    if (!dial.over) {
                        dial.abandoned = true;
                        throw new DialCancelled();
                    }
                    if (dial.failed != null) {
                        throw dial.failed;
                    }
                    return dial.made;
                }
            } finally {
                if (interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
        }

        /**
         * Whether a Cancel missed its limit since this was last asked: it
         * was not answered, or the work was not over. A Cancel not
         * answered may still reach the server and interrupt whatever this
         * connection runs then, so the backend that owns the connection
         * is done with it.
         */
        boolean takeUnanswered() {
            synchronized (boundary) {
                boolean was = unanswered;
                unanswered = false;
                return was;
            }
        }

        /** The same question, leaving the answer for {@link #takeUnanswered}. */
        boolean unanswered() {
            synchronized (boundary) {
                return unanswered;
            }
        }

        /**
         * True from a {@link #cancel()} until the next {@link #arm()}.
         * Apply runs several statements inside one transaction, and a
         * Cancel that lands between two of them finds nothing in flight;
         * this is how it still stops the ones that have not run (3.14).
         */
        private volatile boolean cancelRequested;

        /** Forgets an earlier Cancel: called by {@link JdbcApply} as an Apply starts, with {@link #disarm} after it. */
        void arm() {
            cancelRequested = false;
            synchronized (boundary) {
                applying = true;
                step++;
            }
        }

        /** The Apply is over: a Cancel pressed now has nothing to stop. */
        void disarm() {
            synchronized (boundary) {
                applying = false;
                step++;
                boundary.notifyAll();
            }
        }

        /** Whether Cancel was pressed since {@link #arm()}. */
        boolean cancelRequested() {
            return cancelRequested;
        }

        /** The executing thread: this statement is the one a Cancel interrupts from now on. */
        void park(Statement statement) {
            synchronized (boundary) {
                inFlight = statement;
                struck = false;
                step++;
                boundary.notifyAll();
            }
        }

        /**
         * Whether a Cancel was sent for the statement last parked. It may
         * have come back all the same with no error: a cancelled
         * {@code SELECT SLEEP(9)} answers 1 on MySQL and MariaDB.
         */
        boolean struck() {
            synchronized (boundary) {
                return struck;
            }
        }

        /**
         * The executing thread: the statement has come back. Waits out a
         * Cancel that is still being delivered ({@link #boundary}), so
         * that what is sent next cannot be what it kills, and gives up on
         * one that is not answered in time.
         */
        void unpark() {
            boolean interrupted = false;
            boolean missed = false;
            synchronized (boundary) {
                inFlight = null;
                step++;
                boundary.notifyAll();
                while (delivering != null || aborting) {
                    long left = aborting ? ABORT_MILLIS : delivering.left();
                    if (left <= 0) {
                        miss();
                        missed = true;
                        break;
                    }
                    try {
                        boundary.wait(left);
                    } catch (InterruptedException e) {
                        interrupted = true; // the kill is no less on its way
                    }
                }
            }
            if (missed) {
                abortOwn();
            }
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }

        /**
         * A press has missed its limit; called under {@link #boundary}, by
         * whichever thread sees it first, and {@link #abortOwn} after it
         * without the lock.
         */
        private void miss() {
            delivering = null;
            unanswered = true;
            aborting = true;
            condemned = own;
            stuck = inFlight;
            boundary.notifyAll();
        }

        /**
         * Aborts the connection, and lets the executing thread go on when
         * that is done: what it asks next then fails at once, and never
         * runs beside a Cancel that may still arrive. (Without that wait
         * an Apply cancelled at its limit was rolled back or could not be,
         * by turns.)
         */
        private void abortOwn() {
            Connection late;
            Statement running;
            synchronized (boundary) {
                late = condemned;
                condemned = null;
                running = stuck;
                stuck = null;
            }
            try {
                if (late != null) {
                    abort(late, running);
                }
            } finally {
                synchronized (boundary) {
                    aborting = false;
                    boundary.notifyAll();
                }
            }
        }

        /**
         * Cancels the statement currently executing, if any; a no-op
         * otherwise. It never takes the backend's monitor, so it can fire
         * while the running script holds that; the lock it does take is
         * its own, and neither thread holds it while it waits. One Cancel
         * is under way at a time: a second press while the first is not
         * answered has nothing to add to it. Pressed while there is work
         * but no statement (a listing, a question between two statements
         * of an Apply), it interrupts nothing, and the answer has the same
         * limit. Pressed during a connect, it lets that go at once
         * ({@link #dial}).
         */
        void cancel() {
            cancelRequested = true;
            Statement running;
            Press mine;
            synchronized (boundary) {
                running = inFlight;
                if (!under.isEmpty()) {
                    pressedDuring = under.last();
                    boundary.notifyAll();
                }
                if (delivering != null || running == null && !applying && under.isEmpty()) {
                    return;
                }
                mine = new Press(step, under.isEmpty() ? 0 : under.last(), waitMillis);
                if (running != null) {
                    delivering = mine;
                    struck = true;
                }
            }
            watch(mine);
            if (running == null) {
                return;
            }
            boolean answered = false;
            try {
                running.cancel();
                answered = true;
            } catch (SQLException | RuntimeException e) {
                answered = neverSentOrAnswered(e) || refusedAsClosed(e, running);
                LOG.log(Level.FINE, "cancel failed", e);
            } finally {
                synchronized (boundary) {
                    if (delivering == mine) { // else the statement has given up on it, and said so
                        delivering = null;
                        unanswered |= !answered;
                        boundary.notifyAll();
                    }
                }
            }
        }

        /**
         * Holds a press to its limit, on a thread that waits on nothing
         * else: the one that pressed is in the driver, and the one that
         * runs the statement may be in a read that never ends.
         */
        private void watch(Press press) {
            Threads.startDaemon(() -> {
                synchronized (boundary) {
                    while (goesOn(press)) {
                        long left = press.left();
                        if (left <= 0) {
                            break;
                        }
                        try {
                            boundary.wait(left);
                        } catch (InterruptedException e) {
                            return; // nobody interrupts it but a JVM on its way out
                        }
                    }
                    if (!goesOn(press)) {
                        return; // answered, and the work is over; or it has given up by itself
                    }
                    miss();
                }
                abortOwn();
            }, "DB Studio Cancel limit");
        }

        /** Whether this press still waits for its answer, or for the end of what it found; under {@link #boundary}. */
        private boolean goesOn(Press press) {
            return delivering == press || (press.work > 0 ? lasts(press.work) : step == press.step);
        }

        /**
         * Whether a Cancel that failed leaves nothing on its way: the
         * second connection was refused, or the server answered with an
         * error of its own (too many connections). Anything else, a
         * silence above all, may have been sent.
         */
        private static boolean neverSentOrAnswered(Throwable failure) {
            Throwable cause = failure;
            for (int depth = 0; cause != null && depth < 16; depth++) {
                if (cause instanceof java.net.ConnectException
                        || cause instanceof SQLException sql && sql.getErrorCode() > 0) {
                    return true;
                }
                cause = cause.getCause();
            }
            return false;
        }

        /**
         * Whether the driver would not cancel the statement because it was
         * closed already, which it finds out before it sends anything.
         * MariaDB Connector/J 4.0.0 says so with SQLState 42000, a vendor
         * code of -1 and no cause; a failure on the way to the server has
         * a connection's SQLState (08…), a cause, or both.
         */
        private static boolean refusedAsClosed(Exception failure, Statement running) {
            if (!(failure instanceof SQLException sql) || sql.getCause() != null
                    || sql.getSQLState() == null || sql.getSQLState().startsWith("08")) {
                return false;
            }
            try {
                return running.isClosed();
            } catch (SQLException | RuntimeException e) {
                LOG.log(Level.FINE, "the statement would not say whether it is closed", e);
                return false;
            }
        }
    }

    /** How long {@link #abort} takes at the most. */
    private static final int ABORT_MILLIS = 1_000;

    /** How much of it a driver has for its own way of aborting before the socket is closed under it. */
    private static final int DRIVER_MILLIS = 800;

    /**
     * Ends a connection that has stopped answering, at once, whatever is
     * running on it: {@link Connection#abort}, not {@code close}, which
     * waits its turn behind the statement that will not come back.
     *
     * <p>pgJDBC closes its socket and is done. MariaDB Connector/J 4.0.0
     * first opens another connection to send a {@code KILL}, and closes
     * its own socket when that has been answered, refused, or timed out
     * (read from its bytecode; measured on 2026-12-24 on a route that had
     * gone silent: 5.0 seconds on both servers). The kill is worth
     * having where the route is alive, so it is given
     * {@link #DRIVER_MILLIS}; after that the socket is closed here.
     *
     * <p>sqlite-jdbc's abort does nothing, and a connection left open
     * after a COMMIT that never finished kept its lock on the file: every
     * later write, by anyone, was refused as "database is locked" until
     * the IDE was restarted (sixth review). So a connection that is still
     * open is closed as well. That close waits for the statement, which
     * SQLite gives up at its own {@code busy_timeout}, and nobody waits
     * for the close. A long query has no such end, and SQLite forgets an
     * interrupt that reaches it before the statement has begun, so the
     * statement that is running is cancelled once more first (seventh
     * review: such a query was still running after 14 seconds, and after
     * a Disconnect).
     *
     * <p>No part of it is waited for beyond {@link #ABORT_MILLIS}: over
     * TLS a socket's own {@code close} blocks behind a write that is
     * stuck (sixth review; 60 MB over a route that had stopped reading,
     * not back after 25 seconds). With {@code SO_LINGER} at 0 it does not
     * ask to say goodbye first ({@code SSLSocketImpl.closeNotify}).
     *
     * @param running the statement running on it, or null when none is
     */
    static void abort(Connection connection, Statement running) {
        Thread aborting = Threads.startDaemon(() -> {
            try {
                connection.abort(Runnable::run);
                if (!connection.isClosed()) {
                    if (running != null) {
                        running.cancel();
                    }
                    connection.close();
                }
            } catch (SQLException | RuntimeException e) {
                LOG.log(Level.FINE, "abort failed", e);
            }
        }, "DB Studio abort");
        if (over(aborting, DRIVER_MILLIS)) {
            return;
        }
        java.net.Socket socket = driverSocket(connection);
        if (socket != null) {
            over(Threads.startDaemon(() -> {
                try (socket) {
                    socket.setSoLinger(true, 0);
                } catch (java.io.IOException e) {
                    LOG.log(Level.FINE, "the socket would not close", e);
                }
            }, "DB Studio abort"), ABORT_MILLIS - DRIVER_MILLIS);
        }
    }

    /** The same where nothing is known to run on it. */
    static void abort(Connection connection) {
        abort(connection, null);
    }

    /** Closes a connection the ordinary way, and {@link #abort}s one that will not be closed within its second. */
    static void close(Connection connection) {
        Thread closing = Threads.startDaemon(() -> {
            try {
                connection.close();
            } catch (SQLException | RuntimeException e) {
                LOG.log(Level.FINE, "close failed", e);
            }
        }, "DB Studio close");
        if (!over(closing, ABORT_MILLIS)) {
            abort(connection);
        }
    }

    /** Waits for the thread for so long, and says whether it has ended. */
    private static boolean over(Thread thread, int millis) {
        try {
            thread.join(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return !thread.isAlive();
    }

    /**
     * The socket a connection speaks through, or null: MariaDB
     * Connector/J's and pgJDBC's. Neither has a public name;
     * {@code DriverTransactionStateTest} holds these against the shipped
     * jars. Without it an abort takes as long as the driver's own.
     */
    static java.net.Socket driverSocket(Connection connection) {
        Object client = call(connection, "getClient");
        if (client != null) {
            return field(client, "socket") instanceof java.net.Socket socket ? socket : null;
        }
        Object executor = call(connection, "getQueryExecutor");
        Object stream = executor == null ? null : field(executor, "pgStream");
        return stream != null && call(stream, "getSocket") instanceof java.net.Socket socket ? socket : null;
    }

    /** What an object's own field holds, by name, or null when it has none or will not say. */
    private static Object field(Object target, String name) {
        for (Class<?> type = target.getClass(); type != null; type = type.getSuperclass()) {
            try {
                java.lang.reflect.Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(target);
            } catch (NoSuchFieldException e) {
                // a wider type may have it
            } catch (ReflectiveOperationException | RuntimeException e) {
                LOG.log(Level.FINE, "the driver's socket could not be read", e);
                return null;
            }
        }
        return null;
    }

    /**
     * Every kind of table the tree shows (see {@link #SHOWN_TYPES}) via
     * {@code DatabaseMetaData.getTables}, tables before views, scoped by
     * the caller's catalog and schema pattern (either may be null for
     * "all"). On failure returns what was gathered and logs a WARNING
     * carrying {@code connectionName} — the connect error itself is the
     * backend's {@code open()} return value.
     */
    /**
     * The kinds of table the tree shows, in the words JDBC drivers use,
     * and in the order the tree shows them: what holds rows first, what is
     * derived from other tables after.
     *
     * <p>Each word past the first two was measured against a server before
     * it was added, because a kind that is not asked for is not listed and
     * nothing says so: {@code VIRTUAL TABLE} is SQLite's (FTS5, R-Tree),
     * from sqlite-jdbc 3.55.0.0 on; {@code PARTITIONED TABLE},
     * {@code FOREIGN TABLE}, {@code MATERIALIZED VIEW} and the two
     * {@code TEMPORARY} kinds are pgJDBC's (PostgreSQL 16, 3.13.3). A
     * partitioned parent is the table people query; before 3.13.3 the tree
     * showed its partitions and not the parent.
     *
     * <p>A kind is shown only if its columns can be read. MariaDB's
     * {@code LOCAL TEMPORARY} is the measured case (MariaDB 11.8): the
     * driver lists a temporary table and then has no columns for it, so
     * 3.13.3 left the kind out rather than show an entry that opened
     * empty. It is in since 3.13.4, because {@link #columns} now reads a
     * temporary table's columns from the server itself
     * ({@code SHOW COLUMNS}). Oracle's MySQL offers the same word and
     * lists nothing under it (MySQL 8.4): a temporary table there is in
     * no catalog a driver can read.
     */
    private static final List<String> SHOWN_TYPES = List.of(
            "TABLE", "PARTITIONED TABLE", "VIRTUAL TABLE", "FOREIGN TABLE", "TEMPORARY TABLE",
            "LOCAL TEMPORARY",
            "VIEW", "MATERIALIZED VIEW", "TEMPORARY VIEW");

    /** Where a driver's type sits in the tree: its place in {@link #SHOWN_TYPES}, unknown kinds last. */
    static int shownRank(String type) {
        for (int i = 0; i < SHOWN_TYPES.size(); i++) {
            if (type != null && SHOWN_TYPES.get(i).equalsIgnoreCase(type.trim())) {
                return i;
            }
        }
        return SHOWN_TYPES.size();
    }

    /**
     * Which table types to ask a driver for: every kind the tree shows
     * that THIS driver says it has, spelled as the driver spells it.
     *
     * <p>{@code getTables} takes types "from the list returned from
     * getTableTypes", so a type is only asked of a driver that offers it;
     * a driver that names none gets the two DB Studio has always asked
     * for. The list is asked each time because the answer belongs to the
     * driver's version: sqlite-jdbc 3.55.0.0 moved FTS5 and R-Tree tables
     * out of TABLE into a type of their own, and a fixed
     * {@code {"TABLE", "VIEW"}} silently stopped listing them.
     */
    static String[] wantedTypes(java.util.Collection<String> offered) {
        List<String> wanted = new ArrayList<>();
        for (String shown : SHOWN_TYPES) {
            for (String type : offered) {
                if (type != null && shown.equalsIgnoreCase(type.trim()) && !wanted.contains(type)) {
                    wanted.add(type);
                }
            }
        }
        return wanted.isEmpty() ? new String[]{"TABLE", "VIEW"} : wanted.toArray(String[]::new);
    }

    /** The driver's own list of table types; empty when it will not say. */
    private static List<String> offeredTypes(DatabaseMetaData meta) {
        List<String> offered = new ArrayList<>();
        try (ResultSet rs = meta.getTableTypes()) {
            // a driver's vocabulary is a handful of words; the bound is
            // against one that answers without end
            while (rs.next() && offered.size() < 64) {
                offered.add(rs.getString(1));
            }
        } catch (SQLException | RuntimeException e) {
            LOG.log(Level.FINE, "getTableTypes failed; asking for TABLE and VIEW", e);
            offered.clear();
        }
        return offered;
    }

    static List<TableInfo> listTables(Connection connection, String catalog,
            String schemaPattern, String connectionName) {
        List<TableInfo> tables = new ArrayList<>();
        try {
            DatabaseMetaData meta = connection.getMetaData();
            // the schema is one schema's name, never a pattern: see literalPattern
            try (ResultSet rs = meta.getTables(catalog, literalPattern(meta, schemaPattern), null,
                    wantedTypes(offeredTypes(meta)))) {
                while (rs.next()) {
                    tables.add(new TableInfo(
                            nz(rs.getString("TABLE_CAT")),
                            nz(rs.getString("TABLE_SCHEM")),
                            nz(rs.getString("TABLE_NAME")),
                            nz(rs.getString("TABLE_TYPE"))));
                }
            }
        } catch (SQLException e) {
            LOG.log(Level.WARNING, "listTables failed for " + connectionName, e);
        }
        // JDBC orders its answer by the type's NAME, which put a foreign
        // table above every table once more than two kinds were asked for.
        // The sort is stable: inside a kind the driver's order stands.
        tables.sort(java.util.Comparator.comparingInt(t -> shownRank(t.type())));
        return tables;
    }

    /**
     * Columns of one table via {@code getColumns} cross-referenced with
     * {@code getPrimaryKeys}. Same failure contract as
     * {@link #listTables}.
     *
     * <p>Two engines answer for the wrong table through that route, and
     * the answer arms in-grid edits, so each has its own (3.13.4, all
     * measured):
     * <ul>
     *   <li>MySQL and MariaDB keep a temporary table out of
     *       {@code information_schema.COLUMNS}. The driver has no columns
     *       for one, and when a temporary table hides a real table of the
     *       same name it describes the real one, whose key the temporary
     *       copy need not have. A table that is temporary in this session
     *       is read with {@code SHOW COLUMNS}, which sees what a query
     *       sees.</li>
     *   <li>sqlite-jdbc ignores the schema. Asked for {@code other.acct}
     *       in an attached database it describes {@code main.acct}. A
     *       table named with its schema is read with
     *       {@code pragma_table_info(table, schema)}.</li>
     * </ul>
     */
    static List<ColumnInfo> columns(Connection connection, TableInfo table) {
        try {
            DatabaseMetaData meta = connection.getMetaData();
            String product = nz(meta.getDatabaseProductName()).toLowerCase(Locale.ROOT);
            boolean mySqlFamily = product.contains("mysql") || product.contains("mariadb");
            if (mySqlFamily && (table.isTemporary() || isTemporaryNow(connection, table))) {
                return showColumns(connection, table);
            }
            if (product.contains("sqlite") && blankToNull(table.schema()) != null) {
                return sqliteSchemaColumns(connection, table);
            }
            List<ColumnInfo> columns = metadataColumns(meta, table);
            // the temporary check can be refused (a privilege, a server that
            // words its DDL differently); no columns at all is the other sign
            return columns.isEmpty() && mySqlFamily ? showColumns(connection, table) : columns;
        } catch (SQLException e) {
            LOG.log(Level.WARNING, "columns failed for " + table.name(), e);
            return new ArrayList<>();
        }
    }

    private static List<ColumnInfo> metadataColumns(DatabaseMetaData meta, TableInfo table) {
        List<ColumnInfo> columns = new ArrayList<>();
        String catalog = blankToNull(table.catalog());
        String schema = blankToNull(table.schema());
        try {
            Set<String> pkNames = new HashSet<>();
            try (ResultSet rs = meta.getPrimaryKeys(catalog, schema, table.name())) {
                while (rs.next()) {
                    pkNames.add(rs.getString("COLUMN_NAME"));
                }
            }
            try (ResultSet rs = meta.getColumns(catalog, literalPattern(meta, schema),
                    literalPattern(meta, table.name()), null)) {
                while (rs.next()) {
                    String name = nz(rs.getString("COLUMN_NAME"));
                    columns.add(new ColumnInfo(
                            name,
                            nz(rs.getString("TYPE_NAME")),
                            rs.getInt("COLUMN_SIZE"),
                            rs.getInt("NULLABLE") != DatabaseMetaData.columnNoNulls,
                            pkNames.contains(name)));
                }
            }
        } catch (SQLException e) {
            LOG.log(Level.WARNING, "columns failed for " + table.name(), e);
        }
        return columns;
    }

    /**
     * A name as a pattern that matches only itself. {@code getColumns}
     * reads its schema and table arguments as LIKE patterns, so
     * {@code a_b} also matched {@code a1b} and {@code a%b}: measured on
     * all four SQL engines for 3.13.4, {@code a_b} was described by five
     * columns from three tables, and the first {@code id} was another
     * table's. The driver names its own escape.
     */
    static String literalPattern(DatabaseMetaData meta, String name) throws SQLException {
        String escape = meta.getSearchStringEscape();
        return literalPattern(escape, name);
    }

    static String literalPattern(String escape, String name) {
        if (name == null || escape == null || escape.isEmpty()) {
            return name;
        }
        StringBuilder pattern = new StringBuilder(name.length() + 4);
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c == '_' || c == '%' || name.startsWith(escape, i)) {
                pattern.append(escape);
            }
            pattern.append(c);
        }
        return pattern.toString();
    }

    /** The most columns one table is read for; MySQL's own ceiling is 4096. */
    private static final int MAX_COLUMNS = 4096;

    /** A MySQL or MariaDB table by name, with its database when the entry carries one. */
    private static String mySqlName(TableInfo table) {
        String database = blankToNull(table.catalog()) != null ? table.catalog() : blankToNull(table.schema());
        String name = SqlDialect.quote("`", table.name());
        return database == null ? name : SqlDialect.quote("`", database) + "." + name;
    }

    /**
     * Whether the name is a temporary table in THIS session right now,
     * which is the table a query on the name reads. The server's own DDL
     * is the only place that says so on MySQL 8.4, where a temporary table
     * is in no catalog. Any refusal reads as "no" here, where the answer
     * only chooses how the columns are read; {@link #temporaryNow} keeps
     * the three answers apart for the one caller that must.
     */
    private static boolean isTemporaryNow(Connection connection, TableInfo table) {
        return temporaryNow(connection, table).yes();
    }

    /** MySQL's and MariaDB's ER_TABLEACCESS_DENIED_ERROR. */
    private static final int TABLE_ACCESS_DENIED = 1142;

    /**
     * Whether the name is a temporary table in this session: YES when the
     * server's DDL for it begins {@code CREATE TEMPORARY TABLE}, NO when
     * it begins otherwise, and UNKNOWN when the server would not print it.
     *
     * <p>One refusal is an answer. An account without the SHOW privilege
     * on the table is refused with error 1142, and the same account is
     * shown the DDL of a temporary table of that name, because a
     * temporary table belongs to the session that made it (measured on
     * 2026-12-24, MariaDB 11.8 and MySQL 8.4, an account holding only
     * column grants and CREATE TEMPORARY TABLES). So 1142 is NO.
     */
    static Answer temporaryNow(Connection connection, TableInfo table) {
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SHOW CREATE TABLE " + mySqlName(table))) {
            String ddl = rs.next() && rs.getMetaData().getColumnCount() >= 2 ? rs.getString(2) : null;
            return ddl == null ? Answer.UNKNOWN : Answer.of(isTemporaryDdl(ddl));
        } catch (SQLException e) {
            LOG.log(Level.FINE, "SHOW CREATE TABLE refused for " + table.name(), e);
            return e.getErrorCode() == TABLE_ACCESS_DENIED ? Answer.NO : Answer.UNKNOWN;
        } catch (RuntimeException e) {
            LOG.log(Level.FINE, "SHOW CREATE TABLE would not answer for " + table.name(), e);
            return Answer.UNKNOWN;
        }
    }

    /** True for the DDL both servers print for a temporary table. */
    static boolean isTemporaryDdl(String ddl) {
        return ddl != null && ddl.stripLeading().toUpperCase(Locale.ROOT).startsWith("CREATE TEMPORARY TABLE");
    }

    /**
     * A MySQL or MariaDB table's storage engine, and whether a ROLLBACK
     * undoes what was written to it.
     *
     * @param name          the engine as the catalog names it; empty when
     *                      it could not be read
     * @param transactional YES for an engine DB Studio has seen roll back,
     *                      NO for one the server says has no transactions,
     *                      UNKNOWN for everything else
     */
    record TableEngine(String name, Answer transactional) {

        /** The engine nobody could name. */
        static final TableEngine UNREAD = new TableEngine("", Answer.UNKNOWN);

        TableEngine {
            name = name == null ? "" : name;
            transactional = transactional == null ? Answer.UNKNOWN : transactional;
        }
    }

    /**
     * The one engine a rollback is known to undo: every round of the
     * live suites and of the reviews' hammers (some 48,500 cancelled,
     * failed and refused Applies on MariaDB 11.8 and MySQL 8.4) ran on
     * InnoDB and none left a row behind. No other engine that
     * {@code information_schema.ENGINES} calls transactional was there to
     * be proved (MariaDB lists SEQUENCE, which holds no rows to edit), so
     * none is named.
     */
    private static final String KNOWN_TRANSACTIONAL = "InnoDB";

    /** The most rows the catalog is read for one table's engine: the table, and a temporary one over it. */
    private static final int MAX_ENGINE_ROWS = 8;

    /**
     * The storage engine of the table a statement on this name writes
     * to, and whether a rollback undoes it. Never null, and never a
     * guess: an engine that could not be read is {@link TableEngine#UNREAD},
     * which {@link JdbcApply} treats as "a rollback may undo nothing".
     *
     * <p>Until the third review the engine was the word after
     * {@code ) ENGINE=} in {@code SHOW CREATE TABLE}, and an unreadable
     * one was taken for transactional. Both were wrong, measured: an
     * account holding only column grants is refused that statement
     * (error 1142) and its MyISAM table read as one a rollback undoes;
     * and a column named <code>x\n) ENGINE=InnoDB</code> is printed by
     * both servers with its line break as it is, so the pattern read
     * InnoDB off a MyISAM table. The catalog is asked instead, with the
     * database and the name bound:
     * <ul>
     *   <li>{@code information_schema.TABLES} answers the column-grants
     *       account on both servers. The name is compared exactly here as
     *       well as by the server, and exactly one base table must
     *       answer.</li>
     *   <li>A temporary table hides the real one of its name. MariaDB
     *       lists it there as {@code TEMPORARY}, beside the real table;
     *       MySQL 8.4 lists only the real one. So {@link #temporaryNow}
     *       is asked first, and for a temporary table only a row that
     *       says {@code TEMPORARY} is taken: on MySQL there is none, and
     *       the engine is unread.</li>
     *   <li>{@code InnoDB} is transactional. Any other engine is asked of
     *       {@code information_schema.ENGINES}: NO there is NO, and YES
     *       there is still UNKNOWN (see {@link #KNOWN_TRANSACTIONAL}).</li>
     * </ul>
     * Three round trips at most, of MySQL and MariaDB only.
     */
    static TableEngine tableEngine(Connection connection, TableInfo table) {
        Answer temporary = temporaryNow(connection, table);
        if (!temporary.known()) {
            return TableEngine.UNREAD;
        }
        String database = blankToNull(table.catalog()) != null ? table.catalog() : blankToNull(table.schema());
        String engine = null;
        int answers = 0;
        try (java.sql.PreparedStatement ps = connection.prepareStatement(
                "SELECT TABLE_NAME, TABLE_TYPE, ENGINE FROM information_schema.TABLES"
                + " WHERE TABLE_SCHEMA = COALESCE(?, DATABASE()) AND TABLE_NAME = ?")) {
            ps.setString(1, database);
            ps.setString(2, table.name());
            try (ResultSet rs = ps.executeQuery()) {
                for (int seen = 0; rs.next() && seen < MAX_ENGINE_ROWS; seen++) {
                    boolean listedTemporary = "TEMPORARY".equalsIgnoreCase(nz(rs.getString(2)).trim());
                    if (!table.name().equals(rs.getString(1)) || listedTemporary != temporary.yes()) {
                        continue;
                    }
                    answers++;
                    engine = blankToNull(nz(rs.getString(3)).trim());
                }
            }
        } catch (SQLException | RuntimeException e) {
            LOG.log(Level.FINE, "information_schema.TABLES was not readable for " + table.name(), e);
            return TableEngine.UNREAD;
        }
        if (answers != 1 || engine == null) {
            return TableEngine.UNREAD; // a view has no engine; two answers are no answer
        }
        if (KNOWN_TRANSACTIONAL.equalsIgnoreCase(engine)) {
            return new TableEngine(engine, Answer.YES);
        }
        try (java.sql.PreparedStatement ps = connection.prepareStatement(
                "SELECT TRANSACTIONS FROM information_schema.ENGINES WHERE ENGINE = ?")) {
            ps.setString(1, engine);
            try (ResultSet rs = ps.executeQuery()) {
                String says = rs.next() ? nz(rs.getString(1)).trim() : "";
                return new TableEngine(engine, "NO".equalsIgnoreCase(says) ? Answer.NO : Answer.UNKNOWN);
            }
        } catch (SQLException | RuntimeException e) {
            LOG.log(Level.FINE, "information_schema.ENGINES was not readable", e);
            return new TableEngine(engine, Answer.UNKNOWN);
        }
    }

    /** MySQL's and MariaDB's ER_WARNING_NOT_COMPLETE_ROLLBACK. */
    private static final int NOT_COMPLETE_ROLLBACK = 1196;

    /**
     * The server's own words when the ROLLBACK just run left something
     * behind ("Some non-transactional changed tables couldn't be rolled
     * back", warning 1196 on MySQL and MariaDB), else null. The second net
     * under {@link #engineWithoutTransactions}: that one reads the table
     * before the statement, this one reads what the server said after the
     * rollback, and it holds when the DDL could not be read. Call
     * {@link Connection#clearWarnings()} before the rollback.
     */
    static String incompleteRollback(Connection connection) {
        try {
            int seen = 0;
            for (java.sql.SQLWarning w = connection.getWarnings(); w != null && seen < 64;
                    w = w.getNextWarning(), seen++) {
                if (w.getErrorCode() == NOT_COMPLETE_ROLLBACK) {
                    return message(w);
                }
            }
        } catch (SQLException | RuntimeException e) {
            LOG.log(Level.FINE, "the warnings after a rollback were not readable", e);
        }
        return null;
    }

    /**
     * Whether the DRIVER knows the session to be inside a transaction it
     * was not asked for through JDBC: someone typed {@code BEGIN} or
     * {@code START TRANSACTION} into a console. {@code getAutoCommit()}
     * still answers true then, and a {@code commit()} or {@code rollback()}
     * of Apply's own would end that person's transaction with it.
     *
     * <p>Two drivers say, each from what the server reported with its last
     * answer, and each is asked by name so that a Services connection,
     * whose driver lives in another class loader, answers the same way:
     * pgJDBC's {@code getTransactionState()} is {@code IDLE} outside a
     * transaction, and MariaDB Connector/J's
     * {@code getContext().getServerStatus()} carries the protocol's
     * in-transaction bit, for MariaDB and MySQL servers alike. A driver
     * that says neither reads as "not known to be", which is what Oracle's
     * own Connector/J is (traced, never run here: no jar). That is why a
     * MySQL or MariaDB session is asked of the SERVER first
     * ({@link #mySqlInTransaction}, {@link #mySqlAutocommit}) and the
     * driver is the second opinion; PostgreSQL has no such question to
     * ask a server, and pgJDBC's state is the server's own word, sent
     * with every answer. {@code DriverTransactionStateTest} holds both
     * names against the shipped jars.
     *
     * <p>The answer has three values and is never folded into two here:
     * YES inside a transaction, NO outside one, UNKNOWN when the driver is
     * neither of the two that say. NO matters as much as YES: it is how
     * Apply learns that the transaction it began has been ended by someone
     * else. And UNKNOWN is not NO: a boolean form of this question once
     * read a silent driver as "not in a transaction", and Apply committed
     * a person's open work with its own.
     *
     * <p>Asked after a statement that SUCCEEDED. MariaDB Connector/J sets
     * its bit itself after any error ({@code ErrorPacket}, 4.0.0), to be
     * on the safe side: a YES then says nothing of the server. Taken for
     * the server's word, it had every Apply refused as "already inside a
     * transaction" on a MySQL that does not know a variable Apply had
     * asked for (seventh review; MySQL before 5.7.20).
     */
    static Answer driverTransactionOpen(Connection connection) {
        Object state = call(connection, "getTransactionState");
        if (state != null) {
            // FAILED is inside a transaction too: one that will not commit
            // (see driverTransactionFailed, which is asked before a COMMIT)
            return Answer.of(!"IDLE".equals(state.toString()));
        }
        Object context = call(connection, "getContext");
        Object status = context == null ? null : call(context, "getServerStatus");
        return status instanceof Number n ? Answer.of((n.intValue() & SERVER_STATUS_IN_TRANSACTION) != 0)
                : Answer.UNKNOWN;
    }

    /**
     * Whether a PostgreSQL session is inside a transaction that a
     * statement has aborted: YES for pgJDBC's {@code FAILED}, NO for
     * {@code OPEN} and {@code IDLE}, UNKNOWN when the driver is not one
     * that says.
     *
     * <p>PostgreSQL answers a {@code COMMIT} of such a transaction with
     * the command tag {@code ROLLBACK}, and with no error and no warning.
     * JDBC has no way to read a command tag, and pgJDBC 42.7.15 keeps
     * only the count that came with it (read from its bytecode:
     * {@code StatementResultHandler.handleCommandStatus}; the
     * {@code raiseExceptionOnSilentRollback} property of earlier lines is
     * not in this jar). Measured on 2026-12-23 against PostgreSQL 16:
     * {@code Statement.execute("COMMIT")} after a failed statement
     * returned as a success with the row unchanged, and so did the
     * driver's own commit method. So the state is asked BEFORE the
     * commit, on a connection nobody else can run a statement on.
     */
    static Answer driverTransactionFailed(Connection connection) {
        Object state = call(connection, "getTransactionState");
        return state == null ? Answer.UNKNOWN : Answer.of("FAILED".equals(state.toString()));
    }

    /**
     * A yes-or-no answer a server gave as a number, with SQL NULL read as
     * "it would not say". {@code getInt} answers 0 for a NULL, which here
     * would be a definite "no": with {@code @@in_transaction} answered
     * NULL by a proxy and a person's transaction open, Apply ran inside
     * it and rolled their work back (third review of 3.14; no real server
     * was seen to answer NULL).
     */
    static Answer flag(ResultSet rs, int column) throws SQLException {
        int value = rs.getInt(column);
        return rs.wasNull() ? Answer.UNKNOWN : Answer.of(value != 0);
    }

    /** The MySQL protocol's SERVER_STATUS_IN_TRANS. */
    static final int SERVER_STATUS_IN_TRANSACTION = 1;

    /** MySQL's and MariaDB's ER_UNKNOWN_SYSTEM_VARIABLE. */
    private static final int UNKNOWN_SYSTEM_VARIABLE = 1193;

    /** MySQL's and MariaDB's ER_CANT_CHANGE_TX_CHARACTERISTICS. */
    private static final int TRANSACTION_IN_PROGRESS = 1568;

    /**
     * Whether a MySQL or MariaDB SERVER has autocommit on for this
     * session; UNKNOWN when it would not say. Asked of the server because
     * a driver's {@code getAutoCommit()} can be a flag the driver keeps
     * for itself, which a {@code SET autocommit=0} typed into a console
     * never reaches.
     */
    static Answer mySqlAutocommit(Connection connection) {
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SELECT @@autocommit")) {
            return rs.next() ? flag(rs, 1) : Answer.UNKNOWN;
        } catch (SQLException | RuntimeException e) {
            LOG.log(Level.FINE, "@@autocommit was not readable", e);
            return Answer.UNKNOWN;
        }
    }

    /**
     * Whether a MySQL or MariaDB SERVER says this session is inside a
     * transaction; UNKNOWN when it would not say.
     *
     * <p>Measured on 2026-12-23 (MariaDB 11.8, MySQL 8.4, as root and as
     * an account holding SELECT and UPDATE on one database). MariaDB has
     * {@code @@in_transaction}, for every account. MySQL has no such
     * variable (error 1193), and the two tables that would say
     * ({@code performance_schema.events_transactions_current},
     * {@code information_schema.innodb_trx}) are closed to an ordinary
     * account on both servers. What MySQL does answer, to every account, is
     * {@code SET TRANSACTION ISOLATION LEVEL}: inside a transaction it is
     * refused with error 1568, "Transaction characteristics can't be
     * changed while a transaction is in progress", and outside one it is
     * accepted. It is asked with the level the session already has. An
     * accepted one is not nothing: it sets the level of the NEXT transaction, and so replaces a level
     * the person had set for their next transaction alone, with a
     * {@code SET TRANSACTION} of their own typed into the console. What
     * makes that harmless is who the next transaction belongs to: this is
     * asked only on the way into Apply's own, which begins next and would
     * have used up that one-shot level itself. In every state tried the
     * answer agreed with the protocol's in-transaction bit, a MyISAM write
     * under {@code autocommit=0} included (in a transaction on MySQL, not
     * on MariaDB).
     */
    static Answer mySqlInTransaction(Connection connection) {
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SELECT @@in_transaction")) {
            return rs.next() ? flag(rs, 1) : Answer.UNKNOWN;
        } catch (SQLException e) {
            if (e.getErrorCode() != UNKNOWN_SYSTEM_VARIABLE) {
                LOG.log(Level.FINE, "@@in_transaction was not readable", e);
                return Answer.UNKNOWN;
            }
        } catch (RuntimeException e) {
            LOG.log(Level.FINE, "@@in_transaction was not readable", e);
            return Answer.UNKNOWN;
        }
        String sameLevel = sameIsolationLevel(connection);
        if (sameLevel == null) {
            return Answer.UNKNOWN;
        }
        try (Statement st = connection.createStatement()) {
            st.execute(sameLevel);
            return Answer.NO;
        } catch (SQLException e) {
            if (e.getErrorCode() == TRANSACTION_IN_PROGRESS) {
                return Answer.YES;
            }
            LOG.log(Level.FINE, "SET TRANSACTION was refused for another reason", e);
            return Answer.UNKNOWN;
        } catch (RuntimeException e) {
            LOG.log(Level.FINE, "SET TRANSACTION would not answer", e);
            return Answer.UNKNOWN;
        }
    }

    /** The statement that sets the next transaction to the isolation level the session already has. */
    private static String sameIsolationLevel(Connection connection) {
        String level;
        try (Statement st = connection.createStatement()) {
            level = isolationLevel(st);
        } catch (SQLException | RuntimeException e) {
            LOG.log(Level.FINE, "the isolation level was not readable", e);
            return null;
        }
        return switch (nz(level).trim().toUpperCase(Locale.ROOT)) {
            case "READ-UNCOMMITTED" -> "SET TRANSACTION ISOLATION LEVEL READ UNCOMMITTED";
            case "READ-COMMITTED" -> "SET TRANSACTION ISOLATION LEVEL READ COMMITTED";
            case "REPEATABLE-READ" -> "SET TRANSACTION ISOLATION LEVEL REPEATABLE READ";
            case "SERIALIZABLE" -> "SET TRANSACTION ISOLATION LEVEL SERIALIZABLE";
            default -> null;
        };
    }

    /** The session's isolation level by its name since MySQL 5.7.20, or by the only one a server before that knows. */
    private static String isolationLevel(Statement st) throws SQLException {
        try (ResultSet rs = st.executeQuery("SELECT @@transaction_isolation")) {
            return rs.next() ? rs.getString(1) : null;
        } catch (SQLException e) {
            if (e.getErrorCode() != UNKNOWN_SYSTEM_VARIABLE) {
                throw e;
            }
        }
        try (ResultSet rs = st.executeQuery("SELECT @@tx_isolation")) {
            return rs.next() ? rs.getString(1) : null;
        }
    }

    /**
     * A MySQL or MariaDB session's {@code sql_mode}, or null when the
     * server would not say, a NULL answer included. An empty text is an
     * answer: no mode is set.
     */
    static String sqlMode(Connection connection) {
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SELECT @@SESSION.sql_mode")) {
            return rs.next() ? rs.getString(1) : null;
        } catch (SQLException | RuntimeException e) {
            LOG.log(Level.FINE, "sql_mode was not readable", e);
            return null;
        }
    }

    /** Whether one mode is among those a {@code sql_mode} lists. */
    static boolean hasMode(String sqlMode, String mode) {
        for (String each : sqlMode.split(",")) {
            if (each.trim().equalsIgnoreCase(mode)) {
                return true;
            }
        }
        return false;
    }

    /**
     * A PostgreSQL session's {@code standard_conforming_strings}: YES
     * when a backslash in an ordinary literal is itself, NO when it
     * escapes, UNKNOWN when the server would not say.
     */
    static Answer standardConformingStrings(Connection connection) {
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SHOW standard_conforming_strings")) {
            if (!rs.next()) {
                return Answer.UNKNOWN;
            }
            String says = nz(rs.getString(1)).trim();
            return "on".equalsIgnoreCase(says) ? Answer.YES
                    : "off".equalsIgnoreCase(says) ? Answer.NO : Answer.UNKNOWN;
        } catch (SQLException | RuntimeException e) {
            LOG.log(Level.FINE, "standard_conforming_strings was not readable", e);
            return Answer.UNKNOWN;
        }
    }

    /**
     * Whether a MySQL or MariaDB server tells table and database names
     * apart by letter case: YES when {@code lower_case_table_names} is 0
     * (the default on Linux), NO when it is 1 or 2, UNKNOWN when it would
     * not say. The setting is the server's and fixed while it runs, so a
     * backend asks once per session.
     */
    static Answer tableNamesAreExact(Connection connection) {
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SELECT @@lower_case_table_names = 0")) {
            return rs.next() ? flag(rs, 1) : Answer.UNKNOWN;
        } catch (SQLException | RuntimeException e) {
            LOG.log(Level.FINE, "@@lower_case_table_names was not readable", e);
            return Answer.UNKNOWN;
        }
    }

    /** What SQLite's {@code typeof} calls a number. */
    private static final Set<String> SQLITE_NUMBERS = Set.of("integer", "real");

    /**
     * The kinds of value a SQLite column holds, when it holds more than
     * one ("integer, text"), {@code ""} when it holds one or nothing,
     * null when SQLite would not say.
     *
     * <p>SQLite orders values by kind before it orders them by value:
     * NULL, then numbers, then texts, then blobs. So the first and the
     * last value in order are of one kind only when all of them are, and
     * for a key column both ends are found on its index without reading
     * the rows. Integers and reals are one kind in that order and one
     * kind here: a key cannot hold two numbers that are equal, and the
     * bundled driver prints a real with all of its digits (measured on
     * sqlite-jdbc 3.55: 0.1+0.2 reads {@code 0.30000000000000004}).
     */
    static String storedKinds(Connection connection, TableInfo table, String column) {
        String from = " FROM " + SqlDialect.qualifiedTable("\"", table);
        String name = SqlDialect.quote("\"", column);
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SELECT"
                     + " (SELECT typeof(" + name + ")" + from + " ORDER BY " + name + " LIMIT 1),"
                     + " (SELECT typeof(" + name + ")" + from + " ORDER BY " + name + " DESC LIMIT 1)")) {
            if (!rs.next()) {
                return null;
            }
            String first = rs.getString(1);
            String last = rs.getString(2);
            if (first == null && last == null) {
                return ""; // no rows
            }
            if (first == null || last == null) {
                return null;
            }
            boolean numbers = SQLITE_NUMBERS.contains(first) && SQLITE_NUMBERS.contains(last);
            return numbers || first.equals(last) ? "" : first + ", " + last;
        } catch (SQLException | RuntimeException e) {
            LOG.log(Level.FINE, "the kinds of value in " + column + " were not readable", e);
            return null;
        }
    }

    /**
     * What a MySQL or MariaDB server said it did to a value on the way
     * into its column.
     *
     * @param changed YES when it warned that what it stored is not what
     *                the statement said, NO when it warned of no such
     *                thing, UNKNOWN when its warnings could not all be
     *                read
     * @param words   the server's own words for the first such warning,
     *                else empty
     */
    record Stored(Answer changed, String words) {

        static final Stored AS_WRITTEN = new Stored(Answer.NO, "");
        static final Stored UNREAD = new Stored(Answer.UNKNOWN, "");
    }

    /**
     * The warnings that say a value was changed to fit, by error code.
     * Seen on both MariaDB 11.8 and MySQL 8.4 on 2026-12-24, by typing a
     * value that does not fit into each of eighteen column types, with
     * {@code sql_mode} empty and with the server's default:
     * <ul>
     *   <li>1264, out of range (numbers, dates, YEAR, BIT);</li>
     *   <li>1265, data truncated (texts, ENUM, SET, binary, dates; and as
     *       a Note, under the default mode too, digits rounded off a
     *       DECIMAL and the time dropped from a DATE);</li>
     *   <li>1292, incorrect date value (the Note MySQL gives where
     *       MariaDB gives 1265);</li>
     *   <li>1366, incorrect value for column (a word in an INT, letters
     *       the column's character set lacks);</li>
     *   <li>1048, column cannot be null (an empty value is stored);</li>
     *   <li>1299, invalid TIMESTAMP value: an hour that a time zone's
     *       change to summer time skips is stored as the next one there
     *       is;</li>
     *   <li>1906, MariaDB alone: a value for a generated column was
     *       ignored;</li>
     *   <li>1263, a NULL replaced by the column's default, and 1406, data
     *       too long: not seen as an UPDATE's warning, and here in case a
     *       server words one by it.</li>
     * </ul>
     *
     * <p>Both servers' lists of errors were read for others (MySQL's
     * {@code events_errors_summary_global_by_error}, MariaDB's
     * {@code mysqld_error.h}). Left out, because what they say was changed
     * is not a column of the row: 1260, 1300, 1301, 1365, 1411, 1441,
     * 1916, 1917 and 1977 are about the result of a function; 1261, 1262
     * and MySQL's 6040s to 6130s about loading a file; 1364 about an
     * INSERT; 3751 and 3752 about an index entry.
     *
     * <p>Most changes come with no warning at all, or with one about
     * something else, so the row is read back as well ({@link ReadBack}).
     */
    private static final Set<Integer> VALUE_CHANGED = Set.of(1048, 1263, 1264, 1265, 1292, 1299, 1366, 1406, 1906);

    /** MySQL's own ceiling on the warnings it keeps for one statement. */
    private static final int MAX_WARNINGS = 65_535;

    /**
     * What the statement just run on this connection was warned of. Asked
     * before anything else is run: the next statement forgets it.
     *
     * <p>The count is asked beside the list, because a session can be
     * told to keep fewer warnings than there were
     * ({@code SET max_error_count = 0}: one warning counted, none listed,
     * on both servers). A list shorter than the count, with nothing in
     * it that says the value was changed, is UNKNOWN.
     */
    static Stored stored(Connection connection) {
        try (Statement st = connection.createStatement()) {
            long counted;
            try (ResultSet rs = st.executeQuery("SHOW COUNT(*) WARNINGS")) {
                counted = rs.next() ? rs.getLong(1) : -1;
                if (counted < 0 || rs.wasNull()) {
                    return Stored.UNREAD;
                }
            }
            if (counted == 0) {
                return Stored.AS_WRITTEN;
            }
            long listed = 0;
            try (ResultSet rs = st.executeQuery("SHOW WARNINGS")) {
                while (rs.next() && listed < MAX_WARNINGS) {
                    listed++;
                    int code = rs.getInt(2);
                    if (rs.wasNull()) {
                        return Stored.UNREAD;
                    }
                    if (VALUE_CHANGED.contains(code)) {
                        return new Stored(Answer.YES, message(new SQLException(rs.getString(3))));
                    }
                }
            }
            return listed < counted ? Stored.UNREAD : Stored.AS_WRITTEN;
        } catch (SQLException | RuntimeException e) {
            LOG.log(Level.FINE, "the statement's warnings were not readable", e);
            return Stored.UNREAD;
        }
    }

    /** PostgreSQL's {@code pg_rewrite.ev_type} for a rule on UPDATE. */
    private static final String RULE_ON_UPDATE = "2";

    /**
     * The name of a rule that runs INSTEAD of an UPDATE on a PostgreSQL
     * table, {@code ""} when it has none, null when the catalog would not
     * say.
     *
     * <p>Measured on 2026-12-23 against PostgreSQL 16: with
     * {@code CREATE RULE ... AS ON UPDATE TO t DO INSTEAD UPDATE shadow ...}
     * the edit's UPDATE came back with a count of 1, which was the shadow
     * table's row; Apply said "Applied" and the edited row was unchanged.
     * A count cannot tell these apart, so the table is asked before a
     * grid on it is armed. One bounded read of {@code pg_rewrite}, which
     * every role may read.
     */
    static String insteadOfUpdateRule(Connection connection, TableInfo table) {
        // a table named without its schema is the one the session's search
        // path finds, which is the one an UPDATE without a schema reaches
        boolean named = !nz(table.schema()).isBlank();
        String sql = "SELECT r.rulename FROM pg_catalog.pg_rewrite r"
                + " JOIN pg_catalog.pg_class c ON c.oid = r.ev_class"
                + " JOIN pg_catalog.pg_namespace n ON n.oid = c.relnamespace"
                + " WHERE c.relname = ? AND r.ev_type = ? AND r.is_instead AND "
                + (named ? "n.nspname = ?" : "pg_catalog.pg_table_is_visible(c.oid)")
                + " ORDER BY r.rulename LIMIT 1";
        try (java.sql.PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, table.name());
            ps.setString(2, RULE_ON_UPDATE);
            if (named) {
                ps.setString(3, table.schema());
            }
            try (ResultSet rs = ps.executeQuery()) {
                // a rule without a name is not "no rule": null, unread
                return rs.next() ? blankToNull(rs.getString(1)) : "";
            }
        } catch (SQLException | RuntimeException e) {
            LOG.log(Level.FINE, "pg_rewrite was not readable", e);
            return null;
        }
    }

    /**
     * Whether the connection still answers, asked with the driver's own
     * bounded ping. False is "closed, or would not say in three seconds".
     */
    static boolean alive(Connection connection) {
        try {
            return !connection.isClosed() && connection.isValid(3);
        } catch (SQLException | RuntimeException e) {
            LOG.log(Level.FINE, "the connection would not say whether it is alive", e);
            return false;
        }
    }

    /**
     * Whether this connection reports only the rows an UPDATE CHANGED,
     * where the default is the rows it matched: {@code useAffectedRows=true}
     * on a MySQL or MariaDB URL. A count of 0 then also means "the row
     * already holds this value". The URL is read and never kept or
     * logged: MariaDB Connector/J writes the password into it (measured).
     */
    static boolean countsChangedRowsOnly(Connection connection) {
        try {
            String url = connection.getMetaData().getURL();
            return url != null && url.toLowerCase(Locale.ROOT).contains("useaffectedrows=true");
        } catch (SQLException | RuntimeException e) {
            LOG.log(Level.FINE, "the connection would not give its URL");
            return false;
        }
    }

    /**
     * A public no-argument method by name, or null when the object has
     * none or it would not answer. Looked up on the public types the
     * object's class implements, since a driver's own class can be one
     * reflection may not open.
     */
    private static Object call(Object target, String method) {
        java.util.ArrayDeque<Class<?>> pending = new java.util.ArrayDeque<>();
        Set<Class<?>> seen = new HashSet<>();
        pending.add(target.getClass());
        while (!pending.isEmpty() && seen.size() < 256) {
            Class<?> type = pending.poll();
            if (!seen.add(type)) {
                continue;
            }
            if (java.lang.reflect.Modifier.isPublic(type.getModifiers())) {
                try {
                    return type.getMethod(method).invoke(target);
                } catch (NoSuchMethodException | IllegalAccessException e) {
                    // not on this type, or declared by one that is closed; a wider one may have it
                } catch (ReflectiveOperationException | RuntimeException e) {
                    LOG.log(Level.FINE, method + " would not answer", e);
                    return null;
                }
            }
            if (type.getSuperclass() != null) {
                pending.add(type.getSuperclass());
            }
            pending.addAll(List.of(type.getInterfaces()));
        }
        return null;
    }

    /** What one statement of an in-grid edit came back with. */
    record EditRun(boolean answeredWithRows, int count, boolean more) {
    }

    /**
     * Runs one statement of an in-grid edit for {@link JdbcApply}, here
     * because this is the one class that hands SQL text to a driver (see
     * the class comment), and reports all of what came back.
     *
     * <p>{@code execute} and {@code getUpdateCount}, never
     * {@code executeUpdate}: measured on sqlite-jdbc 3.55 (3.14), an UPDATE
     * of one row on a table whose trigger writes two audit rows answers 1
     * to the first and 3 to the second, which counts what triggers did.
     * {@code more} is true when the driver holds a second result: the text
     * ran as more than one statement, which is how the value that closed
     * its own quote ran a DELETE (3.13.3).
     */
    static EditRun executeEdit(Connection connection, String sql, CancelHook hook) throws SQLException {
        try (Statement st = connection.createStatement()) {
            hook.park(st);
            try {
                if (st.execute(sql)) {
                    return new EditRun(true, -1, false);
                }
                int count = st.getUpdateCount();
                boolean more = st.getMoreResults() || st.getUpdateCount() != -1;
                return new EditRun(false, count, more);
            } finally {
                hook.unpark();
            }
        }
    }

    /**
     * The one row a query answers with, its first {@code width} columns
     * as text; null when it answers with none or with more than one, or
     * fails. For {@link ReadBack}, whose query is on the edited row's key.
     * The query holds that key and what was typed, and a server quotes
     * both in its complaint, so of a failure only its code is logged.
     */
    static List<String> oneRow(Connection connection, String query, int width) {
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery(query)) {
            if (!rs.next()) {
                return null;
            }
            List<String> row = new ArrayList<>();
            for (int i = 1; i <= width; i++) {
                row.add(rs.getString(i));
            }
            return rs.next() ? null : row;
        } catch (SQLException | RuntimeException e) {
            LOG.log(Level.FINE, "the row could not be read back: {0}", codeOf(e));
            return null;
        }
    }

    /**
     * The one row a query answers with, made into cells the way the grid's
     * own are ({@link #read}); empty when it answers with none, null when
     * with more than one. For {@link AsShown}, which may have to wait for a lock:
     * unlike {@link #oneRow} it can be cancelled, and it throws.
     */
    static List<CellMarks.Cell> shownRow(Connection connection, String query, int width, CancelHook hook)
            throws SQLException {
        try (Statement st = connection.createStatement()) {
            hook.park(st);
            try (ResultSet rs = st.executeQuery(query)) {
                if (!rs.next()) {
                    return List.of();
                }
                List<CellMarks.Cell> row = new ArrayList<>();
                for (int i = 1; i <= width; i++) {
                    row.add(read(rs, i));
                }
                return rs.next() ? null : row;
            } finally {
                hook.unpark();
            }
        }
    }

    /** A failure without the server's words: its class and, from a server, the SQLSTATE and the number. */
    static String codeOf(Exception e) {
        return e.getClass().getSimpleName()
                + (e instanceof SQLException sql ? " " + sql.getSQLState() + " " + sql.getErrorCode() : "");
    }

    /**
     * The labels of a MySQL or MariaDB table's ENUM or SET column; null
     * when the server would not say, or said it in a form that is not
     * understood whole.
     */
    static List<String> labels(Connection connection, TableInfo table, String column) {
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SHOW COLUMNS FROM " + mySqlName(table))) {
            for (int i = 0; rs.next() && i < MAX_COLUMNS; i++) {
                if (column.equalsIgnoreCase(rs.getString("Field"))) {
                    return ReadBack.declaredLabels(rs.getString("Type"));
                }
            }
        } catch (SQLException | RuntimeException e) {
            LOG.log(Level.FINE, "the labels of " + column + " were not readable", e);
        }
        return null;
    }

    /** The columns a query on the name sees, from {@code SHOW COLUMNS}. */
    static List<ColumnInfo> showColumns(Connection connection, TableInfo table) {
        List<ColumnInfo> columns = new ArrayList<>();
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SHOW COLUMNS FROM " + mySqlName(table))) {
            while (rs.next() && columns.size() < MAX_COLUMNS) {
                String key = rs.getString("Key");
                if (key == null) {
                    // the server writes '' for a column in no key; NULL is no
                    // answer, and half a key read as the whole one addresses
                    // more rows than one: no description instead
                    return new ArrayList<>();
                }
                columns.add(shownColumn(rs.getString("Field"), rs.getString("Type"),
                        rs.getString("Null"), key));
            }
        } catch (SQLException | RuntimeException e) {
            LOG.log(Level.WARNING, "SHOW COLUMNS failed for " + table.name(), e);
        }
        return columns;
    }

    /**
     * One {@code SHOW COLUMNS} row as a {@link ColumnInfo}. The server
     * writes the type as it was declared ({@code int(11) unsigned},
     * {@code decimal(10,2)}, {@code enum('a','b')}); the name is put the
     * way the driver's {@code TYPE_NAME} puts it ({@code INT UNSIGNED},
     * {@code DECIMAL}, {@code ENUM}), because {@link UpdateBuilder} decides
     * how to write a value from it. {@code Key} is {@code PRI} for a
     * primary key, and for a unique key over columns that cannot be null
     * when the table has no primary key, which addresses one row as well.
     */
    static ColumnInfo shownColumn(String field, String type, String nullable, String key) {
        String declared = nz(type).trim();
        int open = declared.indexOf('(');
        int close = declared.lastIndexOf(')');
        String typeName = declared;
        int size = 0;
        if (open >= 0 && close > open) {
            typeName = declared.substring(0, open) + declared.substring(close + 1);
            int end = open + 1;
            while (end < close && declared.charAt(end) >= '0' && declared.charAt(end) <= '9' && end - open <= 9) {
                end++;
            }
            if (end > open + 1) {
                size = Integer.parseInt(declared.substring(open + 1, end));
            }
        }
        typeName = typeName.trim().replaceAll("\\s+", " ").toUpperCase(Locale.ROOT);
        return new ColumnInfo(nz(field), typeName, size,
                !"NO".equalsIgnoreCase(nz(nullable).trim()), "PRI".equalsIgnoreCase(nz(key).trim()));
    }

    /** A SQLite table's columns in the schema it was named with. */
    private static List<ColumnInfo> sqliteSchemaColumns(Connection connection, TableInfo table) {
        List<ColumnInfo> columns = new ArrayList<>();
        try (java.sql.PreparedStatement ps = connection.prepareStatement(
                "SELECT name, type, \"notnull\", pk FROM pragma_table_info(?, ?)")) {
            ps.setString(1, table.name());
            ps.setString(2, table.schema());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next() && columns.size() < MAX_COLUMNS) {
                    Answer notNull = flag(rs, 3);
                    Answer key = flag(rs, 4);
                    if (!key.known()) {
                        // a key column taken for an ordinary one leaves the edit
                        // addressing more rows than one: no description instead
                        return new ArrayList<>();
                    }
                    columns.add(new ColumnInfo(nz(rs.getString(1)),
                            nz(rs.getString(2)).toUpperCase(Locale.ROOT), 0, !notNull.yes(), key.yes()));
                }
            }
        } catch (SQLException | RuntimeException e) {
            LOG.log(Level.WARNING, "pragma_table_info failed for " + table.name(), e);
        }
        return columns;
    }

    /**
     * Whether this MySQL or MariaDB session reads a backslash inside a
     * string literal as an escape, which is the default. False under
     * {@code NO_BACKSLASH_ESCAPES}, and false when the server would not
     * say: {@link UpdateBuilder} then writes a literal that holds no
     * backslash at all, which is right under either reading.
     */
    static boolean backslashEscapes(Connection connection) {
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SELECT @@SESSION.sql_mode")) {
            return rs.next() && backslashEscapes(rs.getString(1));
        } catch (SQLException | RuntimeException e) {
            LOG.log(Level.FINE, "sql_mode was not readable", e);
            return false;
        }
    }

    /** The same decision from the mode's text; null (not read) is "no". */
    static boolean backslashEscapes(String sqlMode) {
        if (sqlMode == null) {
            return false;
        }
        for (String mode : sqlMode.split(",")) {
            if (mode.trim().equalsIgnoreCase("NO_BACKSLASH_ESCAPES")) {
                return false;
            }
        }
        return true;
    }

    /**
     * The one table every column of a result came from, or null when the
     * driver names none or names more than one. A column that is an
     * expression has no table and is passed over; it is not editable
     * anyway.
     *
     * <p>pgJDBC answers the standard {@code getSchemaName} with an empty
     * string and keeps the real schema behind its own
     * {@code getBaseSchemaName} (measured, pgJDBC 42.7.15). It is called
     * by name so that a Services connection, whose driver is the
     * platform's copy in another class loader, answers the same way.
     */
    static TableOrigin origin(ResultSetMetaData md) throws SQLException {
        TableOrigin origin = null;
        List<Integer> computed = new ArrayList<>();
        List<Integer> approximate = new ArrayList<>();
        for (int c = 1; c <= md.getColumnCount(); c++) {
            if (KeyText.approximate(md.getColumnTypeName(c))) {
                approximate.add(c - 1);
            }
            String table = nz(md.getTableName(c));
            if (table.isBlank()) {
                computed.add(c - 1);
                continue;
            }
            TableOrigin here = new TableOrigin(nz(md.getCatalogName(c)), baseSchema(md, c), table);
            if (origin == null) {
                origin = here;
            } else if (!origin.sameTable(here)) {
                return null;
            }
        }
        return origin == null ? null
                : new TableOrigin(origin.catalog(), origin.schema(), origin.table(), computed, approximate);
    }

    private static String baseSchema(ResultSetMetaData md, int column) throws SQLException {
        String schema = nz(md.getSchemaName(column));
        if (!schema.isBlank()) {
            return schema;
        }
        try {
            Object base = md.getClass().getMethod("getBaseSchemaName", int.class).invoke(md, column);
            return base instanceof String s ? s : "";
        } catch (ReflectiveOperationException | RuntimeException e) {
            return ""; // not pgJDBC: this driver has no more to say
        }
    }

    /**
     * Executes every statement in order on the given connection. A
     * failing statement records its error in ITS result and the script
     * keeps going — a DBA expects the rest of the file to run. Result
     * sets are read up to {@code rowLimit} rows ({@code <= 0} means
     * unlimited) and marked {@code truncated} when more remained. The
     * in-flight statement is parked on {@code hook} for cancellation.
     *
     * <p>Every result carries the session's number as it was when it was
     * read, and a statement that may change what a table name or a value
     * means ({@link LaterStatements}) takes the next number before it
     * runs. So whatever was read before it, by this script or by an
     * earlier one, is no longer the session's to edit. The edit gate asks
     * its questions when the script is over, which is too late for such a
     * grid; asking in the middle would take {@code FOUND_ROWS()} and
     * {@code SHOW WARNINGS} away from the person's next statement. A text
     * the server may have run as more than one statement ends its own
     * grid too: what stood behind the SELECT ran after it.
     *
     * <p>What a statement is, is known before it runs; what it did, only
     * afterwards. So the number is taken again after a statement that
     * failed or was cancelled, on every engine, and after one that left
     * no transaction where there was one. Measured in the fifth review:
     * on SQLite {@code INSERT OR ROLLBACK}, {@code UPDATE OR ROLLBACK}, a
     * table's {@code ON CONFLICT ROLLBACK}, a trigger's
     * {@code RAISE(ROLLBACK)} and a cancelled INSERT each took the whole
     * transaction back, and with it the temporary or renamed table the
     * grid had shown; Apply then wrote the real one. Which failures do
     * that is not reasoned about here.
     *
     * @param cancelled whether Cancel has been pressed for this script,
     *                  asked before each statement: one pressed while the
     *                  script waited for its connection, or during an
     *                  earlier statement, stops it there, and it says so
     */
    static List<QueryResult> runStatements(Connection connection, DbEngine engine, List<String> statements,
            int rowLimit, CancelHook hook, java.util.function.BooleanSupplier cancelled, SessionNumber session) {
        List<QueryResult> results = new ArrayList<>();
        for (String statement : statements) {
            if (cancelled.getAsBoolean()) {
                results.add(errorResult(statement, 0, Bundle.JdbcCore_cancelledBefore()));
                break;
            }
            if (!LaterStatements.keepNames(engine, statement)) {
                session.moveOn();
            }
            Answer open = Answer.UNKNOWN; // after one that failed: see SessionNumber.transaction
            boolean ends = true; // and when it threw what executeOne does not catch
            try {
                QueryResult result = executeOne(connection, statement, rowLimit, hook).onSession(session.now());
                results.add(result);
                if (!result.isError() && !hook.unanswered()) {
                    open = transactionOpen(engine, connection);
                    ends = hook.struck() || !LaterStatements.isOne(statement)
                            || session.transaction().yes() && !open.yes();
                }
            } finally {
                session.transaction(open);
                if (ends) {
                    session.moveOn();
                }
            }
            if (hook.unanswered()) {
                // the kill may yet arrive, and would end the next statement instead
                results.add(errorResult(statement, 0, Bundle.JdbcCore_cancelTooLate()));
                break;
            }
        }
        return results;
    }

    /**
     * Whether a transaction is open after the statement that just ran,
     * asked without disturbing what the person's next one may ask for
     * ({@code FOUND_ROWS()}, {@code SHOW WARNINGS}, {@code changes()}).
     *
     * <p>PostgreSQL, MySQL and MariaDB have said it already, with their
     * answer to that statement, and the driver kept it. SQLite's driver
     * does not say, so it is asked the way it answers: by a
     * {@code BEGIN} that is refused inside a transaction and taken back
     * outside one; that touches no file and no counter
     * ({@code LaterStatementsTest}).
     */
    private static Answer transactionOpen(DbEngine engine, Connection connection) {
        if (engine == null) {
            return Answer.UNKNOWN; // nobody's grids: see the other runStatements
        }
        return engine == DbEngine.SQLITE ? JdbcApply.Tx.SQLITE.openAfterFailedRollback(connection)
                : driverTransactionOpen(connection);
    }

    /**
     * The same for a backend whose grids are never edited
     * ({@link ServicesBackend}): one number, whatever is run.
     */
    static List<QueryResult> runStatements(Connection connection, List<String> statements,
            int rowLimit, CancelHook hook, java.util.function.BooleanSupplier cancelled, long session) {
        return runStatements(connection, null, statements, rowLimit, hook, cancelled, new SessionNumber() {
            @Override
            public long now() {
                return session;
            }

            @Override
            public void moveOn() {
                // nothing is armed on it
            }

            @Override
            public Answer transaction() {
                return Answer.UNKNOWN;
            }

            @Override
            public void transaction(Answer open) {
                // not asked
            }
        });
    }

    /** The number results are stamped with, and the way to take the next one ({@link SessionIds}). */
    interface SessionNumber {

        long now();

        void moveOn();

        /**
         * Whether the last statement left a transaction open. UNKNOWN
         * after one that failed: MySQL and MariaDB send no state with an
         * error, so the driver still holds the one before it, and every
         * grid that could have been lost with it is ended already.
         */
        Answer transaction();

        void transaction(Answer open);
    }

    /**
     * Per-cell character ceiling (ledger 54 M4). The row cap bounds row
     * COUNT, but a single multi-hundred-MB BLOB/CLOB/{@code bytea} was fully
     * materialized by {@code getString} — one such cell could OOM the IDE
     * despite a tiny result. A grid cell can't usefully show more than this
     * anyway; oversize values are truncated with an honest marker.
     */
    static final int MAX_CELL_CHARS = 64 * 1024;

    /**
     * The type codes a driver uses for text it may hold more of than a
     * grid cell can show, and which it will serve through
     * {@link ResultSet#getClob} so only the capped prefix is copied.
     *
     * <p>{@code LONGVARCHAR}/{@code LONGNVARCHAR} were missing and that
     * mattered: MySQL and MariaDB do not report {@code CLOB} at all, so a
     * {@code MEDIUMTEXT} (16 MiB) or {@code LONGTEXT} (4 GiB) arrived as
     * {@code LONGVARCHAR} and fell to {@code getString} — the two column
     * types that can actually take the heap were the two the metadata
     * check never saw. (Read from the shipped driver: MariaDB
     * Connector/J 3.5's {@code BlobColumn.getColumnType} answers -1 for a
     * non-binary blob column over the medium size, and 12 below it.)
     *
     * <p>The plain {@code VARCHAR} that MySQL's own {@code TEXT},
     * PostgreSQL's {@code text} and SQLite's {@code TEXT} all report is
     * deliberately NOT here — see {@link #cell}.
     */
    private static boolean isCappableText(int type) {
        return type == java.sql.Types.CLOB || type == java.sql.Types.NCLOB
                || type == java.sql.Types.LONGVARCHAR
                || type == java.sql.Types.LONGNVARCHAR;
    }

    /**
     * One cell as display text, capped at {@link #MAX_CELL_CHARS}.
     *
     * <p>For a column the driver declares as long text or a CLOB the
     * length is checked from metadata FIRST, so a giant value is never
     * fully pulled into a String — only its capped prefix is read.
     * Binary is never stringified at all.
     *
     * <p>THE CEILING, measured rather than assumed: a column declared
     * simply {@code VARCHAR} is read whole and then truncated, and three
     * engines put unbounded text there. PostgreSQL's {@code text} is
     * {@code Types.VARCHAR} (oid 25 → 12 in pgjdbc's own type table) and
     * is indistinguishable from {@code varchar(50)} by type code, and
     * pgjdbc's {@code getClob} reads the value as a LARGE OBJECT OID, so
     * there is no metadata-first route to take even if we could tell them
     * apart. SQLite's {@code TEXT} is {@code Types.VARCHAR} too, and
     * SQLite has no server-side length to ask for. MySQL's and MariaDB's
     * own {@code TEXT} is {@code Types.VARCHAR} as well, but the engine
     * bounds it at 64 KiB, which is the cap — so that one is not a
     * hazard, only the larger siblings above were.
     */
    static String cell(ResultSet rs, int c) throws SQLException {
        return read(rs, c).text();
    }

    /** What a SQL NULL is shown as. */
    private static final CellMarks.Cell NULL_CELL = new CellMarks.Cell("NULL", CellMarks.Shown.NULL);

    /**
     * The same cell with what its text IS: the value, or one of the three
     * things shown in a value's place (SQL NULL, a byte count, a text cut
     * short). This is the one place cells are made, so it is the one place
     * that knows; nothing downstream reads the marker text to find out
     * ({@link CellMarks}).
     */
    static CellMarks.Cell read(ResultSet rs, int c) throws SQLException {
        int type = rs.getMetaData().getColumnType(c);
        if (isCappableText(type)) {
            CellMarks.Cell capped = cappedText(rs, c);
            if (capped != null) {
                return capped;
            }
            // this driver does not serve this column through getClob (it is
            // free not to: LONGVARCHAR carries no such obligation). Nothing
            // was consumed, so getString below is still correct — just
            // unbounded until it returns, exactly as before this branch.
        }
        if (isBinary(type)) {
            long bytes = binaryLength(rs, c, type);
            return bytes < 0 ? NULL_CELL // never stringify binary
                    : new CellMarks.Cell(Bundle.JdbcCore_binaryCell(bytes), CellMarks.Shown.BINARY);
        }
        String value = rs.getString(c);
        if (value == null) {
            return NULL_CELL;
        }
        return value.length() > MAX_CELL_CHARS
                ? new CellMarks.Cell(Bundle.JdbcCore_cellTruncated(
                        value.substring(0, MAX_CELL_CHARS), value.length()), CellMarks.Shown.TRUNCATED)
                : CellMarks.Cell.value(value);
    }

    private static boolean isBinary(int type) {
        return type == java.sql.Types.BLOB || type == java.sql.Types.LONGVARBINARY
                || type == java.sql.Types.VARBINARY || type == java.sql.Types.BINARY;
    }

    /**
     * How many bytes a binary cell holds, or -1 for SQL NULL, without
     * ever holding the bytes.
     *
     * <p>Only a column the driver calls {@code BLOB} is asked through
     * {@link ResultSet#getBlob}, whose {@code length()} costs nothing.
     * Every other binary type is counted off {@code getBinaryStream}
     * through one small buffer. Measured on 2026-12-23: pgJDBC reports a
     * {@code bytea} column as {@code BINARY} and reads {@code getBlob} on
     * it as the oid of a large object, so every {@code SELECT} of a
     * {@code bytea} column failed in the grid with "Bad value for type
     * long". A {@code BLOB} whose {@code getBlob} throws is counted the
     * same way: a refusal consumes nothing.
     */
    private static long binaryLength(ResultSet rs, int c, int type) throws SQLException {
        if (type == java.sql.Types.BLOB) {
            try {
                java.sql.Blob blob = rs.getBlob(c);
                return blob == null ? -1 : blob.length();
            } catch (SQLException | RuntimeException unsupported) {
                LOG.log(Level.FINE, "getBlob would not serve a BLOB column; counting its stream", unsupported);
            }
        }
        try (java.io.InputStream in = rs.getBinaryStream(c)) {
            if (in == null) {
                return -1;
            }
            byte[] buffer = new byte[8192];
            long total = 0;
            for (int n = in.read(buffer); n >= 0; n = in.read(buffer)) {
                total += n;
            }
            return total;
        } catch (java.io.IOException e) {
            throw new SQLException(e.getMessage(), e);
        }
    }

    /**
     * The cell read through its CLOB face — the prefix only — or
     * {@code null} when this driver will not serve this column that way,
     * which is the caller's signal to fall back to {@code getString}.
     *
     * <p>The fallback is honest rather than decorative: it is reached by a
     * driver REFUSING, so nothing has been consumed and the plain read is
     * still correct. It is not a way to pretend the cap engaged.
     */
    private static CellMarks.Cell cappedText(ResultSet rs, int c) {
        java.sql.Clob clob;
        try {
            clob = rs.getClob(c);
        } catch (SQLException unsupported) {
            return null;
        }
        if (clob == null) {
            return NULL_CELL; // SQL NULL, per the getClob contract
        }
        try {
            long len = clob.length();
            String prefix = clob.getSubString(1, (int) Math.min(len, MAX_CELL_CHARS));
            return len > MAX_CELL_CHARS
                    ? new CellMarks.Cell(Bundle.JdbcCore_cellTruncated(prefix, len), CellMarks.Shown.TRUNCATED)
                    : CellMarks.Cell.value(prefix);
        } catch (SQLException unsupported) {
            // some drivers hand back a Clob whose length()/getSubString()
            // they never implemented
            return null;
        }
    }

    private static QueryResult executeOne(Connection connection, String statementSql,
            int rowLimit, CancelHook hook) {
        long start = System.nanoTime();
        int limit = rowLimit <= 0 ? Integer.MAX_VALUE : rowLimit;
        try (Statement st = connection.createStatement()) {
            hook.park(st);
            try {
                return answerOf(st, statementSql, limit, start);
            } finally {
                // while it is still open: a Cancel pressed in between found a
                // statement the driver would not cancel any more, and that was
                // taken for a server that did not answer (seventh review: 23 of
                // 240 cancelled scripts on healthy MySQL and MariaDB servers
                // lost their connection and the open transaction on it)
                hook.unpark();
            }
        } catch (SQLException e) {
            // the driver's words as they are: the TLS sentences belong to the
            // moment of connecting. Run through humanize, "no such table:
            // ssl_certificates" came back as a certificate that could not be
            // verified -- from a SQLite file (review of 3.9.0)
            return errorResult(statementSql, elapsedMs(start), message(e));
        }
    }

    /** Runs the statement and reads all of what the console shows of its answer. */
    private static QueryResult answerOf(Statement st, String statementSql, int limit, long start) throws SQLException {
        if (!st.execute(statementSql)) {
            return new QueryResult(List.of(), List.of(), 0, st.getUpdateCount(),
                    false, elapsedMs(start), null, statementSql);
        }
        try (ResultSet rs = st.getResultSet()) {
            ResultSetMetaData md = rs.getMetaData();
            int columnCount = md.getColumnCount();
            List<String> names = new ArrayList<>(columnCount);
            for (int c = 1; c <= columnCount; c++) {
                names.add(md.getColumnLabel(c));
            }
            List<List<String>> rows = new ArrayList<>();
            CellMarks.Builder marks = new CellMarks.Builder();
            boolean truncated = false;
            while (rs.next()) {
                if (rows.size() >= limit) {
                    truncated = true;
                    break;
                }
                List<String> row = new ArrayList<>(columnCount);
                for (int c = 1; c <= columnCount; c++) {
                    CellMarks.Cell cell = read(rs, c);
                    marks.mark(rows.size(), c - 1, cell.shown());
                    row.add(cell.text());
                }
                rows.add(row);
            }
            // asked only where the edit gate could use the answer: pgJDBC
            // reads a result's tables with a catalog query of its own
            TableOrigin origin = SimpleSelectParser.singleTable(statementSql).isPresent()
                    ? originOrNull(md) : null;
            return new QueryResult(names, rows, rows.size(), -1,
                    truncated, elapsedMs(start), null, statementSql, origin, marks.build());
        }
    }

    /** {@link #origin}, with a driver's refusal read as "it did not say". */
    private static TableOrigin originOrNull(ResultSetMetaData md) {
        try {
            return origin(md);
        } catch (SQLException | RuntimeException e) {
            LOG.log(Level.FINE, "the driver did not name the result's table", e);
            return null;
        }
    }

    /** A {@link QueryResult} carrying only a failure. */
    static QueryResult errorResult(String statementSql, long elapsedMs, String error) {
        return new QueryResult(List.of(), List.of(), 0, -1, false, elapsedMs, error, statementSql);
    }

    /**
     * The most of a driver's message the product repeats. The words are the
     * server's (a MySQL ERR packet carries up to 16 MiB of them) and they go
     * to a status label, a notification and a results tab.
     */
    static final int MAX_MESSAGE_CHARS = 4096;

    /**
     * The throwable's message as the driver said it, or its type name when
     * it has none: trimmed, and cut at {@link #MAX_MESSAGE_CHARS} with an
     * ellipsis (never inside a surrogate pair).
     */
    static String message(Throwable t) {
        String message = t.getMessage();
        if (message == null || message.isBlank()) {
            message = t.getClass().getSimpleName();
        }
        message = message.trim();
        if (message.length() > MAX_MESSAGE_CHARS) {
            int end = MAX_MESSAGE_CHARS;
            if (Character.isHighSurrogate(message.charAt(end - 1))) {
                end--;
            }
            message = message.substring(0, end) + "\u2026";
        }
        return message;
    }

    /**
     * {@link #message} for a failure to CONNECT to MySQL or MariaDB, with
     * the three TLS refusals said in the user's words. Not for a statement's
     * error and not for an engine without the <i>Use TLS</i> box: the
     * sentences name that box.
     */
    static String humanize(Throwable t) {
        String message = message(t);
        if (isServersVerdictOnTheLogin(t)) {
            return message;
        }
        String lower = message.toLowerCase(Locale.ROOT);
        // MariaDB Connector/J: "Trying to connect with ssl, but ssl not enabled in
        // the server. TLS is enabled by default, set sslMode=disable ..." — measured
        // against the shipped driver by MariaDbTlsTest, not read from its notes
        if (lower.contains("ssl not enabled in the server")) {
            return Bundle.JdbcCore_tlsNotOffered(message);
        }
        // "RSA public key is not available client side (option serverRsaPublicKeyFile
        // not set)" — MySQL 8's first login over a plain remote connection (measured
        // live on mysql:8.4); the loopback case never gets here (DbClient.connectionUrl)
        if (lower.contains("rsa public key is not available")) {
            return Bundle.JdbcCore_tlsPublicKey(message);
        }
        if ((lower.contains("ssl") || lower.contains("tls"))
                && (lower.contains("certificate") || lower.contains("pkix")
                    || lower.contains("hostname") || lower.contains("handshake"))) {
            return Bundle.JdbcCore_tlsCertificate(message);
        }
        return message;
    }

    /**
     * SQLSTATE class 28, "invalid authorization specification": the server
     * was reached, spoke the protocol, and refused the user or the password.
     * That is never a TLS refusal, and its message repeats the user name,
     * which is the user's own text. Measured live on mysql:8.4 and
     * mariadb:11 (ledger 142): {@code Access denied for user
     * 'tls_certificate_bot'@'172.17.0.1' (using password: YES)} arrives with
     * state 28000, and the looser certificate rule below called it a server
     * whose certificate could not be verified.
     */
    private static boolean isServersVerdictOnTheLogin(Throwable t) {
        int depth = 0;
        for (Throwable x = t; x != null && depth < 8; x = x.getCause(), depth++) {
            if (x instanceof java.sql.SQLException sql && sql.getSQLState() != null
                    && sql.getSQLState().startsWith("28")) {
                return true;
            }
        }
        return false;
    }

    static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }

    private static long elapsedMs(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000L;
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
