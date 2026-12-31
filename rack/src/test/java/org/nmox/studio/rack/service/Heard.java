package org.nmox.studio.rack.service;

import java.util.List;

/**
 * What was said on the status line, heard as it was said, for a test in
 * another package: the listener itself is the service's own.
 *
 * <p>The status line is one line for the whole JVM. A test that read it
 * back read whatever any test before it had left a worker to say, and
 * {@code MasterRunAsksOnceTest} failed four whole-suite runs in six that
 * way (3.17.0).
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

    /** Waits until the shared rack has read, or watched, every patch it was asked to. */
    public static void patchesAreRead() throws Exception {
        RackService.getDefault().awaitPatchIdle();
    }
}
