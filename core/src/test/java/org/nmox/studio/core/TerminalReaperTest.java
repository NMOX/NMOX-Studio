package org.nmox.studio.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.core.process.ProcessSupport;
import org.nmox.studio.core.process.WaitingInNmox;
import org.nmox.studio.testsupport.StandIn;
import org.openide.util.BaseUtilities;

import static org.assertj.core.api.Assertions.assertThat;

/** The Terminal's shells are hung up when the IDE quits (3.2 walk). */
class TerminalReaperTest {

    private static final boolean WINDOWS = BaseUtilities.isWindows();

    @TempDir
    Path requests;

    private Path request;

    /** The folder nmox asks with; a command waits while it is there. */
    private void somebodyWaits() throws IOException {
        request = Files.createDirectory(requests.resolve("nmox-request.test"));
        WaitingInNmox.began(request.toFile());
    }

    @AfterEach
    void nobodyWaits() throws IOException {
        if (request != null) {
            Files.deleteIfExists(request);
        }
    }

    @Test
    @DisplayName("the pty helper is recognised by where native execution unpacks it, and nothing else is")
    void recognisesTheHelper() {
        assertThat(TerminalReaper.isPtyHelper(
                "/private/var/folders/xn/abc/T/dlight_david/b8d4fb8/01680434851/pty")).isTrue();
        assertThat(TerminalReaper.isPtyHelper("/tmp/dlight_ana/1/2/pty")).isTrue();
        assertThat(TerminalReaper.isPtyHelper("/bin/zsh")).isFalse();
        assertThat(TerminalReaper.isPtyHelper("/usr/local/bin/pty")).as("a pty not unpacked by the platform").isFalse();
        assertThat(TerminalReaper.isPtyHelper("/tmp/dlight_ana/1/2/pty-other")).isFalse();
        assertThat(TerminalReaper.isPtyHelper(null)).isFalse();
        assertThat(TerminalReaper.isPtyHelper("/tmp/dlight_ana/1/2/pty (deleted)"))
                .as("Linux names a removed executable so").isTrue();
        assertThat(TerminalReaper.isPtyHelper("C:\\Users\\ana\\AppData\\Local\\Temp\\dlight_ana\\1\\pty.exe")).isTrue();
    }

    @Test
    @DisplayName("hanging up ends the helper among the children and leaves every other child running")
    void endsOnlyTheHelper(@TempDir Path dir) throws Exception {
        Path pty = StandIn.at(dir.resolve("dlight_test/h/1/pty")).reads(null).make();
        Path sleeper = StandIn.at(dir.resolve("sleeper")).reads(null).make();
        Process helper = start(pty);
        Process other = start(sleeper);
        try {
            // a script's command reads as its shell; the census is fed the
            // handle with the helper's own path as its command
            int asked = TerminalReaper.hangUp(Stream.of(
                    fake(helper.toHandle(), pty.toString()), fake(other.toHandle(), sleeper.toString())));
            assertThat(asked).isEqualTo(1);
            assertThat(helper.waitFor(5, TimeUnit.SECONDS)).as("the helper ended").isTrue();
            assertThat(other.isAlive()).as("another child is not the reaper's").isTrue();
        } finally {
            ProcessSupport.killTreeAndWait(helper, Duration.ofSeconds(10));
            ProcessSupport.killTreeAndWait(other, Duration.ofSeconds(10));
        }
    }

    @Test
    @DisplayName("git is git wherever it is installed, and nothing else is")
    void recognisesGit() {
        assertThat(TerminalReaper.isGit("/Library/Developer/CommandLineTools/usr/bin/git")).isTrue();
        assertThat(TerminalReaper.isGit("/opt/homebrew/Cellar/git/2.51.0/bin/git")).isTrue();
        assertThat(TerminalReaper.isGit("C:\\Program Files\\Git\\mingw64\\bin\\git.exe")).isTrue();
        assertThat(TerminalReaper.isGit("/usr/bin/git-lfs")).isFalse();
        assertThat(TerminalReaper.isGit("/bin/zsh")).isFalse();
        assertThat(TerminalReaper.isGit(null)).isFalse();
    }

    /**
     * A Terminal with a git in it. On Windows the two are started side by
     * side: beneath the Cygwin shell of a real one Java finds no git either.
     */
    private record Terminal(Path pty, Process helper, Process beside) {

        /** The helper's handle, reading as the pty it is. */
        ProcessHandle handle() {
            return fake(helper.toHandle(), pty.toString());
        }

        ProcessHandle git() throws InterruptedException {
            return beside != null ? beside.toHandle() : gitUnder(helper);
        }
    }

    /** Windows' half: a helper that stays, and the git. */
    private static Terminal terminal(Path dir, Path folder, String... git) throws IOException {
        Path pty = StandIn.at(dir.resolve("dlight_test/h/1/pty")).reads(null).make();
        return new Terminal(pty, start(pty), isolatedGit(new ProcessBuilder(git).directory(folder.toFile())).start());
    }

    /**
     * A fake pty helper at {@code dir/dlight_test/h/1/pty} running
     * {@code body}, then {@code exec sleep 30} so the helper's own pid is
     * what a hang-up ends. The gits it runs are the REAL git: a shell script
     * named git reads as {@code /bin/sh}, and a copy of {@code sleep} named
     * git is killed at launch on macOS — the first two cuts of these tests,
     * the first of which passed recognising nothing.
     */
    private static Path fakePty(Path dir, String body) throws IOException {
        Path pty = Files.createDirectories(dir.resolve("dlight_test").resolve("h").resolve("1")).resolve("pty");
        Files.writeString(pty, "#!/bin/sh\n" + body + "\nexec sleep 30\n");
        pty.toFile().setExecutable(true);
        return pty;
    }

    /** git with no user, system or harness configuration (a developer's GIT_EDITOR=true would win otherwise). */
    private static ProcessBuilder isolatedGit(ProcessBuilder pb) {
        pb.environment().remove("GIT_EDITOR");
        pb.environment().remove("VISUAL");
        pb.environment().remove("EDITOR");
        pb.environment().put("GIT_CONFIG_GLOBAL", "/dev/null");
        pb.environment().put("GIT_CONFIG_NOSYSTEM", "1");
        pb.environment().put("GIT_TERMINAL_PROMPT", "0");
        return pb.redirectErrorStream(true);
    }

    /**
     * A helper whose git is {@code git commit} in a fresh repository, its
     * editor a script named like the launcher ({@code nmox-editor}) that
     * waits {@code editorSeconds} and gives up, so the commit aborts. The
     * edit-request watcher has said that somebody waits, as it does.
     */
    private Terminal gitCommitting(Path dir, String editorSeconds) throws Exception {
        return gitCommitting(dir, editorSeconds, "nmox-editor");
    }

    private Terminal gitCommitting(Path dir, String editorSeconds, String name) throws Exception {
        Path repo = Files.createDirectories(dir.resolve("repo"));
        Path editor = dir.resolve(name);
        Files.writeString(editor, "#!/bin/sh\nsleep " + editorSeconds + "\nexit 1\n");
        editor.toFile().setExecutable(true);
        for (String[] cmd : new String[][] {{"git", "init", "-q"}}) {
            assertThat(isolatedGit(new ProcessBuilder(cmd).directory(repo.toFile())).start()
                    .waitFor(20, TimeUnit.SECONDS)).isTrue();
        }
        Files.writeString(repo.resolve("a.txt"), "a\n");
        assertThat(isolatedGit(new ProcessBuilder("git", "add", "a.txt").directory(repo.toFile())).start()
                .waitFor(20, TimeUnit.SECONDS)).isTrue();
        somebodyWaits();
        if (WINDOWS) {
            Path command = Files.writeString(dir.resolve(name + ".cmd"), "@%SystemRoot%\\System32\\ping.exe -n "
                    + (Integer.parseInt(editorSeconds) + 1) + " 127.0.0.1 >nul\r\n@exit /b 1\r\n");
            return terminal(dir, repo, "git", "-c", "core.editor='" + command.toString().replace('\\', '/') + "'",
                    "-c", "user.name=t", "-c", "user.email=t@example.com", "commit", "-q");
        }
        Path pty = fakePty(dir, "cd \"$1\" && git -c core.editor=\"$2\" -c user.name=t -c user.email=t@example.com commit -q");
        return new Terminal(pty, isolatedGit(new ProcessBuilder(pty.toString(), repo.toString(), editor.toString())).start(), null);
    }

    private static ProcessHandle gitUnder(Process helper) throws InterruptedException {
        for (int i = 0; i < 250; i++) {
            java.util.Optional<ProcessHandle> g = helper.descendants()
                    .filter(p -> TerminalReaper.isGit(p.info().command().orElse(null))).findFirst();
            if (g.isPresent()) {
                return g.get();
            }
            Thread.sleep(20);
        }
        throw new AssertionError("the helper never started its git");
    }

    private static boolean runs(ProcessHandle git, String editor) {
        return git.descendants().anyMatch(d -> d.info().commandLine().filter(line -> line.contains(editor)).isPresent());
    }

    /** Waits until git has its nmox editor beneath it. */
    private static void editorUnder(ProcessHandle git) throws InterruptedException {
        for (int i = 0; i < 250 && !TerminalReaper.editsInNmox(git); i++) {
            Thread.sleep(20);
        }
        assertThat(TerminalReaper.editsInNmox(git)).as("git started its nmox editor").isTrue();
    }

    /**
     * Gathers every process beneath the helper and beneath each one seen
     * before BEFORE killing any, so none is orphaned by its parent dying
     * first (8th review: a leftover {@code sleep 30} per run).
     */
    private static void killAll(java.util.List<ProcessHandle> seen, Terminal terminal) {
        Process helper = terminal.helper();
        if (terminal.beside() != null) {
            ProcessSupport.killTreeAndWait(terminal.beside(), Duration.ofSeconds(10));
        }
        java.util.Set<ProcessHandle> all = new java.util.LinkedHashSet<>();
        helper.descendants().forEach(all::add);
        for (ProcessHandle h : seen) {
            h.descendants().forEach(all::add);
            all.add(h);
        }
        all.forEach(ProcessHandle::destroyForcibly);
        ProcessSupport.killTreeAndWait(helper, Duration.ofSeconds(10));
    }

    @Test
    @DisplayName("an nmox editor anywhere on a command line is recognised, other editors are not")
    void recognisesNmoxEditors() {
        assertThat(TerminalReaper.namesNmox("/bin/sh /usr/local/bin/nmox -w .git/COMMIT_EDITMSG")).isTrue();
        assertThat(TerminalReaper.namesNmox("/bin/sh /tmp/w/bin/nmoxw --jdkhome /x -w .git/COMMIT_EDITMSG")).isTrue();
        assertThat(TerminalReaper.namesNmox("C:\\Program Files\\NMOX Studio\\bin\\nmox -w m")).isTrue();
        assertThat(TerminalReaper.namesNmox("vim .git/COMMIT_EDITMSG")).isFalse();
        assertThat(TerminalReaper.namesNmox("less -R")).isFalse();
    }

    @Test
    @DisplayName("hanging up waits for a git whose editor is nmox, then ends the helper")
    void hangUpLetsGitLand(@TempDir Path dir) throws Exception {
        Terminal terminal = gitCommitting(dir, "1");
        Process helper = terminal.helper();
        java.util.List<ProcessHandle> all = new java.util.ArrayList<>();
        try {
            ProcessHandle git = terminal.git();
            editorUnder(git);
            all.addAll(helper.descendants().toList());
            assertThat(TerminalReaper.hangUp(Stream.of(terminal.handle()))).isEqualTo(1);
            assertThat(git.isAlive()).as("git finished before the hang-up").isFalse();
            assertThat(helper.waitFor(5, TimeUnit.SECONDS)).as("then the helper ended").isTrue();
        } finally {
            killAll(all, terminal);
        }
    }

    @Test
    @DisplayName("any other git (a pager, another editor) holds the quit up not at all")
    void otherGitIsNotWaitedFor(@TempDir Path dir) throws Exception {
        somebodyWaits(); // and it is not this git
        Terminal terminal;
        if (WINDOWS) {
            terminal = terminal(dir, dir, "git", "hash-object", "--stdin");
        } else {
            Path pty = fakePty(dir, "sleep 30 | git hash-object --stdin");
            terminal = new Terminal(pty, isolatedGit(new ProcessBuilder(pty.toString())).start(), null);
        }
        java.util.List<ProcessHandle> all = new java.util.ArrayList<>();
        try {
            ProcessHandle git = terminal.git();
            all.addAll(terminal.helper().descendants().toList());
            long t0 = System.currentTimeMillis();
            TerminalReaper.hangUp(Stream.of(terminal.handle()));
            assertThat(System.currentTimeMillis() - t0).as("no grace for a git with no nmox editor").isLessThan(1_500);
            assertThat(git.isAlive()).isTrue();
        } finally {
            killAll(all, terminal);
        }
    }

    @Test
    @DisplayName("a git with another program for its editor is not waited for: its name says so, and on Windows that nobody waits in nmox")
    void anotherEditorIsNotWaitedFor(@TempDir Path dir) throws Exception {
        Terminal terminal = gitCommitting(dir, "30", "another-editor");
        java.util.List<ProcessHandle> all = new java.util.ArrayList<>();
        try {
            ProcessHandle git = terminal.git();
            if (WINDOWS) {
                editorUnder(git); // a command file, as nmox.cmd is
            } else {
                for (int i = 0; i < 250 && !runs(git, "another-editor"); i++) {
                    Thread.sleep(20);
                }
                assertThat(runs(git, "another-editor")).as("git started its editor").isTrue();
            }
            all.addAll(terminal.helper().descendants().toList());
            if (WINDOWS) {
                Files.delete(request);
            }
            long t0 = System.currentTimeMillis();
            TerminalReaper.awaitGit(java.util.List.of(terminal.helper().toHandle()), 5_000);
            assertThat(System.currentTimeMillis() - t0).isLessThan(2_500);
            assertThat(git.isAlive()).isTrue();
        } finally {
            killAll(all, terminal);
        }
    }

    @Test
    @DisplayName("a git whose nmox editor will not finish costs only the grace")
    void graceIsBounded(@TempDir Path dir) throws Exception {
        Terminal terminal = gitCommitting(dir, "30");
        Process helper = terminal.helper();
        java.util.List<ProcessHandle> all = new java.util.ArrayList<>();
        try {
            ProcessHandle git = terminal.git();
            editorUnder(git);
            all.addAll(helper.descendants().toList());
            long t0 = System.currentTimeMillis();
            TerminalReaper.awaitGit(java.util.List.of(helper.toHandle()), 300);
            long waited = System.currentTimeMillis() - t0;
            assertThat(waited).as("it waited for the grace").isGreaterThanOrEqualTo(250).isLessThan(3_000);
            assertThat(git.isAlive()).isTrue();
        } finally {
            killAll(all, terminal);
        }
    }

    @Test
    @DisplayName("the hook is registered at startup")
    void registersTheHook() {
        new TerminalReaper().run();
        assertThat(TerminalReaper.register()).as("registered, and a second call adds nothing").isTrue();
    }

    private static Process start(Path script) throws IOException {
        return new ProcessBuilder(script.toString()).redirectErrorStream(true).start();
    }

    /** A handle whose command is {@code command}, everything else the real one's. */
    private static ProcessHandle fake(ProcessHandle real, String command) {
        return new ProcessHandle() {
            @Override public long pid() { return real.pid(); }
            @Override public java.util.Optional<ProcessHandle> parent() { return real.parent(); }
            @Override public Stream<ProcessHandle> children() { return real.children(); }
            @Override public Stream<ProcessHandle> descendants() { return real.descendants(); }
            @Override public ProcessHandle.Info info() {
                ProcessHandle.Info i = real.info();
                return new ProcessHandle.Info() {
                    @Override public java.util.Optional<String> command() { return java.util.Optional.of(command); }
                    @Override public java.util.Optional<String> commandLine() { return i.commandLine(); }
                    @Override public java.util.Optional<String[]> arguments() { return i.arguments(); }
                    @Override public java.util.Optional<java.time.Instant> startInstant() { return i.startInstant(); }
                    @Override public java.util.Optional<java.time.Duration> totalCpuDuration() { return i.totalCpuDuration(); }
                    @Override public java.util.Optional<String> user() { return i.user(); }
                };
            }
            @Override public java.util.concurrent.CompletableFuture<ProcessHandle> onExit() { return real.onExit(); }
            @Override public boolean supportsNormalTermination() { return real.supportsNormalTermination(); }
            @Override public boolean destroy() { return real.destroy(); }
            @Override public boolean destroyForcibly() { return real.destroyForcibly(); }
            @Override public boolean isAlive() { return real.isAlive(); }
            @Override public int compareTo(ProcessHandle o) { return real.compareTo(o); }
        };
    }
}
