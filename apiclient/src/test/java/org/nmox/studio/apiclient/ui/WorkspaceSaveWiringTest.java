package org.nmox.studio.apiclient.ui;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Source gate for the debt-#16 wiring (the v1.38.0 idiom: a contract
 * the UI can silently drop is pinned against the source). SaveLaneTest
 * proves the lane's behavior; this proves the studio actually rides it:
 * the EDT half only snapshots and queues, the write and its self-write
 * stamp live in one lane task, foreign-edit verdicts ride the same lane,
 * and componentClosed drains it. A future edit that quietly reverts to
 * a synchronous EDT write — or stamps outside the write task — fails
 * here by name.
 */
class WorkspaceSaveWiringTest {

    private static String source() throws Exception {
        return Files.readString(Path.of(
                "src/main/java/org/nmox/studio/apiclient/ui/ApiClientTopComponent.java"),
                StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("save() snapshots on the EDT and queues the write on the lane")
    void saveQueuesOnTheLane() throws Exception {
        String src = source();
        // The lane task is the only writer. Since v1.97.0 it also pushes
        // auth secrets to the keychain before the file write, so the task
        // is a block rather than a one-liner — but writeSnapshot still
        // runs only inside a SAVES.save(...) task, never synchronously.
        // save() and saveNow(written) both end in save(written): one body
        // snapshots and queues, whoever asked
        int plain = src.indexOf("private void save()");
        assertThat(plain).as("save() exists").isPositive();
        assertThat(src.substring(plain, src.indexOf("\n    }", plain))).contains("save(null);");
        int saveMethod = src.indexOf("private void save(java.util.concurrent.CompletableFuture<Written> written)");
        assertThat(saveMethod).as("save(written) exists").isPositive();
        String saveBody = src.substring(saveMethod, src.indexOf("\n    /** How the workspace file is written. */",
                saveMethod + 1));
        assertThat(saveBody).contains("SAVES.save(");
        assertThat(saveBody)
                .as("writeSnapshot runs only through the lane, never synchronously in save()")
                .containsOnlyOnce("writeSnapshot(target, json)");
        assertThat(src)
                .as("no synchronous EDT write may remain — the lane is the only writer")
                .doesNotContain("WorkspaceIO.save(");
    }

    @Test
    @DisplayName("the write and its self-write stamp are one lane task")
    void writeAndStampAreOneTask() throws Exception {
        String src = source();
        int start = src.indexOf("private Written writeSnapshot");
        assertThat(start).as("writeSnapshot exists").isPositive();
        String body = src.substring(start, src.indexOf("\n    private", start + 1));
        // the write is a field so a test can make it fail; what the field holds is the atomic write
        assertThat(body).contains("fileWriter.write(target.toPath(), json);");
        assertThat(src).contains("volatile FileWrite fileWriter = org.nmox.studio.core.util.AtomicFiles::writeString;");
        assertThat(src.split("fileWriter = ", -1)).as("and nothing in the window ever assigns another").hasSize(2);
        assertThat(body)
                .as("the stamp must be taken by the SAME task that writes")
                .contains("selfWrites.noteSync(");
    }

    @Test
    @DisplayName("foreign-edit verdicts queue behind writes on the same lane")
    void classificationRidesTheLane() throws Exception {
        assertThat(source()).contains("SAVES.classify(");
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
