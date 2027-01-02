package org.nmox.studio.rack.ui;

import java.awt.Component;
import java.awt.Container;
import java.awt.event.ActionEvent;
import javax.accessibility.Accessible;
import javax.accessibility.AccessibleContext;
import javax.swing.JComponent;
import javax.swing.JList;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.rack.devices.DeviceCatalog;
import org.nmox.studio.rack.model.Rack;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The device shelf without a mouse or a screen (3.4). Mounting was a
 * double-click or a drag, so a keyboard user could search for a device and
 * never rack it; and a screen reader heard each card's tooltip, which is
 * markup ({@code <html><b>MAESTRO</b> — …}), while section headers said
 * nothing at all. Enter and Space now mount exactly as a double-click does,
 * and every row reads as plain words.
 */
class ShelfKeyboardTest {

    private Rack rack;
    private PalettePanel shelf;
    private JList<?> list;

    @BeforeEach
    void setUp() throws Exception {
        rack = new Rack();
        SwingUtilities.invokeAndWait(() -> shelf = new PalettePanel(rack));
        list = find(shelf, JList.class);
        assertThat(list).as("the shelf's list").isNotNull();
    }

    @AfterEach
    void tearDown() {
        rack.shutdown();
    }

    private int firstIndex(boolean entry) {
        for (int i = 0; i < list.getModel().getSize(); i++) {
            if ((list.getModel().getElementAt(i) instanceof DeviceCatalog.Entry) == entry) {
                return i;
            }
        }
        throw new AssertionError("no " + (entry ? "entry" : "header") + " on the shelf");
    }

    private void press(JComponent c, String key) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Object name = c.getInputMap(JComponent.WHEN_FOCUSED).get(KeyStroke.getKeyStroke(key));
            assertThat(name).as(key + " is bound").isNotNull();
            c.getActionMap().get(name).actionPerformed(new ActionEvent(c, ActionEvent.ACTION_PERFORMED, key));
        });
    }

    @Test
    @DisplayName("Enter on a selected card mounts that device at the bottom of the rack")
    void enterMounts() throws Exception {
        int i = firstIndex(true);
        DeviceCatalog.Entry entry = (DeviceCatalog.Entry) list.getModel().getElementAt(i);
        SwingUtilities.invokeAndWait(() -> list.setSelectedIndex(i));

        press(list, "ENTER");

        assertThat(rack.getDevices()).hasSize(1);
        assertThat(rack.getDevices().get(0).getTypeId()).isEqualTo(entry.id());
    }

    @Test
    @DisplayName("Space mounts too — the shelf is single-selection, so Space has nothing else to do")
    void spaceMounts() throws Exception {
        int i = firstIndex(true);
        SwingUtilities.invokeAndWait(() -> list.setSelectedIndex(i));
        press(list, "SPACE");
        assertThat(rack.getDevices()).hasSize(1);
    }

    @Test
    @DisplayName("Enter on a section header mounts nothing")
    void headerMountsNothing() throws Exception {
        int i = firstIndex(false);
        SwingUtilities.invokeAndWait(() -> list.setSelectedIndex(i));
        press(list, "ENTER");
        assertThat(rack.getDevices()).isEmpty();
    }

    @Test
    @DisplayName("a card reads as the device and its gloss, in plain words — never the tooltip's markup")
    void cardsReadPlain() {
        AccessibleContext shelfAc = list.getAccessibleContext();
        int i = firstIndex(true);
        DeviceCatalog.Entry entry = (DeviceCatalog.Entry) list.getModel().getElementAt(i);
        AccessibleContext card = ((Accessible) shelfAc.getAccessibleChild(i)).getAccessibleContext();

        assertThat(card.getAccessibleName()).isEqualTo(entry.title() + " — " + DeviceText.gloss(entry));
        assertThat(card.getAccessibleDescription()).isNotBlank().doesNotContain("<");
        assertThat(card.getAccessibleName()).doesNotContain("<");
    }

    @Test
    @DisplayName("every row is named — cards and section headers alike")
    void everyRowIsNamed() {
        AccessibleContext shelfAc = list.getAccessibleContext();
        int rows = list.getModel().getSize();
        assertThat(rows).isPositive();
        for (int i = 0; i < rows; i++) {
            AccessibleContext row = ((Accessible) shelfAc.getAccessibleChild(i)).getAccessibleContext();
            assertThat(row.getAccessibleName()).as("row " + i).isNotBlank().doesNotContain("<html");
            assertThat(row.getAccessibleDescription()).as("row " + i).isNotBlank().doesNotContain("<html");
        }
        int header = firstIndex(false);
        assertThat(((Accessible) shelfAc.getAccessibleChild(header)).getAccessibleContext().getAccessibleName())
                .isEqualTo(String.valueOf(list.getModel().getElementAt(header)));
    }

    @Test
    @DisplayName("Down in the search field lands on the first matching card")
    void downFromSearchSelectsTheFirstCard() throws Exception {
        JTextField search = find(shelf, JTextField.class);
        assertThat(search.getAccessibleContext().getAccessibleName()).isNotBlank();
        press(search, "DOWN");
        assertThat(list.getSelectedIndex()).isEqualTo(firstIndex(true));
    }

    @SuppressWarnings("unchecked")
    static <T extends Component> T find(Container root, Class<T> type) {
        for (Component c : root.getComponents()) {
            if (type.isInstance(c)) {
                return (T) c;
            }
            if (c instanceof Container k) {
                T hit = find(k, type);
                if (hit != null) {
                    return hit;
                }
            }
        }
        return null;
    }

    @Test
    @DisplayName("a letter typed over the shelf does not wait for the drop-in folder, and a device put there meanwhile shows up")
    void typingReadsElsewhere(@org.junit.jupiter.api.io.TempDir java.nio.file.Path home) throws Exception {
        String before = System.getProperty("user.home");
        System.setProperty("user.home", home.toString());
        org.nmox.studio.rack.devices.UserDevices.invalidate();
        java.util.concurrent.CountDownLatch disk = new java.util.concurrent.CountDownLatch(1);
        try {
            javax.swing.JList<?>[] list = new javax.swing.JList<?>[1];
            javax.swing.JTextField[] search = new javax.swing.JTextField[1];
            javax.swing.SwingUtilities.invokeAndWait(() -> {
                PalettePanel shelf = new PalettePanel(new org.nmox.studio.rack.model.Rack());
                list[0] = (javax.swing.JList<?>) part(shelf, javax.swing.JList.class);
                search[0] = (javax.swing.JTextField) part(shelf, javax.swing.JTextField.class);
            });
            java.nio.file.Path own = java.nio.file.Files.createDirectories(home.resolve(".nmox/devices.d")).resolve("zzz.json");
            java.nio.file.Files.writeString(own, "{\"id\":\"com.example.zzzebra\",\"title\":\"ZZZEBRA\",\"tagline\":\"t\",\"category\":\"AUTOMATE\","
                    + "\"usage\":\"GO runs the command and lights FAIL when the exit code is not zero.\\nPatch DONE onward to chain another device after this one.\","
                    + "\"buttons\":[{\"label\":\"GO\",\"role\":\"GO\",\"command\":[\"npm\"]}]}");
            org.nmox.studio.rack.devices.UserDevices.invalidate();
            PalettePanel.READ_AGAIN.post(() -> {
                try {
                    disk.await(20, java.util.concurrent.TimeUnit.SECONDS);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
            });
            javax.swing.SwingUtilities.invokeAndWait(() -> search[0].setText("zzzebra"));
            javax.swing.SwingUtilities.invokeAndWait(() -> assertThat(list[0].getModel().getSize()).as("the disk has not answered").isZero());
            disk.countDown();
            PalettePanel.READ_AGAIN.post(() -> { }).waitFinished();
            javax.swing.SwingUtilities.invokeAndWait(() -> assertThat(list[0].getModel().getSize()).as("its group and itself").isEqualTo(2));
        } finally {
            disk.countDown();
            System.setProperty("user.home", before);
            org.nmox.studio.rack.devices.UserDevices.invalidate();
        }
    }

    /**
     * Until 3.24.32 the folder was read when the shelf was made and when a
     * letter was typed over it, and a file that was refused was in the log.
     */
    private static boolean ofFile(Object row) {
        return row instanceof org.nmox.studio.rack.devices.UserDevices.Remark r && r.file() != null;
    }

    @Test
    @DisplayName("a file that is saved while the shelf is seen is there without a letter typed; a broken one says why, and goes when it is mended")
    void savedIsSeen(@org.junit.jupiter.api.io.TempDir java.nio.file.Path home) throws Exception {
        String before = System.getProperty("user.home");
        System.setProperty("user.home", home.toString());
        org.nmox.studio.rack.devices.UserDevices.invalidate();
        PalettePanel[] shelf = new PalettePanel[1];
        try {
            SwingUtilities.invokeAndWait(() -> shelf[0] = new PalettePanel(rack));
            JList<?> cards = find(shelf[0], JList.class);
            java.nio.file.Path own = java.nio.file.Files.createDirectories(home.resolve(".nmox/devices.d")).resolve("zzz.json");
            String whole = "{\"id\":\"com.example.zzzebra\",\"title\":\"ZZZEBRA\",\"tagline\":\"t\",\"category\":\"AUTOMATE\","
                    + "\"usage\":\"GO runs the command and lights FAIL when the exit code is not zero.\\nPatch DONE onward to chain another device after this one.\","
                    + "\"buttons\":[{\"label\":\"GO\",\"role\":\"GO\",\"command\":[\"npm\"]}]}";
            java.nio.file.Files.writeString(own, whole.replace("\"npm\"", "\"npm\",\"{{target}}\""));
            SwingUtilities.invokeAndWait(() -> shelf[0].seen(true));
            await(() -> rows(cards).stream().anyMatch(ShelfKeyboardTest::ofFile));
            assertThat(rows(cards).get(0)).as("its heading comes first").isEqualTo(Bundle.PalettePanel_remarks());
            SwingUtilities.invokeAndWait(() -> {
                javax.swing.ListCellRenderer<Object> renderer = (javax.swing.ListCellRenderer<Object>) cards.getCellRenderer();
                Object broken = rows(cards).stream().filter(ShelfKeyboardTest::ofFile).findFirst().orElseThrow();
                java.awt.Component row = renderer.getListCellRendererComponent((JList<Object>) cards, broken, 1, false, false);
                assertThat(row.getAccessibleContext().getAccessibleName()).contains("zzz.json").contains("Not on the shelf").contains("which no knob declares");
                assertThat(row.getAccessibleContext().getAccessibleDescription()).contains("Enter");
                assertThat(row.getPreferredSize().height).as("the whole reason has room").isGreaterThan(52);
            });
            java.nio.file.Files.writeString(own, whole);
            await(() -> rows(cards).stream().anyMatch(r -> r instanceof DeviceCatalog.Entry e && e.title().equals("ZZZEBRA")));
            SwingUtilities.invokeAndWait(() -> cards.setSelectedValue(rows(cards).stream().filter(r -> r instanceof DeviceCatalog.Entry e && e.title().equals("ZZZEBRA"))
                    .findFirst().orElseThrow(), false));
            java.nio.file.Files.writeString(own, whole.replace("ZZZEBRA\",\"tagline\":\"t", "ZZZEBRA\",\"tagline\":\"another line"));
            await(() -> rows(cards).stream().anyMatch(r -> r instanceof DeviceCatalog.Entry e && e.description().equals("another line")));
            SwingUtilities.invokeAndWait(() -> assertThat(cards.getSelectedValue()).as("what was chosen is chosen still")
                    .isInstanceOfSatisfying(DeviceCatalog.Entry.class, e -> assertThat(e.description()).isEqualTo("another line")));
            assertThat(rows(cards)).noneMatch(ShelfKeyboardTest::ofFile);
        } finally {
            SwingUtilities.invokeAndWait(() -> shelf[0].seen(false));
            PalettePanel.READ_AGAIN.post(() -> { }).waitFinished();
            System.setProperty("user.home", before);
            org.nmox.studio.rack.devices.UserDevices.invalidate();
        }
    }

    @Test
    @DisplayName("a reason is broken into lines that fit, and a very long one ends in an ellipsis")
    void wrapped() {
        java.awt.FontMetrics fm = new java.awt.image.BufferedImage(1, 1, java.awt.image.BufferedImage.TYPE_INT_RGB).getGraphics().getFontMetrics();
        java.util.List<String> lines = PalettePanel.wrapped(fm, "button GO refers to a knob that is declared nowhere in the file", 120);
        assertThat(String.join(" ", lines)).isEqualTo("button GO refers to a knob that is declared nowhere in the file");
        assertThat(lines).hasSizeGreaterThan(2).allSatisfy(l -> assertThat(fm.stringWidth(l)).isLessThanOrEqualTo(120));
        java.util.List<String> endless = PalettePanel.wrapped(fm, "word ".repeat(4000), 120);
        assertThat(endless).hasSize(9);
        assertThat(endless.get(8)).endsWith("\u2026");
        // cut by halves: the longest head that fits, and never half a character. Ten pixels for
        // each character, because the font of a Linux without one for it draws a rocket with no width
        java.awt.FontMetrics tens = new java.awt.FontMetrics(fm.getFont()) {
            @Override
            public int stringWidth(String s) {
                return 10 * s.codePointCount(0, s.length());
            }
        };
        for (String text : new String[]{"w".repeat(4000), "il".repeat(3000), "\ud83d\ude80".repeat(500)}) {
            String cut = PalettePanel.fitTo(tens, text, 120);
            String head = cut.substring(0, cut.length() - 1);
            assertThat(tens.stringWidth(cut)).isLessThanOrEqualTo(120);
            assertThat(text).startsWith(head);
            assertThat(tens.stringWidth(text.substring(0, text.offsetByCodePoints(head.length(), 1)) + "\u2026")).as("one more would not fit").isGreaterThan(120);
            assertThat(Character.isHighSurrogate(head.charAt(head.length() - 1))).isFalse();
        }
        java.util.concurrent.atomic.AtomicLong measured = new java.util.concurrent.atomic.AtomicLong();
        PalettePanel.fitTo(new java.awt.FontMetrics(fm.getFont()) {
            @Override
            public int stringWidth(String s) {
                measured.addAndGet(s.length());
                return fm.stringWidth(s);
            }
        }, "w".repeat(1_000_000), 120);
        assertThat(measured.get()).as("letters measured for a word of a million").isLessThan(1_100_000);
        assertThat(PalettePanel.wrapped(fm, "w".repeat(4000), 120)).singleElement().satisfies(l -> assertThat(l).endsWith("\u2026"));
    }

    @Test
    @DisplayName("New Device… is not pressed twice while the folder does not answer")
    void newDeviceWaits(@org.junit.jupiter.api.io.TempDir java.nio.file.Path home) throws Exception {
        String before = System.getProperty("user.home");
        System.setProperty("user.home", home.toString());
        org.nmox.studio.rack.devices.UserDevices.invalidate();
        java.util.concurrent.CountDownLatch disk = new java.util.concurrent.CountDownLatch(1);
        try {
            javax.swing.JButton make = buttons(shelf).filter(b -> Bundle.PalettePanel_newDevice().equals(b.getText())).findFirst().orElseThrow();
            PalettePanel.READ_AGAIN.post(() -> {
                try {
                    disk.await(20, java.util.concurrent.TimeUnit.SECONDS);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
            });
            SwingUtilities.invokeAndWait(make::doClick);
            SwingUtilities.invokeAndWait(() -> assertThat(make.isEnabled()).isFalse());
            disk.countDown();
            await(make::isEnabled);
            assertThat(home.resolve(".nmox/devices.d/my-device.json")).exists();
            await(() -> editing("my-device.json"));
        } finally {
            // the active editor is the "current file" of whichever test comes next, and without a
            // window system it is never counted as opened, so that closing it does nothing
            SwingUtilities.invokeAndWait(() -> new org.openide.windows.TopComponent().requestActive());
            disk.countDown();
            PalettePanel.READ_AGAIN.post(() -> { }).waitFinished();
            System.setProperty("user.home", before);
            org.nmox.studio.rack.devices.UserDevices.invalidate();
        }
    }

    private static boolean editing(String name) {
        org.openide.windows.TopComponent active = org.openide.windows.TopComponent.getRegistry().getActivated();
        org.openide.loaders.DataObject of = active == null ? null : active.getLookup().lookup(org.openide.loaders.DataObject.class);
        return of != null && of.getPrimaryFile().getNameExt().equals(name);
    }

    private static java.util.stream.Stream<javax.swing.JButton> buttons(java.awt.Container in) {
        return java.util.Arrays.stream(in.getComponents()).flatMap(c -> c instanceof javax.swing.JButton b ? java.util.stream.Stream.of(b)
                : c instanceof java.awt.Container inner ? buttons(inner) : java.util.stream.Stream.empty());
    }

    private static java.util.List<Object> rows(JList<?> list) {
        java.util.List<Object> rows = new java.util.ArrayList<>();
        for (int i = 0; i < list.getModel().getSize(); i++) {
            rows.add(list.getModel().getElementAt(i));
        }
        return rows;
    }

    private static void await(java.util.concurrent.Callable<Boolean> there) throws Exception {
        long until = System.nanoTime() + 20_000_000_000L;
        boolean[] is = new boolean[1];
        while (!is[0]) {
            assertThat(System.nanoTime()).as("within twenty seconds").isLessThan(until);
            SwingUtilities.invokeAndWait(() -> {
                try {
                    is[0] = there.call();
                } catch (Exception ex) {
                    throw new IllegalStateException(ex);
                }
            });
        }
    }

    private static java.awt.Component part(java.awt.Container in, Class<?> type) {
        for (java.awt.Component c : in.getComponents()) {
            java.awt.Component found = type.isInstance(c) ? c : c instanceof java.awt.Container inner ? part(inner, type) : null;
            if (found != null) {
                return found;
            }
        }
        return null;
    }
}
