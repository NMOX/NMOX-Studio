package org.nmox.studio.apiclient.ui;

import java.awt.Color;
import java.io.File;
import java.util.List;
import org.nmox.studio.apiclient.api.ApiResponse;
import org.nmox.studio.apiclient.model.ApiModel.Collection;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.ui.SendPath.Answer;
import org.nmox.studio.apiclient.ui.SendPath.Landing;
import org.openide.util.NbBundle.Messages;

import static org.nmox.studio.apiclient.ui.ApiClientTopComponent.FAIL_RED;
import static org.nmox.studio.apiclient.ui.ApiClientTopComponent.OK_GREEN;

/**
 * Runs a collection: its requests one after the other, each through the one
 * send ({@link SendPath}), so whatever stops or asks about a single send
 * does so here. A run belongs to the workspace it was started in: an answer
 * that arrives when the window's {@code run} is another one lands nowhere.
 * Everything here is on the event thread.
 */
@Messages({
    "ApiClientTopComponent_runTab=Run",
    "# {0} - which request, counted from 1",
    "# {1} - how many the collection has",
    "# {2} - the request's name",
    "ApiClientTopComponent_runAt=Sending {0,number,0} of {1,number,0}: {2}",
    "# {0} - the collection's name",
    "ApiClientTopComponent_runEmpty=The collection \"{0}\" has no requests to run.",
    "ApiClientTopComponent_runBusy=A request is still being sent. Wait for it, or press Cancel, and run the collection then.",
    "# {0} - the collection's name",
    "# {1} - how many passed",
    "# {2} - how many the collection has",
    "ApiClientTopComponent_runDone={0}: {1,number,0} of {2,number,0} passed",
    "ApiClientTopComponent_runSelectFirst=Select a collection first, or one of its requests.",
    "# {0} - the collection's name",
    "ApiClientTopComponent_runDropped=The run of \"{0}\" was stopped, because the workspace was loaded again."
})
final class CollectionRunner {

    private final ApiClientTopComponent window;

    CollectionRunner(ApiClientTopComponent window) {
        this.window = window;
    }

    /** EDT. The name of the request a run is sending, for a question it asks. */
    String asking = "";

    /**
     * EDT. Runs the collection the selection is in, and with no selection
     * none: "the first one" is a fine place to add a request to and no
     * answer to "send everything". A right-click on empty space and every
     * Delete leave nothing selected, and a review saw a DELETE sent from a
     * collection the person was not in.
     */
    void runSelected() {
        Collection c = window.tree.isSelectionEmpty() ? null : window.collections.selectedCollection();
        if (c == null) {
            org.openide.awt.StatusDisplayer.getDefault().setStatusText(Bundle.ApiClientTopComponent_runSelectFirst());
        } else {
            runCollection(c);
        }
    }

    /**
     * EDT. Sends every request of a collection, one after the other, each
     * through {@link SendPath#dispatch}: whatever would stop or ask about a single
     * send does so here too.
     */
    void runCollection(Collection collection) {
        if (collection == null) {
            return;
        }
        // `sending` and not the task: a finished task's answer may still be on its way here
        if (window.run != null || window.sending) {
            org.openide.awt.StatusDisplayer.getDefault().setStatusText(Bundle.ApiClientTopComponent_runBusy());
            return;
        }
        if (collection.requests.isEmpty()) {
            window.verdict(Bundle.ApiClientTopComponent_runEmpty(collection.name), Color.GRAY);
            return;
        }
        window.commitEdits();
        window.run = new org.nmox.studio.apiclient.api.CollectionRun(window.workspace, collection);
        window.runPanel.show(List.of());
        if (window.responseTabs.indexOfComponent(window.runPanel) < 0) {
            window.responseTabs.addTab(Bundle.ApiClientTopComponent_runTab(), window.runPanel);
        }
        window.responseTabs.setSelectedComponent(window.runPanel);
        window.sendButton.setText(Bundle.ApiClientTopComponent_cancel());
        runNext();
    }

    private void runNext() {
        org.nmox.studio.apiclient.api.CollectionRun mine = window.run;
        Request live = mine.next();
        window.runPanel.show(mine.rows());
        if (live == null) {
            endRun();
            return;
        }
        window.verdict(Bundle.ApiClientTopComponent_runAt(mine.rows().size() + 1, mine.total(), live.name), Color.GRAY);
        asking = live.name;
        File from = window.boundDir();
        org.nmox.studio.apiclient.model.ApiModel.Workspace asked = window.workspace;
        window.sendPath.send(live, mine.environment(), new Landing() {
            @Override
            public void refused(String why, boolean byThePerson) {
                goOn(() -> {
                    mine.refused(live, why);
                    if (byThePerson) {
                        // the next request would very likely ask the same: no means no more
                        mine.stop();
                    }
                });
            }

            @Override
            public void waiting(String what) {
                if (window.run == mine) {
                    window.verdict(what, Color.GRAY);
                }
            }

            @Override
            public void answered(Answer a) {
                remember(a.sent(), a.response().reached() ? a.response().status() : 0, a.response().millis());
                goOn(() -> mine.answered(live, a.response(), a.results(), a.notFollowed()));
            }

            @Override
            public void broke(Request sent, String message) {
                remember(sent, 0, 0);
                goOn(() -> mine.answered(live, ApiResponse.failure(0, message), List.of(), null));
            }

            /** What went out is in the history of the project it went out from, whether or not the run or the project is still there. */
            private void remember(Request sent, int status, long millis) {
                window.recordHistory(sent, status, millis, from, asked, () -> { });
            }

            private void goOn(Runnable told) {
                if (window.run == mine) { // else the window has moved on to another workspace
                    told.run();
                    runNext();
                }
            }
        });
    }

    /** EDT. The run is over: says how it went. Its rows stay until the next one. */
    void endRun() {
        org.nmox.studio.apiclient.api.CollectionRun over = window.run;
        if (over == null) {
            return;
        }
        window.run = null;
        window.runPanel.show(over.rows());
        window.sendButton.setText(Bundle.ApiClientTopComponent_send());
        window.verdict(over.cutShort()
                ? Bundle.ApiClientTopComponent_runStopped(over.name(), over.sent(), over.total(), over.passed())
                : Bundle.ApiClientTopComponent_runDone(over.name(), over.passed(), over.total()),
                over.passed() == over.total() ? OK_GREEN : FAIL_RED);
    }

    /** EDT. Results belong to the workspace they were made in; a run under way ends with it. */
    void dropRun() {
        window.responseTabs.remove(window.runPanel);
        window.runPanel.show(List.of());
        if (window.run == null) {
            return;
        }
        String name = window.run.name();
        abandonRun();
        window.sendButton.setText(Bundle.ApiClientTopComponent_send());
        org.openide.awt.StatusDisplayer.getDefault().setStatusText(
                org.nmox.studio.core.util.PlainStatus.text(Bundle.ApiClientTopComponent_runDropped(name)));
    }

    /**
     * EDT. Nothing more of the run is sent, and what is out lands nowhere.
     * The task is let go of as well: a worker that a keychain prompt holds
     * does not hear the cancel, and the next Send must be a send.
     */
    void abandonRun() {
        window.run.stop();
        window.run = null;
        if (window.inFlight != null) {
            window.inFlight.cancel();
            window.inFlight = null;
        }
    }
}
