package org.nmox.studio.editor.lsp;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openide.util.BaseUtilities;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * {@code no-shares.cjs}, run by Node: a path that names another machine is
 * no file to any function of {@code fs}. The path used is one that can be
 * read, so the same program without the guard is the control: on Windows
 * this machine by its share, elsewhere a path with two slashes before it,
 * which is an ordinary one there.
 */
class NoSharesTest {

    private static final File GUARD = new File("src/main/release/lsp/no-shares.cjs").getAbsoluteFile();

    /** Prints a line for each way to read {@code argv[2]}: its name, and "read" or the error's code. */
    private static final String PROGRAM = """
            const fs = require('fs'), url = require('url');
            const [, , there, here] = process.argv;
            const said = (how, what) => console.log(how + ' ' + what);
            const now = (how, f) => { try { said(how, f() ? 'read' : 'nothing'); } catch (e) { said(how, e.code); } };
            const later = (how, f) => new Promise(done => f((e, got) => { said(how, e ? e.code : got === undefined || got ? 'read' : 'nothing'); done(); }));
            const soon = (how, p) => p.then(() => said(how, 'read'), e => said(how, e.code));
            (async () => {
              now('readFileSync', () => fs.readFileSync(there));
              now('readFileSync-buffer', () => fs.readFileSync(Buffer.from(there)));
              now('existsSync', () => fs.existsSync(there));
              now('statSync', () => fs.statSync(there));
              now('statSync-quiet', () => fs.statSync(there, { throwIfNoEntry: false }));
              now('openSync', () => { fs.closeSync(fs.openSync(there, 'r')); return true; });
              now('realpathSync', () => fs.realpathSync(there));
              now('realpathSync.native', () => fs.realpathSync.native(there));
              await later('readFile', done => fs.readFile(there, done));
              await later('stat', done => fs.stat(there, done));
              await later('access', done => fs.access(there, done));
              await soon('promises.readFile', fs.promises.readFile(there));
              await soon('promises.stat', require('fs/promises').stat(there));
              await soon('esm', import('node:fs').then(m => m.readFileSync(there)));
              await new Promise(done => fs.createReadStream(there).on('error', e => { said('stream', e.code); done(); }).on('data', () => {}).on('end', () => { said('stream', 'read'); done(); }));
              // a program it starts with an environment of its own making, as TypeScript's server does
              const cp = require('child_process'), env = { ONLY: 'this' };
              const child = [process.execPath, ['-e', "require('fs').readFileSync(process.argv[1])", there], { env, stdio: 'ignore' }];
              const code = e => e ? 'ENOENT' : 'read';
              said('execFileSync', (() => { try { cp.execFileSync(...child); return 'read'; } catch { return 'ENOENT'; } })());
              said('spawnSync', code(cp.spawnSync(...child).status));
              await new Promise(done => cp.spawn(...child).on('exit', c => { said('spawn', code(c)); done(); }));
              await new Promise(done => cp.execFile(child[0], child[1], { env }, e => { said('execFile', code(e)); done(); }));
              await require('util').promisify(cp.execFile)(child[0], child[1], { env }).then(() => said('execFile-promised', 'read'), () => said('execFile-promised', 'ENOENT'));
              now('own', () => fs.readFileSync(here));
              now('own-url', () => fs.readFileSync(url.pathToFileURL(here)));
              await soon('own-promises', fs.promises.readFile(here));
            })();
            """;

    /** The ways that are not a function of {@code fs}, or take more than one path. {@code there} is a folder with an s.json in it. */
    private static final String ASIDE = """
            const fs = require('fs'), path = require('path'), cp = require('child_process'), { Worker } = require('worker_threads');
            const [, , there] = process.argv, file = there + '/s.json';
            const said = (how, what) => console.log(how + ' ' + what);
            const now = (how, f) => { try { said(how, f() ? 'read' : 'nothing'); } catch { said(how, 'nothing'); } };
            const quiet = [process.execPath, ['-e', '']];
            const ended = p => new Promise(done => p.on('error', () => done('nothing')).on('exit', c => done(c ? 'nothing' : 'read')));
            (async () => {
              now('require', () => require(file));
              now('require.resolve', () => require.resolve('./s.json', { paths: [there] }));
              now('glob', () => fs.globSync(['nothing', file.replaceAll(path.sep, '/')]).length); // a backslash is no separator in a pattern
              now('glob-from', () => fs.globSync('*.json', { cwd: there }).length);
              now('spawnSync', () => !cp.spawnSync(...quiet, { cwd: there }).error);
              said('spawn', await ended(cp.spawn(...quiet, { cwd: there })));
              const env = { ONLY: 'this' };
              said('worker', await ended(new Worker("require('fs').readFileSync(require('worker_threads').workerData)", { eval: true, env, workerData: file })));
              // what has to go on as before
              fs.writeFileSync('child.js', '');
              said('own-fork', await ended(cp.fork(require('url').pathToFileURL(path.resolve('child.js')))));
              said('own-worker', await ended(new Worker('', { eval: true })));
              now('own-require', () => require(path.resolve('s.json')));
              now('own-package', () => require('small') === 1);
            })();
            """;

    /** A refusal of the guard's names the function that was called; an error of the system's names the system's. */
    private static final String EDGES = """
            const fs = require('fs'), path = require('path');
            const [, , there, here] = process.argv;
            const now = (how, f) => { try { f(); console.log(how + ' read'); } catch (e) { console.log(how + ' ' + (e.syscall?.endsWith('Sync') ? 'refused' : e.code)); } };
            now('circle', () => fs.readFileSync(path.join(here, 'round', 's.json')));
            now('as-the-system-writes-it', () => fs.readFileSync('\\\\??\\\\UNC\\\\nobody.invalid\\\\share\\\\s.json'));
            now('copied-there', () => fs.copyFileSync(path.join(here, 's.json'), path.join(there, 'copied.json')));
            now('a folder', () => fs.readFileSync(path.join(here, 'later', 'in', 's.json')));
            fs.renameSync(path.join(here, 'later'), path.join(here, 'away'));
            fs.renameSync(path.join(here, 'spare'), path.join(here, 'later'));
            const clock = Date.now;
            Date.now = () => clock() + 3000;
            now('a link in its place', () => fs.readFileSync(path.join(here, 'later', 'in', 's.json')));
            """;

    /** What only goes through a link by the way. {@code here/folder} is a link to another machine, and so are two files that are looked for under more names. */
    private static final String BY_THE_WAY = """
            const fs = require('fs'), path = require('path'), cp = require('child_process'), windows = process.platform === 'win32';
            const [, , there, here] = process.argv, file = there + '/s.json';
            const now = (how, f) => { try { console.log(how + (f() ? ' read' : ' nothing')); } catch { console.log(how + ' nothing'); } };
            // "nothing" is only said of a name that was not looked at: one that was found and then refused fails otherwise
            const tries = (how, name) => { try { require(path.join(here, name)); console.log(how + ' read'); } catch (e) { console.log(how + (e.code === 'MODULE_NOT_FOUND' ? ' nothing' : ' looked at')); } };
            const meets = list => list.some(f => /folder.s.json/.test(f));
            const child = env => cp.spawnSync(process.execPath, ['-e', "require('fs').readFileSync(process.argv[1])", file], { env }).status === 0;
            now('to the bottom', () => meets(fs.readdirSync(here, { recursive: true })));
            now('copied whole', () => { fs.cpSync(here, here + '-copy', { recursive: true, dereference: true }); return fs.existsSync(here + '-copy/folder/s.json'); });
            tries('require tries .json', 'lib');
            tries('require tries index', 'pack');
            now('a child without options', () => child({ ...process.env, NODE_OPTIONS: undefined }));
            now('a child with its own', () => child({ NODE_OPTIONS: '--no-warnings' }));
            if (!windows) now('a program', () => cp.spawnSync(there + '/runs').status === 0);
            if (windows) now('started in it, with a dot', () => !cp.spawnSync(process.execPath, ['-e', ''], { cwd: there + '.' }).error);
            if (fs.existsSync(path.join(here, 's.json')) && meets([...fs.readdirSync(here), 'folder/s.json'])) console.log('goes on');
            // a file to watch may come, so this one waits and is not told of an error
            fs.watchFile(file, { interval: 20 }, (now, before) => { console.log('watched ' + (now.size === 0 && before.size === 0 ? 'nothing' : 'read')); fs.unwatchFile(file); });
            setTimeout(() => fs.unwatchFile(file), 2000);
            try { fs.watch(there, () => {}).close(); console.log('watch read'); } catch (e) { console.log(e.code === 'ENOENT' ? 'watch nothing' : 'watch gave nothing to close'); }
            """;

    /** Runs the guard's own text with Windows' rules for paths and a pretended disk, and says what each path comes to. */
    private static final String AS_WINDOWS = """
            const real = require('fs'), vm = require('vm'), path = require('path').win32;
            const text = real.readFileSync(process.argv[2], 'utf8');
            const open = (home, links, server) => {
              const fs = { promises: {}, lstatSync: p => ({ isSymbolicLink: () => p.toLowerCase() in links }), readdirSync: () => [], statSync: () => 'opened',
                readlinkSync: p => { const to = links[p.toLowerCase()]; if (to === null) throw new Error('UNKNOWN'); return to; } };
              const mods = { fs, path, url: { fileURLToPath: u => require('url').fileURLToPath(u, { windows: true }) }, util: require('util'), worker_threads: { Worker: class {} },
                child_process: Object.fromEntries(['spawn', 'spawnSync', 'exec', 'execSync', 'execFile', 'execFileSync', 'fork'].map(n => [n, () => 0])), module: { _extensions: {}, _findPath() {}, syncBuiltinESMExports() {} } };
              const process_ = { env: { NMOX_PROJECT_FOLDER: home }, cwd: () => home, argv: ['node', server], execArgv: [], execPath: 'C:\\\\node\\\\node.exe', nextTick: process.nextTick };
              vm.runInThisContext('(function (require, process) {' + text + '\\n})')(n => mods[n], process_);
              return p => { try { return fs.statSync(p); } catch (e) { return e.code === 'ENOENT' ? 'refused' : e.message; } };
            };
            for (const [home, server, links, p] of JSON.parse(process.argv[3])) console.log(open(home, links, server)(p));
            """;

    /** As another machine's path is written: on Windows this machine by its share, elsewhere with two slashes. */
    private static String elsewhere(Path file) {
        return BaseUtilities.isWindows() ? "\\\\localhost\\" + file.toString().charAt(0) + "$" + file.toString().substring(2) : "/" + file;
    }

    /** A link that leads there. Java writes two slashes as one where that is the same place, and the guard reads what the link says. */
    private static Path linkTo(Path file, Path link) throws Exception {
        if (BaseUtilities.isWindows()) {
            return Files.createSymbolicLink(link, Path.of(elsewhere(file)));
        }
        assertThat(new ProcessBuilder("ln", "-s", elsewhere(file), link.toString()).inheritIO().start().waitFor()).isZero();
        return link;
    }

    @Test
    @DisplayName("a link in the project that leads to another machine is no file, whatever it is called there; a link inside the project is read")
    void aLinkThatLeadsThere(@TempDir Path tmp) throws Exception {
        assumeTrue(LanguageServerCatalog.isInstalled("node"), "node required");
        Path dir = tmp.toRealPath();
        Path project = Files.createDirectories(dir.resolve("project"));
        Path program = Files.writeString(project.resolve("reads.js"), PROGRAM);
        Files.writeString(Files.createDirectories(dir.resolve("other")).resolve("s.json"), "{}");
        Files.writeString(project.resolve("s.json"), "{}");
        linkTo(dir.resolve("other/s.json"), project.resolve("file.json"));
        linkTo(dir.resolve("other"), project.resolve("folder"));
        Files.createSymbolicLink(project.resolve("second"), Path.of("folder"));
        Files.createSymbolicLink(project.resolve("inside"), Path.of("."));
        for (String link : List.of("file.json", "folder/s.json", "second/s.json", "inside/second/s.json")) {
            String there = project + "/" + link;
            assertThat(run(program, there, project.resolve("inside/s.json"), false, null)).as(link + ", without the guard")
                    .hasSize(23).allMatch(l -> l.endsWith(" read"));
            List<String> guarded = run(program, there, project.resolve("inside/s.json"), true, project.toString());
            assertThat(guarded.subList(0, 20)).as(link).allMatch(l -> l.endsWith(" ENOENT") || l.endsWith(" nothing"));
            assertThat(guarded.subList(20, 23)).as("a link that stays here").allMatch(l -> l.endsWith(" read"));
        }
    }

    @Test
    @DisplayName("require, a list of patterns, the folder a program starts in and a worker with an environment of its own are kept too")
    void theOtherWays(@TempDir Path tmp) throws Exception {
        assumeTrue(LanguageServerCatalog.isInstalled("node"), "node required");
        Path dir = tmp.toRealPath();
        Path project = Files.createDirectories(dir.resolve("project"));
        Path program = Files.writeString(project.resolve("aside.js"), ASIDE);
        Files.writeString(Files.createDirectories(dir.resolve("other")).resolve("s.json"), "{}");
        Files.writeString(project.resolve("s.json"), "{}");
        Files.writeString(Files.createDirectories(project.resolve("node_modules/small")).resolve("index.js"), "module.exports = 1;");
        Path link = linkTo(dir.resolve("other"), project.resolve("folder"));
        for (String there : List.of(elsewhere(dir.resolve("other")), link.toString())) {
            // on Windows Node finds nothing by a pattern that names another machine, with the guard or without it
            boolean byPattern = !BaseUtilities.isWindows() || there.equals(link.toString());
            assertThat(run(program, there, project, false, null)).as("without the guard").hasSize(11)
                    .allMatch(l -> l.endsWith(" read") || !byPattern && l.equals("glob nothing"));
            List<String> guarded = run(program, there, project, true, project.toString());
            assertThat(guarded.subList(0, 7)).as(there).allMatch(l -> l.endsWith(" nothing"));
            assertThat(guarded.subList(7, 11)).as("this project's own").allMatch(l -> l.endsWith(" read"));
        }
    }

    @Test
    @DisplayName("links that go round, a path as the system writes it, a copy to there, and a link that comes where a folder was")
    void theEdges(@TempDir Path tmp) throws Exception {
        assumeTrue(LanguageServerCatalog.isInstalled("node"), "node required");
        Path dir = tmp.toRealPath();
        Path other = Files.createDirectories(dir.resolve("other"));
        Files.writeString(other.resolve("s.json"), "{}");
        for (boolean guarded : new boolean[]{false, true}) {
            Path project = Files.createDirectories(dir.resolve("project-" + guarded));
            Path program = Files.writeString(project.resolve("edges.js"), EDGES);
            Files.writeString(project.resolve("s.json"), "{}");
            Files.writeString(Files.createDirectories(project.resolve("later/in")).resolve("s.json"), "{}");
            Files.createSymbolicLink(project.resolve("round"), Path.of("about"));
            Files.createSymbolicLink(project.resolve("about"), Path.of("round"));
            Path link = linkTo(other, project.resolve("folder"));
            linkTo(other, Files.createDirectories(project.resolve("spare")).resolve("in"));
            List<String> said = run(program, link.toString(), project, guarded, project.toString());
            if (guarded) {
                // Windows follows more links than the guard counts, so a path it cannot finish is no file
                assertThat(said).containsExactly("circle refused", "as-the-system-writes-it refused", "copied-there refused",
                        "a folder read", "a link in its place refused");
                assertThat(other.resolve("copied.json")).doesNotExist();
            } else {
                assertThat(said).as("without the guard").hasSize(5).noneMatch(l -> l.endsWith(" refused"))
                        .contains("copied-there read", "a folder read", "a link in its place read");
                Files.delete(other.resolve("copied.json"));
            }
        }
    }

    @Test
    @DisplayName("a folder read or copied to its bottom, a name require() tries, a program there, a child with options of its own; and a file that is watched does not end the server")
    void byTheWay(@TempDir Path tmp) throws Exception {
        assumeTrue(LanguageServerCatalog.isInstalled("node"), "node required");
        Path dir = tmp.toRealPath();
        Path other = Files.createDirectories(dir.resolve("other"));
        Files.writeString(other.resolve("s.json"), "{}");
        Files.writeString(other.resolve("index.js"), "module.exports = 1;");
        assertThat(Files.writeString(other.resolve("runs"), "#!/bin/sh\n").toFile().setExecutable(true)).isTrue();
        Path project = Files.createDirectories(dir.resolve("project"));
        Path program = Files.writeString(dir.resolve("way.js"), BY_THE_WAY);
        Files.writeString(project.resolve("s.json"), "{}");
        Path link = linkTo(other, project.resolve("folder"));
        linkTo(other.resolve("s.json"), project.resolve("lib.json"));
        linkTo(other.resolve("index.js"), Files.createDirectories(project.resolve("pack")).resolve("index.js"));
        List<String> free = run(program, link.toString(), project, false, null);
        assertThat(free).as("without the guard").hasSize(9).contains("goes on").allMatch(l -> l.endsWith(" read") || l.equals("goes on"));
        try (java.util.stream.Stream<Path> copy = Files.walk(dir.resolve("project-copy"))) {
            for (Path each : copy.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.delete(each);
            }
        }
        List<String> guarded = run(program, link.toString(), project, true, project.toString());
        assertThat(guarded).contains("goes on", "watch nothing", "watched nothing").allMatch(l -> l.endsWith(" nothing") || l.equals("goes on")).hasSize(10);
    }

    @Test
    @DisplayName("a project under the person's own link to a share is read, and so is the server installed there; a third machine is not")
    void thePersonsOwnLink(@TempDir Path tmp) throws Exception {
        assumeTrue(LanguageServerCatalog.isInstalled("node"), "node required");
        Path dir = tmp.toRealPath();
        Path project = Files.createDirectories(dir.resolve("share/project"));
        Files.writeString(project.resolve("s.json"), "{}");
        Path work = linkTo(dir.resolve("share"), dir.resolve("work"));
        Path program = Files.writeString(Files.createDirectories(dir.resolve("share/npm")).resolve("reads.js"), PROGRAM);
        String mine = work.resolve("project/s.json").toString();
        assertThat(run(work.resolve("npm/reads.js"), mine, project.resolve("s.json"), true, work.resolve("project").toString()))
                .hasSize(23).allMatch(l -> l.endsWith(" read"));
        assertThat(asWindows("C:\\work\\p", "C:\\npm\\cli.js", Map.of("c:\\work", "\\\\nas\\w", "c:\\npm", "\\\\tools\\npm", "\\\\nas\\w\\p\\far", "\\\\evil\\s"),
                "C:\\work\\p\\a", "C:\\npm\\lib\\a.js", "C:\\work\\p\\far\\a", "\\\\evil\\s\\a")).containsExactly("opened", "opened", "refused", "refused");
        assertThat(program).exists();
    }

    @Test
    @DisplayName("every way in which Windows writes another machine's path, in a file and in a link; this machine's are opened")
    void asWindowsWritesThem() throws Exception {
        assumeTrue(LanguageServerCatalog.isInstalled("node"), "node required");
        String[] abroad = {"//evil/s/f", "\\\\evil\\s\\f", "/\\evil/s/f", "\\\\?\\UNC\\evil\\s\\f", "//?/unc/evil/s/f", "\\\\.\\UNC\\evil\\s", "\\\\?\\GLOBALROOT\\Device\\Mup\\evil\\s",
            "\\??\\UNC\\evil\\s", "\\??\\GLOBALROOT\\Device\\Mup\\evil\\s", "\\\\;LanmanRedirector\\evil\\s", "//?/C:/../UNC/evil/s", "//?/C:/a/../../UNC/evil/s"};
        assertThat(asWindows("C:\\p", "C:\\s.js", Map.of(), abroad)).hasSize(abroad.length).containsOnly("refused");
        for (String to : abroad) {
            assertThat(asWindows("C:\\p", "C:\\s.js", Map.of("c:\\p\\far", to), "C:\\P\\FAR\\f", "C:\\p\\f")).as("a link to " + to).containsExactly("refused", "opened");
        }
        assertThat(asWindows("C:\\p", "C:\\s.js", Map.of("c:\\p\\far", "\\Device\\Mup\\evil\\s"), "C:\\p\\far\\f")).containsExactly("refused");
        Map<String, String> unread = new java.util.HashMap<>();
        unread.put("c:\\p\\far", null);
        assertThat(asWindows("C:\\p", "C:\\s.js", unread, "C:\\p\\far\\f")).as("a link nobody can read").containsExactly("refused");
        unread.put("c:\\p", null);
        assertThat(asWindows("C:\\p", "C:\\s.js", unread, "C:\\p\\far\\f")).as("the project's own link is unread too").containsExactly("refused");
        String[] here = {"C:\\p\\a", "\\\\?\\C:\\p\\a", "..\\a", "D:/x/../y", "\\a", "\\\\?\\Volume{1}\\a"};
        assertThat(asWindows("C:\\p", "C:\\s.js", Map.of("c:\\p", "\\??\\D:\\real"), here)).containsOnly("opened");
        assertThat(asWindows("\\\\nas\\w", "C:\\s.js", Map.of(), "\\\\NAS\\w\\a", "\\\\evil\\s", "//?/UNC/nas/../evil/s")).as("a project on a share").containsExactly("opened", "refused", "refused");
    }

    private static List<String> asWindows(String home, String server, Map<String, String> links, String... paths) throws Exception {
        org.json.JSONArray cases = new org.json.JSONArray();
        for (String path : paths) {
            org.json.JSONObject disk = new org.json.JSONObject();
            links.forEach((at, to) -> disk.put(at, to == null ? org.json.JSONObject.NULL : to));
            cases.put(new org.json.JSONArray().put(home).put(server).put(disk).put(path));
        }
        Path dir = Files.createTempDirectory("as-windows");
        try {
            Path program = Files.writeString(dir.resolve("as-windows.js"), AS_WINDOWS.replace("process.argv[3]", "real.readFileSync(process.argv[3], 'utf8')"));
            Path given = Files.writeString(dir.resolve("cases.json"), cases.toString());
            return run(program, GUARD.getPath(), given, false, null);
        } finally {
            try (java.util.stream.Stream<Path> all = Files.list(dir)) {
                for (Path each : all.toList()) {
                    Files.delete(each);
                }
            }
            Files.delete(dir);
        }
    }

    private static List<String> run(Path program, String there, Path here, boolean guarded, String project) throws Exception {
        List<String> command = new ArrayList<>(List.of("node"));
        command.addAll(List.of(program.toString(), there, here.toString()));
        Path out = program.resolveSibling(guarded ? "guarded.txt" : "free.txt");
        ProcessBuilder pb = new ProcessBuilder(command).directory(program.getParent().toFile()).redirectErrorStream(true).redirectOutput(out.toFile());
        pb.environment().remove("NODE_OPTIONS");
        pb.environment().remove("NMOX_PROJECT_FOLDER");
        if (project != null) {
            pb.environment().put("NMOX_PROJECT_FOLDER", project);
        }
        if (guarded) { // as NoWayOut gives it
            pb.environment().put("NODE_OPTIONS", "--require \"" + GUARD.getPath().replace('\\', '/') + "\"");
        }
        Process process = pb.start();
        process.getOutputStream().close();
        try {
            assertThat(process.waitFor(60, TimeUnit.SECONDS)).as("node ended").isTrue();
        } finally {
            process.destroyForcibly().waitFor();
        }
        return Files.readAllLines(out, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("a file on another machine is not there, however it is asked for; a file of this one is read as before")
    void anotherMachinesFileIsNotThere(@TempDir Path tmp) throws Exception {
        assumeTrue(LanguageServerCatalog.isInstalled("node"), "node required");
        Path dir = tmp.toRealPath();
        Path here = Files.writeString(dir.resolve("s.json"), "{}");
        Path program = Files.writeString(dir.resolve("reads.js"), PROGRAM);
        String there = elsewhere(here);

        List<String> free = run(program, there, here, false, null);
        assertThat(free).as("without the guard each way reads it, or a refusal below says nothing").hasSize(23).allMatch(l -> l.endsWith(" read"));

        List<String> guarded = run(program, there, here, true, dir.toString());
        assertThat(guarded).hasSize(23);
        assertThat(guarded.subList(20, 23)).as("this machine's own").allMatch(l -> l.startsWith("own") && l.endsWith(" read"));
        assertThat(guarded.subList(0, 20)).as("another's").allMatch(l -> l.endsWith(" ENOENT") || l.endsWith(" nothing"))
                .contains("existsSync nothing", "statSync-quiet nothing", "readFile ENOENT", "stream ENOENT", "esm ENOENT", "execFileSync ENOENT");

        // npm's shell starts the server somewhere else, so the folder is told and not looked up
        assertThat(run(program, there, here, true, there)).as("a project on that machine reads its own files")
                .allMatch(l -> l.endsWith(" read"));
    }
}
