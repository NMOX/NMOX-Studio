package org.nmox.studio.rack.devices;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.nmox.studio.rack.ui.controls.Knob;
import org.nmox.studio.rack.ui.controls.LcdDisplay;
import org.nmox.studio.rack.ui.controls.RackButton;
import org.nmox.studio.rack.ui.controls.RackStyle;
import org.nmox.studio.rack.ui.controls.ToggleSwitch;

/**
 * VERITAS Test Harness: runs the test suite and shows a live pass/fail
 * tally parsed from runner output (jest/vitest/mocha style summaries).
 */
public class TestDevice extends CommandDevice {

    // append-only: persisted patches store the knob index, not the label,
    // so a REORDERED array reads a saved patch as a different runner. New
    // positions go at the END; KindVocabularyGateTest pins this exact order.
    private static final String[] FRAMEWORKS = {"auto", "jest", "vitest", "mocha", "playwright", "cypress", "pytest", "cargo", "go", "mvn", "rspec", "phpunit", "mix", "rebar3", "clojure", "swift", "dotnet", "dart", "sbt", "stack", "zig", "dune", "crystal", "bun", "deno", "forge", "gleam", "julia", "nim", "dlang", "racket", "elm", "purescript", "vlang", "fortran", "ada", "cairo", "move", "aiken", "node",
        // appended v2.186.0: AUTO has resolved a Gradle project to `gradle
        // test` since the lane shipped and the knob never offered it, so
        // the one runner you could not dial was the one AUTO would pick;
        // rescript rides along so its grey has a name a user can ask for
        "gradle", "rescript"};

    private static final Pattern PASSED = Pattern.compile("(\\d+)\\s+(?:passed|passing)");
    private static final Pattern FAILED = Pattern.compile("(\\d+)\\s+(?:failed|failing)");
    // node:test speaks TAP, whose summary counts read "# pass 3" / "# fail 1"
    // — no "passed"/"failed" word anywhere, so the tally above never moved on
    // a `node --test` project (v1.252.0, the QA persona's find). From Node 23 on
    // it writes for people into a pipe as well: "ℹ pass 3" / "ℹ fail 1", and the
    // tally stood still again until 3.24.15
    private static final Pattern TAP_PASS = Pattern.compile("^[#\u2139]\\s*pass\\s+(\\d+)\\s*$");
    private static final Pattern TAP_FAIL = Pattern.compile("^[#\u2139]\\s*fail\\s+(\\d+)\\s*$");
    private static final String[] COVERAGE_MINIMUMS = {"off", "50", "60", "70", "80", "90"};
    /** Failing test names, per runner family. */
    private static final Pattern[] FAILURE_LINES = {
        Pattern.compile("^\\s*[✕×✗]\\s+(.+?)(?:\\s+\\(?\\d+\\s*ms\\)?)?$"), // jest/vitest
        Pattern.compile("^FAILED\\s+(\\S+)"),                                  // pytest node id
        Pattern.compile("^test (\\S+) \\.\\.\\. FAILED$"),                     // cargo
        Pattern.compile("^--- FAIL: (\\S+)"),                                  // go
        Pattern.compile("^\\[FAIL[.:][^\\]]*\\]\\s+([A-Za-z0-9_]+)"),          // forge
        // TAP (node:test): "not ok 4 - SAVE10 takes ten percent off"; the
        // trailing " # ..." directive is TAP metadata, not part of the name
        Pattern.compile("^not ok \\d+\\s+-\\s+(.+?)(?:\\s+#.*)?$"),
        // the same from Node 23 on: "✖ takes ten percent off (5.9ms)". Its time is asked for,
        // because ESLint ends with the same mark: "✖ 3 problems (3 errors, 0 warnings)"
        Pattern.compile("^\\s*\u2716\\s+(.+?)\\s+\\(\\d[\\d.]*ms\\)(?:\\s+#.*)?$"),
    };
    /** Node 23 names every failed test once more under this line, and there without the suites around them. */
    private static final String NODE_FAILED_TESTS = "\u2716 failing tests:";
    /** Coverage summaries: istanbul text-summary, pytest-cov TOTAL, go -cover. */
    private static final Pattern[] COVERAGE_LINES = {
        Pattern.compile("^Lines\\s*:\\s*([\\d.]+)%"),
        Pattern.compile("^TOTAL\\s+\\d+\\s+\\d+\\s+([\\d.]+)%"),
        Pattern.compile("coverage:\\s+([\\d.]+)% of statements"),
    };

    /** The RUNNER knob's positions, in their on-disk index order. */
    static List<String> runners() {
        return List.of(FRAMEWORKS);
    }

    private final Knob frameworkKnob;
    private final ToggleSwitch coverageSwitch;
    private final Knob covMinKnob;
    private final LcdDisplay tallyLcd;
    private final java.util.List<String> failures = new java.util.concurrent.CopyOnWriteArrayList<>();
    private volatile int passed;
    private volatile int failed;
    private volatile double coverage = -1;

    public TestDevice() {
        super("test", "VERITAS", "TEST HARNESS", new Color(99, 197, 70), 2);

        RackButton run = place(new RackButton("TEST", RackStyle.GO), RackStyle.TRANSPORT_X, 52);
        run.setCommandPreview(this::commandPreview);
        RackButton stop = place(new RackButton("STOP", RackStyle.STOP), RackStyle.TRANSPORT_STOP_X, 52);
        frameworkKnob = place(new Knob("RUNNER", FRAMEWORKS, 0), 180, 40);
        coverageSwitch = place(new ToggleSwitch("COVER", false), 254, 42);
        covMinKnob = place(new Knob("MIN COV", COVERAGE_MINIMUMS, 0), 324, 40);
        covMinKnob.setToolTipText("Coverage floor (needs COVER on): below it, FAIL fires instead of OK");
        tallyLcd = place(new LcdDisplay(130, 1), 44, 94);
        tallyLcd.getAccessibleContext().setAccessibleName("test tally");
        tallyLcd.setText("P:0 F:0");
        RackButton failuresButton = place(new RackButton("FAILURES", RackStyle.QUERY), 400, 52);
        failuresButton.setToolTipText("The failing tests by name — with one-click re-run of just those");

        run.addActionListener(e -> primaryAction());
        stop.addActionListener(e -> stopByUser());
        failuresButton.addActionListener(e -> showFailures());

        param("framework", frameworkKnob);
        param("coverage", coverageSwitch);
        param("covMin", covMinKnob);
    }

    @Override
    protected void primaryAction() {
        passed = 0;
        failed = 0;
        coverage = -1;
        failures.clear();
        onEdt(() -> {
            tallyLcd.setTextColor(org.nmox.studio.rack.ui.controls.RackStyle.LCD_TEXT);
            tallyLcd.setText("P:0 F:0");
        });
        launch(buildCommand());
    }

    /**
     * A green suite with thin coverage is not green. With COVER on and
     * MIN COV dialed, a measured percentage under the floor fails the
     * run - jacks and LEDs alike. Unmeasured coverage never gates:
     * the device refuses to punish runners it can't read.
     */
    @Override
    protected boolean overallSuccess(int exitCode) {
        if (exitCode != 0) {
            return false;
        }
        int floor = coverageMinimum();
        if (floor > 0 && coverage >= 0 && coverage < floor) {
            double measured = coverage;
            onEdt(() -> {
                tallyLcd.setTextColor(new Color(255, 90, 80));
                tallyLcd.setText("COV " + Math.round(measured) + "% < MIN " + floor);
            });
            return false;
        }
        return true;
    }

    int coverageMinimum() {
        String sel = covMinKnob.getSelectedOption();
        return "off".equals(sel) ? 0 : Integer.parseInt(sel);
    }

    /** The failing test's name if this line reports one, else null. */
    static String failedTestName(String line) {
        for (Pattern p : FAILURE_LINES) {
            Matcher m = p.matcher(line);
            if (m.find()) {
                return m.group(1).trim();
            }
        }
        return null;
    }

    /**
     * The pass/fail counts this line reports, as {passed, failed} with -1
     * for "this line says nothing about that count". Word-based summaries
     * (jest/vitest/mocha) and TAP summaries (node:test) both land here so
     * the tally has ONE tested home.
     */
    static int[] tallyFrom(String line) {
        int p = -1, f = -1;
        Matcher m = PASSED.matcher(line);
        if (m.find()) {
            p = Numbers.intOrZero(m.group(1));
        }
        m = FAILED.matcher(line);
        if (m.find()) {
            f = Numbers.intOrZero(m.group(1));
        }
        m = TAP_PASS.matcher(line);
        if (m.matches()) {
            p = Numbers.intOrZero(m.group(1));
        }
        m = TAP_FAIL.matcher(line);
        if (m.matches()) {
            f = Numbers.intOrZero(m.group(1));
        }
        return new int[]{p, f};
    }

    /** The coverage percentage if this line carries one, else -1. */
    static double coveragePercent(String line) {
        for (Pattern p : COVERAGE_LINES) {
            Matcher m = p.matcher(line);
            if (m.find()) {
                return Double.parseDouble(m.group(1));
            }
        }
        return -1;
    }

    /**
     * A failure NAME escaped for the regex name filters the runners
     * accept (jest/vitest/bun {@code -t}, node
     * {@code --test-name-pattern}, go {@code -run}, forge
     * {@code --match-test}, deno's {@code /.../} filter form). The
     * names arrive verbatim from test output, and real test names
     * carry regex metacharacters constantly — "applies discount
     * (10%)", "totals $10.00", "[edge] handles null". Passed RAW, the
     * name becomes a DIFFERENT regex: measured live on node 22,
     * {@code --test-name-pattern 'applies discount (10%)'} skipped
     * the failing test of that exact name and reported PASS — a
     * re-run-failed that answers green while the failure never ran.
     * {@link Pattern#quote} is not the fix: its {@code \Q...\E}
     * envelope is Java-only, and these engines are JS regex
     * (jest/vitest/bun/node/deno), RE2 (go) and Rust regex (forge).
     * Backslash-escaping each metacharacter is the one dialect all of
     * them share.
     */
    public static String regexLiteral(String name) {
        StringBuilder sb = new StringBuilder(name.length() + 8);
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if ("\\^$.|?*+()[]{}".indexOf(c) >= 0) {
                sb.append('\\');
            }
            sb.append(c);
        }
        return sb.toString();
    }

    /**
     * The re-run command for exactly the named failures, per runner -
     * null when the runner has no name filter worth trusting.
     */
    static List<String> rerunFailedCommand(String framework, List<String> names) {
        if (names.isEmpty()) {
            return null;
        }
        String alternation = names.stream().map(TestDevice::regexLiteral)
                .collect(java.util.stream.Collectors.joining("|"));
        return switch (framework) {
            case "jest" -> List.of("npx", "jest", "-t", alternation);
            // node:test filters by regex over the test name (node 18.13+)
            case "node" -> List.of("node", "--test", "--test-name-pattern", alternation);
            case "bun" -> List.of("bun", "test", "-t", alternation);
            // deno's --filter is a SUBSTRING match unless wrapped in
            // slashes, so the bare "a|b" join could never match two
            // names — the /.../ form makes it the regex the join needs.
            // "/" inside a NAME is additionally escaped here (it would
            // terminate the wrapper; JS regex accepts \/ — go's RE2
            // rejects it, so the shared escaper must not learn it)
            case "deno" -> List.of("deno", "test", "--filter",
                    "/" + alternation.replace("/", "\\/") + "/");
            case "vitest" -> List.of("npx", "vitest", "run", "-t", alternation);
            case "pytest" -> {
                List<String> cmd = new ArrayList<>(List.of("python3", "-m", "pytest"));
                cmd.addAll(names); // node ids re-run directly
                yield cmd;
            }
            case "cargo" -> {
                List<String> cmd = new ArrayList<>(List.of("cargo", "test"));
                cmd.addAll(names);
                yield cmd;
            }
            case "go" -> List.of("go", "test", "./...", "-run", alternation);
            case "forge" -> List.of("forge", "test", "--match-test", alternation);
            default -> null;
        };
    }

    /**
     * Runs the named failures of {@code openedIn} again; false when nothing
     * was started. The window stays open beside the rack, and the names mean
     * nothing in another project.
     */
    boolean rerunFailed(java.io.File openedIn, List<String> names) {
        if (org.nmox.studio.core.util.AskedIn.project(openedIn).left(projectDir(), () -> sayNotRerun(openedIn))) {
            return false;
        }
        if (isDisposed()) {
            sayNotRerun(openedIn);
            return false;
        }
        List<String> cmd = rerunFailedCommand(effectiveFramework(), names);
        if (cmd == null) {
            return false;
        }
        int passedBefore = passed;
        int failedBefore = failed;
        List<String> before = List.copyOf(failures);
        passed = 0;
        failed = 0;
        failures.clear();
        if (!launch(cmd)) {
            // refused, and said there: the list to run again is still the list
            passed = passedBefore;
            failed = failedBefore;
            failures.addAll(before);
            return false;
        }
        return true;
    }

    /** A device that has left the rack starts nothing, and until 3.24.13 the button said nothing either. */
    private void sayNotRerun(java.io.File openedIn) {
        String name = org.nmox.studio.core.util.PlainText.visible(openedIn.getName());
        org.nmox.studio.rack.service.SpokenRefusal.say(getTitle() + ": nothing was run again, because the rack these failures "
                + "come from is not open any more. Open " + name + " and run its tests again.");
    }

    /** The names the FAILURES button shows and runs again. */
    java.util.List<String> failedTests() {
        return java.util.List.copyOf(failures);
    }

    private void showFailures() {
        java.util.List<String> snapshot = new ArrayList<>(failures);
        javax.swing.JDialog dialog = new javax.swing.JDialog(
                (java.awt.Frame) javax.swing.SwingUtilities.getWindowAncestor(this),
                "VERITAS — failing tests", false);
        javax.swing.JList<String> list = new javax.swing.JList<>(
                snapshot.toArray(new String[0]));
        list.setFont(new java.awt.Font(java.awt.Font.MONOSPACED, java.awt.Font.PLAIN, 12));
        javax.swing.JPanel south = new javax.swing.JPanel(
                new java.awt.FlowLayout(java.awt.FlowLayout.LEADING));
        javax.swing.JButton rerun = new javax.swing.JButton(
                "Re-run failed (" + snapshot.size() + ")");
        rerun.setEnabled(rerunFailedCommand(effectiveFramework(), snapshot) != null);
        // this window stays open beside the rack: the failures are the project's it was opened in
        java.io.File openedIn = projectDir();
        rerun.addActionListener(ev -> {
            if (rerunFailed(openedIn, snapshot)) {
                dialog.setVisible(false);
            }
        });
        south.add(rerun);
        if (snapshot.isEmpty()) {
            south.add(new javax.swing.JLabel("Nothing failing — run the suite first."));
        }
        dialog.add(new javax.swing.JScrollPane(list), java.awt.BorderLayout.CENTER);
        dialog.add(south, java.awt.BorderLayout.SOUTH);
        dialog.setSize(560, 360);
        dialog.setLocationRelativeTo(this);
        dialog.setVisible(true);
    }

    /**
     * AUTO resolves to the detected toolchain's own runner; when the kind
     * names none — Node itself, and the npm-carried Clarity and Tact kits,
     * whose suites ARE a package.json harness (vitest/simnet,
     * jest/@ton/sandbox) — it reads the project's own "test" script, then
     * its declared framework dependency.
     */
    private String effectiveFramework() {
        String fw = frameworkKnob.getSelectedOption();
        if (!"auto".equals(fw)) {
            return fw;
        }
        String declared = effectiveKind().testRunner();
        if (declared != null) {
            return declared;
        }
        if (ProjectInspector.hasScript(projectDir(), "test")) {
            return "npm-script";
        }
        String dep = ProjectInspector.firstDependency(projectDir(),
                "vitest", "jest", "mocha", "@playwright/test", "cypress");
        if ("@playwright/test".equals(dep)) {
            return "playwright";
        }
        return dep != null ? dep : "npm-script";
    }

    /**
     * Tests run where the selected runner's manifest lives. A runner no
     * kind names is an npm-resolved JavaScript one — jest, vitest, mocha,
     * playwright, cypress, node:test and the {@code npm-script} sentinel —
     * and the Node lane is its home; the gate holds that set closed, so
     * this fallback can never quietly adopt a new toolchain's runner.
     */
    @Override
    protected java.io.File commandDir() {
        ProjectInspector.ProjectKind kind =
                ProjectInspector.ProjectKind.forTestRunner(effectiveFramework());
        return ProjectInspector.kindDir(projectDir(),
                kind == null ? ProjectInspector.ProjectKind.NODE : kind);
    }

    @Override
    protected List<String> buildCommand() {
        List<String> cmd = new ArrayList<>();
        switch (effectiveFramework()) {
            case "jest" -> cmd.addAll(List.of("npx", "jest"));
            case "vitest" -> cmd.addAll(List.of("npx", "vitest", "run"));
            case "mocha" -> cmd.addAll(List.of("npx", "mocha"));
            case "playwright" -> cmd.addAll(List.of("npx", "playwright", "test"));
            case "cypress" -> cmd.addAll(List.of("npx", "cypress", "run"));
            case "pytest" -> cmd.addAll(List.of("python3", "-m", "pytest"));
            case "bun" -> cmd.addAll(List.of("bun", "test"));
            case "deno" -> cmd.addAll(List.of("deno", "test"));
            case "cargo" -> cmd.addAll(List.of("cargo", "test"));
            case "forge" -> cmd.addAll(List.of("forge", "test"));
            case "mix" -> cmd.addAll(List.of("mix", "test"));
            case "rebar3" -> cmd.addAll(List.of("rebar3", "eunit"));
            case "gleam" -> cmd.addAll(List.of("gleam", "test"));
            case "julia" -> cmd.addAll(List.of("julia", "--project=.", "-e", "using Pkg; Pkg.test()"));
            case "nim" -> cmd.addAll(List.of("nimble", "test"));
            case "dlang" -> cmd.addAll(List.of("dub", "test"));
            case "racket" -> cmd.addAll(List.of("raco", "test", "."));
            case "elm" -> cmd.addAll(List.of("npx", "elm-test"));
            case "purescript" -> cmd.addAll(List.of("spago", "test"));
            case "vlang" -> cmd.addAll(List.of("v", "test", "."));
            case "cairo" -> cmd.addAll(List.of("scarb", "test"));
            case "move" -> cmd.addAll(ProjectInspector.moveTestCommand(commandDir()));
            case "aiken" -> cmd.addAll(List.of("aiken", "check")); // check compiles AND runs the declared tests — incl. the `fail` ones
            case "fortran" -> cmd.addAll(List.of("fpm", "test"));
            case "ada" -> { } // Alire has no universal test verb — VERITAS greys
            // ReScript has no standard test runner — leave cmd empty (VERITAS greys)
            case "rescript" -> { }
            case "clojure" -> cmd.addAll(List.of("clojure", "-X:test"));
            case "swift" -> cmd.addAll(List.of("swift", "test"));
            case "dotnet" -> cmd.addAll(List.of("dotnet", "test"));
            case "dart" -> cmd.addAll(List.of("dart", "test"));
            case "sbt" -> cmd.addAll(List.of("sbt", "test"));
            case "stack" -> cmd.addAll(List.of("stack", "test"));
            case "zig" -> cmd.addAll(List.of("zig", "build", "test"));
            case "dune" -> cmd.addAll(List.of("dune", "runtest"));
            case "crystal" -> cmd.addAll(List.of("crystal", "spec"));
            case "go" -> cmd.addAll(List.of("go", "test", "./..."));
            case "mvn" -> cmd.addAll(List.of("mvn", "-q", "test"));
            case "gradle" -> cmd.addAll(List.of("gradle", "test"));
            case "rspec" -> cmd.addAll(new java.io.File(commandDir(), "spec").isDirectory()
                    ? List.of("bundle", "exec", "rspec")
                    : List.of("rake", "test"));
            case "phpunit" -> cmd.addAll(new java.io.File(commandDir(), "vendor/bin/phpunit").isFile()
                    ? List.of("./vendor/bin/phpunit")
                    : List.of("phpunit"));
            // the npm family is a CASE now, not the default: a runner with
            // no arm is one this device cannot run, and an empty command
            // greys honestly instead of running somebody else's suite
            case "npm-script", "node" -> cmd.addAll(List.of("npm", "test"));
            default -> { }
        }
        if (coverageSwitch.isOn()) {
            // resolve AUTO first: keyed on the raw "auto" knob the flag never
            // fired, so COVER did nothing in the default case even for jest/vitest
            switch (effectiveFramework()) {
                case "jest", "vitest" -> cmd.add("--coverage");
                case "pytest" -> cmd.add("--cov");
                default -> {
                    // no portable coverage flag for this runner (mocha needs
                    // nyc, cargo needs llvm-cov, go needs -coverprofile);
                    // leave the command for the tool to decide
                }
            }
        }
        return cmd;
    }

    @Override
    protected void onLine(String line) {
        int[] tally = tallyFrom(line);
        if (tally[0] >= 0) {
            passed = tally[0];
        }
        if (tally[1] >= 0) {
            failed = tally[1];
        }
        if (line.startsWith(NODE_FAILED_TESTS)) {
            failures.clear();
        }
        String failure = failedTestName(line);
        if (failure != null && failures.size() < 500) {
            failures.add(failure);
        }
        double cov = coveragePercent(line);
        if (cov >= 0) {
            coverage = cov;
        }
        if (passed + failed > 0) {
            final int p = passed, f = failed;
            final double c = coverage;
            onEdt(() -> {
                tallyLcd.setTextColor(f > 0 ? new Color(255, 90, 80)
                        : org.nmox.studio.rack.ui.controls.RackStyle.LCD_TEXT);
                tallyLcd.setText("P:" + p + " F:" + f
                        + (c >= 0 ? " C:" + Math.round(c) + "%" : ""));
            });
        }
    }
}
