package org.nmox.studio.rack.service;

import java.awt.GraphicsEnvironment;
import java.io.File;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class WorkspaceTrustTest {

    @TempDir
    Path tempDir;

    @org.junit.jupiter.api.BeforeEach
    void nobodyTrusted() {
        WorkspaceTrust.clearForTest();
    }

    @org.junit.jupiter.api.AfterEach
    void restore() {
        WorkspaceTrust.clearForTest();
    }

    @Test
    @DisplayName("Should detect trusted directories and subdirectories correctly")
    void testWorkspaceTrustLifecycle() {
        File workspace = tempDir.toFile();
        File subDir = tempDir.resolve("subproject").toFile();

        // Initially untrusted
        assertThat(WorkspaceTrust.isTrusted(workspace)).isFalse();
        assertThat(WorkspaceTrust.isTrusted(subDir)).isFalse();

        // Trust the root workspace
        WorkspaceTrust.trust(workspace);

        // Both the workspace and its subdirectories should be trusted now
        assertThat(WorkspaceTrust.isTrusted(workspace)).isTrue();
        assertThat(WorkspaceTrust.isTrusted(subDir)).isTrue();
    }

    @Test
    @DisplayName("Trust honours path boundaries — a sibling with a shared prefix is not trusted")
    void trustHonoursPathBoundary() {
        File foo = tempDir.resolve("foo").toFile();
        File foobar = tempDir.resolve("foobar").toFile();
        WorkspaceTrust.trust(foo);

        assertThat(WorkspaceTrust.isTrusted(foo)).isTrue();
        assertThat(WorkspaceTrust.isTrusted(new File(foo, "sub"))).isTrue();
        // /…/foobar must NOT inherit trust from /…/foo
        assertThat(WorkspaceTrust.isTrusted(foobar)).isFalse();
    }

    @Test
    @DisplayName("Headless runs cannot prompt, so trust is granted rather than silently refused")
    void headlessGrantsTrust() {
        // The regression this guards: a modal trust prompt with no user to
        // answer it (CI, tests, headless launches) returned false, blocking
        // every command launch. Headless must allow, not deny.
        assumeTrue(GraphicsEnvironment.isHeadless(), "only meaningful headless");
        File never = tempDir.resolve("never-trusted").toFile();
        assertThat(WorkspaceTrust.isTrusted(never)).isFalse();
        // this module's tests run with the switch that answers Keep Safe
        // (rack/pom.xml); the product's own answer is the one without it
        String switched = System.clearProperty(WorkspaceTrust.HEADLESS_ANSWERS_NO);
        try {
            assertThat(WorkspaceTrust.requestTrust(never)).isTrue();
            assertThat(WorkspaceTrust.isTrusted(never)).as("a yes nobody gave stores nothing").isFalse();
        } finally {
            if (switched != null) {
                System.setProperty(WorkspaceTrust.HEADLESS_ANSWERS_NO, switched);
            }
        }
    }

    @Test
    @DisplayName("with the test switch, a headless question is answered Keep Safe: a folder is trusted when the store says so")
    void theTestSwitchKeepsSafe() {
        assumeTrue(GraphicsEnvironment.isHeadless(), "only meaningful headless");
        assertThat(Boolean.getBoolean(WorkspaceTrust.HEADLESS_ANSWERS_NO))
                .as("rack/pom.xml sets it for every test of this module").isTrue();
        File never = tempDir.resolve("never-trusted").toFile();

        assertThat(WorkspaceTrust.requestTrust(never)).isFalse();

        WorkspaceTrust.trust(never);
        assertThat(WorkspaceTrust.requestTrust(never)).isTrue();
    }

    @org.junit.jupiter.api.Test
    @org.junit.jupiter.api.DisplayName("clearForTest never touches the real trust store (ledger 69)")
    void clearForTestLeavesRealGrantsAlone() throws Exception {
        // Seed a sentinel DIRECTLY into the real per-path node, the way a
        // developer's own grant lives there. clearForTest must flip to the
        // scratch store and leave it untouched — the old behavior deleted
        // every real grant on each local mvn verify (bit five times on
        // 2026-08-01 alone).
        java.util.prefs.Preferences real = java.util.prefs.Preferences
                .userNodeForPackage(WorkspaceTrust.class).node("trusted");
        String sentinelKey = "test-sentinel-ledger69";
        real.put(sentinelKey, "/tmp/ledger69-sentinel");
        try {
            WorkspaceTrust.clearForTest();
            WorkspaceTrust.trust(new java.io.File("/tmp/ledger69-scratch"));
            org.assertj.core.api.Assertions.assertThat(real.get(sentinelKey, null))
                    .as("the real store must survive clearForTest AND test-mode writes")
                    .isEqualTo("/tmp/ledger69-sentinel");
            org.assertj.core.api.Assertions.assertThat(java.util.Arrays.asList(real.keys()))
                    .as("test-mode trust() writes land in the scratch node, not the real one")
                    .noneMatch(k -> real.get(k, "").contains("ledger69-scratch"));
        } finally {
            real.remove(sentinelKey);
            try {
                real.flush();
            } catch (java.util.prefs.BackingStoreException ex) {
                // Best-effort janitorial flush only: it persists the
                // sentinel's REMOVAL so a developer's real store is not
                // left with a stray test key. On a fresh CI runner with
                // no ~/.java/.userPrefs the store cannot even be locked
                // (BackingStoreException, ENOENT) — but then the put()
                // above never persisted either, so there is nothing
                // durable to clean up. The assertions above are the
                // sentinel; they must never be excused. Struck twice on
                // ubuntu runners on 2026-08-06 (v1.286.0).
            }
            WorkspaceTrust.clearForTest();
        }
    }

    @org.junit.jupiter.api.Test
    @org.junit.jupiter.api.DisplayName("a grant covers the path the user was shown, not a symlink resolving to it")
    void trustIsKeyedOnTheShownPathNotTheCanonicalOne(@org.junit.jupiter.api.io.TempDir
            java.nio.file.Path tmp) throws Exception {
        // Why WorkspaceTrust keys on the ABSOLUTE path and not the
        // canonical one, pinned so a later tidy-up cannot quietly widen the
        // gate: canonicalizing resolves symlinks, and a grant on a real
        // directory would then cover every link anyone drops beside it.
        java.nio.file.Path real = java.nio.file.Files.createDirectory(tmp.resolve("real"));
        java.nio.file.Path link = tmp.resolve("link");
        try {
            java.nio.file.Files.createSymbolicLink(link, real);
        } catch (UnsupportedOperationException | java.io.IOException e) {
            org.junit.jupiter.api.Assumptions.abort("no symlinks here: " + e.getMessage());
        }
        WorkspaceTrust.clearForTest();
        try {
            WorkspaceTrust.trust(real.toFile());
            org.assertj.core.api.Assertions.assertThat(WorkspaceTrust.isTrusted(real.toFile()))
                    .as("the granted path itself").isTrue();
            org.assertj.core.api.Assertions.assertThat(WorkspaceTrust.isTrusted(link.toFile()))
                    .as("a symlink is a DIFFERENT path to the user; canonicalizing here would "
                            + "hand it a grant nobody gave")
                    .isFalse();
        } finally {
            WorkspaceTrust.clearForTest();
        }
    }
}
