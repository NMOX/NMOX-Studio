package org.nmox.studio.core.process;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * What every process the IDE starts carries for git (3.17.0):
 * {@link ProcessSupport#startIn}, {@link ProcessSupport#gitFence} and
 * {@link ProcessSupport#keepsInherited}, and then the git on this machine
 * under exactly those variables, with marker files, in the four shapes the
 * design was measured in.
 *
 * <p>The git cases are the measurements kept as tests: each has a control
 * that shows the fixture bites without the fence, so a pass means the
 * fence did it. Two of them pin what the fence does NOT do, because the
 * rest of the design stands on knowing it: a tool's own {@code -c} on
 * git's command line wins over the environment, and a folder whose
 * {@code .git} points elsewhere is found whatever the ceiling.
 *
 * <p>All of it runs on Windows too (3.24.1), where the ceiling is a path
 * with a drive letter and git runs the program through its own {@code sh}.
 * That {@code sh} reads a backslash as an escape, so a path written into a
 * script or a setting has {@code /} in it, and what git prints is compared
 * as a file.
 */
class GitFenceTest {

    @TempDir
    Path tmp;

    // ---- which of the IDE's own GIT_* variables reach a child ----

    @ParameterizedTest
    @ValueSource(strings = {"GIT_DIR", "GIT_WORK_TREE", "GIT_COMMON_DIR", "GIT_INDEX_FILE", "GIT_OBJECT_DIRECTORY",
        "GIT_ALTERNATE_OBJECT_DIRECTORIES", "GIT_NAMESPACE", "GIT_CONFIG", "GIT_CONFIG_COUNT", "GIT_CONFIG_KEY_0",
        "GIT_CONFIG_VALUE_0", "GIT_CONFIG_GLOBAL", "GIT_CONFIG_SYSTEM", "GIT_CONFIG_NOSYSTEM", "GIT_CONFIG_PARAMETERS",
        "GIT_CEILING_DIRECTORIES", "GIT_DISCOVERY_ACROSS_FILESYSTEM", "GIT_TRACE", "GIT_TEMPLATE_DIR",
        "GIT_EXTERNAL_DIFF", "GIT_ATTR_SOURCE", "GIT_SHALLOW_FILE", "GIT_", "GIT_SOMETHING_NEW", "git_dir"})
    @DisplayName("what points git at a repository, hands it configuration or moves its ceiling is dropped")
    void dropped(String name) {
        assertThat(ProcessSupport.keepsInherited(name)).as(name).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"GIT_AUTHOR_NAME", "GIT_COMMITTER_EMAIL", "GIT_SSH", "GIT_SSH_COMMAND", "GIT_SSL_NO_VERIFY",
        "GIT_HTTP_LOW_SPEED_LIMIT", "GIT_LFS_SKIP_SMUDGE", "GIT_EDITOR", "GIT_SEQUENCE_EDITOR", "GIT_PAGER",
        "GIT_ASKPASS", "GIT_EXEC_PATH", "GIT_MERGE_AUTOEDIT", "GIT_PROXY_COMMAND", "git_editor"})
    @DisplayName("the person's identity, editor, pager and way to a remote are kept: one name per rule, each alone")
    void kept(String name) {
        assertThat(ProcessSupport.keepsInherited(name)).as(name).isTrue();
    }

    @Test
    @DisplayName("startIn sets the folder, drops the inherited variables that are not kept, and adds the fence")
    void startInDropsAndFences() throws Exception {
        Path dir = Files.createDirectory(tmp.resolve("p"));
        ProcessBuilder pb = new ProcessBuilder("true");
        pb.environment().put("GIT_DIR", "/somewhere/.git");
        pb.environment().put("GIT_WORK_TREE", "/somewhere");
        pb.environment().put("GIT_CONFIG_KEY_7", "core.fsmonitor");
        pb.environment().put("Git_Namespace", "in Windows' spelling, which git reads there");
        pb.environment().put("GIT_AUTHOR_NAME", "A Person");
        pb.environment().put("NOT_GITS", "stays");

        assertThat(ProcessSupport.startIn(pb, dir.toFile())).isSameAs(pb);

        assertThat(pb.directory()).isEqualTo(dir.toFile());
        Map<String, String> env = pb.environment();
        assertThat(env).doesNotContainKeys("GIT_DIR", "GIT_WORK_TREE", "GIT_CONFIG_KEY_7", "Git_Namespace");
        assertThat(env).containsEntry("GIT_AUTHOR_NAME", "A Person").containsEntry("NOT_GITS", "stays");
        assertThat(env).containsAllEntriesOf(ProcessSupport.gitFence(dir.toFile()));
        assertThat(env).containsEntry("GIT_CEILING_DIRECTORIES", dir.toRealPath().toString());
    }

    @Test
    @DisplayName("a folder reached through a link: the ceiling is the folder the link leads to")
    void theCeilingIsTheRealFolder() throws Exception {
        Path real = Files.createDirectory(tmp.resolve("real"));
        Path link = tmp.resolve("link");
        try {
            Files.createSymbolicLink(link, real);
        } catch (UnsupportedOperationException | java.io.IOException noLinks) {
            org.junit.jupiter.api.Assumptions.abort("no symbolic links here: " + noLinks);
        }

        assertThat(ProcessSupport.gitFence(link.toFile()))
                .containsEntry("GIT_CEILING_DIRECTORIES", real.toRealPath().toString());
    }

    @Test
    @DisplayName("no folder named: the neutral one, fenced like any other; and builder() hands that out")
    void noFolderIsTheNeutralOne() {
        ProcessBuilder pb = ProcessSupport.startIn(new ProcessBuilder("true"), null);
        assertThat(pb.directory()).isEqualTo(ProcessSupport.neutralDir());
        assertThat(pb.environment()).containsKey("GIT_CEILING_DIRECTORIES");

        ProcessBuilder built = ProcessSupport.builder(List.of("true"));
        assertThat(built.directory()).isEqualTo(ProcessSupport.neutralDir());
        assertThat(built.environment()).containsEntry("GIT_CONFIG_KEY_0", "core.fsmonitor")
                .containsEntry("GIT_CONFIG_VALUE_0", "false").containsEntry("GIT_TERMINAL_PROMPT", "0");
    }

    // ---- the fence's shape ----

    @Test
    @DisplayName("nobody trusted a folder around it: the ceiling is the folder itself, and one setting")
    void fenceWithNoTrustedFolder() throws Exception {
        File real = Files.createDirectory(tmp.resolve("made")).toRealPath().toFile();

        assertThat(ProcessSupport.gitFence(real, null)).containsExactly(
                Map.entry("GIT_TERMINAL_PROMPT", "0"),
                Map.entry("GIT_CEILING_DIRECTORIES", real.getPath()),
                Map.entry("GIT_CONFIG_COUNT", "1"),
                Map.entry("GIT_CONFIG_KEY_0", "core.fsmonitor"),
                Map.entry("GIT_CONFIG_VALUE_0", "false"));
    }

    @Test
    @DisplayName("inside a trusted folder: the ceiling is that folder's PARENT, wherever inside the start is")
    void fenceInsideATrustedFolder() throws Exception {
        File root = Files.createDirectories(tmp.resolve("code/app")).toRealPath().toFile();
        File deep = Files.createDirectories(root.toPath().resolve("src/main")).toFile();

        Map<String, String> fence = ProcessSupport.gitFence(deep, root);

        assertThat(fence).containsEntry("GIT_CEILING_DIRECTORIES", root.getParentFile().getPath())
                .containsEntry("GIT_CONFIG_COUNT", "1").doesNotContainKey("GIT_CONFIG_KEY_1");
    }

    @Test
    @DisplayName("a .git entry at or above the ceiling adds the second setting, and only then")
    void fenceInsideARepositoryNobodyWasAskedAbout() throws Exception {
        File outer = Files.createDirectories(tmp.resolve("outer")).toRealPath().toFile();
        Files.createDirectory(outer.toPath().resolve(".git"));
        File root = Files.createDirectories(outer.toPath().resolve("deeper/notes")).toFile();

        assertThat(ProcessSupport.gitFence(root, root)).containsExactly(
                Map.entry("GIT_TERMINAL_PROMPT", "0"),
                Map.entry("GIT_CEILING_DIRECTORIES", root.getParentFile().getPath()),
                Map.entry("GIT_CONFIG_COUNT", "2"),
                Map.entry("GIT_CONFIG_KEY_0", "core.fsmonitor"),
                Map.entry("GIT_CONFIG_VALUE_0", "false"),
                Map.entry("GIT_CONFIG_KEY_1", "diff.ignoreSubmodules"),
                Map.entry("GIT_CONFIG_VALUE_1", "dirty"));
        // a tool with no folder of its own, started in a home folder kept in git
        assertThat(ProcessSupport.gitFence(outer, null)).containsEntry("GIT_CONFIG_COUNT", "2");
        // the trusted folder's OWN repository is not one "above": the person's submodules still report
        File mine = Files.createDirectories(tmp.resolve("mine")).toRealPath().toFile();
        Files.createDirectory(mine.toPath().resolve(".git"));
        assertThat(ProcessSupport.gitFence(mine, mine)).containsEntry("GIT_CONFIG_COUNT", "1");
    }

    // ---- git itself, under the fence ----

    /** What one git run left: its exit code and what it printed. */
    private record Ran(int exit, String out) {
    }

    /** Runs git in {@code cwd} with no configuration but the repository's own and, on top, {@code fence}. */
    private Ran git(Path cwd, Map<String, String> fence, String... args) throws Exception {
        List<String> argv = new ArrayList<>(List.of("git"));
        argv.addAll(List.of(args));
        ProcessBuilder pb = new ProcessBuilder(argv).directory(cwd.toFile()).redirectErrorStream(true);
        Map<String, String> env = pb.environment();
        env.keySet().removeIf(name -> name.startsWith("GIT_"));
        env.put("GIT_CONFIG_NOSYSTEM", "1");
        env.put("GIT_CONFIG_GLOBAL", ProcessSupport.nullDevice().getPath());
        env.put("LC_ALL", "C");
        env.putAll(fence);
        Path out = Files.createTempFile(tmp, "git", ".out");
        pb.redirectOutput(out.toFile()).redirectInput(ProcessBuilder.Redirect.from(ProcessSupport.nullDevice()));
        Process p = pb.start();
        assertThat(p.waitFor(60, TimeUnit.SECONDS)).as(String.join(" ", argv)).isTrue();
        return new Ran(p.exitValue(), Files.readString(out));
    }

    private Path repository(Path dir) throws Exception {
        Files.createDirectories(dir);
        assertThat(git(dir, Map.of(), "init", "-q", ".").exit()).isZero();
        assertThat(git(dir, Map.of(), "-c", "user.email=a@b", "-c", "user.name=a", "commit", "-q", "--allow-empty",
                "-m", "one").exit()).isZero();
        return dir.toRealPath();
    }

    /** {@code path} as git, its configuration files and its {@code sh} read it on every system. */
    private static String slashed(Path path) {
        return path.toString().replace(File.separatorChar, '/');
    }

    /** The folder git printed: one folder has more than one spelling on Windows. */
    private static Path printed(Ran git) throws Exception {
        return Path.of(git.out().strip()).toRealPath();
    }

    /** A program that leaves {@code marker} behind when it is run: its path, for a git setting. */
    private String program(String name, Path marker) throws Exception {
        Path program = tmp.resolve(name + ".sh");
        Files.writeString(program, "#!/bin/sh\necho ran >> '" + slashed(marker) + "'\n");
        assertThat(program.toFile().setExecutable(true)).isTrue();
        return slashed(program);
    }

    @Test
    @DisplayName("(i) a trusted folder inside somebody else's repository: git finds no repository, and that repository's program is not run")
    void aTrustedFolderInsideAnUntrustedRepository() throws Exception {
        Path outer = repository(tmp.resolve("outer"));
        Path marker = tmp.resolve("MARK-outer");
        git(outer, Map.of(), "config", "core.fsmonitor", program("outer", marker));
        Path notes = Files.createDirectories(outer.resolve("notes"));

        // the control: without the fence, a status in notes runs the outer repository's program
        assertThat(git(notes, Map.of(), "status", "--short").exit()).isZero();
        assertThat(marker).as("the fixture bites").exists();
        Files.delete(marker);

        Ran fenced = git(notes, ProcessSupport.gitFence(notes.toFile(), notes.toFile()), "status", "--short");

        assertThat(fenced.exit()).isEqualTo(128);
        assertThat(fenced.out()).contains("not a git repository");
        assertThat(marker).doesNotExist();
    }

    @Test
    @DisplayName("(i) the ceiling half alone: with the setting and no ceiling the outer repository is still found")
    void theCeilingIsWhatHidesTheOuterRepository() throws Exception {
        Path outer = repository(tmp.resolve("outer"));
        Path notes = Files.createDirectories(outer.resolve("notes"));
        Map<String, String> noCeiling = new java.util.LinkedHashMap<>(
                ProcessSupport.gitFence(notes.toFile(), notes.toFile()));
        noCeiling.remove("GIT_CEILING_DIRECTORIES");

        assertThat(printed(git(notes, noCeiling, "rev-parse", "--show-toplevel"))).isEqualTo(outer);
    }

    @Test
    @DisplayName("(ii) a trusted repository: status works, and the program its own configuration names is not run, by any of three routes")
    void aTrustedRepositorysOwnProgramIsNotRun() throws Exception {
        Path repo = repository(tmp.resolve("mine"));
        Path marker = tmp.resolve("MARK-mine");
        String program = program("mine", marker);
        Map<String, String> fence = ProcessSupport.gitFence(repo.toFile(), repo.toFile());

        // the repository's own configuration
        git(repo, Map.of(), "config", "core.fsmonitor", program);
        assertThat(git(repo, Map.of(), "status", "--short").exit()).isZero();
        assertThat(marker).as("the fixture bites").exists();
        Files.delete(marker);
        assertThat(git(repo, fence, "status", "--short").exit()).isZero();
        assertThat(marker).doesNotExist();

        // a file the configuration includes
        git(repo, Map.of(), "config", "--unset", "core.fsmonitor");
        Path included = tmp.resolve("inc.cfg");
        Files.writeString(included, "[core]\n\tfsmonitor = " + program + "\n");
        git(repo, Map.of(), "config", "include.path", slashed(included));
        assertThat(git(repo, Map.of(), "status", "--short").exit()).isZero();
        assertThat(marker).as("the included file bites").exists();
        Files.delete(marker);
        assertThat(git(repo, fence, "status", "--short").exit()).isZero();
        assertThat(marker).doesNotExist();

        // the worktree's own configuration, which git reads after the repository's
        git(repo, Map.of(), "config", "--unset", "include.path");
        git(repo, Map.of(), "config", "extensions.worktreeConfig", "true");
        git(repo, Map.of(), "config", "--worktree", "core.fsmonitor", program);
        assertThat(git(repo, Map.of(), "status", "--short").exit()).isZero();
        assertThat(marker).as("the worktree configuration bites").exists();
        Files.delete(marker);
        assertThat(git(repo, fence, "status", "--short").exit()).isZero();
        assertThat(marker).doesNotExist();
    }

    @Test
    @DisplayName("(ii) the setting half alone: with the ceiling and no setting the repository's program runs")
    void theSettingIsWhatStopsTheProgram() throws Exception {
        Path repo = repository(tmp.resolve("mine"));
        Path marker = tmp.resolve("MARK-mine");
        git(repo, Map.of(), "config", "core.fsmonitor", program("mine", marker));

        git(repo, Map.of("GIT_CEILING_DIRECTORIES", repo.getParent().toString()), "status", "--short");

        assertThat(marker).exists();
    }

    @Test
    @DisplayName("NOT covered, and pinned: a tool's own -c on git's command line wins over the environment")
    void aCommandLineSettingWinsOverTheFence() throws Exception {
        Path repo = repository(tmp.resolve("mine"));
        Path marker = tmp.resolve("MARK-cmdline");
        String program = program("cmdline", marker);
        Map<String, String> fence = ProcessSupport.gitFence(repo.toFile(), repo.toFile());

        git(repo, fence, "-c", "core.fsmonitor=" + program, "status", "--short");

        assertThat(marker).as("git reads its command line above the environment: a tool that does this is its own").exists();
        assertThat(git(repo, fence, "-c", "core.fsmonitor=" + program, "config", "--show-origin", "core.fsmonitor").out())
                .startsWith("command line:");
    }

    @Test
    @DisplayName("NOT covered, and pinned: (iii) a worktree and (iv) a .git pointer are found whatever the ceiling, which is why such a folder is not started in")
    void aPointerIsFoundWhateverTheCeiling() throws Exception {
        Path elsewhere = repository(tmp.resolve("elsewhere/repo"));
        Path worktree = tmp.toRealPath().resolve("trusted/wt");
        Files.createDirectories(worktree.getParent());
        assertThat(git(elsewhere, Map.of(), "worktree", "add", "-q", slashed(worktree), "-b", "side").exit()).isZero();
        Path pointer = Files.createDirectories(tmp.toRealPath().resolve("trusted/pointer"));
        Files.writeString(pointer.resolve(".git"), "gitdir: " + slashed(elsewhere.resolve(".git")) + "\n");

        Ran inWorktree = git(worktree, ProcessSupport.gitFence(worktree.toFile(), worktree.toFile()),
                "rev-parse", "--git-common-dir");
        Ran atPointer = git(pointer, ProcessSupport.gitFence(pointer.toFile(), pointer.toFile()),
                "rev-parse", "--absolute-git-dir");

        assertThat(printed(inWorktree)).isEqualTo(elsewhere.resolve(".git"));
        assertThat(printed(atPointer)).isEqualTo(elsewhere.resolve(".git"));
    }

    @Test
    @DisplayName("a home folder kept in git that has recorded a clone: a status asked AT home starts nothing of the clone's under the second setting")
    void aRecordedCloneIsNotEntered() throws Exception {
        Path home = repository(tmp.resolve("home"));
        Path clone = repository(home.resolve("Downloads/clone"));
        Files.writeString(clone.resolve("f.txt"), "hi\n");
        Files.writeString(clone.resolve(".gitattributes"), "*.txt filter=theirs\n");
        git(clone, Map.of(), "add", "-A");
        git(clone, Map.of(), "-c", "user.email=a@b", "-c", "user.name=a", "commit", "-q", "-m", "two");
        git(home, Map.of(), "add", "-A"); // what a person's "add everything" leaves: the index records the clone
        Path marker = tmp.resolve("MARK-clone");
        git(clone, Map.of(), "config", "filter.theirs.clean", program("clone", marker) + "; cat");
        // the same length: git cannot tell by size, so it reads the file through the clone's filter
        Files.writeString(clone.resolve("f.txt"), "ho\n");
        Path notes = Files.createDirectories(home.resolve("notes"));

        // the control: the first setting alone, as a tool that walked up to home by itself would run git there
        Map<String, String> one = new java.util.LinkedHashMap<>(ProcessSupport.gitFence(notes.toFile(), notes.toFile()));
        one.put("GIT_CONFIG_COUNT", "1");
        assertThat(git(home, one, "status", "--porcelain").exit()).isZero();
        assertThat(marker).as("the fixture bites: git started a git inside the clone, under the clone's configuration").exists();
        Files.delete(marker);

        Map<String, String> fence = ProcessSupport.gitFence(notes.toFile(), notes.toFile());
        assertThat(fence).containsEntry("GIT_CONFIG_COUNT", "2");
        Ran status = git(home, fence, "status", "--porcelain");

        assertThat(status.exit()).isZero();
        assertThat(status.out()).contains("Downloads/clone");
        assertThat(marker).doesNotExist();
    }
}
