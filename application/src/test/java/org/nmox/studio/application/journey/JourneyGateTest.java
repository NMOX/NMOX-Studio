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
    @DisplayName("Windows and Linux must pass, nothing is tried twice, and a missing verdict is a failure")
    void theWorkflowIsHonest() throws IOException {
        String workflow = Files.readString(REPO.resolve(".github/workflows/journey.yml")).replace("\r\n", "\n");
        assertThat(workflow).contains("workflow_dispatch:", "schedule:", "branches: ['journey/**']")
                .contains("os: [windows-latest, ubuntu-latest, macos-latest]")
                .contains("run: mvn -B clean package -DskipTests")
                .contains("Windows) sets=\"all installs network\" ;;", "Linux)   sets=\"all installs\" ;;")
                .contains("grep -Eq '^Journeys run: [1-9][0-9]*, Failures: 0$' \"journey-out/$set/verdict.txt\"")
                .doesNotContain("|| true").doesNotContain("retry");
        assertThat(lines(workflow, "continue-on-error")).containsExactly("continue-on-error: ${{ matrix.os == 'macos-latest' }}");
        assertThat(lines(workflow, "scripts/journey.sh all")).hasSize(3);
        assertThat(lines(workflow, "scripts/journey.sh installs")).as("Windows and Linux").hasSize(2);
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
        List<String> names = Stream.of(Journeys.ALL, Journeys.INSTALLS, Journeys.ALONE, Templates.ALL).flatMap(m -> m.keySet().stream()).toList();
        assertThat(names).doesNotHaveDuplicates().contains("start", "debugged", "committed", "formatted", "tested-php", "mistyped");
        String nightly = Files.readString(REPO.resolve(".github/workflows/journey.yml"));
        String installed = Files.readString(REPO.resolve(".github/workflows/installed-boot.yml"));
        for (String name : Journeys.ALONE.keySet()) {
            assertThat(lines(nightly + "\n" + installed, "scripts/journey.sh " + name + " ")).as(name).hasSize(1);
        }
        assertThat(lines(installed, "scripts/journey.sh mistyped")).singleElement().asString()
                .contains("NMOX_JOURNEY_APP=\"$APP\"", "NMOX_JOURNEY_OWN_RUNTIME=1");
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
