package org.nmox.studio.rack.projectstudio;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * The one kit write law (the v1.141.0 debt sprint's HttpBodies-style
 * unification): every kit generator writes through here. Never clobber —
 * a missing file is written, an identical file is left untouched, and a
 * differing file keeps the user's version while the proposal lands as a
 * {@code .suggested} sibling (itself never overwritten). Parent
 * directories are created as needed.
 */
final class KitFiles {

    /** What happened, in the kits' shared vocabulary. */
    record Write(String path, String status, boolean changed) {
    }

    private KitFiles() {
    }

    /**
     * A W3C manifest {@code short_name}, truncated for home-screen
     * display. Home screens show roughly 12 characters, so a longer
     * name is cut — but on a CODE-POINT boundary (never mid-surrogate,
     * which would strand a lone UTF-16 unit and mint an invalid JSON
     * string — the v1.149.0/v1.287.0 truncation class), and with
     * trailing whitespace stripped so the cut never leaves a dangling
     * space in the installed app's name.
     */
    static String shortName(String name) {
        String s = name == null ? "" : name.strip();
        if (s.codePointCount(0, s.length()) <= 12) {
            return s;
        }
        int end = s.offsetByCodePoints(0, 12);
        return s.substring(0, end).stripTrailing();
    }

    static Write writeNeverClobber(File dir, String path, String content)
            throws IOException {
        File target = new File(dir, path);
        File parent = target.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            throw new IOException("cannot create " + parent);
        }
        if (!target.exists()) {
            Files.writeString(target.toPath(), content, StandardCharsets.UTF_8);
            return new Write(path, "written", true);
        }
        if (content.equals(Files.readString(target.toPath(), StandardCharsets.UTF_8))) {
            return new Write(path, "already exists, untouched", false);
        }
        File suggested = new File(dir, path + ".suggested");
        if (suggested.exists()) {
            return new Write(path,
                    "skipped — " + path + " and " + path + ".suggested both exist", false);
        }
        Files.writeString(suggested.toPath(), content, StandardCharsets.UTF_8);
        return new Write(path + ".suggested",
                "existing " + path + " kept — suggestion written alongside", true);
    }

    /** A change to a page: its text before and after, and whether it is only in the open editor so far. */
    record Rewrite(String before, String after, boolean unsaved) {

        boolean changed() {
            return !after.equals(before);
        }

        /** What a report says after its own words when the person has to save. */
        String note() {
            return unsaved ? " (in the open editor, not saved yet: it held changes of yours)" : "";
        }
    }

    /**
     * Changes a page that may be open in an editor (3.24.12, ledger 36).
     * An open page is changed where the person sees it, as one step to undo,
     * so what they typed and did not save stays. It is saved too, unless it
     * held such typing: then the save is theirs. A page that is not open is
     * changed on the disk. Off the event thread.
     *
     * @param change the page's new text from its present one, with {@code \n} at the line ends either way
     */
    static Rewrite rewrite(File page, java.util.function.UnaryOperator<String> change) throws IOException {
        org.openide.cookies.EditorCookie editor = editorOf(page);
        javax.swing.text.StyledDocument open = editor == null ? null : editor.getDocument();
        if (open == null) {
            String text = Files.readString(page.toPath(), StandardCharsets.UTF_8);
            boolean windows = text.contains("\r\n") && !text.replace("\r\n", "").contains("\n");
            String before = windows ? text.replace("\r\n", "\n") : text;
            Rewrite done = new Rewrite(before, change.apply(before), false);
            if (done.changed()) {
                Files.writeString(page.toPath(), windows ? done.after().replace("\n", "\r\n") : done.after(), StandardCharsets.UTF_8);
            }
            return done;
        }
        boolean behind = !editor.isModified() && !readAgain(page, editor, open);
        Rewrite[] done = new Rewrite[1];
        Runnable edit = () -> {
            try {
                boolean theirs = behind || editor.isModified(); // asked here: a key may have come first
                String before = open.getText(0, open.getLength());
                String after = change.apply(before);
                replaceWhatDiffers(open, before, after);
                done[0] = new Rewrite(before, after, theirs && !after.equals(before));
            } catch (javax.swing.text.BadLocationException outsideTheText) {
                throw new IllegalStateException(outsideTheText);
            }
        };
        onceItTakesChanges(() -> {
            try {
                org.openide.text.NbDocument.runAtomicAsUser(open, edit);
            } catch (javax.swing.text.BadLocationException protectedText) {
                throw new IllegalStateException(protectedText);
            }
        });
        if (done[0].changed() && !done[0].unsaved()) {
            editor.saveDocument();
            // the platform may answer a save with a question instead
            return new Rewrite(done[0].before(), done[0].after(), editor.isModified());
        }
        return done[0];
    }

    /**
     * Waits until an open page without changes shows what the file says: a
     * pull may have written it a moment ago. The platform reads it again by
     * itself, once it has been told.
     *
     * @return false when it did not get there: the page is then not saved, because that would undo the pull
     */
    private static boolean readAgain(File page, org.openide.cookies.EditorCookie editor, javax.swing.text.StyledDocument open) throws IOException {
        org.openide.filesystems.FileObject file = org.openide.filesystems.FileUtil.toFileObject(
                org.openide.filesystems.FileUtil.normalizeFile(page));
        file.refresh();
        for (int i = 0; i < 100; i++) { // two seconds
            String[] shown = new String[1];
            onEventThread(() -> {
                try {
                    shown[0] = open.getText(0, open.getLength());
                } catch (javax.swing.text.BadLocationException outsideTheText) {
                    throw new IllegalStateException(outsideTheText);
                }
            });
            if (shown[0].equals(file.asText().replace("\r\n", "\n").replace('\r', '\n'))) {
                return true;
            }
            if (editor.isModified() || javax.swing.SwingUtilities.isEventDispatchThread()) {
                return false; // the person types, or it is read again on this thread
            }
            pause();
        }
        return false;
    }

    /** Only the part that is another one, so the caret and the marks beside it stay where they are. */
    private static void replaceWhatDiffers(javax.swing.text.Document document, String before, String after)
            throws javax.swing.text.BadLocationException {
        int most = Math.min(before.length(), after.length());
        int start = 0;
        while (start < most && before.charAt(start) == after.charAt(start)) {
            start++;
        }
        int end = 0;
        while (end < most - start && before.charAt(before.length() - 1 - end) == after.charAt(after.length() - 1 - end)) {
            end++;
        }
        if (before.length() - end > start) {
            document.remove(start, before.length() - end - start);
        }
        if (after.length() - end > start) {
            document.insertString(start, after.substring(start, after.length() - end), null);
        }
    }

    private static org.openide.cookies.EditorCookie editorOf(File page) {
        org.openide.filesystems.FileObject file = org.openide.filesystems.FileUtil.toFileObject(
                org.openide.filesystems.FileUtil.normalizeFile(page));
        try {
            return file == null ? null
                    : org.openide.loaders.DataObject.find(file).getLookup().lookup(org.openide.cookies.EditorCookie.class);
        } catch (org.openide.loaders.DataObjectNotFoundException noEditorHasIt) {
            return null;
        }
    }

    /**
     * The platform shows a page it reads again before it has ended reading
     * it, and takes no change until it has: a kit that came in between was
     * refused (3.24.23). Nothing was changed then, so it is tried again.
     */
    private static void onceItTakesChanges(Runnable edit) throws IOException {
        for (int i = 0;; i++) { // two seconds
            try {
                onEventThread(edit);
                return;
            } catch (IOException refused) {
                if (i == 100 || refused.getCause() == null
                        || !(refused.getCause().getCause() instanceof javax.swing.text.BadLocationException)) {
                    throw refused;
                }
            }
            pause();
        }
    }

    private static void pause() throws java.io.InterruptedIOException {
        try {
            Thread.sleep(20);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new java.io.InterruptedIOException("interrupted before the open page was changed");
        }
    }

    private static void onEventThread(Runnable work) throws IOException {
        if (javax.swing.SwingUtilities.isEventDispatchThread()) {
            work.run();
            return;
        }
        try {
            javax.swing.SwingUtilities.invokeAndWait(work);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new java.io.InterruptedIOException("interrupted before the open page was changed");
        } catch (java.lang.reflect.InvocationTargetException ex) {
            throw new IOException("the open page could not be changed: " + ex.getCause(), ex.getCause());
        }
    }

    /**
     * The entry page a web kit wires, wherever this project keeps it:
     * root, public/ (Vite-era), or src/ (Angular). Returns null when
     * none exists — the kit reports an honest refusal, never guesses
     * (v2.38.0; shared by the A11y and I18n kits so a future kit or a
     * new location is one edit).
     */
    public static java.io.File entryPage(java.io.File projectDir) {
        for (String rel : new String[] {"index.html", "public/index.html", "src/index.html"}) {
            java.io.File f = new java.io.File(projectDir, rel);
            if (f.isFile()) {
                return f;
            }
        }
        return null;
    }

    /** The project-relative spelling of {@link #entryPage}'s answer. */
    public static String entryPageRel(java.io.File projectDir, java.io.File page) {
        return projectDir.toPath().relativize(page.toPath()).toString().replace('\\', '/');
    }

}
