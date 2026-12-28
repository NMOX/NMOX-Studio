package org.nmox.studio.rack.options;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.beans.PropertyChangeListener;
import java.beans.PropertyChangeSupport;
import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import org.netbeans.spi.options.OptionsPanelController;
import org.nmox.studio.core.util.FitLabel;
import org.nmox.studio.core.util.PlainText;
import org.nmox.studio.core.util.TextDirection;
import org.nmox.studio.rack.service.TrustWithdrawal;
import org.nmox.studio.rack.service.WorkspaceTrust;
import org.openide.util.HelpCtx;
import org.openide.util.Lookup;
import org.openide.util.NbBundle;
import org.openide.util.RequestProcessor;

/**
 * Options ▸ NMOX Studio ▸ Trusted Folders (3.24.0): every folder the person
 * said yes to, and the way to take a yes back.
 *
 * <p>It is a page of the Options dialog and keeps its contract: Withdraw
 * takes a folder off the list shown, OK or Apply makes it so, Cancel
 * forgets it. The line under the list says how many are waiting for that,
 * and what taking one back does not change: a folder inside another that is
 * still trusted stays trusted.
 *
 * <p>The store and the disk are read on a lane of their own, and the list
 * is filled when they have answered.
 */
@OptionsPanelController.SubRegistration(
        location = "NmoxStudio",
        displayName = "#TrustedFolders_DisplayName",
        keywords = "#TrustedFolders_Keywords",
        keywordsCategory = "NmoxStudio/TrustedFolders",
        position = 150
)
@NbBundle.Messages({
    "TrustedFolders_DisplayName=Trusted Folders",
    "TrustedFolders_Keywords=trust trusted folder folders workspace withdraw revoke remove permission security safe",
    "TrustedFolders_label=Folders whose tools may start:",
    "TrustedFolders_note=<html><body style='width: 420px'>A trusted folder, and everything in it, may start its own tools. When you take trust back, the programs NMOX Studio started there are stopped, and you are asked again before anything starts. Containers, and programs that go on by themselves in the background, are not stopped.</body></html>",
    "TrustedFolders_withdraw=Withdraw Trust",
    "TrustedFolders_removeGone=Remove Folders That No Longer Exist",
    "TrustedFolders_reading=Reading\u2026",
    "TrustedFolders_none=No folder is trusted.",
    "# {0} = how many folders are on the list",
    "TrustedFolders_count=Folders on the list: {0}.",
    "# {0} = how many folders were taken off the list and are still trusted until OK or Apply is pressed",
    "TrustedFolders_pending=Folders that lose their trust when you press OK or Apply: {0}.",
    "# {0} = a folder's path, {1} = the path of a trusted folder that holds it",
    "TrustedFolders_covered={0} stays trusted, because it is inside {1}, which is still trusted.",
    "TrustedFolders_noneGone=Every folder on the list exists, or is on a disk that is not connected."
})
public class TrustedFoldersOptionsPanelController extends OptionsPanelController {

    private static final RequestProcessor LANE = new RequestProcessor("Trusted folders", 1);

    /** The folders trusted now. Tests replace these four. */
    Supplier<List<File>> store = WorkspaceTrust::trustedFolders;
    Predicate<File> gone = TrustWithdrawal::isGone;
    Consumer<Collection<File>> withdraw = TrustWithdrawal::withdraw;
    Consumer<Runnable> lane = LANE::post;

    private final PropertyChangeSupport pcs = new PropertyChangeSupport(this);
    private final DefaultListModel<File> shown = new DefaultListModel<>();
    /** Taken off the list and not yet applied. */
    private final Set<File> pending = new LinkedHashSet<>();
    private JPanel panel;
    private JList<File> list;
    private JButton withdrawButton;
    private JButton goneButton;
    private FitLabel said;
    /** Moves with every reading: an answer to an older one is not shown. */
    private int reading;

    @Override
    public void update() {
        getPanel();
        pending.clear();
        shown.clear();
        enable(false);
        say(Bundle.TrustedFolders_reading());
        int mine = ++reading;
        lane.accept(() -> {
            List<File> folders = store.get();
            java.awt.EventQueue.invokeLater(() -> {
                if (mine == reading) {
                    shown.addAll(folders);
                    enable(true);
                    sayCount();
                    changed();
                }
            });
        });
        changed();
    }

    /** What Withdraw does: the picked folders leave the list, and are waiting. */
    private void withdrawPicked() {
        take(list.getSelectedValuesList());
        sayCount();
    }

    private void take(List<File> folders) {
        int at = list.getMinSelectionIndex();
        pending.addAll(folders);
        Set<File> off = new java.util.HashSet<>(folders);
        List<File> left = new ArrayList<>();
        for (int i = 0; i < shown.size(); i++) {
            if (!off.contains(shown.get(i))) {
                left.add(shown.get(i));
            }
        }
        shown.clear();
        shown.addAll(left);
        if (at >= 0 && !shown.isEmpty()) {
            list.setSelectedIndex(Math.min(at, shown.size() - 1)); // the keyboard stays where it was
        }
        changed();
    }

    /** Whether a folder is gone is the disk's to say, so it is asked off the event thread. */
    private void removeGone() {
        List<File> asked = java.util.Collections.list(shown.elements());
        enable(false);
        say(Bundle.TrustedFolders_reading());
        int mine = ++reading;
        lane.accept(() -> {
            List<File> missing = asked.stream().filter(gone).toList();
            java.awt.EventQueue.invokeLater(() -> {
                if (mine != reading) {
                    return;
                }
                enable(true);
                take(missing);
                if (missing.isEmpty()) {
                    say(Bundle.TrustedFolders_noneGone());
                } else {
                    sayCount();
                }
            });
        });
    }

    private void enable(boolean on) {
        list.setEnabled(on);
        goneButton.setEnabled(on && !shown.isEmpty());
        withdrawButton.setEnabled(on && !list.isSelectionEmpty());
    }

    private void sayCount() {
        goneButton.setEnabled(!shown.isEmpty());
        if (pending.isEmpty()) {
            say(shown.isEmpty() ? Bundle.TrustedFolders_none() : Bundle.TrustedFolders_count(String.valueOf(shown.size())));
            return;
        }
        String waiting = Bundle.TrustedFolders_pending(String.valueOf(pending.size()));
        for (File off : pending) {
            for (int i = 0; i < shown.size(); i++) {
                if (off.toPath().startsWith(shown.get(i).toPath())) {
                    say(waiting + " " + Bundle.TrustedFolders_covered(path(off), path(shown.get(i))));
                    return;
                }
            }
        }
        say(waiting);
    }

    private static String path(File folder) {
        // the mark keeps a leading slash in front of its path in a right-to-left sentence
        return "\u200E" + PlainText.visible(folder.getPath());
    }

    private void say(String text) {
        said.setFull(text);
    }

    private void changed() {
        pcs.firePropertyChange(OptionsPanelController.PROP_CHANGED, null, isChanged());
    }

    @Override
    public void applyChanges() {
        if (pending.isEmpty()) {
            return;
        }
        withdraw.accept(List.copyOf(pending));
        pending.clear();
        sayCount();
        changed();
    }

    /** Nothing was taken back: the list is read again when the page is next shown. */
    @Override
    public void cancel() {
        reading++;
        pending.clear();
        shown.clear();
    }

    @Override
    public boolean isValid() {
        return true;
    }

    @Override
    public boolean isChanged() {
        return !pending.isEmpty();
    }

    @Override
    public JComponent getComponent(Lookup masterLookup) {
        return getPanel();
    }

    private JPanel getPanel() {
        if (panel != null) {
            return panel;
        }
        list = TextDirection.keepLeftToRight(new JList<>(shown));
        list.setVisibleRowCount(12);
        list.setCellRenderer(new javax.swing.DefaultListCellRenderer() {
            @Override
            public java.awt.Component getListCellRendererComponent(JList<?> of, Object value, int index,
                    boolean selected, boolean focused) {
                return super.getListCellRendererComponent(of, PlainText.plain(path((File) value)), index, selected,
                        focused);
            }
        });
        list.addListSelectionListener(e -> withdrawButton.setEnabled(list.isEnabled() && !list.isSelectionEmpty()));
        JLabel label = new JLabel(Bundle.TrustedFolders_label());
        label.setLabelFor(list);
        withdrawButton = new JButton(Bundle.TrustedFolders_withdraw());
        withdrawButton.setEnabled(false);
        withdrawButton.addActionListener(e -> withdrawPicked());
        goneButton = new JButton(Bundle.TrustedFolders_removeGone());
        goneButton.setEnabled(false);
        goneButton.addActionListener(e -> removeGone());
        said = new FitLabel(FitLabel.Cut.END, 460, true);
        said.setFull(" ");

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        buttons.add(withdrawButton);
        buttons.add(javax.swing.Box.createHorizontalStrut(8));
        buttons.add(goneButton);
        JPanel head = new JPanel(new BorderLayout(0, 8));
        head.add(new JLabel(Bundle.TrustedFolders_note()), BorderLayout.NORTH);
        head.add(label, BorderLayout.SOUTH);
        JPanel foot = new JPanel(new BorderLayout(0, 8));
        foot.add(said, BorderLayout.NORTH);
        foot.add(buttons, BorderLayout.SOUTH);
        panel = new JPanel(new BorderLayout(0, 6));
        panel.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        panel.add(head, BorderLayout.NORTH);
        panel.add(new JScrollPane(list), BorderLayout.CENTER);
        panel.add(foot, BorderLayout.SOUTH);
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
