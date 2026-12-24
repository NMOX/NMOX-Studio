package org.nmox.studio.dbstudio.engine;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.dbstudio.model.ColumnInfo;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.nmox.studio.dbstudio.model.DbEngine;
import org.nmox.studio.dbstudio.model.TableInfo;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What only a REAL MariaDB or MySQL can answer, asked of both through
 * the one driver DB Studio ships for them (MariaDB Connector/J).
 * {@link MariaDbLiveTest} and {@link MySqlLiveTest} are the two servers;
 * each is skipped unless its system property names one. A test signs in
 * as {@code root} and OWNS two databases, which it drops and makes
 * again: {@code nmox_live} and {@code nmox_live_other}.
 *
 * <p>First run: 3.13.3 against MariaDB 11.8 (the two questions it asked
 * then are the first two tests here). 3.13.4 added MySQL 8.4 and the
 * third test, which failed on both servers before that release's fix.
 */
abstract class MySqlFamilyLive {

    /** The system property that names this server as {@code host:port}. */
    abstract String property();

    abstract DbEngine engine();

    /** MariaDB lists a temporary table in its catalog; MySQL 8.4 keeps it out of every catalog. */
    abstract boolean listsTemporaryTables();

    private DbClient client() {
        String[] hostPort = System.getProperty(property()).split(":");
        return new DbClient(new ConnectionSpec("live", "live", engine(),
                hostPort[0], Integer.parseInt(hostPort[1]), "nmox_live", "root", "", false),
                System.getProperty(property() + ".password", "").toCharArray());
    }

    private static void run(DbClient client, String script) {
        for (QueryResult r : client.runConsole(script, 10)) {
            assertThat(r.error()).as(r.statement()).isNull();
        }
    }

    private static List<List<String>> rows(DbClient client, String select) {
        QueryResult r = client.runConsole(select, 10).get(0);
        assertThat(r.error()).as(select).isNull();
        return r.rows();
    }

    private static void seed(DbClient client) {
        run(client, "DROP DATABASE IF EXISTS nmox_live; CREATE DATABASE nmox_live; USE nmox_live;"
                + " DROP DATABASE IF EXISTS nmox_live_other; CREATE DATABASE nmox_live_other;"
                + " CREATE TABLE plain (id int primary key, body text);"
                + " INSERT INTO plain VALUES (1, 'one'), (2, 'two');"
                + " CREATE VIEW plain_view AS SELECT * FROM plain;");
    }

    private EditGate.Decision gate(DbClient client, String select) {
        QueryResult grid = client.runConsole(select, 10).get(0);
        assertThat(grid.error()).as(select).isNull();
        return EditGate.decide(engine(), DbEngine.Kind.SQL, grid, client.listTables(),
                client::columns, client::backslashEscapes);
    }

    /** Edits the grid's first row through the gate and Apply's own path; returns the statements run. */
    private List<String> editFirstRow(DbClient client, String select, int column, String typed) {
        EditGate.Decision decision = gate(client, select);
        assertThat(decision.reason()).as(select).isNull();
        decision.session().edit(0, column, typed);
        List<String> statements = decision.session().statements(engine());
        statements.forEach(sql -> System.out.println("[live] " + sql));
        assertThat(decision.session().applyTo(client, statements))
                .as("one cell edited, one row written and committed: %s", statements)
                .isEqualTo(new ApplyOutcome(ApplyOutcome.State.APPLIED, ""));
        assertThat(rows(client, "SELECT @@autocommit;")).as("and the session is back in autocommit")
                .containsExactly(List.of("1"));
        return statements;
    }

    private static final String ROLLED_BACK = "Nothing was changed: the transaction was rolled back.";

    /**
     * Ledger 146's second paragraph, closed in 3.14. Every wrong-table edit
     * 3.13.4 fixed rewrote two rows and Apply called it done. This is the
     * same statement shape, handed to Apply as it is: a key that is not
     * this table's key. WRITTEN FOR 3.14 AND NOT YET RUN against a server
     * when it was committed; the same rule is run for real against SQLite
     * in {@code JdbcApplyTest}.
     */
    @Test
    @DisplayName("live: a statement that would change two rows is refused, both rows stand, and the session is back in autocommit holding no lock")
    void aStatementThatWouldChangeTwoRowsChangesNone() {
        try (DbClient client = client(); DbClient other = client()) {
            assertThat(client.open()).isNull();
            seed(client);
            run(client, "CREATE TABLE nmox_live_other.acct (code varchar(5), id int, body text);"
                    + " INSERT INTO nmox_live_other.acct VALUES ('a', 1, 'other a'), ('b', 1, 'other b');");
            TableInfo acct = new TableInfo("nmox_live_other", "", "acct", "TABLE");
            String twoRows = "UPDATE `nmox_live_other`.`acct` SET `body` = 'EDITED' WHERE `id` = 1;";
            List<List<String>> asSeeded = List.of(List.of("a", "other a"), List.of("b", "other b"));

            ApplyOutcome outcome = client.applyEdits(acct, List.of(twoRows), true);

            System.out.println("[live] " + outcome);
            assertThat(outcome).isEqualTo(ApplyOutcome.nothingChanged("Statement 1 of 1 would have changed 2 rows."
                    + " An edit may change exactly one. " + ROLLED_BACK));
            assertThat(rows(client, "SELECT code, body FROM nmox_live_other.acct ORDER BY code;")).isEqualTo(asSeeded);
            assertThat(rows(client, "SELECT @@autocommit;")).containsExactly(List.of("1"));
            assertThat(other.open()).isNull();
            assertThat(rows(other, "SELECT code, body FROM nmox_live_other.acct ORDER BY code;"))
                    .as("a second session reads both rows as they were").isEqualTo(asSeeded);
            run(other, "SET SESSION innodb_lock_wait_timeout = 2;"
                    + " UPDATE nmox_live_other.acct SET body = 'theirs' WHERE code = 'b';"
                    + " UPDATE nmox_live_other.acct SET body = 'other b' WHERE code = 'b';");

            // a batch is all or nothing: the good statement before the bad one is undone with it
            String good = "UPDATE `nmox_live`.`plain` SET `body` = 'EDITED' WHERE `id` = 1;";
            assertThat(client.applyEdits(acct, List.of(good, twoRows), true)).isEqualTo(ApplyOutcome.nothingChanged(
                    "Statement 2 of 2 would have changed 2 rows. An edit may change exactly one. " + ROLLED_BACK));
            assertThat(rows(other, "SELECT id, body FROM nmox_live.plain ORDER BY id;"))
                    .containsExactly(List.of("1", "one"), List.of("2", "two"));

            // a row that is gone
            assertThat(client.applyEdits(acct, List.of(
                    "UPDATE `nmox_live`.`plain` SET `body` = 'EDITED' WHERE `id` = 99;"), true).message())
                    .startsWith("Statement 1 of 1 matched 0 rows").endsWith(ROLLED_BACK);

            // the server's own refusal of a value
            run(client, "CREATE TABLE narrow (id int primary key, code varchar(3));"
                    + " INSERT INTO narrow VALUES (1, 'abc'); SET SESSION sql_mode = 'STRICT_ALL_TABLES';");
            ApplyOutcome tooLong = client.applyEdits(new TableInfo("nmox_live", "", "narrow", "TABLE"), List.of(good,
                    "UPDATE `nmox_live`.`narrow` SET `code` = 'too long' WHERE `id` = 1;"), true);
            System.out.println("[live] " + tooLong);
            assertThat(tooLong.state()).isEqualTo(ApplyOutcome.State.NOTHING_CHANGED);
            assertThat(tooLong.message()).startsWith("Statement 2 of 2 failed (").endsWith("). " + ROLLED_BACK);
            assertThat(rows(other, "SELECT id, body FROM nmox_live.plain ORDER BY id;"))
                    .containsExactly(List.of("1", "one"), List.of("2", "two"));
            assertThat(rows(client, "SELECT @@autocommit;")).containsExactly(List.of("1"));
        }
    }

    /**
     * Apply commits or rolls back its own transaction, so it must never
     * find itself inside someone else's. NOT YET RUN (3.14): what is asked
     * of the driver here is held against the shipped jar by
     * {@code DriverTransactionStateTest}, and against a server by this.
     */
    @Test
    @DisplayName("live: inside a typed START TRANSACTION, or with autocommit off, Apply runs nothing and the typed work is still the user's to end")
    void aTypedTransactionIsNotApplysToEnd() {
        try (DbClient client = client(); DbClient other = client()) {
            assertThat(client.open()).isNull();
            seed(client);
            TableInfo plain = new TableInfo("nmox_live", "", "plain", "TABLE");
            List<String> edit = List.of("UPDATE `nmox_live`.`plain` SET `body` = 'EDITED' WHERE `id` = 1;");
            assertThat(other.open()).isNull();

            for (String opened : List.of("START TRANSACTION;", "BEGIN;", "SET autocommit = 0;")) {
                run(client, opened + " UPDATE plain SET body = 'typed' WHERE id = 2;");

                ApplyOutcome outcome = client.applyEdits(plain, edit, true);

                System.out.println("[live] " + opened + " " + outcome);
                assertThat(outcome.state()).as(opened).isEqualTo(ApplyOutcome.State.NOTHING_CHANGED);
                assertThat(outcome.message()).as(opened).startsWith("This session is already inside a transaction");
                assertThat(rows(other, "SELECT id, body FROM plain ORDER BY id;"))
                        .as("%s the typed work was not committed, and the edit did not run", opened)
                        .containsExactly(List.of("1", "one"), List.of("2", "two"));
                assertThat(rows(client, "SELECT body FROM plain WHERE id = 2;"))
                        .as("%s and not rolled back", opened).containsExactly(List.of("typed"));
                run(client, "ROLLBACK; SET autocommit = 1;");
                assertThat(rows(client, "SELECT id, body FROM plain ORDER BY id;"))
                        .containsExactly(List.of("1", "one"), List.of("2", "two"));
            }
            assertThat(client.applyEdits(plain, edit, true).applied()).as("and afterwards Apply goes through").isTrue();
        }
    }

    /**
     * A MyISAM table ignores ROLLBACK. Apply still edits it, as it always
     * did, and a statement it has to refuse there is reported as what it
     * is. NOT YET RUN (3.14): the DDL's engine line and
     * {@code information_schema.ENGINES} are read as both servers document
     * them.
     */
    @Test
    @DisplayName("live: on a MyISAM table a refused statement is reported as changed and not undone, which is what happened")
    void aTableWithoutTransactionsIsNotCalledUnchanged() {
        try (DbClient client = client()) {
            assertThat(client.open()).isNull();
            seed(client);
            run(client, "CREATE TABLE flat (id int, body text) ENGINE=MyISAM;"
                    + " INSERT INTO flat VALUES (1, 'a'), (1, 'b'), (2, 'c');"
                    + " CREATE TABLE keyed_flat (id int primary key, body text) ENGINE=MyISAM;"
                    + " INSERT INTO keyed_flat VALUES (1, 'a');");
            TableInfo flat = new TableInfo("nmox_live", "", "flat", "TABLE");

            ApplyOutcome outcome = client.applyEdits(flat,
                    List.of("UPDATE `nmox_live`.`flat` SET `body` = 'EDITED' WHERE `id` = 1;"), true);

            System.out.println("[live] " + outcome);
            assertThat(outcome.state()).isEqualTo(ApplyOutcome.State.NOT_UNDONE);
            assertThat(outcome.message()).startsWith("Statement 1 of 1 would have changed 2 rows.")
                    .contains("could not be undone: flat is stored by the MyISAM engine, which has no transactions")
                    .doesNotContain("Nothing was changed");
            assertThat(rows(client, "SELECT id, body FROM flat ORDER BY id, body;"))
                    .as("the message is true: MyISAM kept both rows")
                    .containsExactly(List.of("1", "EDITED"), List.of("1", "EDITED"), List.of("2", "c"));
            assertThat(rows(client, "SELECT @@autocommit;")).containsExactly(List.of("1"));

            assertThat(editFirstRow(client, "SELECT * FROM keyed_flat;", 1, "edited"))
                    .as("a keyed MyISAM table is edited as before").hasSize(1);
            assertThat(rows(client, "SELECT body FROM keyed_flat;")).containsExactly(List.of("edited"));
        }
    }

    /**
     * The law a kind must pass before the tree shows it: what is listed
     * opens. 3.13.3 measured that MariaDB lists a temporary table and its
     * driver then has no columns for it, and left the kind out. 3.13.4
     * reads those columns from the server, so the kind is in; and on
     * MySQL, where nothing lists a temporary table, a query on one still
     * gets a grid that knows its key.
     */
    @Test
    @DisplayName("live: every table the tree lists opens its columns, and a temporary table is described and editable")
    void whatTheTreeListsOpens() {
        try (DbClient client = client()) {
            assertThat(client.open()).as("the server answers").isNull();
            seed(client);
            run(client, "CREATE TEMPORARY TABLE scratch (id int primary key, note text, n decimal(10,2) not null);"
                    + " INSERT INTO scratch VALUES (1, 'a', 1.5), (2, 'b', 2.5);");

            if (listsTemporaryTables()) {
                // MariaDB's own kind of table: it is a TABLE to the driver, and stays one
                run(client, "CREATE TABLE history (id int primary key, body text) WITH SYSTEM VERSIONING;");
            }

            List<TableInfo> listed = client.listTables();
            listed.forEach(t -> System.out.println("[live] " + t.name() + " = " + t.type()));

            if (listsTemporaryTables()) {
                assertThat(listed).extracting(TableInfo::name, TableInfo::type, TableInfo::kindLabel).containsExactly(
                        org.assertj.core.groups.Tuple.tuple("history", "TABLE", ""),
                        org.assertj.core.groups.Tuple.tuple("plain", "TABLE", ""),
                        org.assertj.core.groups.Tuple.tuple("scratch", "LOCAL TEMPORARY", "temporary table"),
                        org.assertj.core.groups.Tuple.tuple("plain_view", "VIEW", "view"));
            } else {
                assertThat(listed).extracting(TableInfo::name, TableInfo::type).containsExactly(
                        org.assertj.core.groups.Tuple.tuple("plain", "TABLE"),
                        org.assertj.core.groups.Tuple.tuple("plain_view", "VIEW"));
            }
            for (TableInfo t : listed) {
                assertThat(client.columns(t)).as("%s opens: its columns are read", t.name()).isNotEmpty();
            }

            for (String type : List.of("LOCAL TEMPORARY", "TABLE")) {
                assertThat(client.columns(new TableInfo("nmox_live", "", "scratch", type)))
                        .as("a temporary table's columns and key, asked for as %s", type)
                        .extracting(ColumnInfo::name, ColumnInfo::typeName, ColumnInfo::nullable,
                                ColumnInfo::primaryKey)
                        .containsExactly(
                                org.assertj.core.groups.Tuple.tuple("id", "INT", false, true),
                                org.assertj.core.groups.Tuple.tuple("note", "TEXT", true, false),
                                org.assertj.core.groups.Tuple.tuple("n", "DECIMAL", false, false));
            }

            assertThat(editFirstRow(client, "SELECT * FROM scratch ORDER BY id;", 1, "edited")).containsExactly(
                    "UPDATE `nmox_live`.`scratch` SET `note` = 'edited' WHERE `id` = 1;");
            assertThat(rows(client, "SELECT id, note FROM scratch ORDER BY id;"))
                    .containsExactly(List.of("1", "edited"), List.of("2", "b"));
            assertThat(gate(client, "SELECT * FROM plain_view;").reason())
                    .isEqualTo("Read-only — plain_view is a view");
            for (String renamed : List.of("SELECT id + 1 AS id, body FROM plain;",
                    "SELECT id + 1 AS 'id', body FROM plain;", "SELECT id + 1 `id`, body FROM plain;")) {
                assertThat(gate(client, renamed).reason()).as(renamed)
                        .isEqualTo("Read-only — the id shown here is not the id column of the table");
            }
        }
    }

    /**
     * Ledger 145's first line. 3.13.3 held only that nothing broke out:
     * under NO_BACKSLASH_ESCAPES the doubled backslash was stored as two.
     * The gate now reads the session's mode when it arms the edit, and
     * the value is stored as typed in both.
     */
    @Test
    @DisplayName("live: a typed value with a backslash is stored as typed and edits one row, in either backslash mode")
    void aBackslashValueIsStoredAsTyped() {
        for (String mode : List.of("", "NO_BACKSLASH_ESCAPES", "ANSI")) {
            try (DbClient client = client()) {
                assertThat(client.open()).isNull();
                seed(client);
                run(client, "SET SESSION sql_mode = '" + mode + "';");
                assertThat(client.backslashEscapes()).as("the session's mode is read: [%s]", mode)
                        .isEqualTo(!mode.equals("NO_BACKSLASH_ESCAPES"));

                for (String typed : List.of("C:\\", "x\\'; DELETE FROM plain WHERE id = 2; --",
                        "C:\\Users\\ann", "\\\\", "é\\ü", "no backslash, it's plain")) {
                    List<String> statements = editFirstRow(client, "SELECT id, body FROM plain ORDER BY id;", 1,
                            typed);

                    assertThat(statements).as("[%s] one statement", mode).hasSize(1);
                    if (mode.equals("NO_BACKSLASH_ESCAPES")) {
                        assertThat(statements.get(0)).as("no backslash inside a literal").doesNotContain("\\");
                    }
                    assertThat(rows(client, "SELECT id, body FROM plain ORDER BY id;"))
                            .as("[%s] stored as typed, and row 2 is untouched", mode)
                            .containsExactly(List.of("1", typed), List.of("2", "two"));
                }
            }
        }
    }

    /**
     * The mode is read when the grid loads and Apply runs later. If the
     * session's mode is different by then (a {@code SET} in the console, a
     * reconnect onto the server's default), a statement written for "no
     * escapes" is still right, because it holds no backslash. The other
     * crossing is the one 3.13.3 and 3.13.4 measured: run as written, the
     * value was kept with its backslash doubled (ledger 146). Since 3.14
     * Apply reads the mode again inside its transaction: that statement is
     * not run, the session's edits are kept, and the next preview shows the
     * statement rewritten for the mode the session is in. The assertions
     * on Apply here were WRITTEN FOR 3.14 AND NOT YET RUN against a server
     * when they were committed; the last block is the old measurement,
     * kept, of what the console path still does with that statement.
     */
    @Test
    @DisplayName("live: when the backslash mode changes between the grid and Apply, nothing runs until the statement has been rewritten and shown")
    void aModeThatChangedBeforeApply() {
        try (DbClient client = client()) {
            assertThat(client.open()).isNull();
            seed(client);
            TableInfo plain = new TableInfo("nmox_live", "", "plain", "TABLE");
            List<ColumnInfo> columns = client.columns(plain);
            String hostile = "x\\'; DELETE FROM plain WHERE id = 2; --";
            List<List<String>> asSeeded = List.of(List.of("1", "one"), List.of("2", "two"));

            // written for no escapes, applied in the default mode: right as it is, and not asked about
            String forNoEscapes = UpdateBuilder.update(engine(), plain, columns, List.of("id", "body"),
                    List.of("1", "one"), java.util.Map.of(1, hostile), false);
            run(client, "SET SESSION sql_mode = '';");
            assertThat(client.applyEdits(plain, List.of(forNoEscapes), false).applied()).isTrue();
            assertThat(rows(client, "SELECT id, body FROM plain ORDER BY id;"))
                    .as("written for no escapes, run in the default mode: stored as typed")
                    .containsExactly(List.of("1", hostile), List.of("2", "two"));
            run(client, "UPDATE plain SET body = 'one' WHERE id = 1;");

            // the crossing: armed in the default mode, the mode moves, then Apply
            EditGate.Decision armed = gate(client, "SELECT id, body FROM plain ORDER BY id;");
            assertThat(armed.reason()).isNull();
            armed.session().edit(0, 1, hostile);
            List<String> shown = armed.session().statements(engine());
            assertThat(shown).hasSize(1);
            assertThat(shown.get(0)).as("written for the default mode: the backslash is doubled inside a literal")
                    .contains("'x\\\\''; DELETE");
            run(client, "SET SESSION sql_mode = 'NO_BACKSLASH_ESCAPES';");

            ApplyOutcome refused = armed.session().applyTo(client, shown);

            System.out.println("[live] " + refused);
            assertThat(refused.state()).isEqualTo(ApplyOutcome.State.REWRITE_NEEDED);
            assertThat(refused.message()).startsWith("The session's sql_mode changed after this grid was loaded")
                    .contains("Nothing was run.");
            assertThat(rows(client, "SELECT id, body FROM plain ORDER BY id;")).as("nothing ran").isEqualTo(asSeeded);
            assertThat(rows(client, "SELECT @@autocommit;")).containsExactly(List.of("1"));
            assertThat(armed.session().dirtyCount()).as("the edit is kept").isEqualTo(1);

            List<String> rewritten = armed.session().statements(engine());
            System.out.println("[live] " + rewritten);
            assertThat(rewritten).as("the next preview shows a different statement").isNotEqualTo(shown);
            assertThat(rewritten.get(0)).as("with no backslash inside a literal").doesNotContain("\\");
            assertThat(armed.session().applyTo(client, rewritten).applied()).isTrue();
            assertThat(rows(client, "SELECT id, body FROM plain ORDER BY id;"))
                    .as("and that one stores the value as typed, in the mode the session is in")
                    .containsExactly(List.of("1", hostile), List.of("2", "two"));

            // back the other way: the session escapes again, and the rewritten statement is still right
            run(client, "UPDATE plain SET body = 'one' WHERE id = 1; SET SESSION sql_mode = '';");
            assertThat(armed.session().applyTo(client, rewritten).applied()).isTrue();
            assertThat(rows(client, "SELECT id, body FROM plain ORDER BY id;"))
                    .containsExactly(List.of("1", hostile), List.of("2", "two"));

            // what Apply no longer does (measured in 3.13.3 and 3.13.4): the statement written for
            // the default mode, run without escapes through the console, keeps the backslash twice
            run(client, "UPDATE plain SET body = 'one' WHERE id = 1; SET SESSION sql_mode = 'NO_BACKSLASH_ESCAPES';");
            List<QueryResult> ran = client.runConsole(shown.get(0), 10);
            assertThat(ran).as("one statement reached the server").hasSize(1);
            assertThat(ran.get(0).error()).isNull();
            assertThat(ran.get(0).updateCount()).isEqualTo(1);
            assertThat(rows(client, "SELECT id, body FROM plain ORDER BY id;"))
                    .as("the console path: the backslash is kept twice, row 2 stands")
                    .containsExactly(List.of("1", "x\\\\'; DELETE FROM plain WHERE id = 2; --"), List.of("2", "two"));
        }
    }

    /**
     * Found by running what ledger 145 said had not been run. Before
     * 3.13.4 the gate described the table of that NAME in the
     * connection's own database. Measured on MariaDB 11.8 and MySQL 8.4,
     * one cell edited each time: a table in another database named in
     * full, the same table after {@code USE}, and a keyless temporary
     * copy over a real table each had two rows rewritten, by the key of a
     * table the rows did not come from.
     */
    @Test
    @DisplayName("live: an edit reaches the table its rows came from: another database, a moved session, a temporary copy")
    void anEditReachesTheTableItsRowsCameFrom() {
        try (DbClient client = client()) {
            assertThat(client.open()).isNull();
            seed(client);
            run(client, "CREATE TABLE acct (id int primary key, body text);"
                    + " INSERT INTO acct VALUES (1, 'live row');"
                    + " CREATE TABLE nmox_live_other.acct (code varchar(5), id int, body text);"
                    + " INSERT INTO nmox_live_other.acct VALUES ('a', 1, 'other a'), ('b', 1, 'other b');"
                    + " CREATE TABLE nmox_live_other.keyed (code varchar(5) primary key, id int, body text);"
                    + " INSERT INTO nmox_live_other.keyed VALUES ('a', 1, 'keyed a'), ('b', 1, 'keyed b');");

            // named in full, in another database
            assertThat(gate(client, "SELECT * FROM nmox_live_other.acct;").reason())
                    .as("the table the rows came from has no key; nmox_live.acct's is not its key")
                    .isEqualTo("Read-only — no primary key on acct");
            assertThat(editFirstRow(client, "SELECT * FROM nmox_live_other.keyed ORDER BY code;", 2, "EDITED"))
                    .containsExactly("UPDATE `nmox_live_other`.`keyed` SET `body` = 'EDITED' WHERE `code` = 'a';");
            assertThat(rows(client, "SELECT code, body FROM nmox_live_other.keyed ORDER BY code;"))
                    .containsExactly(List.of("a", "EDITED"), List.of("b", "keyed b"));

            // the session moved to the other database
            run(client, "USE nmox_live_other;");
            assertThat(gate(client, "SELECT * FROM acct;").reason())
                    .isEqualTo("Read-only — no primary key on acct");
            EditGate.Decision moved = gate(client, "SELECT * FROM keyed ORDER BY code;");
            assertThat(moved.reason()).isNull();
            moved.session().edit(1, 2, "EDITED TOO");
            List<String> statements = moved.session().statements(engine());
            assertThat(statements).containsExactly(
                    "UPDATE `nmox_live_other`.`keyed` SET `body` = 'EDITED TOO' WHERE `code` = 'b';");
            run(client, "USE nmox_live;");
            assertThat(client.runConsole(statements.get(0), 10).get(0).updateCount())
                    .as("the statement names its database, so it holds after the session moves again").isEqualTo(1);
            assertThat(rows(client, "SELECT code, body FROM nmox_live_other.keyed ORDER BY code;"))
                    .containsExactly(List.of("a", "EDITED"), List.of("b", "EDITED TOO"));

            // a temporary copy with no key, over the real table
            run(client, "CREATE TEMPORARY TABLE acct (id int, body text);"
                    + " INSERT INTO acct VALUES (1, 'temp a'), (1, 'temp b');");
            assertThat(rows(client, "SELECT * FROM acct;")).as("a query reads the temporary table").hasSize(2);
            assertThat(gate(client, "SELECT * FROM acct;").reason())
                    .as("and the gate describes the temporary table, which has no key")
                    .isEqualTo("Read-only — no primary key on acct");

            // a temporary table with a key takes the edit, and the real table is untouched
            run(client, "DROP TEMPORARY TABLE acct; CREATE TEMPORARY TABLE acct (id int primary key, body text);"
                    + " INSERT INTO acct VALUES (1, 'temp row');");
            assertThat(editFirstRow(client, "SELECT * FROM acct;", 1, "C:\\tmp")).hasSize(1);
            assertThat(rows(client, "SELECT body FROM acct;")).containsExactly(List.of("C:\\tmp"));
            run(client, "DROP TEMPORARY TABLE acct;");
            assertThat(rows(client, "SELECT body FROM acct;")).as("the real table was never written")
                    .containsExactly(List.of("live row"));
        }
    }

    /**
     * JDBC reads the table name it is given as a LIKE pattern, in which an
     * underscore stands for any one character.
     */
    @Test
    @DisplayName("live: a table with an underscore in its name is described by its own columns only")
    void anUnderscoreIsNotAWildcard() {
        try (DbClient client = client()) {
            assertThat(client.open()).isNull();
            seed(client);
            run(client, "CREATE TABLE a_b (id int primary key, body text);"
                    + " CREATE TABLE a1b (id varchar(5), other int);"
                    + " CREATE TABLE `a%b` (pct int primary key);");

            assertThat(client.columns(new TableInfo("nmox_live", "", "a_b", "TABLE")))
                    .extracting(ColumnInfo::name, ColumnInfo::typeName, ColumnInfo::primaryKey).containsExactly(
                            org.assertj.core.groups.Tuple.tuple("id", "INT", true),
                            org.assertj.core.groups.Tuple.tuple("body", "TEXT", false));
            assertThat(client.columns(new TableInfo("nmox_live", "", "a%b", "TABLE")))
                    .extracting(ColumnInfo::name).containsExactly("pct");
            assertThat(client.columns(new TableInfo("nmox_live", "", "a1b", "TABLE")))
                    .extracting(ColumnInfo::name).containsExactly("id", "other");
        }
    }
}
