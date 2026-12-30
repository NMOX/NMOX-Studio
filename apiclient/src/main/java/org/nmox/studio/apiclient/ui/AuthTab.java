package org.nmox.studio.apiclient.ui;

import java.io.File;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import javax.swing.SwingUtilities;
import org.nmox.studio.apiclient.api.KeptValues;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Collection;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.ui.ApiClientTopComponent.SimpleDoc;
import org.openide.util.NbBundle.Messages;

import static org.nmox.studio.apiclient.ui.ApiClientTopComponent.RP;
import static org.nmox.studio.apiclient.ui.ApiClientTopComponent.olderTokenWaits;

/**
 * The Auth tab: the kind of credential, the token's field, the note about a
 * token that is saved elsewhere or was not given, and a sign-in with OAuth 2
 * taken up as a request. The token itself is looked up and stored by the
 * window.
 */
@Messages({
    "ApiClientTopComponent_typeLabel=Type: ",
    "ApiClientTopComponent_tokenLabel=Token (Bearer), or user:password (Basic) — {{vars}} allowed:",
    "ApiClientTopComponent_signIn=Use an OAuth 2 Sign-In",
    "ApiClientTopComponent_signInTip=Send the token this collection's sign-in keeps. Without one, adds the request that signs in",
    "ApiClientTopComponent_signInItself=This request is the sign-in itself. Select one that needs its token",
    "ApiClientTopComponent_signInHasAuth=Empty the field on this tab and set Type to NONE first: this request has a credential already",
    "# {0} - a request''s name",
    "ApiClientTopComponent_signInAdded=Fill in these fields and the address beside Send. \"{0}\" will send the token",
    "# {0} - a request''s name",
    "# {1} - the name of the request that signs in",
    "ApiClientTopComponent_signInUsed=\"{0}\" now sends the token that \"{1}\" gets",
    "ApiClientTopComponent_keychainNote=<html><small>Stored in the OS keychain, never in .nmoxapi.json. {{vars}} still resolve at send time.</small></html>",
    "ApiClientTopComponent_tokenNotGivenNote=<html><small>This request has a saved token or password, and the keychain did not give it. Unlock the keychain, or allow the access, and press Send; or type it again.</small></html>"
})
final class AuthTab {

    private final ApiClientTopComponent window;

    AuthTab(ApiClientTopComponent window) {
        this.window = window;
    }

    JPanel buildAuthPanel() {
        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.PAGE_AXIS));
        panel.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        JPanel row = new JPanel();
        row.setLayout(new BoxLayout(row, BoxLayout.LINE_AXIS));
        row.add(new JLabel(Bundle.ApiClientTopComponent_typeLabel()));
        window.authCombo.addActionListener(e -> {
            if (!window.loading && window.current != null) {
                window.current.authType = (AuthType) window.authCombo.getSelectedItem();
                window.touch();
                refreshTokenNote();
            }
        });
        row.add(window.authCombo);
        panel.add(row);
        panel.add(new JLabel(" "));
        panel.add(new JLabel(Bundle.ApiClientTopComponent_tokenLabel()));
        window.authField.getDocument().addDocumentListener(new SimpleDoc(() -> {
            if (!window.loading && window.current != null) {
                if (window.authField.getPassword().length > 0) {
                    window.emptied.remove(window.current);
                } else if (window.keptTokens.containsKey(window.current)) {
                    window.emptied.add(window.current);
                }
                window.current.authToken = new String(window.authField.getPassword());
                // typed value is the truth — a later lazy hydration must
                // not refill a deliberately cleared field from the keychain
                window.hydratedAuth.add(window.current);
                window.noteHomes(List.of(window.current));
                window.touch();
                if (SendPath.blank(window.current.authToken)) {
                    refreshTokenNote(); // cleared: an older release's token would be used again, and the line says so
                } else {
                    showTokenNote(TokenNote.NONE); // a token typed here is the one that will be used
                }
            }
        }));
        panel.add(window.authField);
        window.tokenNote.setVisible(false);
        panel.add(window.tokenNote);
        panel.add(new JLabel(Bundle.ApiClientTopComponent_keychainNote()));
        panel.add(new JLabel(" "));
        JButton signIn = new JButton(Bundle.ApiClientTopComponent_signIn());
        signIn.setToolTipText(Bundle.ApiClientTopComponent_signInTip());
        signIn.addActionListener(e -> useSignIn());
        panel.add(signIn);
        for (java.awt.Component c : panel.getComponents()) {
            ((javax.swing.JComponent) c).setAlignmentX(0f); // one edge, the side reading starts from
        }
        return panel;
    }

    /**
     * EDT. An empty Auth field says "no token", and twice that is not so.
     * After an upgrade the token is still under the older release's slot,
     * which is not read before a yes; a review measured what that looked
     * like (a token gone) and what people did (pasted it again). And a
     * keychain that is locked, or whose prompt was denied, gives nothing for
     * a token this folder has. The line under the field says which. Whether
     * one is there is asked off the EDT, as a yes or a no.
     */
    void refreshTokenNote() {
        Request r = window.current;
        if (r == null || !usesToken(r) || !SendPath.blank(r.authToken)) {
            showTokenNote(TokenNote.NONE);
            return;
        }
        File dir = window.boundDir();
        RP.post(() -> {
            // its own slot first (the same read the selection makes, once per request)
            TokenNote note = !window.tokenFor(r, dir).isBlank() ? TokenNote.NONE
                    : olderTokenWaits(dir, r.id) ? TokenNote.OLDER
                    : window.notGiven(r, dir) ? TokenNote.NOT_GIVEN : TokenNote.NONE;
            SwingUtilities.invokeLater(() -> {
                if (window.current == r) {
                    showTokenNote(usesToken(r) && SendPath.blank(r.authToken) ? note : TokenNote.NONE);
                }
            });
        });
    }

    private static boolean usesToken(Request r) {
        return r.authType == AuthType.BEARER || r.authType == AuthType.BASIC;
    }

    /** What the line under the Auth field says. */
    enum TokenNote { NONE, OLDER, NOT_GIVEN }

    void showTokenNote(TokenNote note) {
        switch (note) {
            case OLDER -> window.tokenNote.setText(Bundle.ApiClientTopComponent_olderTokenNote());
            case NOT_GIVEN -> window.tokenNote.setText(Bundle.ApiClientTopComponent_tokenNotGivenNote());
            case NONE -> { }
        }
        window.tokenNote.setVisible(note != TokenNote.NONE);
        // a screen reader hears it with the field it is about, without the
        // markup (the label's own accessible name is stripped by the platform)
        window.authField.getAccessibleContext().setAccessibleDescription(
                note == TokenNote.NONE ? null : window.tokenNote.getText().replaceAll("<[^>]+>", ""));
    }

    /**
     * EDT. Has the current request use the token of its collection's sign-in,
     * and makes that request when there is none: first in the collection,
     * where Run Collection comes to it first, and shown, because its fields
     * are what is needed next.
     */
    void useSignIn() {
        Request r = window.current;
        Collection c = r == null ? null : window.workspace.collections.stream().filter(x -> x.requests.contains(r))
                .findFirst().orElse(null);
        if (c == null) {
            window.status(Bundle.ApiClientTopComponent_selectRequestFirst());
            return;
        }
        Request signIn = c.requests.stream().filter(x -> org.nmox.studio.apiclient.api.OAuth.keeps(x) != null)
                .findFirst().orElse(null);
        if (signIn == r) {
            window.status(Bundle.ApiClientTopComponent_signInItself());
            return;
        }
        boolean fresh = signIn == null;
        if (fresh) {
            signIn = org.nmox.studio.apiclient.api.OAuth.request("",
                    new org.nmox.studio.apiclient.model.ApiModel.SignIn(), freeToken());
        }
        String token = "{{" + org.nmox.studio.apiclient.api.OAuth.keeps(signIn) + "}}";
        boolean has = r.authType != AuthType.NONE && !(r.authType == AuthType.BEARER && token.equals(r.authToken))
                || !SendPath.blank(r.authToken) && !token.equals(r.authToken) || window.notGiven(r, window.boundDir());
        if (has) {
            // a credential somebody typed is not written over, whatever Type says now: it may be the only copy
            window.status(Bundle.ApiClientTopComponent_signInHasAuth());
            return;
        }
        window.authCombo.setSelectedItem(AuthType.BEARER);
        window.authField.setText(token); // as if typed: the same road to the keychain
        if (fresh) {
            c.requests.add(0, signIn);
            window.collections.rebuildTree();
            window.current = signIn;
            window.collections.restoreSelection();
            if (window.formPanel.getParent() instanceof JTabbedPane tabs) {
                tabs.setSelectedComponent(window.formPanel); // its fields are what is needed next
            }
            window.touch();
        }
        window.status(fresh ? Bundle.ApiClientTopComponent_signInAdded(r.name)
                : Bundle.ApiClientTopComponent_signInUsed(r.name, signIn.name));
    }

    /** A name for a token that no request here keeps yet. */
    private String freeToken() {
        java.util.Set<String> taken = KeptValues.keepers(window.workspace).keySet();
        String name = FormPanel.TOKEN;
        for (int n = 2; taken.contains(name); n++) {
            name = FormPanel.TOKEN + "_" + n;
        }
        return name;
    }
}
