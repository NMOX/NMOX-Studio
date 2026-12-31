package org.nmox.studio.rack.model;

import java.awt.AlphaComposite;
import java.awt.Composite;
import java.awt.CompositeContext;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.ColorModel;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A device whose plugin is absent takes on the jacks its saved cables name
 * when it is already in the rack, on the thread that opens the project. The
 * event thread may be painting its rear just then.
 */
class MissingDevicePaintTest {

    @Test
    @DisplayName("a jack that comes while the rear is painted does not break the paint, wherever the paint is")
    void aJackComesDuringThePaint() throws Exception {
        List<String> broken = new ArrayList<>();
        int[] calls = {Integer.MAX_VALUE};
        for (int at = 1; at <= calls[0]; at++) {
            calls[0] = paintWithAJackAt(at, broken);
        }
        assertThat(calls[0]).as("the paint was watched").isGreaterThan(20);
        assertThat(broken).isEmpty();
    }

    /** Paints the rear, and before drawing call {@code at} another thread adds a jack; answers how many calls there were. */
    private static int paintWithAJackAt(int at, List<String> broken) throws Exception {
        MissingDevice device = new MissingDevice("acme.gone");
        device.adoptPort("a", Port.Direction.IN, SignalType.DATA);
        device.adoptPort("b", Port.Direction.IN, SignalType.DATA);
        device.setSize(device.getPreferredSize());
        device.setFront(false);
        int[] calls = {0};
        Composite counting = new Composite() {
            @Override
            public CompositeContext createContext(ColorModel source, ColorModel target, RenderingHints hints) {
                if (++calls[0] == at) {
                    CompletableFuture.runAsync(() -> device.adoptPort("c", Port.Direction.IN, SignalType.DATA)).join();
                }
                return AlphaComposite.SrcOver.createContext(source, target, hints);
            }
        };
        SwingUtilities.invokeAndWait(() -> {
            Graphics2D g = new BufferedImage(device.getWidth(), device.getHeight(), BufferedImage.TYPE_INT_ARGB).createGraphics();
            g.setComposite(counting);
            try {
                device.paintComponent(g);
            } catch (RuntimeException e) {
                broken.add("at drawing call " + at + ": " + e);
            } finally {
                g.dispose();
            }
        });
        return calls[0];
    }
}
