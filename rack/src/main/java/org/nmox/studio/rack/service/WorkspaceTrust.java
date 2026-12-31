package org.nmox.studio.rack.service;

import org.nmox.studio.core.trust.TrustRule;
import org.nmox.studio.core.trust.TrustRule.Above;
import org.nmox.studio.core.trust.TrustRule.Start;
import org.nmox.studio.core.trust.TrustRule.StartAnswer;
import org.nmox.studio.core.util.PlainText;
import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;

/**
 * Workspace Trust as the person meets it: the question, its words, and why
 * nothing was started. Whether a tool may be started, and what is stored of
 * the answers, is {@link TrustRule}'s, in {@code core}, and this class hands
 * those questions on, so that whoever asks the person has one name to call.
 */
@org.openide.util.NbBundle.Messages({
    "# {0} - the folder a tool was to be started in, a path",
    "WorkspaceTrust_gone=Nothing was started in {0}: this folder is a link that leads nowhere, or it cannot be read.",
    "# {0} - the folder a tool was to be started in, a path. Said on the status line after the person answered the question with the button Keep Safe.",
    "WorkspaceTrust_keptSafe=Nothing was started in {0}: you chose Keep Safe. Start it again to be asked again.",
    "WorkspaceTrust_message=<html><b>Do you trust the files in this folder?</b><br><br>Running this project''s tasks — npm installs, watchers, database<br>scripts, compilers — executes its code on your machine.<br><br>Project: <code>{0}</code></html>",
    "# {0} - the folder asked about, a path; {1} - the folder that is open, a path. Asked when the open folder is part of a git repository whose top folder is {0}.",
    "WorkspaceTrust_messageAround=<html><b>Do you trust the files in this folder?</b><br><br>The folder you opened, <code>{1}</code>, is part of the git<br>repository kept here. Tools started in your folder read this whole<br>repository''s settings, and those can name programs to run.<br><br>Repository: <code>{0}</code></html>",
    "# {0} - the folder asked about, a path; {1} - the folder its git repository is kept in, a path. Asked for a linked git worktree: Trust Workspace covers both folders.",
    "WorkspaceTrust_messageKept=<html><b>Do you trust the files in these two folders?</b><br><br>This folder keeps its git repository in another folder. Tools started<br>here read the settings of both, and those can name programs to run.<br><br>Folder: <code>{0}</code><br>Its repository: <code>{1}</code><br><br>One answer covers both.</html>",
    "# {0} - the folder, a path. File, New Project… and Open Folder… are the menu and its two items, as the bundles of the ui module name them.",
    "WorkspaceTrust_notOffered=Nothing is started in {0}. That folder holds your other projects, so it is never trusted as a whole. Open one project instead: File \u25b8 New Project\u2026 or File \u25b8 Open Folder\u2026",
    "# {0} - the folder a tool was to start in, a path; {1} - where its git repository is kept, a path",
    "WorkspaceTrust_outside=Nothing is started in {0}: its git repository is kept in {1}, which you have not trusted. Open {1} and trust it, or open a folder that has a repository of its own.",
    "# {0} - the folder a tool was to start in, a path; {1} - where its git repository is kept, a path: the home folder or one above it",
    "WorkspaceTrust_outsideNever=Nothing is started in {0}: its git repository is kept in {1}, and that folder is never trusted as a whole. Open a folder that has a repository of its own.",
    "# {0} - the folder a tool was to start in, a path; {1} - the name of the folder with the odd character in it",
    "WorkspaceTrust_rename=Nothing is started in {0}: the folder name \u201c{1}\u201d has a colon, a semicolon or a line break in it, and git cannot be used safely there. Rename that folder, then open the project again.",
    "# {0} - the folder a tool was to start in, a path; {1} - the top folder of the git repository it is part of, a path",
    "WorkspaceTrust_around=Nothing is started in {0}: it is part of the git repository at {1}, which you have not trusted.",
    "# {0} - the folder, a path",
    "WorkspaceTrust_unsure=Nothing is started in {0}: git did not say where this folder\u2019s repository is. Try again.",
    "# {0} - the folder, a path",
    "WorkspaceTrust_notYet=Still checking {0}. Try again in a moment.",
    "# {0} - the folder a tool was to be started in, a path",
    "# {1} - lines the program makes: each folder above it, a path, and beneath that the names of the files found there",
    "WorkspaceTrust_messageAbove=<html><b>Do you trust these files above your folder?</b><br><br>Tools look for programs and settings in the folders above the one<br>they start in. Here they would take these, and that can run code:<br><br>{1}<br>Your folder: <code>{0}</code><br><br>A yes covers what is listed here and nothing else in those folders.</html>",
    "WorkspaceTrust_aboveUnreadable=something that cannot be read",
    "# The button that says yes to the question WorkspaceTrust_messageAbove",
    "WorkspaceTrust_allowAbove=Allow These",
    "# {0} - the folder a tool was to start in, a path",
    "# {1} - names of files",
    "# {2} - the folder above it that holds them, a path",
    "WorkspaceTrust_above=Nothing is started in {0}: tools there would also take {1} from {2}, a folder above it, and you have not been asked about that. Start a tool there yourself to be asked.",
    "WorkspaceTrust_trustWorkspace=Trust Workspace",
    "WorkspaceTrust_keepSafe=Keep Safe",
    "WorkspaceTrust_title=Workspace Trust"
})
public final class WorkspaceTrust {

    static {
        TrustRule.whenForgotten(SpokenRefusal::pressed);
    }

    private WorkspaceTrust() {
    }

    // ---- the rule, handed on ----

    /** {@link TrustRule#isTrusted}. */
    public static boolean isTrusted(File dir) {
        return TrustRule.isTrusted(dir);
    }

    /** {@link TrustRule#trust}: stores the person's yes. */
    public static boolean trust(File dir) {
        return TrustRule.trust(dir);
    }

    /** {@link TrustRule#trustedFolders}. */
    public static List<File> trustedFolders() {
        return TrustRule.trustedFolders();
    }

    /** {@link TrustRule#allowAbove}: stores the person's yes to what was shown. */
    public static void allowAbove(File dir, List<Above> shown) {
        TrustRule.allowAbove(dir, shown);
    }

    /** {@link TrustRule#allowedAbove}. */
    public static boolean allowedAbove(File folder) {
        return TrustRule.allowedAbove(folder);
    }

    /** {@link TrustRule#versionChosenAbove}. */
    public static boolean versionChosenAbove(File dir) {
        return TrustRule.versionChosenAbove(dir);
    }

    /** {@link TrustRule#addGrantListener}. */
    public static void addGrantListener(java.util.function.Consumer<File> listener) {
        TrustRule.addGrantListener(listener);
    }

    /** {@link TrustRule#removeGrantListener}. */
    public static void removeGrantListener(java.util.function.Consumer<File> listener) {
        TrustRule.removeGrantListener(listener);
    }

    /** {@link TrustRule#mayStart}. */
    public static boolean mayStart(File folder) {
        return TrustRule.mayStart(folder);
    }

    /** {@link TrustRule#mayStartHere}. */
    public static boolean mayStartHere(File folder) {
        return TrustRule.mayStartHere(folder);
    }

    /** {@link TrustRule#gitMayRun}. */
    public static boolean gitMayRun(File folder) {
        return TrustRule.gitMayRun(folder);
    }

    /** {@link TrustRule#forgetGitAnswers}. */
    public static void forgetGitAnswers() {
        TrustRule.forgetGitAnswers();
    }

    /** {@link TrustRule#start(File, boolean)}. */
    public static Start start(File folder, boolean fresh) {
        return TrustRule.start(folder, fresh);
    }

    /** {@link TrustRule#startAssuming}. */
    public static Start startAssuming(File folder, boolean fresh, File assumed) {
        return TrustRule.startAssuming(folder, fresh, assumed);
    }

    /** {@link TrustRule#startHere(File, boolean)}. */
    public static Start startHere(File folder, boolean fresh) {
        return TrustRule.startHere(folder, fresh);
    }

    /** {@link TrustRule#startHereAssuming}. */
    public static Start startHereAssuming(File folder, boolean fresh, File assumed) {
        return TrustRule.startHereAssuming(folder, fresh, assumed);
    }

    /** {@link TrustRule#setAside}. */
    public static List<File> setAside() {
        return TrustRule.setAside();
    }

    /** {@link TrustRule#neverOffered}. */
    public static boolean neverOffered(File folder) {
        return TrustRule.neverOffered(folder);
    }

    /** {@link TrustRule#isOwnFolder}. */
    public static boolean isOwnFolder(File folder) {
        return TrustRule.isOwnFolder(folder);
    }

    /** {@link TrustRule#isHome}. */
    public static boolean isHome(File folder) {
        return TrustRule.isHome(folder);
    }

    /**
     * Test hook: a new session with an empty trust state, WITHOUT touching
     * the developer's real grants (ledger 69). Public so cross-module tests
     * (the editor's LSP/Prettier trust gates) can seed and reset trust.
     */
    public static void clearForTest() {
        TrustAnswers.forgetForTest(); // no Keep Safe is remembered either
        TrustWithdrawal.forgetForTest();
        TrustRule.clearForTest();
    }

    // ---- the question ----


    /**
     * For a tool that a save or a timer wanted to start and that may ask
     * nobody: where {@code dir} is trusted and what lies above it is what
     * waits, says so on the status line, once until the next press.
     */
    public static void sayIfAbove(File dir) {
        Start start = start(dir, false);
        if (start.answer() == StartAnswer.ABOVE) {
            SpokenRefusal.refused(sentence(dir, start), true);
        }
    }

    /**
     * Whether a tool may be started in {@code dir}, asking the person
     * where a yes would make it so. THE door for everything outside the
     * rack's own devices: Run, a script, a schematic, a formatter's first
     * use, a debug session.
     *
     * <p>It is {@link #start} with the question attached. A folder already
     * trusted, whose repository is trusted too, answers yes without a
     * dialog. Where the answer is no and a yes cannot change it, nothing is
     * asked and the status line says why and what to do: the home folder
     * and the default workspace (a yes there would cover every clone
     * beneath), a folder whose repository is kept somewhere nobody trusted,
     * a git that did not answer.
     */
    public static boolean requestTrust(File dir) {
        if (dir == null) {
            return false;
        }
        String refused = askToStart(dir);
        if (refused != null) {
            SpokenRefusal.say(refused);
        }
        return refused == null;
    }

    /**
     * {@link #requestTrust} about the folder and its repository alone, and
     * not about what lies above them (3.23.0): for git, which takes nothing
     * from there, and for a device, which asks about what lies above itself
     * once this is answered.
     */
    public static boolean requestTrustHere(File dir) {
        if (dir == null) {
            return false;
        }
        String refused = askToStartHere(dir);
        if (refused != null) {
            SpokenRefusal.say(refused);
        }
        return refused == null;
    }

    /**
     * {@link #requestTrust} for a window that has a line of its own to say
     * the refusal on: null when a tool may start, else why not, as a
     * sentence.
     */
    public static String askToStart(File dir) {
        return whileAsking(dir, () -> ask(dir, true));
    }

    /** {@link #askToStart} for a tool that takes nothing from the folders above: {@code docker build} is handed one folder. */
    public static String askToStartHere(File dir) {
        return ask(dir, false);
    }

    private static String ask(File dir, boolean aboveToo) {
        Start start = null;
        File assumed = null;
        // each yes is followed by another look: the folder, the repository it is part of, what lies
        // above it, and what was put there while the question was up
        for (int look = 0; look < 5; look++) {
            start = aboveToo ? startAssuming(dir, true, assumed) : startHereAssuming(dir, true, assumed);
            switch (start.answer()) {
                case STARTS -> {
                    return null;
                }
                case ASK -> {
                    if (!question.test(start.folder())) {
                        // the answer is the person's own, and a button that then does nothing still
                        // reads as a broken button: every door says it, because this one does (3.17.0)
                        return Bundle.WorkspaceTrust_keptSafe(plainly(dir.getAbsolutePath(), 160));
                    }
                    assumed = start.folder();
                }
                case ABOVE -> {
                    if (!aboveQuestion.test(dir, start.above())) {
                        return Bundle.WorkspaceTrust_keptSafe(plainly(dir.getAbsolutePath(), 160));
                    }
                    allowAbove(dir, start.above()); // what was shown, and nothing found since
                }
                default -> {
                    return sentence(dir, start);
                }
            }
        }
        return sentence(dir, start);
    }

    /** The folders a person is being asked about now, from the first question to the last. */
    private static final java.util.Queue<Path> ASKING = new java.util.concurrent.ConcurrentLinkedQueue<>();

    /**
     * Runs {@code questions} about {@code dir}. A yes to the folder tells
     * its listeners at once, and what they start is refused until the next
     * question, about what lies above, is answered too: a notice that says
     * so would come up behind the very dialog that asks
     * ({@link #isBeingAsked}).
     */
    public static <T> T whileAsking(File dir, java.util.function.Supplier<T> questions) {
        Path asked = TrustRule.written(dir);
        ASKING.add(asked);
        try {
            return questions.get();
        } finally {
            ASKING.remove(asked);
        }
    }

    /** Whether a question about {@code dir}, a folder in it or one around it is on its way to the person. */
    public static boolean isBeingAsked(File dir) {
        Path at = TrustRule.written(dir);
        return ASKING.stream().anyMatch(asked -> asked.startsWith(at) || at.startsWith(asked));
    }

    /**
     * The folder a tool started for ONE file is started in and asked about:
     * the nearest folder at or above the file's own that {@code isProject}
     * recognises, or the file's own folder when none does.
     *
     * <p>The look upward stops beneath the folders nobody is asked about
     * ({@link #neverOffered}). It used to go on: a stray
     * {@code package.json} in the home folder (one {@code npm install} run
     * in the wrong window leaves it) made the home folder the "project" of
     * every folder beneath that had no manifest of its own, so F5 there
     * asked to trust the whole home folder, and once that question was
     * withdrawn (3.17.0) would have refused for ever with a remedy that
     * could not work.
     */
    public static File folderFor(File file, java.util.function.Predicate<File> isProject) {
        File own = file.getAbsoluteFile().getParentFile();
        for (File d = own; d != null && !neverOffered(d); d = d.getParentFile()) {
            if (isProject.test(d)) {
                return d;
            }
        }
        return own;
    }

    /**
     * {@link #requestTrust} for a tool the person started BY HAND for one
     * file (Debug File, Run Focused Test), to be started in {@code folder}.
     *
     * <p>One case differs. A file that lies directly in the home folder or
     * directly in the default workspace is started with nobody asked and
     * nothing stored. Those two folders are never trusted as a whole, so
     * the ordinary question cannot be put there; 3.14 put it, and its yes
     * covered every clone beneath. Refusing instead made the first thing a
     * newcomer does (New File in the workspace the product opens with,
     * then F5) a wall. What starts is the one file the gesture names, and
     * what its runtime reads beside it (a module next to it, a settings
     * file above it) comes from those same two folders, which are the
     * person's own: nothing beneath them is read because of where the file
     * lies. A folder ABOVE home is not one of the two and is refused in
     * words like everything else there.
     */
    public static boolean requestTrustForFile(File file, File folder) {
        if (folder == null) {
            return false;
        }
        // no one file (a launch a configuration describes): the ordinary question
        File lies = file == null ? null : file.getAbsoluteFile().getParentFile();
        // each OR-branch alone: the file's own folder is one of the two, and so is the folder the tool starts in
        if (lies != null && isOwnFolder(lies) && isOwnFolder(folder)) {
            return true;
        }
        // and then the file's own folder: a link inside a trusted project can
        // lead out of it, and the tool is started, or loads, where the file lies
        return requestTrust(folder) && (lies == null || requestTrust(lies));
    }

    /** Why nothing was started in {@code dir}, as a sentence for the status line. */
    public static String sentence(File dir, Start start) {
        String where = plainly(dir.getAbsolutePath(), 160);
        String other = start.folder() == null ? "" : plainly(start.folder().getPath(), 160);
        return switch (start.answer()) {
            case NEVER -> Bundle.WorkspaceTrust_notOffered(other);
            case OUTSIDE -> neverOffered(start.folder()) ? Bundle.WorkspaceTrust_outsideNever(where, other)
                    : Bundle.WorkspaceTrust_outside(where, other);
            case RENAME -> Bundle.WorkspaceTrust_rename(where, plainly(start.folder().getName(), 80));
            case UNSURE -> Bundle.WorkspaceTrust_unsure(where);
            case GONE -> Bundle.WorkspaceTrust_gone(where);
            case NOT_YET -> Bundle.WorkspaceTrust_notYet(where);
            case ABOVE -> Bundle.WorkspaceTrust_above(where,
                    plainly(shownNames(start.above().get(0).names()), 120), other);
            default -> Bundle.WorkspaceTrust_around(where, other);
        };
    }

    /** The words of the question about {@code asked}, for a test that stands in for the person. */
    static String wordsFor(File asked, File open) {
        return questionText(asked, open, TrustRule.coveredWith(asked));
    }

    /** Stores a yes to the question that was shown: the folder's, and the repository's it named with it. */
    static boolean answeredYes(File asked, File with) {
        // the repository first: who hears of the folder's yes may start git in it at once
        return (with == null || trust(with)) && trust(asked);
    }

    /** Stores the person's yes about {@code asked} as the dialog does: for a test that stands in for the person. */
    static boolean answeredYes(File asked) {
        return answeredYes(asked, TrustRule.coveredWith(asked));
    }

    /** A name from the disk for a line of text: one line, no character that is not seen, and not too long. */
    static String plainly(String name, int max) {
        return PlainText.oneLine(PlainText.visible(name), max);
    }

    /** The question about what lies above a folder: the dialog. Tests replace it. */
    static volatile java.util.function.BiPredicate<File, List<Above>> aboveQuestion = WorkspaceTrust::askAboutAbove;

    /** The question itself: the dialog. Tests replace it. */
    static volatile java.util.function.Predicate<File> question = WorkspaceTrust::askThePerson;

    /** Puts the question back to production: the dialog. */
    static void resetQuestion() {
        question = WorkspaceTrust::askThePerson;
        aboveQuestion = WorkspaceTrust::askAboutAbove;
    }

    private static boolean askAboutAbove(File dir, List<Above> above) {
        return askWith(dir, Bundle.WorkspaceTrust_title(), aboveText(dir, above), Bundle.WorkspaceTrust_allowAbove());
    }

    /**
     * The words of the question about what lies above {@code dir}: every
     * folder and every name, because the yes is for what is shown.
     */
    static String aboveText(File dir, List<Above> above) {
        List<String> rows = new ArrayList<>();
        for (Above one : above) {
            rows.add("<code>" + leftToRight(one.folder().getPath()) + "</code>");
            List<String> row = new ArrayList<>();
            int width = 0;
            for (String name : one.names()) {
                String shown = shownNames(List.of(name));
                if (width > 0 && width + shown.length() > NAMES_WIDTH) {
                    rows.add(INDENT + String.join(", ", row) + ",");
                    row.clear();
                    width = 0;
                }
                row.add(leftToRight(shown));
                width += shown.length() + 2;
            }
            rows.add(INDENT + String.join(", ", row));
        }
        return Bundle.WorkspaceTrust_messageAbove(leftToRight(dir.getAbsolutePath()), String.join("<br>", rows) + "<br>");
    }

    /**
     * A path or a file's name for a dialog in any language: characters that
     * can be seen, begun with a mark that holds its first one in place (in
     * Hebrew and Arabic {@code /Users} was drawn {@code Users/}), and
     * broken over lines where it is long.
     */
    static String leftToRight(String name) {
        String seen = PlainText.visible(name);
        List<String> lines = new ArrayList<>();
        int from = 0;
        while (seen.length() - from > PATH_WIDTH) {
            int cut = seen.lastIndexOf(File.separatorChar, from + PATH_WIDTH - 1) + 1;
            if (cut <= from + PATH_WIDTH / 2) {
                cut = seen.offsetByCodePoints(from, seen.codePointCount(from, from + PATH_WIDTH)); // no pair is parted
            }
            lines.add("\u200E" + PlainText.escape(seen.substring(from, cut)));
            from = cut;
        }
        lines.add("\u200E" + PlainText.escape(seen.substring(from)));
        return String.join("<br>", lines);
    }

    /** About how many characters of a path stand on one line of a question. */
    private static final int PATH_WIDTH = 90;

    /**
     * A question's words as they are shown: a scroll pane where they are
     * taller than a small screen, since a yes covers every one of them. The
     * keys that scroll work while a button has the focus.
     */
    static javax.swing.JComponent shown(String words) {
        // a JLabel renders <html> text (the v1.208.0 fetch class); every
        // path in it was escaped, so it can only ever paint as characters
        javax.swing.JLabel label = new javax.swing.JLabel(words);
        java.awt.Dimension size = label.getPreferredSize();
        if (size.height <= TALLEST) {
            return label;
        }
        label.setVerticalAlignment(javax.swing.SwingConstants.TOP);
        javax.swing.JScrollPane pane = new javax.swing.JScrollPane(label);
        pane.setBorder(null);
        pane.getVerticalScrollBar().setUnitIncrement(16);
        pane.setPreferredSize(new java.awt.Dimension(size.width + pane.getVerticalScrollBar().getPreferredSize().width + 8, TALLEST));
        pane.getAccessibleContext().setAccessibleName(PlainText.words(words));
        javax.swing.InputMap keys = pane.getInputMap(javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW);
        keys.put(javax.swing.KeyStroke.getKeyStroke("PAGE_DOWN"), "scrollDown");
        keys.put(javax.swing.KeyStroke.getKeyStroke("PAGE_UP"), "scrollUp");
        keys.put(javax.swing.KeyStroke.getKeyStroke("DOWN"), "unitScrollDown");
        keys.put(javax.swing.KeyStroke.getKeyStroke("UP"), "unitScrollUp");
        return pane;
    }

    /** How tall a question's words may be before they scroll. */
    static final int TALLEST = 440;

    private static final String INDENT = "&nbsp;&nbsp;&nbsp;&nbsp;";

    /** About how many characters of names stand on one line of the question. */
    private static final int NAMES_WIDTH = 52;

    /** Names as a person reads them. */
    private static String shownNames(List<String> names) {
        return names.stream().map(name -> name.equals(Above.UNREADABLE) ? Bundle.WorkspaceTrust_aboveUnreadable() : name)
                .collect(java.util.stream.Collectors.joining(", "));
    }

    private static boolean askThePerson(File dir) {
        return askThePerson(dir, "");
    }

    /** The question with {@code first} in front of its words: markup, and why it is asked now. */
    static boolean askThePerson(File dir, String first) {
        File with = java.awt.GraphicsEnvironment.isHeadless() ? null : TrustRule.coveredWith(dir);
        String words = questionText(dir, openFolder(), with);
        if (askWith(dir, Bundle.WorkspaceTrust_title(), words.replaceFirst("(?i)^<html>", "$0" + java.util.regex.Matcher.quoteReplacement(first)), Bundle.WorkspaceTrust_trustWorkspace())) {
            answeredYes(dir, with);
            return true;
        }
        return false;
    }

    /** One dialog: {@code words}, a button that says {@code yes}, and Keep Safe, which is the default answer. */
    static boolean askWith(File dir, String title, String words, String yes) {
        if (java.awt.GraphicsEnvironment.isHeadless()) {
            // With no screen there is nobody to ask, and nobody answered
            // (3.17.0). Until then the answer was yes, so that a launch with
            // no display could run commands; it ran them in any folder at
            // all, asked by nobody. Nothing the product ships starts it
            // without a screen and then needs a tool started: the boot
            // check, the documentation run and the gauntlet all have one.
            java.util.logging.Logger.getLogger(WorkspaceTrust.class.getName()).log(
                    java.util.logging.Level.INFO,
                    "no screen to ask about trusting {0} on: nothing is started there", dir);
            return false;
        }

        // Platform dialog (themed with the rest of the IDE), not a bare
        // Swing window; DialogDisplayer is safe to call from any thread and
        // blocks until the user answers.
        // the message MEANS its markup; the project path is external (a
        // directory can be named <img src=…>) and rides leftToRight
        Object trustOption = yes;
        Object keepSafe = Bundle.WorkspaceTrust_keepSafe();
        javax.swing.JComponent body = shown(words);
        NotifyDescriptor nd = new NotifyDescriptor(
                body,
                title,
                NotifyDescriptor.DEFAULT_OPTION,
                NotifyDescriptor.WARNING_MESSAGE,
                new Object[]{trustOption, keepSafe},
                keepSafe);
        SHOWN.put(dir, body);
        try {
            return trustOption.equals(DialogDisplayer.getDefault().notify(nd));
        } finally {
            SHOWN.remove(dir, body);
        }
    }

    /** The words of each question that is up, by what it asks about. */
    private static final java.util.Map<File, javax.swing.JComponent> SHOWN = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Closes the question about {@code dir}, as its close button does: nobody
     * waits for the answer any more. On the event thread.
     */
    static void closeQuestion(File dir) {
        javax.swing.JComponent body = dir == null ? null : SHOWN.get(dir);
        java.awt.Window window = body == null ? null : javax.swing.SwingUtilities.getWindowAncestor(body);
        if (window != null) {
            window.dispatchEvent(new java.awt.event.WindowEvent(window, java.awt.event.WindowEvent.WINDOW_CLOSING));
        }
    }

    /**
     * The question's words. For a linked worktree they name both folders
     * the yes covers. Where the folder asked about is ABOVE the one
     * that is open, the person did not open it and is told why it is the
     * one in question: their folder is part of its repository.
     */
    static String questionText(File asked, File open, File with) {
        if (with != null) {
            return Bundle.WorkspaceTrust_messageKept(leftToRight(asked.getAbsolutePath()),
                    leftToRight(with.getAbsolutePath()));
        }
        if (isBeneath(open, asked)) {
            return Bundle.WorkspaceTrust_messageAround(leftToRight(asked.getAbsolutePath()),
                    leftToRight(open.getAbsolutePath()));
        }
        return Bundle.WorkspaceTrust_message(leftToRight(asked.getAbsolutePath()));
    }

    /**
     * Whether {@code open} lies inside {@code asked} and is not it, by name
     * or by where both really are. A project opened through a link is
     * asked about by the repository's real path, which the person may never
     * have seen: that is the question that most needs its reason, and by
     * name alone it did not give one (found by the 3.17.0 walk).
     */
    private static boolean isBeneath(File open, File asked) {
        if (open == null) {
            return false;
        }
        Path inner = TrustRule.written(open);
        Path outer = TrustRule.written(asked);
        if (!inner.equals(outer) && inner.startsWith(outer)) {
            return true;
        }
        File realOpen = TrustRule.real(open);
        File realAsked = TrustRule.real(asked);
        return realOpen != null && realAsked != null && !realOpen.equals(realAsked)
                && realOpen.toPath().startsWith(realAsked.toPath());
    }

    /** The folder the IDE is aimed at, or null. */
    private static File openFolder() {
        try {
            org.nmox.studio.core.spi.ProjectAim aim = org.nmox.studio.core.spi.ProjectAim.find();
            return aim == null ? null : aim.projectDir();
        } catch (RuntimeException | LinkageError ex) {
            return null;
        }
    }
}
