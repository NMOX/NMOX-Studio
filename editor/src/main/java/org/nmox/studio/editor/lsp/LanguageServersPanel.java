package org.nmox.studio.editor.lsp;

import org.nmox.studio.core.util.PlainText;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import org.nmox.studio.editor.lsp.LanguageServerCatalog.Server;
import org.nmox.studio.editor.lsp.LanguageServerInstaller.Result;
import org.nmox.studio.rack.engine.CommandExecutor;
import org.openide.util.NbBundle;

/**
 * The install interface behind Tools ▸ Language Servers…: every language
 * NMOX can light up, whether its server is present, and a one-click
 * Install that runs the ecosystem's own command with the bar running
 * across while it downloads. Installs run one at a time (the bar tracks
 * the batch); output streams to the Output window; Cancel kills the run.
 */
public final class LanguageServersPanel extends JPanel {

    private static final Color OK = new Color(120, 200, 130);
    private static final Color MISSING = new Color(220, 140, 90);

    private final JProgressBar bar = new JProgressBar();
    private final JLabel status = new JLabel(" ");
    private final JButton cancelBtn = new JButton(NbBundle.getMessage(LanguageServersPanel.class, "LanguageServersPanel_cancel"));
    private final List<Row> rows = new ArrayList<>();
    private final Deque<Row> queue = new ArrayDeque<>();
    private CommandExecutor.Handle current;
    private int batchTotal;
    private int batchDone;
    /** EDT. How often Cancel was pressed: an install of an earlier count ends without a say in the one that runs. */
    private int cancels;
    /** What the panel does to this machine. */
    private final Machine machine;

    /** This machine, as the panel sees it; a test hands it one of its own. */
    interface Machine {

        boolean has(String binary);

        CommandExecutor.Handle install(Server server, LanguageServerInstaller.Listener listener);

        /** These arrived: files that waited for one are opened with it. */
        void start(String arrived);
    }

    private static final class ThisMachine implements Machine {

        @Override
        public boolean has(String binary) {
            return LanguageServerCatalog.isInstalled(binary);
        }

        @Override
        public CommandExecutor.Handle install(Server server, LanguageServerInstaller.Listener listener) {
            return LanguageServerInstaller.install(server, listener);
        }

        @Override
        public void start(String arrived) {
            LanguageServerHealth.startInstalled(arrived);
        }
    }

    public LanguageServersPanel() {
        this(new ThisMachine());
    }

    LanguageServersPanel(Machine machine) {
        super(new BorderLayout(0, 8));
        this.machine = machine;
        setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        setPreferredSize(new Dimension(560, 520));

        JLabel header = new JLabel(NbBundle.getMessage(LanguageServersPanel.class, "LanguageServersPanel_header"));
        add(header, BorderLayout.NORTH);

        JPanel list = new JPanel();
        list.setLayout(new BoxLayout(list, BoxLayout.PAGE_AXIS));
        for (Server s : LanguageServerCatalog.all()) {
            Row r = new Row(s);
            rows.add(r);
            list.add(r);
        }
        list.add(Box.createVerticalGlue());
        JScrollPane scroll = new JScrollPane(list);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        add(scroll, BorderLayout.CENTER);

        JButton all = new JButton(NbBundle.getMessage(LanguageServersPanel.class, "LanguageServersPanel_installAll"));
        all.addActionListener(e -> installAllMissing());
        cancelBtn.setEnabled(false);
        cancelBtn.addActionListener(e -> cancel());
        bar.setVisible(false);

        JPanel footer = new JPanel(new BorderLayout(8, 4));
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEADING, 8, 0));
        buttons.add(all);
        buttons.add(cancelBtn);
        footer.add(buttons, BorderLayout.LINE_START);
        JPanel progress = new JPanel(new BorderLayout(6, 0));
        progress.add(bar, BorderLayout.CENTER);
        progress.add(status, BorderLayout.SOUTH);
        footer.add(progress, BorderLayout.CENTER);
        add(footer, BorderLayout.SOUTH);
    }

    private void installAllMissing() {
        if (current != null) {
            return;
        }
        queue.clear();
        for (Row r : rows) {
            if (!machine.has(r.server.binary()) && r.server.autoInstallable()) {
                queue.add(r);
            }
        }
        if (queue.isEmpty()) {
            status.setText(NbBundle.getMessage(LanguageServersPanel.class, "LanguageServersPanel_allInstalled"));
            return;
        }
        batchTotal = queue.size();
        batchDone = 0;
        startNext();
    }

    private void startNext() {
        Row row = queue.poll();
        if (row == null) {
            bar.setVisible(false);
            cancelBtn.setEnabled(false);
            status.setText(NbBundle.getMessage(LanguageServersPanel.class, "LanguageServersPanel_done"));
            startArrived();
            return;
        }
        install(row, true);
    }

    private void install(Row row, boolean batch) {
        if (current != null) {
            return; // one at a time
        }
        row.button.setEnabled(false);
        row.statusLabel.setText(NbBundle.getMessage(LanguageServersPanel.class, "LanguageServersPanel_pending"));
        bar.setVisible(true);
        cancelBtn.setEnabled(true);
        if (batch && batchTotal > 0) {
            bar.setIndeterminate(false);
            bar.setMinimum(0);
            bar.setMaximum(batchTotal);
            bar.setValue(batchDone);
            bar.setStringPainted(true);
            bar.setString(NbBundle.getMessage(LanguageServersPanel.class, "LanguageServersPanel_batchProgress", row.server.language(), String.valueOf(batchDone + 1), String.valueOf(batchTotal)));
        } else {
            bar.setIndeterminate(true);
            bar.setStringPainted(true);
            bar.setString(NbBundle.getMessage(LanguageServersPanel.class, "LanguageServersPanel_installing", row.server.language()));
        }
        status.setText(NbBundle.getMessage(LanguageServersPanel.class, "LanguageServersPanel_running", String.join(" ", row.server.command())));

        int asked = cancels;
        current = machine.install(row.server, new LanguageServerInstaller.Listener() {
            @Override
            public void onStarted(Server server) {
            }

            @Override
            public void onFinished(Server server, Result result, int exitCode) {
                SwingUtilities.invokeLater(() -> {
                    if (asked == cancels) {
                        finished(row, result, batch);
                    } else if (result == Result.INSTALLED) {
                        arrived.add(server.binary()); // done before the kill reached it
                        row.refresh();
                        if (current == null) {
                            startArrived(); // else with those of the round that runs now
                        }
                    }
                });
            }
        });
        // synchronous-failure cases (not auto / missing toolchain) already
        // delivered onFinished and returned null; nothing is running
    }

    private void finished(Row row, Result result, boolean batch) {
        current = null;
        switch (result) {
            case INSTALLED -> {
                arrived.add(row.server.binary());
                row.refresh();
                status.setText(NbBundle.getMessage(LanguageServersPanel.class, "LanguageServersPanel_installed", row.server.language()));
            }
            case FAILED -> {
                row.statusLabel.setText(NbBundle.getMessage(LanguageServersPanel.class, "LanguageServersPanel_missingMark"));
                row.statusLabel.setForeground(MISSING);
                row.button.setEnabled(true);
                status.setText(PlainText.plain(NbBundle.getMessage(LanguageServersPanel.class, "LanguageServersPanel_installFailed", row.server.language())));
            }
            case NEEDS_TOOLCHAIN -> {
                row.button.setEnabled(false);
                row.button.setText(PlainText.plain(NbBundle.getMessage(LanguageServersPanel.class, "LanguageServersPanel_installerNotFound", row.server.installer())));
                status.setText(NbBundle.getMessage(LanguageServersPanel.class, "LanguageServersPanel_installToolchainFirst", row.server.installer(), row.server.language()));
            }
            case NEEDS_PROJECT -> {
                row.button.setEnabled(true);
                status.setText(PlainText.plain(NbBundle.getMessage(LanguageServersPanel.class, "LanguageServersPanel_needsProject", row.server.language())));
            }
            default -> row.button.setEnabled(true);
        }
        if (batch) {
            batchDone++;
            startNext();
        } else {
            bar.setVisible(false);
            cancelBtn.setEnabled(false);
            startArrived();
        }
    }

    /** What the installs of this round brought; started once, at its end. */
    private final java.util.Set<String> arrived = new java.util.LinkedHashSet<>();

    private void startArrived() {
        if (!arrived.isEmpty()) {
            machine.start(String.join(", ", arrived));
            arrived.clear();
        }
    }

    private void cancel() {
        cancels++;
        queue.clear();
        if (current != null) {
            current.kill();
            current = null;
        }
        bar.setVisible(false);
        cancelBtn.setEnabled(false);
        status.setText(NbBundle.getMessage(LanguageServersPanel.class, "LanguageServersPanel_cancelled"));
        startArrived(); // those before the one that was cancelled are here
        for (Row r : rows) {
            r.refresh();
        }
    }

    /**
     * The TypeScript 7 that serves a project with no TypeScript of its own,
     * or null when the installed server does: one that has its own
     * TypeScript beside it, as Homebrew's has, goes first at a launch.
     */
    static java.io.File serves(String installed, java.io.File tscOnPath) {
        java.io.File bin = installed == null ? null : new java.io.File(installed);
        boolean itself = bin != null && bin.isAbsolute()
                && TsServerPrecheck.check(null, bin).kind() == TsServerPrecheck.Kind.SERVEABLE;
        return itself ? null : TsNative.reader(tscOnPath, null);
    }

    /** One language's row: status, name, and its Install action. */
    private final class Row extends JPanel {

        private final Server server;
        private final JLabel statusLabel = new JLabel();
        private final JButton button = new JButton();
        /** A TypeScript 7 serves the files that this row's server would. */
        private final boolean served;

        Row(Server server) {
            super(new BorderLayout(8, 0));
            this.server = server;
            setBorder(BorderFactory.createEmptyBorder(4, 2, 4, 2));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
            setAlignmentX(Component.LEFT_ALIGNMENT);

            statusLabel.setPreferredSize(new Dimension(18, 18));
            add(statusLabel, BorderLayout.LINE_START);

            JLabel name = new JLabel("<html><b>" + server.language() + "</b>&nbsp;&nbsp;"
                    + "<span style='color:#888'><code>" + server.binary() + "</code></span></html>");
            // the person's own before the app's, as a file's launch asks (ledger 139)
            java.io.File reader = LanguageServers.TYPESCRIPT_BINARY.equals(server.binary())
                    ? serves(org.nmox.studio.core.process.ToolLocator.resolve(server.binary()), LanguageServers.tscOnPath.get()) : null;
            this.served = reader != null;
            if (served) {
                // what serves these files without this server: said in the row, with what the server adds to it
                String says = NbBundle.getMessage(LanguageServersPanel.class, reader.equals(TsNative.bundled.get())
                        ? "LanguageServersPanel_tsBuiltIn" : "LanguageServersPanel_tsOwn", TsNative.versionOf(reader));
                JLabel note = new JLabel(PlainText.plain(says));
                note.setToolTipText(PlainText.plain(says));
                note.setForeground(javax.swing.UIManager.getColor("Label.disabledForeground"));
                JPanel both = new JPanel(new BorderLayout());
                both.add(name, BorderLayout.CENTER);
                both.add(note, BorderLayout.SOUTH);
                add(both, BorderLayout.CENTER);
                setMaximumSize(new Dimension(Integer.MAX_VALUE, 58));
            } else {
                add(name, BorderLayout.CENTER);
            }

            button.addActionListener(e -> install(this, false));
            JPanel east = new JPanel(new FlowLayout(FlowLayout.TRAILING, 0, 0));
            east.add(button);
            add(east, BorderLayout.LINE_END);

            refresh();
        }

        void refresh() {
            boolean ok = machine.has(server.binary());
            if (ok) {
                statusLabel.setText(NbBundle.getMessage(LanguageServersPanel.class, "LanguageServersPanel_okMark"));
                statusLabel.setForeground(OK);
                button.setText(NbBundle.getMessage(LanguageServersPanel.class, "LanguageServersPanel_installedButton"));
                button.setEnabled(false);
            } else {
                statusLabel.setText(NbBundle.getMessage(LanguageServersPanel.class, "LanguageServersPanel_missingMark"));
                statusLabel.setForeground(MISSING);
                if (served) {
                    statusLabel.setText(" "); // nothing is missing for a new project
                }
                if (server.autoInstallable()) {
                    button.setText(NbBundle.getMessage(LanguageServersPanel.class, "LanguageServersPanel_install"));
                    button.setToolTipText(PlainText.plain(String.join(" ", server.command())));
                    button.setEnabled(true);
                } else {
                    button.setText(NbBundle.getMessage(LanguageServersPanel.class, "LanguageServersPanel_manual"));
                    button.setToolTipText(PlainText.plain(server.install()));
                    button.setEnabled(false);
                }
            }
        }
    }
}
