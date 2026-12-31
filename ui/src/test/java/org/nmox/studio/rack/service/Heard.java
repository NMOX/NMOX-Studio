package org.nmox.studio.rack.service;

import java.util.List;

/**
 * What {@link SpokenRefusal} says, heard as it is said, for this module's
 * tests: the listener is the rack's own, and the rack's test helper of this
 * name is not on this classpath.
 */
public final class Heard {

    private Heard() {
    }

    /** Every refusal said from now on is added to {@code into}. Pair with {@link #stop}. */
    public static void into(List<String> into) {
        SpokenRefusal.heard = into::add;
    }

    /** Back to production: nobody listens. */
    public static void stop() {
        SpokenRefusal.resetHeard();
    }

    /**
     * Takes the sentence that lingers off the status line, after everything
     * that might still say one is done: it hides plain status text for fifteen
     * seconds, and the next class may read the line.
     */
    public static void offTheLine() throws Exception {
        RackService.getDefault().awaitPatchIdle();
        javax.swing.SwingUtilities.invokeAndWait(() -> { });
        SpokenRefusal.hold(null);
    }
}
