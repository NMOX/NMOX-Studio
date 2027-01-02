package org.nmox.studio.rack.service;

import java.awt.EventQueue;
import java.io.File;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.Executor;
import org.nmox.studio.core.process.ProcessSupport;
import org.nmox.studio.core.process.ProcessSupport.BoundedResult;
import org.nmox.studio.core.process.StartedIn;
import org.nmox.studio.core.util.PlainText;
import org.openide.util.RequestProcessor;

/**
 * The git chip's pull requests: the list, a pull request's review threads and
 * its checkout, through the person's own {@code gh}. Moved out of
 * {@link GitStatusLine}, which had no room left (3.24.13); the keys keep
 * their names.
 */
@org.openide.util.NbBundle.Messages({
    "GitStatusLine_ghNotFound=GitHub CLI (gh) not found — install it ({0}) and run gh auth login.",
    "GitStatusLine_exitCode=exit {0}",
    "GitStatusLine_ghListFailed=gh could not list pull requests — {0}",
    "GitStatusLine_ghNotPrList=gh answered with something that is not a PR list.",
    "GitStatusLine_noOpenPulls=No open pull requests.",
    "GitStatusLine_colNumber=#",
    "GitStatusLine_colTitle=Title",
    "GitStatusLine_colAuthor=Author",
    "GitStatusLine_colBranch=Branch",
    "GitStatusLine_pullsTableName=Open pull requests",
    "GitStatusLine_openInBrowser=Open in Browser",
    "GitStatusLine_reviewThreads=Review Threads…",
    "GitStatusLine_checkout=Checkout…",
    "GitStatusLine_pullsDialogTitle=Open pull requests — {0}",
    "GitStatusLine_prOpenFailed=Could not open the PR in the Browser.",
    "GitStatusLine_ghThreadsFailed=gh could not read the review threads — {0}",
    "GitStatusLine_ghNotCommentList=gh returned something that is not a comment list.",
    "GitStatusLine_noReviewComments=No review comments on #{0}.",
    "GitStatusLine_showingFirstComments=[showing the first {0} comments]",
    "GitStatusLine_threadsAreaName=Review threads of pull request {0}",
    "GitStatusLine_threadsDialogTitle=Review threads — #{0} {1} — {2}",
    "GitStatusLine_gitNotFoundCheckout=git not found — nothing was checked out.",
    "GitStatusLine_gitStatusFailedCheckout=git status failed — nothing was checked out.",
    "GitStatusLine_checkoutRefused=Checkout refused: {0}",
    "GitStatusLine_checkoutConfirm=Check out pull request #{0} ({1}) into the project {3}?\nThe working tree switches branches; nothing is committed or pushed.{2}",
    "GitStatusLine_checkoutTitle=Checkout pull request",
    "GitStatusLine_checkoutCancelled=Checkout cancelled — nothing changed.",
    "GitStatusLine_ghNotFoundCheckout=GitHub CLI (gh) not found — nothing was checked out.",
    "GitStatusLine_leftoversReset=; the attempt's leftovers were reset, the tree is as it was",
    "GitStatusLine_leftoversStaged=; staged changes are left, git status lists them",
    "GitStatusLine_ghCheckoutFailed=gh could not check out #{0} — {1}",
    "GitStatusLine_checkedOutIn=Checked out #{0} ({1}) in {2}.",
    "GitStatusLine_folderGone=The folder {0} is not there any more \u2014 nothing was started."
})
final class GitPullRequests {

    /** Starts one program in a folder and waits for it. Tests answer for {@code gh}. */
    interface Runs {
        BoundedResult run(List<String> argv, File folder, Duration limit) throws IOException;
    }

    private final GitChip chip;
    private final Executor lane;
    private final Executor events;
    private final Runs runs;
    private final Runnable saysWhyNot;
    private final Runnable refreshCount;

    /**
     * @param lane the chip's own: branch reads, counts and these never pile up
     * @param saysWhyNot says why git may not be started in the aimed folder
     * @param refreshCount takes the chip's count again after a checkout
     */
    GitPullRequests(GitChip chip, RequestProcessor lane, Runnable saysWhyNot, Runnable refreshCount) {
        this(chip, lane, EventQueue::invokeLater, ProcessSupport::runTrusted, saysWhyNot, refreshCount);
    }

    /** With the lane, the event thread and the programs of a test. */
    GitPullRequests(GitChip chip, Executor lane, Executor events, Runs runs, Runnable saysWhyNot,
            Runnable refreshCount) {
        this.chip = chip;
        this.lane = lane;
        this.events = events;
        this.runs = runs;
        this.saysWhyNot = saysWhyNot;
        this.refreshCount = refreshCount;
    }

    /**
     * Pull Requests (competitive-lens R6): lists the repo's open
     * PRs via the USER'S OWN gh CLI — their auth, their config; the
     * product never holds a forge token. Fixed-argv read-only spawn
     * behind the structural mayRunProcess guard; every refusal
     * speaks (no gh, no auth, not a GitHub repo — gh's own first
     * error line is the honest message).
     */
    void show() {
        if (!chip.mayRunProcess()) {
            saysWhyNot.run();
            return;
        }
        // the folder of the press. It goes with the list and with every command
        // that follows from it; the chip's own may be another project's by then
        File dir = chip.aimedDir();
        if (dir == null) {
            org.openide.awt.StatusDisplayer.getDefault()
                    .setStatusText(Bundle.GitStatusLine_aimFirst());
            return;
        }
        lane.execute(() -> {
            BoundedResult r;
            try {
                r = runs.run(
                        List.of("gh", "pr", "list", "--limit",
                                String.valueOf(org.nmox.studio.rack.engine
                                        .GitPulls.LIMIT),
                                "--json", "number,title,author,headRefName,url"),
                        dir, Duration.ofSeconds(10));
            } catch (IOException ex) {
                didNotStart(ex, dir, Bundle.GitStatusLine_ghNotFound(org.nmox.studio.core.process.InstallHints.of("gh")));
                return;
            }
            if (r.exitCode() != 0) {
                String first = (r.stderr() == null ? "" : r.stderr())
                        .lines().findFirst().orElse(Bundle.GitStatusLine_exitCode(String.valueOf(r.exitCode())));
                GitStatusLine.status(Bundle.GitStatusLine_ghListFailed(first));
                return;
            }
            List<org.nmox.studio.rack.engine.GitPulls.Pull> pulls;
            try {
                pulls = org.nmox.studio.rack.engine.GitPulls.parse(r.stdout());
            } catch (RuntimeException notJson) {
                GitStatusLine.status(Bundle.GitStatusLine_ghNotPrList());
                return;
            }
            events.execute(() -> showPullsDialog(dir, pulls));
        });
    }

    private void showPullsDialog(File dir,
            List<org.nmox.studio.rack.engine.GitPulls.Pull> pulls) {
        if (pulls.isEmpty()) {
            org.openide.awt.StatusDisplayer.getDefault()
                    .setStatusText(Bundle.GitStatusLine_noOpenPulls());
            return;
        }
        String[] cols = {Bundle.GitStatusLine_colNumber(), Bundle.GitStatusLine_colTitle(), Bundle.GitStatusLine_colAuthor(), Bundle.GitStatusLine_colBranch()};
        Object[][] rows = new Object[pulls.size()][];
        for (int i = 0; i < pulls.size(); i++) {
            var p = pulls.get(i);
            rows[i] = new Object[]{p.number(), p.title(), p.author(), p.branch()};
        }
        javax.swing.JTable table = org.nmox.studio.core.util.PlainTables
                .disableHtml(new javax.swing.JTable(rows, cols) {
                    @Override
                    public boolean isCellEditable(int r, int c) {
                        return false;
                    }
                });
        table.getAccessibleContext().setAccessibleName(Bundle.GitStatusLine_pullsTableName());
        table.setRowSelectionInterval(0, 0);
        javax.swing.JScrollPane scroll = new javax.swing.JScrollPane(table);
        scroll.setPreferredSize(new java.awt.Dimension(560, 260));
        Object open = Bundle.GitStatusLine_openInBrowser();
        Object threads = Bundle.GitStatusLine_reviewThreads();
        Object checkout = Bundle.GitStatusLine_checkout();
        Object close = Bundle.GitStatusLine_close();
        org.openide.NotifyDescriptor nd = new org.openide.NotifyDescriptor(
                scroll, Bundle.GitStatusLine_pullsDialogTitle(nameOf(dir)),
                org.openide.NotifyDescriptor.DEFAULT_OPTION,
                org.openide.NotifyDescriptor.PLAIN_MESSAGE,
                new Object[]{open, threads, checkout, close}, open);
        Object choice = org.openide.DialogDisplayer.getDefault().notify(nd);
        int row = table.getSelectedRow();
        if (row < 0 || close.equals(choice)) {
            return;
        }
        var pull = pulls.get(row);
        if (open.equals(choice)) {
            String url = pull.url();
            org.nmox.studio.core.spi.EmbeddedBrowser browser =
                    org.nmox.studio.core.spi.EmbeddedBrowser.find();
            if (url.isBlank()
                    || browser == null || !browser.open(url)) {
                org.openide.awt.StatusDisplayer.getDefault()
                        .setStatusText(Bundle.GitStatusLine_prOpenFailed());
            }
        } else if (threads.equals(choice)) {
            showReviewThreads(dir, pull);
        } else if (checkout.equals(choice)) {
            checkoutPull(dir, pull);
        }
    }

    /**
     * On the lane: git may not be started in the list's folder any more, and
     * the reason is on the status line. The same decision and the same words
     * as the chip's, about this folder and not the one the chip shows by now.
     */
    private static boolean refusedIn(File dir) {
        if (!dir.isDirectory()) {
            SpokenRefusal.say(Bundle.GitStatusLine_folderGone(nameOf(dir)));
            return true;
        }
        GitChip there = new GitChip();
        there.aim(dir);
        if (there.mayRunProcess()) {
            return false;
        }
        String why = GitStatusLine.whyNot(there);
        SpokenRefusal.say(why != null ? why : Bundle.GitStatusLine_noRepository());
        return true;
    }

    /**
     * Says why a program did not start: the folder's trust was taken back
     * meanwhile, or else {@code missing}. A refusal is said as one: a plain
     * status text is not seen while a sentence about trust stands there.
     */
    private static void didNotStart(IOException ex, File dir, String missing) {
        if (ex instanceof StartedIn.TakenBack) {
            SpokenRefusal.say(ex.getMessage());
        } else if (!dir.isDirectory()) {
            // no program starts in a folder that is gone, and the system says that as "no such file"
            SpokenRefusal.say(Bundle.GitStatusLine_folderGone(nameOf(dir)));
        } else {
            GitStatusLine.status(missing);
        }
    }

    /** The folder's name, as a dialog may show it. */
    private static String nameOf(File dir) {
        return PlainText.plain(PlainText.visible(dir.getName()));
    }

    /**
     * Review Threads (v2.62.0): the PR's review comments through the
     * user's own gh — fixed argv, bounded, parsed by the pure
     * GitReviews (cap + body clip), shown as TEXT in a text area so a
     * body that begins with {@code <html>} stays characters (the
     * v1.306.0 html-render class). Read-only: nothing is posted.
     */
    private void showReviewThreads(File dir, org.nmox.studio.rack.engine.GitPulls.Pull pull) {
        lane.execute(() -> {
            if (refusedIn(dir)) {
                return;
            }
            BoundedResult r;
            try {
                r = runs.run(
                        List.of("gh", "api",
                                "repos/{owner}/{repo}/pulls/" + pull.number() + "/comments"),
                        dir, Duration.ofSeconds(15));
            } catch (IOException ex) {
                didNotStart(ex, dir, Bundle.GitStatusLine_ghNotFound(org.nmox.studio.core.process.InstallHints.of("gh")));
                return;
            }
            if (r.exitCode() != 0) {
                String first = (r.stderr() == null ? "" : r.stderr())
                        .lines().findFirst().orElse(Bundle.GitStatusLine_exitCode(String.valueOf(r.exitCode())));
                GitStatusLine.status(Bundle.GitStatusLine_ghThreadsFailed(first));
                return;
            }
            List<org.nmox.studio.rack.engine.GitReviews.Comment> comments;
            try {
                comments = org.nmox.studio.rack.engine.GitReviews.parse(r.stdout());
            } catch (RuntimeException ex) {
                GitStatusLine.status(Bundle.GitStatusLine_ghNotCommentList());
                return;
            }
            if (comments.isEmpty()) {
                GitStatusLine.status(Bundle.GitStatusLine_noReviewComments(String.valueOf(pull.number())));
                return;
            }
            boolean truncated = org.nmox.studio.rack.engine.GitReviews.truncated(r.stdout());
            String text = org.nmox.studio.rack.engine.GitReviews.render(comments)
                    + (truncated ? "\n\n" + Bundle.GitStatusLine_showingFirstComments(
                            String.valueOf(org.nmox.studio.rack.engine.GitReviews.LIMIT)) : "");
            events.execute(() -> {
                javax.swing.JTextArea area = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new javax.swing.JTextArea(text, 24, 80));
                area.setEditable(false);
                area.setLineWrap(true);
                area.setWrapStyleWord(true);
                area.getAccessibleContext().setAccessibleName(
                        Bundle.GitStatusLine_threadsAreaName(String.valueOf(pull.number())));
                org.openide.DialogDisplayer.getDefault().notify(new org.openide.NotifyDescriptor(
                        new javax.swing.JScrollPane(area),
                        Bundle.GitStatusLine_threadsDialogTitle(String.valueOf(pull.number()), pull.title(), nameOf(dir)),
                        org.openide.NotifyDescriptor.DEFAULT_OPTION,
                        org.openide.NotifyDescriptor.PLAIN_MESSAGE,
                        new Object[]{Bundle.GitStatusLine_close()}, Bundle.GitStatusLine_close()));
            });
        });
    }

    /**
     * Checkout (v2.62.0): {@code gh pr checkout N} in the list's repo —
     * the one verb on the chip that MOVES the working tree, so it sits
     * behind two guards in order: the pure GitCheckoutGuard refuses a
     * tree with uncommitted changes out loud (a checkout never carries
     * or clobbers work — untracked files alone are allowed, git leaves
     * them in place), then a safe-default confirm names the branch
     * (Enter = No, the v1.98.0 idiom). The chip refreshes afterwards.
     */
    private void checkoutPull(File dir, org.nmox.studio.rack.engine.GitPulls.Pull pull) {
        lane.execute(() -> {
            if (refusedIn(dir)) {
                return;
            }
            org.nmox.studio.rack.engine.GitCheckoutGuard.Verdict verdict = judged(dir);
            if (verdict == null) {
                return;
            }
            events.execute(() -> {
                String note = verdict.reason().isBlank() ? "" : "\n\n" + verdict.reason();
                org.openide.NotifyDescriptor confirm = new org.openide.NotifyDescriptor(
                        Bundle.GitStatusLine_checkoutConfirm(String.valueOf(pull.number()), pull.branch(), note, nameOf(dir)),
                        Bundle.GitStatusLine_checkoutTitle(),
                        org.openide.NotifyDescriptor.YES_NO_OPTION,
                        org.openide.NotifyDescriptor.QUESTION_MESSAGE,
                        new Object[]{org.openide.NotifyDescriptor.YES_OPTION,
                            org.openide.NotifyDescriptor.NO_OPTION},
                        org.openide.NotifyDescriptor.NO_OPTION);
                if (org.openide.DialogDisplayer.getDefault().notify(confirm)
                        != org.openide.NotifyDescriptor.YES_OPTION) {
                    GitStatusLine.status(Bundle.GitStatusLine_checkoutCancelled());
                    return;
                }
                lane.execute(() -> {
                    // the question can stand for an hour, and the files are the person's meanwhile
                    if (judged(dir) == null) {
                        return;
                    }
                    BoundedResult co;
                    try {
                        co = runs.run(
                                List.of("gh", "pr", "checkout",
                                        String.valueOf(pull.number())),
                                dir, Duration.ofSeconds(60));
                    } catch (IOException ex) {
                        didNotStart(ex, dir, Bundle.GitStatusLine_ghNotFoundCheckout());
                        return;
                    }
                    if (co.exitCode() != 0) {
                        String first = (co.stderr() == null ? "" : co.stderr())
                                .lines().findFirst().orElse(Bundle.GitStatusLine_exitCode(String.valueOf(co.exitCode())));
                        if (org.nmox.studio.rack.engine.GitCheckoutGuard.staged(porcelain(dir))) {
                            first += unstaged(dir) ? Bundle.GitStatusLine_leftoversReset()
                                    : Bundle.GitStatusLine_leftoversStaged();
                            events.execute(refreshCount);
                        }
                        SpokenRefusal.say(Bundle.GitStatusLine_ghCheckoutFailed(String.valueOf(pull.number()), first));
                        return;
                    }
                    // a branch was changed, and by now perhaps not in the project that is open: seen, as a refusal is
                    SpokenRefusal.say(Bundle.GitStatusLine_checkedOutIn(String.valueOf(pull.number()), pull.branch(), nameOf(dir)));
                    events.execute(refreshCount);
                });
            });
        });
    }

    /** Lane: whether the tree may be left for another branch now; null when it may not, and that has been said. */
    private org.nmox.studio.rack.engine.GitCheckoutGuard.Verdict judged(File dir) {
        BoundedResult st;
        try {
            st = runs.run(
                    org.nmox.studio.core.util.GitFacts.own("status", "--porcelain"),
                    dir, Duration.ofSeconds(10));
        } catch (IOException ex) {
            didNotStart(ex, dir, Bundle.GitStatusLine_gitNotFoundCheckout());
            return null;
        }
        if (st.exitCode() != 0) {
            SpokenRefusal.say(Bundle.GitStatusLine_gitStatusFailedCheckout());
            return null;
        }
        org.nmox.studio.rack.engine.GitCheckoutGuard.Verdict verdict =
                org.nmox.studio.rack.engine.GitCheckoutGuard.judge(st.stdout(),
                        org.nmox.studio.core.util.GitFacts.inProgress(
                                org.nmox.studio.core.util.GitFacts.repoRoot(dir)));
        if (!verdict.allowed()) {
            SpokenRefusal.say(Bundle.GitStatusLine_checkoutRefused(verdict.reason()));
            return null;
        }
        return verdict;
    }

    /**
     * Takes back what a failed attempt staged, and nothing else. gh can die
     * AFTER staging the pull request's files (measured on a shallow clone:
     * "cannot set up tracking information"). What is staged is the attempt's
     * only when it is exactly what gh had fetched; anything else may be the
     * person's, who had up to a minute to stage it. {@code --merge} keeps
     * every change that is not staged and gives up where a file has both.
     * Until 3.24.13 this was {@code reset --hard}, which also deleted what
     * was typed while the question or gh's attempt was open.
     */
    private boolean unstaged(File dir) {
        try {
            return runs.run(
                    org.nmox.studio.core.util.GitFacts.own("diff-index", "--cached", "--quiet", "FETCH_HEAD", "--"),
                    dir, Duration.ofSeconds(10)).exitCode() == 0
                    && runs.run(
                            org.nmox.studio.core.util.GitFacts.own("reset", "--merge"),
                            dir, Duration.ofSeconds(30)).exitCode() == 0;
        } catch (IOException ex) {
            return false;
        }
    }

    /** Porcelain of the tree after an attempt; "" when git cannot answer. */
    private String porcelain(File dir) {
        try {
            BoundedResult r =
                    runs.run(
                            org.nmox.studio.core.util.GitFacts.own("status", "--porcelain"),
                            dir, Duration.ofSeconds(10));
            return r.exitCode() == 0 && r.stdout() != null ? r.stdout() : "";
        } catch (IOException ex) {
            return "";
        }
    }
}
