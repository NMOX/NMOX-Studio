package org.nmox.studio.rack.service;

import java.io.File;
import java.io.IOException;
import java.lang.classfile.ClassFile;
import java.lang.classfile.CodeElement;
import java.lang.classfile.instruction.InvokeInstruction;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.Config;
import org.eclipse.jgit.storage.file.FileBasedConfig;
import org.eclipse.jgit.util.FS;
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

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link CommitHooks} against the platform that ships: what it says a commit
 * would run is what the git window's own commit does run, and the one window
 * it stands at is the only way to a commit (ledger 166).
 */
class CommitHooksPlatformTest {

    private static final Path MODULES = Path.of("target", "nmoxstudio", "ide", "modules");
    private static URLClassLoader platform;

    @TempDir
    Path dir;

    private Path work;
    private SystemReader before;

    /** The git window's own classes out of the packaged app; JGit is on the class path. */
    @BeforeAll
    static void thePackagedModules() throws Exception {
        List<URL> jars = new ArrayList<>();
        for (String jar : List.of("org-netbeans-libs-git.jar", "org-netbeans-modules-git.jar",
                "org-netbeans-modules-versioning-util.jar")) {
            assertThat(MODULES.resolve(jar)).exists();
            jars.add(MODULES.resolve(jar).toUri().toURL());
        }
        platform = new URLClassLoader(jars.toArray(URL[]::new), CommitHooksPlatformTest.class.getClassLoader());
    }

    @AfterAll
    static void closed() throws IOException {
        platform.close();
    }

    /** JGit with nobody's settings: it reads the person's own, and may write a file of its own beside them. */
    @BeforeEach
    void aRepository() throws Exception {
        before = SystemReader.getInstance();
        SystemReader.setInstance(new NobodysSettings(before, dir.resolve("settings")));
        CommitHooks.loader = () -> platform;
        work = Files.createDirectories(dir.resolve("work")).toRealPath();
        try (Git git = Git.init().setDirectory(work.toFile()).call()) {
            Files.writeString(work.resolve("a.txt"), "a");
            git.add().addFilepattern("a.txt").call();
        }
    }

    @AfterEach
    void theirSettingsAgain() {
        CommitHooks.resetForTest();
        SystemReader.setInstance(before);
    }

    private Path hook(Path folder, String name) throws IOException {
        Path hook = Files.createDirectories(folder).resolve(name);
        Files.writeString(hook, "#!/bin/sh\necho " + name + " >> '" + dir.resolve("ran") + "'\n");
        if (hook.getFileSystem().supportedFileAttributeViews().contains("posix")) {
            Files.setPosixFilePermissions(hook, PosixFilePermissions.fromString("rwxr-xr-x"));
        }
        return hook;
    }

    /** What the git window does: its actions call this client's methods. Answers with what the hooks wrote. */
    private List<String> gitWindow(Path folder, String method, Object... arguments) throws Exception {
        Files.deleteIfExists(dir.resolve("ran"));
        Class<?> repository = platform.loadClass("org.netbeans.libs.git.GitRepository");
        Object client = repository.getMethod("createClient")
                .invoke(repository.getMethod("getInstance", File.class).invoke(null, folder.toFile()));
        Object monitor = platform.loadClass("org.netbeans.libs.git.progress.ProgressMonitor$DefaultProgressMonitor")
                .getConstructor().newInstance();
        List<Object> all = new ArrayList<>(List.of(arguments));
        all.replaceAll(argument -> argument == NONE ? null : argument);
        all.add(monitor);
        try {
            java.lang.reflect.Method wanted = java.util.Arrays.stream(client.getClass().getMethods())
                    .filter(m -> m.getName().equals(method) && m.getParameterCount() == all.size()).findFirst().orElseThrow();
            wanted.invoke(client, all.toArray());
        } finally {
            client.getClass().getMethod("release").invoke(client);
        }
        Path ran = dir.resolve("ran");
        return Files.exists(ran) ? Files.readAllLines(ran) : List.of();
    }

    private static final Object NONE = new Object();

    private List<String> commitIn(Path folder) throws Exception {
        return gitWindow(folder, "commit", new File[0], "one", NONE, NONE);
    }

    private static CommitHooks.Runs look(Path folder) {
        CommitHooks.Runs runs = CommitHooks.lookWithJGit(folder.toFile());
        assertThat(runs.known()).as("JGit was asked").isTrue();
        return runs;
    }

    @Test
    @DisplayName("a repository without hooks has nothing to ask about")
    void noHooks() {
        assertThat(look(work).nothing()).isTrue();
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "LAW_DOES_NOT_APPLY: JGit runs no hook on Windows unless Cygwin is on the PATH")
    @DisplayName("the three hooks a commit runs are the three that are named, in that order, and looking runs none")
    void whatIsNamedIsWhatRuns() throws Exception {
        Path hooks = work.resolve(".git/hooks");
        for (String name : List.of("pre-commit", "prepare-commit-msg", "commit-msg", "post-commit", "pre-push")) {
            hook(hooks, name);
        }
        List<String> named = look(work).files().stream().map(File::getName).toList();
        assertThat(dir.resolve("ran")).as("looking runs nothing").doesNotExist();

        assertThat(commitIn(work)).isEqualTo(named).containsExactly("pre-commit", "commit-msg", "post-commit");
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "LAW_DOES_NOT_APPLY: Windows has no execute permission to take away")
    @DisplayName("a hook that may not be executed is not named and does not run")
    void aHookThatMayNotRun() throws Exception {
        Files.setPosixFilePermissions(hook(work.resolve(".git/hooks"), "pre-commit"), PosixFilePermissions.fromString("rw-r--r--"));
        assertThat(look(work).nothing()).isTrue();
        assertThat(commitIn(work)).isEmpty();
    }

    @Test
    @DisplayName("a hooks folder set by an included settings file is found, and its hook with it")
    void aFolderSetByAnIncludedFile() throws Exception {
        Files.writeString(work.resolve(".git/more"), "[core]\n\thooksPath = .husky\n");
        Files.writeString(work.resolve(".git/config"), "[include]\n\tpath = more\n", java.nio.file.StandardOpenOption.APPEND);
        Path hook = hook(work.resolve(".husky"), "commit-msg");

        CommitHooks.Runs runs = look(work);
        assertThat(runs.folder()).isEqualTo(work.resolve(".husky").toFile());
        assertThat(runs.files()).extracting(f -> f.toPath().toRealPath()).containsExactly(hook.toRealPath());

        Files.delete(hook);
        assertThat(look(work).nothing()).as("the folder is still set").isFalse();
        Files.delete(work.resolve(".husky"));
        assertThat(look(work).nothing()).as("set to a folder that is not there").isTrue();
    }

    @Test
    @DisplayName("a linked worktree has the hooks of the repository it belongs to")
    void aLinkedWorktree() throws Exception {
        Path hook = hook(work.resolve(".git/hooks"), "pre-commit");
        Path linked = Files.createDirectories(dir.resolve("linked"));
        Path own = Files.createDirectories(work.resolve(".git/worktrees/linked"));
        Files.writeString(own.resolve("HEAD"), "ref: refs/heads/linked\n");
        Files.writeString(own.resolve("commondir"), "../..\n");
        Files.writeString(own.resolve("gitdir"), linked.resolve(".git") + "\n");
        Files.writeString(linked.resolve(".git"), "gitdir: " + own + "\n");

        assertThat(look(linked).files()).extracting(f -> f.toPath().toRealPath()).containsExactly(hook.toRealPath());
    }

    /**
     * What item 166 still says is open. When a platform bump makes one of
     * these run nothing, the item and SECURITY.md have a sentence too many.
     */
    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "LAW_DOES_NOT_APPLY: JGit runs no hook on Windows unless Cygwin is on the PATH")
    @DisplayName("a cherry-pick, a merge, a revert and a push run hooks too, and nobody is asked: item 166's bound, measured")
    void whatIsNotAskedAbout() throws Exception {
        commitIn(work);
        try (Git git = Git.open(work.toFile())) {
            git.checkout().setCreateBranch(true).setName("side").call();
            Files.writeString(work.resolve("b.txt"), "b");
            git.add().addFilepattern("b.txt").call();
            git.commit().setMessage("side").call();
            git.checkout().setName("master").call();
            Files.writeString(work.resolve("c.txt"), "c");
            git.add().addFilepattern("c.txt").call();
            git.commit().setMessage("main").call();
            Git.init().setBare(true).setDirectory(dir.resolve("remote").toFile()).call().close();
        }
        for (String name : List.of("pre-commit", "commit-msg", "post-commit", "pre-push")) {
            hook(work.resolve(".git/hooks"), name);
        }
        Object begin = platform.loadClass("org.netbeans.libs.git.GitClient$CherryPickOperation").getField("BEGIN").get(null);

        assertThat(gitWindow(work, "cherryPick", begin, new String[]{"side"})).containsExactly("post-commit");
        Files.delete(work.resolve(".git/hooks/post-commit"));
        Files.delete(work.resolve(".git/hooks/commit-msg"));
        assertThat(gitWindow(work, "merge", "side")).containsExactly("pre-commit");
        assertThat(gitWindow(work, "revert", "HEAD^", "back", true)).containsExactly("pre-commit");
        assertThat(gitWindow(work, "push", dir.resolve("remote").toUri().toString(),
                List.of("refs/heads/master:refs/heads/master"), List.of())).containsExactly("pre-push");
    }

    @Test
    @DisplayName("the commit window's panel keeps its repository in the field that is read")
    void thePanelIsAsRead() throws Exception {
        Class<?> panel = Class.forName(CommitHooks.PANEL, false, platform);
        assertThat(panel.getDeclaredField(CommitHooks.REPOSITORY).getType()).isEqualTo(File.class);
    }

    /**
     * Read from the module that ships: who calls the client's commit, who
     * starts that, and that it asked the window first. A platform bump that
     * adds a commit without the window fails here.
     */
    @Test
    @DisplayName("nothing in the git module commits but the commit action, after its window said yes")
    void theWindowIsTheOnlyWay() throws Exception {
        String action = "org/netbeans/modules/git/ui/commit/CommitAction";
        assertThat(callers(call -> call.owner().asInternalName().equals("org/netbeans/modules/git/client/GitClient")
                && call.name().equalsString("commit")))
                .as("the client's own is its short form calling the long one")
                .containsExactly("org/netbeans/modules/git/client/GitClient", action + "$CommitProgressSupport");
        assertThat(callers(call -> call.owner().asInternalName().equals("org/netbeans/libs/git/GitClient")
                && call.name().equalsString("commit")))
                .allMatch(caller -> caller.startsWith("org/netbeans/modules/git/client/GitClient$")).hasSize(1);
        assertThat(callers(call -> call.owner().asInternalName().equals(action + "$CommitProgressSupport")
                && call.name().equalsString("<init>"))).containsExactly(action + "$1");
        assertThat(callers(call -> call.owner().asInternalName().equals(CommitHooks.PANEL.replace('.', '/'))
                && call.name().equalsString("open"))).containsExactly(action + "$1");
    }

    private static Set<String> callers(Predicate<InvokeInstruction> wanted) throws IOException {
        Set<String> callers = new TreeSet<>();
        try (JarFile jar = new JarFile(MODULES.resolve("org-netbeans-modules-git.jar").toFile())) {
            for (Enumeration<JarEntry> all = jar.entries(); all.hasMoreElements();) {
                JarEntry entry = all.nextElement();
                if (!entry.getName().endsWith(".class")) {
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

    /** The computer's clock and names, and settings files of the test's own. */
    private static final class NobodysSettings extends SystemReader {
        private final SystemReader real;
        private final Path folder;

        NobodysSettings(SystemReader real, Path folder) {
            this.real = real;
            this.folder = folder;
        }

        private FileBasedConfig own(Config parent, FS fs, String name) {
            return new FileBasedConfig(parent, folder.resolve(name).toFile(), fs);
        }

        @Override
        public String getHostname() {
            return "nobody";
        }

        @Override
        public String getenv(String variable) {
            return variable.startsWith("GIT_") || variable.startsWith("XDG_") ? null : real.getenv(variable);
        }

        @Override
        public String getProperty(String key) {
            return key.equals("user.home") ? folder.toString() : real.getProperty(key);
        }

        @Override
        public FileBasedConfig openUserConfig(Config parent, FS fs) {
            return own(parent, fs, "user");
        }

        @Override
        public FileBasedConfig openSystemConfig(Config parent, FS fs) {
            return own(parent, fs, "system");
        }

        @Override
        public FileBasedConfig openJGitConfig(Config parent, FS fs) {
            return own(parent, fs, "jgit");
        }

        @Override
        public long getCurrentTime() {
            return real.getCurrentTime();
        }

        @Override
        public int getTimezone(long when) {
            return 0;
        }
    }
}
