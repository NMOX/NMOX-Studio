package org.nmox.studio.ui.report;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.stream.Stream;
import javax.swing.UIManager;
import org.openide.awt.NotificationDisplayer;
import org.openide.modules.OnStart;
import org.openide.util.NbBundle.Messages;
import org.openide.util.RequestProcessor;
import org.openide.windows.WindowManager;

/**
 * An error in our own code says so once, with the way to a report about it.
 *
 * <p>Ours means: the first frame of it that is not the JDK's is one of our
 * classes. The platform throws by itself in places (ledger 98, on every
 * repaint of one window), and nobody can do anything about that with a report
 * to us. One of a kind is said once in a session, so an error on each repaint
 * is one notice too. A refused file or connection is the machine's and no
 * defect, whatever it was wrapped in; whoever met it has said it where it
 * happened. What our code catches it logs as a warning, so what comes here is
 * what nobody caught.
 *
 * <p>Whoever threw it, an error is written to the disk at once. The platform
 * holds the lines of its log back for some seconds, and the last ones before a
 * crash, which are the ones a report needs, went with the process.
 */
final class LoggedErrors extends Handler {

    /** More kinds than this in one session and the person knows. */
    private static final int KINDS = 5;
    private static final String OURS = "org.nmox.";
    private static final RequestProcessor RP = new RequestProcessor("Logged errors", 1);
    /** An error on each repaint is written once for all that come this close together. */
    private static final int TOGETHER_MS = 50;

    private final Set<String> said = new HashSet<>();
    private final Consumer<Throwable> say;
    private final RequestProcessor.Task write;
    private final AtomicBoolean waiting = new AtomicBoolean();

    LoggedErrors(Consumer<Throwable> say, Runnable write) {
        this.say = say;
        this.write = RP.create(() -> {
            waiting.set(false);
            write.run();
        });
        setLevel(Level.SEVERE);
    }

    /** Listens from the start, for an error can come before the window does. */
    @OnStart
    public static final class AtStart implements Runnable {

        @Override
        public void run() {
            Logger.getLogger("").addHandler(new LoggedErrors(LoggedErrors::notice, LoggedErrors::writeOut));
        }
    }

    @Override
    public void publish(LogRecord logged) {
        if (!isLoggable(logged) || logged.getThrown() == null) {
            return;
        }
        if (waiting.compareAndSet(false, true)) { // or each error of a flood would put the write off again
            write.schedule(TOGETHER_MS);
        }
        Optional<String> kind = kind(logged.getThrown());
        if (kind.isPresent() && first(kind.get())) {
            say.accept(logged.getThrown());
        }
    }

    /** Writes down what the log still holds in memory. Not for the event thread. */
    static void writeOut() {
        for (Handler handler : Logger.getLogger("").getHandlers()) {
            handler.flush();
        }
    }

    private synchronized boolean first(String kind) {
        return said.size() < KINDS && said.add(kind);
    }

    /** What it is and where in our code; empty when it is not ours. */
    static Optional<String> kind(Throwable thrown) {
        List<Throwable> chain = Stream.iterate(thrown, t -> t != null, Throwable::getCause).limit(10).toList();
        if (chain.stream().anyMatch(IOException.class::isInstance)) {
            return Optional.empty();
        }
        for (Throwable t : chain) {
            for (StackTraceElement frame : t.getStackTrace()) {
                if (!calledByAll(frame.getClassName())) {
                    if (frame.getClassName().startsWith(OURS)) {
                        return Optional.of(t.getClass().getName() + " " + frame.getClassName() + "." + frame.getMethodName());
                    }
                    break;
                }
            }
        }
        return Optional.empty();
    }

    /** The JDK, and what our code calls at every turn: who called it is the one to ask. */
    private static boolean calledByAll(String name) {
        return name.startsWith("org.json.") || name.startsWith("org.openide.util.NbBundle") || name.startsWith("java.") || name.startsWith("javax.") || name.startsWith("sun.")
                || name.startsWith("jdk.") || name.startsWith("com.sun.");
    }

    @Messages({
        "LoggedErrors_title=Something went wrong in NMOX Studio",
        "# {0} - the kind of error",
        "LoggedErrors_detail={0}. Click to read a report about it. Nothing is sent until you send it."
    })
    private static void notice(Throwable thrown) {
        WindowManager.getDefault().invokeWhenUIReady(() -> NotificationDisplayer.getDefault().notify(Bundle.LoggedErrors_title(),
                UIManager.getIcon("OptionPane.warningIcon"),
                Bundle.LoggedErrors_detail(thrown.getClass().getSimpleName()), click -> ReportProblemAction.open(thrown),
                NotificationDisplayer.Priority.NORMAL, NotificationDisplayer.Category.WARNING));
    }

    @Override
    public void flush() {
        // nothing is held back
    }

    @Override
    public void close() {
        // and nothing is open
    }
}
