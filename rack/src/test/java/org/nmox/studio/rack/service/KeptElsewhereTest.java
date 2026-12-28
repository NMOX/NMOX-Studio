package org.nmox.studio.rack.service;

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
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.rack.service.WorkspaceTrust.StartAnswer;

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
    private final List<String> asked = new CopyOnWriteArrayList<>();
    private final List<String> words = new CopyOnWriteArrayList<>();
    private final List<String> said = new CopyOnWriteArrayList<>();

    @BeforeEach
    void aHomeOfOurOwn() throws Exception {
        homeBefore = System.getProperty("user.home");
        root = tmp.toRealPath();
        home = Files.createDirectory(root.resolve("home"));
        System.setProperty("user.home", home.toString());
        WorkspaceTrust.clearForTest();
        SpokenRefusal.heard = said::add;
        WorkspaceTrust.question = folder -> {
            asked.add(GitFixtures.slashed(home.relativize(folder.toPath())));
            // without the marks and line breaks that a path is drawn with
            words.add(WorkspaceTrust.wordsFor(folder, null).replace("<br>\u200E", "").replace("\u200E", ""));
            return WorkspaceTrust.answeredYes(folder);
        };
    }

    @AfterEach
    void restore() throws Exception {
        GitFixtures.over(root);
        SpokenRefusal.resetHeard();
        WorkspaceTrust.resetQuestion();
        WorkspaceTrust.clearForTest();
        System.setProperty("user.home", homeBefore);
    }

    /** {@code sup} with {@code lib} added to it as a submodule at {@code at}. */
    private Path submodule(Path sup, Path lib, String at) throws Exception {
        GitFixtures.git(sup, "-c", "protocol.file.allow=always", "submodule", "add", "-q", GitFixtures.slashed(lib), at);
        GitFixtures.git(sup, "-c", "user.email=a@b", "-c", "user.name=a", "commit", "-q", "-m", "sub");
        return sup.resolve(at);
    }

    /** One question, about {@code about}, and after its yes a tool starts and nothing more is asked. */
    private void oneYes(Path opened, String about) {
        assertThat(WorkspaceTrust.start(opened.toFile(), true).answer()).isEqualTo(StartAnswer.ASK);

        assertThat(WorkspaceTrust.requestTrust(opened.toFile())).isTrue();

        assertThat(asked).containsExactly(about);
        assertThat(WorkspaceTrust.start(opened.toFile(), true).answer()).isEqualTo(StartAnswer.STARTS);
        assertThat(WorkspaceTrust.gitMayRun(opened.toFile())).isTrue();
        assertThat(WorkspaceTrust.requestTrust(opened.toFile())).isTrue();
        assertThat(asked).as("and never a second question").hasSize(1);
        assertThat(said).isEmpty();
        assertThat(words).noneMatch(text -> text.contains(".git/"));
    }

    @Test
    @DisplayName("a submodule: asked about the project around it, whose yes covers both")
    void aSubmoduleOpenedFirst() throws Exception {
        Path sup = GitFixtures.repository(home.resolve("work/super"));
        Path sub = submodule(sup, GitFixtures.repository(root.resolve("lib")), "sub");

        oneYes(sub, "work/super");
    }

    @Test
    @DisplayName("a folder inside a submodule, and a submodule of a submodule: the outermost project")
    void deeperSubmodules() throws Exception {
        Path inner = GitFixtures.repository(root.resolve("inner"));
        Path lib = GitFixtures.repository(root.resolve("lib"));
        submodule(lib, inner, "deep");
        Path sup = GitFixtures.repository(home.resolve("work/super"));
        Path sub = submodule(sup, lib, "sub");
        GitFixtures.git(sub, "-c", "protocol.file.allow=always", "submodule", "update", "-q", "--init");

        oneYes(Files.createDirectories(sub.resolve("deep/src")), "work/super");
    }

    @Test
    @DisplayName("a linked worktree: one question names the worktree and the main repository, and its yes covers both")
    void aLinkedWorktreeOpenedFirst() throws Exception {
        Path main = GitFixtures.repository(home.resolve("work/main"));
        Path tree = home.resolve("work/feature");
        GitFixtures.git(main, "worktree", "add", "-q", "--detach", tree.toString());

        oneYes(tree, "work/feature");

        assertThat(words).singleElement().asString().contains(tree.toString()).contains(main.toString());
        assertThat(WorkspaceTrust.isTrusted(main.toFile())).isTrue();
    }

    @Test
    @DisplayName("a folder inside a linked worktree: asked about the worktree")
    void insideALinkedWorktree() throws Exception {
        Path main = GitFixtures.repository(home.resolve("work/main"));
        Path tree = home.resolve("work/feature");
        GitFixtures.git(main, "worktree", "add", "-q", "--detach", tree.toString());

        oneYes(Files.createDirectories(tree.resolve("packages/app")), "work/feature");
    }

    @Test
    @DisplayName("a linked worktree of a main repository that is trusted already: the ordinary question, about the worktree")
    void aWorktreeOfATrustedRepository() throws Exception {
        Path main = GitFixtures.repository(home.resolve("work/main"));
        Path tree = home.resolve("work/feature");
        GitFixtures.git(main, "worktree", "add", "-q", "--detach", tree.toString());
        WorkspaceTrust.trust(main.toFile());

        oneYes(tree, "work/feature");

        assertThat(words).singleElement().asString().doesNotContain(main.toString());
    }

    @Test
    @DisplayName("a worktree of a bare repository beside it: both named, one yes")
    void aWorktreeOfABareRepository() throws Exception {
        Path proj = Files.createDirectories(home.resolve("work/proj"));
        GitFixtures.git(proj, "clone", "-q", "--bare", GitFixtures.slashed(GitFixtures.repository(root.resolve("lib"))), ".bare");
        GitFixtures.git(proj.resolve(".bare"), "worktree", "add", "-q", "--detach", proj.resolve("main").toString());

        oneYes(proj.resolve("main"), "work/proj/main");

        assertThat(words).singleElement().asString().contains(proj.resolve(".bare").toString());
    }

    @Test
    @DisplayName("a submodule inside a linked worktree: asked about the worktree, with the main repository")
    void aSubmoduleInALinkedWorktree() throws Exception {
        Path main = GitFixtures.repository(home.resolve("work/main"));
        submodule(main, GitFixtures.repository(root.resolve("lib")), "sub");
        Path tree = home.resolve("work/feature");
        GitFixtures.git(main, "worktree", "add", "-q", "--detach", tree.toString());
        GitFixtures.git(tree, "-c", "protocol.file.allow=always", "submodule", "update", "-q", "--init");

        oneYes(tree.resolve("sub"), "work/feature");
    }

    @Test
    @DisplayName("a yes from an earlier version to the submodule alone: asked about the project around it, never told to open .git/modules")
    void aSubmoduleTrustedAlone() throws Exception {
        Path sup = GitFixtures.repository(home.resolve("work/super"));
        Path sub = submodule(sup, GitFixtures.repository(root.resolve("lib")), "sub");
        WorkspaceTrust.trust(sub.toFile());

        oneYes(sub, "work/super");
    }

    @Test
    @DisplayName("a stranger's .git file that points at a repository of the person's: that repository is not put into a question, nothing is asked, nothing starts")
    void aPointerThatClaimsTheirRepository() throws Exception {
        Path mine = GitFixtures.repository(home.resolve("work/mine"));
        Path real = home.resolve("work/feature");
        GitFixtures.git(mine, "worktree", "add", "-q", "--detach", real.toString());
        for (String target : List.of(".git", ".git/worktrees/feature")) {
            Path theirs = Files.createDirectories(home.resolve("Downloads/theirs"));
            Files.writeString(theirs.resolve(".git"), "gitdir: " + mine.resolve(target) + "\n");
            said.clear();

            assertThat(WorkspaceTrust.requestTrust(theirs.toFile())).as(target).isFalse();

            assertThat(asked).as(target).isEmpty();
            assertThat(said).as(target).singleElement().asString()
                    .contains("its git repository is kept in " + mine + ", which you have not trusted");
        }
    }

    @Test
    @DisplayName("a stranger's folder whose own files claim to be a worktree of the person's repository: that repository does not know it")
    void aWorktreeTheRepositoryDoesNotKnow() throws Exception {
        Path mine = GitFixtures.repository(home.resolve("work/mine"));
        Path theirs = Files.createDirectories(home.resolve("Downloads/theirs"));
        // the look of a worktree's entry, made beside the folder: git's own is inside the main repository
        Path entry = Files.createDirectories(home.resolve("Downloads/fake/worktrees/x"));
        Files.writeString(entry.resolve("commondir"), mine.resolve(".git") + "\n");
        Files.writeString(entry.resolve("gitdir"), theirs.resolve(".git") + "\n");
        Files.writeString(entry.resolve("HEAD"), "ref: refs/heads/main\n");
        Files.writeString(theirs.resolve(".git"), "gitdir: " + entry + "\n");

        assertThat(WorkspaceTrust.requestTrust(theirs.toFile())).isFalse();

        assertThat(asked).isEmpty();
        assertThat(said).singleElement().asString().contains(mine.toString());
    }

    @Test
    @DisplayName("a worktree of a repository at the home folder: nothing is asked, and nobody is told to trust the home folder")
    void aWorktreeOfTheHomeRepository() throws Exception {
        GitFixtures.repository(home);
        Path tree = home.resolve("work/feature");
        GitFixtures.git(home, "worktree", "add", "-q", "--detach", tree.toString());

        assertThat(WorkspaceTrust.requestTrust(tree.toFile())).isFalse();

        assertThat(asked).isEmpty();
        assertThat(said).singleElement().asString().contains("never trusted as a whole").doesNotContain("and trust it");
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
    @DisplayName("Keep Safe to the question about two folders: neither is trusted")
    void keepSafeIsForBoth() throws Exception {
        Path main = GitFixtures.repository(home.resolve("work/main"));
        Path tree = home.resolve("work/feature");
        GitFixtures.git(main, "worktree", "add", "-q", "--detach", tree.toString());
        WorkspaceTrust.question = folder -> false;

        assertThat(WorkspaceTrust.requestTrust(tree.toFile())).isFalse();

        assertThat(WorkspaceTrust.isTrusted(tree.toFile())).isFalse();
        assertThat(WorkspaceTrust.isTrusted(main.toFile())).isFalse();
    }

    @Test
    @DisplayName("a repository is known by the folder that holds the outermost .git, a bare one by its own")
    void theHolder() {
        assertThat(KeptElsewhere.holder(new File("/w/super/.git/modules/a/modules/b"))).isEqualTo(new File("/w/super"));
        assertThat(KeptElsewhere.holder(new File("/w/main/.git"))).isEqualTo(new File("/w/main"));
        assertThat(KeptElsewhere.holder(new File("/w/proj/.bare"))).isEqualTo(new File("/w/proj/.bare"));
    }

    // ---- names git cannot be told ----

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "LAW_DOES_NOT_APPLY: no name there can hold a line break")
    @DisplayName("a line break in the path of a repository: the sentence says to rename the folder, not to try again")
    void aLineBreakInThePath() throws Exception {
        Path odd = GitFixtures.repository(home.resolve("two\nlines/app"));
        WorkspaceTrust.trust(odd.toFile());

        assertThat(WorkspaceTrust.requestTrust(odd.toFile())).isFalse();

        assertThat(said).singleElement().asString().contains("line break").contains("Rename that folder").contains("two\uFFFDlines").doesNotContain("\n");
    }

    @Test
    @DisplayName("the mark that parts a list of folders (a colon; a semicolon on Windows) in the path above the trusted folder: git cannot be kept from the repository above, so that one is asked about, and where nobody may be the sentence says to rename")
    void aColonInThePath() throws Exception {
        String mark = File.pathSeparator;
        Path above = GitFixtures.repository(home.resolve("jobs"));
        Path app = Files.createDirectories(above.resolve("a" + mark + "b/app"));
        WorkspaceTrust.trust(app.toFile());
        assertThat(WorkspaceTrust.start(app.toFile(), true).answer()).isEqualTo(StartAnswer.ASK);
        assertThat(WorkspaceTrust.start(app.toFile(), true).folder()).isEqualTo(above.toFile());

        GitFixtures.repository(home);
        Path other = Files.createDirectories(home.resolve("c" + mark + "d/app"));
        WorkspaceTrust.trust(other.toFile());
        assertThat(WorkspaceTrust.mayStart(other.toFile())).as("git would use the home folder's repository from here").isFalse();
        assertThat(WorkspaceTrust.requestTrust(other.toFile())).isFalse();
        assertThat(asked).isEmpty();
        assertThat(said).singleElement().asString().contains("\u201cc" + mark + "d\u201d").contains("Rename that folder")
                .doesNotContain("trust");
    }

    @Test
    @DisplayName("the mark that parts a list of folders (a colon; a semicolon on Windows) in the path and no repository anywhere: an ordinary folder, and it starts")
    void aColonAlone() throws Exception {
        Path app = Files.createDirectories(home.resolve("a" + File.pathSeparator + "b/app"));
        WorkspaceTrust.trust(app.toFile());

        assertThat(WorkspaceTrust.start(app.toFile(), true).answer()).isEqualTo(StartAnswer.STARTS);
    }
}
