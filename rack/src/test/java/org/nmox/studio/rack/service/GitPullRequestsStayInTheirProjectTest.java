package org.nmox.studio.rack.service;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.core.process.ProcessSupport;
import org.nmox.studio.core.process.ProcessSupport.BoundedResult;
import org.nmox.studio.core.process.StartedIn;
import org.openide.DialogDescriptor;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.util.Lookup;
import org.openide.util.lookup.Lookups;
import org.openide.util.lookup.ProxyLookup;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A pull request chosen in one project's list is that project's, whatever is
 * open by the time the list is answered. Until 3.24.13 the folder was read
 * again after the list, and no dialog said which it was: number 7 of the
 * shop was checked out in the blog.
 *
 * <p>Two real repositories and the real git; only {@code gh} is played, and
 * its checkout is a real {@code git switch} in the folder it is started in.
 * The lane and the event thread are the test's own turn, so nothing waits.
 */
class GitPullRequestsStayInTheirProjectTest {

    private static final int REVIEW_THREADS = 1;
    private static final int CHECKOUT = 2;

    @TempDir Path tmp;
    private String homeBefore;
    private File shop;
    private File blog;
    private final GitChip chip = new GitChip();
    /** Every program that was started: its folder's name and its words. */
    private final List<String> started = new ArrayList<>();
    /** What each dialog showed: its title, and its text where that is one. */
    private final List<String> shown = new ArrayList<>();
    /** What was refused, as it was said: a plain status text would be hidden behind the sentences about trust. */
    private final List<String> refusals = new CopyOnWriteArrayList<>();

    @BeforeEach
    void twoTrustedRepositories() throws Exception {
        homeBefore = System.getProperty("user.home");
        Path home = Files.createDirectory(tmp.toRealPath().resolve("home"));
        System.setProperty("user.home", home.toString());
        WorkspaceTrust.clearForTest();
        shop = trusted(home.resolve("shop"));
        blog = trusted(home.resolve("blog"));
        chip.aim(shop);
        assertThat(chip.mayRunProcess()).as("the fixture: a trusted repository").isTrue();
        SpokenRefusal.heard = refusals::add;
    }

    @AfterEach
    void asItWas() throws Exception {
        SpokenRefusal.resetHeard();
        GitFixtures.over(tmp);
        WorkspaceTrust.clearForTest();
        System.setProperty("user.home", homeBefore);
    }

    private static File trusted(Path dir) throws Exception {
        GitFixtures.repository(dir);
        GitFixtures.git(dir, "branch", "-M", "main");
        WorkspaceTrust.trust(dir.toFile());
        return dir.toFile();
    }

    private BoundedResult play(List<String> argv, File folder, Duration limit) throws IOException {
        started.add(folder.getName() + ": " + String.join(" ", argv.subList(0, Math.min(3, argv.size()))));
        if (!argv.get(0).equals("gh")) {
            return ProcessSupport.runTrusted(argv, folder, limit);
        }
        return switch (argv.get(1) + " " + argv.get(2)) {
            case "pr list" -> new BoundedResult(0, "[{\"number\":7,\"title\":\"Fix the till\",\"author\":{\"login\":\"ada\"},"
                    + "\"headRefName\":\"till\",\"url\":\"https://example.com/7\"}]", "", false, false);
            case "pr checkout" -> ProcessSupport.runTrusted(List.of("git", "switch", "-c", "till"), folder, limit);
            default -> new BoundedResult(0, "[]", "", false, false);
        };
    }

    /** Asks for the list; {@code option} answers it, and Yes whatever comes after. {@code meanwhile} runs under dialog {@code at}. */
    private void show(int option, int at, Runnable meanwhile) throws Exception {
        DialogDisplayer dialogs = new DialogDisplayer() {
            @Override
            public Object notify(NotifyDescriptor question) {
                shown.add(question.getTitle() + (question.getMessage() instanceof String text ? "\n" + text : ""));
                if (shown.size() == at) {
                    meanwhile.run();
                }
                return shown.size() == 1 ? question.getOptions()[option] : NotifyDescriptor.YES_OPTION;
            }

            @Override
            public java.awt.Dialog createDialog(DialogDescriptor descriptor) {
                throw new UnsupportedOperationException();
            }
        };
        GitPullRequests pulls = new GitPullRequests(chip, Runnable::run, Runnable::run, this::play,
                () -> started.add("said why not"), () -> { });
        SwingUtilities.invokeAndWait(() -> Lookups.executeWith(
                new ProxyLookup(Lookups.fixed(dialogs), Lookup.getDefault()), pulls::show));
    }

    private static String branch(File repo) throws Exception {
        return GitFixtures.git(repo.toPath(), "branch", "--show-current").strip();
    }

    @Test
    @DisplayName("the project changes under the list: Checkout moves the branch of the project the list is of, and the other stays on its own")
    void theListIsAnsweredForItsOwnProject() throws Exception {
        show(CHECKOUT, 1, () -> chip.aim(blog));

        assertThat(branch(blog)).as("the repository whose list nobody saw").isEqualTo("main");
        assertThat(branch(shop)).isEqualTo("till");
        assertThat(started).as("every program ran in the shop").isNotEmpty().allMatch(run -> run.startsWith("shop: "));
    }

    @Test
    @DisplayName("the project changes under \u201cCheck out?\u201d: the yes is for the project the question named")
    void theQuestionIsAnsweredForItsOwnProject() throws Exception {
        show(CHECKOUT, 2, () -> chip.aim(blog));

        assertThat(branch(blog)).isEqualTo("main");
        assertThat(branch(shop)).isEqualTo("till");
    }

    @Test
    @DisplayName("the project changes under the list: the review threads read are of the project the list is of")
    void theThreadsAreOfTheirOwnProject() throws Exception {
        show(REVIEW_THREADS, 1, () -> chip.aim(blog));

        assertThat(started).containsExactly("shop: gh pr list", "shop: gh api repos/{owner}/{repo}/pulls/7/comments");
    }

    @Test
    @DisplayName("the list and the question name the folder they are about")
    void theDialogsNameTheFolder() throws Exception {
        show(CHECKOUT, 0, () -> { });

        assertThat(shown).hasSize(2);
        assertThat(shown.get(0)).as("the list").contains("shop");
        assertThat(shown.get(1)).as("the question").contains("#7").contains("shop");
    }

    @Test
    @DisplayName("trust is taken back under \u201cCheck out?\u201d: nothing is checked out, and the reason is said instead of \u201cgh not found\u201d")
    void aYesAfterTrustWasTakenBackStartsNothing() throws Exception {
        show(CHECKOUT, 2, () -> TrustWithdrawal.withdrawNow(List.of(shop)));

        assertThat(branch(shop)).isEqualTo("main");
        String reason = StartedIn.refusal(shop);
        assertThat(reason).as("the fixture: trust was taken back").isNotBlank();
        assertThat(refusals).contains(reason);
    }

    @Test
    @DisplayName("trust is taken back under the list: not even git status is started for the number chosen")
    void aNumberChosenAfterTrustWasTakenBackStartsNothing() throws Exception {
        show(CHECKOUT, 1, () -> {
            TrustWithdrawal.withdrawNow(List.of(shop));
            chip.aim(blog);
        });

        assertThat(started).containsExactly("shop: gh pr list");
        assertThat(shown).as("and nothing more is asked").hasSize(1);
        assertThat(refusals).as("and it says why").isNotEmpty();
    }

    @Test
    @DisplayName("a checkout that ended names the project it was made in: another one's name stands on the status line by then")
    void theCheckoutNamesItsProject() throws Exception {
        show(CHECKOUT, 2, () -> chip.aim(blog));

        assertThat(refusals).as("said so that it is seen").containsExactly(Bundle.GitStatusLine_checkedOutIn("7", "till", "shop"));
    }

    @Test
    @DisplayName("the folder is deleted under the list: that is said, and not that gh is missing")
    void aFolderThatIsGoneIsNotAMissingProgram() throws Exception {
        show(REVIEW_THREADS, 1, () -> gone(shop));

        assertThat(refusals).containsExactly(Bundle.GitStatusLine_folderGone("shop"));
    }

    @Test
    @DisplayName("the folder is deleted under \u201cCheck out?\u201d: that is said, and not that git is missing")
    void aFolderThatIsGoneUnderTheQuestion() throws Exception {
        show(CHECKOUT, 2, () -> gone(shop));

        assertThat(refusals).containsExactly(Bundle.GitStatusLine_folderGone("shop"));
    }

    private static void gone(File dir) {
        try (var files = Files.walk(dir.toPath())) {
            files.sorted(java.util.Comparator.reverseOrder()).forEach(f -> {
                f.toFile().setWritable(true); // git keeps its objects read-only, and Windows deletes no such file
                f.toFile().delete();
            });
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        assertThat(dir).doesNotExist();
    }
}
