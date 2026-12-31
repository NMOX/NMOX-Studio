package org.nmox.studio.editor.sass;

import java.awt.EventQueue;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.io.File;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.openide.awt.ActionID;
import org.openide.awt.ActionReference;
import org.openide.awt.ActionRegistration;
import org.openide.awt.StatusDisplayer;
import org.openide.filesystems.FileAttributeEvent;
import org.openide.filesystems.FileChangeListener;
import org.openide.filesystems.FileEvent;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileRenameEvent;
import org.openide.filesystems.FileUtil;
import org.openide.loaders.DataObject;
import org.openide.util.NbBundle.Messages;
import org.openide.util.RequestProcessor;

/**
 * Compile to CSS (v1.230.0, the Senior Web Designer pass): the SCSS
 * editor's right-click gesture that compiles THIS stylesheet to its
 * sibling .css — and, on the gesture, ARMS recompile-on-save for the
 * same file (the v1.212.0 law: a capability arms on the gesture that
 * proves the user wants it). From then on every ⌘S recompiles, the
 * fresh .css lands on disk, and the Browser's save-to-reload
 * (v1.228.0) repaints the served page — the designer's whole
 * scss → css → pixels loop with no terminal.
 *
 * <p>The watch is per-file and per-session; nothing persists, nothing
 * fires for files never compiled by hand. Partials refuse honestly.
 */
@ActionID(category = "Source", id = "org.nmox.studio.editor.sass.SassCompileAction")
@ActionRegistration(displayName = "#CTL_SassCompile", lazy = true)
@org.openide.awt.ActionReferences({
    // text/scss is what css-prep resolves real .scss files to; the
    // indented .sass has its OWN mime since v2.20.0 — both registered
    @ActionReference(path = "Editors/text/scss/Popup", position = 1855),
    @ActionReference(path = "Editors/text/x-scss/Popup", position = 1855),
    @ActionReference(path = "Editors/text/x-sass/Popup", position = 1855)
})
@Messages({
    "CTL_SassCompile=Compile to CSS",
    "SassCompileAction_notLocal=Not a local file.",
    "SassCompileAction_couldNotSave=Could not save before compiling.",
    "SassCompileAction_compiledArmed=Compiled {0} — recompiling on save.",
    "SassCompileAction_compiled=Compiled {0}.",
    "SassCompileAction_partial=Partials (_{0}) are imports, not entry points — compile the stylesheet that uses it.",
    "SassCompileAction_noSass=sass not found — install it in the project (npm i -D sass) or globally on PATH.",
    "SassCompileAction_failed=Sass error: {0}"
})
public final class SassCompileAction implements ActionListener {

    /** One lane: compiles queue rather than pile up. */
    static final RequestProcessor RP = new RequestProcessor("nmox-sass-compile", 1);

    /** Absolute path → armed listener; the session's watch list. */
    private static final Map<String, FileChangeListener> ARMED = new ConcurrentHashMap<>();

    private final DataObject context;
    private final SassCompiler compiler;

    public SassCompileAction(DataObject context) {
        this(context, new SassCompiler());
    }

    SassCompileAction(DataObject context, SassCompiler compiler) {
        this.context = context;
        this.compiler = compiler;
    }

    @Override
    public void actionPerformed(ActionEvent e) {
        FileObject fo = context.getPrimaryFile();
        File file = FileUtil.toFile(fo);
        if (file == null) {
            status(Bundle.SassCompileAction_notLocal());
            return;
        }
        // the save (an editor-buffer write to disk) and the compile both
        // ride the RP — actionPerformed runs on the EDT and a slow or
        // network volume must not stall the paint thread (the v1.108.0
        // Load-Patch law; v1.234.0 review). CloneableEditorSupport saves
        // are thread-safe.
        org.openide.cookies.SaveCookie save =
                context.getLookup().lookup(org.openide.cookies.SaveCookie.class);
        RP.post(() -> {
            if (save != null) {
                try {
                    save.save();
                } catch (java.io.IOException ex) {
                    EventQueue.invokeLater(() -> status(Bundle.SassCompileAction_couldNotSave()));
                    return;
                }
            }
            String refused = SassCompiler.isPartial(file) ? null : SassCompiler.askAboutAbove(file.getParentFile());
            SassCompiler.Result result = compiler.compile(file);
            if (refused != null && result.outcome() == SassCompiler.Outcome.NO_SASS) {
                EventQueue.invokeLater(() -> status(refused)); // the project has a sass, and the person kept safe
                return;
            }
            // the directory refresh stats the disk — do it here, not in
            // the EDT report (the review's other half of this finding)
            if (result.outcome() == SassCompiler.Outcome.COMPILED) {
                FileUtil.refreshFor(file.getParentFile());
            }
            EventQueue.invokeLater(() -> report(fo, file, result, compiler));
        });
    }

    /** @param arming compiles the file at each save from now on, or null when this is such a save */
    private static void report(FileObject fo, File file, SassCompiler.Result result, SassCompiler arming) {
        switch (result.outcome()) {
            case COMPILED -> {
                boolean newlyArmed = arming != null && arm(fo, file, arming);
                status(newlyArmed
                        ? Bundle.SassCompileAction_compiledArmed(result.output().getName())
                        : Bundle.SassCompileAction_compiled(result.output().getName()));
            }
            case PARTIAL -> status(Bundle.SassCompileAction_partial(stripUnderscore(file.getName())));
            case NO_SASS -> status(Bundle.SassCompileAction_noSass());
            case FAILED -> status(Bundle.SassCompileAction_failed(result.error()));
        }
    }

    private static String stripUnderscore(String name) {
        return name.startsWith("_") ? name.substring(1) : name;
    }

    /** Arms the on-save recompile; true when this call newly armed it. */
    private static boolean arm(FileObject fo, File file, SassCompiler compiler) {
        String key = file.getAbsolutePath();
        if (ARMED.containsKey(key)) {
            return false;
        }
        FileChangeListener listener = new RecompileOnSave(file, compiler);
        ARMED.put(key, listener);
        fo.addFileChangeListener(listener);
        return true;
    }

    /** The status line; a test listens here, for the real one is one line for the whole JVM. */
    static volatile java.util.function.Consumer<String> says =
            message -> StatusDisplayer.getDefault().setStatusText(org.nmox.studio.core.util.PlainStatus.text(message));

    private static void status(String message) {
        says.accept(message);
    }

    /** The armed half: every save of the watched file recompiles it. */
    private static final class RecompileOnSave implements FileChangeListener {

        private final File file;
        private final SassCompiler compiler;

        RecompileOnSave(File file, SassCompiler compiler) {
            this.file = file;
            this.compiler = compiler;
        }

        @Override
        public void fileChanged(FileEvent fe) {
            RP.post(() -> {
                SassCompiler.Result result = compiler.compile(file);
                if (result.outcome() == SassCompiler.Outcome.COMPILED) {
                    FileUtil.refreshFor(file.getParentFile()); // RP, not EDT
                }
                EventQueue.invokeLater(()
                        -> report(fe.getFile(), file, result, null));
            });
        }

        @Override
        public void fileDeleted(FileEvent fe) {
            FileChangeListener self = ARMED.remove(file.getAbsolutePath());
            if (self != null) {
                fe.getFile().removeFileChangeListener(self);
            }
        }

        @Override
        public void fileRenamed(FileRenameEvent fe) {
            fileDeleted(fe);
        }

        @Override
        public void fileFolderCreated(FileEvent fe) {
        }

        @Override
        public void fileDataCreated(FileEvent fe) {
        }

        @Override
        public void fileAttributeChanged(FileAttributeEvent fe) {
        }
    }
}
