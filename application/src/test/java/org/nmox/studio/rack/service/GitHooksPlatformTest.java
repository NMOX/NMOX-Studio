package org.nmox.studio.rack.service;

import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.transport.URIish;
import org.eclipse.jgit.util.SystemReader;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/** The six commands of the git window that run hooks and open no commit window (ledger 166). */
class GitHooksPlatformTest {

    private static URLClassLoader platform;

    @TempDir
    Path dir;

    private Path work;
    private SystemReader before;
    private final List<String> asked = new ArrayList<>();
    private boolean answer;

    @BeforeAll
    static void thePackagedModules() throws Exception {
        platform = PlatformGit.modules();
    }

    @AfterAll
    static void closed() throws Exception {
        platform.close();
    }

    /** main and side each have a commit the other has not; origin has side. */
    @BeforeEach
    void aRepository() throws Exception {
        before = SystemReader.getInstance();
        SystemReader.setInstance(new PlatformGit.NobodysSettings(before, dir.resolve("settings")));
        CommitHooks.loader = () -> platform;
        CommitHooks.question = (folder, words) -> {
            asked.add(folder + "|" + words);
            return answer;
        };
        work = Files.createDirectories(dir.resolve("work")).toRealPath();
        Path origin = Files.createDirectories(dir.resolve("origin")).toRealPath();
        Git.init().setBare(true).setInitialBranch("main").setDirectory(origin.toFile()).call().close();
        try (Git git = Git.init().setInitialBranch("main").setDirectory(work.toFile()).call()) {
            commit(git, "a.txt");
            git.checkout().setCreateBranch(true).setName("side").call();
            commit(git, "side.txt");
            git.remoteAdd().setName("origin").setUri(new URIish(origin.toUri().toString())).call();
            git.push().setRemote("origin").add("side").call();
            git.checkout().setName("main").call();
            commit(git, "main.txt");
        }
        for (String name : List.of("pre-commit", "commit-msg", "post-commit", "pre-push")) {
            PlatformGit.hook(work.resolve(".git/hooks"), name, dir.resolve("ran"));
        }
    }

    private void commit(Git git, String file) throws Exception {
        Files.writeString(work.resolve(file), file);
        git.add().addFilepattern(file).call();
        git.commit().setMessage(file).setAuthor("a", "a@example.invalid").setCommitter("a", "a@example.invalid").call();
    }

    @AfterEach
    void theirSettingsAgain() {
        CommitHooks.resetForTest();
        SystemReader.setInstance(before);
    }

    private void run(String command) throws Exception {
        switch (command) {
            case "merge" -> PlatformGit.call(platform, work, "merge", "side");
            case "revert" -> PlatformGit.call(platform, work, "revert", "HEAD", "back", true);
            case "cherry-pick" -> PlatformGit.call(platform, work, "cherryPick",
                    constant("CherryPickOperation", "BEGIN"), new String[]{"side"});
            case "rebase" -> PlatformGit.call(platform, work, "rebase", constant("RebaseOperationType", "BEGIN"), "side");
            case "pull" -> PlatformGit.call(platform, work, "pull", "origin",
                    List.of("refs/heads/side:refs/remotes/origin/side"), "origin/side");
            case "push" -> PlatformGit.call(platform, work, "push", "origin",
                    List.of("refs/heads/main:refs/heads/main"), List.of());
            default -> throw new IllegalArgumentException(command);
        }
    }

    private static Object constant(String type, String name) throws Exception {
        return platform.loadClass("org.netbeans.libs.git.GitClient$" + type).getField(name).get(null);
    }

    @ParameterizedTest
    @ValueSource(strings = {"merge", "revert", "cherry-pick", "rebase", "pull", "push"})
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "LAW_DOES_NOT_APPLY: JGit runs no hook on Windows unless Cygwin is on the PATH")
    @DisplayName("a No runs no hook of an untrusted repository")
    void aNoRunsNothing(String command) throws Exception {
        try {
            run(command);
        } catch (java.lang.reflect.InvocationTargetException refused) {
            // most of them end with it
        }
        assertThat(PlatformGit.lines(dir.resolve("ran"))).isEmpty();
        assertThat(asked).hasSize(1);
    }
}
