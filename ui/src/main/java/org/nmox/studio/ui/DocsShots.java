package org.nmox.studio.ui;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import org.nmox.studio.rack.service.DocsStaging;
import org.openide.modules.OnStart;
import org.openide.windows.TopComponent;
import org.openide.windows.WindowManager;

/**
 * The docs screenshot forge: boot the app with
 * {@code -J-Dnmox.shots.dir=/some/dir} and it cycles each suite tab,
 * paints the main window into a PNG per tab, and exits. Screenshots for
 * the tutorials become a one-command pipeline ({@code scripts/docs-shots.sh})
 * instead of a manual capture chore — re-runnable every release, so the
 * pictures never drift from the shipping UI.
 *
 * <p>The capture is Swing painting straight to an image — no OS
 * screen-recording permission, no window compositor, and pixel-perfect at
 * 2x for crisp docs. Without the property this is a single
 * {@code getProperty} at boot: the zero-boot-cost law holds.
 *
 * <p>v2.162.0: with {@code -Dnmox.shots.staged=1} the run also STAGES the
 * user guide's six hand-photographed states (a racked project front and
 * rear, an open file, an experiment with its walkthrough, KVASIR's
 * diagnosis, the learning-space shelf) through
 * {@code rack.service.DocsStaging}, so a translated guide is illustrated
 * in its own language there too — the fixtures live under the forge's
 * throwaway {@code user.home}.
 */
@OnStart
public class DocsShots implements Runnable {

    private static final java.util.logging.Logger LOG = java.util.logging.Logger.getLogger(DocsShots.class.getName());

    /** TopComponent preferredID → tutorial image name (insertion order = capture order). */
    static final Map<String, String> SHOTS = new LinkedHashMap<>();

    static {
        // the Workbench is the left-dock ProjectExplorer TC (display name
        // "Workbench") — MainWindowTopComponent is the Welcome launchpad
        // workbench.png is taken FIRST and so is also the first-launch
        // picture the user guide's chapter 2 shows: the Welcome filling the
        // editor area, the Workbench docked, and only the tabs a fresh
        // install actually opens (v2.118.0). The hand-staged welcome.png it
        // replaced had rotted to a 2.93.0 window still saying "Ask ORACLE".
        SHOTS.put("ProjectExplorerTopComponent", "workbench.png");
        SHOTS.put("RackTopComponent", "the-task-rack.png");
        SHOTS.put("ProjectStudioTopComponent", "project-studio.png");
        SHOTS.put("DbStudioTopComponent", "db-studio.png");
        SHOTS.put("Web3StudioTopComponent", "contract-studio.png");
        SHOTS.put("InfraDesignerTopComponent", "infra-designer.png");
        SHOTS.put("ApiClientTopComponent", "api-studio.png");
        SHOTS.put("DockerPanelTopComponent", "docker-panel.png");
        // v2.185.0: the Browser's EMPTY state, a page of ours and not a news
        // site: an absent network call is as consistent with a blank pane, and
        // a painted window is the positive evidence. Shown in the user guide.
        SHOTS.put("WebBrowserTopComponent", "browser-to-source.png");
        // LAST: its scene opens a project, and the pictures above show a
        // first launch, where none is open
        SHOTS.put("BlockStudioTopComponent", "block-studio.png");
    }

    /**
     * Forge v2: dialog shots. "Category/action-id" → image name; the action
     * is invoked exactly as a menu click would, the dialog it shows (modal
     * dialogs pump a secondary event loop, so timers keep firing) is painted,
     * then closed by its close box ({@code closeAsItsCloseBoxDoes}), so the
     * blocked action returns with a CLOSED verdict and nothing is created.
     * {@code scripts/platform-walk.sh} checks that nothing was.
     */
    static final Map<String, String> DIALOG_SHOTS = new LinkedHashMap<>();

    static {
        DIALOG_SHOTS.put("File/org.nmox.studio.ui.actions.NewLearningSpaceAction",
                "learning-spaces.png");
        DIALOG_SHOTS.put("File/org.nmox.studio.ui.actions.StandardsKitAction",
                "wizards-and-kits.png");
        // v2.84.0: the Agent Port dialog — the action redacts its per-start
        // token under nmox.shots.dir, so a shot never carries a secret
        DIALOG_SHOTS.put("Tools/org.nmox.studio.rack.mcp.AgentPortAction",
                "agent-port.png");
    }

    /**
     * Walk-only dialog shots (v2.141.0): {@code -J-Dnmox.shots.dialogs=Category/id=file.png[#tab=N],...}
     * appends dialogs to the queue for ONE run without entering the docs map
     * above — the platform's own About and Plugin Manager dialogs are
     * photographed this way so a translated build's platform chrome can be
     * READ, and {@code #tab=N} selects a tab of the dialog's first tabbed pane
     * before the settle (the Plugin Manager opens on Updates; Installed is 3).
     * Pure, pinned by DocsShotsTest; malformed entries are skipped.
     */
    static Map<String, String> walkDialogs(String spec) {
        Map<String, String> out = new LinkedHashMap<>();
        if (spec == null || spec.isBlank()) {
            return out;
        }
        for (String entry : spec.split(",")) {
            int eq = entry.indexOf('=');
            if (eq <= 0 || eq == entry.length() - 1 || !entry.substring(0, eq).contains("/")) {
                continue;
            }
            out.put(entry.substring(0, eq).trim(), entry.substring(eq + 1).trim());
        }
        return out;
    }

    /** {@code file.png#tab=3} → 3; no suffix → -1 (leave the dialog's own tab). */
    static int tabIndex(String value) {
        int hash = value.indexOf("#tab=");
        if (hash < 0) {
            return -1;
        }
        try {
            String rest = value.substring(hash + 5);
            int next = rest.indexOf('#');
            return Integer.parseInt((next < 0 ? rest : rest.substring(0, next)).trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** {@code file.png#tab=3#find=NMOX} → {@code NMOX}; absent → null. */
    static String findText(String value) {
        int hash = value.indexOf("#find=");
        if (hash < 0) {
            return null;
        }
        String rest = value.substring(hash + 6);
        int next = rest.indexOf('#');
        return next < 0 ? rest : rest.substring(0, next);
    }

    /** {@code file.png#tab=3#find=NMOX} → {@code file.png}. */
    static String shotFile(String value) {
        int hash = value.indexOf('#');
        return hash < 0 ? value : value.substring(0, hash);
    }

    /**
     * Whether a picture is wanted in this run: every one, unless
     * {@code -Dnmox.shots.only} names some ({@code "task-rack block-studio"}).
     */
    static boolean wanted(String only, String file) {
        return only == null || only.isBlank()
                || java.util.List.of(only.trim().split("[ ,]+")).contains(file.replaceFirst("\\.png.*$", ""));
    }

    static boolean wanted(String file) {
        return wanted(System.getProperty("nmox.shots.only"), file);
    }

    /** ms after selecting a tab before painting — lets componentShowing-deferred work land. */
    static final int SETTLE_MS = 2_500;
    /** ms after UI-ready before the first selection — lets the default-open set finish. */
    static final int WARMUP_MS = 5_000;
    /** A dialog that hasn't appeared by now was never coming — skip, never stall. */
    static final int DIALOG_TIMEOUT_MS = 20_000;

    @Override
    public void run() {
        String census = System.getProperty("nmox.popup.census");
        if (census != null && !census.isBlank()) {
            PopupCensus.arm(new File(census));
            return;
        }
        String dir = System.getProperty("nmox.shots.dir");
        if (dir == null || dir.isBlank()) {
            return; // the normal boot: one property read, nothing else
        }
        File out = new File(dir);
        WindowManager.getDefault().invokeWhenUIReady(() -> {
            javax.swing.Timer warmup = new javax.swing.Timer(WARMUP_MS,
                    e -> new Session(out).next());
            warmup.setRepeats(false);
            warmup.start();
        });
    }

    /** One capture run: walks SHOTS in order on the EDT, then exits the app. */
    static final class Session {

        private final File dir;
        private final java.util.Iterator<Map.Entry<String, String>> queue =
                SHOTS.entrySet().iterator();

        Session(File dir) {
            this.dir = dir;
            if (!dir.isDirectory() && !dir.mkdirs()) {
                // no output dir → no run: exit honestly instead of failing
                // every capture with a confusing per-file IO error
                LOG.warning("cannot create shots dir " + dir);
                org.openide.LifecycleManager.getDefault().exit();
            }
            // a consistent window size so every release's shots line up
            DocsWindow.size(DocsWindow.USUAL);
            seedFakeRun();
            if (staged()) {
                try {
                    // the shelf the spaces-shelf dialog shot lists: six catalogue
                    // spaces with a lived-in spread of ages, named in the running
                    // locale's own words
                    java.util.Map<String, Integer> shelf = new LinkedHashMap<>();
                    shelf.put("first-web-page", 0);
                    shelf.put("angular", 23);
                    shelf.put("elm", 41);
                    shelf.put("nim", 41);
                    shelf.put("gleam", 45);
                    shelf.put("lisp-clisp", 34);
                    DocsStaging.seedLearningSpaces(
                            new File(System.getProperty("user.home")), shelf);
                } catch (java.io.IOException ex) {
                    LOG.warning("learning-space shelf not seeded: " + ex);
                }
            }
        }

        /**
         * The Workbench's RUNNING section paints only while something runs
         * (v2.75.0): {@code -Dnmox.shots.fakerun=<label>|<url>} registers one
         * run with the ■'s registry and its serving with the ⇄ chip's, so
         * the forge's workbench shot shows the section the guide describes.
         * A fake: the killer is a no-op, nothing is spawned, and the forge
         * exits at the end of its run. Never read on a normal boot.
         */
        static void seedFakeRun() {
            String spec = System.getProperty("nmox.shots.fakerun");
            if (spec == null || spec.isBlank()) {
                return;
            }
            String[] parts = fakeRunParts(spec);
            fakeRun(parts[0], parts[1]);
        }

        /** The fake runs this session registered, so a staged shot can swap them. */
        private static final java.util.Set<String> FAKE_RUNS = new java.util.LinkedHashSet<>();

        /** Registers one fake run (+ its serving when a url is given); the killer is a no-op. */
        static String fakeRun(String label, String url) {
            String id = "docs-shot:" + label;
            org.nmox.studio.core.spi.LiveRuns.add(new org.nmox.studio.core.spi.LiveRuns.Run(id, label, () -> { }));
            if (url != null) {
                org.nmox.studio.rack.service.ServingRegistry.getDefault().register(
                        new org.nmox.studio.rack.service.ServingRegistry.Serving(id, label, url,
                                org.nmox.studio.rack.service.ServingRegistry.Kind.WEB, new File(System.getProperty("user.home"))));
            }
            FAKE_RUNS.add(id);
            return id;
        }

        /** Withdraws every fake run and serving this session registered. */
        static void clearFakeRuns() {
            for (String id : FAKE_RUNS) {
                org.nmox.studio.core.spi.LiveRuns.remove(id);
                org.nmox.studio.rack.service.ServingRegistry.getDefault().deregister(id);
            }
            FAKE_RUNS.clear();
        }

        /** "label|url" → {label, url}; "label" → {label, null}. Pure, pinned. */
        static String[] fakeRunParts(String spec) {
            int bar = spec.indexOf('|');
            return bar < 0 ? new String[] {spec.trim(), null}
                    : new String[] {spec.substring(0, bar).trim(), spec.substring(bar + 1).trim()};
        }

        void next() {
            if (!queue.hasNext()) {
                nextStaged();
                return;
            }
            Map.Entry<String, String> shot = queue.next();
            if (!wanted(shot.getValue())) {
                next();
                return;
            }
            TopComponent tc = WindowManager.getDefault().findTopComponent(shot.getKey());
            if (tc == null) {
                next(); // module not installed here — skip, never stall the run
                return;
            }
            if (!tc.isOpened()) {
                tc.open(); // Block Studio is not in the default-open set
            }
            tc.requestActive();
            // a window whose empty state says nothing has a scene for its plain
            // picture too; without fixtures (a platform walk) it stays as it is
            if ("block-studio.png".equals(shot.getValue()) && !fixtures().isEmpty()) {
                Staged scene = sceneShot("block-studio", new File(System.getProperty("user.home")), true, 60_000);
                run(new Staged(scene.file(), () -> {
                    clearFakeRuns();
                    scene.arrange().run();
                    window.besideTheDock();
                }, scene.ready(), scene.maxWaitMs(), true, scene.moment()), this::next);
                return;
            }
            javax.swing.Timer settle = new javax.swing.Timer(SETTLE_MS, e -> {
                capture(shot.getValue());
                next();
            });
            settle.setRepeats(false);
            settle.start();
        }

        private void capture(String filename) {
            captureComponent(WindowManager.getDefault().getMainWindow(), filename);
        }

        /**
         * How much larger than the window a shot is painted: 2 unless
         * {@code nmox.shots.scale} names 1, 2 or 3.
         *
         * <p>The docs want 2. A WALK wants the scale the screen has, because
         * painting at twice the layout's scale is only faithful where glyph
         * widths scale exactly — which they do on macOS and do not where
         * text is hinted. The first Windows and Linux walks (3.5) were
         * painted at 2 on screens laid out at 1, and every label lost its
         * last letter: text drawn wider than the room its layout had
         * measured. That was the picture's defect and not the product's,
         * and a walk that cannot tell the two apart is not evidence.
         */
        static int shotScale(String property) {
            if (property == null) {
                return 2;
            }
            return switch (property.trim()) {
                case "1" -> 1;
                case "3" -> 3;
                default -> 2;
            };
        }

        /**
         * What is painted for a window: its root pane. A frame's or a
         * dialog's own {@code paint} covers the whole window rectangle, and
         * the native title bar inside it is not Swing's to paint, so every
         * main-window picture carried a black band where the title bar had
         * been (435 pictures by 3.14.0; the dialog path had known since
         * v1.125.0 and painted the root pane, the main-window path had
         * not). The root pane is everything the product draws: the menu bar
         * where the window carries one, and the content.
         */
        static java.awt.Component paintable(java.awt.Component window) {
            if (window instanceof javax.swing.RootPaneContainer holder && holder.getRootPane() != null) {
                return holder.getRootPane();
            }
            return window;
        }

        private void captureComponent(java.awt.Component asked, String filename) {
            try {
                java.awt.Component window = paintable(asked);
                int w = window.getWidth(), h = window.getHeight();
                if (w <= 0 || h <= 0) {
                    return; // never NPE the run on a hidden window
                }
                // 2x supersample by default: crisp text in the rendered docs
                int scale = shotScale(System.getProperty("nmox.shots.scale"));
                BufferedImage img = new BufferedImage(w * scale, h * scale,
                        BufferedImage.TYPE_INT_RGB);
                Graphics2D g = img.createGraphics();
                g.scale(scale, scale);
                window.paint(g);
                g.dispose();
                ImageIO.write(img, "png", new File(dir, filename));
            } catch (Exception ex) {
                // a failed shot must never wedge the run — the script's
                // missing-file check reports it honestly
                LOG.warning("shot " + filename + " failed: " + ex);
            }
        }

        // --- v2.162.0: staged shots -----------------------------------------

        /**
         * A staged shot: {@code arrange} puts the app into the state the
         * guide describes (on the EDT), {@code ready} is polled every 250 ms
         * up to {@code maxWaitMs}, then the usual settle and paint. A stage
         * that throws is skipped with a warning — never a stalled run. One
         * that has a {@code moment} is painted when it comes (3.24.16).
         */
        record Staged(String file, Runnable arrange, BooleanSupplier ready, int maxWaitMs, boolean required, BooleanSupplier moment) {

            Staged(String file, Runnable arrange, BooleanSupplier ready, int maxWaitMs) {
                this(file, arrange, ready, maxWaitMs, false, () -> true);
            }
        }

        /** How long a picture's moment is waited for: the slowest comes at every other of a clock's five seconds. */
        static final int MOMENT_MS = 60_000;

        private final DocsWindow window = new DocsWindow();

        /**
         * v2.164.0: a scene whose picture only means something once its
         * real service answered — a daemon, a chain, a debuggee, a page.
         * It is staged, arranged and waited for through its own
         * {@link org.nmox.studio.core.spi.DocsScene}, and a scene that
         * never became ready is SKIPPED with a warning: an empty Docker
         * table or a debugger that never paused is not the picture.
         */
        private static Staged sceneShot(String id, File home, boolean aim, int maxWaitMs) {
            return new Staged(id + ".png", () -> {
                File dir = stageScene(id, home);
                if (dir == null) {
                    throw new IllegalStateException("it was not staged");
                }
                if (aim) {
                    DocsStaging.aim(dir);
                }
                arrangeScene(id);
            }, () -> sceneReady(id), maxWaitMs, true, () -> sceneMoment(id));
        }

        private static boolean sceneMoment(String id) {
            org.nmox.studio.core.spi.DocsScene target = scene(id);
            return target == null || target.moment();
        }

        private boolean racked;

        /**
         * The rack's three pictures are of one run: front and rear beside
         * the project, for the guide, and the front alone, for the README and
         * the website, where the picture is shown small.
         */
        private Staged rackShot(String file, File home, boolean front, boolean alone) {
            String id = org.nmox.studio.rack.service.DocsRackRun.ID;
            return new Staged(file, () -> {
                if (!racked) {
                    clearFakeRuns();
                    File shop = stageScene(id, home);
                    if (shop == null) {
                        throw new IllegalStateException("it was not staged");
                    }
                    DocsStaging.aim(shop);
                    arrangeScene(id);
                    racked = true;
                }
                front("RackTopComponent");
                if (alone) {
                    DocsWindow.size(DocsWindow.THE_RACK_ALONE);
                    window.maximise();
                } else {
                    window.besideTheDock();
                }
                DocsStaging.face(front);
            }, () -> sceneReady(id), 90_000, true, () -> sceneMoment(id));
        }

        private Boolean recorded;

        /** The demo shop, recorded (3.24.33): the picture itself is the page it ends on. */
        private Staged demoShop(File home) {
            return new Staged("demo-shop.png", () -> {
                clearFakeRuns();
                File shop = stageScene(org.nmox.studio.rack.service.DocsDemoShop.ID, home);
                if (shop == null) {
                    throw new IllegalStateException("it was not staged");
                }
                DocsStaging.aim(shop);
                // the first text that opens has the spelling dictionary built, with a bar in the status line:
                // before the camera runs, and not in front of it
                DocsStaging.openFile(new File(shop, org.nmox.studio.rack.service.DocsDemoShop.FILE));
                DocsWindow.withoutFiles();
                front("RackTopComponent");
                DocsWindow.size(DocsWindow.THE_RACK_ALONE);
                window.maximise();
                DocsClip.demoShop(paintable(WindowManager.getDefault().getMainWindow()), new File(dir, "clip"), shop,
                        () -> captureComponent(WindowManager.getDefault().getMainWindow(), "rack-cables.png"),
                        OPENED_HOLD_MS, whole -> recorded = whole);
            }, () -> Boolean.TRUE.equals(recorded), 120_000, true, () -> true);
        }

        /**
         * The editor (3.24.33): the demo shop's cart, a word being typed in
         * it, which the language server underlines, and beside it the page
         * that the file is for, served by the shop. The list of what may
         * stand there is not in the picture: the platform opens one only
         * in the window a person works in, and a forge leaves that alone.
         */
        private Staged shopEditor(File home) {
            long[] asked = new long[2];
            return new Staged(EDITOR, () -> {
                clearFakeRuns();
                File shop = stageScene(org.nmox.studio.rack.service.DocsDemoShop.ID, home);
                if (shop == null) {
                    throw new IllegalStateException("it was not staged");
                }
                org.nmox.studio.rack.service.DocsDemoShop.mended(shop);
                DocsStaging.aim(shop);
                DocsWindow.withoutFiles();
                DocsStaging.openFile(new File(shop, org.nmox.studio.rack.service.DocsDemoShop.FILE));
                editing = shop;
                openedAt = System.currentTimeMillis();
                asked[0] = 0;
                asked[1] = 0;
            }, () -> {
                if (!org.nmox.studio.rack.service.DocsDemoShop.pressStart() || !org.nmox.studio.rack.service.DocsDemoShop.open()
                        || System.currentTimeMillis() - openedAt < OPENED_HOLD_MS) {
                    return false;
                }
                if (asked[0] == 0) {
                    asked[0] = System.currentTimeMillis();
                    window.pageBeside("cart.ts");
                    return false;
                }
                if (asked[1] == 0 && org.nmox.studio.ui.browser.DocsBrowser.loaded(org.nmox.studio.rack.service.DocsDemoShop.URL)
                        && System.currentTimeMillis() - asked[0] > OPENED_HOLD_MS
                        && org.nmox.studio.rack.service.DocsDemoShop.typing(editing)) {
                    asked[1] = System.currentTimeMillis();
                }
                return asked[1] > 0 && System.currentTimeMillis() - asked[1] > 3_000
                        && org.nmox.studio.rack.service.DocsDemoShop.underlined(editing);
            }, 120_000, true, () -> true);
        }

        private File editing;

        private static final String EDITOR = "editor.png";

        /** The classic site the editor's pictures open a file of. */
        private static File classicSite(File home) {
            return io(() -> DocsStaging.classicSite(home));
        }

        private static boolean sceneReady(String id) {
            org.nmox.studio.core.spi.DocsScene target = scene(id);
            try {
                return target != null && target.ready();
            } catch (RuntimeException | LinkageError ex) {
                LOG.warning("scene " + id + " could not report readiness: " + ex);
                return false;
            }
        }

        /** {@code -Dnmox.shots.staged=<anything>} turns the staged phase on for one run. */
        static boolean staged() {
            String s = System.getProperty("nmox.shots.staged");
            return s != null && !s.isBlank();
        }

        private final java.util.Iterator<Staged> stagedQueue = stagedShots().iterator();
        private long openedAt;

        /** A project just opened is read by the platform, with a progress bar in the status line. */
        static final int OPENED_HOLD_MS = 8_000;

        /**
         * The staged pictures, in the order the guide meets them. The
         * fixtures live under the forge's (throwaway) user.home. The rack's
         * and KVASIR's run their projects ({@code DocsRackRun},
         * {@code DocsKvasir}); KVASIR's diagnosis arrives in the running
         * locale's language (v2.162.0) from the real API, so the run needs
         * a key in the environment and consent seeded in the userdir
         * (scripts/docs-shots.sh does both).
         */
        private java.util.List<Staged> stagedShots() {
            if (!staged()) {
                return java.util.List.of();
            }
            File home = new File(System.getProperty("user.home"));
            return java.util.List.of(
                    rackShot("task-rack.png", home, true, false),
                    rackShot("rack-rear.png", home, false, false),
                    rackShot("rack-lead.png", home, true, true),
                    demoShop(home),
                    shopEditor(home),
                    new Staged("experiment-walkthrough.png", () -> {
                        clearFakeRuns();
                        File experiment = io(() -> DocsStaging.expressExperiment(home));
                        DocsStaging.aim(experiment);
                        fakeRun("Run \u2014 " + DocsStaging.EXPERIMENT_NAME, "http://localhost:3000/");
                        show("ProjectExplorerTopComponent"); // the Workbench beside the walkthrough
                        DocsStaging.openFile(
                                new File(experiment, org.nmox.studio.rack.projectstudio.Experiments.GUIDE));
                    }, () -> true, 0),
                    new Staged("kvasir-explain.png", () -> {
                        clearFakeRuns();
                        File cart = stageScene("kvasir-explain", home);
                        if (cart == null) {
                            throw new IllegalStateException("it was not staged");
                        }
                        DocsStaging.aim(cart);
                        front("RackTopComponent");
                        window.besideTheDock();
                        arrangeScene("kvasir-explain");
                    }, () -> sceneReady("kvasir-explain"), 120_000, true, () -> true),
                    new Staged("learning-space.png", () -> openLearningSpace(home),
                            () -> sceneReady("learning-space"), 60_000, true, () -> true),
                    // v2.163.0: the scenes whose windows only mean something
                    // with data in them. Each module stages its own fixture
                    // through its own writer (core.spi.DocsScene) because the
                    // forge can reach neither the board's package-private IO
                    // nor three modules the ui module does not depend on.
                    new Staged("task-board.png", () -> {
                        clearFakeRuns();
                        // every scene writes into the SAME demo project, so one
                        // aim serves them all and the reader meets one shop
                        // rather than four unrelated fixtures
                        File demo = null;
                        for (String id : java.util.List.of(
                                org.nmox.studio.ui.tasks.DocsTaskBoard.ID,
                                "infra-designer", "db-studio", "api-studio")) {
                            File staged = stageScene(id, home);
                            if (staged != null) {
                                demo = staged;
                            }
                        }
                        if (demo != null) {
                            DocsStaging.aim(demo);
                        }
                        front("TasksTopComponent");
                    }, () -> true, 0),
                    new Staged("sprint-overview.png", () -> {
                        org.nmox.studio.ui.tasks.TasksTopComponent board = tasks();
                        if (board != null) {
                            board.docsShowOverview();
                        }
                    }, () -> true, 0),
                    new Staged("standup.png", () -> {
                        org.nmox.studio.ui.tasks.TasksTopComponent board = tasks();
                        if (board != null) {
                            // the report is MODAL: invokeLater so the show
                            // blocks that lambda and not this queue — a modal
                            // pump keeps our timers firing (the v2.141.0 law)
                            java.awt.EventQueue.invokeLater(board::docsShowStandup);
                        }
                    }, () -> visibleDialog() != null, 20_000),
                    new Staged("infra-designer.png", () -> {
                        closeAllDialogs(); // the standup report has been painted
                        front("InfraDesignerTopComponent");
                    }, () -> true, 0),
                    new Staged("db-studio.png", () -> {
                        front("DbStudioTopComponent");
                        arrangeScene("db-studio"); // connect, fill the console, run
                    }, () -> false, 8_000),
                    new Staged("api-studio.png", () -> {
                        front("ApiClientTopComponent");
                        arrangeScene("api-studio"); // select the starter request and send
                    }, () -> false, 8_000),
                    new Staged("presentation-mode.png", () -> {
                        DocsStaging.openFile(
                                new File(classicSite(home), "js/app.js"));
                        presentationMode();
                    }, () -> true, 0),
                    new Staged("editor-screenshot-2x.png", () -> {
                        // the previous picture left Presentation Mode ON; this
                        // one shows the editor at its ordinary size, so press
                        // the same toggle again
                        presentationMode();
                    }, () -> true, 0),
                    // v2.164.0: the tutorials' four live scenes. The debugger
                    // goes LAST: a paused session keeps its views and toolbar
                    // for the rest of the run
                    sceneShot("docker-panel", home, false, 60_000),
                    sceneShot("contract-studio", home, true, 90_000),
                    sceneShot("story-06-devtools-pick", home, false, 60_000),
                    sceneShot("debug-javascript", home, true, 90_000));
        }

        /**
         * The component a staged picture paints. Most are the whole main
         * window; two are not. The Standup is a modal dialog, and a dialog
         * is painted by its ROOT PANE because a native title bar is not
         * Swing-painted (the v1.125.0 law). The editor screenshot is the
         * editor tab alone — the same tab Save Editor Screenshot saves.
         */
        private static java.awt.Component targetFor(String file) {
            if ("standup.png".equals(file)) {
                java.awt.Dialog dialog = visibleDialog();
                if (dialog instanceof javax.swing.JDialog jd) {
                    return jd.getRootPane();
                }
                if (dialog != null) {
                    return dialog;
                }
            }
            if ("editor-screenshot-2x.png".equals(file)) {
                org.openide.windows.Mode editor = WindowManager.getDefault().findMode("editor");
                TopComponent tab = editor == null ? null : editor.getSelectedTopComponent();
                if (tab != null) {
                    return tab;
                }
            }
            return WindowManager.getDefault().getMainWindow();
        }

        /**
         * An open learning space as somebody who works in one has it: the
         * tutorial and the sample side by side, the rack with the live
         * interpreter under them.
         */
        private void openLearningSpace(File home) {
            clearFakeRuns();
            File space = stageScene("learning-space", home);
            if (space == null) {
                throw new IllegalStateException("it was not staged");
            }
            DocsStaging.aim(space);
            DocsWindow.withoutFiles();
            java.util.List<String> files = org.nmox.studio.rack.service.DocsLearning.shown();
            files.forEach(file -> DocsStaging.openFile(new File(space, file)));
            window.sideBySide(files.get(0), files.get(1), "RackTopComponent");
            arrangeScene("learning-space");
        }

        /** Presses View ▸ Presentation Mode, which is a toggle. */
        private static void presentationMode() {
            javax.swing.Action present = org.openide.awt.Actions.forID(
                    "View", "org.nmox.studio.editor.present.PresentationModeAction");
            if (present != null) {
                present.actionPerformed(new java.awt.event.ActionEvent(
                        WindowManager.getDefault().getMainWindow(),
                        java.awt.event.ActionEvent.ACTION_PERFORMED, "docs-shot"));
            }
        }

        /**
         * This run's scene content, or empty when the forge was given none —
         * in which case the scenes are skipped rather than staged in English,
         * so a missing fixtures file loses those pictures loudly (the script
         * checks for them) instead of quietly painting the wrong language.
         */
        private static String fixtures() {
            String path = System.getProperty("nmox.shots.fixtures");
            if (path == null || path.isBlank()) {
                return "";
            }
            try {
                return java.nio.file.Files.readString(new File(path).toPath(),
                        java.nio.charset.StandardCharsets.UTF_8);
            } catch (java.io.IOException unreadable) {
                LOG.warning("fixtures unreadable at " + path + ": " + unreadable);
                return "";
            }
        }

        /** The language being painted, as the launcher's --locale named it. */
        private static String lang() {
            return System.getProperty("nmox.shots.lang", "");
        }

        private static org.nmox.studio.core.spi.DocsScene scene(String id) {
            for (org.nmox.studio.core.spi.DocsScene candidate : org.nmox.studio.core.spi.DocsScene.all()) {
                if (candidate.id().equals(id)) {
                    return candidate;
                }
            }
            return null;
        }

        /** Writes one scene's fixtures; returns the directory to aim at, or null. */
        private static File stageScene(String id, File home) {
            org.nmox.studio.core.spi.DocsScene target = scene(id);
            String content = fixtures();
            if (target == null || content.isEmpty()) {
                LOG.warning("scene " + id + (target == null ? " is not registered" : " has no fixtures")
                                + " — its picture will be missing");
                return null;
            }
            try {
                return target.stage(home, content, lang());
            } catch (java.io.IOException | RuntimeException | LinkageError | java.util.ServiceConfigurationError ex) {
                // an Error here once stopped the whole forge silently (a cross-loader
                // org.json type): skip the scene, say so, keep painting
                LOG.log(java.util.logging.Level.WARNING, "scene " + id + " could not be staged", ex);
                return null;
            }
        }

        /** Puts a scene's window into the state its picture shows — EDT. */
        private static void arrangeScene(String id) {
            org.nmox.studio.core.spi.DocsScene target = scene(id);
            if (target == null) {
                return;
            }
            try {
                target.arrange();
            } catch (RuntimeException | LinkageError ex) {
                LOG.warning("scene " + id + " could not be arranged: " + ex);
            }
        }

        private static org.nmox.studio.ui.tasks.TasksTopComponent tasks() {
            TopComponent tc = WindowManager.getDefault().findTopComponent("TasksTopComponent");
            return tc instanceof org.nmox.studio.ui.tasks.TasksTopComponent board ? board : null;
        }

        private interface IoCall<T> {
            T call() throws java.io.IOException;
        }

        private static <T> T io(IoCall<T> call) {
            try {
                return call.call();
            } catch (java.io.IOException ex) {
                throw new java.io.UncheckedIOException(ex);
            }
        }

        private static void front(String preferredId) {
            TopComponent tc = WindowManager.getDefault().findTopComponent(preferredId);
            if (tc != null) {
                if (!tc.isOpened()) {
                    tc.open();
                }
                tc.requestActive();
            }
        }

        private static void show(String preferredId) {
            TopComponent tc = WindowManager.getDefault().findTopComponent(preferredId);
            if (tc != null) {
                if (!tc.isOpened()) {
                    tc.open();
                }
                tc.requestVisible();
            }
        }

        void nextStaged() {
            if (!stagedQueue.hasNext()) {
                nextDialog();
                return;
            }
            Staged stage = stagedQueue.next();
            if (!wanted(stage.file())) {
                nextStaged();
                return;
            }
            window.asAtFirst();
            DocsStaging.face(true);
            run(stage, this::nextStaged);
        }

        private void run(Staged stage, Runnable then) {
            try {
                stage.arrange().run();
            } catch (RuntimeException | LinkageError ex) {
                LOG.warning("staged shot " + stage.file() + " could not be arranged \u2014 skipped: " + ex);
                then.run();
                return;
            }
            long deadline = System.currentTimeMillis() + stage.maxWaitMs();
            javax.swing.Timer poll = new javax.swing.Timer(250, null);
            poll.addActionListener(e -> {
                window.asArranged();
                if (!stage.ready().getAsBoolean() && System.currentTimeMillis() <= deadline) {
                    return;
                }
                poll.stop();
                DocsWindow.leaveTheSearchField();
                javax.swing.Timer settle = new javax.swing.Timer(SETTLE_MS, e2 -> atItsMoment(stage, then));
                settle.setRepeats(false);
                settle.start();
            });
            poll.start();
        }

        private void atItsMoment(Staged stage, Runnable then) {
            long deadline = System.currentTimeMillis() + MOMENT_MS;
            javax.swing.Timer watch = new javax.swing.Timer(20, null);
            watch.setInitialDelay(0);
            watch.addActionListener(e -> {
                boolean come = stage.moment().getAsBoolean();
                if (!come && System.currentTimeMillis() <= deadline) {
                    return;
                }
                watch.stop();
                if (come && (!stage.required() || stage.ready().getAsBoolean())) {
                    captureComponent(targetFor(stage.file()), stage.file());
                } else {
                    LOG.warning(stage.file() + " skipped \u2014 its scene never became ready within " + stage.maxWaitMs() + " ms, or the moment it is painted at never came");
                }
                if (EDITOR.equals(stage.file()) && editing != null) {
                    org.nmox.studio.rack.service.DocsDemoShop.forgetWhatWasTyped(editing);
                }
                then.run();
            });
            watch.start();
        }

        // --- forge v2: dialog shots -----------------------------------------

        private final java.util.Iterator<Map.Entry<String, String>> dialogQueue = allDialogs();

        private static java.util.Iterator<Map.Entry<String, String>> allDialogs() {
            Map<String, String> all = new LinkedHashMap<>(DIALOG_SHOTS);
            all.putAll(walkDialogs(System.getProperty("nmox.shots.dialogs")));
            return all.entrySet().iterator();
        }

        void nextDialog() {
            if (!dialogQueue.hasNext()) {
                org.openide.LifecycleManager.getDefault().exit();
                return;
            }
            Map.Entry<String, String> shot = dialogQueue.next();
            if (!wanted(shotFile(shot.getValue()))) {
                nextDialog();
                return;
            }
            String[] parts = shot.getKey().split("/", 2);
            javax.swing.Action action = org.openide.awt.Actions.forID(parts[0], parts[1]);
            if (action == null) {
                nextDialog(); // action not installed here — skip, never stall
                return;
            }
            // invokeLater: a modal show blocks this actionPerformed, but the
            // modal pump keeps dispatching — our timers below still fire
            java.awt.EventQueue.invokeLater(() -> action.actionPerformed(
                    new java.awt.event.ActionEvent(
                            WindowManager.getDefault().getMainWindow(),
                            java.awt.event.ActionEvent.ACTION_PERFORMED, "docs-shot")));
            awaitDialog(shot.getValue(),
                    System.currentTimeMillis() + DIALOG_TIMEOUT_MS);
        }

        private void awaitDialog(String filename, long deadline) {
            javax.swing.Timer poll = new javax.swing.Timer(250, null);
            poll.addActionListener(e -> {
                java.awt.Dialog dialog = visibleDialog();
                if (dialog != null) {
                    poll.stop();
                    int tab = tabIndex(filename);
                    if (tab >= 0) {
                        javax.swing.JTabbedPane pane = firstTabbedPane(dialog);
                        if (pane != null && tab < pane.getTabCount()) {
                            pane.setSelectedIndex(tab);
                        }
                    }
                    javax.swing.Timer settle = new javax.swing.Timer(SETTLE_MS, e2 -> {
                        // #find=<text>: select the first table row whose cells
                        // contain the text (the Plugin Manager fills its table
                        // asynchronously, so this runs after the settle) and
                        // give the detail pane one more settle before painting
                        String find = findText(filename);
                        if (find != null && selectRow(dialog, find)) {
                            javax.swing.Timer again = new javax.swing.Timer(SETTLE_MS, e3 -> paintAndClose(dialog, filename));
                            again.setRepeats(false);
                            again.start();
                            return;
                        }
                        paintAndClose(dialog, filename);
                    });
                    settle.setRepeats(false);
                    settle.start();
                } else if (System.currentTimeMillis() > deadline) {
                    poll.stop();
                    LOG.warning("dialog for " + filename + " never appeared — skipped");
                    nextDialog();
                }
            });
            poll.start();
        }

        private static boolean selectRow(java.awt.Container c, String text) {
            for (java.awt.Component child : c.getComponents()) {
                // the Plugin Manager holds one table per tab; only the
                // showing one is the reader's, the rest are behind tabs
                if (child instanceof javax.swing.JTable t && t.isShowing()) {
                    for (int r = 0; r < t.getRowCount(); r++) {
                        for (int col = 0; col < t.getColumnCount(); col++) {
                            Object v = t.getValueAt(r, col);
                            // the Plugin Manager's cells are model objects whose
                            // toString is a class name; read what the renderer paints
                            java.awt.Component painted = t.getCellRenderer(r, col)
                                    .getTableCellRendererComponent(t, v, false, false, r, col);
                            String shown = painted instanceof javax.swing.JLabel lbl
                                    ? lbl.getText() : String.valueOf(v);
                            if (shown != null && shown.contains(text)) {
                                t.setRowSelectionInterval(r, r);
                                t.scrollRectToVisible(t.getCellRect(r, 0, true));
                                return true;
                            }
                        }
                    }
                }
                if (child instanceof java.awt.Container cc && selectRow(cc, text)) {
                    return true;
                }
            }
            return false;
        }

        private void paintAndClose(java.awt.Dialog dialog, String filename) {
            // paint the root pane, not the window: the native title-bar
            // region isn't Swing-painted and would land as a black band
            // across every dialog shot
            java.awt.Component subject =
                    dialog instanceof javax.swing.RootPaneContainer rpc
                            ? rpc.getRootPane() : dialog;
            captureComponent(subject, shotFile(filename));
            closeAllDialogs(); // unblocks the modal actionPerformed
            nextDialog();
        }

        private static javax.swing.JTabbedPane firstTabbedPane(java.awt.Container c) {
            for (java.awt.Component child : c.getComponents()) {
                if (child instanceof javax.swing.JTabbedPane p) {
                    return p;
                }
                if (child instanceof java.awt.Container cc) {
                    javax.swing.JTabbedPane found = firstTabbedPane(cc);
                    if (found != null) {
                        return found;
                    }
                }
            }
            return null;
        }

        private static java.awt.Dialog visibleDialog() {
            for (java.awt.Window w : java.awt.Window.getWindows()) {
                if (w instanceof java.awt.Dialog d && d.isShowing()
                        && d.getWidth() > 0 && d.getHeight() > 0) {
                    return d;
                }
            }
            return null;
        }

        private static void closeAllDialogs() {
            for (java.awt.Window w : java.awt.Window.getWindows()) {
                if (w instanceof java.awt.Dialog d && d.isShowing()) {
                    closeAsItsCloseBoxDoes(d);
                }
            }
        }

        /**
         * Close a dialog the way a person who changed their mind closes it.
         *
         * <p>Until 3.5.1 this was {@code dispose()}, under a comment saying
         * the blocked action then "returns with a CLOSED verdict and nothing
         * is created". It does not. A {@code NotifyDescriptor} is born
         * holding its INITIAL value (read from the platform's bytecode:
         * the constructor assigns the same argument to {@code value} and
         * {@code defaultValue}), which for a dialog with an OK button is OK,
         * and only a button press or a WINDOW_CLOSING event changes it. A
         * bare {@code dispose()} is neither, so every dialog the forge
         * photographed was ACCEPTED: each run created the learning space the
         * picker had selected, and ran the Standards Kit against whatever
         * its fields held. The Agent Port picture then showed the kit's
         * warning instead of the Agent Port.
         *
         * <p>The close box sends WINDOW_CLOSING, the platform's presenter
         * answers it with CLOSED_OPTION, and the action behind the dialog
         * stops where a user's would.
         */
        static void closeAsItsCloseBoxDoes(java.awt.Window w) {
            w.dispatchEvent(new java.awt.event.WindowEvent(w, java.awt.event.WindowEvent.WINDOW_CLOSING));
            if (w.isShowing()) {
                // a window that ignores its close box still has to go, or the
                // modal action never returns and the forge never exits
                w.dispose();
            }
        }
    }
}
