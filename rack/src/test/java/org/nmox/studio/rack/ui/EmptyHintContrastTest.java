package org.nmox.studio.rack.ui;

import java.awt.Color;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** What the bare rails say can be read on them: 4.5 to 1, the floor for text of this size. */
class EmptyHintContrastTest {

    private static double channel(double c) {
        return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    private static double light(Color on, Color ink) {
        double a = ink == null ? 0 : ink.getAlpha() / 255.0;
        double[] over = {on.getRed(), on.getGreen(), on.getBlue()};
        double[] with = ink == null ? over : new double[]{ink.getRed(), ink.getGreen(), ink.getBlue()};
        double[] c = new double[3];
        for (int i = 0; i < 3; i++) {
            c[i] = channel((over[i] * (1 - a) + with[i] * a) / 255);
        }
        return 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2];
    }

    static double contrast(Color ground, Color ink) {
        double text = light(ground, ink);
        double back = light(ground, null);
        return (Math.max(text, back) + 0.05) / (Math.min(text, back) + 0.05);
    }

    @Test
    @DisplayName("the hint on an empty rack is readable, and the one it replaced was not")
    void readable() {
        for (Color rail : new Color[]{new Color(18, 18, 20), new Color(40, 40, 44)}) {
            assertThat(contrast(rail, RackPanel.EMPTY_HINT)).as("on %s", rail).isGreaterThan(4.5);
            assertThat(contrast(rail, new Color(255, 255, 255, 30))).as("until 3.24.29").isLessThan(2);
        }
    }
}
