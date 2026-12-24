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

        status.addActionListener(e -> pressed(() -> launch(List.of("git", "--no-optional-locks", "status", "--short"))));
        pull.addActionListener(e -> pressed(() -> launch(List.of("git", "pull"))));
        push.addActionListener(e -> pressed(() -> launch(List.of("git", "push"))));
        commit.addActionListener(e -> pressed(this::commitPressed));
    }

    /** The lane the buttons decide on: a git press reads the disk before it asks (where is the repository?). */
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
     * COMMIT: asked before the message, not after it. {@code git add -A}
     * below is this device's one spawn outside launch(), and git in a
     * repository nobody trusted runs what its configuration names.
     */
    void commitPressed() {
        final File start = commandDir();
        if (org.nmox.studio.core.util.GitFacts.honouredRoot(start) == null) {
            refuseLaunch(NO_REPO);
            return;
        }
        if (!mayStartIn(start)) {
            refuseLaunch(UNTRUSTED);
            return;
        }
        String msg = commitMessage.get();
        if (msg != null && !msg.isBlank()) {
            // decided just above, for this folder
            execDecided(List.of("git", "add", "-A"), java.util.Map.of(), start, line -> {
            }, code -> {
                if (code == 0) {
                    launch(List.of("git", "commit", "-m", msg));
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

    /** What a git button says in a folder with no repository above it. */
    static final String NO_REPO = "NO REPOSITORY HERE \u2014 NOTHING FOR GIT TO DO";

    /**
     * A folder git would find no repository from has nothing for git to
     * do, and says so instead of asking for trust in order to be told the
     * same by git.
     */
    @Override
    protected boolean launchWithEnv(List<String> command, java.util.Map<String, String> extraEnv) {
        if (org.nmox.studio.core.util.GitFacts.honouredRoot(commandDir()) == null) {
            refuseLaunch(NO_REPO);
            return false;
        }
        return super.launchWithEnv(command, extraEnv);
    }

    /**
     * Git's two questions in one (3.15.0). The buttons asked nothing until
     * then: STATUS, PULL, PUSH and COMMIT ran in a repository nobody had
     * trusted, under its own {@code .git/config} (measured:
     * {@code git status} and {@code git add -A} ran the program named as
     * {@code core.fsmonitor}, {@code git commit} the pre-commit hook), while
     * this device's own probes had waited since 3.14.0.
     *
     * <p>Git is a process like any other: it starts in a folder, and that
     * folder's {@code .env} is read into its environment, where
     * {@code GIT_CONFIG_COUNT} is a configuration of its own. So the
     * folder it starts in is asked about exactly as for every other device.
     * AND git honours the configuration at its repository's root, wherever
     * git finds one ({@code WorkspaceTrust.gitRootToTrust}): unless that is
     * the person's own home repository, it must be trusted too. One of the
     * two folders holds the other, and the question is about the outer one,
     * because a grant covers what lies beneath it.
     *
     * <p>The first cut of 3.15.0 asked only the second question, and passed
     * every folder beneath a home folder kept in git: an untrusted folder
     * there ran its own program through its {@code .env}, and so did a
     * folder dressed as a bare repository through its own {@code config}.
     */
    @Override
    protected File folderToAsk(File workingDir) {
        return withGitRoot(super.folderToAsk(workingDir), workingDir);
    }

    @Override
    protected void onAttached() {
        refreshBranch();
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
        CommandProbe.run(dir, List.of("git", "rev-parse", "--abbrev-ref", "HEAD"),
                branch::append, code -> {
                    // a repository nobody trusted is not "no repository": git
                    // was not asked, because its configuration can run a program.
                    // And a folder with no repository above it is not waiting
                    // for anything: git's question answers "no" there for want
                    // of a root, and the read-out said WAITS FOR TRUST in every
                    // plain folder, trusted or not. Read here, off the EDT.
                    String text = code == 0 ? branch.toString() : waitsOrAbsent(code, dir);
                    onEdt(() -> branchLcd.setText(text));
                });
        StringBuilder dirt = new StringBuilder();
        CommandProbe.run(projectDir(), List.of("git", "--no-optional-locks", "status", "--porcelain"),
                dirt::append, code -> onEdt(() ->
                        dirtyLed.setOn(code == 0 && dirt.length() > 0)));
    }

    /** What the branch read-out says when git gave no branch: it waits for trust, or there is no repository. */
    static String waitsOrAbsent(int code, File dir) {
        return code == CommandProbe.NOT_TRUSTED && org.nmox.studio.core.util.GitFacts.honouredRoot(dir) != null
                ? "WAITS FOR TRUST" : "NO REPO";
    }

    @Override
    protected List<String> buildCommand() {
        return List.of("git", "--no-optional-locks", "status", "--short");
    }
}
