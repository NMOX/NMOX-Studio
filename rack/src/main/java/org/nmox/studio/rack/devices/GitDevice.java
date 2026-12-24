package org.nmox.studio.rack.devices;

import java.awt.Color;
import java.io.File;
import java.util.List;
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
     * A button's work, off the event thread. The first cut of 3.15.0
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
        String msg = commitMessage.get();
        if (msg != null && !msg.isBlank()) {
            // decided just above, for this folder
            execDecided(org.nmox.studio.core.util.GitFacts.own("add", "-A"), java.util.Map.of(), start, line -> {
            }, code -> {
                if (code == 0) {
                    launch(org.nmox.studio.core.util.GitFacts.own("commit", "-m", msg));
                } else {
                    onEdt(() -> statusLcd.setText("ADD FAILED [" + code + "]"));
                }
            });
        }
    }

    /** Asks for the commit message; null when the person cancelled. Tests replace it. */
    static java.util.function.Supplier<String> commitMessage = GitDevice::askCommitMessage;

    /** Puts the commit-message prompt back to production. */
    static void resetCommitMessage() {
        commitMessage = GitDevice::askCommitMessage;
    }

    private static String askCommitMessage() {
        NotifyDescriptor.InputLine input = new NotifyDescriptor.InputLine("Commit message:", "Commit");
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

    /** What a git button says in the home folder itself or the default workspace itself. Nothing is asked there. */
    static final String GIT_WAITS = "GIT WAITS \u2014 OPEN A PROJECT FOLDER";

    /** What a caller on the event thread is told: where the repository is has not been read yet. */
    static final String STILL_LOOKING = "GIT IS STILL LOOKING FOR THE REPOSITORY \u2014 PRESS AGAIN";

    /** What a git button says when the folder is trusted and the repository git would use from it is not. */
    static String repositoryNotTrusted(File repository) {
        return "THIS FOLDER\u2019S REPOSITORY IS AT " + oneLine(repository.getPath())
                + ", WHICH IS NOT TRUSTED \u2014 GIT WAITS";
    }

    /** A path as one line of a read-out: a folder's name is a stranger's text. */
    private static String oneLine(String path) {
        return path.replaceAll("\\p{Cntrl}", " ");
    }

    /**
     * Git's own rule, in place of the engine's ({@code WorkspaceTrust.gitVerdict}, 3.15.0).
     *
     * <p>The buttons asked nothing until 3.15.0, and its first two cuts then
     * worked out for themselves where git would find its repository; git
     * disagreed each time. Now: the folder git starts in must be inside a
     * folder the person trusted, and so must the repository git says it
     * would use from there. Where the first fails, a press asks about the
     * folder (never about the home folder or the default workspace, which
     * say {@link #GIT_WAITS}). Where the second fails, the read-out names
     * the folder the repository is in, and a press asks about THAT folder,
     * unless it is the home folder or one above it, which are never asked
     * about and never granted.
     *
     * <p>A yes that stored no grant starts no git: with no screen the
     * question answers yes and stores nothing, and git's rule reads the
     * store.
     */
    @Override
    protected String startRefusal(File start) {
        // each yes stores a grant and is followed by another look; three
        // looks cover the folder, its repository, and a worktree's common directory
        for (int look = 0; look < 3; look++) {
            org.nmox.studio.rack.service.WorkspaceTrust.GitVerdict verdict =
                    org.nmox.studio.rack.service.WorkspaceTrust.gitVerdict(start,
                            !org.nmox.studio.rack.service.TrustAnswers.isRelayed());
            switch (verdict.answer()) {
                case RUNS -> {
                    return null;
                }
                case NO_REPOSITORY -> {
                    return NO_REPO;
                }
                case NOT_YET -> {
                    // only on the event thread, where nothing reads the disk
                    // or starts git: every door of this device decides off it
                    return STILL_LOOKING;
                }
                case NEVER -> {
                    return verdict.repository() ? repositoryNotTrusted(verdict.folder()) : GIT_WAITS;
                }
                default -> {
                    File ask = verdict.repository() ? verdict.folder() : folderToAsk(start);
                    String refused = verdict.repository() ? repositoryNotTrusted(ask) : UNTRUSTED;
                    if (!org.nmox.studio.rack.service.TrustAnswers.ask(ask, this::askTrust)
                            || !org.nmox.studio.rack.service.WorkspaceTrust.isTrusted(ask)) {
                        return refused;
                    }
                }
            }
        }
        return UNTRUSTED;
    }

    /**
     * The folder a press asks about while the folder git would start in is
     * not trusted: the aimed project, as for every device, widened to the
     * nearest folder above that holds a {@code .git} entry when that is
     * not one of the folders nobody is asked about. A hint and no more: it
     * decides what the person is shown, the grant it leads to is read by
     * git's rule like any other, and where the hint is wrong the next look
     * names the folder git did use.
     */
    @Override
    protected File folderToAsk(File workingDir) {
        File own = super.folderToAsk(workingDir);
        File hint = org.nmox.studio.core.util.GitFacts.repoRoot(workingDir);
        if (hint == null || org.nmox.studio.rack.service.WorkspaceTrust.neverOffered(hint)) {
            return own;
        }
        return within(hint, own) ? own : hint;
    }

    @Override
    protected void onAttached() {
        refreshBranch();
    }

    /**
     * Resumed like a press, off the event thread: the decision reads the
     * disk and asks git where its repository is. Until 3.15.0 the resume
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
        if (code != CommandProbe.NOT_TRUSTED) {
            return "NO REPO";
        }
        org.nmox.studio.rack.service.WorkspaceTrust.GitVerdict verdict =
                org.nmox.studio.rack.service.WorkspaceTrust.gitVerdict(dir, false);
        return switch (verdict.answer()) {
            case ASK -> verdict.repository() ? "REPO NOT TRUSTED"
                    // nothing is started to find out, so the read-out says "waits" only where a .git entry is in sight
                    : org.nmox.studio.core.util.GitFacts.repoRoot(dir) != null ? "WAITS FOR TRUST" : "NO REPO";
            case NEVER -> verdict.repository() ? "REPO NOT TRUSTED" : "OPEN A PROJECT";
            default -> "NO REPO";
        };
    }

    @Override
    protected List<String> buildCommand() {
        return STATUS;
    }
}
