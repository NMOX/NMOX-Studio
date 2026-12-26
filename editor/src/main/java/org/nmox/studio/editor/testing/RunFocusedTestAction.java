package org.nmox.studio.editor.testing;

import java.awt.event.ActionEvent;
import java.io.File;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.text.BadLocationException;
import javax.swing.text.Document;
import javax.swing.text.Element;
import javax.swing.text.JTextComponent;
import org.netbeans.api.editor.EditorActionRegistration;
import org.netbeans.api.editor.EditorActionRegistrations;
import org.netbeans.editor.BaseAction;
import org.nmox.studio.rack.devices.ProjectInspector;
import org.nmox.studio.core.spi.LiveRuns;
import org.nmox.studio.rack.engine.CommandExecutor;
import org.openide.awt.StatusDisplayer;
import org.openide.filesystems.FileObject;
import org.openide.loaders.DataObject;

/**
 * Run the test under the cursor - the developer's actual inner loop.
 * Scans upward from the caret for the nearest test declaration and
 * runs exactly that one through the project's own runner, with output
 * (and clickable failure locations) in a "Focused Test" tab.
 */
@EditorActionRegistrations({
    @EditorActionRegistration(name = "nmox-run-focused-test", mimeType = "text/javascript",
            popupPath = "", popupPosition = 7900),
    @EditorActionRegistration(name = "nmox-run-focused-test", mimeType = "text/typescript",
            popupPath = "", popupPosition = 7900),
    @EditorActionRegistration(name = "nmox-run-focused-test", mimeType = "text/x-python",
            popupPath = "", popupPosition = 7900),
    @EditorActionRegistration(name = "nmox-run-focused-test", mimeType = "text/x-go",
            popupPath = "", popupPosition = 7900),
    @EditorActionRegistration(name = "nmox-run-focused-test", mimeType = "text/x-rust",
            popupPath = "", popupPosition = 7900),
    @EditorActionRegistration(name = "nmox-run-focused-test", mimeType = "text/x-elixir",
            popupPath = "", popupPosition = 7900),
    @EditorActionRegistration(name = "nmox-run-focused-test", mimeType = "text/x-php5",
            popupPath = "", popupPosition = 7900)
})
public class RunFocusedTestAction extends BaseAction {

    private static final Pattern JS_TEST = Pattern.compile(
            "(?:it|test|describe)(?:\\.\\w+)?\\(\\s*['\"`](.+?)['\"`]");
    private static final Pattern PY_TEST = Pattern.compile("def\\s+(test_\\w+)");
    private static final Pattern GO_TEST = Pattern.compile("func\\s+(Test\\w+)");
    // A bare `fn` is NOT a test: `cargo test <helper-fn>` matches nothing,
    // exits ZERO ("0 passed; 0 failed", measured on cargo 1.95), and the
    // action would report "Focused test PASSED" for code that never ran —
    // the v1.257.0 false-green class. Only a fn under a test attribute
    // counts: #[test], #[tokio::test], #[rstest], #[test_case(...)], with
    // optional further attributes (#[ignore]) between it and the fn.
    // No nested quantifiers (the v1.32.0 ReDOS-by-idiom rule, and the
    // find-sec-bugs detector is syntactic — it flags the (group-star)*
    // SHAPE even written possessively): after the test attribute one
    // lazy single-class scan reaches the fn. `;{}` are excluded so the
    // scan can neither cross into a body (a helper fn after a test's
    // `{` never matches) nor leak from `#[cfg(test)] mod tests {` to
    // the fns inside — the brace blocks it.
    private static final Pattern RS_TEST = Pattern.compile(
            "#\\[(?=[^\\]]*test)[^\\]]*\\][^;{}]*?\\bfn\\s+(\\w+)");
    private static final Pattern EX_TEST = Pattern.compile("test\\s+\"(.+?)\"");
    // PHPUnit's two declaration shapes: the classic test-prefixed method
    // and the PHP 8 #[Test] attribute on an arbitrarily named method.
    // The name lands in group 1 either way.
    private static final Pattern PHP_TEST = Pattern.compile(
            "(?:#\\[Test\\]\\s*public\\s+function|public\\s+function(?=\\s+test))\\s+(\\w+)\\s*\\(");

    public RunFocusedTestAction() {
        super("nmox-run-focused-test");
    }

    @Override
    public void actionPerformed(ActionEvent evt, JTextComponent target) {
        if (target == null) {
            return;
        }
        Document doc = target.getDocument();
        FileObject fo = fileOf(doc);
        if (fo == null) {
            return;
        }
        File file = org.openide.filesystems.FileUtil.toFile(fo);
        String mime = (String) doc.getProperty("mimeType");
        int caretLine = lineOf(doc, target.getCaretPosition());
        String name = nearestMatch(doc, target.getCaretPosition(), patternFor(mime));

        if (!runDiscovered(file, mime, name, caretLine)) {
            StatusDisplayer.getDefault().setStatusText(
                    name == null ? org.openide.util.NbBundle.getMessage(RunFocusedTestAction.class, "RunFocusedTestAction_noTest")
                            : org.openide.util.NbBundle.getMessage(RunFocusedTestAction.class, "RunFocusedTestAction_noTestNamed", name));
        }
    }

    /** Suffix of the Angular CLI's Vitest-backed test builder, under either package that has shipped it. */
    private static final String UNIT_TEST_BUILDER = ":unit-test";

    /**
     * Whether the Angular project that owns {@code file} tests through the
     * CLI's unit-test builder, read from {@code angular.json}: the project
     * whose {@code root} is the longest prefix of the file's path, and its
     * {@code test} target under {@code architect} (or {@code targets}, the
     * newer spelling). A workspace file that is missing, over the read cap,
     * not JSON or not shaped like a workspace answers false, which leaves
     * the choice of runner exactly as it was.
     */
    static boolean usesUnitTestBuilder(File ngRoot, File file) {
        org.json.JSONObject projects;
        try {
            projects = new org.json.JSONObject(org.nmox.studio.core.util.BoundedReads.read(
                    new File(ngRoot, "angular.json").toPath())).optJSONObject("projects");
        } catch (java.io.IOException | RuntimeException unreadable) {
            return false;
        }
        if (projects == null) {
            return false;
        }
        String rel = ngRoot.toPath().relativize(file.toPath()).toString().replace('\\', '/');
        String builder = null;
        int best = -1;
        for (String key : new java.util.TreeSet<>(projects.keySet())) {
            org.json.JSONObject project = projects.optJSONObject(key);
            if (project == null) {
                continue;
            }
            String projectRoot = project.optString("root", "");
            boolean owns = projectRoot.isEmpty() || rel.startsWith(projectRoot.endsWith("/") ? projectRoot : projectRoot + "/");
            if (!owns || projectRoot.length() <= best) {
                continue;
            }
            org.json.JSONObject targets = project.optJSONObject("architect");
            if (targets == null) {
                targets = project.optJSONObject("targets");
            }
            org.json.JSONObject test = targets == null ? null : targets.optJSONObject("test");
            best = projectRoot.length();
            builder = test == null ? null : test.optString("builder", null);
        }
        return builder != null && builder.endsWith(UNIT_TEST_BUILDER);
    }

    /**
     * Runs one test through the ONE execution path both surfaces share
     * — the editor gesture and the Tests window: command assembly
     * ({@link #commandFor}), the Workspace Trust gate BEFORE the spawn
     * (a focused test EXECUTES the project's committed code — the same
     * inward flow the debug action gates; missed by the v1.103.0 sweep,
     * found by the v1.223.0 Angular pass, DapDebugAction idiom), and
     * the CommandExecutor lane. Returns false only when no runner
     * exists for this mime/name — the caller phrases that refusal; a
     * trust decline speaks here and counts as dispatched.
     */
    public static boolean runDiscovered(File file, String mime, String name, int line) {
        Focused focused = commandFor(mime, file, name, line);
        if (focused == null) {
            return false;
        }
        // one file the person pointed at: asked as for one file
        if (!org.nmox.studio.rack.service.WorkspaceTrust.requestTrustForFile(file, focused.dir())) {
            StatusDisplayer.getDefault().setStatusText(
                    org.openide.util.NbBundle.getMessage(RunFocusedTestAction.class, "RunFocusedTestAction_notTrusted"));
            return true;
        }
        StatusDisplayer.getDefault().setStatusText(org.openide.util.NbBundle.getMessage(RunFocusedTestAction.class, "RunFocusedTestAction_running",
                name != null ? name : org.openide.util.NbBundle.getMessage(RunFocusedTestAction.class, "RunFocusedTestAction_line", String.valueOf(line))));
        CommandExecutor.showOutput("Focused Test");
        // The run joins LiveRuns (v2.70.0) so the toolbar ■ can stop it — a
        // test that opens a server and never exits, or a runner left in
        // watch mode, had NO stop on screen (the v2.69.10 law's third lane;
        // the Tests window's Run rides this same method).
        String runId = "focused-test:" + file.getAbsolutePath() + "#" + RUN_SEQ.incrementAndGet();
        String runLabel = org.openide.util.NbBundle.getMessage(RunFocusedTestAction.class, "RunFocusedTestAction_running",
                name != null ? name : org.openide.util.NbBundle.getMessage(RunFocusedTestAction.class, "RunFocusedTestAction_line", String.valueOf(line)));
        CommandExecutor.Handle handle = CommandExecutor.run("Focused Test", focused.dir(), Map.of(),
                focused.command(), l -> { }, code -> {
                    LiveRuns.remove(runId);
                    // STOP reads STOPPED (v2.69.15), one registry over
                    StatusDisplayer.getDefault().setStatusText(org.nmox.studio.core.util.PlainStatus.text(LiveRuns.wasStoppedByUser(runId)
                            ? org.openide.util.NbBundle.getMessage(RunFocusedTestAction.class, "RunFocusedTestAction_stopped")
                            : code == 0 ? org.openide.util.NbBundle.getMessage(RunFocusedTestAction.class, "RunFocusedTestAction_passed")
                            : org.openide.util.NbBundle.getMessage(RunFocusedTestAction.class, "RunFocusedTestAction_failed", String.valueOf(code))));
                });
        LiveRuns.add(new LiveRuns.Run(runId, runLabel, handle::kill));
        return true;
    }

    private static final java.util.concurrent.atomic.AtomicLong RUN_SEQ =
            new java.util.concurrent.atomic.AtomicLong();

    record Focused(List<String> command, File dir) {
    }

    /**
     * The workspace's own Angular CLI, else the name for the PATH to
     * answer. On Windows the file npm calls {@code ng} is a script for a
     * Unix shell, and the program is {@code ng.cmd} beside it.
     */
    static String ngFor(File ngRoot) {
        return ownOr(new File(ngRoot, "node_modules/.bin"), "ng");
    }

    /** The tool in the project's own folder of tools, else its name. Composer writes its tools twice as npm does, with a {@code .bat}. */
    static String ownOr(File bin, String tool) {
        File own = org.openide.util.BaseUtilities.isWindows()
                ? org.nmox.studio.core.process.ToolLocator.foundIn(bin, tool) : new File(bin, tool);
        return own != null && own.isFile() ? own.getAbsolutePath() : tool;
    }

    static Focused commandFor(String mime, File file, String name, int line) {
        // up to the relevant manifest so runners resolve correctly, and no
        // higher than a folder that can be trusted: a stray manifest in the
        // home folder is not the project of everything beneath it (3.17.0)
        File root = org.nmox.studio.rack.service.WorkspaceTrust.folderFor(file, ProjectInspector::hasProjectManifest);
        String path = file.getAbsolutePath();
        return switch (mime) {
            case "text/javascript", "text/typescript" -> {
                // Deno workspaces test with the runtime's own runner. The
                // --filter argument is a SUBSTRING match unless wrapped in
                // /slashes/ as a regex (the v1.257.0 lesson: metacharacters
                // in real test names must be escaped or the filter silently
                // matches nothing and reports a false green).
                // BOUNDED walk (LanguageServers.rootAbove): stops at the
                // repo's .git and at 8 levels — a stray ~/deno.json (real:
                // deno's config discovery reads ancestors) must never
                // hijack another project's test runner
                File denoRoot = org.nmox.studio.editor.lsp.LanguageServers
                        .rootAbove(file.getParentFile(), "deno.json", "deno.jsonc");
                if (denoRoot != null) {
                    // "/" additionally escaped: it would terminate deno's
                    // /.../ regex wrapper (JS regex accepts \/; the shared
                    // escaper must NOT learn it — go's RE2 rejects it)
                    String pattern = name == null ? null
                            : org.nmox.studio.rack.devices.TestDevice
                                    .regexLiteral(name).replace("/", "\\/");
                    yield pattern == null
                            ? new Focused(List.of("deno", "test", path), denoRoot)
                            : new Focused(List.of("deno", "test", "--filter",
                                    "/^" + pattern + "$/", path), denoRoot);
                }
                // The Angular workspace root is found by walking up for
                // angular.json ITSELF — the generic manifest walk above
                // stops at src/ because Angular's src/index.html is a
                // STATIC-kind manifest (v1.34.0), which both mislocates
                // the root and hides angular.json (found LIVE: the trust
                // prompt named ngdemo/src, and the branch fell to jest).
                File ngRoot = org.nmox.studio.editor.lsp.LanguageServers
                        .rootAbove(file.getParentFile(), "angular.json");
                // Angular 21 and later test through the CLI's own unit-test
                // builder, which runs Vitest INSIDE the CLI's build. `ng new`
                // therefore declares vitest, and the rule below (a declared
                // vitest outranks ng) picked the one command that cannot
                // work there. Measured 2026-11-13 on a generated Angular 22.2
                // workspace: `npx vitest run -t … <spec>` exits 1, `ng test
                // --browsers=ChromeHeadless` exits 1 (the builder wants a
                // Vitest browser provider for that option), and `ng test
                // --watch=false --include=<spec> --filter=<name>` exits 0.
                // So the workspace file decides, per project: this builder
                // goes through ng, with the name as its filter (a regular
                // expression there, so the name is made a literal).
                if (ngRoot != null && usesUnitTestBuilder(ngRoot, file)) {
                    if (!file.getName().endsWith(".spec.ts")) {
                        yield null; // only a spec file can be handed to ng test
                    }
                    String rel = ngRoot.toPath().relativize(file.toPath())
                            .toString().replace('\\', '/');
                    List<String> cmd = new java.util.ArrayList<>(List.of(
                            ngFor(ngRoot),
                            "test", "--watch=false", "--include=" + rel));
                    if (name != null) {
                        cmd.add("--filter=" + org.nmox.studio.rack.devices.TestDevice.regexLiteral(name));
                    }
                    yield new Focused(List.copyOf(cmd), ngRoot);
                }
                File depRoot = ngRoot != null ? ngRoot : root;
                boolean vitest = ProjectInspector.firstDependency(depRoot, "vitest") != null;
                boolean jest = ProjectInspector.firstDependency(depRoot, "jest") != null;
                // An Angular workspace with neither runner declared tests
                // through the CLI's own runner (Karma by default) — the old
                // blind `npx jest` fallback failed for every Angular dev.
                // Karma has no test-NAME filter, so file-level focus via
                // --include is the honest ceiling; --watch=false makes it
                // one-shot, ChromeHeadless keeps it windowless.
                if (!vitest && !jest && ngRoot != null) {
                    if (!file.getName().endsWith(".spec.ts")) {
                        yield null; // only a spec file can be focused via ng test
                    }
                    String ng = ngFor(ngRoot);
                    String rel = ngRoot.toPath().relativize(file.toPath())
                            .toString().replace('\\', '/');
                    yield new Focused(List.of(ng, "test", "--watch=false",
                            "--browsers=ChromeHeadless", "--include=" + rel), ngRoot);
                }
                if (name == null) {
                    yield null;
                }
                yield new Focused(vitest
                        ? List.of("npx", "vitest", "run", "-t", name, path)
                        : List.of("npx", "jest", path, "-t", name), root);
            }
            case "text/x-python" -> name == null ? null
                    : new Focused(List.of("python3", "-m", "pytest", path + "::" + name, "-v"), root);
            case "text/x-go" -> name == null ? null
                    : new Focused(List.of("go", "test", "-run", "^" + name + "$", "./..."), root);
            case "text/x-rust" -> name == null ? null
                    : new Focused(List.of("cargo", "test", name), root);
            case "text/x-elixir" ->
                new Focused(List.of("mix", "test", path + ":" + line), root);
            case "text/x-php5" -> {
                if (name == null) {
                    yield null;
                }
                // like the jest/vitest split: prefer the project's own
                // runner (composer's vendor/bin) over a global install
                String phpunit = ownOr(new File(root, "vendor/bin"), "phpunit");
                yield new Focused(List.of(phpunit, "--filter", name,
                        root.toPath().relativize(file.toPath()).toString()), root);
            }
            default -> null;
        };
    }

    public static Pattern patternFor(String mime) {
        return switch (mime) {
            case "text/javascript", "text/typescript" -> JS_TEST;
            case "text/x-python" -> PY_TEST;
            case "text/x-go" -> GO_TEST;
            case "text/x-rust" -> RS_TEST;
            case "text/x-elixir" -> EX_TEST;
            case "text/x-php5" -> PHP_TEST;
            default -> null;
        };
    }

    /** Nearest declaration at or above the caret. */
    static String nearestMatch(Document doc, int caret, Pattern pattern) {
        if (pattern == null) {
            return null;
        }
        try {
            String upToCaret = doc.getText(0, Math.min(doc.getLength(),
                    caret + 200 > doc.getLength() ? doc.getLength() : caret + 200));
            Matcher m = pattern.matcher(upToCaret);
            String best = null;
            while (m.find()) {
                if (m.start() > caret + 200) {
                    break;
                }
                best = m.group(1);
            }
            return best;
        } catch (BadLocationException ex) {
            return null;
        }
    }

    private static int lineOf(Document doc, int offset) {
        Element root = doc.getDefaultRootElement();
        return root.getElementIndex(offset) + 1;
    }

    private static FileObject fileOf(Document doc) {
        Object sdp = doc.getProperty(Document.StreamDescriptionProperty);
        if (sdp instanceof DataObject dataObject) {
            return dataObject.getPrimaryFile();
        }
        return sdp instanceof FileObject fo ? fo : null;
    }
}
