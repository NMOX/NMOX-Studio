package org.nmox.studio.dbstudio.ui;

import java.awt.Component;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import javax.swing.JComboBox;
import javax.swing.JList;
import javax.swing.JTextField;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.dbstudio.engine.Passwords;
import org.nmox.studio.dbstudio.io.DbWorkspaceIO;
import org.nmox.studio.dbstudio.io.EnvConnections;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.nmox.studio.dbstudio.model.DbEngine;
import org.openide.NotifyDescriptor;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A dialog runs the event thread, so the window can be bound to another
 * project while a question is open; and a balloon outlives a project change.
 * The answer belongs to the project it was asked for. The next project keeps
 * its connections, its saved queries and its passwords; a connection that was
 * confirmed is held for its own project and written when that one is read.
 */
class ReaimUnderDialogTest {

    private static final ConnectionSpec SHOP = new ConnectionSpec("shared", "shop", DbEngine.POSTGRES,
            "db.example", 5432, "shop", "analyst", "", false);
    private static final char[] KEPT = "kept".toCharArray();

    @TempDir
    Path project;
    @TempDir
    Path theirs;
    @TempDir
    Path personal;
    private DbWindowFixture f;

    @BeforeEach
    void setUp() throws Exception {
        f = new DbWindowFixture(project, personal);
        Passwords.save(project.toFile(), SHOP.id(), KEPT.clone());
        Passwords.save(theirs.toFile(), SHOP.id(), KEPT.clone());
    }

    @AfterEach
    void restore() throws Exception {
        Passwords.delete(project.toFile(), SHOP.id());
        Passwords.delete(theirs.toFile(), SHOP.id());
        f.close();
    }

    /** EDT: the window is bound to {@code dir}, as the end of a re-aim does it. */
    private void bind(Path dir) {
        try {
            f.apply(dir.toFile());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private String theirsHolds(ConnectionSpec... specs) throws Exception {
        Files.writeString(theirs.resolve(DbWorkspaceIO.FILENAME), DbWorkspaceIO.toJson(new DbWorkspaceIO.Workspace(
                List.of(specs), List.of(), List.of(new DbWorkspaceIO.SavedQuery("report", "SELECT 9;", "")))));
        return theirsNow();
    }

    private String theirsNow() throws Exception {
        f.saved(); // whatever was queued has been written
        Path file = theirs.resolve(DbWorkspaceIO.FILENAME);
        return Files.exists(file) ? Files.readString(file) : "";
    }

    private void refusedInWords() throws Exception {
        assertThat(f.status()).contains("Nothing was changed").contains("another project");
    }

    @Test
    @DisplayName("Remove Connection: the next project keeps its connection of the same id, and the password stays")
    void remove() throws Exception {
        String held = theirsHolds(SHOP);
        f.add(SHOP);
        f.answers.add(d -> {
            bind(theirs);
            return NotifyDescriptor.OK_OPTION;
        });
        f.press("removeSelected");
        refusedInWords();
        assertThat(theirsNow()).isEqualTo(held);
        assertThat(f.window.specs).containsExactly(SHOP);
        DbWindowFixture.laneIdle();
        for (Path dir : List.of(project, theirs)) {
            assertThat(Arrays.equals(Passwords.read(dir.toFile(), SHOP.id()), KEPT)).as("the password stays").isTrue();
        }
    }

    @Test
    @DisplayName("Add Connection: it is not the next project's; it is written into its own project's file and said")
    void add() throws Exception {
        String held = theirsHolds(SHOP);
        f.answers.add(d -> {
            Component form = (Component) d.getMessage();
            DbWindowFixture.find(form, JComboBox.class).setSelectedItem(DbEngine.SQLITE);
            DbWindowFixture.find(form, JTextField.class, t -> "Connection name".equals(
                    t.getAccessibleContext().getAccessibleName())).setText("ours");
            DbWindowFixture.find(form, JTextField.class, t -> "Database file path".equals(
                    t.getAccessibleContext().getAccessibleName())).setText("ours.db");
            bind(theirs);
            return NotifyDescriptor.OK_OPTION;
        });
        f.press("addConnection");
        assertThat(theirsNow()).isEqualTo(held);
        assertThat(f.status()).contains("ours was saved in " + project.getFileName());
        assertThat(f.window.specs).containsExactly(SHOP);
        assertThat(Files.readString(project.resolve(DbWorkspaceIO.FILENAME))).contains("\"ours\"");

        f.onEdt(() -> {
            bind(project);
            return null;
        });
        assertThat(f.saved()).contains("\"ours\"");
        assertThat(f.window.specs).extracting(ConnectionSpec::name).containsExactly("ours");
        assertThat(theirsNow()).isEqualTo(held);
    }

    @Test
    @DisplayName("a connection whose own file cannot be read is held for it alone, and said once")
    void heldWhenItsFileCannotBeRead() throws Exception {
        String held = theirsHolds();
        Files.writeString(project.resolve(DbWorkspaceIO.FILENAME), "<<<<<<< ours\n{}\n=======\n{}\n>>>>>>> theirs\n");
        f.press("holdUntilSaved", SHOP); // the same id in a second worktree
        f.onEdt(() -> {
            bind(theirs);
            f.window.pending.holdForTheOneThatWasLeft(theirs.toFile(), SHOP);
            assertThat(f.window.pending.heldConnections).as("one id, two projects: both are held").hasSize(2);
            f.window.pending.holdForTheOneThatWasLeft(project.toFile(), SHOP);
            return null;
        });
        f.saved();
        // the project change had already said that this one waits; what came last is the other's save
        assertThat(f.status()).contains("was saved in " + theirs.getFileName());
        assertThat(f.window.pending.heldConnections).extracting(PendingConnections.HeldConnection::dir)
                .as("the other project's was written, this one's waits").containsExactly(project.toFile());
        assertThat(Files.readString(project.resolve(DbWorkspaceIO.FILENAME))).startsWith("<<<<<<<");
        f.onEdt(() -> {
            bind(theirs);
            return null;
        });
        assertThat(f.balloons).as("said once").filteredOn(b -> b.contains("shop is not saved")).hasSize(1);
        assertThat(theirsNow()).isNotEqualTo(held).contains("\"shop\"");

        Files.writeString(project.resolve(DbWorkspaceIO.FILENAME), DbWorkspaceIO.toJson(List.of()));
        f.onEdt(() -> {
            bind(project);
            return null;
        });
        assertThat(f.saved()).contains("\"shop\"");
        assertThat(f.window.pending.heldConnections).isEmpty();
    }

    @Test
    @DisplayName("saved queries: a name, a rename and a delete that were asked for the project that was left change nothing")
    void savedQueries() throws Exception {
        String held = theirsHolds();
        for (String button : List.of("Rename", "Delete")) {
            f.onEdt(() -> {
                bind(project);
                return null;
            });
            f.set("savedQueries", new java.util.ArrayList<>(List.of(new DbWorkspaceIO.SavedQuery("report", "SELECT 1;", ""))));
            f.answers.add(manage -> {
                Component panel = (Component) manage.getMessage();
                DbWindowFixture.find(panel, JList.class).setSelectedIndex(0);
                DbWindowFixture.button(panel, button).doClick(0);
                return NotifyDescriptor.CLOSED_OPTION;
            });
            f.answers.add(asked -> {
                if (asked instanceof NotifyDescriptor.InputLine line) {
                    line.setInputText("renamed");
                }
                bind(theirs);
                return asked instanceof NotifyDescriptor.InputLine ? NotifyDescriptor.OK_OPTION : NotifyDescriptor.YES_OPTION;
            });
            f.press("manageSavedQueries");
            refusedInWords();
            assertThat(theirsNow()).as(button).isEqualTo(held);
        }

        f.onEdt(() -> {
            bind(project);
            f.window.console.setText("SELECT 2;");
            return null;
        });
        f.answers.add(asked -> {
            ((NotifyDescriptor.InputLine) asked).setInputText("report");
            bind(theirs);
            return NotifyDescriptor.OK_OPTION;
        });
        f.press("saveCurrentQuery");
        refusedInWords();
        assertThat(theirsNow()).isEqualTo(held);
    }

    @Test
    @DisplayName("the .env offer of the project that was left adds nothing to the next one, and is made again in its own")
    void envOffer() throws Exception {
        String held = theirsHolds(SHOP);
        Files.writeString(project.resolve(".env"), "DATABASE_URL=postgres://shop@db.example:5433/ours\n");
        f.<java.util.Set<String>>field("envOfferedProjects").add(project.toFile().getAbsolutePath());
        f.press("maybeOfferEnv", EnvConnections.fromEnv(Files.readString(project.resolve(".env"))).orElseThrow());
        f.onEdt(() -> {
            bind(theirs);
            f.clicks.get(0).actionPerformed(null);
            return null;
        });
        assertThat(f.asked).as("no dialog").isEmpty();
        refusedInWords();
        assertThat(theirsNow()).isEqualTo(held);
        assertThat(f.<java.util.Set<String>>field("envOfferedProjects")).as("it can be offered again in its own")
                .doesNotContain(project.toFile().getAbsolutePath());

        // read for one project, answered after the next one came in: no balloon
        f.onEdt(() -> {
            bind(project);
            return null;
        });
        DbWindowFixture.laneIdle();
        f.<java.util.Set<String>>field("envOfferedProjects").clear();
        ConnectionOffers offers = f.field("offers");
        f.onEdt(() -> {
            offers.offerFromEnv();
            DbWindowFixture.laneIdle(); // it is read; what follows is queued behind this
            bind(theirs);
            return null;
        });
        f.saved();
        assertThat(f.<java.util.Set<String>>field("envOfferedProjects")).as("its turn is not used up")
                .doesNotContain(project.toFile().getAbsolutePath());
    }
}
