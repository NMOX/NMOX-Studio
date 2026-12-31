package org.nmox.studio.infra.model;

import java.io.File;

/**
 * Self-write vs foreign-write discrimination for
 * {@code .nmoxinfra.json}: the designer records the (mtime, size)
 * stamp of every version it wrote or loaded itself; a different stamp
 * on disk is someone else's edit (a git pull, a hand edit) and earns
 * exactly one reaction. Pure — no Swing, no timers; the conflict
 * matrix is pinned by tests.
 *
 * <p>The matrix:
 * <table>
 *   <caption>verdict per (who wrote it, local edit state)</caption>
 *   <tr><th>on disk</th><th>canvas clean</th><th>canvas dirty</th></tr>
 *   <tr><td>own version</td><td>NONE</td><td>NONE</td></tr>
 *   <tr><td>foreign version</td><td>RELOAD</td><td>CONFLICT</td></tr>
 *   <tr><td>missing file</td><td>NONE</td><td>NONE</td></tr>
 *   <tr><td>foreign, already reacted</td><td>NONE</td><td>NONE</td></tr>
 * </table>
 *
 * <p>A foreign version is consumed on first sight — one reload (or one
 * conflict balloon) per version, never a 2-second drumbeat (the
 * bounded-reaction law). A NEW foreign version after that reacts
 * again.
 */
public final class DesignSync {

    /** What a check says to do. */
    public enum Verdict { NONE, RELOAD, CONFLICT }

    /**
     * One file version: modification time + size. Equality of both is
     * the "same version" test.
     */
    public record Stamp(long mtime, long size) {

        /** The file's current stamp, or null when it doesn't exist. */
        public static Stamp of(File file) {
            return file != null && file.isFile()
                    ? new Stamp(file.lastModified(), file.length())
                    : null;
        }
    }

    /** The last version the designer wrote or loaded; null = none/missing. */
    private Stamp known;

    /**
     * Records a version as our own — call after every save AND every
     * load. Null is fine: a missing file means any future version is
     * foreign.
     */
    public synchronized void recordOwn(Stamp stamp) {
        known = stamp;
        if (stamp == null) {
            own.noteSync(-1, -1);
        } else {
            own.noteSync(stamp.mtime(), stamp.size());
        }
    }

    /**
     * The bytes the designer last READ or WROTE — moved only by {@link
     * #recordOwn}, never by a {@link #check} that merely consumed a foreign
     * version, so {@link #beforeWrite} still sees a version not yet reloaded.
     */
    private final org.nmox.studio.core.util.SelfWriteTracker own =
            new org.nmox.studio.core.util.SelfWriteTracker();

    /**
     * Asked on the save lane immediately before a write (3.4). The matrix
     * below decides when to reload; this decides whether a save may land at
     * all. The CONFLICT verdict used to hold the pending save only until the
     * next canvas edit, whose save then wrote over git's markers — and over
     * the teammate's {@code doId} links to live billed resources.
     */
    public org.nmox.studio.core.util.SelfWriteTracker.OnDisk beforeWrite(File file, long maxBytes) {
        return own.beforeWrite(file, maxBytes);
    }

    /**
     * The verdict for what's on disk given whether the canvas holds
     * unsaved edits (a pending debounced save). A foreign version is
     * consumed either way — RELOAD acts now, CONFLICT asks once.
     */
    public synchronized Verdict check(Stamp onDisk, boolean dirty) {
        if (onDisk == null || onDisk.equals(known)) {
            return Verdict.NONE;
        }
        known = onDisk; // consumed: one reaction per foreign version
        held |= dirty;
        return held ? Verdict.CONFLICT : Verdict.RELOAD;
    }

    /**
     * A conflict stops the pending save, so from then on nothing else says
     * that the canvas has edits. Until 3.24.13 the next change of the file
     * read as "clean" and took them away without a word.
     */
    private boolean held;

    /** Whether the canvas has edits whose save a conflict stopped. */
    public synchronized boolean heldBack() {
        return held;
    }

    /** The canvas is about to be read again, or its edits go to a save: nothing is held any more. */
    public synchronized void letGo() {
        held = false;
    }
}
