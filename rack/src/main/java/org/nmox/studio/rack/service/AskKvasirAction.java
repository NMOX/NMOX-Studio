package org.nmox.studio.rack.service;

import org.nmox.studio.core.util.PlainText;
import java.awt.BorderLayout;
import java.awt.KeyboardFocusManager;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.text.Document;
import javax.swing.text.JTextComponent;
import org.nmox.studio.rack.engine.AskKvasirEngine;
import org.nmox.studio.rack.engine.KvasirClient;
import org.nmox.studio.rack.engine.KvasirClient.CodeQuestion;
import org.openide.DialogDescriptor;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.awt.ActionID;
import org.openide.awt.ActionReference;
import org.openide.awt.ActionRegistration;
import org.openide.loaders.DataObject;
import org.openide.util.NbBundle.Messages;

/**
 * Ask KVASIR about the selected code — the AI surface's editor face.
 * Right-click a selection in ANY editor, ask a question (or none — the
 * default is "explain this"), and the answer arrives in a dialog. The
 * whole KVASIR law set holds: zero boot cost (a menu item), no network
 * without this explicit invocation, the key Keyring-or-env only, and the
 * code flow's OWN one-time consent — the failure-flow consent promises
 * source never leaves the machine, so it cannot cover this.
 */
@ActionID(category = "Edit", id = "org.nmox.studio.rack.service.AskKvasirAction")
@ActionRegistration(displayName = "#CTL_AskKvasirAction", lazy = true)
@ActionReference(path = "Editors/Popup", position = 1950, separatorBefore = 1940)
@Messages({
    "CTL_AskKvasirAction=Ask KVASIR About Selection…",
    "AskKvasirAction_selectFirst=Select some code first — Ask KVASIR sends only the selection.",
    "AskKvasirAction_questionField=Question about the selection",
    "AskKvasirAction_modelDepth=Model depth",
    "AskKvasirAction_sendsNote=<html><small>Sends only the selection, the file name, the language, and your question — never the rest of the file.</small></html>",
    "AskKvasirAction_prompt=<html>Question about the selection "
        + "({0,choice,0#{0} chars|1#{0} char|1<{0} chars} of <b>{1}</b>) — empty asks for an explanation:</html>",
    "AskKvasirAction_title=Ask KVASIR",
    "AskKvasirAction_unsavedBuffer=(unsaved buffer)"
})
public final class AskKvasirAction implements ActionListener {

    @Override
    public void actionPerformed(ActionEvent e) {
        JTextComponent editor = focusedEditor();
        String selection = editor == null ? null : editor.getSelectedText();
        if (selection == null || selection.isBlank()) {
            DialogDisplayer.getDefault().notify(new NotifyDescriptor.Message(
                    Bundle.AskKvasirAction_selectFirst()));
            return;
        }
        Document doc = editor.getDocument();
        CodeQuestion preview = new CodeQuestion(
                fileName(doc), language(doc), selection, "");
        // before the question, not after it: nobody types one to be told that there is no key
        KvasirKeySetup.whenReady(() -> ask(preview));
    }

    /** Asks for the question and opens the conversation with it. */
    private static void ask(CodeQuestion preview) {
        JTextField question = org.nmox.studio.core.util.TextDirection.followsReader(new JTextField());
        question.getAccessibleContext().setAccessibleName(Bundle.AskKvasirAction_questionField());
        javax.swing.JComboBox<String> model =
                new javax.swing.JComboBox<>(AskKvasirModel.labels());
        model.setSelectedIndex(AskKvasirModel.chosenIndex());
        model.getAccessibleContext().setAccessibleName(Bundle.AskKvasirAction_modelDepth());
        JPanel south = new JPanel(new BorderLayout(8, 0));
        south.add(new JLabel(Bundle.AskKvasirAction_sendsNote()),
                BorderLayout.CENTER);
        south.add(model, BorderLayout.LINE_END);

        JPanel panel = new JPanel(new BorderLayout(0, 6));
        panel.setBorder(javax.swing.BorderFactory.createEmptyBorder(8, 8, 8, 8));
        // the count rides as a NUMBER: a ChoiceFormat branch refuses a String
        panel.add(new JLabel(Bundle.AskKvasirAction_prompt(preview.code().length(), PlainText.escape(preview.fileName()))),
                BorderLayout.NORTH);
        panel.add(question, BorderLayout.CENTER);
        panel.add(south, BorderLayout.SOUTH);

        DialogDescriptor descriptor = new DialogDescriptor(panel, Bundle.AskKvasirAction_title());
        if (DialogDisplayer.getDefault().notify(descriptor) != DialogDescriptor.OK_OPTION) {
            return;
        }
        AskKvasirModel.remember(model.getSelectedIndex());
        CodeQuestion q = new CodeQuestion(preview.fileName(), preview.language(),
                preview.code(), question.getText().trim());

        // one conversation per Ask: the subject is fixed, follow-ups ride
        // the same disclosure; the dialog runs every send off the EDT (the
        // keychain can block on an unlock prompt — the v1.56 law). The
        // chosen model is fixed for the conversation's whole life.
        AskKvasirEngine engine = new AskKvasirEngine(new KvasirClient(),
                KvasirKeys::read, c -> KvasirConsent.requestCodeConsent(c.subject()));
        new AskKvasirDialog(new org.nmox.studio.rack.engine.KvasirConversation(q), engine,
                AskKvasirModel.chosen())
                .open(q.question());
    }

    /** The editor under the popup: focus stays on it while a menu shows. */
    private static JTextComponent focusedEditor() {
        java.awt.Component owner = KeyboardFocusManager
                .getCurrentKeyboardFocusManager().getPermanentFocusOwner();
        return owner instanceof JTextComponent tc ? tc : null;
    }

    /** The file's display name off the document, or an honest unknown. */
    public static String fileName(Document doc) {
        // the file edited, not its DataObject's primary (one DataObject can
        // own several files; see EditedFile)
        org.openide.filesystems.FileObject fo = org.nmox.studio.core.util.EditedFile.of(doc);
        if (fo != null) {
            return fo.getNameExt();
        }
        return Bundle.AskKvasirAction_unsavedBuffer();
    }

    /** The document's mime — every NetBeans editor document carries it. */
    public static String language(Document doc) {
        Object mime = doc == null ? null : doc.getProperty("mimeType");
        return mime instanceof String s && !s.isBlank() ? s : "text/plain";
    }
}
