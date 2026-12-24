package org.nmox.studio.dbstudio.engine;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.dbstudio.model.ColumnInfo;
import org.nmox.studio.dbstudio.model.TableInfo;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins the extraction seam directly: JdbcCore working on a plain
 * {@code java.sql.Connection} it did not open — exactly the shape
 * {@link ServicesBackend} hands it (a connection owned by someone
 * else). The full behavioral surface stays pinned by
 * {@link DbClientSqliteTest}, which now exercises the same code through
 * DbClient.
 */
class JdbcCoreTest {

    @Test
    @DisplayName("Script, tables and columns all work on a borrowed Connection")
    void coreWorksOnABorrowedConnection(@TempDir Path dir) throws SQLException {
        try (Connection borrowed = DriverManager.getConnection(
                "jdbc:sqlite:" + dir.resolve("core.db"))) {
            JdbcCore.CancelHook hook = new JdbcCore.CancelHook();
            hook.cancel(); // idle cancel is a harmless no-op

            List<QueryResult> results = JdbcCore.runStatements(borrowed,
                    SqlSplitter.split("""
                            CREATE TABLE books (id INTEGER PRIMARY KEY, title TEXT NOT NULL);
                            INSERT INTO books (title) VALUES ('dune');
                            INSERT INTO no_such_table VALUES (1);
                            SELECT id, title FROM books;
                            """), 10, hook);

            assertThat(results).hasSize(4);
            assertThat(results.get(0).error()).isNull();
            assertThat(results.get(1).updateCount()).isEqualTo(1);
            assertThat(results.get(2).isError()).as("error-and-continue").isTrue();
            QueryResult select = results.get(3);
            assertThat(select.columnNames()).containsExactly("id", "title");
            assertThat(select.rows()).containsExactly(List.of("1", "dune"));

            List<TableInfo> tables = JdbcCore.listTables(borrowed, null, null, "borrowed");
            assertThat(tables).extracting(TableInfo::name).contains("books");

            TableInfo books = tables.stream()
                    .filter(t -> t.name().equals("books")).findFirst().orElseThrow();
            List<ColumnInfo> columns = JdbcCore.columns(borrowed, books);
            assertThat(columns).extracting(ColumnInfo::name).containsExactly("id", "title");
            assertThat(columns.get(0).primaryKey()).isTrue();
            assertThat(columns.get(1).nullable()).isFalse();

            // JdbcCore never closed the connection it was lent
            assertThat(borrowed.isClosed()).isFalse();
        }
    }

    @Test
    @DisplayName("the table's storage engine is read from the line that closes the column list, not from a comment or a partition")
    void theDdlNamesTheTablesEngine() {
        // as MariaDB 11.8 and MySQL 8.4 print SHOW CREATE TABLE
        assertThat(JdbcCore.ddlEngine("CREATE TABLE `m` (\n  `id` int(11) DEFAULT NULL,\n  `v` varchar(10) DEFAULT NULL\n"
                + ") ENGINE=MyISAM DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci")).isEqualTo("MyISAM");
        assertThat(JdbcCore.ddlEngine("CREATE TEMPORARY TABLE `scratch` (\n  `id` int NOT NULL,\n  PRIMARY KEY (`id`)\n"
                + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci")).isEqualTo("InnoDB");
        assertThat(JdbcCore.ddlEngine("CREATE TABLE `c` (\n"
                + "  `note` text DEFAULT NULL COMMENT ') ENGINE=MyISAM'\n"
                + ") ENGINE=Aria AUTO_INCREMENT=7 DEFAULT CHARSET=latin1 COMMENT='ENGINE=InnoDB'"))
                .as("a comment that quotes an engine is not the table's").isEqualTo("Aria");
        assertThat(JdbcCore.ddlEngine("CREATE TABLE `p` (\n  `id` int(11) NOT NULL\n"
                + ") ENGINE=MEMORY DEFAULT CHARSET=latin1\n"
                + " PARTITION BY RANGE (`id`)\n(PARTITION `p0` VALUES LESS THAN (10) ENGINE = InnoDB,\n"
                + " PARTITION `p1` VALUES LESS THAN MAXVALUE ENGINE = InnoDB)"))
                .as("the table's own line, not a partition's").isEqualTo("MEMORY");
        assertThat(JdbcCore.ddlEngine("CREATE VIEW `v` AS select 1 AS `one`")).isNull();
        assertThat(JdbcCore.ddlEngine(null)).isNull();
    }

    @Test
    @DisplayName("on a database that is not MySQL, the questions only MySQL answers come back as \"would not say\", never as a throw")
    void theMySqlQuestionsAreQuietElsewhere(@TempDir Path dir) throws SQLException {
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + dir.resolve("quiet.db"))) {
            assertThat(JdbcCore.engineWithoutTransactions(c, new TableInfo("", "", "t", "TABLE"))).isNull();
            assertThat(JdbcCore.incompleteRollback(c)).isNull();
            assertThat(c.getAutoCommit()).isTrue();
        }
    }

    /**
     * A SQLite connection that answers MySQL's two questions about a
     * table's engine the way both servers document them, and records the
     * SQL it was asked. It holds the shape of the asking (which column of
     * {@code SHOW CREATE TABLE}, how the name is quoted, what "NO" means);
     * {@code MySqlFamilyLive.aTableWithoutTransactionsIsNotCalledUnchanged}
     * asks real servers.
     */
    static Connection answeringAsMySql(Connection sqlite, String ddl, String transactions, List<String> asked) {
        java.lang.reflect.InvocationHandler handler = (proxy, method, args) -> {
            if (method.getName().equals("createStatement")) {
                java.sql.Statement real = sqlite.createStatement();
                return java.lang.reflect.Proxy.newProxyInstance(JdbcCoreTest.class.getClassLoader(),
                        new Class<?>[]{java.sql.Statement.class}, (p, m, a) -> {
                            // only the DDL question is answered here: every other one
                            // (@@autocommit, sql_mode …) goes to SQLite, which has no answer
                            if (m.getName().equals("executeQuery") && ((String) a[0]).startsWith("SHOW CREATE TABLE")) {
                                asked.add((String) a[0]);
                                java.sql.PreparedStatement shown = sqlite.prepareStatement("SELECT 'the table', ?");
                                shown.setString(1, ddl);
                                return shown.executeQuery();
                            }
                            return JdbcApplyTest.invoke(real, m, a);
                        });
            }
            if (method.getName().equals("prepareStatement")) {
                asked.add((String) args[0]);
                return sqlite.prepareStatement(
                        "SELECT CASE ? WHEN 'MyISAM' THEN '" + transactions + "' ELSE 'YES' END");
            }
            return JdbcApplyTest.invoke(sqlite, method, args);
        };
        return (Connection) java.lang.reflect.Proxy.newProxyInstance(JdbcCoreTest.class.getClassLoader(),
                new Class<?>[]{Connection.class}, handler);
    }

    @Test
    @DisplayName("a table is without transactions when the server's engine list says NO for the engine its DDL names, and only then")
    void theServerSaysWhichEnginesHaveNoTransactions(@TempDir Path dir) throws SQLException {
        String myisam = "CREATE TABLE `flat` (\n  `id` int(11) DEFAULT NULL\n) ENGINE=MyISAM DEFAULT CHARSET=utf8mb4";
        String innodb = "CREATE TABLE `flat` (\n  `id` int(11) DEFAULT NULL\n) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4";
        TableInfo flat = new TableInfo("nmox_live", "", "fl`at", "TABLE");
        try (Connection sqlite = DriverManager.getConnection("jdbc:sqlite:" + dir.resolve("engines.db"))) {
            List<String> asked = new java.util.ArrayList<>();

            assertThat(JdbcCore.engineWithoutTransactions(answeringAsMySql(sqlite, myisam, "NO", asked), flat))
                    .isEqualTo("MyISAM");
            assertThat(asked).as("the table is named with its database, quoted, and the engine is a parameter")
                    .containsExactly("SHOW CREATE TABLE `nmox_live`.`fl``at`",
                            "SELECT TRANSACTIONS FROM information_schema.ENGINES WHERE ENGINE = ?");

            assertThat(JdbcCore.engineWithoutTransactions(answeringAsMySql(sqlite, innodb, "NO", asked), flat))
                    .as("the engine the DDL names is the one asked about").isNull();
            assertThat(JdbcCore.engineWithoutTransactions(answeringAsMySql(sqlite, myisam, "YES", asked), flat))
                    .as("the server's word decides, not the engine's name").isNull();
            assertThat(JdbcCore.engineWithoutTransactions(answeringAsMySql(sqlite, myisam, " no ", asked), flat))
                    .isEqualTo("MyISAM");
            assertThat(JdbcCore.engineWithoutTransactions(answeringAsMySql(sqlite, "CREATE VIEW `v` AS select 1", "NO",
                    asked), flat)).isNull();
        }
    }

    /**
     * A connection that answers the questions Apply asks a MySQL or MariaDB
     * SERVER the way each was measured to on 2026-12-23: MariaDB 11.8 has
     * {@code @@in_transaction}; MySQL 8.4 answers it with error 1193, and
     * says the same thing by refusing {@code SET TRANSACTION} with 1568.
     *
     * @param inTransaction    what {@code SELECT @@in_transaction} answers, or
     *                         null for MySQL's "unknown system variable"
     * @param isolation        what {@code SELECT @@transaction_isolation} answers
     * @param setTransaction   the error code {@code SET TRANSACTION} is refused
     *                         with, or 0 when it is accepted
     */
    static Connection answeringItsStanding(Connection sqlite, String autocommit, String inTransaction,
            String isolation, int setTransaction, List<String> asked) {
        return JdbcApplyTest.faulty(sqlite, new JdbcApplyTest.Fault() {
            @Override
            public Object statement(java.lang.reflect.Method method, Object[] args) throws SQLException {
                if (!method.getName().equals("executeQuery") && !method.getName().equals("execute")) {
                    return PASS;
                }
                String sql = (String) args[0];
                asked.add(sql);
                if (sql.equals("SELECT @@autocommit") && autocommit != null) {
                    return one(autocommit);
                }
                if (sql.equals("SELECT @@in_transaction")) {
                    if (inTransaction == null) {
                        throw new SQLException("Unknown system variable 'in_transaction'", "HY000", 1193);
                    }
                    return one(inTransaction);
                }
                if (sql.equals("SELECT @@transaction_isolation") && isolation != null) {
                    return one(isolation);
                }
                if (sql.startsWith("SET TRANSACTION ISOLATION LEVEL ")) {
                    if (setTransaction != 0) {
                        throw new SQLException("refused", "25001", setTransaction);
                    }
                    return Boolean.FALSE;
                }
                return PASS; // SQLite's own answer: it has none of these
            }

            private java.sql.ResultSet one(String value) throws SQLException {
                java.sql.PreparedStatement ps = sqlite.prepareStatement("SELECT ?");
                ps.setString(1, value);
                return ps.executeQuery();
            }
        });
    }

    @Test
    @DisplayName("a MariaDB server is asked @@in_transaction and believed; a server without the variable is asked by SET TRANSACTION, at the level it already has")
    void theServerSaysWhetherItIsInATransaction(@TempDir Path dir) throws SQLException {
        try (Connection sqlite = DriverManager.getConnection("jdbc:sqlite:" + dir.resolve("standing.db"))) {
            List<String> asked = new java.util.ArrayList<>();

            // MariaDB's shape
            assertThat(JdbcCore.mySqlInTransaction(answeringItsStanding(sqlite, "1", "1", null, 0, asked)))
                    .isEqualTo(Answer.YES);
            assertThat(JdbcCore.mySqlInTransaction(answeringItsStanding(sqlite, "1", "0", null, 0, asked)))
                    .isEqualTo(Answer.NO);
            assertThat(asked).as("and nothing else is sent to a server that answers")
                    .containsExactly("SELECT @@in_transaction", "SELECT @@in_transaction");

            // MySQL's shape: 1193, then the statement that is refused only inside a transaction
            asked.clear();
            assertThat(JdbcCore.mySqlInTransaction(answeringItsStanding(sqlite, "1", null, "REPEATABLE-READ", 1568, asked)))
                    .as("1568: transaction characteristics can't be changed while a transaction is in progress")
                    .isEqualTo(Answer.YES);
            assertThat(asked).containsExactly("SELECT @@in_transaction", "SELECT @@transaction_isolation",
                    "SET TRANSACTION ISOLATION LEVEL REPEATABLE READ");
            assertThat(JdbcCore.mySqlInTransaction(answeringItsStanding(sqlite, "1", null, "REPEATABLE-READ", 0, asked)))
                    .as("accepted: outside a transaction").isEqualTo(Answer.NO);
            assertThat(JdbcCore.mySqlInTransaction(answeringItsStanding(sqlite, "1", null, "REPEATABLE-READ", 1227, asked)))
                    .as("refused for another reason is no answer, not a yes").isEqualTo(Answer.UNKNOWN);

            // the level asked for is always the one the session has, so an accepted one changes nothing
            for (String[] level : new String[][]{
                    {"READ-UNCOMMITTED", "READ UNCOMMITTED"}, {"READ-COMMITTED", "READ COMMITTED"},
                    {"repeatable-read ", "REPEATABLE READ"}, {"SERIALIZABLE", "SERIALIZABLE"}}) {
                asked.clear();
                assertThat(JdbcCore.mySqlInTransaction(answeringItsStanding(sqlite, "1", null, level[0], 0, asked)))
                        .isEqualTo(Answer.NO);
                assertThat(asked.get(2)).isEqualTo("SET TRANSACTION ISOLATION LEVEL " + level[1]);
            }
            asked.clear();
            assertThat(JdbcCore.mySqlInTransaction(answeringItsStanding(sqlite, "1", null, "SNAPSHOT", 0, asked)))
                    .as("a level this build does not know is never guessed at: nothing is SET")
                    .isEqualTo(Answer.UNKNOWN);
            assertThat(asked).containsExactly("SELECT @@in_transaction", "SELECT @@transaction_isolation");

            // a server that has neither answer (SQLite here: error 1, not 1193)
            assertThat(JdbcCore.mySqlInTransaction(sqlite)).isEqualTo(Answer.UNKNOWN);
            assertThat(JdbcCore.mySqlInTransaction(answeringItsStanding(sqlite, "1", null, null, 0, asked)))
                    .isEqualTo(Answer.UNKNOWN);
        }
    }

    @Test
    @DisplayName("the server's own autocommit is read, not the driver's flag; a server that will not say is no answer")
    void theServerSaysWhetherAutocommitIsOn(@TempDir Path dir) throws SQLException {
        try (Connection sqlite = DriverManager.getConnection("jdbc:sqlite:" + dir.resolve("standing.db"))) {
            List<String> asked = new java.util.ArrayList<>();
            Connection off = answeringItsStanding(sqlite, "0", "0", null, 0, asked);

            assertThat(off.getAutoCommit()).as("the driver's flag still says on: nobody told it").isTrue();
            assertThat(JdbcCore.mySqlAutocommit(off)).isEqualTo(Answer.NO);
            assertThat(JdbcCore.mySqlAutocommit(answeringItsStanding(sqlite, "1", "0", null, 0, asked)))
                    .isEqualTo(Answer.YES);
            assertThat(JdbcCore.mySqlAutocommit(sqlite)).isEqualTo(Answer.UNKNOWN);

            // and that is what Apply's refusal is decided by
            assertThat(JdbcApply.Probe.MYSQL_FAMILY.standing(off)).isEqualTo(JdbcApply.Standing.AUTOCOMMIT_OFF);
            assertThat(JdbcApply.Probe.MYSQL_FAMILY.standing(answeringItsStanding(sqlite, "1", "1", null, 0, asked)))
                    .isEqualTo(JdbcApply.Standing.IN_TRANSACTION);
            assertThat(JdbcApply.Probe.MYSQL_FAMILY.standing(
                    answeringItsStanding(sqlite, "1", null, "REPEATABLE-READ", 1568, asked)))
                    .as("MySQL's shape, on a driver that says nothing").isEqualTo(JdbcApply.Standing.IN_TRANSACTION);
            assertThat(JdbcApply.Probe.MYSQL_FAMILY.standing(answeringItsStanding(sqlite, "1", "0", null, 0, asked)))
                    .isEqualTo(JdbcApply.Standing.CLEAR);
            assertThat(JdbcApply.Probe.MYSQL_FAMILY.standing(
                    DriverTransactionStateTest.mariaShaped(sqlite, 3)))
                    .as("a server that says nothing, and a driver that does: the second opinion counts")
                    .isEqualTo(JdbcApply.Standing.IN_TRANSACTION);
            assertThat(JdbcApply.Probe.MYSQL_FAMILY.standing(sqlite))
                    .as("nobody answered anything: that is not a clear standing")
                    .isEqualTo(JdbcApply.Standing.UNKNOWN);
        }
    }

    @Test
    @DisplayName("sql_mode is read as a list of whole modes; PostgreSQL's setting is read as on, off, or no answer")
    void theSessionsReadingOfQuotesIsRead(@TempDir Path dir) throws SQLException {
        assertThat(JdbcCore.hasMode("STRICT_TRANS_TABLES,NO_BACKSLASH_ESCAPES", "NO_BACKSLASH_ESCAPES")).isTrue();
        assertThat(JdbcCore.hasMode("strict_trans_tables, no_backslash_escapes ", "NO_BACKSLASH_ESCAPES")).isTrue();
        assertThat(JdbcCore.hasMode("STRICT_TRANS_TABLES,ANSI_QUOTES", "NO_BACKSLASH_ESCAPES")).isFalse();
        assertThat(JdbcCore.hasMode("", "ANSI_QUOTES")).isFalse();
        assertThat(JdbcCore.hasMode("XNO_BACKSLASH_ESCAPES,ANSI_QUOTESX", "ANSI_QUOTES"))
                .as("a mode is a whole word of the list").isFalse();

        try (Connection sqlite = DriverManager.getConnection("jdbc:sqlite:" + dir.resolve("mode.db"))) {
            assertThat(JdbcCore.sqlMode(sqlite)).as("a session that has no sql_mode").isNull();
            assertThat(JdbcCore.standardConformingStrings(sqlite)).isEqualTo(Answer.UNKNOWN);
            assertThat(JdbcCore.alive(sqlite)).isTrue();
            assertThat(JdbcCore.countsChangedRowsOnly(sqlite)).isFalse();

            java.util.function.Function<String, Connection> says = answer ->
                    JdbcApplyTest.faulty(sqlite, new JdbcApplyTest.Fault() {
                        @Override
                        public Object statement(java.lang.reflect.Method method, Object[] args) throws SQLException {
                            if (!method.getName().equals("executeQuery")) {
                                return PASS;
                            }
                            java.sql.PreparedStatement ps = sqlite.prepareStatement("SELECT ?");
                            ps.setString(1, answer);
                            return ps.executeQuery();
                        }
                    });
            assertThat(JdbcCore.standardConformingStrings(says.apply("on"))).isEqualTo(Answer.YES);
            assertThat(JdbcCore.standardConformingStrings(says.apply("off"))).isEqualTo(Answer.NO);
            assertThat(JdbcCore.standardConformingStrings(says.apply("maybe"))).isEqualTo(Answer.UNKNOWN);
            assertThat(JdbcCore.sqlMode(says.apply("ANSI_QUOTES"))).isEqualTo("ANSI_QUOTES");

            // what the two probes make of those answers
            assertThat(JdbcApply.Probe.POSTGRES.literals(says.apply("off")))
                    .isEqualTo(new JdbcApply.Literals(true, Boolean.TRUE, List.of(OneUpdate.Reading.postgres(false))));
            assertThat(JdbcApply.Probe.POSTGRES.literals(sqlite))
                    .as("unread: both readings, and the caller is told nothing answered")
                    .isEqualTo(new JdbcApply.Literals(false, Boolean.TRUE,
                            List.of(OneUpdate.Reading.postgres(true), OneUpdate.Reading.postgres(false))));
            assertThat(JdbcApply.Probe.MYSQL_FAMILY.literals(says.apply("NO_BACKSLASH_ESCAPES,ANSI_QUOTES")))
                    .isEqualTo(new JdbcApply.Literals(true, Boolean.FALSE, List.of(OneUpdate.Reading.mySql(false, true))));
            assertThat(JdbcApply.Probe.MYSQL_FAMILY.literals(says.apply("STRICT_TRANS_TABLES")))
                    .isEqualTo(new JdbcApply.Literals(true, Boolean.TRUE, List.of(OneUpdate.Reading.mySql(true, false))));
            JdbcApply.Literals unread = JdbcApply.Probe.MYSQL_FAMILY.literals(sqlite);
            assertThat(unread.answered()).isFalse();
            assertThat(unread.backslashEscapes()).as("not TRUE and not FALSE: unread").isNull();
            assertThat(unread.readings()).hasSize(4);
        }
    }

    @Test
    @DisplayName("a statement of an Apply is where Cancel can reach it while it runs, and not after")
    void anEditIsParkedForCancelWhileItRuns(@TempDir Path dir) throws SQLException {
        // without this, three live tests time out (a statement waiting on a lock never hears
        // the Cancel); here the same wire is held without a server
        try (Connection sqlite = DriverManager.getConnection("jdbc:sqlite:" + dir.resolve("park.db"))) {
            try (java.sql.Statement st = sqlite.createStatement()) {
                st.execute("CREATE TABLE t (id INTEGER, body TEXT)");
                st.execute("INSERT INTO t VALUES (1, 'one')");
            }
            JdbcCore.CancelHook hook = new JdbcCore.CancelHook();
            List<String> cancelled = new java.util.ArrayList<>();
            Connection c = JdbcApplyTest.faulty(sqlite, new JdbcApplyTest.Fault() {
                @Override
                public Object statement(java.lang.reflect.Method method, Object[] args) {
                    if (method.getName().equals("execute")) {
                        hook.cancel(); // Cancel pressed while the statement is with the driver
                    }
                    if (method.getName().equals("cancel")) {
                        cancelled.add("cancel");
                        return null;
                    }
                    return PASS;
                }
            });

            JdbcCore.EditRun ran = JdbcCore.executeEdit(c, "UPDATE t SET body = 'edited' WHERE id = 1", hook);

            assertThat(cancelled).as("the running statement heard the Cancel").containsExactly("cancel");
            assertThat(hook.cancelRequested()).isTrue();
            assertThat(ran.count()).isEqualTo(1);
            hook.cancel();
            assertThat(cancelled).as("and a later Cancel finds nothing in flight").hasSize(1);
        }
    }

    @Test
    @DisplayName("a connection that counts only changed rows is known by its URL, and a closed or silent one is not alive")
    void theConnectionsOwnFactsAreRead(@TempDir Path dir) throws SQLException {
        try (Connection sqlite = DriverManager.getConnection("jdbc:sqlite:" + dir.resolve("facts.db"))) {
            java.util.function.Function<String, Connection> at = url ->
                    JdbcApplyTest.faulty(sqlite, new JdbcApplyTest.Fault() {
                        @Override
                        public Object connection(java.lang.reflect.Method method, Object[] args) {
                            if (method.getName().equals("getMetaData")) {
                                return java.lang.reflect.Proxy.newProxyInstance(JdbcCoreTest.class.getClassLoader(),
                                        new Class<?>[]{java.sql.DatabaseMetaData.class}, (p, m, a) ->
                                                m.getName().equals("getURL") ? url : null);
                            }
                            return PASS;
                        }
                    });
            assertThat(JdbcCore.countsChangedRowsOnly(at.apply("jdbc:mariadb://h:3306/db?useAffectedRows=true"))).isTrue();
            assertThat(JdbcCore.countsChangedRowsOnly(at.apply("jdbc:mysql://h/db?a=b&USEAFFECTEDROWS=TRUE"))).isTrue();
            assertThat(JdbcCore.countsChangedRowsOnly(at.apply("jdbc:mariadb://h:3306/db?useAffectedRows=false"))).isFalse();
            assertThat(JdbcCore.countsChangedRowsOnly(at.apply("jdbc:mariadb://h:3306/db"))).isFalse();
            assertThat(JdbcCore.countsChangedRowsOnly(at.apply(null))).isFalse();

            Connection silent = JdbcApplyTest.faulty(sqlite, new JdbcApplyTest.Fault() {
                @Override
                public Object connection(java.lang.reflect.Method method, Object[] args) {
                    return method.getName().equals("isValid") ? Boolean.FALSE : PASS;
                }
            });
            assertThat(JdbcCore.alive(silent)).isFalse();
            Connection closed = DriverManager.getConnection("jdbc:sqlite:" + dir.resolve("closed.db"));
            closed.close();
            assertThat(JdbcCore.alive(closed)).isFalse();
        }
    }

    @Test
    @DisplayName("after a rollback, the server's warning 1196 is read wherever it sits in the chain, and no other warning is taken for it")
    void theIncompleteRollbackWarningIsRead(@TempDir Path dir) throws SQLException {
        java.sql.SQLWarning other = new java.sql.SQLWarning("Truncated incorrect DOUBLE value", "22007", 1292);
        java.sql.SQLWarning notRolledBack = new java.sql.SQLWarning(
                "Some non-transactional changed tables couldn't be rolled back", "HY000", 1196);
        try (Connection sqlite = DriverManager.getConnection("jdbc:sqlite:" + dir.resolve("warn.db"))) {
            java.util.function.Function<java.sql.SQLWarning, Connection> warning = w ->
                    JdbcApplyTest.faulty(sqlite, new JdbcApplyTest.Fault() {
                        @Override
                        public Object connection(java.lang.reflect.Method method, Object[] args) {
                            return method.getName().equals("getWarnings") ? w : PASS;
                        }
                    });

            assertThat(JdbcCore.incompleteRollback(warning.apply(null))).isNull();
            assertThat(JdbcCore.incompleteRollback(warning.apply(other))).as("another warning is not this one").isNull();
            assertThat(JdbcCore.incompleteRollback(warning.apply(notRolledBack)))
                    .isEqualTo("Some non-transactional changed tables couldn't be rolled back");
            other.setNextWarning(notRolledBack);
            assertThat(JdbcCore.incompleteRollback(warning.apply(other))).as("second in the chain")
                    .isEqualTo("Some non-transactional changed tables couldn't be rolled back");
        }
    }

    @Test
    @DisplayName("A huge cell is truncated with an honest marker — never fully materialized (ledger 54 M4)")
    void oversizedCellIsCapped(@TempDir Path dir) throws SQLException {
        try (Connection c = DriverManager.getConnection(
                "jdbc:sqlite:" + dir.resolve("big.db"))) {
            JdbcCore.CancelHook hook = new JdbcCore.CancelHook();
            int huge = JdbcCore.MAX_CELL_CHARS * 3;
            JdbcCore.runStatements(c,
                    SqlSplitter.split("CREATE TABLE big (id INTEGER, blobtext TEXT);"),
                    10, hook);
            // one row whose text cell is 3x the ceiling
            try (var st = c.prepareStatement("INSERT INTO big VALUES (1, ?)")) {
                st.setString(1, "z".repeat(huge));
                st.executeUpdate();
            }
            QueryResult r = JdbcCore.runStatements(c,
                    SqlSplitter.split("SELECT blobtext FROM big;"), 10, hook).get(0);
            String cell = r.rows().get(0).get(0);
            assertThat(cell)
                    .hasSizeLessThan(huge)
                    .startsWith("zzz")
                    .contains("truncated");
            assertThat(cell).hasSizeLessThanOrEqualTo(
                    JdbcCore.MAX_CELL_CHARS + 40); // prefix + short marker
        }
    }
}
