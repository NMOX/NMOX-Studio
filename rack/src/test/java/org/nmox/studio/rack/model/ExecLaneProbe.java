package org.nmox.studio.rack.model;

import java.util.List;

/**
 * Lets a test in another package hold the exec lane, so that a start which
 * reaches the engine is counted and never becomes a process. A test that
 * presses every device in the catalog must not depend on the gate it is
 * proving to keep {@code npx localtunnel} from running.
 */
public final class ExecLaneProbe {

    private ExecLaneProbe() {
    }

    /** Every start that reaches the engine lands in {@code into} and goes no further. */
    public static void hold(List<Runnable> into) {
        RackDevice.execLane = into::add;
    }

    /** Back to production. */
    public static void release() {
        RackDevice.resetExecLane();
    }
}
