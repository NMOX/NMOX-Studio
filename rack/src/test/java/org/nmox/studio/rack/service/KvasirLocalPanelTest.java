package org.nmox.studio.rack.service;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.rack.engine.KvasirClient;
import org.nmox.studio.rack.engine.KvasirEndpoint;
import org.nmox.studio.rack.engine.KvasirLocal;
import org.nmox.studio.rack.engine.KvasirLocalFixture;
import org.nmox.studio.rack.engine.KvasirProvider;
import org.nmox.studio.rack.engine.KvasirProvider.Depth;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The address-and-model panel both doors show (the device's KEY… dialog
 * and Options): what its one status line says as the user types, that a
 * refused address cannot be saved, and that Test Connection is one
 * question per click, off the paint thread, newest wins. The probe is a
 * seam, so no socket is opened here.
 */
class KvasirLocalPanelTest {

    @BeforeEach
    @AfterEach
    void reset() {
        KvasirKeys.keyringUsable = false;
        KvasirLocalFixture.forgetEverything();
        KvasirKeys.delete(KvasirProvider.LOCAL);
    }

    private static <T> T onEdt(java.util.concurrent.Callable<T> body) throws Exception {
        Object[] out = new Object[1];
        Exception[] failed = new Exception[1];
        SwingUtilities.invokeAndWait(() -> {
            try {
                out[0] = body.call();
            } catch (Exception e) {
                failed[0] = e;
            }
        });
        if (failed[0] != null) {
            throw failed[0];
        }
        @SuppressWarnings("unchecked")
        T value = (T) out[0];
        return value;
    }

    private static void edt(Runnable body) throws Exception {
        SwingUtilities.invokeAndWait(body);
    }

    private static String awaitStatus(KvasirLocalPanel panel, String wanted) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        String now = onEdt(panel::statusText);
        while (!wanted.equals(now) && System.nanoTime() < deadline) {
            Thread.sleep(10);
            now = onEdt(panel::statusText);
        }
        return now;
    }

    @Test
    @DisplayName("a fresh panel offers the commonest local address, and says the one thing still missing: a model name")
    void freshPanel() throws Exception {
        KvasirLocalPanel panel = onEdt(KvasirLocalPanel::new);
        assertThat(onEdt(panel::typedAuthority)).isEqualTo("localhost:11434");
        assertThat(onEdt(panel::typedScope)).as("what a key typed here is saved for carries the scheme")
                .isEqualTo("http://localhost:11434");
        assertThat(onEdt(panel::refusal))
                .contains("Name the model your server should use, exactly as the server lists it.");
        assertThat(onEdt(panel::statusText))
                .isEqualTo("Name the model your server should use, exactly as the server lists it.");
        assertThat(onEdt(() -> panel.testButton().isEnabled())).as("nothing to test yet").isFalse();
        assertThat(KvasirLocal.url()).as("showing an address saves nothing").isEmpty();
    }

    @Test
    @DisplayName("as the user types, the line under the fields says where requests will be posted")
    void saysWhereItWillPost() throws Exception {
        KvasirLocalPanel panel = onEdt(KvasirLocalPanel::new);
        edt(() -> panel.type("http://localhost:1234", "qwen2.5-coder:7b", ""));
        assertThat(onEdt(panel::refusal)).isEmpty();
        assertThat(onEdt(panel::statusText))
                .isEqualTo("KVASIR will post to http://localhost:1234/v1/chat/completions");
        edt(() -> panel.type("https://gateway.example.com/openai/", "m", ""));
        assertThat(onEdt(panel::statusText))
                .isEqualTo("KVASIR will post to https://gateway.example.com/openai/chat/completions");
        assertThat(onEdt(() -> panel.testButton().isEnabled())).isTrue();
    }

    @Test
    @DisplayName("a refused address shows its sentence in the panel, disables the test, and cannot be saved")
    void aRefusalShowsAndBlocksSave() throws Exception {
        assertThat(KvasirLocal.save("http://localhost:11434/v1", "llama3.2", "")).isEmpty();
        KvasirLocalPanel panel = onEdt(KvasirLocalPanel::new);
        edt(() -> panel.type("http://models.example.com/v1", "other", ""));

        String refusal = KvasirEndpoint.parse("http://models.example.com/v1").sentence();
        assertThat(onEdt(panel::statusText)).isEqualTo(refusal).contains("models.example.com");
        assertThat(onEdt(() -> panel.testButton().isEnabled())).isFalse();
        assertThat(onEdt(panel::typedAuthority)).isEmpty();
        assertThat(onEdt(panel::typedScope)).as("a refused address is nowhere a key could be saved for").isEmpty();
        assertThat(onEdt(panel::save)).isFalse();
        assertThat(KvasirLocal.url()).as("the refused address was not stored").isEqualTo("http://localhost:11434/v1");
        assertThat(KvasirLocal.model(Depth.FAST)).isEqualTo("llama3.2");

        edt(() -> panel.type("https://user:pw@models.example.com/v1", "other", ""));
        assertThat(onEdt(panel::statusText)).as("a secret in the address is refused, and not repeated")
                .startsWith("Take the user name and password out of the address.").doesNotContain("pw");
    }

    @Test
    @DisplayName("THE FIRST SETUP: with no address stored, the address the panel offers is stored by OK when only a model was typed")
    void theOfferedAddressIsStoredOnFirstSetup() throws Exception {
        // the one address a save writes without its field being edited: the
        // starting address shown when nothing is stored. Without it the
        // commonest first setup (Ollama on its own port, type a model, OK)
        // is refused for having no address (mutant S05, 2026-12-23)
        KvasirLocalPanel panel = onEdt(KvasirLocalPanel::new);
        edt(() -> panel.type(KvasirEndpoint.EXAMPLE, "llama3.2", ""));

        assertThat(onEdt(panel::save)).isTrue();
        assertThat(KvasirLocal.url()).isEqualTo("http://localhost:11434/v1");
        assertThat(KvasirLocal.model(Depth.FAST)).isEqualTo("llama3.2");
    }

    @Test
    @DisplayName("save stores what is typed; the next panel shows it")
    void saveRoundTrips() throws Exception {
        KvasirLocalPanel panel = onEdt(KvasirLocalPanel::new);
        edt(() -> panel.type(" http://127.0.0.1:8080/v1/ ", " small ", " big "));
        assertThat(onEdt(panel::save)).isTrue();
        assertThat(KvasirLocal.url()).isEqualTo("http://127.0.0.1:8080/v1");
        assertThat(KvasirLocal.model(Depth.FAST)).isEqualTo("small");
        assertThat(KvasirLocal.model(Depth.DEEP)).isEqualTo("big");
        KvasirLocalPanel again = onEdt(KvasirLocalPanel::new);
        assertThat(onEdt(again::typedAuthority)).isEqualTo("127.0.0.1:8080");
        assertThat(onEdt(again::refusal)).isEmpty();
    }

    @Test
    @DisplayName("inactive (another provider is picked), the panel says nothing and offers no test; every edit tells its host")
    void inactiveAndOnChange() throws Exception {
        KvasirLocalPanel panel = onEdt(KvasirLocalPanel::new);
        int[] changes = {0};
        edt(() -> {
            panel.setOnChange(() -> changes[0]++);
            panel.type("http://localhost:11434/v1", "m", "");
        });
        assertThat(changes[0]).as("one call per field that changed").isGreaterThanOrEqualTo(1);
        edt(() -> panel.setActive(false));
        assertThat(onEdt(panel::statusText)).isEmpty();
        assertThat(onEdt(() -> panel.testButton().isEnabled())).isFalse();
        edt(() -> panel.setActive(true));
        assertThat(onEdt(panel::statusText)).startsWith("KVASIR will post to ");
    }

    @Test
    @DisplayName("Test Connection: one probe per click, off the paint thread, with what is TYPED, and the answer is a sentence")
    void testConnectionAsksOnce() throws Exception {
        List<String> asked = new ArrayList<>();
        boolean[] onPaintThread = {true};
        char[][] keyHandedOver = new char[1][];
        KvasirLocalPanel panel = onEdt(KvasirLocalPanel::new);
        edt(() -> {
            panel.prober = (url, model, key) -> {
                onPaintThread[0] = SwingUtilities.isEventDispatchThread();
                synchronized (asked) {
                    asked.add(url + " | " + model + " | " + (key == null ? "no key" : new String(key)));
                }
                keyHandedOver[0] = key;
                return new KvasirClient.LocalProbe(true, "The server answered.");
            };
            panel.setTypedKey(() -> "sk-typed".toCharArray());
            panel.type("http://localhost:1234/v1", "typed-model", "deep-model");
        });
        assertThat(asked).as("typing asks nothing: only a click does").isEmpty();

        edt(() -> panel.testButton().doClick());
        assertThat(awaitStatus(panel, "The server answered.")).isEqualTo("The server answered.");
        synchronized (asked) {
            assertThat(asked).containsExactly("http://localhost:1234/v1 | typed-model | sk-typed");
        }
        assertThat(onPaintThread[0]).as("the probe ran off the paint thread").isFalse();
        assertThat(keyHandedOver[0]).as("the typed key was wiped after the probe").containsOnly('\0');
        assertThat(KvasirLocal.url()).as("a test saves nothing").isEmpty();
    }

    @Test
    @DisplayName("Test Connection, no key typed: the stored key is used only when it was saved for the host being tested")
    void testConnectionUsesTheStoredKeyOnlyForItsHost() throws Exception {
        assertThat(KvasirLocal.save("https://gateway.example.com/v1", "m", "")).isEmpty();
        KvasirKeys.save(KvasirProvider.LOCAL, "sk-gateway".toCharArray());
        List<String> keys = new ArrayList<>();
        KvasirLocalPanel panel = onEdt(KvasirLocalPanel::new);
        edt(() -> panel.prober = (url, model, key) -> {
            synchronized (keys) {
                keys.add(key == null ? "no key" : new String(key));
            }
            return new KvasirClient.LocalProbe(true, "answered " + url);
        });

        edt(() -> panel.testButton().doClick());
        awaitStatus(panel, "answered https://gateway.example.com/v1");
        edt(() -> panel.type("https://elsewhere.example.net/v1", "m", ""));
        edt(() -> panel.testButton().doClick());
        awaitStatus(panel, "answered https://elsewhere.example.net/v1");
        synchronized (keys) {
            assertThat(keys).as("the gateway's key is not offered to another host")
                    .containsExactly("sk-gateway", "no key");
        }
    }

    @Test
    @DisplayName("LOAD shows what is stored NOW and is not an edit; typing is an edit; a load or a save ends it")
    void loadShowsTheStoreAndIsNotAnEdit() throws Exception {
        assertThat(KvasirLocal.save("https://gateway.example.com/v1", "corp-model", "big")).isEmpty();
        KvasirLocalPanel panel = onEdt(KvasirLocalPanel::new);
        List<String> told = new ArrayList<>();
        edt(() -> panel.setOnChange(() -> told.add("changed")));
        assertThat(onEdt(panel::isEdited)).as("a panel just built shows the store").isFalse();
        assertThat(onEdt(panel::typedAuthority)).isEqualTo("gateway.example.com:443");
        assertThat(onEdt(panel::typedScope)).isEqualTo("https://gateway.example.com:443");

        // the address is changed somewhere else while this panel exists
        assertThat(KvasirLocal.save("http://localhost:11434/v1", "llama3.2", "")).isEmpty();
        assertThat(onEdt(panel::typedAuthority)).as("the panel still shows what it was built with")
                .isEqualTo("gateway.example.com:443");
        edt(panel::load);
        assertThat(onEdt(panel::typedAuthority)).as("load shows the store").isEqualTo("localhost:11434");
        assertThat(onEdt(panel::statusText)).isEqualTo("KVASIR will post to http://localhost:11434/v1/chat/completions");
        assertThat(onEdt(panel::isEdited)).isFalse();
        assertThat(told).as("showing the store is not the person changing it").isEmpty();

        edt(() -> panel.type("http://localhost:1234/v1", "llama3.2", ""));
        assertThat(onEdt(panel::isEdited)).isTrue();
        assertThat(told).isNotEmpty();
        edt(panel::load);
        assertThat(onEdt(panel::isEdited)).as("load discards what was typed").isFalse();
        assertThat(onEdt(panel::typedAuthority)).isEqualTo("localhost:11434");

        edt(() -> panel.type("http://localhost:1234/v1/", "qwen", ""));
        assertThat(onEdt(panel::save)).isTrue();
        assertThat(onEdt(panel::isEdited)).as("what was saved is what is stored").isFalse();
        assertThat(KvasirLocal.url()).isEqualTo("http://localhost:1234/v1");
    }

    @Test
    @DisplayName("NEWEST WINS: an answer about an address the user has since changed is dropped, not shown under the new one")
    void aStaleAnswerIsDropped() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        KvasirLocalPanel panel = onEdt(KvasirLocalPanel::new);
        edt(() -> {
            panel.prober = (url, model, key) -> {
                entered.countDown();
                try {
                    release.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException cancelled) {
                    // the newer edit cancelled this send: fall through and answer late
                }
                return new KvasirClient.LocalProbe(true, "STALE ANSWER about " + url);
            };
            panel.type("http://localhost:1234/v1", "m", "");
            panel.testButton().doClick();
        });
        assertThat(entered.await(10, TimeUnit.SECONDS)).isTrue();
        assertThat(onEdt(panel::statusText)).isEqualTo("Asking the server at localhost:1234\u2026");

        edt(() -> panel.type("http://localhost:9999/v1", "m", ""));
        release.countDown();
        Thread.sleep(200);
        SwingUtilities.invokeAndWait(() -> { });
        assertThat(onEdt(panel::statusText))
                .isEqualTo("KVASIR will post to http://localhost:9999/v1/chat/completions");
    }
}
