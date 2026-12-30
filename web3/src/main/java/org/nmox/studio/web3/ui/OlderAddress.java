package org.nmox.studio.web3.ui;

import java.io.File;
import org.nmox.studio.core.util.PlainDialogs;
import org.nmox.studio.web3.io.RpcSecrets;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.util.Mutex;
import org.openide.util.NbBundle.Messages;

/**
 * The question before a secret network address that a release through 3.24.7
 * kept is used in a project. It was kept under the network's name alone, so
 * it may be the address of another project's network of the same name. The
 * address is the secret, so the question cannot show it. Enter is a no.
 */
@Messages({
    "OlderAddress_title=Use the saved address here?",
    // {0} the network's name
    "OlderAddress_question=An earlier version of NMOX Studio saved a secret address for a network named “{0}” without recording which project it was for. Use it in this project? Transactions you send on “{0}” then go to that address.\n\nIf you say No, remove the network and add it again with this project’s address."
})
final class OlderAddress {

    private OlderAddress() {
    }

    /** Worker: before the secret address of a network is read to be used. Waits for the answer. */
    static void settle(File project, String network) {
        DialogDisplayer dialogs = DialogDisplayer.getDefault();
        RpcSecrets.settleOlder(project, network, () -> Mutex.EVENT.readAccess((Mutex.Action<Boolean>) () ->
                dialogs.notify(new NotifyDescriptor(
                        PlainDialogs.plain(Bundle.OlderAddress_question(network), "Message"),
                        Bundle.OlderAddress_title(), NotifyDescriptor.YES_NO_OPTION, NotifyDescriptor.QUESTION_MESSAGE,
                        null, NotifyDescriptor.NO_OPTION)) == NotifyDescriptor.YES_OPTION));
    }
}
