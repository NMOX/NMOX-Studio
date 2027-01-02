package org.nmox.studio.rack.devices;

import java.awt.Component;
import java.awt.Container;
import java.util.ArrayList;
import java.util.List;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.rack.ui.controls.LcdDisplay;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A project's own script listens where it wants, and SURGE said that the port
 * on its knob was in use (the review of 3.24.33: the demo shop is at 4173, the
 * knob at 5173, and dialling another changed nothing).
 */
class SurgeNamesTheBusyPortTest {

    private static List<String> says(String... lines) throws Exception {
        DevServerDevice surge = new DevServerDevice();
        for (String line : lines) {
            surge.onLine(line);
        }
        List<String> texts = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> read(surge, texts));
        return texts.stream().filter(t -> t.contains("IN USE")).toList();
    }

    private static void read(Container in, List<String> texts) {
        for (Component c : in.getComponents()) {
            if (c instanceof LcdDisplay lcd) {
                texts.add(lcd.getText());
            }
            if (c instanceof Container inner) {
                read(inner, texts);
            }
        }
    }

    @Test
    @DisplayName("the port in the message is the one the server asked for, and the knob is named only where it helps")
    void named() throws Exception {
        assertThat(says("Error: listen EADDRINUSE: address already in use 127.0.0.1:4173", "  code: 'EADDRINUSE',"))
                .as("and Node's second line, without the number, changes nothing")
                .singleElement().asString().contains("4173", "THEN START").doesNotContain("DIAL", "5173");
        assertThat(says("Port 4173 is in use by another program (EADDRINUSE). Stop it, or set PORT to another number."))
                .as("as the demo shop says it").singleElement().asString().contains("4173").doesNotContain("DIAL");
        assertThat(says("Error: listen EADDRINUSE: address already in use :::5173"))
                .singleElement().asString().contains("5173", "DIAL ANOTHER");
        assertThat(says("OSError: [Errno 98] Address already in use"))
                .singleElement().asString().contains("5173", "DIAL ANOTHER");
    }
}
