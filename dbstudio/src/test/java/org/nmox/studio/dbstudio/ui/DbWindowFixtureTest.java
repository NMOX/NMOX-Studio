package org.nmox.studio.dbstudio.ui;

import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.dbstudio.model.ConnectionSpec;

import static org.assertj.core.api.Assertions.assertThat;

/** The fixture itself: nothing its window started is under way when {@code close} returns. */
class DbWindowFixtureTest {

    @TempDir Path project;
    @TempDir Path theirs;
    @TempDir Path personal;

    @Test
    @DisplayName("close waits for a worker on the window's three-place lane, and for one on the lane of a connection that has left")
    void closeWaitsForTheWorkers() throws Exception {
        AtomicBoolean worker = new AtomicBoolean();
        AtomicBoolean left = new AtomicBoolean();
        try (DbWindowFixture f = new DbWindowFixture(project, personal)) {
            ConnectionSpec shop = f.sqlite("shop");
            f.window.lane(shop).post(() -> takesAWhile(left));
            f.onEdt(() -> {
                f.apply(theirs.toFile());
                return null;
            });
            DbStudioTopComponent.RP.post(() -> takesAWhile(worker)); // two places are still free
        }
        assertThat(worker).as("the window's lane").isTrue();
        assertThat(left).as("the lane of a connection of the project before").isTrue();
    }

    private static void takesAWhile(AtomicBoolean ended) {
        try {
            new CountDownLatch(1).await(400, TimeUnit.MILLISECONDS); // nobody counts it down: work that takes this long
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        ended.set(true);
    }
}
