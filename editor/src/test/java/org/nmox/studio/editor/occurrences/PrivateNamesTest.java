package org.nmox.studio.editor.occurrences;

import java.util.ArrayList;
import java.util.List;
import javax.swing.JTextPane;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.netbeans.spi.editor.highlighting.HighlightsSequence;
import org.netbeans.spi.editor.highlighting.support.OffsetsBag;

import static org.assertj.core.api.Assertions.assertThat;

/** A private name is one token with its mark, and is looked for as that. */
class PrivateNamesTest {

    private static final String CLASS = "class A { #total = 0; get total() { return this.#total; } } a.total; b.total;";

    private static List<String> lit(int caret) {
        JTextPane pane = new JTextPane();
        pane.setText(CLASS);
        pane.getDocument().putProperty("mimeType", "text/javascript");
        OffsetsBag bag = new OffsetsBag(pane.getDocument());
        new JsOccurrencesHighlighter(pane, bag).recompute(caret);
        List<String> names = new ArrayList<>();
        HighlightsSequence at = bag.getHighlights(0, CLASS.length());
        while (at.moveNext()) {
            names.add(CLASS.substring(at.getStartOffset(), at.getEndOffset()));
        }
        return names;
    }

    @Test
    @DisplayName("the caret on #total lights every #total and no total, and the other way round")
    void twoNames() {
        int mark = CLASS.indexOf("#total");
        for (int caret : new int[] {mark, mark + 1, mark + 3, mark + 6}) {
            assertThat(lit(caret)).as("caret at " + (caret - mark)).containsExactly("#total", "#total");
        }
        assertThat(lit(CLASS.indexOf("a.total") + 4)).containsExactly("total", "total", "total");
    }

    @Test
    @DisplayName("a mark with no name after it is no name")
    void noName() {
        assertThat(JsOccurrencesHighlighter.identifierAt("a # b", 2)).isNull();
        assertThat(JsOccurrencesHighlighter.identifierAt("#", 0)).isNull();
        assertThat(JsOccurrencesHighlighter.identifierAt("#1a", 1)).isNull();
    }
}
