package org.nmox.studio.application;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.json.JSONObject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * The funnel is written down, and says what it is (3.14.0).
 *
 * <p>The product sends nothing home, so the only numbers there are come from
 * what GitHub already counts, and GitHub forgets a repository's traffic after
 * fourteen days. {@code scripts/funnel-snapshot.sh} takes one line a day and
 * the Funnel workflow keeps it on the {@code metrics} branch. A record of who
 * came is only worth keeping if it cannot quietly say something false, so
 * these are the laws held here:
 *
 * <ul>
 * <li>a download count is summed over every published release, by the kind
 *     of file a person takes, and a draft, a module or a checksum is not
 *     counted as a person;</li>
 * <li>a token that may not read traffic gives a line that SAYS so, and a
 *     repository that cannot be read gives no line at all: a line with
 *     nothing in it would read as a day nobody came;</li>
 * <li>one day is one line, whatever is rerun, and a file that is not a file
 *     of lines is left as it was;</li>
 * <li>the report gives what was taken as the difference between two lines
 *     and says how many days the difference covers;</li>
 * <li>what machines took is subtracted: our own workflows counted step by
 *     step from their runs (a step GitHub lists twice is one step), and the
 *     one fetch every file of every release gets; where either is not known
 *     the report shows a dash;</li>
 * <li>the workflow runs daily and on demand, never on a pull request,
 *     writes to the {@code metrics} branch and nothing else, and nothing
 *     waits for it.</li>
 * </ul>
 *
 * <p>The scripts are RUN, against a stand-in {@code gh} that answers from
 * files (the {@code DockerizeProofGateTest} shape). The stand-in cannot say
 * whether GitHub's counts are right; it can say what the script makes of
 * them.
 */
@DisabledOnOs(value = OS.WINDOWS,
        disabledReason = "LAW_DOES_NOT_APPLY: the workflow runs on a Linux machine, never on Windows")
class FunnelGateTest {

    private static final Path REPO = Path.of("..").toAbsolutePath().normalize();
    private static final Path SNAPSHOT = REPO.resolve(Path.of("scripts", "funnel-snapshot.sh"));
    private static final Path REPORT = REPO.resolve(Path.of("scripts", "funnel-report.sh"));
    private static final Path WORKFLOWS = REPO.resolve(Path.of(".github", "workflows"));
    private static final Path WORKFLOW = WORKFLOWS.resolve("funnel.yml");

    private static final String TODAY = LocalDate.now(ZoneOffset.UTC).toString();

    /** Two published releases and a draft; every kind of file, and the files nobody arrives through. */
    private static final String RELEASES = """
            [
              {"tag_name": "v9.9.1", "draft": true, "assets": [
                {"name": "NMOX-Studio-9.9.1-macos.dmg", "download_count": 1000}]},
              {"tag_name": "v9.9.0", "draft": false, "published_at": "2099-01-01T00:00:00Z", "assets": [
                {"name": "NMOX-Studio-9.9.0-macos.dmg", "download_count": 4},
                {"name": "NMOX-Studio-9.9.0-windows-setup.exe", "download_count": 2},
                {"name": "nmox-studio_9.9.0_amd64.deb", "download_count": 3},
                {"name": "NMOX-Studio-9.9.0-linux.tar.gz", "download_count": 1},
                {"name": "NMOX-Studio-9.9.0-portable.zip", "download_count": 1},
                {"name": "updates.xml", "download_count": 7},
                {"name": "updates.xml.gz", "download_count": 1},
                {"name": "NMOX-Studio-rack-1.0-SNAPSHOT.nbm", "download_count": 500},
                {"name": "NMOX-Studio-core-1.0-SNAPSHOT.nbm", "download_count": 9},
                {"name": "NMOX-Studio-9.9.0-sbom.json", "download_count": 3},
                {"name": "SHA256SUMS", "download_count": 2}]},
              {"tag_name": "v9.8.0", "draft": false, "published_at": "2020-01-02T10:00:00Z", "assets": [
                {"name": "NMOX-Studio-9.8.0-macos.dmg", "download_count": 10},
                {"name": "NMOX-Studio-9.8.0-windows-setup.exe", "download_count": 20},
                {"name": "updates.xml", "download_count": 30}]}
            ]
            """;

    private record Ran(int exit, String out) {
    }

    private static String job(String name, String conclusion, String ended, String step) {
        return "{\"name\": \"" + name + "\", \"steps\": [{\"name\": \"" + step + "\", \"conclusion\": \"" + conclusion
                + "\", \"completed_at\": \"" + ended + "\"}]}";
    }

    private static String jobs(String... jobs) {
        return "{\"jobs\": [" + String.join(", ", jobs) + "]}";
    }

    /**
     * A {@code gh} that answers {@code gh api [--paginate] <path> [--jq <expr>]}
     * from files, and refuses what the test says it refuses: {@code traffic}
     * (the workflow's own token), {@code repo} or {@code releases} (no network,
     * no such repository; each alone, because each has a guard of its own).
     */
    private static Path standInGh(Path tmp, String refuses) throws IOException {
        Path fixtures = Files.createDirectories(tmp.resolve("fixtures"));
        Files.writeString(fixtures.resolve("repo.json"),
                "{\"stargazers_count\": 3, \"forks_count\": 0, \"subscribers_count\": 1, \"open_issues_count\": 2}");
        Files.writeString(fixtures.resolve("releases.json"), RELEASES);
        Files.writeString(fixtures.resolve("views.json"),
                "{\"count\": 6, \"uniques\": 5, \"views\": [{\"timestamp\": \"2026-12-18T00:00:00Z\", \"count\": 3, \"uniques\": 2}]}");
        Files.writeString(fixtures.resolve("clones.json"),
                "{\"count\": 9, \"uniques\": 4, \"clones\": [{\"timestamp\": \"2026-12-18T00:00:00Z\", \"count\": 9, \"uniques\": 4}]}");
        Files.writeString(fixtures.resolve("referrers.json"),
                "[{\"referrer\": \"news.ycombinator.com\", \"count\": 40, \"uniques\": 31}]");
        Files.writeString(fixtures.resolve("paths.json"),
                "[{\"path\": \"/NMOX/NMOX-Studio\", \"title\": \"t\", \"count\": 50, \"uniques\": 33}]");
        Files.writeString(fixtures.resolve("runs-installed-boot.json"), "{\"workflow_runs\": [{\"id\": 11}, {\"id\": 12}]}");
        Files.writeString(fixtures.resolve("runs-update-gauntlet.json"), "{\"workflow_runs\": [{\"id\": 21}]}");
        Files.writeString(fixtures.resolve("jobs-11.json"), jobs(
                // the run was repeated for its Mac: the Windows job is listed again as it was
                job("installed boot (windows-latest)", "success", "2020-01-02T11:00:00Z", "Download the installer (Windows)"),
                job("installed boot (windows-latest)", "success", "2020-01-02T11:00:00Z", "Download the installer (Windows)"),
                job("installed boot (ubuntu-latest)", "success", "2020-01-02T11:00:00Z", "Download the package (Linux)"),
                job("installed boot (macos-latest)", "failure", "2020-01-02T11:00:00Z", "Download the disk image (macOS)"),
                job("installed boot (macos-latest)", "success", "2020-01-02T12:00:00Z", "Download the disk image (macOS)"),
                job("installed boot (ubuntu-latest)", "success", "2020-01-01T11:00:00Z", "Download the package (Linux)")));
        Files.writeString(fixtures.resolve("jobs-12.json"), jobs(
                job("installed boot (windows-latest)", "success", "2020-01-02T13:00:00Z", "A dry run builds no Windows installer"),
                job("installed boot (ubuntu-latest)", "success", "2020-01-02T13:00:00Z", "Download the package (Linux)"),
                job("installed boot (macos-latest)", "success", "2020-01-02T13:00:00Z", "Download the disk image (macOS)")));
        String older = "Install the older release with its own installer";
        Files.writeString(fixtures.resolve("jobs-21.json"), jobs(
                job("gauntlet (from v9.8.0)", "success", "2020-01-02T14:00:00Z", "Run the gauntlet under xvfb"),
                job("window (windows-latest, from v9.8.0)", "success", "2020-01-02T14:00:00Z", older),
                job("window (windows-latest, from v9.8.0)", "success", "2020-01-02T14:05:00Z", "It updates itself (Windows, macOS)"),
                job("window (ubuntu-latest, from v9.8.0)", "success", "2020-01-02T14:00:00Z", older),
                job("window (ubuntu-latest, from v9.8.0)", "success", "2020-01-02T14:05:00Z", "It updates itself (Linux)"),
                job("window (macos-latest, from v9.8.0)", "success", "2020-01-02T14:00:00Z", older)));
        Path bin = Files.createDirectories(tmp.resolve("bin"));
        Path gh = bin.resolve("gh");
        Files.writeString(gh, String.join("\n",
                "#!/bin/sh",
                "[ \"$1\" = api ] || exit 64",
                "shift",
                "path=; expr=",
                "while [ $# -gt 0 ]; do",
                "  case \"$1\" in",
                "    --paginate) ;;",
                "    --jq) shift; expr=$1 ;;",
                "    *) path=$1 ;;",
                "  esac",
                "  shift",
                "done",
                "case \"$path\" in",
                "  */actions/workflows/*) f=runs-${path#*/workflows/}; f=${f%.yml/runs*}.json; kind=runs ;;",
                "  */actions/runs/*) f=jobs-${path#*/runs/}; f=${f%/jobs*}.json; kind=jobs ;;",
                "  */traffic/views) f=views.json; kind=traffic ;;",
                "  */traffic/clones) f=clones.json; kind=traffic ;;",
                "  */traffic/popular/referrers) f=referrers.json; kind=traffic ;;",
                "  */traffic/popular/paths) f=paths.json; kind=traffic ;;",
                "  */releases*) f=releases.json; kind=releases ;;",
                "  repos/*) f=repo.json; kind=repo ;;",
                "  *) exit 64 ;;",
                "esac",
                "case \" $FAKE_REFUSES \" in *\" $kind \"*) echo 'HTTP 403: Resource not accessible by integration' >&2; exit 1 ;; esac",
                "if [ -n \"$expr\" ]; then jq -c \"$expr\" \"$FAKE_FIXTURES/$f\"; else cat \"$FAKE_FIXTURES/$f\"; fi",
                ""), StandardCharsets.UTF_8);
        Files.setPosixFilePermissions(gh, PosixFilePermissions.fromString("rwxr-xr-x"));
        Files.writeString(tmp.resolve("refuses"), refuses, StandardCharsets.UTF_8);
        return bin;
    }

    private static Ran run(Path tmp, Path script, String... args) throws Exception {
        assumeTrue(onPath("jq"), "jq is what the funnel scripts read JSON with; without it they refuse by name (held below)");
        List<String> command = new ArrayList<>(List.of("/bin/bash", script.toString()));
        command.addAll(List.of(args));
        Path out = Files.createTempFile(tmp, "out", ".txt");
        ProcessBuilder pb = new ProcessBuilder(command).directory(REPO.toFile())
                .redirectErrorStream(true).redirectOutput(out.toFile());
        Map<String, String> env = pb.environment();
        env.put("PATH", tmp.resolve("bin") + File.pathSeparator + env.get("PATH"));
        env.put("FAKE_FIXTURES", tmp.resolve("fixtures").toString());
        env.put("FAKE_REFUSES", Files.isRegularFile(tmp.resolve("refuses"))
                ? Files.readString(tmp.resolve("refuses"), StandardCharsets.UTF_8) : "");
        env.put("NMOX_FUNNEL_REPO", "someone/something");
        Process p = pb.start();
        try {
            assertThat(p.waitFor(60, TimeUnit.SECONDS)).as("the script comes back").isTrue();
        } finally {
            p.destroyForcibly();
        }
        return new Ran(p.exitValue(), Files.readString(out, StandardCharsets.UTF_8));
    }

    private static boolean onPath(String tool) {
        for (String dir : System.getenv("PATH").split(File.pathSeparator)) {
            if (Files.isExecutable(Path.of(dir, tool))) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------ the snapshot

    @Test
    @DisplayName("a count is the sum over every published release, by the kind of file a person takes")
    void downloadsAreSummedByKind(@TempDir Path tmp) throws Exception {
        standInGh(tmp, "");
        Ran ran = run(tmp, SNAPSHOT);
        assertThat(ran.exit()).as(ran.out()).isZero();
        JSONObject line = new JSONObject(ran.out());
        assertThat(line.getString("day")).isEqualTo(TODAY);
        assertThat(line.getString("repository")).isEqualTo("someone/something");
        assertThat(line.getJSONObject("repo").getInt("stars")).isEqualTo(3);
        assertThat(line.getInt("releases")).as("a draft is not a release anybody could take").isEqualTo(2);
        JSONObject downloads = line.getJSONObject("downloads");
        assertThat(downloads.toMap()).as("the draft's thousand, the modules, the SBOM and the checksums are nobody arriving")
                .isEqualTo(Map.of("macos_dmg", 14, "windows_exe", 22, "linux_deb", 3, "linux_tar", 1,
                        "portable_zip", 1, "updates_xml", 38, "update", 9));
        JSONObject latest = line.getJSONObject("latest");
        assertThat(latest.getString("tag")).as("the newest published release, not the draft above it").isEqualTo("v9.9.0");
        assertThat(latest.getJSONObject("downloads").getInt("updates_xml")).as("the catalog and its gzip are one catalog")
                .isEqualTo(8);
    }

    @Test
    @DisplayName("with a token that may read it, a line holds the traffic by day, the referrers and the pages")
    void trafficIsKeptByDay(@TempDir Path tmp) throws Exception {
        standInGh(tmp, "");
        JSONObject line = new JSONObject(run(tmp, SNAPSHOT).out());
        assertThat(line.has("traffic_refused")).isFalse();
        JSONObject traffic = line.getJSONObject("traffic");
        assertThat(traffic.getJSONObject("views").getInt("uniques")).isEqualTo(5);
        assertThat(traffic.getJSONObject("views").getJSONArray("days").getJSONObject(0).toMap())
                .isEqualTo(Map.of("day", "2026-12-18", "count", 3, "uniques", 2));
        assertThat(traffic.getJSONArray("referrers").getJSONObject(0).getString("referrer"))
                .isEqualTo("news.ycombinator.com");
        assertThat(traffic.getJSONArray("paths").getJSONObject(0).has("title"))
                .as("a page's title is the page author's text and adds nothing the path does not say").isFalse();
    }

    @Test
    @DisplayName("a token that may not read traffic gives a line that says so, and the run is green")
    void aRefusedTrafficReadIsWrittenDown(@TempDir Path tmp) throws Exception {
        standInGh(tmp, "traffic");
        Ran ran = run(tmp, SNAPSHOT);
        assertThat(ran.exit()).as(ran.out()).isZero();
        JSONObject line = new JSONObject(ran.out());
        assertThat(line.isNull("traffic")).as("no traffic is null, never zeros").isTrue();
        assertThat(line.getString("traffic_refused")).contains("may not read repository traffic");
        assertThat(line.getJSONObject("downloads").getInt("macos_dmg")).as("the public half is still there").isEqualTo(14);
    }

    @Test
    @DisplayName("a repository that cannot be read gives no line, and the kept file is not touched")
    void noLineWhenTheRepositoryCannotBeRead(@TempDir Path tmp) throws Exception {
        noLineWhenRefused(tmp, "repo");
    }

    @Test
    @DisplayName("releases that cannot be read give no line either: a line without downloads would read as a day nobody came")
    void noLineWhenTheReleasesCannotBeRead(@TempDir Path tmp) throws Exception {
        noLineWhenRefused(tmp, "releases");
    }

    private void noLineWhenRefused(Path tmp, String refused) throws Exception {
        standInGh(tmp, refused);
        Path kept = tmp.resolve("funnel.jsonl");
        String before = "{\"day\":\"2026-01-01\",\"downloads\":{}}\n";
        Files.writeString(kept, before);
        Ran ran = run(tmp, SNAPSHOT, "--into", kept.toString());
        assertThat(ran.exit()).as("a snapshot of nothing is a failure, not a quiet day").isEqualTo(1);
        assertThat(ran.out()).contains("could not read");
        assertThat(Files.readString(kept)).isEqualTo(before);
        assertThat(tmp.resolve("funnel.jsonl.next")).doesNotExist();
    }

    @Test
    @DisplayName("one day is one line: a rerun replaces today's and keeps every other day in order")
    void oneLinePerDay(@TempDir Path tmp) throws Exception {
        standInGh(tmp, "");
        Path kept = tmp.resolve("funnel.jsonl");
        Files.writeString(kept, "{\"day\":\"2026-01-01\",\"note\":\"first\"}\n"
                + "{\"day\":\"" + TODAY + "\",\"note\":\"an earlier run today\"}\n"
                + "{\"day\":\"2026-01-02\",\"note\":\"second\"}\n");
        assertThat(run(tmp, SNAPSHOT, "--into", kept.toString()).exit()).isZero();
        assertThat(run(tmp, SNAPSHOT, "--into", kept.toString()).exit()).isZero();
        List<String> lines = Files.readAllLines(kept);
        assertThat(lines).hasSize(3);
        assertThat(new JSONObject(lines.get(0)).getString("note")).isEqualTo("first");
        assertThat(new JSONObject(lines.get(1)).getString("note")).isEqualTo("second");
        JSONObject today = new JSONObject(lines.get(2));
        assertThat(today.getString("day")).isEqualTo(TODAY);
        assertThat(today.has("note")).as("the earlier run's line is gone").isFalse();
    }

    @Test
    @DisplayName("a kept file that is not a file of lines is left as it was, and the run fails by name")
    void aCorruptFileIsLeftAlone(@TempDir Path tmp) throws Exception {
        standInGh(tmp, "");
        Path kept = tmp.resolve("funnel.jsonl");
        Files.writeString(kept, "this is not json\n");
        Ran ran = run(tmp, SNAPSHOT, "--into", kept.toString());
        assertThat(ran.exit()).isEqualTo(1);
        assertThat(ran.out()).contains("is not a file of funnel lines");
        assertThat(Files.readString(kept)).isEqualTo("this is not json\n");
    }

    @Test
    @DisplayName("an argument the script does not know is refused before anything is asked of GitHub")
    void unknownArgumentsAreRefused(@TempDir Path tmp) throws Exception {
        standInGh(tmp, "repo releases traffic");
        assertThat(run(tmp, SNAPSHOT, "--to", "x").exit()).isEqualTo(2);
        assertThat(run(tmp, SNAPSHOT, "--into").exit()).isEqualTo(2);
    }

    @Test
    @DisplayName("without jq or gh the snapshot refuses by name instead of keeping an empty line")
    void refusesWithoutItsTools(@TempDir Path tmp) throws Exception {
        Path bare = Files.createDirectories(tmp.resolve("bare"));
        Path out = tmp.resolve("out.txt");
        ProcessBuilder pb = new ProcessBuilder("/bin/bash", SNAPSHOT.toString()).directory(REPO.toFile())
                .redirectErrorStream(true).redirectOutput(out.toFile());
        pb.environment().put("PATH", bare.toString());
        Process p = pb.start();
        assertThat(p.waitFor(30, TimeUnit.SECONDS)).isTrue();
        assertThat(p.exitValue()).isEqualTo(2);
        assertThat(Files.readString(out)).contains("is not on the PATH");
    }

    /** The line before today's, which says when it was taken: an hour before the older release came out. */
    private static final String BEFORE = "{\"day\":\"2020-01-02\",\"at\":\"2020-01-02T09:00:00Z\"}\n";

    private static JSONObject todayAfter(Path tmp, String kept) throws Exception {
        Path file = tmp.resolve("funnel.jsonl");
        Files.writeString(file, kept);
        Ran ran = run(tmp, SNAPSHOT, "--into", file.toString());
        assertThat(ran.exit()).as(ran.out()).isZero();
        List<String> lines = Files.readAllLines(file);
        return new JSONObject(lines.get(lines.size() - 1));
    }

    @Test
    @DisplayName("what our own workflows took is counted from their steps: a step listed twice once, a dry run's not, a failed one not, one before the last line not")
    void ourOwnMachinesAreCounted(@TempDir Path tmp) throws Exception {
        standInGh(tmp, "");
        JSONObject line = todayAfter(tmp, BEFORE);
        assertThat(line.getJSONObject("own").toMap()).isEqualTo(Map.of(
                "windows_exe", 2, "linux_deb", 2, "macos_dmg", 2, "portable_zip", 1, "update", 3));
        assertThat(line.has("own_refused")).isFalse();
        assertThat(line.getInt("published")).as("released since the line before, and not the one that is still to come").isEqualTo(1);
    }

    @Test
    @DisplayName("a file nobody arrives through says how often a release was taken whole, and no file is taken whole more often than it was taken")
    void theFetchOfEveryFile(@TempDir Path tmp) throws Exception {
        standInGh(tmp, "");
        JSONObject line = todayAfter(tmp, BEFORE);
        assertThat(line.getJSONObject("everyfile").toMap())
                .as("the least fetched of the SBOM and the checksums: twice, and a file taken once was taken whole once; 9.8.0 has neither, so nothing is known of it")
                .isEqualTo(Map.of("macos_dmg", 2, "windows_exe", 2, "linux_deb", 2, "linux_tar", 1,
                        "portable_zip", 1, "updates_xml", 3, "update", 2));
    }

    @Test
    @DisplayName("runs or jobs that cannot be read, or no line before this one: our own share is null with the reason, never zero")
    void anUnknownShareIsNotZero(@TempDir Path tmp) throws Exception {
        standInGh(tmp, "runs");
        JSONObject noRuns = todayAfter(tmp, BEFORE);
        assertThat(noRuns.isNull("own")).isTrue();
        assertThat(noRuns.getString("own_refused")).contains("the runs of installed-boot.yml could not be read");
        assertThat(noRuns.has("published")).isFalse();
        standInGh(tmp, "jobs");
        assertThat(todayAfter(tmp, BEFORE).getString("own_refused")).contains("the jobs of run 11 could not be read");
        standInGh(tmp, "");
        JSONObject first = todayAfter(tmp, "{\"day\":\"2020-01-02\"}\n");
        assertThat(first.isNull("own")).as("a line of before 3.24.14 does not say when it was taken").isTrue();
        assertThat(first.getString("own_refused")).contains("no line before this one");
    }

    @Test
    @DisplayName("every step of our workflows that takes a release's file is one the snapshot counts, by the name it has there")
    void everyDownloadOfOursIsCounted() throws Exception {
        List<String> taking = new ArrayList<>();
        try (Stream<Path> files = Files.list(WORKFLOWS)) {
            for (Path file : files.sorted().toList()) {
                String wf = GateSources.stripHashComments(Files.readString(file, StandardCharsets.UTF_8));
                for (String step : wf.split("\\n\\s+- name: ")) {
                    if (step.contains("gh release download") || step.contains("install-release.sh")
                            || step.contains("update-gauntlet.sh") || step.contains("scripts/journey.sh updated")) {
                        taking.add(step.lines().findFirst().orElseThrow().strip());
                    }
                }
            }
        }
        assertThat(taking).as("the steps this law is about").hasSize(7);
        String snapshot = Files.readString(SNAPSHOT, StandardCharsets.UTF_8);
        assertThat(taking).allSatisfy(step -> assertThat(snapshot).contains(". == \"" + step + "\""));
        assertThat(Files.readString(WORKFLOWS.resolve("installed-boot.yml"), StandardCharsets.UTF_8))
                .as("how a dry run is told from a release").contains("- name: A dry run builds no Windows installer\n");
    }

    // ------------------------------------------------------------ the report

    @Test
    @DisplayName("what is left is the difference less both kinds of machine, and a dash where one of them is not known")
    void theReportSubtractsTheMachines(@TempDir Path tmp) throws Exception {
        standInGh(tmp, "");
        Path kept = tmp.resolve("funnel.jsonl");
        Files.writeString(kept, String.join("\n",
                "{\"day\":\"2026-12-20\",\"repo\":{\"stars\":3},\"downloads\":{\"macos_dmg\":10,\"update\":4},\"everyfile\":{\"macos_dmg\":5,\"update\":1},\"traffic\":null}",
                "{\"day\":\"2026-12-21\",\"repo\":{\"stars\":3},\"downloads\":{\"macos_dmg\":20,\"windows_exe\":3,\"update\":20},"
                        + "\"everyfile\":{\"macos_dmg\":7,\"windows_exe\":1,\"update\":2},\"own\":{\"macos_dmg\":4,\"windows_exe\":2,\"update\":8},\"published\":2,\"traffic\":null}",
                "{\"day\":\"2026-12-22\",\"repo\":{\"stars\":3},\"downloads\":{\"macos_dmg\":30},\"everyfile\":{\"macos_dmg\":8},\"own\":null,"
                        + "\"own_refused\":\"the runs of update-gauntlet.yml could not be read\",\"traffic\":null}",
                ""));
        Ran ran = run(tmp, REPORT, kept.toString());
        assertThat(ran.exit()).as(ran.out()).isZero();
        List<String> rows = ran.out().lines().map(l -> l.trim().replaceAll("\\s+", " ")).toList();
        assertThat(rows).as(ran.out())
                .contains("2026-12-21 1 2 4 0 0 0 0 7")
                .contains("2026-12-22 1 - - - - - - -")
                .contains("the newest line: the runs of update-gauntlet.yml could not be read");
    }

    @Test
    @DisplayName("the report gives what was taken as the difference between two lines, and says how many days it covers")
    void theReportSubtracts(@TempDir Path tmp) throws Exception {
        standInGh(tmp, "");
        Path kept = tmp.resolve("funnel.jsonl");
        Files.writeString(kept, String.join("\n",
                "{\"day\":\"2026-12-20\",\"repo\":{\"stars\":3},\"downloads\":{\"macos_dmg\":10,\"windows_exe\":5,\"updates_xml\":100},\"traffic\":null}",
                "{\"day\":\"2026-12-23\",\"repo\":{\"stars\":40},\"downloads\":{\"macos_dmg\":35,\"windows_exe\":5,\"linux_deb\":2,\"updates_xml\":160},"
                        + "\"traffic\":{\"views\":{\"count\":900,\"uniques\":700,\"days\":[{\"day\":\"2026-12-22\",\"count\":900,\"uniques\":700}]},"
                        + "\"clones\":{\"count\":1,\"uniques\":1,\"days\":[{\"day\":\"2026-12-22\",\"count\":1,\"uniques\":1}]},"
                        + "\"referrers\":[{\"referrer\":\"news.ycombinator.com\",\"count\":800,\"uniques\":650}],"
                        + "\"paths\":[{\"path\":\"/NMOX/NMOX-Studio\",\"count\":850,\"uniques\":690}]}}",
                ""));
        Ran ran = run(tmp, REPORT, kept.toString());
        assertThat(ran.exit()).as(ran.out()).isZero();
        List<String> rows = ran.out().lines().map(l -> l.trim().replaceAll("\\s+", " ")).toList();
        assertThat(rows).as(ran.out())
                .contains("2026-12-22 900 700 1 1")
                .contains("650 visitors news.ycombinator.com")
                .contains("690 visitors /NMOX/NMOX-Studio")
                .as("the first line has nothing to be subtracted from").contains("2026-12-20 - 3 - - - - - -")
                .as("three days, 25 disk images, no installer for Windows, 2 for Debian (absent before is zero before), 60 catalogs")
                .contains("2026-12-23 3 40 25 0 2 0 0 60");
    }

    @Test
    @DisplayName("lines with no traffic in them say why, instead of a table of zeros")
    void theReportSaysWhenNoTrafficWasKept(@TempDir Path tmp) throws Exception {
        standInGh(tmp, "");
        Path kept = tmp.resolve("funnel.jsonl");
        Files.writeString(kept, "{\"day\":\"2026-12-20\",\"repo\":{\"stars\":3},\"downloads\":{},\"traffic\":null}\n");
        Ran ran = run(tmp, REPORT, kept.toString());
        assertThat(ran.exit()).as(ran.out()).isZero();
        assertThat(ran.out()).contains("no line holds traffic").contains("FUNNEL_TOKEN")
                .doesNotContain("views  visitors");
    }

    // ------------------------------------------------------------ the workflow

    private static String workflow() throws IOException {
        return GateSources.stripHashComments(Files.readString(WORKFLOW, StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("the workflow runs daily and on demand, and never on a pull request or a push")
    void theWorkflowsTwoTriggers() throws Exception {
        String wf = workflow();
        String on = wf.substring(wf.indexOf("\non:\n"), wf.indexOf("\npermissions:"));
        assertThat(on).contains("  workflow_dispatch:\n")
                .containsPattern("  schedule:\n    - cron: \"\\d+ \\d+ \\* \\* \\*\"\n");
        assertThat(on).as("a count of visitors is not a check a change can pass or fail")
                .doesNotContain("pull_request").doesNotContain("push").doesNotContain("workflow_run")
                .doesNotContain("workflow_call");
    }

    @Test
    @DisplayName("the workflow may write contents and nothing else, reads the runs it counts, and pushes to the metrics branch only")
    void theWorkflowWritesOneBranch() throws Exception {
        String wf = workflow();
        String permissions = wf.substring(wf.indexOf("\npermissions:"), wf.indexOf("\nconcurrency:"));
        assertThat(permissions.strip()).isEqualTo("permissions:\n  contents: write\n  actions: read");
        List<String> pushes = wf.lines().map(String::strip).filter(l -> l.contains("git push")).toList();
        assertThat(pushes).as("the push, and once more on top of a footprint line that came first")
                .containsExactly("git push origin HEAD:refs/heads/metrics || {", "git push origin HEAD:refs/heads/metrics");
        assertThat(wf).as("the numbers never ride the source tree's history").contains("git worktree add --orphan -b metrics");
        assertThat(wf).doesNotContain("--force").doesNotContain("refs/heads/main");
    }

    @Test
    @DisplayName("traffic is read with the owner's token only if the owner stored one; the step that pushes never sees it")
    void theOwnersTokenIsOptionalAndScoped() throws Exception {
        String wf = workflow();
        assertThat(wf).contains("GH_TOKEN: ${{ secrets.FUNNEL_TOKEN || github.token }}");
        assertThat(wf.split("FUNNEL_TOKEN", -1)).as("named once, in the one step that reads").hasSize(2);
        String take = wf.substring(wf.indexOf("- name: Take today's line"), wf.indexOf("- name: Keep it"));
        assertThat(take).contains("FUNNEL_TOKEN")
                .contains("run: scripts/funnel-snapshot.sh --into \"$RUNNER_TEMP/metrics/funnel.jsonl\"");
        assertThat(take).doesNotContain("git push");
    }

    @Test
    @DisplayName("nothing waits for the funnel: no other workflow names it")
    void nothingWaitsForIt() throws Exception {
        List<String> naming = new ArrayList<>();
        try (Stream<Path> files = Files.list(WORKFLOWS)) {
            for (Path file : files.sorted().toList()) {
                if (file.equals(WORKFLOW)) {
                    continue;
                }
                String other = GateSources.stripHashComments(Files.readString(file, StandardCharsets.UTF_8))
                        .toLowerCase(java.util.Locale.ROOT);
                if (other.contains("funnel")) {
                    naming.add(file.getFileName().toString());
                }
            }
        }
        assertThat(WORKFLOWS.resolve("release.yml")).as("the release workflow this law is about").isRegularFile();
        assertThat(naming).isEmpty();
    }
}
