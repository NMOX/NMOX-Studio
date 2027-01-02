package org.nmox.studio.rack.service;

import java.awt.Component;
import java.awt.Container;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.rack.engine.KvasirLocal;
import org.nmox.studio.rack.engine.KvasirLocalFixture;
import org.nmox.studio.rack.engine.KvasirProvider;
import org.nmox.studio.rack.options.RackOptionsPanelController;
import org.openide.NotifyDescriptor;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The button API Key… on Settings ▸ Rack &amp; Cloud, pressed while the page
 * holds an address that was typed and not applied. The form used to open with
 * the stored address, so the new server's key was kept for the old server and
 * sent there, and the address just typed was gone.
 */
class KvasirKeyFromSettingsTest {

    private static final String OLD = "https://old.example.com";
    private static final String NEW = "https://new.example.com";

    private RackOptionsPanelController page;
    private JComponent panel;

    @BeforeEach
    void ownModelAtTheOldAddress() throws Exception {
        KvasirLocalFixture.forgetEverything();
        KvasirKeys.keyringUsable = false; // never the OS keychain
        KvasirKeys.env = name -> null; // never this machine's own keys
        assertThat(KvasirLocal.save(OLD + "/v1", "m", "")).isEmpty();
        KvasirProvider.remember(KvasirProvider.LOCAL);
        SwingUtilities.invokeAndWait(() -> {
            page = new RackOptionsPanelController();
            panel = page.getComponent(org.openide.util.Lookup.EMPTY);
            page.update();
        });
    }

    private final java.util.function.Function<NotifyDescriptor, Object> dialogsBefore = KvasirKeySetup.dialogs;
    private final java.util.function.Function<String, String> envBefore = KvasirKeys.env;
    private final boolean keyringBefore = KvasirKeys.keyringUsable;
    private final KvasirProvider providerBefore = KvasirProvider.configured();

    @AfterEach
    void putBack() {
        KvasirKeySetup.dialogs = dialogsBefore;
        KvasirKeys.deleteAllForTest();
        KvasirLocalFixture.forgetEverything();
        KvasirKeys.env = envBefore;
        KvasirKeys.keyringUsable = keyringBefore;
        KvasirProvider.remember(providerBefore);
    }

    /** Types the new address on the page, presses the button, and does {@code inTheForm} before OK. */
    private void typeAndPress(Consumer<JPanel> inTheForm, Runnable whileItIsKept) throws Exception {
        KvasirKeySetup.dialogs = question -> {
            JPanel form = (JPanel) question.getMessage();
            inTheForm.accept(form);
            all(form, JPasswordField.class).get(0).setText("k-typed-now");
            return NotifyDescriptor.OK_OPTION;
        };
        SwingUtilities.invokeAndWait(() -> {
            address(panel).setText(NEW + "/v1");
            all(panel, JButton.class).stream().filter(b -> b.getText().equals("API Key…")).findFirst().orElseThrow().doClick();
            whileItIsKept.run();
        });
        KvasirKeySetup.LANE.post(() -> { }).waitFinished();
        SwingUtilities.invokeAndWait(() -> { });
    }

    private static boolean keyFor(String server) {
        return KvasirKeys.readLocalFor(server + ":443") != null;
    }

    @Test
    @DisplayName("THE KEY IS FOR THE SERVER THAT WAS TYPED: the form goes on from the page's address, and OK keeps both")
    void theKeyIsForTheTypedServer() throws Exception {
        List<String> shown = new ArrayList<>();
        typeAndPress(form -> shown.add(address(form).getText()), () -> { });
        assertThat(shown).containsExactly(NEW + "/v1");
        assertThat(keyFor(NEW)).isTrue();
        assertThat(keyFor(OLD)).as("nothing of it goes to the old server").isFalse();
        assertThat(KvasirLocal.url()).isEqualTo(NEW + "/v1");
        SwingUtilities.invokeAndWait(() -> {
            assertThat(address(panel).getText()).isEqualTo(NEW + "/v1");
            assertThat(page.isChanged()).as("it is stored").isFalse();
        });
    }

    @Test
    @DisplayName("another provider chosen in the form stores no address, and the one typed on the page is still there")
    void anotherProviderLeavesTheTypedAddress() throws Exception {
        typeAndPress(form -> all(form, JComboBox.class).get(0).setSelectedIndex(KvasirProvider.ANTHROPIC.ordinal()), () -> { });
        assertThat(KvasirProvider.configured()).isEqualTo(KvasirProvider.ANTHROPIC);
        assertThat(KvasirLocal.url()).isEqualTo(OLD + "/v1");
        SwingUtilities.invokeAndWait(() -> {
            assertThat(address(panel).getText()).isEqualTo(NEW + "/v1");
            assertThat(page.isChanged()).as("greyed fields are no change").isFalse();
            all(panel, JComboBox.class).get(0).setSelectedIndex(KvasirProvider.LOCAL.ordinal());
            assertThat(page.isChanged()).as("picked again, the address waits for Apply").isTrue();
            page.applyChanges();
        });
        assertThat(KvasirLocal.url()).isEqualTo(NEW + "/v1");
    }

    @Test
    @DisplayName("what is typed on the page while the keychain is being asked stays there")
    void typedMeanwhile() throws Exception {
        typeAndPress(form -> { }, () -> address(panel).setText("https://third.example.com/v1"));
        SwingUtilities.invokeAndWait(() -> {
            assertThat(address(panel).getText()).isEqualTo("https://third.example.com/v1");
            assertThat(page.isChanged()).isTrue();
        });
        assertThat(keyFor(NEW)).isTrue();
    }

    private static JTextField address(Container in) {
        return all(in, KvasirLocalPanel.class).stream().flatMap(p -> all(p, JTextField.class).stream())
                .filter(f -> !(f instanceof JPasswordField)).findFirst().orElseThrow();
    }

    private static <T> List<T> all(Container in, Class<T> kind) {
        List<T> found = new ArrayList<>();
        for (Component c : in.getComponents()) {
            if (kind.isInstance(c)) {
                found.add(kind.cast(c));
            }
            if (c instanceof Container inner) {
                found.addAll(all(inner, kind));
            }
        }
        return found;
    }
}
