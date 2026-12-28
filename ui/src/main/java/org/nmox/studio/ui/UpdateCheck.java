package org.nmox.studio.ui;

import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.prefs.Preferences;
import org.nmox.studio.core.http.HttpClientFactory;
import org.nmox.studio.core.util.Versions;
import org.openide.modules.OnStart;
import org.openide.util.NbPreferences;

/**
 * A daily driver should mention when a newer release exists. Once per
 * day, well after startup and entirely off the EDT, this asks GitHub
 * for the latest release tag and — only if it outranks the stamped
 * version this build carries — shows one quiet notification. Dev builds
 * (unstamped "1.0") never check; offline failures never nag; the
 * {@code updateCheck} preference turns it off.
 *
 * <p>Clicking the notification opens the <b>in-app Plugin Manager</b> —
 * the same destination the platform's own (weekly) autoupdate check
 * uses, so the two channels never send the user to two contradictory
 * update procedures (the daily heads-up is the earlier signal; both
 * land on the one in-app updater). Only if the Plugin Manager action
 * can't be resolved does it fall back to opening the releases page.
 */
@OnStart
@org.openide.util.NbBundle.Messages({
    "UpdateCheck_availableTitle=NMOX Studio {0} is available",
    "UpdateCheck_availableBody=You''re on {0}. Click to open the Plugin Manager."
})
public class UpdateCheck implements Runnable {

    static final String RELEASES_API =
            "https://api.github.com/repos/NMOX/NMOX-Studio/releases/latest";
    static final String RELEASES_PAGE =
            "https://github.com/NMOX/NMOX-Studio/releases";

    @Override
    public void run() {
        // The autoupdate machinery warns at first touch when
        // netbeans.default_userdir_root is unset. The launcher conf cannot
        // set it safely — the value contains "Application Support" and the
        // conf parsers word-split on the space (ledger 22, two attempts).
        // Setting it here is launcher-free and beats every consumer: the
        // earliest reader is this class's own check, 15s after UI-ready.
        if (System.getProperty("netbeans.default_userdir_root") == null) {
            java.io.File userdir = org.openide.modules.Places.getUserDirectory();
            if (userdir != null && userdir.getParentFile() != null) {
                System.setProperty("netbeans.default_userdir_root",
                        userdir.getParentFile().getAbsolutePath());
            }
        }
        org.nmox.studio.ui.update.ReleaseUpdates.forgetPlainAddress(NbPreferences.root());
        if (System.getProperty("nmox.shots.dir") != null) {
            return; // the docs screenshot forge: no network, no balloons in shots
        }
        Preferences prefs = prefsNode();
        if (!prefs.getBoolean("updateCheck", true)) {
            return;
        }
        long last = prefs.getLong("updateCheck.lastRun", 0);
        if (System.currentTimeMillis() - last < Duration.ofDays(1).toMillis()) {
            return;
        }
        String running = Versions.extract(currentVersion());
        if (!Versions.isStamped(running)) {
            return; // dev build: nothing meaningful to compare
        }
        org.openide.windows.WindowManager.getDefault().invokeWhenUIReady(() ->
                org.openide.util.RequestProcessor.getDefault().post(
                        () -> check(prefs, running), 15_000));
    }

    /**
     * The node the check reads and stamps. Tests point this at a scratch
     * node (the v1.225.0 WorkspaceTrust idiom): NbPreferences is backed
     * by the REAL user store, shared across surefire forks, and the
     * windows lane proved two forks racing one node — a putLong from
     * one JVM read back as another fork's state (UpdateCheckTest's
     * second flake, 2026-08-23; the watchlist's isolation clause).
     */
    private static volatile Preferences prefsOverride;

    /** Tests point the check at a scratch node; null restores the real one. */
    static void overridePrefsForTest(Preferences node) {
        prefsOverride = node;
    }

    private static Preferences prefsNode() {
        Preferences override = prefsOverride;
        return override != null ? override : NbPreferences.root().node("nmox/ui");
    }

    private void check(Preferences prefs, String running) {
        prefs.putLong("updateCheck.lastRun", System.currentTimeMillis());
        try {
            HttpResponse<java.io.InputStream> response = HttpClientFactory.shared().send(
                    HttpRequest.newBuilder(URI.create(RELEASES_API))
                            .timeout(Duration.ofSeconds(10))
                            .header("Accept", "application/vnd.github+json")
                            .build(),
                    HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() != 200) {
                return;
            }
            // bounded read: the GitHub release JSON is small; cap at 2 MB so a
            // redirected/hostile endpoint can't OOM the IDE on a boot check
            String bodyText;
            try (java.io.InputStream in = response.body()) {
                // the body has its own 10 s deadline: the request timeout ends
                // at the headers, and a stalled GitHub body leaked a thread per check
                bodyText = org.nmox.studio.core.http.HttpBodies
                        .readUtf8(in, 2 * 1024 * 1024, Duration.ofSeconds(10)).text();
            }
            String latest = latestTag(bodyText);
            if (latest == null || Versions.compare(running, latest) >= 0) {
                return;
            }
            javax.swing.SwingUtilities.invokeLater(() ->
                    org.openide.awt.NotificationDisplayer.getDefault().notify(
                            Bundle.UpdateCheck_availableTitle(latest),
                            javax.swing.UIManager.getIcon("OptionPane.informationIcon"),
                            Bundle.UpdateCheck_availableBody(running),
                            e -> openUpdater()));
        } catch (Exception offline) {
            // no network, rate-limited, whatever — a check must never nag
        }
    }

    /** Pulls the version out of the tag_name field without a JSON dependency. */
    static String latestTag(String body) {
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("\"tag_name\"\\s*:\\s*\"v?([0-9][0-9.]*)\"").matcher(body);
        return m.find() ? m.group(1) : null;
    }

    /**
     * The branded product version — through core.util.ProductVersion,
     * the ONE reader that can see the platform's branded bundle. The raw
     * read that lived here from v1.25.0 to v2.66.0 threw from a module
     * classloader and returned null in every shipped build, so the daily
     * notifier skipped as "dev" for its whole life (measured v2.67.0).
     */
    static String currentVersion() {
        return org.nmox.studio.core.util.ProductVersion.current();
    }

    /** The platform's Plugin Manager action — the in-app update UI. */
    static final String PLUGIN_MANAGER_CATEGORY = "System";
    static final String PLUGIN_MANAGER_ID =
            "org.netbeans.modules.autoupdate.ui.actions.PluginManagerAction";

    /**
     * Opens the in-app Plugin Manager (where the update center offers the
     * new NBMs), so this daily notice and the platform's weekly autoupdate
     * balloon converge on one updater. Falls back to the releases web page
     * only if the action can't be resolved (a stripped platform).
     */
    private static void openUpdater() {
        javax.swing.Action pluginManager = org.openide.awt.Actions.forID(
                PLUGIN_MANAGER_CATEGORY, PLUGIN_MANAGER_ID);
        if (pluginManager != null) {
            pluginManager.actionPerformed(
                    new java.awt.event.ActionEvent(pluginManager, 0, "open"));
            return;
        }
        openReleases();
    }

    private static void openReleases() {
        try {
            java.awt.Desktop.getDesktop().browse(URI.create(RELEASES_PAGE));
        } catch (Exception ignored) {
            // the notification text carries enough to find it by hand
        }
    }
}
