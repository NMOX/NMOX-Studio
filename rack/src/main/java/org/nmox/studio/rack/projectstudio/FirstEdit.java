package org.nmox.studio.rack.projectstudio;

import java.io.File;
import java.io.IOException;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.swing.UIManager;
import org.nmox.studio.core.util.PlainText;
import org.openide.awt.NotificationDisplayer;
import org.openide.cookies.OpenCookie;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.loaders.DataObject;
import org.openide.util.NbBundle;

/**
 * What comes after a project was made (3.24.29): the file to change is open,
 * and one line says how to see it run. Until then the wizard ended in a window
 * of settings, with no file open and no word about what to press. Which file it
 * is, {@link ExperimentGuide} knows for every template, and
 * {@code ExperimentGuideParityTest} holds each against what is written.
 */
@NbBundle.Messages({
    "FirstEdit_title={0} was created",
    "FirstEdit_next=Press ▶ (F6) to run it. Then change something in {0} and save."
})
final class FirstEdit {

    private FirstEdit() {
    }

    /** The file a person changes first, or null where nobody knows it: in a template of their own. */
    static File of(Object template, File dir) {
        if (!(template instanceof ProjectTemplates ours)) {
            return null;
        }
        File file = new File(dir, ExperimentGuide.editFile(ours, dir.getName()));
        return file.isFile() ? file : null;
    }

    /** On the event thread. Whether it is open. */
    static boolean open(File file) {
        try {
            FileObject found = FileUtil.toFileObject(FileUtil.normalizeFile(file));
            OpenCookie opens = found == null ? null : DataObject.find(found).getLookup().lookup(OpenCookie.class);
            if (opens != null) {
                opens.open();
                return true;
            }
        } catch (IOException gone) {
            Logger.getLogger(FirstEdit.class.getName()).log(Level.INFO, "could not open " + file, gone);
        }
        return false;
    }

    /** Says what to do next. Once its packages are there, where it has any: Run refuses before. */
    static void say(File file, File dir) {
        String name = dir.toPath().relativize(file.toPath()).toString();
        NotificationDisplayer.getDefault().notify(
                PlainText.plain(Bundle.FirstEdit_title(dir.getName())),
                UIManager.getIcon("OptionPane.informationIcon"),
                PlainText.plain(org.nmox.studio.core.util.Chords.forThisOs(Bundle.FirstEdit_next(name))), null,
                NotificationDisplayer.Priority.NORMAL);
    }
}
