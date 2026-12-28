package org.nmox.studio.dbstudio.engine;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import org.nmox.studio.dbstudio.model.ColumnInfo;
import org.nmox.studio.dbstudio.model.DbEngine;

/**
 * What one edited row has to hold after its UPDATE, and the query that
 * asks: the edited cells, read by the same key inside Apply's
 * transaction, before the commit.
 *
 * <p><b>Why.</b> A server can store something else than what was typed
 * and say nothing. Measured in the fourth review on MySQL 8.4 and MariaDB
 * 11.8, in their default modes: {@code 2} typed into
 * {@code ENUM('x','y','z')} stored {@code y}, the label's number;
 * {@code 1.5} into an INT stored 2; {@code 26} into a YEAR stored 2026;
 * {@code 10} into a TIME stored ten seconds; spaces at the end of a CHAR
 * were dropped. Fifty-three such cases, one of them with a warning.
 * PostgreSQL rounds as well, and a trigger on any engine can write what
 * it likes. Only the row itself says what is in it.
 *
 * <p><b>What counts as the same value</b> is the engine's own reading of
 * the text where the engine can be asked for it, and the plain meaning of
 * the text where its reading is the very thing in doubt (MySQL compares a
 * YEAR with {@code '26'} as 2026). So {@code 1.50} is {@code 1.5} in a
 * number, {@code 10:30} is {@code 10:30:00} in a TIME, and {@code b,a} is
 * {@code a,b} in a SET. A FLOAT or a DOUBLE is the same when it holds the
 * nearest number it can: that is what the type is.
 *
 * <p><b>What is not judged</b> ({@link How#UNJUDGED}): JSON on MySQL and
 * jsonb on PostgreSQL, which are stored as documents and read back
 * written another way, and the types with a form of their own (uuid,
 * inet, money, bit, bytea, oid, xml, tsvector, ranges, arrays, geometry,
 * domains; MariaDB's uuid and inet6). There only NULL against not NULL
 * is compared, and the guide lists them. A PostgreSQL ENUM is judged,
 * and is known by its type's kind in the catalog ({@link How#IF_ENUM}):
 * its name is anything its owner chose.
 *
 * @param query the SELECT that reads the cells: two columns for each, the
 *              stored value as text and what {@link #differs} judges by
 * @param cells the edited cells, in the order the query reads them
 * @param before what the grid showed in them, asked before anything runs;
 *               null when there was no grid
 */
record ReadBack(DbEngine engine, String query, List<Cell> cells, AsShown before) {

    /** How much of a stored value a sentence quotes. */
    private static final int MAX_SHOWN = 80;

    /** How many labels of an ENUM or a SET a sentence names. */
    private static final int MAX_LABELS = 20;

    /** How a stored value and a typed text are told to be the same. */
    enum How {
        /** Equal as decimal numbers. */
        NUMBER,
        /** The nearest double to what was typed. */
        DOUBLE,
        /** The nearest four-byte float to what was typed. */
        SINGLE,
        /** The same characters. */
        TEXT,
        /** The same characters, or followed by the spaces a CHAR is padded with. */
        PADDED,
        /** One of the labels of an ENUM; the same characters. */
        LABEL,
        /** The labels of a SET, in any order. */
        LABELS,
        /** The same day and time, however many of its parts were typed. */
        DATE_TIME,
        /** The same time of day or span, read from the hours down. */
        TIME,
        /** The same bytes, the text taken as UTF-8. */
        BYTES,
        /** The database compared them itself. */
        ASKED,
        /** PostgreSQL: the same characters when the column's type is an ENUM, else not told apart. */
        IF_ENUM,
        /** SQLite: the same characters, or the same plain number. */
        AFFINITY,
        /** Not told apart; see the class comment. */
        UNJUDGED
    }

    /**
     * One edited cell.
     *
     * @param column the column's name
     * @param typed  the text typed, null for SQL NULL
     */
    record Cell(String column, String typed, How how) {
    }

    /** What reading the row back said. */
    enum Verdict {
        /** Every cell holds what was typed. */
        SAME,
        /** Every cell that is judged does; at least one is not judged. */
        SAME_AS_FAR_AS_JUDGED,
        /** One does not; see {@link Answered#column} and {@link Answered#stored}. */
        DIFFERENT,
        /** The row could not be read. */
        UNREAD
    }

    /**
     * @param column the first column that differs, else empty
     * @param stored what it holds, shortened for a sentence, else empty
     */
    record Answered(Verdict verdict, String column, String stored) {
        private static final Answered UNREAD = new Answered(Verdict.UNREAD, "", "");
    }

    ReadBack {
        cells = List.copyOf(cells);
    }

    /** The question alone, with no grid behind it. */
    ReadBack(DbEngine engine, String query, List<Cell> cells) {
        this(engine, query, cells, null);
    }

    /** The same question for a grid that showed {@code shown} in the edited cells. */
    ReadBack after(AsShown shown) {
        return new ReadBack(engine, query, cells, shown);
    }

    /**
     * The check that goes with one UPDATE.
     *
     * @param target the table as the UPDATE names it
     * @param where  the UPDATE's own WHERE condition
     * @param edited the edited columns
     * @param typed  what was typed into each, null for SQL NULL
     */
    static ReadBack of(DbEngine engine, String target, String where, List<ColumnInfo> edited, List<String> typed) {
        String quote = SqlDialect.identifierQuote(engine);
        List<Cell> cells = new ArrayList<>();
        List<String> reads = new ArrayList<>();
        for (int i = 0; i < edited.size(); i++) {
            ColumnInfo column = edited.get(i);
            String name = SqlDialect.quote(quote, column.name());
            String text = typed.get(i);
            String type = UpdateBuilder.baseType(column.typeName());
            if (engine == DbEngine.POSTGRES) {
                String same = text == null ? null : postgresSame(name, type, text, column.typeName());
                cells.add(new Cell(column.name(), text, same == null ? How.IF_ENUM : How.ASKED));
                reads.add("pg_catalog.left(" + name + "::pg_catalog.text, " + (MAX_SHOWN + 1) + ")");
                reads.add(same != null ? "(" + same + ")::pg_catalog.text"
                        : text == null ? "NULL"
                        : "CASE WHEN (SELECT t.typtype FROM pg_catalog.pg_type t WHERE t.oid OPERATOR(pg_catalog.=)"
                                + " pg_catalog.pg_typeof(" + name + ")::pg_catalog.oid) OPERATOR(pg_catalog.=) 'e'"
                                + " THEN (" + postgresSame(name, "TEXT", text, "text") + ")::pg_catalog.text END");
            } else if (engine == DbEngine.SQLITE) {
                cells.add(new Cell(column.name(), text, sqliteHow(type)));
                reads.add(name);
                // a real with all of its digits, whatever the driver prints
                reads.add("CASE typeof(" + name + ") WHEN 'real' THEN printf('%!.17g', " + name + ") END");
            } else {
                How how = mySqlHow(type);
                cells.add(new Cell(column.name(), text, how));
                String shown = switch (how) {
                    case BYTES -> "HEX(" + name + ")";
                    case NUMBER -> type.equals("BIT") ? "CAST(" + name + " + 0 AS CHAR)" : "CAST(" + name + " AS CHAR)";
                    default -> "CAST(" + name + " AS CHAR)";
                };
                reads.add(shown);
                // A FLOAT prints six digits; as a double it prints what it holds. Not so a DOUBLE,
                // which prints that itself: multiplied, MySQL 8.4 gives 15 digits of a very small one
                reads.add(how == How.SINGLE ? allDigits(name) : "NULL");
            }
        }
        return new ReadBack(engine, "SELECT " + String.join(", ", reads) + " FROM " + target + " WHERE " + where, cells);
    }

    /** Reads the row back on the connection, inside whatever transaction it is in. */
    Answered ask(Connection connection) {
        List<String> row = JdbcCore.oneRow(connection, query, 2 * cells.size());
        if (row == null) {
            return Answered.UNREAD;
        }
        boolean judged = true;
        for (int i = 0; i < cells.size(); i++) {
            Cell cell = cells.get(i);
            String stored = row.get(2 * i);
            String second = row.get(2 * i + 1);
            if (engine == DbEngine.SQLITE && second != null && UpdateBuilder.isNumericLiteral(second)) {
                // seventeen digits say more than the double means: 0.1 is printed 0.10000000000000001
                second = Double.toString(Double.parseDouble(second));
            }
            if (differs(cell, stored, second)) {
                return new Answered(Verdict.DIFFERENT, cell.column(), shown(cell, stored));
            }
            judged &= cell.typed() == null || cell.how() != How.UNJUDGED
                    && (cell.how() != How.IF_ENUM || second != null);
        }
        return new Answered(judged ? Verdict.SAME : Verdict.SAME_AS_FAR_AS_JUDGED, "", "");
    }

    private static String shown(Cell cell, String stored) {
        if (stored == null) {
            return "NULL";
        }
        return cut((cell.how() == How.BYTES ? "0x" : "") + stored);
    }

    /** A value for a sentence: on one line, and no longer than one can be read. */
    static String cut(String text) {
        String cut = text.length() > MAX_SHOWN ? text.substring(0, MAX_SHOWN) + "\u2026" : text;
        return cut.replaceAll("\\p{Cntrl}", " ");
    }

    /** The labels for a sentence; the first twenty when there are more. */
    static String listed(List<String> labels) {
        List<String> some = new ArrayList<>();
        for (String label : labels.subList(0, Math.min(labels.size(), MAX_LABELS))) {
            some.add(cut(label));
        }
        return String.join(", ", some) + (labels.size() > MAX_LABELS ? ", \u2026" : "");
    }

    /**
     * Whether a cell holds something else than what was typed.
     *
     * @param stored the stored value as text, null for SQL NULL
     * @param second what the query read beside it: PostgreSQL's own answer,
     *               or a floating-point value with all of its digits
     */
    static boolean differs(Cell cell, String stored, String second) {
        String typed = cell.typed();
        if (typed == null || stored == null) {
            return typed != null || stored != null;
        }
        String full = second == null ? stored : second; // SQLite and the MySQL family: a floating-point value
        return !switch (cell.how()) {
            case NUMBER -> sameNumber(typed, full);
            case DOUBLE -> sameDouble(typed, full);
            case SINGLE -> sameSingle(typed, full);
            case TEXT, LABEL -> stored.equals(typed);
            case PADDED -> stored.startsWith(typed) && stored.substring(typed.length()).isBlank();
            case LABELS -> labels(stored).equals(labels(typed));
            case DATE_TIME -> dateTime(typed) != null && dateTime(typed).equals(dateTime(stored));
            case TIME -> time(typed) != null && time(typed).equals(time(stored));
            case BYTES -> stored.equalsIgnoreCase(
                    HexFormat.of().formatHex(typed.getBytes(StandardCharsets.UTF_8)));
            case ASKED -> "true".equals(second);
            case IF_ENUM -> second == null || "true".equals(second);
            case AFFINITY -> stored.equals(typed) || plainNumber(typed) && sameNumber(typed, full);
            case UNJUDGED -> true;
        };
    }

    // ---- what each engine's types are judged by ----

    private static How mySqlHow(String type) {
        return switch (type) {
            case "INT", "INTEGER", "BIGINT", "SMALLINT", "TINYINT", "MEDIUMINT", "DECIMAL", "NUMERIC",
                 "BOOLEAN", "BOOL", "BIT" -> How.NUMBER;
            case "FLOAT" -> How.SINGLE;
            case "DOUBLE", "REAL" -> How.DOUBLE;
            case "VARCHAR", "TEXT", "TINYTEXT", "MEDIUMTEXT", "LONGTEXT", "YEAR" -> How.TEXT;
            case "CHAR" -> How.PADDED; // under PAD_CHAR_TO_FULL_LENGTH it is read with its padding
            case "ENUM" -> How.LABEL;
            case "SET" -> How.LABELS;
            case "DATE", "DATETIME", "TIMESTAMP" -> How.DATE_TIME;
            case "TIME" -> How.TIME;
            case "BINARY", "VARBINARY", "BLOB", "TINYBLOB", "MEDIUMBLOB", "LONGBLOB" -> How.BYTES;
            default -> How.UNJUDGED;
        };
    }

    private static How sqliteHow(String type) {
        return switch (type) {
            case "INT", "INTEGER", "BIGINT", "SMALLINT", "TINYINT", "DECIMAL", "NUMERIC", "BOOLEAN", "BOOL" -> How.NUMBER;
            case "REAL", "FLOAT", "DOUBLE" -> How.DOUBLE;
            default -> How.AFFINITY;
        };
    }

    /**
     * PostgreSQL's comparison of a column with what was typed, or null
     * for a type that is not judged. The text is cast to the type without
     * the column's own limits ({@code numeric}, not
     * {@code numeric(5,2)}), so what those limits changed shows. Every
     * name is the catalog's: a {@code search_path} cannot put another
     * type or operator in its place.
     */
    private static String postgresSame(String name, String type, String typed, String typeName) {
        String text = UpdateBuilder.render(DbEngine.POSTGRES, new ColumnInfo("", "text", 0, true, false), typed);
        String cast = text + "::pg_catalog.";
        String is = " OPERATOR(pg_catalog.=) ";
        return switch (type) {
            case "INT", "BIGINT", "SMALLINT", "INTEGER", "NUMERIC", "DECIMAL", "SERIAL", "BIGSERIAL", "SMALLSERIAL" ->
                UpdateBuilder.isNumericLiteral(typed.trim())
                        ? name + "::pg_catalog.numeric" + is + cast + "numeric" : null;
            // a float4 compared as a float8 would differ from almost every fraction typed
            case "FLOAT", "REAL", "DOUBLE" -> name + is + cast
                    + (type.equals("REAL") || typeName.trim().equalsIgnoreCase("float4") ? "float4" : "float8");
            case "BOOL", "BOOLEAN" -> name + is + cast + "bool";
            case "TEXT", "VARCHAR", "NAME", "CHAR", "CITEXT" ->
                name + "::pg_catalog.text COLLATE pg_catalog.\"C\"" + is + cast + "text";
            // the padding of a char(n) is no part of its value
            case "BPCHAR" -> "pg_catalog.rtrim(" + name + "::pg_catalog.text) COLLATE pg_catalog.\"C\"" + is
                    + "pg_catalog.rtrim(" + cast + "text)";
            // a date drops a time of day, and a timestamp a time zone, without a word
            case "DATE" -> name + "::pg_catalog.timestamp" + is + cast + "timestamp";
            case "TIMESTAMP" -> name + is + cast + "timestamp AND " + name + "::pg_catalog.timestamptz" + is
                    + cast + "timestamptz";
            case "TIMESTAMPTZ" -> name + is + cast + "timestamptz";
            // a time drops a zone and a date, and a timetz a date, and neither can be asked for them:
            // the text is read here, and one that says more than the type holds is not what is stored
            case "TIME" -> saysOnlyATime(typed, false) ? name + is + cast + "time" : "false";
            case "TIMETZ" -> saysOnlyATime(typed, true) ? name + is + cast + "timetz" : "false";
            case "INTERVAL" -> name + is + cast + "interval";
            default -> null;
        };
    }

    /**
     * Whether a text for a PostgreSQL {@code time} says a time of day and
     * nothing more: {@code 10:30}, {@code 10:30:00.5}, {@code 103000},
     * {@code 4:05 PM}, and with a zone when the type keeps one,
     * {@code 10:30+05}, {@code 10:30 UTC}. Everything else the server
     * may take ({@code 2026-01-02 10:30}, {@code 10:30 today},
     * {@code now}) says a day as well. A list of what is known, so a
     * spelling nobody thought of is refused and not stored in part.
     */
    static boolean saysOnlyATime(String typed, boolean zoned) {
        String s = typed.trim().toUpperCase(Locale.ROOT);
        int end = 0;
        while (end < s.length() && ("0123456789:.".indexOf(s.charAt(end)) >= 0)) {
            end++;
        }
        String clock = s.substring(0, end);
        String rest = s.substring(end).trim();
        if (rest.startsWith("AM") || rest.startsWith("PM")) {
            rest = rest.substring(2).trim();
        }
        boolean time = digits(clock, 4, 4) || digits(clock, 6, 6) || clock.indexOf(':') > 0 && clock(clock, 2) != null;
        return time && (rest.isEmpty() || zoned && isZone(rest));
    }

    /** {@code Z}, {@code UTC}, {@code +05:30}, or an abbreviation such as {@code CEST}; never a day's name. */
    private static boolean isZone(String text) {
        if (text.startsWith("+") || text.startsWith("-")) {
            String[] parts = text.substring(1).split(":", -1);
            return parts.length <= 3 && Arrays.stream(parts).allMatch(p -> digits(p, 1, 4));
        }
        return text.equals("Z") || text.equals("UTC")
                || text.length() >= 3 && text.length() <= 4 && text.endsWith("T") && !text.equals("SAT")
                && text.chars().allMatch(c -> c >= 'A' && c <= 'Z');
    }

    // ---- the comparisons ----

    private static BigDecimal number(String text) {
        String s = text.trim();
        if (s.equalsIgnoreCase("TRUE")) {
            return BigDecimal.ONE;
        }
        if (s.equalsIgnoreCase("FALSE")) {
            return BigDecimal.ZERO;
        }
        try {
            return UpdateBuilder.isNumericLiteral(s) ? new BigDecimal(s) : null;
        } catch (NumberFormatException e) {
            return null; // an exponent no number has
        }
    }

    private static boolean sameNumber(String typed, String stored) {
        BigDecimal a = number(typed);
        BigDecimal b = number(stored);
        return a != null && b != null && a.compareTo(b) == 0;
    }

    private static boolean sameDouble(String typed, String stored) {
        BigDecimal a = number(typed);
        BigDecimal b = number(stored);
        return a != null && b != null && a.doubleValue() == b.doubleValue();
    }

    /** A MySQL or MariaDB FLOAT as the text of what it holds: it prints six digits, and a double prints them all. */
    static String allDigits(String quotedName) {
        return "CAST(" + quotedName + " * 1e0 AS CHAR)";
    }

    static boolean sameSingle(String typed, String stored) {
        BigDecimal a = number(typed);
        BigDecimal b = number(stored);
        // through the double, as the server goes
        return a != null && b != null && (float) a.doubleValue() == (float) b.doubleValue();
    }

    /** A number as people write one, {@code 1.50}; not {@code 007} or {@code +49}, whose text is the value. */
    private static boolean plainNumber(String typed) {
        String digits = typed.startsWith("-") ? typed.substring(1) : typed;
        if (digits.isEmpty() || digits.length() > 1 && digits.charAt(0) == '0' && digits.charAt(1) != '.') {
            return false;
        }
        return digits.chars().allMatch(c -> c >= '0' && c <= '9' || c == '.');
    }

    private static HashSet<String> labels(String set) {
        return new HashSet<>(Arrays.asList(set.split(",", -1)));
    }

    /** Longer than any date or time a person writes. */
    private static final int MAX_TIME_TEXT = 40;

    /**
     * A date with whatever of a time follows it, each part at its full
     * width; also {@code 20260102} and {@code 20260102101112}. Null for a
     * text that is neither.
     */
    private static String dateTime(String text) {
        String s = text.trim();
        if (s.length() > MAX_TIME_TEXT) {
            return null;
        }
        if (digits(s, 14, 14)) {
            return dateTime(s.substring(0, 4) + "-" + s.substring(4, 6) + "-" + s.substring(6, 8) + " "
                    + s.substring(8, 10) + ":" + s.substring(10, 12) + ":" + s.substring(12));
        }
        if (digits(s, 8, 8)) {
            return dateTime(s.substring(0, 4) + "-" + s.substring(4, 6) + "-" + s.substring(6));
        }
        int between = Math.max(s.indexOf('T'), s.indexOf(' '));
        String[] day = (between < 0 ? s : s.substring(0, between)).split("[-/.]", -1);
        String clock = between < 0 ? "0" : s.substring(between + 1);
        if (day.length != 3 || !digits(day[0], 4, 4) || !digits(day[1], 1, 2) || !digits(day[2], 1, 2)) {
            return null;
        }
        String time = clock(clock, 2);
        return time == null ? null : day[0] + "-" + two(day[1]) + "-" + two(day[2]) + " " + time;
    }

    /**
     * A time read from the hours down. {@code 10} alone is ten hours here
     * and ten seconds to the server, so the two differ and the edit is
     * refused, as it should be: nobody can know which was meant.
     */
    private static String time(String text) {
        String s = text.trim();
        if (s.length() > MAX_TIME_TEXT) {
            return null;
        }
        boolean negative = s.startsWith("-");
        String clock = clock(negative ? s.substring(1) : s, 3);
        return clock == null ? null : (negative ? "-" : "") + clock;
    }

    /**
     * {@code 9:5:07.500} as {@code 9:05:07.5}.
     *
     * @param hourDigits how many digits the hours may have
     */
    private static String clock(String text, int hourDigits) {
        String[] parts = text.split(":", -1);
        if (parts.length > 3 || !digits(parts[0], 1, hourDigits)
                || parts.length > 1 && !digits(parts[1], 1, 2)) {
            return null;
        }
        String seconds = parts.length > 2 ? parts[2] : "0";
        String fraction = "";
        int point = seconds.indexOf('.');
        if (point >= 0) {
            fraction = seconds.substring(point + 1);
            seconds = seconds.substring(0, point);
        }
        if (!digits(seconds, 1, 2) || !digits(fraction, 0, 9)) {
            return null;
        }
        int end = fraction.length();
        while (end > 0 && fraction.charAt(end - 1) == '0') {
            end--;
        }
        return Integer.parseInt(parts[0]) + ":" + two(parts.length > 1 ? parts[1] : "0") + ":" + two(seconds)
                + (end == 0 ? "" : "." + fraction.substring(0, end));
    }

    private static String two(String digits) {
        return digits.length() == 1 ? "0" + digits : digits;
    }

    private static boolean digits(String s, int least, int most) {
        return s.length() >= least && s.length() <= most && s.chars().allMatch(c -> c >= '0' && c <= '9');
    }

    // ---- the labels of an ENUM or a SET ----

    /** Whether this cell takes only the labels its column was declared with. */
    static boolean takesLabels(Cell cell) {
        return cell.typed() != null && (cell.how() == How.LABEL || cell.how() == How.LABELS);
    }

    /** Whether what was typed is one of the labels, or for a SET a list of them. */
    static boolean isOfLabels(Cell cell, List<String> labels) {
        if (cell.how() == How.LABEL) {
            return labels.contains(cell.typed());
        }
        return cell.typed().isEmpty() || labels.containsAll(labels(cell.typed()));
    }

    /**
     * The labels of a column whose type MySQL or MariaDB writes as
     * {@code enum('a','b')} or {@code set('a','b')}; null for anything
     * else, and for a text not understood whole. The server doubles a
     * quote and writes a backslash, a line end and a NUL with a backslash,
     * whatever the session's {@code sql_mode} (read on both, 2026-12-24).
     */
    static List<String> declaredLabels(String type) {
        String s = type == null ? "" : type.trim();
        int i = s.indexOf('(') + 1;
        String word = i == 0 ? "" : s.substring(0, i - 1).trim().toLowerCase(Locale.ROOT);
        if (!word.equals("enum") && !word.equals("set")) {
            return null;
        }
        List<String> labels = new ArrayList<>();
        while (i < s.length() && s.charAt(i) == '\'') {
            StringBuilder label = new StringBuilder();
            for (i++; i < s.length(); i++) {
                char c = s.charAt(i);
                char next = i + 1 < s.length() ? s.charAt(i + 1) : ' ';
                if (c == '\'' && next != '\'') {
                    break;
                }
                if (c == '\'') {
                    label.append(c);
                    i++;
                } else if (c == '\\') {
                    int which = "\\nr0".indexOf(next);
                    if (which < 0) {
                        return null;
                    }
                    label.append("\\\n\r\0".charAt(which));
                    i++;
                } else {
                    label.append(c);
                }
            }
            labels.add(label.toString());
            i++;
            if (i < s.length() && s.charAt(i) == ',') {
                i++;
            } else {
                return i < s.length() && s.charAt(i) == ')' ? List.copyOf(labels) : null;
            }
        }
        return null;
    }
}
