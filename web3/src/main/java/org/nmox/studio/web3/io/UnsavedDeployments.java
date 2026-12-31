package org.nmox.studio.web3.io;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.nmox.studio.core.util.PersonalState;
import org.nmox.studio.web3.model.DeploymentRecord;

/**
 * Contracts that are deployed and that the project's address book does not
 * hold yet, kept in the person's own state so that a live contract's address
 * outlives the app (ledger 170). A record is kept before the save that
 * carries it and leaves in the same task as the write that landed.
 *
 * <p>Every method but {@link #read} runs on the save lane, which carries one
 * task at a time: a change here is a read and a write.
 */
public final class UnsavedDeployments {

    static final String STUDIO = "web3-unsaved";

    private static final Logger LOG = Logger.getLogger(UnsavedDeployments.class.getName());

    private UnsavedDeployments() {
    }

    /** What is kept for {@code dir}, newest first. Disk work: never on the event thread. */
    public static List<DeploymentRecord> read(File dir) {
        return new ArrayList<>(Web3WorkspaceIO.fromJson(PersonalState.read(dir, STUDIO)).deployments());
    }

    /** Keeps {@code record} until {@link #settled} names it. */
    public static void keep(File dir, DeploymentRecord record) {
        List<DeploymentRecord> kept = read(dir);
        kept.remove(record);
        kept.add(0, record);
        write(dir, kept);
    }

    /** The address book holds these now, or the person has forgotten them. */
    public static void settled(File dir, List<DeploymentRecord> records) {
        List<DeploymentRecord> kept = read(dir);
        if (kept.removeAll(records)) {
            write(dir, kept);
        }
    }

    private static void write(File dir, List<DeploymentRecord> kept) {
        try {
            if (kept.isEmpty()) {
                PersonalState.delete(dir, STUDIO);
            } else {
                PersonalState.write(dir, STUDIO, Web3WorkspaceIO.toJson(
                        new Web3WorkspaceIO.Workspace(List.of(), kept, List.of())));
            }
        } catch (IOException ex) {
            // the window still holds it, and the refused save has been said
            LOG.log(Level.WARNING, "Contract Studio could not keep the unsaved deployments of " + dir, ex);
        }
    }
}
