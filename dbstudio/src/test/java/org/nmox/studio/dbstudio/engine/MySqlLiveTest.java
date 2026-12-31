package org.nmox.studio.dbstudio.engine;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.nmox.studio.dbstudio.model.DbEngine;

import static org.assertj.core.api.Assertions.assertThat;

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

    /**
     * MySQL makes itself a certificate at its first start, and nobody vouches
     * for it. {@code caching_sha2_password} has no way to prove the server
     * either, so with Use TLS the driver refuses (ledger 142).
     */
    @Test
    @DisplayName("live: with Use TLS a certificate nobody vouches for is refused, and the sentence says so and keeps the driver's words")
    void aCertificateNobodyVouchesFor() {
        try (DbClient client = client(true)) {
            String refused = client.open();
            System.out.println("[live] Use TLS: " + refused);
            assertThat(refused).contains("certificate could not be verified", "caching_sha2_password");
        }
    }
}
