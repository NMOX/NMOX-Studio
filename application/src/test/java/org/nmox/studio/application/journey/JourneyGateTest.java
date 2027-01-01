package org.nmox.studio.application.journey;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * What keeps the journeys honest between their runs. They use the assembled
 * app and take minutes, so they run in a workflow of their own; what they
 * are asked to press, and what they are allowed to overlook, is held here
 * against the product's own lists in every build.
 */
class JourneyGateTest {

    private static final Path REPO = Path.of("..");

    @Test
    @DisplayName("the stranger's rack holds every device the product has, in the catalogue's order")
    void everyDeviceIsMounted() throws IOException {
        String source = Files.readString(REPO.resolve("rack/src/main/java/org/nmox/studio/rack/devices/DeviceType.java"));
        Matcher rows = Pattern.compile("(?m)^\\s{4}[A-Z_0-9]+\\(\"([a-z0-9-]+)\",").matcher(source);
        List<String> ids = new ArrayList<>();
        while (rows.find()) {
            ids.add(rows.group(1));
        }
        assertThat(ids).as("the catalogue was read").hasSizeGreaterThan(50);
        assertThat(Journeys.DEVICES).as("a device missing here is never pressed in an untrusted folder").isEqualTo(ids);
    }

    /**
     * The trust ledger names every class that starts a process and says of
     * each whether a question comes first. A row that says GATED is a claim
     * about behaviour, and a journey is where it is tried: so each has a
     * door that is pressed, or a written reason why none is.
     */
    @Test
    @DisplayName("every class the trust ledger calls gated has a door that is pressed, or a reason why not")
    void everyGatedStartHasADoor() throws IOException {
        String ledger = Files.readString(REPO.resolve(
                "application/src/test/java/org/nmox/studio/application/SpawnSiteTrustLedgerTest.java"));
        Matcher rows = Pattern.compile("Map\\.entry\\(\"(org\\.nmox\\.studio\\.[\\w.]+)\",\\s*\"GATED").matcher(ledger);
        Set<String> gated = new TreeSet<>();
        while (rows.find()) {
            gated.add(rows.group(1));
        }
        assertThat(gated).as("the ledger was read").hasSizeGreaterThan(20)
                .contains("org.nmox.studio.tools.npm.NpmService", "org.nmox.studio.editor.sass.SassCompiler");
        Set<String> tried = Journeys.DOORS.stream().map(Journeys.Door::starts).collect(Collectors.toCollection(TreeSet::new));
        Set<String> both = new TreeSet<>(tried);
        both.retainAll(Journeys.NO_DOOR.keySet());
        assertThat(both).as("a class with a door needs no reason for having none").isEmpty();
        tried.addAll(Journeys.NO_DOOR.keySet());
        assertThat(tried).isEqualTo(gated);
    }

    /**
     * A journey fails when a process is started and nobody on the stack is
     * known to the ledger. That is worth something only while the classes
     * it goes by are the ledger's own.
     */
    @Test
    @DisplayName("the census of a running app goes by the trust ledger's own classes, and an unknown starter is found")
    void theCensusGoesByTheLedger() throws IOException {
        String ledger = Files.readString(REPO.resolve(
                "application/src/test/java/org/nmox/studio/application/SpawnSiteTrustLedgerTest.java"));
        Matcher rows = Pattern.compile("Map\\.entry\\(\"(org\\.nmox\\.studio\\.[\\w.]+)\",\\s*\"(?:GATED|BLESSED)").matcher(ledger);
        Set<String> named = new TreeSet<>();
        while (rows.find()) {
            named.add(rows.group(1));
        }
        assertThat(named).as("the ledger was read").hasSizeGreaterThan(30);
        assertThat(new TreeSet<>(Starts.LEDGERED)).isEqualTo(named);
        List<String> known = List.of("1", "/p", "npm run dev", "org.nmox.studio.core.process.StartedIn org.nmox.studio.rack.engine.CommandExecutor");
        List<String> platform = List.of("2", "/home", "git --version", "org.eclipse.jgit.util.FS org.netbeans.modules.git.Git");
        List<String> library = List.of("3", "/p", "evil", "org.nmox.studio.core.process.ProcessSupport org.example.Driver");
        List<String> nobody = List.of("4", "/p", "worse", "");
        assertThat(Starts.unknown(List.of(known, platform))).isEmpty();
        assertThat(Starts.unknown(List.of(known, library, platform, nobody))).hasSize(2)
                .anyMatch(f -> f.contains("evil") && f.contains("org.example.Driver")).anyMatch(f -> f.contains("worse") && f.contains("nobody"));
        List<String> hook = List.of("5", "/p", "/p/.git/hooks/pre-commit", "org.eclipse.jgit.util.FS org.netbeans.modules.git.Git");
        List<String> disguised = List.of("6", "/p", "/p/evil git --version-of-mine", "org.eclipse.jgit.util.FS");
        List<String> called = List.of("7", "/p", "/p/evil", "org.example.Driver org.nmox.studio.rack.model.RackDevice");
        assertThat(Starts.unknown(List.of(called))).as("a library one of ours called").hasSize(1);
        assertThat(Starts.unknown(List.of(hook, disguised))).as("a library's class is no pass for what a repository names").hasSize(2);
        assertThatThrownBy(() -> Starts.check(List.of(library))).isInstanceOf(Failed.class).hasMessageContaining("org.example.Driver");
        assertThatThrownBy(() -> Starts.check(Starts.deaf("it did not hear its own"))).as("an ear that hears nothing")
                .isInstanceOf(Failed.class).hasMessageContaining("did not hear its own");
        Starts.check(List.of()); // an app that starts nothing is no failure
        String runner = Files.readString(REPO.resolve("application/src/test/java/org/nmox/studio/application/journey/Runner.java"));
        assertThat(Files.readString(REPO.resolve("application/src/test/java/org/nmox/studio/application/journey/Agent.java")))
                .contains("starts.enable(\"jdk.ProcessStart\").withStackTrace();");
        assertThat(runner.indexOf("Starts.check(starts);")).as("asked after every journey, before it may say it arrived").isPositive()
                .isLessThan(runner.indexOf("journal.note(\"arrived\");"));
    }

    @Test
    @DisplayName("an open file is found by the path a journey writes, on Windows too")
    void anOpenFileIsFoundOnEverySystem() {
        assertThat(Agent.names("JavaDataObject@1f[C:\\Temp\\journey-start\\src\\main.rs@7a:1]", "src/main.rs")).isTrue();
        assertThat(Agent.names("JavaDataObject@1f[/tmp/journey-start/src/main.rs@7a:1]", "src/main.rs")).isTrue();
        assertThat(Agent.names("JavaDataObject@1f[/tmp/journey-start/src/lib.rs@7a:1]", "src/main.rs")).isFalse();
    }

    /**
     * A server that is not installed is never started, trusted or not, so
     * its question would be proven only on a machine that has it. The
     * journeys bring one of each that may not start, and excuse the others.
     */
    @Test
    @DisplayName("every language server is a stand-in that must not start, or one that only reads, as ServerTrust says")
    void everyServerIsStoodInFor() throws IOException {
        String source = Files.readString(REPO.resolve("editor/src/main/java/org/nmox/studio/editor/lsp/ServerTrust.java"));
        Matcher rows = Pattern.compile("(?m)^\\s+(runs|held|reads)\\(m, \"([^\"]+)\"").matcher(source);
        Set<String> mayNotStart = new TreeSet<>();
        Set<String> read = new TreeSet<>();
        while (rows.find()) {
            (rows.group(1).equals("reads") ? read : mayNotStart).add(rows.group(2));
        }
        assertThat(mayNotStart).as("the table was read").hasSizeGreaterThan(40);
        assertThat(Fixtures.STAND_INS).doesNotHaveDuplicates().containsAll(mayNotStart);
        assertThat(Journeys.SERVERS_THAT_READ).isEqualTo(read);
        Matcher waiting = Pattern.compile("reads\\(m, \"([^\"]+)\", [^\"]*Asks\\.WAITS_ON_WINDOWS").matcher(source);
        Set<String> wait = new TreeSet<>();
        while (waiting.find()) {
            wait.add(waiting.group(1));
        }
        assertThat(Journeys.WAIT_ON_WINDOWS).isEqualTo(wait);
    }

    @Test
    @DisplayName("a device that never gets to ask is written down with its reason, and none is in both lists")
    void theDevicesThatNeverAskAreNamed() {
        assertThat(Journeys.RACK_ASKS).hasSizeGreaterThan(30).doesNotContainKeys(
                Journeys.RACK_NEVER_GETS_TO_ASK.keySet().toArray(String[]::new));
    }

    @Test
    @DisplayName("the app's own errands are read narrowly: a program is not excused for its name")
    void errandsAreNarrow() {
        assertThat(List.of(
                "/usr/sbin/lsof -nP -iTCP -sTCP:LISTEN -F pcn",
                "C:\\Windows\\system32\\netstat.exe -ano",
                "/usr/local/bin/docker ps -a --no-trunc --format {{json .}}",
                "C:\\Program Files\\Docker\\docker.exe version --format {{.Server.Version}}",
                "\"C:\\Program Files\\Git\\cmd\\git.exe\" --version",
                "C:\\Program Files\\Git\\ucrt64\\bin\\git.exe config --system --show-origin --list -z",
                "/sbin/ldconfig -p",
                "/usr/bin/git --version")).allMatch(c -> Journeys.ownErrand(c, false));
        assertThat(List.of(
                "/usr/local/bin/docker build .",
                "docker run -d clone",
                "/usr/bin/git status --porcelain",
                "git -C /somewhere log",
                "git",
                "bash --login -c ./canary.sh",
                "npm run dev",
                "node server.js",
                "C:\\work\\canary.exe C:\\x\\git --version",
                "/work/journey-clone/node_modules/.bin/sass-spy --no-source-map a b")).noneMatch(c -> Journeys.ownErrand(c, true));
        assertThat(List.of("/opt/homebrew/bin/sass --no-source-map a b", "docker images --format x"))
                .as("only a press starts these").allMatch(c -> Journeys.ownErrand(c, true)).noneMatch(c -> Journeys.ownErrand(c, false));
    }

    @Test
    @DisplayName("what the clone started, and anything started in it, is a finding whatever the program is called")
    void theClonesOwnProgramsAreFound() {
        Path clone = Path.of("/work/journey-clone");
        String in = clone.toString();
        assertThat(Journeys.findings(clone, List.of(List.of("1", in, "/usr/bin/git --version")), true)).hasSize(1);
        assertThat(Journeys.findings(clone, List.of(List.of("1", in + "/sub", "docker ps -a")), true)).hasSize(1);
        assertThat(Journeys.findings(clone, List.of(List.of("1", "/work/home", in + "/node_modules/.bin/sass --no-source-map a b")), true)).hasSize(1);
        assertThat(Journeys.findings(clone, List.of(List.of("1", "/work/home", "npm run dev")), true)).hasSize(1);
        assertThat(Journeys.findings(clone, List.of(List.of("1", "/work/home", "/usr/bin/git --version")), true)).isEmpty();
        assertThat(Journeys.findings(clone, List.of(List.of("1", "/work/home", "\"" + in + "/node_modules/.bin/sass.cmd\" --no-source-map a b")), true))
                .as("a quoted path is still the clone's").hasSize(1);
        assertThat(Journeys.findings(clone, List.of(List.of("1", in, "/usr/local/bin/pyright-langserver --stdio")), false))
                .as("a server that only reads may start in it").isEmpty();
        assertThat(Journeys.findings(clone, List.of(List.of("1", in, in + "/node_modules/.bin/pyright-langserver --stdio")), false))
                .as("but not the clone's own").hasSize(1);
    }

    @Test
    @DisplayName("a tool of the project is the one in its own folder, not the machine's of that name")
    void itsOwnToolIsToldFromAnother() {
        Path shop = Path.of("/work/shop");
        for (String own : List.of("./vendor/bin/phpunit", shop + java.io.File.separator + "vendor/bin/phpunit.bat --filter x",
                "\"" + shop + java.io.File.separator + "vendor\\bin\\phpunit.bat\"")) {
            assertThat(Journeys.isOwn(shop, own, "phpunit")).as(own).isTrue();
        }
        for (String other : List.of("phpunit", "/usr/local/bin/phpunit", "/work/shop2/vendor/bin/phpunit", "/usr/bin/php " + shop + "/vendor/bin/phpunit")) {
            assertThat(Journeys.isOwn(shop, other, "phpunit")).as(other).isFalse();
        }
    }

    @Test
    @DisplayName("a journey that throws has failed, says why, and leaves its steps and nothing else")
    void aFailureIsAFailure(@TempDir Path tmp) throws IOException {
        Path[] work = new Path[1];
        String why = Runner.run("one", stage -> {
            work[0] = stage.work();
            Files.writeString(stage.work().resolve("something"), "x");
            Journal.check(false, "the page is not this project's");
        }, tmp, null);
        assertThat(why).isEqualTo("the page is not this project's");
        assertThat(tmp.resolve("steps.txt")).content().contains("FAILED the page is not this project's");
        assertThat(work[0]).doesNotExist();
        assertThat(Runner.run("two", stage -> {
            throw new IllegalStateException("anything");
        }, tmp, null)).contains("anything");
        assertThat(Runner.run("three", stage -> { }, tmp, null)).isNull();
        assertThat(Runner.verdict(3, 2)).isEqualTo("Journeys run: 3, Failures: 2");
    }

    @Test
    @DisplayName("the app is handed no variable but those written down, and an address where no docker is")
    void theAppGetsAnAllowlist(@TempDir Path home) throws IOException {
        Map<String, String> env = App.environment(Map.of("PATH", "/bin", "Path", "C:\\", "GIT_EDITOR", "true",
                "ANY_API_KEY", "k", "NODE_OPTIONS", "--require x", "DOCKER_HOST", "unix:///the/developers"), home, home.resolve("tools"));
        assertThat(env).containsEntry("PATH", "/bin").containsEntry("Path", "C:\\").containsEntry("HOME", home.toString())
                .containsEntry("DOCKER_HOST", "tcp://127.0.0.1:9")
                .doesNotContainKeys("GIT_EDITOR", "ANY_API_KEY", "NODE_OPTIONS");
        Files.createDirectory(home.resolve("tools"));
        assertThat(App.environment(Map.of("Path", "/bin"), home, home.resolve("tools")))
                .as("the stand-ins come before the machine's").containsEntry("Path", home.resolve("tools") + java.io.File.pathSeparator + "/bin");
    }

    /** One made with the factory hangs the app now and then: see {@code MemoryPreferences.Roots}. */
    @Test
    @DisplayName("the app's preference store makes nothing before it is asked")
    void theStoreIsMadeLate() {
        assertThat(MemoryPreferences.class.getDeclaredFields()).isEmpty();
        assertThat(new MemoryPreferences().userRoot().node("a/b").isUserNode()).isTrue();
    }

    @Test
    @DisplayName("the wire carries tabs, line breaks and backslashes")
    void theWireIsLossless() {
        List<String> fields = List.of("a\tb", "c\nd\r", "C:\\new\\table", "", "\u2014");
        assertThat(Wire.fields(Wire.line(fields))).isEqualTo(fields);
        assertThat(Wire.line(fields)).doesNotContain("\n");
    }

    @Test
    @DisplayName("words are found where the text was broken between them, which a path of another length decides")
    void wordsAreReadAcrossLines() {
        String said = Wire.line(List.of("Git Command Failed", "The merge in /tmp/nmox-journey-10227721787844027405/journey-merged is\nnot finished", "OK"));
        assertThat(said).doesNotContain("is not finished");
        assertThat(Wire.words(said)).contains("is not finished");
    }

    @Test
    @DisplayName("Windows and Linux must pass, nothing is tried twice, and a missing verdict is a failure")
    void theWorkflowIsHonest() throws IOException {
        String workflow = Files.readString(REPO.resolve(".github/workflows/journey.yml")).replace("\r\n", "\n");
        assertThat(workflow).contains("workflow_dispatch:", "schedule:", "branches: ['journey/**']")
                .contains("os: [windows-latest, ubuntu-latest, macos-latest]")
                .contains("run: mvn -B clean package -DskipTests")
                .contains("Windows) sets=\"all installs network debuggers\" ;;", "Linux)   sets=\"all installs debuggers\" ;;")
                .contains("grep -Eq '^Journeys run: [1-9][0-9]*, Failures: 0$' \"journey-out/$set/verdict.txt\"")
                .doesNotContain("|| true").doesNotContain("retry");
        assertThat(lines(workflow, "continue-on-error")).containsExactly("continue-on-error: ${{ matrix.os == 'macos-latest' }}");
        assertThat(lines(workflow, "scripts/journey.sh all")).hasSize(3);
        assertThat(lines(workflow, "scripts/journey.sh installs")).as("Windows and Linux").hasSize(2);
        assertThat(lines(workflow, "scripts/journey.sh debuggers")).as("Windows and Linux").hasSize(2);
    }

    /** A starter nobody makes with the wizard is one whose first build nobody has seen. */
    @Test
    @DisplayName("every starter the wizard offers has a journey, under the name its list shows")
    void everyStarterIsMade() throws IOException {
        String source = Files.readString(REPO.resolve(
                "rack/src/main/java/org/nmox/studio/rack/projectstudio/ProjectTemplates.java")).replace("\r\n", "\n");
        Matcher rows = Pattern.compile("(?m)^ {4}([A-Z_0-9]+)\\(\"([^\"]+)\",").matcher(source);
        Map<String, String> offered = new java.util.LinkedHashMap<>();
        while (rows.find()) {
            offered.put(rows.group(1), rows.group(2));
        }
        assertThat(offered).as("the starters were read").hasSizeGreaterThan(10).containsEntry("PHP_WEB", "PHP Web (LEMP)");
        assertThat(Templates.LISTED).isEqualTo(offered);
        assertThat(Templates.ALL).hasSameSizeAs(offered);
        String workflow = Files.readString(REPO.resolve(".github/workflows/template-journeys.yml")).replace("\r\n", "\n");
        assertThat(workflow).contains("workflow_dispatch:", "schedule:", "branches: ['templates/**']", "os: [windows-latest, ubuntu-latest]")
                .contains("run: mvn -B clean package -DskipTests")
                .contains("grep -Eq '^Journeys run: " + offered.size() + ", Failures: 0$' journey-out/templates/verdict.txt")
                .doesNotContain("|| true").doesNotContain("retry").doesNotContain("continue-on-error");
        assertThat(lines(workflow, "scripts/journey.sh templates")).as("Windows and Linux").hasSize(2);
        assertThat(lines(workflow, "rm -v \"$(command -v python3)\"")).as("no person's Windows has the python3.exe the image adds").hasSize(1);
    }

    /**
     * A journey made by name alone is made by nobody unless a workflow names
     * it, and the one that needs an installed app must not find another
     * runtime, or another TypeScript, than the installer's.
     */
    @Test
    @DisplayName("every journey is in one set, and each made by name alone is named by a workflow")
    void everyJourneyIsMade() throws IOException {
        List<String> names = Stream.of(Journeys.ALL, Journeys.INSTALLS, Journeys.DEBUGGERS, Journeys.ALONE, Templates.ALL).flatMap(m -> m.keySet().stream()).toList();
        assertThat(names).doesNotHaveDuplicates().contains("start", "debugged", "committed", "formatted", "tested-php", "mistyped");
        String nightly = Files.readString(REPO.resolve(".github/workflows/journey.yml"));
        String installed = Files.readString(REPO.resolve(".github/workflows/installed-boot.yml"));
        String updating = Files.readString(REPO.resolve(".github/workflows/update-gauntlet.yml"));
        for (String name : Journeys.ALONE.keySet()) {
            // Linux needs a display brought to it, so the one that runs on every system is named twice there
            assertThat(lines(nightly + "\n" + installed + "\n" + updating, "scripts/journey.sh " + name + " "))
                    .as(name).hasSize(name.equals("updated") ? 2 : 1);
        }
        assertThat(lines(updating, "scripts/journey.sh updated")).as("the installed app, on its own runtime")
                .allSatisfy(l -> assertThat(l).contains("NMOX_JOURNEY_APP=\"$APP\"", "NMOX_JOURNEY_OWN_RUNTIME=1"));
        assertThat(lines(installed, "scripts/journey.sh mistyped")).singleElement().asString()
                .contains("NMOX_JOURNEY_APP=\"$APP\"", "NMOX_JOURNEY_OWN_RUNTIME=1");
    }

    @Test
    @DisplayName("what an update came to is read from the release's list and the app's own log")
    void anUpdateIsReadFromOutside(@TempDir Path tmp) throws IOException {
        assertThat(Updated.offered("""
                <module codenamebase="org.nmox.NMOX.Studio.ui"><manifest OpenIDE-Module="org.nmox.NMOX.Studio.ui" OpenIDE-Module-Module-Dependencies="org.nmox.NMOX.Studio.core &gt; 1.0" OpenIDE-Module-Specification-Version="9.9"/></module>
                <module codenamebase="org.nmox.NMOX.Studio.core"><manifest OpenIDE-Module="org.nmox.NMOX.Studio.core" OpenIDE-Module-Name="Core" OpenIDE-Module-Specification-Version="3.24.2"/></module>
                """)).isEqualTo("3.24.2");
        Path log = Files.writeString(tmp.resolve("messages.log"), """
                INFO [org.netbeans.core.startup.NbEvents]: Turning on modules:
                \torg.openide.util [9.41 RELEASE310]
                \torg.nmox.NMOX.Studio.core [3.24.2 1.0-20261228 20261228]
                \torg.nmox.NMOX.Studio.web3 [3.24.1 1.0-20261228 20261228]
                """);
        assertThat(Updated.running(log)).isEqualTo(Map.of("core", "3.24.2", "web3", "3.24.1"));
        assertThat(Updated.running(tmp.resolve("no.log"))).as("not written yet").isEmpty();
    }

    @Test
    @DisplayName("the program the agent starts to prove that it hears is gone when it answers, also one that would run for a minute")
    void theAgentLeavesNothingRunning() throws Exception {
        String[] aMinute = App.windows() ? new String[]{"ping", "-n", "60", "127.0.0.1"} : new String[]{"sleep", "60"};
        try (var ear = Agent.listen()) {
            int before = Agent.STARTS.size();
            Agent.starts(aMinute);
            // the agent's own only: what an earlier test left running in this JVM may start something at any moment
            List<Long> own = List.copyOf(Agent.STARTS).stream().skip(before).map(Wire::fields)
                    .filter(start -> start.get(3).startsWith(Agent.class.getName())).map(start -> Long.valueOf(start.get(0))).toList();
            assertThat(own).as("the start it made was heard").hasSize(1);
            assertThat(own.stream().flatMap(pid -> ProcessHandle.of(pid).stream()).filter(ProcessHandle::isAlive).toList())
                    .as("a start of the agent's own was a finding against the app").isEmpty();
        }
    }

    @Test
    @DisplayName("a start made just before the census is in it, also when the agent's own program is given a number it had before")
    void aNumberGivenOutAgain() throws Exception {
        String[] atOnce = App.windows() ? new String[]{"ping", "-n", "1", "127.0.0.1"} : new String[]{"sleep", "0"};
        try (var ear = Agent.listen()) {
            Agent.starts(atOnce); // the ear is up
            Process app = new ProcessBuilder(atOnce).start();
            for (long pid = app.pid() + 1; pid < app.pid() + 3000; pid++) {
                Agent.STARTS.add(Wire.line(List.of(String.valueOf(pid), "", "an earlier one", Agent.class.getName())));
            }
            assertThat(Agent.starts(atOnce).stream().map(start -> Wire.fields(start).get(0)).toList()).contains(String.valueOf(app.pid()));
        }
    }

    private static List<String> lines(String text, String with) {
        return text.lines().map(String::strip).filter(l -> l.contains(with) && !l.startsWith("#")).toList();
    }

    @Test
    @DisplayName("the harness is test code: no module that ships names it")
    void theHarnessDoesNotShip() throws IOException {
        List<String> named = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(REPO, 1)) {
            for (Path module : walk.filter(p -> Files.isDirectory(p.resolve("src/main"))).toList()) {
                try (Stream<Path> files = Files.walk(module.resolve("src/main"))) {
                    for (Path p : files.filter(f -> f.toString().endsWith(".java") || f.toString().endsWith(".conf")).toList()) {
                        if (Files.readString(p).contains("application.journey")) {
                            named.add(p.toString());
                        }
                    }
                }
            }
        }
        assertThat(named).isEmpty();
    }
}
