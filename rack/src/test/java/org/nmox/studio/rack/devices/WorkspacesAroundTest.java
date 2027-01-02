package org.nmox.studio.rack.devices;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.testsupport.LinkedFolder;

import static org.assertj.core.api.Assertions.assertThat;

/** "Is this folder a package of that repository" and "which packages has it" are two ways to ask one question. */
class WorkspacesAroundTest {

    @TempDir
    Path work;

    private Path pack(Path folder) throws IOException {
        Files.writeString(Files.createDirectories(folder).resolve("package.json"), "{}");
        return folder;
    }

    @Test
    @DisplayName("a folder is a package of the repository exactly where the repository lists it, however the glob is spelled")
    void sameAnswer() throws Exception {
        Path root = Files.createDirectories(work.resolve("many"));
        for (String name : List.of("apps/web", "apps/web/inner", "apps/api", "apps/web/inner/deep/deeper", "packages/ui", "tools",
                "packages/dist/made", "packages/ui/node_modules/react", "other/one")) {
            pack(root.resolve(name));
        }
        Files.createDirectories(root.resolve("apps/empty"));
        LinkedFolder.make(root.resolve("apps/linked"), root.resolve("other/one"));
        LinkedFolder.make(root.resolve("apps/out"), pack(work.resolve("elsewhere")));
        for (String globs : List.of("apps/*", "./apps/*", "apps/*/", "apps/**", "packages/**", "**", "tools", "./tools/", "apps/web",
                "../elsewhere", "apps/*\",\"tools", "!apps/*", "*", "*/*", "apps/*/*", "{apps,packages}/*", "apps/{web,api}",
                "a*/web", "app?/a*", "**/web", "apps/**/inn*", "packages/**/*", "!apps/web\",\"apps/*", "apps/**\",\"!**/inner/**", "**\",\"!{apps,packages}/**")) {
            Files.writeString(root.resolve("package.json"), "{\"workspaces\":[\"" + globs + "\"]}");
            TreeSet<String> listed = new TreeSet<>(Workspaces.packages(root.toFile(), 500).values().stream().map(f -> said(root, f)).toList());
            TreeSet<String> asked = new TreeSet<>();
            try (Stream<Path> all = Files.walk(root)) {
                for (Path folder : all.filter(Files::isDirectory).filter(f -> !f.equals(root)).toList()) {
                    File around = Workspaces.around(folder.toFile());
                    if (around != null) {
                        assertThat(around).isEqualTo(root.toFile());
                        asked.add(said(root, folder.toFile()));
                    }
                }
            }
            listed.remove(""); // "**" names the repository itself too
            assertThat(asked).as(globs).isEqualTo(listed);
            if (!globs.startsWith("!") && !globs.startsWith("..")) {
                assertThat(listed).as(globs).isNotEmpty();
            }
        }
    }

    @Test
    @DisplayName("what an exclusion names is no package, and a pattern with braces or stars names what a person reads in it")
    void patterns() throws Exception {
        Path root = Files.createDirectories(work.resolve("many"));
        for (String name : List.of("web", "packages/web", "packages/api", "packages/legacy", "packages/group/web", "packages/node_modules/react")) {
            pack(root.resolve(name));
        }
        for (String[] row : new String[][]{
            {"packages/*\",\"!packages/legacy", "packages/api, packages/web"},
            {"packages/{web,api}", "packages/api, packages/web"},
            {"*", "web"},
            {"packages/*/*", "packages/group/web"},
            {"pack*/web", "packages/web"},
            {"{a,{web,b}}", "web"},
            {"packages/**\",\"!**/web", "packages/api, packages/legacy"}}) {
            Files.writeString(root.resolve("package.json"), "{\"workspaces\":[\"" + row[0] + "\"]}");
            assertThat(String.join(", ", new TreeSet<>(Workspaces.packages(root.toFile()).values().stream().map(f -> said(root, f)).toList())))
                    .as(row[0]).isEqualTo(row[1]);
        }
    }

    @Test
    @DisplayName("a clone's pattern costs what it is long, however it is written")
    void bounded() {
        String name = "a".repeat(250);
        org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(java.time.Duration.ofSeconds(10), () -> {
            assertThat(WorkspaceGlob.matches("*a".repeat(5_000) + "b", name)).isFalse();
            assertThat(WorkspaceGlob.of("{a,b}".repeat(40))).hasSizeLessThan(100);
            assertThat(new WorkspaceGlob(java.util.Collections.nCopies(3_000, "**")).names(java.util.Collections.nCopies(200, name))).isTrue();
        });
    }

    private static String said(Path root, File folder) {
        return root.relativize(folder.toPath().toAbsolutePath().normalize()).toString().replace('\\', '/');
    }
}
