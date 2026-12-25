package org.nmox.studio.rack.service;

import java.io.File;

/** What a test in another package needs of the trust store that the product gives nobody. */
public final class TrustFixtures {

    private TrustFixtures() {
    }

    /**
     * A yes as a version before 3.17.0 stored it: for any folder at all,
     * the home folder included. Such entries are in people's stores, and
     * are read past now.
     */
    public static void asAnOlderVersionStored(File folder) {
        WorkspaceTrust.storeAsAnOlderVersionDid(folder);
    }
}
