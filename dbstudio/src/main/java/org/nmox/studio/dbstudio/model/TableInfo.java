package org.nmox.studio.dbstudio.model;

/**
 * One table or view as reported by {@code DatabaseMetaData.getTables}.
 * Catalog and schema are normalized to {@code ""} when the engine has
 * no such concept (SQLite reports neither).
 *
 * @param catalog the table's catalog, or {@code ""}
 * @param schema  the table's schema, or {@code ""}
 * @param name    the table name
 * @param type    the JDBC table type as the driver spells it: {@code "TABLE"},
 *                {@code "VIEW"}, SQLite's {@code "VIRTUAL TABLE"}, PostgreSQL's
 *                {@code "PARTITIONED TABLE"} or {@code "MATERIALIZED VIEW"}
 */
public record TableInfo(String catalog, String schema, String name, String type) {

    /**
     * True when this entry is a view of any kind rather than a table that
     * holds its own rows: {@code VIEW}, and the drivers' {@code MATERIALIZED
     * VIEW}, {@code TEMPORARY VIEW} and {@code SYSTEM VIEW}. None takes an
     * in-grid edit, and "has no primary key" would be a true but useless
     * thing to say about a materialized view.
     */
    public boolean isView() {
        return type != null && type.trim().toUpperCase(java.util.Locale.ROOT).endsWith("VIEW");
    }
}
