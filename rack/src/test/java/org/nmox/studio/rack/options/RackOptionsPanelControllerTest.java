package org.nmox.studio.rack.options;

import javax.swing.JComponent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.rack.devices.ReflexDevice;
import org.openide.util.NbPreferences;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tools → Options → Rack & Cloud: the controller round-trips the REFLEX
 * poll interval through NbPreferences and reports its trivial validity
 * contract. The token fields are write-only (blank keeps the stored
 * value), so we exercise the interval, which is safe to read back.
 */
class RackOptionsPanelControllerTest {

    @Test
    @DisplayName("The panel builds and is a JComponent")
    void buildsPanel() {
        RackOptionsPanelController c = new RackOptionsPanelController();
        JComponent comp = c.getComponent(org.openide.util.Lookup.EMPTY);
        assertThat(comp).isNotNull();
        // idempotent: a second call returns the same cached panel
        assertThat(c.getComponent(org.openide.util.Lookup.EMPTY)).isSameAs(comp);
    }

    @Test
    @DisplayName("isValid and isChanged report their fixed contract")
    void validityContract() {
        RackOptionsPanelController c = new RackOptionsPanelController();
        assertThat(c.isValid()).isTrue();
        assertThat(c.isChanged())
                .as("a panel nobody has opened has no unsaved changes; this used to "
                        + "return a bare true, so the dialog believed otherwise")
                .isFalse();
        assertThat(c.getHelpCtx()).isNotNull();
    }

    @Test
    @DisplayName("update loads the stored REFLEX interval; applyChanges writes it back")
    void reflexIntervalRoundTrips() {
        var prefs = NbPreferences.forModule(ReflexDevice.class);
        int original = prefs.getInt("reflexIntervalMs", 1200);
        try {
            prefs.putInt("reflexIntervalMs", 3400);

            RackOptionsPanelController c = new RackOptionsPanelController();
            c.update(); // pulls 3400 into the spinner
            // change the stored value out from under it, then applyChanges
            // must write the spinner's 3400 back (not read 9999)
            prefs.putInt("reflexIntervalMs", 9999);
            c.applyChanges();
            assertThat(prefs.getInt("reflexIntervalMs", -1)).isEqualTo(3400);
        } finally {
            prefs.putInt("reflexIntervalMs", original);
        }
    }

    // ---- KVASIR's own-model provider in this panel --------------------------

    private static <T extends java.awt.Component> java.util.List<T> all(java.awt.Container root, Class<T> type) {
        java.util.List<T> found = new java.util.ArrayList<>();
        for (java.awt.Component child : root.getComponents()) {
            if (type.isInstance(child)) {
                found.add(type.cast(child));
            }
            if (child instanceof java.awt.Container inner) {
                found.addAll(all(inner, type));
            }
        }
        return found;
    }

    @SuppressWarnings("unchecked")
    private static javax.swing.JComboBox<String> providerCombo(JComponent panel) {
        return all(panel, javax.swing.JComboBox.class).stream()
                .filter(combo -> "KVASIR AI provider".equals(combo.getAccessibleContext().getAccessibleName()))
                .findFirst().orElseThrow();
    }

    /** The own-model panel's three fields, in reading order: address, Fast, Deep. */
    private static java.util.List<javax.swing.JTextField> ownModelFields(JComponent panel) {
        var own = all(panel, org.nmox.studio.rack.service.KvasirLocalPanel.class);
        assertThat(own).hasSize(1);
        var fields = all(own.get(0), javax.swing.JTextField.class);
        assertThat(fields).hasSize(3);
        return fields;
    }

    @Test
    @DisplayName("the provider list ends with the own-model provider, and the three before it keep their rows")
    void providerRows() throws Exception {
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            RackOptionsPanelController c = new RackOptionsPanelController();
            var combo = providerCombo(c.getComponent(org.openide.util.Lookup.EMPTY));
            assertThat(combo.getItemCount()).isEqualTo(4);
            assertThat(combo.getItemAt(0)).isEqualTo("Claude (Anthropic)");
            assertThat(combo.getItemAt(3)).isEqualTo("Your own model (OpenAI-compatible)");
        });
    }

    @Test
    @DisplayName("own model picked with a refused address: the panel is INVALID, and Apply changes neither the provider nor the address")
    void aRefusedAddressCannotBeApplied() throws Exception {
        org.nmox.studio.rack.engine.KvasirLocalFixture.forgetEverything();
        try {
            org.nmox.studio.rack.engine.KvasirProvider.remember(org.nmox.studio.rack.engine.KvasirProvider.OPENAI);
            javax.swing.SwingUtilities.invokeAndWait(() -> {
                RackOptionsPanelController c = new RackOptionsPanelController();
                JComponent panel = c.getComponent(org.openide.util.Lookup.EMPTY);
                c.update();
                var combo = providerCombo(panel);
                assertThat(combo.getSelectedIndex()).as("a choice saved by id selects its own row").isEqualTo(1);
                assertThat(c.isValid()).isTrue();

                int[] validityEvents = {0};
                c.addPropertyChangeListener(evt -> {
                    if (org.netbeans.spi.options.OptionsPanelController.PROP_VALID.equals(evt.getPropertyName())) {
                        validityEvents[0]++;
                    }
                });
                combo.setSelectedIndex(3);
                var fields = ownModelFields(panel);
                fields.get(0).setText("http://models.example.com/v1");
                fields.get(1).setText("llama3.2");
                assertThat(c.isValid()).as("plain http to another machine").isFalse();
                assertThat(validityEvents[0]).as("the dialog was told to re-ask").isPositive();
                c.applyChanges();
                assertThat(org.nmox.studio.rack.engine.KvasirProvider.configured())
                        .isEqualTo(org.nmox.studio.rack.engine.KvasirProvider.OPENAI);
                assertThat(org.nmox.studio.rack.engine.KvasirLocal.url()).isEmpty();

                combo.setSelectedIndex(0);
                assertThat(c.isValid()).as("a refused address under a provider that is not picked blocks nothing")
                        .isTrue();
            });
        } finally {
            org.nmox.studio.rack.engine.KvasirLocalFixture.forgetEverything();
        }
    }

    @Test
    @DisplayName("own model picked with a lawful address and a model: Apply stores both and makes it the provider")
    void aLawfulAddressIsApplied() throws Exception {
        org.nmox.studio.rack.engine.KvasirLocalFixture.forgetEverything();
        try {
            javax.swing.SwingUtilities.invokeAndWait(() -> {
                RackOptionsPanelController c = new RackOptionsPanelController();
                JComponent panel = c.getComponent(org.openide.util.Lookup.EMPTY);
                c.update();
                providerCombo(panel).setSelectedIndex(3);
                assertThat(c.isValid()).as("no model named yet").isFalse();
                var fields = ownModelFields(panel);
                fields.get(0).setText("http://localhost:1234/v1/");
                fields.get(1).setText("qwen2.5-coder:7b");
                assertThat(c.isValid()).isTrue();
                c.applyChanges();
                assertThat(org.nmox.studio.rack.engine.KvasirProvider.configured())
                        .isEqualTo(org.nmox.studio.rack.engine.KvasirProvider.LOCAL);
                assertThat(org.nmox.studio.rack.engine.KvasirLocal.url()).isEqualTo("http://localhost:1234/v1");
                assertThat(org.nmox.studio.rack.engine.KvasirProvider.LOCAL
                        .model(org.nmox.studio.rack.engine.KvasirProvider.Depth.DEEP)).isEqualTo("qwen2.5-coder:7b");
            });
        } finally {
            org.nmox.studio.rack.engine.KvasirLocalFixture.forgetEverything();
        }
    }

    @Test
    @DisplayName("Listener registration and cancel are inert but callable")
    void listenersAndCancel() {
        RackOptionsPanelController c = new RackOptionsPanelController();
        java.beans.PropertyChangeListener l = evt -> { };
        c.addPropertyChangeListener(l);
        c.removePropertyChangeListener(l);
        c.cancel(); // no-op, must not throw
    }
}
