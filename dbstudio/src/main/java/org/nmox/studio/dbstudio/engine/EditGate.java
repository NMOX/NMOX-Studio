package org.nmox.studio.dbstudio.engine;

import java.util.List;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import org.nmox.studio.dbstudio.model.ColumnInfo;
import org.nmox.studio.dbstudio.model.DbEngine;
import org.nmox.studio.dbstudio.model.TableInfo;
import org.openide.util.NbBundle.Messages;

/**
 * Decides whether a result grid may be edited in place — and when it
 * may not, says exactly why in one short status-bar-ready sentence.
 * The gate is the honest counterpart of {@link UpdateBuilder}'s
 * refusals: everything that would make UpdateBuilder throw at Apply
 * time is caught here first, so the grid either edits cleanly or
 * carries a visible reason instead of silently ignoring clicks.
 *
 * <p>A grid is editable exactly when ALL of these hold:
 * <ul>
 *   <li>the backend speaks SQL ({@link DbEngine.Kind#SQL} — document
 *       engines have no UPDATE to build);</li>
 *   <li>DB Studio models the engine's dialect (a Services connection
 *       to Derby or Oracle reports a {@code null} engine — no dialect,
 *       no statement);</li>
 *   <li>{@link SimpleSelectParser} confirms the statement is a simple
 *       single-table SELECT (this naturally rejects {@code EXPLAIN}
 *       output, joins, aggregates, unions — anything whose rows don't
 *       map one-to-one onto table rows);</li>
 *   <li>the gate can name the exact table the rows came from. On
 *       PostgreSQL, MySQL and MariaDB that is what the driver reported
 *       for the result itself ({@link QueryResult#origin}), never a
 *       table of the same name looked up from the statement's text
 *       (see {@link #target});</li>
 *   <li>the table is a base table, not a view (when the connection's
 *       container list can tell);</li>
 *   <li>the table's metadata is reachable and shows at least one
 *       primary-key column;</li>
 *   <li>every primary-key column appears in the result grid (the
 *       original key values are what address each row);</li>
 *   <li>the statement renames nothing onto the name of a real column
 *       ({@link SimpleSelectParser#renamedColumns}): a grid column is
 *       matched to a table column by its label;</li>
 *   <li>no two columns of the table differ only by letter case, and a
 *       name is matched by the engine's own rule ({@link Names});</li>
 *   <li>on PostgreSQL, no rule runs INSTEAD of an UPDATE on the table;</li>
 *   <li>at least one row shows its key as the value the table stores
 *       ({@link CellMarks});</li>
 *   <li>the text of every key column is that key and no other
 *       ({@link KeyText}: not an approximate number, not a MySQL-family
 *       TIMESTAMP or BIT, not a SQLite column that mixes kinds);</li>
 *   <li>on MySQL and MariaDB, the table's engine is not one without
 *       transactions ({@link Undo.Promise#NONE}): there no row can be
 *       locked between the look at it and the UPDATE, and nothing can be
 *       undone;</li>
 *   <li>on MySQL and MariaDB, the session reads, compares and answers in
 *       utf8mb4 ({@link SessionCharset});</li>
 *   <li>the connection is still the one the grid was read on
 *       ({@link SessionIds}), and no statement has run on it since that
 *       may have changed which table a name means
 *       ({@link LaterStatements});</li>
 *   <li>the connection is DB Studio's own
 *       ({@link DbBackend#sharesConnection()}): Apply's promise, that
 *       every statement changes exactly one row or nothing is changed,
 *       cannot be kept on a connection someone else can run a statement
 *       on in the middle of it.</li>
 * </ul>
 *
 * <p>Pure: metadata access is injected as a function, so the decision
 * is unit-tested with canned metadata while the UI passes
 * {@code backend::columns} (already off-EDT when the gate runs).
 */
@Messages({
    // chrome (shift-2970): the honest read-only reasons this gate speaks.
    "EditGate_notAResultGrid=Read-only \u2014 not a result grid",
    "EditGate_documentEngine=Read-only \u2014 document engine",
    "EditGate_dialectNotModeled=Read-only \u2014 SQL dialect not modeled",
    "EditGate_notSingleTableSelect=Read-only \u2014 not a single-table SELECT",
    "EditGate_isAView=Read-only \u2014 {0} is a view",
    "EditGate_noColumnMetadata=Read-only \u2014 no column metadata for {0}",
    "EditGate_noPrimaryKey=Read-only \u2014 no primary key on {0}",
    "EditGate_pkNotInResult=Read-only \u2014 primary key column {0} not in the result (SELECT * always works)",
    // 3.13.4: the two refusals that keep an edit on the row it was typed into
    "EditGate_tableNotConfirmed=Read-only \u2014 the server did not say which table named {0} these rows came from",
    "EditGate_renamedOntoColumn=Read-only \u2014 the {0} shown here is not the {0} column of the table",
    // 3.14, second review: four more ways an edit could land where it was not typed
    // the remedy first (third review): a strip that runs out of room cuts the end off
    "EditGate_sharedConnection=Read-only \u2014 to edit, add this database as a connection in DB Studio: this one is shared with the Services window and the SQL editor, so a change made here could not be promised whole",
    "EditGate_ambiguousNames=Read-only \u2014 the columns {0} and {1} of {2} differ only by letter case, and an edit could be written to the wrong one",
    "EditGate_keyNotShown=Read-only \u2014 the grid does not show the key column {0} as the value the table stores (it is binary or cut short), so no row here could be addressed",
    "EditGate_insteadRule=Read-only \u2014 {0} has a rule ({1}) that runs in place of an UPDATE, so an edit made here would not change the row it shows",
    "EditGate_rulesUnread=Read-only \u2014 DB Studio could not read whether {0} has a rule that runs in place of an UPDATE",
    // 3.14, third review: keys whose text is not the key ({@link KeyText}); {1} is the type's name
    "EditGate_keyApproximate=Read-only \u2014 the key column {0} is an approximate number ({1}), so two different keys can read the same here and an edit could change the wrong row",
    "EditGate_keyTimeZone=Read-only \u2014 the key column {0} is a TIMESTAMP, shown in this session''s time zone, so two different keys can read the same here and an edit could change the wrong row",
    "EditGate_keyBits=Read-only \u2014 the key column {0} is a BIT, which the grid shows in a form that does not find the row again",
    "EditGate_keyAnyKind=Read-only \u2014 the key column {0} can hold different values that read the same here (it is declared with no type or as BOOLEAN, or holds values of more than one kind), so an edit could change the wrong row",
    "EditGate_keyKindsUnread=Read-only \u2014 DB Studio could not read which kinds of value are stored in the key column {0}",
    // {0} the setting's name, {1} its value, {2} the statement that puts it right
    "EditGate_sessionCharset=Read-only \u2014 this session''s {0} is {1}, so the text shown here may not be the text the table stores; run {2} in the console, then run the query again",
    "EditGate_sessionCharsetUnread=Read-only \u2014 this session''s {0} could not be read, so DB Studio cannot tell whether the text shown here is the text the table stores",
    // 3.24 (ledger 149): {0} the table, {1} its engine
    "EditGate_noTransactions=Read-only \u2014 {0} is stored by the {1} engine, which has no transactions, so an edit made here could overwrite a newer value or stop half done; change it with an UPDATE in the console",
    "EditGate_sessionGone=Read-only \u2014 this grid was read on a connection that has since been closed or changed; run the query again to edit it",
    // 3.14, fourth review: {@link LaterStatements}; the remedy first, as above
    "EditGate_laterStatement=Read-only \u2014 run the query again to edit: a later statement on this connection may have changed which table a name means or how a value reads",
    // seventh review: {@link Source#cancelled}
    "EditGate_cancelled=Read-only \u2014 run the query again to edit: Cancel was pressed before DB Studio had checked this grid"
})
public final class EditGate {

    /**
     * The gate's verdict: an armed {@link EditSession} when the grid
     * is editable, otherwise a short human reason (never both).
     */
    public record Decision(EditSession session, String reason) {

        /** True when the grid may be edited ({@link #session} is armed). */
        public boolean editable() {
            return session != null;
        }

        static Decision readOnly(String reason) {
            return new Decision(null, reason);
        }
    }

    private EditGate() {
    }

    /**
     * Decides editability for one executed statement's grid.
     *
     * @param engine     the connection's modeled engine, or {@code null}
     *                   when DB Studio has no dialect for it (Services
     *                   connections to Derby, Oracle, …)
     * @param kind       the backend's family — pass
     *                   {@code backend.kind()}, which is SQL for every
     *                   Services connection even when {@code engine} is
     *                   null
     * @param result     the statement's result (only result sets can be
     *                   editable)
     * @param containers the connection's known containers, used to
     *                   resolve the parsed table name to real
     *                   catalog/schema and to spot views; may be empty —
     *                   the gate then synthesizes a lookup key from the
     *                   parsed name
     * @param columnsOf  table metadata access, typically
     *                   {@code backend::columns}; called at most once,
     *                   never for document engines
     */
    static Decision decide(DbEngine engine, DbEngine.Kind kind, QueryResult result,
            List<TableInfo> containers, Function<TableInfo, List<ColumnInfo>> columnsOf) {
        return decide(engine, kind, result, containers, columnsOf, () -> true);
    }

    /**
     * The same decision for a backend that can say how its session reads
     * a backslash.
     *
     * @param backslashEscapes typically {@code backend::backslashEscapes};
     *                         asked at most once, of MySQL and MariaDB
     *                         only, and only for a grid that every other
     *                         rule has already let through
     */
    public static Decision decide(DbEngine engine, DbEngine.Kind kind, QueryResult result,
            List<TableInfo> containers, Function<TableInfo, List<ColumnInfo>> columnsOf,
            BooleanSupplier backslashEscapes) {
        return decide(engine, kind, result, containers, new Source() {
            @Override
            public List<ColumnInfo> columns(TableInfo table) {
                return columnsOf.apply(table);
            }

            @Override
            public boolean backslashEscapes() {
                return backslashEscapes.getAsBoolean();
            }
        });
    }

    /**
     * What the gate asks of the connection the rows came through. Each
     * is asked at most once, off the EDT, and only as far down the list
     * of rules as the grid gets.
     */
    public interface Source {

        /** The table's columns, typically {@link DbBackend#columns}. */
        List<ColumnInfo> columns(TableInfo table);

        /** See {@link DbBackend#backslashEscapes()}. */
        boolean backslashEscapes();

        /** See {@link DbBackend#sharesConnection()}. */
        default boolean sharesConnection() {
            return false;
        }

        /** See {@link DbBackend#insteadOfUpdateRule}; asked of PostgreSQL only. */
        default String insteadOfUpdateRule(TableInfo table) {
            return "";
        }

        /** See {@link DbBackend#charsetReason()}; asked of MySQL and MariaDB only. */
        default String charsetReason() {
            return null;
        }

        /** See {@link DbBackend#undo}; asked of MySQL and MariaDB only. */
        default Undo undo(TableInfo table) {
            return Undo.WHOLE;
        }

        /** See {@link DbBackend#tableNamesAreExact()}; asked of MySQL and MariaDB only. */
        default boolean tableNamesAreExact() {
            return true;
        }

        /** See {@link DbBackend#storedKinds}; asked of SQLite only. */
        default String storedKinds(TableInfo table, String column) {
            return "";
        }

        /**
         * Whether the connection is still the one a result was read on
         * ({@link QueryResult#session}). The last question of all: each of
         * the others can have opened a new one to be answered.
         */
        default boolean stillOn(long readOn) {
            return true;
        }

        /** See {@link DbBackend#movedOnFrom}; asked only of a grid {@link #stillOn} said no to. */
        default boolean movedOnFrom(long readOn) {
            return false;
        }

        /**
         * Whether Cancel has been pressed for the run this grid is from:
         * then none of the others is asked. Twenty grids are up to 180
         * round trips, and on a healthy server 100 ms away they outlasted
         * the Cancel's limit, which closed the connection and lost the
         * open transaction on it (seventh review).
         */
        default boolean cancelled() {
            return false;
        }

        /** The questions as one backend answers them, with nobody to cancel them. */
        static Source of(DbBackend backend) {
            return of(backend, () -> false);
        }

        /** The same until {@code cancelled}. */
        static Source of(DbBackend backend, BooleanSupplier cancelled) {
            return new Source() {
                @Override
                public boolean cancelled() {
                    return cancelled.getAsBoolean();
                }

                @Override
                public String charsetReason() {
                    return backend.charsetReason();
                }

                @Override
                public Undo undo(TableInfo table) {
                    return backend.undo(table);
                }

                @Override
                public boolean tableNamesAreExact() {
                    return backend.tableNamesAreExact();
                }

                @Override
                public String storedKinds(TableInfo table, String column) {
                    return backend.storedKinds(table, column);
                }

                @Override
                public boolean stillOn(long readOn) {
                    return readOn != SessionIds.NONE && readOn == backend.session();
                }

                @Override
                public boolean movedOnFrom(long readOn) {
                    return backend.movedOnFrom(readOn);
                }

                @Override
                public List<ColumnInfo> columns(TableInfo table) {
                    return backend.columns(table);
                }

                @Override
                public boolean backslashEscapes() {
                    return backend.backslashEscapes();
                }

                @Override
                public boolean sharesConnection() {
                    return backend.sharesConnection();
                }

                @Override
                public String insteadOfUpdateRule(TableInfo table) {
                    return backend.insteadOfUpdateRule(table);
                }
            };
        }
    }

    /**
     * The decision itself. The rules run in the order of the list in the
     * class comment, and the last three are the ones that cost a question
     * or are true of every grid on the connection:
     * <ul>
     *   <li>a PostgreSQL table with a rule that runs INSTEAD of an UPDATE
     *       is not edited (a count of 1 would be another table's row);</li>
     *   <li>a grid none of whose rows can be addressed, because a key
     *       column is shown as a byte count or cut short, is not armed
     *       (single rows like that are refused by {@link EditSession});</li>
     *   <li>and LAST, a grid that every other rule would have armed is
     *       still read-only on a connection DB Studio does not own. Last
     *       on purpose: the sentence sends the person to add the database
     *       in DB Studio, and that must not be said of a join.</li>
     * </ul>
     */
    public static Decision decide(DbEngine engine, DbEngine.Kind kind, QueryResult result,
            List<TableInfo> containers, Source source) {
        if (result == null || !result.isResultSet()) {
            return Decision.readOnly(Bundle.EditGate_notAResultGrid());
        }
        if (kind != DbEngine.Kind.SQL) {
            return Decision.readOnly(Bundle.EditGate_documentEngine());
        }
        if (engine == null) {
            return Decision.readOnly(Bundle.EditGate_dialectNotModeled());
        }
        Optional<String> parsed = SimpleSelectParser.singleTable(result.statement());
        if (parsed.isEmpty()) {
            return Decision.readOnly(Bundle.EditGate_notSingleTableSelect());
        }
        if (source.cancelled()) {
            return Decision.readOnly(Bundle.EditGate_cancelled()); // everything below asks the server
        }
        boolean mySqlFamily = engine == DbEngine.MYSQL || engine == DbEngine.MARIADB;
        TableInfo table = target(engine, parsed.get(), result.origin(), containers,
                !mySqlFamily || source.tableNamesAreExact());
        if (table == null) {
            String written = parsed.get();
            return Decision.readOnly(Bundle.EditGate_tableNotConfirmed(
                    written.substring(written.lastIndexOf('.') + 1)));
        }
        if (table.isView()) {
            return Decision.readOnly(Bundle.EditGate_isAView(table.name()));
        }
        List<ColumnInfo> columns = source.columns(table);
        if (columns == null || columns.isEmpty()) {
            return Decision.readOnly(Bundle.EditGate_noColumnMetadata(table.name()));
        }
        // before any name is matched: two columns that differ only by case
        // (PostgreSQL's "ID" and "id") make every match below a guess
        List<String> collision = Names.collision(columns);
        if (!collision.isEmpty()) {
            return Decision.readOnly(Bundle.EditGate_ambiguousNames(
                    collision.get(0), collision.get(1), table.name()));
        }
        List<ColumnInfo> pkColumns = columns.stream().filter(ColumnInfo::primaryKey).toList();
        if (pkColumns.isEmpty()) {
            return Decision.readOnly(Bundle.EditGate_noPrimaryKey(table.name()));
        }
        for (ColumnInfo pk : pkColumns) {
            if (Names.indexOf(engine, result.columnNames(), pk.name()) < 0) {
                return Decision.readOnly(Bundle.EditGate_pkNotInResult(pk.name()));
            }
        }
        // without case on every engine: a value renamed onto a name that is
        // a column's but for its case is refused rather than reasoned about
        for (String renamed : SimpleSelectParser.renamedColumns(result.statement())) {
            for (ColumnInfo column : columns) {
                if (column.name().equalsIgnoreCase(renamed)) {
                    return Decision.readOnly(Bundle.EditGate_renamedOntoColumn(column.name()));
                }
            }
        }
        // and a value the query computed, under a label the table also has:
        // PostgreSQL labels length(body) as "length"
        if (result.origin() != null) {
            for (int position : result.origin().computed()) {
                if (position < 0 || position >= result.columnNames().size()) {
                    continue;
                }
                String label = result.columnNames().get(position);
                for (ColumnInfo column : columns) {
                    if (column.name().equalsIgnoreCase(label)) {
                        return Decision.readOnly(Bundle.EditGate_renamedOntoColumn(column.name()));
                    }
                }
            }
        }
        String unlikeItsText = keyUnlikeItsText(engine, result, table, pkColumns, source);
        if (unlikeItsText != null) {
            return Decision.readOnly(unlikeItsText);
        }
        if (engine == DbEngine.POSTGRES) {
            String rule = source.insteadOfUpdateRule(table);
            if (rule == null) {
                return Decision.readOnly(Bundle.EditGate_rulesUnread(table.name()));
            }
            if (!rule.isEmpty()) {
                return Decision.readOnly(Bundle.EditGate_insteadRule(table.name(), rule));
            }
        }
        // these three cost a round trip each and are asked last, and not at
        // all of a connection whose grids are read-only anyway
        boolean shared = source.sharesConnection();
        String charset = mySqlFamily && !shared ? source.charsetReason() : null;
        if (charset != null) {
            return Decision.readOnly(charset);
        }
        Undo undo = mySqlFamily && !shared ? source.undo(table) : Undo.WHOLE;
        if (undo.promise() == Undo.Promise.NONE) {
            return Decision.readOnly(Bundle.EditGate_noTransactions(table.name(), undo.engine()));
        }
        EditSession session = new EditSession(engine, result, table, columns,
                !mySqlFamily || shared || source.backslashEscapes());
        session.undo(undo); // the preview says before Apply is pressed what Apply cannot undo on this table
        int key = session.keyNeverShown();
        if (key >= 0) {
            return Decision.readOnly(Bundle.EditGate_keyNotShown(result.columnNames().get(key)));
        }
        if (shared) {
            return Decision.readOnly(Bundle.EditGate_sharedConnection());
        }
        if (!source.stillOn(result.session())) {
            return Decision.readOnly(source.movedOnFrom(result.session())
                    ? Bundle.EditGate_laterStatement() : Bundle.EditGate_sessionGone());
        }
        return new Decision(session, null);
    }

    /**
     * The sentence for the first key column whose text is not that key and
     * no other ({@link KeyText}), or null when every one is. One such
     * column is enough: the {@code WHERE} names them all.
     */
    private static String keyUnlikeItsText(DbEngine engine, QueryResult result, TableInfo table,
            List<ColumnInfo> pkColumns, Source source) {
        for (ColumnInfo pk : pkColumns) {
            KeyText text = KeyText.of(engine, pk);
            if (engine == DbEngine.POSTGRES && result.origin() != null && result.origin().approximate()
                    .contains(Names.indexOf(engine, result.columnNames(), pk.name()))) {
                text = KeyText.APPROXIMATE; // a domain over one is described by the domain's name
            }
            switch (text) {
                case APPROXIMATE -> {
                    return Bundle.EditGate_keyApproximate(pk.name(), pk.typeName());
                }
                case TIME_ZONE -> {
                    return Bundle.EditGate_keyTimeZone(pk.name());
                }
                case BITS -> {
                    return Bundle.EditGate_keyBits(pk.name());
                }
                case ANY_KIND -> {
                    return Bundle.EditGate_keyAnyKind(pk.name());
                }
                case EXACT -> {
                    String kinds = engine == DbEngine.SQLITE ? source.storedKinds(table, pk.name()) : "";
                    if (kinds == null) {
                        return Bundle.EditGate_keyKindsUnread(pk.name());
                    }
                    if (!kinds.isEmpty()) {
                        return Bundle.EditGate_keyAnyKind(pk.name());
                    }
                }
            }
        }
        return null;
    }

    /** The gate's sentence for what stands between a session and UTF-8; null for null. */
    static String charsetReason(SessionCharset problem) {
        if (problem == null) {
            return null;
        }
        return problem.read()
                ? Bundle.EditGate_sessionCharset(problem.setting(), problem.value(), SessionCharset.MYSQL_REMEDY)
                : Bundle.EditGate_sessionCharsetUnread(problem.setting());
    }

    /**
     * The table an edit of this grid would write to, or null when the
     * gate cannot be sure which table that is.
     *
     * <p>A name in a statement is resolved by the server: by PostgreSQL's
     * {@code search_path}, by a temporary table that hides a real one, by
     * the database a MySQL session is in. Looking the name up in the
     * connection's own list finds A table of that name. Measured before
     * 3.13.4, every case with one cell edited: on PostgreSQL 16, with
     * {@code acct} in two schemas, Apply rewrote the row of the table the
     * grid had NOT shown, and the same with a temporary {@code acct} over
     * a real one; on MariaDB 11.8 and MySQL 8.4, {@code SELECT * FROM
     * otherdb.acct}, a session moved by {@code USE}, and a keyless
     * temporary copy each took the key of the same-named table in the
     * connection's database and rewrote two rows; on SQLite an attached
     * database's table did the same. So:
     * <ul>
     *   <li><b>PostgreSQL</b> takes the schema and table the driver
     *       reported for the result. No schema reported, or a table other
     *       than the one the statement names: no edit.</li>
     *   <li><b>MySQL and MariaDB</b> take the database and table the driver
     *       reported, by the same rule. Among entries of that name in that
     *       database a temporary one wins, as it does on the server.</li>
     *   <li><b>SQLite</b>'s driver reports no schema, and needs none: a
     *       bare name is read by the same rule a query uses, and a name
     *       written with its schema keeps it, so
     *       {@code JdbcCore.columns} reads that schema's table.</li>
     * </ul>
     */
    static TableInfo target(DbEngine engine, String parsedName, TableOrigin origin,
            List<TableInfo> containers) {
        return target(engine, parsedName, origin, containers, false);
    }

    /**
     * The same, told how a MySQL or MariaDB server compares names.
     *
     * @param exactNames whether two tables, or two databases, can differ
     *                   by letter case alone
     *                   ({@link DbBackend#tableNamesAreExact()}). With
     *                   {@code acct}, {@code ACCT} and {@code Acct} in one
     *                   database the first of them in the list was taken
     *                   for whichever the grid showed, and the wrong
     *                   table's key was read (third review of 3.14)
     */
    static TableInfo target(DbEngine engine, String parsedName, TableOrigin origin,
            List<TableInfo> containers, boolean exactNames) {
        if (engine == DbEngine.SQLITE) {
            return resolve(parsedName, containers);
        }
        String name = parsedName.substring(parsedName.lastIndexOf('.') + 1);
        if (origin == null || !origin.table().equalsIgnoreCase(name)) {
            return null;
        }
        if (engine == DbEngine.POSTGRES) {
            if (origin.schema().isBlank()) {
                return null;
            }
            for (TableInfo container : containers) {
                if (container.name().equals(origin.table()) && origin.schema().equals(container.schema())) {
                    return container;
                }
            }
            return new TableInfo(origin.catalog(), origin.schema(), origin.table(), "TABLE");
        }
        if (origin.catalog().isBlank()) {
            return null;
        }
        TableInfo found = null;
        for (TableInfo container : containers) {
            if (Names.sameTable(exactNames, container.name(), origin.table())
                    && Names.sameTable(exactNames, origin.catalog(), container.catalog())
                    && (found == null || (container.isTemporary() && !found.isTemporary()))) {
                found = container;
            }
        }
        return found != null ? found : new TableInfo(origin.catalog(), "", origin.table(), "TABLE");
    }

    /**
     * SQLite's lookup, where the driver reports no schema and the name as
     * written is all there is: the parsed reference resolved against the
     * connection's known containers (name, and schema when the reference
     * is qualified, both case-insensitively), which recovers the real
     * type. When the containers don't know it (cache cold, an attached
     * database) a lookup key is synthesized that keeps the schema as
     * written; {@code JdbcCore.columns} reads that schema's own table.
     * The server engines do not come here: see {@link #target}.
     */
    static TableInfo resolve(String parsedName, List<TableInfo> containers) {
        int dot = parsedName.lastIndexOf('.');
        String schema = dot < 0 ? "" : parsedName.substring(0, dot);
        String name = dot < 0 ? parsedName : parsedName.substring(dot + 1);
        for (TableInfo container : containers) {
            if (container.name().equalsIgnoreCase(name)
                    && (schema.isEmpty() || schema.equalsIgnoreCase(container.schema()))) {
                return container;
            }
        }
        return new TableInfo("", schema, name, "TABLE");
    }
}
