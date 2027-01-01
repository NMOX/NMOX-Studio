package org.nmox.studio.testsupport;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * A link to a folder as the system's own tools make it: a symbolic link, and
 * on Windows a junction, which needs no administrator and is what npm makes
 * there. Java says of a junction that it is no symbolic link and that it is a
 * folder, so a test with {@code createSymbolicLink} alone says nothing about
 * it (3.24.26, ledger 163).
 */
public final class LinkedFolder {

    private LinkedFolder() {
    }

    /** Makes {@code link} lead to {@code folder}, which has to be there. */
    public static Path make(Path link, Path folder) throws IOException {
        if (File.separatorChar != '\\') {
            return Files.createSymbolicLink(link, folder);
        }
        Process made = new ProcessBuilder("cmd", "/c", "mklink", "/J", link.getFileName().toString(), folder.toAbsolutePath().toString())
                .directory(link.toAbsolutePath().getParent().toFile()).redirectErrorStream(true).start();
        String said = new String(made.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        try {
            if (made.waitFor() != 0 || Files.isSymbolicLink(link) || !Files.isDirectory(link)) {
                throw new AssertionError("no junction was made: " + said);
            }
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            throw new IOException(stopped);
        }
        return link;
    }
}
