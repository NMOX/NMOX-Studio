package org.nmox.studio.dbstudio.engine;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Properties;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.nmox.studio.dbstudio.model.ColumnInfo;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.nmox.studio.dbstudio.model.DbEngine;
import org.nmox.studio.dbstudio.model.TableInfo;
import org.openide.util.NbBundle.Messages;

/**
 * The JDBC wrapper: one client per connection spec, holding at most one
 * live {@link Connection}. Every method is synchronous and throws
 * nothing — failures come back as strings ({@link #test()},
 * {@link #open()}) or inside {@link QueryResult#error()} — so the UI
 * layer can call from any worker thread and simply render what it gets.
 *
 * <p><b>Threading contract:</b> connection state is guarded by this
 * object's monitor, and whatever talks to the server holds it, inside
 * {@link #busy}. {@link #cancel()} is deliberately unsynchronized: it
 * interrupts the statement in flight and gives everything else ten
 * seconds, and {@link #close()} does the same before it waits for the
 * monitor. Never call from the EDT.
 *
 * <p><b>Deliberate design:</b> the console executes exactly the SQL the
 * user typed via {@code Statement.execute} — that is the product (a SQL
 * console, like every DB tool), not an injection surface; there is no
 * server-side trust boundary being crossed on the user's own machine.
 * The execution itself lives in {@link JdbcCore} (shared with
 * {@link ServicesBackend}); the corresponding find-sec-bugs exclusion
 * is scoped to that class in {@code config/spotbugs-exclude.xml}.
 *
 * <p>As a {@link DbBackend}, "containers" are tables and views and the
 * "console" is a SQL script: {@link #listContainers()} delegates to
 * {@link #listTables()} and {@link #runConsole} to {@link #runScript}
 * — the older names remain the implementation (and API) because the
 * JDBC-aware call sites and tests predate the interface.
 */
@Messages({
    // chrome (shift-2970): the one reason this client speaks to the user.
    "DbClient_couldNotOpen=Could not open connection: {0}",
    // 3.14: joined on behind an Apply outcome, when the connection it ran on was closed
    "DbClient_connectionDropped=DB Studio closed this connection, because it could not vouch for the state it was left in. The next query opens a new one, without anything that was SET in the old session. Changes that were not committed there are undone.",
    // 3.14, fifth review: behind an Apply outcome and before the sentence above, when a Cancel missed its limit
    "DbClient_cancelTooLate=The server did not answer the Cancel, or did not stop in time.",
    // sixth review: Cancel or Disconnect pressed during a connect, which is let go of at once
    "DbClient_cancelledConnecting=Cancelled while connecting.",
    // the refusal for a host or database name that is really a piece of a
    // driver URL (review of 3.9.0); no argument, the text it is about is a
    // stranger’s and stays out of the sentence
    "DbClient_carriesOptions=Not connected: the host or database name of this connection contains characters, such as a question mark or a slash, that would pass extra options to the database driver. Edit the connection and enter the name alone."
})
public final class DbClient implements DbBackend {

    private static final Logger LOG = Logger.getLogger(DbClient.class.getName());

    /** Connect-phase timeout applied to every open/test. */
    private static final int CONNECT_TIMEOUT_SECONDS = 5;

    /**
     * What a PostgreSQL connect may take in all, its login included. Long
     * enough for a login that asks a directory server: one of 12 seconds
     * used to succeed, and Cancel ends a connect at once (seventh review).
     */
    private static final int LOGIN_TIMEOUT_SECONDS = 30;

    private final ConnectionSpec spec;
    private final char[] password;

    private Connection connection;           // guarded by this
    /** {@link #connection} as {@link #isOpen()} reads it without the monitor. */
    private volatile Connection liveConnection;
    /**
     * Which dial {@link #connection} is ({@link SessionIds}): a new number
     * each time {@link #open()} connects, NONE while there is none.
     * Written under the monitor, read without it.
     */
    private volatile long session = SessionIds.NONE;
    /** The numbers {@link #session} had on this same dial before statements moved it on; see {@link #movedOnFrom}. */
    private final java.util.Set<Long> movedOnFrom = java.util.concurrent.ConcurrentHashMap.newKeySet();
    /** What {@link JdbcCore#runStatements} stamps results with; used under the monitor. */
    private final JdbcCore.SessionNumber sessionNumber = new JdbcCore.SessionNumber() {
        @Override
        public long now() {
            return session;
        }

        @Override
        public void moveOn() {
            movedOnFrom.add(session);
            session = SessionIds.next();
        }

        @Override
        public Answer transaction() {
            return transaction;
        }

        @Override
        public void transaction(Answer open) {
            transaction = open;
        }
    };
    /** Whether the last console statement left a transaction open; Apply leaves none, and runs in none. Guarded by this. */
    private Answer transaction = Answer.UNKNOWN;
    /** Cancellation seam shared with {@link JdbcCore}; fired by {@link #cancel()}. */
    private final JdbcCore.CancelHook cancelHook = new JdbcCore.CancelHook();
    /** The same for {@link #test()}, whose connection is another one than {@link #connection}. */
    private final JdbcCore.CancelHook probeHook = new JdbcCore.CancelHook();
    /** How many {@link #close()} calls are waiting for the monitor. */
    private final java.util.concurrent.atomic.AtomicInteger closing = new java.util.concurrent.atomic.AtomicInteger();

    /**
     * @param spec     the connection to speak to
     * @param password the secret from {@link Passwords#read}, or null
     *                 for password-less connections (SQLite, trust
     *                 auth); the array is copied, the caller may wipe
     *                 its own
     */
    public DbClient(ConnectionSpec spec, char[] password) {
        this.spec = Objects.requireNonNull(spec, "spec");
        if (spec.engine().kind() != DbEngine.Kind.SQL) {
            throw new IllegalArgumentException("DbClient speaks JDBC only — "
                    + spec.engine().displayName()
                    + " connections come from DbBackend.create(spec, password)");
        }
        this.password = password == null ? null : password.clone();
    }

    /** The spec this client was built for. */
    @Override
    public ConnectionSpec spec() {
        return spec;
    }

    /**
     * Probes the connection without keeping it: opens with a
     * {@value #CONNECT_TIMEOUT_SECONDS}s connect timeout (passed as a
     * per-engine URL parameter — {@code DriverManager.setLoginTimeout}
     * is JVM-global, so we never touch it), runs {@code SELECT 1}, and
     * closes. Returns null when everything worked, else a
     * human-readable reason.
     */
    @Override
    public String test() {
        if (carriesDriverOptions(spec)) {
            return Bundle.DbClient_carriesOptions();
        }
        long work = probeHook.begin();
        Connection probe = null;
        try {
            probe = dial(probeHook);
            probeHook.owns(probe);
            try (Statement st = probe.createStatement();
                 ResultSet rs = st.executeQuery("SELECT 1")) { // held to the URL's limits, which open() takes off
                rs.next();
                return null;
            }
        } catch (JdbcCore.CancelHook.DialCancelled e) {
            return Bundle.DbClient_cancelledConnecting();
        } catch (Exception e) {
            return probeHook.pressed() ? Bundle.DbClient_cancelledConnecting()
                    : MissingPassword.explain(spec, password, humanize(e));
        } finally {
            probeHook.end(work);
            probeHook.takeUnanswered(); // nothing else will run on this one
            probeHook.owns(null);
            if (probe != null) {
                JdbcCore.close(probe);
            }
        }
    }

    /** One connect of the driver's, which a Cancel on that hook lets go of. */
    private Connection dial(JdbcCore.CancelHook hook) throws Exception {
        Class.forName(spec.engine().driverClass());
        String url = urlWithConnectTimeout();
        Properties credentials = credentials(); // here: close() wipes the password, and may not wait for the driver
        return hook.dial(() -> DriverManager.getConnection(url, credentials));
    }

    /**
     * One piece of work that may talk to the server, under the monitor,
     * and known to Cancel from before the monitor is waited for: a press
     * finds it ({@link JdbcCore.CancelHook#begin}), and a connection that
     * was given up under it is let go of when it returns.
     */
    private <T> T busy(java.util.function.Supplier<T> work) {
        long number = cancelHook.begin();
        synchronized (this) {
            try {
                return work.get();
            } finally {
                over(number);
            }
        }
    }

    /** The end of a piece of work; under the monitor. */
    private void over(long number) {
        cancelHook.end(number);
        if (cancelHook.takeUnanswered()) {
            dropConnection(true);
            gaveUp = Bundle.DbClient_cancelTooLate() + " " + Bundle.DbClient_connectionDropped();
        }
    }

    /** See {@link DbBackend#working()}. */
    @Override
    public Work working() {
        long number = cancelHook.begin();
        return () -> {
            synchronized (this) {
                over(number);
            }
        };
    }

    /** The sentence {@link #gaveUp()} has to say, or null. */
    private volatile String gaveUp;

    /** See {@link DbBackend#gaveUp()}. */
    @Override
    public String gaveUp() {
        String said = gaveUp;
        gaveUp = null;
        return said;
    }

    /**
     * Opens the held connection if not already open. Returns null on
     * success (including "was already open"), else a human-readable
     * reason. Surfacing this string is how the UI learns why the
     * schema tree is empty — call it before {@link #listTables()}.
     *
     * <p>A Cancel pressed while it connects lets the connecting go at
     * once, and nothing dials for work that has been cancelled, or for
     * work a {@link #close()} is waiting for.
     */
    @Override
    public String open() {
        return busy(this::openNow);
    }

    /**
     * The same within a piece of work that is under way: whatever is
     * asked next finds the connection there, because nothing but the end
     * of that work ({@link #over}) takes one away that a Cancel gave up.
     */
    private String openNow() {
        if (isOpenLocked()) {
            return null;
        }
        if (carriesDriverOptions(spec)) {
            return Bundle.DbClient_carriesOptions();
        }
        if (cancelHook.pressed() || closing.get() > 0) {
            return Bundle.DbClient_cancelledConnecting();
        }
        try {
            connection = dial(cancelHook);
            if (spec.engine() != DbEngine.SQLITE) {
                // the limits in the URL are for the login, and for the connection a Cancel
                // opens (connectionUrl); a statement of the user's own may take as long as it takes
                connection.setNetworkTimeout(Runnable::run, 0);
            }
            liveConnection = connection;
            cancelHook.owns(connection);
            transaction = Answer.NO;
            movedOnFrom.clear();
            session = SessionIds.next(); // another dial is another session, whatever it is called
            return null;
        } catch (JdbcCore.CancelHook.DialCancelled e) {
            dropConnection(false);
            return Bundle.DbClient_cancelledConnecting();
        } catch (Exception e) {
            dropConnection(false);
            return MissingPassword.explain(spec, password, humanize(e));
        }
    }

    /** See {@link DbBackend#session()}. Not synchronized, like {@link #isOpen()}. */
    @Override
    public long session() {
        return session;
    }

    /** See {@link DbBackend#movedOnFrom}. False once the connection is gone: that is then the reason. */
    @Override
    public boolean movedOnFrom(long readOn) {
        return isOpen() && movedOnFrom.contains(readOn);
    }

    /**
     * True while the held connection is open and not known-dead. NOT
     * synchronized: the EDT asks this while {@link #runScript} holds the
     * monitor for a long statement (see {@link DbBackend#isOpen()}).
     */
    @Override
    public boolean isOpen() {
        Connection live = liveConnection;
        try {
            return live != null && !live.isClosed();
        } catch (SQLException e) {
            return false;
        }
    }

    /**
     * Closes the held connection; safe to call when already closed. What
     * is running on it is cancelled first ({@link #cancel()}), and given
     * up at the Cancel's limit like any other: a Disconnect used to wait
     * for ever behind a listing the server never answered (sixth review
     * of 3.14).
     */
    @Override // both DbBackend and AutoCloseable
    public void close() {
        closing.incrementAndGet();
        try {
            cancel();
            closeNow();
        } finally {
            closing.decrementAndGet();
        }
    }

    private synchronized void closeNow() {
        dropConnection(false);
        // zero the secret's in-memory copy (ledger 54 L5): the char[] is our
        // own clone, so wiping it can't disturb the keyring source. Hygiene —
        // shrinks the window a heap dump can recover the password. close()
        // is disposal (AutoCloseable): the caller always discards the backend
        // from its per-spec map here, so no reopen re-reads this password —
        // a reopen after close is unsupported and would auth with the zeros.
        if (password != null) {
            java.util.Arrays.fill(password, '\0');
        }
    }

    /**
     * Tables and views in the spec's database scope, via
     * {@code DatabaseMetaData.getTables}. Opens the connection if
     * needed; on any failure returns an empty list and logs — the
     * connection error itself is the return value of {@link #open()}.
     */
    public List<TableInfo> listTables() {
        return busy(this::listTablesNow);
    }

    private List<TableInfo> listTablesNow() {
        String openError = openNow();
        if (openError != null) {
            LOG.log(Level.WARNING, "listTables: cannot open {0}: {1}",
                    new Object[]{spec.name(), openError});
            return new ArrayList<>();
        }
        return JdbcCore.listTables(connection, scopeCatalog(), null, spec.name());
    }

    /** {@link DbBackend}'s name for {@link #listTables()}. */
    @Override
    public List<TableInfo> listContainers() {
        return listTables();
    }

    /**
     * Columns of one table, via {@code getColumns} cross-referenced
     * with {@code getPrimaryKeys}. Same failure contract as
     * {@link #listTables()}.
     */
    @Override
    public List<ColumnInfo> columns(TableInfo table) {
        return busy(() -> table == null || openNow() != null ? new ArrayList<>() : JdbcCore.columns(connection, table));
    }

    /** See {@link DbBackend#backslashEscapes()}; "no" when the connection will not open. */
    @Override
    public boolean backslashEscapes() {
        return busy(() -> openNow() == null && JdbcCore.backslashEscapes(connection));
    }

    /**
     * See {@link DbBackend#applyEdits}. The connection is this client's
     * own: {@link #open()} makes it, nothing outside DB Studio holds it,
     * and this monitor keeps the tree, the console and Apply off it at
     * the same time. So the transaction Apply opens cannot take in
     * anyone else's statement. When Apply reports a connection it cannot
     * vouch for (it stopped answering, a rollback failed, or the
     * transaction it ended may not have been the one it began), the
     * connection is closed here, which is the one sure way to end a
     * transaction, and the outcome says so: the next call opens a new one,
     * and whatever was SET in the old session is gone with it (measured: a
     * typed {@code search_path}).
     *
     * <p><b>This never dials.</b> It did, through {@link #open()}, and so
     * the second Apply of a grid ran on a connection the grid had not been
     * read on: without the time zone its key was shown in, without the
     * temporary table it showed (third review of 3.14; the cases are in
     * {@link SessionIds}). The statements run on the session the grid was
     * read on, or the answer is {@link ApplyOutcome.State#SESSION_GONE};
     * or {@link ApplyOutcome.State#LATER_STATEMENT} when the session is
     * the same and a console statement has moved its number on. An
     * outcome that closed the connection says so in
     * {@link ApplyOutcome#sessionEnded}, and the grid is done with too.
     */
    @Override
    public ApplyOutcome applyEdits(TableInfo table, List<String> statements, List<ReadBack> readBacks,
            boolean writtenForBackslashEscapes, java.util.function.BooleanSupplier cancelled, long readOn) {
        return busy(() -> applyNow(table, statements, readBacks, writtenForBackslashEscapes, cancelled, readOn));
    }

    private ApplyOutcome applyNow(TableInfo table, List<String> statements, List<ReadBack> readBacks,
            boolean writtenForBackslashEscapes, java.util.function.BooleanSupplier cancelled, long readOn) {
        if (movedOnFrom(readOn)) {
            return new ApplyOutcome(ApplyOutcome.State.LATER_STATEMENT, Bundle.EditSession_laterStatement());
        }
        if (readOn == SessionIds.NONE || readOn != session || !isOpenLocked()) {
            return ApplyOutcome.sessionGone(Bundle.EditSession_sessionGone());
        }
        JdbcApply.Ran ran = JdbcApply.run(connection, spec.engine(), table, statements, readBacks,
                writtenForBackslashEscapes, cancelHook, cancelled);
        boolean cancelTooLate = cancelHook.takeUnanswered(); // it may yet land in whatever runs next here
        if (!ran.connectionSuspect() && !cancelTooLate) {
            return ran.outcome();
        }
        dropConnection(cancelTooLate);
        return ran.outcome().andSessionEnded((cancelTooLate ? Bundle.DbClient_cancelTooLate() + " " : "")
                + Bundle.DbClient_connectionDropped());
    }

    /**
     * Apply for a caller that holds no grid, and so has no session to be
     * held to: the tests of the rule itself. Opens the connection when
     * there is none and applies on it. Not the window's road, and not
     * public: {@code DbStudioSafetyGateTest} holds the window and
     * {@link EditSession} to the one above.
     */
    synchronized ApplyOutcome applyEdits(TableInfo table, List<String> statements,
            boolean writtenForBackslashEscapes, java.util.function.BooleanSupplier cancelled) {
        String openError = open();
        if (openError != null) {
            return ApplyOutcome.nothingChanged(Bundle.DbClient_couldNotOpen(openError));
        }
        return applyEdits(table, statements, writtenForBackslashEscapes, cancelled, session);
    }

    /** The public one for a caller with no grid behind its statements, and so nothing typed to compare with. */
    ApplyOutcome applyEdits(TableInfo table, List<String> statements, boolean writtenForBackslashEscapes,
            java.util.function.BooleanSupplier cancelled, long readOn) {
        return applyEdits(table, statements, List.of(), writtenForBackslashEscapes, cancelled, readOn);
    }

    /** The same, with no Cancel. */
    ApplyOutcome applyEdits(TableInfo table, List<String> statements, boolean writtenForBackslashEscapes) {
        return applyEdits(table, statements, writtenForBackslashEscapes, () -> false);
    }

    /** See {@link DbBackend#insteadOfUpdateRule}: PostgreSQL only, null when it will not open. */
    @Override
    public String insteadOfUpdateRule(TableInfo table) {
        if (spec.engine() != DbEngine.POSTGRES) {
            return "";
        }
        return busy(() -> openNow() == null ? JdbcCore.insteadOfUpdateRule(connection, table) : null);
    }

    private boolean isMySqlFamily() {
        return spec.engine() == DbEngine.MYSQL || spec.engine() == DbEngine.MARIADB;
    }

    /** See {@link DbBackend#charsetReason()}: MySQL and MariaDB only. */
    @Override
    public String charsetReason() {
        if (!isMySqlFamily()) {
            return null;
        }
        return busy(() -> EditGate.charsetReason(openNow() == null ? SessionCharset.problem(connection, true)
                : new SessionCharset("character_set_results", "")));
    }

    /** Which session {@link #tableNamesExact} was read on; guarded by this. */
    private long tableNamesAskedOn = SessionIds.NONE;
    private boolean tableNamesExact;

    /** See {@link DbBackend#tableNamesAreExact()}: MySQL and MariaDB only, asked once per session. */
    @Override
    public boolean tableNamesAreExact() {
        return !isMySqlFamily() || busy(this::tableNamesAreExactNow);
    }

    private boolean tableNamesAreExactNow() {
        if (openNow() != null) {
            return true;
        }
        if (tableNamesAskedOn != session) {
            tableNamesExact = !JdbcCore.tableNamesAreExact(connection).no();
            tableNamesAskedOn = session;
        }
        return tableNamesExact;
    }

    /** See {@link DbBackend#storedKinds}: SQLite only. */
    @Override
    public String storedKinds(TableInfo table, String column) {
        if (spec.engine() != DbEngine.SQLITE) {
            return "";
        }
        return busy(() -> openNow() == null ? JdbcCore.storedKinds(connection, table, column) : null);
    }

    /**
     * See {@link DbBackend#undo}: a question for MySQL and MariaDB only.
     * A connection that will not open has not read the engine, and says
     * so: UNKNOWN, not "whole".
     */
    @Override
    public Undo undo(TableInfo table) {
        if (!isMySqlFamily() || table == null) {
            return Undo.WHOLE;
        }
        return busy(() -> openNow() == null ? Undo.of(JdbcCore.tableEngine(connection, table))
                : new Undo(Undo.Promise.UNKNOWN, ""));
    }

    /**
     * Lets go of the held connection and keeps the password, so the next
     * {@link #open()} dials again.
     *
     * @param silent the server did not answer in time: aborted, since a
     *               close is one more thing to wait for
     */
    private void dropConnection(boolean silent) {
        Connection dropped = connection;
        connection = null;
        liveConnection = null;
        cancelHook.owns(null);
        session = SessionIds.NONE;
        if (dropped != null && silent) {
            JdbcCore.abort(dropped); // it may have been already; a second one does nothing
        } else if (dropped != null) {
            JdbcCore.close(dropped);
        }
    }

    /**
     * Splits the script with {@link SqlSplitter} and executes every
     * statement in order on the held connection (opening it first if
     * needed). A failing statement records its error in ITS result and
     * the script keeps going — a DBA expects the rest of the file to
     * run. Result sets are read up to {@code rowLimit} rows
     * ({@code <= 0} means unlimited) and marked {@code truncated} when
     * more remained. A Cancel is the exception to "keeps going": it stops
     * the script where it finds it.
     */
    public List<QueryResult> runScript(String sql, int rowLimit) {
        return runScript(sql, rowLimit, () -> false);
    }

    private List<QueryResult> runScript(String sql, int rowLimit, java.util.function.BooleanSupplier cancelled) {
        return busy(() -> runNow(sql, rowLimit, () -> cancelled.getAsBoolean() || cancelHook.pressed()));
    }

    private List<QueryResult> runNow(String sql, int rowLimit, java.util.function.BooleanSupplier cancelled) {
        List<QueryResult> results = new ArrayList<>();
        List<String> statements = SqlSplitter.split(sql);
        if (statements.isEmpty()) {
            return results;
        }
        String openError = cancelled.getAsBoolean() ? null : openNow(); // cancelled already: nothing is dialled for it
        if (cancelled.getAsBoolean()) {
            results.add(JdbcCore.errorResult(statements.get(0), 0, Bundle.JdbcCore_cancelledBefore()));
            return results;
        }
        if (openError != null) {
            results.add(JdbcCore.errorResult(statements.get(0), 0,
                    Bundle.DbClient_couldNotOpen(openError)));
            return results;
        }
        // every result says which dial read it, and since which statement: a
        // grid is edited on that dial only, and only while its names still
        // mean what they meant (LaterStatements)
        results = JdbcCore.runStatements(connection, spec.engine(), statements, rowLimit, cancelHook, cancelled,
                sessionNumber);
        // only what the script has said is answered for here: a limit missed since
        // then is over(...)'s, and has a sentence of its own
        if (Bundle.JdbcCore_cancelTooLate().equals(results.get(results.size() - 1).error())
                && cancelHook.takeUnanswered()) {
            dropConnection(true);
            QueryResult last = results.remove(results.size() - 1); // the sentence that says the script stopped here
            results.add(JdbcCore.errorResult(last.statement(), 0,
                    last.error() + " " + Bundle.DbClient_connectionDropped()));
        }
        return results;
    }

    /** {@link DbBackend}'s name for {@link #runScript}. */
    @Override
    public List<QueryResult> runConsole(String text, int rowLimit) {
        return runScript(text, rowLimit);
    }

    /** See {@link DbBackend#runConsole(String, int, java.util.function.BooleanSupplier)}. */
    @Override
    public List<QueryResult> runConsole(String text, int rowLimit, java.util.function.BooleanSupplier cancelled) {
        return runScript(text, rowLimit, cancelled);
    }

    /**
     * Cancels what this client is doing, a statement or anything else
     * that waits for the server, within {@link JdbcCore.CancelHook}'s
     * limit; a no-op when it does nothing. Deliberately NOT synchronized
     * so it can fire while runScript holds the monitor. The cancelled
     * statement surfaces as an error in its own result.
     */
    @Override
    public void cancel() {
        cancelHook.cancel();
        probeHook.cancel();
    }

    // ---- internals ------------------------------------------------

    private boolean isOpenLocked() {
        try {
            return connection != null && !connection.isClosed();
        } catch (SQLException e) {
            return false;
        }
    }

    /**
     * The engine URL plus a connect-phase timeout as a URL parameter —
     * per-driver spelling: MariaDB wants milliseconds
     * ({@code connectTimeout=5000}), PostgreSQL wants seconds
     * ({@code connectTimeout=5}), SQLite opens a local file and needs
     * none.
     */
    private String urlWithConnectTimeout() {
        return connectionUrl(spec);
    }

    /**
     * The URL the driver dials. Package-private for the TLS test.
     *
     * <p>MySQL/MariaDB always state their {@code sslMode}: MariaDB
     * Connector/J 4.0 dials TLS by default ({@code verify-full}), and a
     * spec written before 3.9.0 carries {@code secure=false}, so leaving
     * the mode to the driver would have turned every existing plain
     * connection into a refusal. {@code secure} means verify-full, which is
     * less than its name: {@link TlsMode#PROVEN} says what the driver takes.
     * Off means the cleartext connection those specs always had.
     */
    static String connectionUrl(ConnectionSpec spec) {
        if (carriesDriverOptions(spec)) {
            // test() and open() refuse in the user's words before they get here;
            // this is the backstop that keeps such a URL from being built at all
            throw new IllegalArgumentException("host or database name carries driver URL syntax");
        }
        String url = spec.engine().jdbcUrl(spec);
        return switch (spec.engine()) {
            case MYSQL, MARIADB -> url + "?connectTimeout=" + (CONNECT_TIMEOUT_SECONDS * 1000)
                    // The driver sends a Cancel as KILL QUERY on a connection of its own, made
                    // from this URL, and with no limit here waits for its answer for ever, holding
                    // the statement's lock when the statement is just over (Connector/J 4.0.0,
                    // read from its bytecode). open() takes the limit off the held connection.
                    + "&socketTimeout=" + JdbcCore.CancelHook.WAIT_MILLIS
                    + "&sslMode=" + (spec.secure() ? "verify-full" : "disable")
                    // MySQL 8's default plugin (caching_sha2_password) will not take a
                    // password over a plain connection until it has either TLS or the
                    // server's RSA key, and a user's FIRST login always needs one — so
                    // a local MySQL 8 could never be connected at all (measured live on
                    // mysql:8.4, 3.9.0). Fetching the key over the wire is a MitM hazard
                    // on a network and none on the loopback, so it is allowed there only;
                    // a remote plain connection keeps the refusal, and humanize names
                    // the box that fixes it.
                    + (!spec.secure() && isLoopbackHost(spec.host()) ? "&allowPublicKeyRetrieval=true" : "");
            // pgJDBC sends a Cancel on a connection of its own as well, and says nothing when
            // that is never answered: after cancelSignalTimeout it returns as if it had been
            // (42.7.15, read from its bytecode). Its limit, 10 seconds unless stated, has to
            // end after ours, or that silence is taken for an answer; and not long after, since
            // the driver holds the statement back for as long as its Cancel is under way
            // (measured: a connection aborted at 10 seconds, the statement back at 12, with it).
            // connectTimeout ends with the TCP connection. After it a server that accepts and never
            // speaks was waited for without end (sixth review: 40 seconds and still there), so the
            // login as a whole has loginTimeout, and each answer in it socketTimeout, which is what
            // ends the thread loginTimeout leaves behind. open() takes the second one off again.
            case POSTGRES -> url + "?connectTimeout=" + CONNECT_TIMEOUT_SECONDS
                    + "&loginTimeout=" + LOGIN_TIMEOUT_SECONDS + "&socketTimeout=" + LOGIN_TIMEOUT_SECONDS
                    + "&cancelSignalTimeout=" + (JdbcCore.CancelHook.WAIT_MILLIS / 1000 + 1);
            case SQLITE -> url;
            // unreachable: the constructor rejects non-SQL engines
            case MONGODB, COUCHDB -> throw new IllegalStateException("not a JDBC engine");
        };
    }

    /**
     * Whether the spec's host or database name would be read by the driver as
     * URL syntax rather than as a name (review of 3.9.0).
     *
     * <p>The URL is built by concatenation, and both fields are text a
     * {@code git clone} can bring in {@code .nmoxdb.json} or a {@code .env}.
     * Measured against the drivers this build ships: MariaDB Connector/J 4.0
     * and pgJDBC 42.7 both start reading options at the FIRST {@code ?}, so a
     * database named {@code shop?allowPublicKeyRetrieval=true&x=} turned the
     * key fetch on for a remote server, {@code shop?allowLocalInfile=true&x=}
     * undid the local-infile refusal (a URL option beats the Properties it
     * was stated in), and on PostgreSQL {@code shop?PGHOST=elsewhere&x=} sent
     * the connection, and the keychain password, to a host the dialog never
     * showed. A host holding {@code /} or {@code ?} does the same one field
     * earlier. Neither driver decodes an escape in the MariaDB database
     * name, so there is no spelling of such a name to pass on: the
     * connection is refused, in words ({@code DbClient_carriesOptions}).
     *
     * <p>The user name travels in Properties, never in the URL, and cannot
     * do this (measured: {@code root?sslMode=disable} stays a user name).
     * SQLite's path is handled where its Properties are built.
     */
    static boolean carriesDriverOptions(ConnectionSpec spec) {
        if (spec.engine() == DbEngine.SQLITE) {
            return false;
        }
        String database = spec.database();
        if (database != null && database.indexOf('?') >= 0) {
            return true;
        }
        return hostCarriesUrlSyntax(spec.host());
    }

    /**
     * Whether a host field holds anything a URL parser reads as more than a
     * name. One rule for every server engine: the document backends build
     * their addresses by the same concatenation, and they were measured
     * against what this build ships (ledger 142). The MongoDB driver starts
     * its options at the first {@code /?}, so a host of
     * {@code db.internal/?proxyHost=elsewhere&x=} sent the session through a
     * SOCKS proxy the dialog never showed, {@code /admin?authMechanism=PLAIN}
     * made the keychain password travel in the clear, and either one dropped
     * the two timeouts appended after it. {@code java.net.URI} reads
     * {@code db.internal@elsewhere} as user-info and a host, so CouchDB's
     * Basic credentials went to {@code elsewhere}.
     */
    static boolean hostCarriesUrlSyntax(String host) {
        if (host == null) {
            return false;
        }
        for (int i = 0; i < host.length(); i++) {
            char c = host.charAt(i);
            if (HOST_URL_SYNTAX.indexOf(c) >= 0 || Character.isWhitespace(c) || Character.isISOControl(c)) {
                return true;
            }
        }
        return false;
    }

    /**
     * What ends the host, starts the options, opens the MariaDB
     * {@code address=(…)} form, or ({@code @}) turns what precedes it into
     * user-info. No host name holds any of them.
     */
    private static final String HOST_URL_SYNTAX = "/?#&=()\\@";

    /**
     * A bare IPv6 address in the brackets a URL needs ({@code ::1} becomes
     * {@code [::1]}); anything else as it came. The JDBC drivers take the
     * bare form, the MongoDB driver and {@code java.net.URI} do not
     * (measured: the first throws, the second answers a null host).
     */
    static String urlHost(String host) {
        if (host == null) {
            return "";
        }
        String h = host.trim();
        boolean bareV6 = !h.startsWith("[") && h.indexOf(':') >= 0 && h.indexOf(':') != h.lastIndexOf(':')
                && h.indexOf(',') < 0;
        return bareV6 ? "[" + h + "]" : h;
    }

    /** The host spellings a connection to this machine takes; no lookup, a string rule. */
    static boolean isLoopbackHost(String host) {
        if (host == null) {
            return false;
        }
        String h = host.trim().toLowerCase(java.util.Locale.ROOT);
        if (h.startsWith("[") && h.endsWith("]")) {
            h = h.substring(1, h.length() - 1);
        }
        // 127.x is an ADDRESS, four numbers and nothing after them: a prefix test
        // called 127.0.0.1.evil.example this machine, a name whose owner decides
        // where it resolves, and handed that server the key exchange the password
        // can be recovered from (review of 3.9.0). A wrong "no" here only refuses.
        return h.equals("localhost") || h.equals("::1") || LOOPBACK_V4.matcher(h).matches();
    }

    /** 127.0.0.0/8 written as a dotted quad, each part 0 to 255, nothing before or after. */
    private static final java.util.regex.Pattern LOOPBACK_V4 = java.util.regex.Pattern.compile(
            "127(\\.(25[0-5]|2[0-4][0-9]|1[0-9][0-9]|[1-9]?[0-9])){3}");

    /** Package-private for the security-hardening test (ledger 54 L3). */
    Properties credentials() {
        Properties props = new Properties();
        if (spec.engine() == DbEngine.SQLITE) {
            // a SQLite path may carry sqlite-jdbc options after a "?", and a
            // path is text .nmoxdb.json brings: "dev.db?enable_load_extension=true"
            // made load_extension() callable, so one saved query away from
            // loading a native library out of the cloned project. Stated here
            // because sqlite-jdbc lets Properties beat the URL (measured against
            // 3.54: with this set, every URL spelling answers "not authorized").
            props.setProperty("enable_load_extension", "false");
        }
        if (spec.engine() != DbEngine.SQLITE) {
            if (spec.user() != null && !spec.user().isBlank()) {
                props.setProperty("user", spec.user());
            }
            if (password != null) {
                props.setProperty("password", new String(password));
            }
            if (spec.engine() == DbEngine.MYSQL || spec.engine() == DbEngine.MARIADB) {
                // defense-in-depth (ledger 54 L3): a malicious/compromised
                // MySQL or MariaDB server can answer a benign query with a
                // `LOAD DATA LOCAL INFILE` request to exfiltrate a file from
                // THIS client's disk. DB Studio never uses local-infile, so
                // refuse it explicitly rather than trust the driver default.
                props.setProperty("allowLoadLocalInfile", "false");
                props.setProperty("allowLocalInfile", "false"); // Connector/J name
            }
        }
        return props;
    }

    private String humanize(Throwable t) {
        return connectFailure(spec.engine(), t);
    }

    /**
     * A connect failure in words. The TLS sentences are MySQL's and
     * MariaDB's: they name the <i>Use TLS</i> box, which only those two
     * JDBC engines have, and their looser test (any message holding "ssl"
     * or "tls" beside "certificate" or "hostname") called a SQLite file
     * under a folder named {@code tls-certificates} a server whose
     * certificate could not be verified.
     */
    static String connectFailure(DbEngine engine, Throwable t) {
        return engine == DbEngine.MYSQL || engine == DbEngine.MARIADB
                ? JdbcCore.humanize(t) : JdbcCore.message(t);
    }

    private String scopeCatalog() {
        return switch (spec.engine()) {
            case MYSQL, MARIADB, POSTGRES -> JdbcCore.blankToNull(spec.database());
            case SQLITE -> null;
            // unreachable: the constructor rejects non-SQL engines
            case MONGODB, COUCHDB -> throw new IllegalStateException("not a JDBC engine");
        };
    }
}
