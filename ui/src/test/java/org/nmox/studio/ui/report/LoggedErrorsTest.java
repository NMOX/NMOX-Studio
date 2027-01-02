package org.nmox.studio.ui.report;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** An error of ours is said once; the platform's, and a disk's, are not. */
class LoggedErrorsTest {

    private final List<Throwable> said = new ArrayList<>();
    private final CountDownLatch written = new CountDownLatch(1);
    private final LoggedErrors errors = new LoggedErrors(said::add, written::countDown);

    private static StackTraceElement at(String type, String method) {
        return new StackTraceElement(type, method, "X.java", 1);
    }

    private static <T extends Throwable> T thrown(T what, StackTraceElement... frames) {
        what.setStackTrace(frames);
        return what;
    }

    private void logged(Level level, Throwable what) {
        LogRecord logged = new LogRecord(level, "m");
        logged.setThrown(what);
        errors.publish(logged);
    }

    private static final StackTraceElement JDK = at("java.util.Objects", "requireNonNull");
    private static final StackTraceElement OURS = at("org.nmox.studio.rack.ui.RackPanel", "paint");
    private static final StackTraceElement PLATFORM = at("org.netbeans.modules.lsp.client.BreakpointModel", "getIconBase");

    @Test
    @DisplayName("one of a kind is one notice, also on every repaint; another place in our code is another")
    void oncePerKind() {
        for (int i = 0; i < 100; i++) {
            logged(Level.SEVERE, thrown(new NullPointerException("a" + i), JDK, OURS, PLATFORM));
        }
        assertThat(said).hasSize(1);
        logged(Level.SEVERE, thrown(new NullPointerException(), JDK, at("org.nmox.studio.rack.ui.RackPanel", "drop")));
        assertThat(said).hasSize(2);
        logged(Level.SEVERE, thrown(new RuntimeException("bad JSON"), at("org.json.JSONObject", "<init>"), at("org.nmox.Y", "read")));
        logged(Level.SEVERE, thrown(new java.util.MissingResourceException("m", "c", "k"), at("org.openide.util.NbBundle", "getMessage"), at("org.nmox.Y", "say")));
        assertThat(said).as("what our code asked of a library").hasSize(4);
        for (int i = 0; i < 100; i++) {
            logged(Level.SEVERE, thrown(new NullPointerException(), at("org.nmox.X", "m" + i)));
        }
        assertThat(said).as("and no more than five in a session").hasSize(5);
    }

    @Test
    @DisplayName("the platform's own, what is less than an error, and a refused file are not said")
    void notOurs() {
        logged(Level.SEVERE, thrown(new ClassCastException(), PLATFORM, OURS));
        logged(Level.WARNING, thrown(new NullPointerException(), OURS));
        logged(Level.SEVERE, thrown(new IOException("disk full"), OURS));
        logged(Level.SEVERE, null);
        assertThat(said).isEmpty();
        logged(Level.SEVERE, thrown(new java.io.UncheckedIOException(new java.nio.file.AccessDeniedException("x")), OURS));
        logged(Level.SEVERE, thrown(new java.util.concurrent.CompletionException(new java.net.ConnectException()), JDK, OURS));
        assertThat(said).as("the machine's, in a wrapping of ours").isEmpty();
        logged(Level.SEVERE, thrown(new RuntimeException(thrown(new IllegalStateException(), OURS)), PLATFORM));
        assertThat(said).as("one of ours that the platform wrapped").hasSize(1);
    }

    @Test
    @DisplayName("an error is written out at once, whoever threw it: what the log holds in memory goes with a crash")
    void writtenOut() throws Exception {
        logged(Level.WARNING, thrown(new NullPointerException(), OURS));
        assertThat(written.await(300, TimeUnit.MILLISECONDS)).isFalse();
        logged(Level.SEVERE, thrown(new ClassCastException(), PLATFORM));
        assertThat(written.await(20, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    @DisplayName("a flood of errors does not put the write off: it is done while they come")
    void aFloodIsWrittenToo() throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (written.getCount() > 0 && System.nanoTime() < end) {
            logged(Level.SEVERE, thrown(new ClassCastException(), PLATFORM));
        }
        assertThat(written.getCount()).isZero();
    }

    @Test
    @DisplayName("to write out is to flush every handler of the log")
    void everyHandler() {
        CountDownLatch flushed = new CountDownLatch(1);
        java.util.logging.Handler handler = new java.util.logging.Handler() {
            @Override
            public void publish(LogRecord logged) {
                // only asked to flush
            }

            @Override
            public void flush() {
                flushed.countDown();
            }

            @Override
            public void close() {
                // nothing is open
            }
        };
        java.util.logging.Logger.getLogger("").addHandler(handler);
        try {
            LoggedErrors.writeOut();
            assertThat(flushed.getCount()).isZero();
        } finally {
            java.util.logging.Logger.getLogger("").removeHandler(handler);
        }
    }
}
