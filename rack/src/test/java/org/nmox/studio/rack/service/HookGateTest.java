package org.nmox.studio.rack.service;

import java.awt.EventQueue;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.nmox.studio.core.trust.TrustRule;
import org.nmox.studio.core.trust.TrustRuleFixtures;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

/**
 * The question before a hook of a merge, a push and the like (ledger 166):
 * whom it asks, how often, and what happens when nobody can answer. That
 * JGit comes by here, and what a No leaves behind, is held against the real
 * platform by {@code GitHooksPlatformTest} in the application module.
 */
class HookGateTest {

    @TempDir
    Path dir;

    private final List<String> asked = new ArrayList<>();
    private final List<String> askedOnce = new ArrayList<>();
    private String home;
    private File repository;
    private boolean answer;
    private Object command = new Object();

    @BeforeEach
    void aRepositoryNobodyTrusted() throws Exception {
        WorkspaceTrust.clearForTest();
        home = System.getProperty("user.home");
        repository = Files.createDirectories(dir.resolve("unpacked")).toRealPath().toFile();
        CommitHooks.question = (folder, words) -> {
            assertThat(EventQueue.isDispatchThread()).isTrue();
            asked.add(folder + "|" + words);
            return answer;
        };
        CommitHooks.once = (folder, words) -> {
            assertThat(EventQueue.isDispatchThread()).isTrue();
            askedOnce.add(folder + "|" + words);
            return answer;
        };
        CommitHooks.look = (folder, hooks) -> new CommitHooks.Runs(hooks.stream().map(this::hook).toList(), null, true);
        GitCommand.who = () -> new GitCommand(command, repository, false);
    }

    @AfterEach
    void theRealOnesAgain() {
        System.setProperty("user.home", home);
        GitQuestion.STUCK_MS = 30_000;
        HookGate.resetForTest();
        CommitHooks.resetForTest();
        SpokenRefusal.resetHeard();
        TrustRuleFixtures.gitAgain();
        WorkspaceTrust.clearForTest();
    }

    private File hook(String name) {
        return new File(repository, ".git/hooks/" + name);
    }

    @Test
    @DisplayName("a yes to the hooks that were named is a yes to each of them, and the next command asks again")
    void oneQuestionForACommand() {
        answer = true;
        HookGate.before("pre-commit");
        HookGate.before("commit-msg");
        HookGate.before("post-commit");
        assertThat(asked).singleElement().asString().startsWith(repository + "|")
                .contains("pre-commit").contains("commit-msg").contains("post-commit");

        command = new Object();
        HookGate.before("pre-commit");
        assertThat(asked).hasSize(2);
    }

    @Test
    @DisplayName("a No is a No to the rest of the command and is asked for once")
    void aNoStays() {
        assertThat(catchThrowable(() -> HookGate.before("pre-commit"))).isInstanceOf(HookRefused.class)
                .hasToString(catchThrowable(() -> HookGate.before("commit-msg")).getMessage());
        assertThat(asked).hasSize(1);
        answer = true;
        command = new Object();
        HookGate.before("pre-commit");
        assertThat(asked).hasSize(2);
    }

    /** The folders no trust is ever stored for. */
    static Stream<Arguments> neverTrusted() {
        return Stream.of(Arguments.of("me", "me"), Arguments.of("me/" + TrustRule.DEFAULT_WORKSPACE, "me"),
                Arguments.of("me", "me/deeper"));
    }

    @ParameterizedTest(name = "{0}, home is {1}")
    @MethodSource("neverTrusted")
    @DisplayName("where no trust is ever stored the question is for this one command, and its yes is stored nowhere")
    void aRepositoryAtHome(String folder, String own) throws Exception {
        repository = Files.createDirectories(dir.resolve(folder)).toRealPath().toFile();
        System.setProperty("user.home", Files.createDirectories(dir.resolve(own)).toRealPath().toString());
        answer = true;
        HookGate.before("pre-commit");
        HookGate.before("post-commit");
        assertThat(asked).isEmpty();
        assertThat(askedOnce).singleElement().asString().startsWith(repository + "|").contains("pre-commit")
                .contains("this git command only");
        assertThat(TrustRuleFixtures.stored()).isEmpty();

        command = new Object();
        answer = false;
        assertThat(catchThrowable(() -> HookGate.before("pre-commit"))).isInstanceOf(HookRefused.class);
        assertThat(askedOnce).hasSize(2);
    }

    @Test
    @DisplayName("hooks that could not be looked for are a reason to ask, once for the command")
    void notKnowingAsks() {
        CommitHooks.look = (folder, hooks) -> CommitHooks.Runs.UNKNOWN;
        answer = true;
        // a yes to the folder that is not stored: the second question is the one for this command
        HookGate.before("pre-commit");
        HookGate.before("post-commit");
        assertThat(asked).hasSize(1);
        answer = false;
        command = new Object();
        assertThat(catchThrowable(() -> HookGate.before("pre-commit"))).isInstanceOf(HookRefused.class);
    }

    @Test
    @DisplayName("a trusted repository is not asked about, and one without the hook neither")
    void noQuestion() {
        CommitHooks.look = (folder, hooks) -> new CommitHooks.Runs(List.of(), null, true);
        HookGate.before("pre-push");
        CommitHooks.look = (folder, hooks) -> new CommitHooks.Runs(List.of(hook("pre-push")), null, true);
        assertThat(WorkspaceTrust.trust(repository)).isTrue();
        HookGate.before("pre-push");
        assertThat(asked).isEmpty();
        assertThat(askedOnce).isEmpty();
    }

    @Test
    @DisplayName("the commit window's yes is for the repository it was given for")
    void theWindowsYesAndAnotherRepository() throws Exception {
        answer = true;
        SwingUtilities.invokeAndWait(() -> assertThat(CommitHooks.askToCommit(repository)).isNull());
        File other = new File(repository.getParentFile(), "other");
        assertThat(CommitHooks.yesOfTheWindow(other)).isNull();
        assertThat(CommitHooks.yesOfTheWindow(repository)).isNotNull();
        assertThat(CommitHooks.yesOfTheWindow(repository)).as("taken once").isNull();
    }

    @Test
    @DisplayName("without a repository the question is about one hook and says it could not be told")
    void aRepositoryThatIsNotKnown() {
        GitCommand.who = () -> GitCommand.UNKNOWN;
        HookGate.somewhere = (hook, words) -> {
            askedOnce.add(hook + "|" + words);
            return answer;
        };
        answer = true;
        HookGate.before("pre-commit");
        HookGate.before("commit-msg");
        assertThat(askedOnce).hasSize(2);
        assertThat(askedOnce.get(1)).contains("Which repository it is").contains("commit-msg").doesNotContain("pre-commit");
        answer = false;
        assertThat(catchThrowable(() -> HookGate.before("pre-push"))).hasMessage(HookRefused.inLines(Bundle.HookGate_stoppedSomewhere("pre-push")));
    }

    @ParameterizedTest
    @CsvSource({"pre-commit,MergeCommand,merge", "commit-msg,RevertCommand,revert", "pre-commit,CommitCommand,Nothing was committed",
        "pre-push,'',Nothing was pushed", "pre-commit,RebaseCommand,Continue the rebase", "pre-commit,CherryPickCommand,stopped", "post-commit,MergeCommand,The hook post-commit did not run"})
    @DisplayName("each command is told of what a No leaves behind")
    void theSentences(String hook, String jgit, String word) {
        assertThat(HookGate.sentence(hook, repository, jgit)).contains(word).doesNotContain("Exception");
    }

    @Test
    @DisplayName("the sentences come in lines the git window can show, whatever the script, and a path is not cut")
    void linesThatFit() {
        String path = "/some-where/" + "deep-er/".repeat(20);
        String lines = HookRefused.inLines(Bundle.HookGate_mergeWaits(path));
        assertThat(lines.lines().filter(line -> !line.contains(path))).hasSizeGreaterThan(2).allMatch(line -> line.length() <= 70 && line.equals(line.strip()));
        assertThat(lines).contains(path);
        assertThat(lines.replace('\n', ' ')).isEqualTo(Bundle.HookGate_mergeWaits(path));
        assertThat(HookRefused.inLines("在此处提交会启动此文件夹中的程序。".repeat(6)).lines()).hasSize(3).allMatch(line -> line.length() <= 35);
        assertThat(HookRefused.inLines("short")).isEqualTo("short");
    }

    @Test
    @Timeout(30)
    @DisplayName("an event thread that waits for the command is not waited for in return, and nobody is asked afterwards")
    void aStuckEventThread() throws Exception {
        GitQuestion.STUCK_MS = 200;
        CountDownLatch over = new CountDownLatch(1);
        EventQueue.invokeLater(() -> await(over));
        answer = true;
        try {
            assertThat(catchThrowable(() -> HookGate.before("pre-commit"))).isInstanceOf(HookRefused.class);
        } finally {
            over.countDown();
        }
        SwingUtilities.invokeAndWait(() -> {
        });
        assertThat(asked).as("the command is gone").isEmpty();
    }

    @Test
    @Timeout(30)
    @DisplayName("a question that stays open longer than that goes on: its window lets the event thread live")
    void aPersonWhoThinks() {
        GitQuestion.STUCK_MS = 1000; // what a busy computer may keep the event thread from showing a sign of life
        answer = true;
        CommitHooks.question = (folder, words) -> {
            asked.add(words);
            var loop = java.awt.Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
            Thread.ofVirtual().start(() -> {
                await(new CountDownLatch(1), 2200);
                loop.exit();
            });
            return loop.enter();
        };
        HookGate.before("pre-commit");
        assertThat(asked).hasSize(1);
    }

    @Test
    @Timeout(30)
    @DisplayName("a command that is cancelled while the question is open ends with no yes")
    void aCancelledCommand() throws Exception {
        CountDownLatch open = new CountDownLatch(1);
        CountDownLatch over = new CountDownLatch(1);
        CommitHooks.question = (folder, words) -> {
            open.countDown();
            await(over);
            return true;
        };
        AtomicReference<Throwable> thrown = new AtomicReference<>();
        AtomicBoolean stillInterrupted = new AtomicBoolean();
        Thread git = new Thread(() -> {
            thrown.set(catchThrowable(() -> HookGate.before("pre-commit")));
            stillInterrupted.set(Thread.currentThread().isInterrupted());
        });
        git.start();
        try {
            await(open);
            git.interrupt();
            git.join();
        } finally {
            over.countDown();
        }
        assertThat(thrown.get()).isInstanceOf(HookRefused.class);
        assertThat(stillInterrupted).isTrue();
    }

    private static void await(CountDownLatch latch) {
        await(latch, 20_000);
    }

    private static void await(CountDownLatch latch, long milliseconds) {
        try {
            latch.await(milliseconds, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    @Test
    @DisplayName("when one of the two questions cannot be put up the other still is")
    void eachStandsByItself() {
        List<String> up = new ArrayList<>();
        HookGate.stand("one", () -> up.add("one"), "two", () -> {
            throw new NoSuchFieldException("JGit has changed");
        });
        HookGate.stand("one", () -> {
            throw new NoClassDefFoundError("JGit has changed");
        }, "two", () -> up.add("two"));
        assertThat(up).containsExactly("one", "two");
    }
}
