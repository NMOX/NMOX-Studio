package org.nmox.studio.dbstudio.engine;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.dbstudio.engine.ReadBack.Cell;
import org.nmox.studio.dbstudio.engine.ReadBack.How;
import org.nmox.studio.dbstudio.model.ColumnInfo;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.nmox.studio.dbstudio.model.DbEngine;
import org.nmox.studio.dbstudio.model.TableInfo;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The edited row read back before the commit: what counts as the value
 * that was typed, and what Apply says when the row holds another one.
 * {@code MySqlFamilyLive} and {@code PostgresLiveTest} ask real servers.
 */
class ReadBackTest {

    private static final String ROLLED_BACK = " Nothing was changed: the transaction was rolled back.";
    private static final TableInfo T = new TableInfo("", "", "t", "TABLE");

    private static boolean same(How how, String typed, String stored) {
        return !ReadBack.differs(new Cell("v", typed, how), stored, null);
    }

    @Test
    @DisplayName("the same value written another way is the same; the changes no server warned of are not")
    void whatCountsAsTheSameValue() {
        assertThat(same(How.NUMBER, "1.50", "1.5")).isTrue();
        assertThat(same(How.NUMBER, "TRUE", "1")).isTrue();
        assertThat(same(How.NUMBER, "false", "0")).isTrue();
        assertThat(same(How.NUMBER, "1.5", "2")).as("INT 1.5").isFalse();
        assertThat(same(How.NUMBER, "1e999999999999", "1")).as("no number has that exponent").isFalse();
        assertThat(same(How.DOUBLE, "0.1", "0.1")).isTrue();
        assertThat(same(How.DOUBLE, "0.1234567890123456789", "0.12345678901234568")).as("the nearest double").isTrue();
        assertThat(same(How.DOUBLE, "1.239", "1.24")).as("DOUBLE(5,2)").isFalse();
        assertThat(ReadBack.differs(new Cell("v", "1.23456789", How.SINGLE), "1.23457", "1.2345678806304932"))
                .as("the nearest float, which prints six digits").isFalse();
        assertThat(ReadBack.differs(new Cell("v", "1.239", How.SINGLE), "1.24", "1.2400000095367432"))
                .as("FLOAT(5,2)").isTrue();
        assertThat(same(How.TEXT, "ab", "AB")).isFalse();
        assertThat(same(How.TEXT, "26", "2026")).as("YEAR 26").isFalse();
        assertThat(same(How.PADDED, "ab", "ab   ")).as("PAD_CHAR_TO_FULL_LENGTH").isTrue();
        assertThat(same(How.PADDED, "ab  ", "ab")).as("spaces at the end of a CHAR").isFalse();
        assertThat(same(How.PADDED, "ab", "ab x")).isFalse();
        assertThat(same(How.LABEL, "2", "y")).as("the label's number").isFalse();
        assertThat(same(How.LABELS, "b,a", "a,b")).isTrue();
        assertThat(same(How.LABELS, "3", "a,b")).isFalse();
        assertThat(same(How.DATE_TIME, "2026-1-2", "2026-01-02")).isTrue();
        assertThat(same(How.DATE_TIME, "2026-01-02T10:11", "2026-01-02 10:11:00")).isTrue();
        assertThat(same(How.DATE_TIME, "2026-01-02 10:11:12.50", "2026-01-02 10:11:12.500000")).isTrue();
        assertThat(same(How.DATE_TIME, "20260102", "2026-01-02")).isTrue();
        assertThat(same(How.DATE_TIME, "20260102101112", "2026-01-02 10:11:12")).isTrue();
        assertThat(same(How.DATE_TIME, "2026/1/2 3", "2026-01-02 03:00:00")).isTrue();
        for (String odd : new String[]{"", "2026-01", "2026-01-02 ", "2026-01-02 1:2:3:4", "2026-01-02 T10:11",
            "2026-01-02 10:11:12.1234567890", "2026-01-02 :", "2026-01-02".repeat(9)}) {
            assertThat(same(How.DATE_TIME, odd + "x", odd + "x")).as("not understood, so not the same: %s", odd).isFalse();
        }
        assertThat(same(How.DATE_TIME, "2026-01-02 10:11:12.9", "2026-01-02 10:11:13")).isFalse();
        assertThat(same(How.DATE_TIME, "2026-01-02 10:11:12+05:00", "2026-01-02 06:11:12")).isFalse();
        assertThat(same(How.DATE_TIME, "26-1-2", "2026-01-02")).isFalse();
        assertThat(same(How.DATE_TIME, "2026-01-02 10:11", "2026-01-02")).as("the time a DATE drops").isFalse();
        assertThat(same(How.TIME, "10:30", "10:30:00")).isTrue();
        assertThat(same(How.TIME, "-1:02:03", "-01:02:03")).isTrue();
        assertThat(same(How.TIME, "10", "00:00:10")).as("TIME 10").isFalse();
        assertThat(same(How.TIME, "0", "00:00:00")).as("nothing is nothing, in hours or in seconds").isTrue();
        assertThat(same(How.TIME, "10:11:12.9", "10:11:12")).as("a fraction the column drops").isFalse();
        assertThat(same(How.TIME, "-1:02:03", "01:02:03")).isFalse();
        assertThat(same(How.BYTES, "\u00e9", "C3A9")).isTrue();
        assertThat(same(How.BYTES, "ab", "616200")).as("the padding of a BINARY(3)").isFalse();
        assertThat(same(How.AFFINITY, "1.50", "1.5")).isTrue();
        assertThat(same(How.AFFINITY, "007", "7")).as("a text that lost its zeros").isFalse();
        assertThat(same(How.AFFINITY, "+49", "49")).isFalse();
        assertThat(same(How.UNJUDGED, "{\"a\":1}", "{\"a\": 1}")).isTrue();
        for (How how : How.values()) {
            assertThat(same(how, null, null)).as("%s: NULL typed, NULL stored", how).isTrue();
            assertThat(same(how, null, "x")).as("%s: NULL typed, something stored", how).isFalse();
            assertThat(same(how, "x", null)).as("%s: something typed, NULL stored", how).isFalse();
        }
        assertThat(ReadBack.differs(new Cell("v", "x", How.ASKED), "x", "true")).isFalse();
        assertThat(ReadBack.differs(new Cell("v", "x", How.ASKED), "x", "false")).isTrue();
    }

    @Test
    @DisplayName("the labels of an ENUM or a SET are read as both servers write them, or not at all")
    void theLabelsAreRead() {
        assertThat(ReadBack.declaredLabels("enum('a''b','c\\\\d','e\\nf','g\"h','','i(j)','\u00e9\u65e5','x''''y','o,p')"))
                .containsExactly("a'b", "c\\d", "e\nf", "g\"h", "", "i(j)", "\u00e9\u65e5", "x''y", "o,p");
        assertThat(ReadBack.declaredLabels("set('a','b')")).containsExactly("a", "b");
        for (String other : new String[]{"int(11)", "varchar(5)", "enum", "enum()", "enum('a'", "enum('a',", "enum('a)",
            "enum('a\\x')", "enum('a'x'b')", "", null}) {
            assertThat(ReadBack.declaredLabels(other)).as("%s", other).isNull();
        }
        Cell one = new Cell("v", "2", How.LABEL);
        assertThat(ReadBack.isOfLabels(one, List.of("x", "y"))).isFalse();
        assertThat(ReadBack.isOfLabels(one, List.of("x", "2"))).isTrue();
        assertThat(ReadBack.isOfLabels(new Cell("v", "", How.LABEL), List.of("x"))).isFalse();
        assertThat(ReadBack.isOfLabels(new Cell("v", "", How.LABELS), List.of("x"))).as("the empty SET").isTrue();
        assertThat(ReadBack.isOfLabels(new Cell("v", "y,x", How.LABELS), List.of("x", "y"))).isTrue();
        assertThat(ReadBack.isOfLabels(new Cell("v", "x,3", How.LABELS), List.of("x", "y"))).isFalse();
        assertThat(ReadBack.takesLabels(new Cell("v", null, How.LABEL))).as("NULL is no label").isFalse();
        assertThat(ReadBack.takesLabels(new Cell("v", "2", How.TEXT))).isFalse();
        assertThat(ReadBack.listed(java.util.Collections.nCopies(21, "a"))).endsWith("a, \u2026").hasSize(20 * 3 + 1);
    }

    private static EditSession session(DbClient client) {
        QueryResult grid = client.runConsole("SELECT * FROM t ORDER BY id;", 10).get(0);
        EditGate.Decision decision = EditGate.decide(DbEngine.SQLITE, DbEngine.Kind.SQL, grid, client.listTables(),
                EditGate.Source.of(client));
        assertThat(decision.reason()).isNull();
        return decision.session();
    }

    @Test
    @DisplayName("in the window's own way: a row that does not hold what was typed is rolled back and the sentence says what it held; the same value is applied")
    void theRowIsReadBack(@TempDir Path dir) throws Exception {
        String file = dir.resolve("r.db").toString();
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + file); Statement st = c.createStatement()) {
            st.execute("CREATE TABLE t (id INTEGER PRIMARY KEY, body TEXT, phone PHONE, price DECIMAL(20,2), n INTEGER, r REAL)");
            st.execute("INSERT INTO t VALUES (1, 'a', 'x', 1, 1, 1), (2, 'b', 'x', 1, 1, 1)");
            st.execute("CREATE TRIGGER low AFTER UPDATE OF body ON t WHEN new.body <> lower(new.body)"
                    + " BEGIN UPDATE t SET body = lower(new.body) WHERE id = new.id; END");
        }
        ConnectionSpec spec = new ConnectionSpec("c", "c", DbEngine.SQLITE, "", 0, "", "", file);
        try (DbClient client = new DbClient(spec, null)) {
            Object[][] cases = {
                {1, "ABC", "abc"}, {1, "abc", null}, {1, "it's c:\\x", null}, {1, "", null}, {1, "NULL", null},
                {2, "007", "7"}, {2, "1.50", null}, {2, "0.5", null},
                {3, "12345678901234567.89", "12345678901234568"}, {3, "0.10", null}, {3, "1234.56", null},
                {4, "1.5", null}, {4, "9007199254740993", null},
                {5, "0.1", null}, {5, "3", null}, {5, "0.1234567890123456789", null}};
            for (Object[] one : cases) {
                EditSession session = session(client);
                String typed = (String) one[1];
                session.edit(0, (int) one[0], typed);
                List<List<String>> before = client.runConsole("SELECT * FROM t", 10).get(0).rows();

                ApplyOutcome outcome = session.applyTo(client, session.statements(DbEngine.SQLITE));

                if (one[2] == null) {
                    assertThat(outcome).as(typed).isEqualTo(new ApplyOutcome(ApplyOutcome.State.APPLIED, ""));
                } else {
                    String column = session.columnNames().get((int) one[0]);
                    assertThat(outcome).as(typed).isEqualTo(ApplyOutcome.nothingChanged("Statement 1 of 1 would have"
                            + " stored a different value from the one typed: " + column + " reads back as \""
                            + one[2] + "\"." + ROLLED_BACK));
                    assertThat(client.runConsole("SELECT * FROM t", 10).get(0).rows()).isEqualTo(before);
                }
            }

            // two rows: the second one is not as typed, and the first goes back with it
            EditSession session = session(client);
            session.edit(0, 1, "fine");
            session.edit(1, 1, "LOUD");
            List<String> shown = session.statements(DbEngine.SQLITE);
            session.edit(1, 1, "quiet");
            session.statements(DbEngine.SQLITE); // another preview since: the question is still the shown statement's
            assertThat(session.applyTo(client, shown).message())
                    .startsWith("Statement 2 of 2 would have stored a different value from the one typed: body reads back as \"loud\".");
            assertThat(client.runConsole("SELECT body FROM t WHERE id = 1", 10).get(0).rows())
                    .doesNotContain(List.of("fine"));
        }
    }

    @Test
    @DisplayName("the engine is asked for after the row was looked at, which holds the table: asked before, an ALTER that was still copying made the answer old")
    void theEngineIsAskedForLast(@TempDir Path dir) throws SQLException {
        List<String> asked = new java.util.ArrayList<>();
        JdbcApply.Probe probe = new JdbcApply.Probe() {
            @Override
            public JdbcCore.TableEngine engine(Connection c, TableInfo table) {
                asked.add(table.name());
                return new JdbcCore.TableEngine("MyISAM", Answer.NO);
            }
        };
        UpdateBuilder.Built one = UpdateBuilder.build(DbEngine.SQLITE, T, List.of(new ColumnInfo("id", "INTEGER", 0, false, true),
                new ColumnInfo("v", "TEXT", 0, true, false)), List.of("id", "v"), List.of("1", "a"), Map.of(1, "b"), true, i -> CellMarks.Cell.value("a"));
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + dir.resolve("w.db"));
             Statement st = c.createStatement()) {
            st.execute("CREATE TABLE t (id INTEGER PRIMARY KEY, v TEXT)");
            st.execute("INSERT INTO t VALUES (1, 'newer')");
            ApplyOutcome newer = run(c, probe, one, one.readBack());
            assertThat(newer.state()).isEqualTo(ApplyOutcome.State.NOTHING_CHANGED);
            assertThat(newer.message()).as("the look came first").doesNotContain("MyISAM");
            assertThat(asked).isEmpty();

            st.execute("UPDATE t SET v = 'a'");
            assertThat(run(c, probe, one, one.readBack()).message()).startsWith("t is stored by the MyISAM engine");
            assertThat(asked).containsExactly("t");
        }
    }

    @Test
    @DisplayName("a row that holds what was typed outranks a warning about something else; one that cannot be read back is not applied; where nothing is undone it says 'stored'")
    void theRowAndTheWarnings(@TempDir Path dir) throws SQLException {
        JdbcCore.TableEngine[] engine = {new JdbcCore.TableEngine("InnoDB", Answer.YES)};
        JdbcCore.Stored[] says = {JdbcCore.Stored.AS_WRITTEN};
        JdbcApply.Probe probe = new JdbcApply.Probe() {
            @Override
            public JdbcCore.TableEngine engine(Connection c, TableInfo table) {
                return engine[0];
            }

            @Override
            public JdbcCore.Stored stored(Connection c) {
                return says[0];
            }
        };
        List<ColumnInfo> columns = List.of(new ColumnInfo("id", "INTEGER", 0, false, true),
                new ColumnInfo("v", "TEXT", 0, true, false));
        UpdateBuilder.Built one = UpdateBuilder.build(DbEngine.SQLITE, T, columns, List.of("id", "v"),
                List.of("1", "a"), Map.of(1, "b"), true);
        assertThat(one.sql()).isEqualTo("UPDATE \"t\" SET \"v\" = 'b' WHERE \"id\" = 1;");
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + dir.resolve("w.db"));
             Statement st = c.createStatement()) {
            st.execute("CREATE TABLE t (id INTEGER PRIMARY KEY, v TEXT)");
            st.execute("INSERT INTO t VALUES (1, 'a')");

            // a warning about a generated column, or a trigger's own table
            says[0] = new JdbcCore.Stored(Answer.YES, "Truncated incorrect INTEGER value: '12abc'");
            assertThat(run(c, probe, one, one.readBack())).isEqualTo(new ApplyOutcome(ApplyOutcome.State.APPLIED, ""));
            says[0] = JdbcCore.Stored.UNREAD;
            assertThat(run(c, probe, one, one.readBack()).applied()).as("nor does a list nobody could read").isTrue();

            // a column that is not judged: there the warning is all there is
            ReadBack unjudged = new ReadBack(DbEngine.MYSQL, one.readBack().query(),
                    List.of(new Cell("v", "b", How.UNJUDGED)));
            says[0] = new JdbcCore.Stored(Answer.YES, "Data truncated");
            assertThat(run(c, probe, one, unjudged).message()).contains("fit the column (Data truncated).");
            says[0] = JdbcCore.Stored.UNREAD;
            assertThat(run(c, probe, one, unjudged).message()).contains("could not read whether the server changed");
            says[0] = JdbcCore.Stored.AS_WRITTEN;
            assertThat(run(c, probe, one, unjudged).applied()).isTrue();

            for (String unreadable : List.of("SELECT v, NULL FROM t WHERE id = 9", "SELECT v, NULL FROM nowhere",
                    "SELECT v, NULL FROM t UNION ALL SELECT v, NULL FROM t")) {
                assertThat(run(c, probe, one, new ReadBack(DbEngine.SQLITE, unreadable, one.readBack().cells())))
                        .isEqualTo(ApplyOutcome.nothingChanged("The row that statement 1 of 1 changed could not be read"
                        + " back, so DB Studio cannot tell whether it holds what was typed." + ROLLED_BACK));
            }

            ReadBack other = new ReadBack(DbEngine.SQLITE, "SELECT 'other', NULL", one.readBack().cells());
            engine[0] = JdbcCore.TableEngine.UNREAD;
            assertThat(run(c, probe, one, other).message()).startsWith("Statement 1 of 1 stored a different value from"
                    + " the one typed: v reads back as \"other\". DB Studio could not confirm");
        }
    }

    /** The fifth review's second blocker ({@code N5}): each of these was said to be applied. */
    @Test
    @DisplayName("every row is read again after the last statement: a cell a later statement's trigger or cascade changed is refused, and so is a row whose key it changed")
    void theRowsAreReadAgainBeforeTheCommit(@TempDir Path dir) throws SQLException {
        String file = dir.resolve("a.db").toString();
        String again = "The value that statement 1 of 2 stored was changed again before the commit, by another statement"
                + " or by a trigger: ";
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + file); Statement st = c.createStatement()) {
            st.execute("CREATE TABLE t (id INTEGER PRIMARY KEY, dflt INTEGER, v TEXT)");
            st.execute("INSERT INTO t VALUES (1, 0, 'a'), (2, 0, 'b')");
            st.execute("CREATE TRIGGER one AFTER UPDATE OF dflt ON t WHEN new.dflt = 1"
                    + " BEGIN UPDATE t SET dflt = 0 WHERE id <> new.id AND dflt = 1; END");
        }
        ConnectionSpec spec = new ConnectionSpec("c", "c", DbEngine.SQLITE, "", 0, "", "", file);
        try (DbClient client = new DbClient(spec, null)) {
            EditSession both = session(client);
            both.edit(0, 1, "1");
            both.edit(1, 1, "1");
            assertThat(both.applyTo(client, both.statements(DbEngine.SQLITE))).isEqualTo(
                    ApplyOutcome.nothingChanged(again + "dflt read back as \"0\"." + ROLLED_BACK));
            assertThat(client.runConsole("SELECT sum(dflt) FROM t", 10).get(0).rows()).containsExactly(List.of("0"));
            both.revert();
            both.edit(0, 1, "1");
            both.edit(1, 2, "typed");
            assertThat(both.applyTo(client, both.statements(DbEngine.SQLITE)).applied()).isTrue();

            client.runConsole("DROP TABLE t; PRAGMA foreign_keys = ON; CREATE TABLE t (id TEXT PRIMARY KEY REFERENCES"
                    + " t (alias) ON UPDATE CASCADE, alias TEXT UNIQUE, parent TEXT REFERENCES t (alias) ON UPDATE CASCADE);"
                    + " BEGIN; PRAGMA defer_foreign_keys = ON; INSERT INTO t VALUES ('a', 'b', NULL), ('b', 'a', NULL),"
                    + " ('c', 'd', NULL), ('d', 'c', NULL); COMMIT", 10);
            EditSession cascade = session(client);
            cascade.edit(0, 2, "d");
            cascade.edit(2, 1, "e"); // the alias the first row was just given as its parent
            assertThat(cascade.applyTo(client, cascade.statements(DbEngine.SQLITE))).isEqualTo(
                    ApplyOutcome.nothingChanged(again + "parent read back as \"e\"." + ROLLED_BACK));

            cascade.revert();
            cascade.edit(0, 2, "c");
            cascade.edit(1, 1, "z"); // the first row's key was 'a', by way of this alias
            assertThat(cascade.applyTo(client, cascade.statements(DbEngine.SQLITE))).isEqualTo(ApplyOutcome.nothingChanged(
                    "The row that statement 1 of 2 changed could not be read back, so DB Studio cannot tell whether it"
                    + " holds what was typed." + ROLLED_BACK));
            assertThat(client.runConsole("SELECT * FROM t ORDER BY id", 10).get(0).rows()).containsExactly(
                    List.of("a", "b", "NULL"), List.of("b", "a", "NULL"), List.of("c", "d", "NULL"),
                    List.of("d", "c", "NULL"));
        }
    }

    @Test
    @DisplayName("a Cancel pressed during the last look stops the commit, and is what the sentence speaks of when the look fails with it")
    void aCancelDuringTheLastLook(@TempDir Path dir) throws SQLException {
        List<ColumnInfo> columns = List.of(new ColumnInfo("id", "INTEGER", 0, false, true),
                new ColumnInfo("v", "TEXT", 0, true, false));
        UpdateBuilder.Built one = UpdateBuilder.build(DbEngine.SQLITE, T, columns, List.of("id", "v"),
                List.of("1", "a"), Map.of(1, "b"), true);
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + dir.resolve("k.db"));
             Statement st = c.createStatement()) {
            st.execute("CREATE TABLE t (id INTEGER PRIMARY KEY, v TEXT)");
            st.execute("INSERT INTO t VALUES (1, 'a')");
            for (String how : List.of("cancelled", "cancelled and failed", "failed", "neither")) {
                JdbcApply.Probe probe = new JdbcApply.Probe() {
                    @Override
                    public JdbcCore.TableEngine engine(Connection asked, TableInfo table) {
                        return new JdbcCore.TableEngine("InnoDB", Answer.YES);
                    }

                    @Override
                    public boolean runDeferred(Connection asked, JdbcCore.CancelHook hook) throws SQLException {
                        if (how.contains("cancelled")) {
                            hook.cancel();
                        }
                        if (how.contains("failed")) {
                            throw new SQLException("said no");
                        }
                        return false;
                    }
                };
                ApplyOutcome outcome = run(c, probe, one, one.readBack());
                assertThat(outcome).as(how).isEqualTo(switch (how) {
                    case "neither" -> new ApplyOutcome(ApplyOutcome.State.APPLIED, "");
                    case "failed" -> ApplyOutcome.nothingChanged("The database refused the change when it checked what it"
                            + " checks last, before the commit (said no)." + ROLLED_BACK);
                    default -> ApplyOutcome.nothingChanged("Apply was cancelled at statement 1 of 1." + ROLLED_BACK);
                });
                try (java.sql.ResultSet rs = st.executeQuery("SELECT v FROM t")) {
                    assertThat(rs.getString(1)).as(how).isEqualTo(how.equals("neither") ? "b" : "a");
                }
            }
        }
    }

    @Test
    @DisplayName("a text for a PostgreSQL time says a time of day and no more; a zone only where the type keeps one, a day nowhere")
    void whatATimeSays() {
        for (String time : List.of("10:30", "10:30:00", "10:30:00.123456", "1030", "103000", "4:05 PM", "4:05am", " 24:00 ")) {
            assertThat(ReadBack.saysOnlyATime(time, false)).as(time).isTrue();
            assertThat(ReadBack.saysOnlyATime(time, true)).as(time).isTrue();
        }
        for (String zone : List.of("10:30+05", "10:30 -03:30", "10:30Z", "10:30 utc", "4:05 PM PST", "10:30 CEST", "103000+0530")) {
            assertThat(ReadBack.saysOnlyATime(zone, false)).as(zone).isFalse();
            assertThat(ReadBack.saysOnlyATime(zone, true)).as(zone).isTrue();
        }
        for (String day : List.of("2026-01-02 10:30", "10:30 2026-01-02", "10:30 today", "10:30 SAT", "10:30 Jan 2", "now",
                "today", "allballs", "20260102", "2026-01-02T10:30", "10:30 -01-02-03-04", "10:30+", "", "10", "+05")) {
            assertThat(ReadBack.saysOnlyATime(day, true)).as(day).isFalse();
        }
    }

    @Test
    @DisplayName("a PostgreSQL column whose type is not judged is judged when the catalog says it is an ENUM")
    void anEnumIsKnownByItsKind() {
        assertThat(ReadBack.differs(new Cell("v", "open", How.IF_ENUM), "held", null)).as("no ENUM").isFalse();
        assertThat(ReadBack.differs(new Cell("v", "open", How.IF_ENUM), "held", "false")).isTrue();
        assertThat(ReadBack.differs(new Cell("v", "open", How.IF_ENUM), "open", "true")).isFalse();
    }

    @Test
    @DisplayName("a row that cannot be read back is logged by its code alone: the server's words quote the key and what was typed")
    void noValueReachesTheLog(@TempDir Path dir) throws SQLException {
        java.util.List<java.util.logging.LogRecord> heard = new java.util.concurrent.CopyOnWriteArrayList<>();
        java.util.logging.Handler ear = new java.util.logging.Handler() {
            @Override
            public void publish(java.util.logging.LogRecord line) {
                heard.add(line);
            }

            @Override
            public void flush() {
                // nothing is held back
            }

            @Override
            public void close() {
                // nothing to close
            }
        };
        java.util.logging.Logger log = java.util.logging.Logger.getLogger(JdbcCore.class.getName());
        java.util.logging.Level was = log.getLevel();
        log.setLevel(java.util.logging.Level.ALL);
        log.addHandler(ear);
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + dir.resolve("g.db"))) {
            String query = "SELECT hunter2, NULL";
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> c.createStatement().executeQuery(query))
                    .as("the server's own words quote it").hasMessageContaining("hunter2");
            assertThat(new ReadBack(DbEngine.SQLITE, query, List.of(new Cell("v", "x", How.TEXT))).ask(c).verdict())
                    .isEqualTo(ReadBack.Verdict.UNREAD);
        } finally {
            log.removeHandler(ear);
            log.setLevel(was);
        }
        assertThat(heard).isNotEmpty();
        assertThat(heard).allSatisfy(line -> {
            assertThat(new java.util.logging.SimpleFormatter().format(line)).doesNotContain("hunter2");
            assertThat(line.getThrown()).isNull();
        });
        assertThat(JdbcCore.codeOf(new SQLException("Duplicate entry 'hunter2'", "23000", 1062)))
                .isEqualTo("SQLException 23000 1062");
        assertThat(JdbcCore.codeOf(new IllegalStateException("hunter2"))).isEqualTo("IllegalStateException");
    }

    private static ApplyOutcome run(Connection c, JdbcApply.Probe probe, UpdateBuilder.Built one, ReadBack readBack) {
        return JdbcApply.run(c, JdbcApply.Tx.JDBC, probe, T, List.of(one.sql()),
                java.util.Collections.singletonList(readBack), true, new JdbcCore.CancelHook(), () -> false).outcome();
    }

    @Test
    @DisplayName("a stored value is quoted on one line and cut short, and bytes are said to be bytes")
    void aLongValueIsCut(@TempDir Path dir) throws SQLException {
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + dir.resolve("l.db"))) {
            assertThat(new ReadBack(DbEngine.SQLITE, "SELECT 'a' || char(10) || 'b', NULL",
                    List.of(new Cell("v", "x", How.TEXT))).ask(c))
                    .isEqualTo(new ReadBack.Answered(ReadBack.Verdict.DIFFERENT, "v", "a b"));
            assertThat(new ReadBack(DbEngine.MYSQL, "SELECT '616200', NULL", List.of(new Cell("v", "ab", How.BYTES)))
                    .ask(c).stored()).isEqualTo("0x616200");
            assertThat(new ReadBack(DbEngine.SQLITE, "SELECT printf('%0200d', 1), NULL",
                    List.of(new Cell("v", "x", How.TEXT))).ask(c).stored()).hasSize(81).endsWith("\u2026");
            assertThat(new ReadBack(DbEngine.SQLITE, "SELECT NULL, NULL", List.of(new Cell("v", "x", How.TEXT)))
                    .ask(c).stored()).isEqualTo("NULL");
        }
    }
}
