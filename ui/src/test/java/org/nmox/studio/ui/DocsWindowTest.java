package org.nmox.studio.ui;

import java.awt.Point;
import java.awt.Rectangle;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** The forge drags the divider beside the dock where it is, whichever side the dock is on. */
class DocsWindowTest {

    @Test
    @DisplayName("the divider is grabbed in the middle of the gap, with the dock left (LTR) or right (RTL)")
    void theDividerIsBetweenTheTwo() {
        Rectangle dock = new Rectangle(0, 0, 400, 900);
        Rectangle editor = new Rectangle(404, 0, 1196, 900);
        assertThat(DocsWindow.divider(dock, editor)).isEqualTo(new Point(402, 450));
        assertThat(DocsWindow.divider(editor, dock)).isEqualTo(new Point(402, 450));

        Rectangle mirrored = new Rectangle(1200, 0, 400, 900);
        assertThat(DocsWindow.divider(mirrored, new Rectangle(0, 0, 1196, 900))).isEqualTo(new Point(1198, 450));
    }
}
