package org.nmox.studio.rack.service;

import java.io.File;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.logging.Logger;
import org.nmox.studio.core.trust.TrustRule;
import org.nmox.studio.core.util.GitFacts;
import org.nmox.studio.core.util.PlainText;
import org.openide.util.NbBundle;

/**
 * A folder's own rack arrived at rest because nobody has trusted the
 * folder: say so once, where it can be answered (3.17.0).
 *
 * <p>3.14.0 mounted an untrusted folder's saved rack with every
 * self-starting switch off and said so in a status-line sentence. A
 * sentence cannot be clicked, and it is gone in fifteen seconds. In a
 * repository the git chip's notice asks the trust question at the same
 * moment; in a folder that is not a repository (an unpacked archive, a
 * shared drive, a download) nothing on screen asked at all, and the person
 * was left with a rack that would not start and a Run button to discover.
 * This is that folder's notice: it does not interrupt, it stays in the
 * notifications list, and its click is the question the Run button asks.
 *
 * <p>One notice per folder per session ({@link TrustNotices}), so it
 * names everything it can establish is waiting: the switches, the
 * devices' version checks, and the code intelligence the editor reports
 * for the folder ({@link TrustWaiters}), whose own notice is not shown
 * once this one has been. It is never shown where git's notice covers the
 * folder (a repository that waits for trust: that notice is the folder's
 * one notice, and its grant covers the rack), never for the home folder
 * or the default workspace themselves (a yes there trusts every clone and
 * every new project beneath it), and never in a documentation run, whose
 * pictures show the product and not this machine's trust store.
 *
 * <p>A grant that covers the folder, through any door, takes the notice
 * down again: it asked a question that has been answered.
 *
 * <p>Nothing is started to find any of this out. The decision reads the
 * disk (a walk up for {@code .git}, the editor's bounded look), so it is
 * made off the event thread.
 */
@NbBundle.Messages({
    "# the notice when a folder that is not a waiting git repository carries a rack of its own (3.17.0); its click is the trust question",
    "RackTrustNotice_title=This folder\u2019s rack is waiting for a trusted workspace",
    "# {0} = the folder's name, {1} = how many switches were saved on and are off now",
    "RackTrustNotice_detail=Nothing is started in {0} until it is trusted: switches in its rack are left off ({1}) and its devices do not check versions. Click to decide.",
    "# {0} = the folder's name; the rack has cables and no switch that was saved on (3.24.30)",
    "RackTrustNotice_detailCables=Nothing is started in {0} until it is trusted, and the cables in its rack carry nothing. Click to decide.",
    "# {0} = the folder's name, {1} = the languages whose servers wait, as the Language Servers window names them, comma-separated",
    "RackTrustNotice_detailCablesBoth=Nothing is started in {0} until it is trusted: the cables in its rack carry nothing, its devices do not check versions, and there is no hover, completion or go-to-definition for {1}, whose language servers run the project\u2019s code. Click to decide.",
    "# {0} = the folder's name, {1} = how many switches are off, {2} = the languages whose servers wait, as the Language Servers window names them, comma-separated",
    "RackTrustNotice_detailBoth=Nothing is started in {0} until it is trusted: switches in its rack are left off ({1}), its devices do not check versions, and there is no hover, completion or go-to-definition for {2}, whose language servers run the project\u2019s code. Click to decide."
})
final class RackTrustNotice {

    private RackTrustNotice() {
    }

    /** Shows the folder's one notice. */
    interface Notice {

        /**
         * @param folder the folder whose rack arrived at rest
         * @param switchesOff how many switches were saved on and are off
         * @param intelligence the languages whose code intelligence waits too, possibly none
         * @param click the notice's click
         */
        /** @return what takes the notice down again */
        Runnable show(File folder, int switchesOff, List<String> intelligence, Runnable click);
    }

    /** The notices on screen, by folder, each with what takes it down. */
    private static final java.util.Map<File, Runnable> SHOWN = new java.util.concurrent.ConcurrentHashMap<>();

    static {
        WorkspaceTrust.addGrantListener(RackTrustNotice::granted);
    }

    /**
     * A grant landed: every notice whose folder it covers is withdrawn.
     * Until this the notice stayed in the list after the person had
     * answered it, still saying the folder was waiting.
     */
    static void granted(File granted) {
        if (granted == null) {
            return;
        }
        String g = granted.getAbsolutePath();
        for (File folder : new java.util.ArrayList<>(SHOWN.keySet())) {
            String f = folder.getAbsolutePath();
            if (f.equals(g) || f.startsWith(g.endsWith(File.separator) ? g : g + File.separator)) {
                Runnable withdraw = SHOWN.remove(folder);
                if (withdraw != null) {
                    withdraw.run();
                }
            }
        }
    }

    /** Test hook: a new session's notices. */
    static void forgetForTest() {
        SHOWN.clear();
    }

    /**
     * Whether git's notice is the one for this folder: it lies in a
     * working tree, and git waits at that tree's root for a folder that
     * may be asked about. The same reads the git chip makes
     * ({@code GitChip.folderToAsk}), about the same folder. Where git waits
     * for the home folder there is no git notice (nobody is asked to trust
     * home), and the folder gets this one. Tests replace it.
     */
    static volatile Predicate<File> gitNoticeCovers = folder -> {
        File root = GitFacts.repoRoot(folder);
        return root != null
                && WorkspaceTrust.startHere(folder, false).answer() == TrustRule.StartAnswer.ASK;
    };

    /** Whether the folder is one nothing is asked about: home exactly, the default workspace exactly. Tests replace it. */
    static volatile Predicate<File> ownFolder = WorkspaceTrust::neverOffered;

    /** What else waits in the folder: the editor's answer, through {@link TrustWaiters}. Tests replace it. */
    static volatile Function<File, List<String>> alsoWaiting = folder -> TrustWaiters.all(folder);

    /**
     * Shows the notice for {@code folder} if it is owed one.
     *
     * @param switchesOff how many switches the mount left off; none where it is the cables that carry nothing
     * @param trusted the trust store's answer, asked again here because a grant may have landed since the mount
     * @param out shows the notice
     * @param ask the trust question for a folder
     * @return whether a notice was shown
     */
    static boolean announce(File folder, int switchesOff, Predicate<File> trusted, Notice out, Consumer<File> ask) {
        if (folder == null || System.getProperty("nmox.shots.dir") != null) {
            return false;
        }
        if (trusted.test(folder) || gitNoticeCovers.test(folder)) {
            return false;
        }
        // never an offer to trust the home folder or the default workspace:
        // a yes covers every clone, and every new project, beneath it
        if (ownFolder.test(folder)) {
            return false;
        }
        if (!TrustNotices.firstFor(folder)) {
            return false;
        }
        // asked only once the notice is certain: it reads the folder
        List<String> intelligence = alsoWaiting.apply(folder);
        Logger.getLogger(RackTrustNotice.class.getName()).info(
                "the rack of " + folder + " is waiting for Workspace Trust; switches left off: " + switchesOff
                + (intelligence.isEmpty() ? "" : ", and code intelligence for " + String.join(", ", intelligence)));
        Runnable withdraw = out.show(folder, switchesOff, intelligence, () -> ask.accept(folder));
        if (withdraw != null) {
            SHOWN.put(folder, withdraw);
            if (trusted.test(folder)) {
                granted(folder); // the grant landed while the notice was being made
            }
        }
        return true;
    }

    /** The notice's two strings; the folder's name and the languages reach them as one line of ordinary characters. */
    static String[] noticeText(File folder, int switchesOff, List<String> intelligence) {
        String name = PlainText.oneLine(PlainText.visible(folder.getName()), 80);
        String off = String.valueOf(switchesOff);
        String languages = PlainText.oneLine(String.join(", ", intelligence), 160);
        String detail;
        if (switchesOff == 0) {
            detail = intelligence.isEmpty() ? Bundle.RackTrustNotice_detailCables(name)
                    : Bundle.RackTrustNotice_detailCablesBoth(name, languages);
        } else {
            detail = intelligence.isEmpty() ? Bundle.RackTrustNotice_detail(name, off)
                    : Bundle.RackTrustNotice_detailBoth(name, off, languages);
        }
        return new String[] {Bundle.RackTrustNotice_title(), detail};
    }

    /**
     * The notification itself. Swing paints a label as markup only when its
     * text BEGINS with {@code <html>}, and the folder's name is at the head
     * of neither string in any language ({@code RackAtRestNoticeTest} holds
     * that for every bundle), so a folder named like markup paints as its
     * own characters.
     */
    static final Notice NOTICE = (folder, switchesOff, intelligence, click) -> {
        java.util.concurrent.atomic.AtomicReference<org.openide.awt.Notification> shown =
                new java.util.concurrent.atomic.AtomicReference<>();
        java.util.concurrent.atomic.AtomicBoolean withdrawn = new java.util.concurrent.atomic.AtomicBoolean();
        javax.swing.SwingUtilities.invokeLater(() -> {
            if (withdrawn.get()) {
                return; // answered before it was painted
            }
            try {
                String[] text = noticeText(folder, switchesOff, intelligence);
                shown.set(org.openide.awt.NotificationDisplayer.getDefault().notify(
                        text[0],
                        javax.swing.UIManager.getIcon("OptionPane.informationIcon"),
                        text[1],
                        e -> click.run()));
            } catch (RuntimeException | LinkageError ignored) {
                // notifications unavailable (tests, stripped platform): the status line has spoken
            }
        });
        return () -> {
            withdrawn.set(true);
            javax.swing.SwingUtilities.invokeLater(() -> {
                org.openide.awt.Notification n = shown.getAndSet(null);
                if (n != null) {
                    n.clear();
                }
            });
        };
    };
}
