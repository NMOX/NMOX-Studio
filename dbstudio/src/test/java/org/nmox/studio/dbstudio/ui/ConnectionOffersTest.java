package org.nmox.studio.dbstudio.ui;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import javax.swing.JPasswordField;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.core.docker.DockerClient.ContainerInfo;
import org.nmox.studio.core.spi.ProjectAim;
import org.nmox.studio.dbstudio.engine.Passwords;
import org.nmox.studio.dbstudio.io.DockerDbOffers;
import org.nmox.studio.dbstudio.io.EnvConnections;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.nmox.studio.dbstudio.model.DbEngine;
import org.openide.NotifyDescriptor;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Connections the window found by itself, in {@code .env} and among the
 * running containers: offered, never added unasked, and a password found
 * there goes to the keychain only. No Docker is asked: the containers are
 * handed in where the probe would hand them.
 */
class ConnectionOffersTest {

    /** Made up for this test; it opens nothing. */
    private static final String FOUND = "not-a-real-one-" + Long.toHexString(System.nanoTime());

    @TempDir
    Path project;
    @TempDir
    Path personal;
    private DbWindowFixture f;

    @BeforeEach
    void setUp() throws Exception {
        f = new DbWindowFixture(project, personal);
    }

    @AfterEach
    void restore() throws Exception {
        f.close();
    }

    private static EnvConnections.Suggestion fromEnv() {
        return EnvConnections.fromEnv("DATABASE_URL=postgres://shop:" + FOUND + "@db.example:5432/shop\n").orElseThrow();
    }

    private static ContainerInfo container(String id, String name) {
        return new ContainerInfo(id, name, "postgres:16", "running", "Up", "0.0.0.0:15432->5432/tcp", List.of(15432));
    }

    @Test
    @DisplayName("the .env offer adds nothing before the click and nothing when the dialog is closed")
    void offeredNotAdded() throws Exception {
        f.press("maybeOfferEnv", fromEnv());
        assertThat(f.balloons).hasSize(1);
        assertThat(f.balloons.get(0).contains(FOUND)).as("the balloon carries the password").isFalse();
        assertThat(f.window.specs).isEmpty();

        f.answers.add(d -> NotifyDescriptor.CLOSED_OPTION);
        f.onEdt(() -> {
            f.clicks.get(0).actionPerformed(null);
            return null;
        });
        assertThat(f.asked).hasSize(1);
        assertThat(f.window.specs).isEmpty();
        assertThat(f.saved()).isEmpty();
    }

    @Test
    @DisplayName("a connection taken from .env is saved without its password, which goes to the keychain")
    void passwordToTheKeychainOnly() throws Exception {
        f.press("maybeOfferEnv", fromEnv());
        f.answers.add(d -> {
            JPasswordField field = DbWindowFixture.find((java.awt.Component) d.getMessage(), JPasswordField.class);
            assertThat(Arrays.equals(field.getPassword(), FOUND.toCharArray())).as("it is in the dialog's field").isTrue();
            return NotifyDescriptor.OK_OPTION;
        });
        f.onEdt(() -> {
            f.clicks.get(0).actionPerformed(null);
            return null;
        });

        assertThat(f.window.specs).hasSize(1);
        ConnectionSpec added = f.window.specs.get(0);
        assertThat(added.host()).isEqualTo("db.example");
        String file = f.saved();
        assertThat(file).contains("db.example");
        assertThat(file.contains(FOUND)).as("the shared file carries the password").isFalse();
        try {
            f.until("the password is in the keychain's stand-in",
                    () -> Arrays.equals(Passwords.read(project.toFile(), added.id()), FOUND.toCharArray()));
        } finally {
            Passwords.delete(project.toFile(), added.id());
        }
        assertThat(f.status().contains(FOUND)).as("the status line carries the password").isFalse();
        assertThat(f.press("selectedConnection")).as("it is selected").isEqualTo(added);

        f.press("maybeOfferEnv", fromEnv());
        assertThat(f.balloons).as("what is configured is not offered").hasSize(1);
    }

    @Test
    @DisplayName("a project's .env is read once, until it changes on disk")
    void readOnce() throws Exception {
        List<Consumer<List<Path>>> listeners = new ArrayList<>();
        f.serve(java.lang.reflect.Proxy.newProxyInstance(ProjectAim.class.getClassLoader(),
                new Class<?>[]{ProjectAim.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "addManifestListener" -> {
                            @SuppressWarnings("unchecked")
                            Consumer<List<Path>> listener = (Consumer<List<Path>>) args[0];
                            listeners.add(listener);
                        }
                        case "removeManifestListener" -> listeners.remove(args[0]);
                        default -> { }
                    }
                    return method.getName().equals("projectDir") ? project.toFile() : null;
                }));
        Files.writeString(project.resolve(".env"), "NOTHING=here\n");
        Set<String> read = f.field("envOfferedProjects");
        f.press("offerEnvConnection");
        assertThat(read).hasSize(1);

        f.press("attachManifestListener");
        f.press("attachManifestListener");
        assertThat(listeners).as("listens once").hasSize(1);
        listeners.get(0).accept(List.of(project.resolve("package.json")));
        f.onEdt(() -> null);
        assertThat(read).as("another file changed").hasSize(1);
        listeners.get(0).accept(List.of(project.resolve(".env")));
        f.onEdt(() -> null);
        assertThat(read).as("the .env changed: it may be offered again").isEmpty();

        f.press("detachManifestListener");
        assertThat(listeners).as("a closed window listens to nothing").isEmpty();
    }

    /** How many balloons the platform's own displayer holds; it does not say so in its API. */
    private static int raised(Object displayer) throws Exception {
        java.lang.reflect.Method size = displayer.getClass().getDeclaredMethod("size");
        size.setAccessible(true);
        return (Integer) size.invoke(displayer);
    }

    @Test
    @DisplayName("a second read of the workspace does not offer the same .env again")
    void offeredOnce() throws Exception {
        Files.writeString(project.resolve(".env"), "DATABASE_URL=postgres://shop:" + FOUND + "@db.example:5432/shop\n");
        // asked for here: on the event thread this test's own would answer
        Object displayer = org.openide.awt.NotificationDisplayer.getDefault();
        int before = raised(displayer);
        f.press("offerEnvConnection");
        f.until("the .env is read off the event thread and offered on it", () -> raised(displayer) == before + 1);
        f.press("offerEnvConnection");
        // three tasks that wait for each other need all three of the lane's
        // threads, so what a second offer would have posted is over by then
        java.util.concurrent.CyclicBarrier all = new java.util.concurrent.CyclicBarrier(4);
        for (int t = 0; t < 3; t++) {
            DbStudioTopComponent.RP.post(() -> {
                try {
                    all.await(20, java.util.concurrent.TimeUnit.SECONDS);
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
        }
        all.await(20, java.util.concurrent.TimeUnit.SECONDS);
        f.onEdt(() -> null);
        assertThat(raised(displayer)).isEqualTo(before + 1);
    }

    @Test
    @DisplayName("a container is offered once, what a hidden window found waits for it to be seen, and the click asks first")
    void aContainerIsOfferedOnce() throws Exception {
        DockerDbOffers.Hold hold = f.field("dockerHold");
        f.onEdt(() -> hold.onProbe(List.of(container("c1", "shop-db")), false));
        assertThat(f.balloons).as("nobody would see it").isEmpty();
        f.press("dockerShown");
        assertThat(f.balloons).hasSize(1);
        f.press("showDockerOffers", List.of(container("c1", "shop-db")));
        assertThat(f.balloons).as("once in a session").hasSize(1);

        f.answers.add(d -> NotifyDescriptor.CANCEL_OPTION);
        f.answers.add(d -> NotifyDescriptor.OK_OPTION);
        for (int i = 0; i < 2; i++) {
            assertThat(f.window.specs).isEmpty();
            f.onEdt(() -> {
                f.clicks.get(0).actionPerformed(null);
                return null;
            });
        }
        assertThat(f.window.specs).extracting(ConnectionSpec::name).containsExactly("shop-db (docker)");
        assertThat(f.window.specs.get(0).engine()).isEqualTo(DbEngine.POSTGRES);
        assertThat(f.window.specs.get(0).port()).isEqualTo(15432);
        assertThat(f.saved()).contains("shop-db (docker)");
    }
}
