package org.nmox.studio.ui.browser.fx;

import org.nmox.studio.core.util.PlainText;
import org.nmox.studio.core.http.LoopbackUrls;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.util.function.Consumer;
import javafx.application.Platform;
import javafx.concurrent.Worker;
import javafx.embed.swing.JFXPanel;
import javafx.scene.Scene;
import javafx.scene.web.WebEngine;
import javafx.scene.web.WebHistory;
import javafx.scene.web.WebView;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JSplitPane;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.SwingUtilities;
import netscape.javascript.JSObject;
import org.nmox.studio.ui.browser.devtools.BrowserUrls;
import org.nmox.studio.ui.browser.devtools.ConsoleModel;
import org.nmox.studio.ui.browser.devtools.DevScripts;
import org.nmox.studio.ui.browser.devtools.JsBridge;
import org.nmox.studio.ui.browser.devtools.NetworkModel;

/**
 * The Browser tab's engine host: a Swing panel whose center is a
 * {@link JFXPanel} carrying a JavaFX {@link WebView}, with a Swing
 * toolbar (URL bar, back/forward, reload/stop, progress, zoom,
 * DevTools toggle) and a collapsible {@link DevToolsPanel} bottom
 * split. We own the engine directly (v1.206.0) because WebView
 * exposes NO built-in inspector and no remote-debug protocol — the
 * DevTools are built on {@code executeScript} plus an injected JS
 * instrumentation bridge.
 *
 * <p><b>The three-thread contract</b> (every method here states its
 * thread):
 * <ul>
 * <li><b>EDT</b> — all Swing: toolbar, DevTools pane, this panel's
 *     construction. Never touches {@code engine} directly.</li>
 * <li><b>FX Application Thread</b> — ALL WebEngine/WebView access,
 *     reached only via {@code Platform.runLater}. The engine field is
 *     written once there (init is the first queued FX task, so every
 *     later runLater sees it).</li>
 * <li><b>Page JS</b> — runs inside the engine; talks back only
 *     through {@link JsBridge}, whose upcalls arrive ON the FX thread
 *     and are marshaled to the EDT before touching any model.</li>
 * </ul>
 *
 * <p><b>The bridge is a strong reference on purpose</b>:
 * {@code JSObject.setMember} holds Java objects weakly — without the
 * {@code bridge} field a GC would silently disconnect the DevTools
 * (see {@link JsBridge}). The bridge is re-installed on every
 * successful load because each new document is a fresh JS world.
 */
@org.openide.util.NbBundle.Messages({
    "FxBrowserPanel_addressField=Address",
    "FxBrowserPanel_devToolsToggle=DevTools",
    "FxBrowserPanel_devToolsTip=Show or hide the developer tools",
    "FxBrowserPanel_backTip=Back",
    "FxBrowserPanel_forwardTip=Forward",
    "FxBrowserPanel_reloadTip=Reload",
    "FxBrowserPanel_stopTip=Stop",
    "FxBrowserPanel_zoomOutTip=Zoom out",
    "FxBrowserPanel_zoomInTip=Zoom in",
    "FxBrowserPanel_resetZoomTip=Reset zoom",
    "FxBrowserPanel_viewportTip=Responsive preview: constrain the page to a device "
        + "viewport (CSS pixels). Full uses the whole window.",
    "FxBrowserPanel_loadFailed=Load failed: {0}"
})
public final class FxBrowserPanel extends JPanel {

    /** Hears page-title changes on the EDT (the TC renames its tab). */
    public interface TitleListener {

        void titleChanged(String title);
    }

    /**
     * Hears, on the EDT, that a load never answered, with the address that did
     * not: a failure at the socket leaves the WebView showing nothing at all,
     * so whoever hosts this panel owes the reader a reason.
     */
    public interface LoadFailedListener {

        void loadFailed(String url);
    }

    private final JFXPanel fxPanel = new JFXPanel();
    private final ConsoleModel console = new ConsoleModel();
    private final NetworkModel network = new NetworkModel();
    /** STRONG bridge reference — see the class javadoc. */
    private final JsBridge bridge = new JsBridge(SwingUtilities::invokeLater, console, network);
    private final DevToolsPanel devTools;
    private final JSplitPane split;
    /** An address reads left to right in every language: mirrored, its last slash led the line. */
    private final JTextField urlField = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new JTextField());
    {
        urlField.getAccessibleContext().setAccessibleName(Bundle.FxBrowserPanel_addressField());
    }
    private final JProgressBar progress = new JProgressBar(0, 100);
    private final JLabel zoomLabel = new JLabel("100%");
    private final JToggleButton devToolsToggle = new JToggleButton(Bundle.FxBrowserPanel_devToolsToggle());
    private final TitleListener titleListener;
    /** Set once by the host right after construction; read on the EDT. */
    private volatile LoadFailedListener loadFailedListener;
    /**
     * The address {@link #loadUrl} last asked for, or null when the current
     * document is one we built ourselves. Written on the EDT, read on the FX
     * thread when a load fails, hence volatile. It is the fallback name for a
     * failure the engine reports with no location of its own — and its null
     * means "this document has no address", which is what keeps a failing
     * local page from being answered with another local page.
     */
    private volatile String lastRequested;

    /** FX-thread-only after init. */
    private WebEngine engine;
    private WebView webView;
    /**
     * EDT-only by contract (every writer is a Swing handler or the
     * presentation hook's invokeLater hop); volatile because a 64-bit
     * write is not atomic on every JVM and SpotBugs cannot see the hop —
     * an atomic write costs nothing here and the checker names the risk
     * honestly (AT_NONATOMIC_64BIT_PRIMITIVE, insurance verify #8).
     */
    private volatile double zoom = 1.0;
    /** EDT-only by contract, volatile for the same reason: the user's own zoom before Presentation Mode multiplied it. */
    private volatile double zoomBeforePresenting = 1.0;
    private boolean presenting;
    /** The product-wide presenting state (core.util.Presentation), attached in addNotify, detached in removeNotify. */
    private final java.util.function.Consumer<Boolean> presentationHook = on -> SwingUtilities.invokeLater(() -> follow(on));

    /** EDT. Builds the chrome and queues engine init on the FX thread. */
    public FxBrowserPanel(TitleListener titleListener) {
        super(new BorderLayout());
        this.titleListener = titleListener;
        // the FX toolkit is up (JFXPanel ctor started it); closing the
        // tab must not shut it down — it is a process-wide singleton
        Platform.setImplicitExit(false);

        devTools = new DevToolsPanel(console, network, this::runScript,
                bridge.runtimeErrors());
        add(toolbar(), BorderLayout.NORTH);
        split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, fxPanel, devTools);
        split.setResizeWeight(0.68);
        split.setDividerSize(0);
        devTools.setVisible(false);
        add(split, BorderLayout.CENTER);

        // before anything is queued on the JavaFX thread: Node and NodeHelper
        // initialize each other, and begun from two threads at once they
        // deadlock with the event thread as one of the two (FxClassOrder)
        FxClassOrder.nodeFirst();
        Platform.runLater(this::initFx);
    }

    /** EDT. The Swing toolbar row. */
    private JPanel toolbar() {
        JPanel bar = new JPanel(new BorderLayout(4, 0));
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEADING, 2, 2));
        JButton back = navButton("←", Bundle.FxBrowserPanel_backTip(), () -> history(-1));
        JButton forward = navButton("→", Bundle.FxBrowserPanel_forwardTip(), () -> history(+1));
        // Back points to where the reader's line starts, and turns with the window
        org.nmox.studio.ui.browser.NavArrows.follow(back, forward);
        left.add(back);
        left.add(forward);
        left.add(navButton("⟳", Bundle.FxBrowserPanel_reloadTip(), () -> onFx(() -> engine.reload())));
        left.add(navButton("✕", Bundle.FxBrowserPanel_stopTip(), () -> onFx(() -> engine.getLoadWorker().cancel())));
        bar.add(left, BorderLayout.LINE_START);

        urlField.addActionListener(e -> {
            String url = BrowserUrls.normalize(urlField.getText());
            if (url != null) {
                loadUrl(url);
            }
        });
        bar.add(urlField, BorderLayout.CENTER);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.LEADING, 2, 2));
        progress.setPreferredSize(new Dimension(70, 14));
        progress.setVisible(false);
        right.add(progress);
        // responsive presets (v1.228.0): cap the page to a device viewport
        // so CSS breakpoints fire exactly as in a window of that size
        javax.swing.JComboBox<ViewportPresets.Preset> viewport =
                new javax.swing.JComboBox<>(
                        ViewportPresets.ALL.toArray(new ViewportPresets.Preset[0]));
        viewport.setToolTipText(Bundle.FxBrowserPanel_viewportTip());
        viewport.addActionListener(e -> {
            ViewportPresets.Preset p =
                    (ViewportPresets.Preset) viewport.getSelectedItem();
            if (p != null) {
                onFx(() -> applyViewport(p));
            }
        });
        right.add(viewport);
        right.add(navButton("−", Bundle.FxBrowserPanel_zoomOutTip(), () -> setZoom(zoom / 1.2)));
        right.add(zoomLabel);
        right.add(navButton("+", Bundle.FxBrowserPanel_zoomInTip(), () -> setZoom(zoom * 1.2)));
        right.add(navButton("1:1", Bundle.FxBrowserPanel_resetZoomTip(), () -> setZoom(1.0)));
        devToolsToggle.setToolTipText(Bundle.FxBrowserPanel_devToolsTip());
        devToolsToggle.addActionListener(e -> setDevToolsVisible(devToolsToggle.isSelected()));
        right.add(devToolsToggle);
        bar.add(right, BorderLayout.LINE_END);
        return bar;
    }

    private static JButton navButton(String text, String tip, Runnable action) {
        JButton b = new JButton(PlainText.plain(text));
        b.setToolTipText(PlainText.plain(tip));
        b.addActionListener(e -> action.run());
        return b;
    }

    /** FX thread. One-time engine construction (first queued FX task). */
    private void initFx() {
        // first on this thread, before anything can be queued behind it (3.5)
        DisposedSceneRace.installOnThisThread();
        webView = new WebView();
        engine = webView.getEngine();
        engine.titleProperty().addListener((obs, old, title) -> {
            if (title != null) {
                SwingUtilities.invokeLater(() -> titleListener.titleChanged(title));
            } else {
                onFx(this::titleFromThePage);
            }
        });
        engine.locationProperty().addListener((obs, old, loc) -> {
            lastLocation = loc; // volatile write on FX; read by the EDT
            SwingUtilities.invokeLater(() -> {
                // a blank location is what loadContent reports for a document
                // this product built; the field is set by whoever asked for
                // that document (empty for the start page, the failed address
                // for the failure page) and the engine must not clobber it
                if (!urlField.isFocusOwner() && loc != null && !loc.isBlank()) {
                    urlField.setText(loc);
                }
            });
        });
        engine.getLoadWorker().progressProperty().addListener((obs, old, p) -> {
            int pct = (int) Math.round(p.doubleValue() * 100);
            SwingUtilities.invokeLater(() -> {
                progress.setValue(pct);
                progress.setVisible(pct > 0 && pct < 100);
            });
        });
        engine.getLoadWorker().stateProperty().addListener((obs, old, state) -> {
            if (state == Worker.State.SUCCEEDED) {
                installBridge();
                loadedLocation = engine.getLocation();
            } else if (state == Worker.State.FAILED) {
                // FAILED is a failure to LOAD — refused, unresolvable, timed
                // out. A 404 is a document and arrives SUCCEEDED, so this is
                // exactly the case that used to paint nothing at all.
                String loc = engine.getLocation();
                String failed = loc == null || loc.isBlank() ? lastRequested : loc;
                long at = System.currentTimeMillis();
                SwingUtilities.invokeLater(() -> {
                    console.add("error", Bundle.FxBrowserPanel_loadFailed(failed), at);
                    LoadFailedListener l = loadFailedListener;
                    // no address means the document was one we built: there is
                    // nothing to name, and answering a local page with another
                    // local page is how a loop starts
                    if (l != null && failed != null && !failed.isBlank()) {
                        l.loadFailed(failed);
                    }
                });
            }
        });
        // the WebView sits centered in a neutral backdrop so a viewport
        // preset can cap it to a device size (v1.228.0); Full = fill
        javafx.scene.layout.StackPane viewportPane =
                new javafx.scene.layout.StackPane(webView);
        viewportPane.setStyle("-fx-background-color: #2b2b2b;");
        fxPanel.setScene(new Scene(viewportPane));
    }

    /**
     * FX thread. WebKit's own title goes to null when a module script sets one
     * while the page loads, as the scripts of most frameworks do; the page has
     * it all the same (measured 3.24.29: the tab went back to "Browser").
     */
    private void titleFromThePage() {
        if (engine.getTitle() != null) {
            return; // it came by itself
        }
        String title;
        try {
            title = engine.executeScript("document.title") instanceof String said ? said : null;
        } catch (RuntimeException noPage) {
            title = null;
        }
        String shown = title;
        SwingUtilities.invokeLater(() -> titleListener.titleChanged(shown));
    }

    /** FX thread. Caps the WebView to a device viewport, or frees it. */
    private void applyViewport(ViewportPresets.Preset preset) {
        if (preset.full()) {
            webView.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
            webView.setPrefSize(-1, -1); // computed = fill the pane
        } else {
            webView.setPrefSize(preset.width(), preset.height());
            webView.setMaxSize(preset.width(), preset.height());
        }
    }

    /**
     * FX thread. Installs the bridge + instrumentation into the page
     * that just finished loading. Every new document is a fresh JS
     * world, so this runs per load; DevScripts.INSTALL is idempotent
     * within one document (the {@code __nmoxDevInstalled} guard).
     */
    private void installBridge() {
        // a fresh document: the previous page's runtime errors belong
        // to the previous page (v2.39.0; marshal off the FX thread)
        javax.swing.SwingUtilities.invokeLater(
                () -> bridge.runtimeErrors().onPageLoad());
        try {
            JSObject window = (JSObject) engine.executeScript("window");
            window.setMember("nmoxBridge", bridge);
            engine.executeScript(DevScripts.INSTALL);
        } catch (RuntimeException ex) {
            // a document with no JS context (e.g. about:blank edge
            // states) simply goes uninstrumented — fail soft
        }
    }

    /** EDT-confined count of {@link #loadUrl} calls, so a deferred load can tell it was overtaken. */
    private int loads;

    /** EDT. How many loads have been asked for. */
    public int loadCount() {
        return loads;
    }

    /** EDT. Installs the host's hook for a load that never answered. */
    public void setLoadFailedListener(LoadFailedListener l) {
        this.loadFailedListener = l;
    }

    /** EDT. Loads a URL (already scheme-complete). */
    public void loadUrl(String url) {
        loads++;
        lastRequested = url;
        urlField.setText(url);
        if (LoopbackUrls.needsProbe(url)) {
            // localhost URLs first learn which loopback stack actually
            // answers (the WebView loader dials only the first-resolved
            // address; ng serve binds only [::1] — see LoopbackUrls).
            // Socket probes must not ride the EDT; the single-thread RP
            // keeps rapid re-loads FIFO so the last request wins.
            LOOPBACK_RP.post(() -> {
                String target = LoopbackUrls.resolve(url);
                onFx(() -> engine.load(target));
            });
        } else {
            onFx(() -> engine.load(url));
        }
    }

    /**
     * EDT. Shows a document this product built, with no address.
     *
     * <p>The address bar is cleared rather than filled with a {@code data:}
     * blob or a temp-file path: a page with no address should not pretend to
     * have one, and there is nothing here for the user to copy or retype.
     * It still counts as a load, so a deferred first load can tell it was
     * overtaken.
     */
    public void loadContent(String html) {
        loadContent(html, "");
    }

    /**
     * EDT. Shows a document this product built, with {@code address} left in
     * the address bar.
     *
     * <p>The one page that wants this is the failure page: the address it
     * names did not answer, and leaving it in the field is what makes the
     * retry it offers real — pressing Enter there loads it again. The
     * document itself still has no address of its own, so
     * {@link #lastRequested} is cleared and the engine's own blank location is
     * ignored rather than allowed to wipe the field.
     */
    public void loadContent(String html, String address) {
        loads++;
        lastRequested = null;
        urlField.setText(address);
        onFx(() -> engine.loadContent(html, "text/html"));
    }

    /** One lane so overlapping localhost probes stay ordered. */
    private static final org.openide.util.RequestProcessor LOOPBACK_RP =
            new org.openide.util.RequestProcessor("Browser Loopback Probe", 1);

    /** The last page that finished loading, set on the FX thread; read by the docs forge. */
    private volatile String loadedLocation;

    /** The docs forge (v2.164.0): true once {@code url} has finished loading. */
    public boolean docsLoaded(String url) {
        return url.equals(loadedLocation);
    }

    /** The docs forge (v2.164.0), EDT: DevTools open with the element at {@code path} picked. */
    public void docsPick(java.util.List<Integer> path) {
        setDevToolsVisible(true);
        devTools.docsPick(path);
    }

    /** The docs forge (v2.164.0): true once the DOM tree holds the pick. */
    public boolean docsPicked() {
        return devTools.docsPicked();
    }

    /** EDT. Shows/hides the DevTools split. */
    public void setDevToolsVisible(boolean visible) {
        devToolsToggle.setSelected(visible);
        devTools.setVisible(visible);
        split.setDividerSize(visible ? 6 : 0);
        if (visible) {
            split.setDividerLocation(0.62);
        }
        split.revalidate();
    }

    /** EDT. Toggles the DevTools split (the toolbar button's action). */
    public void toggleDevTools() {
        setDevToolsVisible(!devTools.isVisible());
    }

    /** EDT. Back (-1) / forward (+1) with index bounds respected. */
    private void history(int offset) {
        onFx(() -> {
            WebHistory h = engine.getHistory();
            int target = h.getCurrentIndex() + offset;
            if (target >= 0 && target < h.getEntries().size()) {
                h.go(offset);
            }
        });
    }

    @Override
    public void addNotify() {
        super.addNotify();
        org.nmox.studio.core.util.Presentation.addListener(presentationHook);
        follow(org.nmox.studio.core.util.Presentation.isOn()); // a late subscriber reads the current state
    }

    @Override
    public void removeNotify() {
        org.nmox.studio.core.util.Presentation.removeListener(presentationHook);
        super.removeNotify();
    }

    /**
     * EDT. Presentation Mode reaches the page: entering multiplies the
     * user's zoom by {@link org.nmox.studio.core.util.Presentation#BROWSER_ZOOM},
     * leaving restores exactly the zoom they had (any +/− pressed while
     * presenting is part of the presentation, not a new baseline).
     */
    void follow(boolean on) {
        if (on == presenting) {
            return;
        }
        presenting = on;
        if (on) {
            zoomBeforePresenting = zoom;
            setZoom(org.nmox.studio.core.util.Presentation.browserZoom(zoom, true));
        } else {
            setZoom(zoomBeforePresenting);
        }
    }

    /** EDT. Clamped zoom applied to the WebView on the FX thread. */
    private void setZoom(double z) {
        zoom = Math.max(0.25, Math.min(4.0, z));
        zoomLabel.setText(PlainText.plain(Math.round(zoom * 100) + "%"));
        double apply = zoom;
        onFx(() -> webView.setZoom(apply));
    }

    /**
     * Any thread. The {@link org.nmox.studio.ui.browser.devtools.ScriptRunner}
     * implementation: run on FX, answer on EDT, errors as messages
     * never throws.
     */
    private void runScript(String js, Consumer<String> onResult, Consumer<String> onError) {
        onFx(() -> {
            try {
                Object r = engine.executeScript(js);
                // Every cap inside the injected script is PAGE-controlled
                // (a page can redefine JSON.stringify to hand back
                // hundreds of MB). Cap here, on our side of the border,
                // before the string is copied to the EDT — the parsers'
                // own MAX_INPUT check comes too late to stop the
                // allocation. Truncated JSON simply fails to parse, and
                // the parsers answer honestly empty.
                SwingUtilities.invokeLater(() -> onResult.accept(cap(String.valueOf(r))));
            } catch (RuntimeException ex) {
                String msg = ex.getMessage() == null ? ex.toString() : ex.getMessage();
                SwingUtilities.invokeLater(() -> onError.accept(cap(msg)));
            }
        });
    }

    /**
     * EDT. Stops the page for good: cancels any load and navigates to
     * about:blank, which tears down the document's timers, media and
     * pending requests.
     *
     * <p>Without this, closing the Browser tab left the page RUNNING —
     * JS timers firing, audio playing, requests in flight, the bridge
     * still feeding models nobody can see — until the IDE itself quit.
     * Called from the TopComponent's componentClosed (v1.208.0 review).
     */
    public void stopEngine() {
        onFx(() -> {
            try {
                engine.getLoadWorker().cancel();
                engine.load("about:blank");
            } catch (RuntimeException ignored) {
                // teardown is best-effort; a dying engine is still dead
            }
        });
        devTools.stopTimers();
        stopSaveReload();
    }

    // ---- save-to-reload (v1.228.0, the Senior Web Designer pass) --------

    /**
     * The designer's tightest loop is save → see. When a web file
     * (html/css/js family) is written anywhere and the Browser is
     * showing a LOCAL page (localhost/127.0.0.1 — a dev server or
     * IGNITION's static serve), the page reloads by itself, coalesced
     * 400 ms after the last save so a Save All is one reload. Remote
     * pages never auto-reload: a save of yours has nothing to do with
     * a page you're merely reading.
     */
    private static final java.util.Set<String> RELOAD_EXTS = java.util.Set.of(
            "html", "htm", "css", "scss", "less", "js", "mjs", "ts", "svg", "json");
    /** The engine's last reported location (FX writes, EDT reads). */
    private volatile String lastLocation;
    private final javax.swing.Timer reloadCoalesce = coalescedReload();
    private final org.openide.filesystems.FileChangeListener saveListener =
            new org.openide.filesystems.FileChangeAdapter() {
                @Override
                public void fileChanged(org.openide.filesystems.FileEvent fe) {
                    String ext = fe.getFile().getExt().toLowerCase(java.util.Locale.ROOT);
                    if (RELOAD_EXTS.contains(ext)) {
                        SwingUtilities.invokeLater(FxBrowserPanel.this::maybeScheduleReload);
                    }
                }
            };
    private boolean saveListenerInstalled;

    private javax.swing.Timer coalescedReload() {
        javax.swing.Timer t = new javax.swing.Timer(400,
                e -> onFx(() -> {
                    try {
                        engine.reload();
                    } catch (RuntimeException ignored) {
                        // best effort; a broken engine has bigger problems
                    }
                }));
        t.setRepeats(false);
        return t;
    }

    /**
     * EDT. Arms the coalescer only when the shown page is local — the
     * {@link LocalUrls} host check against the location the ENGINE last
     * reported, not the url field's draft text (v1.234.0 review: while
     * the user types a candidate URL in the focused field, the shown
     * page is what a save should or shouldn't reload).
     */
    private void maybeScheduleReload() {
        if (LocalUrls.isLocal(lastLocation)) {
            reloadCoalesce.restart();
        }
    }

    /** EDT. Called from the TopComponent when the tab opens. */
    public void startSaveReload() {
        if (!saveListenerInstalled) {
            org.openide.filesystems.FileUtil.addFileChangeListener(saveListener);
            saveListenerInstalled = true;
        }
    }

    /** EDT. Symmetric detach — the listener dies with the tab. */
    private void stopSaveReload() {
        if (saveListenerInstalled) {
            org.openide.filesystems.FileUtil.removeFileChangeListener(saveListener);
            saveListenerInstalled = false;
        }
        reloadCoalesce.stop();
    }

    /** Ceiling on anything crossing back from the page (see runScript). */
    private static String cap(String s) {
        return s.length() <= org.nmox.studio.ui.browser.devtools.JsonLite.MAX_INPUT
                ? s
                : s.substring(0, org.nmox.studio.ui.browser.devtools.JsonLite.MAX_INPUT)
                        + "…[truncated]";
    }

    /**
     * Queues work on the FX thread. Safe ordering: {@code initFx} was
     * queued first in the constructor, so {@code engine} is always
     * non-null by the time any of these run.
     */
    private void onFx(Runnable body) {
        Platform.runLater(body);
    }
}
