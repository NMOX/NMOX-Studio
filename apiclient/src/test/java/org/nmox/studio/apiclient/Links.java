package org.nmox.studio.apiclient;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Assumptions;

/** Symbolic links for the tests. The build's Windows machine can make them; a person's needs Developer Mode for it. */
public final class Links {

    private Links() {
    }

    /** A link at {@code link} that leads to {@code target}; where this machine makes none, the test is left out and says so. */
    public static Path link(Path link, Path target) {
        try {
            return Files.createSymbolicLink(link, target);
        } catch (UnsupportedOperationException | IOException noLinks) {
            return Assumptions.abort("no symbolic links here: " + noLinks);
        }
    }
}
