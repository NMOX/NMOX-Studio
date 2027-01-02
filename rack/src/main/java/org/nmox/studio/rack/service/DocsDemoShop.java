package org.nmox.studio.rack.service;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.swing.text.BadLocationException;
import javax.swing.text.StyledDocument;
import org.nmox.studio.core.spi.DocsScene;
import org.nmox.studio.core.util.BoundedReads;
import org.nmox.studio.core.util.DocsFixtures;
import org.nmox.studio.core.util.Trees;
import org.openide.cookies.EditorCookie;
import org.openide.cookies.SaveCookie;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.loaders.DataObject;
import org.openide.util.lookup.ServiceProvider;

/**
 * Stages what moves on the front page (3.24.33): {@code examples/demo-shop},
 * as its own page tells it. TEST is pressed and one of five tests fails, the
 * rack turns round, one character of {@code src/cart.ts} is mended, and the
 * save alone runs the tests again, sends OK down the cable and opens the shop.
 *
 * <p>Nothing is fed, as in {@link DocsRackRun}: a button is pressed, a file is
 * edited and saved. The project is a copy, made in the forge's own home from
 * the folder that {@code -Dnmox.shots.examples} names, because the app ships
 * no examples.
 */
@ServiceProvider(service = DocsScene.class)
public final class DocsDemoShop implements DocsScene {

    /** The scene's name, as its still picture is named. */
    public static final String ID = "rack-cables";

    /** The file the mistake is in, and the address of the page. */
    public static final String FILE = "src/cart.ts";
    public static final String URL = "http://localhost:4173/";

    static final String MISTAKE = "quantity > ENOUGH";
    static final String MENDED = "quantity >= ENOUGH";
    static final String BEFORE_THE_WORD = "find(id).";

    @Override
    public String id() {
        return ID;
    }

    @Override
    public File stage(File home, String fixtures, String lang) throws IOException {
        String examples = System.getProperty("nmox.shots.examples", "");
        Path from = Path.of(examples, "demo-shop");
        if (examples.isBlank() || !Files.isRegularFile(from.resolve(FILE))) {
            throw new IOException("no demo shop at " + from);
        }
        File to = new File(DocsFixtures.projectDir(home).getParentFile(), "demo-shop");
        Trees.walk(from, Integer.MAX_VALUE, false, (file, own, link) -> {
            Path copy = to.toPath().resolve(from.relativize(file).toString());
            // a file taken away for a moment is an error the language server keeps
            if (own.isRegularFile() && !(Files.isRegularFile(copy) && Files.mismatch(file, copy) < 0)) {
                Files.createDirectories(copy.getParent());
                Files.copy(file, copy, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            return FileVisitResult.CONTINUE;
        });
        return DocsStaging.trust(to);
    }

    /** The shop with its mistake mended, for a picture that is not about the mistake. */
    public static void mended(File shop) {
        try {
            Path file = shop.toPath().resolve(FILE);
            Files.writeString(file, BoundedReads.read(file).replace(MISTAKE, MENDED));
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    /** Presses START unless the shop is open already; false while the rack has no such device yet. */
    public static boolean pressStart() {
        return open() || DocsStaging.press(DocsStaging.racked("SURGE"), "START");
    }

    /** Presses TEST; false while the rack has no such device yet. */
    public static boolean pressTest() {
        return DocsStaging.press(DocsStaging.racked("VERITAS"), "TEST");
    }

    /** Whether the tally on the test device reads so, as in {@code P:4 F:1}. */
    public static boolean tally(String says) {
        return says.equals(DocsStaging.lcd(DocsStaging.racked("VERITAS"), "test tally"));
    }

    /** Whether the server's lamp says that the shop is open. */
    public static boolean open() {
        return DocsStaging.lit(DocsStaging.racked("SURGE"), "LIVE");
    }

    /** Types the one missing character into the open file. */
    public static void mend(File shop) {
        try {
            EditorCookie editor = cookie(shop, EditorCookie.class);
            StyledDocument text = editor == null ? null : editor.openDocument();
            int at = text == null ? -1 : text.getText(0, text.getLength()).indexOf(MISTAKE);
            if (at < 0) {
                throw new IllegalStateException("the mistake is not in " + FILE);
            }
            text.insertString(at + "quantity >".length(), "=", null);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        } catch (BadLocationException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /**
     * Takes the word after {@code find(id).} away, as if a person were about
     * to type it. The file is not saved. False while no editor of it is on
     * the screen.
     */
    public static boolean typing(File shop) {
        try {
            EditorCookie editor = cookie(shop, EditorCookie.class);
            javax.swing.JEditorPane[] panes = editor == null ? null : editor.getOpenedPanes();
            if (panes == null || panes.length == 0) {
                return false;
            }
            javax.swing.JEditorPane pane = panes[0];
            javax.swing.text.Document text = pane.getDocument();
            int at = text.getText(0, text.getLength()).indexOf(BEFORE_THE_WORD) + BEFORE_THE_WORD.length();
            if (at < BEFORE_THE_WORD.length()) {
                throw new IllegalStateException("no " + BEFORE_THE_WORD + " in " + FILE);
            }
            if (text.getText(at, "price".length()).equals("price")) {
                text.remove(at, "price".length());
            }
            pane.setCaretPosition(at);
            pane.requestFocusInWindow();
            return true;
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        } catch (BadLocationException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /**
     * Whether the language server's red line is under the half-typed word.
     * A busy machine has it seconds later, and the picture without it
     * shows broken code that nobody remarks on.
     */
    public static boolean underlined(File shop) {
        try {
            EditorCookie editor = cookie(shop, EditorCookie.class);
            javax.swing.JEditorPane[] panes = editor == null ? null : editor.getOpenedPanes();
            if (panes == null || panes.length == 0) {
                return false;
            }
            javax.swing.JEditorPane pane = panes[0];
            java.awt.Rectangle seen = pane.getVisibleRect();
            if (seen.isEmpty()) {
                return false;
            }
            if (seen.x > 0) { // from right to left a narrow editor shows the lines' ends (tech-debt.md, 183)
                pane.scrollRectToVisible(new java.awt.Rectangle(0, seen.y, 1, seen.height));
                return false;
            }
            java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(seen.width, seen.height, java.awt.image.BufferedImage.TYPE_INT_RGB);
            java.awt.Graphics2D paper = image.createGraphics();
            paper.setClip(0, 0, seen.width, seen.height); // the editor's views paint what is asked for, and without a clip that is nothing
            paper.translate(-seen.x, -seen.y);
            pane.paint(paper);
            paper.dispose();
            return red(image) >= 4;
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    /** The dots of an error's line; theirs is ff5c57, which only a regular expression shares, and the cart has none. */
    static int red(java.awt.image.BufferedImage image) {
        int dots = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                java.awt.Color c = new java.awt.Color(image.getRGB(x, y));
                if (c.getRed() > 200 && c.getGreen() < 120 && c.getBlue() < 120) {
                    dots++;
                }
            }
        }
        return dots;
    }

    /** Lets the half-typed word go: nobody is there to answer whether it should be saved when the app ends. */
    public static void forgetWhatWasTyped(File shop) {
        try {
            FileObject file = FileUtil.toFileObject(FileUtil.normalizeFile(new File(shop, FILE)));
            if (file != null) {
                DataObject.find(file).setModified(false);
            }
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    /** Saves it, as ⌘S does. */
    public static void save(File shop) {
        try {
            SaveCookie save = cookie(shop, SaveCookie.class);
            if (save != null) {
                save.save();
            }
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private static <T extends org.openide.nodes.Node.Cookie> T cookie(File shop, Class<T> type) throws IOException {
        FileObject file = FileUtil.toFileObject(FileUtil.normalizeFile(new File(shop, FILE)));
        return file == null ? null : DataObject.find(file).getLookup().lookup(type);
    }
}
