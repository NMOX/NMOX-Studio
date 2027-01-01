package org.nmox.studio.dbstudio.ui;

import java.io.File;
import java.nio.file.Path;
import java.util.List;
import javax.swing.DefaultListModel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.core.util.PersonalState;
import org.nmox.studio.dbstudio.engine.Passwords;
import org.nmox.studio.dbstudio.io.DbWorkspaceIO;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.nmox.studio.dbstudio.model.DbEngine;

import static org.assertj.core.api.Assertions.assertThat;

/** What was confirmed for one project stays that project's, and so does its history. */
class PendingConnectionsTest {

    @TempDir
    Path project;
    @TempDir
    Path personal;
    private DbWindowFixture f;
    private final ConnectionSpec shop = new ConnectionSpec("c1", "shop", DbEngine.POSTGRES, "db.example", 5432, "shop", "", "");

    @BeforeEach
    void setUp() throws Exception {
        f = new DbWindowFixture(project, personal);
    }

    @AfterEach
    void restore() throws Exception {
        f.close();
    }

    private File other() {
        return project.resolve("other").toFile();
    }

    @Test
    @DisplayName("a connection held for one project is not put on another's list, and is said to wait once")
    void heldForItsOwnProject() throws Exception {
        f.press("holdUntilSaved", shop);
        assertThat(f.press("writeHeldConnectionsOnto", other(), false)).isEqualTo(List.of("shop"));
        assertThat(f.window.specs).isEmpty();
        assertThat(f.press("writeHeldConnectionsOnto", other(), false)).as("said once").isEqualTo(List.of());

        assertThat(f.press("writeHeldConnectionsOnto", project.toFile(), true)).isEqualTo(List.of());
        assertThat(f.window.specs).as("the file cannot be written").isEmpty();
        f.press("writeHeldConnectionsOnto", project.toFile(), false);
        assertThat(f.window.specs).containsExactly(shop);
    }

    @Test
    @DisplayName("what an earlier start kept is held again, but not over a newer one, nor over a removal")
    void takenUpAgain() throws Exception {
        f.press("takeUp", project.toFile(), List.of(shop));
        assertThat(f.window.pending.heldConnections)
                .containsExactly(new PendingConnections.HeldConnection(project.toFile(), shop));

        ConnectionSpec edited = new ConnectionSpec("c1", "shop", DbEngine.POSTGRES, "new.example", 5432, "shop", "", "");
        f.press("holdUntilSaved", edited);
        f.press("takeUp", project.toFile(), List.of(shop));
        assertThat(f.window.pending.heldConnections).extracting(PendingConnections.HeldConnection::spec)
                .containsExactly(edited);

        // removed after the kept ones were read and before they are taken up
        f.onEdt(() -> {
            f.window.pending.heldConnections.clear();
            return f.window.pending.removalsPending.add(new PendingConnections.HeldConnection(project.toFile(), shop));
        });
        f.press("takeUp", project.toFile(), List.of(shop));
        assertThat(f.window.pending.heldConnections).isEmpty();
    }

    @Test
    @DisplayName("an edited connection replaces the one the file still names")
    void anEditReplaces() throws Exception {
        f.onEdt(() -> f.window.specs.add(shop));
        ConnectionSpec edited = new ConnectionSpec("c1", "shop", DbEngine.POSTGRES, "new.example", 5432, "shop", "", "");
        f.press("holdUntilSaved", edited);
        f.press("writeHeldConnectionsOnto", project.toFile(), false);
        assertThat(f.window.specs).containsExactly(edited);
    }

    @Test
    @DisplayName("reading another project settles no removal of this one: the password stays")
    void anotherProjectSettlesNothing() throws Exception {
        Passwords.save(project.toFile(), shop, "made-up".toCharArray());
        try {
            f.onEdt(() -> f.window.pending.removalsPending.add(
                    new PendingConnections.HeldConnection(project.toFile(), shop)));
            f.press("settleRemovals", other(), false);
            DbWindowFixture.laneIdle();
            assertThat(f.window.pending.removalsPending).hasSize(1);
            assertThat(Passwords.read(project.toFile(), shop) != null).as("the password is still there").isTrue();
        } finally {
            Passwords.delete(project.toFile(), shop.id());
        }
    }

    @Test
    @DisplayName("a run is kept in this person's own file, and the runs of a project that is read replace the last one's")
    void historyBelongsToItsProject() throws Exception {
        f.onEdt(() -> {
            f.window.runHistory.ran("SELECT 1;", "SQLite", project.toFile(), List.of(), () -> { });
            return null;
        });
        f.saved();
        assertThat(DbWorkspaceIO.personalHistory(PersonalState.read(project.toFile(), DbWorkspaceIO.PERSONAL_STUDIO)))
                .extracting(DbWorkspaceIO.HistoryEntry::text).containsExactly("SELECT 1;");

        f.press("seed", List.of(new DbWorkspaceIO.HistoryEntry("SELECT 2;", "SQLite", 1L)));
        DefaultListModel<ConsoleHistory.Entry> shown = f.field("historyModel");
        assertThat(shown.size()).isEqualTo(1);
        assertThat(shown.get(0).text()).isEqualTo("SELECT 2;");
    }
}
