package org.nmox.studio.ui.browser.fx;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Rectangle;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JSplitPane;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Each part has a size of its own here, so that no look and no font has a say in it. */
class BrowserBarTest {

    private final JComponent near = sized(140);
    private final JPanel address = sized(50);
    private final JPanel far = new JPanel();
    private final JPanel window = new JPanel(new BorderLayout());
    private BrowserBar bar;

    private static JPanel sized(int width) {
        JPanel p = new JPanel(null);
        p.setPreferredSize(new Dimension(width, 30));
        return p;
    }

    @BeforeEach
    void made() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            for (int i = 0; i < 4; i++) {
                far.add(sized(95));
            }
            bar = new BrowserBar(near, address, far);
            window.add(bar, BorderLayout.NORTH);
            window.addNotify(); // without it Swing lays nothing out
        });
    }

    /** As the window does it: what is valid is not laid out again, so the bar has to ask for it. */
    private void at(int width) throws Exception {
        SwingUtilities.invokeAndWait(() -> window.setSize(width, 600));
        for (int i = 0; i < 4; i++) {
            SwingUtilities.invokeAndWait(window::validate);
        }
    }

    private void everyControlIsWhole() {
        for (Component control : far.getComponents()) {
            Rectangle at = SwingUtilities.convertRectangle(far, control.getBounds(), bar);
            assertThat(new Rectangle(bar.getSize()).contains(at)).as("%s in %s", at, bar.getSize()).isTrue();
        }
    }

    @Test
    @DisplayName("beside the code the address keeps its room: the other controls go below, and come back")
    void narrow() throws Exception {
        at(900);
        assertThat(far.getY()).as("one row").isZero();
        assertThat(bar.getHeight()).isEqualTo(34);
        everyControlIsWhole();
        assertThat(bar.getMinimumSize().width).as("a divider may go as far as the wider row").isEqualTo(390);
        at(500);
        assertThat(far.getY()).as("its own row").isPositive();
        assertThat(address.getWidth()).isGreaterThanOrEqualTo(BrowserBar.ADDRESS);
        assertThat(bar.getHeight()).as("the window gave it the second row").isEqualTo(64);
        everyControlIsWhole();
        at(900);
        assertThat(far.getY()).as("one row again").isZero();
        assertThat(bar.getHeight()).isEqualTo(34);
    }

    @Test
    @DisplayName("in a window narrower than the lower row that row takes as many lines as it needs, and gives them back")
    void narrowerThanTheRow() throws Exception {
        at(250);
        everyControlIsWhole();
        assertThat(bar.getHeight()).isEqualTo(96);
        assertThat(bar.getMinimumSize().width).as("what a divider asks stays").isEqualTo(390);
        at(600);
        everyControlIsWhole();
        assertThat(far.getY()).as("two lines of it are narrow, and the whole of it still does not fit beside the address").isPositive();
        assertThat(bar.getHeight()).isEqualTo(64);
    }

    @Test
    @DisplayName("nothing moves when a page begins to load")
    void loading() throws Exception {
        JPanel progress = new JPanel();
        progress.setVisible(false);
        JPanel both = BrowserBar.underlined(address, progress);
        both.addNotify();
        both.setSize(300, 34);
        both.validate();
        Dimension before = both.getPreferredSize();
        Rectangle was = address.getBounds();
        progress.setVisible(true);
        both.validate();
        assertThat(both.getPreferredSize()).isEqualTo(before);
        assertThat(address.getBounds()).isEqualTo(was);
        assertThat(progress.getBounds()).isEqualTo(new Rectangle(0, 0, 300, 3));
    }

    @Test
    @DisplayName("a row of DevTools shows each of its controls in a narrow window")
    void devTools() throws Exception {
        JPanel row = BrowserBar.wrapping();
        JPanel panel = new JPanel(new BorderLayout());
        SwingUtilities.invokeAndWait(() -> {
            for (int i = 0; i < 5; i++) {
                row.add(sized(110));
            }
            panel.add(row, BorderLayout.NORTH);
            panel.addNotify();
        });
        for (int width : new int[]{700, 395}) {
            SwingUtilities.invokeAndWait(() -> panel.setSize(width, 300));
            for (int i = 0; i < 4; i++) {
                SwingUtilities.invokeAndWait(panel::validate);
            }
            for (Component control : row.getComponents()) {
                assertThat(new Rectangle(row.getSize()).contains(control.getBounds())).as("at %s", width).isTrue();
            }
        }
        assertThat(Files.readString(Path.of("src/main/java/org/nmox/studio/ui/browser/fx/DevToolsPanel.java")))
                .contains("JPanel bar = BrowserBar.wrapping();", "JPanel barTop = BrowserBar.wrapping();", "JPanel barTracks = BrowserBar.wrapping();");
    }

    @Test
    @DisplayName("a divider can make the Browser narrower than the page is now, and than a hidden DevTools asks for")
    void narrower() {
        JComponent page = new JComponent() { }; // as the page's: no layout, no look
        page.setSize(745, 800);
        assertThat(page.getMinimumSize().width).as("what it answers by itself").isEqualTo(745);
        JPanel devTools = new JPanel();
        devTools.setMinimumSize(new Dimension(700, 100));
        devTools.setVisible(false);
        assertThat(new JSplitPane(JSplitPane.VERTICAL_SPLIT, new JPanel(), devTools).getMinimumSize().width)
                .as("hidden, and counted").isGreaterThanOrEqualTo(700);
        assertThat(BrowserBar.narrows(new JSplitPane(JSplitPane.VERTICAL_SPLIT, page, devTools)).getMinimumSize().width).isZero();
    }

    @Test
    @DisplayName("what stands under the Browser's controls narrows, and its controls are this bar")
    void wired() throws Exception {
        String source = Files.readString(Path.of("src/main/java/org/nmox/studio/ui/browser/fx/FxBrowserPanel.java"));
        assertThat(source).contains("split = BrowserBar.narrows(new JSplitPane(");
        assertThat(source).contains("return new BrowserBar(left, BrowserBar.underlined(urlField, progress), right);");
    }
}
