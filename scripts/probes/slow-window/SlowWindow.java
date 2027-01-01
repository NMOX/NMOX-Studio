import java.awt.AWTEvent;
import java.awt.EventQueue;
import java.awt.GraphicsEnvironment;
import java.awt.Toolkit;
import java.util.Random;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.platform.launcher.TestExecutionListener;
import org.junit.platform.launcher.TestPlan;

/** Makes the event thread late: before an event is dispatched it sleeps, by chance. */
public class SlowWindow implements TestExecutionListener {
    private static final double P = Double.parseDouble(System.getProperty("slow.p", "0"));
    private static final int MS = Integer.getInteger("slow.ms", 0);
    private static final long SEED = Long.getLong("slow.seed", 1);
    private static final AtomicLong EVENTS = new AtomicLong(), LATE = new AtomicLong(), SLEPT = new AtomicLong();
    private static boolean on;

    private static final class Late extends EventQueue {
        private final Random random = new Random(SEED);
        @Override protected void dispatchEvent(AWTEvent event) {
            EVENTS.incrementAndGet();
            if (random.nextDouble() < P) {
                int ms = 1 + random.nextInt(MS);
                LATE.incrementAndGet();
                SLEPT.addAndGet(ms);
                try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            }
            super.dispatchEvent(event);
        }
    }

    @Override public synchronized void testPlanExecutionStarted(TestPlan plan) {
        if (on || P == 0) return;
        on = true;
        Toolkit.getDefaultToolkit().getSystemEventQueue().push(new Late());
        System.out.println("SLOWWINDOW on headless=" + GraphicsEnvironment.isHeadless() + " p=" + P + " ms=" + MS + " seed=" + SEED);
    }

    @Override public void testPlanExecutionFinished(TestPlan plan) {
        System.out.println("SLOWWINDOW end headless=" + GraphicsEnvironment.isHeadless() + " events=" + EVENTS + " late=" + LATE + " slept=" + SLEPT + " ms");
    }
}
