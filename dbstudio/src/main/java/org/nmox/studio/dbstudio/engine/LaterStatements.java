package org.nmox.studio.dbstudio.engine;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.nmox.studio.dbstudio.model.DbEngine;

/**
 * Which console statements leave the grids read before them editable.
 *
 * <p><b>Why.</b> A grid shows rows; the edit gate asks which table they
 * came from when the whole script is over, and Apply writes that name
 * later still. A statement in between can give the name to another
 * table. Measured in the fourth review of 3.14, six times out of six in
 * the window itself, on MariaDB 11.8, MySQL 8.4 and SQLite: a temporary
 * table was selected from and then dropped, or a real one was selected
 * from and a temporary one of its name then created, and Apply said
 * "Applied" of a table the grid had not shown. On PostgreSQL
 * {@code SET intervalstyle} after the SELECT made the same text the key
 * of another row.
 *
 * <p><b>An allowlist.</b> The statements that can do it are not a list
 * anyone can finish ({@code DROP}, {@code RENAME}, {@code USE},
 * {@code ATTACH}, {@code SET}, {@code CALL}, {@code PRAGMA},
 * {@code DISCARD} …), so the list is of those that cannot. Anything
 * else, and any text this class cannot read with certainty, ends the
 * grids before it. A wrong "no" costs one run of the query.
 *
 * <p><b>Transactions.</b> Taking back a transaction takes back the
 * tables made in it on PostgreSQL and SQLite, so {@code ROLLBACK} is not
 * on their list. Nor is {@code COMMIT} on PostgreSQL's: it drops a
 * temporary table declared {@code ON COMMIT DROP} and ends a
 * {@code SET LOCAL}. MySQL and MariaDB have neither: their DDL commits
 * by itself, and a temporary table outlives both words (held live by
 * {@code MySqlFamilyLive}).
 *
 * <p><b>By its text alone.</b> This class reads what a statement is,
 * before it runs. What became of it is asked afterwards, in
 * {@link JdbcCore#runStatements}: a statement that failed or was
 * cancelled, and one after which a transaction that was open is not open
 * any more, end the grids before them whatever this class said. So a
 * {@code COMMIT} leaves a grid editable only where it had nothing to
 * commit.
 *
 * <p><b>What it cannot see.</b> What a function called by a SELECT does,
 * or a trigger set off by an INSERT. The user guide says so.
 */
final class LaterStatements {

    private LaterStatements() {
    }

    /**
     * Where the first word starts, after white space, comments and opening
     * brackets; -1 when that is not certain. A block comment holding
     * another opening is not certain, because PostgreSQL nests them and
     * the others do not; nor is a line comment holding a bare carriage
     * return, which ends it on PostgreSQL alone.
     */
    private static int firstWord(String s) {
        int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == '(' || c == ' ' || c >= '\t' && c <= '\r') {
                i++;
            } else if (c == '#' || s.startsWith("--", i)) {
                int end = s.indexOf('\n', i);
                int bare = s.indexOf('\r', i);
                if (end < 0 || bare >= 0 && bare < end - 1) {
                    return -1;
                }
                i = end + 1;
            } else if (s.startsWith("/*", i)) {
                int end = s.indexOf("*/", i + 2);
                int nested = s.indexOf("/*", i + 2);
                if (end < 0 || nested >= 0 && nested < end) {
                    return -1;
                }
                i = end + 2;
            } else {
                return i;
            }
        }
        return -1;
    }

    /** Where the word that starts here ends; the same place when it is no plain word. */
    private static int wordEnd(String s, int start) {
        int end = start;
        while (end < s.length() && isLetter(s.charAt(end))) {
            end++;
        }
        boolean goesOn = end < s.length()
                && (s.charAt(end) == '_' || s.charAt(end) == '$' || s.charAt(end) >= '0' && s.charAt(end) <= '9');
        return goesOn ? start : end;
    }

    private static boolean isLetter(char c) {
        return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z';
    }

    /** MySQL's and MariaDB's comments that are run. */
    private static final Pattern RUN_COMMENT = Pattern.compile("/\\*M?!");

    /** {@code SELECT … INTO} makes a table on PostgreSQL. Looked for in the raw text, quoted or not. */
    private static final Pattern INTO = word("INTO");

    /** The one function everybody knows to do what {@code SET} does. */
    private static final Pattern SET_CONFIG = word("SET_CONFIG");

    /**
     * PostgreSQL's names and texts written with escapes: {@code
     * U&"set\005fconfig"} is {@code set_config}, and none of the words
     * looked for here can be found in one (measured in the fifth review:
     * it changed {@code intervalstyle} under a grid).
     */
    private static final Pattern ESCAPED_NAME = Pattern.compile("U&[\"']", Pattern.CASE_INSENSITIVE);

    /** Tables whose rows are the schema or the settings ({@code UPDATE pg_settings} is a {@code SET}). */
    private static final Pattern CATALOG = Pattern.compile("\\bPG_\\w|\\bSQLITE_(?:TEMP_)?(?:MASTER|SCHEMA)\\b",
            Pattern.CASE_INSENSITIVE);

    /** What makes it uncertain where a quoted text or a comment ends, engine by engine. */
    private static final Pattern UNSURE_WHERE_IT_ENDS = Pattern.compile("[\\\\$#\\[]|--|/\\*");

    private static final Set<String> READS = Set.of("SELECT", "WITH", "TABLE", "VALUES");
    private static final Set<String> WRITES = Set.of("INSERT", "UPDATE", "DELETE", "REPLACE");
    private static final Set<String> TELLS = Set.of("SHOW", "DESCRIBE", "DESC");

    /** The words {@code EXPLAIN} takes before the statement it explains. */
    private static final Pattern EXPLAIN = Pattern.compile("EXPLAIN\\b(?:[\\s(),=]|\\b(?:ANALYZE|VERBOSE|COSTS|SETTINGS"
            + "|GENERIC_PLAN|BUFFERS|SERIALIZE|WAL|TIMING|SUMMARY|MEMORY|FORMAT|TEXT|XML|JSON|YAML|TREE|TRADITIONAL"
            + "|EXTENDED|PARTITIONS|QUERY|PLAN|ON|OFF|TRUE|FALSE)\\b)*+([A-Za-z]++)\\b", Pattern.CASE_INSENSITIVE);

    private static final String MODES = "(?:[\\s,]++(?:WORK|TRANSACTION|DEFERRED|IMMEDIATE|EXCLUSIVE|ISOLATION|LEVEL"
            + "|SERIALIZABLE|REPEATABLE|COMMITTED|UNCOMMITTED|READ|ONLY|WRITE|WITH|CONSISTENT|SNAPSHOT))*+\\s*+";

    /** Never {@code BEGIN NOT ATOMIC}, which is a program on MariaDB. */
    private static final Pattern BEGIN = Pattern.compile("(?:BEGIN|START\\s++TRANSACTION)" + MODES,
            Pattern.CASE_INSENSITIVE);
    private static final Pattern COMMIT = Pattern.compile("(?:COMMIT|END)(?:\\s++(?:WORK|TRANSACTION))?+\\s*+",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern ROLLBACK = Pattern.compile("ROLLBACK(?:\\s++WORK)?+\\s*+", Pattern.CASE_INSENSITIVE);

    private static Pattern word(String word) {
        return Pattern.compile("\\b" + word + "\\b", Pattern.CASE_INSENSITIVE);
    }

    /**
     * Whether a grid read before this statement can still be edited after
     * it: true only of a statement known not to change what a table name
     * or the text of a key means.
     *
     * @param engine whose rules the statement runs under; null is nobody's
     */
    static boolean keepNames(DbEngine engine, String statement) {
        if (engine == null || statement == null || RUN_COMMENT.matcher(statement).find()
                || SET_CONFIG.matcher(statement).find() || ESCAPED_NAME.matcher(statement).find()
                || !isOne(statement)) {
            return false;
        }
        int first = firstWord(statement);
        if (first < 0) {
            return false;
        }
        String word = statement.substring(first, wordEnd(statement, first)).toUpperCase(Locale.ROOT);
        String fromWord = statement.substring(first);
        if ("EXPLAIN".equals(word)) {
            Matcher explained = EXPLAIN.matcher(fromWord);
            return explained.lookingAt() && plainStatement(explained.group(1).toUpperCase(Locale.ROOT), fromWord);
        }
        if (TELLS.contains(word)) {
            return true;
        }
        if (plainStatement(word, fromWord)) {
            return true;
        }
        boolean mySqlFamily = engine == DbEngine.MYSQL || engine == DbEngine.MARIADB;
        return BEGIN.matcher(fromWord).matches()
                || engine != DbEngine.POSTGRES && COMMIT.matcher(fromWord).matches()
                || mySqlFamily && ROLLBACK.matcher(fromWord).matches();
    }

    /** A statement that reads or writes rows and nothing else, by its first word. */
    private static boolean plainStatement(String word, String text) {
        if (READS.contains(word)) {
            return !INTO.matcher(text).find()
                    // a WITH can hold an UPDATE
                    && (!"WITH".equals(word) || !CATALOG.matcher(text).find());
        }
        return WRITES.contains(word) && !CATALOG.matcher(text).find();
    }

    /**
     * Whether the text is one statement to the server as well. The
     * splitter reads quotes by the standard's rule; where the server
     * reads them otherwise ({@code E'\''}, {@code $$'$$}, a {@code #}
     * that is an operator, a nested comment) a semicolon the splitter
     * took for text can end the statement, and pgJDBC then runs what
     * follows it too. So a text that holds a semicolon is one statement
     * only when nothing in it leaves that open.
     */
    static boolean isOne(String statement) {
        return statement.indexOf(';') < 0 || !UNSURE_WHERE_IT_ENDS.matcher(statement).find();
    }
}
