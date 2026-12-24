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
    @DisplayName("update loads the stored REFLEX interval; applyChanges writes the one the person CHANGED, and leaves alone one they did not")
    void reflexIntervalRoundTrips() throws Exception {
        var prefs = NbPreferences.forModule(ReflexDevice.class);
        int original = prefs.getInt("reflexIntervalMs", 1200);
        try {
            prefs.putInt("reflexIntervalMs", 3400);
            javax.swing.SwingUtilities.invokeAndWait(() -> {
                RackOptionsPanelController c = new RackOptionsPanelController();
                JComponent panel = c.getComponent(org.openide.util.Lookup.EMPTY);
                c.update(); // pulls 3400 into the spinner
                javax.swing.JSpinner spinner = all(panel, javax.swing.JSpinner.class).get(0);
                assertThat(spinner.getValue()).isEqualTo(3400);
                assertThat(c.isChanged()).isFalse();

                // not touched here, changed somewhere else meanwhile: an OK
                // in this dialog must not put the old 3400 back over it
                prefs.putInt("reflexIntervalMs", 9999);
                c.applyChanges();
                assertThat(prefs.getInt("reflexIntervalMs", -1))
                        .as("a control nobody moved is not written").isEqualTo(9999);

                // moved here: that is written
                spinner.setValue(2600);
                assertThat(c.isChanged()).isTrue();
                c.applyChanges();
                assertThat(prefs.getInt("reflexIntervalMs", -1)).isEqualTo(2600);
                assertThat(c.isChanged()).as("applied: nothing is pending").isFalse();
            });
        } finally {
            prefs.putInt("reflexIntervalMs", original);
        }
    }

    // ---- update / isChanged / applyChanges / cancel, as the dialog calls them ----

    /** A stored own-model setup with LOCAL in force, an Options panel shown on it, then run {@code body} on the paint thread. */
    private static void withOptionsOpenOn(String url, String fast,
            java.util.function.BiConsumer<RackOptionsPanelController, JComponent> body) throws Exception {
        org.nmox.studio.rack.engine.KvasirLocalFixture.forgetEverything();
        var reflex = NbPreferences.forModule(ReflexDevice.class);
        int reflexBefore = reflex.getInt("reflexIntervalMs", 1200);
        try {
            assertThat(org.nmox.studio.rack.engine.KvasirLocal.save(url, fast, "")).isEmpty();
            org.nmox.studio.rack.engine.KvasirProvider.remember(org.nmox.studio.rack.engine.KvasirProvider.LOCAL);
            javax.swing.SwingUtilities.invokeAndWait(() -> {
                RackOptionsPanelController c = new RackOptionsPanelController();
                JComponent panel = c.getComponent(org.openide.util.Lookup.EMPTY);
                c.update();
                body.accept(c, panel);
            });
        } finally {
            reflex.putInt("reflexIntervalMs", reflexBefore);
            org.nmox.studio.rack.engine.KvasirLocalFixture.forgetEverything();
        }
    }

    private static final String GATEWAY = "https://gateway.example.com/v1";
    private static final String ON_THIS_MACHINE = "http://localhost:11434/v1";

    private static String storedUrl() {
        return org.nmox.studio.rack.engine.KvasirLocal.url();
    }

    private static String storedFast() {
        return org.nmox.studio.rack.engine.KvasirLocal.storedModel(
                org.nmox.studio.rack.engine.KvasirProvider.Depth.FAST);
    }

    @Test
    @DisplayName("A CHANGE MADE ELSEWHERE WHILE OPTIONS WAS OPEN IS NOT OVERWRITTEN: OK with the KVASIR rows untouched leaves the new address, its model and its provider as they are")
    void aChangeMadeElsewhereWhileOptionsWasOpenIsNotOverwritten() throws Exception {
        // measured 2026-12-23: Options shown on a company gateway; the
        // address changed to this machine through the device's KEY… dialog;
        // OK in Options wrote the gateway back, and the gateway's consent
        // and key then applied to every ask with no prompt
        withOptionsOpenOn(GATEWAY, "corp-model", (options, panel) -> {
            assertThat(org.nmox.studio.rack.engine.KvasirLocal.save(ON_THIS_MACHINE, "llama3.2", "")).isEmpty();

            assertThat(options.isChanged()).as("nothing was touched in this dialog").isFalse();
            options.applyChanges();

            assertThat(storedUrl()).as("the address chosen elsewhere stands").isEqualTo(ON_THIS_MACHINE);
            assertThat(storedFast()).isEqualTo("llama3.2");
            assertThat(org.nmox.studio.rack.engine.KvasirProvider.configured())
                    .isEqualTo(org.nmox.studio.rack.engine.KvasirProvider.LOCAL);
        });
    }

    @Test
    @DisplayName("a change made elsewhere survives an OK that changed SOMETHING ELSE here: only the moved control is written")
    void applyWritesOnlyWhatChanged() throws Exception {
        withOptionsOpenOn(GATEWAY, "corp-model", (options, panel) -> {
            assertThat(org.nmox.studio.rack.engine.KvasirLocal.save(ON_THIS_MACHINE, "llama3.2", "")).isEmpty();
            org.nmox.studio.rack.engine.KvasirProvider.remember(org.nmox.studio.rack.engine.KvasirProvider.LOCAL);
            javax.swing.JSpinner spinner = all(panel, javax.swing.JSpinner.class).get(0);
            spinner.setValue((Integer) spinner.getValue() + 100);
            assertThat(options.isChanged()).isTrue();

            options.applyChanges();

            assertThat(NbPreferences.forModule(ReflexDevice.class).getInt("reflexIntervalMs", -1))
                    .isEqualTo((Integer) spinner.getValue());
            assertThat(storedUrl()).as("the address was not this dialog's to write").isEqualTo(ON_THIS_MACHINE);
            assertThat(storedFast()).isEqualTo("llama3.2");
        });
    }

    @Test
    @DisplayName("UPDATE LOADS EVERY FIELD, EVERY TIME: reopened, the dialog shows the address and model stored now, not the ones it was built with")
    void updateReloadsTheOwnModelFields() throws Exception {
        withOptionsOpenOn(GATEWAY, "corp-model", (options, panel) -> {
            var fields = ownModelFields(panel);
            assertThat(fields.get(0).getText()).isEqualTo(GATEWAY);
            assertThat(org.nmox.studio.rack.engine.KvasirLocal.save(ON_THIS_MACHINE, "llama3.2", "big")).isEmpty();

            options.update(); // the platform calls this each time the dialog shows the cached panel

            assertThat(fields.get(0).getText()).isEqualTo(ON_THIS_MACHINE);
            assertThat(fields.get(1).getText()).isEqualTo("llama3.2");
            assertThat(fields.get(2).getText()).isEqualTo("big");
            assertThat(options.isChanged()).as("showing the store is not a change").isFalse();
            options.applyChanges();
            assertThat(storedUrl()).isEqualTo(ON_THIS_MACHINE);
        });
    }

    @Test
    @DisplayName("CANCEL DISCARDS: an address typed and cancelled is not saved by a later OK, with or without the dialog being shown again in between")
    void cancelDiscardsWhatWasTyped() throws Exception {
        withOptionsOpenOn(ON_THIS_MACHINE, "llama3.2", (options, panel) -> {
            var fields = ownModelFields(panel);
            fields.get(0).setText("https://typed-then-cancelled.example.com/v1");
            fields.get(1).setText("cancelled-model");
            assertThat(options.isChanged()).isTrue();

            options.cancel();

            assertThat(fields.get(0).getText()).as("the field goes back to what is stored").isEqualTo(ON_THIS_MACHINE);
            assertThat(fields.get(1).getText()).isEqualTo("llama3.2");
            assertThat(options.isChanged()).isFalse();
            options.applyChanges(); // a later OK, without update() in between
            assertThat(storedUrl()).isEqualTo(ON_THIS_MACHINE);
            assertThat(storedFast()).isEqualTo("llama3.2");

            // and the same with a cancelled token and a cancelled spinner
            javax.swing.JSpinner spinner = all(panel, javax.swing.JSpinner.class).get(0);
            int stored = (Integer) spinner.getValue();
            spinner.setValue(stored + 300);
            var token = all(panel, javax.swing.JPasswordField.class).get(0);
            token.setText("cancelled-token");
            options.cancel();
            assertThat(spinner.getValue()).isEqualTo(stored);
            assertThat(token.getPassword().length).isZero();
            assertThat(options.isChanged()).isFalse();
        });
    }

    @Test
    @DisplayName("IS-CHANGED COMPARES AGAINST WHAT WAS LOADED: false when shown, true for each control moved, false again when it is put back")
    void isChangedComparesAgainstWhatWasLoaded() throws Exception {
        withOptionsOpenOn(ON_THIS_MACHINE, "llama3.2", (options, panel) -> {
            assertThat(options.isChanged()).as("merely open").isFalse();
            int[] fires = {0};
            options.addPropertyChangeListener(evt -> {
                if (org.netbeans.spi.options.OptionsPanelController.PROP_CHANGED.equals(evt.getPropertyName())) {
                    fires[0]++;
                }
            });

            javax.swing.JSpinner spinner = all(panel, javax.swing.JSpinner.class).get(0);
            int stored = (Integer) spinner.getValue();
            spinner.setValue(stored + 100);
            assertThat(options.isChanged()).as("the spinner").isTrue();
            spinner.setValue(stored);
            assertThat(options.isChanged()).as("put back").isFalse();
            assertThat(fires[0]).as("the dialog was told both times, or Apply would stay lit").isGreaterThanOrEqualTo(2);

            javax.swing.JCheckBox box = all(panel, javax.swing.JCheckBox.class).get(0);
            box.setSelected(!box.isSelected());
            assertThat(options.isChanged()).as("the checkbox").isTrue();
            box.setSelected(!box.isSelected());
            assertThat(options.isChanged()).isFalse();

            var combo = providerCombo(panel);
            combo.setSelectedIndex(0);
            assertThat(options.isChanged()).as("the provider").isTrue();
            combo.setSelectedIndex(3);
            assertThat(options.isChanged()).isFalse();

            var fields = ownModelFields(panel);
            fields.get(1).setText("another-model");
            assertThat(options.isChanged()).as("a model name").isTrue();
            fields.get(1).setText("llama3.2");
            assertThat(options.isChanged()).isFalse();

            var token = all(panel, javax.swing.JPasswordField.class).get(2);
            token.setText("t");
            assertThat(options.isChanged()).as("a token typed (a blank token field keeps what is stored)").isTrue();
            token.setText("");
            assertThat(options.isChanged()).isFalse();
        });
    }

    @Test
    @DisplayName("an address EDITED here is written; picking the own-model provider here writes the address shown with it; a provider merely in force writes nothing")
    void anEditedAddressIsWritten() throws Exception {
        withOptionsOpenOn(ON_THIS_MACHINE, "llama3.2", (options, panel) -> {
            var fields = ownModelFields(panel);
            fields.get(0).setText("http://localhost:1234/v1/");
            options.applyChanges();
            assertThat(storedUrl()).isEqualTo("http://localhost:1234/v1");
            assertThat(fields.get(0).getText()).as("the field shows what was stored, normalised")
                    .isEqualTo("http://localhost:1234/v1");
            assertThat(options.isChanged()).isFalse();

            // another provider, applied; then the own-model one picked again
            var combo = providerCombo(panel);
            combo.setSelectedIndex(1);
            options.applyChanges();
            assertThat(org.nmox.studio.rack.engine.KvasirProvider.configured())
                    .isEqualTo(org.nmox.studio.rack.engine.KvasirProvider.OPENAI);
            assertThat(org.nmox.studio.rack.engine.KvasirLocal.save(GATEWAY, "corp-model", "")).isEmpty();
            options.update();
            combo.setSelectedIndex(3);
            assertThat(options.isChanged()).isTrue();
            options.applyChanges();
            assertThat(org.nmox.studio.rack.engine.KvasirProvider.configured())
                    .isEqualTo(org.nmox.studio.rack.engine.KvasirProvider.LOCAL);
            assertThat(storedUrl()).as("the address shown beside the pick is the one in force").isEqualTo(GATEWAY);
        });
    }

    private static String storedDeep() {
        return org.nmox.studio.rack.engine.KvasirLocal.storedModel(
                org.nmox.studio.rack.engine.KvasirProvider.Depth.DEEP);
    }

    @Test
    @DisplayName("ONLY THE FIELD THAT WAS TYPED IS WRITTEN: Options showed A, the address moved to B elsewhere, only Deep is typed here; OK stores Deep and leaves B and its model in force")
    void onlyTheEditedOwnModelFieldIsWritten() throws Exception {
        // measured 2026-12-23 (the reviewer's step 2): the OK wrote all three
        // fields, so the address went back to A and A's consent and key applied
        withOptionsOpenOn(GATEWAY, "corp-model", (options, panel) -> {
            assertThat(org.nmox.studio.rack.engine.KvasirLocal.save(ON_THIS_MACHINE, "llama3.2", "")).isEmpty();
            var fields = ownModelFields(panel);
            assertThat(fields.get(0).getText()).as("the dialog still shows what it loaded").isEqualTo(GATEWAY);
            fields.get(2).setText("big-model");
            assertThat(options.isChanged()).isTrue();

            options.applyChanges();

            assertThat(storedUrl()).as("the address this dialog only SHOWED is not written back")
                    .isEqualTo(ON_THIS_MACHINE);
            assertThat(storedFast()).as("nor the Fast model it only showed").isEqualTo("llama3.2");
            assertThat(storedDeep()).as("the one field typed here is stored").isEqualTo("big-model");
            assertThat(fields.get(0).getText()).as("and the dialog now shows what is in force").isEqualTo(ON_THIS_MACHINE);
        });
    }

    @Test
    @DisplayName("each own-model field is written alone: the address alone, the Fast model alone, and a Deep model cleared alone")
    void eachOwnModelFieldIsWrittenAlone() throws Exception {
        withOptionsOpenOn(GATEWAY, "corp-model", (options, panel) -> {
            var fields = ownModelFields(panel);
            // elsewhere: a Deep model is stored while this dialog is open
            assertThat(org.nmox.studio.rack.engine.KvasirLocal.save(GATEWAY, "corp-model", "corp-deep")).isEmpty();
            fields.get(0).setText(ON_THIS_MACHINE);
            options.applyChanges();
            assertThat(storedUrl()).isEqualTo(ON_THIS_MACHINE);
            assertThat(storedFast()).isEqualTo("corp-model");
            assertThat(storedDeep()).as("an untouched Deep field does not erase a Deep model stored elsewhere")
                    .isEqualTo("corp-deep");

            fields.get(1).setText("llama3.2");
            options.applyChanges();
            assertThat(storedUrl()).isEqualTo(ON_THIS_MACHINE);
            assertThat(storedFast()).isEqualTo("llama3.2");
            assertThat(storedDeep()).isEqualTo("corp-deep");

            fields.get(2).setText("");
            options.applyChanges();
            assertThat(storedDeep()).as("cleared here, so cleared").isEmpty();
            assertThat(storedFast()).isEqualTo("llama3.2");
        });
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
    @DisplayName("A REFUSED ADDRESS LEFT BEHIND DOES NOT HOLD THE SWITCH BACK: own model in force, a refused address typed, then Claude picked and OK saves the provider and leaves the stored address alone")
    void aRefusedAddressDoesNotBlockSwitchingAway() throws Exception {
        withOptionsOpenOn(ON_THIS_MACHINE, "llama3.2", (c, panel) -> {
            var fields = ownModelFields(panel);
            fields.get(0).setText("http://models.example.com/v1"); // plain http to another machine: refused
            assertThat(c.isValid()).as("refused while the own-model provider is the one picked").isFalse();

            providerCombo(panel).setSelectedIndex(0);
            assertThat(c.isValid()).as("the person is leaving that provider: its address blocks nothing").isTrue();
            c.applyChanges();

            assertThat(org.nmox.studio.rack.engine.KvasirProvider.configured())
                    .as("the switch was saved: the own-model fields are not written, so their refusal is not asked")
                    .isEqualTo(org.nmox.studio.rack.engine.KvasirProvider.ANTHROPIC);
            assertThat(storedUrl()).as("and the refused address was not stored").isEqualTo(ON_THIS_MACHINE);
        });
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
    @DisplayName("Listener registration is callable, and cancel or apply on a panel never shown builds nothing and writes nothing")
    void listenersAndCancel() {
        RackOptionsPanelController c = new RackOptionsPanelController();
        java.beans.PropertyChangeListener l = evt -> { };
        c.addPropertyChangeListener(l);
        c.removePropertyChangeListener(l);
        c.cancel();
        c.applyChanges();
        assertThat(c.isChanged()).isFalse();
    }
}
