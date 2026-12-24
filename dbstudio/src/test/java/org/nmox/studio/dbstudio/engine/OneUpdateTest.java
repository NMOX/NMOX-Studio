package org.nmox.studio.dbstudio.engine;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.dbstudio.model.ColumnInfo;
import org.nmox.studio.dbstudio.model.DbEngine;
import org.nmox.studio.dbstudio.model.TableInfo;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The reader Apply puts every statement through before any of them runs
 * (ledger 146, the 3.14 review). What it has to get right is where a
 * literal ENDS, as the session that will run the text sees it; the
 * statements that follow were each measured against a real server, and
 * {@code PostgresLiveTest} and {@code MySqlFamilyLive} run them there.
 */
class OneUpdateTest {

    private static final OneUpdate.Reading PG_CONFORMING = OneUpdate.Reading.postgres(true);
    private static final OneUpdate.Reading PG_ESCAPING = OneUpdate.Reading.postgres(false);
    private static final OneUpdate.Reading MY_DEFAULT = OneUpdate.Reading.mySql(true, false);
    private static final OneUpdate.Reading MY_NO_ESCAPES = OneUpdate.Reading.mySql(false, false);
    private static final OneUpdate.Reading MY_ANSI = OneUpdate.Reading.mySql(true, true);
    private static final OneUpdate.Reading SQLITE = OneUpdate.Reading.SQLITE;

    private static final List<OneUpdate.Reading> EVERY = List.of(PG_CONFORMING, PG_ESCAPING, MY_DEFAULT,
            MY_NO_ESCAPES, MY_ANSI, OneUpdate.Reading.mySql(false, true), SQLITE);

    /** PostgreSQL 16, standard_conforming_strings=off: three statements, the middle one a COMMIT. */
    private static final String PG_SMUGGLE = "UPDATE \"review_s\".\"t\" SET \"body\" = 'x\\''; COMMIT;"
            + " DELETE FROM review_s.t WHERE id = 2; --' WHERE \"id\" = 1;";

    /** MariaDB 11 and MySQL 8.4 on a URL with allowMultiQueries=true: the same. */
    private static final String MY_SMUGGLE = "UPDATE `review_db`.`t` SET `body` = '\\''; COMMIT;"
            + " DELETE FROM review_db.t WHERE id = 2; -- ' WHERE `id` = 1;";

    @Test
    @DisplayName("the statement that kept its changes behind a COMMIT is one UPDATE to the console and to a conforming session, and NOT to the session that ran it")
    void theSmuggledCommitIsReadAsTheSessionReadsIt() {
        assertThat(SqlSplitter.split(PG_SMUGGLE)).as("the console's reading").hasSize(1);
        assertThat(OneUpdate.reads(PG_SMUGGLE, PG_CONFORMING))
                .as("with standard_conforming_strings on it IS one literal: a backslash is itself").isTrue();
        assertThat(OneUpdate.reads(PG_SMUGGLE, PG_ESCAPING))
                .as("off, \\' does not close the quote, the next one does, and a COMMIT follows").isFalse();

        assertThat(SqlSplitter.split(MY_SMUGGLE)).hasSize(1);
        assertThat(OneUpdate.reads(MY_SMUGGLE, MY_NO_ESCAPES)).isTrue();
        assertThat(OneUpdate.reads(MY_SMUGGLE, MY_DEFAULT)).as("MySQL's default mode escapes").isFalse();
    }

    @Test
    @DisplayName("when the session will not say how it reads its quotes, every reading has to agree, and no reading at all is a refusal")
    void everyReadingMustAgree() {
        assertThat(OneUpdate.reads(PG_SMUGGLE, List.of(PG_CONFORMING, PG_ESCAPING))).isFalse();
        assertThat(OneUpdate.reads(PG_SMUGGLE, List.of(PG_ESCAPING, PG_CONFORMING))).isFalse();
        assertThat(OneUpdate.reads(PG_SMUGGLE, List.of(PG_CONFORMING))).isTrue();
        assertThat(OneUpdate.reads("UPDATE t SET b = 'x' WHERE id = 1;", List.of())).isFalse();
        assertThat(OneUpdate.reads(null, SQLITE)).isFalse();
    }

    @Test
    @DisplayName("everything UpdateBuilder writes is one UPDATE under the reading it was written for, hostile values included")
    void whatTheBuilderWritesIsAccepted() {
        TableInfo table = new TableInfo("shop", "public", "we\"ird`t", "TABLE");
        List<ColumnInfo> columns = List.of(new ColumnInfo("id", "INT", 0, false, true),
                new ColumnInfo("bo\"dy`", "TEXT", 0, true, false),
                new ColumnInfo("n", "DECIMAL", 0, true, false),
                new ColumnInfo("ok", "BOOLEAN", 0, true, false));
        List<String> names = List.of("id", "bo\"dy`", "n", "ok");
        List<String> row = List.of("7", "old", "1", "TRUE");
        List<String> hostile = List.of("plain", "it's", "x\\'; COMMIT; DELETE FROM t; --", "C:\\", "a\\\\b\\",
                "'; DROP TABLE t; --", "\"; DELETE FROM t; --", "`; DELETE FROM t; #", "/* x */ -- y", "$$a$$",
                "line\nbreak", "", "\\", "''", "\\'\\'");
        for (String value : hostile) {
            for (String number : List.of("-1.5E+10", "+3", "0")) {
                Map<Integer, String> edits = new java.util.HashMap<>();
                edits.put(1, value);
                edits.put(2, number);
                edits.put(3, "false");

                String pg = UpdateBuilder.update(DbEngine.POSTGRES, table, columns, names, row, edits);
                assertThat(OneUpdate.reads(pg, List.of(PG_CONFORMING, PG_ESCAPING)))
                        .as("PostgreSQL, under either setting: %s", pg).isTrue();

                String sqlite = UpdateBuilder.update(DbEngine.SQLITE, table, columns, names, row, edits);
                assertThat(OneUpdate.reads(sqlite, SQLITE)).as(sqlite).isTrue();

                for (DbEngine family : List.of(DbEngine.MYSQL, DbEngine.MARIADB)) {
                    String escaping = UpdateBuilder.update(family, table, columns, names, row, edits, true);
                    assertThat(OneUpdate.reads(escaping, List.of(MY_DEFAULT, MY_ANSI)))
                            .as("written for the default mode: %s", escaping).isTrue();
                    String concat = UpdateBuilder.update(family, table, columns, names, row, edits, false);
                    assertThat(OneUpdate.reads(concat, EVERY.subList(2, 6)))
                            .as("written with no backslash in a literal, it reads the same in all four: %s", concat)
                            .isTrue();
                }
            }
        }
        Map<Integer, String> toNull = new java.util.HashMap<>();
        toNull.put(1, null);
        assertThat(OneUpdate.reads(UpdateBuilder.update(DbEngine.POSTGRES, table, columns, names, row, toNull),
                PG_ESCAPING)).as("SET … = NULL").isTrue();
    }

    @Test
    @DisplayName("a second statement, a comment, or anything after the semicolon is refused under every reading")
    void moreThanOneStatementIsRefused() {
        for (String text : List.of(
                "UPDATE t SET b = 'x' WHERE id = 1; DELETE FROM t",
                "UPDATE t SET b = 'x' WHERE id = 1; COMMIT;",
                "UPDATE t SET b = 'x' WHERE id = 1;;",
                "UPDATE t SET b = 'x' WHERE id = 1; x",
                "UPDATE t SET b = 'x' -- WHERE id = 1",
                "UPDATE t SET b = 'x' # WHERE id = 1",
                "UPDATE t SET b = 'x' /* WHERE id = 1 */",
                "UPDATE t SET b = 'x' /*! , c = 1 */ WHERE id = 1",
                "UPDATE t SET b = $$x; COMMIT; $$ WHERE id = 1",
                "UPDATE t SET b = $tag$x$tag$ WHERE id = 1",
                "UPDATE t SET b = [x] WHERE id = 1",
                "UPDATE t SET b = 'x' WHERE id = 1 \\g",
                "UPDATE t SET b = 'never closed WHERE id = 1",
                "UPDATE t SET \"b = 1 WHERE id = 1",
                "UPDATE",
                "UPDATEt SET b = 1",
                "DELETE FROM t WHERE id = 1",
                "SELECT 1",
                "COMMIT",
                "",
                "   ")) {
            for (OneUpdate.Reading reading : EVERY) {
                assertThat(OneUpdate.reads(text, reading)).as("%s under %s", text, reading).isFalse();
            }
        }
    }

    @Test
    @DisplayName("one UPDATE, with or without its semicolon, in any case, with blank space around it, is accepted under every reading")
    void oneUpdateIsAccepted() {
        for (String text : List.of(
                "UPDATE t SET b = 'x' WHERE id = 1",
                "UPDATE t SET b = 'x' WHERE id = 1;",
                "  update t set b = 'x' where id = 1 ;  \n",
                "UPDATE t SET b = 'a;b--c#d/*e*/' WHERE id = 1;",
                "UPDATE t SET b = 'it''s', c = -1.5E+10, d = NULL WHERE id = 1 AND e = TRUE;",
                "UPDATE\tt\nSET b = 'x'\r\nWHERE id = 1;")) {
            for (OneUpdate.Reading reading : EVERY) {
                assertThat(OneUpdate.reads(text, reading)).as("%s under %s", text, reading).isTrue();
            }
        }
    }

    @Test
    @DisplayName("each kind of quote is read as its own engine reads it")
    void eachQuoteIsReadByItsEngine() {
        // E'…' always escapes on PostgreSQL, whatever the setting; a bare E is a prefix, a name ending in e is not
        String escapeString = "UPDATE t SET b = E'x\\'; DELETE FROM t; --' WHERE id = 1";
        assertThat(OneUpdate.reads(escapeString, PG_CONFORMING)).as("one literal: \\' is a quote inside").isTrue();
        assertThat(OneUpdate.reads(escapeString, PG_ESCAPING)).isTrue();
        assertThat(OneUpdate.reads(escapeString, SQLITE)).as("SQLite has no E strings: the quote closes").isFalse();
        assertThat(OneUpdate.reads("UPDATE t SET b = E'x\\' WHERE id = 1", PG_CONFORMING))
                .as("and so this one never closes").isFalse();
        assertThat(OneUpdate.reads("UPDATE t SET b = name'x\\'; DELETE FROM t; --' WHERE id = 1", PG_CONFORMING))
                .as("not an E string: the e belongs to a word").isFalse();

        // a doubled quote is one quote under every reading, and an escaped backslash does not escape the quote
        assertThat(OneUpdate.reads("UPDATE t SET b = 'x\\\\' WHERE id = 1", MY_DEFAULT)).isTrue();
        assertThat(OneUpdate.reads("UPDATE t SET b = 'x\\\\'; DELETE FROM t; --' WHERE id = 1", MY_DEFAULT)).isFalse();
        assertThat(OneUpdate.reads("UPDATE t SET b = 'x\\' WHERE id = 1", MY_DEFAULT)).as("never closes").isFalse();
        assertThat(OneUpdate.reads("UPDATE t SET b = 'x\\' WHERE id = 1", MY_NO_ESCAPES)).isTrue();

        // "…" is a string on MySQL (it escapes with the mode) and an identifier under ANSI_QUOTES and elsewhere
        String doubleQuoted = "UPDATE t SET b = \"a\\\"; DELETE FROM t; --\" WHERE id = 1";
        assertThat(OneUpdate.reads(doubleQuoted, MY_DEFAULT)).as("one string").isTrue();
        assertThat(OneUpdate.reads(doubleQuoted, MY_ANSI)).as("an identifier that closes at the first quote").isFalse();
        assertThat(OneUpdate.reads(doubleQuoted, MY_NO_ESCAPES)).isFalse();
        assertThat(OneUpdate.reads(doubleQuoted, PG_ESCAPING)).as("PostgreSQL never escapes in an identifier").isFalse();
        assertThat(OneUpdate.reads("UPDATE \"a\"\"b;c\" SET b = 1", PG_CONFORMING)).isTrue();

        // a backtick quotes on MySQL and SQLite; PostgreSQL has no such quote
        String backticked = "UPDATE `a``b;c` SET b = 1";
        assertThat(OneUpdate.reads(backticked, MY_DEFAULT)).isTrue();
        assertThat(OneUpdate.reads(backticked, SQLITE)).isTrue();
        assertThat(OneUpdate.reads(backticked, PG_CONFORMING)).isFalse();
        assertThat(OneUpdate.reads("UPDATE `a\\` SET b = 1", MY_DEFAULT)).as("no escapes inside backticks").isTrue();
    }
}
