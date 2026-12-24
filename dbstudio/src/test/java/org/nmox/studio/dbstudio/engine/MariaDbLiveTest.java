package org.nmox.studio.dbstudio.engine;

import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.nmox.studio.dbstudio.model.DbEngine;

/**
 * {@link MySqlFamilyLive} against a REAL MariaDB. Skipped unless
 * {@code -Dnmox.maria.live=host:port} names a server. Run it against a
 * throwaway container:
 * {@code docker run --rm -p 127.0.0.1:53306:3306 -e MARIADB_ROOT_PASSWORD=…
 * -e MARIADB_DATABASE=nmox_live mariadb:11}, then
 * {@code -Dnmox.maria.live=127.0.0.1:53306 -Dnmox.live.passwordFile=…}
 * (see {@link LivePassword}).
 *
 * <p>First run: 3.13.3, against MariaDB 11.8.
 */
@EnabledIfSystemProperty(named = "nmox.maria.live", matches = ".+:\\d+")
class MariaDbLiveTest extends MySqlFamilyLive {

    @Override
    String property() {
        return "nmox.maria.live";
    }

    @Override
    DbEngine engine() {
        return DbEngine.MARIADB;
    }

    @Override
    boolean listsTemporaryTables() {
        return true;
    }
}
