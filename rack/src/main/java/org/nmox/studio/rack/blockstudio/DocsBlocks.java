package org.nmox.studio.rack.blockstudio;

import java.awt.Component;
import java.awt.Container;
import java.awt.event.KeyEvent;
import java.io.File;
import java.io.IOException;
import javax.swing.JSplitPane;
import javax.swing.SwingUtilities;
import org.nmox.studio.core.spi.DocsScene;
import org.nmox.studio.core.util.DocsFixtures;
import org.nmox.studio.rack.service.DocsRackRun;
import org.nmox.studio.rack.service.DocsStaging;
import org.openide.util.lookup.ServiceProvider;
import org.openide.windows.TopComponent;
import org.openide.windows.WindowManager;

/**
 * Stages Block Studio's picture (3.24.16): a small component that does
 * something, a button that counts what was ordered and says so.
 *
 * <p>Until then the picture was a first launch: one root piece in a folder
 * with nothing in it. The words a visitor of the shop reads come from the
 * fixtures; names, events and CSS are code. The workspace is written by the
 * studio's own writer and read by the window as any project's is, and the
 * piece that is selected is reached with the arrow keys, so the lines lit in
 * the code pane are the studio's answer.
 */
@ServiceProvider(service = DocsScene.class)
public final class DocsBlocks implements DocsScene {

    /** The scene's name, as its picture is named. */
    public static final String ID = "block-studio";

    /** The platform reads a project it has just opened, with a progress bar in the status line. */
    private static final int HOLD_MS = 8_000;

    private long openedAt;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public File stage(File home, String fixtures, String lang) throws IOException {
        File dir = DocsRackRun.shop(DocsFixtures.projectDir(home));
        BlockWorkspace workspace = new BlockWorkspace();
        workspace.replaceActive(component(DocsFixtures.text(fixtures, lang, "page", "order"),
                DocsFixtures.text(fixtures, lang, "page", "heading")));
        BlockIO.save(dir, workspace);
        DocsStaging.trust(dir); // or the status line says that the shop's rack waits for it
        return dir;
    }

    /** {@code <order-button>}: a count, a button that raises it and tells the page, a line of text. */
    static BlockDoc component(String order, String heading) {
        BlockDoc doc = new BlockDoc();
        doc.root().setParam("tag", "order-button");
        add(doc, doc.root(), BlockKind.STATE, "name", "bags", "initial", "0");
        Block button = add(doc, doc.root(), BlockKind.ELEMENT, "tag", "button");
        add(doc, button, BlockKind.SET_ATTR, "name", "type", "value", "button");
        add(doc, button, BlockKind.STYLE, "css", "padding: 8px 16px");
        add(doc, button, BlockKind.TEXT, "text", order + ": {bags}");
        Block click = add(doc, button, BlockKind.ON_EVENT, "event", "click");
        add(doc, click, BlockKind.SET_STATE, "name", "bags", "expr", "{bags} + 1");
        add(doc, click, BlockKind.DISPATCH, "event", "bags-changed", "detail", "{bags}");
        Block line = add(doc, doc.root(), BlockKind.ELEMENT, "tag", "p");
        add(doc, line, BlockKind.TEXT, "text", heading);
        return doc;
    }

    private static Block add(BlockDoc doc, Block parent, BlockKind kind, String... params) {
        Block block = doc.create(kind);
        for (int i = 0; i < params.length; i += 2) {
            block.setParam(params[i], params[i + 1]);
        }
        if (!doc.insert(parent, block, parent.children().size())) {
            throw new IllegalStateException(kind + " does not fit into " + parent.kind());
        }
        return block;
    }

    @Override
    public void arrange() {
        openedAt = System.currentTimeMillis();
        TopComponent window = window();
        if (window != null) {
            window.open();
            window.requestActive();
        }
    }

    /** Drags the divider so that the pieces keep the width they ask for and the code has the rest. */
    private static void giveTheCodeRoom(BlockCanvas canvas) {
        JSplitPane split = (JSplitPane) SwingUtilities.getAncestorOfClass(JSplitPane.class, canvas);
        if (split != null) {
            int pieces = canvas.getPreferredSize().width + 20; // the pane's border
            boolean first = SwingUtilities.isDescendingFrom(canvas, split.getLeftComponent());
            canvas.requestFocusInWindow(); // where a click on a piece puts it
            split.setDividerLocation(first ? pieces : split.getWidth() - pieces - split.getDividerSize());
        }
    }

    /** The component is on the canvas, and its click is selected so the lines it wrote are lit. */
    @Override
    public boolean ready() {
        BlockCanvas canvas = window() == null ? null : canvas(window());
        BlockDoc doc = canvas == null ? null : canvas.doc();
        if (doc == null || !"order-button".equals(doc.root().param("tag"))) {
            return false;
        }
        Block selected = selected(canvas);
        if (selected == null || selected.kind() != BlockKind.ON_EVENT) {
            down(canvas);
            giveTheCodeRoom(canvas); // here and not in arrange(): the dock beside the window has its width by now
            return false;
        }
        return System.currentTimeMillis() - openedAt > HOLD_MS;
    }

    static Block selected(BlockCanvas canvas) {
        return canvas.selectedId() == null ? null : canvas.doc().find(canvas.selectedId());
    }

    /** Presses the arrow key that goes to the next piece. */
    static void down(BlockCanvas canvas) {
        canvas.handleKey(new KeyEvent(canvas, KeyEvent.KEY_PRESSED, System.currentTimeMillis(), 0,
                KeyEvent.VK_DOWN, KeyEvent.CHAR_UNDEFINED));
    }

    private static TopComponent window() {
        return WindowManager.getDefault().findTopComponent("BlockStudioTopComponent");
    }

    static BlockCanvas canvas(Container c) {
        for (Component child : c.getComponents()) {
            if (child instanceof BlockCanvas canvas) {
                return canvas;
            }
            BlockCanvas inside = child instanceof Container cc ? canvas(cc) : null;
            if (inside != null) {
                return inside;
            }
        }
        return null;
    }
}
