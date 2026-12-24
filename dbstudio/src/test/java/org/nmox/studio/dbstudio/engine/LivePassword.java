package org.nmox.studio.dbstudio.engine;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The password the live suites sign in with.
 *
 * <p>It is read from the file {@code -Dnmox.live.passwordFile=…} names.
 * The property that carried the password itself
 * ({@code -Dnmox.pg.live.password=…} and its siblings) still works, and
 * is the wrong one to use at a desk: surefire writes every system
 * property of a run into {@code target/surefire-reports/TEST-*.xml}, so
 * that password stays on the disk after the run.
 */
final class LivePassword {

    static final String FILE = "nmox.live.passwordFile";

    private LivePassword() {
    }

    /** For the server that the system property {@code server} names; "" when nothing gives one. */
    static String of(String server) {
        String file = System.getProperty(FILE);
        if (file == null || file.isBlank()) {
            return System.getProperty(server + ".password", "");
        }
        try {
            return Files.readString(Path.of(file), StandardCharsets.UTF_8).strip();
        } catch (IOException e) {
            throw new UncheckedIOException("the file that " + FILE + " names could not be read", e);
        }
    }
}
