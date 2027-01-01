package org.nmox.studio.infra.ops;

import java.util.function.BooleanSupplier;

/**
 * Whether {@code mosh} is on this machine, looked for once. That searches the
 * PATH, so the event thread never does: until a worker has, it hears no, and
 * the window shows itself again when one has.
 */
final class MoshHere {

    /** A test looks nowhere. */
    BooleanSupplier look = () -> org.nmox.studio.core.process.ToolLocator.resolve("mosh") != null;
    /** Null until somebody has looked. */
    private volatile Boolean found;

    boolean known() {
        Boolean answer = found;
        if (answer == null) {
            if (java.awt.EventQueue.isDispatchThread()) {
                return false;
            }
            answer = look.getAsBoolean();
            found = answer;
        }
        return answer;
    }

    /** Test seam: what somebody who looked has found, or null for nobody yet. */
    void found(Boolean answer) {
        found = answer;
    }
}
