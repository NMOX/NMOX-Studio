package org.nmox.studio.rack.options;

import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.beans.PropertyChangeListener;
import java.beans.PropertyChangeSupport;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;
import org.netbeans.spi.options.OptionsPanelController;
import org.openide.util.HelpCtx;
import org.openide.util.Lookup;
import org.openide.util.NbPreferences;

/**
 * Tools → Options → NMOX Rack: the settings that used to hide in
 * scattered dialogs - cloud API tokens for the infra designer and the
 * REFLEX watcher's poll interval - in one honest panel.
 */
@OptionsPanelController.SubRegistration(
        location = "NmoxStudio",
        displayName = "#RackOptions_DisplayName",
        keywords = "#RackOptions_Keywords",
        keywordsCategory = "NmoxStudio/Rack",
        position = 100
)
@org.openide.util.NbBundle.Messages({
    "RackOptions_DisplayName=Rack & Cloud",
    "RackOptions_Keywords=rack reflex token digitalocean hetzner cloudflare browser run serve kvasir ai claude chatgpt gemini openai google anthropic",
    "RackOptionsPanelController_openServedPage=Open the served page in the Browser tab after Run",
    "RackOptionsPanelController_providerCombo=KVASIR AI provider",
    "RackOptionsPanelController_reflexLabel=REFLEX poll interval (ms):",
    "RackOptionsPanelController_providerLabel=KVASIR answers with:",
    "RackOptionsPanelController_doTokenLabel=DigitalOcean API token:",
    "RackOptionsPanelController_hetznerTokenLabel=Hetzner Cloud token:",
    "RackOptionsPanelController_cloudflareTokenLabel=Cloudflare API token:",
    "RackOptionsPanelController_tokenNote=<html><i>Blank token fields keep the stored value. Env vars (DIGITALOCEAN_TOKEN, HCLOUD_TOKEN, CLOUDFLARE_API_TOKEN) act as fallbacks. KVASIR keys are set per provider on the device's KEY… button.</i></html>"
})
public class RackOptionsPanelController extends OptionsPanelController {

    private final PropertyChangeSupport pcs = new PropertyChangeSupport(this);
    private JPanel panel;
    private JSpinner reflexInterval;
    private javax.swing.JCheckBox openServedPage;
    private javax.swing.JComboBox<String> kvasirProvider;
    /** The own-model provider's address and model names; in force only while it is the one picked. */
    private org.nmox.studio.rack.service.KvasirLocalPanel kvasirLocal;
    private JPasswordField doToken;
    private JPasswordField hetznerToken;
    private JPasswordField cloudflareToken;

    @Override
    public void update() {
        getPanel();
        reflexInterval.setValue(NbPreferences
                .forModule(org.nmox.studio.rack.devices.ReflexDevice.class)
                .getInt("reflexIntervalMs", 1200));
        openServedPage.setSelected(NbPreferences
                .forModule(org.nmox.studio.rack.service.OpenOnServe.class)
                .getBoolean(org.nmox.studio.rack.service.OpenOnServe.PREF_OPEN_ON_RUN, true));
        kvasirProvider.setSelectedIndex(
                org.nmox.studio.rack.engine.KvasirProvider.configured().ordinal());
        kvasirLocal.setActive(ownModelPicked());
        doToken.setText("");
        hetznerToken.setText("");
        cloudflareToken.setText("");
    }

    @Override
    public void applyChanges() {
        NbPreferences.forModule(org.nmox.studio.rack.devices.ReflexDevice.class)
                .putInt("reflexIntervalMs", (Integer) reflexInterval.getValue());
        NbPreferences.forModule(org.nmox.studio.rack.service.OpenOnServe.class)
                .putBoolean(org.nmox.studio.rack.service.OpenOnServe.PREF_OPEN_ON_RUN,
                        openServedPage.isSelected());
        // the KVASIR provider is a plain preference (a vendor name is not a
        // secret); its keys are set on the device's KEY… dialog, per provider
        // The own-model provider's address is saved first, and the provider
        // is remembered only if that address may be saved: isValid() keeps
        // OK and Apply off while it is refused, so the second half of this
        // guard is for a caller that applies without asking.
        if (!ownModelPicked() || kvasirLocal.save()) {
            org.nmox.studio.rack.engine.KvasirProvider.remember(
                    org.nmox.studio.rack.engine.KvasirProvider.values()[kvasirProvider.getSelectedIndex()]);
        }
        // Keychain writes may block on an OS unlock prompt — off the EDT,
        // like every other keyring user in the suite.
        char[] doTok = doToken.getPassword();
        char[] hetznerTok = hetznerToken.getPassword();
        char[] cloudflareTok = cloudflareToken.getPassword();
        TOKEN_RP.post(() -> {
            storeIfSet(doTok, "doToken");
            storeIfSet(hetznerTok, "hetznerToken");
            storeIfSet(cloudflareTok, "cloudflareToken");
        });
    }

    /** Off-EDT lane for the blocking keychain writes. */
    private static final org.openide.util.RequestProcessor TOKEN_RP =
            new org.openide.util.RequestProcessor("nmox-cloud-token-save", 1);

    /**
     * Cloud API tokens are secrets: they go to the OS keychain under the
     * SAME key scheme the infra designer's CloudTokens reads
     * ({@code "nmox.cloud." + key}), never to plaintext preferences. This
     * panel writing them to NbPreferences was the one keyring bypass the
     * v1.36 sweep left — a token in cleartext in
     * {@code config/Preferences/nmox/cloud.properties}.
     */
    private void storeIfSet(char[] password, String key) {
        try {
            String value = new String(password).trim();
            if (!value.isEmpty()) {
                org.netbeans.api.keyring.Keyring.save("nmox.cloud." + key,
                        value.toCharArray(),
                        "NMOX Studio cloud API token (" + key + ")");
            }
        } catch (Throwable keyringUnavailable) {
            // a missing/broken keyring backend must not lose the setting
            // silently to plaintext — surface it, like CloudTokens does
            java.util.logging.Logger.getLogger(getClass().getName()).log(
                    java.util.logging.Level.WARNING,
                    "cloud token not saved: keychain unavailable", keyringUnavailable);
        } finally {
            java.util.Arrays.fill(password, '\0');
        }
    }

    @Override
    public void cancel() {
    }

    @Override
    public boolean isValid() {
        // an own-model provider with an address the URL law refuses, or
        // with no model name, cannot be applied; the panel says why
        return panel == null || !ownModelPicked() || kvasirLocal.refusal().isEmpty();
    }

    /** True while the provider combo shows the own-model provider. */
    private boolean ownModelPicked() {
        return org.nmox.studio.rack.engine.KvasirProvider.values()[kvasirProvider.getSelectedIndex()]
                == org.nmox.studio.rack.engine.KvasirProvider.LOCAL;
    }

    /** A provider pick or a field edit can change both "changed" and "valid". */
    private void kvasirMoved() {
        boolean valid = isValid();
        pcs.firePropertyChange(OptionsPanelController.PROP_VALID, !valid, valid);
        changed();
    }

    /**
     * True once the panel has been built — deliberately coarse, and now said
     * out loud rather than returned as a bare {@code true}.
     *
     * <p>Three of this panel's six controls are {@link JPasswordField}s
     * holding cloud tokens, and the tokens live in the OS keychain. Reading
     * them back to compare would mean a blocking keychain call (possibly an
     * OS unlock prompt) every time the dialog asked whether anything moved,
     * on the paint thread. So this panel does not claim to know; it claims
     * only that it has been shown, which is honest and cheap.
     *
     * <p>It used to return {@code true} before the panel existed, so the
     * dialog believed there were unsaved changes in a panel the user had
     * never opened.
     */
    @Override
    public boolean isChanged() {
        return panel != null;
    }

    /** Tells the Options dialog a control moved, which is what enables Apply. */
    private void changed() {
        pcs.firePropertyChange(OptionsPanelController.PROP_CHANGED, null, isChanged());
    }

    @Override
    public JComponent getComponent(Lookup masterLookup) {
        return getPanel();
    }

    private JPanel getPanel() {
        if (panel != null) {
            return panel;
        }
        panel = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 8, 4, 8);
        c.anchor = GridBagConstraints.LINE_START;
        c.gridx = 0;
        c.gridy = 0;

        reflexInterval = new JSpinner(new SpinnerNumberModel(1200, 200, 10_000, 100));
        reflexInterval.addChangeListener(e -> changed());
        // Opinionated developers keep an external browser open on a second
        // monitor; closing the loop for them would be taking the wheel.
        openServedPage = new javax.swing.JCheckBox(
                Bundle.RackOptionsPanelController_openServedPage(), true);
        openServedPage.addItemListener(e -> changed());
        org.nmox.studio.rack.engine.KvasirProvider[] providers =
                org.nmox.studio.rack.engine.KvasirProvider.values();
        String[] providerLabels = new String[providers.length];
        for (int i = 0; i < providers.length; i++) {
            providerLabels[i] = providers[i].label();
        }
        kvasirProvider = new javax.swing.JComboBox<>(providerLabels);
        kvasirProvider.getAccessibleContext().setAccessibleName(Bundle.RackOptionsPanelController_providerCombo());
        kvasirLocal = new org.nmox.studio.rack.service.KvasirLocalPanel();
        kvasirLocal.setOnChange(this::kvasirMoved);
        kvasirProvider.addActionListener(e -> {
            kvasirLocal.setActive(ownModelPicked());
            kvasirMoved();
        });
        kvasirLocal.setActive(ownModelPicked());
        doToken = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new JPasswordField(28));
        hetznerToken = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new JPasswordField(28));
        cloudflareToken = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new JPasswordField(28));
        // Every control tells the dialog, not just the two that happened to
        // be wired: picking a KVASIR provider or pasting a cloud token moved
        // a setting, and a user who did only that and found Apply still grey
        // met the v2.184.0 defect in four more controls. A token field speaks
        // through its document — there is no "action" until Enter, and Enter
        // is not how a pasted secret arrives.
        for (JPasswordField token : new JPasswordField[]{doToken, hetznerToken, cloudflareToken}) {
            token.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
                @Override
                public void insertUpdate(javax.swing.event.DocumentEvent e) {
                    changed();
                }

                @Override
                public void removeUpdate(javax.swing.event.DocumentEvent e) {
                    changed();
                }

                @Override
                public void changedUpdate(javax.swing.event.DocumentEvent e) {
                    changed();
                }
            });
        }

        c.gridwidth = 2;
        panel.add(openServedPage, c);
        c.gridwidth = 1;
        c.gridy++;

        // Every field below is tied to the label beside it. All six controls
        // came back from the accessibility tree with NO name — "text field"
        // was the whole announcement for a DigitalOcean API token — because
        // they are DECLARED at the top of the class and ASSIGNED here, a
        // shape the input census could not see. `setLabelFor` rather than a
        // written name: the label is already the right words and is already
        // translated in fourteen languages, and Swing hands a field with no
        // explicit name the labelling label's text (measured), while an
        // explicit name still wins where one is set — the provider combo
        // keeps its own. A secret field is named for WHICH token it holds;
        // the value never reaches the name.
        JLabel reflexLabel = new JLabel(Bundle.RackOptionsPanelController_reflexLabel());
        reflexLabel.setLabelFor(reflexInterval);
        panel.add(reflexLabel, c);
        c.gridx = 1;
        panel.add(reflexInterval, c);

        c.gridx = 0;
        c.gridy++;
        JLabel providerLabel = new JLabel(Bundle.RackOptionsPanelController_providerLabel());
        providerLabel.setLabelFor(kvasirProvider);
        panel.add(providerLabel, c);
        c.gridx = 1;
        panel.add(kvasirProvider, c);

        // under the provider it belongs to; greyed unless that provider is
        // the one picked. Its key is set where every KVASIR key is, on the
        // device's KEY… button (the note at the foot says so)
        c.gridx = 0;
        c.gridy++;
        c.gridwidth = 2;
        c.fill = GridBagConstraints.HORIZONTAL;
        panel.add(kvasirLocal, c);
        c.fill = GridBagConstraints.NONE;
        c.gridwidth = 1;

        c.gridx = 0;
        c.gridy++;
        JLabel doTokenLabel = new JLabel(Bundle.RackOptionsPanelController_doTokenLabel());
        doTokenLabel.setLabelFor(doToken);
        panel.add(doTokenLabel, c);
        c.gridx = 1;
        panel.add(doToken, c);

        c.gridx = 0;
        c.gridy++;
        JLabel hetznerTokenLabel = new JLabel(Bundle.RackOptionsPanelController_hetznerTokenLabel());
        hetznerTokenLabel.setLabelFor(hetznerToken);
        panel.add(hetznerTokenLabel, c);
        c.gridx = 1;
        panel.add(hetznerToken, c);

        c.gridx = 0;
        c.gridy++;
        JLabel cloudflareTokenLabel = new JLabel(Bundle.RackOptionsPanelController_cloudflareTokenLabel());
        cloudflareTokenLabel.setLabelFor(cloudflareToken);
        panel.add(cloudflareTokenLabel, c);
        c.gridx = 1;
        panel.add(cloudflareToken, c);

        c.gridx = 0;
        c.gridy++;
        c.gridwidth = 2;
        panel.add(new JLabel(Bundle.RackOptionsPanelController_tokenNote()), c);
        return panel;
    }

    @Override
    public HelpCtx getHelpCtx() {
        return HelpCtx.DEFAULT_HELP;
    }

    @Override
    public void addPropertyChangeListener(PropertyChangeListener l) {
        pcs.addPropertyChangeListener(l);
    }

    @Override
    public void removePropertyChangeListener(PropertyChangeListener l) {
        pcs.removePropertyChangeListener(l);
    }
}
