package org.nmox.studio.rack.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.rack.devices.SshDevice;

/**
 * What a device does with the answers that are neither yes nor a question
 * (3.17.0). {@code StartDecisionTest} holds the decision itself; a device
 * that read "git did not say" as "go ahead" would have started its tool
 * with every one of those tests green.
 */
class DeviceHearsTheDecisionTest {

    @TempDir
    Path tmp;

    private String homeBefore;
    private Path home;
    private final List<File> asked = new CopyOnWriteArrayList<>();

    /** SSH: the one type that may start in an own folder unasked, so nothing here is refused for its type. */
    private final class Ssh extends SshDevice {

        @Override
        protected boolean askTrust(File folder) {
            asked.add(folder);
            return true;
        }

        String answer(Path folder) {
            return refusal(folder.toFile());
        }
    }

    @BeforeEach
    void aHomeOfOurOwnAndNobodyTrusted() throws Exception {
        homeBefore = System.getProperty("user.home");
        home = Files.createDirectories(tmp.resolve("above/home"));
        System.setProperty("user.home", home.toString());
        WorkspaceTrust.clearForTest();
    }

    @AfterEach
    void restore() {
        GitWhere.resetAsk();
        WorkspaceTrust.clearForTest();
        System.setProperty("user.home", homeBefore);
    }

    @Test
    @DisplayName("git was silent, or its answer could not be read: the device refuses in words, and asks nothing a yes would not change")
    void gitDidNotSay() throws Exception {
        Path repo = GitFixtures.repository(home.resolve("code/mine"));
        WorkspaceTrust.trust(repo.toFile());
        Ssh device = new Ssh();
        assertThat(device.answer(repo)).as("with git answering, it starts").isNull();

        for (GitWhere.Kind kind : List.of(GitWhere.Kind.SILENT, GitWhere.Kind.UNREADABLE)) {
            GitWhere.ask = (real, ceiling) -> GitWhere.Answer.of(kind);
            assertThat(device.answer(repo)).as(kind.name()).isEqualTo("GIT DID NOT SAY WHERE THIS FOLDER\u2019S "
                    + "REPOSITORY IS \u2014 NOTHING IS STARTED, PRESS AGAIN");
        }
        assertThat(asked).isEmpty();
    }

    @Test
    @DisplayName("asked on the event thread while git is slow: the device refuses and says to press again")
    void notReadyYet() throws Exception {
        Path repo = GitFixtures.repository(home.resolve("code/mine"));
        WorkspaceTrust.trust(repo.toFile());
        Ssh device = new Ssh();
        CountDownLatch release = new CountDownLatch(1);
        GitWhere.ask = (real, ceiling) -> {
            try {
                release.await(30, TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            return GitWhere.Answer.of(GitWhere.Kind.NONE);
        };
        String[] said = new String[1];
        try {
            SwingUtilities.invokeAndWait(() -> said[0] = device.answer(repo));
        } finally {
            release.countDown();
        }
        assertThat(said[0]).isEqualTo("STILL CHECKING THIS FOLDER \u2014 PRESS AGAIN");
        assertThat(asked).isEmpty();
    }

    @Test
    @DisplayName("SSH may start in the home folder and the default workspace, and not in a folder above home")
    void aboveHomeIsNobodysOwnFolder() throws Exception {
        Path workspace = Files.createDirectories(home.resolve("NMOX"));
        Ssh device = new Ssh();

        assertThat(device.answer(home)).isNull();
        assertThat(device.answer(workspace)).isNull();
        assertThat(device.answer(home.getParent())).isEqualTo("NOTHING IS STARTED IN THIS FOLDER \u2014 OPEN A PROJECT: "
                + "FILE \u25b8 NEW PROJECT\u2026 OR FILE \u25b8 OPEN FOLDER\u2026");
        assertThat(asked).isEmpty();
    }
}
