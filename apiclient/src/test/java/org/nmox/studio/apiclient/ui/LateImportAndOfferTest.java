package org.nmox.studio.apiclient.ui;

import java.awt.event.ActionListener;
import java.io.File;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;
import org.nmox.studio.core.spi.LiveServings;
import org.nmox.studio.core.spi.ProjectAim;
import org.openide.awt.Notification;
import org.openide.awt.NotificationDisplayer;
import org.openide.util.Lookup;
import org.openide.util.lookup.Lookups;
import org.openide.util.lookup.ProxyLookup;

import static org.assertj.core.api.Assertions.assertThat;

/** A file read for one project, and the offer made in it, change nothing in the next (the review of D6). */
class LateImportAndOfferTest {

    @TempDir Path personal;
    @TempDir File dir;
    @TempDir File another;
    private SecretWindowFixture fx;
    private ApiClientTopComponent window;

    @BeforeEach
    void open() throws Exception {
        fx = new SecretWindowFixture(personal);
        fx.workspaceOnDisk(dir, "/pets");
        fx.workspaceOnDisk(another, "/pets");
        window = fx.loaded(dir);
        java.lang.reflect.Field f = ApiClientTopComponent.class.getDeclaredField("rebind");
        f.setAccessible(true);
        assertThat(window.boundDir()).isEqualTo(dir);
    }

    @AfterEach
    void close() {
        fx.close();
    }

    private void theirsIsShown() {
        try {
            java.lang.reflect.Field f = ApiClientTopComponent.class.getDeclaredField("rebind");
            f.setAccessible(true); // as onProjectReaimed does it: without this the window goes on writing into dir
            var rebind = (org.nmox.studio.apiclient.api.ProjectRebind) f.get(window);
            assertThat(rebind.shouldLoad(another)).isTrue();
            assertThat(rebind.shouldApply(another, another)).isTrue();
            assertThat(window.boundDir()).isEqualTo(another);
            Object loaded = WorkspaceFile.readWorkspace(another);
            for (Method m : ApiClientTopComponent.class.getDeclaredMethods()) {
                if (m.getName().equals("applyWorkspace")) {
                    m.setAccessible(true);
                    m.invoke(window, loaded, another);
                }
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void anImportReadForOneProjectDoesNotLandInTheNext() throws Exception {
        File http = new File(dir, "ours.http");
        Files.writeString(http.toPath(), "@region = ours\n\n### Mine\nGET https://ours.example/x\n", StandardCharsets.UTF_8);
        SwingUtilities.invokeAndWait(() -> {
            window.importExport.importHttpFrom(http); // the chooser has closed: it is being read
            theirsIsShown();                          // and the project changes before the read is done
        });
        for (int i = 0; i < 2; i++) {
            ApiClientTopComponent.RP.post(() -> { }).waitFinished();
        }
        fx.settle(window);
        Workspace shown = SecretWindowFixture.workspace(window);
        assertThat(shown.collections).extracting(c -> c.name).containsExactly("Pets");
        assertThat(shown.environments.get(0).variables).doesNotContainKey("region");
    }

    @Test
    void theBaseUrlOfferOfTheProjectThatWasLeftSetsNothingInTheNext() throws Exception {
        List<ActionListener> clicks = new ArrayList<>();
        NotificationDisplayer balloons = new NotificationDisplayer() {
            @Override
            public Notification notify(String t, Icon i, String d, ActionListener click, Priority p) {
                clicks.add(click);
                return none();
            }

            @Override
            public Notification notify(String t, Icon i, JComponent b, JComponent p, Priority pr) {
                return none();
            }

            private Notification none() {
                return new Notification() {
                    @Override
                    public void clear() {
                    }
                };
            }
        };
        ProjectAim aim = (ProjectAim) java.lang.reflect.Proxy.newProxyInstance(ProjectAim.class.getClassLoader(),
                new Class<?>[]{ProjectAim.class}, (p, m, a) -> switch (m.getName()) {
                    case "projectDir" -> dir;
                    case "recentProjects" -> List.of();
                    default -> null;
                });
        SwingUtilities.invokeAndWait(() -> {
            window.workspace.environments.get(0).variables.remove("base_url");
            Lookups.executeWith(new ProxyLookup(Lookups.fixed(aim, balloons), Lookup.getDefault()),
                    () -> window.offers.onServings(List.of(new LiveServings.Serving(
                            "dev-1", "DEV-SERVER", "http://127.0.0.1:5173", LiveServings.Kind.WEB, dir))));
        });
        assertThat(clicks).hasSize(1);
        SwingUtilities.invokeAndWait(() -> {
            theirsIsShown();
            window.workspace.environments.get(0).variables.remove("base_url"); // a project with none yet
            clicks.get(0).actionPerformed(null);
        });
        assertThat(SecretWindowFixture.workspace(window).environments.get(0).variables.values())
                .doesNotContain("http://127.0.0.1:5173");
    }
}
