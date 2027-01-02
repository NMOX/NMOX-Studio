package org.nmox.studio.core.process;

import java.io.File;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ToolLocatorTest {

    /** A tool every machine of this kind has: on Windows its file name has an ending the caller leaves out. */
    private static String standardTool() {
        return org.openide.util.BaseUtilities.isWindows() ? "cmd" : "sh";
    }

    @Test
    @DisplayName("Should resolve a standard tool to an absolute path")
    void shouldResolveStandardTool() {
        String resolved = ToolLocator.resolve(standardTool());
        assertThat(new File(resolved)).isAbsolute().isFile();
    }

    @Test
    @DisplayName("Should leave unknown tools unchanged for the OS to report")
    void shouldLeaveUnknownToolsAlone() {
        assertThat(ToolLocator.resolve("definitely-not-a-real-tool-xyz"))
                .isEqualTo("definitely-not-a-real-tool-xyz");
    }

    @Test
    @DisplayName("Should not touch commands that are already paths")
    void shouldNotTouchAbsolutePaths() {
        String path = File.separator + "opt" + File.separator + "thing";
        assertThat(ToolLocator.resolve(path)).isEqualTo(path);
    }

    @Test
    @DisplayName("Should resolve only the executable of a command line")
    void shouldResolveCommandHead() {
        List<String> resolved = ToolLocator.resolveCommand(List.of(standardTool(), "-c", "echo hi"));
        assertThat(new File(resolved.get(0))).isAbsolute().isFile();
        assertThat(resolved.subList(1, 3)).containsExactly("-c", "echo hi");
    }

    @Test
    @DisplayName("Augmented PATH must include every existing PATH entry")
    void augmentedPathKeepsExistingEntries() {
        String envPath = System.getenv("PATH");
        if (envPath == null) {
            return;
        }
        String augmented = ToolLocator.augmentedPath();
        for (String dir : envPath.split(File.pathSeparator)) {
            if (!dir.isBlank() && new File(dir).isDirectory()) {
                assertThat(augmented).contains(dir);
            }
        }
    }

    @Test
    @DisplayName("An empty command list resolves to itself")
    void emptyCommandListUnchanged() {
        assertThat(ToolLocator.resolveCommand(java.util.List.of())).isEmpty();
    }

    /** The path as {@link java.io.File} writes its folders: on Windows some of them stand there with a slash. */
    private static String pathOfFiles() {
        return ToolLocator.augmentedPath().replace('/', java.io.File.separatorChar);
    }

    @Test
    @DisplayName("a tool installed after it was looked for is found a moment later, or at once when the misses are forgotten")
    void anInstallIsSeenOnceTheMissesAreForgotten(@org.junit.jupiter.api.io.TempDir java.io.File home)
            throws Exception {
        java.io.File volta = new java.io.File(home, ".volta/bin");
        assertThat(volta.mkdirs()).isTrue();
        java.io.File had = new java.io.File(volta, "hadtool.cmd");
        assertThat(had.createNewFile()).isTrue();
        String realHome = System.getProperty("user.home");
        try {
            System.setProperty("user.home", home.getAbsolutePath());
            ToolLocator.reset();
            long[] now = {0};
            ToolLocator.clock = () -> now[0];
            assertThat(ToolLocator.isThere("latertool")).isFalse();
            assertThat(ToolLocator.resolve("latertool")).as("not installed yet").isEqualTo("latertool");
            assertThat(ToolLocator.resolve("hadtool")).isEqualTo(had.getAbsolutePath());

            java.io.File later = new java.io.File(volta, "latertool.cmd");
            assertThat(later.createNewFile()).isTrue();
            assertThat(ToolLocator.resolve("latertool"))
                    .as("the miss counts while somebody types").isEqualTo("latertool");

            ToolLocator.forgetMisses();
            assertThat(ToolLocator.resolve("latertool")).as("an install of ours says so").isEqualTo(later.getAbsolutePath());

            // the person installed it, and nobody told us: Run is pressed again in the same session
            assertThat(ToolLocator.isThere("nexttool")).isFalse();
            java.io.File next = new java.io.File(home, ".cargo/bin/nexttool.cmd");
            assertThat(pathOfFiles()).doesNotContain(next.getParent());
            assertThat(next.getParentFile().mkdirs() && next.createNewFile()).isTrue();
            assertThat(pathOfFiles()).as("the path as it was made a moment ago").doesNotContain(next.getParent());
            now[0] += ToolLocator.MISS_COUNTS;
            assertThat(ToolLocator.resolve("nexttool")).isEqualTo(next.getAbsolutePath());
            assertThat(pathOfFiles()).as("and what it starts finds its folder too").contains(next.getParent());

            assertThat(had.delete()).isTrue();
            assertThat(ToolLocator.isThere("hadtool")).as("one that was removed is not there").isFalse();
        } finally {
            ToolLocator.clock = System::nanoTime;
            System.setProperty("user.home", realHome);
            ToolLocator.reset();
        }
    }

    @Test
    @DisplayName("a list of folders stands for the PATH and the usual places, and is read again each time")
    void onlyTheListedFolders(@org.junit.jupiter.api.io.TempDir java.io.File work) throws Exception {
        java.io.File had = new java.io.File(work, "had");
        java.io.File given = new java.io.File(work, "given");
        assertThat(had.mkdirs() && given.mkdirs() && new java.io.File(given, "listedtool.cmd").createNewFile()).isTrue();
        java.nio.file.Path list = work.toPath().resolve("list.txt");
        java.nio.file.Files.write(list, java.util.List.of(had.getPath(), "", new java.io.File(work, "gone").getPath()));
        try {
            System.setProperty("nmox.tools.list", list.toString());
            ToolLocator.reset();
            assertThat(ToolLocator.augmentedPath()).as("what a tool is started with").isEqualTo(had.getPath());
            assertThat(ToolLocator.isThere("listedtool")).isFalse();
            java.nio.file.Files.write(list, java.util.List.of(had.getPath(), given.getPath()));
            ToolLocator.forgetMisses();
            assertThat(ToolLocator.isThere("listedtool")).isTrue();
            System.setProperty("nmox.tools.list", new java.io.File(work, "no-such-list").getPath());
            ToolLocator.reset();
            assertThat(ToolLocator.augmentedPath()).as("a list that cannot be read is no list of everything").isEmpty();
        } finally {
            System.clearProperty("nmox.tools.list");
            ToolLocator.reset();
        }
    }

    @Test
    @DisplayName("Windows-style .exe/.cmd names resolve, and the newest version-manager dir wins")
    void resolvesPathextAndVersionDirs(@org.junit.jupiter.api.io.TempDir java.io.File home)
            throws Exception {
        // searchDirs reads user.home live: point it at a fixture home carrying
        // a volta bin (with .exe/.cmd tools) and an nvm versions tree where the
        // newest version has a bin dir and a newer-named empty one does not
        java.io.File volta = new java.io.File(home, ".volta/bin");
        assertThat(volta.mkdirs()).isTrue();
        assertThat(new java.io.File(volta, "faketool.exe").createNewFile()).isTrue();
        assertThat(new java.io.File(volta, "otherfake.cmd").createNewFile()).isTrue();
        java.io.File nvmWithBin = new java.io.File(home, ".nvm/versions/node/v20.1.0/bin");
        assertThat(nvmWithBin.mkdirs()).isTrue();
        // sorts AFTER v20.1.0 reversed (v9 > v2 lexicographically) but has no
        // bin dir, so the locator must fall through to the one that does
        assertThat(new java.io.File(home, ".nvm/versions/node/v9-empty").mkdirs()).isTrue();

        String realHome = System.getProperty("user.home");
        try {
            System.setProperty("user.home", home.getAbsolutePath());
            ToolLocator.reset();

            assertThat(ToolLocator.resolve("faketool"))
                    .isEqualTo(new java.io.File(volta, "faketool.exe").getAbsolutePath());
            assertThat(ToolLocator.resolve("otherfake"))
                    .isEqualTo(new java.io.File(volta, "otherfake.cmd").getAbsolutePath());
            assertThat(ToolLocator.augmentedPath())
                    .contains(nvmWithBin.getAbsolutePath());
        } finally {
            System.setProperty("user.home", realHome);
            ToolLocator.reset(); // forget every fixture-home lookup
        }
    }

    @Test
    @DisplayName("foundIn knows both Windows suffixes — the .cmd arm npm shims need")
    void foundInKnowsBothSuffixes(@org.junit.jupiter.api.io.TempDir java.nio.file.Path tmp)
            throws Exception {
        File dir = tmp.toFile();
        // on Windows a program has an ending: the name alone is asked of the others
        File bare = new File(dir, org.openide.util.BaseUtilities.isWindows() ? "native-tool.exe" : "native-tool");
        assertThat(bare.createNewFile()).isTrue();
        assertThat(bare.setExecutable(true)).isTrue();
        assertThat(new File(dir, "win-native.exe").createNewFile()).isTrue();
        // the arm CommandDevice.toolOnPath was missing: npm writes its
        // shims as .cmd on Windows, and without it no npm-installed tool
        // is ever found there (the v1.42.0 lane's finding)
        assertThat(new File(dir, "npm-shim.cmd").createNewFile()).isTrue();

        assertThat(ToolLocator.foundIn(dir, "native-tool")).isEqualTo(bare);
        assertThat(ToolLocator.foundIn(dir, "win-native"))
                .isEqualTo(new File(dir, "win-native.exe"));
        assertThat(ToolLocator.foundIn(dir, "npm-shim"))
                .isEqualTo(new File(dir, "npm-shim.cmd"));
        assertThat(ToolLocator.foundIn(dir, "absent-tool")).isNull();
    }

    private static File make(File dir, String name) throws Exception {
        File file = new File(dir, name);
        assertThat(file.createNewFile()).isTrue();
        assertThat(file.setExecutable(true)).isTrue();
        return file;
    }

    @Test
    @DisplayName("npm and npm.cmd in one folder: the shim on Windows, the script everywhere else")
    void theProgramOfTheTwo(@org.junit.jupiter.api.io.TempDir File dir) throws Exception {
        File script = make(dir, "npm");
        File shim = make(dir, "npm.cmd");
        assertThat(ToolLocator.foundIn(dir, "npm", true)).isEqualTo(shim);
        assertThat(ToolLocator.foundIn(dir, "npm", false)).isEqualTo(script);
    }

    @Test
    @DisplayName("on Windows a script with no program beside it is not found: starting it could only fail")
    void aScriptAloneIsNoProgramOnWindows(@org.junit.jupiter.api.io.TempDir File dir) throws Exception {
        File script = make(dir, "tool");
        assertThat(ToolLocator.foundIn(dir, "tool", true)).isNull();
        assertThat(ToolLocator.foundIn(dir, "tool", false)).isEqualTo(script);
    }

    @Test
    @DisplayName("on Windows .exe comes before .cmd and .cmd before .bat; off Windows a .bat is not looked for")
    void theOrderOnWindows(@org.junit.jupiter.api.io.TempDir File dir) throws Exception {
        make(dir, "tool");
        File bat = make(dir, "tool.bat");
        assertThat(ToolLocator.foundIn(dir, "tool", true)).isEqualTo(bat);
        File cmd = make(dir, "tool.cmd");
        assertThat(ToolLocator.foundIn(dir, "tool", true)).isEqualTo(cmd);
        File exe = make(dir, "tool.exe");
        assertThat(ToolLocator.foundIn(dir, "tool", true)).isEqualTo(exe);

        make(dir, "gradle.bat");
        assertThat(ToolLocator.foundIn(dir, "gradle", false)).isNull();
    }

    @Test
    @DisplayName("on Windows a name written with a program's ending is that file; a dot in a name is no ending")
    void aNameWithItsEnding(@org.junit.jupiter.api.io.TempDir File dir) throws Exception {
        File shell = make(dir, "PowerShell.EXE");
        assertThat(ToolLocator.isProgram(shell, true)).isTrue();
        assertThat(ToolLocator.foundIn(dir, "PowerShell.EXE", true)).isEqualTo(shell);
        assertThat(ToolLocator.isProgram(make(dir, "more.com"), true)).isTrue();
        make(dir, "python3.11");
        File python = make(dir, "python3.11.exe");
        assertThat(ToolLocator.foundIn(dir, "python3.11", true)).isEqualTo(python);
        File folder = new File(dir, "folder.cmd");
        assertThat(folder.mkdir()).isTrue();
        assertThat(ToolLocator.isProgram(folder, true)).isFalse();
        assertThat(ToolLocator.foundIn(dir, "folder", true)).isNull();
    }

    @Test
    @DisplayName("on Windows python3 is a real one on the PATH, then a real python.exe, then where the installer puts it")
    void pythonThree(@org.junit.jupiter.api.io.TempDir File tmp) throws Exception {
        File store = folder(tmp, "WindowsApps");
        make(store, "python3.exe");
        make(store, "python.exe");
        File old = folder(tmp, "Python27");
        real(old, "python.exe");
        List<String> path = List.of(store.getPath(), old.getPath());
        assertThat(ToolLocator.windowsPython(path, List.of())).as("the Store's empty files and a Python 2 are no answer").isNull();

        File nine = folder(tmp, "Python39");
        File thirteen = folder(tmp, "Python313");
        File notOnThePath = real(thirteen, "python.exe");
        real(nine, "python.exe");
        assertThat(ToolLocator.windowsPython(path, List.of(nine, thirteen, old, store))).as("the newest, by number").isEqualTo(notOnThePath);

        File chosen = folder(tmp, "chosen");
        File python = real(chosen, "python.exe");
        path = List.of(store.getPath(), old.getPath(), chosen.getPath());
        assertThat(ToolLocator.windowsPython(path, List.of(thirteen))).isEqualTo(python);

        File named = folder(tmp, "named");
        File three = real(named, "python3.exe");
        path = List.of(store.getPath(), chosen.getPath(), named.getPath());
        assertThat(ToolLocator.windowsPython(path, List.of(thirteen))).as("its own name wins, further down the PATH too").isEqualTo(three);
    }

    private static File folder(File in, String name) {
        File folder = new File(in, name);
        assertThat(folder.mkdir()).isTrue();
        return folder;
    }

    private static File real(File in, String name) throws Exception {
        File file = make(in, name);
        java.nio.file.Files.writeString(file.toPath(), "a program");
        return file;
    }

    @Test
    @DisplayName("a DIRECTORY named like the tool is not the tool")
    void foundInRefusesADirectory(@org.junit.jupiter.api.io.TempDir java.nio.file.Path tmp) {
        // directories are executable, so a bare canExecute() says yes to
        // a folder called node_modules/node — isFile() is load-bearing
        File dir = tmp.toFile();
        assertThat(new File(dir, "node").mkdir()).isTrue();
        assertThat(ToolLocator.foundIn(dir, "node")).isNull();
    }

    @Test
    @DisplayName("on Windows a tool is looked for where its installer puts it, because this process keeps the PATH it was started with")
    void whereWindowsInstallersPutThem() {
        assertThat(ToolLocator.windowsDirs(java.util.Map.of("PROGRAMFILES", "C:\\Program Files", "AppData", "C:\\U\\AppData\\Roaming",
                "LOCALAPPDATA", "C:\\U\\AppData\\Local")))
                .contains("C:\\Program Files\\nodejs", "C:\\U\\AppData\\Roaming\\npm", "C:\\U\\AppData\\Local\\Microsoft\\WinGet\\Links")
                .noneMatch(dir -> dir.startsWith("null"));
    }
}
