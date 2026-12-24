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

        status.addActionListener(e -> launch(List.of("git", "--no-optional-locks", "status", "--short")));
        pull.addActionListener(e -> launch(List.of("git", "pull")));
        push.addActionListener(e -> launch(List.of("git", "push")));
        commit.addActionListener(e -> {
            // asked before the message, not after it: `git add -A` below is
            // this device's one spawn outside launch(), and git in a
            // repository nobody trusted runs what its configuration names
            if (org.nmox.studio.core.util.GitFacts.repoRoot(projectDir()) == null) {
                refuseLaunch(NO_REPO);
                return;
            }
            if (!trustedToLaunch()) {
                refuseLaunch(UNTRUSTED);
                return;
            }
            NotifyDescriptor.InputLine input = new NotifyDescriptor.InputLine("Commit message:", "Commit");
            String msg = DialogDisplayer.getDefault().notify(input) == NotifyDescriptor.OK_OPTION
                    ? input.getInputText() : null;
            if (msg != null && !msg.isBlank()) {
                exec(List.of("git", "add", "-A"), line -> {
                }, code -> {
                    if (code == 0) {
                        launch(List.of("git", "commit", "-m", msg));
                    } else {
                        onEdt(() -> statusLcd.setText("ADD FAILED [" + code + "]"));
                    }
                });
            }
        });
    }

    /** Git works in any repository, project manifest or not. */
    @Override
    protected boolean requiresProjectManifest() {
        return false;
    }

    /** What a git button says in a folder with no repository above it. */
    static final String NO_REPO = "NO REPOSITORY HERE \u2014 NOTHING FOR GIT TO DO";

    /**
     * A folder with no repository above it has nothing for git to do, and
     * says so instead of asking for trust in order to be told the same by
     * git. It also keeps git out of a plain folder dressed as a bare
     * repository ({@code HEAD}, {@code config} and {@code objects} at its
     * top), whose {@code config} git would read.
     */
    @Override
    protected boolean launchWithEnv(List<String> command, java.util.Map<String, String> extraEnv) {
        if (org.nmox.studio.core.util.GitFacts.repoRoot(projectDir()) == null) {
            refuseLaunch(NO_REPO);
            return false;
        }
        return super.launchWithEnv(command, extraEnv);
    }

    /**
     * Git's own form of the trust question (3.15.0). The buttons asked
     * nothing until then: STATUS, PULL, PUSH and COMMIT ran in a repository
     * nobody had trusted, under its own {@code .git/config} (measured:
     * {@code git status} and {@code git add -A} ran the program named as
     * {@code core.fsmonitor}, {@code git commit} the pre-commit hook), while
     * this device's own probes had waited since 3.14.0. A repository that
     * may run git already (its root is trusted, or it is the person's own
     * home repository) is not asked about; otherwise the question is about
     * the repository's ROOT, where that configuration lives, and about the
     * aimed folder itself when no repository was found above it.
     */
    @Override
    protected boolean trustedToLaunch() {
        File dir = projectDir();
        if (CommandProbe.gitTrusted.test(dir)) {
            return true;
        }
        File root = org.nmox.studio.core.util.GitFacts.repoRoot(dir);
        return trustCheck.test(root != null ? root : dir);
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
        return code == CommandProbe.NOT_TRUSTED && org.nmox.studio.core.util.GitFacts.repoRoot(dir) != null
                ? "WAITS FOR TRUST" : "NO REPO";
    }

    @Override
    protected List<String> buildCommand() {
        return List.of("git", "--no-optional-locks", "status", "--short");
    }
}
