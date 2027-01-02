package org.nmox.studio.tools.npm;

import org.nmox.studio.core.process.PlainServer;
import org.nmox.studio.core.spi.LiveRuns;
import java.io.File;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.netbeans.api.progress.ProgressHandle;
import org.netbeans.spi.project.ActionProvider;
import org.nmox.studio.rack.devices.ProjectInspector;
import org.nmox.studio.rack.devices.ProjectInspector.ProjectKind;
import org.nmox.studio.rack.engine.CommandExecutor;
import org.openide.filesystems.FileUtil;
import org.openide.util.Lookup;

/**
 * Makes the platform's native Run / Build / Test / Clean actions
 * (toolbar, F6/F11, project menu) drive a web project the way its
 * toolchain expects. Each run aims the rack at the project, streams to
 * the same output bus the rack devices use, and shows in the status-bar
 * progress widget with a Cancel that actually kills the process — so the
 * IDE-native gestures and the rack are two faces of one mechanism, not
 * two parallel worlds.
 */
final class WebProjectActionProvider implements ActionProvider {

    private static final String[] SUPPORTED = {
        COMMAND_RUN, COMMAND_BUILD, COMMAND_TEST, COMMAND_CLEAN, COMMAND_DEBUG_SINGLE, COMMAND_DEBUG
    };

    /**
     * The file Debug Main Project would debug (v2.158.0): the project's
     * entry as {@link DebugEntries} reads it from the toolchain's own
     * contract, or null when the kind names none or the debugger does not
     * take it — then the platform's row and the toolbar's bug button stay
     * disabled, as they were for every web project before.
     */
    File debugMainEntry(org.nmox.studio.core.spi.DebugLauncher launcher) {
        File dir = FileUtil.toFile(project.getProjectDirectory());
        if (launcher == null || dir == null) {
            return null;
        }
        File entry = DebugEntries.mainEntry(dir, kindCache.get(dir, System.currentTimeMillis()));
        if (entry == null && kindCache.all(dir, System.currentTimeMillis()).containsKey(ProjectKind.NODE)) {
            entry = DebugEntries.mainEntry(dir, ProjectKind.NODE); // the part of it that has one, as Run does
        }
        return entry != null && launcher.supports(entry) ? entry : null;
    }

    /**
     * The editor's breakpoint debugger, reached through the core facade
     * (v2.157.0) so the platform's own Debug ▸ Debug File row (⇧⌘F5 in
     * every keymap profile) works on a web project's files. Looked up per
     * call — a null answer (editor absent) makes the row disabled, never a
     * dependency. Package-private seam for tests.
     */
    static java.util.function.Supplier<org.nmox.studio.core.spi.DebugLauncher> debugLauncher =
            org.nmox.studio.core.spi.DebugLauncher::find;

    /**
     * The one file Debug File would debug: the context's selected
     * DataObject (what the editor and the Projects tree publish), or its
     * FileObject; null when there is not exactly one, when it lies outside
     * this project, or when the debugger does not support its type.
     */
    static File debugTarget(Lookup context, File projectDir,
            org.nmox.studio.core.spi.DebugLauncher launcher) {
        if (launcher == null || context == null) {
            return null;
        }
        java.util.Collection<? extends org.openide.loaders.DataObject> dobs =
                context.lookupAll(org.openide.loaders.DataObject.class);
        java.util.Collection<? extends org.openide.filesystems.FileObject> fos =
                dobs.isEmpty() ? context.lookupAll(org.openide.filesystems.FileObject.class)
                        : dobs.stream().map(org.openide.loaders.DataObject::getPrimaryFile).toList();
        if (fos.size() != 1) {
            return null;
        }
        File file = FileUtil.toFile(fos.iterator().next());
        if (file == null || file.isDirectory() || projectDir == null
                || !file.toPath().toAbsolutePath().startsWith(projectDir.toPath().toAbsolutePath())) {
            return null;
        }
        return launcher.supports(file) ? file : null;
    }

    /** Distinguishes concurrent Runs of one project in the serving registry. */
    private static final java.util.concurrent.atomic.AtomicLong RUN_SEQ =
            new java.util.concurrent.atomic.AtomicLong();

    private final WebProject project;

    /** The address itself, and not the words alone: another tool says "Development Server (hot reload on)". */
    private static final java.util.regex.Pattern PHP_BANNER =
            java.util.regex.Pattern.compile("Development Server \\((https?://[^\\s)]+)\\)");

    /**
     * The serving URL a dev-server output line announces, or null.
     * Extracted pure (v1.216.0) so every branch is plainly testable:
     * the plain server (the STATIC lane) prints "Serving HTTP on 127.0.0.1
     * port 8000", and so does a {@code python3 -m http.server} that a
     * project's own script starts; the port is read off it, as IGNITION's
     * static lane does. Everything else rides the shared scan.
     */
    static String servingUrlFor(List<String> command, String line) {
        // our own server writes down every request, and what a request holds is its sender's
        return PlainServer.shown(command) != null && !line.startsWith("Serving HTTP") ? null : servingUrlFor(line);
    }

    static String servingUrlFor(String line) {
        String plain = stripAnsi(line);
        // the STATIC lane's port is probed, not pinned (v1.320.0), so the
        // URL comes from the port the banner NAMES — announcing the old
        // constant while it bound the next port up would register a
        // serving nothing listens on (the v1.93.0 class)
        java.util.regex.Matcher php = PHP_BANNER.matcher(plain);
        if (php.find()) {
            // php -S puts its address in brackets, and the shared scan would
            // take the closing one along
            return php.group(1) + "/";
        }
        return plain.contains("Serving HTTP")
                ? "http://localhost:" + org.nmox.studio.rack.devices.ServeUrls
                        .bannerPort(plain, PlainServer.PORT) + "/"
                : org.nmox.studio.rack.devices.ServeUrls.firstLocalUrl(plain);
    }

    /**
     * Drops ANSI escapes before the URL scan. The old strip removed only
     * {@code [36m}-style tails and left the ESC byte itself, which the
     * URL pattern's permissive char class then swallowed INTO the
     * captured URL (v1.216.0) — a colored banner produced a serving URL
     * with a trailing escape byte. Full CSI sequences plus any stray ESC.
     */
    static String stripAnsi(String line) {
        return line.replaceAll("\\u001B\\[[;\\d]*[ -/]*[@-~]", "")
                .replace("\u001B", "")
                .replaceAll("\\[[;\\d]*m", "");
    }

    WebProjectActionProvider(WebProject project) {
        this.project = project;
    }

    @Override
    public String[] getSupportedActions() {
        return SUPPORTED.clone();
    }

    @Override
    public boolean isActionEnabled(String command, Lookup context) {
        if (COMMAND_DEBUG_SINGLE.equals(command)) {
            return debugTarget(context, FileUtil.toFile(project.getProjectDirectory()),
                    debugLauncher.get()) != null;
        }
        if (COMMAND_DEBUG.equals(command)) {
            return debugMainEntry(debugLauncher.get()) != null;
        }
        // in this order: Run's command looks for a free port in some kinds,
        // and the platform asks this at every paint of the toolbar
        return saysWhyItDoesNotRun(command) != null || startOf(command) != null;
    }

    /**
     * Where that Run has nothing to start is said. A seam because the status strip
     * is one per JVM: a message set with an importance (a balloon, the
     * rack's patch refusal) outranks plain text until it clears, so a test
     * reading the strip reads whichever came first.
     */
    static volatile java.util.function.Consumer<String> noRunScriptStatus = text ->
            org.openide.awt.StatusDisplayer.getDefault().setStatusText(org.nmox.studio.core.util.PlainStatus.text(text));

    /**
     * What Run says in a project of a kind that can be run and has nothing
     * to start: the message's key, or null for any other kind and command.
     * A Node project with no dev, start or serve script (3.1.0) was simply
     * greyed - the one thing a newcomer presses first, disabled without a
     * word - and so was every Python and PHP one (ledger 160). It stays
     * pressable, and the press says why.
     */
    private String saysWhyItDoesNotRun(String command) {
        File dir = COMMAND_RUN.equals(command) ? FileUtil.toFile(project.getProjectDirectory()) : null;
        if (dir == null) {
            return null;
        }
        return switch (kindCache.get(dir, System.currentTimeMillis())) {
            case NODE, BUN -> NO_SCRIPT;
            case PYTHON -> "WebProjectActionProvider_noPythonFile";
            case PHP -> "WebProjectActionProvider_noPhpPage";
            case GO -> "WebProjectActionProvider_noGoProgram";
            default -> null;
        };
    }

    /** The one answer that comes with a window: the scripts the project does have. */
    private static final String NO_SCRIPT = "WebProjectActionProvider_noRunScript";

    @Override
    public void invokeAction(String command, Lookup context) {
        File dir = FileUtil.toFile(project.getProjectDirectory());
        if (COMMAND_DEBUG_SINGLE.equals(command)) {
            // the debugger owns its own trust prompt and lane (DapDebugAction):
            // the gate below belongs to the four command lanes, not to this door
            org.nmox.studio.core.spi.DebugLauncher launcher = debugLauncher.get();
            File target = debugTarget(context, dir, launcher);
            if (target != null) {
                launcher.debug(target);
            }
            return;
        }
        if (waitsForTheFolderJustOpened(command, dir)) {
            return;
        }
        if (COMMAND_DEBUG.equals(command)) {
            // same door, the project's entry instead of the selection
            org.nmox.studio.core.spi.DebugLauncher launcher = debugLauncher.get();
            File entry = debugMainEntry(launcher);
            if (entry != null) {
                launcher.debug(entry);
            }
            return;
        }
        Start start = startOf(command);
        if (start == null && dir != null && COMMAND_RUN.equals(command) && org.nmox.studio.rack.devices.Workspaces.isOne(dir)) {
            // the folder has packages and no script of its own: one of them is what runs
            if (choosing) {
                return; // pressed twice: the question is on its way, or open
            }
            choosing = true;
            RUN_RP.post(() -> {
                List<Start> packages;
                try {
                    packages = WhichPackage.runnable(dir);
                } catch (RuntimeException | Error broken) {
                    java.awt.EventQueue.invokeLater(() -> choosing = false);
                    throw broken;
                }
                java.awt.EventQueue.invokeLater(() -> {
                    try {
                        Start one = packages.isEmpty() ? null : whichPackage.apply(dir, packages);
                        if (one != null) {
                            go(command, context, dir, one);
                        } else if (packages.isEmpty()) {
                            sayWhy(command);
                        }
                    } finally {
                        choosing = false;
                    }
                });
            });
            return;
        }
        if (start == null && sayWhy(command)) {
            return;
        }
        go(command, context, dir, start);
    }

    /** What was opened last. A seam, as the main project is: the tests of this module have no platform that opens one. */
    interface Opening {

        boolean another(File project);

        void then(Runnable pressed);

        ActionProvider main();
    }

    static volatile Opening opening = new Opening() {
        @Override
        public boolean another(File project) {
            return org.nmox.studio.rack.service.RackService.getDefault().opensAnother(project);
        }

        @Override
        public void then(Runnable pressed) {
            org.nmox.studio.rack.service.RackService.getDefault().onceOpened(pressed);
        }

        @Override
        public ActionProvider main() {
            org.netbeans.api.project.Project main = org.netbeans.api.project.ui.OpenProjects.getDefault().getMainProject();
            return main == null ? null : main.getLookup().lookup(ActionProvider.class);
        }
    };

    /** A press waits already; the second of two presses is the same one. Event thread. */
    private static boolean pressed;

    /**
     * The toolbar goes on belonging to the project before until the platform
     * has opened the new one. A press in between is about the folder that is
     * in the window, so it is kept and goes to that one when it is there.
     */
    private static boolean waitsForTheFolderJustOpened(String command, File dir) {
        if (!opening.another(dir)) {
            return false;
        }
        if (!pressed) {
            pressed = true;
            opening.then(() -> {
                pressed = false;
                ActionProvider main = opening.main();
                if (main != null && main.isActionEnabled(command, Lookup.EMPTY)) {
                    main.invokeAction(command, Lookup.EMPTY);
                }
            });
        }
        return true;
    }

    /** Whether the question which package is asked, or on its way. */
    private volatile boolean choosing;

    boolean choosing() {
        return choosing;
    }

    /** A seam: the question is a dialog. */
    static volatile java.util.function.BiFunction<File, List<Start>, Start> whichPackage = WhichPackage::ask;

    /** Says why nothing starts, where there is something to say. */
    private boolean sayWhy(String command) {
        String why = saysWhyItDoesNotRun(command);
        if (why != null) {
            noRunScriptStatus.accept(org.openide.util.NbBundle.getMessage(WebProjectActionProvider.class, why));
            org.openide.windows.TopComponent explorer = !NO_SCRIPT.equals(why) ? null
                    : org.openide.windows.WindowManager.getDefault().findTopComponent("NpmExplorerTopComponent");
            if (explorer != null) {
                explorer.open();
                explorer.requestActive();
            }
        }
        return why != null;
    }

    private void go(String command, Lookup context, File dir, Start start) {
        if (dir == null || start == null) {
            return;
        }
        // Run/Build/Test/Clean execute PROJECT-controlled code — the
        // package.json "scripts" body, make/cargo(build.rs)/gradle build
        // scripts, npx-resolved node_modules/.bin binaries — all
        // attacker-controlled in a cloned repo. CommandExecutor.run and
        // ProcessSupport are deliberately un-gated primitives; the trust
        // gate is the caller's job (as the rack devices and debug actions
        // do it). Ask before running a stranger's tasks. requestTrust
        // prompts once then caches; headless it auto-allows.
        // And about the folder it starts in, which may be one below: a link
        // in a trusted project can lead out of it, to a stranger's clone.
        if (!org.nmox.studio.rack.service.WorkspaceTrust.requestTrust(dir)
                || !start.at().equals(dir) && !org.nmox.studio.rack.service.WorkspaceTrust.requestTrust(start.at())) {
            return;
        }
        // a Run while the project's own install is still live (v2.72.0):
        // refuse out loud instead of failing on a half-written node_modules
        File busy = InstallGuard.installing(dir) ? dir : start.at();
        if (InstallGuard.installing(busy)) {
            org.openide.awt.StatusDisplayer.getDefault().setStatusText(org.nmox.studio.core.util.PlainStatus.text(InstallGuard.message(busy)));
            return;
        }
        // The platform invokes us on the EDT; the fork (pb.start inside
        // CommandExecutor.run) and everything around it ride a named lane
        // (v2.70.0 — the v1.57.0 class: the rack's RUN buttons left the
        // paint thread then, the IDE's own ▶ never did). The trust dialog
        // above stays on the EDT by design; SpawnThreadGateTest pins the
        // order: gate, then post, then spawn.
        RUN_RP.post(() -> launch(command, context, dir, start));
    }

    /** A named lane for the IDE's own forks; four so a hung spawn can't wedge the next. */
    private static final org.openide.util.RequestProcessor RUN_RP =
            new org.openide.util.RequestProcessor("IDE Run", 4, true);

    private void launch(String command, Lookup context, File dir, Start start) {
        // the third wall (v2.73.0): a Node Run with declared, uninstalled
        // dependencies is refused out loud and pointed at Install; Build/
        // Test/Clean pass — a Build may be the thing that installs. Here,
        // on the lane, because the check READS package.json (the batch
        // review: its first home was invokeAction, on the EDT)
        if (ActionProvider.COMMAND_RUN.equals(command) && InstallGuard.needsInstall(start.at())) {
            org.openide.awt.StatusDisplayer.getDefault().setStatusText(org.nmox.studio.core.util.PlainStatus.text(InstallGuard.needsInstallMessage(start.at())));
            InstallDoor.offer(start.at());
            return;
        }
        // the action and the rack are one mechanism: aim the rack so the
        // monitor, explorer and recent list all follow the same project.
        // Soft aim lookup (ledger 30): no provider (plain tests) — the
        // command still runs and shows output.
        org.nmox.studio.core.spi.ProjectAim aim =
                org.nmox.studio.core.spi.ProjectAim.find();
        if (aim != null) {
            aim.aim(dir);
        }

        // Run means "show me the thing running". The dev server will
        // announce its URL to the ServingRegistry in a second or two;
        // arm the opener now so the page lands in the in-app Browser
        // instead of being printed to Output for the user to fetch by
        // hand (v1.212.0). Only RUN — nobody wants a browser tab after
        // a Build, a Test or a Clean. Preference-gated inside arm().
        if (ActionProvider.COMMAND_RUN.equals(command)) {
            org.nmox.studio.rack.service.OpenOnServe.getDefault().arm(dir);
        }

        String label = labelFor(command) + " — " + project.getName();
        AtomicReference<CommandExecutor.Handle> proc = new AtomicReference<>();
        ProgressHandle ph = ProgressHandle.createHandle(label, () -> {
            CommandExecutor.Handle h = proc.get();
            if (h != null) {
                h.kill();
            }
            return true;
        });
        ph.start();

        // Until v1.212.0 this consumer was an EMPTY LAMBDA, and that one
        // detail cost the F6 lane everything downstream: the dev server
        // printed "Local: http://localhost:5173", nobody read it, and so
        // no serving was ever registered. No ⇄ chip, nothing in ⌘I Live
        // Servers, no VITALS/BEACON target, no API Studio {{baseUrl}}
        // offer — the URL existed only as text in an Output tab. The rack
        // serve devices had always done this properly; the IDE's own Run
        // button was the one lane that dropped it on the floor.
        //
        // Announcing here is honest by the v1.93.0 serving-truth law: we
        // register only once the server has SAID it is listening, and
        // deregister when the process ends.
        // Per-invocation id (v1.216.0, arc review): keyed on the path
        // alone, a SECOND Run of the same project re-registered the same
        // id (silently replacing a live serving) and whichever run exited
        // first deregistered the OTHER one's live server — a truthful
        // serving erased, the inverse of the v1.93.0 phantom. Two dev
        // servers on two ports are two servings; each run now owns its id.
        String servingId = "ide-run:" + dir.getAbsolutePath()
                + "#" + RUN_SEQ.incrementAndGet();
        // The run is a citizen of two stop surfaces (v2.69.10): our toolbar ■
        // (LiveRuns) and the platform's Run ▸ Stop Build/Run
        // (BuildExecutionSupport). Both kill the process tree; the exit
        // handler withdraws from both.
        IdeRunItem item = new IdeRunItem(command, project.getProjectDirectory(), label,
                proc::get, () -> invokeAction(command, context));
        boolean serves = ActionProvider.COMMAND_RUN.equals(command);
        AtomicReference<String> announced = new AtomicReference<>();
        // registered BEFORE the spawn (v2.71.0): a launch failure fires the
        // exit handler synchronously, and a finished item must already be
        // a registered one — LiveRuns tolerates the inversion with a
        // tombstone, the platform's registry does not
        org.netbeans.spi.project.ui.support.BuildExecutionSupport.registerRunningItem(item);
        CommandExecutor.Handle handle = CommandExecutor.run(
                label, start.at(), Map.of(), start.command(),
                line -> {
                    if (!serves) {
                        return;
                    }
                    String url = servingUrlFor(start.command(), line);
                    if (url != null && !url.equals(announced.get())) {
                        announced.set(url);
                        org.nmox.studio.rack.service.ServingRegistry.getDefault().register(
                                new org.nmox.studio.rack.service.ServingRegistry.Serving(
                                        servingId, labelFor(ActionProvider.COMMAND_RUN) + " — " + project.getName(), url,
                                        org.nmox.studio.rack.service.ServingRegistry.Kind.WEB,
                                        dir));
                    }
                },
                exit -> {
                    ph.finish();
                    item.finished();
                    LiveRuns.remove(servingId);
                    // a launch that never started (exit -1: the tool is not on
                    // PATH — the beginner's commonest wall) speaks on the status
                    // line and names the two places that hold the answer
                    // (v2.73.0); the Output tab carries the friendly reason
                    if (exit == -1) {
                        org.openide.awt.StatusDisplayer.getDefault().setStatusText(
                                org.nmox.studio.core.util.PlainStatus.text(LaunchFailure.status(label)));
                        // and a balloon with the door (v2.73.0): the status
                        // line fades, the bell keeps the link
                        LaunchFailure.notify(label);
                    }
                    org.netbeans.spi.project.ui.support.BuildExecutionSupport.registerFinishedItem(item);
                    // a phantom serving outlives nothing: the gate drops
                    // with the process (the v1.65.1 deregister-on-stop law)
                    if (announced.get() != null) {
                        org.nmox.studio.rack.service.ServingRegistry.getDefault()
                                .deregister(servingId);
                    }
                });
        proc.set(handle);
        LiveRuns.add(new LiveRuns.Run(servingId, label, handle::kill));
        CommandExecutor.showOutput(label);
    }

    /**
     * The kind cache behind {@code isActionEnabled}: the platform calls
     * enablement on the EDT at every menu/toolbar/selection refresh, and
     * {@code ProjectInspector.detectKind} walks the project directory
     * (dozens of listFiles passes across ~35 kinds — a network mount could
     * stall the UI per menu open). A short TTL turns that into one scan per
     * window, with staleness bounded at {@code KIND_TTL_MS} — a project's
     * toolchain does not change between two menu paints.
     */
    static final long KIND_TTL_MS = 3_000;
    private final KindCache kindCache = new KindCache(KIND_TTL_MS,
            ProjectInspector::detectKind);

    /** TTL memo for the detected kind; pure and injectable for tests. */
    static final class KindCache {
        private final long ttlMs;
        private final java.util.function.Function<File, ProjectKind> detector;
        private volatile ProjectKind kind;
        private volatile long at;
        private volatile File folder;
        private volatile long folderAt;
        private volatile java.util.Map<ProjectKind, File> all;
        private volatile long allAt;

        KindCache(long ttlMs, java.util.function.Function<File, ProjectKind> detector) {
            this.ttlMs = ttlMs;
            this.detector = detector;
        }

        ProjectKind get(File dir, long now) {
            ProjectKind k = kind;
            if (k == null || now - at > ttlMs) {
                k = detector.apply(dir);
                kind = k;
                at = now;
            }
            return k;
        }

        /** Every kind with its folder, looked for as often as the kind. */
        java.util.Map<ProjectKind, File> all(File dir, long now) {
            get(dir, now);
            java.util.Map<ProjectKind, File> found = all;
            if (found == null || allAt != at) {
                allAt = at;
                found = ProjectInspector.detectKinds(dir);
                all = found;
            }
            return found;
        }

        /** Where that kind's manifest lies, looked for as often as the kind: it may be one folder down. */
        File folder(File dir, long now) {
            ProjectKind k = get(dir, now);
            File f = folder;
            if (f == null || folderAt != at) {
                folderAt = at;
                f = ProjectInspector.kindDir(dir, k);
                folder = f;
            }
            return f;
        }
    }

    /** What a command starts, and where. */
    record Start(File at, List<String> command) {
    }

    Start startOf(String command) {
        File dir = FileUtil.toFile(project.getProjectDirectory());
        if (dir == null) {
            return null;
        }
        long now = System.currentTimeMillis();
        ProjectKind kind = kindCache.get(dir, now);
        Start start = startOf(dir, kindCache.folder(dir, now), kind, command);
        if (start != null) {
            return start;
        }
        // the project is the one whose manifest is in place, and what there is to see may be a part of it: frontend/
        for (ProjectKind page : List.of(ProjectKind.BUN, ProjectKind.DENO, ProjectKind.NODE)) {
            File at = kindCache.all(dir, now).get(page);
            start = at == null || page == kind ? null : startOf(dir, at, page, command);
            if (start != null) {
                return start;
            }
        }
        return null;
    }

    /**
     * Beside the manifest, which may be one folder down, as IGNITION and the
     * rack's other devices do. Where nothing can be started there, in the
     * project's own folder: a contract's folder below a package.json with a
     * test script is such a project. Null where there is nothing to start.
     */
    static Start startOf(File dir, File besideTheManifest, ProjectKind kind, String action) {
        for (File at : besideTheManifest.equals(dir) ? List.of(dir) : List.of(besideTheManifest, dir)) {
            List<String> command = WebProjectCommands.commandFor(at, kind, action);
            if (command != null) {
                return new Start(at, command);
            }
        }
        return null;
    }

    /** Progress/Output-window label for the four standard commands. */
    static String labelFor(String command) {
        switch (command) {
            case COMMAND_RUN:
                return org.openide.util.NbBundle.getMessage(WebProjectActionProvider.class, "WebProjectActionProvider_run");
            case COMMAND_BUILD:
                return org.openide.util.NbBundle.getMessage(WebProjectActionProvider.class, "WebProjectActionProvider_build");
            case COMMAND_TEST:
                return org.openide.util.NbBundle.getMessage(WebProjectActionProvider.class, "WebProjectActionProvider_test");
            case COMMAND_CLEAN:
                return org.openide.util.NbBundle.getMessage(WebProjectActionProvider.class, "WebProjectActionProvider_clean");
            default:
                return command;
        }
    }
}
