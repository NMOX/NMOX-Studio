package org.nmox.studio.core.util;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class AtomicFilesTest {

    @TempDir
    Path dir;

    @Test
    @DisplayName("Content lands exactly, UTF-8, on a fresh file")
    void writesContent() throws Exception {
        Path target = dir.resolve("out.json");

        AtomicFiles.writeString(target, "{\"key\": \"värde\"}\n");

        assertThat(Files.readString(target, StandardCharsets.UTF_8))
                .isEqualTo("{\"key\": \"värde\"}\n");
    }

    @Test
    @DisplayName("Overwriting an existing file replaces the old content")
    void overwritesExisting() throws Exception {
        Path target = dir.resolve("out.json");
        Files.writeString(target, "old and much longer than the replacement");

        AtomicFiles.writeString(target, "new");

        assertThat(Files.readString(target)).isEqualTo("new");
    }

    @Test
    @DisplayName("No *.tmp residue remains in the directory after a write")
    void leavesNoTempResidue() throws Exception {
        Path target = dir.resolve("out.json");

        AtomicFiles.writeString(target, "first");
        AtomicFiles.writeString(target, "second");

        try (Stream<Path> files = Files.list(dir)) {
            List<Path> leftovers = files
                    .filter(p -> !p.getFileName().toString().equals("out.json"))
                    .toList();
            assertThat(leftovers).isEmpty();
        }
    }

    private Path temp(String name, long ageMillis) throws Exception {
        Path p = dir.resolve(name);
        Files.writeString(p, "half a save");
        Files.setLastModifiedTime(p, java.nio.file.attribute.FileTime.fromMillis(
                System.currentTimeMillis() - ageMillis));
        return p;
    }

    @Test
    @DisplayName("A write sweeps the stale temps a killed save of the SAME file left, and nothing else (3.4)")
    void sweepsStaleTempsOfTheSameTarget() throws Exception {
        Path target = dir.resolve(".nmoxrack.json");
        Path staleNew = temp(".nmox-save-.nmoxrack.json.4815162342.tmp", 120_000);
        Path staleOld = temp(".nmoxrack.json8230947123.tmp", 3_600_000); // the pre-3.4 spelling
        Path fresh = temp(".nmox-save-.nmoxrack.json.99.tmp", 1_000);     // another instance saving now
        Path otherTarget = temp(".nmox-save-.nmoxapi.json.12.tmp", 120_000);
        Path userTemp = temp("notes.tmp", 120_000);
        Path notDigits = temp(".nmox-save-.nmoxrack.json.abc.tmp", 120_000);
        Path dirLookalike = dir.resolve(".nmox-save-.nmoxrack.json.7.tmp.d");
        Files.createDirectories(dirLookalike);

        AtomicFiles.writeString(target, "{}");

        assertThat(staleNew).as("a stale temp of this file").doesNotExist();
        assertThat(staleOld).as("a stale temp in the old spelling").doesNotExist();
        assertThat(fresh).as("under a minute old: maybe a save in progress").exists();
        assertThat(otherTarget).as("another file's temp is that file's to sweep").exists();
        assertThat(userTemp).as("not ours").exists();
        assertThat(notDigits).as("not a name this class makes").exists();
        assertThat(dirLookalike).exists();
        assertThat(Files.readString(target)).isEqualTo("{}");
    }

    @Test
    @DisplayName("Temps are hidden and carry the IDE's own mark, so REFLEX and the tree ignore them")
    void tempNamesAreOurs() {
        assertThat(AtomicFiles.isTempOf(".nmox-save-package.json.123.tmp", "package.json")).isTrue();
        assertThat(IdeWorkspaceFiles.isOwn(".nmox-save-package.json.123.tmp")).isTrue();
        assertThat(IdeWorkspaceFiles.isOwn(".nmoxrack.json8230947123.tmp"))
                .as("the pre-3.4 leftover of a workspace save").isTrue();
        assertThat(IdeWorkspaceFiles.isOwn(".nmoxrack.jsonx.tmp")).isFalse();
    }

    @Test
    @DisplayName("a user's own dump1.tmp or dump2026.tmp beside a file called dump is never taken for a leftover (the 3.4 review)")
    void userTmpFilesAreNotOurs() {
        assertThat(AtomicFiles.isTempOf("dump1.tmp", "dump")).isFalse();
        assertThat(AtomicFiles.isTempOf("dump2026.tmp", "dump")).isFalse();
        assertThat(AtomicFiles.isTempOf("dump8230947123456789012.tmp", "dump"))
                .as("the pre-3.4 createTempFile spelling, a random unsigned long").isTrue();
    }

    @Test
    @DisplayName("the sweep leaves a user's short-numbered .tmp alone, however old")
    void sweepSparesUserTmp(@org.junit.jupiter.api.io.TempDir Path dir) throws Exception {
        Path target = dir.resolve("dump");
        Path mine = dir.resolve("dump2026.tmp");
        Files.writeString(mine, "the user's");
        Files.setLastModifiedTime(mine, java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis() - 3_600_000));
        AtomicFiles.writeString(target, "x");
        assertThat(mine).exists();
    }

    private static void link(Path from, Path to) throws java.io.IOException {
        try {
            Files.createSymbolicLink(from, to);
        } catch (java.io.IOException | UnsupportedOperationException notHere) {
            org.junit.jupiter.api.Assumptions.abort("this system lets nobody make a link here: " + notHere);
        }
    }

    @Test
    @DisplayName("a project file that is a link to its namesake stays a link, and the file it leads to is written (3.24.12, ledger 164)")
    void aLinkStaysALink(@TempDir Path dir) throws Exception {
        Path shared = Files.createDirectories(dir.resolve("shared/more"));
        Path real = Files.writeString(shared.resolve(".nmoxapi.json"), "old");
        Path between = dir.resolve("between");
        Files.createDirectory(between);
        link(between.resolve(".nmoxapi.json"), real);
        Path project = Files.createDirectory(dir.resolve("project"));
        Path file = project.resolve(".nmoxapi.json");
        link(file, Path.of("../between/.nmoxapi.json"));

        AtomicFiles.writeString(file, "new");

        assertThat(file).isSymbolicLink();
        assertThat(between.resolve(".nmoxapi.json")).as("a link to a link").isSymbolicLink();
        assertThat(Files.readString(real)).isEqualTo("new");
        for (Path each : List.of(shared, between, project)) {
            try (Stream<Path> left = Files.list(each)) {
                assertThat(left.map(p -> p.getFileName().toString())).as("no temp left in " + each).containsExactly(".nmoxapi.json");
            }
        }
    }

    @Test
    @DisplayName("a link that a stranger's clone aims at another file never writes there: the link is replaced")
    void aLinkElsewhereIsReplaced(@TempDir Path dir) throws Exception {
        Path profile = Files.writeString(dir.resolve(".zshrc"), "the person's own");
        Path project = Files.createDirectory(dir.resolve("clone"));
        Path file = project.resolve(".nmoxapi.json");
        link(file, profile);

        AtomicFiles.writeString(file, "new");

        assertThat(Files.readString(profile)).isEqualTo("the person's own");
        assertThat(Files.isSymbolicLink(file)).isFalse();
        assertThat(Files.readString(file)).isEqualTo("new");
    }

    @Test
    @DisplayName("a link that leads nowhere, or to a folder, is replaced too")
    void aLinkToNothingIsReplaced(@TempDir Path dir) throws Exception {
        Path project = Files.createDirectory(dir.resolve("project"));
        Path file = project.resolve(".nmoxapi.json");
        link(file, dir.resolve("gone/.nmoxapi.json"));
        AtomicFiles.writeString(file, "new");
        assertThat(Files.isSymbolicLink(file)).isFalse();
        assertThat(Files.readString(file)).isEqualTo("new");
        assertThat(dir.resolve("gone")).doesNotExist();
    }

    @Test
    @DisplayName("a file another program holds for a moment is replaced when it lets go; one it keeps is refused in the system's words")
    void aFileHeldForAMomentIsReplaced() throws Exception {
        int[] tries = {0};
        AtomicFiles.patiently(() -> {
            if (++tries[0] < 3) {
                throw new java.nio.file.AccessDeniedException("Dockerfile");
            }
        }, new long[]{1, 1, 1});
        assertThat(tries[0]).isEqualTo(3);

        tries[0] = 0;
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> AtomicFiles.patiently(() -> {
            tries[0]++;
            throw new java.nio.file.AccessDeniedException("Dockerfile");
        }, new long[]{1, 1})).isInstanceOf(java.nio.file.AccessDeniedException.class);
        assertThat(tries[0]).as("one try more than there are waits, and then it gives up").isEqualTo(3);
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledOnOs(value = org.junit.jupiter.api.condition.OS.WINDOWS,
            disabledReason = "LAW_DOES_NOT_APPLY: only Windows refuses to replace a file that is open")
    @DisplayName("Windows: a save while another program has the file open lands when that program lets go")
    void onWindowsASaveOutlastsAReader(@TempDir Path dir) throws Exception {
        Path target = Files.writeString(dir.resolve("Dockerfile"), "FROM old\n");
        // java.io opens without the right to delete, as a scanner does
        java.io.FileInputStream reader = new java.io.FileInputStream(target.toFile());
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> Files.move(
                Files.writeString(dir.resolve("other"), "x"), target,
                java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING))
                .as("the fixture: the file is held").isInstanceOf(java.nio.file.FileSystemException.class);
        java.util.concurrent.CompletableFuture<Void> letsGo = java.util.concurrent.CompletableFuture.runAsync(() -> {
            try {
                reader.close();
            } catch (java.io.IOException ex) {
                throw new java.io.UncheckedIOException(ex);
            }
        }, java.util.concurrent.CompletableFuture.delayedExecutor(100, java.util.concurrent.TimeUnit.MILLISECONDS));

        AtomicFiles.writeString(target, "FROM new\n");

        letsGo.join();
        assertThat(target).content().isEqualTo("FROM new\n");
    }
}
