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
                .contains("session.applyTo(backend, statements)");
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
                .contains("matched 0 rows");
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
        int posted = gesture.indexOf("RP.post(");
        assertThat(posted).isPositive();
        String beforeTheWork = gesture.substring(0, posted);
        assertThat(beforeTheWork).as("Cancel is enabled before the work is posted")
                .contains("running = true;").contains("cancelButton.setEnabled(true);");
        assertThat(beforeTheWork).as("and it is aimed at the connection the Apply is on")
                .contains("runningSpec = spec;");
        String work = gesture.substring(posted);
        assertThat(count(work, "cancelButton.setEnabled(false);"))
                .as("and disabled again on both ways out: stopped, and applied").isEqualTo(2);
        assertThat(count(work, "runningSpec = null;")).isEqualTo(2);

        int c = src.indexOf("private void cancel()");
        String cancel = src.substring(c, src.indexOf("\n    }", c));
        assertThat(cancel).as("Cancel reaches the backend that is running, whatever the tree now selects")
                .contains("runningSpec != null ? runningSpec : activeSpec()").contains("backend::cancel");

        // and what the backend cancels is the hook Apply's statements are parked on. For DbClient
        // the three live cancelDuringALockWaitRollsBack tests time out without it; nothing runs
        // a Services connection against a lock, so the wiring is read here for both.
        for (String name : List.of("DbClient", "ServicesBackend")) {
            String backend = read("src/main/java/org/nmox/studio/dbstudio/engine/" + name + ".java");
            int a = backend.indexOf("public synchronized ApplyOutcome applyEdits(");
            assertThat(a).as(name).isPositive();
            String apply = backend.substring(a, backend.indexOf("\n    }", a));
            assertThat(apply).as(name + " hands Apply the hook its own cancel() fires")
                    .contains("writtenForBackslashEscapes, cancelHook);");
            int k = backend.indexOf("public void cancel() {");
            assertThat(backend.substring(k, backend.indexOf("\n    }", k))).as(name).contains("cancelHook.cancel();");
        }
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
                .contains("session.engineWithoutTransactions())");
        assertThat(gesture.indexOf("if (session.stale())"))
                .as("a stale grid is refused before a preview is even shown")
                .isBetween(0, gesture.indexOf("ApplyPreviewDialog.confirm("));

        int g = src.indexOf("private List<TabContent> gateAll(");
        String gate = src.substring(g, src.indexOf("\n    private ", g + 10));
        assertThat(gate).as("and the engine is asked when the grid is armed, off the EDT, not when Apply is pressed")
                .contains("armed.engineWithoutTransactions(backend.engineWithoutTransactions(armed.table()));");

        int strip = src.indexOf("new EditableResultsModel(session, () -> {");
        assertThat(strip).isPositive();
        String onChange = src.substring(strip, src.indexOf("int dirty = session.dirtyCount();", strip));
        assertThat(onChange).as("a stale grid says so on its chip and offers neither Apply nor Revert")
                .contains("if (session.stale())").contains("Bundle.ApplyReport_staleChip()")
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
