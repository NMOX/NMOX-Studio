package org.nmox.studio.application;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A test that is left out on one system says why, in the annotation that
 * leaves it out (3.24.1).
 *
 * <p>The Windows machine of the build left out 487 tests of 3.24.0 and was
 * green. Most of them had been switched off because the test's own helper
 * was a shell script, and what they prove about the product was then proven
 * nowhere on Windows: whose repository a folder is, what git may run, what
 * Stop does to a dev server. Nobody could tell those from the ones where
 * Windows has nothing to prove, because an annotation without a reason
 * looks the same for both.
 *
 * <p>So {@code disabledReason} begins with one word of a closed set:
 * <ul>
 * <li>{@code LAW_DOES_NOT_APPLY}: what the test holds is not true or not
 *     possible there (no file name holds a line break on Windows);</li>
 * <li>{@code NEEDS_TOOL_ABSENT_ON_RUNNER}: the test needs a program that
 *     system does not have;</li>
 * <li>{@code COVERED_BY(OtherTest)} or {@code COVERED_BY(OtherTest#method)}:
 *     the same law is held there by a test with a helper of that system's
 *     own; the gate checks that it exists and is not left out as well;</li>
 * <li>{@code NOT_PORTED(163)}: the product does something there and nobody
 *     looks. These are counted, and the number may only fall.</li>
 * </ul>
 *
 * <p>The same may not be done without the annotation: an assumption or a
 * bare early return that asks which system this is leaves nothing a reader
 * or this gate can count. And a test does not look for a tool on the PATH by
 * itself: eleven tests, a real {@code npm install} among them, skipped on
 * every Windows run as "npm not installed", because they looked for a file
 * called {@code npm} and it is {@code npm.cmd}.
 *
 * <p>A test that tries something only macOS and Linux can do (take a
 * permission from a file) and gives up when it fails is the same thing in
 * other words, so it needs the annotation too. A symbolic link is not such
 * a thing: the build's Windows machine makes them, and a person's without the
 * right to is told so.
 *
 * <p>What this cannot see: a helper that asks the question in another file,
 * and whether a cover really holds the law of the test that names it.
 */
class LeftOutOnWindowsLedgerTest {

    private static final Path REPO = Path.of("..");

    /** The item of docs/engineering/tech-debt.md that names what is not ported, by product path. */
    static final int LEDGER = 163;

    /** Tests, not annotations: one on a class counts every test in it. Lower it when you port one; it never goes up. */
    static final int NOT_PORTED = 0;

    private static final Pattern ANNOTATION = Pattern.compile("@(?:org\\.junit\\.jupiter\\.api\\.condition\\.)?(Enabled|Disabled)OnOs\\b\\s*");
    private static final Pattern TEST = Pattern.compile("@(?:org\\.junit\\.jupiter\\.(?:api|params)\\.)?(?:Test|RepeatedTest|ParameterizedTest|TestFactory)\\b");
    private static final Pattern REASON = Pattern.compile(
            "(LAW_DOES_NOT_APPLY|NEEDS_TOOL_ABSENT_ON_RUNNER|COVERED_BY\\((\\w+)(?:#(\\w+))?\\)|NOT_PORTED\\((\\d+)\\)): \\S.{8,}");

    /** The ways this repository's tests ask which system they run on. */
    private static final String ASKS = "os\\.name|\\bisWindows\\(\\)|\\bisMac\\(\\)|\\bisUnix\\(\\)|\\bOS\\.current\\(\\)|\\bOs\\.current\\(\\)"
            + "|\\bisCurrentOs\\(\\)|separatorChar";

    /** One annotation: where it is, on a class or a method, which systems it leaves out, and what it says. */
    record Use(String file, int line, String name, boolean onClass, boolean leavesOutWindows, boolean leavesOutUnix,
            String reason, int tests) {

        String at() {
            return file + ":" + line + " " + name;
        }
    }

    @Test
    @DisplayName("every test that is left out on a system says why, with a word of the closed set")
    void everyUseSaysWhy() throws IOException {
        List<Use> uses = uses(sources());
        assertThat(uses).as("the annotations are found").hasSizeGreaterThan(50);
        assertThat(uses).as("on classes and on methods").anyMatch(Use::onClass).anyMatch(u -> !u.onClass());

        assertThat(withoutReason(uses)).as("Write disabledReason = \"WORD: why\" in the annotation. The words are in this "
                + "class's comment. If the test's own helper is a script, first try a program every system has: rack's "
                + "JavaChild runs a main method of the test's own.").isEmpty();
    }

    @Test
    @DisplayName("a test that is said to cover another one is there, and is not left out on the same system")
    void theCoverIsThere() throws IOException {
        Map<String, String> sources = sources();
        assertThat(withoutCover(uses(sources), sources)).as("COVERED_BY names a test that holds the law there").isEmpty();
    }

    @Test
    @DisplayName("what nobody looks at on Windows is counted, and the number may only fall")
    void notPortedOnlyFalls() throws IOException {
        List<Use> open = uses(sources()).stream().filter(u -> notPorted(u) != null).toList();

        assertThat(open).as("every one of them is in item " + LEDGER + " of docs/engineering/tech-debt.md")
                .allMatch(u -> notPorted(u) == LEDGER);
        assertThat(open.stream().mapToInt(Use::tests).sum()).as("Tests that are NOT_PORTED. Fewer than the number here: "
                + "good, lower NOT_PORTED to what was found and take the test out of item " + LEDGER + ". More: port the new "
                + "one instead; the number is never raised.\n" + String.join("\n", open.stream()
                        .map(u -> u.tests() + "  " + u.at()).toList())).isEqualTo(NOT_PORTED);

        String ledger = Files.readString(REPO.resolve("docs/engineering/tech-debt.md"), StandardCharsets.UTF_8).replace("\r\n", "\n");
        int item = ledger.indexOf("\n### " + LEDGER + ". ");
        if (NOT_PORTED == 0 && item < 0) {
            return; // nothing is owed, and the item is closed; the first new one opens it again
        }
        assertThat(item).as("item " + LEDGER + " of docs/engineering/tech-debt.md").isPositive();
        int next = ledger.indexOf("\n#", item + 5);
        assertThat(Pattern.compile("\\((\\d+)\\)[;.]").matcher(ledger.substring(item, next < 0 ? ledger.length() : next)).results()
                .mapToInt(m -> Integer.parseInt(m.group(1))).sum()).as("the numbers in item " + LEDGER + " add up to the count")
                .isEqualTo(NOT_PORTED);
    }

    @Test
    @DisplayName("no test asks which system this is and then gives up quietly, or looks for a tool by itself")
    void nobodySkipsByAnotherDoor() throws IOException {
        List<String> found = new ArrayList<>();
        sources().forEach((file, source) -> found.addAll(byAnotherDoor(file, source)));

        assertThat(found).as("Use @DisabledOnOs with a disabledReason, where it is seen and counted. To ask for a tool: "
                + "ToolLocator.look(name, found -> true) != null, which knows npm.cmd and node.exe.").isEmpty();
    }

    // ---- the reader, on text that is known -----------------------------------------------------

    private static String test(String annotation) {
        return "class SomeTest {\n    @Test\n    " + annotation + "\n    void it() {\n    }\n}\n";
    }

    private static List<Use> read(String source) {
        return uses(Map.of("SomeTest.java", source));
    }

    @Test
    @DisplayName("an annotation with no reason, an old one, and one with a word and nothing after it are all refused")
    void refusesNoReason() {
        for (String annotation : List.of("@DisabledOnOs(OS.WINDOWS)",
                "@org.junit.jupiter.api.condition.DisabledOnOs(org.junit.jupiter.api.condition.OS.WINDOWS)",
                "@EnabledOnOs({OS.MAC, OS.LINUX})", "@EnabledOnOs(OS.WINDOWS) // LAW_DOES_NOT_APPLY: a comment is not a reason",
                "@DisabledOnOs(value = OS.WINDOWS, disabledReason = \"makes symbolic links\")",
                "@DisabledOnOs(value = OS.WINDOWS, disabledReason = \"LAW_DOES_NOT_APPLY\")",
                "@DisabledOnOs(value = OS.WINDOWS, disabledReason = \"LAW_DOES_NOT_APPLY: no\")",
                "@DisabledOnOs(value = OS.WINDOWS, disabledReason = \"NOT_PORTED: with no item\")",
                "@DisabledOnOs(value = OS.WINDOWS, disabledReason = NOWHERE)")) {
            assertThat(withoutReason(read(test(annotation)))).as(annotation).hasSize(1);
        }
    }

    @Test
    @DisplayName("a reason is read however it is written: in full names, over several lines, joined, or from a constant")
    void readsAReason() {
        String full = "@org.junit.jupiter.api.condition.DisabledOnOs(\n            value = org.junit.jupiter.api.condition.OS.WINDOWS,\n"
                + "            disabledReason = \"LAW_DOES_NOT_APPLY: a bracket) \"\n                    + \"and the rest\")";
        assertThat(read(test(full)).get(0).reason()).isEqualTo("LAW_DOES_NOT_APPLY: a bracket) and the rest");
        assertThat(withoutReason(read(test(full)))).isEmpty();
        String constant = test("@DisabledOnOs(value = OS.WINDOWS, disabledReason = WHY)").replace("{\n    @Test",
                "{\n    static final String WHY = \"NOT_PORTED(7): nobody has looked; not yet\";\n    @Test");
        assertThat(notPorted(read(constant).get(0))).isEqualTo(7);
        assertThat(read("/** {@code @DisabledOnOs(OS.WINDOWS)} */\n" + test("// @DisabledOnOs(OS.WINDOWS)"))).isEmpty();
    }

    @Test
    @DisplayName("an annotation on a class counts every test in it, and one on a method counts one")
    void countsTests() {
        String onClass = "@DisabledOnOs(value = OS.WINDOWS, disabledReason = \"NOT_PORTED(163): nobody has looked\")\nfinal class SomeTest {\n"
                + "    @Test\n    void a() {\n    }\n    @ParameterizedTest\n    @ValueSource(ints = 1)\n    void b(int i) {\n    }\n}\n";
        assertThat(read(onClass)).singleElement().satisfies(u -> {
            assertThat(u.onClass()).isTrue();
            assertThat(u.tests()).isEqualTo(2);
            assertThat(u.name()).isEqualTo("SomeTest");
        });
        assertThat(read(test("@DisabledOnOs(OS.WINDOWS)"))).singleElement().satisfies(u -> {
            assertThat(u.onClass()).isFalse();
            assertThat(u.tests()).isEqualTo(1);
            assertThat(u.name()).isEqualTo("it");
            assertThat(u.line()).isEqualTo(3);
        });
    }

    @Test
    @DisplayName("a cover that is missing, that has no such test, or that is left out on the same system is no cover")
    void aCoverIsChecked() {
        String use = test("@DisabledOnOs(value = OS.WINDOWS, disabledReason = \"COVERED_BY(%s): has a helper of its own\")");
        String other = "class OtherTest {\n    @Test\n    void there() {\n    }\n    @Test\n    @DisabledOnOs(OS.WINDOWS)\n    void out() {\n    }\n    void helper() {\n    }\n}\n";
        for (Map.Entry<String, Boolean> one : Map.of("OtherTest", true, "OtherTest#there", true, "OtherTest#out", false,
                "OtherTest#gone", false, "OtherTest#helper", false, "GoneTest", false).entrySet()) {
            Map<String, String> sources = Map.of("a/SomeTest.java", use.formatted(one.getKey()), "b/OtherTest.java", other);
            assertThat(withoutCover(uses(sources), sources).isEmpty()).as(one.getKey()).isEqualTo(one.getValue());
        }
        Map<String, String> allOut = Map.of("a/SomeTest.java", use.formatted("OtherTest#there"), "b/OtherTest.java",
                "@DisabledOnOs(OS.WINDOWS)\n" + other);
        assertThat(withoutCover(uses(allOut), allOut)).hasSize(1);
        String onWindows = test("@EnabledOnOs(value = OS.WINDOWS, disabledReason = \"COVERED_BY(OtherTest#out): has a helper of its own\")");
        Map<String, String> theOtherWay = Map.of("a/SomeTest.java", onWindows, "b/OtherTest.java", other);
        assertThat(withoutCover(uses(theOtherWay), theOtherWay)).as("left out on Windows only, it covers the others").isEmpty();
    }

    @Test
    @DisplayName("the other doors are seen: an assumption, one through a helper, a bare return, a tool looked for by hand")
    void seesTheOtherDoors() {
        String helper = "    private static boolean posix() {\n        return !System.getProperty(\"os.name\").contains(\"win\");\n    }\n";
        for (String body : List.of("assumeTrue(!BaseUtilities.isWindows(), \"a script\");",
                "org.junit.jupiter.api.Assumptions.assumeFalse(\n        System.getProperty(\"os.name\", \"\").contains(\"win\"),\n        \"a script\");",
                "assumeTrue(posix(), \"a script\");", "if (!posix()) {\n            return;\n        }", "if (BaseUtilities.isWindows()) return;",
                "assumeTrue(new File(\"/bin/sh\").canExecute());",
                "boolean windows = BaseUtilities.isWindows();\n        assumeFalse(windows);",
                "boolean windows = BaseUtilities.isWindows();\n        if (windows) {\n            return;\n        }",
                "if (BaseUtilities.isWindows()) {\n            System.out.println(\"no\");\n            return;\n        }",
                "assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains(\"posix\"));",
                "assumeTrue(dir.toFile().setWritable(false));",
                "try {\n            Files.setPosixFilePermissions(p, none);\n        } catch (UnsupportedOperationException ex) {\n            assumeTrue(false);\n        }",
                "try {\n            Files.setPosixFilePermissions(p, none);\n        } catch (UnsupportedOperationException ex) {\n            return;\n        }",
                "for (String dir : ToolLocator.augmentedPath().split(File.pathSeparator)) {\n            new File(dir, \"npm\").canExecute();\n        }")) {
            assertThat(byAnotherDoor("SomeTest.java", "class SomeTest {\n" + helper + "    @Test\n    void it() {\n        " + body
                    + "\n    }\n}\n")).as(body).hasSize(1);
        }
        for (String body : List.of("String name = BaseUtilities.isWindows() ? \"npm.cmd\" : \"npm\";",
                "if (posix()) {\n            assertThat(1).isOne();\n        }", "assumeTrue(nodePresent(), \"node is not here\");",
                "// assumeTrue(posix())")) {
            assertThat(byAnotherDoor("SomeTest.java", "class SomeTest {\n" + helper + "    @Test\n    void it() {\n        " + body
                    + "\n    }\n}\n")).as(body).isEmpty();
        }
    }

    @Test
    @DisplayName("JUnit's other conditions are seen when they ask for the system, and left alone when they ask for a tool or a switch")
    void seesTheOtherConditions() {
        String helpers = "    static boolean posix() {\n        return !BaseUtilities.isWindows();\n    }\n"
                + "    static boolean shellWorks() {\n        return new File(\"/bin/sh\").canExecute();\n    }\n";
        for (Map.Entry<String, Boolean> one : Map.of("@DisabledIfSystemProperty(named = \"os.name\", matches = \".*Windows.*\")", true,
                "@EnabledIf(\"posix\")", true, "@DisabledIf(\"OtherTest#windows\")", true, "@EnabledIf(\"shellWorks\")", false,
                "@EnabledIfSystemProperty(named = \"nmox.live\", matches = \"true\")", false).entrySet()) {
            assertThat(byAnotherDoor("SomeTest.java", test(one.getKey()).replace("{\n    @Test", "{\n" + helpers + "    @Test")))
                    .as(one.getKey()).hasSize(one.getValue() ? 1 : 0);
        }
    }

    // ---- reading -------------------------------------------------------------------------------

    /** Every test source of every module, by its path from the repository with {@code /}, comments out. */
    private static Map<String, String> sources() throws IOException {
        Map<String, String> out = new TreeMap<>();
        List<Path> modules;
        try (Stream<Path> top = Files.list(REPO)) {
            modules = top.map(p -> p.resolve("src/test/java")).filter(Files::isDirectory).toList();
        }
        for (Path module : modules) {
            try (Stream<Path> files = Files.walk(module)) {
                for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                    // this class writes the annotations it looks for in its own fixtures
                    if (!file.endsWith("LeftOutOnWindowsLedgerTest.java")) {
                        out.put(REPO.relativize(file).toString().replace('\\', '/'), Files.readString(file, StandardCharsets.UTF_8));
                    }
                }
            }
        }
        assertThat(modules).as("the modules with tests").hasSizeGreaterThan(8);
        return out;
    }

    static List<Use> uses(Map<String, String> sources) {
        List<Use> out = new ArrayList<>();
        sources.forEach((file, raw) -> {
            String source = code(raw);
            Matcher m = ANNOTATION.matcher(source);
            while (m.find()) {
                int open = m.end();
                if (open >= source.length() || source.charAt(open) != '(') {
                    continue; // an import
                }
                int close = closing(source, open);
                String arguments = source.substring(open + 1, close);
                boolean windows = arguments.contains("OS.WINDOWS");
                boolean unix = arguments.contains("OS.MAC") || arguments.contains("OS.LINUX");
                boolean enabled = m.group(1).equals("Enabled");
                Matcher type = Pattern.compile("^\\s*(?:@[\\w.]+(?:\\((?:[^()\"]|\"(?:\\\\.|[^\"\\\\])*\")*\\))?\\s*)*(?:(?:public|final|abstract|static)\\s+)*(?:class|record)\\s+(\\w+)")
                        .matcher(source.substring(close + 1));
                boolean onClass = type.find();
                Matcher declared = Pattern.compile("\\bvoid\\s+(\\w+)\\s*\\(").matcher(source.substring(close + 1));
                String name = onClass ? type.group(1) : declared.find() ? declared.group(1) : "?";
                out.add(new Use(file, 1 + (int) source.substring(0, m.start()).chars().filter(c -> c == '\n').count(), name, onClass,
                        enabled != windows, enabled ? windows && !unix : unix, reason(arguments, source),
                        onClass ? (int) TEST.matcher(source).results().count() : 1));
            }
        });
        return out;
    }

    /** The text of {@code disabledReason}: string literals joined by {@code +}, or a constant of the same file; else null. */
    private static String reason(String arguments, String source) {
        int at = arguments.indexOf("disabledReason");
        if (at < 0) {
            return null;
        }
        String value = arguments.substring(arguments.indexOf('=', at) + 1).strip();
        Matcher constant = Pattern.compile("^(\\w+)$").matcher(value);
        if (constant.find()) {
            Matcher declared = Pattern.compile("String\\s+" + constant.group(1) + "\\s*=\\s*((?:\"(?:\\\\.|[^\"\\\\])*\"|[^;\"])+);").matcher(source);
            if (!declared.find()) {
                return null;
            }
            value = declared.group(1);
        }
        StringBuilder text = new StringBuilder();
        Matcher literal = Pattern.compile("\"((?:\\\\.|[^\"\\\\])*)\"").matcher(value);
        while (literal.find()) {
            text.append(literal.group(1));
        }
        return text.toString();
    }

    private static List<String> withoutReason(List<Use> uses) {
        return uses.stream().filter(u -> u.reason() == null || !REASON.matcher(u.reason()).matches())
                .map(u -> u.at() + ": " + (u.reason() == null ? "no reason" : u.reason())).toList();
    }

    private static Integer notPorted(Use use) {
        Matcher m = use.reason() == null ? null : REASON.matcher(use.reason());
        return m == null || !m.matches() || m.group(4) == null ? null : Integer.valueOf(m.group(4));
    }

    private static List<String> withoutCover(List<Use> uses, Map<String, String> sources) {
        List<String> out = new ArrayList<>();
        for (Use use : uses) {
            Matcher m = use.reason() == null ? null : REASON.matcher(use.reason());
            if (m == null || !m.matches() || m.group(2) == null) {
                continue;
            }
            String method = m.group(3);
            String file = sources.keySet().stream().filter(f -> f.endsWith("/" + m.group(2) + ".java")).findFirst().orElse(null);
            boolean there = file != null && (method == null || isTest(code(sources.get(file)), method));
            boolean out2 = uses.stream().filter(u -> u.file().equals(file) && (u.onClass() || u.name().equals(method)))
                    .anyMatch(u -> use.leavesOutWindows() && u.leavesOutWindows() || use.leavesOutUnix() && u.leavesOutUnix());
            if (!there || out2) {
                out.add(use.at() + ": " + use.reason());
            }
        }
        return out;
    }

    /** Whether {@code method} is there and is a test: a helper holds nothing by itself. */
    private static boolean isTest(String source, String method) {
        Matcher test = TEST.matcher(source);
        Matcher declared = Pattern.compile("\\bvoid\\s+(\\w+)\\s*\\(").matcher(source);
        while (test.find()) {
            if (declared.find(test.end()) && declared.group(1).equals(method)) {
                return true;
            }
        }
        return false;
    }

    static List<String> byAnotherDoor(String file, String raw) {
        String source = code(raw);
        // the helpers of this file that answer which system it is: posix(), windows()
        StringBuilder asks = new StringBuilder(ASKS);
        Matcher helper = Pattern.compile("\\bboolean\\s+(\\w+)\\(\\)\\s*\\{([^}]*)\\}").matcher(source);
        while (helper.find()) {
            if (Pattern.compile(ASKS).matcher(helper.group(2)).find()) {
                asks.append("|\\b").append(helper.group(1)).append("\\(\\)");
            }
        }
        // and what the answer was put in
        Matcher kept = Pattern.compile("\\bboolean\\s+(\\w+)\\s*=\\s*([^;]*);").matcher(source);
        StringBuilder names = new StringBuilder();
        while (kept.find()) {
            if (Pattern.compile(asks.toString()).matcher(kept.group(2)).find()) {
                names.append("|\\b").append(kept.group(1)).append("\\b");
            }
        }
        Pattern system = Pattern.compile(asks.append(names).toString());
        Map<Integer, String> found = new LinkedHashMap<>();
        Matcher condition = Pattern.compile("@(?:org\\.junit\\.jupiter\\.api\\.condition\\.)?(?:Enabled|Disabled)If(\\w*)\\s*(?=\\()").matcher(source);
        while (condition.find()) {
            String arguments = source.substring(condition.end(), Math.max(condition.end(), closing(source, condition.end())));
            Matcher method = Pattern.compile("\"([^\"]+)\"").matcher(arguments);
            boolean asksHere = condition.group(1).isEmpty()
                    ? !method.find() || !source.contains("boolean " + method.group(1) + "()") // in another class, or nowhere
                            || system.matcher(method.group(1) + "()").find()
                    : arguments.contains("\"os.");
            if (asksHere) {
                found.put(condition.start(), "asks for the system by another annotation");
            }
        }
        Matcher assume = Pattern.compile("\\b(?:assumeTrue|assumeFalse|assumeThat|assumingThat)\\s*(?=\\()").matcher(source);
        while (assume.find()) {
            int close = closing(source, assume.end());
            String arguments = close < 0 ? "" : source.substring(assume.end(), close);
            boolean unixPath = Pattern.compile("\"/(?:bin|usr|etc|dev|opt)/").matcher(arguments).find();
            boolean permission = Pattern.compile("\"posix\"|\\bset(?:Writable|Readable|Executable)\\(").matcher(arguments).find();
            if (system.matcher(arguments).find() || (unixPath || permission) && !annotated(source, assume.start())) {
                found.put(assume.start(), "gives up by an assumption");
            }
        }
        Matcher early = Pattern.compile("\\bif\\s*(?=\\()").matcher(source);
        while (early.find()) {
            int close = closing(source, early.end());
            // -1: the "if" of a script, in a text
            if (close > 0 && system.matcher(source.substring(early.end(), close)).find()
                    && Pattern.compile("^\\s*(?:\\{[^{}]*\\breturn;\\s*\\}|return;)").matcher(source.substring(close + 1)).find()) {
                found.put(early.start(), "returns before it has looked at anything");
            }
        }
        // a permission taken away in the try before it; a symbolic link is another matter, the build's Windows machine makes them
        Matcher gaveUp = Pattern.compile("PosixFile(?:Permissions|Attribute)[^{}]*\\}\\s*\\bcatch\\s*\\([^)]*UnsupportedOperationException[^)]*\\)\\s*\\{[^{}]*"
                + "(?:\\breturn;|\\bassume\\w+\\s*\\(|\\babort\\s*\\()").matcher(source);
        while (gaveUp.find()) {
            if (!annotated(source, gaveUp.start())) {
                found.put(gaveUp.start(), "gives up where the system cannot do it");
            }
        }
        Matcher path = Pattern.compile("augmentedPath\\(\\)\\s*\\.split\\(").matcher(source);
        while (path.find()) {
            found.put(path.start(), "looks for a tool by itself");
        }
        return found.entrySet().stream().map(e -> file + ":"
                + (1 + source.substring(0, e.getKey()).chars().filter(c -> c == '\n').count()) + " " + e.getValue()).toList();
    }

    /** Whether the method around {@code at} is left out on a system by the annotation already. */
    private static boolean annotated(String source, int at) {
        int start = source.lastIndexOf("\n    }\n", at);
        return ANNOTATION.matcher(source.substring(Math.max(0, start), at)).find();
    }

    private static String code(String raw) {
        return GateSources.stripComments(raw.replace("\r\n", "\n"));
    }

    /** The bracket that closes the one at {@code open}; what stands in a text, a character or a comment is not one. -1: there is none. */
    private static int closing(String source, int open) {
        int depth = 0;
        Matcher part = Pattern.compile("(?s)\"\"\".*?(?<!\\\\)\"\"\"|\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])'|//[^\n]*|/\\*.*?\\*/|[()]").matcher(source);
        for (int from = open; part.find(from); from = part.end()) {
            if (part.group().equals("(")) {
                depth++;
            } else if (part.group().equals(")") && --depth == 0) {
                return part.start();
            }
        }
        return -1;
    }
}
