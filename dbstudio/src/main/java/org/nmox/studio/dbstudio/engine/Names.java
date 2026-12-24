package org.nmox.studio.dbstudio.engine;

import java.util.List;
import org.nmox.studio.dbstudio.model.ColumnInfo;
import org.nmox.studio.dbstudio.model.DbEngine;

/**
 * When two column names are the same column, by the engine's own rule.
 *
 * <p>The edit gate, {@link EditSession} and {@link UpdateBuilder} match a
 * grid column to a table column by name, and all three ignored letter
 * case. PostgreSQL does not: {@code "ID"} and {@code "id"} are two
 * columns of one table. Measured on 2026-12-23 against PostgreSQL 16,
 * with a key column {@code "ID"} and an ordinary column {@code "id"} in
 * the grid: the edit typed into the row with key 1 was addressed by the
 * {@code "id"} cell and changed the row with key 2; and with columns
 * {@code "Note"} and {@code "note"}, an edit of one was written to the
 * other. MySQL, MariaDB and SQLite compare column names without case
 * and cannot hold two that differ only by it.
 *
 * <p>So a name is matched exactly on PostgreSQL and without case
 * elsewhere, and on every engine a table two of whose columns differ
 * only by case is not edited in the grid at all ({@link #collision}).
 */
final class Names {

    private Names() {
    }

    /** Whether the two names are one column on this engine; a null engine compares without case. */
    static boolean same(DbEngine engine, String a, String b) {
        if (a == null || b == null) {
            return false;
        }
        return engine == DbEngine.POSTGRES ? a.equals(b) : a.equalsIgnoreCase(b);
    }

    /**
     * Whether two names are one MySQL or MariaDB table (or database).
     * Their COLUMN names never depend on letter case; their table names do
     * where the server keeps each in a file of its own spelling
     * ({@code lower_case_table_names=0}).
     */
    static boolean sameTable(boolean exact, String a, String b) {
        if (a == null || b == null) {
            return false;
        }
        return exact ? a.equals(b) : a.equalsIgnoreCase(b);
    }

    /** The table's column of this name, or null. */
    static ColumnInfo column(DbEngine engine, List<ColumnInfo> columns, String name) {
        for (ColumnInfo column : columns) {
            if (same(engine, column.name(), name)) {
                return column;
            }
        }
        return null;
    }

    /** The position of the name in a grid's labels, or -1. */
    static int indexOf(DbEngine engine, List<String> names, String name) {
        for (int i = 0; i < names.size(); i++) {
            if (same(engine, names.get(i), name)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Two columns of one table whose names differ only by letter case,
     * or an empty list when there are none. Asked on every engine: the
     * ones that cannot hold such a pair never answer.
     */
    static List<String> collision(List<ColumnInfo> columns) {
        java.util.Map<String, String> seen = new java.util.HashMap<>();
        for (ColumnInfo column : columns) {
            String name = column.name();
            if (name == null) {
                continue;
            }
            String earlier = seen.putIfAbsent(name.toLowerCase(java.util.Locale.ROOT), name);
            // the same spelling twice is one column described twice (SQLite's
            // driver lists a temporary table's columns once for each schema
            // that has a table of its name): no case to mistake
            if (earlier != null && !earlier.equals(name)) {
                return List.of(earlier, name);
            }
        }
        return List.of();
    }
}
