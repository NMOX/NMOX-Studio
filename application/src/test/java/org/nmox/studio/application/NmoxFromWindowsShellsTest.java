package org.nmox.studio.application;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.nmox.studio.core.process.ProcessSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * {@code nmox}, typed in the shells of Windows (ledger 185): the program the
 * installer puts on PATH, made from {@code nmox.cs} as its build makes it,
 * with the real {@code nmox.cmd} behind it and a launcher that writes down
 * what it was given.
 */
@EnabledOnOs(value = OS.WINDOWS, disabledReason = "LAW_DOES_NOT_APPLY: the program is for Windows' own shells")
class NmoxFromWindowsShellsTest {

    private static final Path WINDOWS = Path.of("..", "packaging", "windows");

    private static final String RECORDER = """
            using System; using System.IO;
            static class Recorder { static void Main(string[] a) {
                string to = Path.Combine(AppDomain.CurrentDomain.BaseDirectory, "..\\\\record.txt");
                File.WriteAllLines(to + ".tmp", a); File.Move(to + ".tmp", to); } }
            """;

    @TempDir
    Path tmp;

    private Path app;
    private Path cli;
    private Path here;
    private Path said;

    @BeforeEach
    void anInstalledCommand() throws Exception {
        app = Files.createDirectories(tmp.toRealPath().resolve("NMOX & Studio (1)"));
        cli = Files.createDirectories(app.resolve("cli"));
        said = tmp.resolve("said.txt");
        Files.copy(WINDOWS.resolve("nmox.cmd"), cli.resolve("nmox.cmd"));
        compile(WINDOWS.resolve("nmox.cs").toAbsolutePath().normalize(), cli.resolve("nmox.exe"));
        Path recorder = Files.writeString(tmp.resolve("recorder.cs"), RECORDER);
        compile(recorder, Files.createDirectories(app.resolve("bin")).resolve("nmoxstudio64.exe"));
        here = Files.createDirectories(tmp.toRealPath().resolve("a folder"));
        Files.writeString(here.resolve("ran.cmd"), "@echo a program of the folder>>\"" + app.resolve("ran") + "\"\r\n");
    }

    private void compile(Path source, Path to) throws Exception {
        Path compiler = Path.of(System.getenv("WINDIR"), "Microsoft.NET", "Framework64", "v4.0.30319", "csc.exe");
        assertThat(end(new ProcessBuilder(compiler.toString(), "/nologo", "/warnaserror", "/optimize", "/out:" + to, source.toString())))
                .as(said()).isZero();
    }

    private int end(ProcessBuilder pb) throws Exception {
        Process p = pb.redirectErrorStream(true).redirectInput(ProcessBuilder.Redirect.from(new java.io.File("NUL")))
                .redirectOutput(said.toFile()).start();
        assertThat(p.waitFor(60, TimeUnit.SECONDS)).as("it ended: " + said()).isTrue();
        return p.exitValue();
    }

    private String said() throws IOException {
        return Files.exists(said) ? new String(Files.readAllBytes(said), StandardCharsets.UTF_8).strip() : "";
    }

    /** One line, typed in {@code shell}. */
    private int typed(String shell, String line) throws Exception {
        Path script = tmp.resolve("typed.ps1"); // 5.1 reads a file as UTF-8 only with the mark
        Files.writeString(script, "\uFEFF$env:PATHEXT = '.COM;.EXE;.BAT;.CMD'\r\n" + line + "\r\nexit $LASTEXITCODE\r\n");
        ProcessBuilder pb = new ProcessBuilder(shell, "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", script.toString());
        ProcessSupport.setVariable(pb.environment(), "PATH", cli + ";" + System.getenv("PATH"));
        return end(pb.directory(here.toFile()));
    }

    private List<String> launcherWasGiven() throws Exception {
        Path record = app.resolve("record.txt");
        for (int i = 0; i < 100 && !Files.exists(record); i++) {
            TimeUnit.MILLISECONDS.sleep(100); // START has returned, the launcher is on its way
        }
        assertThat(record).as("the launcher started: " + said()).exists();
        List<String> lines = Files.readAllLines(record);
        Files.delete(record);
        return lines;
    }

    private static void assumeThere(String shell) {
        boolean there = false;
        for (String folder : System.getenv("PATH").split(";")) {
            there |= !folder.isBlank() && Files.exists(Path.of(folder.replace("\"", ""), shell + ".exe"));
        }
        assumeTrue(there, shell + " is not on this computer");
    }

    @ParameterizedTest
    @ValueSource(strings = {"powershell", "pwsh"})
    @DisplayName("a name arrives as it is, and what follows an & in it is not run")
    void namesArriveWhole(String shell) throws Exception {
        assumeThere(shell);
        List<String> names = List.of("a&ran&b.txt", "%CD%.txt", "a^b.txt", "p%NMOXNOPE%q ^r &s !t.js", "caf\u00e9.txt", "\u65e5\u672c.txt",
                "a=b;c,d.txt", "%V", "(x).txt", "it's.txt", "a&ran.txt");
        List<String> want = new ArrayList<>();
        StringBuilder line = new StringBuilder("nmox");
        for (String name : names) {
            Files.writeString(here.resolve(name), "x");
            line.append(" '").append(name.replace("'", "''")).append('\'');
            want.add("--open");
            want.add(here.resolve(name).toString());
        }
        assertThat(typed(shell, line.toString())).as(said()).isZero();
        assertThat(launcherWasGiven()).isEqualTo(want);
        assertThat(app.resolve("ran")).doesNotExist();

        // the same without the program: what this test is there to see
        Files.delete(cli.resolve("nmox.exe"));
        typed(shell, "nmox 'a&ran&b.txt'");
        assertThat(app.resolve("ran")).as("PowerShell and a command file alone").exists();
    }

    @ParameterizedTest
    @ValueSource(strings = {"powershell", "pwsh"})
    @DisplayName("a folder completed with Tab, a drive, and an option's value may end in a backslash")
    void aBackslashAtTheEnd(String shell) throws Exception {
        assumeThere(shell);
        Path inner = Files.createDirectories(here.resolve("my dir"));
        Path short_ = Files.createDirectories(here.resolve("sub"));
        assertThat(typed(shell, "nmox '.\\my dir\\' .\\sub\\ --userdir 'u d\\' C:\\ -J-Dx=y")).as(said()).isZero();
        List<String> given = launcherWasGiven();
        assertThat(given).hasSize(9);
        assertThat(given.subList(0, 5)).containsExactly("--aim", inner.toString(), "--aim", short_.toString(), "--userdir");
        assertThat(given.get(5)).as("the one or two a shell writes").matches("u d\\\\{1,2}");
        assertThat(given.subList(6, 9)).containsExactly("--aim", "C:\\", "-J-Dx=y");
    }

    @ParameterizedTest
    @ValueSource(strings = {"powershell", "pwsh"})
    @DisplayName("what cannot be opened is said, with the exit code, and nothing starts")
    void refusalsSpeak(String shell) throws Exception {
        assumeThere(shell);
        Files.writeString(here.resolve("there.txt"), "x");
        assertThat(typed(shell, "nmox there.txt gone.txt")).isEqualTo(2);
        assertThat(said()).isEqualTo("nmox: gone.txt: no such file or folder");
        assertThat(typed(shell, "nmox \"there.txt`nran\"")).isEqualTo(2);
        assertThat(said()).startsWith("nmox: there.txt").endsWith("no such file or folder");
        assertThat(typed(shell, "$many = 1..900 | % { 'there.txt' }; nmox @many")).isEqualTo(2);
        assertThat(said()).isEqualTo("nmox: too many names for one command");
        assertThat(typed(shell, "$many = 1..300 | % { 'there.txt' }; nmox @many")).as("short names, long once their folder is in front").isEqualTo(2);
        assertThat(said()).isEqualTo("nmox: too many names for one command");
        for (String quote : List.of("nmox 'there.txt\"x'", "nmox 'there.txt\"x y'", "nmox 'there.txt' 'a\" b'")) {
            assertThat(typed(shell, quote)).as(quote).isEqualTo(2);
            assertThat(said()).as(quote).isEqualTo("nmox: a quote inside a name or an option cannot be handed on");
        }
        Path odd = Files.createDirectories(tmp.toRealPath().resolve("t!m!p"));
        assertThat(typed(shell, "$env:TEMP = '" + odd + "'; nmox there.txt gone.txt")).isEqualTo(2);
        try (var left = Files.list(odd)) {
            assertThat(left).as("the request that was begun is taken back").isEmpty();
        }
        assertThat(app.resolve("record.txt")).doesNotExist();
        assertThat(app.resolve("ran")).doesNotExist();
    }

    @ParameterizedTest
    @ValueSource(strings = {"powershell", "pwsh"})
    @DisplayName("in a folder of another computer, where cmd cannot stand, a short name is refused and a whole one is opened")
    void inANetworkFolder(String shell) throws Exception {
        assumeThere(shell);
        Files.writeString(here.resolve("there.txt"), "x");
        String share = "\\\\localhost\\" + here.toString().replaceFirst(":", "\\$");
        assumeTrue(Files.isDirectory(Path.of(share)), "this computer shows its drives to itself");
        String go = "Set-Location -LiteralPath '" + share + "'; ";
        for (String name : List.of(".", "there.txt")) {
            assertThat(typed(shell, go + "nmox " + name)).as(name).isEqualTo(2);
            assertThat(said()).isEqualTo("nmox: " + name + ": in a network folder, give the whole path, from \\\\ on");
        }
        assertThat(app.resolve("record.txt")).doesNotExist();
        assertThat(typed(shell, go + "nmox '" + share + "\\there.txt'")).as(said()).isZero();
        assertThat(said()).as("and cmd has nothing to remark").isEmpty();
        assertThat(launcherWasGiven()).containsExactly("--open", share + "\\there.txt");
    }

    @Test
    @DisplayName("nmox alone starts the IDE, and --help speaks, from cmd as well")
    void fromCmd() throws Exception {
        ProcessBuilder pb = new ProcessBuilder("cmd.exe", "/d", "/c", "nmox");
        ProcessSupport.setVariable(pb.environment(), "PATH", cli + ";" + System.getenv("PATH"));
        assertThat(end(pb.directory(here.toFile()))).as(said()).isZero();
        assertThat(launcherWasGiven()).isEmpty();
        pb.command("cmd.exe", "/d", "/c", "nmox", "--help");
        assertThat(end(pb)).isZero();
        assertThat(said()).startsWith("Usage: nmox [options]").contains("as File > Open Folder... does");
        pb.command("cmd.exe", "/d", "/c", "nmox . \"\" ran.cmd");
        assertThat(end(pb)).as("nothing is no name, and not the end of the line").isEqualTo(2);
        assertThat(said()).isEqualTo("nmox: : no such file or folder");
        assertThat(app.resolve("record.txt")).doesNotExist();
    }
}
