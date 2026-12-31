package org.nmox.studio.rack.service;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.core.process.ProcessSupport;
import org.nmox.studio.core.process.ProcessSupport.BoundedResult;
import org.openide.DialogDescriptor;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.util.Lookup;
import org.openide.util.lookup.Lookups;
import org.openide.util.lookup.ProxyLookup;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A checkout that fails takes back what it staged itself, and never what the
 * person did while "Check out?" was up or gh was at work. Until 3.24.13 the
 * tree was read before the question only, and {@code git reset --hard}
 * followed a failure.
 */
class GitCheckoutKeepsWorkTest {

    @TempDir Path tmp;
    private String homeBefore;
    private Path shop;
    private final GitChip chip = new GitChip();
    private final List<String> ran = new ArrayList<>();
    private final List<String> said = new java.util.concurrent.CopyOnWriteArrayList<>();

    /** Something the person or gh does in the repository. */
    private interface Act {
        void in(Path repository) throws Exception;
    }

    private Act underTheQuestion = repository -> { };
    /** gh's attempt, which fails after it. */
    private Act attempt = repository -> { };

    @BeforeEach
    void repo() throws Exception {
        homeBefore = System.getProperty("user.home");
        Path home = Files.createDirectory(tmp.toRealPath().resolve("home"));
        System.setProperty("user.home", home.toString());
        WorkspaceTrust.clearForTest();
        shop = GitFixtures.repository(home.resolve("shop"));
        GitFixtures.git(shop, "config", "user.email", "a@b");
        GitFixtures.git(shop, "config", "user.name", "a");
        GitFixtures.git(shop, "config", "commit.gpgsign", "false");
        // the product's git goes by the system's settings, the fixture's by none: on Windows they
        // would disagree on what a line end is, and so on whether a file has changed
        GitFixtures.git(shop, "config", "core.autocrlf", "false");
        GitFixtures.git(shop, "branch", "-M", "main");
        Files.writeString(shop.resolve("till.txt"), "one\n");
        Files.writeString(shop.resolve("other.txt"), "one\n");
        GitFixtures.git(shop, "add", "-A");
        GitFixtures.git(shop, "commit", "-qm", "till");
        GitFixtures.git(shop, "switch", "-qc", "till");
        Files.writeString(shop.resolve("till.txt"), "two\n");
        Files.writeString(shop.resolve("new.txt"), "two\n");
        GitFixtures.git(shop, "add", "-A");
        GitFixtures.git(shop, "commit", "-qm", "pull request");
        GitFixtures.git(shop, "switch", "-q", "main");
        WorkspaceTrust.trust(shop.toFile());
        chip.aim(shop.toFile());
        assertThat(chip.mayRunProcess()).isTrue();
        SpokenRefusal.heard = said::add;
    }

    @AfterEach
    void back() throws Exception {
        SpokenRefusal.resetHeard();
        GitFixtures.over(tmp);
        WorkspaceTrust.clearForTest();
        System.setProperty("user.home", homeBefore);
    }

    /** What gh leaves behind when it fails late (a shallow clone): fetched, staged, and still on the old branch. */
    private static void fetchedAndStaged(Path repository) throws Exception {
        GitFixtures.git(repository, "fetch", "-q", ".", "till");
        GitFixtures.git(repository, "read-tree", "-m", "-u", "HEAD", "till");
    }

    private BoundedResult play(List<String> argv, File folder, Duration limit) throws IOException {
        ran.add(String.join(" ", argv));
        if (!argv.get(0).equals("gh")) {
            return ProcessSupport.runTrusted(argv, folder, limit);
        }
        if (argv.get(2).equals("list")) {
            return new BoundedResult(0, "[{\"number\":7,\"title\":\"t\",\"author\":{\"login\":\"ada\"},"
                    + "\"headRefName\":\"till\",\"url\":\"https://example.com/7\"}]", "", false, false);
        }
        act(attempt);
        return new BoundedResult(1, "", "cannot set up tracking information", false, false);
    }

    private void act(Act act) {
        try {
            act.in(shop);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private void checkOut() throws Exception {
        int[] asked = {0};
        DialogDisplayer dialogs = new DialogDisplayer() {
            @Override
            public Object notify(NotifyDescriptor question) {
                if (++asked[0] == 1) {
                    return question.getOptions()[2];
                }
                act(underTheQuestion);
                return NotifyDescriptor.YES_OPTION;
            }

            @Override
            public java.awt.Dialog createDialog(DialogDescriptor descriptor) {
                throw new UnsupportedOperationException();
            }
        };
        GitPullRequests pulls = new GitPullRequests(chip, Runnable::run, Runnable::run, this::play, () -> { }, () -> { });
        SwingUtilities.invokeAndWait(() -> Lookups.executeWith(
                new ProxyLookup(Lookups.fixed(dialogs), Lookup.getDefault()), pulls::show));
        SwingUtilities.invokeAndWait(() -> { });
        assertThat(asked[0]).as("both questions were asked").isEqualTo(2);
    }

    private String status() throws Exception {
        return GitFixtures.git(shop, "status", "--porcelain");
    }

    @Test
    @DisplayName("a file is changed under \u201cCheck out?\u201d: the Yes starts no checkout, says why, and the change is there")
    void whatWasTypedUnderTheQuestionStopsTheCheckout() throws Exception {
        underTheQuestion = repository -> Files.writeString(repository.resolve("till.txt"), "an hour of work\n");
        attempt = GitCheckoutKeepsWorkTest::fetchedAndStaged;

        checkOut();

        assertThat(Files.readString(shop.resolve("till.txt"))).isEqualTo("an hour of work\n");
        assertThat(ran).noneMatch(run -> run.startsWith("gh pr checkout"));
        assertThat(said).anyMatch(text -> text.contains("1 uncommitted change"));
    }

    @Test
    @DisplayName("a checkout that fails after it staged the pull request leaves the tree as it was")
    void theAttemptsOwnLeftoversGo() throws Exception {
        attempt = GitCheckoutKeepsWorkTest::fetchedAndStaged;

        checkOut();

        assertThat(status()).isEmpty();
        assertThat(Files.readString(shop.resolve("till.txt"))).isEqualTo("one\n");
        assertThat(shop.resolve("new.txt")).doesNotExist();
        assertThat(said).anyMatch(text -> text.contains(Bundle.GitStatusLine_leftoversReset()));
    }

    @Test
    @DisplayName("a file changed while gh was at work is kept when the attempt's leftovers go")
    void aChangeMadeDuringTheAttemptIsKept() throws Exception {
        attempt = repository -> {
            fetchedAndStaged(repository);
            Files.writeString(repository.resolve("other.txt"), "an hour of work\n");
        };

        checkOut();

        assertThat(Files.readString(shop.resolve("other.txt"))).isEqualTo("an hour of work\n");
        assertThat(status()).isEqualTo(" M other.txt\n");
    }

    @Test
    @DisplayName("a file both staged by the attempt and changed since is kept, and the staged changes are said to be left")
    void aChangeOverALeftoverIsKept() throws Exception {
        attempt = repository -> {
            fetchedAndStaged(repository);
            Files.writeString(repository.resolve("till.txt"), "an hour of work\n");
        };

        checkOut();

        assertThat(Files.readString(shop.resolve("till.txt"))).isEqualTo("an hour of work\n");
        assertThat(said).anyMatch(text -> text.contains(Bundle.GitStatusLine_leftoversStaged()));
    }

    @Test
    @DisplayName("what the person staged while gh was at work stays staged, and nothing is reset")
    void whatThePersonStagedIsKept() throws Exception {
        attempt = repository -> {
            GitFixtures.git(repository, "fetch", "-q", ".", "till");
            Files.writeString(repository.resolve("other.txt"), "an hour of work\n");
            GitFixtures.git(repository, "add", "other.txt");
        };

        checkOut();

        assertThat(status()).isEqualTo("M  other.txt\n");
        assertThat(ran).noneMatch(run -> run.contains(" reset "));
        assertThat(said).anyMatch(text -> text.contains(Bundle.GitStatusLine_leftoversStaged()));
    }
}
