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

    /** Runs the script for one counterpart; {@code right} and {@code wrong} are what surefire reports for the two askings. */
    private static Ran run(Path tmp, String name, int info, String right, String wrong, String words) throws Exception {
        Path copy = Files.createDirectories(tmp.resolve("repo/scripts")).resolve("live.sh");
        Files.copy(SCRIPT, copy);
        Path bin = Files.createDirectories(tmp.resolve("bin"));
        Path state = Files.createDirectories(tmp.resolve("state"));
        Files.writeString(state.resolve("containers"), "someones-postgres\n");
        Files.writeString(state.resolve("images"), "someones-image\n");
        tool(bin.resolve("docker"),
                "#!/bin/sh",
                "printf '%s\\n' \"$*\" >> \"$FAKE/docker\"",
                "labelled() { case \"$*\" in *'--filter label=org.nmox.live='*) return 0;; esac; return 1; }",
                "case \"$1\" in",
                "  info) exit \"$FAKE_INFO\" ;;",
                "  run) echo made-container >> \"$FAKE/containers\"; echo made-container ;;",
                "  port) echo 127.0.0.1:49876 ;;",
                "  exec) echo 'postgres (PostgreSQL) 16.9' ;;",
                "  ps) if labelled \"$@\"; then grep made \"$FAKE/containers\"; else cat \"$FAKE/containers\"; fi ;;",
                "  images) if labelled \"$@\"; then grep made \"$FAKE/images\"; else cat \"$FAKE/images\"; fi ;;",
                "  rm|rmi) shift; for id in \"$@\"; do case \"$id\" in -*) ;; *) echo \"$id\" >> \"$FAKE/removed\" ;; esac; done ;;",
                "esac", "exit 0");
        tool(bin.resolve("mvn"),
                "#!/bin/sh",
                "printf '%s\\n' \"$*\" >> \"$FAKE/mvn\"",
                "for a in \"$@\"; do case \"$a\" in -Dtest=*) t=${a#-Dtest=} ;; -Dnmox.live.passwordFile=*) cat \"${a#*=}\" >> \"$FAKE/given\"; echo >> \"$FAKE/given\" ;; esac; done",
                "case \"$*\" in */wrong*) suite=$FAKE_WRONG; words=$FAKE_WORDS ;; *) suite=$FAKE_RIGHT; words= ;; esac",
                "[ -n \"$suite\" ] || exit 1",
                "mkdir -p dbstudio/target/surefire-reports",
                "printf '<testsuite name=\"x\" time=\"1\" %s>\\n%s\\n</testsuite>\\n' \"$suite\" \"$words\" > \"dbstudio/target/surefire-reports/TEST-x.$t.xml\"",
                "case \"$suite\" in *'errors=\"0\"'*'failures=\"0\"'*) exit 0 ;; esac", "exit 1");
        tool(bin.resolve("sleep"), "#!/bin/sh", "exit 0");
        ProcessBuilder pb = new ProcessBuilder("bash", copy.toString(), name).redirectErrorStream(true)
                .redirectOutput(tmp.resolve("output.txt").toFile());
        pb.environment().putAll(Map.of("PATH", bin + File.pathSeparator + System.getenv("PATH"), "FAKE", state.toString(),
                "FAKE_INFO", String.valueOf(info), "FAKE_RIGHT", right, "FAKE_WRONG", wrong, "FAKE_WORDS", words,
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
        for (String credential : lines(state.resolve("given"))) {
            assertThat(credential).hasSizeGreaterThan(20);
            assertThat(output + lines(state.resolve("docker")) + lines(state.resolve("mvn")))
                    .as("a credential is handed over in the environment or in a file").doesNotContain(credential);
        }
        return new Ran(p.exitValue(), output, lines(state.resolve("docker")), lines(state.resolve("mvn")), lines(state.resolve("removed")));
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
        bad.put("a test failed", run(tmp.resolve("b1"), "postgres-16", 0, REFUSED, REFUSED, WORDS));
        bad.put("every test was skipped", run(tmp.resolve("b2"), "postgres-16", 0, "tests=\"3\" errors=\"0\" skipped=\"3\" failures=\"0\"", REFUSED, WORDS));
        bad.put("no test ran", run(tmp.resolve("b3"), "postgres-16", 0, "tests=\"0\" errors=\"0\" skipped=\"0\" failures=\"0\"", REFUSED, WORDS));
        bad.put("nothing compiled", run(tmp.resolve("b4"), "postgres-16", 0, "", "", ""));
        bad.put("the wrong credential was good enough", run(tmp.resolve("b5"), "postgres-16", 0, PASSED, PASSED, ""));
        bad.put("it failed for another reason", run(tmp.resolve("b6"), "postgres-16", 0, PASSED, REFUSED, "Connection refused"));
        bad.put("the second asking never ran", run(tmp.resolve("b7"), "postgres-16", 0, PASSED, "", ""));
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
            assertThat(row.refusal()).as(row.name()).isNotBlank();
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
                "set -o pipefail", "scripts/live.sh \"$NAME\"").doesNotContain("secrets.", "continue-on-error");
    }
}
