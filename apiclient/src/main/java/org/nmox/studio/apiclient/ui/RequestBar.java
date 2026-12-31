package org.nmox.studio.apiclient.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.JToolBar;
import org.nmox.studio.apiclient.api.ApiClient;
import org.nmox.studio.apiclient.ui.ApiClientTopComponent.SimpleDoc;
import org.nmox.studio.core.util.TextDirection;
import org.openide.util.NbBundle.Messages;

/**
 * The bar over the request: the environment it is filled in from, its method
 * and address, Send, and the copies for other tools. What is typed goes into
 * the request on the screen, unless the window is filling the fields itself.
 */
@Messages({
    "ApiClientTopComponent_environmentLabel= Environment: ",
    "ApiClientTopComponent_variables=Variables…",
    "ApiClientTopComponent_environments=Environments…",
    "ApiClientTopComponent_environmentsTooltip=Add, rename or delete an environment",
    "ApiClientTopComponent_copyCurl=Copy curl",
    "ApiClientTopComponent_copyCurlTooltip=Copy this request as the exact curl command Send would run",
    "ApiClientTopComponent_copyFetch=Copy fetch",
    "ApiClientTopComponent_copyFetchTooltip=Copy this request as the fetch() call your code would make",
    "ApiClientTopComponent_copyTypes=Copy TS types",
    "ApiClientTopComponent_copyTypesTooltip=Copy TypeScript interfaces for the JSON response on screen",
    "# {0} - the method, such as GET",
    "RequestBar_bodyStays=A request with {0} goes out without a body, so what is on the Body tab is not sent. Choose POST, PUT or PATCH to send it.",
    "RequestBar_bodyStaysA11y=This request goes out without its body"
})
final class RequestBar {

    private final ApiClientTopComponent window;

    RequestBar(ApiClientTopComponent window) {
        this.window = window;
    }

    /** Over the tabs, so that it is read before the send whichever tab is in front. */
    private final JTextArea stays = TextDirection.followsReader(new JTextArea());

    /** The row above the request's tabs, with the sentence about a body that stays here under it. */
    JPanel over(JPanel row) {
        FormPanel.asHint(stays);
        stays.setBorder(BorderFactory.createEmptyBorder(0, 8, 4, 8));
        stays.getAccessibleContext().setAccessibleName(Bundle.RequestBar_bodyStaysA11y());
        stays.setVisible(false);
        JPanel both = new JPanel(new BorderLayout());
        both.add(row, BorderLayout.NORTH);
        both.add(stays, BorderLayout.CENTER);
        return both;
    }

    /** EDT, after every edit and for every request shown: a method without a body used to drop it unsaid (ledger 152). */
    void sayWhatStays() {
        boolean left = window.current != null && ApiClient.leavesBodyOut(window.current);
        if (left) {
            stays.setText(Bundle.RequestBar_bodyStays(window.current.method));
        }
        if (stays.isVisible() != left) {
            stays.setVisible(left);
            stays.revalidate();
        }
    }

    // ---- toolbar: environment + send ----

    JToolBar buildToolbar() {
        JToolBar bar = new JToolBar();
        bar.setFloatable(false);
        bar.add(new JLabel(Bundle.ApiClientTopComponent_environmentLabel()));
        window.envCombo.addActionListener(e -> {
            if (!window.loading && window.envCombo.getSelectedItem() != null) {
                window.workspace.activeEnvironment = (String) window.envCombo.getSelectedItem();
                // one person's pick, not the team's file (3.4)
                window.savePersonal();
            }
        });
        bar.add(window.envCombo);
        JButton editEnv = new JButton(Bundle.ApiClientTopComponent_variables());
        editEnv.addActionListener(e -> window.envs.editEnvironment());
        bar.add(editEnv);
        // the door to a SECOND environment (there was none: the selector
        // could only ever show what the workspace started with). One menu
        // button, not three: this toolbar clips without a chevron
        JButton environments = new JButton(Bundle.ApiClientTopComponent_environments());
        environments.setToolTipText(Bundle.ApiClientTopComponent_environmentsTooltip());
        environments.getAccessibleContext().setAccessibleName(Bundle.ApiClientTopComponent_environmentsTooltip());
        environments.addActionListener(e -> window.envs.showEnvironmentsMenu(environments));
        bar.add(environments);
        bar.addSeparator();
        window.methodCombo.setMaximumSize(window.methodCombo.getPreferredSize());
        window.methodCombo.addActionListener(e -> {
            if (!window.loading && window.current != null) {
                window.current.method = (String) window.methodCombo.getSelectedItem();
                // the tree label is "METHOD  name" — repaint it so a
                // GET->POST switch shows immediately (same one-node
                // repaint the rename uses; no reload, no reselect)
                window.collections.repaintTreeLabel(window.current);
                window.touch();
            }
        });
        bar.add(window.methodCombo);
        window.urlField.getDocument().addDocumentListener(new SimpleDoc(() -> {
            if (!window.loading && window.current != null) {
                window.current.url = window.urlField.getText();
                window.touch();
            }
        }));
        bar.add(window.urlField);
        window.sendButton.setForeground(new Color(0x1D, 0x9E, 0x75));
        window.sendButton.addActionListener(e -> window.pressSend());
        bar.add(window.sendButton);
        JButton copyCurl = new JButton(Bundle.ApiClientTopComponent_copyCurl());
        copyCurl.setToolTipText(Bundle.ApiClientTopComponent_copyCurlTooltip());
        copyCurl.addActionListener(e -> window.copyAsCurl());
        bar.add(copyCurl);
        JButton copyFetch = new JButton(Bundle.ApiClientTopComponent_copyFetch());
        copyFetch.setToolTipText(Bundle.ApiClientTopComponent_copyFetchTooltip());
        copyFetch.addActionListener(e -> window.copyAsFetch());
        bar.add(copyFetch);
        JButton copyTypes = new JButton(Bundle.ApiClientTopComponent_copyTypes());
        copyTypes.setToolTipText(Bundle.ApiClientTopComponent_copyTypesTooltip());
        copyTypes.addActionListener(e -> window.copies.copyAsTypes());
        bar.add(copyTypes);
        return bar;
    }
}
