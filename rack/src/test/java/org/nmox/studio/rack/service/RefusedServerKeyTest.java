package org.nmox.studio.rack.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.core.secrets.SecretStore;
import org.nmox.studio.rack.engine.KvasirProvider;

import static org.assertj.core.api.Assertions.assertThat;

/** The own-model key belongs to one server, and a keychain that refuses the next one changes nothing about that. Made-up keys. */
class RefusedServerKeyTest {

    private static final String OLD_SERVER = "https://old.example:8443";
    private static final String NEW_SERVER = "https://new.example:8443";

    @BeforeEach
    void keychain() {
        KvasirKeys.keyringUsable = true;
        ProbeKeychain.HELD.clear();
        ProbeKeychain.refusesSaves = false;
        ProbeKeychain.refusesDeletes = false;
        KvasirKeys.env = n -> null;
    }

    @AfterEach
    void restore() throws Exception {
        ProbeKeychain.refusesSaves = false;
        ProbeKeychain.refusesDeletes = false;
        restart();
        KvasirKeys.deleteAllForTest();
        KvasirKeys.env = System::getenv;
        KvasirKeys.keyringUsable = false;
    }

    /** What a restart does to the store: its memory is gone, the keychain and the preferences stay. */
    private static void restart() throws Exception {
        var f = KvasirKeys.class.getDeclaredField("STORE");
        f.setAccessible(true);
        for (KvasirProvider p : KvasirProvider.values()) {
            ((SecretStore) f.get(null)).forgetMemory(p.keyringName());
        }
    }

    @Test
    @DisplayName("a refused key for the new server must not leave the old server's key bound to the new server")
    void theOldServersKeyIsNotGivenToTheNewServer() throws Exception {
        KvasirKeys.saveLocalFor(OLD_SERVER, "made-up-old-key".toCharArray());
        assertThat(KvasirKeysFixture.holds(KvasirKeys.readLocalFor(OLD_SERVER), "made-up-old-key")).as("control").isTrue();
        ProbeKeychain.refusesSaves = true;
        KvasirKeys.saveLocalFor(NEW_SERVER, "made-up-new-key".toCharArray());
        assertThat(KvasirKeysFixture.holds(KvasirKeys.readLocalFor(NEW_SERVER), "made-up-new-key")).as("this session").isTrue();
        assertThat(KvasirKeys.readLocalFor(OLD_SERVER) == null).as("nor the old server either key").isTrue();
        restart();
        assertThat(KvasirKeysFixture.holds(KvasirKeys.readLocalFor(NEW_SERVER), "made-up-old-key"))
                .as("the OLD server's key is handed out for the NEW server").isFalse();
    }
}
