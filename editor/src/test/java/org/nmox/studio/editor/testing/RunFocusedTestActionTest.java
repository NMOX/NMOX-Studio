package org.nmox.studio.editor.testing;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.regex.Pattern;
import javax.swing.text.BadLocationException;
import javax.swing.text.PlainDocument;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.editor.testing.RunFocusedTestAction.Focused;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * "Run Focused Test" scans up from the caret for the nearest test
 * declaration and builds the exact one-test command for the file's
 * language and project. These pin the per-language declaration patterns,
 * the nearest-match scan, and the command each runner produces.
 */
class RunFocusedTestActionTest {

    private static PlainDocument doc(String text) throws BadLocationException {
        PlainDocument d = new PlainDocument();
        d.insertString(0, text, null);
        return d;
    }

    // ---- per-language declaration patterns ---------------------------------

    @Test
    @DisplayName("Each supported mime maps to its declaration pattern; others map to null")
    void patternFor() {
        assertThat(RunFocusedTestAction.patternFor("text/javascript")).isNotNull();
        assertThat(RunFocusedTestAction.patternFor("text/typescript")).isNotNull();
        assertThat(RunFocusedTestAction.patternFor("text/x-python")).isNotNull();
        assertThat(RunFocusedTestAction.patternFor("text/x-go")).isNotNull();
        assertThat(RunFocusedTestAction.patternFor("text/x-rust")).isNotNull();
        assertThat(RunFocusedTestAction.patternFor("text/x-elixir")).isNotNull();
        assertThat(RunFocusedTestAction.patternFor("text/x-php5")).isNotNull();
        assertThat(RunFocusedTestAction.patternFor("text/x-ruby")).isNull();
    }

    // ---- nearest-match scan ------------------------------------------------

    @Test
    @DisplayName("JS: the last it/test/describe title within the caret's lookahead window wins")
    void jsNearestMatch() throws BadLocationException {
        String src = "describe('suite', () => {\n"
                + "  it('adds numbers', () => {});\n"
                + "  it('subtracts numbers', () => {});\n"
                + "});\n";
        Pattern p = RunFocusedTestAction.patternFor("text/javascript");
        // the scan reads up to caret+200 chars and keeps the last match — with a
        // short file every declaration is in range, so the final it() title wins
        int caret = src.indexOf("subtracts");
        assertThat(RunFocusedTestAction.nearestMatch(doc(src), caret, p))
                .isEqualTo("subtracts numbers");

        // when only the describe is within the window, that title is returned
        String longSrc = "describe('suite', () => {\n"
                + "  // " + "x".repeat(300) + "\n"
                + "  it('deep test', () => {});\n"
                + "});\n";
        assertThat(RunFocusedTestAction.nearestMatch(doc(longSrc), 0, p)).isEqualTo("suite");
    }

    @Test
    @DisplayName("Python/Go: the def/func test name nearest the caret is captured")
    void pythonAndGoNearestMatch() throws BadLocationException {
        String py = "def test_alpha():\n    pass\n\ndef test_beta():\n    pass\n";
        Pattern pyPat = RunFocusedTestAction.patternFor("text/x-python");
        assertThat(RunFocusedTestAction.nearestMatch(doc(py), py.indexOf("test_beta"), pyPat))
                .isEqualTo("test_beta");

        String go = "func TestOne(t *testing.T) {}\nfunc TestTwo(t *testing.T) {}\n";
        Pattern goPat = RunFocusedTestAction.patternFor("text/x-go");
        assertThat(RunFocusedTestAction.nearestMatch(doc(go), go.indexOf("TestTwo"), goPat))
                .isEqualTo("TestTwo");
    }

    @Test
    @DisplayName("No declaration above the caret yields null")
    void noMatchIsNull() throws BadLocationException {
        Pattern p = RunFocusedTestAction.patternFor("text/x-python");
        assertThat(RunFocusedTestAction.nearestMatch(doc("x = 1\n"), 5, p)).isNull();
        // a null pattern (unsupported mime) also yields null
        assertThat(RunFocusedTestAction.nearestMatch(doc("anything"), 0, null)).isNull();
    }

    @Test
    @DisplayName("PHP: classic test-prefixed methods are captured, nearest to the caret wins")
    void phpNearestMatchClassicShape() throws BadLocationException {
        String php = "<?php\nclass CalcTest extends TestCase {\n"
                + "    public function testAdds(): void {}\n"
                + "    public function testSubtracts(): void {}\n"
                + "    public function helperNotATest(): void {}\n"
                + "}\n";
        Pattern p = RunFocusedTestAction.patternFor("text/x-php5");
        assertThat(RunFocusedTestAction.nearestMatch(doc(php), php.indexOf("testSubtracts"), p))
                .isEqualTo("testSubtracts");
        // a public function without the test prefix (and no attribute) never matches
        assertThat(RunFocusedTestAction.nearestMatch(
                doc("<?php\npublic function helperNotATest(): void {}\n"), 5, p)).isNull();
    }

    @Test
    @DisplayName("PHP: #[Test]-attributed methods are captured whatever their name")
    void phpNearestMatchAttributeShape() throws BadLocationException {
        String php = "<?php\nclass CalcTest extends TestCase {\n"
                + "    #[Test]\n"
                + "    public function addsNumbers(): void {}\n"
                + "}\n";
        Pattern p = RunFocusedTestAction.patternFor("text/x-php5");
        assertThat(RunFocusedTestAction.nearestMatch(doc(php), php.indexOf("addsNumbers"), p))
                .isEqualTo("addsNumbers");
    }

    // ---- command building --------------------------------------------------

    @Test
    @DisplayName("JS with no vitest dependency builds a jest -t command rooted at the manifest")
    void jsJestCommand(@TempDir File project) throws Exception {
        Files.writeString(new File(project, "package.json").toPath(),
                "{\"name\":\"app\"}", StandardCharsets.UTF_8);
        File testFile = new File(project, "adds.test.js");
        Files.writeString(testFile.toPath(), "it('x', () => {})", StandardCharsets.UTF_8);

        Focused f = RunFocusedTestAction.commandFor("text/javascript", testFile, "adds numbers", 1);
        assertThat(f).isNotNull();
        assertThat(f.command()).containsExactly("npx", "jest",
                testFile.getAbsolutePath(), "-t", "adds numbers");
        assertThat(f.dir()).isEqualTo(project);
    }

    @Test
    @DisplayName("JS with vitest in devDependencies builds a vitest run command")
    void jsVitestCommand(@TempDir File project) throws Exception {
        Files.writeString(new File(project, "package.json").toPath(),
                "{\"name\":\"app\",\"devDependencies\":{\"vitest\":\"^1.0.0\"}}",
                StandardCharsets.UTF_8);
        File testFile = new File(project, "adds.test.ts");
        Files.writeString(testFile.toPath(), "it('x', () => {})", StandardCharsets.UTF_8);

        Focused f = RunFocusedTestAction.commandFor("text/typescript", testFile, "adds numbers", 1);
        assertThat(f.command()).containsExactly("npx", "vitest", "run",
                "-t", "adds numbers", testFile.getAbsolutePath());
    }

    @Test
    @DisplayName("Angular workspace (no jest/vitest): the CLI's own runner, focused to the spec file")
    void angularWorkspaceUsesNgTest(@TempDir File project) throws Exception {
        Files.writeString(new File(project, "package.json").toPath(),
                "{\"name\":\"app\",\"dependencies\":{\"@angular/core\":\"^18.0.0\"}}",
                StandardCharsets.UTF_8);
        Files.writeString(new File(project, "angular.json").toPath(),
                "{\"version\":1}", StandardCharsets.UTF_8);
        File appDir = new File(project, "src/app");
        assertThat(appDir.mkdirs()).isTrue();
        // the real Angular layout: src/index.html is a STATIC-kind manifest,
        // so the generic manifest walk STOPS at src/ — the live find; the
        // Angular root must be located by walking up for angular.json itself
        Files.writeString(new File(project, "src/index.html").toPath(),
                "<!doctype html><html><body></body></html>", StandardCharsets.UTF_8);
        File spec = new File(appDir, "hello.component.spec.ts");
        Files.writeString(spec.toPath(), "it('renders', () => {})", StandardCharsets.UTF_8);

        Focused f = RunFocusedTestAction.commandFor("text/typescript", spec, "renders", 1);
        assertThat(f).isNotNull();
        // Karma has no per-test-name filter: file-level focus is the honest
        // ceiling, one-shot and headless
        assertThat(f.command()).containsExactly("ng", "test", "--watch=false",
                "--browsers=ChromeHeadless", "--include=src/app/hello.component.spec.ts");
        assertThat(f.dir()).isEqualTo(project);
    }

    /** What `ng new` 22 writes: vitest declared, and a test target on the CLI's unit-test builder. */
    private static File ng22Workspace(File project, String angularJson) throws Exception {
        Files.writeString(new File(project, "package.json").toPath(),
                "{\"name\":\"app\",\"dependencies\":{\"@angular/core\":\"~22.2.0\"},"
                        + "\"devDependencies\":{\"vitest\":\"^5.0.0\",\"jsdom\":\"^30.0.0\"}}",
                StandardCharsets.UTF_8);
        Files.writeString(new File(project, "angular.json").toPath(), angularJson, StandardCharsets.UTF_8);
        File appDir = new File(project, "src/app");
        assertThat(appDir.mkdirs()).isTrue();
        Files.writeString(new File(project, "src/index.html").toPath(),
                "<!doctype html><html><body></body></html>", StandardCharsets.UTF_8);
        File spec = new File(appDir, "app.component.spec.ts");
        Files.writeString(spec.toPath(), "it('creates and counts', () => {})", StandardCharsets.UTF_8);
        return spec;
    }

    private static final String UNIT_TEST_BUILDER = "{\"version\":1,\"projects\":{\"app\":{\"root\":\"\","
            + "\"sourceRoot\":\"src\",\"architect\":{\"build\":{\"builder\":\"@angular/build:application\"},"
            + "\"test\":{\"builder\":\"@angular/build:unit-test\"}}}}}";

    @Test
    @DisplayName("Angular 21+ (the unit-test builder, vitest declared): ng test with the name as its filter, and no browser")
    void angularUnitTestBuilderRunsThroughNg(@TempDir File project) throws Exception {
        // Measured 2026-11-13 on a generated Angular 22.2 workspace (Node
        // 22.23.5): `npx vitest run -t <name> <spec>` exits 1 (the specs need
        // the CLI's own build), `ng test --browsers=ChromeHeadless` exits 1
        // ("The "browsers" option requires @vitest/browser-…"), and
        // `ng test --watch=false --include=<spec> --filter=<name>` exits 0
        // with 1 passed. `ng new` declares vitest, so the old rule (a declared
        // vitest outranks ng) picked the command that cannot work.
        File spec = ng22Workspace(project, UNIT_TEST_BUILDER);
        Focused f = RunFocusedTestAction.commandFor("text/typescript", spec, "creates and counts", 1);
        assertThat(f).isNotNull();
        assertThat(f.command()).containsExactly("ng", "test", "--watch=false",
                "--include=src/app/app.component.spec.ts", "--filter=creates and counts");
        assertThat(f.dir()).isEqualTo(project);
    }

    @Test
    @DisplayName("the unit-test builder: a name with regex characters is a literal, and no name is the whole file")
    void angularUnitTestBuilderFilterIsALiteral(@TempDir File project) throws Exception {
        File spec = ng22Workspace(project, UNIT_TEST_BUILDER);
        Focused f = RunFocusedTestAction.commandFor("text/typescript", spec, "adds (1+1)", 1);
        assertThat(f.command()).last().isEqualTo("--filter=adds \\(1\\+1\\)");
        Focused whole = RunFocusedTestAction.commandFor("text/typescript", spec, null, 1);
        assertThat(whole.command()).containsExactly("ng", "test", "--watch=false",
                "--include=src/app/app.component.spec.ts");
        // only a spec can be handed to ng test
        File plain = new File(project, "src/app/app.component.ts");
        Files.writeString(plain.toPath(), "export class App {}", StandardCharsets.UTF_8);
        assertThat(RunFocusedTestAction.commandFor("text/typescript", plain, "x", 1)).isNull();
    }

    @Test
    @DisplayName("a vitest workspace whose angular.json names another test builder keeps plain vitest; the builder is read per project")
    void otherBuildersKeepTheirRunner(@TempDir File project) throws Exception {
        File spec = ng22Workspace(project, "{\"version\":1,\"projects\":{\"app\":{\"root\":\"\","
                + "\"architect\":{\"test\":{\"builder\":\"@analogjs/vitest-angular:test\"}}}}}");
        Focused f = RunFocusedTestAction.commandFor("text/typescript", spec, "creates and counts", 1);
        assertThat(f.command()).startsWith("npx", "vitest", "run");
        // two projects: the file's own project decides, not the first one listed
        File lib = new File(project, "projects/lib/src");
        assertThat(lib.mkdirs()).isTrue();
        File libSpec = new File(lib, "lib.spec.ts");
        Files.writeString(libSpec.toPath(), "it('x', () => {})", StandardCharsets.UTF_8);
        Files.writeString(new File(project, "angular.json").toPath(),
                "{\"version\":1,\"projects\":{"
                        + "\"app\":{\"root\":\"\",\"architect\":{\"test\":{\"builder\":\"@analogjs/vitest-angular:test\"}}},"
                        + "\"lib\":{\"root\":\"projects/lib\",\"targets\":{\"test\":{\"builder\":\"@angular/build:unit-test\"}}}}}",
                StandardCharsets.UTF_8);
        assertThat(RunFocusedTestAction.commandFor("text/typescript", libSpec, "x", 1).command())
                .startsWith("ng", "test", "--watch=false");
        assertThat(RunFocusedTestAction.commandFor("text/typescript", spec, "creates and counts", 1).command())
                .startsWith("npx", "vitest", "run");
    }

    @Test
    @DisplayName("an angular.json that cannot be read as a workspace changes nothing")
    void unreadableWorkspaceFileChangesNothing(@TempDir File project) throws Exception {
        File spec = ng22Workspace(project, "{ this is not json");
        assertThat(RunFocusedTestAction.commandFor("text/typescript", spec, "creates and counts", 1).command())
                .startsWith("npx", "vitest", "run");
        Files.writeString(new File(project, "angular.json").toPath(),
                "{\"projects\":[1,2],\"version\":1}", StandardCharsets.UTF_8);
        assertThat(RunFocusedTestAction.commandFor("text/typescript", spec, "creates and counts", 1).command())
                .startsWith("npx", "vitest", "run");
    }

    @Test
    @DisplayName("Angular workspace: a project-local node_modules/.bin/ng wins over PATH")
    void angularPrefersLocalNg(@TempDir File project) throws Exception {
        Files.writeString(new File(project, "package.json").toPath(),
                "{\"name\":\"app\"}", StandardCharsets.UTF_8);
        Files.writeString(new File(project, "angular.json").toPath(),
                "{\"version\":1}", StandardCharsets.UTF_8);
        File bin = new File(project, "node_modules/.bin");
        assertThat(bin.mkdirs()).isTrue();
        // npm writes both; on Windows the program is the .cmd
        Files.writeString(new File(bin, "ng.cmd").toPath(), "@echo off\r\n", StandardCharsets.UTF_8);
        File localNg = new File(bin, org.openide.util.BaseUtilities.isWindows() ? "ng.cmd" : "ng");
        Files.writeString(localNg.toPath(), "#!/bin/sh\n", StandardCharsets.UTF_8);
        File spec = new File(project, "app.spec.ts");
        Files.writeString(spec.toPath(), "it('x', () => {})", StandardCharsets.UTF_8);

        Focused f = RunFocusedTestAction.commandFor("text/typescript", spec, "x", 1);
        assertThat(f.command().get(0)).isEqualTo(localNg.getAbsolutePath());
    }

    @Test
    @DisplayName("Angular workspace: a non-spec file cannot be focused via ng test")
    void angularNonSpecIsNull(@TempDir File project) throws Exception {
        Files.writeString(new File(project, "package.json").toPath(),
                "{\"name\":\"app\"}", StandardCharsets.UTF_8);
        Files.writeString(new File(project, "angular.json").toPath(),
                "{\"version\":1}", StandardCharsets.UTF_8);
        File ts = new File(project, "hello.component.ts");
        Files.writeString(ts.toPath(), "it('x', () => {})", StandardCharsets.UTF_8);
        assertThat(RunFocusedTestAction.commandFor("text/typescript", ts, "x", 1)).isNull();
    }

    @Test
    @DisplayName("A declared jest/vitest dependency beats the angular.json route")
    void declaredRunnerBeatsAngular(@TempDir File project) throws Exception {
        Files.writeString(new File(project, "package.json").toPath(),
                "{\"name\":\"app\",\"devDependencies\":{\"vitest\":\"^1.0.0\"}}",
                StandardCharsets.UTF_8);
        Files.writeString(new File(project, "angular.json").toPath(),
                "{\"version\":1}", StandardCharsets.UTF_8);
        File spec = new File(project, "app.spec.ts");
        Files.writeString(spec.toPath(), "it('x', () => {})", StandardCharsets.UTF_8);

        Focused f = RunFocusedTestAction.commandFor("text/typescript", spec, "x", 1);
        assertThat(f.command().get(0)).isEqualTo("npx");
        assertThat(f.command().get(1)).isEqualTo("vitest");
    }

    @Test
    @DisplayName("the trust gate stands between the caret and the spawn (v1.223.0 security find)")
    void trustGatePinned() throws Exception {
        String src = Files.readString(new File(
                "src/main/java/org/nmox/studio/editor/testing/RunFocusedTestAction.java").toPath());
        int gate = src.indexOf("WorkspaceTrust.requestTrust");
        int spawn = src.indexOf("CommandExecutor.run(");
        assertThat(gate)
                .as("a focused test executes the project's committed code — the "
                        + "same inward flow the debug action gates; this action "
                        + "was missed by the v1.103.0 sweep")
                .isGreaterThan(0);
        assertThat(spawn).isGreaterThan(gate);
    }

    @Test
    @DisplayName("A JS file with no focused test name yields no command")
    void jsNoNameIsNull(@TempDir File project) throws Exception {
        Files.writeString(new File(project, "package.json").toPath(),
                "{\"name\":\"app\"}", StandardCharsets.UTF_8);
        File testFile = new File(project, "empty.test.js");
        Files.writeString(testFile.toPath(), "", StandardCharsets.UTF_8);
        assertThat(RunFocusedTestAction.commandFor("text/javascript", testFile, null, 1)).isNull();
    }

    @Test
    @DisplayName("Python builds a pytest node id, rooted at the package.json/manifest dir")
    void pythonCommand(@TempDir File project) throws Exception {
        // a python project rooted by a pyproject-like manifest: use go.mod-free node manifest
        Files.writeString(new File(project, "package.json").toPath(), "{}", StandardCharsets.UTF_8);
        File testFile = new File(project, "test_it.py");
        Files.writeString(testFile.toPath(), "def test_alpha(): pass", StandardCharsets.UTF_8);

        Focused f = RunFocusedTestAction.commandFor("text/x-python", testFile, "test_alpha", 1);
        assertThat(f.command()).containsExactly("python3", "-m", "pytest",
                testFile.getAbsolutePath() + "::test_alpha", "-v");
    }

    @Test
    @DisplayName("Go builds a go test -run anchored to the exact test name")
    void goCommand(@TempDir File project) throws Exception {
        Files.writeString(new File(project, "go.mod").toPath(), "module app\n", StandardCharsets.UTF_8);
        File testFile = new File(project, "main_test.go");
        Files.writeString(testFile.toPath(), "func TestOne(t *testing.T){}", StandardCharsets.UTF_8);

        Focused f = RunFocusedTestAction.commandFor("text/x-go", testFile, "TestOne", 1);
        assertThat(f.command()).containsExactly("go", "test", "-run", "^TestOne$", "./...");
        assertThat(f.dir()).isEqualTo(project);
    }

    @Test
    @DisplayName("Rust builds a cargo test for the named test")
    void rustCommand(@TempDir File project) throws Exception {
        Files.writeString(new File(project, "Cargo.toml").toPath(),
                "[package]\nname=\"app\"\n", StandardCharsets.UTF_8);
        File testFile = new File(project, "lib.rs");
        Files.writeString(testFile.toPath(), "fn it_works(){}", StandardCharsets.UTF_8);

        Focused f = RunFocusedTestAction.commandFor("text/x-rust", testFile, "it_works", 1);
        assertThat(f.command()).containsExactly("cargo", "test", "it_works");
    }

    @Test
    @DisplayName("Elixir runs mix test at file:line — it needs no test name")
    void elixirCommand(@TempDir File project) throws Exception {
        Files.writeString(new File(project, "mix.exs").toPath(),
                "defmodule App.MixProject do\nend\n", StandardCharsets.UTF_8);
        File testFile = new File(project, "app_test.exs");
        Files.writeString(testFile.toPath(), "test \"works\" do\nend", StandardCharsets.UTF_8);

        Focused f = RunFocusedTestAction.commandFor("text/x-elixir", testFile, null, 42);
        assertThat(f.command()).containsExactly("mix", "test",
                testFile.getAbsolutePath() + ":42");
    }

    @Test
    @DisplayName("PHP with a composer-installed phpunit runs vendor/bin/phpunit --filter")
    void phpVendorLocalCommand(@TempDir File project) throws Exception {
        Files.writeString(new File(project, "composer.json").toPath(),
                "{\"name\":\"acme/app\"}", StandardCharsets.UTF_8);
        File vendorBin = new File(project, "vendor/bin");
        assertThat(vendorBin.mkdirs()).isTrue();
        // Composer writes both; on Windows only the second can be started
        Files.writeString(new File(vendorBin, "phpunit").toPath(), "#!/bin/sh\n", StandardCharsets.UTF_8);
        Files.writeString(new File(vendorBin, "phpunit.bat").toPath(), "@echo off\r\n", StandardCharsets.UTF_8);
        File localPhpunit = new File(vendorBin,
                org.openide.util.BaseUtilities.isWindows() ? "phpunit.bat" : "phpunit");
        File tests = new File(project, "tests");
        assertThat(tests.mkdirs()).isTrue();
        File testFile = new File(tests, "CalcTest.php");
        Files.writeString(testFile.toPath(),
                "<?php\npublic function testAdds(): void {}\n", StandardCharsets.UTF_8);

        Focused f = RunFocusedTestAction.commandFor("text/x-php5", testFile, "testAdds", 1);
        assertThat(f).isNotNull();
        assertThat(f.command()).containsExactly(localPhpunit.getAbsolutePath(),
                "--filter", "testAdds", "tests" + File.separator + "CalcTest.php");
        assertThat(f.dir()).isEqualTo(project);
    }

    @Test
    @DisplayName("PHP without vendor/bin/phpunit falls back to the global phpunit")
    void phpGlobalCommand(@TempDir File project) throws Exception {
        Files.writeString(new File(project, "composer.json").toPath(),
                "{\"name\":\"acme/app\"}", StandardCharsets.UTF_8);
        File testFile = new File(project, "CalcTest.php");
        Files.writeString(testFile.toPath(),
                "<?php\n#[Test]\npublic function addsNumbers(): void {}\n",
                StandardCharsets.UTF_8);

        Focused f = RunFocusedTestAction.commandFor("text/x-php5", testFile, "addsNumbers", 1);
        assertThat(f.command()).containsExactly("phpunit",
                "--filter", "addsNumbers", "CalcTest.php");
        assertThat(f.dir()).isEqualTo(project);
    }

    @Test
    @DisplayName("A PHP file with no focused test name yields no command")
    void phpNoNameIsNull(@TempDir File project) throws Exception {
        Files.writeString(new File(project, "composer.json").toPath(),
                "{\"name\":\"acme/app\"}", StandardCharsets.UTF_8);
        File testFile = new File(project, "NothingTest.php");
        Files.writeString(testFile.toPath(), "<?php\n", StandardCharsets.UTF_8);
        assertThat(RunFocusedTestAction.commandFor("text/x-php5", testFile, null, 1)).isNull();
    }

    @Test
    @DisplayName("An unsupported mime builds no command")
    void unsupportedMimeIsNull(@TempDir File project) throws Exception {
        File f = new File(project, "x.rb");
        Files.writeString(f.toPath(), "", StandardCharsets.UTF_8);
        assertThat(RunFocusedTestAction.commandFor("text/x-ruby", f, "foo", 1)).isNull();
    }

    @Test
    @DisplayName("a Deno workspace runs deno test with an exact-match /regex/ filter")
    void denoFilterCommand(@TempDir File project) throws Exception {
        Files.writeString(new File(project, "deno.json").toPath(),
                "{}", StandardCharsets.UTF_8);
        File testFile = new File(project, "greet_test.ts");
        Files.writeString(testFile.toPath(),
                "Deno.test('x', () => {})", StandardCharsets.UTF_8);

        // metacharacters AND the slash escaped: "/" would terminate
        // deno's /.../ wrapper (the v1.257.0 false-green class)
        Focused f = RunFocusedTestAction.commandFor(
                "text/typescript", testFile, "adds (a/b) totals", 1);
        assertThat(f.command()).containsExactly("deno", "test", "--filter",
                "/^adds \\(a\\/b\\) totals$/", testFile.getAbsolutePath());
        assertThat(f.dir()).isEqualTo(project);
    }

    @Test
    @DisplayName("Deno with no test name under the caret still focuses the FILE")
    void denoFileLevel(@TempDir File project) throws Exception {
        Files.writeString(new File(project, "deno.jsonc").toPath(),
                "{}", StandardCharsets.UTF_8);
        File testFile = new File(project, "greet_test.ts");
        Files.writeString(testFile.toPath(), "", StandardCharsets.UTF_8);

        Focused f = RunFocusedTestAction.commandFor(
                "text/typescript", testFile, null, 1);
        assertThat(f.command()).containsExactly("deno", "test",
                testFile.getAbsolutePath());
    }

    @Test
    @DisplayName("the JS test-name pattern reads Deno.test('name', ...) declarations")
    void denoTestNamePattern() {
        var m = RunFocusedTestAction.patternFor("text/typescript")
                .matcher("Deno.test(\"greets by name\", () => {");
        assertThat(m.find()).isTrue();
        assertThat(m.group(1)).isEqualTo("greets by name");
    }

    @Test
    @DisplayName("Rust: a bare fn is NOT a test — cargo test <helper> exits 0 on zero tests")
    void rustHelperFnIsNotATest() {
        // measured on cargo 1.95: a filter matching nothing reports
        // "0 passed; 0 failed" and exits ZERO — a false green
        var p = RunFocusedTestAction.patternFor("text/x-rust");
        assertThat(p.matcher("fn helper_not_a_test() -> i32 {").find()).isFalse();
        assertThat(p.matcher("pub fn also_not_a_test() {").find()).isFalse();
    }

    @Test
    @DisplayName("Rust: fns under test attributes ARE tests, in all the common spellings")
    void rustTestAttributeShapes() {
        var p = RunFocusedTestAction.patternFor("text/x-rust");
        var m = p.matcher("    #[test]\n    fn greets_by_name() {");
        assertThat(m.find()).isTrue();
        assertThat(m.group(1)).isEqualTo("greets_by_name");

        m = p.matcher("#[tokio::test]\nasync fn fetches() {");
        assertThat(m.find()).isTrue();
        assertThat(m.group(1)).isEqualTo("fetches");

        m = p.matcher("#[test]\n#[ignore]\nfn slow_one() {");
        assertThat(m.find()).isTrue();
        assertThat(m.group(1)).isEqualTo("slow_one");
    }
}
