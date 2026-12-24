package org.nmox.studio.dbstudio.engine;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Which character-set settings of a session an edit is held to. The live
 * suites reach the refusal on both servers ({@code MySqlFamilyLive}); here
 * each setting is set wrong alone, which no server lets a test do for
 * {@code collation_connection}.
 */
class SessionCharsetTest {

    private static final List<String> SETTINGS = List.of("character_set_client", "character_set_connection",
            "collation_connection", "character_set_results");

    /** What a MySQL-family session that answers these four values is held to. */
    private static SessionCharset problem(Connection sqlite, List<String> asked, String... answers) {
        StringBuilder row = new StringBuilder("SELECT ");
        for (int i = 0; i < answers.length; i++) {
            row.append(i == 0 ? "" : ", ").append(answers[i] == null ? "NULL" : "'" + answers[i] + "'");
        }
        return SessionCharset.problem(JdbcCoreTest.answering(sqlite, sql -> {
            asked.add(sql);
            return row.toString();
        }), true);
    }

    private static Connection memory(Path dir) throws SQLException {
        return DriverManager.getConnection("jdbc:sqlite:" + dir.resolve("c.db"));
    }

    @Test
    @DisplayName("all four MySQL settings have to be utf8mb4, and each is caught alone, by its own name")
    void eachSettingIsHeldAlone(@TempDir Path dir) throws SQLException {
        List<String> asked = new ArrayList<>();
        try (Connection c = memory(dir)) {
            assertThat(problem(c, asked, "utf8mb4", "utf8mb4", "utf8mb4_uca1400_ai_ci", "utf8mb4")).isNull();
            assertThat(asked).as("one round trip").hasSize(1);
            for (int wrong = 0; wrong < SETTINGS.size(); wrong++) {
                for (String value : new String[]{"latin1", "utf8mb3", "utf8", "binary", "utf8mb3_unicode_ci"}) {
                    String[] answers = {"utf8mb4", "utf8mb4", "utf8mb4_bin", "utf8mb4"};
                    answers[wrong] = value;
                    assertThat(problem(c, asked, answers)).as("%s = %s", SETTINGS.get(wrong), value)
                            .isEqualTo(new SessionCharset(SETTINGS.get(wrong), value));
                }
            }
        }
    }

    @Test
    @DisplayName("a setting that was not answered is unread, and NULL for the results is a value: bytes as stored")
    void whatIsNotAnsweredIsNotUtf8(@TempDir Path dir) throws SQLException {
        List<String> asked = new ArrayList<>();
        try (Connection c = memory(dir)) {
            SessionCharset unread = problem(c, asked, "utf8mb4", null, "utf8mb4_bin", "utf8mb4");
            assertThat(unread).isEqualTo(new SessionCharset("character_set_connection", ""));
            assertThat(unread.read()).isFalse();
            SessionCharset raw = problem(c, asked, "utf8mb4", "utf8mb4", "utf8mb4_bin", null);
            assertThat(raw).isEqualTo(new SessionCharset("character_set_results", "NULL"));
            assertThat(raw.read()).isTrue();
            assertThat(SessionCharset.problem(c, true)).as("a server that refuses the question")
                    .isEqualTo(new SessionCharset(String.join(", ", SETTINGS), ""));

            assertThat(EditGate.charsetReason(null)).isNull();
            assertThat(EditGate.charsetReason(raw)).isEqualTo("Read-only \u2014 this session's character_set_results"
                    + " is NULL, so the text shown here may not be the text the table stores; run SET NAMES utf8mb4"
                    + " in the console, then run the query again");
            assertThat(EditGate.charsetReason(unread)).isEqualTo("Read-only \u2014 this session's"
                    + " character_set_connection could not be read, so DB Studio cannot tell whether the text shown"
                    + " here is the text the table stores");
        }
    }

    @Test
    @DisplayName("PostgreSQL is held to UTF8 and to no other name for it")
    void postgresHasOneName(@TempDir Path dir) throws SQLException {
        try (Connection c = memory(dir)) {
            assertThat(SessionCharset.problem(JdbcCoreTest.answering(c, sql -> "SELECT 'UTF8'"), false)).isNull();
            for (String other : new String[]{"UNICODE", "SQL_ASCII", "LATIN1", "utf8mb4"}) {
                assertThat(SessionCharset.problem(JdbcCoreTest.answering(c, sql -> "SELECT '" + other + "'"), false))
                        .isEqualTo(new SessionCharset("client_encoding", other));
            }
            assertThat(SessionCharset.problem(JdbcCoreTest.answering(c, sql -> "SELECT NULL"), false).read()).isFalse();
        }
    }

}
