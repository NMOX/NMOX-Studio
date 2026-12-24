package org.nmox.studio.rack.docker;

import java.io.File;
import java.util.function.Consumer;
import java.util.function.Predicate;
import org.nmox.studio.rack.model.RackDevice;

/**
 * The one door from the Docker window to a docker process started IN the
 * project folder: Build Image and Run Container (3.15.0).
 *
 * <p>Asked first, about the folder docker will be started in, and a Keep
 * Safe is said: the first cut returned without a word, and a button that
 * does nothing reads as a broken button. The words are the rack's own for
 * the same refusal, so the guide can name one sentence.
 */
final class DockerizeGate {

    private DockerizeGate() {
    }

    /**
     * @param dir the folder docker would be started in
     * @param question the Workspace Trust question; true is a yes
     * @param say the window's status line
     * @param spawn starts docker; run only after a yes
     * @return whether docker was started
     */
    static boolean start(File dir, Predicate<File> question, Consumer<String> say, Runnable spawn) {
        if (dir == null || !question.test(dir)) {
            say.accept(RackDevice.UNTRUSTED);
            return false;
        }
        spawn.run();
        return true;
    }
}
