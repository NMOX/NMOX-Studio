package org.nmox.studio.dbstudio.ui;

import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.dbstudio.engine.ApplyOutcome;
import org.nmox.studio.dbstudio.engine.Undo;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What the window says after an Apply (ledger 146, the 3.14 review).
 * Measured before this class existed, on a MyISAM table: statement 1 was
 * kept, statement 2 refused, and the balloon read "Apply did not go
 * through … your edits are kept; fix and retry". Each of the five states
 * has its own title here, and the two that may have changed the table
 * never tell the user the edits are safe to retry.
 */
class ApplyReportTest {

    private static final String SAID = "Statement 2 of 2 changed 2 rows. An edit may change exactly one.";

    @Test
    @DisplayName("each of the seven outcomes has a title of its own")
    void everyStateHasItsOwnTitle() {
        Map<ApplyOutcome.State, String> titles = new EnumMap<>(ApplyOutcome.State.class);
        for (ApplyOutcome.State state : ApplyOutcome.State.values()) {
            titles.put(state, ApplyReport.title(new ApplyOutcome(state, SAID), 2, "acct"));
        }

        Set<String> distinct = new HashSet<>(titles.values());
        assertThat(distinct).as("no two states share a title: %s", titles).hasSize(ApplyOutcome.State.values().length);
        assertThat(titles).containsEntry(ApplyOutcome.State.APPLIED, "Applied 2 update(s) to acct")
                .containsEntry(ApplyOutcome.State.NOTHING_CHANGED, "Apply did not go through")
                .containsEntry(ApplyOutcome.State.REWRITE_NEEDED, "Apply has to be previewed again")
                .containsEntry(ApplyOutcome.State.NOT_UNDONE, "Apply stopped after rows were changed")
                .containsEntry(ApplyOutcome.State.CANNOT_TELL, "Apply stopped, and what it changed is not known")
                .containsEntry(ApplyOutcome.State.SESSION_GONE,
                        "Apply was not run: the connection of this grid is gone")
                .containsEntry(ApplyOutcome.State.LATER_STATEMENT,
                        "Apply was not run: another statement ran after this grid was read");
        assertThat(ApplyReport.detail(new ApplyOutcome(ApplyOutcome.State.LATER_STATEMENT, SAID)))
                .as("it says all of it, and nothing about keeping edits").isEqualTo(SAID);
    }

    @Test
    @DisplayName("a grid whose connection is gone is not told its edits are kept: they would go to another session")
    void aGridWhoseConnectionIsGoneIsNotToldToRetry() {
        for (ApplyOutcome.State state : new ApplyOutcome.State[]{
                ApplyOutcome.State.NOTHING_CHANGED, ApplyOutcome.State.REWRITE_NEEDED}) {
            assertThat(ApplyReport.detail(new ApplyOutcome(state, SAID).andSessionEnded("Closed.")))
                    .isEqualTo(SAID + " Closed. This grid was read on that connection, and takes no more edits."
                            + " Re-run the query.");
        }
        assertThat(ApplyReport.detail(ApplyOutcome.sessionGone(SAID))).isEqualTo(SAID);
    }

    @Test
    @DisplayName("when nothing was changed the edits are kept, and the detail says so after the outcome's own words")
    void nothingChangedKeepsTheEdits() {
        for (ApplyOutcome.State state : new ApplyOutcome.State[]{
                ApplyOutcome.State.NOTHING_CHANGED, ApplyOutcome.State.REWRITE_NEEDED}) {
            assertThat(ApplyReport.detail(new ApplyOutcome(state, SAID)))
                    .isEqualTo(SAID + " Your edits are kept in the grid.");
        }
    }

    @Test
    @DisplayName("when the table may have changed, nothing says the edits are kept or to retry: the grid is out of date")
    void aTableThatMayHaveChangedIsNotCalledSafeToRetry() {
        for (ApplyOutcome.State state : new ApplyOutcome.State[]{
                ApplyOutcome.State.NOT_UNDONE, ApplyOutcome.State.CANNOT_TELL}) {
            ApplyOutcome outcome = new ApplyOutcome(state, SAID);
            assertThat(outcome.tableMayHaveChanged()).isTrue();

            String detail = ApplyReport.detail(outcome);

            assertThat(detail).isEqualTo(SAID + " This grid no longer shows the table as it is, and takes no more"
                    + " edits. Re-run the query.");
            assertThat(detail).doesNotContain("kept").doesNotContain("retry");
            assertThat(ApplyReport.title(outcome, 2, "acct")).doesNotContain("did not go through");
        }
    }

    @Test
    @DisplayName("an applied outcome with nothing to add has no detail, and one with a note shows the note alone")
    void anAppliedOutcomeSaysOnlyWhatItHasToSay() {
        assertThat(ApplyReport.detail(new ApplyOutcome(ApplyOutcome.State.APPLIED, ""))).isNull();
        assertThat(ApplyReport.detail(new ApplyOutcome(ApplyOutcome.State.APPLIED, "Autocommit did not come back.")))
                .isEqualTo("Autocommit did not come back.");
    }

    @Test
    @DisplayName("the status line carries the outcome's own words, whichever state it is")
    void theStatusLineSaysWhatHappened() {
        for (ApplyOutcome.State state : ApplyOutcome.State.values()) {
            assertThat(ApplyReport.status(new ApplyOutcome(state, SAID))).contains(SAID);
        }
    }

    @Test
    @DisplayName("the preview promises 'none of them is kept' only for a table whose engine has transactions")
    void thePreviewSaysWhatThisTableCanPromise() {
        String transactional = ApplyPreviewDialog.note(Undo.WHOLE, "acct");
        assertThat(transactional).contains("run as one transaction")
                .contains("exactly one row of this table")
                .contains("none of them is kept")
                .as("a trigger or a rule can change rows this count never sees (measured: PostgreSQL DO ALSO)")
                .contains("Rows that a trigger or a rule changes elsewhere are not counted.");

        String myIsam = ApplyPreviewDialog.note(new Undo(Undo.Promise.NONE, "MyISAM"), "acct");
        assertThat(myIsam).contains("stored by the MyISAM engine, which has no transactions")
                .contains("each statement is kept as soon as it runs")
                .contains("what ran before it stays changed")
                .doesNotContain("none of them is kept")
                .doesNotContain("one transaction");

        String unread = ApplyPreviewDialog.note(new Undo(Undo.Promise.UNKNOWN, ""), "<i>acct</i>");
        assertThat(unread).contains("could not confirm that &lt;i&gt;acct&lt;/i&gt; is stored by an engine that has"
                + " transactions, so a failed Apply may not be undone").contains("what ran before it may stay changed")
                .doesNotContain("none of them is kept").doesNotContain("<i>");

        assertThat(ApplyPreviewDialog.note(new Undo(Undo.Promise.NONE, "<b>My&ISAM</b>"), "acct"))
                .as("the engine's name comes from the server's DDL, and the note is markup")
                .contains("&lt;b&gt;My&amp;ISAM&lt;/b&gt;").doesNotContain("<b>My");
    }
}
