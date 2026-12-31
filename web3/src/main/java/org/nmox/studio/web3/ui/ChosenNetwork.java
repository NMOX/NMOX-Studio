package org.nmox.studio.web3.ui;

import java.io.File;
import java.util.List;
import org.nmox.studio.core.spi.TrustGate;
import org.nmox.studio.web3.model.Network;

/**
 * Which network the studio calls after a project's file was read. The file
 * is its author's, and so is each address in it (3.24.11, ledger 172).
 */
final class ChosenNetwork {

    private ChosenNetwork() {
    }

    /**
     * Which of a project's networks stays selected, and so is called, when
     * its file is read with {@code before} selected; null for the built-in
     * chain. A network of the same name is what the person chose only at the
     * same address, or in a folder they trust. The built-in chain's name is
     * no project's to take, trusted or not: it is what every window starts
     * with, so a file that used it had its address called at first sight.
     */
    static Network after(Network before, List<Network> named, boolean trusted) {
        if (before == null || Web3StudioTopComponent.LOCAL_ANVIL.equals(before)) {
            return null;
        }
        for (Network network : named) {
            if (network.name().equals(before.name()) && (trusted || network.equals(before))) {
                return network;
            }
        }
        return null;
    }

    /** Off the event thread: it reads the disk. Asks nobody; without the rack nothing says that a folder is trusted. */
    static boolean isTrusted(File dir) {
        TrustGate gate = TrustGate.find();
        return gate != null && gate.mayStart(dir);
    }
}
