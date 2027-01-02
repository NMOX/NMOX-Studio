package org.nmox.studio.rack.devices;

import java.awt.BorderLayout;
import java.awt.EventQueue;
import java.awt.FlowLayout;
import java.awt.Window;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.table.DefaultTableModel;
import org.nmox.studio.core.docker.DockerClient;
import org.nmox.studio.core.util.TextDirection;
import org.nmox.studio.rack.engine.PortOwners;
import org.nmox.studio.rack.engine.PortScanner;
import org.nmox.studio.rack.engine.PortScanner.PortInfo;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.util.lookup.ServiceProvider;
import org.openide.windows.WindowManager;

/**
 * The port field: every listening port, the program that holds it, and
 * BROWSE and KILL for the row. SONAR's VIEW opens it, and so does the
 * balloon of a run that met a port in use (3.24.29), which needs no SONAR
 * on the rack. Created and used on the event thread.
 */
final class PortField {

    @ServiceProvider(service = PortOwners.class)
    public static final class FromABalloon implements PortOwners {

        @Override
        public void show(int port) {
            new PortField(WindowManager.getDefault().getMainWindow(), port, sweep -> {
            }).open();
        }
    }

    private final Window over;
    private final Consumer<PortScanner.Sweep> looked;
    /** The port to select when it is found; 0 when there is none, or when it was selected once. */
    private int wanted;
    private PortScanner.Sweep last = new PortScanner.Sweep(List.of(), null);
    private Map<Integer, String> dockerOwners = Map.of();

    private final DefaultTableModel model = new DefaultTableModel(
            new String[]{"PORT", "OWNER", "PID", "VIA"}, 0) {
        @Override
        public boolean isCellEditable(int r, int c) {
            return false;
        }
    };
    // process command names come from `lsof` or Windows — external text, keep it literal
    final JTable table = org.nmox.studio.core.util.PlainTables.disableHtml(new JTable(model));
    // an empty table says that nothing listens; where nobody looked, this does
    private final JTextArea why = TextDirection.followsReader(new JTextArea());

    /**
     * @param port the port to select once it is found, or 0
     * @param looked told of each look, on any thread: what opened the field may show it too
     */
    PortField(Window over, int port, Consumer<PortScanner.Sweep> looked) {
        this.over = over;
        this.wanted = port;
        this.looked = looked;
    }

    /** Looks at the ports, off the event thread, and shows what was found. */
    private void look() {
        PortScanner.scan().thenAccept(sweep -> {
            looked.accept(sweep);
            EventQueue.invokeLater(() -> {
                last = sweep;
                fill();
            });
        });
        // docker's published ports belong to containers, not the daemon pid
        DockerClient.getDefault().containers().thenAccept(cs -> {
            Map<Integer, String> owners = new HashMap<>();
            for (DockerClient.ContainerInfo c : cs) {
                for (Integer port : c.hostPorts()) {
                    owners.put(port, c.name());
                }
            }
            EventQueue.invokeLater(() -> {
                dockerOwners = owners;
                fill();
            });
        });
    }

    /** Shows this look. The row a person chose stays chosen: an answer of docker's may come after it. */
    void fill(PortScanner.Sweep sweep) {
        last = sweep;
        fill();
    }

    private void fill() {
        why.setText(last.why());
        why.setVisible(!last.looked());
        int row = table.getSelectedRow();
        Object port = row < 0 ? null : model.getValueAt(row, 0);
        Object pid = row < 0 ? null : model.getValueAt(row, 2);
        model.setRowCount(0);
        for (PortInfo p : last.ports()) {
            String docker = dockerOwners.get(p.port());
            model.addRow(new Object[]{p.port(), p.command().isBlank() ? "?" : p.command(), p.pid(),
                docker != null ? "docker: " + docker : ""});
            int at = model.getRowCount() - 1;
            if (port == null ? p.port() == wanted : port.equals(p.port()) && pid.equals(p.pid())) {
                table.setRowSelectionInterval(at, at);
                table.scrollRectToVisible(table.getCellRect(at, 0, true));
                port = p.port();
                pid = p.pid();
                wanted = 0;
            }
        }
    }

    void open() {
        JDialog dialog = new JDialog(over, "SONAR — the port field");
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE); // each opening makes another
        dialog.setLayout(new BorderLayout());
        table.getAccessibleContext().setAccessibleName("Listening ports");
        table.setFont(new java.awt.Font(java.awt.Font.MONOSPACED, java.awt.Font.PLAIN, 12));
        table.setRowHeight(22);

        why.setEditable(false);
        why.setLineWrap(true);
        why.setWrapStyleWord(true);
        why.setOpaque(false);
        why.setBorder(javax.swing.BorderFactory.createEmptyBorder(6, 8, 6, 8));
        why.getAccessibleContext().setAccessibleName("Why the ports could not be looked at");
        fill();
        look();

        JPanel south = new JPanel(new FlowLayout(FlowLayout.LEADING));
        JButton rescan = new JButton("Sweep again");
        rescan.addActionListener(e -> look());
        south.add(rescan);
        JButton browse = new JButton("Browse");
        browse.addActionListener(e -> {
            int row = table.getSelectedRow();
            if (row >= 0) {
                // the in-app Browser first (v2.70.0, the ⇄ chip's opener)
                org.nmox.studio.rack.service.ServingLinks.open(
                        "http://localhost:" + model.getValueAt(row, 0));
            }
        });
        south.add(browse);
        JButton kill = new JButton("Kill owner");
        kill.addActionListener(e -> {
            int row = table.getSelectedRow();
            if (row < 0) {
                return;
            }
            Object via = model.getValueAt(row, 3);
            if (via != null && via.toString().startsWith("docker:")) {
                DialogDisplayer.getDefault().notify(new NotifyDescriptor.Message(
                        org.nmox.studio.core.util.PlainDialogs.plain("Port " + model.getValueAt(row, 0) + " belongs to container "
                        + via.toString().substring(8).trim()
                        + " — stop it from HARBOR's Docker Panel instead of killing the daemon.", "Message"),
                        NotifyDescriptor.INFORMATION_MESSAGE));
                return;
            }
            long pid = Long.parseLong(String.valueOf(model.getValueAt(row, 2)));
            String owner = String.valueOf(model.getValueAt(row, 1));
            if ("?".equals(owner)) {
                // nobody is asked to end a program that cannot be named to them
                DialogDisplayer.getDefault().notify(new NotifyDescriptor.Message(
                        org.nmox.studio.core.util.PlainDialogs.plain(PortScanner.nameless(
                                String.valueOf(model.getValueAt(row, 0)), String.valueOf(pid)), "Message"),
                        NotifyDescriptor.INFORMATION_MESSAGE));
                return;
            }
            // full ctor with NO as the initial value — a reflexive Enter
            // must not kill a process (v1.98.0)
            if (DialogDisplayer.getDefault().notify(new NotifyDescriptor(
                    org.nmox.studio.core.util.PlainDialogs.plain("Kill " + owner + " (pid " + pid + ") holding port "
                    + model.getValueAt(row, 0) + "?", "Message"), "SONAR",
                    NotifyDescriptor.YES_NO_OPTION, NotifyDescriptor.WARNING_MESSAGE,
                    null, NotifyDescriptor.NO_OPTION))
                    == NotifyDescriptor.YES_OPTION) {
                PortScanner.kill(pid);
                look();
            }
        });
        south.add(kill);

        dialog.add(why, BorderLayout.NORTH);
        dialog.add(new JScrollPane(table), BorderLayout.CENTER);
        dialog.add(south, BorderLayout.SOUTH);
        dialog.setSize(640, 480);
        dialog.setLocationRelativeTo(over);
        dialog.setVisible(true);
    }
}
