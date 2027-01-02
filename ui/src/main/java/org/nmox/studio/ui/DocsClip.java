package org.nmox.studio.ui;

import java.awt.Component;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;
import java.util.logging.Logger;
import javax.imageio.ImageIO;
import javax.swing.Timer;
import org.nmox.studio.rack.service.DocsDemoShop;
import org.nmox.studio.rack.service.DocsStaging;
import org.nmox.studio.ui.browser.DocsBrowser;
import org.openide.windows.TopComponent;
import org.openide.windows.WindowManager;

/**
 * Records the product at work for the front page (3.24.33): what the main
 * window paints ten times a second while a few steps are taken, each at the
 * moment the one before it had its effect. A frame that differs from the one
 * before is written as {@code <milliseconds>.png}; {@code scripts/make-clip.sh}
 * makes the moving picture. Nothing is drawn that the window did not show,
 * and nothing is played faster.
 *
 * <p>Forge-only: reached from {@code DocsShots} under {@code -Dnmox.shots.dir}.
 */
final class DocsClip {

    private static final Logger LOG = Logger.getLogger(DocsClip.class.getName());

    static final int EVERY_MS = 100;
    /** A step whose effect never comes ends the recording, and nothing is kept of it. */
    static final int STEP_MS = 30_000;

    /** What is done, how its effect is known, and how long the reader gets to see it. */
    record Step(Runnable act, BooleanSupplier seen, int holdMs) {
    }

    private final Component window;
    private final File dir;
    private final ExecutorService disk = Executors.newSingleThreadExecutor(r ->
            org.nmox.studio.core.util.Threads.daemon(r, "nmox-docs-clip"));
    private final long began = System.currentTimeMillis();
    private final Timer camera = new Timer(EVERY_MS, e -> frame());
    private int[] last;

    private DocsClip(Component window, File dir) {
        this.window = window;
        this.dir = dir;
    }

    /**
     * {@code examples/demo-shop}, by its own page. {@code still} is called at
     * the instant the mended test's OK has started the shop, with the rear of
     * the rack in the window.
     */
    static void demoShop(Component window, File dir, File shop, Runnable still, int waitMs,
            java.util.function.Consumer<Boolean> then) {
        boolean[] pictured = new boolean[1];
        List<Step> steps = List.of(
                new Step(() -> { }, () -> true, 1_200),
                new Step(() -> { }, DocsDemoShop::pressTest, 0),
                new Step(() -> { }, () -> DocsDemoShop.tally("P:4 F:1"), 2_200),
                new Step(() -> DocsStaging.face(false), () -> true, 2_200),
                new Step(() -> DocsStaging.openFile(new File(shop, DocsDemoShop.FILE)), () -> shown("cart.ts"), 1_800),
                new Step(() -> DocsDemoShop.mend(shop), () -> true, 1_400),
                new Step(() -> {
                    DocsDemoShop.save(shop);
                    front("RackTopComponent");
                }, () -> {
                    if (!pictured[0] && DocsDemoShop.tally("P:5 F:0")) {
                        pictured[0] = true;
                        still.run();
                    }
                    return pictured[0] && DocsDemoShop.open();
                }, 1_500),
                new Step(() -> DocsStaging.face(true), () -> true, 1_800),
                new Step(() -> front("WebBrowserTopComponent"), () -> DocsBrowser.loaded(DocsDemoShop.URL), 3_000));
        Timer read = new Timer(waitMs, e -> record(window, dir, steps, then));
        read.setRepeats(false);
        read.start();
    }

    private static boolean shown(String file) {
        TopComponent active = TopComponent.getRegistry().getActivated();
        return active != null && file.equals(active.getName());
    }

    private static void front(String id) {
        TopComponent window = WindowManager.getDefault().findTopComponent(id);
        if (window != null) {
            window.open();
            window.requestActive();
        }
    }

    /** Takes the steps in front of the camera, then says whether all of them were seen. Event thread. */
    static void record(Component window, File dir, List<Step> steps, java.util.function.Consumer<Boolean> then) {
        if (!dir.isDirectory() && !dir.mkdirs()) {
            LOG.warning("cannot create " + dir);
            then.accept(false);
            return;
        }
        DocsClip clip = new DocsClip(window, dir);
        clip.camera.setInitialDelay(0);
        clip.camera.start();
        clip.take(steps.iterator(), then);
    }

    private void take(java.util.Iterator<Step> steps, java.util.function.Consumer<Boolean> then) {
        if (!steps.hasNext()) {
            end(true, then);
            return;
        }
        Step step = steps.next();
        try {
            step.act().run();
        } catch (RuntimeException | LinkageError ex) {
            LOG.warning("a step of the clip could not be taken: " + ex);
            end(false, then);
            return;
        }
        long deadline = System.currentTimeMillis() + STEP_MS;
        Timer poll = new Timer(50, null);
        poll.addActionListener(e -> {
            if (!step.seen().getAsBoolean()) {
                if (System.currentTimeMillis() > deadline) {
                    poll.stop();
                    LOG.warning("a step of the clip had no effect within " + STEP_MS + " ms");
                    end(false, then);
                }
                return;
            }
            poll.stop();
            Timer hold = new Timer(step.holdMs(), e2 -> take(steps, then));
            hold.setRepeats(false);
            hold.start();
        });
        poll.start();
    }

    private void end(boolean whole, java.util.function.Consumer<Boolean> then) {
        camera.stop();
        last = null;
        frame(); // the last moment, which says how long the one before it stood
        disk.shutdown();
        Timer written = new Timer(100, null);
        written.addActionListener(e -> {
            if (disk.isTerminated()) {
                written.stop();
                then.accept(whole);
            }
        });
        written.start();
    }

    private void frame() {
        int w = window.getWidth();
        int h = window.getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        long at = System.currentTimeMillis() - began;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        window.paint(g);
        g.dispose();
        int[] now = ((DataBufferInt) img.getRaster().getDataBuffer()).getData();
        if (Arrays.equals(now, last)) {
            return;
        }
        last = now;
        disk.execute(() -> {
            try {
                ImageIO.write(img, "png", new File(dir, String.format(java.util.Locale.ROOT, "%06d.png", at)));
            } catch (IOException ex) {
                LOG.warning("a frame was not written: " + ex);
            }
        });
    }
}
