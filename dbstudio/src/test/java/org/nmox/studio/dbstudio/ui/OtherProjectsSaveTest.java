package org.nmox.studio.dbstudio.ui;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.dbstudio.engine.Passwords;
import org.nmox.studio.dbstudio.io.DbWorkspaceIO;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.nmox.studio.dbstudio.model.DbEngine;

import static org.assertj.core.api.Assertions.assertThat;

/** A save settles only what waits for the project it writes: no held connection and no password of another one. */
class OtherProjectsSaveTest {

    private static final ConnectionSpec OURS = new ConnectionSpec("ours-1", "ours", DbEngine.POSTGRES,
            "db.example", 5432, "shop", "analyst", "", false);

    @TempDir Path project;
    @TempDir Path theirs;
    @TempDir Path personal;
    private DbWindowFixture f;

    @BeforeEach
    void setUp() throws Exception {
        f = new DbWindowFixture(project, personal);
        Passwords.save(project.toFile(), OURS.id(), "made-up".toCharArray());
        Files.writeString(theirs.resolve(DbWorkspaceIO.FILENAME), DbWorkspaceIO.toJson(
                new DbWorkspaceIO.Workspace(List.of(), List.of(), List.of())));
        f.onEdt(() -> {
            f.apply(theirs.toFile());
            return null;
        });
    }

    @AfterEach
    void restore() throws Exception {
        Passwords.delete(project.toFile(), OURS.id());
        f.close();
    }

    @Test
    void aSaveOfAnotherProjectLetsNoHeldConnectionGo() throws Exception {
        PendingConnections.HeldConnection held = new PendingConnections.HeldConnection(project.toFile(), OURS);
        f.onEdt(() -> f.window.pending.heldConnections.add(held));
        f.press("saveWorkspace");
        f.saved();
        assertThat(f.window.pending.heldConnections).containsExactly(held);
    }

    @Test
    void aSaveOfAnotherProjectDeletesNoPasswordOfARemovalThatWaits() throws Exception {
        PendingConnections.HeldConnection removal = new PendingConnections.HeldConnection(project.toFile(), OURS);
        f.onEdt(() -> f.window.pending.removalsPending.add(removal));
        f.press("saveWorkspace");
        f.saved();
        DbWindowFixture.laneIdle();
        assertThat(f.window.pending.removalsPending).containsExactly(removal);
        assertThat(Passwords.read(project.toFile(), OURS.id()) != null).as("the password is still there").isTrue();
    }
}
