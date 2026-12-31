package org.nmox.studio.rack.devices;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.rack.model.Rack;
import org.nmox.studio.rack.service.GitFixtures;
import org.nmox.studio.rack.service.WorkspaceTrust;
import org.openide.DialogDescriptor;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.util.Lookup;
import org.openide.util.lookup.Lookups;
import org.openide.util.lookup.ProxyLookup;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * COMMIT stages and commits in one project: the one it was pressed in. The
 * message is asked for first, and the project can change under the question.
 * The rack goes with its project, so the answer is then dropped, and that is
 * said. Until 3.24.13 {@code git commit} went to the folder open by then, or
 * nowhere in silence.
 */
class GitCommitStaysInItsProjectTest {

    @TempDir Path tmp;
    private String homeBefore;
    private Path pressedIn;
    private Path openedMeanwhile;
    private Rack rack;
    private final List<String> refusals = new java.util.concurrent.CopyOnWriteArrayList<>();

    @BeforeEach
    void twoTrustedRepositories() throws Exception {
        homeBefore = System.getProperty("user.home");
        Path home = Files.createDirectory(tmp.toRealPath().resolve("home"));
        System.setProperty("user.home", home.toString());
        WorkspaceTrust.clearForTest();
        pressedIn = withAChange(home.resolve("shop"));
        openedMeanwhile = withAChange(home.resolve("blog"));
        org.nmox.studio.rack.service.Heard.into(refusals);
    }

    @AfterEach
    void asItWas() throws Exception {
        org.nmox.studio.rack.service.Heard.stop();
        if (rack != null) {
            rack.shutdown();
        }
        GitDevice.resetCommitMessage();
        GitFixtures.over(tmp);
        WorkspaceTrust.clearForTest();
        System.setProperty("user.home", homeBefore);
    }

    /** One commit, one staged file, a name to commit under and no signing key of this machine's. */
    private static Path withAChange(Path dir) throws Exception {
        GitFixtures.repository(dir);
        GitFixtures.git(dir, "config", "user.email", "a@b");
        GitFixtures.git(dir, "config", "user.name", "a");
        GitFixtures.git(dir, "config", "commit.gpgsign", "false");
        Files.writeString(dir.resolve("work.txt"), "work");
        GitFixtures.git(dir, "add", "-A");
        WorkspaceTrust.trust(dir.toFile());
        return dir;
    }

    private static String subjects(Path repo) throws Exception {
        return GitFixtures.git(repo, "log", "--format=%s");
    }

    /** COMMIT in the shop; the blog is opened while the message is typed. */
    private void commitAcrossAChange(Rack in) throws Exception {
        rack = in;
        rack.setProjectDir(pressedIn.toFile());
        GitDevice git = new GitDevice();
        rack.addDevice(git);
        GitDevice.commitMessage = folder -> {
            rack.setProjectDir(openedMeanwhile.toFile());
            return "typed for shop";
        };
        git.commitPressed();
        assertThat(said()).contains("nothing was committed in shop, because another project was opened")
                .doesNotContain("staged");
        assertThat(subjects(openedMeanwhile)).as("the repository nobody pressed COMMIT in").isEqualTo("one\n");
        assertThat(subjects(pressedIn)).isEqualTo("one\n");
    }

    private String said() {
        return String.join("\n", refusals);
    }

    @Test
    @DisplayName("the project changes while the message is typed: the product's rack has gone, nothing is committed anywhere, and that is said")
    void inTheProductsRackItIsSaid() throws Exception {
        commitAcrossAChange(new org.nmox.studio.rack.service.RackService().getRack());
    }

    @Test
    @DisplayName("the same over a rack that stays: git never runs with the other project's variables")
    void overARackThatStaysItIsTheSame() throws Exception {
        Files.writeString(openedMeanwhile.resolve(".env"), "GIT_DIR=" + openedMeanwhile.resolve(".git") + "\n");
        commitAcrossAChange(new Rack());
    }

    @Test
    @DisplayName("nobody changes the project: the commit is made, in the product's rack")
    void withNoChangeItIsCommitted() throws Exception {
        rack = new org.nmox.studio.rack.service.RackService().getRack();
        rack.setProjectDir(pressedIn.toFile());
        GitDevice git = new GitDevice();
        rack.addDevice(git);
        GitDevice.commitMessage = folder -> "typed for shop";

        git.commitPressed();

        until("the commit is made", () -> subjects(pressedIn).contains("typed for shop"));
        assertThat(GitFixtures.git(pressedIn, "status", "--porcelain")).as("nothing is left staged").isEmpty();
        assertThat(refusals).isEmpty();
    }

    @Test
    @DisplayName("the project changes between staging and committing: what is staged is said to be")
    void betweenTheTwoStepsItIsSaidToBeStaged() throws Exception {
        // git's own filter holds the staging of slow.txt until the project has changed
        Path gate = Files.createDirectory(tmp.toRealPath().resolve("gate"));
        String at = gate.toString().replace('\\', '/');
        GitFixtures.git(pressedIn, "config", "filter.slow.clean", "touch '" + at + "/reached'; n=0; "
                + "while [ ! -f '" + at + "/go' ] && [ $n -lt 300 ]; do sleep 0.1; n=$((n+1)); done; cat");
        Files.writeString(pressedIn.resolve(".gitattributes"), "slow.txt filter=slow\n");
        Files.writeString(pressedIn.resolve("slow.txt"), "slow");
        rack = new Rack();
        rack.setProjectDir(pressedIn.toFile());
        GitDevice git = new GitDevice();
        rack.addDevice(git);
        GitDevice.commitMessage = folder -> "typed for shop";

        git.commitPressed();
        until("git is staging", () -> Files.exists(gate.resolve("reached")));
        rack.setProjectDir(openedMeanwhile.toFile());
        Files.createFile(gate.resolve("go"));

        until("it is said", () -> !refusals.isEmpty());
        assertThat(said()).contains("nothing was committed in shop").contains("The changes are staged.");
        assertThat(subjects(pressedIn)).isEqualTo("one\n");
        assertThat(subjects(openedMeanwhile)).isEqualTo("one\n");
    }

    private static void until(String what, java.util.concurrent.Callable<Boolean> done) throws Exception {
        long until = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(30);
        while (!done.call()) {
            assertThat(System.nanoTime()).as(what).isLessThan(until);
            Thread.onSpinWait();
        }
    }

    @Test
    @DisplayName("the question for the message names the folder the commit will be made in")
    void theQuestionNamesTheFolder() throws Exception {
        List<String> shown = new ArrayList<>();
        DialogDisplayer dialogs = new DialogDisplayer() {
            @Override
            public Object notify(NotifyDescriptor question) {
                shown.add(question.getTitle());
                return NotifyDescriptor.CANCEL_OPTION;
            }

            @Override
            public java.awt.Dialog createDialog(DialogDescriptor descriptor) {
                throw new UnsupportedOperationException();
            }
        };

        SwingUtilities.invokeAndWait(() -> Lookups.executeWith(
                new ProxyLookup(Lookups.fixed(dialogs), Lookup.getDefault()),
                () -> assertThat(GitDevice.commitMessage.apply(pressedIn.toFile())).as("cancelled").isNull()));

        assertThat(shown).containsExactly("Commit \u2014 shop");
    }
}
