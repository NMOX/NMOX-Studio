package org.nmox.studio.rack.engine;

import java.awt.EventQueue;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.UIManager;
import org.openide.awt.Notification;
import org.openide.awt.NotificationDisplayer;
import org.openide.util.Lookup;
import org.openide.util.NbBundle.Messages;

/**
 * The balloon for a run that met a port in use (3.24.29). The sentence in
 * Output names SONAR, which is on no starter rack; the balloon opens the
 * same table. One at a time: a second run that meets a port in use takes the
 * first one's place.
 */
@Messages({
    "# {0} - the port's number",
    "PortBusy_title=Port {0} is in use",
    "PortBusy_titleUnknown=The port is in use",
    "PortBusy_show=Show which program uses it"
})
public final class PortBusy {

    private static final Pattern PORT = Pattern.compile("(?i)(?::|port:? )(\\d{2,5})\\b");
    /** What a line begins with in many logs, and it has colons too. */
    private static final Pattern TIME = Pattern.compile("(?<![\\d.:])\\d{1,2}:\\d{2}(:\\d{2})?\\b");

    private static Notification shown;

    private PortBusy() {
    }

    /** The port a tool's line names, or 0. */
    public static int portIn(String line) {
        Matcher m = PORT.matcher(TIME.matcher(line).replaceAll(""));
        int port = m.find() ? Integer.parseInt(m.group(1)) : 0;
        return port <= 65535 ? port : 0;
    }

    /** Any thread. */
    static void say(int port) {
        EventQueue.invokeLater(() -> up(port));
    }

    /** EDT. */
    static void up(int port) {
        if (shown != null) {
            shown.clear();
        }
        shown = NotificationDisplayer.getDefault().notify(
                port == 0 ? Bundle.PortBusy_titleUnknown() : Bundle.PortBusy_title(String.valueOf(port)),
                UIManager.getIcon("OptionPane.warningIcon"), Bundle.PortBusy_show(), e -> {
                    PortOwners owners = Lookup.getDefault().lookup(PortOwners.class);
                    if (owners != null) {
                        owners.show(port);
                    }
                });
    }
}
