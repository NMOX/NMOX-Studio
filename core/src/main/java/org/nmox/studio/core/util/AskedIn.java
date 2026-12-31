package org.nmox.studio.core.util;

import java.io.File;
import java.util.Objects;
import java.util.function.BiPredicate;

/**
 * What a window showed when a question was asked, kept until the answer.
 *
 * <p>A modal dialog runs the event thread, and so does the time a chooser, a
 * menu or a balloon stays up. A project change goes through under all of
 * them: the window loads the other project, and the answer comes back to a
 * window that shows something nobody was asked about. A window takes this
 * when it asks and calls {@link #left} when it is answered.
 *
 * <p>The other way is to need no comparison: take the folder before the
 * question and hand it to everything the answer starts. Then the answer is
 * carried out where it was asked, whatever the window shows by now.
 * {@code AskedInLedgerTest} lists every question a window that follows the
 * project asks, and which of the two it goes by.
 *
 * @param <T> what is compared: the project's folder, or one reading of a file
 */
public final class AskedIn<T> {

    private final T asked;
    private final BiPredicate<Object, Object> same;

    private AskedIn(T asked, BiPredicate<Object, Object> same) {
        this.asked = asked;
        this.same = same;
    }

    /** Asked in a project: the same folder is the same project. */
    public static AskedIn<File> project(File folder) {
        return new AskedIn<>(folder, Objects::equals);
    }

    /**
     * Asked over one reading of a file. The same file read again is another
     * reading, also when it says the same: rows and names were taken from
     * the first one.
     */
    public static <R> AskedIn<R> reading(R model) {
        return new AskedIn<>(model, (a, b) -> a == b);
    }

    /** The same, in a window that numbers its readings. */
    public static AskedIn<Integer> readingNumber(int number) {
        return new AskedIn<>(number, Objects::equals);
    }

    /**
     * True when {@code now} is not what the question was asked in, and then
     * {@code say} has run: an answer that is dropped is never dropped in
     * silence.
     */
    public boolean left(T now, Runnable say) {
        if (same.test(asked, now)) {
            return false;
        }
        say.run();
        return true;
    }
}
