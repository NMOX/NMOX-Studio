package org.nmox.studio.editor.format;

import org.nmox.studio.core.util.Threads;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.nmox.studio.core.process.ProcessSupport;
import org.nmox.studio.core.process.ToolLocator;

/**
 * Pipes a document through Prettier the way the project itself would run
 * it: only when the project has opted in (a Prettier config file anywhere
 * up the directory tree, or a package.json that mentions prettier), and
 * preferring the project's own node_modules/.bin/prettier over a global
 * install so the output matches what the project pinned.
 *
 * <p><b>Prettier runs what its settings name (3.17.0).</b> Until then an
 * untrusted project was refused only its OWN prettier, and the person's
 * global one was started instead. Measured with prettier 3.9.6: a
 * {@code .prettierrc} or a {@code package.json} that lists
 * {@code "plugins": ["./x.cjs"]}, and any {@code prettier.config.cjs},
 * runs that file on the first save, whichever prettier reads it. So no
 * prettier is started for a file whose folder may not be started in
 * ({@code WorkspaceTrust.start}), nor for settings kept in a folder that
 * may not. On save that is said once per folder and nobody is asked; the
 * gesture asks.
 *
 * Everything that can go wrong — no opt-in, no binary, a syntax error
 * mid-edit, a hung process — degrades to "no change" and a log line,
 * never a dialog. A formatter that interrupts typing is worse than none.
 */
@org.openide.util.NbBundle.Messages({
    "# said once per folder when a save was not formatted; {0} - the name of the Format with Prettier action, as the editor's right-click menu shows it",
    "PrettierFormatter_saveNotFormatted=Saved without formatting. Prettier runs on save only with the settings of a "
            + "project you have trusted, because they can run code. {0}, on the editor\u2019s right-click menu, "
            + "formats this file now."
})
public final class PrettierFormatter {

    private static final Logger LOG = Logger.getLogger(PrettierFormatter.class.getName());

    /** Documents beyond this size save unformatted rather than stall the save. */
    static final int MAX_CHARS = 512_000;
    /** A hung prettier is killed after this many milliseconds. */
    static final long TIMEOUT_MS = 5_000;
    /** Formatted output ceiling (~8 MB): larger means something is wrong,
     *  and a truncated result must never be written into the document. */
    static final int OUTPUT_CAP_BYTES = 8 * 1024 * 1024;

    /** Every filename Prettier recognizes as its own configuration. */
    static final List<String> CONFIG_FILES = List.of(
            ".prettierrc", ".prettierrc.json", ".prettierrc.yml", ".prettierrc.yaml",
            ".prettierrc.json5", ".prettierrc.js", ".prettierrc.cjs", ".prettierrc.mjs",
            ".prettierrc.toml", "prettier.config.js", "prettier.config.cjs",
            "prettier.config.mjs");

    /** Runs the external process; a seam so tests never need a real prettier. */
    interface Runner {
        Result run(List<String> command, File workDir, String stdin)
                throws IOException, InterruptedException;
    }

    record Result(int exitCode, String stdout) {
    }

    private final Runner runner;

    public PrettierFormatter() {
        this(PrettierFormatter::exec);
    }

    PrettierFormatter(Runner runner) {
        this.runner = runner;
    }

    /**
     * The formatted text, or null whenever the save should proceed
     * untouched: project not opted in, prettier absent, text already
     * formatted, or any failure.
     */
    public String format(String text, File file) {
        if (text.length() > MAX_CHARS) {
            LOG.log(Level.FINE, "Skipping format-on-save, file too large: {0}", file);
            return null;
        }
        File dir = file.getParentFile();
        File settings = dir == null ? null : optingFolder(dir);
        if (settings == null) {
            return null;
        }
        String binary = binaryFor(dir, SILENTLY);
        // the silent question: format-on-save fires on every save and must never prompt
        File stranger = settingsFolders(dir).stream().filter(SILENTLY.negate()).findFirst().orElse(null);
        if (!SILENTLY.test(dir) || stranger != null) {
            if ((binary != null || findLocalBinary(dir) != null) && !stillChecking(dir)) {
                saySaveNotFormatted(stranger != null ? stranger : settings);
            }
            return null;
        }
        if (binary == null) {
            return null;
        }
        String formatted = runPrettier(text, file, dir, binary);
        return formatted == null || formatted.equals(text) ? null : formatted;
    }

    /** Whether a tool may be started for a folder with nobody asked. */
    private static final java.util.function.Predicate<File> SILENTLY =
            org.nmox.studio.rack.service.WorkspaceTrust::mayStart;

    /** The same for a gesture: the person's own two folders are never asked about, and what lies in them is theirs. */
    private static final java.util.function.Predicate<File> AT_A_GESTURE =
            dir -> SILENTLY.test(dir) || org.nmox.studio.rack.service.WorkspaceTrust.isOwnFolder(dir);

    private static final java.util.Set<String> SAID = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** Where a save that was not formatted is said. Tests replace it. */
    static volatile java.util.function.Consumer<String> say = PrettierFormatter::status;

    /** Says, once per folder per session, that saves are not formatted there and what formats the file. */
    private static void saySaveNotFormatted(File settings) {
        if (SAID.add(settings.getAbsolutePath())) {
            say.accept(Bundle.PrettierFormatter_saveNotFormatted(Bundle.CTL_FormatWithPrettier()));
        }
    }

    /** On the event thread the answer can be late; the next save has it, and nothing false is said about this one. */
    private static boolean stillChecking(File dir) {
        return org.nmox.studio.rack.service.WorkspaceTrust.start(dir, false).answer()
                == org.nmox.studio.rack.service.WorkspaceTrust.StartAnswer.NOT_YET;
    }

    /** Test hook: a new session. */
    static void forgetSaid() {
        SAID.clear();
    }

    private static void status(String text) {
        java.awt.EventQueue.invokeLater(() -> org.openide.awt.StatusDisplayer.getDefault()
                .setStatusText(org.nmox.studio.core.util.PlainStatus.text(text)));
    }

    /** What an explicit Format-with-Prettier request found. */
    public enum OnDemandOutcome {
        FORMATTED, ALREADY_FORMATTED, TOO_LARGE, NO_PRETTIER, FAILED,
        /** Nobody trusted the project, and the question was answered Keep Safe. */
        UNTRUSTED
    }

    /**
     * Asks for Workspace Trust before a gesture starts Prettier: the file,
     * and the folder the question is about (a seam; the real one is the
     * product's trust prompt). Only the explicit gesture asks: the save
     * hook never prompts. A file lying directly in the home folder or the
     * default workspace is not asked about, as with Debug File
     * ({@code WorkspaceTrust.requestTrustForFile}).
     */
    static volatile java.util.function.BiPredicate<File, File> trustAsk =
            org.nmox.studio.rack.service.WorkspaceTrust::requestTrustForFile;

    /**
     * {@code text} is non-null only for FORMATTED; {@code optedIn} says
     * whether the project carries a Prettier config, so the caller can
     * label a defaults-only run honestly.
     */
    public record OnDemand(OnDemandOutcome outcome, String text, boolean optedIn) {
    }

    /**
     * The explicit gesture (v1.196.0): unlike the silent on-save hook,
     * the user asked for Prettier BY NAME, so the project opt-in is not
     * required — a config-less project formats with Prettier's defaults
     * and the outcome says so. Everything else is identical: the same
     * size cap, the same trust-gated binary resolution, the same capped
     * output law.
     */
    public OnDemand formatOnDemand(String text, File file) {
        if (text.length() > MAX_CHARS) {
            return new OnDemand(OnDemandOutcome.TOO_LARGE, null, false);
        }
        File dir = file.getParentFile();
        if (dir == null) {
            return new OnDemand(OnDemandOutcome.FAILED, null, false);
        }
        boolean optedIn = projectOptedIn(dir);
        String local = findLocalBinary(dir);
        if (local == null && onPath.get() == null) {
            return new OnDemand(OnDemandOutcome.NO_PRETTIER, null, optedIn); // nothing to ask about
        }
        // A gesture is the moment to ask, as Run asks (3.7.0): about the
        // project the file belongs to, and about the folder whose settings
        // Prettier would read, where that is another one nobody trusted.
        // Keep Safe runs nothing.
        if (!SILENTLY.test(dir) && !trustAsk.test(file, projectFolder(file))) {
            return new OnDemand(OnDemandOutcome.UNTRUSTED, null, optedIn);
        }
        for (File settings : settingsFolders(dir)) {
            if (!AT_A_GESTURE.test(settings) && !trustAsk.test(null, settings)) {
                return new OnDemand(OnDemandOutcome.UNTRUSTED, null, optedIn);
            }
        }
        String binary = binaryFor(dir, AT_A_GESTURE);
        if (binary == null) {
            return new OnDemand(OnDemandOutcome.NO_PRETTIER, null, optedIn);
        }
        String formatted = runPrettier(text, file, dir, binary);
        if (formatted == null) {
            return new OnDemand(OnDemandOutcome.FAILED, null, optedIn);
        }
        return formatted.equals(text)
                ? new OnDemand(OnDemandOutcome.ALREADY_FORMATTED, null, optedIn)
                : new OnDemand(OnDemandOutcome.FORMATTED, formatted, optedIn);
    }

    /** The one process call both entry points share; null on any failure. */
    private String runPrettier(String text, File file, File dir, String binary) {
        try {
            Result result = runner.run(
                    List.of(binary, "--stdin-filepath", file.getAbsolutePath()), dir, text);
            if (result.exitCode() != 0) {
                // usually a syntax error mid-edit: a normal condition
                LOG.log(Level.FINE, "prettier exited {0} for {1}",
                        new Object[]{result.exitCode(), file});
                return null;
            }
            String formatted = result.stdout();
            return formatted.isEmpty() ? null : formatted;
        } catch (IOException ex) {
            LOG.log(Level.INFO, "prettier failed to run: {0}", ex.getMessage());
            return null;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return null;
        }
    }

    /**
     * True when some directory from {@code startDir} up to the repository
     * root carries a Prettier config file or a package.json that mentions
     * prettier (a "prettier" options key or dependency). Walks past
     * non-mentioning package.json files so a monorepo's root config still
     * counts, but never past the first {@code .git} — a personal
     * ~/.prettierrc or a stray package.json above the checkout is not the
     * project opting in.
     */
    static boolean projectOptedIn(File startDir) {
        return optingFolder(startDir) != null;
    }

    /** The project a file belongs to: the nearest folder with a manifest that can be asked about, else the file's own. */
    private static File projectFolder(File file) {
        return org.nmox.studio.rack.service.WorkspaceTrust.folderFor(file,
                org.nmox.studio.rack.devices.ProjectInspector::hasProjectManifest);
    }

    /** The folder whose settings opt {@code startDir} in ({@link #projectOptedIn}), or null. */
    static File optingFolder(File startDir) {
        for (File dir = startDir; dir != null; dir = dir.getParentFile()) {
            for (String name : CONFIG_FILES) {
                if (new File(dir, name).isFile()) {
                    return dir;
                }
            }
            File packageJson = new File(dir, "package.json");
            if (packageJson.isFile() && mentionsPrettier(packageJson)) {
                return dir;
            }
            if (isRepositoryRoot(dir)) {
                return null;
            }
        }
        return null;
    }

    /** The settings files Prettier reads that {@link #CONFIG_FILES} does not count as a project choosing it. */
    private static final List<String> MORE_SETTINGS = List.of(
            ".prettierrc.ts", ".prettierrc.mts", ".prettierrc.cts",
            "prettier.config.ts", "prettier.config.mts", "prettier.config.cts");

    /**
     * Every folder Prettier may take its settings from when it formats a
     * file in {@code startDir}, nearest first. This is Prettier's own walk
     * and not {@link #optingFolder}'s: measured with 3.9.6, it goes past a
     * {@code .git}, past a {@code package.json} that only depends on
     * prettier (or whose {@code prettier} is null) and past an
     * {@code .editorconfig}, up to the root of the disk. A trusted project
     * with no settings of its own therefore ran the plugin an untrusted
     * folder above it named (3.17.0). A settings file of the folder's own,
     * an empty one included, ends the walk.
     *
     * <p>A manifest that may hold settings counts and does not end it.
     * Doubt counts too: a {@code package.yaml}, a {@code package.json}
     * that cannot be read or that spells anything with an escape.
     */
    static List<File> settingsFolders(File startDir) {
        List<File> folders = new java.util.ArrayList<>();
        for (File dir = startDir.toPath().toAbsolutePath().normalize().toFile(); dir != null; dir = dir.getParentFile()) {
            File here = dir;
            if (java.util.stream.Stream.concat(CONFIG_FILES.stream(), MORE_SETTINGS.stream())
                    .anyMatch(name -> new File(here, name).isFile())) {
                folders.add(dir);
                return folders;
            }
            if (new File(dir, "package.yaml").isFile() || mayHoldSettings(new File(dir, "package.json"))) {
                folders.add(dir);
            }
        }
        return folders;
    }

    private static boolean mayHoldSettings(File packageJson) {
        if (!packageJson.isFile()) {
            return false;
        }
        try {
            String text = org.nmox.studio.core.util.BoundedReads.read(packageJson.toPath());
            return text.contains("\"prettier\"") || text.contains("\\u");
        } catch (IOException ex) {
            return true;
        }
    }

    /** {@code .git} is a directory in a checkout, a file in worktrees and submodules. */
    private static boolean isRepositoryRoot(File dir) {
        return new File(dir, ".git").exists();
    }

    /**
     * A cheap textual test — a {@code "prettier"} key anywhere in
     * package.json covers both the embedded-options form and a
     * (dev)dependency, without parsing JSON on every save.
     */
    private static boolean mentionsPrettier(File packageJson) {
        try {
            return org.nmox.studio.core.util.BoundedReads.read(packageJson.toPath())
                    .contains("\"prettier\"");
        } catch (IOException ex) {
            return false;
        }
    }

    /**
     * The nearest node_modules/.bin/prettier walking up from
     * {@code startDir}, falling back to a global install on the
     * augmented PATH; null when neither exists.
     *
     * <p>A committed node_modules/.bin/prettier is attacker-controlled
     * code in a cloned repo, so the project-LOCAL binary counts only where
     * {@code mayUse} says so of the folder that HOLDS that node_modules
     * (3.17.0): the walk goes up, and a folder above a trusted one is not
     * trusted with it. Until then the question was about the folder the
     * walk began in.
     */
    static String binaryFor(File startDir, java.util.function.Predicate<File> mayUse) {
        String local = findLocalBinary(startDir);
        if (local != null && mayUse.test(new File(local).getParentFile().getParentFile().getParentFile())) {
            return local;
        }
        return onPath.get();
    }

    /** The person's own prettier, or null. Tests replace it: a machine may have one or not. */
    static volatile java.util.function.Supplier<String> onPath = PrettierFormatter::globalBinary;

    private static String globalBinary() {
        String global = ToolLocator.resolve("prettier");
        // ToolLocator returns the bare name unchanged when nothing was found
        return global.contains(File.separator) ? global : null;
    }

    /**
     * The project-pinned prettier, or null when no ancestor inside the
     * repository has one — the same boundary as the opt-in walk, so the
     * binary that runs always belongs to the checkout that opted in.
     */
    static String findLocalBinary(File startDir) {
        for (File dir = startDir; dir != null; dir = dir.getParentFile()) {
            File bin = new File(dir, "node_modules/.bin/prettier");
            if (bin.canExecute()) {
                return bin.getAbsolutePath();
            }
            File cmd = new File(dir, "node_modules/.bin/prettier.cmd");
            if (cmd.isFile()) {
                return cmd.getAbsolutePath();
            }
            if (isRepositoryRoot(dir)) {
                return null;
            }
        }
        return null;
    }

    /** The real runner: stdout drained on its own thread, stdin fed, hard timeout. */
    static Result exec(List<String> command, File workDir, String stdin)
            throws IOException, InterruptedException {
        ProcessBuilder pb = ProcessSupport.startIn(ProcessSupport.builder(command), workDir);
        // the one departure from the hardened default: the document text
        // goes down stdin instead of the null device
        pb.redirectInput(ProcessBuilder.Redirect.PIPE);
        pb.redirectError(ProcessBuilder.Redirect.DISCARD);
        Process process = pb.start();
        AtomicReference<byte[]> output = new AtomicReference<>(new byte[0]);
        Thread drain = Threads.daemon(() -> {
            try (InputStream in = process.getInputStream()) {
                // cap+1 so overflow is detectable, then keep draining to EOF
                // (never applied — see below) so the child can't pipe-deadlock
                output.set(in.readNBytes(OUTPUT_CAP_BYTES + 1));
                in.transferTo(OutputStream.nullOutputStream());
            } catch (IOException ex) {
                // process died; the exit code tells the story
            }
        }, "prettier-stdout");   // an unbounded read must never pin shutdown
        drain.start();
        try (OutputStream out = process.getOutputStream()) {
            out.write(stdin.getBytes(StandardCharsets.UTF_8));
        }
        if (!process.waitFor(TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
            // a node wrapper's grandchild survives destroyForcibly(); the
            // tree kill is the orphan guarantee every other spawn honors
            ProcessSupport.killTreeAndWait(process, java.time.Duration.ofSeconds(2));
            LOG.log(Level.INFO, "prettier timed out after {0} ms, killed", TIMEOUT_MS);
            return new Result(-1, "");
        }
        drain.join(1_000);
        byte[] bytes = output.get();
        if (bytes.length > OUTPUT_CAP_BYTES) {
            // a truncated format result written into the document would
            // destroy the file's tail — refuse it outright, save as-is
            LOG.log(Level.INFO, "prettier output exceeded {0} bytes, refused", OUTPUT_CAP_BYTES);
            return new Result(-1, "");
        }
        return new Result(process.exitValue(), new String(bytes, StandardCharsets.UTF_8));
    }
}
