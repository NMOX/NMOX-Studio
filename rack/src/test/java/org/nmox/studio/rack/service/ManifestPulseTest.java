package org.nmox.studio.rack.service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The manifest pulse end to end through a REAL FileWatcher: a kit
 * writing many manifests at once is ONE coalesced dispatch (the storm
 * law), filename-matched — a .json extension alone gets nobody in.
 */
class ManifestPulseTest {

    @TempDir
    Path root;

    @Test
    @DisplayName("STORM LAW: a burst of manifest writes is exactly one dispatch, manifests only")
    void burstOfWritesDispatchesOnce(@TempDir Path beside) throws Exception {
        long poll = 250;
        long window = 500;
        java.util.concurrent.BlockingQueue<List<Path>> arriving = new java.util.concurrent.LinkedBlockingQueue<>();
        ManifestPulse pulse = new ManifestPulse(root.toFile(), poll, window, arriving::add);
        pulse.start();
        try {
            Thread.sleep(400); // let the baseline scan settle before writing

            // the kit: ten manifests, plus files that must NOT pulse. It is made beside the
            // project and comes in with one move, so that one look sees all of it: a busy
            // runner once looked twice while it was written, more than a window apart
            Path kit = Files.createDirectory(beside.resolve("kit"));
            String[] manifests = {"package.json", "package-lock.json", "bower.json",
                "composer.json", "composer.lock", "foundry.toml", ".gas-snapshot",
                "Gruntfile.js", "gulpfile.js", "webpack.config.js"};
            for (String name : manifests) {
                Files.writeString(kit.resolve(name), "{}");
            }
            Files.writeString(kit.resolve("app.js"), "code();");        // source, not manifest
            Files.writeString(kit.resolve("data.json"), "{}");          // extension trap
            Files.createDirectories(kit.resolve("sub"));
            Files.writeString(kit.resolve("sub/package.json"), "{}");   // nested manifest counts
            Files.move(kit, root.resolve("kit"), java.nio.file.StandardCopyOption.ATOMIC_MOVE);

            // until everything is in, and a full extra poll and window: a straggler would land now
            List<String> names = new java.util.ArrayList<>();
            int batches = 0;
            List<Path> batch;
            while ((batch = arriving.poll(names.containsAll(List.of(manifests)) ? 1_000 : 15_000, TimeUnit.MILLISECONDS)) != null) {
                batches++;
                batch.forEach(p -> names.add(p.getFileName().toString()));
            }

            assertThat(batches).as("one coalesced dispatch for the whole kit").isEqualTo(1);
            assertThat(names).contains(manifests);
            assertThat(names).filteredOn("package.json"::equals).hasSize(2);                  // nested one too
            assertThat(names).doesNotContain("app.js", "data.json");
        } finally {
            pulse.stop();
        }
    }

    @Test
    @DisplayName(".env edits pulse too — the status note and studio listeners hang off this")
    void envChangeDispatches() throws Exception {
        Files.writeString(root.resolve(".env"), "A=1\n");
        List<List<Path>> batches = Collections.synchronizedList(new java.util.ArrayList<>());
        CountDownLatch first = new CountDownLatch(1);
        ManifestPulse pulse = new ManifestPulse(root.toFile(), 250, 300, batch -> {
            batches.add(batch);
            first.countDown();
        });
        pulse.start();
        try {
            Thread.sleep(400);
            Files.writeString(root.resolve(".env"), "A=2\n");
            assertThat(first.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(batches.get(0)).extracting(p -> p.getFileName().toString())
                    .containsExactly(".env");
        } finally {
            pulse.stop();
        }
    }

    @Test
    @DisplayName("stop() ends the pulse; later writes dispatch nothing")
    void stopSilences() throws Exception {
        List<List<Path>> batches = Collections.synchronizedList(new java.util.ArrayList<>());
        ManifestPulse pulse = new ManifestPulse(root.toFile(), 250, 300, batches::add);
        pulse.start();
        Thread.sleep(400);
        pulse.stop();
        Files.writeString(root.resolve("package.json"), "{}");
        Thread.sleep(800);
        assertThat(batches).isEmpty();
    }

    @Test
    @DisplayName("the manifest set is exactly the nineteen configured names")
    void manifestNameSet() {
        assertThat(ManifestPulse.MANIFEST_NAMES).containsExactlyInAnyOrder(
                "package.json", "package-lock.json",
                "pnpm-lock.yaml", "yarn.lock", "pnpm-workspace.yaml", "bower.json",
                "composer.json", "composer.lock",
                "foundry.toml", ".gas-snapshot", ".env",
                "Gruntfile.js", "Gruntfile.coffee",
                "gulpfile.js", "gulpfile.babel.js", "gulpfile.mjs",
                "webpack.config.js", "webpack.config.cjs", "webpack.config.mjs");
    }
}
