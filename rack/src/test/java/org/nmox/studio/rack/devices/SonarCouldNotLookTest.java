package org.nmox.studio.rack.devices;

import java.awt.Component;
import java.awt.Container;
import java.util.ArrayList;
import java.util.List;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.rack.engine.PortScanner.PortInfo;
import org.nmox.studio.rack.engine.PortScanner.Sweep;
import org.nmox.studio.rack.ui.controls.LcdDisplay;

import static org.assertj.core.api.Assertions.assertThat;

/** SONAR where it could not look (ledger 158): it used to say that nothing listens. */
class SonarCouldNotLookTest {

    /** What PortScannerTest holds a missing tool to say. */
    private static final String WHY = "SONAR could not look at the ports: lsof could not be started.";

    private static List<String> faceAfter(Sweep sweep) throws Exception {
        SonarDevice sonar = new SonarDevice();
        try {
            sonar.landed(sweep);
            List<String> says = new ArrayList<>();
            SwingUtilities.invokeAndWait(() -> collect(sonar, says));
            return says;
        } finally {
            SwingUtilities.invokeAndWait(sonar::dispose);
        }
    }

    private static void collect(Container in, List<String> says) {
        for (Component c : in.getComponents()) {
            if (c instanceof LcdDisplay lcd) {
                says.add(lcd.getText());
                says.add(String.valueOf(lcd.getToolTipText()));
            } else if (c instanceof Container inner) {
                collect(inner, says);
            }
        }
    }

    @Test
    @DisplayName("a machine without the tool: the face says it could not look, and names the tool; it counts nothing")
    void missing() throws Exception {
        Sweep none = new Sweep(List.of(), WHY);
        assertThat(String.join("\n", faceAfter(none)))
                .contains("COULD NOT LOOK", WHY)
                .doesNotContain("PORTS LISTENING", "DEV BAND QUIET");
    }

    @Test
    @DisplayName("a machine with nothing listening: that is counted")
    void none() throws Exception {
        assertThat(faceAfter(new Sweep(List.of(), null))).contains("0 PORTS LISTENING", "DEV BAND QUIET");
    }

    @Test
    @DisplayName("a port two programs hold is counted once")
    void twoOnOnePort() throws Exception {
        assertThat(faceAfter(new Sweep(List.of(new PortInfo(3000, 1, "node"), new PortInfo(3000, 2, "ruby")), null)))
                .contains("1 PORTS LISTENING", "DEV: 3000");
    }

    @Test
    @DisplayName("and when the next sweep can look, the face says what it found")
    void again() throws Exception {
        SonarDevice sonar = new SonarDevice();
        try {
            sonar.landed(new Sweep(List.of(), WHY));
            sonar.landed(new Sweep(List.of(new PortInfo(5173, 1, "node")), null));
            List<String> says = new ArrayList<>();
            SwingUtilities.invokeAndWait(() -> collect(sonar, says));
            assertThat(String.join("\n", says)).contains("1 PORTS LISTENING", "DEV: 5173").doesNotContain(WHY);
        } finally {
            SwingUtilities.invokeAndWait(sonar::dispose);
        }
    }
}
