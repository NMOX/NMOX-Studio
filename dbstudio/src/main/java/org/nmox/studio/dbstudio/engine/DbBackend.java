package org.nmox.studio.dbstudio.engine;

import java.util.List;
import java.util.Objects;
import org.nmox.studio.dbstudio.model.ColumnInfo;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.nmox.studio.dbstudio.model.DbEngine;
import org.nmox.studio.dbstudio.model.TableInfo;

/**
 * What every DB Studio backend can do, whatever the wire protocol —
 * JDBC ({@link DbClient}), the MongoDB driver ({@link MongoBackend}),
 * or plain HTTP ({@link CouchBackend}). The UI holds one of these per
 * connection and never cares which engine family it got; dispatch
 * happens once, in {@link #create}.
 *
 * <p>The vocabulary is deliberately neutral: a <em>container</em> is a
 * table or view on SQL engines, a collection on MongoDB, a database on
 * CouchDB; the <em>console</em> takes a SQL script, a MongoDB command
 * document, or a Mango query respectively. {@link TableInfo} and
 * {@link ColumnInfo} generalize cleanly — document backends fill them
 * with honest analogues (see each backend's javadoc).
 *
 * <p><b>Shared contract</b> (identical to the one DbClient set):
 * every method is synchronous and throws nothing — failures come back
 * as strings ({@link #test()}, {@link #open()}) or inside
 * {@link QueryResult#error()}. Implementations are thread-safe. No
 * Swing anywhere; never call from the EDT.
 */
public interface DbBackend extends AutoCloseable {

    /** The spec this backend was built for. */
    ConnectionSpec spec();

    /**
     * Probes the connection without keeping it. Returns null when the
     * server answered, else a human-readable reason.
     */
    String test();

    /**
     * Establishes (or re-validates) the backend's connection. Returns
     * null on success (including "was already open"), else a
     * human-readable reason — surfacing this string is how the UI
     * learns why the tree is empty; call it before
     * {@link #listContainers()}.
     */
    String open();

    /**
     * True while the last {@link #open()} succeeded and the backend wasn't
     * closed. The one exception to "never call from the EDT": the
     * connection tree's renderer and the console toolbar ask it while a
     * command runs, so it must answer immediately and never wait on the
     * monitor a running {@link #runConsole} holds (the v2.155.0 walk froze
     * DB Studio for a whole slow query because it did).
     * {@code IsOpenNeverWaitsTest} holds every implementation to that.
     */
    boolean isOpen();

    /** Releases the connection; safe to call when already closed. Never throws. */
    @Override
    void close();

    /**
     * The containers in the connection's scope: tables/views (SQL),
     * collections (MongoDB), databases (CouchDB). On failure returns an
     * empty list and logs — the error itself is {@link #open()}'s
     * return value.
     */
    List<TableInfo> listContainers();

    /**
     * The columns (SQL) or sampled document shape (MongoDB, CouchDB) of
     * one container. Same failure contract as {@link #listContainers()}.
     */
    List<ColumnInfo> columns(TableInfo container);

    /**
     * Whether the session reads a backslash inside a string literal as an
     * escape. Only MySQL and MariaDB have the question (their
     * {@code sql_mode} can hold {@code NO_BACKSLASH_ESCAPES}), and the edit
     * gate asks it of those two alone, when it arms an edit. A JDBC
     * backend answers "no" when the server would not say, because the
     * literal written for "no" is right under either reading. One round
     * trip; never call from the EDT.
     */
    default boolean backslashEscapes() {
        return true;
    }

    /**
     * Runs the statements of one in-grid Apply so that every one of them
     * changes exactly one row, or nothing is changed: one transaction for
     * all of them, committed only when each came back with a count of 1,
     * otherwise rolled back and refused in words (see {@link JdbcApply},
     * which holds the rule and its limits). The connection is left as it
     * was found. Like every method here it throws nothing; never call it
     * from the EDT.
     *
     * <p>Only the JDBC backends have in-grid edits. The edit gate arms no
     * grid for a document engine, so the default refuses; MongoDB and
     * CouchDB have no cell edit to hold to this rule.
     *
     * @param table                      the table the statements write to
     *                                   ({@link EditSession#table})
     * @param statements                 exactly the statements the preview
     *                                   showed, in order
     * @param readBacks                  for each of them, in the same order,
     *                                   the question whether its row then
     *                                   holds what was typed
     *                                   ({@link ReadBack}), asked before the
     *                                   commit; null where there is none
     * @param writtenForBackslashEscapes how the statements' string literals
     *                                   were written: the answer
     *                                   {@link #backslashEscapes()} gave
     *                                   when the grid was armed
     * @param cancelled                  true once Cancel has been asked for
     *                                   THIS Apply, at any moment since its
     *                                   button was enabled
     *                                   ({@link ApplyTicket#cancelled}). It
     *                                   is asked before every statement and
     *                                   before the commit; {@link #cancel()}
     *                                   still interrupts the statement in
     *                                   flight
     * @param readOn                     the session the grid was read on
     *                                   ({@link QueryResult#session}). The
     *                                   statements run on that session or
     *                                   not at all: when it is no longer
     *                                   this backend's, the answer is
     *                                   {@link ApplyOutcome.State#SESSION_GONE}
     *                                   and nothing dials
     */
    default ApplyOutcome applyEdits(TableInfo table, List<String> statements, List<ReadBack> readBacks,
            boolean writtenForBackslashEscapes, java.util.function.BooleanSupplier cancelled, long readOn) {
        return ApplyOutcome.nothingChanged(Bundle.EditGate_documentEngine());
    }

    /**
     * The identity of the connection this backend speaks through right
     * now ({@link SessionIds}): a new one each time it connects,
     * {@link SessionIds#NONE} while it has none. Every result carries the
     * one it was read on, and a grid is armed, and applied, only on that
     * one. Like {@link #isOpen()} it answers at once and never waits on
     * the monitor a running command holds.
     */
    long session();

    /**
     * Whether the connection {@code readOn} was read on is still this one,
     * and the number has moved on because a console statement ran that may
     * have changed what a table name or a value means
     * ({@link LaterStatements}). It decides the sentence, not the refusal:
     * a number that is not {@link #session()} is not edited either way.
     */
    default boolean movedOnFrom(long readOn) {
        return false;
    }

    /**
     * True when the connection is not DB Studio's own: a Services
     * connection is the platform's one {@code java.sql.Connection}, and
     * the SQL editor and the platform's data grid run statements on it
     * without this backend's monitor. A grid on such a connection is
     * read-only for in-grid edits, and the edit gate says why.
     */
    default boolean sharesConnection() {
        return false;
    }

    /**
     * PostgreSQL only: the name of a rule that runs INSTEAD of an UPDATE
     * on the table, {@code ""} when it has none (and on every other
     * engine), null when the catalog would not say. Asked by the edit
     * gate when it arms a grid; one bounded read, off the EDT.
     */
    default String insteadOfUpdateRule(TableInfo table) {
        return "";
    }

    /**
     * Why the text this session shows and sends may not be the text the
     * tables store ({@link SessionCharset}), as the edit gate's sentence;
     * null when it is. Only MySQL and MariaDB have the question at the
     * time a grid is armed; Apply asks it again before it runs. One round
     * trip; never call from the EDT.
     */
    default String charsetReason() {
        return null;
    }

    /**
     * Whether this server tells two tables apart by letter case alone
     * (MySQL and MariaDB with {@code lower_case_table_names=0}). True
     * when it would not say: two names that differ are then two names.
     * Asked of those two only, once per session.
     */
    default boolean tableNamesAreExact() {
        return true;
    }

    /**
     * SQLite only: the kinds of value a column holds when it holds more
     * than one ("integer, text"), {@code ""} when it holds one, null when
     * that could not be read. See {@code JdbcCore.storedKinds}.
     */
    default String storedKinds(TableInfo table, String column) {
        return "";
    }

    /**
     * What Apply can promise about undoing a refused edit of this table
     * ({@link Undo}): everything, nothing (MySQL's and MariaDB's MyISAM,
     * MEMORY, Aria …), or that it cannot say, because the table's storage
     * engine could not be read. The preview has to say which BEFORE the
     * user presses Apply, so the window asks when it arms the grid. Off
     * the EDT, like every backend call.
     */
    default Undo undo(TableInfo table) {
        return Undo.WHOLE;
    }

    /**
     * Executes console input — a SQL script, a MongoDB command
     * document, or a Mango query — and returns one {@link QueryResult}
     * per executed statement (document backends always execute exactly
     * one). Result sets are capped at {@code rowLimit} rows and marked
     * truncated when more remained. {@code <= 0} means the caller sets no
     * cap; a backend may still bound the read — MongoDB pages cursors to at
     * most 1,000,000 documents, the row spinner's own maximum (v2.155.0),
     * because every read in the product is bounded. Errors land in {@link QueryResult#error()}, never as a
     * throw.
     */
    List<QueryResult> runConsole(String text, int rowLimit);

    /**
     * The same for a caller that remembers its Cancel
     * ({@link ApplyTicket#cancelled}): pressed while the connection was
     * still being opened, {@link #cancel()} finds no statement, and the
     * statement then ran all the same (sixth review of 3.14: an UPDATE).
     * Once {@code cancelled} answers true nothing more is sent, and the
     * last result says so.
     */
    default List<QueryResult> runConsole(String text, int rowLimit, java.util.function.BooleanSupplier cancelled) {
        return cancelled.getAsBoolean()
                ? List.of(JdbcCore.errorResult(text, 0, Bundle.JdbcCore_cancelledBefore())) : runConsole(text, rowLimit);
    }

    /**
     * Best-effort cancellation of the statement currently executing in
     * {@link #runConsole}; a no-op when idle (and on backends that
     * cannot cancel — see their javadoc). Safe to call from any thread
     * while runConsole is blocked. On DB Studio's own JDBC connections it
     * ends a connect, a listing and a question of the edit gate as well,
     * at the latest ten seconds after the press. A Services connection is
     * not DB Studio's to abort, and a document engine's Cancel knows its
     * console command only: the window offers none for their listings.
     */
    void cancel();

    /** Several calls that are one piece of work to whoever presses Cancel; see {@link #working()}. */
    interface Work extends AutoCloseable {
        @Override
        void close();
    }

    /**
     * Begins such a piece: a Run and the edit gate's questions after it,
     * a connect and the listing after it. A {@link #cancel()} pressed at
     * any moment until it is closed holds for all of it.
     */
    default Work working() {
        return () -> { };
    }

    /**
     * Why this backend gave up its connection when it was no statement of
     * the user's that could say so: a listing or a question that was not
     * answered within the limit of a Cancel. Null when it did not; asked
     * once.
     */
    default String gaveUp() {
        return null;
    }

    /**
     * The one place engine dispatch happens: SQL engines get the JDBC
     * {@link DbClient}, MongoDB its driver-backed {@link MongoBackend},
     * CouchDB the HTTP {@link CouchBackend}.
     *
     * @param spec     the connection to speak to
     * @param password the secret from {@link Passwords#read}, or null
     *                 for password-less connections; every backend
     *                 copies the array, the caller may wipe its own
     */
    static DbBackend create(ConnectionSpec spec, char[] password) {
        Objects.requireNonNull(spec, "spec");
        return switch (spec.engine()) {
            case MYSQL, MARIADB, POSTGRES, SQLITE -> new DbClient(spec, password);
            case MONGODB -> new MongoBackend(spec, password);
            case COUCHDB -> new CouchBackend(spec, password);
        };
    }

    /**
     * Convenience mirror of {@link DbEngine#kind()} so UI code holding
     * a backend can branch on family (e.g. console placeholder text)
     * without reaching back into the spec.
     */
    default DbEngine.Kind kind() {
        return spec().engine().kind();
    }
}
