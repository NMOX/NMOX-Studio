package org.nmox.studio.editor.lsp;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * The TypeScript 7 servers that serve a project and are not the
 * project's own (3.18.0): the person's or the app's, for a project whose
 * TypeScript has not been installed, may not run yet, or needs a server
 * that is not here. They are remembered so that they can make way.
 *
 * <p>The platform's client keeps one server per project for as long as its
 * process lives, and asks for another only when it finds the process gone
 * (read from {@code LSPBindings.buildBindings}). A stand-in that kept
 * running after the project was trusted, or after its server was
 * installed, would serve it until the IDE was closed. So before the open
 * editors are sent to their servers again the stand-ins are ended, and the
 * client then asks and gets the right one.
 *
 * <p>The project's TypeScript can also arrive or change under a stand-in:
 * a clone gets its {@code npm install}. Which problems may be shown was
 * decided by what was there when the server started, so a project written
 * for TypeScript 5 went on being told version 7's errors (3.18.0's
 * review). While there is a stand-in, the place its project's TypeScript
 * is looked for is looked at every few seconds, a handful of file stats
 * and nothing read.
 */
final class StandIns {

    /** How long a stand-in has to leave when asked, before it is made to. */
    static final long LEAVE_MILLIS = 2000;

    /** How often a project with a stand-in is looked at. A change is acted on when two looks in a row agree. */
    static final int LOOK_MILLIS = 3000;

    /** What a stand-in was started for: the folder, the TypeScript there then, and the last look. */
    private static final class Serving {

        private final File dir;
        /** Null for a server that no TypeScript replaces. */
        private final String at;
        private String last;

        Serving(File dir, String at) {
            this.dir = dir;
            this.at = at;
            this.last = at;
        }

        /**
         * Whether another TypeScript has come to stay. None at all is not
         * another one: {@code npm ci} takes everything away first.
         */
        synchronized boolean changed() {
            if (at == null) {
                return false;
            }
            String now = TsServerPrecheck.seen(dir);
            boolean settled = now.equals(last);
            last = now;
            return settled && !now.isEmpty() && !now.equals(at);
        }
    }

    private static final Map<Process, Serving> RUNNING = new ConcurrentHashMap<>();

    private static final org.openide.util.RequestProcessor.Task LOOK =
            new org.openide.util.RequestProcessor("TypeScript of open projects", 1).create(StandIns::lookAgain);

    private static final java.util.logging.Logger LOG = java.util.logging.Logger.getLogger(StandIns.class.getName());

    private StandIns() {
    }

    static void add(File projectDir, Process process) {
        RUNNING.put(process, new Serving(projectDir, TsServerPrecheck.seen(projectDir)));
        process.onExit().thenAccept(RUNNING::remove);
        LOOK.schedule(LOOK_MILLIS);
    }

    /** A server that is only kept in until its folder is trusted ({@link NoWayOut}): ended then, and never looked at. */
    static void untilTrusted(File projectDir, Process process) {
        RUNNING.putIfAbsent(process, new Serving(projectDir, null));
        process.onExit().thenAccept(RUNNING::remove);
    }

    static Process[] running() {
        return RUNNING.keySet().toArray(new Process[0]);
    }

    private static void lookAgain() {
        look();
        if (RUNNING.values().stream().anyMatch(serving -> serving.at != null)) {
            LOOK.schedule(LOOK_MILLIS);
        }
    }

    /** One look at every project with a stand-in: where the TypeScript is another one now, the servers are asked for again. */
    static void look() {
        List<File> changed = new ArrayList<>();
        for (Map.Entry<Process, Serving> each : RUNNING.entrySet()) {
            if (each.getKey().isAlive() && each.getValue().changed()) {
                changed.add(each.getValue().dir);
            }
        }
        if (changed.isEmpty()) {
            return;
        }
        LOG.info("the TypeScript of " + changed + " is another one now: its server starts again");
        ServerTrust.lane.accept(() -> {
            changed.forEach(StandIns::end);
            ServerTrust.restart.getAsBoolean();
        });
    }

    /**
     * Ends the stand-ins of a folder and of every project inside it, and
     * waits for them to be gone. Off the event thread.
     *
     * @param folder the folder, or null for all of them
     * @return whether there were any
     */
    static boolean end(File folder) {
        List<Process> leaving = new ArrayList<>();
        for (Map.Entry<Process, Serving> each : RUNNING.entrySet()) {
            if (each.getKey().isAlive() && (folder == null || TsNative.inside(each.getValue().dir, folder))) {
                leaving.add(each.getKey());
            }
        }
        for (Process process : leaving) {
            process.destroy();
        }
        long until = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(LEAVE_MILLIS);
        for (Process process : leaving) {
            try {
                if (!process.waitFor(Math.max(0, until - System.nanoTime()), TimeUnit.NANOSECONDS)) {
                    process.destroyForcibly().waitFor(LEAVE_MILLIS, TimeUnit.MILLISECONDS);
                }
            } catch (InterruptedException ex) {
                process.destroyForcibly();
                Thread.currentThread().interrupt();
            }
            RUNNING.remove(process);
        }
        return !leaving.isEmpty();
    }
}
