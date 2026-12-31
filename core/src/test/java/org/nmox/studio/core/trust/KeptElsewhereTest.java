package org.nmox.studio.core.trust;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.core.trust.TrustRule.StartAnswer;

/**
 * A submodule, or a linked worktree, is the first thing a person opens
 * (3.17.0's review): one question that names the folders whose settings
 * will be read, and one yes. Before, the person said yes and was then told
 * to open and trust another folder, for a submodule a hidden one.
 */
class KeptElsewhereTest {

    @TempDir
    Path tmp;

    private String homeBefore;
    private Path root;
    private Path home;

    @BeforeEach
    void aHomeOfOurOwn() throws Exception {
        homeBefore = System.getProperty("user.home");
        root = tmp.toRealPath();
        home = Files.createDirectory(root.resolve("home"));
        System.setProperty("user.home", home.toString());
        TrustRule.clearForTest();
    }

    @AfterEach
    void restore() throws Exception {
        GitFixtures.over(root);
        TrustRule.clearForTest();
        System.setProperty("user.home", homeBefore);
    }

    /** {@code top} says its git files are in {@code own}, and they say the shared ones are in {@code common}. */
    private static Path points(Path top, Path own, Path common) throws Exception {
        Files.createDirectories(top);
        Files.createDirectories(own);
        Files.createDirectories(common);
        if (!own.equals(top.resolve(".git"))) {
            Files.writeString(top.resolve(".git"), "gitdir: " + own + "\n");
        }
        Files.writeString(own.resolve("commondir"), common + "\n");
        return top;
    }

    /** What is asked about {@code top} where {@code trusted} (null for none) is trusted: "ask+with|kept", "-" for a null, "own" for the ordinary question. */
    private String asksAbout(Path top, Path trusted) {
        KeptElsewhere.Question q = KeptElsewhere.question(top.toFile(),
                part -> trusted != null && part.toPath().startsWith(trusted));
        return q == null ? "own" : name(q.ask()) + "+" + name(q.with()) + "|" + name(q.kept());
    }

    private String name(File folder) {
        return folder == null ? "-" : GitFixtures.slashed(home.relativize(folder.toPath()));
    }

    @Test
    @DisplayName("each half counts: its own files elsewhere, its shared files elsewhere, either half trusted without the other")
    void eachHalf() throws Exception {
        Path a = points(home.resolve("a"), home.resolve("far/x"), home.resolve("a/common"));
        assertThat(asksAbout(a, null)).as("its own files elsewhere").isEqualTo("-+-|far/x");
        Path b = points(home.resolve("b"), home.resolve("b/.git"), home.resolve("far/shared"));
        assertThat(asksAbout(b, null)).as("its shared files elsewhere").isEqualTo("-+-|far/shared");
        Path c = points(home.resolve("c"), home.resolve("c/.git"), home.resolve("c/.git/shared"));
        assertThat(asksAbout(c, null)).as("neither").isEqualTo("own");

        Path d = points(home.resolve("d"), home.resolve("mine/x"), home.resolve("theirs/y"));
        assertThat(asksAbout(d, home.resolve("mine"))).isEqualTo("-+-|theirs/y");
        assertThat(asksAbout(d, home.resolve("theirs"))).isEqualTo("-+-|mine/x");
        assertThat(asksAbout(d, home)).as("both").isEqualTo("own");
    }

    @Test
    @DisplayName("a repository around the folder that does not hold its files is not the one asked about")
    void anotherRepositoryAround() throws Exception {
        Path around = GitFixtures.repository(home.resolve("around"));
        Path main = GitFixtures.repository(home.resolve("main"));
        Path tree = around.resolve("tree");
        GitFixtures.git(main, "worktree", "add", "-q", "--detach", tree.toString());

        assertThat(asksAbout(tree, null)).isEqualTo("around/tree+main|main");
    }

    @Test
    @DisplayName("only a file in a repository's own worktrees folder is believed about a worktree")
    void onlyTheWorktreesFolder() throws Exception {
        Path shared = home.resolve("main/.git");
        for (String folder : List.of("worktrees", "other")) {
            Path tree = points(home.resolve("tree-" + folder), shared.resolve(folder + "/t"), shared);
            Files.writeString(shared.resolve(folder + "/t/gitdir"), tree.resolve(".git") + "\n");
        }
        assertThat(asksAbout(home.resolve("tree-worktrees"), null)).isEqualTo("tree-worktrees+main|main");
        assertThat(asksAbout(home.resolve("tree-other"), null)).isEqualTo("-+-|main");
    }

    @Test
    @DisplayName("a folder inside a linked worktree whose files are nothing of that worktree's: the worktree's repository is not brought into it")
    void aStrangerInsideAWorktree() throws Exception {
        Path main = GitFixtures.repository(home.resolve("main"));
        Path tree = home.resolve("tree");
        GitFixtures.git(main, "worktree", "add", "-q", "--detach", tree.toString());
        Path inside = points(tree.resolve("vendor/x"), home.resolve("far/x"), home.resolve("far/x"));

        assertThat(asksAbout(inside, null)).isEqualTo("-+-|far/x");
    }

    @Test
    @DisplayName("the home folder as a linked worktree is not asked about either")
    void theHomeFolderAsAWorktree() throws Exception {
        Path outside = Files.createDirectories(root.resolve("kept/.git"));
        points(home, outside.resolve("worktrees/h"), outside);
        Files.writeString(outside.resolve("worktrees/h/gitdir"), home.resolve(".git") + "\n");

        KeptElsewhere.Question q = KeptElsewhere.question(home.toFile(), part -> false);

        assertThat(q.ask()).isNull();
        assertThat(q.kept()).isEqualTo(root.resolve("kept").toFile());
    }

    @Test
    @DisplayName("a repository is known by the folder that holds the outermost .git, a bare one by its own")
    void theHolder() {
        assertThat(KeptElsewhere.holder(new File("/w/super/.git/modules/a/modules/b"))).isEqualTo(new File("/w/super"));
        assertThat(KeptElsewhere.holder(new File("/w/main/.git"))).isEqualTo(new File("/w/main"));
        assertThat(KeptElsewhere.holder(new File("/w/proj/.bare"))).isEqualTo(new File("/w/proj/.bare"));
    }

    @Test
    @DisplayName("the mark that parts a list of folders (a colon; a semicolon on Windows) in the path and no repository anywhere: an ordinary folder, and it starts")
    void aColonAlone() throws Exception {
        Path app = Files.createDirectories(home.resolve("a" + File.pathSeparator + "b/app"));
        TrustRule.trust(app.toFile());

        assertThat(TrustRule.start(app.toFile(), true).answer()).isEqualTo(StartAnswer.STARTS);
    }
}
