package org.nmox.studio.ui.report;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import javax.swing.UIManager;
import org.nmox.studio.core.util.AtomicFiles;
import org.nmox.studio.core.util.BoundedReads;
import org.nmox.studio.core.util.Threads;
import org.openide.awt.NotificationDisplayer;
import org.openide.modules.OnStart;
import org.openide.modules.Places;
import org.openide.util.NbBundle.Messages;
import org.openide.windows.WindowManager;

/**
 * What the session before left behind. The platform begins a new log at each
 * start and moves the old one aside, so a person who reports a crash after
 * they have started again sent the one log that says nothing about it.
 *
 * <p>A file lies in the user directory while the app runs and goes when the
 * JVM ends in an orderly way, which a quit, a restart after an update and a
 * logout are. One that is still there at the next start was left by a crash, a
 * kill or a power cut. It names the process, because the file a crashing JVM
 * writes is called after it.
 */
final class LastSession {

    private static final Logger LOG = Logger.getLogger(LastSession.class.getName());
    private static final String MARK = "nmox-session";
    /** More than the end of a log this long is never read. */
    static final int READ_BYTES = 64 * 1024;
    private static final int CRASH_HEAD_BYTES = 8 * 1024;
    private static final int CRASH_HEAD_LINES = 24;

    /** How the platform heads the log of a session; the rest of one that grew too long has no such head. */
    private static final String HEAD = ">Log Session:";

    /** The session before, when it did not end in an orderly way; set once, at the start. */
    private static volatile Mark broken;
    /** The end of its log, read at the start: later this session may have moved its own logs there. */
    private static volatile String log = "";

    private LastSession() {
    }

    /** One running app: its process, when that began, and where it stood. */
    record Mark(long pid, long began, String folder) {

        String text() {
            return pid + "\n" + began + "\n" + folder + "\n";
        }

        static Optional<Mark> read(String text) {
            String[] lines = text.split("\n", -1);
            try {
                return lines.length < 3 ? Optional.empty()
                        : Optional.of(new Mark(Long.parseLong(lines[0].strip()), Long.parseLong(lines[1].strip()), lines[2]));
            } catch (NumberFormatException damaged) {
                return Optional.empty();
            }
        }

        static Mark ofThisProcess() {
            return new Mark(ProcessHandle.current().pid(), began(ProcessHandle.current()), System.getProperty("user.dir", ""));
        }

        private static long began(ProcessHandle process) {
            return process.info().startInstant().map(java.time.Instant::toEpochMilli).orElse(0L);
        }

        /** A number is given out again, so the start has to be the same too. */
        boolean running() {
            return ProcessHandle.of(pid).filter(process -> process.isAlive() && began(process) == began).isPresent();
        }
    }

    /** Puts this session's mark down, and keeps the one that was still there. */
    @OnStart
    public static final class AtStart implements Runnable {

        @Override
        public void run() {
            File userdir = Places.getUserDirectory();
            if (userdir != null) {
                begin(userdir.toPath(), AtomicFiles::writeString, Runtime.getRuntime()::addShutdownHook,
                        () -> WindowManager.getDefault().invokeWhenUIReady(LastSession::say));
            }
        }
    }

    /** Writes a small file. */
    interface Writes {

        void write(Path file, String text) throws IOException;
    }

    /**
     * Reads what the session before left, and puts this one's mark in its
     * place. What takes the mark away again is there before the mark is: an
     * app that is closed while it still starts leaves none.
     */
    static void begin(Path userdir, Writes writes, Consumer<Thread> atEnd, Runnable say) {
        Path mark = userdir.resolve("var").resolve(MARK);
        Mark left = leftBy(mark).orElse(null);
        log = logBefore(userdir.resolve("var").resolve("log"));
        broken = null;
        try {
            Files.createDirectories(mark.getParent());
            atEnd.accept(Threads.daemon(() -> takeAway(mark), "nmox-session-ends"));
            writes.write(mark, Mark.ofThisProcess().text());
        } catch (IOException | IllegalStateException refused) {
            // the old mark still lies there, and would be told of at every start
            LOG.log(Level.INFO, "No session mark could be written, so a crash will not be noticed at the next start", refused);
            return;
        }
        if (left != null) {
            broken = left;
            say.run();
        }
    }

    private static void takeAway(Path mark) {
        try {
            Files.deleteIfExists(mark);
        } catch (IOException locked) {
            LOG.log(Level.FINE, "The session mark stays, and the next start will call this end a crash", locked);
        }
    }

    /** The session that left its mark there, unless it is still running. */
    static Optional<Mark> leftBy(Path mark) {
        try {
            return Files.isRegularFile(mark)
                    ? Mark.read(BoundedReads.readOwn(mark, CRASH_HEAD_BYTES)).filter(left -> !left.running()) : Optional.empty();
        } catch (IOException unreadable) {
            return Optional.empty();
        }
    }

    @Messages({
        "LastSession_title=NMOX Studio did not close properly last time",
        "LastSession_detail=Click to read a report about it. Nothing is sent until you send it."
    })
    private static void say() {
        NotificationDisplayer.getDefault().notify(Bundle.LastSession_title(),
                UIManager.getIcon("OptionPane.warningIcon"),
                Bundle.LastSession_detail(), click -> ReportProblemAction.open(null),
                NotificationDisplayer.Priority.NORMAL, NotificationDisplayer.Category.WARNING);
    }

    /** Whether the session before this one ended in a crash, a kill or a power cut. */
    static boolean broken() {
        return broken != null;
    }

    /** The end of the session before's log, as it was when this one began. */
    static String log() {
        return log;
    }

    /**
     * The end of the log that the platform moved aside as this session began.
     * It also moves one aside that has grown to a megabyte: then what stands in
     * the newest is the last of it, without a head, and the one before goes on
     * ahead. Told by what is in them, because a clock can be set back.
     */
    static String logBefore(Path folder) {
        File newest = folder.resolve("messages.log.1").toFile();
        String end = end(newest);
        if (newest.length() >= READ_BYTES || end.isEmpty() || end.lines().limit(2).anyMatch(line -> line.startsWith(HEAD))) {
            return end;
        }
        String whole = end(folder.resolve("messages.log.2").toFile()) + end;
        int cut = whole.length() <= READ_BYTES ? -1 : whole.indexOf('\n', whole.length() - READ_BYTES);
        return whole.substring(cut + 1);
    }

    /** The last {@link #READ_BYTES} of a log, beginning with a whole line; empty when there is none. */
    static String end(File log) {
        if (!log.isFile()) {
            return "";
        }
        try (RandomAccessFile raf = new RandomAccessFile(log, "r")) {
            long len = raf.length();
            int n = (int) Math.min(len, READ_BYTES);
            raf.seek(len - n);
            byte[] buf = new byte[n];
            raf.readFully(buf);
            String s = new String(buf, StandardCharsets.UTF_8);
            int nl = s.indexOf('\n');
            return n < len && nl >= 0 ? s.substring(nl + 1) : s; // drop a torn first line
        } catch (IOException ex) {
            return "";
        }
    }

    /** The first words of the file the JVM wrote as it crashed; empty when the session before ended otherwise. */
    static String crash() {
        Mark left = broken;
        return left == null ? "" : crash(left, List.of(left.folder(), System.getProperty("java.io.tmpdir", ""), "/tmp"));
    }

    /**
     * The JVM writes it where it was started, or to the folder for temporary
     * files where it may not write there. Only its head is taken, the lines
     * that begin with a {@code #}: below them stand the environment and the
     * memory, and both hold secrets.
     */
    static String crash(Mark left, List<String> folders) {
        Set<String> places = new LinkedHashSet<>(folders);
        for (String folder : places) {
            File file = folder.isEmpty() ? null : new File(folder, "hs_err_pid" + left.pid() + ".log");
            // an older process may have had the same number
            if (file == null || !file.isFile() || file.lastModified() < left.began()) {
                continue;
            }
            try (InputStream in = Files.newInputStream(file.toPath())) {
                return new String(in.readNBytes(CRASH_HEAD_BYTES), StandardCharsets.UTF_8).lines()
                        .takeWhile(line -> line.startsWith("#")).filter(line -> !line.equals("#"))
                        .limit(CRASH_HEAD_LINES).collect(Collectors.joining("\n"));
            } catch (IOException unreadable) {
                LOG.log(Level.INFO, "The JVM's crash file could not be read", unreadable);
            }
        }
        return "";
    }
}
