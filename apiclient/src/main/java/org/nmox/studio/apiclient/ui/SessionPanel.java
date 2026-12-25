package org.nmox.studio.apiclient.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.UnaryOperator;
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
import org.nmox.studio.apiclient.api.KeptValues;
import org.nmox.studio.apiclient.api.OAuth;
import org.nmox.studio.core.util.Clocks;
import org.nmox.studio.core.util.PlainTables;
import org.nmox.studio.core.util.Popups;
import org.openide.util.NbBundle.Messages;
import org.openide.util.NbPreferences;

/**
 * What this project's servers have given it and a later request sends
 * back: cookies, and the values requests keep. By name and host. A value
 * is not shown: a session cookie is a credential, and this list is what a
 * screenshot of the window would have in it. All of it on the EDT.
 */
@Messages({
    "SessionPanel_a11y=What the servers of this project have answered with, kept for later requests",
    "SessionPanel_keep=Keep and send cookies",
    "SessionPanel_tip=Held in memory until you open another project or quit. A request with a Cookie header of its own sends that instead of these cookies.",
    "# {0} - the date and time",
    "SessionPanel_until=until {0}",
    "# {0} - the scheme, host and port",
    "SessionPanel_from=from {0}",
    "SessionPanel_delete=Delete",
    "SessionPanel_clear=Clear All"
})
final class SessionPanel extends JPanel {

    private static final String KEEP = "keepCookies";

    private CookieJar jar = new CookieJar();
    private KeptValues kept = new KeptValues();
    private java.util.Set<OAuth.Ask> signIns = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private File project;
    private final DefaultListModel<Object> model = new DefaultListModel<>();
    final JList<Object> list = new JList<>(model);
    final JCheckBox keep = new JCheckBox(Bundle.SessionPanel_keep(),
            NbPreferences.forModule(SessionPanel.class).getBoolean(KEEP, true));

    /** @param environment an environment's name by its id, or null for one that is gone */
    SessionPanel(UnaryOperator<String> environment) {
        super(new BorderLayout());
        keep.setToolTipText(Bundle.SessionPanel_tip());
        keep.addActionListener(e -> NbPreferences.forModule(SessionPanel.class).putBoolean(KEEP, keep.isSelected()));
        list.getAccessibleContext().setAccessibleName(Bundle.SessionPanel_a11y());
        list.setToolTipText(Bundle.SessionPanel_tip());
        // a server chose the name and the path of a cookie
        list.setCellRenderer(PlainTables.plain(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> l, Object value, int index,
                    boolean selected, boolean focus) {
                super.getListCellRendererComponent(l, value, index, selected, focus);
                setText(text(value, environment));
                setToolTipText(org.nmox.studio.core.util.PlainText.plain(getText())); // the column is narrow
                return this;
            }
        }));
        AbstractAction delete = new AbstractAction(Bundle.SessionPanel_delete()) {
            @Override
            public void actionPerformed(ActionEvent e) {
                for (Object o : list.getSelectedValuesList()) {
                    if (o instanceof CookieJar.Shown c) {
                        jar.remove(c);
                    } else if (o instanceof KeptValues.Shown k) {
                        kept.remove(k);
                    }
                }
                refresh();
            }
        };
        for (int key : new int[]{KeyEvent.VK_DELETE, KeyEvent.VK_BACK_SPACE}) {
            list.getInputMap().put(KeyStroke.getKeyStroke(key, 0), "nmox-session-delete");
        }
        list.getActionMap().put("nmox-session-delete", delete);
        JPopupMenu menu = new JPopupMenu();
        JMenuItem one = new JMenuItem(Bundle.SessionPanel_delete());
        one.addActionListener(delete);
        menu.add(one);
        JMenuItem clear = new JMenuItem(Bundle.SessionPanel_clear());
        clear.addActionListener(e -> {
            jar.clear();
            kept.clear();
            signIns.clear();
            refresh();
        });
        menu.add(clear);
        Popups.selectOnTrigger(list);
        list.setComponentPopupMenu(menu);
        add(keep, BorderLayout.NORTH);
        add(new JScrollPane(list), BorderLayout.CENTER);
    }

    /** LRM first: a name and an address read left to right, whatever the words beside them are written in. */
    static String text(Object value, UnaryOperator<String> environment) {
        if (value instanceof KeptValues.Shown k) {
            String env = environment.apply(k.environmentId());
            return "\u200e{{" + k.name() + "}}  " + Bundle.SessionPanel_from(k.origin())
                    + (env == null || env.isBlank() ? "" : "  (" + env + ")");
        }
        CookieJar.Shown c = (CookieJar.Shown) value;
        return "\u200e" + c.name() + "  " + c.host() + c.path()
                + (c.expires() == 0 ? "" : "  " + Bundle.SessionPanel_until(Clocks.displayDateTime(c.expires())));
    }

    /** The jar a send begun now uses to its end, or null when cookies are off. */
    CookieJar jar() {
        return keep.isSelected() ? jar : null;
    }

    /** The values a send begun now reads, and adds to at its end. */
    KeptValues kept() {
        return kept;
    }

    /** The sign-ins somebody said yes to, for this project until it closes. */
    java.util.Set<OAuth.Ask> signIns() {
        return signIns;
    }

    /** The window shows this project: another one's session is not its own. True when it is another one. */
    boolean aim(File dir) {
        boolean another = !Objects.equals(project, dir);
        if (another) {
            project = dir;
            jar = new CookieJar();
            kept = new KeptValues();
            signIns = java.util.concurrent.ConcurrentHashMap.newKeySet();
        }
        refresh();
        return another;
    }

    void refresh() {
        List<Object> now = new ArrayList<>(kept.shown());
        now.addAll(jar.shown());
        List<Object> selected = list.getSelectedValuesList();
        model.clear();
        now.forEach(model::addElement);
        for (Object s : selected) {
            int at = now.indexOf(s);
            if (at >= 0) {
                list.addSelectionInterval(at, at);
            }
        }
    }
}
