package org.nmox.studio.rack.blockstudio;

import java.awt.Color;
import javax.swing.text.AttributeSet;
import javax.swing.text.Document;
import javax.swing.text.JTextComponent;
import javax.swing.text.StyleConstants;
import org.netbeans.api.editor.mimelookup.MimeRegistration;
import org.netbeans.api.editor.settings.AttributesUtilities;
import org.netbeans.spi.editor.highlighting.HighlightsContainer;
import org.netbeans.spi.editor.highlighting.HighlightsLayer;
import org.netbeans.spi.editor.highlighting.HighlightsLayerFactory;
import org.netbeans.spi.editor.highlighting.ZOrder;
import org.netbeans.spi.editor.highlighting.support.OffsetsBag;

/**
 * Lights the lines a selected piece wrote, in the code pane.
 *
 * <p>The pane is the platform's JavaScript editor, and that editor paints
 * its own background over whatever a Swing highlighter drew: until 3.24.16
 * "click a piece to locate it" moved the caret's line and lit nothing. A
 * layer is how the platform's editor is told.
 */
final class BlockRangeLight {

    private static final Color LIGHT = new Color(90, 110, 160);
    private static final double SHARE = 0.35;

    /** The offsets that are lit; kept by the pane, because its layers are made again with each document. */
    record Range(int from, int to) { }

    private BlockRangeLight() {
    }

    /** Makes {@code pane} one whose range can be lit; before its first document is shown. */
    static void prepare(JTextComponent pane) {
        pane.putClientProperty(Range.class, new Range(0, 0));
        // the light is mixed into the theme's ground, and the theme can change under it
        pane.addPropertyChangeListener("background", e -> relight(pane));
    }

    /** Lights {@code from} to {@code to} and nothing else; an empty range lights nothing. */
    static void light(JTextComponent pane, int from, int to) {
        pane.putClientProperty(Range.class, new Range(from, to));
        relight(pane);
    }

    private static void relight(JTextComponent pane) {
        if (pane.getClientProperty(OffsetsBag.class) instanceof OffsetsBag bag) {
            fill(pane, bag);
        }
    }

    private static void fill(JTextComponent pane, OffsetsBag bag) {
        bag.clear();
        if (pane.getClientProperty(Range.class) instanceof Range r && r.to() > r.from()) {
            bag.addHighlight(r.from(), r.to(), light(pane.getBackground()));
        }
    }

    /** A share of blue in the pane's own background, so it is a light in a dark theme and in a light one. */
    private static AttributeSet light(Color ground) {
        Color under = ground == null ? Color.BLACK : ground;
        return AttributesUtilities.createImmutable(
                StyleConstants.Background, new Color(
                        mix(under.getRed(), LIGHT.getRed()),
                        mix(under.getGreen(), LIGHT.getGreen()),
                        mix(under.getBlue(), LIGHT.getBlue())),
                HighlightsContainer.ATTR_EXTENDS_EOL, Boolean.TRUE);
    }

    private static int mix(int under, int light) {
        return (int) Math.round(under * (1 - SHARE) + light * SHARE);
    }

    /** The layer's highlights for a prepared pane; null for every other editor. */
    static OffsetsBag bagFor(JTextComponent pane, Document doc) {
        if (!(pane.getClientProperty(Range.class) instanceof Range)) {
            return null;
        }
        OffsetsBag bag = new OffsetsBag(doc);
        pane.putClientProperty(OffsetsBag.class, bag);
        fill(pane, bag);
        return bag;
    }

    /** The platform asks this for each JavaScript editor; only the code pane gets a layer. */
    @MimeRegistration(mimeType = "text/javascript", service = HighlightsLayerFactory.class)
    public static final class Factory implements HighlightsLayerFactory {
        @Override
        public HighlightsLayer[] createLayers(Context context) {
            OffsetsBag bag = bagFor(context.getComponent(), context.getDocument());
            return bag == null ? new HighlightsLayer[0] : new HighlightsLayer[] {
                HighlightsLayer.create("nmox-block-range", ZOrder.SHOW_OFF_RACK.forPosition(30), true, bag)
            };
        }
    }
}
