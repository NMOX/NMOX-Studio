package org.nmox.studio.core.process;

import java.io.File;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Whether a terminal waits in {@code nmox -w} for a file the IDE holds
 * (3.24.16, ledger 163).
 *
 * <p>The window that opens such a file says it here, and the end of the
 * Terminal asks: where a process does not show the command it was started
 * with, which is so on Windows, nothing else tells a {@code git commit} that
 * waits for its message from any other git.
 *
 * <p>A request is over when the command has taken its answer, and it says so
 * by taking its folder away. The answer being written is not enough, whether
 * the tab was closed or the IDE quits: {@code nmox.cmd} looks once a second,
 * and a Terminal ended in that second took the {@code git} with it (five
 * times of five, on a runner).
 */
public final class WaitingInNmox {

    private static final Set<File> REQUESTS = ConcurrentHashMap.newKeySet();

    private WaitingInNmox() {
    }

    /** A command waits for the answer in {@code request}, its folder. */
    public static void began(File request) {
        REQUESTS.add(request);
    }

    /** Whether any command waits, or has yet to take its answer. Looks at the disk. */
    public static boolean anybody() {
        REQUESTS.removeIf(request -> !request.isDirectory());
        return !REQUESTS.isEmpty();
    }
}
