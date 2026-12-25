package org.nmox.studio.dbstudio.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.function.IntFunction;
import org.nmox.studio.dbstudio.model.ColumnInfo;
import org.nmox.studio.dbstudio.model.DbEngine;
import org.nmox.studio.dbstudio.model.TableInfo;

/**
 * The correctness heart of in-grid editing: turns "the user changed
 * these cells of this row" into ONE primary-key-scoped {@code UPDATE}
 * statement — or refuses loudly. Pure and total: same inputs, same
 * statement; anything unsafe or ambiguous throws
 * {@link IllegalArgumentException} with a message written for the
 * status bar, never a silently wrong WHERE clause.
 *
 * <p><b>Safety contract</b> — the builder refuses when:
 * <ul>
 *   <li>the engine is a document engine (no SQL to build);</li>
 *   <li>nothing was actually edited;</li>
 *   <li>the table has no primary key (the WHERE could hit siblings);</li>
 *   <li>an edited grid column is not a real column of the table
 *       (an expression or alias — there is nothing to assign to);</li>
 *   <li>an edited column IS part of the primary key (v1: the key
 *       addresses the row being updated; changing it would change
 *       which row the WHERE finds);</li>
 *   <li>a primary-key column is missing from the result grid (no
 *       original value to address the row with);</li>
 *   <li>a primary-key column's original value is {@code null} or reads
 *       {@code "NULL"} — the grid shows SQL NULL as the string
 *       {@code "NULL"} (see {@link QueryResult#rows}), so a genuine
 *       four-letter {@code 'NULL'} key value is indistinguishable and
 *       refusal is the safe bias.</li>
 * </ul>
 *
 * <p><b>Value rendering</b>, keyed by {@link ColumnInfo#typeName}
 * (case-insensitive, prefix-tolerant — {@code "INT UNSIGNED"},
 * {@code "DECIMAL(10,2)"}, PostgreSQL's {@code "int4"} all classify):
 * numeric types render bare when the text parses as a SQL numeric
 * literal (else refuse — quoting a non-number into an INT column helps
 * nobody); boolean types pass {@code TRUE}/{@code FALSE}/{@code 0}/
 * {@code 1} through (else refuse), and what the grid itself shows in
 * such a column: PostgreSQL's {@code t} and {@code f}, and the small
 * integers a MySQL or MariaDB TINYINT(1) holds; everything else is
 * single-quoted with the standard {@code ''} escape. A Java
 * {@code null} in the edits map is the UI's "the user typed NULL" and
 * renders the {@code NULL} keyword.
 *
 * <p>Identifiers ride {@link SqlDialect} — the same quoting the peek
 * queries use. SET columns appear in grid order (ascending column
 * index), WHERE columns in grid order too; the statement always ends
 * with {@code ";"}.
 */
public final class UpdateBuilder {

    /** Base type names rendered bare when the value parses as a number. */
    private static final Set<String> NUMERIC_TYPES = Set.of(
            "INT", "INTEGER", "BIGINT", "SMALLINT", "TINYINT",
            "DECIMAL", "NUMERIC", "REAL", "FLOAT", "DOUBLE");

    /** Base type names that take TRUE/FALSE/0/1 passthrough. */
    private static final Set<String> BOOLEAN_TYPES = Set.of("BOOLEAN", "BOOL");

    private UpdateBuilder() {
    }

    /**
     * Builds the one UPDATE statement for a row edit.
     *
     * @param engine              the SQL engine the statement will run on
     * @param table               the table the grid was selected from
     * @param columns             the table's column metadata (types + PK flags)
     * @param columnNames         the grid's column labels, in grid order
     * @param originalRow         the row's cells BEFORE the edit, aligned
     *                            with {@code columnNames}
     * @param editedByColumnIndex grid column index → new text; a Java
     *                            {@code null} value means "set to SQL NULL"
     * @return the UPDATE statement, {@code ";"}-terminated
     * @throws IllegalArgumentException whenever the edit cannot be made
     *         safe — the message says why, in words meant for the user
     */
    public static String update(DbEngine engine, TableInfo table, List<ColumnInfo> columns,
            List<String> columnNames, List<String> originalRow,
            Map<Integer, String> editedByColumnIndex) {
        return update(engine, table, columns, columnNames, originalRow, editedByColumnIndex, true);
    }

    /**
     * The same statement for a session whose reading of a backslash is
     * known.
     *
     * @param backslashEscapes MySQL and MariaDB only: true when the session
     *                         reads a backslash in a string literal as an
     *                         escape (the default), false under
     *                         {@code NO_BACKSLASH_ESCAPES} or when the server
     *                         would not say. Other engines ignore it.
     */
    public static String update(DbEngine engine, TableInfo table, List<ColumnInfo> columns,
            List<String> columnNames, List<String> originalRow,
            Map<Integer, String> editedByColumnIndex, boolean backslashEscapes) {
        return build(engine, table, columns, columnNames, originalRow, editedByColumnIndex, backslashEscapes).sql();
    }

    /**
     * The statement for one row, and the question that tells whether the
     * row then holds what was typed.
     */
    record Built(String sql, ReadBack readBack) {
    }

    /** The same as {@link #update}, with the {@link ReadBack} that goes with the statement. */
    static Built build(DbEngine engine, TableInfo table, List<ColumnInfo> columns,
            List<String> columnNames, List<String> originalRow,
            Map<Integer, String> editedByColumnIndex, boolean backslashEscapes) {
        return build(engine, table, columns, columnNames, originalRow, editedByColumnIndex, backslashEscapes, null);
    }

    /**
     * The same for a grid: {@code shownAt} says what it showed in a column
     * before the edit, and the {@link ReadBack} then asks first whether
     * the table still holds that ({@link AsShown}).
     */
    static Built build(DbEngine engine, TableInfo table, List<ColumnInfo> columns,
            List<String> columnNames, List<String> originalRow,
            Map<Integer, String> editedByColumnIndex, boolean backslashEscapes,
            IntFunction<CellMarks.Cell> shownAt) {
        if (engine.kind() != DbEngine.Kind.SQL) {
            throw new IllegalArgumentException(engine.displayName()
                    + " is a document engine — in-grid SQL editing applies to SQL engines only.");
        }
        if (editedByColumnIndex == null || editedByColumnIndex.isEmpty()) {
            throw new IllegalArgumentException("Nothing was edited — no UPDATE to build.");
        }
        List<ColumnInfo> pkColumns = columns.stream().filter(ColumnInfo::primaryKey).toList();
        if (pkColumns.isEmpty()) {
            throw new IllegalArgumentException("Table " + table.name()
                    + " has no primary key — a safe single-row UPDATE cannot be built without one.");
        }

        String quote = SqlDialect.identifierQuote(engine);
        SortedMap<Integer, String> edits = new TreeMap<>(editedByColumnIndex);

        // SET — edited cells in grid order
        List<String> sets = new ArrayList<>();
        List<ColumnInfo> edited = new ArrayList<>();
        for (Map.Entry<Integer, String> edit : edits.entrySet()) {
            int index = edit.getKey();
            if (index < 0 || index >= columnNames.size()) {
                throw new IllegalArgumentException("Edited column index " + index
                        + " is outside the grid (" + columnNames.size() + " columns).");
            }
            String gridName = columnNames.get(index);
            // by the engine's own rule for names: "Note" and "note" are two
            // columns on PostgreSQL, and an edit of one was written to the
            // other while this matched without case (3.14 second review)
            ColumnInfo column = Names.column(engine, columns, gridName);
            if (column == null) {
                throw new IllegalArgumentException(gridName + " is not a column of table "
                        + table.name() + " — only real table columns can be edited.");
            }
            if (column.primaryKey()) {
                throw new IllegalArgumentException(column.name()
                        + " is part of the primary key — primary-key edits are not supported"
                        + " (the key is what addresses the row being updated).");
            }
            sets.add(SqlDialect.quote(quote, column.name()) + " = "
                    + render(engine, column, edit.getValue(), backslashEscapes));
            edited.add(column);
        }

        // WHERE — every PK column, original values, grid order
        List<String> wheres = new ArrayList<>();
        for (int i = 0; i < columnNames.size(); i++) {
            ColumnInfo pk = Names.column(engine, pkColumns, columnNames.get(i));
            if (pk == null) {
                continue;
            }
            String original = i < originalRow.size() ? originalRow.get(i) : null;
            if (original == null || "NULL".equals(original)) {
                throw new IllegalArgumentException("Primary key column " + pk.name()
                        + " reads NULL in this row — the row cannot be addressed safely.");
            }
            wheres.add(SqlDialect.quote(quote, pk.name()) + " = "
                    + render(engine, pk, original, backslashEscapes));
        }
        for (ColumnInfo pk : pkColumns) {
            if (Names.indexOf(engine, columnNames, pk.name()) < 0) {
                throw new IllegalArgumentException("Primary key column " + pk.name()
                        + " is not in the result grid — re-run the query selecting it"
                        + " (SELECT * always works).");
            }
        }

        String target = SqlDialect.editTarget(engine, table);
        String where = String.join(" AND ", wheres);
        ReadBack readBack = ReadBack.of(engine, target, where, edited, new ArrayList<>(edits.values()));
        if (shownAt != null) {
            readBack = readBack.after(AsShown.of(engine, target, where, edited.stream().map(ColumnInfo::name).toList(),
                    edits.keySet().stream().map(shownAt::apply).toList()));
        }
        return new Built("UPDATE " + target + " SET " + String.join(", ", sets) + " WHERE " + where + ";", readBack);
    }

    /**
     * Renders one cell value as a SQL literal per the column's type.
     * Package-visible for tests; {@code null} renders the NULL keyword.
     */
    static String render(DbEngine engine, ColumnInfo column, String value) {
        return render(engine, column, value, true);
    }

    static String render(DbEngine engine, ColumnInfo column, String value, boolean backslashEscapes) {
        if (value == null) {
            return "NULL";
        }
        String type = baseType(column.typeName());
        if (NUMERIC_TYPES.contains(type)) {
            String trimmed = value.trim();
            if (!isNumericLiteral(trimmed)) {
                throw new IllegalArgumentException("\"" + value + "\" is not a number — column "
                        + column.name() + " is " + column.typeName() + ".");
            }
            return trimmed;
        }
        if (BOOLEAN_TYPES.contains(type)) {
            String trimmed = value.trim();
            String upper = trimmed.toUpperCase(Locale.ROOT);
            if (engine == DbEngine.POSTGRES) {
                // the driver shows t and f; and a bare 1 is an integer to
                // PostgreSQL, which does not turn one into a boolean
                switch (upper) {
                    case "T", "1" -> {
                        return "TRUE";
                    }
                    case "F", "0" -> {
                        return "FALSE";
                    }
                    default -> {
                        // the words, or refused below
                    }
                }
            } else if (engine != DbEngine.SQLITE && isSmallInteger(trimmed)) {
                return trimmed; // MySQL's and MariaDB's BOOLEAN is a TINYINT(1), and holds a 2 as well
            }
            if (!upper.equals("TRUE") && !upper.equals("FALSE")
                    && !trimmed.equals("0") && !trimmed.equals("1")) {
                throw new IllegalArgumentException("\"" + value + "\" is not a boolean — column "
                        + column.name() + " is " + column.typeName()
                        + " (use TRUE, FALSE, 0 or 1).");
            }
            return trimmed;
        }
        if (engine == DbEngine.POSTGRES && value.indexOf('\\') >= 0) {
            return "E'" + value.replace("\\", "\\\\").replace("'", "''") + "'";
        }
        boolean mySqlFamily = engine == DbEngine.MYSQL || engine == DbEngine.MARIADB;
        if (mySqlFamily && !backslashEscapes && value.indexOf('\\') >= 0) {
            return withoutBackslashLiterals(value);
        }
        return "'" + escapeStringLiteral(engine, value) + "'";
    }

    /** A whole number of up to three digits: what a TINYINT holds, and what its server refuses by itself. */
    private static boolean isSmallInteger(String s) {
        String digits = s.startsWith("-") ? s.substring(1) : s;
        return !digits.isEmpty() && digits.length() <= 3 && digits.chars().allMatch(c -> isAsciiDigit((char) c));
    }

    /** One backslash, written so that no literal holds one. */
    private static final String BACKSLASH = "CHAR(92 USING utf8mb4)";

    /**
     * A MySQL or MariaDB value that holds a backslash, written with no
     * backslash inside any literal: {@code C:\Users} becomes
     * {@code CONCAT('C:', CHAR(92 USING utf8mb4), 'Users')}. Both readings
     * of a backslash store exactly the typed value (measured on MariaDB
     * 11.8 and MySQL 8.4 under four modes, into a utf8mb4 and a latin1
     * column), so it is what is written whenever the session is not known
     * to be in the default mode. {@code USING} matters: a bare
     * {@code CHAR(92)} or {@code 0x5C} is a binary string, the whole
     * {@code CONCAT} becomes binary, and a latin1 column then stores an
     * {@code é} as its two UTF-8 bytes (measured).
     */
    private static String withoutBackslashLiterals(String value) {
        List<String> parts = new ArrayList<>();
        int from = 0;
        for (int i = 0; i <= value.length(); i++) {
            if (i == value.length() || value.charAt(i) == '\\') {
                if (i > from) {
                    parts.add("'" + value.substring(from, i).replace("'", "''") + "'");
                }
                if (i < value.length()) {
                    parts.add(BACKSLASH);
                }
                from = i + 1;
            }
        }
        return "CONCAT(" + String.join(", ", parts) + ")";
    }

    /**
     * String-literal body escaping, dialect-aware. Every engine doubles
     * the single quote. MySQL/MariaDB ALSO treat backslash as a string
     * escape by default (unless {@code sql_mode=NO_BACKSLASH_ESCAPES}),
     * so a value ending in {@code \} (e.g. {@code C:\}) rendered
     * {@code 'C:\'} — the server read {@code \'} as an escaped quote,
     * the literal never terminated, and the trailing {@code WHERE …}
     * was swallowed into the string: broken at best, a break-out at
     * worst. On those engines we double the backslash too. SQLite treats
     * backslash as literal, so doubling it there would corrupt the value.
     *
     * <p>PostgreSQL reads a backslash in an ordinary literal as itself
     * only while {@code standard_conforming_strings} is on. It is a
     * session setting, a server can default it off, and this builder
     * cannot see it. Measured on PostgreSQL 16 with the setting off
     * (3.13.3): the typed value {@code x\'; DELETE …; --} closed the
     * literal early, the UPDATE lost its WHERE and rewrote every row, and
     * the DELETE ran. So a PostgreSQL value that holds a backslash never
     * reaches this method: {@link #render} writes it as an {@code E''}
     * string with the backslash doubled, which the server reads the same
     * way under either setting. A value with no backslash stays the plain
     * literal it always was.
     *
     * <p>MySQL and MariaDB have the mirror of that setting:
     * {@code sql_mode=NO_BACKSLASH_ESCAPES} makes a backslash ordinary, and
     * a doubled one was then stored as two (measured on MariaDB 11.8 for
     * 3.13.3, a wrong value, no break-out). There is no literal those two
     * read the same way in both modes, so the gate reads the mode when it
     * arms the edit, and a value that holds a backslash reaches this
     * method only when the session is known to be in the default mode.
     * Otherwise {@link #withoutBackslashLiterals} writes it (3.13.4).
     */
    private static String escapeStringLiteral(DbEngine engine, String value) {
        boolean backslashEscapes = engine == DbEngine.MYSQL || engine == DbEngine.MARIADB;
        String body = backslashEscapes ? value.replace("\\", "\\\\") : value;
        return body.replace("'", "''");
    }

    /**
     * The classification key of a driver-reported type name: the first
     * word, uppercased, precision and modifiers dropped, a trailing
     * width digit stripped so PostgreSQL's {@code int4}/{@code float8}
     * classify — while {@code INTERVAL} (no trailing digits, not in the
     * set) stays textual.
     */
    static String baseType(String typeName) {
        String upper = (typeName == null ? "" : typeName).trim().toUpperCase(Locale.ROOT);
        int end = 0;
        while (end < upper.length() && (Character.isLetterOrDigit(upper.charAt(end))
                || upper.charAt(end) == '_')) {
            end++;
        }
        String token = upper.substring(0, end);
        if (NUMERIC_TYPES.contains(token) || BOOLEAN_TYPES.contains(token)) {
            return token;
        }
        String stripped = token.replaceFirst("\\d+$", "");
        return (NUMERIC_TYPES.contains(stripped) || BOOLEAN_TYPES.contains(stripped))
                ? stripped : token;
    }

    /**
     * A SQL numeric literal: optional sign, ASCII digits with an
     * optional decimal point (at least one digit somewhere), optional
     * signed exponent. A hand-rolled single-pass scan — deliberately
     * not a regex, so nothing here can be coaxed into backtracking.
     */
    static boolean isNumericLiteral(String s) {
        int i = 0;
        int n = s.length();
        if (i < n && (s.charAt(i) == '+' || s.charAt(i) == '-')) {
            i++;
        }
        int mantissaDigits = 0;
        while (i < n && isAsciiDigit(s.charAt(i))) {
            i++;
            mantissaDigits++;
        }
        if (i < n && s.charAt(i) == '.') {
            i++;
            while (i < n && isAsciiDigit(s.charAt(i))) {
                i++;
                mantissaDigits++;
            }
        }
        if (mantissaDigits == 0) {
            return false;
        }
        if (i < n && (s.charAt(i) == 'e' || s.charAt(i) == 'E')) {
            i++;
            if (i < n && (s.charAt(i) == '+' || s.charAt(i) == '-')) {
                i++;
            }
            int exponentDigits = 0;
            while (i < n && isAsciiDigit(s.charAt(i))) {
                i++;
                exponentDigits++;
            }
            if (exponentDigits == 0) {
                return false;
            }
        }
        return i == n;
    }

    private static boolean isAsciiDigit(char c) {
        return c >= '0' && c <= '9';
    }

}
