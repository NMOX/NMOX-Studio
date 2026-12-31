package org.nmox.studio.application;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The live lane keeps its laws (architecture plan 3.24, B7).
 *
 * <p>{@code scripts/live.sh} starts a real database, identity provider or
 * server, runs the product's own live test against it, and does it again
 * with a wrong credential. It takes minutes and a daemon, so it runs
 * nightly on a runner; what makes its green worth something is held here in
 * every build:
 *
 * <ul>
 * <li>a pass needs tests that ran, none skipped, AND a wrong credential
 *     refused in the counterpart's own words;</li>
 * <li>a test that asks for a real server is in the lane's table, so none is
 *     written and then never run;</li>
 * <li>it removes what it made and nothing else, never prunes, and without a
 *     daemon refuses with an exit code of its own;</li>
 * <li>no credential stands on a command line or in the output;</li>
 * <li>the server it deploys to has what the Hub's first boot installs;</li>
 * <li>the workflow reads the names from the script, holds no secret, and
 *     nothing waits for it.</li>
 * </ul>
 *
 * <p>The script is RUN, with a stand-in {@code docker} and {@code mvn} that
 * write down what they are given (the {@code DockerizeProofGateTest} shape).
 */
class LiveLaneGateTest {

    private static final Path REPO = Path.of("..").toAbsolutePath().normalize();
    private static final Path SCRIPT = REPO.resolve("scripts/live.sh");
    private static final String PASSED = "tests=\"3\" errors=\"0\" skipped=\"0\" failures=\"0\"";
    private static final String FAILED = "tests=\"3\" errors=\"0\" skipped=\"0\" failures=\"1\"";
    private static final String REFUSED = "tests=\"3\" errors=\"1\" skipped=\"0\" failures=\"2\"";
    private static final String WORDS = "FATAL: password authentication failed for user";

    private record Row(String name, String image, String module, String test, String property, String refusal) {
    }

    private static List<Row> table() throws IOException {
        List<Row> rows = new ArrayList<>();
        String script = Files.readString(SCRIPT, StandardCharsets.UTF_8).replace("\r\n", "\n");
        String table = script.substring(script.indexOf("\nTABLE='\n") + 9, script.indexOf("\n'\n"));
        for (String line : table.split("\n")) {
            String[] f = line.split(" \\| ");
            assertThat(f).as(line).hasSize(7);
            rows.add(new Row(f[0], f[1], f[3], f[4], f[5], f[6]));
        }
        assertThat(rows).as("databases, an identity provider and a server").hasSizeGreaterThan(10);
        return rows;
    }

    private record Ran(int exit, String output, List<String> docker, List<String> mvn, List<String> removed) {

        String verdict() {
            return output.lines().filter(l -> l.startsWith("LIVE ")).reduce((a, b) -> b).orElse("").replaceFirst(" seconds=\\d+$", "");
        }
    }

    /** Every program the script starts writes its whole command line here first. */
    private static final String SAID = "printf '%s\\n' \"$(basename \"$0\") $*\" >> \"$FAKE/argv\"";

    /** Runs the script for one counterpart; {@code right} and {@code wrong} are what surefire reports for the two askings. */
    private static Ran run(Path tmp, String name, int info, String right, String wrong, String words) throws Exception {
        return run(tmp, name, info, right, 0, wrong, words);
    }

    private static Ran run(Path tmp, String name, int info, String right, int exit, String wrong, String words) throws Exception {
        Path copy = Files.createDirectories(tmp.resolve("repo/scripts/live")).resolveSibling("live.sh");
        Files.copy(SCRIPT, copy);
        Files.copy(REPO.resolve("scripts/live/keycloak-realm.json"), tmp.resolve("repo/scripts/live/keycloak-realm.json"));
        Path bin = Files.createDirectories(tmp.resolve("bin"));
        Path state = Files.createDirectories(tmp.resolve("state"));
        tool(bin.resolve("docker"), "#!/bin/sh", SAID,
                "case \"$*\" in *'--filter label=org.nmox.live='*) mine=yes ;; *) mine=no ;; esac",
                "case \"$1\" in",
                "  info) exit \"$FAKE_INFO\" ;;",
                "  run) echo made-container ;;",
                "  build) echo made-image ;;",
                "  port) echo 127.0.0.1:49876 ;;",
                "  exec|image) [ -f \"$FAKE/mute\" ] && exit 0; case \"$FAKE_NAME\" in mongo*) echo 'db version v8.0' ;; llama*) echo 'version: 6500 (abc)' ;; *) echo 'postgres (PostgreSQL) 16.9' ;; esac ;;",
                "  ps) [ $mine = yes ] && echo made-container || echo someones-container ;;",
                "  images) [ $mine = yes ] && { case \"$FAKE_NAME\" in server) echo made-image ;; esac; true; } || echo someones-image ;;",
                "  rm|rmi) shift; for id in \"$@\"; do case \"$id\" in -*) ;; *) echo \"$id\" >> \"$FAKE/removed\" ;; esac; done ;;",
                "esac", "exit 0");
        tool(bin.resolve("mvn"), "#!/bin/sh", SAID,
                "for a in \"$@\"; do case \"$a\" in -Dtest=*) t=${a#-Dtest=} ;; -Dnmox.live.passwordFile=*) cat \"${a#*=}\" >> \"$FAKE/given\"; echo >> \"$FAKE/given\" ;; esac; done",
                "case \"$*\" in */wrong*|*/other*) suite=$FAKE_WRONG; words=$FAKE_WORDS; x=1 ;; *) suite=$FAKE_RIGHT; words=; x=$FAKE_EXIT ;; esac",
                "[ -n \"$suite\" ] || exit 1",
                "for m in dbstudio apiclient infra rack; do mkdir -p $m/target/surefire-reports",
                "printf '<testsuite name=\"x\" time=\"1\" %s>\\n%s\\n</testsuite>\\n' \"$suite\" \"$words\" > \"$m/target/surefire-reports/TEST-x.$t.xml\"; done",
                "exit $x");
        tool(bin.resolve("curl"), "#!/bin/sh", SAID, "echo '{\"version\":\"3.5\"}'");
        tool(bin.resolve("sleep"), "#!/bin/sh", "exit 0");
        for (String real : List.of("sed", "grep", "tee", "ssh-keygen", "cat")) { // the real one, after it was written down
            tool(bin.resolve(real), "#!/bin/sh", SAID, "PATH=$REAL_PATH exec " + real + " \"$@\"");
        }
        ProcessBuilder pb = new ProcessBuilder("bash", copy.toString(), name).redirectErrorStream(true)
                .redirectOutput(tmp.resolve("output.txt").toFile());
        pb.environment().putAll(Map.of("PATH", bin + File.pathSeparator + System.getenv("PATH"), "REAL_PATH", System.getenv("PATH"),
                "FAKE", state.toString(), "FAKE_NAME", name, "FAKE_INFO", String.valueOf(info), "FAKE_RIGHT", right,
                "FAKE_EXIT", String.valueOf(exit), "FAKE_WRONG", wrong, "FAKE_WORDS", words,
                "TMPDIR", Files.createDirectories(tmp.resolve("t")).toString()));
        Process p = pb.start();
        try {
            assertThat(p.waitFor(60, TimeUnit.SECONDS)).as("a run against stand-ins comes back").isTrue();
        } finally {
            p.destroyForcibly();
        }
        try (Stream<Path> left = Files.list(tmp.resolve("t"))) {
            assertThat(left).as("the work folder, with the credentials in it, is gone").isEmpty();
        }
        String output = Files.readString(tmp.resolve("output.txt"), StandardCharsets.UTF_8);
        List<String> argv = lines(state.resolve("argv"));
        for (String credential : lines(state.resolve("given"))) {
            if (!credential.isBlank()) {
                assertThat(credential).hasSizeGreaterThan(20);
                assertThat((output + argv).contains(credential))
                        .as("a credential of %s is on a command line or in the output; it belongs in the environment or a file", name).isFalse();
            }
        }
        return new Ran(p.exitValue(), output, said(argv, "docker "), said(argv, "mvn "), lines(state.resolve("removed")));
    }

    private static List<String> said(List<String> argv, String program) {
        return argv.stream().filter(l -> l.startsWith(program)).map(l -> l.substring(program.length())).toList();
    }

    private static void tool(Path file, String... lines) throws IOException {
        Files.writeString(file, String.join("\n", lines) + "\n", StandardCharsets.UTF_8);
        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rwxr-xr-x"));
    }

    private static List<String> lines(Path file) throws IOException {
        return Files.isRegularFile(file) ? Files.readAllLines(file, StandardCharsets.UTF_8) : List.of();
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "LAW_DOES_NOT_APPLY: the live lane runs on a Linux machine, never on Windows")
    @DisplayName("a pass is tests that ran and a wrong credential refused in the server's words, and nothing less")
    void aPassIsEarned(@TempDir Path tmp) throws Exception {
        Ran good = run(tmp.resolve("good"), "postgres-16", 0, PASSED, REFUSED, WORDS);
        assertThat(good.exit()).as(good.output()).isZero();
        assertThat(good.verdict()).isEqualTo("LIVE postgres-16: server=16.9 tests=3 failures=0 errors=0 skipped=0 wrong-credential=refused");
        assertThat(good.mvn()).hasSize(2).allSatisfy(m -> assertThat(m).contains("-Dtest=PostgresLiveTest", "-Dnmox.pg.live=127.0.0.1:49876"));

        Map<String, Ran> bad = new TreeMap<>();
        bad.put("a test failed", run(tmp.resolve("b1"), "postgres-16", 0, FAILED, 0, REFUSED, WORDS));
        bad.put("a test broke", run(tmp.resolve("b8"), "postgres-16", 0, "tests=\"3\" errors=\"1\" skipped=\"0\" failures=\"0\"", 0, REFUSED, WORDS));
        bad.put("one test was skipped", run(tmp.resolve("b9"), "postgres-16", 0, "tests=\"3\" errors=\"0\" skipped=\"1\" failures=\"0\"", 0, REFUSED, WORDS));
        bad.put("Maven said no", run(tmp.resolve("b10"), "postgres-16", 0, PASSED, 1, REFUSED, WORDS));
        bad.put("every test was skipped", run(tmp.resolve("b2"), "postgres-16", 0, "tests=\"3\" errors=\"0\" skipped=\"3\" failures=\"0\"", REFUSED, WORDS));
        bad.put("no test ran", run(tmp.resolve("b3"), "postgres-16", 0, "tests=\"0\" errors=\"0\" skipped=\"0\" failures=\"0\"", REFUSED, WORDS));
        bad.put("nothing compiled", run(tmp.resolve("b4"), "postgres-16", 0, "", "", ""));
        bad.put("the wrong credential was good enough", run(tmp.resolve("b5"), "postgres-16", 0, PASSED, PASSED, ""));
        bad.put("it failed for another reason", run(tmp.resolve("b6"), "postgres-16", 0, PASSED, REFUSED, "Connection refused"));
        bad.put("the second asking never ran", run(tmp.resolve("b7"), "postgres-16", 0, PASSED, "", ""));
        Files.createFile(Files.createDirectories(tmp.resolve("b11/state")).resolve("mute"));
        bad.put("the server did not say which it is", run(tmp.resolve("b11"), "postgres-16", 0, PASSED, REFUSED, WORDS));
        bad.forEach((what, ran) -> assertThat(ran.exit()).as("%s: %s", what, ran.verdict()).isEqualTo(1));
        assertThat(bad.get("the wrong credential was good enough").verdict()).endsWith("wrong-credential=accepted");
        assertThat(bad.get("it failed for another reason").verdict()).endsWith("wrong-credential=failed-otherwise");
        assertThat(bad.get("the second asking never ran").verdict()).endsWith("wrong-credential=not-asked");
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "LAW_DOES_NOT_APPLY: the live lane runs on a Linux machine, never on Windows")
    @DisplayName("it removes what it made and never a neighbour's, never prunes, and refuses with 3 where no daemon answers")
    void whatItRemoves(@TempDir Path tmp) throws Exception {
        Ran ran = run(tmp.resolve("up"), "postgres-16", 0, PASSED, REFUSED, WORDS);
        assertThat(ran.removed()).containsExactly("made-container");
        assertThat(ran.docker()).anySatisfy(c -> assertThat(c).startsWith("rm -fv "))
                .noneSatisfy(c -> assertThat(c).contains("prune"));
        assertThat(ran.docker().stream().filter(c -> c.startsWith("run "))).hasSize(1)
                .allSatisfy(c -> assertThat(c).contains("--label org.nmox.live=postgres-16-", "-p 127.0.0.1::5432"));
        String code = GateSources.stripHashComments(Files.readString(SCRIPT, StandardCharsets.UTF_8));
        assertThat(code).doesNotContain("prune");
        assertThat(code.lines().filter(l -> l.contains("docker ps") || l.contains("docker images"))).hasSize(2)
                .allSatisfy(l -> assertThat(l).contains("--filter \"label=$LABEL\""));

        Ran none = run(tmp.resolve("down"), "postgres-16", 1, PASSED, REFUSED, WORDS);
        assertThat(none.exit()).isEqualTo(3);
        assertThat(none.verdict()).as("a machine without Docker reports no proof").isEmpty();
        assertThat(none.docker()).containsExactly("info");
        assertThat(none.mvn()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"postgres-16", "mysql-9", "mariadb-12", "mongo-8", "couchdb-3", "keycloak-26", "ollama", "llama-server", "server"})
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "LAW_DOES_NOT_APPLY: the live lane runs on a Linux machine, never on Windows")
    @DisplayName("each kind of counterpart is reached on 127.0.0.1 alone, told apart by its own words, and taken away whole")
    void everyKind(String name, @TempDir Path tmp) throws Exception {
        String refusal = table().stream().filter(r -> r.name().equals(name)).findFirst().orElseThrow().refusal();
        Ran ran = run(tmp, name, 0, PASSED, REFUSED, refusal);
        assertThat(ran.exit()).as(ran.output()).isZero();
        assertThat(ran.docker().stream().filter(c -> c.startsWith("run "))).hasSize(1).allSatisfy(c -> {
            List<String> published = Pattern.compile("(?<!\\S)(?:-p|--publish)[ =](\\S+)").matcher(c).results().map(m -> m.group(1)).toList();
            assertThat(published).isNotEmpty().allMatch(p -> p.startsWith("127.0.0.1::"));
            assertThat(c).contains("--label org.nmox.live=" + name + "-").doesNotContain("--network", "--net=", "-P ");
        });
        assertThat(ran.removed()).containsExactlyElementsOf(name.equals("server") ? List.of("made-container", "made-image") : List.of("made-container"));
    }

    @Test
    @DisplayName("every test that asks for a real server is asked for by the lane, under the property it reads")
    void noLiveTestIsLeftOut() throws Exception {
        Pattern asks = Pattern.compile("@EnabledIfSystemProperty\\(named = \"(nmox\\.\\w+\\.live)\", matches = \"\\.\\+:\\\\\\\\d\\+\"\\)");
        Map<String, String> written = new TreeMap<>();
        try (Stream<Path> modules = Files.list(REPO)) {
            for (Path tests : modules.map(m -> m.resolve("src/test/java")).filter(Files::isDirectory).toList()) {
                try (Stream<Path> files = Files.walk(tests)) {
                    for (Path file : files.filter(f -> f.toString().endsWith("Test.java")).toList()) {
                        Matcher m = asks.matcher(Files.readString(file, StandardCharsets.UTF_8));
                        if (m.find()) {
                            written.put(REPO.relativize(file).getName(0) + " " + file.getFileName().toString().replace(".java", ""), m.group(1));
                        }
                    }
                }
            }
        }
        Map<String, String> asked = new TreeMap<>();
        for (Row row : table()) {
            asked.put(row.module() + " " + row.test(), row.property());
            assertThat(row.refusal()).as("%s: words, not a letter any report has", row.name()).hasSizeGreaterThan(12);
        }
        assertThat(written).hasSizeGreaterThan(5).isEqualTo(asked);
    }

    @Test
    @DisplayName("the server the lane deploys to has every package the Hub's first boot installs")
    void theServerIsTheHubs() throws Exception {
        String boot = Files.readString(REPO.resolve("infra/src/main/java/org/nmox/studio/infra/ops/provider/CloudInit.java"), StandardCharsets.UTF_8);
        List<String> packages = Pattern.compile("(?m)^\\s+- ([a-z0-9.+-]+)\\s*$").matcher(boot).results().map(m -> m.group(1)).toList();
        assertThat(packages).contains("docker.io", "mosh");
        String image = Files.readString(REPO.resolve("scripts/live/server/Dockerfile"), StandardCharsets.UTF_8);
        String install = image.lines().filter(l -> l.contains("apt-get install")).findFirst().orElseThrow();
        assertThat(install.split("\\s+")).containsAll(packages);
    }

    @Test
    @DisplayName("the workflow takes the names from the script, runs nightly, holds no secret, and nothing waits for it")
    void theWorkflow() throws Exception {
        String wf = GateSources.stripHashComments(Files.readString(REPO.resolve(".github/workflows/live.yml"), StandardCharsets.UTF_8)
                .replace("\r\n", "\n"));
        String on = wf.substring(wf.indexOf("\non:\n"), wf.indexOf("\npermissions:"));
        assertThat(on).contains("workflow_dispatch:", "branches: ['live/**']").containsPattern("cron: '\\d+ \\d+ \\* \\* \\*'")
                .doesNotContain("pull_request", "workflow_run", "workflow_call");
        assertThat(wf).contains("\npermissions:\n  contents: read\n", "scripts/live.sh names", "fromJSON(needs.names.outputs.names)",
                "          set -o pipefail\n          scripts/live.sh").doesNotContain("secrets.", "github.token", "GITHUB_TOKEN", "continue-on-error", "write", "container:");
        assertThat(wf.lines().map(String::strip).filter(l -> l.startsWith("permissions:"))).as("one grant, at the top").hasSize(1);
        assertThat(wf.lines().map(String::strip).filter(l -> l.contains("live.sh"))).as("nothing after it on the line to swallow its exit code")
                .containsExactly("run: echo \"names=$(scripts/live.sh names | jq -Rnc '[inputs]')\" >> \"$GITHUB_OUTPUT\"",
                        "scripts/live.sh \"$NAME\" | tee \"$RUNNER_TEMP/live.txt\"");
        assertThat(wf.lines().map(String::strip).filter(l -> l.startsWith("if:") || l.startsWith("- if:"))).as("the asking is under no condition")
                .containsExactly("if: always()");
    }
}
