package org.nmox.studio.tools.npm;

import java.awt.BorderLayout;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JComboBox;
import javax.swing.JPanel;
import org.netbeans.spi.project.ActionProvider;
import org.nmox.studio.core.util.PlainDialogs;
import org.nmox.studio.core.util.PlainText;
import org.nmox.studio.rack.devices.ProjectInspector.ProjectKind;
import org.nmox.studio.rack.devices.Workspaces;
import org.nmox.studio.tools.npm.WebProjectActionProvider.Start;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.util.NbBundle;

/**
 * Run in a repository of many packages whose own {@code package.json} starts
 * nothing. It said that there is no script, which is true of the folder and
 * of no help: the applications are one or two folders down. So Run looks
 * there, starts the one that can be started, and asks when there are more.
 */
final class WhichPackage {

    /** More packages than a list is read for, and an end all the same. */
    private static final int MOST = 500;

    private WhichPackage() {
    }

    /** What each package would start, in the order the repository names them. Reads every manifest: on a lane. */
    static List<Start> runnable(File root) {
        List<Start> found = new ArrayList<>();
        for (File at : Workspaces.packages(root, MOST).values()) {
            List<String> command = WebProjectCommands.commandFor(at, ProjectKind.NODE, ActionProvider.COMMAND_RUN);
            if (command != null) {
                found.add(new Start(at, command));
            }
        }
        return found;
    }

    /** The folder of each as a person reads it in the repository. */
    static String[] names(File root, List<Start> packages) {
        return packages.stream().map(start -> PlainText.plain(
                root.toPath().relativize(start.at().toPath()).toString().replace('\\', '/'))).toArray(String[]::new);
    }

    /** EDT. The only one without a question; null when the person wants none of them. */
    static Start ask(File root, List<Start> packages) {
        if (packages.size() == 1) {
            return packages.get(0);
        }
        String question = NbBundle.getMessage(WhichPackage.class, "WhichPackage_question");
        JComboBox<String> box = new JComboBox<>(names(root, packages));
        box.getAccessibleContext().setAccessibleName(question);
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.add(PlainDialogs.plain(question, question), BorderLayout.PAGE_START);
        panel.add(box, BorderLayout.PAGE_END);
        NotifyDescriptor descriptor = new NotifyDescriptor(panel,
                NbBundle.getMessage(WhichPackage.class, "WhichPackage_title"),
                NotifyDescriptor.OK_CANCEL_OPTION, NotifyDescriptor.QUESTION_MESSAGE, null,
                NotifyDescriptor.OK_OPTION);
        return NotifyDescriptor.OK_OPTION.equals(DialogDisplayer.getDefault().notify(descriptor))
                ? packages.get(box.getSelectedIndex()) : null;
    }
}
