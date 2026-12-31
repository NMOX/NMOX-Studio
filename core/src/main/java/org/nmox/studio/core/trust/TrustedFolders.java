package org.nmox.studio.core.trust;

import java.io.File;
import org.nmox.studio.core.process.FolderTrust;
import org.openide.util.lookup.ServiceProvider;

/** {@link TrustRule} as {@code core.process} asks it: see {@link FolderTrust}. No logic lives here. */
@ServiceProvider(service = FolderTrust.class)
public final class TrustedFolders implements FolderTrust {

    @Override
    public File trustedRoot(File real) {
        return TrustRule.trustedRoot(real);
    }

    @Override
    public boolean mayStart(File folder) {
        return TrustRule.mayStart(folder);
    }
}
