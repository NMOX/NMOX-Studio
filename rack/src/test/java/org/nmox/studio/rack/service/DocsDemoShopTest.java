package org.nmox.studio.rack.service;

import java.awt.Color;
import java.awt.image.BufferedImage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** The editor's picture waits for the red line, so the line's own red has to count and the code's pink must not. */
class DocsDemoShopTest {

    @Test
    @DisplayName("an error's line is seen by its colour, and the keywords' pink is not taken for one")
    void red() {
        assertThat(DocsDemoShop.red(painted(new Color(0xff5c57)))).isEqualTo(6);
        assertThat(DocsDemoShop.red(painted(new Color(0xff6ac1)))).isZero();
        assertThat(DocsDemoShop.red(painted(new Color(0xff9f43)))).isZero();
    }

    private static BufferedImage painted(Color line) {
        BufferedImage image = new BufferedImage(20, 10, BufferedImage.TYPE_INT_RGB);
        for (int x = 4; x < 10; x++) {
            image.setRGB(x, 8, line.getRGB());
        }
        return image;
    }
}
