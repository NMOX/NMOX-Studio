package org.nmox.studio.apiclient.ui;

import java.io.File;
import java.nio.file.Path;
import javax.swing.Timer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** The window fixture ends what its windows began, so no test writes into another's folder. */
class SecretWindowFixtureTest {

    @TempDir
    Path personal;
    @TempDir
    File project;

    @Test
    @DisplayName("a closed fixture leaves no save to come")
    void noSaveOutlivesTheFixture() throws Exception {
        Timer save;
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            f.workspaceOnDisk(project, "/x");
            save = (Timer) SecretWindowFixture.field(f.loaded(project), "saveDebounce");
            save.restart();
            assertThat(save.isRunning()).as("an edit's save is waiting").isTrue();
        }
        assertThat(save.isRunning()).isFalse();
    }
}
