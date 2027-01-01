package org.nmox.studio.core.secrets;

import java.awt.event.ActionListener;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.swing.Icon;
import javax.swing.JComponent;
import org.openide.awt.Notification;
import org.openide.awt.NotificationDisplayer;
import org.openide.util.lookup.ServiceProvider;

/** Writes down the title of every balloon of this module's tests. */
@ServiceProvider(service = NotificationDisplayer.class)
public final class Balloons extends NotificationDisplayer {

    static final List<String> SHOWN = new CopyOnWriteArrayList<>();

    @Override
    public Notification notify(String title, Icon icon, String details, ActionListener action, Priority priority) {
        SHOWN.add(title);
        return new Notification() {
            @Override
            public void clear() {
            }
        };
    }

    @Override
    public Notification notify(String title, Icon icon, JComponent balloon, JComponent popup, Priority priority) {
        SHOWN.add(title);
        return notify(title, icon, "", null, priority);
    }
}
