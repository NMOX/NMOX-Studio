package org.nmox.studio.rack.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.rack.engine.KvasirLocal;
import org.nmox.studio.rack.engine.KvasirLocalFixture;
import org.nmox.studio.rack.engine.KvasirProvider;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Consent and the key, for a model server the user names: both are given
 * for ONE {@code host:port}, and neither follows the address when it
 * changes. A yes to send a failure to the model on this machine is not a
 * yes to send it to the gateway the address was later pointed at, and a
 * key typed for that gateway is not sent to the next host.
 */
class KvasirLocalConsentTest {

    private static final String KIND = "local.test.kind";

    /** Forgets the own-model settings; the provider choice is put back by each test. */
    private static void clearLocalSettings() {
        KvasirProvider before = KvasirProvider.configured();
        KvasirLocalFixture.forgetEverything();
        KvasirProvider.remember(before);
    }

    private static void pointAt(String url) {
        assertThat(KvasirLocal.save(url, "llama3.2", "")).as("the test's own address is lawful").isEmpty();
    }

    @BeforeEach
    @AfterEach
    void reset() {
        KvasirKeys.keyringUsable = false;
        KvasirProvider.remember(KvasirProvider.LOCAL);
        pointAt("http://localhost:11434/v1");
        KvasirConsent.revokeForTest();
        KvasirConsent.revokeCodeForTest();
        KvasirConsent.revokeKindForTest(KIND);
        KvasirKeys.delete(KvasirProvider.LOCAL);
        clearLocalSettings();
        KvasirProvider.remember(KvasirProvider.ANTHROPIC);
        KvasirConsent.revokeForTest();
        KvasirConsent.revokeCodeForTest();
        KvasirConsent.revokeKindForTest(KIND);
    }

    // ---- consent is per host -------------------------------------------------

    @Test
    @DisplayName("CONSENT PER HOST: a yes for one host is not a yes for the host the address is changed to")
    void consentDoesNotFollowTheAddressToAnotherHost() {
        KvasirProvider.remember(KvasirProvider.LOCAL);
        pointAt("http://localhost:11434/v1");
        KvasirConsent.grant();
        KvasirConsent.grantCode();
        KvasirConsent.grantKind(KIND);
        assertThat(KvasirConsent.isGranted()).isTrue();
        assertThat(KvasirConsent.isCodeGranted()).isTrue();
        assertThat(KvasirConsent.isKindGranted(KIND)).isTrue();

        pointAt("https://gateway.example.com/v1");
        assertThat(KvasirConsent.isGranted()).as("failure flow: the gateway was never agreed to").isFalse();
        assertThat(KvasirConsent.isCodeGranted()).as("code flow: source goes nowhere new unasked").isFalse();
        assertThat(KvasirConsent.isKindGranted(KIND)).as("kind flow").isFalse();
    }

    @Test
    @DisplayName("CONSENT PER HOST: another port on the same host is another server, and is asked about")
    void anotherPortIsAnotherServer() {
        KvasirProvider.remember(KvasirProvider.LOCAL);
        pointAt("http://localhost:11434/v1");
        KvasirConsent.grantCode();
        pointAt("http://localhost:8080/v1");
        assertThat(KvasirConsent.isCodeGranted()).isFalse();
        pointAt("http://127.0.0.1:11434/v1");
        assertThat(KvasirConsent.isCodeGranted()).as("a different loopback form is a different name").isFalse();
    }

    @Test
    @DisplayName("the same server under a changed path, model or trailing slash keeps its yes")
    void theSameServerKeepsItsYes() {
        KvasirProvider.remember(KvasirProvider.LOCAL);
        pointAt("http://localhost:11434/v1");
        KvasirConsent.grant();
        assertThat(KvasirLocal.save("http://localhost:11434/v1/", "another-model", "deep-one")).isEmpty();
        assertThat(KvasirConsent.isGranted()).isTrue();
        pointAt("http://LOCALHOST:11434");
        assertThat(KvasirConsent.isGranted()).as("the bare origin is the same host:port").isTrue();
    }

    @Test
    @DisplayName("only one server's yes is remembered: changing back asks again after another server was agreed to")
    void oneServerAtATime() {
        KvasirProvider.remember(KvasirProvider.LOCAL);
        pointAt("http://localhost:11434/v1");
        KvasirConsent.grant();
        pointAt("https://gateway.example.com/v1");
        KvasirConsent.grant();
        assertThat(KvasirConsent.isGranted()).isTrue();
        pointAt("http://localhost:11434/v1");
        assertThat(KvasirConsent.isGranted()).isFalse();
    }

    @Test
    @DisplayName("with no valid address there is nobody to have agreed about: nothing is granted and nothing is recorded")
    void noAddressNoGrant() {
        KvasirProvider.remember(KvasirProvider.LOCAL);
        clearLocalSettings();
        KvasirConsent.grant();
        assertThat(KvasirConsent.isGranted()).isFalse();
        pointAt("http://localhost:11434/v1");
        assertThat(KvasirConsent.isGranted()).as("a grant made with no address did not land on the next one").isFalse();
    }

    @Test
    @DisplayName("LOCAL's grants are its own: they neither grant nor revoke Claude's, and Claude's do not grant LOCAL")
    void localGrantsAreScoped() {
        KvasirProvider.remember(KvasirProvider.ANTHROPIC);
        KvasirConsent.grant();
        KvasirProvider.remember(KvasirProvider.LOCAL);
        pointAt("http://localhost:11434/v1");
        assertThat(KvasirConsent.isGranted()).as("a yes to Anthropic is not a yes to a model server").isFalse();
        assertThat(KvasirConsent.scoped("kvasir.code.consent")).isEqualTo("kvasir.code.consent.local");
        KvasirConsent.grant();
        KvasirConsent.revokeForTest();
        KvasirProvider.remember(KvasirProvider.ANTHROPIC);
        assertThat(KvasirConsent.isGranted()).as("the Claude grant survived").isTrue();
    }

    // ---- what the dialog says ------------------------------------------------

    @Test
    @DisplayName("the consent names the host of the typed address and says whether that is this machine")
    void recipientSaysWhere() {
        pointAt("http://localhost:11434/v1");
        assertThat(KvasirConsent.recipient(KvasirProvider.LOCAL))
                .isEqualTo("your own model server at localhost:11434, an address on this machine");
        pointAt("http://[::1]:8080");
        assertThat(KvasirConsent.recipient(KvasirProvider.LOCAL))
                .isEqualTo("your own model server at [::1]:8080, an address on this machine");
        pointAt("https://gateway.example.com/openai");
        assertThat(KvasirConsent.recipient(KvasirProvider.LOCAL))
                .isEqualTo("your own model server at gateway.example.com:443, which is another machine");
        assertThat(KvasirConsent.recipient(KvasirProvider.GOOGLE)).as("the hosted wording is unchanged")
                .isEqualTo("Google's API (Gemini)");
    }

    @Test
    @DisplayName("the key line is true: a hosted key authenticates; a server with no key is told none is sent")
    void keyLineIsTrue() {
        String authenticates = "Your API key is used to authenticate the request.";
        String none = "No API key is sent: none is stored for this server.";
        assertThat(KvasirConsent.keyLine(KvasirProvider.ANTHROPIC)).isEqualTo(authenticates);
        assertThat(KvasirConsent.keyLine(KvasirProvider.OPENAI)).isEqualTo(authenticates);

        pointAt("http://localhost:11434/v1");
        assertThat(KvasirConsent.keyLine(KvasirProvider.LOCAL)).isEqualTo(none);
        KvasirKeys.save(KvasirProvider.LOCAL, "sk-local".toCharArray());
        assertThat(KvasirConsent.keyLine(KvasirProvider.LOCAL)).isEqualTo(authenticates);
        pointAt("https://gateway.example.com/v1");
        assertThat(KvasirConsent.keyLine(KvasirProvider.LOCAL))
                .as("the key was saved for another server and will not be sent to this one").isEqualTo(none);
    }

    // ---- the key is bound to its server --------------------------------------

    @Test
    @DisplayName("KEY PER HOST: a key saved for one server is not sent to the server the address is changed to")
    void theKeyDoesNotFollowTheAddress() {
        pointAt("https://gateway.example.com/v1");
        KvasirKeys.save(KvasirProvider.LOCAL, "sk-gateway".toCharArray());
        assertThat(KvasirKeys.read(KvasirProvider.LOCAL)).isEqualTo("sk-gateway".toCharArray());
        assertThat(KvasirLocal.keyHost()).isEqualTo("gateway.example.com:443");

        pointAt("https://elsewhere.example.net/v1");
        assertThat(KvasirKeys.read(KvasirProvider.LOCAL)).as("another host gets no key").isNull();
        assertThat(KvasirKeys.hasKey(KvasirProvider.LOCAL)).isFalse();
        pointAt("https://gateway.example.com:8443/v1");
        assertThat(KvasirKeys.read(KvasirProvider.LOCAL)).as("another port gets no key").isNull();
        assertThat(KvasirKeys.readLocalFor("elsewhere.example.net:443")).isNull();
        assertThat(KvasirKeys.readLocalFor("")).isNull();
        assertThat(KvasirKeys.readLocalFor(null)).isNull();

        pointAt("https://gateway.example.com/v1/");
        assertThat(KvasirKeys.read(KvasirProvider.LOCAL)).as("back at its own server, the key is there")
                .isEqualTo("sk-gateway".toCharArray());
        assertThat(KvasirKeys.readLocalFor("gateway.example.com:443")).isEqualTo("sk-gateway".toCharArray());
    }

    @Test
    @DisplayName("a key cannot be saved for nowhere, and forgetting it forgets which server it was for")
    void keyNeedsAServer() {
        clearLocalSettings();
        KvasirKeys.save(KvasirProvider.LOCAL, "sk-orphan".toCharArray());
        pointAt("http://localhost:11434/v1");
        assertThat(KvasirKeys.read(KvasirProvider.LOCAL)).as("a key saved with no address was not kept").isNull();

        KvasirKeys.save(KvasirProvider.LOCAL, "sk-local".toCharArray());
        assertThat(KvasirKeys.hasKey(KvasirProvider.LOCAL)).isTrue();
        KvasirKeys.delete(KvasirProvider.LOCAL);
        assertThat(KvasirKeys.read(KvasirProvider.LOCAL)).isNull();
        assertThat(KvasirLocal.keyHost()).isEmpty();
    }

    @Test
    @DisplayName("LOCAL's key is its own: it is never another provider's, has no environment fallback, and the no-argument read follows it")
    void localKeyIsItsOwn() {
        KvasirKeys.env = name -> "sk-from-env";
        try {
            pointAt("http://localhost:11434/v1");
            assertThat(KvasirKeys.read(KvasirProvider.LOCAL)).as("no environment variable feeds it").isNull();
            KvasirKeys.save(KvasirProvider.LOCAL, "sk-local".toCharArray());
            KvasirKeys.env = name -> null;
            assertThat(KvasirKeys.read(KvasirProvider.OPENAI)).isNull();
            assertThat(KvasirKeys.read(KvasirProvider.ANTHROPIC)).isNull();
            KvasirProvider.remember(KvasirProvider.LOCAL);
            assertThat(KvasirKeys.read()).isEqualTo("sk-local".toCharArray());
        } finally {
            KvasirKeys.env = System::getenv;
        }
    }

    @Test
    @DisplayName("THE SERVER ON SCREEN AT OK: a key is stored for the host:port it was typed for, whatever address is stored by the time the save runs")
    void aKeyIsStoredForTheServerItWasTypedFor() {
        // the person typed a key for the gateway and pressed OK; the save
        // runs later on its own lane, and by then the address is another one
        pointAt("http://localhost:11434/v1");
        KvasirKeys.saveLocalFor("gateway.example.com:443", "sk-gateway".toCharArray());

        assertThat(KvasirLocal.keyHost()).isEqualTo("gateway.example.com:443");
        assertThat(KvasirKeys.read(KvasirProvider.LOCAL))
                .as("the server stored NOW is not the one the key was typed for: it gets no key").isNull();
        assertThat(KvasirKeys.readLocalFor("gateway.example.com:443")).isEqualTo("sk-gateway".toCharArray());
        pointAt("https://gateway.example.com/v1");
        assertThat(KvasirKeys.read(KvasirProvider.LOCAL)).isEqualTo("sk-gateway".toCharArray());
    }

    @Test
    @DisplayName("a new key for a new server never leaves the OLD server's key readable as the new server's, and nowhere is not a server")
    void aNewKeyReplacesTheBindingWhole() {
        pointAt("https://gateway.example.com/v1");
        KvasirKeys.save(KvasirProvider.LOCAL, "sk-gateway".toCharArray());
        KvasirKeys.saveLocalFor("localhost:11434", "sk-local".toCharArray());

        assertThat(KvasirKeys.readLocalFor("gateway.example.com:443")).as("the old server's key is gone").isNull();
        assertThat(KvasirKeys.readLocalFor("localhost:11434")).isEqualTo("sk-local".toCharArray());

        KvasirKeys.saveLocalFor("", "sk-nowhere".toCharArray());
        KvasirKeys.saveLocalFor(null, "sk-nowhere".toCharArray());
        assertThat(KvasirKeys.readLocalFor("localhost:11434"))
                .as("a save for nowhere stores nothing and disturbs nothing").isEqualTo("sk-local".toCharArray());
        assertThat(KvasirLocal.keyHost()).isEqualTo("localhost:11434");
    }

    @Test
    @DisplayName("a key no header can carry is not stored, for any provider; a key with stray space around it is stored trimmed")
    void onlyASendableKeyIsKept() {
        KvasirKeys.env = name -> null;
        try {
            pointAt("http://localhost:11434/v1");
            for (KvasirProvider provider : KvasirProvider.values()) {
                KvasirKeys.delete(provider);
                KvasirKeys.save(provider, "sk-SECRET\u200BKEY".toCharArray());
                assertThat(KvasirKeys.read(provider)).as("%s: an unsendable key", provider).isNull();
                KvasirKeys.save(provider, "  sk-pasted\n".toCharArray());
                assertThat(KvasirKeys.read(provider)).as("%s: trimmed", provider).isEqualTo("sk-pasted".toCharArray());
                KvasirKeys.save(provider, "sk two words".toCharArray());
                assertThat(KvasirKeys.read(provider)).as("%s: a refused key does not replace the good one", provider)
                        .isEqualTo("sk-pasted".toCharArray());
                KvasirKeys.delete(provider);
            }
        } finally {
            KvasirKeys.env = System::getenv;
        }
    }
}
