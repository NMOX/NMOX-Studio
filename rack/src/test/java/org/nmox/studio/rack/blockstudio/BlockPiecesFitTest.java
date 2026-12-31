package org.nmox.studio.rack.blockstudio;

import java.awt.Component;
import java.awt.Container;
import java.awt.Font;
import javax.swing.JList;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The list of pieces was 150 points wide in every language, and two names of
 * the French and the Russian list lost their ends (photographed 2026-12-31).
 */
class BlockPiecesFitTest {

    @BeforeAll
    static void noRealPreferences() {
        BlockActiveMemory.useMemoryStoreForTests();
    }

    private static JList<?> pieces(Container in) {
        for (Component c : in.getComponents()) {
            if (c instanceof JList<?> list) {
                return list;
            }
            JList<?> found = c instanceof Container inner ? pieces(inner) : null;
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    @Test
    @DisplayName("the list of pieces asks for the width its longest name needs, and is not narrower than before")
    void theLongestNameFits() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Object before = UIManager.get("List.font");
            try {
                for (int size : new int[] {9, 24}) {
                    UIManager.put("List.font", new Font(Font.SANS_SERIF, Font.PLAIN, size));
                    JList<?> pieces = pieces(new BlockStudioTopComponent());
                    JScrollPane around = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, pieces);
                    int room = around.getPreferredSize().width - around.getInsets().left - around.getInsets().right;
                    assertThat(room).as("at %d points", size).isGreaterThanOrEqualTo(pieces.getPreferredSize().width);
                    assertThat(around.getPreferredSize().width).isGreaterThanOrEqualTo(150);
                }
            } finally {
                UIManager.put("List.font", before);
            }
        });
    }
}
