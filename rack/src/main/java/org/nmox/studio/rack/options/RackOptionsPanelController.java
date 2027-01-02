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
    "RackOptionsPanelController_keychainUnavailable=Keychain unavailable",
    "RackOptionsPanelController_tokensNotSaved=Cloud API tokens will not be saved this session.",
    "RackOptions_Keywords=rack reflex token digitalocean hetzner cloudflare browser run serve kvasir ai claude chatgpt gemini openai google anthropic ollama lm studio local model server",
    "RackOptionsPanelController_openServedPage=Open the served page in the Browser tab after Run",
    "RackOptionsPanelController_providerCombo=KVASIR AI provider",
    "RackOptionsPanelController_reflexLabel=REFLEX poll interval (ms):",
    "RackOptionsPanelController_providerLabel=KVASIR answers with:",
    "RackOptionsPanelController_doTokenLabel=DigitalOcean API token:",
    "RackOptionsPanelController_hetznerTokenLabel=Hetzner Cloud token:",
    "RackOptionsPanelController_cloudflareTokenLabel=Cloudflare API token:",
    "RackOptionsPanelController_tokenNote=<html><i>Blank token fields keep the stored value. Env vars (DIGITALOCEAN_TOKEN, HCLOUD_TOKEN, CLOUDFLARE_API_TOKEN) act as fallbacks.</i></html>",
    "RackOptionsPanelController_kvasirKey=API Key…"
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

    /** What {@link #load()} last showed, so a change can be told from a showing. */
    private int loadedReflex;
    private boolean loadedOpenServed;
    private int loadedProvider;
    /** True while {@link #load()} is setting the controls; it is not the person moving them. */
    private boolean loading;

    /**
     * Shows what is stored NOW, every time the dialog shows this panel.
     *
     * <p>The platform builds an Options panel once and keeps it for the
     * life of the IDE, so "what the panel was built with" is not "what is
     * stored". This used to reload three of its controls and leave the
     * own-model address and model names as they were built, and
     * {@link #applyChanges()} wrote them back whenever that provider was the
     * one picked: an address changed on the KVASIR device was silently
     * reverted by the next OK in Options, to a server whose consent and key
     * were still on file, so the next ask went there without a word. Text
     * typed here and cancelled was saved the same way by a later OK.
     */
    @Override
    public void update() {
        getPanel();
        load();
    }

    /** Every control from the store, and the record of what was shown. */
    private void load() {
        loading = true;
        try {
            loadedReflex = NbPreferences
                    .forModule(org.nmox.studio.rack.devices.ReflexDevice.class)
                    .getInt("reflexIntervalMs", 1200);
            loadedOpenServed = NbPreferences
                    .forModule(org.nmox.studio.rack.service.OpenOnServe.class)
                    .getBoolean(org.nmox.studio.rack.service.OpenOnServe.PREF_OPEN_ON_RUN, true);
            loadedProvider = org.nmox.studio.rack.engine.KvasirProvider.configured().ordinal();
            reflexInterval.setValue(loadedReflex);
            openServedPage.setSelected(loadedOpenServed);
            kvasirProvider.setSelectedIndex(loadedProvider);
            kvasirLocal.load();
            kvasirLocal.setActive(ownModelPicked());
            doToken.setText("");
            hetznerToken.setText("");
            cloudflareToken.setText("");
        } finally {
            loading = false;
        }
        // one honest word to the dialog after the lot: nothing is changed
        // now, and the address shown may be valid where the typed one was not
        pcs.firePropertyChange(OptionsPanelController.PROP_VALID, null, isValid());
        pcs.firePropertyChange(OptionsPanelController.PROP_CHANGED, null, isChanged());
    }

    /**
     * Writes what the person CHANGED here, and nothing else. A control left
     * as it was shown is not written back: its stored value may have been
     * changed somewhere else while this dialog was open (the KVASIR
     * device's KEY… dialog saves the same address and model names), and
     * writing the old value over it would undo that without anyone asking.
     */
    @Override
    public void applyChanges() {
        if (panel == null) {
            return;
        }
        int reflex = (Integer) reflexInterval.getValue();
        if (reflex != loadedReflex) {
            NbPreferences.forModule(org.nmox.studio.rack.devices.ReflexDevice.class)
                    .putInt("reflexIntervalMs", reflex);
            loadedReflex = reflex;
        }
        if (openServedPage.isSelected() != loadedOpenServed) {
            NbPreferences.forModule(org.nmox.studio.rack.service.OpenOnServe.class)
                    .putBoolean(org.nmox.studio.rack.service.OpenOnServe.PREF_OPEN_ON_RUN,
                            openServedPage.isSelected());
            loadedOpenServed = openServedPage.isSelected();
        }
        // the KVASIR provider is a plain preference (a vendor name is not a
        // secret); its keys are set on the device's KEY… dialog, per provider.
        // The own-model provider's address is saved first, and the provider
        // is remembered only if that address may be saved: isValid() keeps
        // OK and Apply off while it is refused, so the second half of this
        // guard is for a caller that applies without asking. The address is
        // written when it was edited here, or when this provider was just
        // picked (the fields then say where it will go, and the person
        // pressed OK on that); never merely because the provider is in force.
        boolean providerMoved = kvasirProvider.getSelectedIndex() != loadedProvider;
        boolean ownModelSaved = true;
        if (ownModelPicked() && (providerMoved || kvasirLocal.isEdited())) {
            ownModelSaved = kvasirLocal.save();
        }
        if (providerMoved && ownModelSaved) {
            org.nmox.studio.rack.engine.KvasirProvider.remember(
                    org.nmox.studio.rack.engine.KvasirProvider.values()[kvasirProvider.getSelectedIndex()]);
            loadedProvider = kvasirProvider.getSelectedIndex();
        }
        // Keychain writes may block on an OS unlock prompt — off the EDT,
        // like every other keyring user in the suite. A blank field is "keep
        // what is stored", so only a typed token is handed over.
        char[] doTok = doToken.getPassword();
        char[] hetznerTok = hetznerToken.getPassword();
        char[] cloudflareTok = cloudflareToken.getPassword();
        doToken.setText("");
        hetznerToken.setText("");
        cloudflareToken.setText("");
        if (doTok.length + hetznerTok.length + cloudflareTok.length > 0) {
            TOKEN_RP.post(() -> {
                storeIfSet(doTok, "doToken");
                storeIfSet(hetznerTok, "hetznerToken");
                storeIfSet(cloudflareTok, "cloudflareToken");
            });
        }
    }

    /** A token the keychain does not take is held until the end, for the Infra Designer too, and said. */
    private static final org.nmox.studio.core.secrets.SecretStore TOKENS = new org.nmox.studio.core.secrets.SecretStore(
            () -> true,
            t -> java.util.logging.Logger.getLogger(RackOptionsPanelController.class.getName()).log(
                    java.util.logging.Level.WARNING, "cloud token held in memory only: keychain unavailable", t),
            new org.nmox.studio.core.secrets.SecretStore.Warning(Bundle::RackOptionsPanelController_keychainUnavailable,
                    Bundle::RackOptionsPanelController_tokensNotSaved));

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
                TOKENS.saveText("nmox.cloud." + key, value,
                        "NMOX Studio cloud API token (" + key + ")");
                // the Infra Designer and the Ops Hub remember what they read
                org.nmox.studio.core.secrets.SecretStore.writtenElsewhere("nmox.cloud." + key);
            }
        } finally {
            java.util.Arrays.fill(password, '\0');
        }
    }

    /**
     * Discards what was typed and not applied: every control goes back to
     * what is stored. It used to do nothing, and the panel is kept between
     * showings, so cancelled text sat in its fields until the next OK saved
     * it.
     */
    @Override
    public void cancel() {
        if (panel != null) {
            load();
        }
    }

    @Override
    public boolean isValid() {
        // an own-model provider with an address the URL law refuses, or
        // with no model name, cannot be applied; the panel says why
        return panel == null || !ownModelPicked() || kvasirLocal.refusal().isEmpty();
    }

    /**
     * The form goes on from what this page shows, and after OK the page shows
     * what the form stored. Only what the form stored: an address typed here
     * is still here when another provider was chosen there, and so is what
     * was typed while the keychain was being asked.
     */
    private void askForKey() {
        int picked = kvasirProvider.getSelectedIndex();
        java.util.List<String> typed = kvasirLocal.typed();
        org.nmox.studio.rack.service.KvasirKeySetup.open(org.nmox.studio.rack.engine.KvasirProvider.values()[picked], kvasirLocal,
                (provider, has) -> keyGiven(picked, typed, provider));
    }

    private void keyGiven(int picked, java.util.List<String> typed, org.nmox.studio.rack.engine.KvasirProvider stored) {
        loading = true;
        try {
            loadedProvider = org.nmox.studio.rack.engine.KvasirProvider.configured().ordinal();
            if (kvasirProvider.getSelectedIndex() == picked) {
                kvasirProvider.setSelectedIndex(loadedProvider);
            }
            if (stored == org.nmox.studio.rack.engine.KvasirProvider.LOCAL && kvasirLocal.typed().equals(typed)) {
                kvasirLocal.load();
            }
            kvasirLocal.setActive(ownModelPicked());
        } finally {
            loading = false;
        }
        kvasirMoved();
    }

    /** True while the provider combo shows the own-model provider. */
    private boolean ownModelPicked() {
        return org.nmox.studio.rack.engine.KvasirProvider.values()[kvasirProvider.getSelectedIndex()]
                == org.nmox.studio.rack.engine.KvasirProvider.LOCAL;
    }

    /** A provider pick or a field edit can change both "changed" and "valid". */
    private void kvasirMoved() {
        if (loading) {
            return; // load() says it once, when every control is in place
        }
        boolean valid = isValid();
        pcs.firePropertyChange(OptionsPanelController.PROP_VALID, !valid, valid);
        changed();
    }

    /**
     * True when a control differs from what was last shown from the store.
     *
     * <p>Three of this panel's controls are {@link JPasswordField}s holding
     * cloud tokens, and the tokens live in the OS keychain. Reading them
     * back to compare would mean a blocking keychain call (possibly an OS
     * unlock prompt) every time the dialog asked whether anything moved, on
     * the paint thread. They do not need it: a blank token field means
     * "keep what is stored", so a token field is changed exactly when
     * something is typed in it.
     *
     * <p>It used to return {@code true} as soon as the panel existed, which
     * made every OK a save of everything shown, changed or not; before
     * that it returned {@code true} before the panel existed at all.
     */
    @Override
    public boolean isChanged() {
        if (panel == null) {
            return false;
        }
        boolean providerMoved = kvasirProvider.getSelectedIndex() != loadedProvider;
        return (Integer) reflexInterval.getValue() != loadedReflex
                || openServedPage.isSelected() != loadedOpenServed
                || providerMoved
                // the own-model fields count only while they are in force:
                // greyed, they are not saved, so they are not a change
                || (ownModelPicked() && kvasirLocal.isEdited())
                || doToken.getDocument().getLength() > 0
                || hetznerToken.getDocument().getLength() > 0
                || cloudflareToken.getDocument().getLength() > 0;
    }

    /**
     * Tells the Options dialog a control moved; the dialog then asks
     * {@link #isChanged()}, which is what enables Apply. Fired on every
     * move, including the one that puts a control back as it was: that is
     * how Apply goes grey again.
     */
    private void changed() {
        if (loading) {
            return; // the store being shown is not the person changing it
        }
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
        JPanel answers = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEADING, 0, 0));
        answers.add(kvasirProvider);
        javax.swing.JButton key = new javax.swing.JButton(Bundle.RackOptionsPanelController_kvasirKey());
        key.addActionListener(e -> askForKey());
        answers.add(javax.swing.Box.createHorizontalStrut(6));
        answers.add(key);
        panel.add(answers, c);

        // under the provider it belongs to; greyed unless that provider is
        // the one picked. Its key is set where every KVASIR key is, in the
        // form behind the button beside the provider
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
        // a panel is never on show with anything but the store in it, even
        // for a host that asks for the component before it calls update()
        load();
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
