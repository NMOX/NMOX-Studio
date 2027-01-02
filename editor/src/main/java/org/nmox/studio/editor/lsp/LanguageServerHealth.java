package org.nmox.studio.editor.lsp;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import javax.swing.Icon;
import javax.swing.ImageIcon;
import org.nmox.studio.editor.lsp.LanguageServerCatalog.Server;
import org.openide.awt.NotificationDisplayer;
import org.openide.awt.StatusDisplayer;
import org.openide.util.NbBundle;

/**
 * Turns a missing language server from silence into a one-line answer.
 * When a file's server can't launch, the developer gets a single
 * notification — once per language per session — naming the binary and
 * the command to install it, click-to-copy. No nagging, no modal: just
 * the answer to "why is there no hover here?".
 */
public final class LanguageServerHealth {

    private static final Set<String> REPORTED = ConcurrentHashMap.newKeySet();
    static final Icon ICON = dot();

    /**
     * Languages whose missing LSP is NOT worth a notification (David's
     * review, 2026-08-11): the stylesheet family ships first-class
     * BUILT-IN intelligence — color swatches, design-token completion
     * with swatch icons, the ⌘-click token jump, the color picker, and
     * ⌥⌘E — so greeting a designer's first .css open with
     * "intelligence unavailable" undersells the product's own feature
     * set to nag about a server that is merely additive (stylelint-lsp
     * still attaches silently when present). Languages stay on this
     * list only when the built-ins genuinely cover the daily loop; for
     * Go or Rust the LSP IS the intelligence and the notification
     * stays.
     */
    private static final Set<String> QUIET_BINARIES = Set.of(
            "vscode-css-language-server");

    private LanguageServerHealth() {
    }

    /** What the notice below offers: the user's own TypeScript, which is version 7 and brings its compiler. */
    static final Server OWN_TYPESCRIPT = new Server("TypeScript / JavaScript", TsNative.BINARY,
            "npm install -g typescript", java.util.List.of("npm", "install", "-g", "typescript"), false);

    /**
     * TypeScript 7 is here and its server cannot start, said once
     * (3.10.0; v2.85.0 said a different thing in this place). TypeScript
     * 7's server is its compiler, a binary npm installs for the machine
     * it runs on, so a {@code node_modules} filled on another system (a
     * Linux container's, mounted on a Mac) or installed without optional
     * packages has a TypeScript and no compiler to run. The user's own
     * TypeScript serves such a project ({@link TsNative#choose}), so the
     * notice names the version and its click installs one.
     *
     * <p>Until 3.10.0 this notice met every TypeScript 7 and offered
     * TypeScript 5, because the editor could only start
     * typescript-language-server, which needs a tsserver that 7 does not
     * ship.
     */
    public static void reportNoCompiler(String version) {
        if (!REPORTED.add("typescript:no-compiler")) {
            return;
        }
        Server s = OWN_TYPESCRIPT;
        String install = s.install();
        // the refusal speaks in the log too (a walk reads logs, not balloons)
        java.util.logging.Logger.getLogger(LanguageServerHealth.class.getName()).info(
                "TypeScript " + version + " has no compiler binary for this machine (@typescript/"
                + TsNative.platformPackage() + "); its language server was not started — " + install);
        if (forgeRun()) {
            return; // a docs picture shows the product, not this machine's toolchain
        }
        NotificationDisplayer.getDefault().notify(NbBundle.getMessage(LanguageServerHealth.class, "LanguageServerHealth_tsTitle"), ICON,
                NbBundle.getMessage(LanguageServerHealth.class, "LanguageServerHealth_tsNoCompiler", version,
                        clickInstalls(s) ? NbBundle.getMessage(LanguageServerHealth.class, "LanguageServerHealth_tsClickInstall", install)
                                : NbBundle.getMessage(LanguageServerHealth.class, "LanguageServerHealth_tsRun", install)),
                e -> {
                    if (clickInstalls(s)) {
                        runInstall(s, java.util.List.of("typescript:no-compiler"));
                    } else {
                        Toolkit.getDefaultToolkit().getSystemClipboard()
                                .setContents(new StringSelection(install), null);
                        StatusDisplayer.getDefault().setStatusText(NbBundle.getMessage(LanguageServerHealth.class, "LanguageServerHealth_copied", install));
                    }
                });
    }

    /**
     * Angular's server is of the project's own major version, or its
     * templates stay without a word: npm installs the newest one whose
     * {@code engines} accept the Node that is there, so an old Node gets a
     * server several versions behind and nothing says so (ledger 140). Said
     * once for a project; the server is started all the same.
     *
     * @param modules the {@code node_modules} both lie in
     */
    static void reportOldAngular(File modules) {
        String server = versionOf(new File(modules, "@angular/language-server"));
        String core = versionOf(new File(modules, "@angular/core"));
        if (major(server) < 0 || major(core) <= major(server) || !REPORTED.add("angular:old:" + modules)) {
            return;
        }
        String install = LanguageServerCatalog.forBinary("ngserver").install();
        java.util.logging.Logger.getLogger(LanguageServerHealth.class.getName()).info(
                "Angular " + core + " with language server " + server + "; the installed Node decided that version");
        if (forgeRun()) {
            return;
        }
        notice.show(NbBundle.getMessage(LanguageServerHealth.class, "LanguageServerHealth_angularOldTitle"),
                NbBundle.getMessage(LanguageServerHealth.class, "LanguageServerHealth_angularOld", core, server, install), () -> {
                    Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(install), null);
                    StatusDisplayer.getDefault().setStatusText(NbBundle.getMessage(LanguageServerHealth.class, "LanguageServerHealth_copied", install));
                });
    }

    /** An installed package's own version; digits and dots, or nothing. */
    private static String versionOf(File installed) {
        try {
            String version = new org.json.JSONObject(org.nmox.studio.core.util.BoundedReads.read(
                    new File(installed, "package.json").toPath())).optString("version", "");
            return version.matches("\\d{1,5}(\\.\\d{1,5}){0,3}([-+][\\w.]{1,20})?") ? version : "";
        } catch (java.io.IOException | RuntimeException unreadable) {
            return "";
        }
    }

    private static int major(String version) {
        return version.isEmpty() ? -1 : Integer.parseInt(version.replaceAll("[.+-].*", ""));
    }

    /**
     * A TypeScript 7 serves a project written for an older one, and that
     * project's errors are not shown ({@link TsNative#shownFor}): said
     * once, with the install that changes it (3.18.0).
     *
     * @param project the version the project has
     * @param serving the version that serves meanwhile
     * @param also ESLint's server when the project uses it and it is
     *        missing too: one notice and one click for both, or null
     */
    static void reportErrorsNotShown(String project, String serving, Server also) {
        Server own = LanguageServerCatalog.forBinary(LanguageServers.TYPESCRIPT_BINARY);
        String alsoKey = also == null ? null : reportKey(also);
        Server both = also == null || REPORTED.contains(alsoKey) ? null : together(own, also);
        if (!REPORTED.add(own.binary())) {
            return;
        }
        java.util.List<String> keys = new java.util.ArrayList<>(java.util.List.of(own.binary()));
        Server installed = own;
        if (both != null && clickInstalls(both)) {
            REPORTED.add(alsoKey);
            keys.add(alsoKey);
            installed = both;
        }
        Server s = installed;
        java.util.logging.Logger.getLogger(LanguageServerHealth.class.getName()).info(
                "TypeScript " + serving + " serves a project that uses TypeScript " + project
                + "; its errors are not shown \u2014 " + s.install());
        if (forgeRun()) {
            return; // a docs picture shows the product, not this machine's toolchain
        }
        notice.show(NbBundle.getMessage(LanguageServerHealth.class, "LanguageServerHealth_tsQuietTitle"),
                NbBundle.getMessage(LanguageServerHealth.class, "LanguageServerHealth_tsQuiet", project, serving, s.binary(),
                        clickInstalls(s) ? NbBundle.getMessage(LanguageServerHealth.class, "LanguageServerHealth_tsClickInstall", s.install())
                                : NbBundle.getMessage(LanguageServerHealth.class, "LanguageServerHealth_tsRun", s.install())),
                () -> {
                    if (clickInstalls(s)) {
                        runInstall(s, java.util.List.copyOf(keys));
                    } else {
                        Toolkit.getDefaultToolkit().getSystemClipboard()
                                .setContents(new StringSelection(s.install()), null);
                        StatusDisplayer.getDefault().setStatusText(NbBundle.getMessage(LanguageServerHealth.class, "LanguageServerHealth_copied", s.install()));
                    }
                });
    }

    /**
     * A TypeScript 7 checks a project that asks for another version and has
     * not installed it: said once for each project (ledger 151).
     *
     * @param asked the version as package.json writes it
     * @param serving the version that checks meanwhile
     * @param install the project's own package manager's install, which the click copies
     */
    static void reportNotInstalledYet(java.io.File project, String asked, String serving, String install) {
        if (!REPORTED.add("typescript:not-installed:" + project.getAbsolutePath())) {
            return;
        }
        java.util.logging.Logger.getLogger(LanguageServerHealth.class.getName()).info(
                "A project asks for TypeScript " + asked + ", which is not installed yet; its errors come from TypeScript "
                + serving + " \u2014 " + install);
        if (forgeRun()) {
            return; // a docs picture shows the product, not this machine's toolchain
        }
        notice.show(NbBundle.getMessage(LanguageServerHealth.class, "LanguageServerHealth_tsNotYetTitle", serving),
                NbBundle.getMessage(LanguageServerHealth.class, "LanguageServerHealth_tsNotYet", asked, serving,
                        NbBundle.getMessage(LanguageServerHealth.class, "LanguageServerHealth_tsRun", install)),
                () -> {
                    Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(install), null);
                    StatusDisplayer.getDefault().setStatusText(NbBundle.getMessage(LanguageServerHealth.class, "LanguageServerHealth_copied", install));
                });
    }

    /**
     * True under the docs forge ({@code -Dnmox.shots.dir}, the UpdateCheck
     * precedent): a balloon about THIS machine's missing or wrong toolchain
     * would be painted into every documentation picture. The log still speaks.
     */
    static boolean forgeRun() {
        return System.getProperty("nmox.shots.dir") != null;
    }

    /** Called when a server binary failed to launch; notifies at most once per binary. */
    public static void reportMissing(String binary) {
        reportMissing(binary, LanguageServerCatalog.forBinary(binary));
    }

    /**
     * As {@link #reportMissing(String)}, with the install the launch
     * site worked out for this project in place of the catalog's: what
     * the notice shows is what its click runs.
     */
    static void reportMissing(String binary, Server s) {
        if (binary == null || QUIET_BINARIES.contains(binary)
                || !REPORTED.add(binary)) {
            return; // already told them, or built-ins cover this family
        }
        String language = s != null ? s.language() : binary;
        String install = s != null ? s.install()
                : "install " + binary + " and put it on your PATH";
        String title = NbBundle.getMessage(LanguageServerHealth.class, "LanguageServerHealth_title", language);
        if (forgeRun()) {
            java.util.logging.Logger.getLogger(LanguageServerHealth.class.getName()).info(
                    language + " server " + binary + " is missing — " + install);
            return;
        }
        notice.show(title, detail(s, binary, install),
                () -> {
                    if (clickInstalls(s)) {
                        runInstall(s, java.util.List.of(binary));
                    } else {
                        Toolkit.getDefaultToolkit().getSystemClipboard()
                                .setContents(new StringSelection(install), null);
                        StatusDisplayer.getDefault().setStatusText(NbBundle.getMessage(LanguageServerHealth.class, "LanguageServerHealth_copied", install));
                    }
                });
    }

    /**
     * As {@link #reportMissing(String, Server)}, for a server whose
     * project also uses a second server that is missing too: one notice
     * and one click for both.
     *
     * <p>A TypeScript project with an ESLint configuration starts two
     * servers for one file, and a machine new to this product has
     * neither. That was two notices, each with its own install, and a
     * person who clicked one still had no lint or no types. When both
     * installs are the same kind of command ({@link #together}) the notice
     * names both languages and its click installs both; when they are
     * not, or the second was reported already, this is the single report
     * it always was, and the second server says so itself.
     *
     * @param also the other server's install, or null when the project
     *             has no other server missing
     */
    static void reportMissing(String binary, Server s, Server also) {
        Server both = also == null ? null : together(s, also);
        String alsoKey = also == null ? null : reportKey(also);
        if (both == null || binary == null || !clickInstalls(both)
                || REPORTED.contains(binary) || REPORTED.contains(alsoKey)) {
            reportMissing(binary, s);
            return;
        }
        REPORTED.add(binary);
        REPORTED.add(alsoKey);
        String title = NbBundle.getMessage(LanguageServerHealth.class, "LanguageServerHealth_title", both.language());
        if (forgeRun()) {
            java.util.logging.Logger.getLogger(LanguageServerHealth.class.getName()).info(
                    both.language() + " servers " + both.binary() + " are missing — " + both.install());
            return;
        }
        notice.show(title, detail(both, both.binary(), both.install()),
                () -> runInstall(both, java.util.List.of(binary, alsoKey)));
    }

    /** Shows a notice whose click is an install. */
    interface Notice {
        void show(String title, String detail, Runnable click);
    }

    /** The notification. Swapped by tests, which have no notification area to read. */
    static Notice notice = (title, detail, click) ->
            NotificationDisplayer.getDefault().notify(title, ICON, detail, e -> click.run());

    /** Whether a package manager is here to run an install with: a PATH look. Swapped by tests. */
    static java.util.function.Predicate<String> toolchain = LanguageServerCatalog::isInstalled;

    /** The name a server's missing report is remembered under: its binary, and for the user's own TypeScript the word the launch site uses. */
    static String reportKey(Server s) {
        return s == OWN_TYPESCRIPT ? "typescript" : s.binary();
    }

    /** What every install that can be joined begins with: the user's own npm, installing for the machine. */
    private static final java.util.List<String> NPM_GLOBAL = java.util.List.of("npm", "install", "-g");

    /**
     * One install for two servers, or null when they cannot be one: both
     * must be {@code npm install -g} of packages the catalog names, for the
     * machine and not into a project. The joined command is the first one
     * with the second's packages after it, so nothing runs that the two
     * clicks would not have run.
     */
    static Server together(Server a, Server b) {
        if (a == null || b == null || a.projectLocal() || b.projectLocal()
                || !startsWithNpmGlobal(a.command()) || !startsWithNpmGlobal(b.command())) {
            return null;
        }
        java.util.List<String> command = new java.util.ArrayList<>(a.command());
        StringBuilder install = new StringBuilder(a.install());
        for (String word : b.command().subList(NPM_GLOBAL.size(), b.command().size())) {
            if (!command.contains(word)) {
                command.add(word);
                install.append(' ').append(word);
            }
        }
        return new Server(a.language() + ", " + b.language(), a.binary() + ", " + b.binary(),
                install.toString(), java.util.List.copyOf(command), false);
    }

    private static boolean startsWithNpmGlobal(java.util.List<String> command) {
        return command != null && command.size() > NPM_GLOBAL.size()
                && command.subList(0, NPM_GLOBAL.size()).equals(NPM_GLOBAL);
    }

    /**
     * The zero-friction question (Angular-top arc): when the catalog
     * knows the exact argv AND its package manager is here, the click
     * should RUN the install — the trust-gated, project-aware
     * {@link LanguageServerInstaller} the Tools panel already uses —
     * instead of handing the developer a string to paste somewhere.
     * Everything else keeps click-to-copy.
     */
    static boolean clickInstalls(Server s) {
        return s != null && s.autoInstallable()
                && toolchain.test(s.installer());
    }

    /** The notification body, matched to what the click will actually do. */
    static String detail(Server s, String binary, String install) {
        if (clickInstalls(s)) {
            return s.projectLocal()
                    ? NbBundle.getMessage(LanguageServerHealth.class, "LanguageServerHealth_clickInstallProject", binary, install)
                    : NbBundle.getMessage(LanguageServerHealth.class, "LanguageServerHealth_clickInstall", binary, install);
        }
        return NbBundle.getMessage(LanguageServerHealth.class, "LanguageServerHealth_clickCopy", binary, install);
    }

    /** Starts an install on the user's click. Swapped by tests, which run nothing. */
    static java.util.function.BiConsumer<Server, LanguageServerInstaller.Listener> installer =
            LanguageServerInstaller::install;

    /** Sends the open editors to their servers again; false when it could not. Swapped by tests. */
    static java.util.function.BooleanSupplier restart = ServerRestart::reopenEditorsInServers;

    /** Where the restart runs: it starts processes, and the install's callback is the process's own thread. Swapped by tests. */
    static java.util.function.Consumer<Runnable> lane =
            new org.openide.util.RequestProcessor("Language server install", 1)::post;

    /** What the status line is told. Swapped by tests. */
    static java.util.function.Consumer<String> status = text -> java.awt.EventQueue.invokeLater(() ->
            StatusDisplayer.getDefault().setStatusText(org.nmox.studio.core.util.PlainStatus.text(text)));

    /**
     * The click: runs the install, and when it has succeeded starts the
     * servers for the editors already open.
     *
     * <p>It used to say "reopen the file to start it". The platform's
     * client asks for a file's servers when its editor appears and not
     * again, so the server just installed knew no open file; and the
     * first look for its binary, the one that found it missing, was
     * remembered for the life of the session ({@code ToolLocator}), so a
     * reopened TypeScript file was answered from memory that nothing
     * serves it. Both are undone here: the binaries are looked for
     * afresh ({@link LanguageServerInstaller}), and the client is asked
     * to send every open editor to its servers again, the way a Workspace
     * Trust grant asks ({@link ServerRestart}). When that way is not
     * there, the old sentence is said, so nothing is promised that did
     * not happen.
     *
     * @param reported the names this install's missing reports are
     *                 remembered under: forgotten on success, so a server
     *                 that still cannot start is reported again
     */
    static void runInstall(Server s, java.util.List<String> reported) {
        installer.accept(s, new LanguageServerInstaller.Listener() {
            @Override
            public void onStarted(Server server) {
                status.accept(NbBundle.getMessage(LanguageServerHealth.class, "LanguageServerHealth_installing", server.binary()));
            }

            @Override
            public void onFinished(Server server, LanguageServerInstaller.Result result,
                    int exitCode) {
                switch (result) {
                    case INSTALLED -> {
                        reported.forEach(REPORTED::remove);
                        startInstalled(server.binary());
                    }
                    case NEEDS_PROJECT -> status.accept(NbBundle.getMessage(LanguageServerHealth.class, "LanguageServerHealth_needsProject", server.binary()));
                    case NEEDS_TOOLCHAIN -> status.accept(NbBundle.getMessage(LanguageServerHealth.class, "LanguageServerHealth_needsToolchain", server.installer()));
                    default -> status.accept(NbBundle.getMessage(LanguageServerHealth.class, "LanguageServerHealth_installFailed", server.binary(), String.valueOf(exitCode)));
                }
            }
        });
    }

    /**
     * What was installed starts for the editors already open, whichever
     * door it was installed through: the notice, or Tools ▸ Language
     * Servers…, which until 3.18.0 left the open files as they were.
     */
    static void startInstalled(String binaries) {
        ServerHello.forgetPauses();
        lane.accept(() -> {
            // a TypeScript 7 that stood in for this server makes way for it
            StandIns.end(null);
            status.accept(restart.getAsBoolean()
                    ? NbBundle.getMessage(LanguageServerHealth.class, "LanguageServerHealth_installedStarted", binaries)
                    : NbBundle.getMessage(LanguageServerHealth.class, "LanguageServerHealth_installed", binaries));
        });
    }

    /** Forget the session's reports — so a freshly-installed server can re-notify if still missing. */
    static void resetForTest() {
        REPORTED.clear();
    }

    /** A small amber attention dot, so the notification needs no icon resource. */
    private static Icon dot() {
        BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(240, 196, 25));
        g.fillOval(3, 3, 10, 10);
        g.setColor(new Color(150, 120, 10));
        g.drawOval(3, 3, 10, 10);
        g.dispose();
        return new ImageIcon(img);
    }
}
