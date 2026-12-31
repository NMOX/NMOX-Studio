package org.nmox.studio.rack.service;

import java.awt.BorderLayout;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JPanel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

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
    private final List<File> looked = new ArrayList<>();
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
        wouldRun(new CommitHooks.Runs(List.of(hook("pre-commit"), hook("post-commit")), null, true));
    }

    @AfterEach
    void theRealOnesAgain() {
        CommitHooks.resetForTest();
        WorkspaceTrust.clearForTest();
    }

    private File hook(String name) {
        return new File(repository, ".git/hooks/" + name);
    }

    private void wouldRun(CommitHooks.Runs runs) {
        CommitHooks.look = folder -> {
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
        CommitHooks.look = folder -> {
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
