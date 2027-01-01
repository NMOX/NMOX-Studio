package org.nmox.studio.dbstudio.ui;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import org.nmox.studio.dbstudio.engine.ApplyOutcome;
import org.nmox.studio.dbstudio.engine.ApplyTicket;
import org.nmox.studio.dbstudio.engine.DbBackend;
import org.nmox.studio.dbstudio.engine.EditGate;
import org.nmox.studio.dbstudio.engine.EditSession;
import org.nmox.studio.dbstudio.engine.ExplainQueries;
import org.nmox.studio.dbstudio.engine.QueryResult;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.nmox.studio.dbstudio.model.TableInfo;
import org.openide.util.NbBundle.Messages;

import static org.nmox.studio.dbstudio.ui.DbStudioTopComponent.FAIL_RED;
import static org.nmox.studio.dbstudio.ui.DbStudioTopComponent.OK_GREEN;
import static org.nmox.studio.dbstudio.ui.DbStudioTopComponent.engineLabel;
import static org.nmox.studio.dbstudio.ui.DbStudioTopComponent.noBackend;

/**
 * What runs on a connection because a person asked: the console's text, its
 * EXPLAIN, and the UPDATEs of an edited grid. Each has its own ticket before
 * Cancel is lit, runs on its connection's lane, and reports to the event
 * thread; the grids that come back carry the edit gate's verdict.
 *
 * <p>Which connections there are, and which are leaving, is the window's:
 * a run asks it for a backend, and an Apply takes the one it holds or none.
 */
@Messages({
    "DbStudioTopComponent_runEndedElsewhere=What you ran in {0} has ended; its results are not shown in this project",
    "DbStudioTopComponent_runEndedElsewhereKept=What you ran in {0} has ended; its results are not shown in this project, and the run is in that project''s history",
    "DbStudioTopComponent_consoleEmpty=Console is empty — type a query first",
    "DbStudioTopComponent_nothingToRun=Nothing to run",
    "DbStudioTopComponent_running=Running…",
    "DbStudioTopComponent_runInFlightRetry=A run is in flight — try again when it finishes",
    "DbStudioTopComponent_applying=Applying {0,number,0} update(s)…",
    "DbStudioTopComponent_appliedRefreshed=Applied {0,number,0} update(s) — grid refreshed"
})
final class StatementRuns {

    private final DbStudioTopComponent window;
    /** The window's own: at most one live backend per connection id. */
    private final Map<String, DbBackend> backends;

    StatementRuns(DbStudioTopComponent window, Map<String, DbBackend> backends) {
        this.window = window;
        this.backends = backends;
    }

    /** EDT. {@link #applyEdits}, for the grid's Apply button. */
    void apply(JPanel tabPanel, ConnectionSpec spec, TabContent content, EditableResultsModel model) {
        applyEdits(tabPanel, spec, content, model);
    }

    void run() {
        if (ConsoleMimes.isPlaceholderOrBlank(window.console.getText())) {
            window.status(Bundle.DbStudioTopComponent_consoleEmpty(), Color.GRAY);
            return;
        }
        runText(window.console.getText());
    }

    /**
     * Runs the engine's EXPLAIN wrapping of the console text through
     * the normal run path — the plan lands in the results tabs like any
     * other statement (and, starting with EXPLAIN, its grid naturally
     * stays read-only).
     */
    void explain() {
        ConnectionSpec spec = window.activeSpec();
        if (spec == null || spec.engine() == null
                || !ExplainQueries.explainable(spec.engine(), window.console.getText())) {
            return; // the button is disabled in these states; belt and braces
        }
        runText(ExplainQueries.explain(spec.engine(), window.console.getText()));
    }

    void runText(String text) {
        if (window.running) {
            return;
        }
        ConnectionSpec spec = window.activeSpec();
        if (spec == null) {
            window.status(Bundle.DbStudioTopComponent_selectConnectionFirst(), FAIL_RED);
            return;
        }
        if (ConsoleMimes.isPlaceholderOrBlank(text)) {
            window.status(Bundle.DbStudioTopComponent_nothingToRun(), FAIL_RED);
            return;
        }
        int limit = (Integer) window.limitSpinner.getValue();
        window.running = true;
        // this run's own Cancel, made before the button is lit: pressed
        // while the connection is still being opened it used to find nothing
        // to cancel, and the statement ran (sixth review of 3.14)
        ApplyTicket ticket = new ApplyTicket(spec.id());
        window.applyTicket = ticket;
        window.refreshActions();
        window.status(Bundle.DbStudioTopComponent_running(), Color.GRAY);
        java.io.File asked = window.boundDir();
        List<org.nmox.studio.dbstudio.io.DbWorkspaceIO.HistoryEntry> before = window.runHistory.persistedHistory;
        long started = System.currentTimeMillis();
        window.lane(spec).post(() -> {
            DbBackend backend;
            List<TabContent> tabs;
            String gaveUp = null;
            try {
                backend = window.backendFor(asked, spec);
                if (backend == null) { // it just left the explorer, or this window
                    tabs = gateAll(null, spec, List.of(failed(noBackend(spec), text)), ticket::cancelled);
                } else {
                    // the run and the gate's questions after it are one piece of work to Cancel
                    try (DbBackend.Work whole = backend.working()) {
                        ticket.runningOn(backend);
                        String openError = null;
                        if (!backend.isOpen() && !ticket.cancelled()) {
                            openError = backend.open();
                            SwingUtilities.invokeLater(window::refreshActions); // Disconnect, from here on
                        }
                        tabs = gateAll(backend, spec, openError != null && !ticket.cancelled()
                                ? List.of(failed(openError, text))
                                : backend.runConsole(text, limit, ticket::cancelled), ticket::cancelled);
                    }
                    gaveUp = backend.gaveUp();
                }
            } finally {
                ticket.reported(); // a close may be waiting on it
            }
            String gone = gaveUp;
            long totalMs = System.currentTimeMillis() - started;
            SwingUtilities.invokeLater(() -> {
                window.running = false;
                clearTicket(ticket);
                window.runHistory.ran(text, engineLabel(spec), asked, before,
                        () -> window.status(Bundle.DbStudioTopComponent_runEndedElsewhereKept(asked.getName()), Color.GRAY));
                if (!asked.equals(window.boundDir())) {
                    // the window reads another project by now: these rows
                    // are not that one's (the connection went when it changed)
                    if (backend != null) {
                        window.leftTheWindow(spec, backend); // closes what was dialled late
                    }
                    window.refreshActions();
                    window.status(Bundle.DbStudioTopComponent_runEndedElsewhere(asked.getName()), Color.GRAY);
                    window.recheckDeferredExternal();
                    return;
                }
                window.results.showResults(spec, tabs, totalMs);
                if (ticket.cancelled() && !tabs.isEmpty()) {
                    // what became of a cancelled script is on its last tab; the first one
                    // holds the driver's word for a closed socket (seen in the 3.16 walk)
                    window.results.resultsTabs.setSelectedIndex(tabs.size() - 1);
                }
                if (backend != null && window.leftTheWindow(spec, backend)) {
                    // edited, disconnected or removed while it ran: what it
                    // read is shown, and is edited on no other connection
                    window.results.connectionGone(spec.id());
                } else if (gone != null) {
                    // the statements had ended; what was given up is a question of the edit gate's
                    window.results.connectionGone(spec.id());
                    window.status(gone, FAIL_RED);
                }
                window.refreshActions(); // the run may have opened the connection
                window.connections.tree.repaint();
                window.recheckDeferredExternal(); // a foreign .nmoxdb.json may have waited on us
            });
        });
    }

    /** The one result of a run that never reached its first statement. */
    private static QueryResult failed(String why, String text) {
        return new QueryResult(List.of(), List.of(), 0, -1, false, 0, why, text);
    }

    /** One result plus its editability verdict — what a results tab shows. */
    record TabContent(QueryResult result, EditGate.Decision decision) {
    }

    /**
     * The editability verdict for each result, computed off-EDT right
     * after the run (metadata lookups ride the still-warm backend).
     * Only result grids get a verdict; updates and errors carry null.
     *
     * @param cancelled whether Cancel was pressed for this run: the grids
     *                  not asked about by then are read-only, and say so
     */
    private List<TabContent> gateAll(DbBackend backend, ConnectionSpec spec,
            List<QueryResult> results, java.util.function.BooleanSupplier cancelled) {
        List<TabContent> tabs = new ArrayList<>();
        for (QueryResult result : results) {
            EditGate.Decision decision = null;
            if (result.isResultSet() && backend != null) {
                List<TableInfo> containers =
                        window.containerCache.getOrDefault(spec.id(), List.of());
                // the backend answers for itself, and one of its answers is
                // whether the connection is DB Studio's own: a Services
                // connection's grids are read-only, and the gate says why
                decision = EditGate.decide(spec.engine(), backend.kind(), result,
                        containers, EditGate.Source.of(backend, cancelled));
            }
            tabs.add(new TabContent(result, decision));
        }
        return tabs;
    }

    /**
     * The Apply gesture: build the UPDATEs (any {@link UpdateBuilder}
     * refusal lands verbatim in the status bar), preview them in a
     * modal dialog, then hand exactly those statements to the backend,
     * which runs them as one transaction and keeps them only when every
     * one changed exactly one row ({@link EditSession#applyTo}). Anything
     * else is a refusal in the status bar, in the words of the outcome it
     * was ({@link ApplyReport}): when nothing was changed the dirty state
     * is kept for retry, and when the table may have been changed the grid
     * is marked out of date instead. Cancel is live while it runs. On
     * success the original query re-runs and the tab refills with fresh
     * truth; the session is gone with the old grid.
     */
    private void applyEdits(JPanel tabPanel, ConnectionSpec spec, TabContent content,
            EditableResultsModel model) {
        if (window.running) {
            window.status(Bundle.DbStudioTopComponent_runInFlightRetry(), FAIL_RED);
            return;
        }
        EditSession session = model.session();
        if (session.stale()) {
            window.status(ApplyReport.chip(session), FAIL_RED); // Apply is disabled then; belt and braces
            return;
        }
        List<String> statements;
        try {
            statements = session.statements(spec.engine());
        } catch (IllegalArgumentException refusal) {
            window.status(refusal.getMessage(), FAIL_RED);
            return;
        }
        if (statements.isEmpty()) {
            return; // Apply is disabled when clean; belt and braces
        }
        if (!ApplyPreviewDialog.confirm(statements, session.dirtyRowCount(),
                session.table().name(), session.undo())) {
            return;
        }
        int limit = (Integer) window.limitSpinner.getValue();
        window.running = true;
        // Apply holds a transaction, and a statement of its own can wait on
        // a lock someone else holds: Cancel is the way out (3.14 review,
        // measured on PostgreSQL: Run and Apply disabled, nothing to press)
        // This Apply's own Cancel, made before the button is enabled and
        // kept until the Apply reports: a Cancel pressed while the worker
        // is still on its way to the driver is not forgotten
        ApplyTicket ticket = new ApplyTicket(spec.id());
        window.applyTicket = ticket;
        window.refreshActions();
        window.status(Bundle.DbStudioTopComponent_applying(statements.size()), Color.GRAY);
        int count = statements.size();
        String tableName = session.table().name();
        window.lane(spec).post(() -> {
            ApplyOutcome outcome;
            // The backend the window holds, or none: never made here, never
            // opened here. This road used to do both, from the settings the
            // grid was read with, and so put a connection to the OLD server
            // under the edited one's name (third review of 3.14).
            DbBackend backend = backends.get(spec.id());
            try {
                // Every statement changes exactly one row, or nothing is
                // changed: one transaction, counted and committed or rolled
                // back by the backend (JdbcApply), on the session this grid
                // was read on or not at all. The window only reports what
                // came back, and reads WHICH of the six outcomes it was:
                // each has its own title and its own advice (ApplyReport),
                // and four of them leave this grid out of date.
                outcome = session.applyTo(backend, statements, ticket);
            } finally {
                ticket.reported(); // also when nothing was run: a close may be waiting on it
            }
            if (!outcome.applied()) {
                ApplyOutcome stopped = outcome;
                SwingUtilities.invokeLater(() -> {
                    window.running = false;
                    clearTicket(ticket);
                    window.refreshActions();
                    window.status(ApplyReport.status(stopped), FAIL_RED);
                    window.notice(ApplyReport.title(stopped, count, tableName), ApplyReport.detail(stopped),
                            false);
                    if (stopped.sessionEnded()) {
                        window.results.connectionGone(spec.id()); // the other tabs were read on it too
                    }
                    if (session.stale()) {
                        model.staleChanged(); // the chip says so, Apply goes grey, no cell takes an edit
                    }
                    window.recheckDeferredExternal();
                });
                return;
            }
            ApplyOutcome applied = outcome;
            if (window.leftTheWindow(spec, backend)) {
                // applied, and the connection was edited or disconnected
                // meanwhile: there is nothing to read the rows again on
                SwingUtilities.invokeLater(() -> {
                    window.running = false;
                    clearTicket(ticket);
                    window.refreshActions();
                    session.connectionGone();
                    model.staleChanged();
                    String title = ApplyReport.title(applied, count, tableName);
                    window.status(title, OK_GREEN);
                    window.notice(title, ApplyReport.detail(applied), true);
                    window.recheckDeferredExternal();
                });
                return;
            }
            // fresh truth: re-run the original query, re-gate, refill the tab
            // A Cancel pressed too late to stop the Apply is not for this, unless it took
            // the connection: then nothing is dialled for a server that did not answer it
            boolean tooLate = ticket.cancelled() && backend.isOpen();
            java.util.function.BooleanSupplier cancelled = () -> !tooLate && ticket.cancelled();
            QueryResult freshResult;
            List<TabContent> regated;
            try (DbBackend.Work whole = backend.working()) {
                List<QueryResult> fresh = backend.runConsole(content.result().statement(), limit, cancelled);
                freshResult = fresh.isEmpty() ? content.result() : fresh.get(0);
                regated = gateAll(backend, spec, List.of(freshResult), cancelled);
            }
            String gaveUp = backend.gaveUp();
            SwingUtilities.invokeLater(() -> {
                window.running = false;
                clearTicket(ticket);
                window.refreshActions();
                if (applied.sessionEnded()) {
                    window.results.connectionGone(spec.id()); // the other tabs; this one is refilled below
                }
                window.results.fillResultPanel(tabPanel, spec, regated.get(0));
                window.results.ranOn(spec, backend);
                if (window.leftTheWindow(spec, backend) || gaveUp != null) {
                    window.results.connectionGone(spec.id());
                }
                // refreshed only when it was: a Cancel or a lost connection leaves the error in the tab
                window.status(freshResult.error() != null || gaveUp != null ? ApplyReport.title(applied, count, tableName)
                        : Bundle.DbStudioTopComponent_appliedRefreshed(count), OK_GREEN);
                // what a committed Apply can still have to say: the connection
                // would not go back to autocommit, or was given up since
                String note = gaveUp != null ? gaveUp : ApplyReport.detail(applied);
                window.notice(ApplyReport.title(applied, count, tableName), note, note == null);
                window.recheckDeferredExternal();
            });
        });
    }

    /** EDT: the run or Apply has reported; its ticket is no longer the one Cancel speaks to. */
    private void clearTicket(ApplyTicket ticket) {
        if (window.applyTicket == ticket) {
            window.applyTicket = null;
        }
    }
}
