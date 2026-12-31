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
        assertThat(askedOnce).singleElement().asString().isEqualTo("pre-push|" + Bundle.HookGate_somewhere("pre-push"));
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
    @DisplayName("the hook is found well within the frames that are looked at")
    void howFarItLooks(String command) throws Exception {
        List<Long> away = new ArrayList<>();
        HookGate.who = () -> {
            away.add(StackWalker.getInstance().walk(frames -> frames
                    .dropWhile(frame -> !frame.getMethodName().equals("beforeSettings"))
                    .takeWhile(frame -> !(frame.getMethodName().equals("call") && frame.getClassName().startsWith("org.eclipse.jgit.hooks.")))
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
