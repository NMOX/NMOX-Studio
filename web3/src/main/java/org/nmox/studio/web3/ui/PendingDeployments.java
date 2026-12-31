package org.nmox.studio.web3.ui;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import org.nmox.studio.core.util.SaveLane;
import org.nmox.studio.web3.io.UnsavedDeployments;
import org.nmox.studio.web3.model.DeploymentRecord;

/**
 * Deployments that have happened on a chain but are not yet in
 * {@code .nmoxweb3.json}, because the save was refused: the file is
 * read-only, or a teammate's version landed first (3.4). A deployment is a
 * fact about the world (a contract that exists, gas that was spent), so a
 * refused save must not lose its address: these are shown, put over every
 * reload of the directory they belong to, and dropped only once a write that
 * carried them has landed. {@link UnsavedDeployments} keeps a copy that
 * outlives the app (ledger 170).
 *
 * <p>EDT-confined, but for {@link #written}.
 */
final class PendingDeployments {

    private final SaveLane saves;
    private final List<DeploymentRecord> pending = new ArrayList<>();
    /** The directory they belong to. */
    private File of;

    PendingDeployments(SaveLane saves) {
        this.saves = saves;
    }

    /** A contract was deployed from {@code dir}; the save that is to carry it comes next. */
    void add(File dir, DeploymentRecord record) {
        belongTo(dir);
        pending.add(0, record);
        saves.save(() -> UnsavedDeployments.keep(dir, record));
    }

    /**
     * Before the workspace of {@code dir} is applied: the deployments an
     * earlier window could not write, or this one for a project it had left.
     */
    void takeUp(File dir, List<DeploymentRecord> kept) {
        if (!kept.isEmpty()) {
            belongTo(dir);
            kept.stream().filter(r -> !pending.contains(r)).forEach(pending::add);
        }
    }

    private void belongTo(File dir) {
        if (!dir.equals(of)) {
            pending.clear();
            of = dir;
        }
    }

    /** Those of {@code dir} that its file, which holds {@code onDisk}, does not have. */
    List<DeploymentRecord> missingFrom(File dir, List<DeploymentRecord> onDisk) {
        return !dir.equals(of) ? List.of() : pending.stream().filter(p -> onDisk.stream().noneMatch(
                r -> r.address().equalsIgnoreCase(p.address()) && r.networkName().equals(p.networkName()))).toList();
    }

    /** What the next write carries. */
    List<DeploymentRecord> all() {
        return List.copyOf(pending);
    }

    /** Save lane, in the task of the write that carried them into the file of {@code dir}. */
    static void written(File dir, List<DeploymentRecord> carried) {
        UnsavedDeployments.settled(dir, carried);
    }

    void landed(List<DeploymentRecord> carried) {
        pending.removeAll(carried);
    }

    /** The person has taken {@code record} out of the address book of {@code dir}. */
    void forget(File dir, DeploymentRecord record) {
        pending.remove(record);
        saves.save(() -> UnsavedDeployments.settled(dir, List.of(record)));
    }
}
