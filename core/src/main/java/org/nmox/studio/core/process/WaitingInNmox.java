package org.nmox.studio.core.process;

import java.io.File;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Whether a terminal waits in {@code nmox -w} for a file the IDE holds
 * (3.24.15, ledger 163).
 *
 * <p>The window that opens such a file says it here, and the end of the
 * Terminal asks: where a process does not show the command it was started
 * with, which is so on Windows, nothing else tells a {@code git commit} that
 * waits for its message from any other git.
 *
 * <p>A request is over when its tabs are closed, and not when the IDE quits:
 * then the answer is written, and git still has to take it.
 */
public final class WaitingInNmox {

    private static final Set<File> REQUESTS = ConcurrentHashMap.newKeySet();

    private WaitingInNmox() {
    }

    /** A command waits for the answer in {@code request}, its folder. */
    public static void began(File request) {
        REQUESTS.add(request);
    }

    /** Its tabs are closed and it has its answer. */
    public static void ended(File request) {
        REQUESTS.remove(request);
    }

    /** Whether any command waits. */
    public static boolean anybody() {
        return !REQUESTS.isEmpty();
    }
}
