package org.nmox.studio.core.spi;

import java.io.File;
import org.openide.util.Lookup;

/**
 * Soft-dependency facade over the rack's Workspace Trust service
 * (v1.224.0): modules that must gate an inward execution flow —
 * running a project's own code — but deliberately carry no rack
 * dependency (web3 since v1.46.0) consult this instead. The rack
 * publishes the one implementation as a {@code @ServiceProvider};
 * a null {@link #find()} means the rack module is absent.
 *
 * <p>v1.46.0 recorded "TrustGate deliberately not facaded" because no
 * soft-dependency consumer needed it then. The v1.224.0 spawn-site
 * sweep found one: Contract Studio's forge build/test buttons execute
 * the aimed repo's Foundry project — and Foundry's {@code ffi}
 * cheatcode lets a test suite run arbitrary host commands, so those
 * buttons need the same gate every other project-code spawn has.
 */
public interface TrustGate {

    /**
     * Asks the user to trust {@code projectDir} (prompt-once; a prior
     * grant answers silently). True = trusted, proceed; false = the
     * user declined, run nothing.
     */
    boolean requestTrust(File projectDir);

    /**
     * The outermost folder the person has trusted that holds {@code real},
     * a folder's real path; null when none does (3.15.0). Read by
     * {@code ProcessSupport.gitFence}, which keeps every git a child
     * process starts from looking for a repository above it. Reads the
     * disk: never on the event thread.
     */
    default File trustedRoot(File real) {
        return null;
    }

    /**
     * Whether a tool may be started in {@code folder} now, with nobody
     * asked (3.15.0): the folder is trusted, and so is the repository git
     * would use from it. For a caller that works in the background, on a
     * save or a timer, where a question would interrupt.
     */
    default boolean mayStart(File folder) {
        return false;
    }

    /** The rack's implementation, or null when the rack is absent. */
    static TrustGate find() {
        return Lookup.getDefault().lookup(TrustGate.class);
    }
}
