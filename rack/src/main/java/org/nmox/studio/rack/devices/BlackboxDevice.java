package org.nmox.studio.rack.devices;

import org.nmox.studio.core.util.AskedIn;
import org.nmox.studio.core.util.PlainText;
import org.nmox.studio.core.util.PlainTables;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Map;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableModel;
import org.nmox.studio.rack.model.RackDevice;
import org.nmox.studio.rack.model.SignalType;
import org.nmox.studio.rack.engine.FlightRecorder;
import org.nmox.studio.rack.engine.FlightRecorder.Event;
import org.nmox.studio.rack.engine.FlightRecorder.Kind;
import org.nmox.studio.rack.ui.controls.LcdDisplay;
import org.nmox.studio.rack.ui.controls.Led;
import org.nmox.studio.rack.ui.controls.RackButton;
import org.nmox.studio.rack.ui.controls.RackStyle;

/**
 * BLACKBOX Flight Recorder: the rack's session memory. Every launch,
 * exit, duration, and error any device produces is on the tape; the
 * faceplate answers "what just happened" and VIEW scrolls the whole
 * timeline. The creep line is the part no other tool does: it knows
 * what your build USUALLY takes, and says so when it quietly doubles.
 */
public class BlackboxDevice extends RackDevice {

    private final LcdDisplay lastLcd;
    private final LcdDisplay healthLcd;
    private final Led recLed;
    private final javax.swing.Timer recFade = new javax.swing.Timer(350, e -> recOff());
    private final Runnable recorderListener = this::onRecorderChange;

    public BlackboxDevice() {
        super("blackbox", "BLACKBOX", "FLIGHT RECORDER", new Color(255, 122, 36), 2);

        RackButton view = place(new RackButton("VIEW", RackStyle.QUERY), RackStyle.TRANSPORT_X, 52);
        recLed = place(new Led("REC", new Color(255, 80, 60)), 116, 58);

        lastLcd = place(new LcdDisplay(420, 1), 180, 34);
        lastLcd.getAccessibleContext().setAccessibleName("last event");
        healthLcd = place(new LcdDisplay(420, 1), 180, 66);
        healthLcd.getAccessibleContext().setAccessibleName("health");
        lastLcd.setText("RECORDING — RUN SOMETHING");
        healthLcd.setText("NO ERRORS ON TAPE");
        lastLcd.setToolTipText("the last completed run on the tape");
        healthLcd.setToolTipText("errors in the last 10 minutes, and any device running slower than its average");

        view.setToolTipText("Scroll the session timeline — every launch, exit, duration, and error");
        view.addActionListener(e -> showTimeline());

        addOutPort("out", "OUT", SignalType.DATA);

        recFade.setRepeats(false);
    }

    private void recOff() {
        recLed.setOn(false);
    }

    @Override
    protected void onAttached() {
        FlightRecorder.getDefault().addChangeListener(recorderListener);
        onEdt(this::refreshFaceplate); // a restored rack comes up on another thread
    }

    @Override
    public void dispose() {
        FlightRecorder.getDefault().removeChangeListener(recorderListener);
        recFade.stop();
        super.dispose();
    }

    private void onRecorderChange() {
        // broadcast the newest tape entry of any kind (launch, exit, error)
        // so the OUT jack is a live event source: wire it into MONITOR for a
        // running log, or into a notifier. last() only sees completed runs.
        List<Event> tape = FlightRecorder.getDefault().timeline();
        if (!tape.isEmpty()) {
            Event newest = tape.get(tape.size() - 1);
            String dur = newest.durationMs() >= 0
                    ? " " + (newest.durationMs() / 1000.0) + "s" : "";
            emit("out", org.nmox.studio.rack.model.Signal.data(
                    newest.device() + " " + newest.kind().name() + dur));
        }
        onEdt(() -> {
            recLed.setOn(true);
            recFade.restart();
            refreshFaceplate();
        });
    }

    /** What changed in {@code project} since {@code device} last went green at {@code since}, before its failure {@code failure}. */
    private record Changed(java.io.File project, String device, long since, Event failure, List<java.io.File> files) {

        boolean sameQuestion(Changed other) {
            return other != null && project.equals(other.project) && since == other.since && failure.equals(other.failure);
        }

        Changed readNow() {
            return new Changed(project, device, since, failure, org.nmox.studio.rack.engine.ChangedSince.scan(project, since));
        }
    }

    /** The disk is walked here, eight folders deep, and never by the window. */
    static final org.openide.util.RequestProcessor DISK = new org.openide.util.RequestProcessor("nmox-blackbox", 1);
    /** What the line is about, with the last answer. Written on the event thread. */
    private volatile Changed asked;
    /** One walk for however many changes came while the last was under way. */
    private final org.openide.util.RequestProcessor.Task read = DISK.create(() -> {
        Changed question = asked;
        if (question != null) {
            Changed answer = question.readNow();
            onEdt(() -> {
                if (question.sameQuestion(asked) && !answer.files().equals(asked.files())) {
                    asked = answer;
                    refreshHealth();
                }
            });
        }
    });

    /** The question, not answered yet, when {@code last} is a failure of a device that has been green. */
    private Changed changedSinceGreen(Event last) {
        if (last == null || last.kind() != Kind.EXIT_FAIL) {
            return null;
        }
        FlightRecorder.Stats s = FlightRecorder.getDefault().statistics().get(last.device());
        long since = s == null ? -1 : s.lastOkAt();
        return since > 0 ? new Changed(projectDir(), last.device(), since, last, List.of()) : null;
    }

    private void refreshFaceplate() {
        FlightRecorder rec = FlightRecorder.getDefault();
        Event last = rec.last();
        if (last != null) {
            String dur = last.durationMs() >= 0 ? "  " + (last.durationMs() / 1000.0) + "s" : "";
            boolean ok = last.kind() == Kind.EXIT_OK;
            boolean stopped = last.kind() == Kind.STOPPED;
            // a deliberate stop is neither green nor red (v2.84.0)
            lastLcd.setTextColor(ok || stopped ? RackStyle.LCD_TEXT : new Color(255, 90, 80));
            lastLcd.setText("LAST: " + last.device() + " "
                    + (ok ? "OK" : stopped ? "STOPPED" : last.text().toUpperCase(java.util.Locale.ROOT)) + dur);
        }
        refreshHealth();
        if (asked != null) {
            read.schedule(0); // after the question was written down: the worker reads it
        }
    }

    private void refreshHealth() {
        FlightRecorder rec = FlightRecorder.getDefault();
        Event last = rec.last();
        int errors = rec.errorsSince(System.currentTimeMillis() - 600_000).size();
        String creep = rec.slowCreep();
        // the senior-dev question, answered: what changed since green?
        Changed wanted = changedSinceGreen(last);
        if (wanted != null) {
            if (!wanted.sameQuestion(asked)) {
                asked = wanted; // until the disk has answered the line says what it says without it
            }
            int changed = asked.files().size();
            if (changed > 0) {
                healthLcd.setTextColor(RackStyle.LCD_AMBER);
                healthLcd.setText(changed + " FILE" + (changed == 1 ? "" : "S")
                        + " CHANGED SINCE LAST GREEN — VIEW LISTS THEM");
                return;
            }
        } else {
            asked = null;
        }
        if (creep != null) {
            FlightRecorder.Stats s = rec.statistics().get(creep);
            healthLcd.setTextColor(RackStyle.LCD_AMBER);
            healthLcd.setText(creep + " SLOWING: " + (s.lastMs() / 1000.0) + "s VS "
                    + (s.averageMs() / 1000.0) + "s AVG");
        } else if (errors > 0) {
            healthLcd.setTextColor(new Color(255, 90, 80));
            healthLcd.setText(errors + " ERROR" + (errors == 1 ? "" : "S") + " / 10 MIN — VIEW FOR THE TAPE");
        } else {
            healthLcd.setTextColor(RackStyle.LCD_TEXT);
            healthLcd.setText("NO ERRORS ON TAPE");
        }
    }

    /**
     * The timeline's Export, pressed in a window opened in {@code openedIn}:
     * the writing, or null when another project is open by now. The
     * tape would have gone into a project the window was never opened for.
     */
    org.openide.util.RequestProcessor.Task exportFrom(java.io.File openedIn,
            java.util.function.Consumer<java.io.File> wrote, java.util.function.Consumer<Exception> failed) {
        if (AskedIn.project(openedIn).left(projectDir(), () -> org.nmox.studio.rack.service.SpokenRefusal.say(
                getTitle() + ": nothing was exported, because this window was opened in "
                + PlainText.visible(openedIn.getName()) + " and another project is open now. "
                + "Press VIEW in the open one to export into it."))) {
            return null;
        }
        return DISK.post(() -> {
            try {
                java.io.File log = exportTape(openedIn);
                SwingUtilities.invokeLater(() -> wrote.accept(log));
            } catch (java.io.IOException | RuntimeException ex) {
                SwingUtilities.invokeLater(() -> failed.accept(ex));
            }
        });
    }

    /**
     * Writes the tape to {@code .nmox/flight-log.txt} of a project, whole or
     * not at all, and only inside it: a clone can hold a {@code .nmox} or a
     * {@code flight-log.txt} that is a link to a file somewhere else.
     */
    static java.io.File exportTape(java.io.File project) throws java.io.IOException {
        java.nio.file.Path dir = project.toPath().resolve(".nmox");
        java.nio.file.Path log = dir.resolve("flight-log.txt");
        for (java.nio.file.Path ours : List.of(dir, log)) {
            if (java.nio.file.Files.isSymbolicLink(ours)) {
                throw new java.io.IOException(PlainText.visible(ours.toString())
                        + " is a link, and the log is not written through one. Remove the link and export again.");
            }
        }
        java.nio.file.Files.createDirectories(dir);
        org.nmox.studio.core.util.AtomicFiles.writeString(log, FlightRecorder.getDefault().export());
        return log.toFile();
    }

    // ---- the timeline viewer ----

    private void showTimeline() {
        JDialog dialog = new JDialog((java.awt.Frame) SwingUtilities.getWindowAncestor(this),
                "BLACKBOX — session timeline", false);
        dialog.setLayout(new BorderLayout());

        DefaultTableModel model = new DefaultTableModel(
                new String[]{"TIME", "DEVICE", "EVENT", "DETAIL", "DURATION"}, 0) {
            @Override
            public boolean isCellEditable(int r, int c) {
                return false;
            }
        };
        JTable table = new JTable(model);
        table.getAccessibleContext().setAccessibleName("Flight recorder timeline");
        table.setFont(new java.awt.Font(java.awt.Font.MONOSPACED, java.awt.Font.PLAIN, 12));
        table.setRowHeight(22);
        // the flight table shows recorded COMMANDS from any project — plain text
        table.setDefaultRenderer(Object.class, org.nmox.studio.core.util.PlainTables.plain(
                new javax.swing.table.DefaultTableCellRenderer() {
            @Override
            public java.awt.Component getTableCellRendererComponent(JTable t, Object v,
                    boolean sel, boolean foc, int row, int col) {
                java.awt.Component c = super.getTableCellRendererComponent(t, v, sel, foc, row, col);
                String kind = String.valueOf(t.getValueAt(row, 2));
                if (!sel) {
                    c.setForeground(switch (kind) {
                        case "EXIT_OK" -> new Color(80, 200, 110);
                        case "EXIT_FAIL", "ERROR" -> new Color(230, 80, 70);
                        case "LAUNCH" -> new Color(110, 160, 230);
                        default -> t.getForeground();
                    });
                }
                return c;
            }
        }));

        JCheckBox errorsOnly = new JCheckBox("errors only");
        Runnable fill = () -> {
            model.setRowCount(0);
            SimpleDateFormat fmt = new SimpleDateFormat("HH:mm:ss");
            List<Event> events = FlightRecorder.getDefault().timeline();
            for (Event e : events) {
                if (errorsOnly.isSelected()
                        && e.kind() != Kind.ERROR && e.kind() != Kind.EXIT_FAIL) {
                    continue;
                }
                model.addRow(new Object[]{
                    fmt.format(new Date(e.at())), e.device(), e.kind().name(),
                    e.text(), e.durationMs() >= 0 ? (e.durationMs() / 1000.0) + "s" : ""});
            }
            if (model.getRowCount() > 0) {
                table.scrollRectToVisible(table.getCellRect(model.getRowCount() - 1, 0, true));
            }
        };
        errorsOnly.addActionListener(e -> fill.run());
        fill.run();

        JPanel south = new JPanel(new FlowLayout(FlowLayout.LEADING));
        south.add(errorsOnly);
        JButton refresh = new JButton("Refresh");
        refresh.addActionListener(e -> fill.run());
        south.add(refresh);
        JButton export = new JButton("Export to project");
        // this window stays open beside the rack: the project it was opened in is taken here
        java.io.File openedIn = projectDir();
        export.addActionListener(e -> {
            exportFrom(openedIn, log -> {
                south.add(new JLabel("wrote " + log.getName()));
                south.revalidate();
            }, ex -> org.openide.DialogDisplayer.getDefault().notify(new org.openide.NotifyDescriptor.Message(
                    org.nmox.studio.core.util.PlainDialogs.plain("Could not export the flight log: " + ex.getMessage(), "Message"),
                    org.openide.NotifyDescriptor.ERROR_MESSAGE)));
        });
        south.add(export);
        JPanel stats = new JPanel(new FlowLayout(FlowLayout.LEADING));
        for (Map.Entry<String, FlightRecorder.Stats> e
                : FlightRecorder.getDefault().statistics().entrySet()) {
            JLabel l = new JLabel(PlainText.plain(e.getKey() + " avg " + (e.getValue().averageMs() / 1000.0)
                    + "s · last " + (e.getValue().lastMs() / 1000.0) + "s"
                    + (e.getValue().creeping() ? " ▲" : "") + "   "));
            if (e.getValue().creeping()) {
                l.setForeground(new Color(230, 150, 40));
            }
            stats.add(l);
        }

        JPanel north = new JPanel(new BorderLayout());
        north.add(stats, BorderLayout.NORTH);
        Changed wanted = changedSinceGreen(FlightRecorder.getDefault().last());
        if (wanted != null) {
            DISK.post(() -> {
                Changed answer = wanted.readNow();
                SwingUtilities.invokeLater(() -> {
                    if (!answer.files().isEmpty()) {
                        north.add(blame(answer), BorderLayout.SOUTH);
                        north.revalidate();
                    }
                });
            });
        }
        dialog.add(north, BorderLayout.NORTH);
        dialog.add(new JScrollPane(table), BorderLayout.CENTER);
        dialog.add(south, BorderLayout.SOUTH);
        dialog.setSize(900, 560);
        dialog.setLocationRelativeTo(this);
        dialog.setVisible(true);
    }

    private static JPanel blame(Changed answer) {
        List<java.io.File> changed = answer.files();
        JPanel blame = new JPanel(new FlowLayout(FlowLayout.LEADING));
        JLabel head = new JLabel(PlainText.plain("Changed since " + answer.device() + " last went green: "));
        head.setForeground(new Color(230, 150, 40));
        blame.add(head);
        StringBuilder names = new StringBuilder();
        for (int i = 0; i < Math.min(6, changed.size()); i++) {
            if (i > 0) {
                names.append("  ·  ");
            }
            names.append(changed.get(i).getName());
        }
        if (changed.size() > 6) {
            names.append("  (+").append(changed.size() - 6).append(" more)");
        }
        JLabel list = new JLabel(PlainText.plain(names.toString()));
        list.setToolTipText("newest first, dependency directories skipped");
        blame.add(list);
        return blame;
    }
}
