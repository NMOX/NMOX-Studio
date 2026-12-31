package org.nmox.studio.core.trust;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.core.trust.TrustRule.Above;
import org.nmox.studio.core.trust.TrustRule.StartAnswer;

/**
 * The probes of the one independent review of what lies above a trusted
 * project (3.23.0), kept: each was red on the code it was written against.
 */
class FoldersAboveLookTest {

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
        TrustRule.clearForTest();
        outer = Files.createDirectories(home.resolve("downloads/unpacked"));
        project = Files.createDirectories(outer.resolve("project"));
        TrustRule.trust(project.toFile());
    }

    @AfterEach
    void restore() {
        TrustRule.clearForTest();
        System.setProperty("user.home", homeBefore);
    }

    @Test
    @DisplayName("names measured to run a program from above: each holds a start back")
    void missingNames() throws Exception {
        List<String> started = new ArrayList<>();
        for (String name : List.of("tsconfig.json", "jsconfig.json", ".perl-version", "dotnet-tools.json",
                "next.config.js", "vite.config.ts", "vitest.config.ts", "svelte.config.js", "graphql.config.js", "hie.yaml",
                ".ruby-version", ".prototools", ".nuxtrc", ".parcelrc", ".solhint.json", "netlify.toml", "rescript.json", "_opam", "fpm.toml")) {
            Path f = Files.createFile(outer.resolve(name));
            if (TrustRule.start(project.toFile(), true).starts()) {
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
        TrustRule.trust(p.toFile());
        List<String> started = new ArrayList<>();
        for (String name : List.of("nuget.config", "NuGet.Config", "NuGet.config", "rakefile", "rakefile.rb", "gruntfile.js")) {
            Path f = Files.createFile(above.resolve(name));
            if (TrustRule.start(p.toFile(), true).starts()) {
                started.add(name);
            }
            Files.delete(f);
        }
        assertThat(started).isEmpty();
    }

    @Test
    @DisplayName("a folder with more in it than is read is one that could not be looked at, and a name past the bound is still found")
    void moreThanIsRead() throws Exception {
        Files.createFile(outer.resolve("pom.xml"));
        Files.createFile(outer.resolve("package.json"));
        int entries = outer.toFile().list().length;
        assertThat(FoldersAbove.present(outer.toFile(), entries)).containsExactlyInAnyOrder("pom.xml", "package.json");
        assertThat(FoldersAbove.present(outer.toFile(), 0)).containsExactlyInAnyOrder("pom.xml", "package.json", Above.UNREADABLE);
    }

    @Test
    @DisplayName("what could not be looked at may be a version manager's file; what is known not to be one is not")
    void whatCouldBeAVersionManagers() {
        File dir = outer.toFile();
        assertThat(FoldersAbove.choosesAVersion(List.of(new Above(dir, List.of(Above.UNREADABLE))))).isTrue();
        assertThat(FoldersAbove.choosesAVersion(List.of(new Above(dir, List.of("pom.xml", ".tool-versions"))))).isTrue();
        assertThat(FoldersAbove.choosesAVersion(List.of(new Above(dir, List.of("pom.xml"))))).isFalse();
    }

    @Test
    @DisplayName("a name in another letter case is seen, whatever the disk makes of case")
    void anyLetterCase() throws Exception {
        for (String name : List.of("rakefile", "NuGet.Config", "GRUNTFILE.JS")) {
            Path f = Files.createFile(outer.resolve(name));
            assertThat(FoldersAbove.present(outer.toFile())).as(name).hasSize(1).first().asString().isEqualToIgnoringCase(name);
            Files.delete(f);
        }
        assertThat(FoldersAbove.present(outer.toFile())).isEmpty();
    }

    @Test
    @DisplayName("a trusted project opened through a link that lies in a hostile folder: what lies above the link counts too")
    void aboveTheLink() throws Exception {
        Path hostile = Files.createDirectories(home.resolve("hostile"));
        Path link = Files.createSymbolicLink(hostile.resolve("link"), project);
        assertThat(TrustRule.start(link.toFile(), true).starts()).as("nothing above either").isTrue();
        Files.createFile(hostile.resolve("stylelint.config.cjs"));
        var start = TrustRule.start(link.toFile(), true);
        assertThat(start.answer()).isEqualTo(StartAnswer.ABOVE);
        assertThat(start.above()).extracting(Above::folder).containsExactly(hostile.toFile());
        assertThat(TrustRule.start(project.toFile(), true).starts()).as("opened by its own name").isTrue();
        TrustRule.allowAbove(link.toFile(), start.above());
        assertThat(TrustRule.start(link.toFile(), true).starts()).isTrue();
        // a link inside the project that stays in it leads past nothing
        Path within = Files.createSymbolicLink(project.resolve("within"), Files.createDirectories(project.resolve("a/b")));
        assertThat(TrustRule.start(within.toFile(), true).starts()).isTrue();
    }

    @Test
    @DisplayName("a yes on the event thread does not hold it, with a few thousand folders trusted")
    void allowOnTheEventThread() throws Exception {
        Files.createFile(outer.resolve("package.json"));
        for (int i = 0; i < 3000; i++) {
            Path other = Files.createDirectories(home.resolve("other/p" + i));
            TrustRule.storeAsAnOlderVersionDid(other.toFile());
        }
        var shown = TrustRule.start(project.toFile(), true).above();
        AtomicLong took = new AtomicLong();
        SwingUtilities.invokeAndWait(() -> {
            long t = System.nanoTime();
            TrustRule.allowAbove(project.toFile(), shown);
            took.set((System.nanoTime() - t) / 1_000_000);
        });
        assertThat(took.get()).isLessThan(500);
    }
}
