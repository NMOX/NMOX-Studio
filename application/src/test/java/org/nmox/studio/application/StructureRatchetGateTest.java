package org.nmox.studio.application;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The structure may get better and may not get worse without somebody
 * saying so (package D1 of {@code architecture-plan-3.24.md}).
 *
 * <p>Three things grow by default, a few lines at a time, and no single
 * change is the one to refuse: the size of the largest classes, the
 * packages that import each other in a circle, and the tests that wait by
 * sleeping. Each has a list of what the tree holds today, in this module's
 * test resources:
 * <ul>
 * <li>{@code class-size.txt}: the classes over 1,000 lines, each with its
 *     ceiling. A class that is not listed may have 1,000.</li>
 * <li>{@code test-sleeps.txt}: how many times each module's tests sleep.
 *     A module that is not listed may not.</li>
 * <li>{@code package-cycles.txt}: the packages that reach each other. A
 *     cycle may not gain a package and a new one may not appear.</li>
 * </ul>
 *
 * <p>The first two can be raised, because a security fix must never wait
 * for a refactoring: the line then says why ({@link RatchetList}), and the
 * failure prints the line to write. A number is asked to come down only
 * when the tree is well below it, so that removing a few lines costs
 * nobody an edit.
 *
 * <p>What this gate cannot see: a first number written higher in place of
 * a reason, once other numbers have come down by as much. The totals below
 * catch it until then, and the diff shows it always.
 */
class StructureRatchetGateTest {

    private static final int UNLISTED_LINES = 1000;
    private static final int LINES_SLACK = 100;
    private static final int SLEEPS_SLACK = 5;

    /** The first numbers of {@code class-size.txt} and {@code test-sleeps.txt} on 2026-12-27, added up. */
    private static final int RECORDED_LINES = 55221;
    private static final int RECORDED_SLEEPS = 246;

    private static final String HIDDEN_RAISE = "a first number was raised, or an entry was added with a first number of "
            + "its own. Leave the first number as it was (%d for a new entry) and write the raise beside it: "
            + "<name> <first number> +<more> <why>";

    /** String, text block and character literals; the possessive loops keep a long literal off the stack. */
    private static final Pattern LITERAL = Pattern.compile(
            "\"\"\"[\\s\\S]*?(?<!\\\\)\"\"\"|\"[^\"\\\\\n]*+(?:\\\\.[^\"\\\\\n]*+)*+\"|'[^'\\\\\n]*+(?:\\\\.[^'\\\\\n]*+)*+'");

    /** {@code Thread.sleep(}, a reference to it, a static import of it, and {@code TimeUnit}'s own spelling. */
    private static final Pattern SLEEP = Pattern.compile(
            "\\bThread\\s*(?:\\.|::)\\s*sleep\\b|\\bTimeUnit\\s*\\.\\s*\\w+\\s*\\.\\s*sleep\\s*\\(");

    /** One of the product's packages, named by an import or in the middle of a line. */
    private static final Pattern OWN_PACKAGE = Pattern.compile("\\borg\\.nmox\\.studio(?:\\.[a-z][a-z0-9_]*)*");
    private static final Pattern PACKAGE = Pattern.compile("(?m)^package\\s+([\\w.]+)\\s*;");

    @Test
    @DisplayName("no class over 1,000 lines passes its ceiling, and no other class passes 1,000")
    void classesDoNotGrow() throws IOException {
        Map<String, Integer> lines = new TreeMap<>();
        for (Path file : sources("main")) {
            lines.put(name(file), lineCount(Files.readString(file)));
        }
        assertThat(lines).as("the walk found the product's classes").hasSizeGreaterThan(1000);

        RatchetList ceilings = RatchetList.read("class-size.txt");
        assertThat(ceilings.problems(lines, UNLISTED_LINES, LINES_SLACK, "lines",
                "Put the new code in a class of its own, or take something out of this one."))
                .as("classes and their ceilings").isEmpty();
        assertThat(ceilings.recorded(UNLISTED_LINES)).as(HIDDEN_RAISE, UNLISTED_LINES)
                .isLessThanOrEqualTo(RECORDED_LINES);
    }

    @Test
    @DisplayName("no module's tests sleep more often than they do today")
    void testsDoNotSleepMore() throws IOException {
        Map<String, Integer> sleeps = new TreeMap<>();
        for (String module : SpawnSiteTrustLedgerTest.modules()) {
            sleeps.put(module, 0);
        }
        for (Path file : sources("test")) {
            sleeps.merge(name(file).substring(0, name(file).indexOf('/')), sleepsIn(Files.readString(file)), Integer::sum);
        }
        RatchetList ceilings = RatchetList.read("test-sleeps.txt");
        assertThat(ceilings.problems(sleeps, 0, SLEEPS_SLACK, "sleeps in its tests",
                "A sleep is too short on a slow runner and too long on every other: wait for the condition itself, "
                + "with a deadline (a latch, a future, a queue's poll)."))
                .as("modules and their sleeps").isEmpty();
        assertThat(ceilings.recorded(0)).as(HIDDEN_RAISE, 0).isLessThanOrEqualTo(RECORDED_SLEEPS);
    }

    @Test
    @DisplayName("the packages that import each other in a circle are the recorded ones, and no more")
    void cyclesDoNotGrow() throws IOException {
        Map<String, List<String>> sources = new TreeMap<>();
        for (Path file : sources("main")) {
            String code = code(Files.readString(file));
            Matcher pkg = PACKAGE.matcher(code);
            assertThat(pkg.find()).as(name(file) + " names its package").isTrue();
            sources.computeIfAbsent(pkg.group(1), k -> new ArrayList<>()).add(code);
        }
        assertThat(sources).as("the walk found the product's packages").hasSizeGreaterThan(100);
        Map<String, Map<String, Integer>> references = references(sources);

        Path list = Path.of("src", "test", "resources", "org", "nmox", "studio", "application", "package-cycles.txt");
        Set<Set<String>> recorded = new java.util.LinkedHashSet<>();
        for (String line : Files.readString(list).replace("\r\n", "\n").split("\n")) {
            if (!line.isBlank() && !line.startsWith("#")) {
                recorded.add(new TreeSet<>(List.of(line.strip().split("\\s+"))));
            }
        }
        assertThat(cycleProblems(cycles(references), recorded, references)).as("package cycles").isEmpty();
    }

    /** What to say about the cycles found, against the ones recorded. */
    private static List<String> cycleProblems(Set<Set<String>> found, Set<Set<String>> recorded,
            Map<String, Map<String, Integer>> references) {
        List<String> out = new ArrayList<>();
        for (Set<String> cycle : found) {
            if (recorded.contains(cycle)) {
                continue;
            }
            if (recorded.stream().anyMatch(was -> was.containsAll(cycle))) {
                out.add("a recorded cycle is smaller now. Keep what was won: in application/src/test/resources/org/nmox/"
                        + "studio/application/package-cycles.txt the line that has these packages becomes\n    "
                        + String.join(" ", cycle));
                continue;
            }
            Set<String> known = new TreeSet<>();
            recorded.stream().filter(was -> was.stream().anyMatch(cycle::contains)).forEach(known::addAll);
            StringBuilder edges = new StringBuilder();
            for (String from : cycle) {
                references.get(from).forEach((to, count) -> {
                    if (cycle.contains(to) && !(known.contains(from) && known.contains(to))) {
                        edges.append("\n    ").append(from).append(" names ").append(to).append(' ')
                                .append(count).append(count == 1 ? " time" : " times");
                    }
                });
            }
            out.add((known.isEmpty() ? "a new package cycle: " : "a recorded cycle has gained a package: ")
                    + String.join(" ", cycle) + ". Take back one direction: move the class both need into the package "
                    + "that is lower, or reach it through a seam. This list is not raised. The references that close it:"
                    + edges);
        }
        for (Set<String> was : recorded) {
            // a cycle that grew or shrank still holds two of these packages, and was spoken of above
            if (found.stream().noneMatch(cycle -> cycle.stream().filter(was::contains).count() > 1)) {
                out.add("a recorded cycle is gone. Keep what was won: delete its line from application/src/test/resources/"
                        + "org/nmox/studio/application/package-cycles.txt\n    " + String.join(" ", was));
            }
        }
        return out;
    }

    /** Package to the packages its code names, with how often: imports and names written in full alike. */
    private static Map<String, Map<String, Integer>> references(Map<String, List<String>> sources) {
        Map<String, Map<String, Integer>> out = new TreeMap<>();
        sources.forEach((from, files) -> {
            Map<String, Integer> named = out.computeIfAbsent(from, k -> new TreeMap<>());
            for (String code : files) {
                Matcher m = OWN_PACKAGE.matcher(code);
                while (m.find()) {
                    // a package's name can go on into a method's (a static import): the longest one that exists
                    String to = m.group();
                    while (!sources.containsKey(to) && to.contains(".")) {
                        to = to.substring(0, to.lastIndexOf('.'));
                    }
                    if (sources.containsKey(to) && !to.equals(from)) {
                        named.merge(to, 1, Integer::sum);
                    }
                }
            }
        });
        return out;
    }

    /** The groups of packages in which each one reaches every other. */
    private static Set<Set<String>> cycles(Map<String, Map<String, Integer>> references) {
        Map<String, Set<String>> reach = new TreeMap<>();
        for (String from : references.keySet()) {
            Set<String> seen = new TreeSet<>();
            Deque<String> queue = new ArrayDeque<>(references.get(from).keySet());
            while (!queue.isEmpty()) {
                String next = queue.pop();
                if (seen.add(next)) {
                    queue.addAll(references.getOrDefault(next, Map.of()).keySet());
                }
            }
            reach.put(from, seen);
        }
        Set<Set<String>> out = new java.util.LinkedHashSet<>();
        reach.forEach((from, reached) -> {
            if (reached.contains(from)) {
                Set<String> cycle = new TreeSet<>();
                for (String to : reached) {
                    if (reach.getOrDefault(to, Set.of()).contains(from)) {
                        cycle.add(to);
                    }
                }
                out.add(cycle);
            }
        });
        return out;
    }

    /** Every Java file under each module's {@code src/<kind>/java}; the modules come from the root pom. */
    private static List<Path> sources(String kind) throws IOException {
        List<Path> out = new ArrayList<>();
        for (String module : SpawnSiteTrustLedgerTest.modules()) {
            Path root = Path.of("..", module, "src", kind, "java");
            if (Files.isDirectory(root)) {
                try (Stream<Path> files = Files.walk(root)) {
                    files.filter(f -> f.toString().endsWith(".java")).sorted().forEach(out::add);
                }
            }
        }
        return out;
    }

    /** A file's name from the repository's root, with forward slashes on every system. */
    private static String name(Path file) {
        return Path.of("..").relativize(file).toString().replace('\\', '/');
    }

    /** Lines as {@code wc -l} counts them, so that a person can check the number; a last line without an end counts too. */
    private static int lineCount(String text) {
        int ends = (int) text.chars().filter(c -> c == '\n').count();
        return text.isEmpty() || text.endsWith("\n") ? ends : ends + 1;
    }

    private static int sleepsIn(String source) {
        return (int) SLEEP.matcher(code(source)).results().count();
    }

    /** Source without its comments and with its literals emptied: a class named in a sentence is not a reference. */
    private static String code(String source) {
        return LITERAL.matcher(SpawnSiteTrustLedgerTest.code(source)).replaceAll("\"\"");
    }

    @Test
    @DisplayName("a list entry is raised with a reason, asked down when well below, and told where to go")
    void theListSpeaks() {
        String text = "# what this is\n\na/A.java 1200\n\nb/B.java 1100 +50 a redaction fix (3.24.1)\n";
        RatchetList list = RatchetList.parse("sizes.txt", text.replace("\n", "\r\n"));
        assertThat(problems(list, Map.of("a/A.java", 1200, "b/B.java", 1150, "c/C.java", 1000))).isEmpty();
        assertThat(problems(list, Map.of("a/A.java", 1101, "b/B.java", 1051)))
                .as("a little below its ceiling is nobody's edit").isEmpty();
        assertThat(problems(list, Map.of("a/A.java", 1201, "b/B.java", 1152)))
                .hasSize(2)
                .anySatisfy(p -> assertThat(p).contains("sizes.txt line 3 to:\n    a/A.java 1200 +1 <why"))
                .anySatisfy(p -> assertThat(p)
                        .contains("sizes.txt line 5 to:\n    b/B.java 1100 +52 a redaction fix (3.24.1); <why"));
        assertThat(problems(list, Map.of("a/A.java", 1200, "aa/New.java", 1007, "b/B.java", 1150)))
                .singleElement().asString().contains("sizes.txt below line 3").contains("\n    aa/New.java 1000 +7 <why");
        assertThat(problems(list, Map.of("a/A.java", 1100, "b/B.java", 900)))
                .hasSize(2)
                .anySatisfy(p -> assertThat(p).contains("sizes.txt line 3 to:\n    a/A.java 1100"))
                .anySatisfy(p -> assertThat(p).contains("delete sizes.txt line 5"));
        assertThat(problems(list, Map.of("a/A.java", 1200))).singleElement().asString().contains("no longer in the tree");
        assertThat(list.recorded(1000)).isEqualTo(2300);
        assertThat(RatchetList.parse("s", "n/New.java 1000 +7 one more reason\n").recorded(1000)).isZero();
    }

    @Test
    @DisplayName("a list that is unsorted, unspaced, or raised without a reason is refused")
    void theListIsKeptInShape() {
        Map<String, Integer> two = Map.of("a/A.java", 1, "b/B.java", 1);
        assertThat(problems(RatchetList.parse("s", "b/B.java 50\n\na/A.java 50\n"), two))
                .singleElement().asString().contains("s line 3").contains("belongs above b/B.java");
        assertThat(problems(RatchetList.parse("s", "a/A.java 50\nb/B.java 50\n"), two))
                .singleElement().asString().contains("s line 2").contains("blank line");
        assertThat(problems(RatchetList.parse("s", "a/A.java 50 +3\n\nb/B.java 50 +3 because\n"), two))
                .hasSize(2).allSatisfy(p -> assertThat(p).contains("says why"));
        assertThat(problems(RatchetList.parse("s", "a/A.java fifty\n\nb/B.java 50\n"), two))
                .singleElement().asString().contains("s line 1");
    }

    private static List<String> problems(RatchetList list, Map<String, Integer> measured) {
        return list.problems(measured, 1000, 100, "lines", "Split it.");
    }

    @Test
    @DisplayName("a sleep is counted in code, however it is spelled, and not in a comment or a string")
    void whatASleepIs() {
        assertThat(sleepsIn("Thread.sleep(5); java.lang.Thread . sleep(5); f(Thread::sleep); TimeUnit.SECONDS.sleep(1);\n"
                + "import static java.lang.Thread.sleep;")).isEqualTo(5);
        assertThat(sleepsIn("// Thread.sleep(5)\n/* Thread.sleep(5) */ f(\"Thread.sleep(5)\", '\"', \"\"\"\n Thread.sleep(5)\n\"\"\");"))
                .isZero();
        assertThat(lineCount("a\r\nb\r\n")).isEqualTo(2);
        assertThat(lineCount("a\nb")).isEqualTo(2);
    }

    @Test
    @DisplayName("a cycle is found through imports and full names, and what is said names the references that close it")
    void whatACycleIs() {
        String root = "org.nmox.studio.";
        Map<String, List<String>> sources = new TreeMap<>(Map.of(
                root + "a", List.of(code("import org.nmox.studio.b.B;\nimport static org.nmox.studio.b.B.make;")),
                root + "b", List.of(code("org.nmox.studio.c.C c; // org.nmox.studio.d.D")),
                root + "c", List.of(code("import org.nmox.studio.a.*; String s = \"org.nmox.studio.d.D\";")),
                root + "d", List.of(code("import org.nmox.studio.a.A;"))));
        Map<String, Map<String, Integer>> references = references(sources);
        assertThat(references.get(root + "a")).isEqualTo(Map.of(root + "b", 2));
        Set<String> abc = Set.of(root + "a", root + "b", root + "c");
        assertThat(cycles(references)).isEqualTo(Set.of(abc));
        assertThat(cycleProblems(cycles(references), Set.of(abc), references)).isEmpty();
        assertThat(cycleProblems(cycles(references), Set.of(), references)).singleElement().asString()
                .contains("a new package cycle").contains(root + "c names " + root + "a 1 time");

        sources.put(root + "b", List.of("import org.nmox.studio.c.C;", "import org.nmox.studio.d.D;"));
        references = references(sources);
        assertThat(cycleProblems(cycles(references), Set.of(abc), references)).singleElement().asString()
                .contains("gained a package").contains(root + "b names " + root + "d 1 time")
                .doesNotContain(root + "a names " + root + "b");

        sources.put(root + "c", List.of());
        sources.put(root + "b", List.of("import org.nmox.studio.a.A;"));
        references = references(sources);
        assertThat(cycleProblems(cycles(references), Set.of(abc), references)).singleElement().asString()
                .contains("smaller now").contains(root + "a " + root + "b");
        sources.put(root + "b", List.of());
        references = references(sources);
        assertThat(cycleProblems(cycles(references), Set.of(abc), references)).singleElement().asString().contains("is gone");
    }
}
