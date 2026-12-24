package org.nmox.studio.dbstudio.ui;

import org.nmox.studio.dbstudio.engine.ApplyOutcome;
import org.nmox.studio.dbstudio.engine.EditSession;
import org.openide.util.NbBundle.Messages;

/**
 * What the window says after an Apply: one title and one closing
 * sentence for each of the seven things an Apply can have done.
 *
 * <p>Before 3.14's review the window had two: "applied", and "Apply did
 * not go through … your edits are kept; fix and retry" for everything
 * else. Measured on a MyISAM table: statement 1 was kept, statement 2
 * was refused, and the balloon said the edits were kept and to retry,
 * over a grid that no longer showed the table. "Retry" there re-runs a
 * statement against a row that has already been changed. So the state
 * is read, and the two in which the table may have changed say that the
 * grid is out of date instead ({@code EditSession.stale()} makes it so).
 * The same goes for a grid whose connection is gone, before the Apply or
 * because of it: "your edits are kept; fix and retry" would send them to
 * another session, so it is not said there (third review).
 *
 * <p>Pure, so that each state's words are held by a test
 * ({@code ApplyReportTest}); the window only shows what this returns.
 */
@Messages({
    "ApplyReport_rewriteTitle=Apply has to be previewed again",
    "ApplyReport_notUndoneTitle=Apply stopped after rows were changed",
    "ApplyReport_cannotTellTitle=Apply stopped, and what it changed is not known",
    // {0} is the outcome's own sentences, which end in a full stop
    "ApplyReport_gridStale={0} This grid no longer shows the table as it is, and takes no more edits. Re-run the query.",
    "ApplyReport_staleChip=Out of date: re-run the query",
    // {0} is the outcome's own sentences; the last of them says DB Studio closed the connection
    "ApplyReport_gridSessionEnded={0} This grid was read on that connection, and takes no more edits. Re-run the query.",
    "ApplyReport_sessionGoneTitle=Apply was not run: the connection of this grid is gone",
    "ApplyReport_sessionGoneChip=Its connection was closed or changed: re-run the query to edit",
    "ApplyReport_laterStatementTitle=Apply was not run: another statement ran after this grid was read",
    "ApplyReport_laterStatementChip=A later statement may have changed what it shows: re-run the query to edit"
})
final class ApplyReport {

    private ApplyReport() {
    }

    /**
     * The notification's title.
     *
     * @param statements how many statements the Apply held
     * @param table      the table they wrote to
     */
    static String title(ApplyOutcome outcome, int statements, String table) {
        return switch (outcome.state()) {
            case APPLIED -> Bundle.DbStudioTopComponent_appliedTo(statements, table);
            case NOTHING_CHANGED -> Bundle.DbStudioTopComponent_applyDidNotGoThrough();
            case SESSION_GONE -> Bundle.ApplyReport_sessionGoneTitle();
            case LATER_STATEMENT -> Bundle.ApplyReport_laterStatementTitle();
            case REWRITE_NEEDED -> Bundle.ApplyReport_rewriteTitle();
            case NOT_UNDONE -> Bundle.ApplyReport_notUndoneTitle();
            case CANNOT_TELL -> Bundle.ApplyReport_cannotTellTitle();
        };
    }

    /**
     * The notification's detail: the outcome's own sentences, then what
     * has become of the grid. Null when an applied outcome has nothing
     * to add.
     */
    static String detail(ApplyOutcome outcome) {
        return switch (outcome.state()) {
            case APPLIED -> outcome.message().isEmpty() ? null : outcome.message();
            case NOTHING_CHANGED, REWRITE_NEEDED -> outcome.sessionEnded()
                    ? Bundle.ApplyReport_gridSessionEnded(outcome.message())
                    : Bundle.DbStudioTopComponent_editsKept(outcome.message());
            case NOT_UNDONE, CANNOT_TELL -> Bundle.ApplyReport_gridStale(outcome.message());
            // these two say all of it: nothing was run, why, and what to do
            case SESSION_GONE, LATER_STATEMENT -> outcome.message();
        };
    }

    /** What a grid that takes no more edits says of itself, beside its greyed buttons. */
    static String chip(EditSession session) {
        if (session.laterStatement()) {
            return Bundle.ApplyReport_laterStatementChip();
        }
        return session.tableUnknown() ? Bundle.ApplyReport_staleChip() : Bundle.ApplyReport_sessionGoneChip();
    }

    /** The status line for an Apply that was not applied. */
    static String status(ApplyOutcome outcome) {
        return Bundle.DbStudioTopComponent_applyStopped(outcome.message());
    }
}
