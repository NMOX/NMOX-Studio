package org.nmox.studio.web3.ui;

import com.sun.net.httpserver.HttpServer;
import java.awt.Component;
import java.awt.EventQueue;
import java.awt.SecondaryLoop;
import java.awt.Toolkit;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.openide.NotifyDescriptor;
import org.openide.util.Lookup;
import org.openide.util.lookup.Lookups;
import org.openide.util.lookup.ProxyLookup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.nmox.studio.web3.ui.StudioFixture.all;
import static org.nmox.studio.web3.ui.StudioFixture.said;

/** Add Network: what it refuses and in which words, what Detect asks the node, and where a secret address goes. */
class NetworkDialogTest {

    private final StudioFixture.Person person = new StudioFixture.Person();
    private HttpServer node;

    @AfterEach
    void stop() {
        if (node != null) {
            node.stop(0);
        }
    }

    /** Answers {@code json} to whatever is asked. */
    private String node(String json) throws Exception {
        node = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        node.createContext("/", ex -> {
            byte[] body = json.getBytes(StandardCharsets.UTF_8);
            ex.getRequestBody().readAllBytes();
            ex.sendResponseHeaders(200, body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });
        node.start();
        return "http://127.0.0.1:" + node.getAddress().getPort();
    }

    private NetworkDialog.Result shown(Set<String> taken) throws Exception {
        NetworkDialog.Result[] result = new NetworkDialog.Result[1];
        Throwable[] thrown = new Throwable[1];
        SwingUtilities.invokeAndWait(() -> Lookups.executeWith(
                new ProxyLookup(Lookups.singleton(person), Lookup.getDefault()), () -> {
                    try {
                        result[0] = NetworkDialog.show(taken);
                    } catch (RuntimeException | AssertionError e) {
                        thrown[0] = e;
                    }
                }));
        if (thrown[0] != null) {
            throw new AssertionError(thrown[0]);
        }
        return result[0];
    }

    /** Does something with the form and presses the button it answers with. */
    private void then(Consumer<Component> does, Object button) {
        person.then(d -> {
            does.accept((Component) d.getMessage());
            return button;
        });
    }

    private static Map<String, String> fields(String name, String url, String chain) {
        return Map.of(Bundle.NetworkDialog_nameA11y(), name, Bundle.NetworkDialog_urlA11y(), url,
                Bundle.NetworkDialog_chainIdA11y(), chain);
    }

    @Test
    @DisplayName("each thing that is missing or wrong is said, and the form comes back until it is right")
    void refusals() throws Exception {
        List<List<String>> wrong = List.of(
                List.of("", "http://127.0.0.1:1", "1", Bundle.NetworkDialog_needName()),
                List.of("ANVIL", "http://127.0.0.1:1", "1", Bundle.NetworkDialog_nameTaken("ANVIL")),
                List.of("Mine", " ", "1", Bundle.NetworkDialog_needUrl()),
                List.of("Mine", "ws://127.0.0.1:1", "1", Bundle.NetworkDialog_needHttpUrl()),
                List.of("Mine", "http://", "1", Bundle.NetworkDialog_needHttpUrl()),
                List.of("Mine", "http://127.0.0.1:1", "0", Bundle.NetworkDialog_chainIdPositive()),
                List.of("Mine", "http://127.0.0.1:1", "0x1", Bundle.NetworkDialog_chainIdWhole()));
        for (List<String> one : wrong) {
            person.fills(fields(one.get(0), one.get(1), one.get(2))).then(NotifyDescriptor.OK_OPTION);
        }
        person.fills(fields(" Mine ", " http://127.0.0.1:1 ", " 7 "));
        NetworkDialog.Result result = shown(Set.of("anvil"));
        for (int i = 0; i < wrong.size(); i++) {
            assertThat(person.question(2 * i + 1)).contains(wrong.get(i).get(3));
        }
        assertThat(result.network().name()).isEqualTo("Mine");
        assertThat(result.network().chainId()).isEqualTo(7);
        assertThat(result.network().plainUrl()).isEqualTo("http://127.0.0.1:1");
        assertThat(result.secretUrl()).isNull();
    }

    @Test
    @DisplayName("an address marked secret is handed over beside the network, and is not in it")
    void aSecretAddress() throws Exception {
        String url = "https://rpc.example.test/v2/KEY";
        then(form -> {
            fields("Paid", url, "1").forEach((name, value) -> StudioFixture.input(form, name).setText(value));
            all(form, JCheckBox.class).get(0).setSelected(true);
        }, NotifyDescriptor.OK_OPTION);
        NetworkDialog.Result result = shown(Set.of());
        assertThat(result.network().secretUrl()).isTrue();
        assertThat(result.network().plainUrl()).isNull();
        assertThat(new String(result.secretUrl())).isEqualTo(url);
    }

    @Test
    @DisplayName("a preset fills the three fields, \u201ccustom\u201d leaves them, and Cancel adds nothing")
    void presets() throws Exception {
        then(form -> {
            JComboBox<?> presets = all(form, JComboBox.class).get(0);
            presets.setSelectedIndex(2);
            assertThat(StudioFixture.input(form, Bundle.NetworkDialog_chainIdA11y()).getText()).isEqualTo("11155111");
            presets.setSelectedIndex(0);
            assertThat(StudioFixture.input(form, Bundle.NetworkDialog_nameA11y()).getText()).isEqualTo("Sepolia");
        }, NotifyDescriptor.CANCEL_OPTION);
        assertThat(shown(Set.of())).isNull();
    }

    /** Presses Detect and stays until the worker's answer has been handed to the form. */
    private static void detects(Component form, String url) {
        StudioFixture.input(form, Bundle.NetworkDialog_urlA11y()).setText(url);
        JButton detect = all(form, JButton.class).stream()
                .filter(b -> Bundle.NetworkDialog_detect().equals(b.getText())).findFirst().orElseThrow();
        detect.doClick(0);
        if (url.isBlank()) {
            return;
        }
        assertThat(detect.isEnabled()).as("one question at a time").isFalse();
        // the workers are met all at once: each has ended what it was doing
        CountDownLatch met = new CountDownLatch(3);
        for (int i = 0; i < 3; i++) {
            Web3StudioTopComponent.RP.post(() -> {
                met.countDown();
                try {
                    met.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
        }
        try {
            assertThat(met.await(30, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
        SecondaryLoop rest = Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
        EventQueue.invokeLater(rest::exit);
        rest.enter();
        assertThat(detect.isEnabled()).as("it can be asked again").isTrue();
    }

    @Test
    @DisplayName("Detect writes the chain the node names; a node that refuses or is not there is told, and what was typed stays")
    void detect() throws Exception {
        String good = node("{\"jsonrpc\":\"2.0\",\"id\":1,\"result\":\"0xaa36a7\"}");
        then(form -> {
            detects(form, " ");
            assertThat(said(form)).contains(Bundle.NetworkDialog_enterUrlFirst());
            detects(form, good);
            assertThat(StudioFixture.input(form, Bundle.NetworkDialog_chainIdA11y()).getText()).isEqualTo("11155111");
            assertThat(said(form)).contains(Bundle.NetworkDialog_detected("11155111"));
        }, NotifyDescriptor.CANCEL_OPTION);
        shown(Set.of());
        node.stop(0);

        String refuses = node("{\"jsonrpc\":\"2.0\",\"id\":1,\"error\":{\"code\":-32601,\"message\":\"<html>not here\"}}");
        then(form -> {
            StudioFixture.input(form, Bundle.NetworkDialog_chainIdA11y()).setText("5");
            detects(form, refuses);
            assertThat(said(form)).contains("not here");
            assertThat(all(form, JLabel.class)).as("a node's words are not markup")
                    .noneMatch(l -> l.getText() != null && l.getText().startsWith("<html>not here"));
            detects(form, "http://127.0.0.1:1/");
            assertThat(said(form)).doesNotContain(Bundle.NetworkDialog_asking());
            assertThat(StudioFixture.input(form, Bundle.NetworkDialog_chainIdA11y()).getText()).isEqualTo("5");
        }, NotifyDescriptor.CANCEL_OPTION);
        shown(Set.of());
    }
}
