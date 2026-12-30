package org.nmox.studio.dbstudio.ui;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.swing.SwingUtilities;
import org.nmox.studio.dbstudio.io.EnvConnections;
import org.nmox.studio.dbstudio.io.WorkspaceEdits;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.openide.util.NbBundle.Messages;

import static org.nmox.studio.dbstudio.ui.DbStudioTopComponent.OK_GREEN;
import static org.nmox.studio.dbstudio.ui.DbStudioTopComponent.RP;

/**
 * Connections DB Studio offers to make: from the project's {@code .env} and
 * from a database container that is running. An offer is a balloon, made
 * once, and a click on it only fills in the dialog.
 */
@Messages({
    "DbStudioTopComponent_envConfigFound=Found database config in .env",
    "DbStudioTopComponent_envOffer=Create a \"{0}\" ({1}) connection? Click to review — nothing is saved until you confirm.",
    "DbStudioTopComponent_addedFromEnv=Added {0} from .env",
    "DbStudioTopComponent_dockerContainerRunning=Database container running in Docker",
    "DbStudioTopComponent_clickToReview= Click to review — nothing is saved until you confirm.",
    "DbStudioTopComponent_addedFromDocker=Added {0} from Docker"
})
final class ConnectionOffers {

    private final DbStudioTopComponent window;

    /** Projects already offered a .env connection this session — one offer each, ever. */
    private final Set<String> envOfferedProjects = new HashSet<>();
    /** Containers already offered a Docker connection this session — one balloon each, ever. */
    private final Set<String> dockerOfferedContainers = new HashSet<>();
    /** True while a docker container probe is in flight — probes never overlap. */
    private boolean dockerProbeInFlight;
    /** A probe result finished while the tab was hidden; released on next showing. */
    final org.nmox.studio.dbstudio.io.DockerDbOffers.Hold dockerHold =
            new org.nmox.studio.dbstudio.io.DockerDbOffers.Hold();
    /** The rack's coalesced manifest batches (.env included); attached while open. */
    private java.util.function.Consumer<java.util.List<java.nio.file.Path>> manifestListener;

    ConnectionOffers(DbStudioTopComponent window) {
        this.window = window;
    }

    /** EDT: a workspace was read; its project's {@code .env} may have something to offer. */
    void offerFromEnv() {
        offerEnvConnection();
    }

    /**
     * When the aimed project carries a {@code .env} with database
     * config that isn't already a workspace connection, offer — once
     * per project per session, as a quiet balloon, never a modal — to
     * prefill the Add Connection dialog from it. The password rides
     * the dialog's password field only; saving stores it in the OS
     * keychain, exactly like a typed one.
     */
    private void offerEnvConnection() {
        File dir = window.projectDir();
        // once-per-project guard on the EDT (the set is EDT-confined); the
        // stat + read + parse ride RP — the other half of ledger 54 M5, so
        // a slow/networked .env never touches the paint thread. Claiming
        // the guard before the read keeps the offer idempotent even if two
        // reloads race; a missing .env "wastes" the claim, which is fine —
        // there is nothing to offer for that project anyway.
        if (!envOfferedProjects.add(dir.getAbsolutePath())) {
            return;
        }
        RP.post(() -> {
            File envFile = new File(dir, ".env");
            if (!envFile.isFile()) {
                return;
            }
            String content;
            try {
                // the .env arrived with the clone and nobody asked for this read
                content = org.nmox.studio.core.util.BoundedReads.read(envFile.toPath());
            } catch (IOException unreadable) {
                return; // no signal, no offer
            }
            EnvConnections.fromEnv(content).ifPresent(suggestion ->
                    SwingUtilities.invokeLater(() -> {
                        if (dir.equals(window.boundDir())) {
                            maybeOfferEnv(suggestion);
                        } else {
                            envOfferedProjects.remove(dir.getAbsolutePath()); // offered when it is shown
                        }
                    }));
        });
    }

    /** EDT: shows the .env offer if it isn't already a workspace connection. */
    private void maybeOfferEnv(EnvConnections.Suggestion suggestion) {
        if (WorkspaceEdits.alreadyConfigured(suggestion, window.specs)) {
            return;
        }
        File asked = window.boundDir();
        org.openide.awt.NotificationDisplayer.getDefault().notify(
                Bundle.DbStudioTopComponent_envConfigFound(),
                javax.swing.UIManager.getIcon("OptionPane.informationIcon"),
                Bundle.DbStudioTopComponent_envOffer(suggestion.database(), suggestion.engine().displayName()),
                e -> {
                    if (window.pending.leftSince(asked)) { // a balloon outlives a project change
                        envOfferedProjects.remove(asked.getAbsolutePath());
                    } else {
                        createFromSuggestion(suggestion);
                    }
                },
                org.openide.awt.NotificationDisplayer.Priority.LOW);
    }

    private void createFromSuggestion(EnvConnections.Suggestion suggestion) {
        ConnectionSpec spec = window.showConnectionDialog(() -> ConnectionDialog.showSuggested(suggestion));
        if (spec == null) {
            return;
        }
        window.specs.add(spec);
        window.pending.holdUntilSaved(spec);
        window.save();
        window.connections.rebuildTree();
        window.publishSearch();
        window.selectConnection(spec.id());
        window.status(Bundle.DbStudioTopComponent_addedFromEnv(spec.name()), OK_GREEN);
    }

    /**
     * When Docker runs a database container the workspace isn't wired
     * to, offer — quiet balloon, at most
     * {@link org.nmox.studio.dbstudio.io.DockerDbOffers#MAX_OFFERS_PER_REFRESH}
     * per probe, once per container per session — to prefill the Add
     * Connection dialog. Every rule (engine inference, port mapping,
     * already-configured suppression, the cap) lives in the tested
     * {@code DockerDbOffers} core; this method only probes and shows.
     * No Docker daemon or CLI → an empty container list → total
     * silence. Runs when the tab becomes visible (componentShowing —
     * NOT componentOpened: this default-open tab opens hidden at
     * startup) and on every workspace reload (project switch), never
     * overlapping itself. A probe that finishes while the tab is hidden
     * is held by {@code dockerHold} — never ballooned unseen, guard
     * unconsumed — and released on the next showing.
     */
    void offerDockerConnections() {
        if (dockerProbeInFlight) {
            return;
        }
        dockerProbeInFlight = true;
        org.nmox.studio.core.docker.DockerClient.getDefault().containers().whenComplete((containers, error) -> SwingUtilities.invokeLater(() -> {
            dockerProbeInFlight = false;
            if (error != null || containers == null || !window.isOpened()) {
                return; // daemon trouble or a since-closed tab — silence
            }
            // a hidden tab holds instead of showing: a balloon nobody can
            // see would expire unseen and burn the once-per-session guard
            showDockerOffers(dockerHold.onProbe(containers, window.isShowing()));
        }));
    }

    private void showDockerOffers(
            java.util.List<org.nmox.studio.core.docker.DockerClient.ContainerInfo> containers) {
        List<ConnectionSpec> existing = new ArrayList<>(window.specs);
        existing.addAll(window.serviceSpecs);
        for (org.nmox.studio.dbstudio.io.DockerDbOffers.Offer offer
                : org.nmox.studio.dbstudio.io.DockerDbOffers.plan(
                        containers, existing, dockerOfferedContainers)) {
            dockerOfferedContainers.add(offer.containerId());
            org.openide.awt.NotificationDisplayer.getDefault().notify(
                    Bundle.DbStudioTopComponent_dockerContainerRunning(),
                    javax.swing.UIManager.getIcon("OptionPane.informationIcon"),
                    org.nmox.studio.dbstudio.io.DockerDbOffers.offerText(offer)
                    + Bundle.DbStudioTopComponent_clickToReview(),
                    e -> createFromDockerOffer(offer),
                    org.openide.awt.NotificationDisplayer.Priority.LOW);
        }
    }

    /** EDT: the tab is about to be seen; what a probe found while it was hidden is offered now. */
    void dockerShown() {
        java.util.List<org.nmox.studio.core.docker.DockerClient.ContainerInfo> held =
                dockerHold.onShowing();
        if (held.isEmpty()) {
            offerDockerConnections();
        } else {
            showDockerOffers(held); // the probe already ran — don't re-probe
        }
    }

    private void createFromDockerOffer(org.nmox.studio.dbstudio.io.DockerDbOffers.Offer offer) {
        ConnectionSpec spec = window.showConnectionDialog(() -> ConnectionDialog.showPrefilled(
                org.nmox.studio.dbstudio.io.DockerDbOffers.suggestion(offer),
                offer.containerName() + " (docker)"));
        if (spec == null) {
            return;
        }
        window.specs.add(spec);
        window.pending.holdUntilSaved(spec);
        window.save();
        window.connections.rebuildTree();
        window.publishSearch();
        window.selectConnection(spec.id());
        window.status(Bundle.DbStudioTopComponent_addedFromDocker(spec.name()), OK_GREEN);
    }

    /**
     * A {@code .env} in the aimed project changed on disk (the rack's
     * manifest pulse, coalesced): the once-per-session offer guard
     * resets so the next natural moment re-offers, and — when the tab
     * is actually in front of the user — the same quiet offer flow
     * re-runs once right away. Bounded: one coalesced batch is one
     * listener call is one reset and at most one balloon, and
     * {@code offerEnvConnection}'s alreadyConfigured check still
     * suppresses noise.
     */
    private void envChangedOnDisk() {
        envOfferedProjects.remove(window.projectDir().getAbsolutePath());
        if (window.isOpened() && window.isShowing()) {
            offerEnvConnection();
        }
    }

    void attachManifestListener() {
        if (manifestListener != null) {
            return;
        }
        java.util.function.Consumer<java.util.List<java.nio.file.Path>> listener = batch -> {
            // rack watcher thread: filter here, marshal only real .env hits
            if (EnvConnections.touchesEnv(batch)) {
                SwingUtilities.invokeLater(this::envChangedOnDisk);
            }
        };
        // soft dependency by lookup (ledger 30): a null provider means the
        // rack is absent (plain tests) — no manifest events
        org.nmox.studio.core.spi.ProjectAim aim =
                org.nmox.studio.core.spi.ProjectAim.find();
        if (aim != null) {
            aim.addManifestListener(listener);
            manifestListener = listener;
        }
    }

    void detachManifestListener() {
        if (manifestListener == null) {
            return;
        }
        org.nmox.studio.core.spi.ProjectAim aim =
                org.nmox.studio.core.spi.ProjectAim.find();
        if (aim != null) {
            aim.removeManifestListener(manifestListener);
        }
        manifestListener = null;
    }
}
