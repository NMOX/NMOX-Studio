package org.nmox.studio.rack.service;

import java.io.File;
import java.lang.classfile.ClassFile;
import java.lang.classfile.CodeElement;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.stream.Stream;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.Status;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.RepositoryState;
import org.eclipse.jgit.transport.URIish;
import org.eclipse.jgit.util.SystemReader;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchException;

/**
 * {@link HookGate} against the platform that ships: the six commands of the
 * git window that run hooks and open no commit window, through the client the
 * window calls and with hooks that are there (ledger 166).
 */
class GitHooksPlatformTest {

    private static final String NO_HOOKS_ON_WINDOWS = "LAW_DOES_NOT_APPLY: JGit runs no hook on Windows unless Cygwin is on the PATH";

    /** What each command runs of the four hooks that are there. */
    private static final Map<String, List<String>> RUNS = Map.of(
            "merge", List.of("pre-commit", "commit-msg", "post-commit"),
            "revert", List.of("pre-commit", "commit-msg", "post-commit"),
            "cherry-pick", List.of("post-commit"),
            "rebase", List.of("post-commit"),
            "pull", List.of("pre-commit", "commit-msg", "post-commit"),
            "push", List.of("pre-push"));

    private static URLClassLoader platform;

    @TempDir
    Path dir;

    private Path work;
    private Path origin;
    private SystemReader before;
    private final List<String> asked = new ArrayList<>();
    private final List<String> askedOnce = new ArrayList<>();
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
        WorkspaceTrust.clearForTest();
        before = SystemReader.getInstance();
        SystemReader.setInstance(new PlatformGit.NobodysSettings(before, dir.resolve("settings")));
        CommitHooks.loader = () -> platform;
        CommitHooks.question = (folder, words) -> {
            asked.add(folder + "|" + words);
            return answer;
        };
        CommitHooks.once = (folder, words) -> {
            askedOnce.add(folder + "|" + words);
            return answer;
        };
        HookGate.somewhere = (hook, words) -> {
            askedOnce.add(hook + "|" + words);
            return answer;
        };
        RemotePrograms.once = (folder, words) -> {
            askedOnce.add(folder + "|" + words);
            return answer;
        };
        work = Files.createDirectories(dir.resolve("work")).toRealPath();
        origin = Files.createDirectories(dir.resolve("origin")).toRealPath();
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
            hook(name);
        }
        HookGate.stand();
    }

    private void hook(String name) throws Exception {
        PlatformGit.hook(work.resolve(".git/hooks"), name, dir.resolve("ran"));
    }

    private void commit(Git git, String file) throws Exception {
        Files.writeString(work.resolve(file), file);
        git.add().addFilepattern(file).call();
        git.commit().setMessage(file).setAuthor("a", "a@example.invalid").setCommitter("a", "a@example.invalid").call();
    }

    @AfterEach
    void theirSettingsAgain() {
        CommitHooks.resetForTest();
        HookGate.resetForTest();
        RemotePrograms.resetForTest();
        SystemReader.setInstance(before);
        SpokenRefusal.resetHeard();
        WorkspaceTrust.clearForTest();
    }

    /** One press in the git window. */
    private void run(String... commands) throws Exception {
        PlatformGit.asACommand(platform, work, () -> {
            for (String command : commands) {
                git(command);
            }
        });
    }

    private void git(String command) throws Exception {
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
            case "fetch" -> PlatformGit.call(platform, work, "fetch", "origin");
            case "list" -> PlatformGit.call(platform, work, "listRemoteBranches", "origin");
            case "continue" -> PlatformGit.call(platform, work, "rebase", constant("RebaseOperationType", "CONTINUE"), PlatformGit.NONE);
            case "status" -> PlatformGit.call(platform, work, "getStatus", (Object) new File[0]);
            case "checkout" -> PlatformGit.call(platform, work, "checkoutRevision", "side", true);
            case "commit" -> PlatformGit.call(platform, work, "commit", new File[0], "one", PlatformGit.NONE, PlatformGit.NONE);
            default -> throw new IllegalArgumentException(command);
        }
    }

    private static Object constant(String type, String name) throws Exception {
        return platform.loadClass("org.netbeans.libs.git.GitClient$" + type).getField(name).get(null);
    }

    private List<String> ran() throws Exception {
        return PlatformGit.lines(dir.resolve("ran"));
    }

    private String head() throws Exception {
        try (Git git = Git.open(work.toFile())) {
            return git.getRepository().resolve("HEAD").name();
        }
    }

    /** What the git window writes into its window about {@code thrown}. */
    private static String shown(Exception thrown) throws Exception {
        Method message = platform.loadClass("org.netbeans.modules.git.client.GitClientExceptionHandler")
                .getDeclaredMethod("getMessage", Exception.class);
        message.setAccessible(true);
        return (String) message.invoke(null, thrown);
    }

    // ---- yes and no --------------------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {"merge", "revert", "cherry-pick", "rebase", "pull", "push"})
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = NO_HOOKS_ON_WINDOWS)
    @DisplayName("a No runs no hook, is asked for once, and leaves behind what the sentence says")
    void aNoRunsNothing(String command) throws Exception {
        List<String> said = new ArrayList<>();
        SpokenRefusal.heard = said::add;
        String head = head();

        Exception thrown = catchException(() -> run(command));

        assertThat(ran()).isEmpty();
        assertThat(asked).singleElement().asString().startsWith(work + "|");
        for (String hook : List.of("pre-commit", "commit-msg", "post-commit", "pre-push")) {
            assertThat(asked.get(0).contains(".git/hooks/" + hook)).as("%s is named", hook).isEqualTo(RUNS.get(command).contains(hook));
        }
        assertThat(askedOnce).isEmpty();
        try (Git git = Git.open(work.toFile())) {
            RepositoryState state = git.getRepository().getRepositoryState();
            Status status = git.status().call();
            switch (command) {
                case "merge", "pull" -> {
                    assertThat(shown(thrown)).isEqualTo(HookRefused.inLines(Bundle.HookGate_mergeWaits(work.toString())));
                    assertThat(state).isEqualTo(RepositoryState.MERGING_RESOLVED);
                    assertThat(status.getAdded()).containsExactly("side.txt");
                    assertThat(head()).isEqualTo(head);
                }
                case "revert" -> {
                    assertThat(shown(thrown)).isEqualTo(HookRefused.inLines(Bundle.HookGate_revertWaits(work.toString())));
                    assertThat(state.canCommit()).isTrue();
                    assertThat(status.getRemoved()).containsExactly("main.txt");
                    assertThat(head()).isEqualTo(head);
                }
                case "push" -> {
                    assertThat(shown(thrown)).isEqualTo(HookRefused.inLines(Bundle.HookGate_notPushed(work.toString())));
                    try (Git there = Git.open(origin.toFile())) {
                        assertThat(there.getRepository().resolve("main")).as("nothing was sent").isNull();
                    }
                }
                default -> { // the commit is made by then
                    assertThat(thrown).isNull();
                    assertThat(said).containsOnly(Bundle.HookGate_without("post-commit"));
                    assertThat(state).isEqualTo(RepositoryState.SAFE);
                    assertThat(status.isClean()).isTrue();
                    assertThat(head()).isNotEqualTo(head);
                }
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"merge", "revert", "cherry-pick", "rebase", "pull", "push"})
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = NO_HOOKS_ON_WINDOWS)
    @DisplayName("a Yes is one question and runs every hook of the command")
    void aYesRunsThem(String command) throws Exception {
        answer = true;
        run(command);
        assertThat(ran()).isEqualTo(RUNS.get(command));
        assertThat(asked).hasSize(1);
        assertThat(askedOnce).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"merge", "revert", "cherry-pick", "rebase", "pull", "push"})
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = NO_HOOKS_ON_WINDOWS)
    @DisplayName("in a trusted repository the hooks run and nobody is asked")
    void trustedIsNotAsked(String command) throws Exception {
        assertThat(WorkspaceTrust.trust(work.toFile())).isTrue();
        run(command);
        assertThat(ran()).isEqualTo(RUNS.get(command));
        assertThat(asked).isEmpty();
        assertThat(askedOnce).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"merge", "revert", "cherry-pick", "rebase", "pull", "push"})
    @DisplayName("without a hook that would run nobody is asked")
    void noHooksNoQuestion(String command) throws Exception {
        try (Stream<Path> hooks = Files.list(work.resolve(".git/hooks"))) {
            for (Path hook : hooks.toList()) {
                Files.delete(hook);
            }
        }
        run(command);
        assertThat(asked).isEmpty();
        assertThat(askedOnce).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"fetch", "status", "checkout"})
    @DisplayName("what runs no hook asks nothing")
    void theOthersAskNothing(String command) throws Exception {
        run(command);
        assertThat(ran()).isEmpty();
        assertThat(asked).isEmpty();
        assertThat(askedOnce).isEmpty();
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = NO_HOOKS_ON_WINDOWS)
    @DisplayName("a rebase that goes on after a conflict runs all three hooks: a No leaves it open, says how to finish it, and loses nothing")
    void aRebaseThatGoesOn() throws Exception {
        answer = true;
        try (Git git = Git.open(work.toFile())) {
            git.checkout().setName("side").call();
            Files.writeString(work.resolve("main.txt"), "theirs");
            git.add().addFilepattern("main.txt").call();
            git.commit().setMessage("theirs").setAuthor("a", "a@example.invalid").setCommitter("a", "a@example.invalid").call();
            git.checkout().setName("main").call();
        }
        run("rebase");
        Files.writeString(work.resolve("main.txt"), "both");
        try (Git git = Git.open(work.toFile())) {
            git.add().addFilepattern("main.txt").call();
        }
        Files.deleteIfExists(dir.resolve("ran"));
        asked.clear();
        answer = false;

        assertThat(shown(catchException(() -> run("continue")))).isEqualTo(HookRefused.inLines(Bundle.HookGate_rebaseWaits(work.toString())));
        assertThat(asked).singleElement().asString().contains("pre-commit").contains("commit-msg").contains("post-commit");
        assertThat(ran()).isEmpty();
        assertThat(Files.readString(work.resolve("main.txt"))).isEqualTo("both");
        try (Git git = Git.open(work.toFile())) {
            assertThat(git.getRepository().getRepositoryState()).isEqualTo(RepositoryState.REBASING_MERGE);
        }

        answer = true;
        run("continue");
        assertThat(ran()).containsExactly("pre-commit", "commit-msg", "post-commit");
        try (Git git = Git.open(work.toFile())) {
            assertThat(git.getRepository().getRepositoryState()).isEqualTo(RepositoryState.SAFE);
        }
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = NO_HOOKS_ON_WINDOWS)
    @DisplayName("a submodule is another repository than the command's: its hook is asked about in words that say so")
    void aSubmodulesHook() throws Exception {
        for (String name : List.of("pre-commit", "commit-msg", "post-commit", "pre-push")) {
            Files.delete(work.resolve(".git/hooks").resolve(name));
        }
        answer = true;
        Path library = Files.createDirectories(dir.resolve("library")).toRealPath();
        try (Git git = Git.init().setInitialBranch("main").setDirectory(library.toFile()).call()) {
            made(git, library, "l.txt");
        }
        try (Git git = Git.open(work.toFile());
                Repository sub = git.submoduleAdd().setPath("sub").setURI(library.toUri().toString()).call();
                Git inSub = new Git(sub)) {
            String base = sub.resolve("HEAD").name();
            made(inSub, work.resolve("sub"), "wanted.txt"); // what the parent records
            git.add().addFilepattern("sub").call();
            made(git, work, "main.txt");
            inSub.checkout().setCreateBranch(true).setName("mine").setStartPoint(base).call();
            made(inSub, work.resolve("sub"), "mine.txt");
            PlatformGit.hook(sub.getDirectory().toPath().resolve("hooks"), "pre-commit", dir.resolve("ran"));
        }
        setting("submodule", "sub", "update", "merge");
        asked.clear();
        askedOnce.clear();
        answer = false;

        assertThat(catchException(() -> PlatformGit.asACommand(platform, work, () -> PlatformGit.call(platform, work,
                "updateSubmodules", (Object) new File[]{work.resolve("sub").toFile()})))).isNotNull();

        assertThat(askedOnce).contains("pre-commit|" + Bundle.HookGate_somewhere("pre-commit"));
        assertThat(asked).as("the parent has no hook").isEmpty();
        assertThat(ran()).isEmpty();
    }

    private static void made(Git git, Path in, String file) throws Exception {
        Files.writeString(in.resolve(file), file + " of " + in.getFileName());
        git.add().addFilepattern(file).call();
        git.commit().setMessage(file).setAuthor("a", "a@example.invalid").setCommitter("a", "a@example.invalid").call();
    }

    // ---- the programs the settings name for a remote ---------------------

    private void setting(String section, String sub, String name, String value) throws Exception {
        try (Git git = Git.open(work.toFile())) {
            var settings = git.getRepository().getConfig();
            settings.setString(section, sub, name, value);
            settings.save();
        }
    }

    /** Both programs write into {@code ran} and then do what git's own would. */
    private void programsForTheRemote() throws Exception {
        for (String kind : List.of("upload", "receive")) {
            setting("remote", "origin", kind + "pack", "echo " + kind + "pack >> '" + dir.resolve("ran") + "'; git-" + kind + "-pack");
        }
        try (Stream<Path> hooks = Files.list(work.resolve(".git/hooks"))) {
            for (Path hook : hooks.toList()) {
                Files.delete(hook);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"fetch", "list", "pull", "push"})
    @DisplayName("a transfer to a path on this computer asks before it starts the program the settings name, and a No starts none")
    void aRemotesProgram(String command) throws Exception {
        programsForTheRemote();
        String head = head();

        Exception thrown = catchException(() -> run(command, command));

        assertThat(shown(thrown)).isEqualTo(HookRefused.inLines(Bundle.RemotePrograms_stopped()));
        assertThat(asked).singleElement().asString().startsWith(work + "|").contains("git-upload-pack").contains("git-receive-pack");
        assertThat(askedOnce).isEmpty();
        assertThat(ran()).isEmpty();
        assertThat(head()).isEqualTo(head);
    }

    @ParameterizedTest
    @ValueSource(strings = {"fetch", "list", "pull", "push"})
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "COVERED_BY(GitHooksPlatformTest#aRemotesProgram): the program here is a line for a Unix shell; the No is held on every system")
    @DisplayName("a Yes to a remote's program is one question for the command, and a trusted repository is not asked about")
    void aRemotesProgramWithAYes(String command) throws Exception {
        programsForTheRemote();
        String program = command.equals("push") ? "receivepack" : "uploadpack";
        answer = true;
        catchException(() -> run(command, command)); // a computer without git has no git-upload-pack to go on with
        assertThat(asked).hasSize(1);
        assertThat(ran()).isNotEmpty().containsOnly(program);

        assertThat(WorkspaceTrust.trust(work.toFile())).isTrue();
        Files.delete(dir.resolve("ran"));
        catchException(() -> run(command));
        assertThat(asked).hasSize(1);
        assertThat(ran()).contains(program);
    }

    @Test
    @DisplayName("somebody else's transfer to a path on this computer is asked about in words that say the settings are not known")
    void somebodyElsesTransfer() throws Exception {
        programsForTheRemote();
        Exception thrown = catchException(() -> git("fetch"));
        assertThat(shown((Exception) thrown.getCause())).isEqualTo(HookRefused.inLines(Bundle.RemotePrograms_stopped()));
        assertThat(askedOnce).singleElement().asString().startsWith("null|").contains(Bundle.RemotePrograms_unknown());
        assertThat(ran()).isEmpty();
    }

    // ---- where a command begins and ends -------------------------------

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = NO_HOOKS_ON_WINDOWS)
    @DisplayName("an answer is for one press: two commands of one press are one question, and the next press asks again")
    void onePressOneQuestion() throws Exception {
        answer = true;
        run("revert", "revert"); // the second takes the first back
        assertThat(asked).hasSize(1);
        assertThat(ran()).hasSize(6);

        run("revert");
        assertThat(asked).as("the yes went with its command").hasSize(2);
        answer = false;
        assertThat(catchException(() -> run("revert"))).isNotNull();
        assertThat(asked).hasSize(3);
        assertThat(ran()).hasSize(9);
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = NO_HOOKS_ON_WINDOWS)
    @DisplayName("a push that asks about pre-push does not ride on the yes to a merge's hooks")
    void aHookThatWasNotNamed() throws Exception {
        answer = true;
        run("merge", "push");
        assertThat(asked).hasSize(2);
        assertThat(asked.get(0)).doesNotContain("pre-push");
        assertThat(asked.get(1)).contains("pre-push").doesNotContain("pre-commit");
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = NO_HOOKS_ON_WINDOWS)
    @DisplayName("the yes at the commit window is the yes to its commit, and to no other command")
    void theCommitWindowsYes() throws Exception {
        answer = true;
        assertThat(CommitHooks.askToCommit(work.toFile())).isNull();
        assertThat(asked).hasSize(1);
        run("merge"); // not what the window started
        assertThat(asked).hasSize(2);

        Object commit = new Object();
        HookGate.who = () -> new HookGate.Command(commit, work.toFile(), true);
        Files.deleteIfExists(dir.resolve("ran"));
        git("commit");
        assertThat(ran()).containsExactly("pre-commit", "commit-msg", "post-commit");
        assertThat(asked).as("asked at the window and not again").hasSize(2);

        Object next = new Object();
        HookGate.who = () -> new HookGate.Command(next, work.toFile(), true);
        answer = false;
        assertThat(catchException(() -> git("commit"))).as("the window's yes was for one").isNotNull();
        assertThat(asked).hasSize(3);
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = NO_HOOKS_ON_WINDOWS)
    @DisplayName("a hook that is written while the commit window is open is asked about by its name")
    void aHookThatCameLater() throws Exception {
        Files.delete(work.resolve(".git/hooks/commit-msg"));
        answer = true;
        assertThat(CommitHooks.askToCommit(work.toFile())).isNull();
        hook("commit-msg");
        answer = false;
        Object commit = new Object();
        HookGate.who = () -> new HookGate.Command(commit, work.toFile(), true);

        Exception thrown = catchException(() -> git("commit"));

        assertThat(((java.lang.reflect.InvocationTargetException) thrown).getCause())
                .satisfies(cause -> assertThat(shown((Exception) cause)).isEqualTo(HookRefused.inLines(Bundle.HookGate_notCommitted(work.toString()))));
        assertThat(asked).hasSize(2);
        assertThat(asked.get(1)).contains("commit-msg").doesNotContain("pre-commit").doesNotContain("post-commit");
        assertThat(ran()).containsExactly("pre-commit");
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = NO_HOOKS_ON_WINDOWS)
    @DisplayName("JGit used by somebody else is asked about too, hook by hook, in words that say the repository is not known")
    void somebodyElses() throws Exception {
        answer = true;
        git("push");
        // the settings are not known either, so the way to a path on this computer is asked about first
        assertThat(askedOnce).containsExactly("null|" + Bundle.RemotePrograms_once(Bundle.RemotePrograms_unknown()),
                "pre-push|" + Bundle.HookGate_somewhere("pre-push"));
        assertThat(ran()).containsExactly("pre-push");

        answer = false;
        Exception thrown = catchException(() -> git("merge"));
        assertThat(shown((Exception) thrown.getCause())).isEqualTo(HookRefused.inLines(Bundle.HookGate_stoppedSomewhere("pre-commit")));
        assertThat(ran()).containsExactly("pre-push");
        assertThat(asked).isEmpty();
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = NO_HOOKS_ON_WINDOWS)
    @DisplayName("a rebase of two commits says once that they were made without their hook")
    void aRebaseSaysItOnce() throws Exception {
        try (Git git = Git.open(work.toFile())) {
            answer = true;
            commit(git, "third.txt");
        }
        Files.delete(dir.resolve("ran"));
        answer = false;
        List<String> said = new ArrayList<>();
        SpokenRefusal.heard = said::add;
        run("rebase");
        assertThat(asked).hasSize(1);
        assertThat(said).containsExactly(Bundle.HookGate_without("post-commit"));
        assertThat(ran()).isEmpty();
    }

    /**
     * What item 187 says is open. When a platform bump makes this run
     * nothing, the item and SECURITY.md have a sentence too many.
     */
    @Test
    @DisplayName("a checkout runs the filter program that a repository's settings name, and nobody is asked: item 187's bound, measured")
    void aFilterIsNotAskedAbout() throws Exception {
        Files.writeString(Files.createDirectories(work.resolve(".git/info")).resolve("attributes"), "*.txt filter=theirs\n");
        try (Git git = Git.open(work.toFile())) {
            var settings = git.getRepository().getConfig();
            settings.setString("filter", "theirs", "smudge", "echo smudge >> smudged");
            settings.save();
        }
        run("checkout");
        assertThat(work.resolve("smudged")).isNotEmptyFile();
        assertThat(asked).isEmpty();
    }

    // ---- the reader --------------------------------------------------

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = NO_HOOKS_ON_WINDOWS)
    @DisplayName("with GIT_SSH set the platform puts its own reader in front, and the push is asked about all the same")
    void withGitSsh() throws Exception {
        SystemReader.setInstance(new PlatformGit.NobodysSettings(before, dir.resolve("settings")) {
            @Override
            public String getenv(String variable) {
                return variable.equals("GIT_SSH") ? "/somewhere/ssh" : super.getenv(variable);
            }
        });
        HookGate.stand();
        SystemReader ours = SystemReader.getInstance();
        List<String> inFront = new ArrayList<>();
        CommitHooks.question = (folder, words) -> {
            asked.add(words);
            inFront.add(SystemReader.getInstance().getClass().getSimpleName());
            HookGate.stand(); // and it is seen that ours stands behind it
            inFront.add(SystemReader.getInstance().getClass().getSimpleName());
            return false;
        };
        assertThat(shown(catchException(() -> run("push")))).isEqualTo(HookRefused.inLines(Bundle.HookGate_notPushed(work.toString())));
        assertThat(inFront).containsExactly("DelegatingSystemReader", "DelegatingSystemReader");
        assertThat(asked).hasSize(1);
        assertThat(ran()).isEmpty();
        assertThat(SystemReader.getInstance()).isSameAs(ours);
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = NO_HOOKS_ON_WINDOWS)
    @DisplayName("a transfer that had begun before it stood takes it away when it ends, and it stands again by itself")
    void itOutlivesATransfer() throws Exception {
        SystemReader.setInstance(new PlatformGit.NobodysSettings(before, dir.resolve("settings")) {
            @Override
            public String getenv(String variable) {
                return variable.equals("GIT_SSH") ? "/somewhere/ssh" : super.getenv(variable);
            }
        });
        Path go = dir.resolve("go");
        Path hook = work.resolve(".git/hooks/pre-push");
        Files.writeString(hook, "#!/bin/sh\necho pre-push >> '" + dir.resolve("ran") + "'\nn=0\nwhile [ ! -f '" + go + "' ] && [ $n -lt 300 ]; do sleep 0.1; n=$((n+1)); done\n");
        var push = java.util.concurrent.CompletableFuture.supplyAsync(() -> catchException(() -> run("push")), task -> new Thread(task).start());
        until(() -> !ran().isEmpty());
        try {
            HookGate.stand();
            assertThat(SystemReader.getInstance()).isInstanceOf(HookReader.class);
        } finally {
            Files.createFile(go);
        }
        assertThat(push.get(60, java.util.concurrent.TimeUnit.SECONDS)).isNull();
        until(() -> SystemReader.getInstance() instanceof HookReader && !HookReader.standsOnATransfer());
        assertThat(asked).isEmpty();
        Files.delete(dir.resolve("ran"));
        assertThat(catchException(() -> run("revert"))).isNotNull(); // the push has nothing left to send
        assertThat(asked).hasSize(1);
        assertThat(ran()).isEmpty();
    }

    /** A condition that may throw. */
    private interface Holds {
        boolean now() throws Exception;
    }

    private static void until(Holds condition) throws Exception {
        long end = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(30);
        while (!condition.now()) {
            assertThat(System.nanoTime()).as("it comes about in thirty seconds").isLessThan(end);
            java.util.concurrent.locks.LockSupport.parkNanos(20_000_000);
        }
    }

    @Test
    @DisplayName("the app puts it up when its window shows, also while every worker waits for a disk that does not answer")
    void theAppPutsItUp() throws Exception {
        SystemReader.setInstance(new PlatformGit.NobodysSettings(before, dir.resolve("settings")));
        var over = new java.util.concurrent.CountDownLatch(1);
        try {
            for (int worker = 0; worker < 8; worker++) {
                org.nmox.studio.core.trust.TrustRule.later(() -> {
                    try {
                        over.await();
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                    }
                });
            }
            new CommitHooks().run();
            until(() -> SystemReader.getInstance() instanceof HookReader);
        } finally {
            over.countDown();
        }
    }

    @Test
    @DisplayName("it stands once, and again when somebody has put another in its place")
    void itStandsOnce() {
        SystemReader ours = SystemReader.getInstance();
        assertThat(ours).isInstanceOf(HookReader.class);
        HookGate.stand();
        assertThat(SystemReader.getInstance()).isSameAs(ours);
        SystemReader.setInstance(new PlatformGit.NobodysSettings(before, dir.resolve("settings")));
        HookGate.stand();
        assertThat(SystemReader.getInstance()).isInstanceOf(HookReader.class).isNotSameAs(ours);
    }

    @Test
    @DisplayName("every answer about the computer is the former reader's: what may be overridden is")
    void everythingIsHandedOn() {
        List<String> missing = Arrays.stream(SystemReader.class.getDeclaredMethods())
                .filter(m -> Modifier.isPublic(m.getModifiers()) && !Modifier.isStatic(m.getModifiers()) && !Modifier.isFinal(m.getModifiers()))
                // these four are worked out from the properties, which are handed on
                .filter(m -> !Set.of("isWindows", "isMacOS", "isLinux", "checkPath", "isPerformanceTraceEnabled").contains(m.getName()))
                .filter(m -> {
                    try {
                        HookReader.class.getDeclaredMethod(m.getName(), m.getParameterTypes());
                        return false;
                    } catch (NoSuchMethodException ex) {
                        return true;
                    }
                }).map(Method::toString).toList();
        assertThat(missing).isEmpty();
    }

    @Test
    @DisplayName("the person's settings are read, written and read again through it, by a repository opened before it too")
    void theirSettingsStayTheirs() throws Exception {
        SystemReader.setInstance(new PlatformGit.NobodysSettings(before, dir.resolve("settings")));
        try (Git early = Git.open(work.toFile())) {
            assertThat(early.getRepository().getConfig().getString("user", null, "name")).isNull();
            HookGate.stand();
            var settings = SystemReader.getInstance().getUserConfig();
            settings.setString("user", null, "name", "somebody");
            settings.save();
            assertThat(Files.readString(dir.resolve("settings/user"))).contains("name = somebody");
            assertThat(early.getRepository().getConfig().getString("user", null, "name")).isEqualTo("somebody");
            try (Git late = Git.open(work.toFile())) {
                assertThat(late.getRepository().getConfig().getString("user", null, "name")).isEqualTo("somebody");
            }
        }
    }

    // ---- nothing is logged as a failure --------------------------------

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = NO_HOOKS_ON_WINDOWS)
    @DisplayName("a No to post-commit is no error with a trace: the platform would open a window for it")
    void noErrorForANo() {
        Logger commits = Logger.getLogger("org.eclipse.jgit.api.CommitCommand");
        List<LogRecord> logged = new ArrayList<>();
        Handler ear = new Handler() {
            @Override
            public void publish(LogRecord entry) {
                logged.add(entry);
            }

            @Override
            public void flush() {
                // nothing is held
            }

            @Override
            public void close() {
                // nothing is open
            }
        };
        commits.addHandler(ear);
        try {
            commits.log(java.util.logging.Level.SEVERE, "a failure of its own", new IllegalStateException());
            commits.log(java.util.logging.Level.SEVERE, "ours", new HookRefused("no", "post-commit"));
        } finally {
            commits.removeHandler(ear);
        }
        assertThat(logged).extracting(LogRecord::getMessage).containsExactly("a failure of its own");
    }

    // ---- the platform's names and ways ---------------------------------

    @Test
    @DisplayName("a command and its repository are told by the platform's own names, the commit window's too")
    void theNames() throws Exception {
        List<HookGate.Command> told = new ArrayList<>();
        PlatformGit.asACommand(platform, work, () -> told.add(HookGate.ofThisThread()));
        assertThat(told).singleElement().satisfies(command -> {
            assertThat(command.repository()).isEqualTo(work.toFile());
            assertThat(command.itself().getClass().getName()).isEqualTo("made.Command");
            assertThat(command.fromCommitWindow()).isFalse();
        });
        assertThat(HookGate.ofThisThread()).isSameAs(HookGate.Command.UNKNOWN);

        Field unsafe = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe");
        unsafe.setAccessible(true);
        Object commit = ((sun.misc.Unsafe) unsafe.get(null)).allocateInstance(platform.loadClass(HookGate.COMMIT));
        assertThat(HookGate.of(commit).fromCommitWindow()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"merge", "rebase", "push"})
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = NO_HOOKS_ON_WINDOWS)
    @DisplayName("the hook, and the transfer on this computer, are found well within the frames that are looked at")
    void howFarItLooks(String command) throws Exception {
        List<Long> away = new ArrayList<>();
        HookGate.who = () -> {
            away.add(StackWalker.getInstance().walk(frames -> frames
                    .dropWhile(frame -> !frame.getMethodName().equals("beforeSettings"))
                    .takeWhile(frame -> !(frame.getMethodName().equals("call") && frame.getClassName().startsWith("org.eclipse.jgit.hooks.")
                            || frame.getMethodName().equals("<init>") && frame.getClassName().equals(RemotePrograms.TRANSFER)))
                    .count()));
            return HookGate.ofThisThread();
        };
        answer = true;
        run(command);
        assertThat(away).isNotEmpty().allMatch(frames -> frames > 5 && frames < HookGate.DEEPEST / 2);
    }

    /**
     * What the gate rests on, read from the JGit that ships. A new hook, a
     * second way to one, or somebody else who takes the reader's place fails
     * here.
     */
    @Test
    @DisplayName("JGit has these four hooks, looks for a hook at one place, and one class of the app replaces its reader")
    void onePlace() throws Exception {
        Path jgit = PlatformGit.MODULES.resolve("org-eclipse-jgit.jar");
        try (JarFile jar = new JarFile(jgit.toFile())) {
            assertThat(jar.stream().map(JarEntry::getName).filter(n -> n.startsWith("org/eclipse/jgit/hooks/") && n.endsWith("Hook.class"))
                    .map(n -> n.substring("org/eclipse/jgit/hooks/".length(), n.length() - ".class".length())).filter(n -> !n.equals("GitHook")))
                    .containsExactlyInAnyOrderElementsOf(HookGate.HOOKS.keySet());
        }
        assertThat(HookGate.HOOKS.values()).containsAll(CommitHooks.HOOKS).hasSize(4);

        Set<String> looks = new TreeSet<>();
        Set<String> replaces = new TreeSet<>();
        try (Stream<Path> jars = Files.walk(Path.of("target", "nmoxstudio"))) {
            for (Path jar : jars.filter(p -> p.toString().endsWith(".jar") && p.getFileName().toString().contains("git")).toList()) {
                looks.addAll(callers(jar, call -> call.name().equalsString("runHookIfPresent") || call.name().equalsString("findHook")));
                replaces.addAll(callers(jar, call -> call.owner().asInternalName().equals("org/eclipse/jgit/util/SystemReader")
                        && call.name().equalsString("setInstance")));
            }
        }
        assertThat(looks).allMatch(name -> name.equals("org/eclipse/jgit/hooks/GitHook") || name.startsWith("org/eclipse/jgit/util/FS"))
                .contains("org/eclipse/jgit/hooks/GitHook");
        assertThat(replaces).containsExactly("org/netbeans/libs/git/jgit/commands/TransportCommand");
    }

    /**
     * Every place in JGit and in the platform's client that starts a program.
     * A new one fails here, and is asked about or written down.
     */
    @Test
    @DisplayName("JGit starts a program at the places that are known: a hook, a remote's program, a filter, and three nobody's settings reach")
    void whereProgramsStart() throws Exception {
        Set<String> starts = new TreeSet<>();
        for (String jar : List.of("org-eclipse-jgit.jar", "org-netbeans-libs-git.jar", "org-netbeans-modules-git.jar")) {
            starts.addAll(callers(PlatformGit.MODULES.resolve(jar), call -> {
                String owner = call.owner().asInternalName();
                String name = call.name().stringValue();
                return name.equals("runInShell") || name.equals("start") && owner.equals("java/lang/ProcessBuilder")
                        || name.equals("exec") && owner.equals("java/lang/Runtime");
            }));
        }
        assertThat(starts).containsExactlyInAnyOrder(
                "org/eclipse/jgit/util/FS", // hooks, and git asked for its own version and settings
                RemotePrograms.TRANSFER.replace('.', '/'),
                // filters, item 187
                "org/eclipse/jgit/dircache/DirCacheCheckout", "org/eclipse/jgit/treewalk/WorkingTreeIterator",
                "org/eclipse/jgit/patch/PatchApplier",
                "org/eclipse/jgit/util/FS_POSIX", // umask
                "org/eclipse/jgit/transport/TransportGitSsh$ExtSession", // what the person's own GIT_SSH names
                "org/eclipse/jgit/internal/diffmergetool/CommandExecutor"); // git difftool and mergetool, which no window calls
    }

    private static Set<String> callers(Path file, Predicate<InvokeInstruction> wanted) throws Exception {
        Set<String> callers = new TreeSet<>();
        try (JarFile jar = new JarFile(file.toFile())) {
            for (Enumeration<JarEntry> all = jar.entries(); all.hasMoreElements();) {
                JarEntry entry = all.nextElement();
                if (!entry.getName().endsWith(".class") || entry.getName().equals("module-info.class")) {
                    continue;
                }
                var type = ClassFile.of().parse(jar.getInputStream(entry).readAllBytes());
                for (var method : type.methods()) {
                    method.code().ifPresent(code -> {
                        for (CodeElement element : code) {
                            if (element instanceof InvokeInstruction call && wanted.test(call)) {
                                callers.add(type.thisClass().asInternalName());
                            }
                        }
                    });
                }
            }
        }
        return callers;
    }
}
