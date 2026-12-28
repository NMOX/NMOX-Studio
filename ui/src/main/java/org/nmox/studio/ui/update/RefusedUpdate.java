package org.nmox.studio.ui.update;

import java.awt.GraphicsEnvironment;
import org.nmox.studio.core.util.PlainDialogs;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.util.NbBundle.Messages;

/** Says that an update was turned away. The platform's own words for it are those of a broken network. */
@Messages({
    "RefusedUpdate_title=An update was refused",
    "# {0} - the module's code name",
    "RefusedUpdate_body={0} was not installed: it is not the file the NMOX Studio release published.",
    "RefusedUpdate_next=The installer will now report a networking problem; the network is fine."
})
final class RefusedUpdate {

    private RefusedUpdate() {
    }

    static String sentence(String codeName) {
        return Bundle.RefusedUpdate_body(codeName);
    }

    /**
     * Waits for the answer: the platform's window about a network that is
     * well comes as soon as the download has failed, and would hide this one.
     * Called where the download runs, never on the event thread.
     */
    static void tell(String codeName) {
        if (GraphicsEnvironment.isHeadless()) {
            return; // the log has it
        }
        NotifyDescriptor said = new NotifyDescriptor.Message(PlainDialogs.plain(
                sentence(codeName) + "\n\n" + Bundle.RefusedUpdate_next(), Bundle.RefusedUpdate_title()),
                NotifyDescriptor.WARNING_MESSAGE);
        said.setTitle(Bundle.RefusedUpdate_title());
        DialogDisplayer.getDefault().notify(said);
    }
}
