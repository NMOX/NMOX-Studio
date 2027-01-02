package org.nmox.studio.rack.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.Transferable;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.ListCellRenderer;
import javax.swing.TransferHandler;
import org.nmox.studio.rack.devices.DeviceCatalog;
import org.nmox.studio.rack.devices.DeviceType;
import org.nmox.studio.rack.devices.UserDevices;
import org.nmox.studio.rack.model.Rack;
import org.nmox.studio.rack.ui.controls.RackStyle;

/**
 * The device shelf: every available device as a mini faceplate.
 * Drag one onto the rack to mount it (or double-click to add at the
 * bottom).
 */
@org.openide.util.NbBundle.Messages({
    "PalettePanel_header=DEVICE SHELF",
    "PalettePanel_searchTooltip=Filter devices by name or task",
    "PalettePanel_searchPlaceholder=Search devices…",
    "PalettePanel_listName=Device shelf",
    "PalettePanel_addFailed=Could not add {0}: {1}",
    "PalettePanel_hint=<html>Drag a device onto the rack &middot; Tab flips the rack &middot; drag or click jacks to patch cables</html>",
    "PalettePanel_entryTooltip=<html><b>{0}</b> — {1}<br><i>{2}</i><br>(drag onto the rack; right-click a racked device for the full recipe)</html>",
    "PalettePanel_entryHint=Press Enter to add it to the rack",
    "PalettePanel_sectionDescription=A group of devices",
    "PalettePanel_newDevice=New Device…",
    "PalettePanel_newDeviceTooltip=Writes a small device that works, and opens its file for you to change",
    "PalettePanel_notWritten=The device file was not written",
    "PalettePanel_remarks=About your device files",
    "PalettePanel_notOnShelf=Not on the shelf:",
    "PalettePanel_remarkHint=Press Enter to open the file"
})
public class PalettePanel extends JPanel {

    /** Where the drop-in folder is looked at again: a letter typed over the shelf does not wait for the disk. */
    static final org.openide.util.RequestProcessor READ_AGAIN = new org.openide.util.RequestProcessor("nmox-shelf", 1);

    /** How often the folder is looked at while the shelf is to be seen: a file that is saved is there within a second. */
    private static final int LOOK_MS = 1000;

    /** What the shelf holds, as last read. Event thread only. */
    private DeviceCatalog.Shelf shelf;
    private final Runnable refilter;
    private final JList<Object> list = new JList<>();
    /** One reading at a time: a look at a folder that does not answer is not queued behind itself. */
    private final org.openide.util.RequestProcessor.Task look = READ_AGAIN.create(this::readAgain);
    private final javax.swing.Timer looks = new javax.swing.Timer(LOOK_MS, e -> look.schedule(0));

    /** While somebody can see it, and not before: a hidden shelf reads nothing. */
    void seen(boolean showing) {
        if (showing && !looks.isRunning()) {
            look.schedule(0);
            looks.start();
        } else if (!showing) {
            looks.stop();
        }
    }

    private void readAgain() {
        DeviceCatalog.Shelf now = DeviceCatalog.shelf();
        java.awt.EventQueue.invokeLater(() -> {
            if (!now.remarks().equals(shelf.remarks()) || !words(now.entries()).equals(words(shelf.entries()))) {
                shelf = now;
                Object chosen = list.getSelectedValue();
                refilter.run();
                choose(chosen);
            }
        });
    }

    /** The row that was chosen, where it is still there: the device by its id, for a saved file is read anew. */
    private void choose(Object before) {
        for (int i = 0; before != null && i < list.getModel().getSize(); i++) {
            Object row = list.getModel().getElementAt(i);
            if (row.equals(before) || row instanceof DeviceCatalog.Entry now && before instanceof DeviceCatalog.Entry was && now.id().equals(was.id())) {
                list.setSelectedIndex(i);
                return;
            }
        }
    }

    /** What is shown of the entries: two readings that say the same leave the list, and what is selected in it, alone. */
    private static java.util.List<java.util.List<Object>> words(java.util.List<DeviceCatalog.Entry> entries) {
        return entries.stream().map(t -> java.util.Arrays.<Object>asList(t.id(), t.title(), t.description(), t.usage(), t.keywords(), t.category(), t.accent())).toList();
    }

    public PalettePanel(Rack rack) {
        super(new BorderLayout());
        setBackground(RackStyle.RACK_BG);

        JLabel header = new JLabel(Bundle.PalettePanel_header());
        header.setForeground(RackStyle.SILKSCREEN_DIM);
        header.setFont(RackStyle.LABEL_FONT);
        header.setBorder(BorderFactory.createEmptyBorder(8, 10, 4, 10));

        javax.swing.JTextField search = org.nmox.studio.core.util.TextDirection.followsReader(new javax.swing.JTextField());
        search.setToolTipText(Bundle.PalettePanel_searchTooltip());
        search.putClientProperty("JTextField.placeholderText", Bundle.PalettePanel_searchPlaceholder());
        search.setBackground(new java.awt.Color(34, 34, 38));
        search.setForeground(RackStyle.SILKSCREEN);
        search.setCaretColor(RackStyle.SILKSCREEN);
        search.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new java.awt.Color(10, 10, 12)),
                BorderFactory.createEmptyBorder(4, 8, 4, 8)));

        JPanel north = new JPanel(new BorderLayout());
        north.setBackground(RackStyle.RACK_BG);
        north.add(header, BorderLayout.NORTH);
        north.add(search, BorderLayout.SOUTH);
        north.setBorder(BorderFactory.createEmptyBorder(0, 6, 6, 6));
        add(north, BorderLayout.NORTH);

        DefaultListModel<Object> model = new DefaultListModel<>();
        shelf = DeviceCatalog.shelf();
        refilter = () -> {
            String query = search.getText().trim();
            model.clear();
            // first, for whoever has just saved a file looks for it here
            java.util.List<UserDevices.Remark> remarks = shelf.remarks().stream().filter(r -> query.isEmpty()
                    || org.nmox.studio.core.search.SearchTerms.matches(query, r.name(), r.reason())).toList();
            if (!remarks.isEmpty()) {
                model.addElement(Bundle.PalettePanel_remarks());
                remarks.forEach(model::addElement);
            }
            java.util.List<DeviceCatalog.Entry> catalog = shelf.entries();
            for (DeviceType.PaletteCategory category : DeviceType.PaletteCategory.values()) {
                java.util.List<DeviceCatalog.Entry> matches = new java.util.ArrayList<>();
                for (DeviceCatalog.Entry t : catalog) {
                    // Same matcher as Quick Search (v1.215.0), and the
                    // same vocabulary: typing "coverage" here shows
                    // VERITAS even though its shelf copy never says it.
                    if (t.category() == category
                            && (query.isEmpty()
                            || org.nmox.studio.core.search.SearchTerms.matches(query,
                                    t.title(), DeviceText.description(t), t.keywords(),
                                    // the reader's heading AND the English record:
                                    // a translation adds a way in, never removes one
                                    // (v2.133.0) — a German reader sent here by an
                                    // English doc still finds the group by its old name
                                    DeviceText.heading(category), category.label))) {
                        matches.add(t);
                    }
                }
                if (!matches.isEmpty()) {
                    model.addElement(DeviceText.heading(category));
                    matches.forEach(model::addElement);
                }
            }
        };
        refilter.run();
        Runnable typed = () -> {
            refilter.run();
            look.schedule(0);
        };
        addHierarchyListener(e -> {
            if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0) {
                seen(isShowing());
            }
        });
        search.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override
            public void insertUpdate(javax.swing.event.DocumentEvent e) {
                typed.run();
            }

            @Override
            public void removeUpdate(javax.swing.event.DocumentEvent e) {
                typed.run();
            }

            @Override
            public void changedUpdate(javax.swing.event.DocumentEvent e) {
                typed.run();
            }
        });
        list.setModel(model);
        list.getAccessibleContext().setAccessibleName(Bundle.PalettePanel_listName());
        list.setBackground(RackStyle.RACK_BG);
        list.setCellRenderer(new DeviceRenderer());
        // setDragEnabled throws HeadlessException by spec; headless JVMs
        // (unit tests) have nothing to drag anyway — double-click still adds
        if (!java.awt.GraphicsEnvironment.isHeadless()) {
            list.setDragEnabled(true);
        }
        list.setTransferHandler(new TransferHandler() {
            @Override
            public int getSourceActions(JComponent c) {
                return COPY;
            }

            @Override
            protected Transferable createTransferable(JComponent c) {
                return list.getSelectedValue() instanceof DeviceCatalog.Entry t
                        ? new StringSelection(t.id()) : null;
            }
        });
        list.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    take(rack, list.getSelectedValue());
                }
            }
        });
        // Enter and Space mount the selected device exactly as a double-click
        // does (3.4): the shelf was mouse-only — double-click or drag — so a
        // keyboard user could search for a device and never rack it. Space
        // replaces the list's own "add to selection", which a single-selection
        // shelf has no use for.
        var keys = list.getInputMap(JComponent.WHEN_FOCUSED);
        keys.put(javax.swing.KeyStroke.getKeyStroke("ENTER"), "mount-device");
        keys.put(javax.swing.KeyStroke.getKeyStroke("SPACE"), "mount-device");
        list.getActionMap().put("mount-device", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                take(rack, list.getSelectedValue());
            }
        });
        // Down from the search field lands in the results: typing then
        // arrowing is how a keyboard user picks from a filtered list
        search.getInputMap(JComponent.WHEN_FOCUSED).put(
                javax.swing.KeyStroke.getKeyStroke("DOWN"), "to-results");
        search.getActionMap().put("to-results", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                for (int i = 0; i < model.size(); i++) {
                    if (model.get(i) instanceof DeviceCatalog.Entry) {
                        list.setSelectedIndex(i);
                        list.ensureIndexIsVisible(i);
                        break;
                    }
                }
                list.requestFocusInWindow();
            }
        });
        search.getAccessibleContext().setAccessibleName(Bundle.PalettePanel_searchPlaceholder());

        JScrollPane scroll = new JScrollPane(list);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(RackStyle.RACK_BG);
        add(scroll, BorderLayout.CENTER);

        JLabel hint = new JLabel(Bundle.PalettePanel_hint());
        hint.setForeground(RackStyle.SILKSCREEN_DIM);
        hint.setFont(RackStyle.TINY_FONT);
        hint.setBorder(BorderFactory.createEmptyBorder(6, 0, 8, 0));
        javax.swing.JButton make = new javax.swing.JButton(Bundle.PalettePanel_newDevice());
        make.setToolTipText(Bundle.PalettePanel_newDeviceTooltip());
        make.addActionListener(e -> {
            make.setEnabled(false); // a folder that does not answer keeps it so, and a second press would make a second file
            READ_AGAIN.post(() -> {
                try {
                    makeDevice();
                } finally {
                    java.awt.EventQueue.invokeLater(() -> make.setEnabled(true));
                }
            });
        });
        JPanel south = new JPanel(new BorderLayout());
        south.setBackground(RackStyle.RACK_BG);
        south.setBorder(BorderFactory.createEmptyBorder(6, 10, 0, 10));
        south.add(make, BorderLayout.NORTH);
        south.add(hint, BorderLayout.CENTER);
        add(south, BorderLayout.SOUTH);
        setPreferredSize(new Dimension(228, 400));
    }

    private void makeDevice() {
        try {
            java.io.File file = org.nmox.studio.rack.devices.StarterDevice.write();
            readAgain();
            open(file);
        } catch (java.io.IOException refused) {
            java.awt.EventQueue.invokeLater(() -> org.openide.awt.NotificationDisplayer.getDefault().notify(
                    Bundle.PalettePanel_notWritten(), javax.swing.UIManager.getIcon("OptionPane.errorIcon"),
                    org.nmox.studio.core.util.PlainText.plain(String.valueOf(refused)), null));
        }
    }

    /** A device goes onto the rack; of a file there is something to say about, the file opens. */
    private static void take(Rack rack, Object value) {
        if (value instanceof UserDevices.Remark remark && remark.file() != null) {
            READ_AGAIN.post(() -> open(remark.file()));
        } else {
            mount(rack, value);
        }
    }

    private static void open(java.io.File file) {
        try {
            org.openide.filesystems.FileObject found = org.openide.filesystems.FileUtil.toFileObject(org.openide.filesystems.FileUtil.normalizeFile(file));
            org.openide.cookies.OpenCookie opens = found == null ? null
                    : org.openide.loaders.DataObject.find(found).getLookup().lookup(org.openide.cookies.OpenCookie.class);
            if (opens != null) {
                java.awt.EventQueue.invokeLater(opens::open);
            }
        } catch (java.io.IOException gone) { // deleted since: the next look takes its row away
            java.util.logging.Logger.getLogger(PalettePanel.class.getName()).log(java.util.logging.Level.INFO, "could not open " + file, gone);
        }
    }

    /**
     * Racks the shelf entry {@code value} at the bottom of the rack: the one
     * path double-click, Enter and Space take. A section header or nothing
     * selected mounts nothing. A third-party device's build() (or a stale
     * entry whose module was just uninstalled) can throw — one bad plugin
     * must not blow up the palette, matching the drop path's guard.
     *
     * @return whether a device was racked
     */
    static boolean mount(Rack rack, Object value) {
        if (!(value instanceof DeviceCatalog.Entry t)) {
            return false;
        }
        try {
            rack.addDevice(t.create());
            return true;
        } catch (Exception | LinkageError ex) {
            org.openide.awt.StatusDisplayer.getDefault().setStatusText(
                    org.nmox.studio.core.util.PlainStatus.text(
                            Bundle.PalettePanel_addFailed(t.title(), String.valueOf(ex))));
            return false;
        }
    }

    /**
     * What a screen reader hears for a shelf card: the device and its gloss
     * in the reader's language, as plain words. The card's tooltip is markup
     * for the eye, and Swing hands a component's tooltip to assistive
     * technology when it has no description of its own — which is how the
     * shelf used to read {@code <html><b>MAESTRO</b> — …} aloud.
     */
    static String accessibleName(DeviceCatalog.Entry t) {
        return t.title() + " — " + DeviceText.gloss(t);
    }

    private static final int CARD = 210;
    private static final int LINE = 13;

    private static final class DeviceRenderer extends JPanel implements ListCellRenderer<Object> {

        private DeviceCatalog.Entry type;
        private String headerText;
        private UserDevices.Remark remark;
        private java.util.List<String> lines = java.util.List.of();
        private boolean selected;

        @Override
        public Component getListCellRendererComponent(JList<? extends Object> list, Object value,
                int index, boolean isSelected, boolean cellHasFocus) {
            // a renderer is never in the component tree, so no orientation
            // sweep reaches it: it takes the list's, as Swing's own does
            setComponentOrientation(list.getComponentOrientation());
            this.remark = null;
            if (value instanceof UserDevices.Remark r) {
                this.remark = r;
                this.type = null;
                this.headerText = null;
                this.selected = isSelected;
                lines = new java.util.ArrayList<>(wrapped(getFontMetrics(RackStyle.TINY_FONT), r.reason(), CARD - 32));
                if (r.refused()) {
                    lines.addFirst(Bundle.PalettePanel_notOnShelf());
                }
                setPreferredSize(new Dimension(CARD, 32 + LINE * lines.size()));
                setToolTipText(org.nmox.studio.core.util.PlainText.plain(r.name() + ": " + r.reason()));
                getAccessibleContext().setAccessibleName(r.name() + " \u2014 " + (r.refused() ? Bundle.PalettePanel_notOnShelf() + " " : "") + r.reason());
                getAccessibleContext().setAccessibleDescription(r.file() == null ? null : Bundle.PalettePanel_remarkHint());
            } else if (value instanceof DeviceCatalog.Entry t) {
                this.type = t;
                this.headerText = null;
                this.selected = isSelected;
                setPreferredSize(new Dimension(CARD, 52));
                String firstRecipeLine = t.usage().split("\\n")[0];
                setToolTipText(Bundle.PalettePanel_entryTooltip(t.title(), DeviceText.description(t), firstRecipeLine));
                getAccessibleContext().setAccessibleName(accessibleName(t));
                getAccessibleContext().setAccessibleDescription(Bundle.PalettePanel_entryHint());
            } else {
                this.type = null;
                this.headerText = String.valueOf(value);
                this.selected = false;
                setPreferredSize(new Dimension(CARD, 24));
                setToolTipText(null);
                getAccessibleContext().setAccessibleName(headerText);
                getAccessibleContext().setAccessibleDescription(Bundle.PalettePanel_sectionDescription());
            }
            return this;
        }

        @Override
        protected void paintComponent(Graphics gr) {
            Graphics2D g = (Graphics2D) gr.create();
            RackStyle.antialias(g);
            int w = getWidth(), h = getHeight();
            // a card is text laid out by hand, so it mirrors by hand: the
            // accent edge and every line start at the reader's line start
            boolean ltr = getComponentOrientation().isLeftToRight();
            g.setColor(selected ? new Color(48, 50, 56) : RackStyle.RACK_BG);
            g.fillRect(0, 0, w, h);
            if (headerText != null) {
                // section header: etched divider + caps label
                g.setColor(RackStyle.SILKSCREEN_DIM);
                g.setFont(RackStyle.TINY_FONT);
                String text = headerText.toUpperCase(java.util.Locale.ROOT);
                int tw = g.getFontMetrics().stringWidth(text);
                g.drawString(text, lineStart(ltr, w, 10, tw), h - 8);
                g.setColor(new Color(255, 255, 255, 26));
                if (ltr) {
                    g.drawLine(16 + tw, h - 11, w - 12, h - 11);
                } else {
                    g.drawLine(12, h - 11, w - 16 - tw, h - 11);
                }
                g.dispose();
                return;
            }
            // mini faceplate card
            g.setColor(RackStyle.FACE_BOTTOM);
            g.fillRoundRect(6, 4, w - 12, h - 8, 8, 8);
            g.setColor(remark == null ? type.accent() : remark.refused() ? REFUSED : REMARKED);
            g.fillRoundRect(lineStart(ltr, w, 6, 5), 4, 5, h - 8, 4, 4);
            g.setColor(new Color(0, 0, 0, 120));
            g.drawRoundRect(6, 4, w - 12, h - 8, 8, 8);

            g.setFont(RackStyle.LABEL_FONT);
            g.setColor(RackStyle.SILKSCREEN);
            if (remark != null) {
                String name = fitTo(g.getFontMetrics(), remark.name(), w - 32);
                g.drawString(name, lineStart(ltr, w, 20, g.getFontMetrics().stringWidth(name)), 20);
                g.setFont(RackStyle.TINY_FONT);
                g.setColor(RackStyle.SILKSCREEN_DIM);
                for (int i = 0; i < lines.size(); i++) {
                    g.drawString(lines.get(i), lineStart(ltr, w, 20, g.getFontMetrics().stringWidth(lines.get(i))), 34 + LINE * i);
                }
                g.dispose();
                return;
            }
            g.drawString(type.title(), lineStart(ltr, w, 20, g.getFontMetrics().stringWidth(type.title())), 22);
            g.setFont(RackStyle.TINY_FONT);
            g.setColor(RackStyle.SILKSCREEN_DIM);
            // fit to the card, never hard-clip: a painted line that simply
            // stops leaves the reader unable to tell a short description
            // from a cut one. German runs ~40% longer than English here and
            // the first German shelf photograph read "…wenn alle Spuren bes".
            // The budget gate keeps our own glosses short; this keeps a
            // drop-in device's authored words honest too.
            String gloss = fitTo(g.getFontMetrics(), DeviceText.gloss(type), w - 32);
            g.drawString(gloss, lineStart(ltr, w, 20, g.getFontMetrics().stringWidth(gloss)), 38);
            g.dispose();
        }
    }

    /**
     * Where a run of {@code textWidth} pixels starts so that it sits
     * {@code inset} pixels in from the reader's line start.
     */
    static int lineStart(boolean leftToRight, int width, int inset, int textWidth) {
        return leftToRight ? inset : width - inset - textWidth;
    }

    private static final Color REFUSED = new Color(214, 92, 80);
    private static final Color REMARKED = new Color(222, 170, 74);
    /** A reason is a sentence or two. What a broken file's text adds to one is not shown without end. */
    private static final int MOST_LINES = 9;

    /** The words in lines that fit, the last one cut with an ellipsis where there are more. */
    static java.util.List<String> wrapped(java.awt.FontMetrics fm, String text, int room) {
        java.util.List<String> lines = new java.util.ArrayList<>();
        String line = "";
        for (String word : text.strip().split("\\s+")) {
            String longer = line.isEmpty() ? word : line + " " + word;
            if (line.isEmpty() || fm.stringWidth(longer) <= room) {
                line = longer;
            } else if (lines.size() == MOST_LINES - 1) {
                line = longer + "\u2026";
                break;
            } else {
                lines.add(fitTo(fm, line, room));
                line = word;
            }
        }
        lines.add(fitTo(fm, line, room));
        return lines;
    }

    /**
     * {@code text} if it fits in {@code room} pixels, else its head plus an
     * ellipsis that does fit — the v1.282.0 LCD rule, applied to the shelf.
     */
    static String fitTo(java.awt.FontMetrics fm, String text, int room) {
        if (fm.stringWidth(text) <= room) {
            return text;
        }
        String ellipsis = "\u2026";
        int budget = room - fm.stringWidth(ellipsis);
        if (budget <= 0) {
            return ellipsis;
        }
        // halved and not shortened letter by letter: a word may be as long as a file
        int fits = 0;
        int over = Math.min(text.length(), 4 * room) + 1;
        while (over - fits > 1) {
            int half = (fits + over) >>> 1;
            if (fm.stringWidth(text.substring(0, half)) <= budget) {
                fits = half;
            } else {
                over = half;
            }
        }
        // a cut between surrogates is not a character
        if (fits > 0 && Character.isHighSurrogate(text.charAt(fits - 1))) {
            fits--;
        }
        return text.substring(0, fits).stripTrailing() + ellipsis;
    }
}
