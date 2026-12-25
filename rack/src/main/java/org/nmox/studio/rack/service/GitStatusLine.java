package org.nmox.studio.rack.service;

import org.nmox.studio.core.util.PlainText;
import java.awt.Component;
import java.awt.KeyboardFocusManager;
import java.awt.event.ActionEvent;
import java.io.File;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import javax.swing.Action;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.Timer;
import org.nmox.studio.core.process.ProcessSupport;
import org.nmox.studio.rack.model.Rack;
import org.nmox.studio.core.util.GitFacts;
import org.openide.awt.StatusDisplayer;
import org.openide.awt.StatusLineElementProvider;
import org.openide.cookies.InstanceCookie;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.loaders.DataObject;
import org.openide.util.ContextAwareAction;
import org.openide.util.RequestProcessor;
import org.openide.util.Lookup;
import org.openide.util.lookup.Lookups;
import org.openide.util.lookup.ServiceProvider;
import org.openide.windows.TopComponent;

/**
 * The git chip: "⎇ main ±3" in the status line when the aimed project
 * lives in a repository, nothing when it doesn't. Branch facts are
 * GitFacts file reads (no forks, safe on every aim event); the dirty
 * count is the one thing that needs the git binary, and it runs only
 * behind {@link GitChip#mayRunProcess()} — a fresh launch aims ~/NMOX,
 * which is not a repo, so boot stays processless (the v1.38.0 law).
 * Clicking the chip opens the platform git module's own windows
 * (Status/Diff/History/Annotate) — this chip is a doorway, not a
 * reimplementation.
 */
@ServiceProvider(service = StatusLineElementProvider.class, position = 590)
@org.openide.util.NbBundle.Messages({
    "GitStatusLine_chipTooltip=<html>git — {0}<br>click for Switch Branch, Commit, Pull, Push and more</html>",
    "GitStatusLine_aimFirst=Aim a project first.",
    "GitStatusLine_ghNotFound=GitHub CLI (gh) not found — install it (brew install gh) and run gh auth login.",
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
    "GitStatusLine_close=Close",
    "GitStatusLine_pullsDialogTitle=Open pull requests",
    "GitStatusLine_prOpenFailed=Could not open the PR in the Browser.",
    "GitStatusLine_ghThreadsFailed=gh could not read the review threads — {0}",
    "GitStatusLine_ghNotCommentList=gh returned something that is not a comment list.",
    "GitStatusLine_noReviewComments=No review comments on #{0}.",
    "GitStatusLine_showingFirstComments=[showing the first {0} comments]",
    "GitStatusLine_threadsAreaName=Review threads of pull request {0}",
    "GitStatusLine_threadsDialogTitle=Review threads — #{0} {1}",
    "GitStatusLine_gitNotFoundCheckout=git not found — nothing was checked out.",
    "GitStatusLine_gitStatusFailedCheckout=git status failed — nothing was checked out.",
    "GitStatusLine_checkoutRefused=Checkout refused: {0}",
    "GitStatusLine_checkoutConfirm=Check out pull request #{0} ({1}) into the aimed project?\nThe working tree switches branches; nothing is committed or pushed.{2}",
    "GitStatusLine_checkoutTitle=Checkout pull request",
    "GitStatusLine_checkoutCancelled=Checkout cancelled — nothing changed.",
    "GitStatusLine_ghNotFoundCheckout=GitHub CLI (gh) not found — nothing was checked out.",
    "GitStatusLine_leftoversReset=; the attempt's leftovers were reset, the tree is as it was",
    "GitStatusLine_leftoversStaged=; the attempt left staged changes (git reset --hard restores them)",
    "GitStatusLine_ghCheckoutFailed=gh could not check out #{0} — {1}",
    "GitStatusLine_checkedOut=Checked out #{0} ({1}).",
    "GitStatusLine_diffReadFailed=Could not read the staged diff: {0}",
    "GitStatusLine_notARepo=Not a git repository, or git failed — nothing was sent.",
    "GitStatusLine_nothingStaged=Nothing staged — stage changes first (git add), then draft.",
    "GitStatusLine_diffConsentDetail=the STAGED diff of {0} (up to {1} characters) and its changed-file list",
    "GitStatusLine_draftAreaName=Drafted commit message",
    "GitStatusLine_draftHint=Edit as needed, then Copy — committing stays yours.",
    "GitStatusLine_copy=Copy",
    "GitStatusLine_draftTitle=KVASIR commit message — draft",
    "GitStatusLine_draftCopied=Commit message copied — paste it into your commit.",
    "GitStatusLine_showChanges=Show Changes",
    "GitStatusLine_switchBranch=Switch Branch…",
    "GitStatusLine_commit=Commit…",
    "GitStatusLine_pull=Pull…",
    "GitStatusLine_push=Push…",
    "GitStatusLine_diffProject=Diff Project",
    "GitStatusLine_annotate=Annotate",
    "GitStatusLine_history=History",
    "GitStatusLine_pullRequests=Pull Requests…",
    "GitStatusLine_draftCommit=Draft Commit Message with KVASIR…",
    "GitStatusLine_refresh=Refresh",
    "GitStatusLine_whyNoEditorFile=no file is open in the editor",
    "GitStatusLine_whyNoFolder=the project folder did not resolve",
    "GitStatusLine_whyNoGitModule=the git module is not installed",
    "GitStatusLine_whyRejectedContext=git rejected this context",
    "GitStatusLine_verbUnavailable={0} unavailable ({1}) — use the Team menu",
    "GitStatusLine_noRepository=Git: no repository",
    "GitStatusLine_waitsForTrust=Git: waiting for a trusted workspace",
    "# said where the folder is trusted and git itself will not open its repository; {0} = git's own first line, in git's words (English)",
    "GitStatusLine_gitSaid=Git will not open this repository, and says: {0}",
    "# the chip's tooltip in that case; {0} = the repository folder's path, {1} = git's own first line",
    "GitStatusLine_chipTooltipGitSaid=<html>git — {0}<br>git will not open this repository, and says:<br>{1}<br>click for the menu</html>",
    "# the notice when a repository nobody has trusted is opened (3.5.10); its click is the trust question",
    "GitStatusLine_trustNoticeTitle=Git is waiting for a trusted workspace",
    "# {0} = the repository folder's name",
    "GitStatusLine_trustNoticeDetail=Nothing is run in {0} until it is trusted: no change count, no line author, and language servers that run its code stay off. Click to decide.",
    "# the same notice when code intelligence for a language found in the folder waits too: one notice names all of it",
    "GitStatusLine_trustNoticeTitleBoth=Git and code intelligence are waiting for a trusted workspace",
    "# {0} = the repository folder's name, {1} = the languages whose servers wait, as the Language Servers window names them, comma-separated",
    "GitStatusLine_trustNoticeDetailBoth=Nothing is run in {0} until it is trusted: no change count, no line author, and no hover, completion or go-to-definition for {1}, whose language servers run the project\u2019s code. Click to decide.",
    "GitStatusLine_chipTooltipWaiting=<html>git — {0}<br>changes are not counted until this workspace is trusted: git runs the programs a repository\u2019s configuration names<br>click for the menu</html>",
    "# {0} the branch; {1}, {2}, {3} the optional clauses below, each carrying its own leading separator",
    "GitStatusLine_a11yName=Git: branch {0}{1}{2}{3}",
    "GitStatusLine_a11yChanged=, {0} changed",
    "# a further clause of the chip's spoken name: the operation in progress, the conflicts (3.4)",
    "GitStatusLine_a11yClause=, {0}",
    "GitStatusLine_a11yAhead=, {0} ahead",
    "GitStatusLine_a11yBehind=, {0} behind",
    "GitStatusLine_historyUnavailable=Git history unavailable: {0}"
})
public class GitStatusLine implements StatusLineElementProvider {

    // Pinned from org-netbeans-modules-git's layer (git-layer.xml shadows
    // reference exactly these Actions/Git/ instance files); resolved at
    // runtime via FileUtil.getConfigFile so a missing git module degrades
    // to a status-line message instead of a throw.

    @Override
    public Component getStatusLineElement() {
        return new GitStrip();
    }

    /** The line-blame note's lane: resolving a file's DataObject touches disk. */
    private static final RequestProcessor ANNOTATE_LANE = new RequestProcessor("Git Annotate", 1);

    /**
     * The whole file's Annotate (Team ▸ Git ▸ Show Annotations), for the
     * editor's line-blame note (3.2.0): the same registered action, the same
     * file context and the same spoken refusals as the chip's own Annotate
     * row — one door, reached from a second place.
     */
    public static void showAnnotations(File file, Object source) {
        if (file == null) {
            GitStrip.teamMenuFallback(Bundle.GitStatusLine_annotate(), Bundle.GitStatusLine_whyNoEditorFile());
            return;
        }
        GitStrip.performGitAction(ANNOTATE_LANE, source, GitStrip.ANNOTATE_INSTANCE,
                Bundle.GitStatusLine_annotate(), file);
    }

    /**
     * Team ▸ Pull Requests… and Team ▸ Draft Commit Message with KVASIR… (3.4):
     * the chip's own gated paths, reached from the menu bar — the chip is a
     * status-line label outside every window's focus cycle, so these two had
     * no keyboard door at all. A strip that is never added to the status bar
     * reads the aimed repository's facts and runs exactly what the chip's
     * menu runs, behind the same boot guard; a project that is not a
     * repository says so instead of doing nothing.
     */
    static void fromTeamMenu(boolean pullRequests) {
        File dir;
        try {
            dir = RackService.getDefault().getRack().getProjectDir();
        } catch (RuntimeException noRack) {
            dir = null;
        }
        if (dir == null) {
            GitStrip.status(Bundle.GitStatusLine_aimFirst());
            return;
        }
        File aimed = dir;
        GitStrip strip = new GitStrip();
        GitStrip.RP.post(() -> {
            strip.chip.aim(aimed);
            if (!strip.chip.mayRunProcess()) {
                String why = whyNot(strip.chip);
                GitStrip.status(why != null ? why : Bundle.GitStatusLine_noRepository());
                return;
            }
            java.awt.EventQueue.invokeLater(pullRequests ? strip::showPullRequests : strip::draftCommitMessage);
        });
    }

    /**
     * A repository nobody has trusted was just aimed: say so once, where it
     * can be answered (3.5.10).
     *
     * <p>3.5.7 made git wait for Workspace Trust and left the question in the
     * chip's menu, behind a tooltip. A person who opens their own repository
     * for the first time sees a branch name with no count and no blame, and
     * nothing on screen says the product is waiting for them. VS Code asks
     * with a dialog when a folder is opened; a dialog on every open teaches
     * the hand to press Trust, so this is a notification: it does not
     * interrupt, it stays in the notifications list, and its click is the
     * same question the Run button asks.
     *
     * <p>Once per repository per session ({@link TrustNotices}), and never
     * in a documentation run, whose pictures show the product and not this
     * machine's trust store. Nothing is spawned: the chip has read the
     * repository's root already, and what else waits is read from the
     * folder, by a bounded look and never by starting anything.
     *
     * <p>It is the folder's ONE notice, so it names everything that waits
     * there: git, and the code intelligence the editor can establish is
     * waiting for the languages in the folder ({@link TrustWaiters}). The
     * git chip speaks at the aim, before a file is open, and the language
     * servers' own notice is not shown once this one has been: a notice
     * that named only git left a person who opened a TypeScript repository
     * with no hover and nothing on screen saying why.
     *
     * @param out shows the notice
     * @param ask the trust question for a root
     * @return whether a notice was shown
     */
    /**
     * Why git is not started for the chip's folder, as one sentence, or
     * null where the folder simply has no repository (3.17.0). Four
     * reasons, each with its own words: the folder waits for a yes; it is
     * one nobody is asked about; its repository is kept somewhere nobody
     * trusted; or git found the repository and will not open it, and then
     * the words are git's own, which name its remedy.
     */
    static String whyNot(GitChip chip) {
        String said = chip.gitSaid();
        if (said != null) {
            return Bundle.GitStatusLine_gitSaid(said);
        }
        WorkspaceTrust.Start decided = chip.decided();
        if (decided == null) {
            return null;
        }
        return switch (decided.answer()) {
            case NEVER, OUTSIDE, UNSURE, GONE, RENAME, NOT_YET -> WorkspaceTrust.sentence(chip.aimedDir(), decided);
            case ASK -> Bundle.GitStatusLine_waitsForTrust();
            default -> null;
        };
    }

    static boolean announceWaiting(GitChip chip, Notice out, java.util.function.Consumer<File> ask) {
        File root = chip.repoRoot();
        if (!chip.waitsForTrust() || root == null || System.getProperty("nmox.shots.dir") != null) {
            return false;
        }
        // The notice's click is the question, so it is about the folder the
        // question may be asked about, and there is no notice where none may
        // be: the home folder is never offered (3.17.0). The chip's menu
        // says so there.
        File folder = chip.folderToAsk();
        if (folder == null || !TrustNotices.firstFor(folder)) {
            return false;
        }
        // asked only once the notice is certain: it reads the folder
        List<String> intelligence = alsoWaiting.apply(folder, chip.aimedDir());
        java.util.logging.Logger.getLogger(GitStatusLine.class.getName()).info(
                "git is waiting for Workspace Trust in " + folder
                + (intelligence.isEmpty() ? "" : ", and code intelligence for " + String.join(", ", intelligence)));
        out.show(folder, intelligence, () -> ask.accept(folder));
        return true;
    }

    /** Shows the folder's one notice. */
    interface Notice {

        /**
         * @param root the repository's root
         * @param intelligence the languages whose code intelligence waits too, possibly none
         * @param click the notice's click
         */
        void show(File root, List<String> intelligence, Runnable click);
    }

    /**
     * What else waits in the repository and in the project aimed inside it:
     * the editor's answer, through {@link TrustWaiters}. Swapped by tests.
     */
    static java.util.function.BiFunction<File, File, List<String>> alsoWaiting = TrustWaiters::all;

    /** The notice's two strings: what it says when only git waits, and when code intelligence waits with it. */
    static String[] noticeText(File root, List<String> intelligence) {
        String folder = org.nmox.studio.core.util.PlainText.oneLine(
                org.nmox.studio.core.util.PlainText.visible(root.getName()), 80);
        if (intelligence.isEmpty()) {
            return new String[] {Bundle.GitStatusLine_trustNoticeTitle(), Bundle.GitStatusLine_trustNoticeDetail(folder)};
        }
        return new String[] {Bundle.GitStatusLine_trustNoticeTitleBoth(),
            Bundle.GitStatusLine_trustNoticeDetailBoth(folder,
                    org.nmox.studio.core.util.PlainText.oneLine(String.join(", ", intelligence), 160))};
    }

    /** The notification itself; the folder's name is not at the head of either string, so it paints as text. */
    private static final Notice NOTICE = (root, intelligence, click) ->
            javax.swing.SwingUtilities.invokeLater(() -> {
                try {
                    String[] text = noticeText(root, intelligence);
                    org.openide.awt.NotificationDisplayer.getDefault().notify(
                            text[0],
                            javax.swing.UIManager.getIcon("OptionPane.informationIcon"),
                            text[1],
                            e -> click.run());
                } catch (RuntimeException | LinkageError ignored) {
                    // notifications unavailable (tests, stripped platform): the chip's menu still asks
                }
            });

    /** Listens and polls only while it is actually in the status bar. */
    private static final class GitStrip extends javax.swing.JPanel {

        /** One lane: branch reads and git-status runs never pile up. */
        private static final RequestProcessor RP = new RequestProcessor("Git Chip", 1);

        /**
         * A chip a keyboard and a screen reader can press (3.4): Enter, Space,
         * Shift+F10 and the accessible action open the same menu the mouse
         * does, and it is named in words rather than by its glyphs.
         */
        private final JLabel chipLabel = new org.nmox.studio.core.util.KeyboardAccess.Chip(this::showChipMenu);
        private final GitChip chip = new GitChip();
        /**
         * Re-arms only while the chip is visible (see publish); a tick is
         * just a poke — the process itself runs on RP behind the boot guard.
         */
        private final Timer poll = new Timer(30_000, e -> tick());
        private final Rack.Listener rackListener = new Rack.Listener() {
            @Override
            public void projectChanged() {
                onAim();
            }
        };

        GitStrip() {
            setLayout(new java.awt.FlowLayout(java.awt.FlowLayout.LEADING, 0, 0));
            setOpaque(false);
            chipLabel.setBorder(new org.nmox.studio.core.util.LeadingBorder(0, 8, 0, 0));
            chipLabel.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
            chipLabel.addMouseListener(new java.awt.event.MouseAdapter() {
                @Override
                public void mousePressed(java.awt.event.MouseEvent e) {
                    showChipMenu();
                }
            });
            add(chipLabel);
        }

        @Override
        public void addNotify() {
            super.addNotify();
            RackService.getDefault().getRack().addListener(rackListener);
            WorkspaceTrust.addGrantListener(onGrant);
            // pick up whatever is already aimed; GitChip's equality guard
            // makes the inevitable overlap with projectChanged events free
            onAim();
        }

        @Override
        public void removeNotify() {
            poll.stop();
            RackService.getDefault().getRack().removeListener(rackListener);
            WorkspaceTrust.removeGrantListener(onGrant);
            super.removeNotify();
        }

        /** Aim events land here; all file reads happen on RP, never the EDT. */
        private void onAim() {
            RP.post(() -> {
                File dir = RackService.getDefault().getRack().getProjectDir();
                boolean changed = chip.aim(dir);
                publish();
                if (changed) {
                    announceWaiting(chip, NOTICE, GitStrip::askTrust);
                    refreshCount();
                }
            });
        }

        /** A grant, through any door: the count this chip was waiting to take. */
        private final java.util.function.Consumer<File> onGrant = dir -> RP.post(() -> {
            chip.look(); // a folder beneath a home repository is, once trusted, a folder with no repository of its own
            publish(); // the tooltip stops saying it waits
            refreshCount();
        });

        /** Timer ticks poll only while the IDE window is actually active. */
        private void tick() {
            if (KeyboardFocusManager.getCurrentKeyboardFocusManager().getActiveWindow() == null) {
                return; // backgrounded IDE: the repo isn't going anywhere
            }
            RP.post(() -> {
                chip.look();
                publish(); // git's own refusal can come and go between ticks: the tooltip says the current one
                refreshCount();
            });
        }

        /**
         * The ONLY process spawn in the chip, and it starts with the boot
         * guard: no aim on a repo means no fork, ever — the v1.38.0 law.
         * Always called on RP (aim path, timer tick, and Refresh all post).
         */
        private void refreshCount() {
            if (!chip.mayRunProcess()) {
                return;
            }
            chip.refreshBranch(); // checkouts in a terminal move HEAD under us
            try {
                // v2 with --branch: the same one spawn also answers ahead/behind
                ProcessSupport.BoundedResult r = ProcessSupport.runBounded(
                        org.nmox.studio.core.util.GitFacts.own("status", "--porcelain=v2", "--branch"),
                        chip.aimedDir(), Duration.ofSeconds(5));
                if (r.ok()) {
                    chip.porcelain(r.stdout());
                }
                // a failed run keeps the branch showing without a count —
                // better no number than a stale or invented one
            } catch (IOException ex) {
                // git binary missing entirely: same policy, branch only
            }
            publish();
        }

        /** A verb that needs git was asked for and git may not run here: say so when the reason is trust. */
        private void saysWhyNot() {
            String why = whyNot(chip);
            if (why != null) {
                status(why);
            }
        }

        /** The menu's first row in an untrusted repository: the Workspace Trust question, then the count. */
        private void askTrust() {
            File folder = chip.folderToAsk();
            if (folder != null) {
                // a yes reaches onGrant, as a yes through any other door does:
                // the count is taken there, once. Git alone was asked for here, so what
                // lies above the folder is not asked about (3.23.0)
                WorkspaceTrust.requestTrustHere(folder);
            } else {
                saysWhyNot();
            }
        }

        /**
         * The notice's click: the question about the repository the notice
         * NAMED, which need not be the one aimed by the time it is clicked.
         * A yes reaches the chip, and everything else that waits, through
         * the grant listeners.
         */
        private static void askTrust(File root) {
            WorkspaceTrust.requestTrust(root);
        }

        /** Marshal the chip's current answer onto the EDT; arm/disarm the poll. */
        private void publish() {
            String label = chip.label();
            String spoken = chip.spokenName();
            File root = chip.repoRoot();
            boolean waiting = chip.waitsForTrust();
            String gitSaid = chip.gitSaid();
            javax.swing.SwingUtilities.invokeLater(() -> {
                chipLabel.setText(PlainText.plain(label == null ? "" : label));
                chipLabel.getAccessibleContext().setAccessibleName(spoken);
                chipLabel.setFocusable(label != null);
                // the tooltip MEANS its <br>; the repo path and git's own line are the external pieces and ride
                // PLAIN-TOOLTIP-EXEMPT: PlainText.escape (a directory can be named <img src=…>)
                chipLabel.setToolTipText(label == null ? null
                        : gitSaid != null ? Bundle.GitStatusLine_chipTooltipGitSaid(
                                PlainText.escape(String.valueOf(root)), PlainText.escape(gitSaid))
                        : waiting ? Bundle.GitStatusLine_chipTooltipWaiting(PlainText.escape(String.valueOf(root)))
                        : Bundle.GitStatusLine_chipTooltip(PlainText.escape(String.valueOf(root))));
                if (label != null && isDisplayable()) {
                    if (!poll.isRunning()) {
                        poll.start();
                    }
                } else {
                    poll.stop();
                }
            });
        }

        // The git module's layer registers exactly these .instance files
        // (pinned from git-layer.xml); resolved via FileUtil.getConfigFile
        // so a missing git module degrades to the Team-menu message.
        private static final String STATUS_INSTANCE =
                "Actions/Git/org-netbeans-modules-git-ui-status-StatusAction.instance";
        private static final String DIFF_INSTANCE =
                "Actions/Git/org-netbeans-modules-git-ui-diff-DiffAction.instance";
        private static final String ANNOTATE_INSTANCE =
                "Actions/Git/org-netbeans-modules-git-ui-blame-AnnotateAction.instance";
        // 3.2.0: VS Code's branch name on the status bar opens a branch
        // picker, and its source-control view commits; the chip reaches the
        // git module's own two dialogs the same way it reaches Show Changes
        private static final String SWITCH_INSTANCE =
                "Actions/Git/org-netbeans-modules-git-ui-checkout-SwitchBranchAction.instance";
        private static final String COMMIT_INSTANCE =
                "Actions/Git/org-netbeans-modules-git-ui-commit-CommitAction.instance";
        // the chip's ↑/↓ say what there is to push and pull; these are the doors
        private static final String PULL_INSTANCE =
                "Actions/Git/org-netbeans-modules-git-ui-fetch-PullAction.instance";
        private static final String PUSH_INSTANCE =
                "Actions/Git/org-netbeans-modules-git-ui-push-PushAction.instance";

        /**
         * Pull Requests (competitive-lens R6): lists the repo's open
         * PRs via the USER'S OWN gh CLI — their auth, their config; the
         * product never holds a forge token. Fixed-argv read-only spawn
         * behind the structural mayRunProcess guard; every refusal
         * speaks (no gh, no auth, not a GitHub repo — gh's own first
         * error line is the honest message).
         */
        private void showPullRequests() {
            if (!chip.mayRunProcess()) {
                saysWhyNot();
                return;
            }
            File dir = chip.aimedDir(); // the folder the guard above answered for, not whatever the rack aims at by now
            if (dir == null) {
                org.openide.awt.StatusDisplayer.getDefault()
                        .setStatusText(Bundle.GitStatusLine_aimFirst());
                return;
            }
            RP.post(() -> {
                org.nmox.studio.core.process.ProcessSupport.BoundedResult r;
                try {
                    r = org.nmox.studio.core.process.ProcessSupport.runBounded(
                            java.util.List.of("gh", "pr", "list", "--limit",
                                    String.valueOf(org.nmox.studio.rack.engine
                                            .GitPulls.LIMIT),
                                    "--json", "number,title,author,headRefName,url"),
                            dir, java.time.Duration.ofSeconds(10));
                } catch (java.io.IOException ex) {
                    status(Bundle.GitStatusLine_ghNotFound());
                    return;
                }
                if (r.exitCode() != 0) {
                    String first = (r.stderr() == null ? "" : r.stderr())
                            .lines().findFirst().orElse(Bundle.GitStatusLine_exitCode(String.valueOf(r.exitCode())));
                    status(Bundle.GitStatusLine_ghListFailed(first));
                    return;
                }
                java.util.List<org.nmox.studio.rack.engine.GitPulls.Pull> pulls;
                try {
                    pulls = org.nmox.studio.rack.engine.GitPulls.parse(r.stdout());
                } catch (RuntimeException notJson) {
                    status(Bundle.GitStatusLine_ghNotPrList());
                    return;
                }
                java.awt.EventQueue.invokeLater(() -> showPullsDialog(pulls));
            });
        }

        private void showPullsDialog(
                java.util.List<org.nmox.studio.rack.engine.GitPulls.Pull> pulls) {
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
                    scroll, Bundle.GitStatusLine_pullsDialogTitle(),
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
                showReviewThreads(pull);
            } else if (checkout.equals(choice)) {
                checkoutPull(pull);
            }
        }

        /**
         * Review Threads (v2.62.0): the PR's review comments through the
         * user's own gh — fixed argv, bounded, parsed by the pure
         * GitReviews (cap + body clip), shown as TEXT in a text area so a
         * body that begins with {@code <html>} stays characters (the
         * v1.306.0 html-render class). Read-only: nothing is posted.
         */
        private void showReviewThreads(org.nmox.studio.rack.engine.GitPulls.Pull pull) {
            // the v1.40.0 boot law, stated structurally at every spawn
            if (!chip.mayRunProcess()) {
                saysWhyNot();
                return;
            }
            java.io.File dir = chip.aimedDir(); // the folder the guard above answered for
            if (dir == null) {
                status(Bundle.GitStatusLine_aimFirst());
                return;
            }
            RP.post(() -> {
                org.nmox.studio.core.process.ProcessSupport.BoundedResult r;
                try {
                    r = org.nmox.studio.core.process.ProcessSupport.runBounded(
                            java.util.List.of("gh", "api",
                                    "repos/{owner}/{repo}/pulls/" + pull.number() + "/comments"),
                            dir, java.time.Duration.ofSeconds(15));
                } catch (java.io.IOException ex) {
                    status(Bundle.GitStatusLine_ghNotFound());
                    return;
                }
                if (r.exitCode() != 0) {
                    String first = (r.stderr() == null ? "" : r.stderr())
                            .lines().findFirst().orElse(Bundle.GitStatusLine_exitCode(String.valueOf(r.exitCode())));
                    status(Bundle.GitStatusLine_ghThreadsFailed(first));
                    return;
                }
                java.util.List<org.nmox.studio.rack.engine.GitReviews.Comment> comments;
                try {
                    comments = org.nmox.studio.rack.engine.GitReviews.parse(r.stdout());
                } catch (RuntimeException ex) {
                    status(Bundle.GitStatusLine_ghNotCommentList());
                    return;
                }
                if (comments.isEmpty()) {
                    status(Bundle.GitStatusLine_noReviewComments(String.valueOf(pull.number())));
                    return;
                }
                boolean truncated = org.nmox.studio.rack.engine.GitReviews.truncated(r.stdout());
                String text = org.nmox.studio.rack.engine.GitReviews.render(comments)
                        + (truncated ? "\n\n" + Bundle.GitStatusLine_showingFirstComments(
                                String.valueOf(org.nmox.studio.rack.engine.GitReviews.LIMIT)) : "");
                java.awt.EventQueue.invokeLater(() -> {
                    javax.swing.JTextArea area = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new javax.swing.JTextArea(text, 24, 80));
                    area.setEditable(false);
                    area.setLineWrap(true);
                    area.setWrapStyleWord(true);
                    area.getAccessibleContext().setAccessibleName(
                            Bundle.GitStatusLine_threadsAreaName(String.valueOf(pull.number())));
                    org.openide.DialogDisplayer.getDefault().notify(new org.openide.NotifyDescriptor(
                            new javax.swing.JScrollPane(area),
                            Bundle.GitStatusLine_threadsDialogTitle(String.valueOf(pull.number()), pull.title()),
                            org.openide.NotifyDescriptor.DEFAULT_OPTION,
                            org.openide.NotifyDescriptor.PLAIN_MESSAGE,
                            new Object[]{Bundle.GitStatusLine_close()}, Bundle.GitStatusLine_close()));
                });
            });
        }

        /**
         * Checkout (v2.62.0): {@code gh pr checkout N} in the aimed repo —
         * the one verb on the chip that MOVES the working tree, so it sits
         * behind two guards in order: the pure GitCheckoutGuard refuses a
         * tree with uncommitted changes out loud (a checkout never carries
         * or clobbers work — untracked files alone are allowed, git leaves
         * them in place), then a safe-default confirm names the branch
         * (Enter = No, the v1.98.0 idiom). The chip refreshes afterwards.
         */
        private void checkoutPull(org.nmox.studio.rack.engine.GitPulls.Pull pull) {
            // the v1.40.0 boot law, stated structurally at every spawn
            if (!chip.mayRunProcess()) {
                saysWhyNot();
                return;
            }
            java.io.File dir = chip.aimedDir(); // the folder the guard above answered for
            if (dir == null) {
                status(Bundle.GitStatusLine_aimFirst());
                return;
            }
            RP.post(() -> {
                org.nmox.studio.core.process.ProcessSupport.BoundedResult st;
                try {
                    st = org.nmox.studio.core.process.ProcessSupport.runBounded(
                            org.nmox.studio.core.util.GitFacts.own("status", "--porcelain"),
                            dir, java.time.Duration.ofSeconds(10));
                } catch (java.io.IOException ex) {
                    status(Bundle.GitStatusLine_gitNotFoundCheckout());
                    return;
                }
                if (st.exitCode() != 0) {
                    status(Bundle.GitStatusLine_gitStatusFailedCheckout());
                    return;
                }
                org.nmox.studio.rack.engine.GitCheckoutGuard.Verdict verdict =
                        org.nmox.studio.rack.engine.GitCheckoutGuard.judge(st.stdout(),
                                org.nmox.studio.core.util.GitFacts.inProgress(
                                        org.nmox.studio.core.util.GitFacts.repoRoot(dir)));
                if (!verdict.allowed()) {
                    status(Bundle.GitStatusLine_checkoutRefused(verdict.reason()));
                    return;
                }
                java.awt.EventQueue.invokeLater(() -> {
                    String note = verdict.reason().isBlank() ? "" : "\n\n" + verdict.reason();
                    org.openide.NotifyDescriptor confirm = new org.openide.NotifyDescriptor(
                            Bundle.GitStatusLine_checkoutConfirm(String.valueOf(pull.number()), pull.branch(), note),
                            Bundle.GitStatusLine_checkoutTitle(),
                            org.openide.NotifyDescriptor.YES_NO_OPTION,
                            org.openide.NotifyDescriptor.QUESTION_MESSAGE,
                            new Object[]{org.openide.NotifyDescriptor.YES_OPTION,
                                org.openide.NotifyDescriptor.NO_OPTION},
                            org.openide.NotifyDescriptor.NO_OPTION);
                    if (org.openide.DialogDisplayer.getDefault().notify(confirm)
                            != org.openide.NotifyDescriptor.YES_OPTION) {
                        status(Bundle.GitStatusLine_checkoutCancelled());
                        return;
                    }
                    RP.post(() -> {
                        org.nmox.studio.core.process.ProcessSupport.BoundedResult co;
                        try {
                            co = org.nmox.studio.core.process.ProcessSupport.runBounded(
                                    java.util.List.of("gh", "pr", "checkout",
                                            String.valueOf(pull.number())),
                                    dir, java.time.Duration.ofSeconds(60));
                        } catch (java.io.IOException ex) {
                            status(Bundle.GitStatusLine_ghNotFoundCheckout());
                            return;
                        }
                        if (co.exitCode() != 0) {
                            String first = (co.stderr() == null ? "" : co.stderr())
                                    .lines().findFirst().orElse(Bundle.GitStatusLine_exitCode(String.valueOf(co.exitCode())));
                            // gh can die AFTER staging the PR's files (measured on a
                            // shallow clone: "cannot set up tracking information") —
                            // a tree the guard proved clean must not stay dirty from
                            // an attempt the user never saw succeed; HEAD is unchanged,
                            // so reset --hard restores exactly the pre-attempt tracked
                            // state and never touches untracked files
                            String after = porcelain(dir);
                            if (org.nmox.studio.rack.engine.GitCheckoutGuard
                                    .leftoversToRestore(st.stdout(), after)) {
                                try {
                                    org.nmox.studio.core.process.ProcessSupport.runBounded(
                                            org.nmox.studio.core.util.GitFacts.own("reset", "--hard"),
                                            dir, java.time.Duration.ofSeconds(30));
                                    first += Bundle.GitStatusLine_leftoversReset();
                                } catch (java.io.IOException ex) {
                                    first += Bundle.GitStatusLine_leftoversStaged();
                                }
                                java.awt.EventQueue.invokeLater(() -> refreshCount());
                            }
                            status(Bundle.GitStatusLine_ghCheckoutFailed(String.valueOf(pull.number()), first));
                            return;
                        }
                        status(Bundle.GitStatusLine_checkedOut(String.valueOf(pull.number()), pull.branch()));
                        java.awt.EventQueue.invokeLater(() -> refreshCount());
                    });
                });
            });
        }

        /**
         * Draft Commit Message with KVASIR: the STAGED diff (fixed-argv
         * read-only git spawn, the GitFacts family — no project code
         * executes, so no trust gate) goes to the API behind the key
         * gate and its OWN consent kind (a diff is a new disclosure
         * class — neither the failure context nor a selection), and the
         * draft lands in an EDITABLE dialog. Nothing here ever runs
         * git commit — the user does the committing.
         */
        private void draftCommitMessage() {
            // the v1.40.0 boot law, stated structurally: every spawn in
            // this chip sits behind mayRunProcess (the menu already
            // requires a visible chip, but the gate reads guards, not
            // reachability)
            if (!chip.mayRunProcess()) {
                saysWhyNot();
                return;
            }
            File dir = chip.aimedDir(); // the folder the guard above answered for, not whatever the rack aims at by now
            if (dir == null) {
                org.openide.awt.StatusDisplayer.getDefault()
                        .setStatusText(Bundle.GitStatusLine_aimFirst());
                return;
            }
            RP.post(() -> {
                org.nmox.studio.core.process.ProcessSupport.BoundedResult stat;
                org.nmox.studio.core.process.ProcessSupport.BoundedResult diff;
                try {
                    stat = org.nmox.studio.core.process.ProcessSupport.runBounded(
                            org.nmox.studio.core.util.GitFacts.own("diff", "--staged", "--stat"),
                            dir, java.time.Duration.ofSeconds(5));
                    diff = org.nmox.studio.core.process.ProcessSupport.runBounded(
                            org.nmox.studio.core.util.GitFacts.own("diff", "--staged"),
                            dir, java.time.Duration.ofSeconds(5));
                } catch (java.io.IOException ex) {
                    status(Bundle.GitStatusLine_diffReadFailed(ex.getMessage()));
                    return;
                }
                if (stat.exitCode() != 0 || diff.exitCode() != 0) {
                    status(Bundle.GitStatusLine_notARepo());
                    return;
                }
                String rawDiff = diff.stdout();
                if (rawDiff == null || rawDiff.isBlank()) {
                    status(Bundle.GitStatusLine_nothingStaged());
                    return;
                }
                org.nmox.studio.rack.engine.KvasirCommitEngine engine =
                        new org.nmox.studio.rack.engine.KvasirCommitEngine(
                                new org.nmox.studio.rack.engine.KvasirClient(),
                                KvasirKeys::read,
                                project -> KvasirConsent.requestKindConsent("git.diff",
                                        Bundle.GitStatusLine_diffConsentDetail(project,
                                                String.valueOf(org.nmox.studio.rack.engine
                                                        .KvasirCommitMessage.MAX_DIFF_CHARS))));
                org.nmox.studio.rack.engine.KvasirCommitEngine.Draft drafted =
                        engine.draft(dir.getName(), stat.stdout(), rawDiff,
                                AskKvasirModel.chosen());
                if (drafted.status() != org.nmox.studio.rack.engine
                        .KvasirCommitEngine.Status.DRAFTED) {
                    status(drafted.message());
                    return;
                }
                java.awt.EventQueue.invokeLater(() -> showDraft(drafted.message()));
            });
        }

        /** Porcelain of the aimed tree after an attempt; "" when git cannot answer. */
        private static String porcelain(java.io.File dir) {
            try {
                org.nmox.studio.core.process.ProcessSupport.BoundedResult r =
                        org.nmox.studio.core.process.ProcessSupport.runBounded(
                                org.nmox.studio.core.util.GitFacts.own("status", "--porcelain"),
                                dir, java.time.Duration.ofSeconds(10));
                return r.exitCode() == 0 && r.stdout() != null ? r.stdout() : "";
            } catch (java.io.IOException ex) {
                return "";
            }
        }

        private static void status(String message) {
            java.awt.EventQueue.invokeLater(() -> org.openide.awt
                    .StatusDisplayer.getDefault().setStatusText(org.nmox.studio.core.util.PlainStatus.text(message)));
        }

        /** The editable draft — Copy puts it on the clipboard; never commits. */
        private void showDraft(String message) {
            javax.swing.JTextArea area = org.nmox.studio.core.util.TextDirection.followsReader(new javax.swing.JTextArea(message, 12, 72));
            area.setLineWrap(true);
            area.setWrapStyleWord(true);
            area.setFont(new java.awt.Font(java.awt.Font.MONOSPACED,
                    java.awt.Font.PLAIN, 12));
            area.getAccessibleContext().setAccessibleName(Bundle.GitStatusLine_draftAreaName());
            javax.swing.JPanel panel = new javax.swing.JPanel(new java.awt.BorderLayout(0, 6));
            panel.add(new javax.swing.JLabel(
                    Bundle.GitStatusLine_draftHint()),
                    java.awt.BorderLayout.NORTH);
            panel.add(new javax.swing.JScrollPane(area), java.awt.BorderLayout.CENTER);
            Object copy = Bundle.GitStatusLine_copy();
            Object close = Bundle.GitStatusLine_close();
            org.openide.NotifyDescriptor nd = new org.openide.NotifyDescriptor(panel,
                    Bundle.GitStatusLine_draftTitle(),
                    org.openide.NotifyDescriptor.DEFAULT_OPTION,
                    org.openide.NotifyDescriptor.PLAIN_MESSAGE,
                    new Object[]{copy, close}, copy);
            if (copy.equals(org.openide.DialogDisplayer.getDefault().notify(nd))) {
                java.awt.Toolkit.getDefaultToolkit().getSystemClipboard()
                        .setContents(new java.awt.datatransfer
                                .StringSelection(area.getText()), null);
                org.openide.awt.StatusDisplayer.getDefault()
                        .setStatusText(Bundle.GitStatusLine_draftCopied());
            }
        }

        /** Click → the platform git module's own windows, plus a manual Refresh. */
        private void showChipMenu() {
            if (!chip.visible()) {
                return;
            }
            JPopupMenu menu = new JPopupMenu();
            String why = whyNot(chip);
            if (why != null) {
                // nothing here has run git in this folder; the first row is the question (3.5.7),
                // or, where no yes would change anything, the reason in words (3.17.0)
                boolean asks = chip.folderToAsk() != null;
                // a folder's path and git's own line are not the product's text: plain characters, whatever they spell
                JMenuItem trust = new JMenuItem(PlainText.plain(asks
                        ? Bundle.WorkspaceTrust_trustWorkspace() + "\u2026" : why));
                trust.setEnabled(asks);
                trust.addActionListener(e -> askTrust());
                menu.add(trust);
                menu.addSeparator();
            }
            // Context-aware verbs (v1.45.0, ledger 29): with the studios now
            // publishing the aimed DataFolder node as the global selection,
            // the git NodeActions finally have real context — the chip hands
            // them the SAME node explicitly via createContextAwareInstance,
            // so they work even when a non-publishing window is active.
            JMenuItem switchBranch = new JMenuItem(Bundle.GitStatusLine_switchBranch());
            switchBranch.addActionListener(e -> runGitAction(SWITCH_INSTANCE, Bundle.GitStatusLine_switchBranch(), null));
            menu.add(switchBranch);
            JMenuItem commit = new JMenuItem(Bundle.GitStatusLine_commit());
            commit.addActionListener(e -> runGitAction(COMMIT_INSTANCE, Bundle.GitStatusLine_commit(), null));
            menu.add(commit);
            JMenuItem pull = new JMenuItem(Bundle.GitStatusLine_pull());
            pull.addActionListener(e -> runGitAction(PULL_INSTANCE, Bundle.GitStatusLine_pull(), null));
            menu.add(pull);
            JMenuItem push = new JMenuItem(Bundle.GitStatusLine_push());
            push.addActionListener(e -> runGitAction(PUSH_INSTANCE, Bundle.GitStatusLine_push(), null));
            menu.add(push);
            menu.addSeparator();
            JMenuItem changes = new JMenuItem(Bundle.GitStatusLine_showChanges());
            changes.addActionListener(e -> runGitAction(STATUS_INSTANCE, Bundle.GitStatusLine_showChanges(), null));
            menu.add(changes);
            JMenuItem diff = new JMenuItem(Bundle.GitStatusLine_diffProject());
            diff.addActionListener(e -> runGitAction(DIFF_INSTANCE, Bundle.GitStatusLine_diffProject(), null));
            menu.add(diff);
            JMenuItem annotate = new JMenuItem(Bundle.GitStatusLine_annotate());
            annotate.addActionListener(e -> {
                // registry read must happen on the EDT, before RP work
                File editorFile = currentEditorFile();
                if (editorFile == null) {
                    teamMenuFallback(Bundle.GitStatusLine_annotate(), Bundle.GitStatusLine_whyNoEditorFile());
                    return;
                }
                runGitAction(ANNOTATE_INSTANCE, Bundle.GitStatusLine_annotate(), editorFile);
            });
            menu.add(annotate);
            JMenuItem history = new JMenuItem(Bundle.GitStatusLine_history());
            history.addActionListener(e -> openHistory());
            menu.add(history);
            JMenuItem pulls = new JMenuItem(Bundle.GitStatusLine_pullRequests());
            pulls.addActionListener(e -> showPullRequests());
            menu.add(pulls);
            // 3.2.0: GitHub's own New Pull Request page for the branch the
            // chip names — the step after the push, one click from where the
            // branch is shown
            JMenuItem newPull = new JMenuItem(org.nmox.studio.core.util.PlainText.plain(GitHubLinks.newPullRequestLabel()));
            newPull.addActionListener(e -> {
                java.io.File dir = RackService.getDefault().getRack().getProjectDir();
                if (dir != null) {
                    GitHubLinks.openPullRequest(dir);
                }
            });
            menu.add(newPull);
            menu.addSeparator();
            JMenuItem draft = new JMenuItem(Bundle.GitStatusLine_draftCommit());
            draft.addActionListener(e -> draftCommitMessage());
            menu.add(draft);
            menu.addSeparator();
            JMenuItem refresh = new JMenuItem(Bundle.GitStatusLine_refresh());
            refresh.addActionListener(e -> RP.post(this::refreshCount));
            menu.add(refresh);
            menu.show(chipLabel, 0, -menu.getPreferredSize().height);
        }

        /**
         * Runs one of the git module's registered actions against an explicit
         * context: the aimed project's DataFolder node (the same node the
         * studios publish) or, for Annotate, the current editor file's node.
         * File/DataObject resolution runs on RP (disk IO); the action itself
         * is created, enablement-checked and performed on the EDT. A context
         * the action refuses falls back to an honest status message naming
         * the Team menu — never a silent no-op.
         */
        private void runGitAction(String instancePath, String verb, File focusFile) {
            performGitAction(RP, chipLabel, instancePath, verb, focusFile);
        }

        /** {@link #runGitAction}'s body, on a caller's lane and naming a caller's source. */
        static void performGitAction(RequestProcessor lane, Object source,
                String instancePath, String verb, File focusFile) {
            lane.post(() -> {
                Lookup context = contextFor(focusFile);
                FileObject member = ANNOTATE_INSTANCE.equals(instancePath) ? groupMember(focusFile) : null;
                javax.swing.SwingUtilities.invokeLater(() -> {
                    if (member != null) {
                        annotateMember(member, focusFile, verb);
                        return;
                    }
                    if (context == null) {
                        teamMenuFallback(verb, Bundle.GitStatusLine_whyNoFolder());
                        return;
                    }
                    Action action = resolveGitAction(instancePath, context);
                    if (action == null || !action.isEnabled()) {
                        teamMenuFallback(verb, action == null
                                ? Bundle.GitStatusLine_whyNoGitModule()
                                : Bundle.GitStatusLine_whyRejectedContext());
                        return;
                    }
                    action.actionPerformed(new ActionEvent(source,
                            ActionEvent.ACTION_PERFORMED, verb));
                });
            });
        }

        /**
         * Node + DataObject + FileObject for {@code focusFile} (or the aimed
         * project dir when null) — every lookup shape the git actions' vcs
         * context extraction accepts. Runs on RP: DataObject.find touches disk.
         */
        private static Lookup contextFor(File focusFile) {
            try {
                FileObject fo = focusFile != null
                        ? FileUtil.toFileObject(FileUtil.normalizeFile(focusFile))
                        : projectContext();
                if (fo == null) {
                    return null;
                }
                DataObject dob = DataObject.find(fo);
                return Lookups.fixed(dob.getNodeDelegate(), dob, fo);
            } catch (IOException | RuntimeException ex) {
                return null;
            }
        }

        /**
         * {@code file} when it is one of several files of one DataObject and
         * not its primary; null otherwise. The git module's Annotate reads its
         * context's NODE and takes the node's primary file (its bytecode), so
         * a group node would annotate the primary whichever member is on
         * screen. No DataObject of this platform groups editable files today
         * (see {@code EditedFile}); the branch is the rule for one that does.
         * Runs on RP.
         */
        static FileObject groupMember(File file) {
            try {
                FileObject fo = file == null ? null : FileUtil.toFileObject(FileUtil.normalizeFile(file));
                if (fo == null) {
                    return null;
                }
                DataObject dob = DataObject.find(fo);
                return dob.files().size() > 1 && !fo.equals(dob.getPrimaryFile()) ? fo : null;
            } catch (IOException | RuntimeException ex) {
                return null;
            }
        }

        /**
         * Annotates a group member in its own open editor through the
         * module's public {@code AnnotateAction.showAnnotations(pane, file,
         * revision)} — the call its own action makes once it has a pane,
         * with {@code null} for the working copy. On the EDT.
         */
        private static void annotateMember(FileObject member, File file, String verb) {
            javax.swing.JEditorPane pane = null;
            for (TopComponent tc : TopComponent.getRegistry().getOpened()) {
                if (member.equals(EditorTabs.fileOf(tc))) {
                    org.openide.text.CloneableEditorSupport.Pane p = tc instanceof org.openide.text.CloneableEditorSupport.Pane own
                            ? own : tc.getLookup().lookup(org.openide.text.CloneableEditorSupport.Pane.class);
                    pane = p == null ? null : p.getEditorPane();
                    if (pane != null) {
                        break;
                    }
                }
            }
            if (pane == null) {
                teamMenuFallback(verb, Bundle.GitStatusLine_whyNoEditorFile());
                return;
            }
            Object action = rawGitAction(ANNOTATE_INSTANCE);
            try {
                if (action == null) {
                    throw new NoSuchMethodException("no AnnotateAction");
                }
                action.getClass().getMethod("showAnnotations", javax.swing.JEditorPane.class, File.class,
                        String.class).invoke(action, pane, FileUtil.normalizeFile(file), null);
            } catch (ReflectiveOperationException | RuntimeException ex) {
                teamMenuFallback(verb, Bundle.GitStatusLine_whyNoGitModule());
            }
        }

        /** The registered action's own instance, unbound (not a context-aware copy); null when absent. */
        private static Object rawGitAction(String instancePath) {
            try {
                FileObject cfg = FileUtil.getConfigFile(instancePath);
                InstanceCookie cookie = cfg == null ? null
                        : DataObject.find(cfg).getLookup().lookup(InstanceCookie.class);
                return cookie == null ? null : cookie.instanceCreate();
            } catch (IOException | ClassNotFoundException | RuntimeException ex) {
                return null;
            }
        }

        /** The registered action, context-bound; null when the git module is absent. */
        private static Action resolveGitAction(String instancePath, Lookup context) {
            try {
                FileObject cfg = FileUtil.getConfigFile(instancePath);
                if (cfg == null) {
                    return null;
                }
                InstanceCookie cookie = DataObject.find(cfg).getLookup()
                        .lookup(InstanceCookie.class);
                Object instance = cookie != null ? cookie.instanceCreate() : null;
                if (instance instanceof ContextAwareAction caa) {
                    return caa.createContextAwareInstance(context);
                }
                return instance instanceof Action action ? action : null;
            } catch (IOException | ClassNotFoundException | RuntimeException ex) {
                return null;
            }
        }

        /** The honest refusal: name where the verb still works, never a dead click. */
        private static void teamMenuFallback(String verb, String why) {
            StatusDisplayer.getDefault().setStatusText(
                    org.nmox.studio.core.util.PlainStatus.text(Bundle.GitStatusLine_verbUnavailable(verb, why)));
        }

        /**
         * History opens through the git module's exported API
         * (org.netbeans.modules.git.api.Git.openSearchHistory) — the one
         * entry point that needs no selection. Reflection because the
         * package is friend-restricted at dependency-resolution time; the
         * system classloader still serves exported packages, and a missing
         * git module degrades to a status message, never a throw.
         */
        private void openHistory() {
            File root = GitFacts.repoRoot(RackService.getDefault().getRack().getProjectDir());
            if (root == null) {
                StatusDisplayer.getDefault().setStatusText(Bundle.GitStatusLine_noRepository());
                return;
            }
            try {
                ClassLoader system = Lookup.getDefault().lookup(ClassLoader.class);
                Class<?> git = Class.forName("org.netbeans.modules.git.api.Git", true, system);
                // second arg is a commit-ish, not a path — passing a path
                // makes jgit report "COMMIT [path] does not exist" (found live)
                git.getMethod("openSearchHistory", File.class, String.class)
                        .invoke(null, root, GitFacts.branch(root));
            } catch (ReflectiveOperationException | RuntimeException ex) {
                StatusDisplayer.getDefault().setStatusText(
                        Bundle.GitStatusLine_historyUnavailable(ex.getMessage()));
            }
        }

        /** The aimed project dir as a FileObject — the git actions read their root from it. */
        private static FileObject projectContext() {
            File dir = RackService.getDefault().getRack().getProjectDir();
            return FileUtil.toFileObject(FileUtil.normalizeFile(dir));
        }
    }

    /**
     * The file the user is editing right now — Annotate needs a concrete
     * file, not a folder. The status line is main-window chrome, not a
     * TopComponent, so clicking the chip does NOT deactivate the editor:
     * the activated TC is usually still it. Falls back to any showing
     * editor tab; null when nothing qualifies. EDT only (registry reads).
     */
    static File currentEditorFile() {
        File activated = fileOf(TopComponent.getRegistry().getActivated());
        if (activated != null) {
            return activated;
        }
        for (TopComponent tc : TopComponent.getRegistry().getOpened()) {
            if (tc.isShowing()
                    && org.openide.windows.WindowManager.getDefault()
                            .isOpenedEditorTopComponent(tc)) {
                File f = fileOf(tc);
                if (f != null) {
                    return f;
                }
            }
        }
        return null;
    }

    /** The TC's file on disk, or null (welcome tabs, studios, unsaved buffers). */
    static File fileOf(TopComponent tc) {
        if (tc == null) {
            return null;
        }
        org.openide.filesystems.FileObject fo = EditorTabs.fileOf(tc);
        return fo == null ? null : FileUtil.toFile(fo);
    }
}
