package org.nmox.studio.rack.options;

import java.awt.Component;
import java.awt.Container;
import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JList;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.netbeans.spi.options.OptionsPanelController;
import org.nmox.studio.core.util.FitLabel;
import org.openide.util.Lookup;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Options ▸ Trusted Folders (3.24.0), with a store, a disk and a lane of
 * the test's own: what is on the list, what OK does and what Cancel does.
 */
class TrustedFoldersOptionsPanelControllerTest {

    private static final File A = new File("/p/a");
    private static final File INSIDE_A = new File("/p/a/app");
    private static final File B = new File("/p/b");

    private final List<File> trusted = new ArrayList<>(List.of(A, INSIDE_A, B));
    private final List<File> gone = new ArrayList<>();
    private final List<Collection<File>> withdrawn = new ArrayList<>();
    private final List<Runnable> waiting = new ArrayList<>();
    private final List<Object> changes = new ArrayList<>();
    private TrustedFoldersOptionsPanelController page;

    private void open() throws Exception {
        onEdt(() -> {
            page = new TrustedFoldersOptionsPanelController();
            page.store = () -> List.copyOf(trusted);
            page.gone = gone::contains;
            page.withdraw = withdrawn::add;
            page.lane = waiting::add;
            page.addPropertyChangeListener(e -> {
                if (OptionsPanelController.PROP_CHANGED.equals(e.getPropertyName())) {
                    changes.add(e.getNewValue());
                }
            });
            page.getComponent(Lookup.EMPTY);
            page.update();
        });
    }

    /** The disk answers. */
    private void answered() throws Exception {
        List<Runnable> all = List.copyOf(waiting);
        waiting.clear();
        all.forEach(Runnable::run);
        onEdt(() -> { });
    }

    private static void onEdt(Runnable r) throws Exception {
        SwingUtilities.invokeAndWait(r);
    }

    private static <T> T find(Container in, Class<T> type, int which) {
        List<T> found = new ArrayList<>();
        collect(in, type, found);
        return found.get(which);
    }

    private static <T> void collect(Container in, Class<T> type, List<T> found) {
        for (Component c : in.getComponents()) {
            if (type.isInstance(c)) {
                found.add(type.cast(c));
            }
            if (c instanceof Container more) {
                collect(more, type, found);
            }
        }
    }

    private Container panel() {
        return (Container) page.getComponent(Lookup.EMPTY);
    }

    private JList<?> list() {
        return find(panel(), JList.class, 0);
    }

    private JButton withdraw() {
        return button("Withdraw Trust");
    }

    private JButton removeGone() {
        return button("Remove Folders That No Longer Exist");
    }

    /** By its words: a scroll bar has buttons too. */
    private JButton button(String words) {
        List<JButton> found = new ArrayList<>();
        collect(panel(), JButton.class, found);
        return found.stream().filter(b -> words.equals(b.getText())).findFirst().orElseThrow();
    }

    private String said() {
        return find(panel(), FitLabel.class, 0).getFull();
    }

    private List<Object> shown() {
        List<Object> out = new ArrayList<>();
        for (int i = 0; i < list().getModel().getSize(); i++) {
            out.add(list().getModel().getElementAt(i));
        }
        return out;
    }

    @Test
    @DisplayName("the list is filled when the store has answered, and says it is being read until then")
    void readOffTheEventThread() throws Exception {
        open();
        onEdt(() -> {
            assertThat(shown()).isEmpty();
            assertThat(said()).isEqualTo("Reading\u2026");
            assertThat(removeGone().isEnabled()).isFalse();
        });
        answered();
        onEdt(() -> {
            assertThat(shown()).containsExactly(A, INSIDE_A, B);
            assertThat(said()).isEqualTo("Folders on the list: 3.");
            assertThat(withdraw().isEnabled()).as("nothing is picked").isFalse();
            assertThat(removeGone().isEnabled()).isTrue();
            assertThat(page.isChanged()).isFalse();
        });
    }

    @Test
    @DisplayName("Withdraw takes the picked folder off the list and takes nothing back; OK does, once; the line says what is waiting")
    void withdrawIsDoneByOk() throws Exception {
        open();
        answered();
        onEdt(() -> {
            list().setSelectedIndex(2);
            withdraw().doClick();
            assertThat(shown()).containsExactly(A, INSIDE_A);
            assertThat(withdrawn).as("not yet").isEmpty();
            assertThat(said()).isEqualTo("Folders that lose their trust when you press OK or Apply: 1.");
            assertThat(page.isChanged()).isTrue();
            assertThat(changes.getLast()).as("the dialog hears it, or Apply stays grey").isEqualTo(true);
            assertThat(list().getSelectedIndex()).as("the keyboard stays in the list").isEqualTo(1);

            page.applyChanges();
            assertThat(withdrawn).containsExactly(List.of(B));
            assertThat(page.isChanged()).isFalse();
            assertThat(said()).isEqualTo("Folders on the list: 2.");
            page.applyChanges();
            assertThat(withdrawn).as("OK after Apply takes nothing more").hasSize(1);
        });
    }

    @Test
    @DisplayName("Cancel takes nothing back, and the next showing reads the store again")
    void cancel() throws Exception {
        open();
        answered();
        onEdt(() -> {
            list().setSelectedIndex(0);
            withdraw().doClick();
            page.cancel();
            assertThat(page.isChanged()).isFalse();
            page.update();
        });
        answered();
        onEdt(() -> {
            assertThat(shown()).containsExactly(A, INSIDE_A, B);
            page.applyChanges();
            assertThat(withdrawn).isEmpty();
        });
    }

    @Test
    @DisplayName("a folder inside another that stays on the list is said to stay trusted, by both names")
    void stillCovered() throws Exception {
        open();
        answered();
        onEdt(() -> {
            list().setSelectedIndex(1);
            withdraw().doClick();
            assertThat(said().replace("\u200E", "")).isEqualTo("Folders that lose their trust when you press OK or Apply: 1. "
                    + INSIDE_A.getPath() + " stays trusted, because it is inside " + A.getPath() + ", which is still trusted.");
            list().setSelectedIndex(0);
            withdraw().doClick();
            assertThat(said()).as("and not once that one goes too")
                    .isEqualTo("Folders that lose their trust when you press OK or Apply: 2.");
        });
    }

    @Test
    @DisplayName("Remove Folders That No Longer Exist asks the disk elsewhere, takes those off, and leaves the rest; with none it says so")
    void removeTheGone() throws Exception {
        open();
        answered();
        onEdt(() -> removeGone().doClick());
        onEdt(() -> assertThat(withdraw().isEnabled() || removeGone().isEnabled()).as("while the disk is asked").isFalse());
        answered();
        onEdt(() -> {
            assertThat(said()).isEqualTo("Every folder on the list exists, or is on a disk that is not connected.");
            assertThat(page.isChanged()).isFalse();
            gone.addAll(List.of(A, B));
            removeGone().doClick();
        });
        answered();
        onEdt(() -> {
            assertThat(shown()).containsExactly(INSIDE_A);
            assertThat(page.isChanged()).isTrue();
            page.applyChanges();
            assertThat(withdrawn).containsExactly(List.of(A, B));
        });
    }

    @Test
    @DisplayName("an answer that comes after the page was closed and shown again is not put on the list")
    void aLateAnswer() throws Exception {
        open();
        List<Runnable> first = List.copyOf(waiting);
        waiting.clear();
        trusted.remove(B);
        onEdt(() -> {
            page.cancel();
            page.update();
        });
        answered();
        trusted.add(new File("/p/late"));
        first.forEach(Runnable::run);
        onEdt(() -> assertThat(shown()).containsExactly(A, INSIDE_A));
    }

    @Test
    @DisplayName("with no folder trusted it says so, and there is nothing to press")
    void none() throws Exception {
        trusted.clear();
        open();
        answered();
        onEdt(() -> {
            assertThat(said()).isEqualTo("No folder is trusted.");
            assertThat(withdraw().isEnabled()).isFalse();
            assertThat(removeGone().isEnabled()).isFalse();
        });
    }

    @Test
    @DisplayName("a folder's name is text: one that looks like markup is shown as it is written")
    void aNameIsText() throws Exception {
        trusted.clear();
        trusted.add(new File("/p/<html><b>bold"));
        open();
        answered();
        onEdt(() -> {
            @SuppressWarnings({"unchecked", "rawtypes"})
            Component row = ((javax.swing.ListCellRenderer) list().getCellRenderer()).getListCellRendererComponent(
                    list(), list().getModel().getElementAt(0), 0, false, false);
            assertThat(((javax.swing.JLabel) row).getText()).contains("<html><b>bold");
            assertThat(((javax.swing.JLabel) row).getClientProperty("html")).as("no markup was made of it").isNull();
        });
    }
}
