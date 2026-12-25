package org.nmox.studio.rack.service;

import java.awt.EventQueue;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.openide.util.RequestProcessor;

/**
 * Which folders are the home folder, the default workspace, or a folder
 * above home, however they are spelled (3.17.0).
 *
 * <p>Nobody is asked to trust one of these and no grant on one is kept or
 * honoured: a yes there covers every clone beneath it. The first cuts of
 * 3.17.0 compared NAMES, and the same folder has several. Measured on
 * macOS: a link that points at the home folder, the home folder written in
 * another letter case, and {@code /System/Volumes/Data/Users/…} (the same
 * directory, which resolving links does not turn into {@code /Users/…})
 * each passed as an ordinary folder, the person was asked about it, and
 * the yes was a grant on home.
 *
 * <p>So the comparison is the file system's own:
 * {@link Files#isSameFile}, against home, {@code ~/NMOX} and each folder
 * above home. A folder that does not exist is none of them.
 *
 * <p>That reads the disk, and a folder can sit on a mount that does not
 * answer. A name that matches as written is answered with no read. Past
 * that, a caller off the event thread reads directly; a caller on it gets
 * the last answer for the folder if there is one and otherwise waits a
 * short bounded while for a worker, after which the folder counts as an
 * ordinary one (a trust question, never a start).
 */
final class OwnFolders {

    private OwnFolders() {
    }

    private static final Logger LOG = Logger.getLogger(OwnFolders.class.getName());

    private static final RequestProcessor LOOK = new RequestProcessor("rack-own-folders", 1);

    /** How long the event thread waits for a look at the disk. */
    static final int EDT_WAIT_MS = 300;

    /** The last answers, newest last; small, because few folders are ever asked about. */
    private static final Map<String, Looked> SEEN = new LinkedHashMap<>(64, 0.75f, false) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Looked> eldest) {
            return size() > 256;
        }
    };

    /** Home, then the default workspace: the two folders that are the person's own, exactly. */
    static List<File> own(File home) {
        return List.of(home, new File(home, WorkspaceTrust.DEFAULT_WORKSPACE));
    }

    /** {@link #own} and every folder above home, nearest first. */
    static List<File> neverOffered(File home) {
        List<File> out = new ArrayList<>(own(home));
        for (File above = home.getAbsoluteFile().getParentFile(); above != null; above = above.getParentFile()) {
            out.add(above);
        }
        return out;
    }

    /**
     * Whether {@code folder} is one of {@code named}: the same name as
     * written, or the same folder on disk.
     */
    static boolean isOneOf(File folder, List<File> named, String kind) {
        Path written = written(folder);
        for (File name : named) {
            if (written(name).equals(written)) {
                return true;
            }
        }
        String key = kind + '\n' + named.get(0).getPath() + '\n' + written;
        BooleanSupplier look = () -> {
            boolean same = sameOnDisk(folder, named);
            synchronized (SEEN) {
                SEEN.put(key, new Looked(same, System.nanoTime()));
            }
            return same;
        };
        Looked known;
        synchronized (SEEN) {
            known = SEEN.get(key);
        }
        // asked for every signal a cable carries: the disk is not read for each
        if (known != null && System.nanoTime() - known.at() < FRESH_NANOS) {
            return known.same();
        }
        if (!EventQueue.isDispatchThread()) {
            return look.getAsBoolean();
        }
        RequestProcessor.Task task = LOOK.post(look::getAsBoolean);
        if (known != null) {
            return known.same(); // the worker brings it up to date for the next caller
        }
        try {
            task.waitFinished(EDT_WAIT_MS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
        synchronized (SEEN) {
            known = SEEN.get(key);
        }
        if (known == null) {
            LOG.log(Level.INFO, "the disk did not say in time whether {0} is the home folder; it is treated as an ordinary folder", folder);
            return false;
        }
        return known.same();
    }

    /** One look at the disk, and when. */
    private record Looked(boolean same, long at) {
    }

    /** How long a look is gone by before the disk is read again: which folder a name leads to changes when a link is re-pointed. */
    private static final long FRESH_NANOS = java.util.concurrent.TimeUnit.SECONDS.toNanos(2);

    private static boolean sameOnDisk(File folder, List<File> named) {
        for (File name : named) {
            try {
                if (Files.isSameFile(folder.toPath(), name.toPath())) {
                    return true;
                }
            } catch (IOException | SecurityException | java.nio.file.InvalidPathException notThere) {
                // one of the two does not exist or cannot be read: not the same folder
            }
        }
        return false;
    }

    /**
     * The name as written: absolute, with {@code .} and {@code ..} worked out, nothing read from the disk.
     *
     * <p>A name no folder can have (on Windows one with a {@code ?} in it,
     * which is what a JVM that finds no home calls it) still needs an answer
     * here, since it is only compared: a path equal to that name's own and
     * to no other, with nothing above it and nothing beneath it. It threw
     * until 3.17.0's first Windows build, out of the question whether a
     * folder is trusted.
     */
    static Path written(File folder) {
        try {
            return folder.getAbsoluteFile().toPath().normalize();
        } catch (java.nio.file.InvalidPathException ex) {
            return Path.of("no-such-folder-" + java.util.HexFormat.of().formatHex(
                    folder.getAbsolutePath().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        }
    }

    /** Test hook: forgets every answer. */
    static void forgetForTest() {
        synchronized (SEEN) {
            SEEN.clear();
        }
    }
}
