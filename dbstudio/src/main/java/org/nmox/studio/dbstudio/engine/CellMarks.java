package org.nmox.studio.dbstudio.engine;

import java.util.HashMap;
import java.util.Map;

/**
 * Which cells of a result grid do NOT hold the value the database
 * stores, said by the code that made the cell and never guessed from
 * its text.
 *
 * <p>A grid cell is a string. Three kinds of cell are a string the table
 * does not hold: SQL NULL (shown as the four letters {@code NULL}),
 * binary (shown as {@code [16 bytes]}), and text longer than a cell
 * holds (shown cut short, with a marker). Measured on 2026-12-23 against
 * MariaDB 11.8, MySQL 8.4 and PostgreSQL 16: the in-grid edit put the
 * SHOWN text of a key cell into its WHERE clause, so with a second row
 * whose key was the literal text {@code [16 bytes]} the edit changed
 * that other row, and without one every edit on a {@code BINARY(16)}-key
 * table was refused as "the row may have changed". The edit gate and
 * {@link EditSession} now ask here before they treat a cell as a value.
 *
 * <p>Sparse and immutable: an ordinary result marks nothing.
 */
public final class CellMarks {

    /** How a cell stands to the value the database stores. */
    public enum Shown {
        /** The cell is the value, as the driver gave it. */
        VALUE,
        /** SQL NULL; the cell reads {@code NULL}. */
        NULL,
        /** Binary; the cell is a byte count. */
        BINARY,
        /** Text longer than a cell holds; the cell is its beginning and a marker. */
        TRUNCATED;

        /** True when the cell's text can address or replace what is stored. */
        public boolean isValue() {
            return this == VALUE;
        }
    }

    /** One cell as it is made: its text and what that text is. */
    record Cell(String text, Shown shown) {

        static Cell value(String text) {
            return new Cell(text, Shown.VALUE);
        }
    }

    /** No cell marked: every cell is its value. */
    public static final CellMarks NONE = new CellMarks(Map.of());

    private final Map<Long, Shown> marks;

    private CellMarks(Map<Long, Shown> marks) {
        this.marks = marks;
    }

    /** What the cell at this row and column is; {@link Shown#VALUE} when nothing was marked. */
    public Shown at(int row, int column) {
        Shown shown = marks.get(key(row, column));
        return shown == null ? Shown.VALUE : shown;
    }

    /** True when no cell is marked. */
    public boolean isEmpty() {
        return marks.isEmpty();
    }

    private static long key(int row, int column) {
        return ((long) row << 32) | (column & 0xFFFFFFFFL);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof CellMarks that && marks.equals(that.marks);
    }

    @Override
    public int hashCode() {
        return marks.hashCode();
    }

    @Override
    public String toString() {
        return "CellMarks" + marks.size();
    }

    /** Gathers the marks of one result while its rows are read. */
    static final class Builder {

        private final Map<Long, Shown> marks = new HashMap<>();

        /** Records what the cell is; a {@link Shown#VALUE} costs nothing. */
        Builder mark(int row, int column, Shown shown) {
            if (shown != null && shown != Shown.VALUE) {
                marks.put(key(row, column), shown);
            }
            return this;
        }

        CellMarks build() {
            return marks.isEmpty() ? NONE : new CellMarks(Map.copyOf(marks));
        }
    }
}
