package org.nmox.studio.rack.devices;

import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.nmox.studio.rack.service.WorkspaceTrust;

/**
 * No probe of a device outlives the test that mounted the device, in every
 * test of this module (work order 3.25, P1).
 *
 * <p>Mounting a device is enough to start one: {@code git rev-parse}, or
 * {@code npm view astro version}. It runs in the project's folder, which in a
 * test is the temporary one, and nothing tells the test when it has ended.
 * Windows deletes no folder a process stands in; this module's tests were
 * told to ignore that, and so the leak was never named.
 *
 * <p>A version probe also asks a package registry, so a test that only wanted
 * a device to look at sent a request to npm each time. Those are not started
 * here: {@link CommandProbe#trusted} says no until a test says otherwise.
 * git's own are started as in the product, and waited for.
 */
public final class ProbesEndWithTests implements BeforeEachCallback, AfterEachCallback {

    /** A probe is ended after fifteen seconds by the product; this is that and a little. */
    private static final long LONGEST = TimeUnit.SECONDS.toNanos(20);

    @Override
    public void beforeEach(ExtensionContext context) {
        CommandProbe.trusted = folder -> false;
    }

    @Override
    public void afterEach(ExtensionContext context) throws InterruptedException {
        CommandProbe.trusted = WorkspaceTrust::mayStart;
        awaitProbes();
    }

    /** Returns when no probe is under way: each is a thread of its own, so there is no lane to drain. */
    static void awaitProbes() throws InterruptedException {
        long until = System.nanoTime() + LONGEST;
        for (Thread probe : underWay()) {
            probe.join(Math.max(1, TimeUnit.NANOSECONDS.toMillis(until - System.nanoTime())));
            if (probe.isAlive()) {
                throw new AssertionError("a device's probe has not ended: " + List.of(probe.getStackTrace()));
            }
        }
    }

    static List<Thread> underWay() {
        return Thread.getAllStackTraces().keySet().stream()
                .filter(thread -> thread.getName().equals("nmox-rack-probe")).toList();
    }
}
