package org.nmox.studio.dbstudio.engine;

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
 * @param catalog the database (MySQL, MariaDB), or {@code ""}
 * @param schema  the schema (PostgreSQL), or {@code ""}
 * @param table   the table's name, never blank
 */
public record TableOrigin(String catalog, String schema, String table) {

    public TableOrigin {
        catalog = catalog == null ? "" : catalog;
        schema = schema == null ? "" : schema;
        table = table == null ? "" : table;
    }
}
