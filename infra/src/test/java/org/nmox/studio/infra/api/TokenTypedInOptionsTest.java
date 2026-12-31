package org.nmox.studio.infra.api;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.core.secrets.SecretStore;

import static org.assertj.core.api.Assertions.assertThat;

/** Two windows take the same token. Made-up tokens, a keychain in memory. */
class TokenTypedInOptionsTest {

    private static final String PREF = "made-up-provider-token";

    @BeforeEach
    void keychain() {
        CloudTokens.keyringUsable = true;
        ProbeKeychain.HELD.clear();
        ProbeKeychain.refusesSaves = false;
    }

    @AfterEach
    void restore() {
        ProbeKeychain.refusesSaves = false;
        CloudTokens.forgetForTest(PREF);
        CloudTokens.keyringUsable = false;
    }

    @Test
    @DisplayName("a token typed in Options after a refused one in the designer is the one that is used")
    void theTokenTypedInOptionsWins() {
        ProbeKeychain.refusesSaves = true;
        CloudTokens.store(PREF, "made-up-refused", "probe");
        ProbeKeychain.refusesSaves = false; // unlocked now
        // what RackOptionsPanelController.storeIfSet does
        SecretStore options = new SecretStore(() -> true, t -> { }, null);
        assertThat(options.saveText("nmox.cloud." + PREF, "made-up-options", "probe")).isTrue();
        SecretStore.writtenElsewhere("nmox.cloud." + PREF);
        assertThat("made-up-options".equals(ProbeKeychain.HELD.get("nmox.cloud." + PREF))).as("control: the keychain has the new one").isTrue();
        assertThat("made-up-refused".equals(CloudTokens.readCached(PREF, "probe")))
                .as("deploys still go out with the token typed before it").isFalse();
        assertThat("made-up-options".equals(CloudTokens.readCached(PREF, "probe"))).isTrue();
    }
}
