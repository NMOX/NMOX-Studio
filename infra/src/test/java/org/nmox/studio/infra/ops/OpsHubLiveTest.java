package org.nmox.studio.infra.ops;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.TreeSet;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.infra.ops.model.OpsKind;
import org.nmox.studio.infra.ops.model.OpsNode;
import org.nmox.studio.infra.ops.remote.ContainerDoors;
import org.nmox.studio.infra.ops.remote.DeployPlan;
import org.nmox.studio.infra.ops.remote.Deployer;
import org.nmox.studio.infra.ops.remote.ProcessRemoteRunner;
import org.nmox.studio.infra.ops.remote.ProjectBundle;
import org.nmox.studio.infra.ops.remote.RemoteRunner;
import org.nmox.studio.infra.ops.remote.SshTarget;
import org.openide.util.RequestProcessor;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The Hub's deploy, rollback and doors on a server with a REAL docker, over
 * the machine's own ssh (debt ledger 141: until this test docker was a
 * recording runner or a stub that printed its shapes). Skipped unless
 * {@code -Dnmox.ssh.live=host:port} names a server; the Live workflow makes
 * one every night ({@code scripts/live.sh server}): Ubuntu with the packages
 * the Hub's own first boot installs, an sshd that takes the key
 * {@code -Dnmox.live.keyFile} names, and port 8081 published as
 * {@code -Dnmox.ssh.live.web}. No cloud provider is involved.
 *
 * <p>It signs in as root and uses {@code /srv/nmox}, so it is for a
 * throwaway server only. The cases are one story and run in order.
 */
@EnabledIfSystemProperty(named = "nmox.ssh.live", matches = ".+:\\d+")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class OpsHubLiveTest {

    private static final int WEB = 8081;

    @TempDir
    Path tmp;

    private final List<OpsEvent> feed = new java.util.concurrent.CopyOnWriteArrayList<>();
    private OpsHub hub;
    private RemoteRunner ssh;
    private SshTarget target;
    private OpsNode host;

    @BeforeEach
    void connect() throws Exception {
        String[] at = System.getProperty("nmox.ssh.live").split(":");
        target = new SshTarget("root", at[0], Integer.parseInt(at[1]), System.getProperty("nmox.live.keyFile"));
        ssh = new ProcessRemoteRunner(tmp.resolve("known hosts").toString());
        hub = onEdt(() -> new OpsHub(System::currentTimeMillis, SwingUtilities::invokeLater, ssh,
                new OpsHubTest.MemoryPrefs(null, ""), OpsHub.lane(new RequestProcessor("live cloud", 1, true)),
                OpsHub.lane(new RequestProcessor("live ssh", 2, true))).withProviders(List.of()));
        onEdt(() -> {
            hub.addListener(new OpsHub.Listener() {
                @Override
                public void event(OpsEvent event) {
                    feed.add(event);
                    System.out.println("[live] " + event.text());
                }

                @Override
                public void stateChanged() {
                }
            });
            host = hub.addManualHost(target, "live");
            hub.probe(host);
            return null;
        });
        await("the server answers the probe", 60, () -> host.status.reachable() || !feed.isEmpty() && feed.stream()
                .anyMatch(e -> e.text().contains("Permission denied")));
        assertThat(onEdt(() -> host.status.reachable())).as("the server let us in: %s", feed).isTrue();
    }

    private static <T> T onEdt(Callable<T> body) throws Exception {
        FutureTask<T> task = new FutureTask<>(body);
        SwingUtilities.invokeAndWait(task);
        return task.get();
    }

    private static void await(String what, int seconds, Callable<Boolean> done) throws Exception {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
        while (!onEdt(done)) {
            assertThat(System.nanoTime()).as("still waiting: %s", what).isLessThan(until);
            Thread.sleep(100);
        }
    }

    private static final AtomicLong STAMP = new AtomicLong(System.currentTimeMillis());

    /** No two alike, and each later than the one before. */
    private static String stamp() {
        return Long.toString(STAMP.incrementAndGet());
    }

    /** A project whose page says {@code words}, and which is a real image build. */
    private Path project(String name, String words, String... dockerfile) throws Exception {
        Path project = Files.createDirectories(tmp.resolve(name));
        Files.createDirectories(project.resolve("www"));
        Files.writeString(project.resolve("www/index.html"), words);
        Files.writeString(project.resolve(".env"), "NEVER=travels");
        Files.writeString(project.resolve("Dockerfile"), dockerfile.length > 0 ? String.join("\n", dockerfile) + "\n" : """
                FROM busybox:1
                COPY . /app
                EXPOSE 3000
                CMD ["httpd", "-f", "-v", "-p", "3000", "-h", "/app/www"]
                """);
        return project;
    }

    private DeployRun deploy(Path project, DeployPlan plan) throws Exception {
        DeployRun run = onEdt(() -> hub.deploy(host, project.toFile(), plan));
        assertThat(run).as("the deploy was not refused: %s", feed).isNotNull();
        await("the deploy ends", 300, () -> run.finished);
        System.out.println("[live] " + run.steps + " " + run.outcome + "\n  " + String.join("\n  ", onEdt(run::tail)));
        if (run.ok()) {
            await("the Hub has looked again by itself and shows what runs now", 60, () -> hub.topology().nodes().stream()
                    .anyMatch(n -> plan.image().equals(n.facts.get("image"))));
        }
        return run;
    }

    private OpsNode service(String container) throws Exception {
        return onEdt(() -> hub.topology().nodes().stream()
                .filter(n -> n.kind == OpsKind.SERVICE && container.equals(n.facts.get("container"))).findFirst().orElse(null));
    }

    /** The page as somebody outside the server gets it. */
    private static String page() throws Exception {
        return HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://" + System.getProperty("nmox.ssh.live.web") + "/"))
                .timeout(Duration.ofSeconds(10)).build(), HttpResponse.BodyHandlers.ofString()).body();
    }

    /** One line on the server, by the product's own runner; its output. */
    private List<String> remote(String command, byte[] stdin) {
        List<String> lines = Collections.synchronizedList(new ArrayList<>());
        RemoteRunner.Result r = ssh.run(target, command, stdin == null ? null : new ByteArrayInputStream(stdin), lines::add, Duration.ofMinutes(3));
        assertThat(r.ok()).as("%s: %s", command, r.tail()).isTrue();
        return lines;
    }

    @Test
    @Order(1)
    @DisplayName("live: the probe reads a real server's load, memory, disk, docker and mosh, and its key goes to the Hub's own known_hosts")
    void theProbe() throws Exception {
        System.out.println("[live] " + onEdt(() -> host.facts));
        assertThat(onEdt(() -> host.facts)).containsEntry("docker", "yes").containsEntry("mosh-server", "yes").containsEntry("os", "Linux");
        org.nmox.studio.infra.ops.model.Telemetry.Sample sample = onEdt(() -> host.telemetry.latest());
        System.out.println("[live] " + sample);
        assertThat(sample.cpus()).isPositive();
        assertThat(sample.memTotalKb()).isGreaterThan(sample.memUsedKb());
        assertThat(sample.memUsedKb()).isPositive();
        assertThat(sample.diskShare()).isBetween(0.0, 1.0);
        assertThat(onEdt(() -> hub.deployRefusal(host, tmp.toFile()))).as("no Dockerfile here").isNotNull();
        assertThat(Files.readString(tmp.resolve("known hosts"))).contains("ssh-ed25519");
    }

    @Test
    @Order(2)
    @DisplayName("live: a project is built and runs on the server, a second replaces it, and a rollback brings the first back")
    void deployDeployRollback() throws Exception {
        DeployPlan first = new DeployPlan("shop", WEB, 3000, stamp());
        DeployRun one = deploy(project("one", "the first page"), first);
        assertThat(one.ok()).as("%s", one.outcome).isTrue();
        assertThat(one.outcome.httpCode()).isEqualTo("200");
        assertThat(one.steps.values()).containsOnly(DeployRun.StepState.OK);
        assertThat(page()).isEqualTo("the first page");
        assertThat(remote("docker exec nmox-shop ls -a /app", null)).contains("Dockerfile", "www").doesNotContain(".env");

        OpsNode shop = service("nmox-shop");
        assertThat(shop).as("the service is on the Hub").isNotNull();
        assertThat(shop.app).isEqualTo("shop");
        OpsHub.RollbackOffer none = offer(shop);
        assertThat(none.ok()).as("nothing older to go back to").isFalse();

        DeployPlan second = new DeployPlan("shop", WEB, 3000, stamp());
        assertThat(deploy(project("two", "the second page"), second).ok()).isTrue();
        assertThat(page()).isEqualTo("the second page");

        OpsHub.RollbackOffer offer = offer(service("nmox-shop"));
        assertThat(offer.refusal()).isNull();
        assertThat(offer.fromStamp()).isEqualTo(second.stamp());
        assertThat(offer.plan()).as("the first image, on the ports docker reports").isEqualTo(first);
        DeployRun back = onEdt(() -> hub.rollback(host, offer.plan(), offer.fromStamp()));
        await("the rollback ends", 120, () -> back.finished);
        assertThat(back.ok()).as("%s", back.outcome).isTrue();
        assertThat(page()).isEqualTo("the first page");
        assertThat(remote("docker ps --format '{{.Names}} {{.Image}}'", null)).containsExactly("nmox-shop nmox/shop:" + first.stamp());
    }

    @Test
    @Order(3)
    @DisplayName("live: a page that was built on this machine is served, because the Dockerfile names its folder")
    void whatWasBuiltHere() throws Exception {
        Path project = project("built", "not this one", "FROM busybox:1", "ARG PAGES=dist", "COPY ${PAGES}/ /app/", "CMD [\"httpd\", \"-f\", \"-p\", \"3000\", \"-h\", \"/app\"]");
        Files.writeString(project.resolve("package.json"), "{}");
        Files.createDirectories(project.resolve("dist"));
        Files.writeString(project.resolve("dist/index.html"), "built here");
        remote("docker rm -f nmox-shop", null);
        assertThat(deploy(project, new DeployPlan("built", WEB, 3000, stamp())).ok()).isTrue();
        assertThat(page()).isEqualTo("built here");
        remote("docker rm -f nmox-built", null);
        assertThat(deploy(project("one", "the first page"), new DeployPlan("shop", WEB, 3000, stamp())).ok()).isTrue();
    }

    private OpsHub.RollbackOffer offer(OpsNode service) throws Exception {
        OpsHub.RollbackOffer[] got = {null};
        onEdt(() -> {
            hub.rollbackOffer(service, o -> got[0] = o);
            return null;
        });
        await("the server says which images it holds", 60, () -> got[0] != null);
        System.out.println("[live] " + got[0]);
        return got[0];
    }

    @Test
    @Order(4)
    @DisplayName("live: a build that fails stops there with docker's words, and what ran keeps running")
    void aBrokenBuild() throws Exception {
        DeployRun run = deploy(project("broken", "never seen", "FROM busybox:1", "RUN echo about-to-fail && exit 7"),
                new DeployPlan("shop", WEB, 3000, stamp()));
        assertThat(run.ok()).isFalse();
        assertThat(run.outcome.failedAt()).isEqualTo(Deployer.Step.BUILD);
        assertThat(run.outcome.reason()).contains("exit 7").contains("7");
        assertThat(page()).isEqualTo("the first page");
    }

    @Test
    @Order(5)
    @DisplayName("live: an app that ends at once is not called running, and docker's word for it is the reason")
    void aCrashingApp() throws Exception {
        DeployRun run = deploy(project("crash", "never seen", "FROM busybox:1", "CMD [\"sh\", \"-c\", \"exit 3\"]"),
                new DeployPlan("crash", WEB + 1, 3000, stamp()));
        assertThat(run.ok()).isFalse();
        assertThat(run.outcome.failedAt()).isEqualTo(Deployer.Step.VERIFY);
        assertThat(OpsHub.reasonOf(run.outcome)).contains("Restarting");
        remote("docker rm -f nmox-crash", null);
    }

    @Test
    @Order(6)
    @DisplayName("live: the two doors open on a real container: its log is followed, and a shell in it answers")
    void theDoors() throws Exception {
        page(); // a line for the log
        String log = door(ContainerDoors.logs("nmox-shop"), "", "response:200", 20);
        assertThat(log).as("busybox's own word for a page it gave").contains("response:200");
        String shell = door(ContainerDoors.shell("nmox-shop"), "echo in-$((40 + 2)); cat /app/www/index.html; exit\n", "the first page", 20);
        assertThat(shell).contains("in-42").contains("the first page");
    }

    /** What the Terminal tab runs, under a pty of its own (util-linux's {@code script}), until {@code wanted} was printed. */
    private String door(String line, String typed, String wanted, int seconds) throws Exception {
        List<String> argv = target.interactiveSsh(tmp.resolve("known hosts").toString(), line);
        StringBuilder quoted = new StringBuilder();
        for (String arg : argv) {
            quoted.append(quoted.isEmpty() ? "" : " ").append('\'').append(arg.replace("'", "'\\''")).append('\'');
        }
        Path out = Files.createTempFile(tmp, "door", ".txt");
        Process p = new ProcessBuilder("script", "-qefc", quoted.toString(), "/dev/null").redirectErrorStream(true)
                .redirectOutput(out.toFile()).start();
        try {
            p.getOutputStream().write(typed.getBytes(StandardCharsets.UTF_8));
            p.getOutputStream().flush();
            try {
                await(wanted + " in the door", seconds, () -> Files.readString(out).contains(wanted));
            } catch (AssertionError late) {
                throw new AssertionError(late.getMessage() + ", which shows: " + Files.readString(out), late);
            }
            return Files.readString(out);
        } finally {
            p.descendants().forEach(ProcessHandle::destroyForcibly);
            p.destroyForcibly();
        }
    }

    /**
     * The upload leaves out what {@code .dockerignore} names, by a reader
     * of our own. The rule it must keep: the image is the one docker makes
     * from the whole folder. So the same folder is built twice, once from
     * what the Hub sends and once from all of it.
     */
    @Test
    @Order(7)
    @DisplayName("live: the image built from what the Hub sends holds the same files as one built from the whole folder")
    void dockerIgnoreAsDockerReadsIt() throws Exception {
        List<String> differ = new ArrayList<>();
        for (String ignore : List.of(
                "*.log\n**/*.tmp\ndata/**\n**/cache/*/blob\ndocs\n# a comment\n  spaced  \nsub/\n/rooted\nq?.txt\n",
                "*\n", "**/deep\nnot/there\n./dotted\ndata\n", "*.md\n!README.md\n", "[a-c]*.txt\nsrc/dist\n")) {
            Path project = project("ignore", "page", "FROM busybox:1", "COPY . /app", "CMD [\"true\"]");
            Files.delete(project.resolve(".env")); // held back whatever the file says, so it would be a difference by design
            Files.writeString(project.resolve(".dockerignore"), ignore);
            for (String file : List.of("a.log", "src/a.log", "x.tmp", "a/b/c/x.tmp", "data/big.bin", "data/a/b/big.bin", "cache/y/blob",
                    "x/cache/y/blob", "x/cache/y/z/blob", "docs/index.md", "docs2/index.md", "spaced", "sub/one", "other/sub/one", "rooted",
                    "other/rooted", "q1.txt", "q12.txt", "deep/x", "a/deep/x", "dotted", "README.md", "CHANGES.md", "src/NOTES.md",
                    "a1.txt", "d1.txt", "src/build/index.js", "src/dist/app.js")) {
                Path at = project.resolve(file);
                Files.createDirectories(at.getParent());
                Files.writeString(at, file);
            }
            ProjectBundle.Manifest sent = ProjectBundle.plan(project);
            java.io.ByteArrayOutputStream ours = new java.io.ByteArrayOutputStream();
            ProjectBundle.write(project, sent, ours);
            List<String> everything;
            try (var walk = Files.walk(project)) {
                everything = walk.filter(Files::isRegularFile).map(p -> project.relativize(p).toString()).sorted().toList();
            }
            java.io.ByteArrayOutputStream whole = new java.io.ByteArrayOutputStream();
            ProjectBundle.write(project, new ProjectBundle.Manifest(everything, 0, List.of(), null), whole);
            TreeSet<String> fromOurs = image("ours", ours.toByteArray());
            TreeSet<String> fromAll = image("all", whole.toByteArray());
            System.out.println("[live] .dockerignore " + ignore.replace("\n", " | ") + ": " + everything.size() + " files, " + sent.files().size()
                    + " sent, " + fromAll.size() + " in the image");
            TreeSet<String> missing = new TreeSet<>(fromAll);
            missing.removeAll(fromOurs);
            TreeSet<String> extra = new TreeSet<>(fromOurs);
            extra.removeAll(fromAll);
            if (!missing.isEmpty() || !extra.isEmpty()) {
                differ.add(ignore.replace("\n", " | ") + "\n   docker keeps, the Hub did not send: " + missing + "\n   the other way about: " + extra);
            }
        }
        assertThat(differ).as(String.join("\n", differ)).isEmpty();
    }

    /** Builds a folder on the server and lists the files under /app in the image. */
    private TreeSet<String> image(String tag, byte[] tarGz) {
        String dir = "/srv/nmox-live/" + tag;
        remote("set -e; rm -rf " + dir + "; mkdir -p " + dir + "; tar xzf - -C " + dir, tarGz);
        remote("docker build -q -t live/" + tag + " " + dir, null);
        return new TreeSet<>(remote("docker run --rm live/" + tag + " sh -c 'cd /app 2>/dev/null && find . -type f'", null));
    }
}
