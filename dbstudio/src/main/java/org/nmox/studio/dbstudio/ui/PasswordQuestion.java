package org.nmox.studio.dbstudio.ui;

import java.io.File;
import org.nmox.studio.core.util.PlainDialogs;
import org.nmox.studio.core.util.PlainText;
import org.nmox.studio.dbstudio.engine.Passwords;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.nmox.studio.dbstudio.model.DbEngine;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.util.Mutex;
import org.openide.util.NbBundle.Messages;

/**
 * The questions before a saved password is used. Which connection a password
 * is for, and which server it goes to, is said by a file that is meant to be
 * shared. So a password goes unasked only where it was typed: in this project
 * folder, for this server. Each question names the server; Enter is a no.
 */
@Messages({
    "PasswordQuestion_olderTitle=Use the saved password here?",
    // kept by a release through 3.24.7. {0} the connection's name, {1} its server
    "PasswordQuestion_older=An earlier version of NMOX Studio saved a password for this connection, but not which project it was for. Use it for “{0}” in this project? It is then sent to {1}.\n\nSay No if you do not know that server. To type a password instead, edit the connection.",
    "PasswordQuestion_elsewhereTitle=Send the saved password to another server?",
    // {0} the connection's name, {1} the server the password was typed for, {2} the one the file names now
    "PasswordQuestion_elsewhere=The saved password for “{0}” was typed for {1}. The project’s file now names {2}. Send the password there?\n\nSay No if you did not expect this change. To type a password instead, edit the connection."
})
final class PasswordQuestion {

    private PasswordQuestion() {
    }

    /** Worker: before the password of a connection is read to be used. Waits for the answer. */
    static void settle(File project, ConnectionSpec spec) {
        if (spec.engine() == DbEngine.SQLITE) {
            return; // a file: no password
        }
        DialogDisplayer dialogs = DialogDisplayer.getDefault();
        String name = named(spec.name());
        String here = " \u2014 " + named(project.getName()); // the window may show another one by now
        String server = Passwords.server(spec);
        Passwords.settle(project, spec,
                () -> yes(dialogs, Bundle.PasswordQuestion_olderTitle() + here,
                        Bundle.PasswordQuestion_older(name, server)),
                typedFor -> yes(dialogs, Bundle.PasswordQuestion_elsewhereTitle() + here,
                        Bundle.PasswordQuestion_elsewhere(name, typedFor, server)));
    }

    /**
     * A name from the shared file, as a name: short, in one line, with nothing unseen in it and
     * no quotation mark to end it with. One with a sentence and sixty line ends in it wrote its
     * own question, with a server's name that the password did not go to.
     */
    private static String named(String name) {
        return PlainText.oneLine(PlainText.visible(name).replaceAll("[\\p{Pi}\\p{Pf}\"\u201e]", "'"), 40);
    }

    private static boolean yes(DialogDisplayer dialogs, String title, String question) {
        return Mutex.EVENT.readAccess((Mutex.Action<Boolean>) () -> dialogs.notify(new NotifyDescriptor(
                PlainDialogs.plain(question, Bundle.DbStudioTopComponent_messageA11y()),
                title, NotifyDescriptor.YES_NO_OPTION, NotifyDescriptor.QUESTION_MESSAGE,
                null, NotifyDescriptor.NO_OPTION)) == NotifyDescriptor.YES_OPTION);
    }
}
