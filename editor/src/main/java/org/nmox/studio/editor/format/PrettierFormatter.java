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
 * Everything that can go wrong — no opt-in, no binary, a syntax error
 * mid-edit, a hung process — degrades to "no change" and a log line,
 * never a dialog. A formatter that interrupts typing is worse than none.
 */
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
        if (dir == null || !projectOptedIn(dir)) {
            return null;
        }
        String binary = resolveBinary(dir);
        if (binary == null) {
            return null;
        }
        String formatted = runPrettier(text, file, dir, binary);
        return formatted == null || formatted.equals(text) ? null : formatted;
    }

    /** What an explicit Format-with-Prettier request found. */
    public enum OnDemandOutcome {
        FORMATTED, ALREADY_FORMATTED, TOO_LARGE, NO_PRETTIER, FAILED,
        /** The project carries its own Prettier, nobody trusted the project, and the question was answered Keep Safe. */
        UNTRUSTED
    }

    /**
     * Asks for Workspace Trust in the folder whose {@code node_modules}
     * holds the Prettier a gesture wants to run (a seam; the real one is
     * the product's trust prompt). Only the explicit gesture asks: the
     * save hook never prompts.
     */
    static volatile java.util.function.Predicate<File> trustAsk =
            dir -> org.nmox.studio.rack.service.WorkspaceTrust.requestTrust(dir);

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
        String binary = resolveBinary(dir);
        if (binary == null) {
            // "Prettier not found" was the answer for a project that HAS
            // one in its node_modules and has not been trusted (3.7.0):
            // true of the PATH and false of the project. A gesture is the
            // moment to ask, as Run asks; Keep Safe runs nothing and the
            // outcome says which of the two it was.
            String local = findLocalBinary(dir);
            if (local == null) {
                return new OnDemand(OnDemandOutcome.NO_PRETTIER, null, optedIn);
            }
            File owner = new File(local).getParentFile().getParentFile().getParentFile();
            if (!trustAsk.test(owner)) {
                return new OnDemand(OnDemandOutcome.UNTRUSTED, null, optedIn);
            }
            binary = resolveBinary(dir);
            if (binary == null) {
                return new OnDemand(OnDemandOutcome.NO_PRETTIER, null, optedIn);
            }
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
        for (File dir = startDir; dir != null; dir = dir.getParentFile()) {
            for (String name : CONFIG_FILES) {
                if (new File(dir, name).isFile()) {
                    return true;
                }
            }
            File packageJson = new File(dir, "package.json");
            if (packageJson.isFile() && mentionsPrettier(packageJson)) {
                return true;
            }
            if (isRepositoryRoot(dir)) {
                return false;
            }
        }
        return false;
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
     */
    static String resolveBinary(File startDir) {
        // A committed node_modules/.bin/prettier is attacker-controlled
        // code in a cloned repo; running it on Ctrl+S is RCE. Only use
        // the project-LOCAL binary when the workspace is trusted (a
        // SILENT check — format-on-save fires on every save, must never
        // prompt); untrusted, fall back to the user's own global
        // prettier. Mirrors the LSP gate and the debug-action gate.
        if (org.nmox.studio.rack.service.WorkspaceTrust.mayStart(startDir)) {
            String local = findLocalBinary(startDir);
            if (local != null) {
                return local;
            }
        }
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
