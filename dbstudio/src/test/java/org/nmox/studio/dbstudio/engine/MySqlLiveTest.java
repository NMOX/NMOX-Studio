package org.nmox.studio.dbstudio.engine;

import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.nmox.studio.dbstudio.model.DbEngine;

/**
 * {@link MySqlFamilyLive} against a REAL MySQL, Oracle's server, which
 * DB Studio reaches through the same MariaDB Connector/J. Skipped unless
 * {@code -Dnmox.mysql.live=host:port} names a server. Run it against a
 * throwaway container:
 * {@code docker run --rm -p 127.0.0.1:53307:3306 -e MYSQL_ROOT_PASSWORD=…
 * -e MYSQL_DATABASE=nmox_live mysql:8.4}, then
 * {@code -Dnmox.mysql.live=127.0.0.1:53307 -Dnmox.live.passwordFile=…}
 * (see {@link LivePassword}).
 *
 * <p>First run: 3.13.4, against MySQL 8.4.
 */
@EnabledIfSystemProperty(named = "nmox.mysql.live", matches = ".+:\\d+")
class MySqlLiveTest extends MySqlFamilyLive {

    @Override
    String property() {
        return "nmox.mysql.live";
    }

    @Override
    DbEngine engine() {
        return DbEngine.MYSQL;
    }

    @Override
    boolean listsTemporaryTables() {
        return false;
    }
}
