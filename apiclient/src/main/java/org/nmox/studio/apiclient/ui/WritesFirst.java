package org.nmox.studio.apiclient.ui;

import java.util.function.Consumer;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import org.nmox.studio.core.util.SaveLane;

/**
 * Binds another project only when every edit made in the one being left is
 * in its file. A write is checked against the stamp of the file it belongs
 * to, and the bind replaces that stamp: a write that comes after it reads as
 * somebody else's change on disk and is refused.
 *
 * <p>Everything here is on the event thread, and the event thread never
 * waits: a token's write on the lane can sit behind a keychain prompt.
 */
final class WritesFirst {

    private final SaveLane lane;
    private final Timer debounce;
    private final Runnable save;
    private final Consumer<Runnable> whenSecretsSettle;
    /** How many workspace writes were queued so far. */
    private int queued;

    WritesFirst(SaveLane lane, Timer debounce, Runnable save, Consumer<Runnable> whenSecretsSettle) {
        this.lane = lane;
        this.debounce = debounce;
        this.save = save;
        this.whenSecretsSettle = whenSecretsSettle;
    }

    /** A workspace write goes on the lane now. */
    void queued() {
        queued++;
    }

    /**
     * Saves what was typed while the other project was read, goes behind the
     * lane, and binds there; if more was written meanwhile, once more.
     */
    void then(Runnable bind) {
        whenSecretsSettle.accept(() -> {
            if (debounce.isRunning()) {
                debounce.stop();
                save.run(); // the project being left is still the bound one
            }
            int asOf = queued;
            lane.classify(() -> SwingUtilities.invokeLater(() -> whenSecretsSettle.accept(() -> {
                if (queued != asOf || debounce.isRunning()) {
                    then(bind);
                } else {
                    bind.run();
                }
            })));
        });
    }
}
