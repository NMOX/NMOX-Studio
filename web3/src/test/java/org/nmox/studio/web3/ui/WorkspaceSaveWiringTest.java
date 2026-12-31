package org.nmox.studio.web3.ui;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Source gate for the debt-#16 wiring (the v1.38.0 idiom: a contract
 * the UI can silently drop is pinned against the source). SaveLaneTest
 * proves the lane's behavior; this proves the studio actually rides it:
 * the EDT half only snapshots and queues, the write and its self-write
 * stamp live in one lane task, pulse verdicts ride the same lane, and
 * componentClosed drains it. A future edit that quietly reverts to a
 * synchronous EDT write — or stamps outside the write task — fails
 * here by name.
 */
class WorkspaceSaveWiringTest {

    private static String source() throws Exception {
        return WindowSource.read();
    }

    @Test
    @DisplayName("saveWorkspace() snapshots on the EDT and queues the write on the lane")
    void saveQueuesOnTheLane() throws Exception {
        String src = source();
        // the lane task writes (and, since 3.4, reports whether it wrote, so
        // a deployment a refused save carried stays held until one lands)
        assertThat(src.replaceAll("\\s+", " ")).containsPattern(
                "SAVES\\.save\\(\\(\\) -> (\\{ if \\()?writeSnapshot\\(");
        assertThat(src)
                .as("no synchronous EDT write may remain — the lane is the only writer")
                .doesNotContain("Web3WorkspaceIO.save(");
    }

    @Test
    @DisplayName("the address book of a project no window reads is written on the lane too, and only over what was read")
    void theOtherProjectsBook() throws Exception {
        String src = source();
        int call = src.indexOf("Web3WorkspaceIO.addDeployment(");
        assertThat(call).isPositive();
        assertThat(src.indexOf("Web3WorkspaceIO.addDeployment(", call + 1)).as("one place").isNegative();
        String method = src.substring(src.lastIndexOf("void recordDeployment(", call), call);
        assertThat(method.replaceAll("\\s+", " ")).endsWith("SAVES.save(() -> { UnsavedDeployments.keep(of, record); try { if (");

        String io = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/org/nmox/studio/web3/io/Web3WorkspaceIO.java"));
        String body = io.substring(io.indexOf("public static boolean addDeployment("));
        assertThat(body.indexOf("Stamp.of(file)")).isPositive().isLessThan(body.indexOf("loadGuarded(dir)"));
        assertThat(body.indexOf("!SelfWriteTracker.Stamp.of(file).equals(seen)"))
                .as("what changed since it was read is not written over")
                .isGreaterThan(body.indexOf("loadGuarded(dir)")).isLessThan(body.indexOf("save(dir,"));
    }

    @Test
    @DisplayName("the write and its self-write stamp are one lane task")
    void writeAndStampAreOneTask() throws Exception {
        String src = source();
        int start = src.indexOf("private boolean writeSnapshot");
        assertThat(start).as("writeSnapshot exists").isPositive();
        String body = src.substring(start, src.indexOf("\n    private", start + 1));
        assertThat(body).contains("AtomicFiles.writeString(");
        assertThat(body)
                .as("the stamp must be taken by the SAME task that writes")
                .contains("selfWrites.noteSync(");
        assertThat(body.indexOf("selfWrites.beforeWrite("))
                .as("3.4: the disk is re-checked on the lane BEFORE the write")
                .isPositive()
                .isLessThan(body.indexOf("AtomicFiles.writeString("));
    }

    @Test
    @DisplayName("pulse verdicts queue behind writes on the same lane")
    void classificationRidesTheLane() throws Exception {
        assertThat(source()).contains("SAVES.classify(");
    }

    @Test
    @DisplayName("a file we never read is never ours, and never written over")
    void unreadableWorkspaceIsBoundReadOnly() throws Exception {
        String src = source();
        // The seam (loadGuarded reporting unreadable) has its own tests; this
        // is the OTHER half the v1.321.0 law asks for — that the studio
        // consults it. The two halves are independent here, because
        // saveWorkspace() writes without consulting the stamp at all:
        // skipping noteSync alone would NOT have stopped the loss.
        int apply = src.indexOf("private void applyReloadedWorkspace(");
        assertThat(apply).isPositive();
        String applyBody = src.substring(apply, src.indexOf("\n    }", apply));
        assertThat(applyBody)
                .as("ownership is recorded for a read that HAPPENED")
                .contains("workspaceReadOnly = outcome.readOnly()");
        assertThat(applyBody.indexOf("workspaceReadOnly = outcome.readOnly()"))
                .as("the verdict is taken before the stamp it guards")
                .isLessThan(applyBody.indexOf("selfWrites.noteSync("));

        int save = src.indexOf("private void saveWorkspace()");
        assertThat(save).isPositive();
        String saveBody = src.substring(save, src.indexOf("\n    }", save));
        assertThat(saveBody)
                .as("the write refuses OUT LOUD on a read-only workspace:"
                        + " writing the stand-in lists would replace every"
                        + " network and the whole deployment address book"
                        + " with nothing (9,437,184 bytes → 75, measured)")
                .contains("if (workspaceReadOnly) {")
                .contains("status(readOnlyText");
        assertThat(saveBody.indexOf("if (workspaceReadOnly) {"))
                .as("the refusal comes before the snapshot is even taken")
                .isLessThan(saveBody.indexOf("SAVES.save("));
    }

    @Test
    @DisplayName("componentClosed drains the lane before teardown")
    void closeFlushesTheLane() throws Exception {
        String src = source();
        int start = src.indexOf("public void componentClosed()");
        assertThat(start).as("componentClosed exists").isPositive();
        String body = src.substring(start, src.indexOf("\n    }", start));
        assertThat(body).contains("SAVES.flush(");
    }
}
