package org.nmox.studio.rack.service;

import java.io.File;
import java.util.concurrent.atomic.AtomicReference;

/**
 * The folder that was opened and is not the platform's main project yet.
 * The rack shows a folder at once, the platform opens its project behind it,
 * which takes up to five seconds ({@link RackService}), and until then the
 * toolbar's Run belongs to the project before: on a slow machine a person
 * who opened a folder and pressed it started the other program (3.24.30).
 */
final class OnItsWay {

    /** One opening. The same folder opened twice is two of them. */
    record Opening(File folder) {
    }

    private final AtomicReference<Opening> opening = new AtomicReference<>();

    Opening begins(File folder) {
        Opening one = new Opening(folder);
        opening.set(one);
        return one;
    }

    /** Ends that opening; a later one goes on. */
    void ends(Opening one) {
        opening.compareAndSet(one, null);
    }

    /** Whether a folder other than {@code project} is on its way. */
    boolean another(File project) {
        Opening one = opening.get();
        return one != null && project != null && !one.folder().equals(RackService.platformSpelling(project));
    }
}
