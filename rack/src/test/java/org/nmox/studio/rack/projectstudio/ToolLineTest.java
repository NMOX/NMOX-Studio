package org.nmox.studio.rack.projectstudio;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.core.process.ToolLocator;

import static org.assertj.core.api.Assertions.assertThat;

/** The line under a choice that needs a tool: what it says, and whose answer it takes. */
class ToolLineTest {

    @AfterEach
    void realAgain() {
        ToolLine.there = ToolLocator::isThere;
    }

    @Test
    @DisplayName("found is a verdict; a miss says how to get the tool, and without a way it stays bare")
    void text() {
        assertThat(ToolLine.text("clisp", true, "brew install clisp")).isEqualTo("requires clisp — ✓ found");
        assertThat(ToolLine.text("clisp", false, "brew install clisp"))
                .isEqualTo("requires clisp — ✗ not found · brew install clisp");
        assertThat(ToolLine.text("clisp", false, "")).isEqualTo("requires clisp — ✗ not found");
        assertThat(ToolLine.text("clisp", false, null)).isEqualTo("requires clisp — ✗ not found");
    }

    @Test
    @DisplayName("npm is not a thing one installs: the line names Node.js' own program first")
    void npm() {
        assertThat(ToolLine.named("npm")).isEqualTo("node (npm)");
        assertThat(ToolLine.named("go")).isEqualTo("go");
    }

    @Test
    @DisplayName("an answer for a choice the person has left is dropped, and a tool that came meanwhile is found")
    void lateAnswers() throws Exception {
        CountDownLatch slow = new CountDownLatch(1);
        ToolLine.there = tool -> {
            if (tool.equals("go")) {
                try {
                    slow.await(20, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            return tool.equals("go");
        };
        ToolLine line = new ToolLine();
        SwingUtilities.invokeAndWait(() -> {
            line.ask("go", "a");
            line.ask("cargo", "see rustup.rs");
        });
        slow.countDown();
        shows(line, "requires cargo — ✗ not found · see rustup.rs");

        ToolLine.there = tool -> true;
        SwingUtilities.invokeAndWait(() -> line.ask("cargo", "see rustup.rs"));
        shows(line, "requires cargo — ✓ found");

        SwingUtilities.invokeAndWait(() -> line.ask(""));
        shows(line, "needs nothing else installed");
        SwingUtilities.invokeAndWait(() -> line.ask(null));
        shows(line, " ");
    }

    private static void shows(ToolLine line, String text) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        String[] now = {null};
        do {
            SwingUtilities.invokeAndWait(() -> now[0] = line.getText());
        } while (!text.equals(now[0]) && System.nanoTime() < end);
        SwingUtilities.invokeAndWait(() -> now[0] = line.getText());
        assertThat(now[0]).isEqualTo(text);
    }
}
