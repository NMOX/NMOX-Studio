package org.nmox.studio.rack.service;

import java.awt.Container;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Something with Swing components in it that is built once, by whoever asks
 * for it first, on whatever thread. The others wait until it is whole, with
 * one exception: a thread that holds AWT's tree lock goes on at once.
 *
 * <p>Making a component takes the tree lock, so the thread that builds needs
 * it. The event thread holds it whenever a component is added or taken away,
 * laid out, or painted inside another, and whatever runs there may ask for
 * this. If it waited, both would wait for good (until 3.24.15 the status line
 * could meet the first project that way). What it goes on with is the same
 * object, not yet filled; what is filled in later is announced to those who
 * listen, as every later change is.
 */
final class BuiltOnce {

    /**
     * One object for the whole of AWT, whichever component is asked. A bare
     * container, which takes no lock as it is made: a Swing one takes this
     * very lock, and another thread would wait for this class meanwhile.
     */
    static final Object TREE_LOCK = new Container().getTreeLock();

    private final ReentrantLock building = new ReentrantLock();
    private volatile boolean whole;

    /** Runs {@code build} if nobody has yet. What {@code build} calls may ask again; it is not run twice. */
    void ensure(Runnable build) {
        if (whole || building.isHeldByCurrentThread()) {
            return;
        }
        if (!building.tryLock()) {
            if (Thread.holdsLock(TREE_LOCK)) {
                return;
            }
            building.lock();
        }
        try {
            if (!whole) {
                build.run();
            }
        } finally {
            whole = true; // one that failed halfway is not begun again: half of it is there
            building.unlock();
        }
    }
}
