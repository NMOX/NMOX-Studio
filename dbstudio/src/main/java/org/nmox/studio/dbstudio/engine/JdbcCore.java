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
         * Cancels the statement currently executing, if any; a no-op
         * otherwise. Deliberately lock-free so it can fire while the
         * backend's monitor is held by the running script.
         */
        void cancel() {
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
     * {@code LOCAL TEMPORARY} was measured too (MariaDB 11.8): the driver
     * lists a temporary table and then has no columns for it, so the tree
     * would have gained an entry that opens empty. It stays out, on
     * purpose (debt ledger 145).
     */
    private static final List<String> SHOWN_TYPES = List.of(
            "TABLE", "PARTITIONED TABLE", "VIRTUAL TABLE", "FOREIGN TABLE", "TEMPORARY TABLE",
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
            try (ResultSet rs = meta.getTables(catalog, schemaPattern, null,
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
     */
    static List<ColumnInfo> columns(Connection connection, TableInfo table) {
        List<ColumnInfo> columns = new ArrayList<>();
        String catalog = blankToNull(table.catalog());
        String schema = blankToNull(table.schema());
        try {
            DatabaseMetaData meta = connection.getMetaData();
            Set<String> pkNames = new HashSet<>();
            try (ResultSet rs = meta.getPrimaryKeys(catalog, schema, table.name())) {
                while (rs.next()) {
                    pkNames.add(rs.getString("COLUMN_NAME"));
                }
            }
            try (ResultSet rs = meta.getColumns(catalog, schema, table.name(), null)) {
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
        int type = rs.getMetaData().getColumnType(c);
        if (isCappableText(type)) {
            String capped = cappedText(rs, c);
            if (capped != null) {
                return capped;
            }
            // this driver does not serve this column through getClob (it is
            // free not to: LONGVARCHAR carries no such obligation). Nothing
            // was consumed, so getString below is still correct — just
            // unbounded until it returns, exactly as before this branch.
        }
        if (type == java.sql.Types.BLOB || type == java.sql.Types.LONGVARBINARY
                || type == java.sql.Types.VARBINARY || type == java.sql.Types.BINARY) {
            java.sql.Blob blob = rs.getBlob(c);
            if (blob == null) {
                return "NULL";
            }
            return Bundle.JdbcCore_binaryCell(blob.length()); // never stringify binary
        }
        String value = rs.getString(c);
        if (value == null) {
            return "NULL";
        }
        return value.length() > MAX_CELL_CHARS
                ? Bundle.JdbcCore_cellTruncated(
                        value.substring(0, MAX_CELL_CHARS), value.length())
                : value;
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
    private static String cappedText(ResultSet rs, int c) {
        java.sql.Clob clob;
        try {
            clob = rs.getClob(c);
        } catch (SQLException unsupported) {
            return null;
        }
        if (clob == null) {
            return "NULL"; // SQL NULL, per the getClob contract
        }
        try {
            long len = clob.length();
            String prefix = clob.getSubString(1, (int) Math.min(len, MAX_CELL_CHARS));
            return len > MAX_CELL_CHARS ? Bundle.JdbcCore_cellTruncated(prefix, len) : prefix;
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
                boolean truncated = false;
                while (rs.next()) {
                    if (rows.size() >= limit) {
                        truncated = true;
                        break;
                    }
                    List<String> row = new ArrayList<>(columnCount);
                    for (int c = 1; c <= columnCount; c++) {
                        row.add(cell(rs, c));
                    }
                    rows.add(row);
                }
                return new QueryResult(names, rows, rows.size(), -1,
                        truncated, elapsedMs(start), null, statementSql);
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
