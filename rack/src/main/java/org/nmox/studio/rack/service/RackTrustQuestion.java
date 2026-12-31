package org.nmox.studio.rack.service;

import java.io.File;
import org.nmox.studio.core.spi.TrustQuestion;
import org.openide.util.lookup.ServiceProvider;

/**
 * {@link WorkspaceTrust#requestTrust} for a module that does not know the
 * rack (web3): one question, one set of words, one store. No logic lives
 * here.
 */
@ServiceProvider(service = TrustQuestion.class)
public final class RackTrustQuestion implements TrustQuestion {

    @Override
    public boolean requestTrust(File projectDir) {
        return WorkspaceTrust.requestTrust(projectDir);
    }
}
