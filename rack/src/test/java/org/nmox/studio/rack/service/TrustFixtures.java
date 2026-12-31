package org.nmox.studio.rack.service;

import java.io.File;
import org.nmox.studio.core.trust.TrustRuleFixtures;

/** What a test in another package needs of the trust store that the product gives nobody. */
public final class TrustFixtures {

    private TrustFixtures() {
    }

    /** From here on there is no git on this computer, until {@link #gitAgain}. */
    public static void withoutGit() {
        TrustRuleFixtures.gitSays("NO_GIT");
    }

    public static void gitAgain() {
        TrustRuleFixtures.gitAgain();
    }

    /** The person presses Trust: stored as the dialog stores it, with the main repository a worktree's question names. */
    public static boolean answersYes(File asked) {
        return WorkspaceTrust.answeredYes(asked);
    }

    /**
     * A yes as a version before 3.17.0 stored it: for any folder at all,
     * the home folder included. Such entries are in people's stores, and
     * are read past now.
     */
    public static void asAnOlderVersionStored(File folder) {
        TrustRuleFixtures.asAnOlderVersionStored(folder);
    }

    /** Stands in for the person at the question about what lies above a folder (3.23.0). */
    public static void whenAskedAbove(java.util.function.BooleanSupplier answer) {
        WorkspaceTrust.aboveQuestion = (dir, above) -> answer.getAsBoolean();
    }

    public static void realQuestionsAgain() {
        WorkspaceTrust.resetQuestion();
    }
}
