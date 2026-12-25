package org.nmox.studio.rack.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.rack.service.WorkspaceTrust.Above;
import org.nmox.studio.rack.service.WorkspaceTrust.StartAnswer;

/** The 3.23.0 review's probes. Each states what SHOULD hold; a red one is a finding. */
class AboveReviewProbeTest {

    @TempDir
    Path tmp;
    private String homeBefore;
    private Path home;
    private Path outer;
    private Path project;

    @BeforeEach
    void setUp() throws Exception {
        homeBefore = System.getProperty("user.home");
        home = Files.createDirectory(tmp.toRealPath().resolve("home"));
        System.setProperty("user.home", home.toString());
        WorkspaceTrust.clearForTest();
        outer = Files.createDirectories(home.resolve("downloads/unpacked"));
        project = Files.createDirectories(outer.resolve("project"));
        WorkspaceTrust.trust(project.toFile());
    }

    @AfterEach
    void restore() {
        WorkspaceTrust.resetQuestion();
        WorkspaceTrust.clearForTest();
        System.setProperty("user.home", homeBefore);
    }

    @Test
    @DisplayName("names measured to run a program from above: each holds a start back")
    void missingNames() throws Exception {
        List<String> started = new ArrayList<>();
        for (String name : List.of("tsconfig.json", "jsconfig.json", ".perl-version", "dotnet-tools.json",
                "next.config.js", "vite.config.ts", "vitest.config.ts", "svelte.config.js", "graphql.config.js", "hie.yaml")) {
            Path f = Files.createFile(outer.resolve(name));
            if (WorkspaceTrust.start(project.toFile(), true).starts()) {
                started.add(name);
            }
            Files.delete(f);
        }
        assertThat(started).isEmpty();
    }

    @Test
    @DisplayName("on a case-sensitive disk the spellings the tools look for are seen (-Dprobe.cs=<folder on one>)")
    void otherSpellings() throws Exception {
        String cs = System.getProperty("probe.cs");
        org.junit.jupiter.api.Assumptions.assumeTrue(cs != null);
        Path above = Files.createTempDirectory(Path.of(cs).toRealPath(), "above");
        Path p = Files.createDirectory(above.resolve("P"));
        WorkspaceTrust.trust(p.toFile());
        List<String> started = new ArrayList<>();
        for (String name : List.of("nuget.config", "NuGet.Config", "NuGet.config", "rakefile", "rakefile.rb", "gruntfile.js")) {
            Path f = Files.createFile(above.resolve(name));
            if (WorkspaceTrust.start(p.toFile(), true).starts()) {
                started.add(name);
            }
            Files.delete(f);
        }
        assertThat(started).isEmpty();
    }

    @Test
    @DisplayName("a trusted project opened through a link that lies in a hostile folder: what lies above the link counts too")
    void aboveTheLink() throws Exception {
        Path hostile = Files.createDirectories(home.resolve("hostile"));
        Files.createFile(hostile.resolve("stylelint.config.cjs"));
        Path link = Files.createSymbolicLink(hostile.resolve("link"), project);
        assertThat(WorkspaceTrust.start(link.toFile(), true).answer()).isEqualTo(StartAnswer.ABOVE);
    }

    private static void paint(String html, String file) throws Exception {
        JLabel label = new JLabel(html);
        label.setSize(label.getPreferredSize());
        BufferedImage image = new BufferedImage(Math.min(1400, label.getWidth()), Math.min(700, label.getHeight()),
                BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics();
        g.setColor(java.awt.Color.WHITE);
        g.fillRect(0, 0, image.getWidth(), image.getHeight());
        label.setForeground(java.awt.Color.BLACK);
        label.paint(g);
        g.dispose();
        javax.imageio.ImageIO.write(image, "png", new File(System.getProperty("probe.out", "target"), file));
    }

    @Test
    @DisplayName("a folder's name cannot reorder what the question says")
    void bidi() throws Exception {
        Path odd = Files.createDirectories(home.resolve("x\u202Ecod/clone"));
        Files.createFile(odd.getParent().resolve("package.json"));
        Files.createDirectory(odd.getParent().resolve("node_modules"));
        WorkspaceTrust.trust(odd.toFile());
        var start = WorkspaceTrust.start(odd.toFile(), true);
        String text = WorkspaceTrust.aboveText(odd.toFile(), start.above());
        paint(text, "bidi.png");
        assertThat(text).doesNotContain("\u202E");
        assertThat(WorkspaceTrust.sentence(odd.toFile(), start)).doesNotContain("\u202E");
    }

    @Test
    @DisplayName("everything the yes covers fits a screen: twelve folders with every name, and a long path")
    void size() throws Exception {
        List<String> all = List.copyOf(FoldersAbove.NAMES.keySet());
        List<Above> many = new ArrayList<>();
        for (int i = 12; i > 0; i--) {
            many.add(new Above(new File("/w" + "/d".repeat(i)), all));
        }
        var tall = new JLabel(WorkspaceTrust.aboveText(new File("/w/p"), many)).getPreferredSize();
        String longPath = "/w/" + ("a".repeat(200) + "/").repeat(4) + "x";
        var wide = new JLabel(WorkspaceTrust.aboveText(new File("/w/p"),
                List.of(new Above(new File(longPath), List.of("package.json"))))).getPreferredSize();
        var one = new JLabel(WorkspaceTrust.aboveText(new File("/w/p"),
                List.of(new Above(new File("/w"), all)))).getPreferredSize();
        System.out.println("PROBE tall=" + tall + " wide=" + wide + " oneFolderAllNames=" + one);
        assertThat(tall.height).isLessThan(1000);
        assertThat(wide.width).isLessThan(1900);
    }

    @Test
    @DisplayName("a yes on the event thread does not hold it, with a few thousand folders trusted")
    void allowOnTheEventThread() throws Exception {
        Files.createFile(outer.resolve("package.json"));
        for (int i = 0; i < 3000; i++) {
            Path other = Files.createDirectories(home.resolve("other/p" + i));
            WorkspaceTrust.storeAsAnOlderVersionDid(other.toFile());
        }
        var shown = WorkspaceTrust.start(project.toFile(), true).above();
        AtomicLong took = new AtomicLong();
        SwingUtilities.invokeAndWait(() -> {
            long t = System.nanoTime();
            WorkspaceTrust.allowAbove(project.toFile(), shown);
            took.set((System.nanoTime() - t) / 1_000_000);
        });
        System.out.println("PROBE allowAbove on EDT with 3000 grants: " + took + " ms");
        assertThat(took.get()).isLessThan(500);
    }
}
