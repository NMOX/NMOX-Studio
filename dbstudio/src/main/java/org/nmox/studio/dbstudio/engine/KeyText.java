package org.nmox.studio.dbstudio.engine;

import java.util.Locale;
import java.util.Set;
import org.nmox.studio.dbstudio.model.ColumnInfo;
import org.nmox.studio.dbstudio.model.DbEngine;

/**
 * Whether the text a grid shows for a key column is that key and no
 * other: what an edit's {@code WHERE} is written from.
 *
 * <p><b>Why.</b> The edit addresses its row by the text the grid shows.
 * For most types one text is one value. For the ones below it is not,
 * and the third review of 3.14 measured where each edit went, every one
 * of them reported as "Applied":
 * <ul>
 *   <li>a FLOAT key on MariaDB 11.8 and MySQL 8.4: 1 and 1.0000001 both
 *       read {@code 1}, and the edit of one changed the other. On
 *       PostgreSQL 16 a {@code float8} key did the same after
 *       {@code SET extra_float_digits = 0}, and a {@code real} key
 *       matched no row at all;</li>
 *   <li>a TIMESTAMP key on both of the first two: the text is in the
 *       session's time zone, so the two hours of an autumn night read
 *       alike, and a {@code SET time_zone} after the grid was read moved
 *       every key. DATETIME has no zone and stays;</li>
 *   <li>a BIT key on both: shown as {@code b'101'}, which as a quoted
 *       text is another value: no row on MySQL, an error on MariaDB;</li>
 *   <li>on SQLite, a key declared with no type (the integer 1 and the
 *       text '1' are two rows that both read {@code 1}) or declared
 *       BOOLEAN (a stored text 'true' was looked for as the keyword TRUE,
 *       which is 1), and any key that holds values of more than one
 *       kind.</li>
 * </ul>
 * Such a grid is read-only, and says which column it is and why
 * ({@link EditGate}). DOUBLE and SQLite's REAL are refused with FLOAT:
 * how many digits a server or a driver prints of one is a setting or a
 * version of theirs, not a promise.
 */
enum KeyText {
    /** One text, one value. */
    EXACT,
    /** An approximate number: its text can be another value's. */
    APPROXIMATE,
    /** A MySQL or MariaDB TIMESTAMP: its text depends on the session's time zone. */
    TIME_ZONE,
    /** A MySQL or MariaDB BIT: its text is not how a statement writes it. */
    BITS,
    /** A SQLite column that takes any kind of value. */
    ANY_KIND;

    private static final Set<String> APPROXIMATE_TYPES = Set.of("FLOAT", "REAL", "DOUBLE");

    /** What the column's declared type says of its text on this engine. */
    static KeyText of(DbEngine engine, ColumnInfo key) {
        String type = typeWord(key.typeName());
        if (APPROXIMATE_TYPES.contains(type)) {
            return APPROXIMATE;
        }
        if (engine == DbEngine.MYSQL || engine == DbEngine.MARIADB) {
            return type.equals("TIMESTAMP") ? TIME_ZONE : type.equals("BIT") ? BITS : EXACT;
        }
        if (engine == DbEngine.SQLITE && (type.isEmpty() || type.equals("BOOLEAN") || type.equals("BOOL"))) {
            return ANY_KIND;
        }
        return EXACT;
    }

    /**
     * The first word of a type's name, in capitals, as
     * {@link UpdateBuilder#baseType} reads it: {@code FLOAT UNSIGNED} and
     * {@code float8} are FLOAT. PostgreSQL's arrays carry an underscore
     * in front ({@code _float8}), and an array of approximate numbers is
     * one too.
     */
    static String typeWord(String typeName) {
        String name = (typeName == null ? "" : typeName).trim().toUpperCase(Locale.ROOT);
        return UpdateBuilder.baseType(name.startsWith("_") ? name.substring(1) : name);
    }

    /** Whether a result column of this type name holds approximate numbers. */
    static boolean approximate(String typeName) {
        return APPROXIMATE_TYPES.contains(typeWord(typeName));
    }
}
