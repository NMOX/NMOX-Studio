package org.nmox.studio.apiclient.ui;

import java.awt.Dialog;
import java.io.File;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.api.ApiSecrets;
import org.nmox.studio.apiclient.api.SavedTokens;
import org.nmox.studio.apiclient.api.WorkspaceIO;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;
import org.nmox.studio.apiclient.model.SendHistory;
import org.nmox.studio.core.util.PersonalState;
import org.openide.DialogDescriptor;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.util.Lookup;
import org.openide.util.lookup.Lookups;
import org.openide.util.lookup.ProxyLookup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.file;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.workspace;

/**
 * A dialog runs the event thread, so the window can be given another
 * project's workspace, or the same file read again, while the dialog is
 * open. The answer was for what was shown: nothing of the other workspace is
 * changed, no token is forgotten for a request that stays, and it is said.
 */
class ReloadUnderDialogTest {

    @TempDir Path personal;
    @TempDir File dir;
    @TempDir File another;
    private SecretWindowFixture fx;
    private ApiClientTopComponent window;
    private String theirs;

    @BeforeEach
    void open() throws Exception {
        fx = new SecretWindowFixture(personal);
        fx.workspaceOnDisk(dir, "/pets");
        fx.workspaceOnDisk(another, "/pets");
        window = fx.loaded(dir);
        theirs = Files.readString(file(another), StandardCharsets.UTF_8);
    }

    @AfterEach
    void close() {
        fx.close();
    }

    private static void on(Object target, String method) {
        try {
            Method m = target.getClass().getDeclaredMethod(method);
            m.setAccessible(true);
            m.invoke(target);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** EDT: what a re-aim ends in. */
    private void show(File project) {
        try {
            // as a re-aim does it: without this the window goes on writing into the first folder,
            // and "the other project's file is unchanged" could not fail (the review of D6)
            java.lang.reflect.Field f = ApiClientTopComponent.class.getDeclaredField("rebind");
            f.setAccessible(true);
            var rebind = (org.nmox.studio.apiclient.api.ProjectRebind) f.get(window);
            assertThat(rebind.shouldLoad(project)).isTrue();
            assertThat(rebind.shouldApply(project, project)).isTrue();
            assertThat(window.boundDir()).isEqualTo(project);
            Object loaded = WorkspaceFile.readWorkspace(project);
            for (Method m : ApiClientTopComponent.class.getDeclaredMethods()) {
                if (m.getName().equals("applyWorkspace")) {
                    m.setAccessible(true);
                    m.invoke(window, loaded, project);
                }
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The gesture; its dialog is answered after the other project came in under it. */
    private void answered(Object part, String gesture, Object answer) throws Exception {
        int[] asked = new int[1];
        DialogDisplayer person = new DialogDisplayer() {
            @Override
            public Object notify(NotifyDescriptor descriptor) {
                asked[0]++;
                if (descriptor instanceof NotifyDescriptor.InputLine line) {
                    line.setInputText("Named in the dialog");
                }
                show(another);
                return answer;
            }

            @Override
            public Dialog createDialog(DialogDescriptor descriptor) {
                throw new AssertionError("not expected");
            }
        };
        String[] said = new String[1];
        if (!dir.equals(window.boundDir())) { // the gesture before this one ended in the other project
            SwingUtilities.invokeAndWait(() -> {
                show(dir);
                window.tree.setSelectionRow(0);
            });
        }
        SwingUtilities.invokeAndWait(() -> Lookups.executeWith(
                new ProxyLookup(Lookups.singleton(person), Lookup.getDefault()), () -> {
                    on(part, gesture);
                    said[0] = window.statusLabel.getText();
                }));
        fx.settle(window);
        assertThat(asked[0]).isEqualTo(1);
        assertThat(said[0]).contains("Nothing was changed");
        assertThat(Files.readString(file(another), StandardCharsets.UTF_8)).as("the other project's file").isEqualTo(theirs);
    }

    /** Raises "changed on disk" over an edit that waits to be saved, and gives back its click. */
    private java.awt.event.ActionListener changedOnDisk(java.util.List<String> balloons) throws Exception {
        java.awt.event.ActionListener[] click = new java.awt.event.ActionListener[1];
        org.openide.awt.NotificationDisplayer notes = new org.openide.awt.NotificationDisplayer() {
            @Override
            public org.openide.awt.Notification notify(String title, javax.swing.Icon icon, String detail,
                    java.awt.event.ActionListener action, Priority priority) {
                balloons.add(title);
                click[0] = action;
                return new org.openide.awt.Notification() {
                    @Override
                    public void clear() {
                    }
                };
            }

            @Override
            public org.openide.awt.Notification notify(String title, javax.swing.Icon icon,
                    javax.swing.JComponent balloon, javax.swing.JComponent popup, Priority priority) {
                throw new UnsupportedOperationException();
            }
        };
        Files.writeString(file(dir), Files.readString(file(dir)) + "\n");
        long mtime = file(dir).toFile().lastModified();
        long size = Files.size(file(dir));
        SwingUtilities.invokeAndWait(() -> Lookups.executeWith(
                new ProxyLookup(Lookups.singleton(notes), Lookup.getDefault()), () -> {
                    on(window, "touch");
                    try {
                        Method m = ApiClientTopComponent.class.getDeclaredMethod("onForeignWorkspaceEdit", long.class, long.class);
                        m.setAccessible(true);
                        m.invoke(window, mtime, size);
                    } catch (ReflectiveOperationException e) {
                        throw new IllegalStateException(e);
                    }
                }));
        assertThat(click[0]).as("the fixture: a balloon with a click").isNotNull();
        return click[0];
    }

    private boolean aSaveWaits() {
        try {
            java.lang.reflect.Field f = ApiClientTopComponent.class.getDeclaredField("saveDebounce");
            f.setAccessible(true);
            return ((javax.swing.Timer) f.get(window)).isRunning();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    @DisplayName("\u201cchanged on disk \u2014 Reload?\u201d, clicked after another project was opened, keeps what was just typed there")
    void aReloadForTheProjectThatWasLeft() throws Exception {
        java.awt.event.ActionListener reload = changedOnDisk(new java.util.ArrayList<>());
        SwingUtilities.invokeAndWait(() -> {
            show(another);
            Workspace typedInto = window.workspace;
            typedInto.collections.get(0).name = "Just typed";
            on(window, "touch");
            reload.actionPerformed(null);

            assertThat(window.workspace).isSameAs(typedInto);
            assertThat(aSaveWaits()).as("the save of what was typed still comes").isTrue();
            assertThat(window.statusLabel.getText()).isEqualTo(Bundle.ApiClientTopComponent_reloadLeft());
        });
    }

    @Test
    @DisplayName("the control: clicked over the workspace it was raised for, it reads the file")
    void aReloadOfWhatIsShown() throws Exception {
        java.awt.event.ActionListener reload = changedOnDisk(new java.util.ArrayList<>());
        SwingUtilities.invokeAndWait(() -> {
            Workspace before = window.workspace;
            reload.actionPerformed(null);
            assertThat(window.workspace).isNotSameAs(before);
        });
    }

    @Test
    @DisplayName("Clear History: the history of the project that came in stays")
    void clearHistory() throws Exception {
        Workspace sent = new Workspace();
        sent.history.add(SendHistory.of(1, new Request(), 200, 5));
        PersonalState.write(another, WorkspaceIO.PERSONAL_STUDIO, WorkspaceIO.personalJson(sent));
        SwingUtilities.invokeAndWait(() -> window.workspace.history.add(SendHistory.of(1, new Request(), 200, 5)));
        answered(window.historyPane, "clearHistory", NotifyDescriptor.YES_OPTION);
        assertThat(workspace(window).history).hasSize(1);
    }

    @Test
    @DisplayName("Delete a collection: it is still in its file, so its requests keep their tokens")
    void deleteCollection() throws Exception {
        Request request = workspace(window).collections.get(0).requests.get(0);
        SavedTokens.store(dir, request.id, SecretWindowFixture.MARKER, fx.host());
        SwingUtilities.invokeAndWait(() -> {
            window.tree.setSelectionRow(0);
        });
        answered(window.collections, "deleteSelected", NotifyDescriptor.YES_OPTION);
        assertThat(SecretWindowFixture.MARKER.equals(ApiSecrets.readToken(dir, request.id))).as("the token is kept").isTrue();
    }

    @Test
    @DisplayName("Rename, New Environment, Rename and Delete Environment: each is refused in words")
    void names() throws Exception {
        SwingUtilities.invokeAndWait(() -> window.tree.setSelectionRow(0));
        answered(window.collections, "renameSelected", NotifyDescriptor.OK_OPTION);
        answered(window.envs, "newEnvironment", NotifyDescriptor.OK_OPTION);
        answered(window.envs, "renameEnvironment", NotifyDescriptor.OK_OPTION);
        answered(window.envs, "deleteEnvironment", NotifyDescriptor.YES_OPTION);
        Workspace shown = workspace(window);
        assertThat(shown.environments).hasSize(1);
        assertThat(shown.environments.get(0).name).isEqualTo("Local");
    }

    @Test
    @DisplayName("an import asks for its file or its curl command, and then whether this is still the workspace it was asked for")
    void imports() throws Exception {
        String source = Files.readString(Path.of("src/main/java/org/nmox/studio/apiclient/ui/ImportExport.java"),
                StandardCharsets.UTF_8).replace("\r\n", "\n");
        Matcher chooser = Pattern.compile("\\.showOpenDialog\\(\\);\n([^\n]*)\n").matcher(source);
        List<String> after = chooser.results().map(r -> r.group(1).strip()).toList();
        assertThat(source.split("stillIn\\(from, ", -1)).as("and once more when the file has been read: the one reader of all six").hasSize(2);
        assertThat(source.split("choose\\(Bundle", -1)).as("the six kinds, through the one chooser").hasSize(7);
        assertThat(after).containsExactly("if (file == null || window.envs.reloadedSince(opened)) {");
        assertThat(source.replaceAll("\\s+", " "))
                .contains("DialogDescriptor.OK_OPTION || window.envs.reloadedSince(opened)");
    }

    @Test
    @DisplayName("the file changes a second time while the balloon is up: the unsaved edits it promised to keep are not dropped in silence")
    void aSecondChange() throws Exception {
        SwingUtilities.invokeAndWait(() -> window.workspace.collections.get(0).name = "Typed and not saved");
        java.util.List<String> balloons = new java.util.ArrayList<>();
        changedOnDisk(balloons);
        SwingUtilities.invokeAndWait(() ->
                assertThat(window.workspace.collections.get(0).name).isEqualTo("Typed and not saved"));
        Files.writeString(file(dir), Files.readString(file(dir)) + "\n");
        long mtime = file(dir).toFile().lastModified();
        long size = Files.size(file(dir));
        SwingUtilities.invokeAndWait(() -> {
            try {
                Method m = ApiClientTopComponent.class.getDeclaredMethod("onForeignWorkspaceEdit", long.class, long.class);
                m.setAccessible(true);
                m.invoke(window, mtime, size);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
            assertThat(window.workspace.collections.get(0).name).isEqualTo("Typed and not saved");
        });
    }
}
