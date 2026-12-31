package org.nmox.studio.rack.service;

import java.awt.BorderLayout;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.nmox.studio.core.trust.TrustRule;
import org.nmox.studio.core.trust.TrustRuleFixtures;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A commit in the platform's git window asks about trust when hooks would
 * run (ledger 166). What JGit would run, and the names this reads by
 * reflection, are held against the real platform by
 * {@code CommitHooksPlatformTest} in the application module.
 */
class CommitHooksTest {

    @TempDir
    Path dir;

    private final List<String> asked = new ArrayList<>();
    private final List<String> askedOnce = new ArrayList<>();
    private final List<File> looked = new ArrayList<>();
    private String home;
    private File repository;
    private boolean answer;

    @BeforeEach
    void aRepositoryNobodyTrusted() throws Exception {
        WorkspaceTrust.clearForTest();
        repository = Files.createDirectories(dir.resolve("unpacked")).toRealPath().toFile();
        CommitHooks.question = (folder, words) -> {
            asked.add(folder + "|" + words);
            return answer;
        };
        CommitHooks.once = (folder, words) -> {
            askedOnce.add(folder + "|" + words);
            return answer;
        };
        home = System.getProperty("user.home");
        wouldRun(new CommitHooks.Runs(List.of(hook("pre-commit"), hook("post-commit")), null, true));
    }

    @AfterEach
    void theRealOnesAgain() {
        System.setProperty("user.home", home);
        CommitHooks.resetForTest();
        TrustRuleFixtures.gitAgain();
        WorkspaceTrust.clearForTest();
    }

    private File hook(String name) {
        return new File(repository, ".git/hooks/" + name);
    }

    private void wouldRun(CommitHooks.Runs runs) {
        CommitHooks.look = (folder, hooks) -> {
            looked.add(folder);
            return runs;
        };
    }

    @Test
    @DisplayName("hooks in a repository nobody trusted are named in a question, and a No refuses the commit in words")
    void hooksAreAskedAbout() {
        String refused = CommitHooks.askToCommit(repository);

        assertThat(asked).singleElement().asString().startsWith(repository.getPath() + "|")
                .contains("pre-commit").contains("post-commit");
        assertThat(refused).contains(repository.getPath());
    }

    @Test
    @DisplayName("a Yes lets the commit go on")
    void aYesGoesOn() {
        answer = true;
        assertThat(CommitHooks.askToCommit(repository)).isNull();
        assertThat(asked).hasSize(1);
    }

    @Test
    @DisplayName("a trusted repository commits with its hooks and nobody is asked")
    void aTrustedRepositoryIsNotAskedAbout() {
        assertThat(WorkspaceTrust.trust(repository)).isTrue();
        assertThat(CommitHooks.askToCommit(repository)).isNull();
        assertThat(asked).isEmpty();
        assertThat(looked).as("nothing to find out either").isEmpty();
    }

    @Test
    @DisplayName("a repository without hooks commits and nobody is asked")
    void noHooksNoQuestion() {
        wouldRun(new CommitHooks.Runs(List.of(), null, true));
        assertThat(CommitHooks.askToCommit(repository)).isNull();
        assertThat(looked).containsExactly(repository);
        assertThat(asked).isEmpty();
    }

    @Test
    @DisplayName("a hooks folder that is set is named, also while it holds no hook")
    void aSetFolderIsNamed() {
        File folder = new File(repository, ".husky");
        wouldRun(new CommitHooks.Runs(List.of(), folder, true));
        assertThat(CommitHooks.askToCommit(repository)).isNotNull();
        assertThat(asked).singleElement().asString().contains("core.hooksPath").contains(".husky");
    }

    @Test
    @DisplayName("what could not be found out is a reason to ask")
    void notKnowingAsks() {
        CommitHooks.look = (folder, hooks) -> {
            throw new IllegalStateException("the disk is away");
        };
        assertThat(CommitHooks.askToCommit(repository)).isNotNull();
        assertThat(asked).hasSize(1);
    }

    @Test
    @DisplayName("a hook's name is shown as characters, whatever it spells")
    void aNameIsNoMarkup() {
        String words = CommitHooks.words(new CommitHooks.Runs(List.of(new File(repository, "<b>x</b>")), null, true));
        assertThat(words).doesNotContain("<b>x").contains("&lt;b&gt;x");
    }

    /** The three folders no trust is ever stored for, and the home they are told by. */
    static Stream<Arguments> neverTrusted() {
        return Stream.of(Arguments.of("me", "me"), Arguments.of("me/" + TrustRule.DEFAULT_WORKSPACE, "me"),
                Arguments.of("me", "me/deeper"));
    }

    @ParameterizedTest(name = "{0}, home is {1}")
    @MethodSource("neverTrusted")
    @DisplayName("where no trust is ever stored, the question is for this commit: a yes goes on, stores nothing, and the next commit asks again")
    void aRepositoryAtHomeAsksForOneCommit(String folder, String own) throws Exception {
        repository = Files.createDirectories(dir.resolve(folder)).toRealPath().toFile();
        Path me = Files.createDirectories(dir.resolve(own)).toRealPath();
        System.setProperty("user.home", me.toString());
        wouldRun(new CommitHooks.Runs(List.of(hook("commit-msg")), null, true));

        assertThat(CommitHooks.askToCommit(repository)).as("a No").contains(repository.getPath());
        answer = true;
        assertThat(CommitHooks.askToCommit(repository)).as("a Yes").isNull();
        assertThat(CommitHooks.askToCommit(repository)).isNull();

        assertThat(asked).as("trust is not asked for").isEmpty();
        assertThat(askedOnce).as("each commit asks").hasSize(3).allMatch(q -> q.startsWith(repository.getPath() + "|")
                && q.contains("commit-msg") && q.contains("this commit only"));
        assertThat(TrustRuleFixtures.stored()).as("no yes is stored").isEmpty();
        assertThat(WorkspaceTrust.mayStartHere(repository)).as("nothing else may start there").isFalse();

        wouldRun(new CommitHooks.Runs(List.of(), null, true));
        assertThat(CommitHooks.askToCommit(repository)).isNull();
        assertThat(askedOnce).as("nothing would run, so nobody is asked").hasSize(3);
    }

    @Test
    @DisplayName("what is not known is said in the question for one commit, and a set folder is named")
    void theWordsForOneCommit() {
        assertThat(CommitHooks.onceWords(repository, CommitHooks.Runs.UNKNOWN))
                .contains(Bundle.CommitHooks_unknown()).contains("could not be found out");
        assertThat(CommitHooks.onceWords(repository, new CommitHooks.Runs(List.of(), new File(repository, ".husky"), true)))
                .contains(".husky").doesNotContain(Bundle.CommitHooks_unknown());
        assertThat(CommitHooks.onceWords(new File(repository, "<b>x</b>"), CommitHooks.Runs.UNKNOWN)).doesNotContain("<b>x");
    }

    /** Asks on the event thread, where the waits are, and says how long it was held in milliseconds. */
    private long onTheEventThread(AtomicReference<String> refused) throws Exception {
        AtomicLong took = new AtomicLong();
        SwingUtilities.invokeAndWait(() -> {
            long from = System.nanoTime();
            refused.set(CommitHooks.askToCommit(repository));
            took.set(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - from));
        });
        return took.get();
    }

    @ParameterizedTest(name = "trusted: {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("a repository on a disk that does not answer is asked about and not refused, the yes is not kept, and the event thread is held for a bounded while")
    void aSlowDiskAsks(boolean trusted) throws Exception {
        assertThat(trusted && !WorkspaceTrust.trust(repository)).isFalse();
        CountDownLatch go = new CountDownLatch(1);
        for (int lane = 0; lane < TrustRuleFixtures.lanes(); lane++) {
            TrustRule.later(() -> await(go, 30_000));
        }
        AtomicReference<String> refused = new AtomicReference<>();
        try {
            answer = true;
            long took = onTheEventThread(refused);
            assertThat(refused.get()).as("a Yes keeps the window").isNull();
            assertThat(askedOnce).singleElement().asString().contains(Bundle.CommitHooks_unknown());
            assertThat(asked).isEmpty();
            assertThat(took).as("milliseconds").isLessThan(3_000L);
        } finally {
            go.countDown();
        }
        assertThat(TrustRuleFixtures.stored()).as("the yes from before and no other")
                .isEqualTo(trusted ? List.of(repository.getPath()) : List.of());
    }

    @Test
    @DisplayName("a git that takes longer than one look is waited for, and its trusted repository is not asked about")
    void aSlowAnswerIsWaitedFor() throws Exception {
        Files.createDirectories(repository.toPath().resolve(".git"));
        assertThat(WorkspaceTrust.trust(repository)).isTrue();
        CountDownLatch looking = new CountDownLatch(1);
        CountDownLatch never = new CountDownLatch(1);
        TrustRuleFixtures.gitSays(() -> {
            await(looking, 30_000);
            await(never, 100); // still at it when the hooks are known
            return "LOCATED";
        });
        CommitHooks.look = (folder, hooks) -> {
            looking.countDown();
            return new CommitHooks.Runs(List.of(hook("pre-commit")), null, true);
        };
        AtomicReference<String> refused = new AtomicReference<>();
        onTheEventThread(refused);
        assertThat(refused.get()).isNull();
        assertThat(asked).isEmpty();
        assertThat(askedOnce).isEmpty();
    }

    private static void await(CountDownLatch latch, long milliseconds) {
        try {
            latch.await(milliseconds, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    /** Stands in for the platform's panel: the folder is a private field of the type that is looked for. */
    static class Panel extends JPanel {
        private final File repository;

        Panel(File repository) {
            this.repository = repository;
        }
    }

    /** The platform has one for a commit that ends a merge. */
    static final class MergedPanel extends Panel {
        MergedPanel(File repository) {
            super(repository);
        }
    }

    private static JPanel around(JPanel panel) {
        JPanel inner = new JPanel(new BorderLayout());
        inner.add(new JPanel(), BorderLayout.NORTH);
        inner.add(panel, BorderLayout.CENTER);
        JPanel window = new JPanel();
        window.add(inner);
        return window;
    }

    @Test
    @DisplayName("the commit window is told by its panel, a subclass too, and the question is about that panel's repository")
    void theWindowIsTold() {
        assertThat(CommitHooks.refusal(around(new MergedPanel(repository)), "Commit", Panel.class.getName())).isNotNull();
        assertThat(looked).containsExactly(repository);

        assertThat(CommitHooks.refusal(around(new JPanel()), "Find", Panel.class.getName())).as("another window").isNull();
        assertThat(looked).hasSize(1);
    }

    @Test
    @DisplayName("a commit window whose repository cannot be told is closed, and says so")
    void aWindowThatCannotBeReadIsRefused() {
        assertThat(CommitHooks.refusal(around(new Panel(null)), "Commit - shop", Panel.class.getName()))
                .contains("Commit - shop");
        assertThat(asked).isEmpty();
    }
}
