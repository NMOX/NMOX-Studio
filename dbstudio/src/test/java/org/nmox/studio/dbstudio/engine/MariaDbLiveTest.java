package org.nmox.studio.dbstudio.engine;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.nmox.studio.dbstudio.model.DbEngine;

import static org.assertj.core.api.Assertions.assertThat;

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

    /**
     * MariaDB has made itself a certificate since 11.4 and proves with a hash
     * over it that it knows the password, so with Use TLS the driver goes on
     * (ledger 142, {@link TlsMode#PROVEN}).
     */
    @Test
    @DisplayName("live: with Use TLS a certificate nobody vouches for is taken once the server has proven the password, and the connection is encrypted")
    void aCertificateItProvesWithThePassword() {
        try (DbClient client = client(true)) {
            assertThat(client.open()).isNull();
            List<String> cipher = client.runConsole("SHOW SESSION STATUS LIKE 'Ssl_cipher';", 10).get(0).rows().get(0);
            System.out.println("[live] Use TLS: " + cipher);
            assertThat(cipher.get(1)).isNotBlank();
        }
    }
}
