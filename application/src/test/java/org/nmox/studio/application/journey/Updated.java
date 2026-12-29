package org.nmox.studio.application.journey;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * An older release, installed as its installer leaves it, brings itself up
 * to date the way a person has it done: Tools, Plugins, Update, the licence,
 * Restart Now. By name alone, because it needs that older app and the real
 * update centre; the Update gauntlet workflow makes it on each system.
 *
 * <p>{@code scripts/update-gauntlet.sh} asks the platform's command line for
 * the same update, on Linux. The window is another way in, and the restart is
 * where the systems differ: Windows cannot replace a module that is in use,
 * so there the launcher does it, between one run and the next.
 */
final class Updated {

    private static final URI LIST = URI.create("https://github.com/NMOX/NMOX-Studio/releases/latest/download/updates.xml");
    private static final int MODULES = 11;
    private static final String PLUGINS = "dialog:Plugins";
    private static final String INSTALLER = "dialog:Plugin Installer";

    private Updated() {
    }

    static void updated(Runner.Stage stage) throws Exception {
        Journal journal = stage.journal();
        // what the release says of itself, asked by this process and not by the app
        String newest = offered(HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build().send(
                HttpRequest.newBuilder(LIST).timeout(Duration.ofSeconds(60)).build(), HttpResponse.BodyHandlers.ofString()).body());
        Path log = stage.work().resolve("userdir/var/log/messages.log");
        try (App app = stage.start()) {
            journal.await("the window is up", 120, () -> app.ask("ready").get(0).equals("true"));
            journal.await("it has written down what it runs", 30, () -> running(log).size() == MODULES);
            Map<String, String> before = running(log);
            journal.note("it runs " + before);
            Journal.check(!before.containsValue(newest),
                    "this is not an older release than " + newest + ": " + before);

            app.ask("press", "System", "org.netbeans.modules.autoupdate.ui.actions.PluginManagerAction");
            journal.await("it can be asked to look", 120, () -> can(app, PLUGINS, "Check for Updates"));
            app.ask("act", PLUGINS, "push button", "Check for Updates");
            journal.await("the modules are offered", 120, () -> updates(app) != null && updates(app).equals("Updates (" + MODULES + ")"));
            // the tab has its name a moment before it can be pressed (3.24.3's gauntlet, on Linux)
            journal.await("their tab can be opened", 60, () -> can(app, PLUGINS, "Updates (" + MODULES + ")"));
            app.ask("act", PLUGINS, "page tab", updates(app));
            journal.await("they can be updated", 60, () -> can(app, PLUGINS, "Update"));
            app.picture("offered");
            app.ask("act", PLUGINS, "push button", "Update");

            journal.await("the installer is up", 60, () -> can(app, INSTALLER, "Next >"));
            app.ask("act", INSTALLER, "push button", "Next >");
            String accept = "I accept the terms in all of the license agreements.";
            journal.await("it shows the licence", 60, () -> can(app, INSTALLER, accept));
            app.ask("act", INSTALLER, "check box", accept);
            journal.await("it can go on", 30, () -> can(app, INSTALLER, "Update"));
            app.ask("act", INSTALLER, "push button", "Update");
            try {
                journal.await("the modules were fetched, and it asks for a restart", 900, () -> can(app, INSTALLER, "Restart Now"));
            } finally {
                app.picture("fetched");
                app.ask("dialogs").forEach(d -> journal.note("on the screen: " + Wire.fields(d)));
            }
            app.ask("act", INSTALLER, "radio button", "Restart Now");
            app.ask("act", INSTALLER, "push button", "Finish");
            app.comesBack(300);
            journal.await("the window is up again, and it has written down what it runs", 30, () -> running(log).size() == MODULES);
            Map<String, String> after = running(log);
            journal.note("it runs " + after);
            app.picture("updated");
            app.ask("dialogs").forEach(d -> journal.note("on the screen: " + Wire.fields(d)));
            Journal.check(after.keySet().equals(before.keySet()) && after.values().stream().allMatch(newest::equals),
                    "not every module is the release's " + newest + ": " + after);
            String said = Files.readString(log);
            Journal.check(!said.contains("SEVERE"), "the updated app reports a failure: " + said.lines().filter(l -> l.contains("SEVERE")).toList());
        }
    }

    /** The version the list names for our core module. */
    static String offered(String list) {
        Matcher m = Pattern.compile("OpenIDE-Module=\"org\\.nmox\\.NMOX\\.Studio\\.core\"[^>]*?OpenIDE-Module-Specification-Version=\"([0-9.]+)\"", Pattern.DOTALL).matcher(list);
        Journal.check(m.find(), "the list of updates names no core module");
        return m.group(1);
    }

    /** Our modules as the platform wrote them down when it turned them on, with their versions. */
    static Map<String, String> running(Path log) throws IOException {
        Map<String, String> on = new TreeMap<>();
        if (!Files.exists(log)) {
            return on;
        }
        Matcher m = Pattern.compile("org\\.nmox\\.NMOX\\.Studio\\.([a-z0-9]+) \\[([0-9.]+)").matcher(Files.readString(log));
        while (m.find()) {
            on.put(m.group(1), m.group(2));
        }
        return on;
    }

    private static String updates(App app) throws IOException {
        return app.ask("controls", PLUGINS).stream().map(c -> Wire.fields(c).get(1)).filter(n -> n.startsWith("Updates")).findFirst().orElse(null);
    }

    /** False too while the window is not there: it is what the wait is for. */
    private static boolean can(App app, String scope, String name) throws IOException {
        try {
            return app.ask("controls", scope).stream().map(Wire::fields).anyMatch(c -> c.get(1).equals(name) && c.get(2).equals("enabled"));
        } catch (Failed notYet) {
            return false;
        }
    }
}
