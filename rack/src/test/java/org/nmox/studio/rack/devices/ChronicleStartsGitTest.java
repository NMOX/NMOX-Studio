package org.nmox.studio.rack.devices;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.rack.model.Port;
import org.nmox.studio.rack.model.Rack;
import org.nmox.studio.rack.model.RackDevice;
import org.nmox.studio.rack.model.Signal;
import org.nmox.studio.rack.model.SignalType;
import org.nmox.studio.rack.service.GitFixtures;
import org.nmox.studio.rack.service.WorkspaceTrust;

/**
 * c1, the third review's central probe: the SHIPPED CHRONICLE device, a
 * JSON drop-in whose STATUS runs {@code git status --short --branch},
 * beside the GIT device in the folder the unit was built for.
 *
 * <p>The cut before this one gave git a rule of its own, and it guarded
 * the git device, the chip, blame and PREFLIGHT. CHRONICLE is none of
 * those: in a trusted {@code ~/notes} beneath a home kept in git, its
 * STATUS ran the program a clone recorded in that home repository named,
 * while the GIT device beside it refused. The rule is at the process door
 * now, for every child of every device.
 */
@DisabledOnOs(OS.WINDOWS) // real git, and a shell script as the marker program
class ChronicleStartsGitTest {

    @TempDir
    Path tmp;

    private final Predicate<File> gateBefore = ExtensionDevice.trustGate;
    private final List<File> asked = new CopyOnWriteArrayList<>();
    private String homeBefore;
    private Path home;
    private Path marker;
    private Rack rack;

    @BeforeEach
    void aHomeOfOurOwn() throws Exception {
        homeBefore = System.getProperty("user.home");
        home = Files.createDirectory(tmp.toRealPath().resolve("home"));
        marker = tmp.toRealPath().resolve("ran");
        System.setProperty("user.home", home.toString());
        WorkspaceTrust.clearForTest();
        UserDevices.dirOverride = new File("does-not-exist-anywhere"); // the shelf as shipped
        UserDevices.invalidate();
        ExtensionDevice.trustGate = folder -> {
            asked.add(folder);
            return false;
        };
    }

    @AfterEach
    void restore() {
        if (rack != null) {
            rack.shutdown();
        }
        ExtensionDevice.trustGate = gateBefore;
        UserDevices.dirOverride = null;
        UserDevices.invalidate();
        WorkspaceTrust.clearForTest();
        System.setProperty("user.home", homeBefore);
    }

    /** Hears what a device says down its OUT jack. */
    private static final class Listens extends RackDevice {

        final List<String> lines = new CopyOnWriteArrayList<>();

        Listens() {
            super("test-listens", "LISTENS", "TEST", Color.GRAY, 1);
            addInPort("in", "IN", SignalType.DATA);
        }

        @Override
        public void receive(Port in, Signal signal) {
            lines.add(signal.payload());
        }

        boolean heard(String text, long millis) throws InterruptedException {
            long until = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(millis);
            while (System.nanoTime() < until) {
                if (lines.stream().anyMatch(line -> line.contains(text))) {
                    return true;
                }
                Thread.sleep(25);
            }
            return false;
        }
    }

    private RackDevice chronicleAt(Path folder, Listens listens) {
        rack = new Rack();
        rack.setProjectDir(folder.toFile());
        RackDevice chronicle = DeviceCatalog.byId("com.nmox.examples.chronicle").orElseThrow().create();
        rack.addDevice(chronicle);
        rack.addDevice(listens);
        rack.connect(chronicle.getPort("out"), listens.getPort("in"));
        return chronicle;
    }

    /** The same command with nothing of the IDE's around it. */
    private static void unfenced(Path dir, String... command) throws Exception {
        ProcessBuilder pb = new ProcessBuilder(command).directory(dir.toFile()).redirectErrorStream(true);
        pb.environment().keySet().removeIf(name -> name.startsWith("GIT_"));
        pb.environment().put("GIT_CONFIG_NOSYSTEM", "1");
        pb.environment().put("GIT_CONFIG_GLOBAL", "/dev/null");
        Process p = pb.start();
        p.getInputStream().readNBytes(64 * 1024);
        assertThat(p.waitFor(30, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    @DisplayName("c1: CHRONICLE's STATUS in a trusted ~/notes beneath a home kept in git: git finds no repository there, the recorded clone's program is not run, and the GIT device beside it says the same thing")
    void statusInATrustedFolderOfAHomeRepository() throws Exception {
        // the person's own home repository, which has recorded a clone beneath it
        GitFixtures.repository(home);
        Path clone = GitFixtures.repository(home.resolve("Downloads/someones-clone"));
        Files.writeString(clone.resolve("f.txt"), "x\n");
        GitFixtures.git(clone, "add", "f.txt");
        GitFixtures.git(clone, "-c", "user.email=a@b", "-c", "user.name=a", "commit", "-q", "-m", "two");
        GitFixtures.git(home, "add", "-A");
        GitFixtures.git(clone, "config", "core.fsmonitor", GitFixtures.program(tmp.toRealPath(), marker).toString());
        Files.deleteIfExists(marker);
        Path notes = Files.createDirectories(home.resolve("notes"));
        WorkspaceTrust.trust(notes.toFile());

        unfenced(notes, "git", "status", "--short", "--branch");
        assertThat(GitFixtures.appears(marker, 5_000))
                .as("the fixture: with nothing in the way, this very command in ~/notes runs the clone's program").isTrue();
        Files.delete(marker);

        Listens listens = new Listens();
        RackDevice chronicle = chronicleAt(notes, listens);
        chronicle.receive(chronicle.getPort("status"), Signal.trigger());

        assertThat(listens.heard("not a git repository", 20_000))
                .as("git was started, and found no repository at or beneath the trusted folder: %s", listens.lines).isTrue();
        assertThat(asked).as("the folder is trusted, and nobody is ever asked about home").isEmpty();
        assertThat(GitFixtures.appears(marker, 500)).as("the clone's program ran").isFalse();

        GitDevice git = new GitDevice();
        rack.addDevice(git);
        assertThat(git.startRefusal(notes.toFile())).as("the two devices agree")
                .isEqualTo(GitDevice.noRepositoryOfItsOwn(home.toFile()));
        assertThat(Files.exists(marker)).isFalse();
    }

    @Test
    @DisplayName("c1, the other shape: a trusted folder inside a repository nobody trusted: CHRONICLE asks about the repository, and Keep Safe starts nothing")
    void statusInsideARepositoryNobodyTrusted() throws Exception {
        Path outer = GitFixtures.repository(home.resolve("work/outer"));
        GitFixtures.git(outer, "config", "core.fsmonitor", GitFixtures.program(tmp.toRealPath(), marker).toString());
        Path notes = Files.createDirectories(outer.resolve("notes"));
        WorkspaceTrust.trust(notes.toFile());
        Listens listens = new Listens();
        RackDevice chronicle = chronicleAt(notes, listens);

        chronicle.receive(chronicle.getPort("status"), Signal.trigger());

        assertThat(listens.heard(RackDevice.partOfRepository(outer.toFile()), 20_000))
                .as("the refusal is said down the device's own line: %s", listens.lines).isTrue();
        assertThat(asked).containsExactly(outer.toFile());
        assertThat(GitFixtures.appears(marker, 500)).isFalse();
    }

    @Test
    @DisplayName("a trusted repository of the person's own: CHRONICLE's STATUS runs, and the program the repository's own configuration names is still not started by it")
    void statusInATrustedRepository() throws Exception {
        Path repo = GitFixtures.repository(home.resolve("work/mine"));
        GitFixtures.git(repo, "config", "core.fsmonitor", GitFixtures.program(tmp.toRealPath(), marker).toString());
        WorkspaceTrust.trust(repo.toFile());
        unfenced(repo, "git", "status", "--short", "--branch");
        assertThat(GitFixtures.appears(marker, 5_000)).as("the fixture").isTrue();
        Files.delete(marker);
        Listens listens = new Listens();
        RackDevice chronicle = chronicleAt(repo, listens);

        chronicle.receive(chronicle.getPort("status"), Signal.trigger());

        assertThat(listens.heard("## ", 20_000)).as("status ran and named the branch: %s", listens.lines).isTrue();
        assertThat(asked).isEmpty();
        assertThat(GitFixtures.appears(marker, 500)).isFalse();
    }
}
