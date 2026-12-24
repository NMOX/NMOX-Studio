package org.nmox.studio.dbstudio.engine;

import java.util.List;

/**
 * What one executed statement produced — a result grid, an update
 * count, or an error — already stringified so the UI can pour it
 * straight into a table model without touching JDBC types.
 *
 * <p>Exactly one of three shapes:
 * <ul>
 *   <li><b>result set</b>: {@code columnNames}/{@code rows} filled,
 *       {@code updateCount == -1}, {@code error == null}</li>
 *   <li><b>update</b>: empty columns/rows, {@code updateCount >= 0},
 *       {@code error == null}</li>
 *   <li><b>error</b>: {@code error} is the human message; the script
 *       kept running after it</li>
 * </ul>
 *
 * @param columnNames result-set column labels, empty for updates/errors
 * @param rows        stringified cells ({@code NULL} values become the
 *                    string {@code "NULL"}), at most the caller's row
 *                    limit
 * @param rowCount    rows actually fetched (== {@code rows.size()})
 * @param updateCount rows affected by an update statement, or
 *                    {@code -1} when the statement produced a result
 *                    set (or failed)
 * @param truncated   true when the result set had more rows than the
 *                    limit allowed us to fetch
 * @param elapsedMs   wall-clock execute-and-fetch time
 * @param error       human-readable failure for THIS statement, or
 *                    null on success
 * @param statement   the SQL text that produced this result
 * @param origin      the one table the grid's rows came from, as the
 *                    driver reported it for this result, or null when
 *                    it named none, named more than one, or this is not
 *                    a JDBC result (see {@link TableOrigin})
 * @param marks       which cells are not the value the table stores (SQL
 *                    NULL, binary, text cut short), said by the code that
 *                    made them; never null
 * @param session     the connection the statement ran on
 *                    ({@link DbBackend#session()}); {@link SessionIds#NONE}
 *                    for a result nobody has said that of. A grid is
 *                    edited only through the connection it was read on
 */
public record QueryResult(
        List<String> columnNames,
        List<List<String>> rows,
        int rowCount,
        int updateCount,
        boolean truncated,
        long elapsedMs,
        String error,
        String statement,
        TableOrigin origin,
        CellMarks marks,
        long session) {

    public QueryResult {
        columnNames = List.copyOf(columnNames);
        rows = List.copyOf(rows);
        marks = marks == null ? CellMarks.NONE : marks;
    }

    /** A result nobody has said the session of. */
    public QueryResult(List<String> columnNames, List<List<String>> rows, int rowCount,
            int updateCount, boolean truncated, long elapsedMs, String error, String statement,
            TableOrigin origin, CellMarks marks) {
        this(columnNames, rows, rowCount, updateCount, truncated, elapsedMs, error, statement, origin,
                marks, SessionIds.NONE);
    }

    /** A result every cell of which is its value. */
    public QueryResult(List<String> columnNames, List<List<String>> rows, int rowCount,
            int updateCount, boolean truncated, long elapsedMs, String error, String statement,
            TableOrigin origin) {
        this(columnNames, rows, rowCount, updateCount, truncated, elapsedMs, error, statement, origin,
                CellMarks.NONE);
    }

    /** The same result, as read on the given session. */
    public QueryResult onSession(long readOn) {
        return readOn == session ? this : new QueryResult(columnNames, rows, rowCount, updateCount,
                truncated, elapsedMs, error, statement, origin, marks, readOn);
    }

    /** A result whose driver said nothing about where its rows came from. */
    public QueryResult(List<String> columnNames, List<List<String>> rows, int rowCount,
            int updateCount, boolean truncated, long elapsedMs, String error, String statement) {
        this(columnNames, rows, rowCount, updateCount, truncated, elapsedMs, error, statement, null);
    }

    /** True when this statement failed. */
    public boolean isError() {
        return error != null;
    }

    /** True when this statement produced a result grid. */
    public boolean isResultSet() {
        return error == null && updateCount < 0;
    }
}
