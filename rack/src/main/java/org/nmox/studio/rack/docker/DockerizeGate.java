package org.nmox.studio.rack.docker;

import java.io.File;
import java.util.function.Consumer;
import java.util.function.Function;
import org.nmox.studio.rack.model.RackDevice;

/**
 * The one door from the Docker window to a docker process started IN the
 * project folder: Build Image and Run Container (3.17.0).
 *
 * <p>Asked first, about the folder docker will be started in, and a Keep
 * Safe is said: the first cut returned without a word, and a button that
 * does nothing reads as a broken button. It is said for what it is: the
 * window used to show "untrusted workspace" where git had not answered or
 * the repository was kept somewhere else, and a yes would change neither.
 *
 * <p>The home folder and the default workspace are not asked about, here
 * as everywhere: a yes would be a grant over every clone beneath them.
 * A build there says that a project folder is needed.
 */
final class DockerizeGate {

    private DockerizeGate() {
    }

    /**
     * @param dir the folder docker would be started in
     * @param question the Workspace Trust question ({@code WorkspaceTrust.askToStartHere}: docker is handed the one folder): null is a yes, else why not
     * @param say the window's status line
     * @param spawn starts docker; run only after a yes
     * @return whether docker was started
     */
    static boolean start(File dir, Function<File, String> question, Consumer<String> say, Runnable spawn) {
        if (dir != null && org.nmox.studio.rack.service.WorkspaceTrust.neverOffered(dir)) {
            say.accept(RackDevice.OPEN_A_PROJECT);
            return false;
        }
        String refused = dir == null ? RackDevice.UNTRUSTED : question.apply(dir);
        if (refused != null) {
            say.accept(refused);
            return false;
        }
        spawn.run();
        return true;
    }
}
