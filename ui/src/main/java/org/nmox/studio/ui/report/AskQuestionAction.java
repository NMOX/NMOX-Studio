package org.nmox.studio.ui.report;

import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.net.URI;
import java.util.function.Predicate;
import org.openide.awt.ActionID;
import org.openide.awt.ActionReference;
import org.openide.awt.ActionRegistration;
import org.openide.awt.StatusDisplayer;
import org.openide.util.NbBundle.Messages;

/**
 * Help ▸ Ask a Question… — the door for everything that is not a defect.
 *
 * <p>Until 3.14.0 the only way to say anything to the people who make this
 * was Report a Problem, which opens a bug report. Somebody who wanted to
 * know whether a thing was possible either filed a bug that was not one or,
 * far more often, said nothing: the first hundred people to try a product
 * mostly leave without a word, and the questions they did not ask are the
 * ones the next release needed. This opens the project's questions page in
 * the system browser, where an answer stays findable by the next person.
 *
 * <p>NMOX Studio sends nothing: the address carries a category and no
 * detail of this machine, and what is written there is written by the
 * person, on GitHub, under their own account. When no browser can be
 * opened the status line gives the address instead: never a dead click.
 */
@ActionID(category = "Help", id = "org.nmox.studio.ui.report.AskQuestionAction")
@ActionRegistration(displayName = "#CTL_AskQuestionAction", lazy = true)
@ActionReference(path = "Menu/Help", position = 228)
@Messages({
    "CTL_AskQuestionAction=Ask a Question…",
    "AskQuestionAction_opened=Opened the questions page in your browser. Nothing was sent from here.",
    "AskQuestionAction_noBrowser=No browser could be opened. Ask at {0}"
})
public final class AskQuestionAction implements ActionListener {

    /** Where questions go: the Q&amp;A category's own form, which asks what an answer needs. */
    static final String QUESTIONS = "https://github.com/NMOX/NMOX-Studio/discussions/new?category=q-a";

    /** The system browser; a test stands in for it. True when the page was handed over. */
    static volatile Predicate<URI> browser = AskQuestionAction::browse;

    @Override
    public void actionPerformed(ActionEvent e) {
        StatusDisplayer.getDefault().setStatusText(org.nmox.studio.core.util.PlainStatus.text(ask()));
    }

    /** Opens the page and returns the line the status bar shows. */
    static String ask() {
        boolean opened;
        try {
            opened = browser.test(URI.create(QUESTIONS));
        } catch (RuntimeException refused) {
            opened = false;
        }
        return opened ? Bundle.AskQuestionAction_opened() : Bundle.AskQuestionAction_noBrowser(QUESTIONS);
    }

    private static boolean browse(URI page) {
        try {
            java.awt.Desktop.getDesktop().browse(page);
            return true;
        } catch (Exception | LinkageError noBrowser) {
            return false; // headless, no handler, or a desktop that refuses
        }
    }
}
