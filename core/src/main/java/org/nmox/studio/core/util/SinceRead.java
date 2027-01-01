package org.nmox.studio.core.util;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * What was added to a project's history and may be missing from a reading of
 * it that is under way: a reading that began before an entry was on the disk
 * arrives without it, and would take it off the list and then off the disk.
 *
 * <p>Only such an entry is given back. One that was on the disk when the
 * reading began and is not in it was dropped there, because the document has
 * a size, or cleared (3.24.26: putting every missing one back on top cost
 * the newest sends of a full history).
 *
 * <p>Event thread only, but for {@link #begins} and {@link Late#written}.
 *
 * @param <E> an entry
 */
public final class SinceRead<E> {

    /** How many entries have reached the disk, of every window. */
    private static final AtomicLong WRITTEN = new AtomicLong();

    private final int most;
    private final Map<File, List<Late<E>>> added = new HashMap<>();

    /** @param most how many entries a history has */
    public SinceRead(int most) {
        this.most = most;
    }

    /** An entry, and which one it was to reach the disk. */
    public static final class Late<E> {
        private final E entry;
        private volatile long written = Long.MAX_VALUE;

        private Late(E entry) {
            this.entry = entry;
        }

        /** Any thread: the entry is on the disk. */
        public void written() {
            written = WRITTEN.incrementAndGet();
        }
    }

    /** Any thread, before the disk is read: what {@link #missed} has to be told. */
    public static long begins() {
        return WRITTEN.get();
    }

    /** {@code entry} is in the history of {@code project}; the caller says when it is on the disk. */
    public Late<E> add(File project, E entry) {
        Late<E> late = new Late<>(entry);
        List<Late<E>> since = added.computeIfAbsent(project, p -> new ArrayList<>());
        since.add(late);
        if (since.size() > most) {
            since.remove(0);
        }
        return late;
    }

    /** What a reading of {@code project} can have missed, the oldest first. The project is read now, so it is asked once. */
    public List<E> missed(File project, long began) {
        List<Late<E>> since = added.remove(project);
        return since == null ? List.of() : since.stream().filter(l -> l.written > began).map(l -> l.entry).toList();
    }

    /** The history was cleared: no reading brings it back. */
    public void forget(File project) {
        added.remove(project);
    }
}
