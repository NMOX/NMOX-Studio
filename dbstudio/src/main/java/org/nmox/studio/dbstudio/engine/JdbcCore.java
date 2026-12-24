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
import org.nmox.studio.dbstudio.model.ColumnInfo;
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
    "JdbcCore_binaryCell=[{0,number,0} bytes]"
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

        private volatile Statement inFlight;

        /**
         * True from a {@link #cancel()} until the next {@link #arm()}.
         * Apply runs several statements inside one transaction, and a
         * Cancel that lands between two of them finds nothing in flight;
         * this is how it still stops the ones that have not run (3.14).
         */
        private volatile boolean cancelRequested;

        /** Forgets an earlier Cancel: called by {@link JdbcApply} as an Apply starts. */
        void arm() {
            cancelRequested = false;
        }

        /** Whether Cancel was pressed since {@link #arm()}. */
        boolean cancelRequested() {
            return cancelRequested;
        }

        /**
         * Cancels the statement currently executing, if any; a no-op
         * otherwise. Deliberately lock-free so it can fire while the
         * backend's monitor is held by the running script.
         */
        void cancel() {
            cancelRequested = true;
            Statement running = inFlight;
            if (running != null) {
                try {
                    running.cancel();
                } catch (SQLException e) {
                    LOG.log(Level.FINE, "cancel failed", e);
                }
            }
        }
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
     * is in no catalog. Any refusal reads as "no".
     */
    private static boolean isTemporaryNow(Connection connection, TableInfo table) {
        return isTemporaryDdl(showCreateTable(connection, table));
    }

    /** The server's own DDL for a MySQL or MariaDB table; null when it would not say. */
    private static String showCreateTable(Connection connection, TableInfo table) {
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SHOW CREATE TABLE " + mySqlName(table))) {
            return rs.next() && rs.getMetaData().getColumnCount() >= 2 ? rs.getString(2) : null;
        } catch (SQLException | RuntimeException e) {
            LOG.log(Level.FINE, "SHOW CREATE TABLE refused for " + table.name(), e);
            return null;
        }
    }

    /** True for the DDL both servers print for a temporary table. */
    static boolean isTemporaryDdl(String ddl) {
        return ddl != null && ddl.stripLeading().toUpperCase(Locale.ROOT).startsWith("CREATE TEMPORARY TABLE");
    }

    /** The table options line of the DDL both servers print: {@code ) ENGINE=InnoDB DEFAULT CHARSET=…}. */
    private static final java.util.regex.Pattern DDL_ENGINE = java.util.regex.Pattern.compile(
            "^\\)\\s*ENGINE\\s*=\\s*([A-Za-z0-9_]{1,64})", java.util.regex.Pattern.MULTILINE);

    /**
     * The storage engine a MySQL or MariaDB table's DDL names, or null
     * when it names none. Only the line that closes the column list is
     * read, so {@code ENGINE=} inside a column's comment, or the
     * per-partition {@code ENGINE = …} both servers print further down,
     * is not taken for the table's.
     */
    static String ddlEngine(String ddl) {
        if (ddl == null) {
            return null;
        }
        java.util.regex.Matcher m = DDL_ENGINE.matcher(ddl);
        return m.find() ? m.group(1) : null;
    }

    /**
     * The name of the table's storage engine when the SERVER says that
     * engine has no transactions (MyISAM, MEMORY, Aria, CSV, ARCHIVE …),
     * else null: the engine is transactional, or the server would not say.
     * A rollback does nothing to such a table, so Apply cannot promise
     * that a refused statement changed nothing ({@link JdbcApply}).
     *
     * <p>The engine comes from the DDL {@link #isTemporaryNow} already
     * reads, because a temporary table is in no catalog; whether it has
     * transactions comes from {@code information_schema.ENGINES}, which
     * both servers answer for every account. Two round trips, of MySQL
     * and MariaDB only. Ran green on 2026-12-23 against MariaDB 11.8 and
     * MySQL 8.4 ({@code MySqlFamilyLive}): MyISAM, MEMORY and CSV are
     * named on both, Aria on MariaDB and ARCHIVE on MySQL (each server has
     * only one of those two), InnoDB is not, and an {@code ENGINE=} after
     * a line break inside a column or table comment is not taken for the
     * table's: both servers print that line break as {@code \n}.
     */
    static String engineWithoutTransactions(Connection connection, TableInfo table) {
        TableEngine engine = tableEngine(connection, table);
        return engine != null && !engine.transactional() ? engine.name() : null;
    }

    /** A MySQL or MariaDB table's storage engine, and what the server says of it. */
    record TableEngine(String name, boolean transactional) {
    }

    /**
     * The table's storage engine and whether the server says it has
     * transactions; null when the DDL names no engine (a view), or the
     * server would not say, or says neither YES nor NO.
     */
    static TableEngine tableEngine(Connection connection, TableInfo table) {
        String engine = ddlEngine(showCreateTable(connection, table));
        if (engine == null) {
            return null;
        }
        try (java.sql.PreparedStatement ps = connection.prepareStatement(
                "SELECT TRANSACTIONS FROM information_schema.ENGINES WHERE ENGINE = ?")) {
            ps.setString(1, engine);
            try (ResultSet rs = ps.executeQuery()) {
                String says = rs.next() ? nz(rs.getString(1)).trim() : "";
                if ("YES".equalsIgnoreCase(says)) {
                    return new TableEngine(engine, true);
                }
                return "NO".equalsIgnoreCase(says) ? new TableEngine(engine, false) : null;
            }
        } catch (SQLException | RuntimeException e) {
            LOG.log(Level.FINE, "information_schema.ENGINES was not readable", e);
            return null;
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
            return rs.next() ? Answer.of(rs.getInt(1) != 0) : Answer.UNKNOWN;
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
            return rs.next() ? Answer.of(rs.getInt(1) != 0) : Answer.UNKNOWN;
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
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SELECT @@transaction_isolation")) {
            level = rs.next() ? nz(rs.getString(1)).trim().toUpperCase(Locale.ROOT) : "";
        } catch (SQLException | RuntimeException e) {
            LOG.log(Level.FINE, "@@transaction_isolation was not readable", e);
            return null;
        }
        return switch (level) {
            case "READ-UNCOMMITTED" -> "SET TRANSACTION ISOLATION LEVEL READ UNCOMMITTED";
            case "READ-COMMITTED" -> "SET TRANSACTION ISOLATION LEVEL READ COMMITTED";
            case "REPEATABLE-READ" -> "SET TRANSACTION ISOLATION LEVEL REPEATABLE READ";
            case "SERIALIZABLE" -> "SET TRANSACTION ISOLATION LEVEL SERIALIZABLE";
            default -> null;
        };
    }

    /**
     * A MySQL or MariaDB session's {@code sql_mode}, or null when the
     * server would not say.
     */
    static String sqlMode(Connection connection) {
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SELECT @@SESSION.sql_mode")) {
            return rs.next() ? nz(rs.getString(1)) : null;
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
     * The character set a session's server reads incoming statements in:
     * MySQL's and MariaDB's {@code @@character_set_client}, PostgreSQL's
     * {@code client_encoding}. Null when the server would not say.
     *
     * <p>The drivers send UTF-8. A session told otherwise reads other
     * characters out of the same bytes: measured on 2026-12-23 against
     * MariaDB 11.8 and MySQL 8.4 under {@code SET NAMES gbk}, a stored key
     * ending in a character whose second GBK byte is {@code 5C} was
     * written by the builder as text that is one literal in UTF-8, and
     * read by the server as a literal that ends early: the
     * {@code OR k=0x...} behind it ran, and another row was changed.
     */
    static String clientCharset(Connection connection, boolean mySqlFamily) {
        String ask = mySqlFamily ? "SELECT @@character_set_client" : "SHOW client_encoding";
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery(ask)) {
            return rs.next() ? blankToNull(nz(rs.getString(1)).trim()) : null;
        } catch (SQLException | RuntimeException e) {
            LOG.log(Level.FINE, "the client character set was not readable", e);
            return null;
        }
    }

    /** Whether statements written as UTF-8 are read as UTF-8 under this client character set. */
    static boolean readsUtf8(String clientCharset, boolean mySqlFamily) {
        if (clientCharset == null) {
            return false;
        }
        String set = clientCharset.toLowerCase(Locale.ROOT);
        return mySqlFamily ? set.equals("utf8mb4") || set.equals("utf8mb3") || set.equals("utf8")
                : set.equals("utf8") || set.equals("unicode");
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
                return rs.next() ? nz(rs.getString(1)) : "";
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
            hook.inFlight = st;
            if (st.execute(sql)) {
                return new EditRun(true, -1, false);
            }
            int count = st.getUpdateCount();
            boolean more = st.getMoreResults() || st.getUpdateCount() != -1;
            return new EditRun(false, count, more);
        } finally {
            hook.inFlight = null;
        }
    }

    /** The columns a query on the name sees, from {@code SHOW COLUMNS}. */
    private static List<ColumnInfo> showColumns(Connection connection, TableInfo table) {
        List<ColumnInfo> columns = new ArrayList<>();
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SHOW COLUMNS FROM " + mySqlName(table))) {
            while (rs.next() && columns.size() < MAX_COLUMNS) {
                columns.add(shownColumn(rs.getString("Field"), rs.getString("Type"),
                        rs.getString("Null"), rs.getString("Key")));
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
                    columns.add(new ColumnInfo(nz(rs.getString(1)),
                            nz(rs.getString(2)).toUpperCase(Locale.ROOT), 0,
                            rs.getInt(3) == 0, rs.getInt(4) > 0));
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
        for (int c = 1; c <= md.getColumnCount(); c++) {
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
                : new TableOrigin(origin.catalog(), origin.schema(), origin.table(), computed);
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
     */
    static List<QueryResult> runStatements(Connection connection, List<String> statements,
            int rowLimit, CancelHook hook) {
        List<QueryResult> results = new ArrayList<>();
        for (String statement : statements) {
            results.add(executeOne(connection, statement, rowLimit, hook));
        }
        return results;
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
            hook.inFlight = st;
            boolean producedResultSet = st.execute(statementSql);
            if (!producedResultSet) {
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
        } catch (SQLException e) {
            // the driver's words as they are: the TLS sentences belong to the
            // moment of connecting. Run through humanize, "no such table:
            // ssl_certificates" came back as a certificate that could not be
            // verified -- from a SQLite file (review of 3.9.0)
            return errorResult(statementSql, elapsedMs(start), message(e));
        } finally {
            hook.inFlight = null;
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
