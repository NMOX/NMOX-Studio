package org.nmox.studio.apiclient.ui;

import java.awt.event.ActionListener;
import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.swing.Icon;
import javax.swing.JComponent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.api.WorkspaceIO;
import org.nmox.studio.apiclient.model.ApiModel.Collection;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;
import org.nmox.studio.core.spi.LiveServings;
import org.nmox.studio.core.spi.ProjectAim;
import org.openide.awt.Notification;
import org.openide.awt.NotificationDisplayer;
import org.openide.util.Lookup;
import org.openide.util.lookup.Lookups;
import org.openide.util.lookup.ProxyLookup;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The offer to set {@code {{baseUrl}}}, on the real window: an address is
 * offered once, and a click that comes later than a change of the person's
 * own does not write over it. ({@code BaseUrlOfferTest} holds which
 * serving is offered at all.)
 */
class ServingOffersWindowTest {

    private static final String URL = "http://127.0.0.1:5173";

    @TempDir
    Path personal;
    @TempDir
    File project;

    /** Keeps each balloon's click. */
    private static final class Balloons extends NotificationDisplayer {

        final List<ActionListener> clicks = new ArrayList<>();

        @Override
        public Notification notify(String title, Icon icon, String details, ActionListener click, Priority priority) {
            clicks.add(click);
            return shown();
        }

        @Override
        public Notification notify(String title, Icon icon, JComponent balloon, JComponent popup, Priority priority) {
            return shown();
        }

        private static Notification shown() {
            return new Notification() {
                @Override
                public void clear() {
                }
            };
        }
    }

    /** The project this window is aimed at, and nothing else of the rack. */
    private ProjectAim aim() {
        return (ProjectAim) java.lang.reflect.Proxy.newProxyInstance(ProjectAim.class.getClassLoader(),
                new Class<?>[]{ProjectAim.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "projectDir" -> project;
                    case "recentProjects" -> List.of();
                    default -> null;
                });
    }

    private void serving(SecretWindowFixture f, ApiClientTopComponent window, Balloons balloons) throws Exception {
        f.onEdt(window, () -> Lookups.executeWith(
                new ProxyLookup(Lookups.fixed(aim(), balloons), Lookup.getDefault()),
                () -> window.offers.onServings(List.of(new LiveServings.Serving(
                        "dev-1", "DEV-SERVER", URL, LiveServings.Kind.WEB, project)))));
    }

    private static Environment environment(String name) {
        Environment e = new Environment();
        e.name = name;
        return e;
    }

    private ApiClientTopComponent open(SecretWindowFixture f, Environment... environments) throws Exception {
        Workspace w = new Workspace();
        w.collections.add(new Collection());
        w.environments.addAll(List.of(environments));
        WorkspaceIO.save(project, w);
        return f.loaded(project);
    }

    @Test
    @DisplayName("an address is offered once, and the click sets it")
    void offeredOnce() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            ApiClientTopComponent window = open(f, environment("Local"));
            Balloons balloons = new Balloons();
            serving(f, window, balloons);
            serving(f, window, balloons);
            assertThat(balloons.clicks).hasSize(1);
            assertThat(SecretWindowFixture.workspace(window).active().variables).as("not before the click").isEmpty();

            f.onEdt(window, () -> balloons.clicks.get(0).actionPerformed(null));
            assertThat(SecretWindowFixture.workspace(window).active().variables).containsEntry("baseUrl", URL);
        }
    }

    @Test
    @DisplayName("a base URL typed after the offer is not written over by its click")
    void aValueOfOnesOwnStays() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            ApiClientTopComponent window = open(f, environment("Local"));
            Balloons balloons = new Balloons();
            serving(f, window, balloons);
            Environment env = SecretWindowFixture.workspace(window).active();
            env.variables.put("baseUrl", "https://typed.example.com");

            f.onEdt(window, () -> balloons.clicks.get(0).actionPerformed(null));
            assertThat(env.variables).containsEntry("baseUrl", "https://typed.example.com");
        }
    }

    @Test
    @DisplayName("an environment made after the offer to create one is left as the only one")
    void anEnvironmentOfOnesOwnStays() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            ApiClientTopComponent window = open(f);
            Workspace w = SecretWindowFixture.workspace(window);
            w.environments.clear();
            Balloons balloons = new Balloons();
            serving(f, window, balloons);
            assertThat(balloons.clicks).hasSize(1);
            w.environments.add(environment("Mine"));

            f.onEdt(window, () -> balloons.clicks.get(0).actionPerformed(null));
            assertThat(w.environments).extracting(e -> e.name).containsExactly("Mine");
        }
    }
}
