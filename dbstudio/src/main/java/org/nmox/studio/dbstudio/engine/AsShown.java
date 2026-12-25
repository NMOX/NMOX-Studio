package org.nmox.studio.dbstudio.engine;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.nmox.studio.dbstudio.model.DbEngine;

/**
 * What the grid showed in one row's edited cells, and the query that asks
 * whether the table still holds it: put before any statement of an Apply
 * runs, inside Apply's own transaction.
 *
 * <p><b>Why.</b> An UPDATE finds its row by the key alone. A value someone
 * else stored in the same cell after the grid had loaded was replaced, and
 * nothing said so (ledger 149, found by the 3.16.0 walk: the guide had
 * claimed the opposite).
 *
 * <p><b>How the two are compared.</b> As the grid's own text. The query
 * asks for the bare columns and they are read by {@link JdbcCore#read},
 * the one place grid cells are made, on the connection that made them: the
 * same stored value gives the same text, whatever the type, so nothing has
 * to be judged here as {@link ReadBack} has to judge what a person typed.
 * SQL NULL is told apart from the text {@code NULL} by its mark.
 *
 * <p><b>Only the edited cells.</b> A change to another column of the row
 * is not overwritten by this edit, and refusing for it would stop every
 * edit of a table that keeps a "last seen" beside the data.
 *
 * <p><b>The lock.</b> The row is locked as the UPDATE is about to lock it,
 * so nobody can store a value between the question and the statement.
 * PostgreSQL has a lock for exactly that ({@code FOR NO KEY UPDATE});
 * MySQL and MariaDB have {@code FOR UPDATE}, which also reads the newest
 * committed row and not the transaction's first picture of it. A table
 * whose engine has no transactions (MyISAM) takes no such lock, and there
 * a value can still be stored in between. SQLite has no row locks: Apply's
 * transaction holds the whole file for writing before it asks
 * ({@link JdbcApply.Tx#SQLITE}). An account whose right to
 * change a value is one column's may take the lock on all three servers
 * (measured on MySQL 8.4 and MariaDB 11.8).
 *
 * @param query   the SELECT, with no lock and no semicolon
 * @param lock    what to put behind it, or empty
 * @param columns the edited columns, in the order the query reads them
 * @param shown   what the grid held for each before the edit
 */
record AsShown(String query, String lock, List<String> columns, List<CellMarks.Cell> shown) {

    /** How much of a long value is kept in front of the first difference. */
    private static final int LEAD = 20;

    /** From here on a difference is out of sight in a value cut for a sentence. */
    private static final int IN_SIGHT = 60;

    /**
     * The first cell that no longer holds what the grid showed.
     *
     * @param was what the grid showed, shortened for a sentence
     * @param now what the table holds, shortened the same way
     */
    record Change(String column, String was, String now) {
    }

    /**
     * No row answers to the key. The statement must then not run: on
     * PostgreSQL, whose every statement sees what was committed before it
     * began, somebody else can have deleted the row and stored it again
     * under the same key while the question waited for the lock. The
     * question finds neither, and the UPDATE would find the new one and
     * write over it (measured in the 3.18 review).
     */
    static final Change NO_ROW = new Change("", "", "");

    AsShown {
        columns = List.copyOf(columns);
        shown = List.copyOf(shown);
    }

    static AsShown of(DbEngine engine, String target, String where, List<String> columns,
            List<CellMarks.Cell> shown) {
        String quote = SqlDialect.identifierQuote(engine);
        String list = String.join(", ", columns.stream().map(name -> SqlDialect.quote(quote, name)).toList());
        String lock = switch (engine) {
            case POSTGRES -> " FOR NO KEY UPDATE";
            case MYSQL, MARIADB -> " FOR UPDATE";
            default -> "";
        };
        return new AsShown("SELECT " + list + " FROM " + target + " WHERE " + where, lock, columns, shown);
    }

    /**
     * Asks. Null when every cell is as shown; {@link #NO_ROW} when no row
     * is found. More than one row is null too: they are locked by now, and
     * the UPDATE is refused for them with their number.
     *
     * @throws SQLException when the row could not be read or locked; the
     *                      transaction may have failed with it
     */
    Change ask(Connection connection, JdbcCore.CancelHook hook) throws SQLException {
        List<CellMarks.Cell> now = JdbcCore.shownRow(connection, query + lock, columns.size(), hook);
        if (now == null) {
            return null;
        }
        if (now.isEmpty()) {
            return NO_ROW;
        }
        for (int i = 0; i < columns.size(); i++) {
            CellMarks.Cell before = shown.get(i);
            CellMarks.Cell after = now.get(i);
            if (!before.equals(after)) {
                if (before.text().equals(after.text())) {
                    // SQL NULL and the text NULL: the text is quoted, as SQL would
                    return new Change(columns.get(i), quotedText(before), quotedText(after));
                }
                int from = firstDifference(before.text(), after.text());
                return new Change(columns.get(i), cut(before.text(), from), cut(after.text(), from));
            }
        }
        return null;
    }

    private static String quotedText(CellMarks.Cell cell) {
        String text = ReadBack.cut(cell.text());
        return cell.shown() == CellMarks.Shown.NULL ? text : "'" + text + "'";
    }

    private static int firstDifference(String a, String b) {
        int end = Math.min(a.length(), b.length());
        int i = 0;
        while (i < end && a.charAt(i) == b.charAt(i)) {
            i++;
        }
        return i;
    }

    /** A value for a sentence, cut so that the place where the two differ is in it. */
    private static String cut(String text, int difference) {
        if (difference <= IN_SIGHT) {
            return ReadBack.cut(text);
        }
        return "\u2026" + ReadBack.cut(text.substring(difference - LEAD));
    }
}
