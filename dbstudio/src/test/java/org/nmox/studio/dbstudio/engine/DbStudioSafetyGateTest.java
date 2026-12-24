package org.nmox.studio.dbstudio.engine;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Source gates for the v1.101.0 dbstudio safety fixes that live in the
 * pure-Swing surfaces plain tests can't drive: the two destructive
 * dialogs default to the SAFE button (the v1.98.0 idiom — a reflexive
 * Enter must not run UPDATEs or delete a connection + its keychain
 * password), and Apply treats a 0-row UPDATE as a failure rather than
 * a silent success.
 */
class DbStudioSafetyGateTest {

    private static String read(String rel) throws Exception {
        // the Windows lane checks sources out with CRLF line ends
        return Files.readString(Path.of(rel), StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    @Test
    @DisplayName("The Apply-edits dialog defaults to Cancel, not Apply")
    void applyPreviewDefaultsToCancel() throws Exception {
        String src = read("src/main/java/org/nmox/studio/dbstudio/ui/ApplyPreviewDialog.java");
        int m = src.indexOf("new Object[]{applyOption, NotifyDescriptor.CANCEL_OPTION}");
        assertThat(m).as("the two-option dialog exists").isPositive();
        // the initialValue (arg after the options array) must be CANCEL
        assertThat(src.substring(m))
                .as("Cancel is the initialValue — Enter must not run the UPDATEs")
                .containsPattern("CANCEL_OPTION\\},\\s*\\n?\\s*NotifyDescriptor.CANCEL_OPTION,");
    }

    @Test
    @DisplayName("Remove-connection defaults to Cancel via the full ctor, not the OK-defaulting shortcut")
    void removeConnectionDefaultsToCancel() throws Exception {
        String src = read("src/main/java/org/nmox/studio/dbstudio/ui/DbStudioTopComponent.java");
        // v2.97.0 (the l10n arc): the question is a bundle value; the anchor
        // is its CALL SITE, which is where the safe default has to be
        int m = src.indexOf("Bundle.DbStudioTopComponent_removeConnectionConfirm(");
        assertThat(m).as("the remove confirm exists").isPositive();
        String around = src.substring(m, m + 500);
        assertThat(around)
                .as("full NotifyDescriptor ctor with CANCEL_OPTION as initialValue")
                .contains("new Object[]{NotifyDescriptor.OK_OPTION, NotifyDescriptor.CANCEL_OPTION}")
                .contains("NotifyDescriptor.CANCEL_OPTION);");
        assertThat(around)
                .as("the OK-defaulting Confirmation shortcut must be gone")
                .doesNotContain("new NotifyDescriptor.Confirmation(");
    }

    @Test
    @DisplayName("Apply treats a 0-row UPDATE as a failure, not a silent success")
    void applyGuardsZeroRowCount() throws Exception {
        // 3.14: the count is judged in the engine, where a real database tests
        // it (JdbcApplyTest.zeroRowsIsARefusal and its siblings). What is left
        // to hold here is the window's wiring, which no test can click: the
        // Apply gesture hands its statements to the rule and to nothing else.
        String src = read("src/main/java/org/nmox/studio/dbstudio/ui/DbStudioTopComponent.java");
        int m = src.indexOf("private void applyEdits(");
        assertThat(m).as("the Apply gesture exists").isPositive();
        String gesture = src.substring(m, src.indexOf("\n    private ", m + 10));
        String beforeTheReload = gesture.substring(0, gesture.indexOf("// fresh truth"));
        assertThat(beforeTheReload)
                .as("the statements the preview showed go to the exactly-one-row rule")
                .contains("ApplyPreviewDialog.confirm(statements,")
                .contains("session.applyTo(backend, statements, ticket)");
        assertThat(beforeTheReload)
                .as("and never to the console path, which commits each statement whatever its count")
                .doesNotContain("runConsole(");
        java.util.Properties english = new java.util.Properties();
        try (java.io.InputStream in = java.nio.file.Files.newInputStream(
                Path.of("target/classes/org/nmox/studio/dbstudio/engine/Bundle.properties"))) {
            english.load(in);
        }
        assertThat(english.getProperty("JdbcApply_zeroRows", ""))
                .as("and the message is honest about what happened")
                .contains("changed no row, the server reported").contains("a trigger or a rule")
                .contains("the key as the grid shows it does not find the row (row security")
                .doesNotContain("matched 0 rows");
        assertThat(english.getProperty("JdbcApply_manyRows", ""))
                .as("as is the one for more than one row")
                .contains("would have changed").contains("exactly one");
        assertThat(english.getProperty("JdbcApply_manyRowsKept", ""))
                .as("and on an engine with no transactions the rows WERE changed: no 'would have'")
                .contains("changed {2,number,0} rows").doesNotContain("would have");
    }

    @Test
    @DisplayName("Cancel is offered for as long as Apply runs: it holds a transaction, and a statement of its own can wait on someone else's lock")
    void applyOffersCancel() throws Exception {
        // measured on PostgreSQL 16 (3.14 review): statement 1 took its lock, statement 2 waited
        // on a row another session held, Run and Apply were disabled, and nothing could be pressed
        String src = read("src/main/java/org/nmox/studio/dbstudio/ui/DbStudioTopComponent.java");
        int m = src.indexOf("private void applyEdits(");
        String gesture = src.substring(m, src.indexOf("\n    private ", m + 10));
        int posted = gesture.indexOf("lane(spec).post(");
        assertThat(posted).isPositive();
        String beforeTheWork = gesture.substring(0, posted);
        assertThat(beforeTheWork).as("Cancel is enabled before the work is posted")
                .contains("running = true;").contains("refreshActions();");
        assertThat(beforeTheWork).as("and it is aimed at the connection the Apply is on")
                .contains("new ApplyTicket(spec.id())");
        String work = gesture.substring(posted);
        assertThat(count(work, "refreshActions();"))
                .as("and disabled again on all three ways out: stopped, applied with its connection gone, and applied")
                .isEqualTo(3);
        assertThat(count(work, "running = false;")).isEqualTo(3);
        assertThat(count(work, "SwingUtilities.invokeLater(")).as("and there is no fourth").isEqualTo(3);
        assertThat(count(src, "cancelButton.setEnabled(")).as("lit and darkened in one place, for one reason")
                .isEqualTo(2); // the other is where the button is made
        assertThat(src).contains("cancelButton.setEnabled(running || !reading.isEmpty());");

        int c = src.indexOf("private void cancel()");
        String cancel = src.substring(c, src.indexOf("\n    }", c));
        assertThat(cancel).as("Cancel reaches the backend that is running, whatever the tree now selects")
                .contains("ApplyTicket ticket = applyTicket;").contains("ApplyTicket::stop").doesNotContain("activeSpec()");

        // and what the backend cancels is the hook Apply's statements are parked on: the three
        // live cancelDuringALockWaitRollsBack tests time out without it. The Cancel that belongs
        // to this Apply alone travels beside it (ApplyTicketTest, aCancelBeforeTheDriverIsKept).
        String client = read("src/main/java/org/nmox/studio/dbstudio/engine/DbClient.java");
        int a = client.indexOf("private ApplyOutcome applyNow(");
        assertThat(a).isPositive();
        assertThat(client.substring(a, client.indexOf("\n    }", a)))
                .as("DbClient hands Apply the hook its own cancel() fires, and the Apply's own Cancel")
                .contains("writtenForBackslashEscapes, cancelHook, cancelled);");
        int k = client.indexOf("public void cancel() {");
        assertThat(client.substring(k, client.indexOf("\n    }", k))).contains("cancelHook.cancel();");
    }

    @Test
    @DisplayName("A Cancel for THIS Apply is kept on its ticket from before the button is enabled, and no backend is closed under a running Apply")
    void aCancelIsNotLostAndNoBackendLeavesUnderAnApply() throws Exception {
        String src = read("src/main/java/org/nmox/studio/dbstudio/ui/DbStudioTopComponent.java");
        int m = src.indexOf("private void applyEdits(");
        String gesture = src.substring(m, src.indexOf("\n    private ", m + 10));
        assertThat(gesture.indexOf("applyTicket = ticket;"))
                .as("the ticket exists before Cancel can be pressed")
                .isBetween(0, gesture.indexOf("refreshActions();"));
        assertThat(gesture).as("it is told when there is an outcome, whichever way the worker leaves")
                .contains("} finally {\n                ticket.reported();");
        assertThat(count(gesture, "clearTicket(ticket);")).as("and let go on every way out").isEqualTo(3);

        int c = src.indexOf("private void cancel()");
        String cancel = src.substring(c, src.indexOf("\n    }", c));
        assertThat(cancel).as("Cancel is kept on the ticket, not only fired at a backend that may not be there")
                .contains("pressedFor.forEach(ApplyTicket::cancel);");
        assertThat(cancel.indexOf("pressedFor.forEach(ApplyTicket::cancel);"))
                .as("before the status line says it was requested")
                .isLessThan(cancel.indexOf("Bundle.DbStudioTopComponent_cancelRequested()"));

        // every way a backend leaves the window goes through retire(), which
        // cancels an Apply running on it and waits for its report (ApplyTicketTest)
        assertThat(src).as("no backend is closed directly").doesNotContain("::close)").doesNotContain(".close());");
        assertThat(count(src, "retire(")).as("four ways out, and the one method").isGreaterThanOrEqualTo(5);
        int r = src.indexOf("private void retire(");
        String retire = src.substring(r, src.indexOf("\n    }", r));
        assertThat(retire).contains("ApplyTicket.runsOn(applyTicket, specId)").contains("running.cancel();")
                .contains("ApplyTicket.retire(running, doomed,");
    }

    @Test
    @DisplayName("Apply never runs on a Services connection: its backend refuses and holds no transaction code at all")
    void aSharedConnectionRunsNoApply() throws Exception {
        String services = read("src/main/java/org/nmox/studio/dbstudio/engine/ServicesBackend.java");
        int a = services.indexOf("public ApplyOutcome applyEdits(");
        assertThat(a).isPositive();
        assertThat(services.substring(a, services.indexOf("\n    }", a)))
                .contains("return ApplyOutcome.nothingChanged(Bundle.EditGate_sharedConnection());");
        assertThat(services).as("nothing here reaches the rule that runs statements")
                .doesNotContain("JdbcApply.run(");
        assertThat(services).contains("public boolean sharesConnection() {\n        return true;");
        String window = read("src/main/java/org/nmox/studio/dbstudio/ui/DbStudioTopComponent.java");
        assertThat(window).as("the gate is asked with the backend's own answers, that one among them")
                .contains("EditGate.Source.of(backend, cancelled)");
    }

    @Test
    @DisplayName("The window reads WHICH outcome an Apply had, and a grid over a table that may have changed is marked stale")
    void theWindowReportsTheOutcomeItGot() throws Exception {
        String src = read("src/main/java/org/nmox/studio/dbstudio/ui/DbStudioTopComponent.java");
        int m = src.indexOf("private void applyEdits(");
        String gesture = src.substring(m, src.indexOf("\n    private ", m + 10));
        String stopped = gesture.substring(gesture.indexOf("if (!outcome.applied())"),
                gesture.indexOf("// fresh truth"));
        assertThat(stopped).as("title and detail come from the outcome's state (ApplyReportTest holds the words)")
                .contains("ApplyReport.title(stopped, count, tableName)")
                .contains("ApplyReport.detail(stopped)")
                .contains("ApplyReport.status(stopped)");
        assertThat(stopped).as("and the grid is told when it no longer shows the table")
                .contains("if (session.stale())").contains("model.staleChanged();");
        assertThat(gesture).as("no outcome is reported with one fixed sentence any more")
                .doesNotContain("Bundle.DbStudioTopComponent_applyDidNotGoThrough()")
                .doesNotContain("Bundle.DbStudioTopComponent_editsKept(");
        assertThat(gesture).as("the preview is told what this table's engine can promise")
                .contains("session.undo())");
        assertThat(gesture).as("Apply takes the connection the window holds: it makes none and opens none (3.14)")
                .contains("DbBackend backend = backends.get(spec.id());")
                .doesNotContain("backendFor(").doesNotContain(".open()");
        assertThat(stopped).as("an Apply that ended its connection takes the other grids read on it along")
                .contains("if (stopped.sessionEnded())").contains("connectionGone(spec.id());");
        assertThat(gesture.indexOf("if (session.stale())"))
                .as("a stale grid is refused before a preview is even shown")
                .isBetween(0, gesture.indexOf("ApplyPreviewDialog.confirm("));

        int g = src.indexOf("private List<TabContent> gateAll(");
        String gate = src.substring(g, src.indexOf("\n    private ", g + 10));
        assertThat(gate).as("and the engine is asked when the grid is armed, off the EDT, not when Apply is pressed")
                .contains("armed.undo(backend.undo(armed.table()));");

        int strip = src.indexOf("new EditableResultsModel(session, () -> {");
        assertThat(strip).isPositive();
        String onChange = src.substring(strip, src.indexOf("int dirty = session.dirtyCount();", strip));
        assertThat(onChange).as("a stale grid says so on its chip and offers neither Apply nor Revert")
                .contains("if (session.stale())").contains("ApplyReport.chip(session)")
                .contains("applyButton.setEnabled(false);").contains("revertButton.setEnabled(false);")
                .contains("return;");
    }

    private static int count(String text, String part) {
        int n = 0;
        for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + part.length())) {
            n++;
        }
        return n;
    }

    @Test
    @DisplayName("Only JdbcApply commits, rolls back or touches autocommit: a transaction has one owner")
    void oneClassEndsTransactions() throws Exception {
        // the engine package is the only one that holds a java.sql.Connection
        try (java.util.stream.Stream<Path> sources = Files.walk(
                Path.of("src/main/java/org/nmox/studio/dbstudio/engine"))) {
            for (Path source : sources.filter(p -> p.toString().endsWith(".java")).toList()) {
                String name = source.getFileName().toString();
                String text = read(source.toString());
                if (!name.equals("JdbcApply.java")) {
                    assertThat(text).as("%s leaves commit, rollback and autocommit to JdbcApply", name)
                            .doesNotContain(".commit()").doesNotContain(".rollback()")
                            .doesNotContain(".setAutoCommit(");
                }
            }
        }
    }
}
