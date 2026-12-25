package org.nmox.studio.apiclient.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.io.File;
import java.util.List;
import java.util.Objects;
import javax.swing.AbstractAction;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JCheckBox;
import javax.swing.JList;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import org.nmox.studio.apiclient.api.CookieJar;
import org.nmox.studio.core.util.Clocks;
import org.nmox.studio.core.util.PlainTables;
import org.nmox.studio.core.util.Popups;
import org.openide.util.NbBundle.Messages;
import org.openide.util.NbPreferences;

/**
 * The cookies this project's servers have set, by name and host. A value is
 * not shown: a session cookie is a credential, and this list is what a
 * screenshot of the window would have in it. All of it on the EDT.
 */
@Messages({
    "CookiePanel_a11y=Cookies this project’s servers have set",
    "CookiePanel_keep=Keep and send cookies",
    "CookiePanel_tip=Cookies are held in memory until you open another project or quit. A request with a Cookie header of its own sends that instead.",
    "# {0} - the date and time",
    "CookiePanel_until=until {0}",
    "CookiePanel_delete=Delete Cookie",
    "CookiePanel_clear=Clear Cookies"
})
final class CookiePanel extends JPanel {

    private static final String KEEP = "keepCookies";

    private CookieJar jar = new CookieJar();
    private File project;
    private final DefaultListModel<CookieJar.Shown> model = new DefaultListModel<>();
    final JList<CookieJar.Shown> list = new JList<>(model);
    final JCheckBox keep = new JCheckBox(Bundle.CookiePanel_keep(),
            NbPreferences.forModule(CookiePanel.class).getBoolean(KEEP, true));

    CookiePanel() {
        super(new BorderLayout());
        keep.setToolTipText(Bundle.CookiePanel_tip());
        keep.addActionListener(e -> NbPreferences.forModule(CookiePanel.class).putBoolean(KEEP, keep.isSelected()));
        list.getAccessibleContext().setAccessibleName(Bundle.CookiePanel_a11y());
        list.setToolTipText(Bundle.CookiePanel_tip());
        // a server chose the name and the path
        list.setCellRenderer(PlainTables.plain(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> l, Object value, int index,
                    boolean selected, boolean focus) {
                super.getListCellRendererComponent(l, value, index, selected, focus);
                setText(text((CookieJar.Shown) value));
                return this;
            }
        }));
        AbstractAction delete = new AbstractAction(Bundle.CookiePanel_delete()) {
            @Override
            public void actionPerformed(ActionEvent e) {
                list.getSelectedValuesList().forEach(jar::remove);
                refresh();
            }
        };
        for (int key : new int[]{KeyEvent.VK_DELETE, KeyEvent.VK_BACK_SPACE}) {
            list.getInputMap().put(KeyStroke.getKeyStroke(key, 0), "nmox-cookie-delete");
        }
        list.getActionMap().put("nmox-cookie-delete", delete);
        JPopupMenu menu = new JPopupMenu();
        menu.add(new JMenuItem(delete));
        JMenuItem clear = new JMenuItem(Bundle.CookiePanel_clear());
        clear.addActionListener(e -> {
            jar.clear();
            refresh();
        });
        menu.add(clear);
        Popups.selectOnTrigger(list);
        list.setComponentPopupMenu(menu);
        add(keep, BorderLayout.NORTH);
        add(new JScrollPane(list), BorderLayout.CENTER);
    }

    /** LRM first: a name and an address read left to right, whatever the date beside them is written in. */
    static String text(CookieJar.Shown c) {
        return "\u200e" + c.name() + "  " + c.host() + c.path()
                + (c.expires() == 0 ? "" : "  " + Bundle.CookiePanel_until(Clocks.displayDateTime(c.expires())));
    }

    /** The jar a send begun now uses to its end, or null when cookies are off. */
    CookieJar jar() {
        return keep.isSelected() ? jar : null;
    }

    /** The window shows this project: another one's cookies are not its own. */
    void aim(File dir) {
        if (!Objects.equals(project, dir)) {
            project = dir;
            jar = new CookieJar();
        }
        refresh();
    }

    void refresh() {
        List<CookieJar.Shown> now = jar.shown();
        List<CookieJar.Shown> selected = list.getSelectedValuesList();
        model.clear();
        now.forEach(model::addElement);
        for (CookieJar.Shown s : selected) {
            int at = now.indexOf(s);
            if (at >= 0) {
                list.addSelectionInterval(at, at);
            }
        }
    }
}
