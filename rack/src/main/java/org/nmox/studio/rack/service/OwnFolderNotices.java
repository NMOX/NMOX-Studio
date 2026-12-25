package org.nmox.studio.rack.service;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;
import java.util.prefs.Preferences;
import org.nmox.studio.core.util.PlainText;
import org.openide.util.NbBundle;
import org.openide.util.NbPreferences;
import org.openide.util.RequestProcessor;

/**
 * The two things a person is told about the folders nobody is asked to
 * trust: the home folder, the default workspace, a folder above home
 * (3.17.0). Each is a notice, which stays in the notifications list until
 * it is read; a status-line sentence is gone in fifteen seconds, and both
 * of these change what the person's own files do.
 *
 * <p><b>A rack that opened switched off.</b> A rack file in the home folder
 * or the default workspace runs by itself only in the form the person last
 * saved with Save Patch in this version. Any other (a file kept from an
 * earlier version, a file an unpacked archive brought) opens with its
 * switches off and its cables carrying nothing, and the notice says so and
 * names the one thing to do. Once per file per session: the status line
 * repeats the short form at every open.
 *
 * <p><b>An old yes that is no longer used.</b> An earlier version stored a
 * yes for the home folder when asked, and it covered every clone beneath
 * it, silently. It is read past now and left in the store, which is the
 * person's record. They are told once per profile, at start, before the
 * first question about a project can surprise them.
 */
@NbBundle.Messages({
    "# the notice when a rack file in the home folder or the default workspace opened with its switches off (3.17.0)",
    "OwnFolderNotices_rackOffTitle=This rack opened with everything switched off",
    "# {0} = the folder's path. Save Patch is the name of the button on the rack's toolbar: keep it as the product shows it.",
    "OwnFolderNotices_rackOffDetail=The rack in {0} opened with nothing started, and its cables carry nothing yet. A rack kept in your home folder or in your NMOX folder starts by itself only when its file is as you last saved it here with Save Patch. This file was changed since then, or was saved by an earlier version of NMOX Studio, which kept no note of it. Switch on what you want, then press Save Patch on the rack\u2019s toolbar.",
    "# appended to the sentence above when switches were on in the file; {0} = how many",
    "OwnFolderNotices_rackOffCount=Switches that were on in the file: {0}.",
    "# the notice, once, when an earlier version's stored yes for the home folder (or a folder that holds it) is no longer used",
    "OwnFolderNotices_oldYesTitle=A folder that holds your projects is no longer trusted as a whole",
    "# {0} = the folder's path, or several separated by commas",
    "OwnFolderNotices_oldYesDetail=An earlier version stored a yes for {0}, and that yes covered every project inside. It is no longer used: the first time you start something in a project, you are asked about that project\u2019s own folder. Nothing was removed."
})
final class OwnFolderNotices {

    private OwnFolderNotices() {
    }

    /** Shows one notice. */
    interface Notice {

        void show(String title, String detail);
    }

    /** Where a notice goes: the notifications list. Tests replace it. */
    static volatile Notice out = OwnFolderNotices::notifyThePerson;

    /** Puts the notices back to production: the notifications list. */
    static void resetOut() {
        out = OwnFolderNotices::notifyThePerson;
    }

    private static final RequestProcessor RP = new RequestProcessor("rack-own-folder-notices", 1, false, false);
    private static final Set<String> RACKS_SAID = ConcurrentHashMap.newKeySet();
    private static final AtomicBoolean STARTED = new AtomicBoolean();

    // ---- a rack that opened switched off ----

    /**
     * Says that the rack file opened switched off, the first time this
     * session for that file.
     *
     * @param off how many switches were on in the file and are off now
     * @return whether a notice was shown
     */
    static boolean rackOpenedOff(File patch, int off) {
        if (patch == null || System.getProperty("nmox.shots.dir") != null) {
            return false; // a documentation run's pictures show the product, not this machine
        }
        if (!RACKS_SAID.add(patch.getAbsolutePath())) {
            return false;
        }
        Logger.getLogger(OwnFolderNotices.class.getName()).info(
                "the rack file " + patch + " opened switched off: it is not as last saved here; switches left off: " + off);
        String[] text = rackOffText(patch, off);
        out.show(text[0], text[1]);
        return true;
    }

    /** The notice's two strings; the folder's path reaches them as one line of ordinary characters, never first. */
    static String[] rackOffText(File patch, int off) {
        File folder = patch.getAbsoluteFile().getParentFile();
        String where = PlainText.oneLine(folder == null ? patch.getPath() : folder.getPath(), 160);
        String detail = Bundle.OwnFolderNotices_rackOffDetail(where);
        if (off > 0) {
            detail = detail + " " + Bundle.OwnFolderNotices_rackOffCount(String.valueOf(off));
        }
        return new String[] {Bundle.OwnFolderNotices_rackOffTitle(), detail};
    }

    // ---- an old yes that is no longer used ----

    /** At start, once per run: looks for old yeses off the event thread, and says so if there are any. */
    static void atStart() {
        if (STARTED.compareAndSet(false, true)) {
            RP.post(OwnFolderNotices::oldYeses);
        }
    }

    /** Waits for whatever {@link #atStart} posted. Tests. */
    static void awaitStart() {
        RP.post(() -> {
        }).waitFinished();
    }

    /**
     * Tells the person about every stored yes that is no longer used and
     * that they have not been told about in this profile. Reads the disk
     * and the trust store: off the event thread.
     *
     * @return the folders named in the notice, none when there was no notice
     */
    static List<File> oldYeses() {
        List<File> fresh = new ArrayList<>();
        Preferences said = said();
        for (File folder : WorkspaceTrust.setAside()) {
            if (!said.getBoolean(key(folder), false)) {
                fresh.add(folder);
            }
        }
        if (fresh.isEmpty() || System.getProperty("nmox.shots.dir") != null) {
            return List.of();
        }
        List<String> names = new ArrayList<>();
        for (File folder : fresh) {
            names.add(PlainText.oneLine(folder.getPath(), 120));
            said.putBoolean(key(folder), true);
        }
        Logger.getLogger(OwnFolderNotices.class.getName()).info(
                "stored yeses that are no longer used (the home folder, the default workspace or a folder above home): "
                + names);
        out.show(Bundle.OwnFolderNotices_oldYesTitle(),
                Bundle.OwnFolderNotices_oldYesDetail(String.join(", ", names)));
        return fresh;
    }

    private static Preferences said() {
        return NbPreferences.forModule(OwnFolderNotices.class).node("oldYesSaid");
    }

    private static String key(File folder) {
        return Integer.toHexString(folder.getAbsolutePath().hashCode());
    }

    /** Test hook: a new session in a new profile. */
    static void forgetForTest() {
        RACKS_SAID.clear();
        STARTED.set(false);
        try {
            said().clear();
        } catch (java.util.prefs.BackingStoreException ignored) {
            // an in-memory store does not refuse
        }
    }

    /**
     * The notification itself. Swing paints a label as markup only when
     * its text BEGINS with {@code <html>}, and a folder's path is at the
     * head of neither string in any language.
     */
    private static void notifyThePerson(String title, String detail) {
        javax.swing.SwingUtilities.invokeLater(() -> {
            try {
                org.openide.awt.NotificationDisplayer.getDefault().notify(
                        title, javax.swing.UIManager.getIcon("OptionPane.informationIcon"), detail, null);
            } catch (RuntimeException | LinkageError ignored) {
                // notifications unavailable (tests, a stripped platform): the status line and the log have spoken
            }
        });
    }
}
