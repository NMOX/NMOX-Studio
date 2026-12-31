package org.nmox.studio.rack.devices;

import java.awt.Color;
import java.io.File;
import java.util.List;
import org.nmox.studio.core.util.AskedIn;
import org.nmox.studio.core.util.PlainText;
import org.nmox.studio.rack.ui.controls.LcdDisplay;
import org.nmox.studio.rack.ui.controls.Led;
import org.nmox.studio.rack.ui.controls.RackButton;
import org.nmox.studio.rack.ui.controls.RackStyle;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;

/**
 * TIMELINE Git Sequencer: source-control transport. The branch LCD and
 * DIRTY LED refresh after every operation; COMMIT prompts for a message
 * then stages everything and commits.
 */
public class GitDevice extends CommandDevice {

    private final LcdDisplay branchLcd;
    private final Led dirtyLed;

    public GitDevice() {
        super("git", "TIMELINE", "GIT SEQUENCER", new Color(222, 78, 54), 2);

        branchLcd = place(new LcdDisplay(130, 1), 44, 46);
        branchLcd.getAccessibleContext().setAccessibleName("branch");
        branchLcd.setText("…");
        dirtyLed = place(new Led("DIRTY", RackStyle.MUTATE), 182, 52);

        RackButton status = place(new RackButton("STATUS", RackStyle.QUERY), 222, 52);
        RackButton pull = place(new RackButton("PULL", RackStyle.MUTATE), 286, 52);
        RackButton commit = place(new RackButton("COMMIT", RackStyle.MUTATE), 350, 52);
        RackButton push = place(new RackButton("PUSH", RackStyle.MUTATE), 414, 52);

        status.addActionListener(e -> pressed(() -> launch(STATUS)));
        pull.addActionListener(e -> pressed(() -> launch(org.nmox.studio.core.util.GitFacts.own("pull"))));
        push.addActionListener(e -> pressed(() -> launch(org.nmox.studio.core.util.GitFacts.own("push"))));
        commit.addActionListener(e -> pressed(this::commitPressed));
    }

    /** STATUS, and what a RUN trigger starts. */
    static final List<String> STATUS = org.nmox.studio.core.util.GitFacts.own("status", "--short");

    /** The lane the buttons decide on: a git press reads the disk and asks git before it asks the person. */
    private static final org.openide.util.RequestProcessor PRESS =
            new org.openide.util.RequestProcessor("rack-git-press", 1);

    /**
     * A button's work, off the event thread. The first cut of 3.17.0
     * searched for the repository from the listener, up to three times a
     * press, and a folder on a slow or wedged mount held the whole window
     * while it did.
     */
    private void pressed(Runnable work) {
        PRESS.post(work);
    }

    /** Test hook: returns when every press so far has been decided. */
    static void awaitPresses() {
        PRESS.post(() -> {
        }).waitFinished();
    }

    /**
     * COMMIT: decided before the message is asked for, not after it.
     * {@code git add -A} below is this device's one spawn outside launch().
     */
    void commitPressed() {
        final File start = commandDir();
        String refused = startRefusal(start);
        if (refused != null) {
            refuseLaunch(refused);
            return;
        }
        final AskedIn<File> pressedIn = AskedIn.project(projectDir());
        String msg = commitMessage.apply(start);
        if (msg != null && !msg.isBlank()) {
            // the rack goes with its project, and this device with the rack
            if (left(pressedIn, start, false)) {
                return;
            }
            // decided just above, for this folder
            execDecided(org.nmox.studio.core.util.GitFacts.own("add", "-A"), java.util.Map.of(), start, line -> {
            }, code -> {
                if (left(pressedIn, start, code == 0)) {
                    return;
                }
                if (code == 0) {
                    launchIn(start, org.nmox.studio.core.util.GitFacts.own("commit", "-m", msg));
                } else {
                    onEdt(() -> statusLcd.setText("ADD FAILED [" + code + "]"));
                }
            });
        }
    }

    /**
     * Another project was opened since COMMIT was pressed: the rest is not
     * done, and that is said on the status line, because this faceplate is
     * no longer on screen. Carried on, git would get the variables of the
     * other project's rack and {@code .env} file.
     */
    private boolean left(AskedIn<File> pressedIn, File start, boolean staged) {
        if (pressedIn.left(projectDir(), () -> sayNotCommitted(start, "another project was opened", staged))) {
            return true;
        }
        if (isDisposed()) {
            sayNotCommitted(start, "this device was removed", staged);
            return true;
        }
        return false;
    }

    private void sayNotCommitted(File start, String because, boolean staged) {
        String name = PlainText.visible(start.getName());
        org.nmox.studio.rack.service.SpokenRefusal.say(getTitle() + ": nothing was committed in " + name
                + ", because " + because + ". "
                + (staged ? "The changes are staged. " : "") + "Open " + name + " and press COMMIT again.");
    }

    /** Asks for the message of a commit in a folder; null when the person cancelled. Tests replace it. */
    static java.util.function.Function<File, String> commitMessage = GitDevice::askCommitMessage;

    /** Puts the commit-message prompt back to production. */
    static void resetCommitMessage() {
        commitMessage = GitDevice::askCommitMessage;
    }

    private static String askCommitMessage(File start) {
        // the name is in the title: the platform reads an & in the label as a mnemonic
        NotifyDescriptor.InputLine input = new NotifyDescriptor.InputLine("Commit message:",
                "Commit \u2014 " + PlainText.plain(PlainText.visible(start.getName())));
        return DialogDisplayer.getDefault().notify(input) == NotifyDescriptor.OK_OPTION
                ? input.getInputText() : null;
    }

    /** Git works in any repository, project manifest or not. */
    @Override
    protected boolean requiresProjectManifest() {
        return false;
    }

    /** What a git button says in a folder git finds no repository from. */
    static final String NO_REPO = "NO REPOSITORY HERE \u2014 NOTHING FOR GIT TO DO";

    /** What a git button says where there is no git to start. */
    static final String NO_GIT = "GIT IS NOT INSTALLED ON THIS COMPUTER \u2014 INSTALL IT, THEN PRESS AGAIN";

    /**
     * What a git button says in a trusted folder that has no repository of
     * its own while one sits around it, at the home folder or above: the
     * person who keeps their settings in git. Git is kept from using that
     * one from here, and the read-out says so instead of calling the
     * folder untrusted, which it is not.
     */
    static String noRepositoryOfItsOwn(File around) {
        return "THIS FOLDER HAS NO GIT REPOSITORY OF ITS OWN \u2014 THE ONE AROUND IT, AT "
                + around.getPath().replaceAll("\\p{Cntrl}", " ") + ", IS NOT USED FROM HERE";
    }

    /**
     * The engine's decision ({@link #refusal}, which every device and every
     * door shares since 3.17.0), and then the one thing only git asks: is
     * there a repository for it to work in.
     *
     * <p>The buttons asked nothing until 3.17.0, and its first cuts then
     * gave git a rule of its own while every other device was free to
     * start git unasked. Now there is one rule. What is left here is the
     * read-out: where git finds no repository from the folder, the button
     * says so and starts nothing. Where git found one and will not use it
     * (an owner it does not accept, a format it does not know), git is
     * started and says so itself, with its own remedy, as it did in 3.14.
     */
    @Override
    protected String startRefusal(File start) {
        String refused = refusal(start);
        if (refused != null) {
            return refused;
        }
        org.nmox.studio.rack.service.WorkspaceTrust.Start decided = lastDecision();
        if (decided != null && decided.starts()
                && decided.git() == org.nmox.studio.rack.service.WorkspaceTrust.Git.NONE) {
            return decided.folder() != null ? noRepositoryOfItsOwn(decided.folder()) : NO_REPO;
        }
        if (decided != null && decided.starts()
                && decided.git() == org.nmox.studio.rack.service.WorkspaceTrust.Git.NOT_INSTALLED) {
            return NO_GIT;
        }
        return null;
    }

    @Override
    protected void onAttached() {
        refreshBranch();
    }

    /**
     * Resumed like a press, off the event thread: the decision reads the
     * disk and asks git where its repository is. Until 3.17.0 the resume
     * chip decided on the event thread.
     */
    @Override
    public void resume() {
        pressed(this::primaryAction);
    }

    @Override
    public void projectChanged(File dir) {
        refreshBranch();
    }

    @Override
    protected void onFinished(int exitCode) {
        refreshBranch();
    }

    private void refreshBranch() {
        // lightweight probes outside the main launch pipeline
        StringBuilder branch = new StringBuilder();
        File dir = projectDir();
        CommandProbe.run(dir, org.nmox.studio.core.util.GitFacts.own("rev-parse", "--abbrev-ref", "HEAD"),
                branch::append, code -> {
                    // a repository nobody trusted is not "no repository": git
                    // was not asked, because its configuration can run a program.
                    // Read here, off the EDT.
                    String text = code == 0 ? branch.toString() : waitsOrAbsent(code, dir);
                    onEdt(() -> branchLcd.setText(text));
                });
        StringBuilder dirt = new StringBuilder();
        CommandProbe.run(projectDir(), org.nmox.studio.core.util.GitFacts.own("status", "--porcelain"),
                dirt::append, code -> onEdt(() ->
                        dirtyLed.setOn(code == 0 && dirt.length() > 0)));
    }

    /**
     * What the branch read-out says when git gave no branch. Where git was
     * not started it says why in three words: the folder waits for trust,
     * its repository does, or this is a folder nobody is asked about. Reads
     * the disk: off the event thread.
     */
    static String waitsOrAbsent(int code, File dir) {
        org.nmox.studio.rack.service.WorkspaceTrust.Start decided =
                org.nmox.studio.rack.service.WorkspaceTrust.startHere(dir, false);
        // git found a repository and will not use it: its own words are on the read-out below after a press
        String none = decided.git() == org.nmox.studio.rack.service.WorkspaceTrust.Git.NOT_INSTALLED
                ? "GIT NOT INSTALLED" : decided.git() == org.nmox.studio.rack.service.WorkspaceTrust.Git.COULD_NOT_SAY
                && !decided.said().isEmpty() ? "GIT REFUSED" : "NO REPO";
        if (code != CommandProbe.NOT_TRUSTED) {
            return none; // git was started and gave no branch
        }
        return switch (decided.answer()) {
            case ASK -> decided.repository() ? "REPO NOT TRUSTED"
                    // nothing is started to find out, so the read-out says "waits" only where the folder
                    // has a .git entry of its own: one further up, at the home folder, is not this folder's
                    : dir != null && new File(dir, ".git").exists() ? "WAITS FOR TRUST" : "NO REPO";
            case NEVER -> "OPEN A PROJECT";
            case OUTSIDE -> "REPO NOT TRUSTED";
            case UNSURE, NOT_YET -> "GIT DID NOT SAY";
            case GONE -> "CANNOT BE READ";
            case RENAME -> "RENAME THE FOLDER";
            default -> none;
        };
    }

    @Override
    protected List<String> buildCommand() {
        return STATUS;
    }
}
