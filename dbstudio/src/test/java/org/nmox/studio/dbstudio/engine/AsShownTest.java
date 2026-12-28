package org.nmox.studio.dbstudio.engine;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.dbstudio.model.ColumnInfo;
import org.nmox.studio.dbstudio.model.DbEngine;
import org.nmox.studio.dbstudio.model.TableInfo;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * An edit does not write over what somebody else stored in the same cell
 * after the grid loaded (ledger 149). Run for real on a SQLite file with
 * two connections: the grid's and somebody else's.
 */
class AsShownTest {

    private static final TableInfo T = new TableInfo("", "", "t", "TABLE");
    private static final List<ColumnInfo> COLUMNS = List.of(new ColumnInfo("id", "INTEGER", 0, false, true),
            new ColumnInfo("a", "TEXT", 0, true, false), new ColumnInfo("b", "TEXT", 0, true, false));

    private static Connection open(Path dir) throws SQLException {
        return DriverManager.getConnection("jdbc:sqlite:" + dir.resolve("t.db"));
    }

    private static void exec(Connection c, String... statements) throws SQLException {
        try (Statement st = c.createStatement()) {
            for (String one : statements) {
                st.execute(one);
            }
        }
    }

    private static QueryResult read(Connection c, String sql) {
        return JdbcCore.runStatements(c, List.of(sql), 100, new JdbcCore.CancelHook(), () -> false, 1).get(0);
    }

    private static EditSession grid(Connection c) {
        return new EditSession(DbEngine.SQLITE, read(c, "SELECT * FROM t ORDER BY id"), T, COLUMNS, true);
    }

    private static ApplyOutcome apply(Connection c, EditSession session) {
        List<String> shown = session.statements(DbEngine.SQLITE);
        return JdbcApply.run(c, DbEngine.SQLITE, T, shown, session.readBacksOf(shown), true,
                new JdbcCore.CancelHook(), () -> false).outcome();
    }

    private static List<List<String>> stored(Connection c) {
        return read(c, "SELECT a, b FROM t ORDER BY id").rows();
    }

    @Test
    @DisplayName("a value somebody stored after the grid loaded is not overwritten: both values are named, no statement runs, and the edits stay")
    void aNewerValueIsNotOverwritten(@TempDir Path dir) throws SQLException {
        try (Connection mine = open(dir); Connection theirs = open(dir)) {
            exec(mine, "CREATE TABLE t (id INTEGER PRIMARY KEY, a TEXT, b TEXT)",
                    "INSERT INTO t VALUES (1, 'one', 'x'), (2, 'two', 'y')");
            EditSession session = grid(mine);
            session.edit(0, 1, "mine 1");
            session.edit(1, 1, "mine 2");
            exec(theirs, "UPDATE t SET a = 'theirs' WHERE id = 2");

            ApplyOutcome outcome = apply(mine, session);

            assertThat(outcome).isEqualTo(ApplyOutcome.nothingChanged("Statement 2 of 2 would overwrite a newer value:"
                    + " a was \"two\" when this grid loaded and is \"theirs\" now. Nothing was run."
                    + " Run the query again to see the table as it is."));
            assertThat(stored(theirs)).as("statement 1 did not run either")
                    .containsExactly(List.of("one", "x"), List.of("theirs", "y"));
            assertThat(session.dirtyCount()).isEqualTo(2);
            assertThat(apply(mine, session)).as("pressed again, the same answer").isEqualTo(outcome);

            EditSession again = grid(mine);
            again.edit(1, 1, "mine 2");
            assertThat(apply(mine, again).applied()).as("a grid that shows their value may replace it").isTrue();
            assertThat(stored(theirs).get(1)).containsExactly("mine 2", "y");
        }
    }

    @Test
    @DisplayName("a change to a column nobody edited here stops nothing, and is kept")
    void anotherColumnIsNotThisEditsBusiness(@TempDir Path dir) throws SQLException {
        try (Connection mine = open(dir); Connection theirs = open(dir)) {
            exec(mine, "CREATE TABLE t (id INTEGER PRIMARY KEY, a TEXT, b TEXT)", "INSERT INTO t VALUES (1, 'one', 'x')");
            EditSession session = grid(mine);
            session.edit(0, 1, "mine");
            exec(theirs, "UPDATE t SET b = 'theirs'");
            assertThat(apply(mine, session)).isEqualTo(new ApplyOutcome(ApplyOutcome.State.APPLIED, ""));
            assertThat(stored(theirs)).containsExactly(List.of("mine", "theirs"));
        }
    }

    @Test
    @DisplayName("SQL NULL and the text NULL read the same in the grid and are two values here")
    void nullIsNotTheWordNull(@TempDir Path dir) throws SQLException {
        try (Connection mine = open(dir); Connection theirs = open(dir)) {
            exec(mine, "CREATE TABLE t (id INTEGER PRIMARY KEY, a TEXT, b TEXT)", "INSERT INTO t VALUES (1, NULL, 'x')");
            EditSession session = grid(mine);
            session.edit(0, 1, "mine");
            exec(theirs, "UPDATE t SET a = 'NULL'");
            assertThat(apply(mine, session).message()).contains("a was \"NULL\" when this grid loaded and is \"'NULL'\" now.");
            exec(theirs, "UPDATE t SET a = NULL");
            assertThat(apply(mine, session).applied()).isTrue();
        }
    }

    @Test
    @DisplayName("a trigger of Apply's own that changes the next edited row is not somebody else: every row is asked about before the first statement")
    void applysOwnTriggerIsNotSomebodyElse(@TempDir Path dir) throws SQLException {
        try (Connection mine = open(dir)) {
            exec(mine, "CREATE TABLE t (id INTEGER PRIMARY KEY, a TEXT, b TEXT)",
                    "INSERT INTO t VALUES (1, 'one', 'x'), (2, 'two', 'y')",
                    "CREATE TRIGGER g AFTER UPDATE OF a ON t WHEN NEW.id = 1 BEGIN UPDATE t SET a = 'g' WHERE id = 2; END");
            EditSession session = grid(mine);
            session.edit(0, 1, "mine 1");
            session.edit(1, 1, "mine 2");
            assertThat(apply(mine, session)).isEqualTo(new ApplyOutcome(ApplyOutcome.State.APPLIED, ""));
            assertThat(stored(mine)).containsExactly(List.of("mine 1", "x"), List.of("mine 2", "y"));
        }
    }

    @Test
    @DisplayName("a row that is gone keeps the sentence that names every cause, and a row that cannot be read is a failed statement")
    void aMissingRowAndAnUnreadableOne(@TempDir Path dir) throws SQLException {
        try (Connection mine = open(dir); Connection theirs = open(dir)) {
            exec(mine, "CREATE TABLE t (id INTEGER PRIMARY KEY, a TEXT, b TEXT)", "INSERT INTO t VALUES (1, 'one', 'x')");
            EditSession session = grid(mine);
            session.edit(0, 1, "mine");
            exec(theirs, "DELETE FROM t");
            assertThat(apply(mine, session).message()).startsWith("Statement 1 of 1 changed no row, the server reported.");
            exec(theirs, "DROP TABLE t");
            ApplyOutcome failed = apply(mine, session);
            assertThat(failed.message()).startsWith("Statement 1 of 1 failed (").contains("no such table")
                    .endsWith("Nothing was changed: the transaction was rolled back.");
            assertThat(failed.state()).isEqualTo(ApplyOutcome.State.NOTHING_CHANGED);
        }
    }

    /**
     * The driver waits 3 seconds for another writer, and a transaction that
     * has only read is not given that wait. The other writer changes a row
     * nobody edits here, so nothing but the waiting is asked about.
     */
    @Test
    @DisplayName("another program writing elsewhere in the same SQLite file is waited for, in both journal modes, and the edit is then stored")
    void anotherWriterIsWaitedFor(@TempDir Path dir) throws Exception {
        for (String mode : List.of("DELETE", "WAL")) {
            try (Connection mine = open(dir); Connection theirs = open(dir)) {
                exec(mine, "PRAGMA journal_mode = " + mode, "DROP TABLE IF EXISTS t",
                        "CREATE TABLE t (id INTEGER PRIMARY KEY, a TEXT, b TEXT)",
                        "INSERT INTO t VALUES (1, 'one', 'x'), (2, 'two', 'y')");
                EditSession session = grid(mine);
                session.edit(0, 1, "mine");
                exec(theirs, "BEGIN IMMEDIATE", "UPDATE t SET a = 'theirs' WHERE id = 2");
                CompletableFuture<ApplyOutcome> applying = CompletableFuture.supplyAsync(() -> apply(mine, session));
                Thread.sleep(400);
                assertThat(applying).as(mode + ": it waits").isNotDone();
                exec(theirs, "COMMIT");
                assertThat(applying.get(10, TimeUnit.SECONDS)).as(mode)
                        .isEqualTo(new ApplyOutcome(ApplyOutcome.State.APPLIED, ""));
                assertThat(stored(theirs)).containsExactly(List.of("mine", "x"), List.of("theirs", "y"));
            }
        }
    }

    /**
     * The row is stored again under its key right after the question found
     * none, as PostgreSQL can show it: an UPDATE sent now would find it.
     */
    @Test
    @DisplayName("no UPDATE is sent for a row the question did not find")
    void nothingIsSentForAMissingRow(@TempDir Path dir) throws SQLException {
        try (Connection mine = open(dir); Connection theirs = open(dir)) {
            exec(mine, "CREATE TABLE t (id INTEGER PRIMARY KEY, a TEXT, b TEXT)", "INSERT INTO t VALUES (1, 'one', 'x')");
            EditSession session = grid(mine);
            session.edit(0, 1, "mine");
            exec(theirs, "DELETE FROM t");
            List<String> sent = new ArrayList<>();
            ApplyOutcome outcome = apply(recording(mine, sent), session);
            assertThat(outcome.message()).startsWith("Statement 1 of 1 changed no row")
                    .endsWith("Nothing was changed: the transaction was rolled back.");
            assertThat(sent).as("asked").anyMatch(sql -> sql.startsWith("SELECT \"a\" FROM"));
            assertThat(sent).noneMatch(sql -> sql.startsWith("UPDATE"));
        }
    }

    /** Asked after a Cancel, a question can wait for a lock that Cancel has already passed by. */
    @Test
    @DisplayName("a Cancel pressed before the question is heard before it is sent")
    void aCancelIsHeardFirst(@TempDir Path dir) throws SQLException {
        try (Connection mine = open(dir)) {
            exec(mine, "CREATE TABLE t (id INTEGER PRIMARY KEY, a TEXT, b TEXT)", "INSERT INTO t VALUES (1, 'one', 'x')");
            EditSession session = grid(mine);
            session.edit(0, 1, "mine");
            List<String> shown = session.statements(DbEngine.SQLITE);
            List<String> sent = new ArrayList<>();
            ApplyOutcome outcome = JdbcApply.run(recording(mine, sent), DbEngine.SQLITE, T, shown,
                    session.readBacksOf(shown), true, new JdbcCore.CancelHook(), () -> true).outcome();
            assertThat(outcome.message()).startsWith("Apply was cancelled at statement 1 of 1.");
            assertThat(sent).as("the transaction was open by then").contains("BEGIN IMMEDIATE");
            assertThat(sent).noneMatch(sql -> sql.startsWith("SELECT \"a\"") || sql.startsWith("UPDATE"));
        }
    }

    @Test
    @DisplayName("the lock is part of what is sent")
    void theLockIsSent(@TempDir Path dir) throws SQLException {
        try (Connection mine = open(dir)) {
            exec(mine, "CREATE TABLE t (id INTEGER PRIMARY KEY, a TEXT, b TEXT)", "INSERT INTO t VALUES (1, 'one', 'x')");
            List<String> sent = new ArrayList<>();
            AsShown asked = new AsShown("SELECT a FROM t WHERE id = 1", " /* the lock */", List.of("a"),
                    List.of(CellMarks.Cell.value("one")), List.of());
            assertThat(asked.ask(recording(mine, sent), new JdbcCore.CancelHook())).isNull();
            assertThat(sent).containsExactly("SELECT a FROM t WHERE id = 1 /* the lock */");
        }
    }

    /** The connection itself, with the text of everything its statements are given written down. */
    private static Connection recording(Connection real, List<String> sent) {
        return (Connection) Proxy.newProxyInstance(AsShownTest.class.getClassLoader(), new Class<?>[]{Connection.class},
                (proxy, method, args) -> {
                    Object answer = invoke(real, method, args);
                    if (!(answer instanceof Statement st) || !method.getName().equals("createStatement")) {
                        return answer;
                    }
                    return Proxy.newProxyInstance(AsShownTest.class.getClassLoader(), new Class<?>[]{Statement.class},
                            (p, m, a) -> {
                                if (m.getName().startsWith("execute") && a != null && a[0] instanceof String sql) {
                                    sent.add(sql);
                                }
                                return invoke(st, m, a);
                            });
                });
    }

    private static Object invoke(Object on, java.lang.reflect.Method method, Object[] args) throws Throwable {
        try {
            return method.invoke(on, args);
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }

    @Test
    @DisplayName("two long values are quoted from just before the place where they differ")
    void theDifferenceIsInSight(@TempDir Path dir) throws SQLException {
        String same = "s".repeat(500);
        try (Connection mine = open(dir); Connection theirs = open(dir)) {
            exec(mine, "CREATE TABLE t (id INTEGER PRIMARY KEY, a TEXT, b TEXT)",
                    "INSERT INTO t VALUES (1, '" + same + "old', 'x')");
            EditSession session = grid(mine);
            session.edit(0, 1, "mine");
            exec(theirs, "UPDATE t SET a = '" + same + "new'");
            String lead = "\u2026" + "s".repeat(20);
            assertThat(apply(mine, session).message())
                    .contains("a was \"" + lead + "old\" when this grid loaded and is \"" + lead + "new\" now.");
        }
    }

    @Test
    @DisplayName("the row is locked the way the UPDATE will lock it, and SQLite is asked for no lock")
    void theLockIsTheEngines() {
        List<CellMarks.Cell> shown = List.of(CellMarks.Cell.value("v"));
        assertThat(AsShown.of(DbEngine.POSTGRES, "t", "id = 1", List.of(column("TEXT")), shown))
                .extracting(AsShown::query, AsShown::lock)
                .containsExactly("SELECT \"a\" FROM t WHERE id = 1", " FOR NO KEY UPDATE");
        assertThat(AsShown.of(DbEngine.MYSQL, "t", "id = 1", List.of(column("TEXT")), shown).lock()).isEqualTo(" FOR UPDATE");
        assertThat(AsShown.of(DbEngine.MARIADB, "t", "id = 1", List.of(column("TEXT")), shown).lock()).isEqualTo(" FOR UPDATE");
        assertThat(AsShown.of(DbEngine.SQLITE, "t", "id = 1", List.of(column("TEXT")), shown).lock()).isEmpty();
    }

    private static ColumnInfo column(String type) {
        return new ColumnInfo("a", type, 0, true, false);
    }

    @Test
    @DisplayName("a FLOAT of MySQL and MariaDB is read again with all of its digits, behind the columns the grid showed; no other column and no other engine is")
    void aFloatIsReadInFull() {
        List<CellMarks.Cell> shown = List.of(CellMarks.Cell.value("1"), CellMarks.Cell.value("2"), CellMarks.Cell.value("3"));
        List<ColumnInfo> edited = List.of(new ColumnInfo("a", "FLOAT UNSIGNED", 0, true, false),
                new ColumnInfo("b", "DOUBLE", 0, true, false), new ColumnInfo("c", "float", 0, true, false));
        for (DbEngine engine : List.of(DbEngine.MYSQL, DbEngine.MARIADB)) {
            AsShown asked = AsShown.of(engine, "t", "id = 1", edited, shown);
            assertThat(asked.singles()).containsExactly(0, 2);
            assertThat(asked.query()).isEqualTo("SELECT `a`, `b`, `c`, CAST(`a` * 1e0 AS CHAR), CAST(`c` * 1e0 AS CHAR)"
                    + " FROM t WHERE id = 1");
        }
        assertThat(AsShown.of(DbEngine.POSTGRES, "t", "id = 1", edited, shown).singles()).isEmpty();
        assertThat(AsShown.of(DbEngine.SQLITE, "t", "id = 1", edited, shown).singles()).isEmpty();
    }

    @Test
    @DisplayName("a FLOAT whose digits the grid cannot show is not overwritten; one that is the number the grid shows is")
    void aFloatWithMoreDigits(@TempDir Path dir) throws SQLException {
        try (Connection c = open(dir)) {
            exec(c, "CREATE TABLE f (id INTEGER, short TEXT, full TEXT)",
                    "INSERT INTO f VALUES (1, '1234570', '1234571'), (2, '1234570', '1234570'),"
                    + " (3, '0.1', '0.10000000149011612'), (4, NULL, NULL), (5, '1.23457e20', '123456697802047750000')");
            assertThat(asked(c, 1, "1234570")).as("both read 1234570: nobody can tell")
                    .isEqualTo(new AsShown.Change("a", "1234570", "1234571", true));
            assertThat(asked(c, 5, "1.23457e20").moreDigits()).isTrue();
            assertThat(asked(c, 2, "1234570")).as("what the table holds is what the person saw").isNull();
            assertThat(asked(c, 3, "0.1")).as("the nearest FLOAT to what the grid shows").isNull();
            assertThat(asked(c, 4, null)).as("SQL NULL has no digits").isNull();
            assertThat(asked(c, 2, "7")).as("a plain difference is still a newer value")
                    .isEqualTo(new AsShown.Change("a", "7", "1234570"));
        }
    }

    @Test
    @DisplayName("and Apply says which of the two it is: a number the grid cannot show whole is not called a newer value")
    void applySaysWhatTheGridCouldNotShow(@TempDir Path dir) throws SQLException {
        try (Connection c = open(dir)) {
            exec(c, "CREATE TABLE f (id INTEGER, short TEXT, full TEXT)", "INSERT INTO f VALUES (1, '1234570', '1234571')");
            AsShown before = new AsShown("SELECT short, full FROM f WHERE id = 1", "", List.of("short"),
                    List.of(CellMarks.Cell.value("1234570")), List.of(0));
            ReadBack readBack = new ReadBack(DbEngine.SQLITE, "SELECT short, NULL FROM f WHERE id = 1",
                    List.of(new ReadBack.Cell("short", "5", ReadBack.How.TEXT)), before);
            ApplyOutcome outcome = JdbcApply.run(c, DbEngine.SQLITE, new TableInfo("", "", "f", "TABLE"),
                    List.of("UPDATE f SET short = '5' WHERE id = 1;"), List.of(readBack), true, new JdbcCore.CancelHook(),
                    () -> false).outcome();
            assertThat(outcome).isEqualTo(ApplyOutcome.nothingChanged("Statement 1 of 1 was not run: short holds 1234571,"
                    + " which the grid shows as \"1234570\", so DB Studio cannot tell whether it has changed since. Nothing"
                    + " was run. Change it with an UPDATE in the console."));
        }
    }

    /** The question as the MySQL family is asked it, its two readings played by two columns. */
    private static AsShown.Change asked(Connection c, int id, String shown) throws SQLException {
        return new AsShown("SELECT short, full FROM f WHERE id = " + id, "", List.of("a"),
                List.of(shown == null ? new CellMarks.Cell("NULL", CellMarks.Shown.NULL) : CellMarks.Cell.value(shown)),
                List.of(0)).ask(c, new JdbcCore.CancelHook());
    }
}
