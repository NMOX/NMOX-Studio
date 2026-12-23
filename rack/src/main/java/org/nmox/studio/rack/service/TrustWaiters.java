package org.nmox.studio.rack.service;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.openide.util.Lookup;

/**
 * What else in a folder is waiting for Workspace Trust, in the words a
 * person would use for it.
 *
 * <p>Two things wait in a folder nobody has trusted: git, and the language
 * servers that run the project's code. Each used to announce itself, and
 * one notice per folder is the rule ({@link TrustNotices}), so whichever
 * spoke first was the only one heard. The git chip speaks at the aim,
 * before any file is open, and its notice was titled "Git is waiting":
 * a person who opened a TypeScript repository was never told that hover,
 * completion and go-to-definition were waiting too. The first notice now
 * asks everybody else what they are waiting with, and says all of it.
 *
 * <p>The rack cannot name a language server: the editor depends on the
 * rack, not the other way. So the editor publishes one of these as a
 * {@code @ServiceProvider}, and a product without the editor has none and
 * says what it always said.
 *
 * <p>An answer names only what its provider can establish from the folder,
 * by reading: nothing is started to find out. It is disk work, bounded by
 * its provider, and is asked off the event thread.
 */
public interface TrustWaiters {

    /**
     * The names of what waits for trust in {@code folder}, each a short
     * name a notice can list ("TypeScript / JavaScript"); empty when
     * nothing this provider knows of waits there.
     */
    List<String> waitingIn(File folder);

    /**
     * Every provider's answer for the folders given, in order and without
     * repeats. A provider that throws is logged and left out: a notice
     * that names less is still a notice, and the aim must not fail on it.
     */
    static List<String> all(File... folders) {
        Set<String> names = new LinkedHashSet<>();
        for (TrustWaiters waiter : Lookup.getDefault().lookupAll(TrustWaiters.class)) {
            for (File folder : folders) {
                if (folder == null) {
                    continue;
                }
                try {
                    names.addAll(waiter.waitingIn(folder));
                } catch (RuntimeException ex) {
                    Logger.getLogger(TrustWaiters.class.getName()).log(Level.INFO,
                            "what waits for trust in " + folder + " could not be read", ex);
                }
            }
        }
        return new ArrayList<>(names);
    }
}
