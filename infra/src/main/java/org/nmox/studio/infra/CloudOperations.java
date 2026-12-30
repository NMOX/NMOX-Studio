package org.nmox.studio.infra;

import java.awt.Font;
import java.util.List;
import java.util.function.Predicate;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import org.nmox.studio.infra.api.CloudProvider;
import org.nmox.studio.infra.api.DeployPlanner;
import org.nmox.studio.infra.api.DigitalOceanClient;
import org.nmox.studio.infra.api.DoRequest;
import org.nmox.studio.infra.model.InfraGraph.InfraNode;
import org.openide.DialogDescriptor;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;

/**
 * What the Infra Designer does in the cloud: deploy, sync, the drift check
 * and the two destroys, each with the question that goes before it. The
 * window keeps the canvas, the design file and the lock that holds both
 * still while one of these runs.
 */
final class CloudOperations {

    private final InfraDesignerTopComponent window;
    private final DigitalOceanClient client;
    private final Predicate<CloudProvider> hasToken;

    CloudOperations(InfraDesignerTopComponent window, DigitalOceanClient client, Predicate<CloudProvider> hasToken) {
        this.window = window;
        this.client = client;
        this.hasToken = hasToken;
    }

    void deploy() {
        List<DoRequest> plan = DeployPlanner.plan(window.graph);
        if (plan.isEmpty()) {
            info(Bundle.InfraDesigner_nothingToDeploy());
            return;
        }
        StringBuilder text = new StringBuilder();
        int step = 1;
        for (DoRequest request : plan) {
            text.append(String.format("%2d. %s %s%n      %s%n", step++,
                    request.skipped() ? Bundle.InfraDesigner_planSkip() : request.method(),
                    request.skipped() ? "" : request.path(),
                    request.description()));
        }
        text.append(String.format("%n")).append(Bundle.InfraDesigner_estimatedMonthlyCost(
                org.nmox.studio.core.util.Numbers.display(window.graph.totalMonthlyUsd(), 2)));

        // every provider this plan touches must have a token BEFORE the
        // worker starts - failing on node 7 of 12 leaves half a deployment
        java.util.Set<CloudProvider> used =
                DeployPlanner.providersUsed(plan, window.graph);
        StringBuilder names = new StringBuilder();
        for (var provider : used) {
            if (!hasToken.test(provider)) {
                names.append(names.length() > 0 ? ", " : "").append(provider.displayName());
            }
        }
        if (names.length() > 0) {
            text.insert(0, Bundle.InfraDesigner_missingTokens(names) + "\n\n");
        }

        JTextArea area = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new JTextArea(text.toString(), 18, 64));
        area.getAccessibleContext().setAccessibleName(Bundle.InfraDesigner_deployLogName());
        area.setEditable(false);
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));

        // live when every cloud the plan actually calls has its token - a
        // pure-Hetzner or pure-Cloudflare stack needs no DigitalOcean key
        boolean live = DeployPlanner.liveEligible(used,
                hasToken);
        String title = live ? Bundle.InfraDesigner_deployTitle()
                : Bundle.InfraDesigner_dryRunTitle(names);
        if (live) {
            Object deploy = Bundle.InfraDesigner_deployOption();
            Object cancel = Bundle.InfraDesigner_cancelOption();
            // Cancel is the DEFAULT button (Enter/Space), so a reflexive
            // keypress on the plan-review dialog never fires a live
            // multi-resource deploy. setValue() writes only `value`, not
            // the default button — the constructor's initialValue is the
            // only seam that moves it (v1.98.0, ledger 53).
            DialogDescriptor dd = new DialogDescriptor(new JScrollPane(area), title, true,
                    new Object[]{deploy, cancel}, cancel,
                    DialogDescriptor.DEFAULT_ALIGN, null, null);
            // v2.97.0 (the l10n arc): the option is a Bundle value, not an
            // interned literal, so identity is no longer a safe comparison
            if (!deploy.equals(DialogDisplayer.getDefault().notify(dd))) {
                return;
            }
        } else {
            DialogDescriptor dd = new DialogDescriptor(new JScrollPane(area), title);
            dd.setOptions(new Object[]{Bundle.InfraDesigner_closeOption()});
            DialogDisplayer.getDefault().notify(dd);
            return;
        }
        window.runExclusive(window.deployButton, () -> {
            StringBuilder log = new StringBuilder("NMOX deploy " + java.time.LocalDateTime.now() + "\n");
            boolean ok = client.execute(plan, window.graph, (node, message) -> {
                if (node != null) {
                    // status updates land on the EDT, same as drift/destroy
                    SwingUtilities.invokeLater(() -> window.graph.setStatus(node, message));
                    log.append("  ").append(node.kind.getDisplayName())
                            .append(" ").append(node.label).append(": ").append(message).append('\n');
                }
            });
            writeDeployLog(log.toString());
            SwingUtilities.invokeLater(() -> {
                window.save();
                if (ok) {
                    info(Bundle.InfraDesigner_deployComplete());
                } else {
                    error(Bundle.InfraDesigner_deployStopped());
                }
            });
        });
    }

    /**
     * Provider-aware sync: every cloud with a token, sequentially, off
     * the EDT. One provider's failure never aborts the others; the
     * completion dialog reports per-provider counts honestly.
     */
    void syncFromCloud() {
        java.util.Set<CloudProvider> syncing =
                DigitalOceanClient.providersToSync(
                        hasToken);
        if (syncing.isEmpty()) {
            info(Bundle.InfraDesigner_noTokenYet());
            return;
        }
        window.runExclusive(window.syncButton, () -> {
            // a three-provider sync can run many seconds: a real
            // ProgressHandle in the status line, ticking per provider
            // (debt #34). No Cancellable — syncAll has no interrupt seam.
            org.netbeans.api.progress.ProgressHandle progress =
                    org.netbeans.api.progress.ProgressHandle.createHandle(
                            Bundle.InfraDesigner_syncProgress(syncing.stream()
                                    .map(CloudProvider::displayName)
                                    .collect(java.util.stream.Collectors.joining("/"))));
            progress.start();
            java.util.Map<CloudProvider,
                    DigitalOceanClient.SyncOutcome> outcomes;
            try {
                outcomes = client.syncAll(syncing, window.graph, provider -> {
                    progress.progress(Bundle.InfraDesigner_syncFromProvider(provider.displayName()));
                    SwingUtilities.invokeLater(() -> org.openide.awt.StatusDisplayer.getDefault()
                            .setStatusText(Bundle.InfraDesigner_syncFromProvider(provider.displayName())));
                });
            } finally {
                progress.finish();
            }
            SwingUtilities.invokeLater(() -> {
                window.canvas.fit();
                window.save();
                StringBuilder summary = new StringBuilder();
                boolean anyFailed = false;
                boolean firstCount = true;
                for (var entry : outcomes.entrySet()) {
                    if (summary.length() > 0) {
                        summary.append("  ·  ");
                    }
                    summary.append(entry.getKey().displayName()).append(": ");
                    var outcome = entry.getValue();
                    if (outcome.failed()) {
                        anyFailed = true;
                        summary.append(Bundle.InfraDesigner_syncFailed(outcome.error()));
                    } else {
                        summary.append(outcome.imported());
                        if (firstCount) {
                            summary.append(' ').append(outcome.imported() == 1
                                    ? Bundle.InfraDesigner_syncNodeSingular()
                                    : Bundle.InfraDesigner_syncNodePlural());
                            firstCount = false;
                        }
                    }
                }
                org.openide.awt.StatusDisplayer.getDefault()
                        .setStatusText(Bundle.InfraDesigner_syncFinished());
                if (anyFailed) {
                    error(Bundle.InfraDesigner_syncWithFailures(summary));
                } else {
                    info(Bundle.InfraDesigner_syncImported(summary));
                }
            });
        });
    }

    /** The drift check: designed vs actual, node by node. */
    void refreshDrift() {
        window.runExclusive(window.refreshButton, () -> {
            try {
                java.util.List<InfraNode> notFound = client.refreshDrift(window.graph, (node, status) ->
                        SwingUtilities.invokeLater(() -> window.graph.setStatus(node, status)));
                SwingUtilities.invokeLater(() -> {
                    // 3.4: a 404 is "not in the account these tokens reach";
                    // the links are forgotten only when the user says so
                    if (!notFound.isEmpty() && confirm(notFoundQuestion(notFound),
                            Bundle.InfraDesigner_notFoundTitle())) {
                        forgetCloudLinks(notFound);
                    } else if (!notFound.isEmpty()) {
                        org.openide.awt.StatusDisplayer.getDefault().setStatusText(
                                org.nmox.studio.core.util.PlainStatus.text(
                                        Bundle.InfraDesigner_notFoundKept()));
                    }
                    window.save();
                });
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> error(Bundle.InfraDesigner_refreshFailed(ex.getMessage())));
            }
        });
    }

    /** The Refresh question (3.4): how many, which, and what forgetting means. Pure. */
    static String notFoundQuestion(java.util.List<InfraNode> notFound) {
        java.util.List<String> labels = new java.util.ArrayList<>();
        for (InfraNode node : notFound) {
            labels.add(node.label);
        }
        return Bundle.InfraDesigner_notFoundConfirm(notFound.size(), String.join(", ", labels))
                + "\n\n" + Bundle.InfraDesigner_notFoundAdvice();
    }

    /**
     * EDT, after the user said yes: the only place a Refresh severs a link
     * to a live resource. Before 3.4 the drift check nulled every 404'd
     * {@code doId} itself, and the designer saved it.
     */
    static void forgetCloudLinks(java.util.List<InfraNode> notFound) {
        for (InfraNode node : notFound) {
            node.doId = null;
        }
    }

    /**
     * One decision, whole stack: name every deployed resource and the
     * monthly bill it carries, then tear down in reverse dependency
     * order. The design stays on the canvas, ready to deploy again.
     */
    void destroyStack() {
        java.util.List<InfraNode> order = DeployPlanner.teardownOrder(window.graph);
        if (order.isEmpty()) {
            info(Bundle.InfraDesigner_nothingToDestroy());
            return;
        }
        double monthly = 0;
        StringBuilder names = new StringBuilder();
        for (InfraNode node : order) {
            monthly += node.monthlyUsd();
            names.append("  ").append(Bundle.InfraDesigner_destroyRow(
                    node.kind.getDisplayName(), node.label)).append('\n');
        }
        String money = org.nmox.studio.core.util.Numbers.display(monthly, 2);
        String question = order.size() == 1
                ? Bundle.InfraDesigner_destroyStackQuestionOne(money)
                : Bundle.InfraDesigner_destroyStackQuestion(
                        String.valueOf(order.size()), money);
        boolean go = confirm(question + "\n\n" + names + "\n"
                + Bundle.InfraDesigner_destroyStackNote(),
                Bundle.InfraDesigner_destroyStackTitle());
        if (!go) {
            return;
        }
        window.runExclusive(window.destroyStackButton, () -> {
            int failures = client.destroyAll(order, (node, status) ->
                    SwingUtilities.invokeLater(() -> window.graph.setStatus(node, status)));
            SwingUtilities.invokeLater(() -> {
                window.save();
                if (failures > 0) {
                    error(Bundle.InfraDesigner_destroyFailures(String.valueOf(failures)));
                }
            });
        });
    }

    // ---- platform dialogs (parented, keyboard-correct, consistent chrome) ----

    private void info(String message) {
        DialogDisplayer.getDefault().notify(new NotifyDescriptor.Message(
                org.nmox.studio.core.util.PlainDialogs.plain(message,
                        Bundle.InfraDesigner_messageName()), NotifyDescriptor.INFORMATION_MESSAGE));
    }

    private void error(String message) {
        DialogDisplayer.getDefault().notify(new NotifyDescriptor.Message(
                org.nmox.studio.core.util.PlainDialogs.plain(message,
                        Bundle.InfraDesigner_messageName()), NotifyDescriptor.ERROR_MESSAGE));
    }

    /**
     * A destructive confirmation whose DEFAULT button is the safe one
     * (No), so a reflexive Enter or Space never destroys a paid cloud
     * resource. {@code NotifyDescriptor.Confirmation} hard-codes
     * {@code initialValue = OK_OPTION}, and {@code setValue} writes only
     * {@code value}, not {@code defaultValue} — the only seam that moves
     * the default button is the full {@code NotifyDescriptor}
     * constructor's {@code initialValue} argument (v1.98.0, ledger 53).
     */
    private boolean confirm(String message, String title) {
        NotifyDescriptor d = new NotifyDescriptor(org.nmox.studio.core.util.PlainDialogs.plain(
                message, Bundle.InfraDesigner_messageName()), title,
                NotifyDescriptor.YES_NO_OPTION, NotifyDescriptor.WARNING_MESSAGE,
                new Object[]{NotifyDescriptor.YES_OPTION, NotifyDescriptor.NO_OPTION},
                NotifyDescriptor.NO_OPTION);
        return DialogDisplayer.getDefault().notify(d) == NotifyDescriptor.YES_OPTION;
    }

    /** Appends a deploy run to .nmox/deploy-log beside the aimed project. */
    private void writeDeployLog(String entry) {
        writeDeployLog(InfraDesignerTopComponent.aimedDir(), entry);
    }

    /** Appends to {@code root}/.nmox/deploy-log; off the EDT, a courtesy that never throws. */
    static void writeDeployLog(java.io.File root, String entry) {
        try {
            if (root == null) {
                return;
            }
            java.io.File dir = new java.io.File(root, ".nmox");
            java.nio.file.Files.createDirectories(dir.toPath());
            java.nio.file.Files.writeString(new java.io.File(dir, "deploy-log").toPath(),
                    entry + "\n", java.nio.charset.StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.CREATE,
                    java.nio.file.StandardOpenOption.APPEND);
        } catch (Exception ex) {
            // a log is a courtesy, never a blocker
        }
    }

    /** The node menu's own destroy: one resource, asked about by name. */
    void destroyNode(InfraNode node) {
        if (confirm(Bundle.InfraDesigner_destroyNodeQuestion(
                node.kind.getDisplayName(), node.label,
                node.kind.provider().displayName()),
                Bundle.InfraDesigner_destroyNodeTitle())) {
            // the menu item dies with the menu, so there is no button to
            // grey — the lane's throughput 1 still serializes repeated clicks
            window.runExclusive(null, () -> {
                try {
                    client.destroy(node);
                    SwingUtilities.invokeLater(() -> {
                        window.graph.setStatus(node, Bundle.InfraDesigner_statusDestroyed());
                        window.save();
                    });
                } catch (Exception ex) {
                    SwingUtilities.invokeLater(() ->
                            window.graph.setStatus(node, Bundle.InfraDesigner_statusDestroyFailed(
                                    ex.getMessage())));
                }
            });
        }
    }
}
