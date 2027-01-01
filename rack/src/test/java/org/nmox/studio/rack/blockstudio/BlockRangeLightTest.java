package org.nmox.studio.rack.blockstudio;

import java.awt.Color;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.swing.JEditorPane;
import javax.swing.SwingUtilities;
import javax.swing.text.JTextComponent;
import javax.swing.text.PlainDocument;
import javax.swing.text.StyleConstants;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.netbeans.spi.editor.highlighting.HighlightsLayerFactory;
import org.netbeans.spi.editor.highlighting.HighlightsSequence;
import org.netbeans.spi.editor.highlighting.support.OffsetsBag;
import org.nmox.studio.core.util.DocsFixtures;
import org.nmox.studio.rack.service.RackService;
import org.openide.filesystems.FileObject;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * "Click a piece to locate it" lights the piece's lines. They were given to a
 * Swing highlighter, and the platform's editor paints its background over
 * that, so nothing was lit until 3.24.16: a layer of that editor is asked for.
 */
class BlockRangeLightTest {

    @BeforeAll
    static void noRealPreferences() {
        BlockActiveMemory.useMemoryStoreForTests();
    }

    private static JEditorPane pane() throws Exception {
        JEditorPane pane = new JEditorPane();
        pane.setDocument(document());
        return pane;
    }

    private static PlainDocument document() throws Exception {
        PlainDocument doc = new PlainDocument();
        doc.insertString(0, "class A {\n  render() {\n  }\n}\n", null);
        return doc;
    }

    /** What is lit, as {@code from-to} pairs. */
    private static String lit(OffsetsBag bag) {
        StringBuilder sb = new StringBuilder();
        HighlightsSequence all = bag.getHighlights(0, Integer.MAX_VALUE);
        while (all.moveNext()) {
            sb.append(all.getStartOffset()).append('-').append(all.getEndOffset()).append(' ');
        }
        return sb.toString().strip();
    }

    @Test
    @DisplayName("the platform's JavaScript editor asks our factory for a layer")
    void theFactoryIsRegistered() throws Exception {
        org.openide.filesystems.XMLFileSystem layer = new org.openide.filesystems.XMLFileSystem(
                BlockRangeLight.class.getResource("/META-INF/generated-layer.xml"));
        FileObject file = layer.findResource("Editors/text/javascript/"
                + BlockRangeLight.Factory.class.getName().replace('.', '-') + ".instance");
        assertThat(file).isNotNull();
        assertThat((String) file.getAttribute("instanceOf")).isEqualTo(HighlightsLayerFactory.class.getName());
    }

    @Test
    @DisplayName("one range is lit at a time, and it survives the editor making its layers again")
    void oneRangeAtATime() throws Exception {
        JEditorPane pane = pane();
        BlockRangeLight.prepare(pane);
        OffsetsBag bag = BlockRangeLight.bagFor(pane, pane.getDocument());
        assertThat(lit(bag)).isEmpty();

        BlockRangeLight.light(pane, 2, 9);
        BlockRangeLight.light(pane, 12, 22);
        assertThat(lit(bag)).isEqualTo("12-22");

        pane.setDocument(document());
        assertThat(lit(BlockRangeLight.bagFor(pane, pane.getDocument()))).isEqualTo("12-22");

        BlockRangeLight.light(pane, 0, 0);
        assertThat(lit(BlockRangeLight.bagFor(pane, pane.getDocument()))).isEmpty();
    }

    @Test
    @DisplayName("an editor of the person's own gets no layer")
    void otherEditorsAreLeftAlone() throws Exception {
        JEditorPane pane = pane();
        assertThat(BlockRangeLight.bagFor(pane, pane.getDocument())).isNull();
    }

    @Test
    @DisplayName("the light can be told from the pane's background, in a dark theme and in a light one")
    void itCanBeSeen() throws Exception {
        for (Color ground : new Color[] {new Color(43, 43, 43), Color.WHITE}) {
            JEditorPane pane = pane();
            pane.setBackground(ground);
            BlockRangeLight.prepare(pane);
            BlockRangeLight.light(pane, 0, 5);
            HighlightsSequence all = BlockRangeLight.bagFor(pane, pane.getDocument()).getHighlights(0, 10);
            assertThat(all.moveNext()).isTrue();
            Color light = (Color) all.getAttributes().getAttribute(StyleConstants.Background);
            assertThat(Math.abs(light.getRed() - ground.getRed()) + Math.abs(light.getGreen() - ground.getGreen())
                    + Math.abs(light.getBlue() - ground.getBlue())).as(ground.toString()).isGreaterThan(60);
        }
    }

    @Test
    @DisplayName("a change of theme under a lit piece gives the light the new ground")
    void theThemeChanges() throws Exception {
        JEditorPane pane = pane();
        pane.setBackground(new Color(43, 43, 43));
        BlockRangeLight.prepare(pane);
        OffsetsBag bag = BlockRangeLight.bagFor(pane, pane.getDocument());
        BlockRangeLight.light(pane, 0, 5);
        pane.setBackground(Color.WHITE);
        HighlightsSequence all = bag.getHighlights(0, 10);
        assertThat(all.moveNext()).isTrue();
        assertThat(((Color) all.getAttributes().getAttribute(StyleConstants.Background)).getRed())
                .as("a light on white is light").isGreaterThan(150);
        assertThat(lit(bag)).isEqualTo("0-5");
    }

    @Test
    @DisplayName("the piece selected on the canvas lights exactly the lines it wrote")
    void theSelectedPieceIsLit(@TempDir Path tmp) throws Exception {
        java.io.File before = RackService.getDefault().getRack().getProjectDir();
        BlockDoc doc = DocsBlocks.component("Order beans", "Small-batch roasts.");
        BlockWorkspace workspace = new BlockWorkspace();
        workspace.replaceActive(doc);
        Path dir = Files.createDirectory(tmp.resolve(DocsFixtures.PROJECT));
        BlockIO.save(dir.toFile(), workspace);
        RackService.getDefault().getRack().setProjectDir(dir.toFile());
        BlockStudioTopComponent[] tc = new BlockStudioTopComponent[1];
        SwingUtilities.invokeAndWait(() -> tc[0] = new BlockStudioTopComponent());
        try {
            SwingUtilities.invokeAndWait(tc[0]::componentOpened);
            SwingUtilities.invokeAndWait(tc[0]::componentShowing);
            for (int i = 0; i < 4; i++) {
                BlockStudioTopComponent.drainIoLane();
                SwingUtilities.invokeAndWait(() -> { });
            }
            SwingUtilities.invokeAndWait(() -> {
                BlockCanvas canvas = DocsBlocks.canvas(tc[0]);
                assertThat(canvas.doc()).isNotNull();
                while (DocsBlocks.selected(canvas) == null
                        || DocsBlocks.selected(canvas).kind() != BlockKind.ON_EVENT) {
                    DocsBlocks.down(canvas);
                }
                JTextComponent code = tc[0].codePane();
                HighlightsSequence all = BlockRangeLight.bagFor(code, code.getDocument())
                        .getHighlights(0, Integer.MAX_VALUE);
                assertThat(all.moveNext()).as("something is lit").isTrue();
                String lines = code.getText().substring(all.getStartOffset(), all.getEndOffset());
                assertThat(lines).contains("addEventListener('click'").contains("bags-changed").contains("});")
                        .doesNotContain("innerHTML").doesNotContain("customElements");
                assertThat(all.moveNext()).isFalse();
            });
        } finally {
            SwingUtilities.invokeAndWait(tc[0]::componentClosed);
            RackService.getDefault().getRack().setProjectDir(before);
        }
    }
}
