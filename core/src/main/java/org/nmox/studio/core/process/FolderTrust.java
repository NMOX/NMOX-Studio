package org.nmox.studio.core.process;

import java.io.File;
import org.openide.util.Lookup;

/**
 * What this package has to know of Workspace Trust before it starts
 * anything. The rule itself is {@code core.trust.TrustRule}, which starts
 * git to find out, and so uses this package: it is reached from here through
 * a lookup, and by everybody else directly.
 *
 * <p>The answer lies in the same module, so it is always there in the
 * product. Where it is not (a test with a lookup of its own) no folder is
 * trusted, and the stricter half of each caller applies.
 */
public interface FolderTrust {

    /** No folder is trusted. */
    FolderTrust NOBODY = new FolderTrust() {
        @Override
        public File trustedRoot(File real) {
            return null;
        }

        @Override
        public boolean mayStart(File folder) {
            return false;
        }
    };

    /**
     * The outermost folder the person has trusted that holds {@code real},
     * a folder's real path; null when none does (3.17.0). Read by
     * {@link ProcessSupport#gitFence}, which keeps every git a child
     * process starts from looking for a repository above it. Reads the
     * disk: never on the event thread.
     */
    File trustedRoot(File real);

    /** Whether a tool may be started in {@code folder} now, with nobody asked. */
    boolean mayStart(File folder);

    /** The rule's answer. Never null. */
    static FolderTrust find() {
        FolderTrust found = Lookup.getDefault().lookup(FolderTrust.class);
        return found != null ? found : NOBODY;
    }
}
