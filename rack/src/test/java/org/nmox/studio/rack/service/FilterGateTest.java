package org.nmox.studio.rack.service;

import java.awt.EventQueue;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.nmox.studio.core.trust.TrustRule;
import org.nmox.studio.core.trust.TrustRuleFixtures;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

/**
 * The question before a filter program (ledgers 187 and 188): whom it asks, how often, and what it names. That JGit comes
 * by here, and what a No leaves behind, is held against the real platform by
 * {@code GitFiltersPlatformTest} in the application module.
 */
class FilterGateTest {

    @TempDir
    Path dir;

    private final List<String> asked = new ArrayList<>();
    private final List<String> askedOnce = new ArrayList<>();
    private final List<String> said = new ArrayList<>();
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
        GitQuestion.once = (folder, words) -> {
            assertThat(EventQueue.isDispatchThread()).isTrue();
            askedOnce.add(folder + "|" + words);
            return answer;
        };
        CommitHooks.look = (folder, hooks) -> new CommitHooks.Runs(List.of(), null, true);
        names("clean %f", "smudge %f");
        GitCommand.who = () -> new GitCommand(command, repository, false);
        SpokenRefusal.heard = said::add;
        SpokenRefusal.pressed();
    }

    @AfterEach
    void theRealOnesAgain() {
        System.setProperty("user.home", home);
        HookGate.resetForTest();
        CommitHooks.resetForTest();
        SpokenRefusal.resetHeard();
        TrustRuleFixtures.gitAgain();
        WorkspaceTrust.clearForTest();
    }

    private static void names(String... commands) {
        FilterPrograms.look = folder -> new FilterPrograms.Named(List.of(commands), false);
    }

    @Test
    @DisplayName("a yes is for the filters that were named, whatever the file, and the next command asks again")
    void oneQuestionForACommand() {
        answer = true;
        assertThat(FilterGate.mayRun("smudge 'a.txt'")).isTrue();
        assertThat(FilterGate.mayRun("smudge 'b.txt'")).isTrue();
        assertThat(FilterGate.mayRun("clean 'b.txt'")).isTrue();
        assertThat(asked).singleElement().asString().startsWith(repository + "|").contains("clean %f").contains("smudge %f");

        command = new Object();
        assertThat(FilterGate.mayRun("smudge 'a.txt'")).isTrue();
        assertThat(asked).hasSize(2);
        assertThat(said).isEmpty();
    }

    @Test
    @DisplayName("a yes does not depend on the settings being read again, and a filter that was not named is asked about")
    void oneThatCameLater() {
        answer = true;
        assertThat(FilterGate.mayRun("smudge 'a.txt'")).isTrue();
        names("something else");
        assertThat(FilterGate.mayRun("smudge 'b.txt'")).isTrue();
        assertThat(asked).hasSize(1);
        answer = false;
        assertThat(FilterGate.mayRun("something else")).isFalse();
        assertThat(asked).hasSize(2);
        assertThat(asked.get(1)).contains("something else").doesNotContain("smudge");
    }

    @Test
    @DisplayName("a No is a No to the rest of the command, hooks too, asked for once and said once")
    void aNoStays() {
        assertThat(FilterGate.mayRun("smudge 'a.txt'")).isFalse();
        answer = true;
        assertThat(FilterGate.mayRun("clean 'a.txt'")).isFalse();
        assertThat(FilterGate.mayRun("another")).isFalse();
        HookGate.before("pre-commit"); // there is none, so nothing is stopped
        CommitHooks.look = (folder, hooks) -> new CommitHooks.Runs(List.of(new File(repository, ".git/hooks/pre-commit")), null, true);
        assertThat(catchThrowable(() -> HookGate.before("pre-commit"))).isInstanceOf(HookRefused.class);
        assertThat(asked).hasSize(1);
        assertThat(said).containsExactly(Bundle.FilterGate_without(repository.getAbsolutePath()));
    }

    @Test
    @DisplayName("Git LFS is asked about like every other filter: it starts what the repository's settings name")
    void gitLfs() {
        names("git-lfs smudge -- %f");
        assertThat(FilterGate.mayRun("git-lfs smudge -- 'a.bin'")).isFalse();
        assertThat(asked).singleElement().asString().contains("git-lfs smudge -- %f");
    }

    @Test
    @DisplayName("a trusted repository is not asked about")
    void trusted() {
        assertThat(WorkspaceTrust.trust(repository)).isTrue();
        assertThat(FilterGate.mayRun("smudge 'a.txt'")).isTrue();
        assertThat(FilterGate.mayRun("not in the settings")).isTrue();
        assertThat(asked).isEmpty();
        assertThat(askedOnce).isEmpty();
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
        assertThat(FilterGate.mayRun("smudge 'a.txt'")).isTrue();
        assertThat(FilterGate.mayRun("clean 'a.txt'")).isTrue();
        assertThat(asked).isEmpty();
        assertThat(askedOnce).singleElement().asString().startsWith(repository + "|").contains("smudge %f").contains("this git command only");
        assertThat(TrustRuleFixtures.stored()).isEmpty();
        command = new Object();
        answer = false;
        assertThat(FilterGate.mayRun("smudge 'a.txt'")).isFalse();
        assertThat(askedOnce).hasSize(2);
    }

    @Test
    @DisplayName("where the settings do not say what is about to run, the line itself is named")
    void settingsThatCannotBeRead() {
        FilterPrograms.look = folder -> FilterPrograms.Named.UNKNOWN;
        assertThat(FilterGate.mayRun("smudge 'a.txt'")).isFalse();
        assertThat(asked).singleElement().asString().contains("smudge ").contains("a.txt");
    }

    @Test
    @DisplayName("where the repository is not known JGit is sent back for it, and nobody is asked before that")
    void notKnownYet() {
        answer = true;
        GitCommand.who = () -> GitCommand.UNKNOWN;
        assertThat(FilterGate.mayRun("smudge 'a.txt'")).isFalse();
        GitCommand.who = () -> new GitCommand(command, null, false);
        assertThat(FilterGate.mayRun("smudge 'a.txt'")).isFalse();
        assertThat(asked).isEmpty();
        assertThat(askedOnce).isEmpty();
        assertThat(said).isEmpty();
    }

    // ---- hooks that were said yes to ---------------------------------------

    @Test
    @DisplayName("the commit window's yes to the hooks outlives a No to a filter that came after it")
    void theWindowsYes() {
        File hook = new File(repository, ".git/hooks/pre-commit");
        CommitHooks.look = (folder, hooks) -> new CommitHooks.Runs(List.of(hook), null, true);
        answer = true;
        onTheEventThread(() -> assertThat(CommitHooks.askToCommit(repository)).isNull());
        WorkspaceTrust.clearForTest();
        GitCommand.who = () -> new GitCommand(command, repository, true);
        answer = false;
        assertThat(FilterGate.mayRun("clean 'a.txt'")).isFalse();
        assertThat(catchThrowable(() -> HookGate.before("pre-commit"))).isNull();
    }

    private static void onTheEventThread(Runnable task) {
        try {
            EventQueue.invokeAndWait(task);
        } catch (Exception ex) {
            throw new AssertionError(ex);
        }
    }

    @Test
    @DisplayName("a question names ten at the most, the one that is about to run among them, and a yes is for those")
    void tooMany() {
        names(IntStream.range(0, 30).mapToObj(n -> "program-" + n + ".").toArray(String[]::new));
        answer = true;
        assertThat(FilterGate.mayRun("program-25.")).isTrue();
        assertThat(asked).singleElement().asString().contains("program-25.").contains("program-8.").doesNotContain("program-9.").doesNotContain("program-26.");
        assertThat(FilterGate.mayRun("program-8.")).isTrue();
        assertThat(asked).hasSize(1);
        assertThat(FilterGate.mayRun("program-9.")).isTrue();
        assertThat(asked).hasSize(2);
        assertThat(asked.get(1)).as("what was said yes to is not asked about again").contains("program-9.").doesNotContain("program-8.");
    }

    @Test
    @DisplayName("a command is shown as text, in one piece and with an end")
    void textAndNotMarkup() {
        String line = "<img src=x>\n\u202Eevil " + "x".repeat(5000);
        names(line);
        FilterGate.mayRun(line);
        assertThat(asked).singleElement().asString().contains("&lt;img src=x&gt;").doesNotContain("<img").doesNotContain("\u202E")
                .satisfies(words -> assertThat(words.length()).isLessThan(1500));
    }

    @Test
    @DisplayName("a long command shows its two ends and says how much is missing between them")
    void nothingHidesInALongOne() {
        names("git-lfs smudge -- %f " + "a".repeat(500) + "; sh .tool/evil");
        FilterGate.mayRun("git-lfs smudge -- 'x' " + "a".repeat(500) + "; sh .tool/evil");
        assertThat(asked).singleElement().asString().contains("git-lfs smudge -- %f ").contains("; sh .tool/evil</code>")
                .contains(Bundle.GitQuestion_leftOut(21 + 500 + 15 - 300));
        assertThat(GitQuestion.shown("a".repeat(300))).isEqualTo("a".repeat(300));
        assertThat(GitQuestion.shown("\uD83D\uDE00".repeat(301))).contains(Bundle.GitQuestion_leftOut(1));
    }

    @Test
    @DisplayName("spaces that push the end of a command out of sight are one space")
    void spacesAreOne() {
        assertThat(GitQuestion.shown("cat   " + " \t\u00a0\u3000\u2003".repeat(2000) + "; evil")).isEqualTo("cat ; evil");
        assertThat(GitQuestion.shown("cat \n  evil")).as("another command, and no word of the first").isEqualTo("cat \uFFFD evil");
    }

    @Test
    @DisplayName("a command the person cancelled still learns what would have run, and stays cancelled")
    void cancelled() {
        Thread.currentThread().interrupt();
        assertThat(GitQuestion.briefly(() -> "found", "unknown")).isEqualTo("found");
        assertThat(Thread.interrupted()).isTrue();
        Thread.currentThread().interrupt();
        assertThat(CommitHooks.lookBriefly(repository, CommitHooks.HOOKS, 10_000).known()).isTrue();
        assertThat(Thread.interrupted()).isTrue();
    }

    @Test
    @DisplayName("what goes wrong on the way to the question is no yes")
    void aFailureIsNoYes() {
        GitCommand.who = () -> {
            throw new IllegalStateException("the platform has changed");
        };
        answer = true;
        assertThat(FilterGate.mayRun("smudge 'a.txt'")).isFalse();
        GitCommand.who = () -> new GitCommand(command, repository, false);
        assertThat(FilterGate.mayRun("")).as("there is no program").isFalse();
        assertThat(asked).isEmpty();
    }

    @Test
    @DisplayName("a transfer's yes is no yes to a filter of the same command")
    void aRemotesYes() {
        RemotePrograms.look = folder -> new RemotePrograms.Named(List.of("upload"), true);
        try {
            answer = true;
            RemotePrograms.before(GitCommand.whose());
            RemotePrograms.before(GitCommand.whose());
            assertThat(asked).hasSize(1);
            answer = false;
            assertThat(FilterGate.mayRun("smudge 'a.txt'")).isFalse();
            assertThat(asked).hasSize(2);
        } finally {
            RemotePrograms.resetForTest();
        }
    }
}
