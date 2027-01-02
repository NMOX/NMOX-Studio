package org.nmox.studio.core.util;

import java.awt.event.ActionEvent;
import javax.swing.Action;
import javax.swing.JButton;
import org.openide.awt.Actions;

/**
 * The next step of a window that has no project to show: File ▸ Open
 * Folder…, by the action's own name. Until 3.24.29 those windows said
 * "aim a project", a word of this house, and left the person to find out
 * where. The action belongs to another module, so it is asked for by its id
 * and a platform without it has no button.
 */
public final class OpenFolderButton {

    static final String CATEGORY = "File";
    static final String ID = "org.nmox.studio.ui.actions.OpenFolderAction";

    private OpenFolderButton() {
    }

    /** A button that opens a folder; not visible until the window says that it has no project. */
    public static JButton hidden() {
        return of(Actions.forID(CATEGORY, ID));
    }

    static JButton of(Action open) {
        JButton button = new JButton();
        button.setVisible(false);
        if (open != null) {
            button.setText(PlainText.plain(Actions.cutAmpersand(String.valueOf(open.getValue(Action.NAME)))));
            button.addActionListener(e -> open.actionPerformed(
                    new ActionEvent(button, ActionEvent.ACTION_PERFORMED, "open")));
        } else {
            button.getAccessibleContext().setAccessibleName(ID); // never shown, and still no button without a name
        }
        return button;
    }

    /** Shows the button exactly while there is no project; one without an action stays away. */
    public static void show(JButton button, boolean noProject) {
        button.setVisible(noProject && !button.getText().isEmpty());
    }
}
