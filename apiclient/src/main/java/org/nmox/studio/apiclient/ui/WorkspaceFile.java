package org.nmox.studio.apiclient.ui;

import java.io.File;
import java.util.Map;
import javax.swing.SwingUtilities;
import org.nmox.studio.apiclient.api.WorkspaceIO;
import org.nmox.studio.apiclient.model.ApiModel.Collection;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;
import org.openide.util.NbBundle.Messages;

import static org.nmox.studio.apiclient.ui.ApiClientTopComponent.balloon;

/**
 * API Studio's workspace file as it is READ: what a load found on disk, the
 * words for a file that must not be written, and what a workspace is before
 * anybody edited it. Nothing here writes, and nothing here holds state: the
 * window binds what these return ({@code ApiClientTopComponent.applyWorkspace})
 * and owns the write, its lane and its stamps.
 */
@Messages({
    // the first-run workspace a project gets when it has no
    // .nmoxapi.json yet; base_url stays an identifier and is not here
    "ApiClientTopComponent_starterCollection=My API",
    "ApiClientTopComponent_starterRequest=Health check",
    "ApiClientTopComponent_starterEnvironment=Local",
    "# {0} - the sample request's address",
    "# {1} - the name of the variable in the environment",
    "ApiClientTopComponent_starterExpects=This sample request asks {0} and expects a server of yours there. Start one, or change {1} in the environment.",
    "ApiClientTopComponent_couldNotRead=Couldn''t read {0} — starting empty",
    "ApiClientTopComponent_backupKept=The unreadable original was kept at {0}.",
    "ApiClientTopComponent_workspaceReadOnly={0} could not be read — the workspace is read-only so nothing overwrites it",
    // 3.4: a teammate's merge left git's markers in the file; nothing is written until it is resolved
    "ApiClientTopComponent_workspaceConflicted={0} has unresolved merge conflicts — resolve them in git; NMOX Studio won’t write it until then",
    "ApiClientTopComponent_workspaceNewer={0} was written by a newer NMOX Studio — it is read-only here so nothing it holds is lost"
})
final class WorkspaceFile {

    private WorkspaceFile() {
    }

    /** EDT: every request id of a workspace, in file order. */
    static java.util.List<String> requestIds(Workspace w) {
        java.util.List<String> ids = new java.util.ArrayList<>();
        if (w != null) {
            for (Collection c : w.collections) {
                for (Request r : c.requests) {
                    ids.add(r.id);
                }
            }
        }
        return ids;
    }

    /**
     * Disk half of a load — safe off the EDT.
     *
     * <p>The outcome travels to {@link ApiClientTopComponent#applyWorkspace} whole, because the
     * one fact the EDT half cannot work out for itself is whether the file
     * was READ. This used to return a bare workspace and swallow every
     * failure into {@link #starterWorkspace()}: an unreadable
     * {@code .nmoxapi.json} arrived looking exactly like a fresh project,
     * the studio stamped it as its own, and the next edit wrote the starter
     * over it.
     */
    static Loaded readWorkspace(File dir) {
        long began = org.nmox.studio.core.util.SinceRead.begins();
        // before the read: a pull that lands during it stays somebody else's
        org.nmox.studio.core.util.SelfWriteTracker.Stamp seen =
                org.nmox.studio.core.util.SelfWriteTracker.Stamp.of(new File(dir, WorkspaceIO.FILENAME));
        WorkspaceIO.LoadOutcome outcome = WorkspaceIO.loadGuarded(dir);
        // one person's history and active environment (3.4), read on the
        // same thread as the shared file and applied on the EDT with it
        String personal = org.nmox.studio.core.util.PersonalState.read(
                dir, WorkspaceIO.PERSONAL_STUDIO);
        if (outcome.conflicted()) {
            SwingUtilities.invokeLater(() -> balloon(
                    Bundle.ApiClientTopComponent_workspaceConflicted(WorkspaceIO.FILENAME),
                    null, false, null));
        } else if (outcome.newerFormat()) {
            SwingUtilities.invokeLater(() -> balloon(
                    Bundle.ApiClientTopComponent_workspaceNewer(WorkspaceIO.FILENAME),
                    null, false, null));
        } else if (outcome.backup() != null) {
            // corrupt file: the IO layer copied it aside BEFORE handing us
            // the empty fallback (the next autosave can't clobber it) — say so
            File backup = outcome.backup();
            SwingUtilities.invokeLater(() -> balloon(
                    Bundle.ApiClientTopComponent_couldNotRead(WorkspaceIO.FILENAME),
                    Bundle.ApiClientTopComponent_backupKept(backup.getName()),
                    false, null));
        } else if (outcome.unreadable()) {
            // a different failure and a different promise: nothing was read,
            // so nothing is copied aside and nothing will be written over
            SwingUtilities.invokeLater(() -> balloon(
                    Bundle.ApiClientTopComponent_couldNotRead(WorkspaceIO.FILENAME),
                    Bundle.ApiClientTopComponent_workspaceReadOnly(WorkspaceIO.FILENAME),
                    false, null));
        }
        return new Loaded(outcome, personal, seen, began);
    }

    /** One disk read's result: the shared file's outcome and this person's document, and {@link org.nmox.studio.core.util.SinceRead#begins}. */
    record Loaded(WorkspaceIO.LoadOutcome outcome, String personal, org.nmox.studio.core.util.SelfWriteTracker.Stamp seen,
            long began) {
    }

    /** The sentence the strip keeps while the bound file must not be written. */
    static String readOnlyText(WorkspaceIO.LoadOutcome outcome) {
        if (outcome.conflicted()) {
            return Bundle.ApiClientTopComponent_workspaceConflicted(WorkspaceIO.FILENAME);
        }
        if (outcome.newerFormat()) {
            return Bundle.ApiClientTopComponent_workspaceNewer(WorkspaceIO.FILENAME);
        }
        return Bundle.ApiClientTopComponent_workspaceReadOnly(WorkspaceIO.FILENAME);
    }

    /**
     * The first-run workspace in the reader's own language.
     *
     * <p>The consumer half of the v2.101.0 rule: {@code ApiModel} returns
     * data and knows nothing about words, and the one place a workspace is
     * CREATED reads the bundle. A German walk found this one reading My API
     * / Health check / Local in a fully translated build — English that no
     * l10n gate could see, because it never passed through a bundle at all.
     *
     * <p>Only a NEW workspace is named this way. One already on disk keeps
     * the names it has, because by then they are the user's.
     */
    static Workspace starterWorkspace() {
        return Workspace.starter(Bundle.ApiClientTopComponent_starterCollection(),
                Bundle.ApiClientTopComponent_starterRequest(),
                Bundle.ApiClientTopComponent_starterEnvironment());
    }

    /**
     * EDT, first thing after a read: every token that ARRIVED IN THE FILE is
     * taken off the model, before the first request is selected. Whether it
     * may be used is decided off the EDT ({@link ApiClientTopComponent#reconcileSecrets}); until
     * then the request has the token this machine saved for it, or none.
     * Taken after the selection, the selection's own keychain look-up could
     * see the file's token on the model, skip the read, and leave the
     * request marked as looked up with nothing: the next save would then
     * have cleared the person's own token.
     */
    static Map<Request, String> takeFileTokens(Workspace ws) {
        Map<Request, String> carried = new java.util.LinkedHashMap<>();
        for (var c : ws.collections) {
            for (Request r : c.requests) {
                if (r.authToken != null && !r.authToken.isEmpty()) {
                    carried.put(r, r.authToken);
                    r.authToken = "";
                }
            }
        }
        return carried;
    }

    /**
     * The active environment is one person's choice, so a teammate's clone
     * arrives with none (3.4). The combo shows the first environment in
     * that case, so the workspace resolves {@code {{vars}}} against the
     * one on screen instead of against nothing.
     */
    static void adoptDefaultEnvironment(Workspace w) {
        if (w.active() == null && !w.environments.isEmpty()) {
            w.activeEnvironment = w.environments.get(0).name;
        }
    }
}
