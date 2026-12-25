package org.nmox.studio.apiclient.ui;

import java.awt.Dimension;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;
import javax.swing.DefaultComboBoxModel;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.Scrollable;
import javax.swing.event.PopupMenuEvent;
import javax.swing.event.PopupMenuListener;
import org.nmox.studio.apiclient.model.ApiModel.SignIn;
import org.nmox.studio.core.util.PlainTables;
import org.nmox.studio.core.util.TextDirection;
import org.openide.util.NbBundle.Messages;

/**
 * The Body tab of a request that asks for an OAuth 2 token. The client
 * secret is chosen among the environment's secret variables and cannot be
 * typed here: what this panel edits is written to a file that is shared.
 */
@Messages({
    "SignInPanel_who=Token for",
    "SignInPanel_person=A person, who signs in with the browser",
    "SignInPanel_app=The app itself, with its ID and secret",
    "SignInPanel_address=Sign-in page",
    "SignInPanel_clientId=Client ID",
    "SignInPanel_secret=Client secret",
    "SignInPanel_noSecret=None",
    "SignInPanel_scope=Scope",
    "SignInPanel_redirect=Answer address",
    "SignInPanel_redirectTip=Where the browser brings the answer, on this machine. Leave it empty unless the server wants the exact address, such as http://localhost:8400/callback.",
    "SignInPanel_secretTip=One of the environment's secret variables. Make one in Variables…",
    "SignInPanel_hintA11y=How a token request works",
    "SignInPanel_hint=The address beside Send is the one that gives the token. Send this request, and the Keep tab holds the token for the others: they use it as {{access_token}} on their Auth tab."
})
final class SignInPanel extends JPanel implements Scrollable {

    final JComboBox<String> who = new JComboBox<>(new String[]{Bundle.SignInPanel_person(), Bundle.SignInPanel_app()});
    final JTextField address = TextDirection.keepLeftToRight(new JTextField());
    final JTextField clientId = TextDirection.keepLeftToRight(new JTextField());
    final JComboBox<String> secret = new JComboBox<>();
    final JTextField scope = TextDirection.keepLeftToRight(new JTextField());
    final JTextField redirect = TextDirection.keepLeftToRight(new JTextField());
    private final List<JComponent> forAPerson = new ArrayList<>();
    private final Supplier<List<String>> secrets;
    private final Runnable onChange;
    private SignIn signIn;
    private int row;

    /** @param secrets the names of the environment's secret variables, now */
    SignInPanel(Supplier<List<String>> secrets, Runnable onChange) {
        super(new GridBagLayout());
        this.secrets = secrets;
        this.onChange = onChange;
        setBorder(javax.swing.BorderFactory.createEmptyBorder(4, 8, 8, 8));
        secret.setRenderer(PlainTables.plain(new javax.swing.DefaultListCellRenderer() {
            @Override
            public java.awt.Component getListCellRendererComponent(javax.swing.JList<?> list, Object value, int index,
                    boolean selected, boolean focused) {
                // the empty name, which no variable has: a secret may be called "None"
                return super.getListCellRendererComponent(list, "".equals(value) ? Bundle.SignInPanel_noSecret() : value,
                        index, selected, focused);
            }
        }));
        who.getAccessibleContext().setAccessibleName(Bundle.SignInPanel_who());
        address.getAccessibleContext().setAccessibleName(Bundle.SignInPanel_address());
        clientId.getAccessibleContext().setAccessibleName(Bundle.SignInPanel_clientId());
        secret.getAccessibleContext().setAccessibleName(Bundle.SignInPanel_secret());
        scope.getAccessibleContext().setAccessibleName(Bundle.SignInPanel_scope());
        redirect.getAccessibleContext().setAccessibleName(Bundle.SignInPanel_redirect());
        secret.setToolTipText(Bundle.SignInPanel_secretTip());
        redirect.setToolTipText(Bundle.SignInPanel_redirectTip());
        row(Bundle.SignInPanel_who(), who);
        forAPerson.add(row(Bundle.SignInPanel_address(), address));
        forAPerson.add(address);
        row(Bundle.SignInPanel_clientId(), clientId);
        row(Bundle.SignInPanel_secret(), secret);
        row(Bundle.SignInPanel_scope(), scope);
        forAPerson.add(row(Bundle.SignInPanel_redirect(), redirect));
        forAPerson.add(redirect);
        JTextArea hint = TextDirection.followsReader(new JTextArea(Bundle.SignInPanel_hint()));
        hint.getAccessibleContext().setAccessibleName(Bundle.SignInPanel_hintA11y());
        FormPanel.asHint(hint);
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = row;
        c.gridwidth = 2;
        c.weightx = 1;
        c.weighty = 1;
        c.fill = GridBagConstraints.BOTH;
        c.insets = new Insets(6, 0, 0, 0);
        add(hint, c);
        who.addActionListener(e -> {
            edit(who.getSelectedIndex() == 0, (s, v) -> s.browser = v, s -> s.browser);
            shown();
        });
        typed(address, (s, v) -> s.address = v);
        typed(clientId, (s, v) -> s.clientId = v);
        typed(scope, (s, v) -> s.scope = v);
        typed(redirect, (s, v) -> s.redirect = v);
        secret.addActionListener(e -> edit(secret.getSelectedItem() instanceof String name ? name : "",
                (s, v) -> s.secretVariable = v, s -> s.secretVariable));
        secret.addPopupMenuListener(new PopupMenuListener() {
            @Override
            public void popupMenuWillBecomeVisible(PopupMenuEvent e) {
                fillSecrets(); // one made in Variables… a moment ago
            }

            @Override
            public void popupMenuWillBecomeInvisible(PopupMenuEvent e) {
            }

            @Override
            public void popupMenuCanceled(PopupMenuEvent e) {
            }
        });
    }

    private JLabel row(String name, JComponent field) {
        JLabel label = new JLabel(org.nmox.studio.core.util.PlainText.plain(name));
        label.setLabelFor(field);
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = row++;
        c.anchor = GridBagConstraints.LINE_START;
        c.insets = new Insets(2, 0, 2, 8);
        add(label, c);
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(2, 0, 2, 0);
        add(field, c);
        return label;
    }

    private void typed(JTextField field, BiConsumer<SignIn, String> into) {
        field.getDocument().addDocumentListener(new ApiClientTopComponent.SimpleDoc(() -> {
            if (signIn != null) {
                into.accept(signIn, field.getText());
                onChange.run();
            }
        }));
    }

    private <T> void edit(T now, BiConsumer<SignIn, T> into, Function<SignIn, T> was) {
        if (signIn != null && !now.equals(was.apply(signIn))) {
            into.accept(signIn, now);
            onChange.run();
        }
    }

    /** EDT. */
    void show(SignIn s) {
        signIn = null; // what the fields say next is the request's word, not an edit
        who.setSelectedIndex(s.browser ? 0 : 1);
        address.setText(s.address);
        clientId.setText(s.clientId);
        scope.setText(s.scope);
        redirect.setText(s.redirect);
        signIn = s;
        fillSecrets();
        shown();
    }

    /** The environment's, and the one the request names even where this environment has none of that name. */
    private void fillSecrets() {
        SignIn s = signIn;
        if (s == null) {
            return;
        }
        List<String> names = new ArrayList<>(List.of(""));
        names.addAll(secrets.get());
        if (!s.secretVariable.isBlank() && !names.contains(s.secretVariable)) {
            names.add(s.secretVariable);
        }
        signIn = null;
        secret.setModel(new DefaultComboBoxModel<>(names.toArray(String[]::new)));
        secret.setSelectedIndex(Math.max(0, names.indexOf(s.secretVariable)));
        signIn = s;
    }

    // as wide as the tab and never wider: the sentence below wraps, and nothing is off to the side

    @Override
    public boolean getScrollableTracksViewportWidth() {
        return true;
    }

    @Override
    public boolean getScrollableTracksViewportHeight() {
        return false;
    }

    @Override
    public Dimension getPreferredScrollableViewportSize() {
        return getPreferredSize();
    }

    @Override
    public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) {
        return clientId.getPreferredSize().height;
    }

    @Override
    public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
        return visible.height;
    }

    private void shown() {
        boolean person = who.getSelectedIndex() == 0;
        forAPerson.forEach(c -> c.setVisible(person));
    }
}
