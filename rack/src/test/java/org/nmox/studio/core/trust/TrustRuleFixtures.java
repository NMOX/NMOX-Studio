package org.nmox.studio.core.trust;

import java.io.File;
import java.util.List;
import java.util.function.Supplier;

/**
 * What the rack's tests need of the trust rule that the product gives
 * nobody. The rule is core's, and what is not in its public class is seen
 * only by this package: so this fixture is in it, and the product's
 * surface stays what its callers need.
 */
public final class TrustRuleFixtures {

    private TrustRuleFixtures() {
    }

    /** From here on git answers {@code kind}, a name of {@link GitWhere.Kind}, about every folder, until {@link #gitAgain}. */
    public static void gitSays(String kind) {
        gitSays(() -> kind);
    }

    /** {@link #gitSays(String)}, worked out each time git is asked: a test counts, or takes its time. */
    public static void gitSays(Supplier<String> kind) {
        GitWhere.ask = (real, ceiling) -> {
            GitWhere.Kind said = GitWhere.Kind.valueOf(kind.get());
            File own = new File(real, ".git");
            return said == GitWhere.Kind.LOCATED ? new GitWhere.Answer(said, own, own, real, "") : GitWhere.Answer.of(said);
        };
    }

    public static void gitAgain() {
        GitWhere.resetAsk();
    }

    /** How many looks at a disk run at once: this many that wait, and the next one waits too. */
    public static int lanes() {
        return GitWhere.LANES;
    }

    /**
     * A yes as a version before 3.17.0 stored it: for any folder at all,
     * the home folder included. Such entries are in people's stores, and
     * are read past now.
     */
    public static void asAnOlderVersionStored(File folder) {
        TrustRule.storeAsAnOlderVersionDid(folder);
    }

    /** What the next start of the app will read. */
    public static List<String> stored() throws java.util.prefs.BackingStoreException {
        return TrustStore.storedForTest();
    }

    /** Reads the answers about files above a folder again, as the next start does. */
    public static void readAboveAgain() {
        FoldersAbove.reloadForTest();
    }

    /** Returns once everybody was told of a yes to files above a folder. */
    public static void awaitWake() {
        TrustRule.awaitWakeForTest();
    }

    /** Which folders are the person's own is looked up again: the test has just made one. */
    public static void ownFoldersAgain() {
        OwnFolders.forgetForTest();
    }

    /** Every name that is asked about in a folder above. */
    public static List<String> namesAbove() {
        return List.copyOf(FoldersAbove.NAMES.keySet());
    }
}
