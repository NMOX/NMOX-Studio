package org.nmox.studio.ui.actions;

import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.io.File;
import javax.swing.JFileChooser;
import org.openide.awt.ActionID;
import org.openide.awt.ActionReference;
import org.openide.awt.ActionReferences;
import org.openide.awt.ActionRegistration;
import org.openide.util.NbBundle.Messages;
import org.openide.windows.TopComponent;
import org.openide.windows.WindowManager;

/**
 * File ▸ Open Folder… (⌥⌘O): the everyday "point the IDE at a
 * directory" gesture. The chooser starts in the ~/NMOX workspace (not
 * $HOME — see {@code startDirectory()}), and the pick aims the whole IDE
 * — rack, studios, workbench — through the {@code core.spi.ProjectAim}
 * facade, a soft Lookup seam so the action still works (minus the aim)
 * on a stripped platform or in plain tests. The chord is ⌥⌘O because
 * ⇧⌘O belongs to the platform's own Open Project action, which always
 * wins the Keymaps race (see WindowShortcutsTest).
 */
@ActionID(
        category = "File",
        id = "org.nmox.studio.ui.actions.OpenFolderAction"
)
@ActionRegistration(
        displayName = "#CTL_OpenFolderAction"
)
@ActionReferences({
    @ActionReference(path = "Menu/File", position = 60),
    // Cmd+Alt+O: ⇧⌘O belongs to the platform's Open Project (projectui),
    // which won every time and dropped the user into ~/NetBeansProjects —
    // a folder NMOX never creates. See WindowShortcutsTest.
    @ActionReference(path = "Shortcuts", name = "DA-O")
})
@Messages({
    "CTL_OpenFolderAction=Open Folder…",
    "OpenFolderAction_chooserTitle=Open Folder"
})
public final class OpenFolderAction implements ActionListener {

    @Override
    public void actionPerformed(ActionEvent e) {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle(Bundle.OpenFolderAction_chooserTitle());
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        chooser.setMultiSelectionEnabled(false);

        chooser.setCurrentDirectory(startDirectory());

        int result = chooser.showOpenDialog(null);

        if (result == JFileChooser.APPROVE_OPTION) {
            File selectedFolder = chooser.getSelectedFile();
            if (selectedFolder != null && selectedFolder.exists() && selectedFolder.isDirectory()) {
                openFolder(selectedFolder);
            }
        }
    }

    /**
     * Start where the user's projects actually live. $HOME is a wall of
     * Library/Desktop/Downloads noise (and on macOS the TCC-protected ones
     * prompt); the workspace is where New Project puts things.
     */
    private static File startDirectory() {
        File workspace = new File(System.getProperty("user.home"), "NMOX");
        return workspace.isDirectory()
                ? workspace : new File(System.getProperty("user.home"));
    }

    /** The window that holds the folder's file tree, and the home-base page beside it in the same strip. */
    static final String FILE_TREE = "ProjectStudioTopComponent";
    static final String WORKBENCH = "ProjectExplorerTopComponent";

    /** A window as this action needs one: opened, and brought to the front. */
    interface Window {

        void open();

        void front();
    }

    /** Finds a window by its id, or answers null. A seam: a test has no window system. */
    static java.util.function.Function<String, Window> windows = id -> {
        TopComponent tc = WindowManager.getDefault().findTopComponent(id);
        return tc == null ? null : new Window() {
            @Override
            public void open() {
                tc.open();
            }

            @Override
            public void front() {
                tc.requestActive();
            }
        };
    };

    /** Aims the IDE. A seam for the same reason. */
    static java.util.function.Consumer<File> aimer = folder -> {
        // Soft aim lookup (ledger 30): no provider (plain tests, stripped
        // platform) — the windows are still surfaced.
        org.nmox.studio.core.spi.ProjectAim aim =
                org.nmox.studio.core.spi.ProjectAim.find();
        if (aim != null) {
            aim.aim(folder);
        }
    };

    /**
     * Aim the IDE at {@code folder} and bring its files forward - the
     * one home for "open this directory", shared by the menu item and the
     * {@code --aim} command-line option ({@link AimOption}). EDT only.
     *
     * <p>What comes forward is Project Studio, the window with the file
     * tree. It used to be the Workbench, which shares the strip and shows
     * the project's name, its tooling and recent files but no tree: a
     * person who had just opened a folder looked at a page with none of
     * the folder's files on it, and the tree was one tab behind. The
     * Workbench is still opened, as before, and stays a tab away; it is
     * what comes forward only where there is no Project Studio.
     */
    static void openFolder(File folder) {
        // aim the whole IDE - rack, studio, workbench - at the folder
        aimer.accept(folder);
        Window workbench = windows.apply(WORKBENCH);
        if (workbench != null) {
            workbench.open();
        }
        Window tree = windows.apply(FILE_TREE);
        if (tree != null) {
            tree.open();
            tree.front();
        } else if (workbench != null) {
            workbench.front();
        }
    }
}
