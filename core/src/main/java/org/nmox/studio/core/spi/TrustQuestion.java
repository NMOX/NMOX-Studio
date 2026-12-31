package org.nmox.studio.core.spi;

import java.io.File;
import org.openide.util.Lookup;

/**
 * Asks the person whether a folder is trusted, for a module that does not
 * know the rack, whose dialog this is (web3 since v1.46.0: Foundry's
 * {@code ffi} lets a test suite run any program, so Contract Studio's
 * {@code forge} buttons ask like every other start of a project's code).
 *
 * <p>Whether a tool may be started with nobody asked is no question for the
 * person and is not here: {@code core.trust.TrustRule} says it.
 */
public interface TrustQuestion {

    /**
     * Asks the person to trust {@code projectDir}, once: a yes given before
     * answers silently. True: a tool may be started there. False: run
     * nothing; why is on the status line.
     */
    boolean requestTrust(File projectDir);

    /** {@link #requestTrust}, and no where there is nobody to ask it: without the rack nothing is started. */
    static boolean ask(File projectDir) {
        TrustQuestion question = Lookup.getDefault().lookup(TrustQuestion.class);
        return question != null && question.requestTrust(projectDir);
    }
}
