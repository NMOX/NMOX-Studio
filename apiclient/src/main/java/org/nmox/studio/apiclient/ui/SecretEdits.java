package org.nmox.studio.apiclient.ui;

import java.io.File;
import javax.swing.SwingUtilities;
import org.nmox.studio.apiclient.api.WorkspaceIO;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;
import org.openide.util.NbBundle.Messages;
import org.openide.util.RequestProcessor;

import static org.nmox.studio.apiclient.ui.ApiClientTopComponent.FAIL_RED;

/**
 * An edit to an environment's secret variables, carried from the model to
 * the keychain and the file in the one order that can lose nothing: the
 * keychain takes the values, the file is written, and only then are values
 * removed. While the first step runs, the window's {@code secretHold} is
 * above zero, and saves and reloads wait here for it to end.
 */
@Messages({
    // {0} is a list of variable names
    "ApiClientTopComponent_secretsNotKept=The values set in this edit were not kept: {0}. Set them again.",
    // {1} is a list of variable names
    "ApiClientTopComponent_importReadOnly=Not imported. This import brings secret variables ({1}), and they cannot be stored while {0} is read-only here: that file keeps their names.",
    "ApiClientTopComponent_secretsFileFailed={0} could not be written, so the change to the secret variables is on screen only.",
    "ApiClientTopComponent_secretsFileRefused={0} had changed on disk, so the change to the secret variables was not written. The file was read again as it is now.",
    "ApiClientTopComponent_secretsStillThere=Nothing was removed from this machine’s keychain. These secret variables still have their values there: {0}.",
    "ApiClientTopComponent_secretsStoredAnyway=The values set in this edit are in this machine’s keychain: {0}.",
    "ApiClientTopComponent_secretsKeychainFailed=The change to the secret variables could not be stored on this machine, so it was not applied and the file was not written.",
    // {0} is the variables as typed in a request: '{{'api_key'}}'
    "ApiClientTopComponent_secretsNotGiven=Nothing was changed: this machine’s keychain gave no value for {0}, which this rename needs. Unlock the keychain, or allow the access, and try again."
})
final class SecretEdits {

    private final ApiClientTopComponent window;

    SecretEdits(ApiClientTopComponent window) {
        this.window = window;
    }

    /**
     * Every keychain call a secret variable makes runs here: one thread, so
     * one edit's three steps finish before the next edit's first. It is NOT
     * the save lane (the event thread drains that one before a reload, and
     * a keychain call can sit behind an OS prompt), and the event thread
     * never waits on it.
     */
    static final RequestProcessor KEYCHAIN = new RequestProcessor("API Studio keychain", 1);

    /** How long a secret edit waits for its own file write before it gives up and deletes nothing. */
    private static final int WRITE_WAIT_SECONDS = 30;
    /** EDT-confined: a save was wanted during the hold. */
    boolean saveHeld;
    /** EDT-confined: what waits for the hold to end, in order. */
    final java.util.List<Runnable> afterHold = new java.util.ArrayList<>();

    /** EDT. Runs now, or as soon as no secret edit is between the keychain and the file. */
    void whenSecretsSettle(Runnable work) {
        if (window.secretHold > 0) {
            afterHold.add(work);
        } else {
            work.run();
        }
    }

    /**
     * EDT, after the model took an edit to an environment's secrets. The
     * edit is finished in three steps, in this order, and the middle one is
     * not the debounce's (a secret's edit is written NOW):
     * <ol>
     * <li>keychain lane: {@code SecretVariables.store}, the half that only
     *     adds (new values, a renamed secret's copy);</li>
     * <li>the file write, through {@link ApiClientTopComponent#save} like any other;</li>
     * <li>keychain lane, ONLY if that write succeeded:
     *     {@code SecretVariables.finish}, the deletes.</li>
     * </ol>
     * The first cut did the keychain's whole half first and let the file
     * follow 800 ms later. A review measured what that cost: a secret made
     * plain while the file had changed on disk was deleted, the write was
     * refused, and the reload brought the secret back with no value. Now a
     * write that is refused or fails deletes nothing, and the strip says
     * where the values are.
     *
     * <p>The caller has already refused a read-only workspace, in words.
     */
    void commitSecrets(Environment env,
            java.util.List<org.nmox.studio.apiclient.api.SecretVariables.Op> ops) {
        if (env == null || ops.isEmpty()) {
            window.touch();
            return;
        }
        Workspace edited = window.workspace;
        File dir = window.boundDir();
        String environmentId = env.id;
        window.saveDebounce.stop();
        window.secretHold++;
        KEYCHAIN.post(() -> {
            org.nmox.studio.apiclient.api.SecretVariables.Pending stored = null;
            String why = Bundle.ApiClientTopComponent_secretsKeychainFailed();
            try {
                stored = org.nmox.studio.apiclient.api.SecretVariables.store(dir, environmentId, ops);
            } catch (org.nmox.studio.apiclient.api.SecretVariables.NotGivenException locked) {
                why = Bundle.ApiClientTopComponent_secretsNotGiven(locked.names());
            } catch (RuntimeException ex) {
                // the class only: a message could quote what it was storing
                java.util.logging.Logger.getLogger(ApiClientTopComponent.class.getName()).log(
                        java.util.logging.Level.WARNING,
                        "API Studio could not store a secret variable: {0}", ex.getClass().getName());
            }
            org.nmox.studio.apiclient.api.SecretVariables.Pending pending = stored;
            String notStored = why;
            java.util.concurrent.CompletableFuture<Written> written = new java.util.concurrent.CompletableFuture<>();
            SwingUtilities.invokeLater(() -> {
                try {
                    if (pending == null) {
                        // The model says "secret" for a value the keychain
                        // does not hold. Nothing of it may reach the file:
                        // not the save the debounce wanted during the hold
                        // (a keychain prompt can outlast 800 ms), and not
                        // anything queued behind this edit. So the held
                        // save is dropped and the reload goes FIRST.
                        window.saveDebounce.stop();
                        saveHeld = false;
                        afterHold.add(0, () -> {
                            if (window.workspace == edited) {
                                window.loadWorkspace();
                            }
                            window.verdict(notStored, FAIL_RED);
                        });
                        written.complete(Written.NOT_STORED);
                    } else if (window.workspace != edited || window.workspaceReadOnly) {
                        written.complete(Written.REFUSED); // cannot happen while the hold defers reloads; the floor
                    } else {
                        window.saveNow(written);
                    }
                } finally {
                    releaseSecretHold();
                }
            });
            Written outcome;
            try {
                outcome = written.get(WRITE_WAIT_SECONDS, java.util.concurrent.TimeUnit.SECONDS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                outcome = Written.FAILED;
            } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException lost) {
                outcome = Written.FAILED;
            }
            if (pending == null) {
                return; // said, and the workspace read again, on the EDT above
            }
            if (outcome == Written.WRITTEN) {
                org.nmox.studio.apiclient.api.SecretVariables.finish(pending);
                return;
            }
            Written how = outcome;
            if (!WorkspaceIO.holdsEnvironment(dir, environmentId)) {
                // The file has no record of this environment's id (its first
                // secret was this edit), so the id is minted again at the
                // next load and nothing would ever read what was stored
                // under this one. A review measured the old notice telling a
                // person the value was "in this machine's keychain". It is
                // taken back out, and the notice says to set it again.
                java.util.List<String> gone = org.nmox.studio.apiclient.api.SecretVariables.discard(pending);
                java.util.List<String> still = new java.util.ArrayList<>(pending.stored());
                still.removeAll(gone);
                SwingUtilities.invokeLater(() -> secretsNotWritten(how, java.util.List.of(), still, gone));
                return;
            }
            if (outcome == Written.REFUSED) {
                org.nmox.studio.apiclient.api.SecretVariables.undo(pending);
            }
            java.util.List<String> kept = pending.leaving();
            java.util.List<String> set = org.nmox.studio.apiclient.api.SecretVariables.storedAnyway(
                    pending, outcome == Written.REFUSED);
            SwingUtilities.invokeLater(() -> secretsNotWritten(how, kept, set, java.util.List.of()));
        });
    }

    /** What became of the file write a secret edit was waiting for. */
    enum Written {
        /** The file holds the edit. */
        WRITTEN,
        /** The file had changed on disk, or is read-only: nothing was written and the workspace was read again. */
        REFUSED,
        /** The write threw, or never reported. The edit is still on screen. */
        FAILED,
        /** The keychain half itself failed, so no write was tried. */
        NOT_STORED
    }

    /** EDT. The hold ends: the save a held edit wanted goes out, then whatever waited for it. */
    private void releaseSecretHold() {
        if (--window.secretHold > 0) {
            return;
        }
        if (saveHeld) {
            saveHeld = false;
            window.saveWorkspace();
        }
        java.util.List<Runnable> waiting = new java.util.ArrayList<>(afterHold);
        afterHold.clear();
        waiting.forEach(Runnable::run);
    }

    /**
     * EDT. A secret edit's file write did not happen, so nothing was
     * removed from the keychain; this says so, and names the secrets whose
     * values are therefore still there (the ones the edit removed, renamed
     * or made plain) and the ones it gave a value, which the keychain
     * holds whatever became of the file; or, for an environment the file
     * has no id for, the ones whose values were NOT kept ({@code notKept}).
     */
    private void secretsNotWritten(Written outcome, java.util.List<String> kept, java.util.List<String> set,
            java.util.List<String> notKept) {
        if (outcome == Written.REFUSED && kept.isEmpty() && set.isEmpty() && notKept.isEmpty()) {
            return; // writeRefused has said the edit was not written, and nothing else is true
        }
        StringBuilder text = new StringBuilder(outcome == Written.REFUSED
                ? Bundle.ApiClientTopComponent_secretsFileRefused(WorkspaceIO.FILENAME)
                : Bundle.ApiClientTopComponent_secretsFileFailed(WorkspaceIO.FILENAME));
        if (!notKept.isEmpty()) {
            text.append(' ').append(Bundle.ApiClientTopComponent_secretsNotKept(String.join(", ", notKept)));
        }
        if (!kept.isEmpty()) {
            text.append(' ').append(Bundle.ApiClientTopComponent_secretsStillThere(String.join(", ", kept)));
        }
        if (!set.isEmpty()) {
            text.append(' ').append(Bundle.ApiClientTopComponent_secretsStoredAnyway(String.join(", ", set)));
        }
        window.verdict(text.toString(), FAIL_RED);
        window.secretNotice.accept(Bundle.ApiClientTopComponent_cannotSave(), text.toString());
    }

    /** Off the EDT: behind every keychain task queued so far. False when the wait ran out. */
    static boolean awaitKeychain() {
        try {
            return KEYCHAIN.post(() -> { }).waitFinished((WRITE_WAIT_SECONDS + 5) * 1000L);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /**
     * EDT. Why a read-only workspace takes no change to a secret variable,
     * said before anything is dropped. A secret's NAME is kept in the file
     * that cannot be written here, so a value stored now would belong to a
     * name that exists nowhere; a review measured the old behaviour (the
     * keychain call was skipped without a word, the import report said
     * "stored", and Send went out with the old value).
     */
    void refuseSecretsReadOnly(String text) {
        window.verdict(text, FAIL_RED);
        window.secretNotice.accept(window.readOnlyText, text);
    }

    /** EDT. True, having said why, when this import would store a secret in a workspace that cannot be written. */
    boolean refusedReadOnly(java.util.List<String> importedSecrets) {
        if (!window.workspaceReadOnly || importedSecrets.isEmpty()) {
            return false;
        }
        refuseSecretsReadOnly(Bundle.ApiClientTopComponent_importReadOnly(
                WorkspaceIO.FILENAME, String.join(", ", importedSecrets)));
        return true;
    }
}
