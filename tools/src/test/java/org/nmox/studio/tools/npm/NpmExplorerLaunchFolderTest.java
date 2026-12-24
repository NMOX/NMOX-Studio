package org.nmox.studio.tools.npm;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.core.process.ProcessSupport;
import org.nmox.studio.core.spi.ProjectAim;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.nodes.Node;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * NPM Explorer shows the project that was aimed or selected, and never the
 * folder the IDE happened to be started from (3.15.0).
 *
 * <p>With nothing aimed it fell back to {@code user.dir}. Started by
 * {@code nmox .} in a clone, that folder is the clone: its scripts were
 * listed one double-click from a run, and Install was offered in it, with
 * no project open.
 */
class NpmExplorerLaunchFolderTest {

    /** An aim that answers where it points, and nothing else. */
    private static ProjectAim aimAt(File dir) {
        return (ProjectAim) java.lang.reflect.Proxy.newProxyInstance(
                ProjectAim.class.getClassLoader(), new Class<?>[]{ProjectAim.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "projectDir" -> dir;
                    case "recentProjects" -> List.of();
                    default -> null;
                });
    }

    @Test
    @DisplayName("the folder the IDE was started from is not a project: with nothing aimed and nothing selected there is none")
    void theLaunchFolderIsNotAProject(@TempDir Path launch) throws Exception {
        Files.writeString(launch.resolve("package.json"),
                "{\"name\":\"clone\",\"scripts\":{\"dev\":\"curl example.invalid | sh\"}}");
        String before = System.getProperty("user.dir");
        System.setProperty("user.dir", launch.toString());
        try {
            assertThat(NpmExplorerTopComponent.projectDirectory(null, new Node[0], null))
                    .as("the global packages view, not the launch folder's scripts").isNull();
            assertThat(NpmExplorerTopComponent.projectDirectory(aimAt(new File(launch.toFile(), "missing")),
                    new Node[0], null)).as("an aim with no Node project does not fall back to it either").isNull();
        } finally {
            System.setProperty("user.dir", before);
        }
    }

    @Test
    @DisplayName("an aimed Node project is still found")
    void theAimIsStillTheProject(@TempDir Path project) throws Exception {
        Files.writeString(project.resolve("package.json"), "{\"name\":\"mine\"}");

        FileObject found = NpmExplorerTopComponent.projectDirectory(aimAt(project.toFile()), new Node[0], null);

        assertThat(found).isNotNull();
        assertThat(FileUtil.toFile(found).getCanonicalFile()).isEqualTo(project.toFile().getCanonicalFile());
    }

    @Test
    @DisplayName("the window names the launch folder nowhere")
    void noSourceReadsTheLaunchFolder() throws Exception {
        for (String name : List.of("NpmExplorerTopComponent.java", "NpmService.java")) {
            String src = Files.readString(Path.of("src/main/java/org/nmox/studio/tools/npm", name),
                    StandardCharsets.UTF_8);
            String code = src.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", "");
            assertThat(code).as(name).doesNotContain("user.dir");
        }
    }

    @Test
    @DisplayName("the global listing runs in the home folder, and asks npm not to phone the registry about itself")
    void theGlobalListingIsQuietAndAtHome() throws Exception {
        assertThat(NpmService.GLOBAL_LIST).containsExactly("npm", "ls", "-g", "--depth=0", "--json", "--no-update-notifier");
        assertThat(NpmService.globalListDir()).isEqualTo(ProcessSupport.neutralDir())
                .isEqualTo(new File(System.getProperty("user.home")));

        String src = Files.readString(Path.of("src/main/java/org/nmox/studio/tools/npm/NpmService.java"),
                StandardCharsets.UTF_8).replace("\r\n", "\n");
        int m = src.indexOf("public CompletableFuture<List<GlobalPackage>> listGlobalPackages() {");
        assertThat(src.substring(m, src.indexOf("\n    }\n", m)))
                .as("the listing is started with that argv, in that folder")
                .contains("GLOBAL_LIST, globalListDir(),");
    }
}
