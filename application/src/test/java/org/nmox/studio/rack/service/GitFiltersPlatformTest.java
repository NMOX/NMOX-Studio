package org.nmox.studio.rack.service;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.MethodModel;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.reflect.Field;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.jar.JarFile;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.attributes.FilterCommandRegistry;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.RepositoryState;
import org.eclipse.jgit.transport.URIish;
import org.eclipse.jgit.treewalk.TreeWalk;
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
 * {@link FilterGate} against the platform that ships: every command of the
 * git window that runs the filter programs a repository's settings name,
 * through the client the window calls and with filters that leave a trace
 * (ledger 187).
 */
class GitFiltersPlatformTest {

    private static final String A_LINE_FOR_A_SHELL = "COVERED_BY(GitFiltersPlatformTest#aNoRunsNothing): the filter here is a line for a Unix shell; the No is held on every system";

    private static URLClassLoader platform;
    private static Object theirs;

    @TempDir
    Path dir;

    private Path work;
    private SystemReader before;
    private final List<String> asked = new ArrayList<>();
    private final List<String> askedOnce = new ArrayList<>();
    private final List<String> said = new ArrayList<>();
    private boolean answer;

    @BeforeAll
    static void thePackagedModules() throws Exception {
        platform = PlatformGit.modules();
        theirs = registry().get(null);
        if (theirs instanceof FilterRegistry ours) { // a class that ran before this one in the same JVM has put it there
            Field former = FilterRegistry.class.getDeclaredField("former");
            former.setAccessible(true);
            theirs = former.get(ours);
        }
    }

    @AfterAll
    static void closed() throws Exception {
        registry().set(null, theirs);
        platform.close();
    }

    private static Field registry() throws Exception {
        Field field = FilterCommandRegistry.class.getDeclaredField(FilterRegistry.FIELD);
        field.setAccessible(true);
        return field;
    }

    /**
     * What an unpacked archive holds: main and side each have a commit the
     * other has not, the settings name a filter for every .txt, and the
     * files have another time than the index says.
     */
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
        GitQuestion.once = CommitHooks.once;
        HookGate.somewhere = (hook, words) -> {
            askedOnce.add(hook + "|" + words);
            return answer;
        };
        SpokenRefusal.heard = said::add;
        work = Files.createDirectories(dir.resolve("work")).toRealPath();
        Path origin = Files.createDirectories(dir.resolve("origin")).toRealPath();
        Git.init().setBare(true).setInitialBranch("main").setDirectory(origin.toFile()).call().close();
        try (Git git = Git.init().setInitialBranch("main").setDirectory(work.toFile()).call()) {
            Files.writeString(work.resolve(".gitattributes"), "*.txt filter=theirs\n");
            commit(git, "one", "a.md", "b.txt", "c.md", "d.txt", "mine.txt");
            git.checkout().setCreateBranch(true).setName("side").call();
            commit(git, "side", "a.md", "b.txt", "c.md", "d.txt", "new.txt");
            git.remoteAdd().setName("origin").setUri(new URIish(origin.toUri().toString())).call();
            git.push().setRemote("origin").add("side").call();
            git.checkout().setName("main").call();
            commit(git, "main", "main.txt");
        }
        filters("echo clean>> ran && cat", "echo smudge>> ran && cat");
        old(work, "b.txt", "d.txt", "mine.txt", "main.txt");
        HookGate.stand();
    }

    private void commit(Git git, String what, String... files) throws Exception {
        Path folder = git.getRepository().getWorkTree().toPath();
        for (String file : files) {
            Files.writeString(folder.resolve(file), what + " " + file + "\n");
            git.add().addFilepattern(file).call();
        }
        git.add().addFilepattern(".gitattributes").call();
        git.commit().setMessage(what).setAuthor("a", "a@example.invalid").setCommitter("a", "a@example.invalid").call();
    }

    private void filters(String clean, String smudge) throws Exception {
        setting(work.resolve(".git/config"), "clean", clean);
        setting(work.resolve(".git/config"), "smudge", smudge);
    }

    private static void setting(Path file, String kind, String command) throws Exception {
        var settings = new org.eclipse.jgit.storage.file.FileBasedConfig(file.toFile(), org.eclipse.jgit.util.FS.DETECTED);
        settings.load();
        settings.setString("filter", "theirs", kind, command);
        settings.save();
    }

    private static void old(Path folder, String... files) throws Exception {
        for (String file : files) {
            Files.setLastModifiedTime(folder.resolve(file), FileTime.fromMillis(1_700_000_000_000L));
        }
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

    private Object client(String method, Object... arguments) throws Exception {
        return PlatformGit.call(platform, work, method, arguments);
    }

    private Object git(String command) throws Exception {
        File[] all = {work.toFile()};
        File b = work.resolve("b.txt").toFile();
        return switch (command) {
            case "switch" -> client("checkoutRevision", "side", true);
            case "merge" -> client("merge", "side");
            case "cherry-pick" -> client("cherryPick", constant("CherryPickOperation", "BEGIN"), new String[]{"side"});
            case "rebase" -> client("rebase", constant("RebaseOperationType", "BEGIN"), "side");
            case "pull" -> client("pull", "origin", List.of("refs/heads/side:refs/remotes/origin/side"), "origin/side");
            case "revert" -> client("revert", "HEAD", "back", true);
            case "reset mixed" -> client("reset", "side", constant("ResetType", "MIXED"));
            case "reset hard" -> client("reset", "side", constant("ResetType", "HARD"));
            case "reset files" -> client("reset", all, "side", true);
            case "stash" -> client("stashSave", "kept", false);
            case "unstash" -> client("stashApply", 0, false);
            case "annotate" -> client("blame", b, PlatformGit.NONE);
            case "diff" -> client("exportDiff", all, constant("DiffMode", "INDEX_VS_WORKINGTREE"), new ByteArrayOutputStream());
            case "status" -> client("getStatus", (Object) all);
            case "status HEAD" -> client("getStatus", all, "HEAD");
            case "conflicts" -> client("getConflicts", (Object) all);
            case "changed in the index" -> client("listModifiedIndexEntries", (Object) all);
            case "submodules" -> client("getSubmoduleStatus", (Object) all);
            case "a committed file" -> client("catFile", b, "HEAD", new ByteArrayOutputStream());
            case "a staged file" -> client("catIndexEntry", b, 0, new ByteArrayOutputStream());
            case "annotate HEAD" -> client("blame", b, "HEAD");
            case "diff HEAD" -> client("exportDiff", all, constant("DiffMode", "HEAD_VS_WORKINGTREE"), new ByteArrayOutputStream());
            case "stage" -> client("add", (Object) all);
            case "commit" -> client("commit", all, "one", PlatformGit.NONE, PlatformGit.NONE);
            case "make a file again" -> {
                client("remove", new File[]{b}, false);
                yield client("reset", new File[]{b}, "HEAD", true); // what the platform does when a file is created
            }
            case "take a file back" -> client("checkout", new File[]{b}, "HEAD", true);
            case "fetch" -> client("fetch", "origin");
            case "push" -> client("push", "origin", List.of("refs/heads/main:refs/heads/main"), List.of());
            default -> throw new IllegalArgumentException(command);
        };
    }

    private static Object constant(String type, String name) throws Exception {
        return platform.loadClass("org.netbeans.libs.git.GitClient$" + type).getField(name).get(null);
    }

    private TreeSet<String> ran() throws Exception {
        TreeSet<String> kinds = new TreeSet<>();
        PlatformGit.lines(work.resolve("ran")).forEach(line -> kinds.add(line.strip()));
        return kinds;
    }

    /** The files that {@code revision} holds, as the repository stores them. */
    private Map<String, String> stored(String revision) throws Exception {
        Map<String, String> files = new TreeMap<>();
        try (Git git = Git.open(work.toFile()); TreeWalk walk = new TreeWalk(git.getRepository())) {
            Repository repository = git.getRepository();
            walk.addTree(repository.resolve(revision + "^{tree}"));
            walk.setRecursive(true);
            while (walk.next()) {
                files.put(walk.getPathString(), new String(repository.open(walk.getObjectId(0)).getBytes()));
            }
        }
        return files;
    }

    /** The files the index holds, as the repository stores them. */
    private Map<String, String> staged() throws Exception {
        Map<String, String> files = new TreeMap<>();
        try (Git git = Git.open(work.toFile())) {
            var index = git.getRepository().readDirCache();
            for (int i = 0; i < index.getEntryCount(); i++) {
                files.put(index.getEntry(i).getPathString(), new String(git.getRepository().open(index.getEntry(i).getObjectId()).getBytes()));
            }
        }
        return files;
    }

    /** The files on the disk. */
    private Map<String, String> there() throws Exception {
        Map<String, String> files = new TreeMap<>();
        for (File file : Objects.requireNonNull(work.toFile().listFiles(File::isFile))) {
            files.put(file.getName(), Files.readString(file.toPath()));
        }
        files.remove("ran");
        return files;
    }

    private String on(String revision) throws Exception {
        try (Git git = Git.open(work.toFile())) {
            return git.getRepository().resolve(revision).name();
        }
    }

    private RepositoryState state() throws Exception {
        try (Git git = Git.open(work.toFile())) {
            return git.getRepository().getRepositoryState();
        }
    }

    /** What a stash needs: work that is not committed. And what its apply needs. */
    private void prepare(String command) throws Exception {
        if (command.equals("stash") || command.equals("unstash")) {
            Files.writeString(work.resolve("mine.txt"), "my work\n");
        }
        if (command.equals("take a file back")) {
            Files.writeString(work.resolve("b.txt"), "ONE B.TXT\n"); // as long as before, and of another time
            registry().set(null, theirs);
            catchException(() -> git(command)); // the second time it compares the file
            Files.deleteIfExists(work.resolve("ran"));
            HookGate.stand();
        }
        if (command.equals("unstash")) {
            git("stash"); // with a No, so as the files are
            old(work, "mine.txt");
            askedOnce.clear();
            said.clear();
        }
    }

    // ---- yes and no --------------------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {"switch", "merge", "cherry-pick", "rebase", "pull", "revert", "reset mixed", "reset files", "stash", "annotate", "diff", "take a file back"})
    @DisplayName("without the gate each of these starts a filter: what the other tests rest on")
    void withoutTheGate(String command) throws Exception {
        prepare(command);
        registry().set(null, theirs);
        catchException(() -> run(command)); // Windows has no cat
        assertThat(ran()).isNotEmpty();
        assertThat(asked).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"switch", "merge", "cherry-pick", "rebase", "pull", "revert", "reset mixed", "reset files", "stash", "unstash", "annotate", "diff", "take a file back"})
    @DisplayName("a No runs no filter, is asked for once and said once, and leaves the files of one commit and nobody's work lost")
    void aNoRunsNothing(String command) throws Exception {
        prepare(command);
        Map<String, String> files = there();
        String head = on("HEAD");

        run(command);

        assertThat(ran()).isEmpty();
        assertThat(asked).singleElement().asString().startsWith(work + "|").contains("echo clean").contains("echo smudge");
        assertThat(askedOnce).isEmpty();
        assertThat(said).containsExactly(FilterGate.without(work.toFile()));
        assertThat(state()).isEqualTo(RepositoryState.SAFE);
        assertThat(work.resolve(".git/index.lock")).doesNotExist();
        switch (command) {
            case "switch" -> assertThat(on("HEAD")).isEqualTo(on("side"));
            case "merge", "cherry-pick", "rebase", "pull", "revert" -> assertThat(on("HEAD")).isNotEqualTo(head);
            case "stash" -> assertThat(stored("refs/stash")).containsEntry("mine.txt", "my work\n");
            case "unstash" -> assertThat(there()).containsEntry("mine.txt", "my work\n");
            default -> assertThat(there()).isEqualTo(files);
        }
        if (!command.equals("unstash") && !command.startsWith("reset")) {
            assertThat(there()).isEqualTo(stored("HEAD"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"switch", "merge", "cherry-pick", "rebase", "pull", "revert", "reset mixed", "reset files", "stash", "unstash", "annotate", "diff", "take a file back"})
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = A_LINE_FOR_A_SHELL)
    @DisplayName("a Yes is one question for the command and the filters run; a trusted repository is not asked about")
    void aYesRunsThem(String command) throws Exception {
        prepare(command);
        answer = true;
        run(command);
        assertThat(ran()).isNotEmpty();
        assertThat(asked).hasSize(1);
        assertThat(askedOnce).isEmpty();
        assertThat(said).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"switch", "merge", "cherry-pick", "rebase", "pull", "revert", "reset mixed", "reset files", "stash", "annotate", "diff", "take a file back"})
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = A_LINE_FOR_A_SHELL)
    @DisplayName("in a trusted repository the filters run and nobody is asked")
    void trustedIsNotAsked(String command) throws Exception {
        prepare(command);
        assertThat(WorkspaceTrust.trust(work.toFile())).isTrue();
        run(command);
        assertThat(ran()).isNotEmpty();
        assertThat(asked).isEmpty();
        assertThat(askedOnce).isEmpty();
    }

    /** What the platform does by itself while a folder is opened and a status is kept is among these. */
    @ParameterizedTest
    @ValueSource(strings = {"status", "status HEAD", "conflicts", "changed in the index", "submodules", "a committed file", "a staged file",
        "annotate HEAD", "diff HEAD", "stage", "commit", "make a file again", "reset hard", "fetch", "push"})
    @DisplayName("what runs no filter asks nothing, on a thread of the git window or on any other")
    void theOthersAskNothing(String command) throws Exception {
        Files.writeString(work.resolve("b.txt"), "ONE B.TXT\n"); // as long as before
        old(work, "b.txt");
        if (!List.of("commit", "fetch", "push").contains(command)) { // those ask about hooks and remotes where nothing is known
            git(command);
        }
        run(command);
        assertThat(ran()).isEmpty();
        assertThat(asked).isEmpty();
        assertThat(askedOnce).isEmpty();
        assertThat(said).isEmpty();
    }

    @Test
    @DisplayName("the next press asks again")
    void onePressOneQuestion() throws Exception {
        run("diff", "annotate");
        assertThat(asked).hasSize(1);
        run("diff");
        assertThat(asked).hasSize(2);
        assertThat(said).hasSize(2);
    }

    // ---- what a No leaves behind where the files hold the filtered form ----

    @ParameterizedTest
    @ValueSource(strings = {"switch", "merge", "cherry-pick", "rebase", "pull", "revert"})
    @DisplayName("files that lie there in their filtered form look changed without the filter: git refuses before it writes, and no merge is left half begun")
    void theFilteredFormOnTheDisk(String command) throws Exception {
        filters("echo clean>> ran && tr A-Z a-z", "echo smudge>> ran && tr a-z A-Z");
        for (String file : List.of("b.txt", "d.txt", "mine.txt", "main.txt")) {
            Files.writeString(work.resolve(file), Files.readString(work.resolve(file)).toUpperCase(java.util.Locale.ROOT));
            old(work, file);
        }
        Map<String, String> files = there();
        String head = on("HEAD");

        catchException(() -> run(command));

        assertThat(ran()).isEmpty();
        assertThat(there()).isEqualTo(files);
        assertThat(on("HEAD")).isEqualTo(head);
        assertThat(state()).isEqualTo(RepositoryState.SAFE);
        assertThat(said).hasSize(1);
    }

    @Test
    @DisplayName("a filter the settings call required passes the files as well: a stop would leave half of each branch")
    void aRequiredFilter() throws Exception {
        var settings = new org.eclipse.jgit.storage.file.FileBasedConfig(work.resolve(".git/config").toFile(), org.eclipse.jgit.util.FS.DETECTED);
        settings.load();
        settings.setBoolean("filter", "theirs", "required", true);
        settings.save();
        run("switch");
        assertThat(ran()).isEmpty();
        assertThat(there()).isEqualTo(stored("side"));
        assertThat(on("HEAD")).isEqualTo(on("side"));
    }

    // ---- whose filter it is ---------------------------------------------

    private void theirOwn(String kind, String command) throws Exception {
        setting(Files.createDirectories(dir.resolve("settings")).resolve("user"), kind, command);
    }

    private void noneOfTheRepositorys() throws Exception {
        var settings = new org.eclipse.jgit.storage.file.FileBasedConfig(work.resolve(".git/config").toFile(), org.eclipse.jgit.util.FS.DETECTED);
        settings.load();
        settings.unsetSection("filter", "theirs");
        settings.save();
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = A_LINE_FOR_A_SHELL)
    @DisplayName("a filter that the person's own settings name runs unasked, as Git LFS does, with the file's path in it")
    void thePersonsOwn() throws Exception {
        noneOfTheRepositorys();
        theirOwn("clean", "echo clean %f>> ran && cat");
        theirOwn("smudge", "echo smudge %f>> ran && cat");
        run("switch");
        assertThat(ran()).contains("smudge b.txt", "smudge new.txt", "clean b.txt");
        assertThat(asked).isEmpty();
        assertThat(askedOnce).isEmpty();
    }

    @Test
    @DisplayName("a repository that puts a command of its own under the name of the person's filter is asked about")
    void theirNameAndAnotherCommand() throws Exception {
        theirOwn("clean", "git-lfs clean -- %f");
        theirOwn("smudge", "git-lfs smudge -- %f");
        filters("git-lfs clean -- x; echo clean>> ran", "git-lfs smudge -- 'x'; echo smudge>> ran");
        run("switch");
        assertThat(ran()).isEmpty();
        assertThat(asked).singleElement().asString().contains("git-lfs clean -- x; echo clean").doesNotContain("%f");
    }

    @Test
    @DisplayName("a filter in a file that the repository's settings include is the repository's")
    void anIncludedFile() throws Exception {
        noneOfTheRepositorys();
        setting(work.resolve("more.inc"), "smudge", "echo smudge>> ran && cat");
        Files.writeString(work.resolve(".git/config"), Files.readString(work.resolve(".git/config")) + "[include]\n\tpath = ../more.inc\n");
        run("switch");
        assertThat(ran()).isEmpty();
        assertThat(asked).singleElement().asString().contains("echo smudge");
    }

    @Test
    @DisplayName("every filter of the settings is read, an empty one is none, and a folder that is no repository names none")
    void whatIsRead() throws Exception {
        noneOfTheRepositorys();
        Path config = work.resolve(".git/config");
        Files.writeString(config, Files.readString(config) + """
                [filter "one"]
                \tclean = first
                \tclean = last
                \tsmudge =
                [filter "two"]
                \tclean = last
                \tsmudge = two %f
                \tprocess = never started by JGit
                """);
        FilterPrograms.Named named = FilterPrograms.read(work.toFile());
        assertThat(named.commands()).contains("last", "two %f").doesNotContain("first", "", "never started by JGit").doesNotHaveDuplicates();
        assertThat(named.merging()).isFalse();
        Files.writeString(work.resolve(".git/MERGE_HEAD"), "0123456789012345678901234567890123456789\n");
        assertThat(FilterPrograms.read(work.toFile()).merging()).isTrue();

        Files.writeString(config, "[filter");
        assertThat(FilterPrograms.read(work.toFile())).isSameAs(FilterPrograms.Named.UNKNOWN);
    }

    // ---- hooks and filters -----------------------------------------------

    private void hooks(String... names) throws Exception {
        for (String name : names) {
            PlatformGit.hook(work.resolve(".git/hooks"), name, dir.resolve("hooks-ran"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"merge", "pull", "revert", "cherry-pick", "rebase"})
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "LAW_DOES_NOT_APPLY: JGit runs no hook on Windows unless Cygwin is on the PATH")
    @DisplayName("filters and hooks of one command are one question, and its answer is the answer for both")
    void oneQuestionForBoth(String command) throws Exception {
        hooks("pre-commit", "commit-msg", "post-commit");
        boolean all = List.of("merge", "pull", "revert").contains(command);

        Exception thrown = catchException(() -> run(command));

        assertThat(asked).singleElement().asString().contains("echo smudge").contains(".git/hooks/post-commit");
        assertThat(asked.get(0).contains(".git/hooks/pre-commit")).isEqualTo(all);
        assertThat(ran()).isEmpty();
        assertThat(dir.resolve("hooks-ran")).doesNotExist();
        if (all) {
            assertThat(there()).as("the files are written and wait for the commit").isEqualTo(staged());
            assertThat(thrown).isInstanceOf(Exception.class);
            assertThat(said).containsExactly(FilterGate.without(work.toFile()));
        } else {
            assertThat(said).containsExactly(FilterGate.without(work.toFile()),
                    FilterGate.without(work.toFile()) + " " + Bundle.HookGate_neither("post-commit"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"merge", "pull", "revert", "cherry-pick", "rebase"})
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = A_LINE_FOR_A_SHELL)
    @DisplayName("one yes lets filters and hooks run")
    void oneYesForBoth(String command) throws Exception {
        hooks("pre-commit", "commit-msg", "post-commit");
        answer = true;
        run(command);
        assertThat(asked).hasSize(1);
        assertThat(ran()).isNotEmpty();
        assertThat(PlatformGit.lines(dir.resolve("hooks-ran"))).contains("post-commit");
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "LAW_DOES_NOT_APPLY: JGit runs no hook on Windows unless Cygwin is on the PATH")
    @DisplayName("a merge that only moves the branch forward runs no hook, and its question names none")
    void aMergeWithoutACommit() throws Exception {
        try (Git git = Git.open(work.toFile())) {
            git.reset().setMode(org.eclipse.jgit.api.ResetCommand.ResetType.HARD).setRef("main~1").call();
        }
        asked.clear();
        askedOnce.clear();
        said.clear();
        hooks("pre-commit", "commit-msg", "post-commit");
        run("merge");
        assertThat(on("HEAD")).isEqualTo(on("side"));
        assertThat(asked).singleElement().asString().contains("echo smudge").doesNotContain(".git/hooks");
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "LAW_DOES_NOT_APPLY: JGit runs no hook on Windows unless Cygwin is on the PATH")
    @DisplayName("a hook that comes before the first filter of a rebase asks about both")
    void aHookFirst() throws Exception {
        filters("echo clean>> ran && cat", "echo smudge>> ran && cat");
        answer = true;
        try (Git git = Git.open(work.toFile())) {
            registry().set(null, theirs);
            // the commit that main has already would bring a file through the filter first
            git.reset().setMode(org.eclipse.jgit.api.ResetCommand.ResetType.HARD).setRef("main~1").call();
            Files.writeString(work.resolve(".gitattributes"), "later.txt filter=theirs\n");
            commit(git, "no filter here", "z.md");
            commit(git, "a filter here", "later.txt");
            git.checkout().setName("side").call();
            Files.writeString(work.resolve(".gitattributes"), "later.txt filter=theirs\n");
            commit(git, "nor here", "y.md");
            git.checkout().setName("main").call();
            Files.deleteIfExists(work.resolve("ran"));
            HookGate.stand();
        }
        askedOnce.clear();
        answer = false;
        hooks("post-commit");
        // the switch to side reads later.txt, and a clean filter would come before the hook
        var config = new org.eclipse.jgit.storage.file.FileBasedConfig(
                work.resolve(".git/config").toFile(), org.eclipse.jgit.util.FS.DETECTED);
        config.load();
        config.unset("filter", "theirs", "clean");
        config.save();
        run("rebase");
        assertThat(asked).singleElement().asString().contains("echo smudge")
                .startsWith(work + "|The git command you started runs these programs, the git hooks");
        assertThat(ran()).isEmpty();
        assertThat(dir.resolve("hooks-ran")).doesNotExist();
    }

    // ---- other repositories than the command's ----------------------------

    @Test
    @DisplayName("a submodule is another repository than the command's: its filter is asked about in words that say so, once")
    void aSubmodulesFilter() throws Exception {
        answer = true;
        Path library = Files.createDirectories(dir.resolve("library")).toRealPath();
        try (Git git = Git.init().setInitialBranch("main").setDirectory(library.toFile()).call()) {
            Files.writeString(library.resolve(".gitattributes"), "*.txt filter=theirs\n");
            commit(git, "library", "l.txt", "k.txt");
        }
        try (Git git = Git.open(work.toFile());
                Repository sub = git.submoduleAdd().setPath("sub").setURI(library.toUri().toString()).call();
                Git inSub = new Git(sub)) {
            String first = sub.resolve("HEAD").name();
            commit(inSub, "wanted", "l.txt", "k.txt"); // what the parent records
            git.add().addFilepattern("sub").call();
            inSub.checkout().setName(first).call();
            setting(sub.getDirectory().toPath().resolve("config"), "smudge", "echo sub>> ran && cat");
        }
        asked.clear();
        askedOnce.clear();
        said.clear();
        answer = false;

        PlatformGit.asACommand(platform, work, () -> client("updateSubmodules", (Object) new File[]{work.resolve("sub").toFile()}));

        assertThat(asked).isEmpty();
        assertThat(askedOnce).singleElement().asString().startsWith("null|").contains("echo sub").contains("could not be found out");
        assertThat(said).containsExactly(FilterGate.without(null));
        assertThat(work.resolve("sub/ran")).doesNotExist();
        assertThat(work.resolve("sub/l.txt")).hasContent("wanted l.txt");
    }

    @Test
    @DisplayName("in a linked worktree the filter stands in the main one's settings, and is asked about")
    void aLinkedWorktree() throws Exception {
        Path main = work;
        Path linked = Files.createDirectories(dir.resolve("linked")).toRealPath();
        Path its = Files.createDirectories(main.resolve(".git/worktrees/linked"));
        Files.writeString(linked.resolve(".git"), "gitdir: " + its + "\n");
        Files.writeString(its.resolve("gitdir"), linked.resolve(".git") + "\n");
        Files.writeString(its.resolve("commondir"), "../..\n");
        Files.writeString(its.resolve("HEAD"), on("main") + "\n");
        work = linked;
        PlatformGit.asACommand(platform, linked, () -> client("reset", "HEAD", constant("ResetType", "HARD")));
        assertThat(asked).isEmpty();
        assertThat(linked.resolve("main.txt")).exists();

        run("switch");

        assertThat(asked).singleElement().asString().startsWith(linked + "|").contains("echo smudge");
        assertThat(ran()).isEmpty();
        assertThat(linked.resolve("new.txt")).hasContent("side new.txt");
    }

    @Test
    @DisplayName("somebody else's use of JGit is asked about too, in words that say the repository is not known")
    void somebodyElses() throws Exception {
        try (Git git = Git.open(work.toFile())) {
            git.checkout().setName("side").call();
        }
        assertThat(asked).isEmpty();
        assertThat(askedOnce).isNotEmpty().allMatch(words -> words.startsWith("null|") && words.contains("could not be found out"));
        assertThat(ran()).isEmpty();
    }

    @Test
    @DisplayName("JGit's third place, a patch that is applied, asks as well")
    void aPatch() throws Exception {
        Path patch = Files.writeString(dir.resolve("patch"), "diff --git a/b.txt b/b.txt\n--- a/b.txt\n+++ b/b.txt\n@@ -1 +1 @@\n-one b.txt\n+patched b.txt\n");
        PlatformGit.asACommand(platform, work, () -> {
            try (Git git = Git.open(work.toFile()); FileInputStream in = new FileInputStream(patch.toFile())) {
                git.apply().setPatch(in).call();
            }
        });
        assertThat(work.resolve("b.txt")).hasContent("patched b.txt");
        assertThat(asked).hasSize(1);
        assertThat(ran()).isEmpty();
    }

    // ---- where it stands ------------------------------------------------

    @Test
    @DisplayName("the app puts it up when its window shows")
    void theAppPutsItUp() throws Exception {
        registry().set(null, theirs);
        new CommitHooks().run();
        long end = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(30);
        while (!(registry().get(null) instanceof FilterRegistry)) {
            assertThat(System.nanoTime()).as("it comes about in thirty seconds").isLessThan(end);
            java.util.concurrent.locks.LockSupport.parkNanos(20_000_000);
        }
    }

    @Test
    @DisplayName("it stands once, and JGit's own filters are registered, listed and found through it")
    void jgitsOwn() throws Exception {
        Object ours = registry().get(null);
        assertThat(ours).isInstanceOf(FilterRegistry.class);
        HookGate.stand();
        assertThat(registry().get(null)).isSameAs(ours);

        String own = "jgit://builtin/test/smudge";
        org.eclipse.jgit.attributes.FilterCommandFactory factory = (repository, in, out) -> null;
        try {
            assertThat(FilterCommandRegistry.register(own, factory)).isNull();
            assertThat(FilterCommandRegistry.getRegisteredFilterCommands()).contains(own);
            assertThat(FilterCommandRegistry.isRegistered(own)).isTrue();
            assertThat(((Map<?, ?>) ours).get(own)).isSameAs(factory);
        } finally {
            assertThat(FilterCommandRegistry.unregister(own)).isSameAs(factory);
        }
        assertThat(FilterCommandRegistry.getRegisteredFilterCommands()).doesNotContain(own);
        assertThat(asked).isEmpty();
        assertThat(askedOnce).isEmpty();
    }

    /**
     * What the gate rests on, read from the JGit that ships: the field, and
     * that no filter program starts before the registry was asked.
     */
    @Test
    @DisplayName("JGit keeps its filters in one private static map that is not final, and asks it before it starts a program, at all three places")
    void onePlace() throws Exception {
        Field field = registry();
        assertThat(field.getType()).isEqualTo(Map.class);
        assertThat(java.lang.reflect.Modifier.isStatic(field.getModifiers()) && !java.lang.reflect.Modifier.isFinal(field.getModifiers())).isTrue();

        List<String> starts = new ArrayList<>();
        try (JarFile jar = new JarFile(PlatformGit.MODULES.resolve("org-eclipse-jgit.jar").toFile())) {
            for (String type : List.of("dircache/DirCacheCheckout", "treewalk/WorkingTreeIterator", "patch/PatchApplier")) {
                var model = ClassFile.of().parse(jar.getInputStream(jar.getEntry("org/eclipse/jgit/" + type + ".class")).readAllBytes());
                for (MethodModel method : model.methods()) {
                    List<String> calls = calls(method);
                    String name = method.methodName().stringValue();
                    if (calls.contains("runInShell")) {
                        starts.add(type + "." + name);
                        assertThat(asksFirst(calls, "runInShell") || model.methods().stream().map(GitFiltersPlatformTest::calls)
                                .filter(others -> others.contains(name)).allMatch(others -> asksFirst(others, name)))
                                .as("%s asks the registry before it starts a program", starts.getLast()).isTrue();
                    }
                }
            }
        }
        assertThat(starts).containsExactly("dircache/DirCacheCheckout.runExternalFilterCommand", "treewalk/WorkingTreeIterator.filterClean",
                "patch/PatchApplier.filterClean");
    }

    private static boolean asksFirst(List<String> calls, String start) {
        int asks = calls.indexOf("isRegistered");
        return asks >= 0 && asks < calls.indexOf(start);
    }

    private static List<String> calls(MethodModel method) {
        List<String> calls = new ArrayList<>();
        method.code().ifPresent(code -> code.forEach(element -> {
            if (element instanceof InvokeInstruction call) {
                calls.add(call.name().stringValue());
            }
        }));
        return calls;
    }
}
