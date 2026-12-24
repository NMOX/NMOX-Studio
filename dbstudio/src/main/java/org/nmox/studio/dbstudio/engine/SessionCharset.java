package org.nmox.studio.dbstudio.engine;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Locale;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * Whether the letters of an in-grid edit are the same letters on both
 * sides: the text a grid shows, the statement Apply sends, and what the
 * server makes of each.
 *
 * <p><b>Why four settings and not one.</b> A MySQL or MariaDB session
 * converts text at three places, each with a setting of its own. What
 * the server reads a statement as is {@code character_set_client}; what
 * it converts the statement's literals to before it compares or stores
 * them is {@code character_set_connection}, which
 * {@code collation_connection} moves as well; and what it converts a
 * result to is {@code character_set_results}. Apply asked the first
 * alone. Measured in the third review of 3.14 on MariaDB 11.8 and
 * MySQL 8.4, each with {@code character_set_client} still utf8mb4: under
 * {@code SET character_set_connection = latin1}, and under
 * {@code SET collation_connection = utf8mb3_unicode_ci}, a typed value
 * was stored with question marks in it, and an edit of the row keyed
 * {@code 日本} changed the row keyed {@code ??}, both reported as
 * "Applied".
 *
 * <p><b>Why only utf8mb4.</b> {@code utf8mb3} (which {@code utf8} is a
 * name for) has no four-byte letters. Under {@code SET NAMES utf8mb3} a
 * key that is an emoji was shown as a plain {@code ?}, and the edit of
 * its row changed the row whose key really is {@code ?} (same review,
 * both servers). MariaDB Connector/J opens every session as utf8mb4, so
 * nobody who has not changed the setting is refused.
 *
 * <p>{@code collation_connection} is read as well as the character set
 * it implies: the two cannot disagree on the servers tested, and reading
 * both costs nothing in the one query.
 *
 * <p>PostgreSQL has one setting, {@code client_encoding}, and pgJDBC
 * closes the connection when it becomes anything but {@code UTF8}, the
 * alias {@code UNICODE} included (measured, 42.7.15 against PostgreSQL
 * 16), so {@code UTF8} is the only value that can be seen there.
 *
 * @param setting the setting that is not UTF-8, by the server's name for
 *                it, or the settings that could not be read
 * @param value   what it is set to; empty when it could not be read
 */
record SessionCharset(String setting, String value) {

    private static final Logger LOG = Logger.getLogger(SessionCharset.class.getName());

    /** What {@code SET NAMES} sets, in the order they are asked; the names are the server's. */
    private static final List<String> MYSQL_SETTINGS = List.of("character_set_client",
            "character_set_connection", "collation_connection", "character_set_results");

    /** One round trip for all of them. */
    static final String MYSQL_QUESTION = "SELECT @@character_set_client, @@character_set_connection,"
            + " @@collation_connection, @@character_set_results";

    /** Puts all of {@link #MYSQL_SETTINGS} right (run on both servers through the bundled driver). */
    static final String MYSQL_REMEDY = "SET NAMES utf8mb4";

    static final String POSTGRES_SETTING = "client_encoding";

    static final String POSTGRES_REMEDY = "SET client_encoding = 'UTF8'";

    /** False when the server would not say. */
    boolean read() {
        return !value.isEmpty();
    }

    /**
     * What stands between this session and UTF-8, or null when nothing
     * does. A question that failed, and a part of the answer that was
     * not there, is an answer that is not {@link #read()}.
     */
    static SessionCharset problem(Connection connection, boolean mySqlFamily) {
        if (!mySqlFamily) {
            return postgresProblem(connection);
        }
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery(MYSQL_QUESTION)) {
            if (!rs.next()) {
                return new SessionCharset(String.join(", ", MYSQL_SETTINGS), "");
            }
            for (int i = 0; i < MYSQL_SETTINGS.size(); i++) {
                String setting = MYSQL_SETTINGS.get(i);
                String value = rs.getString(i + 1);
                if (value == null && setting.equals("character_set_results")) {
                    // not "unread": NULL is a value here, "send the bytes as each column stores them"
                    return new SessionCharset(setting, "NULL");
                }
                if (value == null || value.isBlank()) {
                    return new SessionCharset(setting, "");
                }
                if (!isUtf8mb4(value)) {
                    return new SessionCharset(setting, value.trim());
                }
            }
            return null;
        } catch (SQLException | RuntimeException e) {
            LOG.log(Level.FINE, "the session's character sets were not readable", e);
            return new SessionCharset(String.join(", ", MYSQL_SETTINGS), "");
        }
    }

    private static SessionCharset postgresProblem(Connection connection) {
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SHOW client_encoding")) {
            String value = rs.next() ? rs.getString(1) : null;
            if (value == null || value.isBlank()) {
                return new SessionCharset(POSTGRES_SETTING, "");
            }
            return "UTF8".equalsIgnoreCase(value.trim()) ? null
                    : new SessionCharset(POSTGRES_SETTING, value.trim());
        } catch (SQLException | RuntimeException e) {
            LOG.log(Level.FINE, "client_encoding was not readable", e);
            return new SessionCharset(POSTGRES_SETTING, "");
        }
    }

    /** A character set named utf8mb4, or a collation of it ({@code utf8mb4_0900_ai_ci}). */
    private static boolean isUtf8mb4(String value) {
        String name = value.trim().toLowerCase(Locale.ROOT);
        int underscore = name.indexOf('_');
        return (underscore < 0 ? name : name.substring(0, underscore)).equals("utf8mb4");
    }

    private static final Pattern MOVES_IT = Pattern.compile(
            "\\bnames\\b|\\bcharset\\b|character_set|character\\s+set|collation_connection",
            Pattern.CASE_INSENSITIVE);

    /** {@code SET} as the first word, past comments, and inside the {@code /*!40101 … }form a dump writes. */
    private static final Pattern BEGINS_WITH_SET = Pattern.compile(
            "(?:\\s++|--[^\\n]*+\\n|#[^\\n]*+\\n|/\\*!\\d*+|/\\*(?!!)(?:[^*]|\\*(?!/))*+\\*/)*+SET\\b",
            Pattern.CASE_INSENSITIVE);

    /**
     * Whether a console statement is a {@code SET} that can move these
     * settings. A grid read before one in the same script was read under
     * settings nobody asked about in time, so it is not edited
     * ({@link JdbcCore#runStatements}).
     */
    static boolean moves(String statement) {
        return statement != null && BEGINS_WITH_SET.matcher(statement).lookingAt()
                && MOVES_IT.matcher(statement).find();
    }
}
