package org.nmox.studio.dbstudio.engine;

import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The live suites' password comes from a file, so that no report on the disk holds it. */
class LivePasswordTest {

    private static final String SERVER = "nmox.nowhere.live";
    private final String file = System.getProperty(LivePassword.FILE);

    @AfterEach
    void restore() {
        System.clearProperty(SERVER + ".password");
        if (file == null) {
            System.clearProperty(LivePassword.FILE);
        } else {
            System.setProperty(LivePassword.FILE, file);
        }
    }

    @Test
    @DisplayName("the file wins, the old property still answers without one, and a missing file is said rather than signed in without")
    void theFileIsReadFirst(@TempDir Path dir) throws Exception {
        System.clearProperty(LivePassword.FILE);
        assertThat(LivePassword.of(SERVER)).isEmpty();
        System.setProperty(SERVER + ".password", "old way");
        assertThat(LivePassword.of(SERVER)).isEqualTo("old way");

        Path held = Files.writeString(dir.resolve("pw"), "from the file\n");
        System.setProperty(LivePassword.FILE, held.toString());
        assertThat(LivePassword.of(SERVER)).isEqualTo("from the file");

        System.setProperty(LivePassword.FILE, dir.resolve("none").toString());
        assertThatThrownBy(() -> LivePassword.of(SERVER)).isInstanceOf(UncheckedIOException.class);
    }
}
