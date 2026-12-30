package org.nmox.studio.web3.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import org.nmox.studio.web3.engine.InteractSession;
import org.nmox.studio.web3.io.Web3WorkspaceIO;
import org.nmox.studio.web3.model.ContractArtifact;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.util.NbBundle.Messages;

import static org.nmox.studio.web3.ui.Web3StudioTopComponent.ACCENT;
import static org.nmox.studio.web3.ui.Web3StudioTopComponent.FAIL_RED;
import static org.nmox.studio.web3.ui.Web3StudioTopComponent.MONO;

/**
 * The contracts that are here by their ABI alone: Import ABI…, Remove
 * Imported…, and what the workspace file holds of them. Built artifacts
 * come and go with a build; these stay until somebody removes them.
 * Everything here is on the event thread.
 */
@Messages({
    "Web3StudioTopComponent_contractNameA11y=Contract name",
    "Web3StudioTopComponent_deployedAddressA11y=Deployed address, optional",
    "Web3StudioTopComponent_abiJsonA11y=ABI JSON array",
    "Web3StudioTopComponent_nameRow=Name:",
    "Web3StudioTopComponent_importAbiHint=Paste the ABI JSON array \u2014 from a block explorer's "
        + "Contract tab, an artifact's abi field, or a teammate.",
    "Web3StudioTopComponent_importAbiTitle=Import ABI",
    "Web3StudioTopComponent_importNeedsName=Import needs a name",
    "Web3StudioTopComponent_importNameTaken=\"{0}\" already exists \u2014 imported names can''t "
        + "shadow an artifact",
    "Web3StudioTopComponent_importCapReached=Import cap reached ({0}) \u2014 remove one first",
    "Web3StudioTopComponent_abiDidNotParse=ABI didn''t parse: {0}",
    "Web3StudioTopComponent_abiEmpty=That ABI has no functions or events \u2014 nothing to interact with",
    "Web3StudioTopComponent_importedStatus=Imported \"{0}\" \u2014 "
        + "{1,choice,0#{1} functions|1#{1} function|1<{1} functions}, "
        + "{2,choice,0#{2} events|1#{2} event|1<{2} events}",
    "Web3StudioTopComponent_noImportedAbis=No imported ABIs to remove",
    "Web3StudioTopComponent_importedToRemoveA11y=Imported contract to remove",
    "Web3StudioTopComponent_removeImportedTitle=Remove imported ABI",
    "Web3StudioTopComponent_removedImported=Removed imported \"{0}\" \u2014 the chain is untouched"
})
final class ImportedAbis {

    private final Web3StudioTopComponent window;

    ImportedAbis(Web3StudioTopComponent window) {
        this.window = window;
    }

    /** Imported-ABI contracts (v2.45.0) — survive rescans by design. */
    List<org.nmox.studio.web3.model.ImportedContract> importedContracts = List.of();
    List<ContractArtifact> importedArtifacts = List.of();

    /** The saved address of an imported contract, or null. */
    String importedAddressFor(String name) {
        for (org.nmox.studio.web3.model.ImportedContract record : importedContracts) {
            if (record.name().equals(name) && !record.address().isEmpty()) {
                return record.address();
            }
        }
        return null;
    }

    /**
     * Rebuilds the imported-artifact list from the workspace records. A
     * record whose stored ABI no longer parses (a hand-edit) is skipped
     * with a log line and kept in the FILE untouched — the studio never
     * destroys what it cannot read (the .bak law's little sibling).
     */
    void applyImported(List<org.nmox.studio.web3.model.ImportedContract> records) {
        importedContracts = new ArrayList<>(records);
        List<ContractArtifact> parsed = new ArrayList<>();
        for (org.nmox.studio.web3.model.ImportedContract record : records) {
            try {
                parsed.add(org.nmox.studio.web3.engine.ArtifactScanner.fromImported(record));
            } catch (RuntimeException malformed) {
                java.util.logging.Logger.getLogger(Web3StudioTopComponent.class.getName())
                        .log(java.util.logging.Level.WARNING,
                                "Imported ABI \"{0}\" no longer parses ({1}) — skipping",
                                new Object[]{record.name(), malformed.getMessage()});
            }
        }
        importedArtifacts = parsed;
        window.rebuildContractsBranch();
    }

    /** Import ABI… — any deployed contract becomes interactable (v2.45.0). */
    void importAbi() {
        JTextField nameField = org.nmox.studio.core.util.TextDirection.followsReader(new JTextField(24));
        nameField.getAccessibleContext().setAccessibleName(Bundle.Web3StudioTopComponent_contractNameA11y());
        JTextField addressField = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new JTextField(44));
        addressField.getAccessibleContext().setAccessibleName(
                Bundle.Web3StudioTopComponent_deployedAddressA11y());
        javax.swing.JTextArea abiArea = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new javax.swing.JTextArea(12, 48));
        abiArea.setFont(MONO);
        abiArea.setLineWrap(true);
        abiArea.getAccessibleContext().setAccessibleName(Bundle.Web3StudioTopComponent_abiJsonA11y());
        JPanel form = new JPanel(new BorderLayout(0, 6));
        JPanel top = new JPanel(new GridBagLayout());
        GridBagConstraints gc = new GridBagConstraints();
        gc.gridx = 0; gc.gridy = 0; gc.anchor = GridBagConstraints.LINE_START;
        gc.insets = new java.awt.Insets(2, 2, 2, 6);
        top.add(new JLabel(Bundle.Web3StudioTopComponent_nameRow()), gc);
        gc.gridx = 1;
        top.add(nameField, gc);
        gc.gridx = 0; gc.gridy = 1;
        top.add(new JLabel(Bundle.Web3StudioTopComponent_addressRow()), gc);
        gc.gridx = 1;
        top.add(addressField, gc);
        form.add(top, BorderLayout.NORTH);
        form.add(new JScrollPane(abiArea), BorderLayout.CENTER);
        JLabel hint = new JLabel(Bundle.Web3StudioTopComponent_importAbiHint());
        hint.setForeground(Color.GRAY);
        form.add(hint, BorderLayout.SOUTH);
        NotifyDescriptor descriptor = new NotifyDescriptor(form, Bundle.Web3StudioTopComponent_importAbiTitle(),
                NotifyDescriptor.OK_CANCEL_OPTION, NotifyDescriptor.PLAIN_MESSAGE,
                null, NotifyDescriptor.OK_OPTION);
        File asked = window.boundDir();
        if (DialogDisplayer.getDefault().notify(descriptor) != NotifyDescriptor.OK_OPTION || window.leftSince(asked)) {
            return;
        }
        String name = nameField.getText().trim();
        String address = addressField.getText().trim();
        String abiJson = abiArea.getText().trim();
        if (name.isEmpty()) {
            window.status(Bundle.Web3StudioTopComponent_importNeedsName(), FAIL_RED);
            return;
        }
        if (window.artifactByName(name) != null) {
            window.status(Bundle.Web3StudioTopComponent_importNameTaken(name), FAIL_RED);
            return;
        }
        if (!address.isEmpty() && !address.matches("0x[0-9a-fA-F]{40}")) {
            window.status(Bundle.Web3StudioTopComponent_notAnAddress(), FAIL_RED);
            return;
        }
        if (importedContracts.size() >= Web3WorkspaceIO.IMPORTED_CAP) {
            window.status(Bundle.Web3StudioTopComponent_importCapReached(
                    String.valueOf(Web3WorkspaceIO.IMPORTED_CAP)), FAIL_RED);
            return;
        }
        org.nmox.studio.web3.model.ImportedContract record;
        ContractArtifact artifact;
        try {
            record = new org.nmox.studio.web3.model.ImportedContract(
                    name, abiJson, address);
            artifact = org.nmox.studio.web3.engine.ArtifactScanner.fromImported(record);
        } catch (RuntimeException bad) {
            window.status(Bundle.Web3StudioTopComponent_abiDidNotParse(bad.getMessage()), FAIL_RED);
            return;
        }
        if (artifact.abi().isEmpty()) {
            window.status(Bundle.Web3StudioTopComponent_abiEmpty(), FAIL_RED);
            return;
        }
        List<org.nmox.studio.web3.model.ImportedContract> grown =
                new ArrayList<>(importedContracts);
        grown.add(record);
        applyImported(grown);
        window.saveChanges();
        window.publishSearch();
        // the counts ride as NUMBERS: a ChoiceFormat branch refuses a String
        window.status(Bundle.Web3StudioTopComponent_importedStatus(name,
                artifact.functions().size(),
                artifact.events().size()), ACCENT);
        if (!address.isEmpty()) {
            window.interact.openInteractFor(InteractSession.attached(artifact, address, window.hasAccounts()));
        }
    }

    /** The inverse gesture (the organize law): imports can be removed. */
    void removeImported() {
        if (importedContracts.isEmpty()) {
            window.status(Bundle.Web3StudioTopComponent_noImportedAbis(), FAIL_RED);
            return;
        }
        javax.swing.JComboBox<String> which = new javax.swing.JComboBox<>(
                importedContracts.stream()
                        .map(org.nmox.studio.web3.model.ImportedContract::name)
                        .toArray(String[]::new));
        which.getAccessibleContext().setAccessibleName(Bundle.Web3StudioTopComponent_importedToRemoveA11y());
        NotifyDescriptor descriptor = new NotifyDescriptor(which,
                Bundle.Web3StudioTopComponent_removeImportedTitle(), NotifyDescriptor.OK_CANCEL_OPTION,
                NotifyDescriptor.PLAIN_MESSAGE, null, NotifyDescriptor.CANCEL_OPTION);
        File asked = window.boundDir();
        if (DialogDisplayer.getDefault().notify(descriptor) != NotifyDescriptor.OK_OPTION || window.leftSince(asked)) {
            return;
        }
        String name = (String) which.getSelectedItem();
        List<org.nmox.studio.web3.model.ImportedContract> shrunk =
                new ArrayList<>(importedContracts);
        shrunk.removeIf(c -> c.name().equals(name));
        applyImported(shrunk);
        window.saveChanges();
        window.publishSearch();
        if (window.session != null && window.session.artifact().name().equals(name)) {
            window.session = null;
            window.interact.rebuildInteract();
        }
        window.status(Bundle.Web3StudioTopComponent_removedImported(name), ACCENT);
    }
}
