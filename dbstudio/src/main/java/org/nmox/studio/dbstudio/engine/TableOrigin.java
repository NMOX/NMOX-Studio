package org.nmox.studio.dbstudio.engine;

import java.util.List;

/**
 * The one table a result grid's rows came from, as the driver reported
 * it for that very result ({@code ResultSetMetaData}), not as the
 * statement's text names it.
 *
 * <p>The difference is the reason this record exists. A name in a
 * statement is resolved by the server, by rules the product cannot see:
 * PostgreSQL's {@code search_path}, a temporary table that hides a real
 * one, the database a MySQL session was moved to with {@code USE}.
 * Before 3.13.4 the edit gate looked the name up itself, in the
 * connection's own list of tables, and could arm an edit with the key of
 * a different table that had the same name. Measured on PostgreSQL 16:
 * with {@code acct} in two schemas, the grid showed one table's row and
 * Apply rewrote the other's (debt ledger 145).
 *
 * <p>What each bundled driver can say, measured (3.13.4): pgJDBC gives
 * the schema, through its own {@code getBaseSchemaName}; MariaDB
 * Connector/J gives the database as the catalog, against MariaDB and
 * MySQL alike; sqlite-jdbc gives the table's name and nothing else. A
 * part a driver does not give is {@code ""}.
 *
 * <p>The same metadata says which of the result's columns are NOT a
 * column of that table: an expression, a function call, a constant.
 * Every bundled driver leaves the table of such a column blank
 * (measured). The server still gives it a label, and PostgreSQL labels
 * {@code length(body)} as {@code length}, which a table can also have as
 * a column. The edit gate matches a grid column to a table column by
 * that label, so it needs to know.
 *
 * @param catalog  the database (MySQL, MariaDB), or {@code ""}
 * @param schema   the schema (PostgreSQL), or {@code ""}
 * @param table    the table's name, never blank
 * @param computed the result's columns that no table gave, as positions
 *                 in the grid counted from 0, in order
 * @param approximate the result's columns that hold approximate numbers
 *                 ({@link KeyText#approximate}), counted the same way.
 *                 The table's description is not enough on PostgreSQL: a
 *                 column of a domain over {@code float8} is described by
 *                 the domain's name, and only the result says
 *                 {@code float8} (measured, PostgreSQL 16)
 */
public record TableOrigin(String catalog, String schema, String table, List<Integer> computed,
        List<Integer> approximate) {

    public TableOrigin {
        catalog = catalog == null ? "" : catalog;
        schema = schema == null ? "" : schema;
        table = table == null ? "" : table;
        computed = computed == null ? List.of() : List.copyOf(computed);
        approximate = approximate == null ? List.of() : List.copyOf(approximate);
    }

    /** A result none of whose columns is an approximate number. */
    public TableOrigin(String catalog, String schema, String table, List<Integer> computed) {
        this(catalog, schema, table, computed, List.of());
    }

    /** A result whose every column is the table's own. */
    public TableOrigin(String catalog, String schema, String table) {
        this(catalog, schema, table, List.of());
    }

    /** True when the two name the same table, whatever their columns. */
    boolean sameTable(TableOrigin other) {
        return other != null && catalog.equals(other.catalog) && schema.equals(other.schema)
                && table.equals(other.table);
    }
}
