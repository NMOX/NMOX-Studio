package org.nmox.studio.dbstudio.ui;

import java.io.File;
import org.nmox.studio.core.util.PlainDialogs;
import org.nmox.studio.dbstudio.engine.Passwords;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.nmox.studio.dbstudio.model.DbEngine;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.util.Mutex;
import org.openide.util.NbBundle.Messages;

/**
 * The question before a password that a release through 3.24.7 kept is used in
 * a project. It was kept under the connection's id alone, and the id is in a
 * file that is meant to be shared: a copied repository can carry the id and
 * name another server. So the question names the server, and Enter is a no.
 */
@Messages({
    "OlderPassword_title=Use the saved password here?",
    // {0} the connection's name, {1} its server, with the user before an @
    "OlderPassword_question=An earlier version of NMOX Studio saved a password for this connection without recording which project it was for. Use it for “{0}” in this project? It is then sent to {1}.\n\nSay No if you do not know that server. You can type a password under Edit Connection."
})
final class OlderPassword {

    private OlderPassword() {
    }

    /** Worker: before the password of a connection is read to be used. Waits for the answer. */
    static void settle(File project, ConnectionSpec spec) {
        if (spec.engine() == DbEngine.SQLITE) {
            return; // a file: no password
        }
        DialogDisplayer dialogs = DialogDisplayer.getDefault();
        Passwords.settleOlder(project, spec.id(), () -> Mutex.EVENT.readAccess((Mutex.Action<Boolean>) () ->
                dialogs.notify(new NotifyDescriptor(
                        PlainDialogs.plain(Bundle.OlderPassword_question(spec.name(), server(spec)),
                                Bundle.DbStudioTopComponent_messageA11y()),
                        Bundle.OlderPassword_title(), NotifyDescriptor.YES_NO_OPTION, NotifyDescriptor.QUESTION_MESSAGE,
                        null, NotifyDescriptor.NO_OPTION)) == NotifyDescriptor.YES_OPTION));
    }

    static String server(ConnectionSpec spec) {
        int port = spec.port() > 0 ? spec.port() : spec.engine().defaultPort();
        String user = spec.user() == null || spec.user().isBlank() ? "" : spec.user() + "@";
        return user + spec.host() + ":" + port;
    }
}
