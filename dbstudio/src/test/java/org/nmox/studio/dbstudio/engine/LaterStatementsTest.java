package org.nmox.studio.dbstudio.engine;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.nmox.studio.dbstudio.model.DbEngine;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Which statements leave the grids read before them editable, and what
 * becomes of the grids the others end. SQLite here; the servers' own
 * cases are in {@code MySqlFamilyLive} and {@code PostgresLiveTest}.
 */
class LaterStatementsTest {

    private static final Set<DbEngine> SQL = EnumSet.of(DbEngine.POSTGRES, DbEngine.MYSQL, DbEngine.MARIADB,
            DbEngine.SQLITE);

    private static void keep(DbEngine engine, String... statements) {
        for (String statement : statements) {
            assertThat(LaterStatements.keepNames(engine, statement)).as("%s: %s", engine, statement).isTrue();
        }
    }

    private static void end(DbEngine engine, String... statements) {
        for (String statement : statements) {
            assertThat(LaterStatements.keepNames(engine, statement)).as("%s: %s", engine, statement).isFalse();
        }
    }

    @Test
    @DisplayName("reading and writing rows, SHOW, EXPLAIN and BEGIN change no name, on every engine, behind comments and brackets too")
    void theStatementsThatChangeNoName() {
        for (DbEngine engine : SQL) {
            keep(engine, "SELECT * FROM t", "select 1", "(SELECT 1) UNION (SELECT 2)", "TABLE t", "VALUES (1)",
                    "WITH x AS (SELECT 1) SELECT * FROM x", "INSERT INTO t VALUES (1, 'a;b')", "UPDATE t SET a = 1",
                    "DELETE FROM t", "REPLACE INTO t VALUES (1)", "SHOW TABLES", "DESCRIBE t", "DESC t",
                    "EXPLAIN SELECT 1", "EXPLAIN ANALYZE SELECT 1", "EXPLAIN (ANALYZE, FORMAT JSON) SELECT 1",
                    "EXPLAIN QUERY PLAN SELECT 1", "EXPLAIN FORMAT=TREE SELECT 1", "EXPLAIN INSERT INTO t VALUES (1)",
                    "BEGIN", "BEGIN WORK", "BEGIN IMMEDIATE TRANSACTION", "START TRANSACTION", "START TRANSACTION READ ONLY",
                    "START TRANSACTION WITH CONSISTENT SNAPSHOT", "BEGIN ISOLATION LEVEL REPEATABLE READ, READ ONLY",
                    "-- DROP TABLE t\nSELECT 1", "/* DROP */ -- x\r\n /* y */ SELECT 1", "SELECT 1 /* DROP TABLE t */",
                    "SELECT 'DROP TABLE t'", "SELECT dropped, setting, use_by FROM t");
        }
    }

    @Test
    @DisplayName("whatever is not on the list ends the grids before it: DDL, SET, USE, ATTACH, CALL, and words nobody knows")
    void theRest() {
        for (DbEngine engine : SQL) {
            end(engine, "DROP TABLE t", "DROP TEMPORARY TABLE t", "CREATE TEMPORARY TABLE t (id int)",
                    "ALTER TABLE t RENAME TO u", "RENAME TABLE t TO u", "TRUNCATE t", "SET NAMES latin1",
                    "set intervalstyle = 'postgres'", "RESET ALL", "DISCARD ALL", "USE other", "ATTACH 'x.db' AS x",
                    "DETACH x", "PRAGMA case_sensitive_like = 1", "CALL p()", "DO $$ BEGIN END $$", "EXECUTE s",
                    "PREPARE s FROM 'x'", "SAVEPOINT a", "RELEASE a", "XA START 'x'", "LOCK TABLES t READ",
                    "BEGIN NOT ATOMIC DROP TABLE t", "START SLAVE", "FROBNICATE", "SELECTED 1", "select$ 1", "1", "",
                    null);
        }
        end(null, "SELECT 1");
    }

    @Test
    @DisplayName("a SELECT that makes a table, calls set_config or writes a catalog is not one of the harmless ones, nor is an EXPLAIN that runs one")
    void theOnesThatOnlyLookHarmless() {
        for (DbEngine engine : SQL) {
            end(engine, "SELECT * INTO TEMP t FROM u", "WITH x AS (SELECT 1) SELECT * INTO t FROM x",
                    "EXPLAIN ANALYZE SELECT 1 INTO t", "EXPLAIN ANALYZE CREATE TABLE t AS SELECT 1", "EXPLAIN ANALYZE EXECUTE s",
                    "SELECT set_config('search_path', 'x', false)", "SELECT 1 WHERE Set_Config('a', 'b', false) = ''",
                    "UPDATE pg_settings SET setting = 'x' WHERE name = 'search_path'",
                    "WITH a AS (UPDATE pg_settings SET setting = 'x' RETURNING 1) SELECT 1",
                    "DELETE FROM sqlite_schema", "UPDATE sqlite_temp_master SET sql = ''",
                    "/*!40101 SET NAMES utf8 */", "/*M! DROP TABLE t */", "SELECT 1 /*!, 2 */");
        }
        keep(DbEngine.POSTGRES, "SELECT * FROM pg_settings");
    }

    @Test
    @DisplayName("COMMIT and ROLLBACK are harmless only where they cannot take a table back: a PostgreSQL COMMIT drops ON COMMIT DROP tables")
    void whatEndsATransaction() {
        for (DbEngine family : List.of(DbEngine.MYSQL, DbEngine.MARIADB)) {
            keep(family, "COMMIT", "COMMIT WORK", "ROLLBACK", "rollback work");
        }
        keep(DbEngine.SQLITE, "COMMIT", "END TRANSACTION");
        end(DbEngine.SQLITE, "ROLLBACK", "ROLLBACK TO a");
        end(DbEngine.POSTGRES, "COMMIT", "END", "ROLLBACK", "ABORT");
        end(DbEngine.MYSQL, "ROLLBACK TO SAVEPOINT a", "COMMIT AND CHAIN RELEASE");
    }

    @Test
    @DisplayName("a text the server may read as two statements is not one, however harmless it starts")
    void aTextThatMayBeTwo() {
        for (String two : new String[]{"SELECT E'\\'' ; DROP TABLE t; SELECT ''", "SELECT $$'$$; DROP TABLE t; SELECT $$'$$",
                "SELECT 1 # 2; DROP TABLE t", "/* /* */ ' */ SELECT 1; DROP TABLE t --'", "SELECT 1 -- a\r; DROP TABLE t",
                "SELECT [']; DROP TABLE t; SELECT [']"}) {
            assertThat(SqlSplitter.split(two + "\n")).as("the console's reading of %s", two).hasSize(1);
            assertThat(LaterStatements.isOne(two)).as(two).isFalse();
            end(DbEngine.POSTGRES, two);
        }
        assertThat(LaterStatements.isOne("SELECT 'a;b'")).isTrue();
        assertThat(LaterStatements.isOne("SELECT E'\\''")).isTrue();
        // no semicolon, and still another statement than it seems on PostgreSQL
        end(DbEngine.POSTGRES, "/* /* */ SELECT 1 */ DROP TABLE t", "-- a\rCREATE TEMP TABLE t AS\nSELECT 1");
    }

    private static DbClient client(Path file) {
        return new DbClient(new ConnectionSpec("c", "c", DbEngine.SQLITE, "", 0, "", "", file.toString()), null);
    }

    private static final String LATER = "Read-only \u2014 run the query again to edit: a later statement on this"
            + " connection may have changed which table a name means or how a value reads";

    private static EditGate.Decision gate(DbClient client, QueryResult grid) {
        assertThat(grid.error()).isNull();
        return EditGate.decide(DbEngine.SQLITE, DbEngine.Kind.SQL, grid, client.listTables(), EditGate.Source.of(client));
    }

    @Test
    @DisplayName("a grid read before its temporary table was dropped, or before one was created, is not edited; one read after is")
    void theTableIsTheOneTheGridShowed(@TempDir Path dir) throws SQLException {
        Path file = dir.resolve("a.db");
        String make = "CREATE TEMP TABLE t (id INTEGER PRIMARY KEY, v TEXT); INSERT INTO t VALUES (1, 'temp');";
        for (String script : new String[]{make + "SELECT * FROM t; DROP TABLE t;", "SELECT * FROM t;" + make,
                "SELECT * FROM t; BEGIN; " + make + " ROLLBACK;", "SELECT * FROM t; ATTACH ':memory:' AS x;"}) {
            try (Connection admin = DriverManager.getConnection("jdbc:sqlite:" + file);
                 Statement st = admin.createStatement(); DbClient client = client(file)) {
                st.execute("DROP TABLE IF EXISTS t");
                st.execute("CREATE TABLE t (id INTEGER PRIMARY KEY, v TEXT)");
                st.execute("INSERT INTO t VALUES (1, 'real')");

                QueryResult grid = client.runConsole(script, 10).stream().filter(QueryResult::isResultSet).findFirst()
                        .orElseThrow();
                assertThat(gate(client, grid).reason()).as(script).isEqualTo(LATER);

                QueryResult after = client.runConsole("SELECT * FROM t; UPDATE t SET v = v; SELECT 1; COMMIT", 10).get(0);
                EditSession session = gate(client, after).session();
                assertThat(session).as("read after it: %s", script).isNotNull();
                session.edit(0, 1, "typed");
                assertThat(session.applyTo(client, session.statements(DbEngine.SQLITE)).state())
                        .isEqualTo(ApplyOutcome.State.APPLIED);
                try (ResultSet rs = st.executeQuery("SELECT v FROM t")) {
                    assertThat(rs.getString(1)).as(script)
                            .isEqualTo(script.startsWith("SELECT * FROM t;CREATE") ? "real" : "typed");
                }
            }
        }
    }

    @Test
    @DisplayName("a later run on the same connection ends an armed grid by the backend's own word, and leaves the connection's other grids to theirs")
    void aLaterRunEndsAnArmedGrid(@TempDir Path dir) {
        try (DbClient client = client(dir.resolve("b.db"))) {
            client.runConsole("CREATE TABLE t (id INTEGER PRIMARY KEY, v TEXT); INSERT INTO t VALUES (1, 'real')", 10);
            EditSession first = gate(client, client.runConsole("SELECT * FROM t", 10).get(0)).session();
            first.edit(0, 1, "typed");
            List<String> shown = first.statements(DbEngine.SQLITE);

            client.runConsole("INSERT INTO t VALUES (2, 'b'); SELECT * FROM t; EXPLAIN SELECT 1", 10);
            first.ranSince(client);
            assertThat(first.stale()).as("reading and writing rows changes no name").isFalse();

            client.runConsole("CREATE TEMP TABLE t (id INTEGER PRIMARY KEY, v TEXT); INSERT INTO t VALUES (1, 'temp')", 10);
            EditSession told = gate(client, client.runConsole("SELECT * FROM t", 10).get(0)).session();
            told.ranSince(client);
            assertThat(told.stale()).as("read after it").isFalse();

            ApplyOutcome refused = first.applyTo(client, shown);
            assertThat(refused).isEqualTo(new ApplyOutcome(ApplyOutcome.State.LATER_STATEMENT,
                    "A later statement on this connection may have changed which table a name means or how a value"
                    + " reads, so nothing was run. Re-run the query to edit."));
            assertThat(refused.sessionEnded()).as("the connection is still there").isFalse();
            assertThat(first.stale()).isTrue();
            assertThat(first.laterStatement()).isTrue();
            assertThat(client.runConsole("SELECT v FROM main.t UNION ALL SELECT v FROM temp.t", 10).get(0).rows())
                    .containsExactly(List.of("real"), List.of("b"), List.of("temp"));

            client.close();
            assertThat(client.movedOnFrom(first.readOn())).as("then the reason is that it is closed").isFalse();
        }
    }

    @Test
    @DisplayName("a text that may have run as two ends its own grid, and an ordinary one does not")
    void aGridIsNotEditedPastItsOwnSecondStatement(@TempDir Path dir) {
        try (DbClient client = client(dir.resolve("c.db"))) {
            client.runConsole("CREATE TABLE t (id INTEGER PRIMARY KEY, v TEXT); INSERT INTO t VALUES (1, 'x')", 10);
            assertThat(gate(client, client.runConsole("SELECT * FROM t WHERE v <> 'a;b\\'", 10).get(0)).reason())
                    .isEqualTo(LATER);
            assertThat(gate(client, client.runConsole("SELECT * FROM t WHERE v <> 'into'", 10).get(0)).reason())
                    .as("not known harmless to others, and harmless to itself").isNull();
        }
    }
}
