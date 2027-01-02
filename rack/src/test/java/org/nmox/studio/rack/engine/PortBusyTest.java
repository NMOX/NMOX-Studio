package org.nmox.studio.rack.engine;

import java.awt.EventQueue;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.util.ArrayList;
import java.util.List;
import javax.swing.Icon;
import javax.swing.JComponent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.openide.awt.Notification;
import org.openide.awt.NotificationDisplayer;
import org.openide.util.Lookup;
import org.openide.util.lookup.Lookups;
import org.openide.util.lookup.ProxyLookup;

import static org.assertj.core.api.Assertions.assertThat;

/** A run that met a port in use says so in a balloon, and its click opens the table of who holds what. */
class PortBusyTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "Error: listen EADDRINUSE: address already in use 0.0.0.0:8080 | 8080",
        "Error: listen EADDRINUSE: address already in use :::5173 | 5173",
        "listen tcp 127.0.0.1:3000: bind: address already in use | 3000",
        "  port: 4200 | 4200",
        "2027/01/01 12:34:56 listen tcp :8080: bind: address already in use | 8080",
        "[9:05:07] Error: listen EADDRINUSE: address already in use :::3000 | 3000",
        "2027-01-01T09:15:22.123 ERROR bind 0.0.0.0:80 address already in use | 80",
        "Port 8000 is in use: Address already in use | 8000",
        "OSError: [Errno 98] Address already in use | 0",
        "address already in use: 99999 | 0"
    })
    @DisplayName("the port is the one the tool's line names, and 0 where it names none")
    void port(String line, int port) {
        assertThat(PortBusy.portIn(line)).isEqualTo(port);
    }

    private final List<String> titles = new ArrayList<>();
    private final List<String> cleared = new ArrayList<>();
    private final List<Integer> opened = new ArrayList<>();
    private ActionListener click;

    private final NotificationDisplayer balloons = new NotificationDisplayer() {
        @Override
        public Notification notify(String title, Icon icon, String detail, ActionListener clicked, Priority priority) {
            titles.add(title + " / " + detail);
            click = clicked;
            return new Notification() {
                @Override
                public void clear() {
                    cleared.add(title);
                }
            };
        }

        @Override
        public Notification notify(String title, Icon icon, JComponent balloon, JComponent popup, Priority priority) {
            throw new UnsupportedOperationException();
        }
    };

    /** The balloon goes up on the event thread, in a turn of its own: this waits for that turn. */
    private void said(int port) throws Exception {
        PortOwners owners = opened::add;
        Lookup here = new ProxyLookup(Lookups.fixed(balloons, owners), Lookup.getDefault());
        EventQueue.invokeAndWait(() -> Lookups.executeWith(here, () -> {
            PortBusy.up(port);
            click.actionPerformed(new ActionEvent(this, ActionEvent.ACTION_PERFORMED, "click"));
        }));
    }

    @Test
    @DisplayName("one balloon at a time, with the port, and the click opens the table at that port")
    void balloon() throws Exception {
        said(3000);
        said(0);
        assertThat(titles).containsExactly("Port 3000 is in use / Show which program uses it",
                "The port is in use / Show which program uses it");
        assertThat(cleared).as("the first went when the second came").containsExactly("Port 3000 is in use");
        assertThat(opened).containsExactly(3000, 0);
    }

    @Test
    @DisplayName("the product has the table")
    void theTable() {
        assertThat(Lookup.getDefault().lookup(PortOwners.class)).isNotNull();
    }
}
