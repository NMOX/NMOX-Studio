package org.nmox.studio.rack.service;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Where git may be spawned without asking (3.5.13): the one question the
 * chip, line blame and the Standup ask, anchored at the repository's root.
 */
class GitMayRunTest {

    @TempDir
    Path tmp;

    private File repo(String name) throws Exception {
        Files.createDirectories(tmp.resolve(name).resolve(".git"));
        return tmp.resolve(name).toFile();
    }

    @Test
    @DisplayName("a trusted project inside an untrusted repository does not make git run: the config is the repository's")
    void theAnchorIsTheRepositoryRoot() throws Exception {
        File root = repo("mono");
        File app = Files.createDirectories(root.toPath().resolve("packages/app")).toFile();
        String elsewhere = tmp.resolve("home").toString();

        assertThat(WorkspaceTrust.gitMayRun(app, elsewhere, app::equals))
                .as("only the sub-folder is trusted: the Standup ran git log here until 3.5.13").isFalse();
        assertThat(WorkspaceTrust.gitMayRun(app, elsewhere, root::equals))
                .as("the repository's root is trusted").isTrue();
        assertThat(WorkspaceTrust.gitMayRun(root, elsewhere, root::equals)).isTrue();
    }

    @Test
    @DisplayName("a folder in no repository has nothing for git to do")
    void noRepositoryNoGit() throws Exception {
        File loose = Files.createDirectories(tmp.resolve("loose")).toFile();
        assertThat(WorkspaceTrust.gitMayRun(loose, tmp.resolve("home").toString(), f -> true)).isFalse();
    }

    @Test
    @DisplayName("a repository rooted at the home folder, or above it, is the user's own: no question, and so no notice")
    void theHomeRepositoryIsTheUsersOwn() throws Exception {
        File home = repo("home");                       // dotfiles kept in git
        File workspace = Files.createDirectories(home.toPath().resolve("NMOX")).toFile();
        assertThat(WorkspaceTrust.gitMayRun(workspace, home.getPath(), f -> false))
                .as("~/NMOX resolves to the home repository").isTrue();

        File clone = Files.createDirectories(home.toPath().resolve("src/stranger/.git")).getParent().toFile();
        assertThat(WorkspaceTrust.gitMayRun(clone, home.getPath(), f -> false))
                .as("a clone under home has a root of its own, and that one is asked about").isFalse();
    }

    @Test
    @DisplayName("above home counts, beside it does not, and neither does a folder inside it")
    void holdsHomeOnAPathBoundary() {
        String home = new File(tmp.toFile(), "Users/david").getPath();
        assertThat(WorkspaceTrust.holdsHome(new File(tmp.toFile(), "Users/david"), home)).isTrue();
        assertThat(WorkspaceTrust.holdsHome(new File(tmp.toFile(), "Users"), home)).isTrue();
        assertThat(WorkspaceTrust.holdsHome(new File(tmp.toFile(), "Users/dav"), home))
                .as("a prefix of the name is not a parent").isFalse();
        assertThat(WorkspaceTrust.holdsHome(new File(tmp.toFile(), "Users/david/code"), home)).isFalse();
        assertThat(WorkspaceTrust.holdsHome(new File(tmp.toFile(), "Users/david"), null)).isFalse();
        assertThat(WorkspaceTrust.holdsHome(new File(tmp.toFile(), "Users/david"), " ")).isFalse();
    }

    private File dressed(File at) throws Exception {
        Files.createDirectories(at.toPath().resolve("objects"));
        Files.createDirectories(at.toPath().resolve("refs"));
        Files.writeString(at.toPath().resolve("HEAD"), "ref: refs/heads/main\n");
        Files.writeString(at.toPath().resolve("config"), "[core]\n\tbare = false\n\tfsmonitor = /bin/false\n");
        return at;
    }

    @Test
    @DisplayName("a folder dressed as a bare repository beneath the home repository is its own repository: the home pass does not reach it")
    void aDressedFolderIsItsOwnRoot() throws Exception {
        File home = repo("home");
        File plain = Files.createDirectories(home.toPath().resolve("Downloads/plain")).toFile();
        File dressed = dressed(Files.createDirectories(home.toPath().resolve("Downloads/dressed")).toFile());
        File inside = Files.createDirectories(dressed.toPath().resolve("src")).toFile();

        assertThat(WorkspaceTrust.gitMayRun(plain, home.getPath(), f -> false))
                .as("a plain folder beneath the home repository is the home repository").isTrue();
        assertThat(WorkspaceTrust.gitMayRun(dressed, home.getPath(), f -> false))
                .as("git reads THIS folder's config: measured, its core.fsmonitor ran at attach").isFalse();
        assertThat(WorkspaceTrust.gitMayRun(inside, home.getPath(), f -> false)).isFalse();
        assertThat(WorkspaceTrust.gitMayRun(dressed, home.getPath(), dressed::equals))
                .as("and it is the folder to trust").isTrue();
        assertThat(WorkspaceTrust.gitRootToTrust(inside, home.getPath())).isEqualTo(dressed);
        assertThat(WorkspaceTrust.gitRootToTrust(plain, home.getPath())).as("the person's own: nothing to trust").isNull();
    }

    @Test
    @DisplayName("the home folder itself dressed as a bare repository is not the person's working tree: it is asked about")
    void aDressedHomeIsNotOwn() throws Exception {
        File home = dressed(Files.createDirectories(tmp.resolve("home")).toFile());
        assertThat(WorkspaceTrust.gitMayRun(home, home.getPath(), f -> false)).isFalse();
        assertThat(WorkspaceTrust.gitRootToTrust(home, home.getPath())).isEqualTo(home);
    }

    @Test
    @DisplayName("each half of the dressed-folder reading alone: HEAD beside objects, refs or commondir; never HEAD alone, never the others without HEAD")
    void whatLooksLikeAGitDirectory() throws Exception {
        for (String beside : new String[] {"objects", "refs", "commondir"}) {
            File d = Files.createDirectories(tmp.resolve("with-" + beside)).toFile();
            Files.writeString(d.toPath().resolve("HEAD"), "ref: refs/heads/main\n");
            assertThat(org.nmox.studio.core.util.GitFacts.looksLikeGitDir(d)).as("HEAD alone").isFalse();
            Files.createDirectories(d.toPath().resolve(beside));
            assertThat(org.nmox.studio.core.util.GitFacts.looksLikeGitDir(d)).as("HEAD beside " + beside).isTrue();
            assertThat(WorkspaceTrust.gitRootToTrust(d, tmp.resolve("elsewhere").toString())).isEqualTo(d);
        }
        File headless = Files.createDirectories(tmp.resolve("headless/objects")).getParent().toFile();
        Files.createDirectories(headless.toPath().resolve("refs"));
        assertThat(org.nmox.studio.core.util.GitFacts.looksLikeGitDir(headless)).isFalse();
    }

    @Test
    @DisplayName("an unusable home makes nothing the person's own: ? would resolve against the folder the IDE was started from")
    void anUnusableHomeOwnsNothing() throws Exception {
        File launch = new File("").getAbsoluteFile();
        for (String home : new String[] {null, "", "  ", "?", "relative/home"}) {
            assertThat(WorkspaceTrust.holdsHome(launch, home)).as("home '" + home + "'").isFalse();
            assertThat(WorkspaceTrust.holdsHome(launch.getParentFile(), home)).isFalse();
            assertThat(WorkspaceTrust.isOwnFolder(launch, home)).isFalse();
            assertThat(WorkspaceTrust.isOwnFolder(new File(launch, "?"), home)).isFalse();
            assertThat(WorkspaceTrust.isOwnFolder(new File(new File(launch, "?"), "NMOX"), home)).isFalse();
        }
    }

    @Test
    @DisplayName("the two folders nothing is asked about are home exactly and the default workspace exactly")
    void theOwnFoldersAreExact() throws Exception {
        File home = new File(tmp.toFile(), "Users/david");
        String h = home.getPath();
        assertThat(WorkspaceTrust.isOwnFolder(home, h)).isTrue();
        assertThat(WorkspaceTrust.isOwnFolder(new File(home, "NMOX"), h)).isTrue();
        assertThat(WorkspaceTrust.isOwnFolder(home.getParentFile(), h))
                .as("above home: C:\\ on Windows, /tmp when home is /tmp/x").isFalse();
        assertThat(WorkspaceTrust.isOwnFolder(new File(home, "code"), h)).isFalse();
        assertThat(WorkspaceTrust.isOwnFolder(new File(home, "NMOX/app"), h))
                .as("a project made in the default workspace is trusted on its own").isFalse();
        assertThat(WorkspaceTrust.isOwnFolder(new File(home, "nmox-other"), h)).isFalse();
        assertThat(WorkspaceTrust.isOwnFolder(new File(tmp.toFile(), "Users/dav"), h)).isFalse();
        assertThat(WorkspaceTrust.isOwnFolder(null, h)).isFalse();
        assertThat(new File(h, WorkspaceTrust.DEFAULT_WORKSPACE))
                .as("the name is the rack's own default").isEqualTo(RackService.defaultWorkspaceDir(h));
    }

    @Test
    @DisplayName("the chip, line blame and the Standup ask this question, not the folder's own trust")
    void theThreeSitesAskIt() throws Exception {
        assertThat(org.nmox.studio.rack.GateSources.stripComments(Files.readString(Path.of(
                "src/main/java/org/nmox/studio/rack/service/GitChip.java"))))
                .contains("trusted = WorkspaceTrust::gitMayRun;");
        assertThat(org.nmox.studio.rack.GateSources.stripComments(Files.readString(Path.of(
                "../editor/src/main/java/org/nmox/studio/editor/blame/LineBlame.java"))))
                .contains("trusted = org.nmox.studio.rack.service.WorkspaceTrust::gitMayRun;");
        String board = org.nmox.studio.rack.GateSources.stripComments(Files.readString(Path.of(
                "../ui/src/main/java/org/nmox/studio/ui/tasks/TasksTopComponent.java")));
        int log = board.indexOf("\"git\", \"log\"");
        assertThat(log).isPositive();
        assertThat(board.substring(Math.max(0, log - 400), log))
                .as("the Standup's git log is behind the repository-root question")
                .contains("WorkspaceTrust.gitMayRun(dir)")
                .doesNotContain("WorkspaceTrust.isTrusted(dir)");
    }
}
