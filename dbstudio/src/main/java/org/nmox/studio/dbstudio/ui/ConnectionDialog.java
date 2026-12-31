package org.nmox.studio.dbstudio.ui;

import org.nmox.studio.core.util.PlainText;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.Arrays;
import java.util.UUID;
import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import org.nmox.studio.dbstudio.engine.DbBackend;
import org.nmox.studio.dbstudio.engine.Passwords;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.nmox.studio.dbstudio.model.DbEngine;
import org.openide.DialogDescriptor;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.util.NbBundle.Messages;

/**
 * The add/edit dialog for one database connection. Server engines
 * (MySQL/MariaDB, PostgreSQL, MongoDB, CouchDB) show host / port /
 * database / user / password; SQLite shows a file picker instead. The
 * port pre-fills with the selected engine's conventional default and
 * follows engine switches until the user types their own.
 *
 * <p>Passwords never touch {@code .nmoxdb.json}: on OK a non-empty
 * password is handed to {@link Passwords} (the OS keychain) off the EDT
 * and the char array is wiped; on edit, a blank field means "keep the
 * stored one". The in-dialog Test button probes with exactly the
 * credentials the connection would use, asynchronously.
 */
@Messages({
    // chrome (shift-2970): every user-visible English string of this dialog.
    "ConnectionDialog_nameA11y=Connection name",
    "ConnectionDialog_engineA11y=Database engine",
    "ConnectionDialog_hostA11y=Host",
    "ConnectionDialog_portA11y=Port",
    "ConnectionDialog_databaseA11y=Database",
    "ConnectionDialog_userA11y=User",
    "ConnectionDialog_passwordA11y=Password",
    "ConnectionDialog_fileA11y=Database file path",
    "ConnectionDialog_messageA11y=Message",
    "ConnectionDialog_nameLabel=Name:",
    "ConnectionDialog_engineLabel=Engine:",
    "ConnectionDialog_hostLabel=Host:",
    "ConnectionDialog_portLabel=Port:",
    "ConnectionDialog_databaseLabel=Database:",
    "ConnectionDialog_userLabel=User:",
    "ConnectionDialog_passwordLabel=Password:",
    "ConnectionDialog_fileLabel=File:",
    "ConnectionDialog_useTls=Use TLS (https)",
    "ConnectionDialog_tlsTooltip=CouchDB only: speak https to the server (port 6984 by convention)",
    "ConnectionDialog_useTlsSql=Use TLS (verify the server\u2019s certificate)",
    "ConnectionDialog_tlsSqlTooltip=MySQL/MariaDB: encrypt the connection and verify the server\u2019s certificate. Off, the connection is in the clear, as it always was.",
    "ConnectionDialog_test=Test",
    "ConnectionDialog_testTooltip=Probe the server with these settings (async)",
    "ConnectionDialog_keepStoredPassword=Leave blank to keep the stored password",
    "ConnectionDialog_keychainHint=<html><small>Stored in the OS keychain \u2014 never in .nmoxdb.json.</small></html>",
    "ConnectionDialog_browse=Browse\u2026",
    "ConnectionDialog_chooserTitle=SQLite database file",
    "ConnectionDialog_fileHint=<html><small>Path to the database file; it is created on first use if missing.</small></html>",
    "ConnectionDialog_needName=Give the connection a name.",
    "ConnectionDialog_needFile=Pick the SQLite database file.",
    "ConnectionDialog_needHost=Enter the server host.",
    "ConnectionDialog_testing=Testing\u2026",
    "ConnectionDialog_okDatabaseOpens=OK \u2014 database opens",
    "ConnectionDialog_okServerReachable=OK \u2014 server reachable",
    "ConnectionDialog_addTitle=Add Database Connection",
    "ConnectionDialog_editTitle=Edit Database Connection"
})
final class ConnectionDialog extends JPanel {

    private static final Color OK_GREEN = new Color(0x4E, 0xC9, 0x8B);
    private static final Color FAIL_RED = new Color(0xE2, 0x4B, 0x4A);

    private final JTextField nameField = org.nmox.studio.core.util.TextDirection.followsReader(new JTextField(24));
    private final JComboBox<DbEngine> engineCombo = new JComboBox<>(DbEngine.values());
    private final JTextField hostField = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new JTextField("localhost", 18));
    private final JTextField portField = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new JTextField(6));
    private final JTextField databaseField = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new JTextField(18));
    private final JTextField userField = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new JTextField(18));
    private final JPasswordField passwordField = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new JPasswordField(18));
    private final JTextField fileField = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new JTextField(24));
    /** TLS opt-in: CouchDB's https (ledger 54 L2) and MySQL/MariaDB's sslMode (3.9.0). */
    private final javax.swing.JCheckBox secureBox =
            new javax.swing.JCheckBox(Bundle.ConnectionDialog_useTls());
    /** What the connection will do about TLS, for the engine and the box as they stand. */
    private final JLabel tlsLabel = new JLabel(" ");
    private final JLabel testLabel = new JLabel(" ");
    private final JPanel cards = new JPanel(new CardLayout());

    private final ConnectionSpec existing;
    private int lastDefaultPort;

    /** Package-private for the TLS test; the product reaches it through the static doors below. */
    ConnectionDialog(ConnectionSpec existing) {
        super(new BorderLayout(0, 6));
        this.existing = existing;
        nameField.getAccessibleContext().setAccessibleName(Bundle.ConnectionDialog_nameA11y());
        engineCombo.getAccessibleContext().setAccessibleName(Bundle.ConnectionDialog_engineA11y());
        hostField.getAccessibleContext().setAccessibleName(Bundle.ConnectionDialog_hostA11y());
        portField.getAccessibleContext().setAccessibleName(Bundle.ConnectionDialog_portA11y());
        databaseField.getAccessibleContext().setAccessibleName(Bundle.ConnectionDialog_databaseA11y());
        userField.getAccessibleContext().setAccessibleName(Bundle.ConnectionDialog_userA11y());
        passwordField.getAccessibleContext().setAccessibleName(Bundle.ConnectionDialog_passwordA11y());
        fileField.getAccessibleContext().setAccessibleName(Bundle.ConnectionDialog_fileA11y());
        setBorder(BorderFactory.createEmptyBorder(10, 12, 8, 12));

        engineCombo.setRenderer(new EngineRenderer());
        engineCombo.addActionListener(e -> engineChanged());
        secureBox.addItemListener(e -> tlsSaid());

        JPanel top = grid();
        addRow(top, 0, Bundle.ConnectionDialog_nameLabel(), nameField);
        addRow(top, 1, Bundle.ConnectionDialog_engineLabel(), engineCombo);
        add(top, BorderLayout.NORTH);

        cards.add(buildServerCard(), "server");
        cards.add(buildFileCard(), "file");
        add(cards, BorderLayout.CENTER);

        JPanel south = new JPanel(new BorderLayout());
        JButton testButton = new JButton(Bundle.ConnectionDialog_test());
        testButton.setToolTipText(Bundle.ConnectionDialog_testTooltip());
        testButton.addActionListener(e -> testConnection());
        south.add(testButton, BorderLayout.LINE_START);
        testLabel.setBorder(new org.nmox.studio.core.util.LeadingBorder(0, 8, 0, 0));
        south.add(testLabel, BorderLayout.CENTER);
        add(south, BorderLayout.SOUTH);

        if (existing != null) {
            nameField.setText(existing.name());
            engineCombo.setSelectedItem(existing.engine());
            hostField.setText(existing.host());
            portField.setText(existing.port() > 0 ? String.valueOf(existing.port()) : "");
            databaseField.setText(existing.database());
            userField.setText(existing.user());
            fileField.setText(existing.filePath());
            secureBox.setSelected(existing.secure());
            passwordField.setToolTipText(Bundle.ConnectionDialog_keepStoredPassword());
        }
        lastDefaultPort = selectedEngine().defaultPort();
        if (portField.getText().isBlank() && lastDefaultPort > 0) {
            portField.setText(String.valueOf(lastDefaultPort));
        }
        engineChanged();
    }

    // ---- layout helpers ----

    private static JPanel grid() {
        return new JPanel(new GridBagLayout());
    }

    private static void addRow(JPanel panel, int row, String label, Component field) {
        GridBagConstraints l = new GridBagConstraints();
        l.gridx = 0;
        l.gridy = row;
        l.anchor = GridBagConstraints.LINE_END;
        l.insets = new Insets(3, 0, 3, 8);
        panel.add(new JLabel(PlainText.plain(label)), l);
        GridBagConstraints f = new GridBagConstraints();
        f.gridx = 1;
        f.gridy = row;
        f.anchor = GridBagConstraints.LINE_START;
        f.fill = GridBagConstraints.HORIZONTAL;
        f.weightx = 1;
        f.insets = new Insets(3, 0, 3, 0);
        panel.add(field, f);
    }

    private JPanel buildServerCard() {
        JPanel panel = grid();
        addRow(panel, 0, Bundle.ConnectionDialog_hostLabel(), hostField);
        addRow(panel, 1, Bundle.ConnectionDialog_portLabel(), portField);
        addRow(panel, 2, Bundle.ConnectionDialog_databaseLabel(), databaseField);
        addRow(panel, 3, Bundle.ConnectionDialog_userLabel(), userField);
        addRow(panel, 4, Bundle.ConnectionDialog_passwordLabel(), passwordField);
        JLabel hint = new JLabel(Bundle.ConnectionDialog_keychainHint());
        addRow(panel, 5, "", hint);
        addRow(panel, 6, "", secureBox);
        addRow(panel, 7, "", tlsLabel);
        return panel;
    }

    private JPanel buildFileCard() {
        JPanel panel = grid();
        JPanel row = new JPanel(new BorderLayout(6, 0));
        row.add(fileField, BorderLayout.CENTER);
        JButton browse = new JButton(Bundle.ConnectionDialog_browse());
        browse.addActionListener(e -> {
            // a stored path may be project-relative (3.4): start where it points
            JFileChooser chooser = new JFileChooser(fileField.getText().isBlank()
                    ? (project != null ? project.getPath() : System.getProperty("user.home"))
                    : org.nmox.studio.dbstudio.model.SqlitePaths.resolved(project, fileField.getText()));
            chooser.setDialogTitle(Bundle.ConnectionDialog_chooserTitle());
            // save-style dialog: an Open dialog can't pick a file that doesn't
            // exist yet, but "point at a NEW db file" is the normal first use
            if (chooser.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
                fileField.setText(chooser.getSelectedFile().getAbsolutePath());
            }
        });
        row.add(browse, BorderLayout.LINE_END);
        addRow(panel, 0, Bundle.ConnectionDialog_fileLabel(), row);
        addRow(panel, 1, "", new JLabel(Bundle.ConnectionDialog_fileHint()));
        return panel;
    }

    // ---- behavior ----

    private DbEngine selectedEngine() {
        DbEngine engine = (DbEngine) engineCombo.getSelectedItem();
        return engine != null ? engine : DbEngine.SQLITE;
    }

    private void engineChanged() {
        DbEngine engine = selectedEngine();
        ((CardLayout) cards.getLayout()).show(cards,
                engine == DbEngine.SQLITE ? "file" : "server");
        // the port follows the engine default until the user types their own
        String current = portField.getText().trim();
        if (current.isBlank() || current.equals(String.valueOf(lastDefaultPort))) {
            portField.setText(engine.defaultPort() > 0
                    ? String.valueOf(engine.defaultPort()) : "");
        }
        lastDefaultPort = engine.defaultPort();
        // the TLS flag means something on CouchDB's HTTP transport and on the
        // MySQL/MariaDB driver (3.9.0: Connector/J 4.0 dials TLS by default,
        // so the mode is always ours to say); for PostgreSQL and MongoDB there
        // is nothing to choose, and tlsLabel says what they do
        secureBox.setVisible(engine.offersTls());
        // one literal per sink: the markup-render gates read the head of each
        // setText/setToolTipText argument, and a ternary's head is not a literal
        if (engine == DbEngine.MYSQL || engine == DbEngine.MARIADB) {
            secureBox.setText(Bundle.ConnectionDialog_useTlsSql());
            secureBox.setToolTipText(Bundle.ConnectionDialog_tlsSqlTooltip());
        } else {
            secureBox.setText(Bundle.ConnectionDialog_useTls());
            secureBox.setToolTipText(Bundle.ConnectionDialog_tlsTooltip());
        }
        tlsSaid();
        revalidate();
        repaint();
    }

    private void tlsSaid() {
        String sentence = TlsWords.sentence(specFromFields(""));
        tlsLabel.setText(Bundle.TlsWords_small(sentence == null ? "" : sentence));
    }

    /** Package-private for the TLS test. */
    String tlsLine() {
        return tlsLabel.getText();
    }

    private ConnectionSpec specFromFields(String id) {
        return new ConnectionSpec(
                id,
                nameField.getText().trim(),
                selectedEngine(),
                hostField.getText().trim(),
                parsePort(portField.getText()),
                databaseField.getText().trim(),
                userField.getText().trim(),
                fileField.getText().trim(),
                selectedEngine().offersTls() && secureBox.isSelected());
    }

    /** Package-private for the TLS test. */
    javax.swing.JCheckBox tlsBox() {
        return secureBox;
    }

    /** Package-private for the TLS test. */
    void selectEngine(DbEngine engine) {
        engineCombo.setSelectedItem(engine);
    }

    /** Package-private for the TLS test. */
    ConnectionSpec specForTest() {
        return specFromFields("test");
    }

    private static int parsePort(String text) {
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException blankOrJunk) {
            return -1; // "use the engine's default", per ConnectionSpec's contract
        }
    }

    /** A human-readable problem with the current fields, or null when OK. */
    private String validateFields() {
        if (nameField.getText().isBlank()) {
            return Bundle.ConnectionDialog_needName();
        }
        if (selectedEngine() == DbEngine.SQLITE) {
            if (fileField.getText().isBlank()) {
                return Bundle.ConnectionDialog_needFile();
            }
        } else if (hostField.getText().isBlank()) {
            return Bundle.ConnectionDialog_needHost();
        }
        return null;
    }

    private void testConnection() {
        ConnectionSpec probe = org.nmox.studio.dbstudio.model.SqlitePaths.forOpening(project,
                specFromFields(existing != null ? existing.id() : "test"));
        char[] typed = passwordField.getPassword();
        testLabel.setForeground(Color.GRAY);
        testLabel.setText(Bundle.ConnectionDialog_testing());
        DbStudioTopComponent.RP.post(() -> {
            char[] password = typed.length > 0 ? typed : existing != null ? stored(probe) : null;
            DbBackend backend = DbBackend.create(probe, password);
            String error = backend.test();
            backend.close();
            if (password != null) {
                Arrays.fill(password, '\0'); // == typed when one was entered
            }
            SwingUtilities.invokeLater(() -> {
                testLabel.setForeground(error == null ? OK_GREEN : FAIL_RED);
                // a SQLite "connection" is a file, not a server — say so
                // (v1.266.0, a DBA-persona copy nit)
                testLabel.setText(PlainText.plain(error != null ? error
                        : selectedEngine() == DbEngine.SQLITE
                                ? Bundle.ConnectionDialog_okDatabaseOpens()
                                : Bundle.ConnectionDialog_okServerReachable()));
            });
        });
    }

    /**
     * Worker. The password for the file's server goes to the one typed into these fields: that is
     * this person's word. Any other is asked about, with the server the Test goes to.
     */
    private char[] stored(ConnectionSpec probe) {
        char[] password = Passwords.read(project, probe);
        if (password == null) {
            password = Passwords.read(project, existing);
        }
        if (password == null) {
            PasswordQuestion.settle(project, probe);
            password = Passwords.read(project, probe);
        }
        return password;
    }

    /** Builds the final spec and stores a typed password; call only after OK. */
    private ConnectionSpec commit() {
        String id = existing != null ? existing.id() : UUID.randomUUID().toString();
        ConnectionSpec spec = specFromFields(id);
        char[] typed = passwordField.getPassword();
        if (typed.length > 0) {
            char[] copy = typed.clone();
            // the keyring may block on OS calls — never on the EDT
            DbStudioTopComponent.RP.post(() -> {
                Passwords.save(project, spec, copy);
                Arrays.fill(copy, '\0');
            });
        }
        Arrays.fill(typed, '\0');
        if (typed.length == 0 && existing != null) {
            DbStudioTopComponent.RP.post(() -> Passwords.edited(project, existing, spec));
        }
        // the chooser writes an absolute path; inside the project it is
        // stored relative, so a teammate's clone opens the same file (3.4)
        return org.nmox.studio.dbstudio.model.SqlitePaths.forStoring(project, spec);
    }

    /**
     * The project the dialog was opened for (3.4): a SQLite path inside it
     * is stored relative to it and a relative path is tested against it.
     * EDT-confined; set by DB Studio before it shows the dialog.
     */
    static java.io.File currentProject;

    private final java.io.File project = currentProject;

    /**
     * Prefills the fields from a {@code .env} suggestion — a NEW
     * connection the user still reviews and confirms. The suggested
     * password goes into the password field ONLY: on OK it rides
     * {@link #commit()} into the OS keychain like any typed password,
     * and on Cancel it evaporates with the dialog; it never touches
     * {@code .nmoxdb.json}.
     */
    private void prefill(org.nmox.studio.dbstudio.io.EnvConnections.Suggestion suggestion) {
        nameField.setText(suggestion.database() + " (.env)");
        engineCombo.setSelectedItem(suggestion.engine());
        if (suggestion.engine() == DbEngine.SQLITE) {
            fileField.setText(suggestion.database());
        } else {
            hostField.setText(suggestion.host());
            portField.setText(suggestion.port() > 0 ? String.valueOf(suggestion.port()) : "");
            databaseField.setText(suggestion.database());
            userField.setText(suggestion.user());
            if (suggestion.passwordOrNull() != null) {
                passwordField.setText(suggestion.passwordOrNull());
            }
        }
        lastDefaultPort = selectedEngine().defaultPort();
        engineChanged();
    }

    /**
     * Shows the add dialog prefilled from a {@code .env} suggestion.
     * Returns the new spec, or null on cancel.
     */
    static ConnectionSpec showSuggested(
            org.nmox.studio.dbstudio.io.EnvConnections.Suggestion suggestion) {
        ConnectionDialog panel = new ConnectionDialog(null);
        panel.prefill(suggestion);
        return show(panel, Bundle.ConnectionDialog_addTitle());
    }

    /**
     * Shows the add dialog prefilled from any suggestion, under the
     * caller's connection name — the Docker offer path, where
     * "shop-db (docker)" says more than the database name would.
     * Returns the new spec, or null on cancel.
     */
    static ConnectionSpec showPrefilled(
            org.nmox.studio.dbstudio.io.EnvConnections.Suggestion suggestion, String name) {
        ConnectionDialog panel = new ConnectionDialog(null);
        panel.prefill(suggestion);
        panel.nameField.setText(name);
        return show(panel, Bundle.ConnectionDialog_addTitle());
    }

    /**
     * Shows the dialog. Returns the new/updated spec (same id when
     * editing), or null on cancel. Field problems re-open the dialog
     * after a warning rather than silently saving junk.
     */
    static ConnectionSpec show(ConnectionSpec existing) {
        return show(new ConnectionDialog(existing),
                existing == null ? Bundle.ConnectionDialog_addTitle()
                        : Bundle.ConnectionDialog_editTitle());
    }

    private static ConnectionSpec show(ConnectionDialog panel, String title) {
        DialogDescriptor descriptor = new DialogDescriptor(panel, title);
        while (true) {
            if (DialogDisplayer.getDefault().notify(descriptor) != NotifyDescriptor.OK_OPTION) {
                return null;
            }
            String problem = panel.validateFields();
            if (problem == null) {
                return panel.commit();
            }
            DialogDisplayer.getDefault().notify(new NotifyDescriptor.Message(
                    org.nmox.studio.core.util.PlainDialogs.plain(problem, Bundle.ConnectionDialog_messageA11y()), NotifyDescriptor.WARNING_MESSAGE));
        }
    }

    /** Engine combo entries by display name, not enum constant. */
    private static final class EngineRenderer extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value,
                int index, boolean isSelected, boolean cellHasFocus) {
            super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
            if (value instanceof DbEngine engine) {
                setText(engine.displayName());
            }
            return this;
        }
    }
}
