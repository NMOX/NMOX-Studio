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
 * <p>The first numbers of each list are added up, and the sum is held to a
 * constant here, exactly. So a first number cannot be written higher in
 * place of a reason, and an extraction that frees two thousand lines does
 * not leave two thousand for the next class to take unseen: whoever changes
 * a first number changes the constant in the same commit, where a reader
 * of the diff finds both.
 *
 * <p>A sleep is a call: {@code Thread.sleep}, any other {@code .sleep(} and
 * {@code LockSupport.parkNanos} count. A helper that sleeps counts once,
 * where it is written, however many tests call it, and an {@code await}
 * with a time limit does not count, because it ends when the condition
 * holds.
 */
class StructureRatchetGateTest {

    private static final int UNLISTED_LINES = 1000;
    private static final int LINES_SLACK = 100;
    private static final int SLEEPS_SLACK = 5;

    /** The first numbers of {@code class-size.txt} and {@code test-sleeps.txt} added up; {@link #totalProblems} holds them exactly. */
    private static final int RECORDED_LINES = 45_807;
    private static final int RECORDED_SLEEPS = 245;

    /** String, text block and character literals; the possessive loops keep a long literal off the stack. */
    private static final Pattern LITERAL = Pattern.compile(
            "\"\"\"[\\s\\S]*?(?<!\\\\)\"\"\"|\"[^\"\\\\\n]*+(?:\\\\.[^\"\\\\\n]*+)*+\"|'[^'\\\\\n]*+(?:\\\\.[^'\\\\\n]*+)*+'");

    /** A call of {@code sleep} on anything, of a timed park, a reference to a sleep, and a static import of one. */
    private static final Pattern SLEEP = Pattern.compile("\\.\\s*sleep\\s*\\(|::\\s*sleep\\b|\\bpark(?:Nanos|Until)\\s*\\("
            + "|\\bimport\\s+static\\s+[\\w.]+\\.(?:sleep|parkNanos|parkUntil)\\s*;");

    private static final String CYCLES = "application/src/test/resources/org/nmox/studio/application/package-cycles.txt";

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
                "Put the new code in a class of its own, or take something out of this one.", "RECORDED_LINES"))
                .as("classes and their ceilings").isEmpty();
        assertThat(totalProblems(ceilings, UNLISTED_LINES, RECORDED_LINES, "RECORDED_LINES")).isEmpty();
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
                + "with a deadline (a latch, a future, a queue's poll).", "RECORDED_SLEEPS"))
                .as("modules and their sleeps").isEmpty();
        assertThat(totalProblems(ceilings, 0, RECORDED_SLEEPS, "RECORDED_SLEEPS")).isEmpty();
    }

    /** The first numbers against their constant: neither may move without the other. */
    private static List<String> totalProblems(RatchetList list, int unlisted, int constant, String name) {
        int now = list.recorded(unlisted);
        if (now == constant) {
            return List.of();
        }
        String entry = "A raise, or a new entry, leaves the first number as it was (" + unlisted + " for a new entry) and is "
                + "written beside it: <name> <first number> +<more> <why>.";
        return List.of("the first numbers of the list add up to " + now + " and " + name + " is " + constant + ". "
                + (now > constant ? "A first number was raised, or an entry was added with one of its own. " + entry
                        : entry + " If this change only lowered or deleted entries, write in StructureRatchetGateTest:\n"
                                + "    " + name + " = " + now + ";"));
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
        Set<Set<String>> spokenOf = new java.util.HashSet<>();
        for (Set<String> was : recorded) {
            Set<String> gone = new TreeSet<>(was);
            gone.removeAll(references.keySet());
            if (gone.isEmpty()) {
                continue;
            }
            // a renamed package looks like a new one in an old cycle: the same cycle, or less, with a name nobody recorded
            found.stream().filter(cycle -> cycle.size() <= was.size() && !recorded.contains(cycle)
                    && was.stream().allMatch(name -> gone.contains(name) || cycle.contains(name))
                    && cycle.stream().allMatch(name -> was.contains(name)
                            || recorded.stream().noneMatch(other -> other.contains(name))))
                    .findFirst().ifPresent(cycle -> {
                        spokenOf.add(cycle);
                        spokenOf.add(was);
                        out.add("a recorded cycle names a package that is no longer in the tree: " + String.join(" ", gone)
                                + ". If it was renamed, rename it in the list: in " + CYCLES + " the line\n    "
                                + String.join(" ", was) + "\nbecomes\n    " + String.join(" ", cycle));
                    });
        }
        for (Set<String> cycle : found) {
            if (recorded.contains(cycle) || spokenOf.contains(cycle)) {
                continue;
            }
            if (recorded.stream().anyMatch(was -> was.containsAll(cycle))) {
                out.add("a recorded cycle is smaller now. Keep what was won: in " + CYCLES + " the line that has these packages becomes\n    "
                        + String.join(" ", cycle));
                continue;
            }
            List<Set<String>> known = recorded.stream().filter(was -> was.stream().anyMatch(cycle::contains)).toList();
            StringBuilder edges = new StringBuilder();
            for (String from : cycle) {
                references.get(from).forEach((to, count) -> {
                    if (cycle.contains(to) && known.stream().noneMatch(was -> was.contains(from) && was.contains(to))) {
                        edges.append("\n    ").append(from).append(" names ").append(to).append(' ')
                                .append(count).append(count == 1 ? " time" : " times");
                    }
                });
            }
            out.add((known.isEmpty() ? "a new package cycle: "
                    : known.size() > 1 ? "recorded cycles have joined: " : "a recorded cycle has gained a package: ")
                    + String.join(" ", cycle) + ". Take back one direction: move the class both need into the package "
                    + "that is lower, or reach it through a seam. This list is not raised. The references that close it:"
                    + edges);
        }
        for (Set<String> was : recorded) {
            // a cycle that grew or shrank still holds two of these packages, and was spoken of above
            if (!spokenOf.contains(was) && found.stream().noneMatch(cycle -> cycle.stream().filter(was::contains).count() > 1)) {
                out.add("a recorded cycle is gone. Keep what was won: delete its line from " + CYCLES + "\n    " + String.join(" ", was));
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
                .anySatisfy(p -> assertThat(p).contains("sizes.txt line 3 to the line below, and take 100 off TOTAL:\n    a/A.java 1100"))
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
        return list.problems(measured, 1000, 100, "lines", "Split it.", "TOTAL");
    }

    @Test
    @DisplayName("every line the gate prints is one the gate accepts, and one with no reason written in is not")
    void thePrintedLinesAreTrue() {
        String reason = " a security fix was urgent";
        RatchetList raised = RatchetList.parse("s", "a/A.java 1508 +300" + reason);
        assertThat(problems(raised, Map.of("a/A.java", 1658))).singleElement().asString()
                .contains("s line 1 to:\n    a/A.java 1508 +150" + reason).doesNotContain("TOTAL");
        assertThat(problems(raised, Map.of("a/A.java", 1400))).singleElement().asString()
                .contains("take 108 off TOTAL:\n    a/A.java 1400");
        assertThat(problems(raised, Map.of("a/A.java", 900))).singleElement().asString()
                .contains("delete s line 1, and take 1508 off TOTAL");
        assertThat(problems(RatchetList.parse("s", "n/New.java 1000 +300" + reason), Map.of("n/New.java", 1100)))
                .singleElement().asString().contains("n/New.java 1000 +100" + reason).doesNotContain("TOTAL");
        assertThat(problems(RatchetList.parse("s", "a/A.java 1508 +30 <why, in a few words>"), Map.of("a/A.java", 1538)))
                .singleElement().asString().contains("s line 1").contains("write the reason");
        assertThat(problems(RatchetList.parse("s", "a/A.java 1508 +30 an old reason; <why, in a few words>"),
                Map.of("a/A.java", 1538))).hasSize(1);
    }

    @Test
    @DisplayName("a number that reached nothing is always asked down, however small it was")
    void nothingIsAskedDown() {
        RatchetList sleeps = RatchetList.parse("s", "infra 2\n\nui 6\n");
        assertThat(sleeps.problems(Map.of("infra", 1, "ui", 6), 0, 5, "sleeps", "Wait.", "TOTAL")).isEmpty();
        assertThat(sleeps.problems(Map.of("infra", 0, "ui", 6), 0, 5, "sleeps", "Wait.", "TOTAL"))
                .singleElement().asString().contains("delete s line 1, and take 2 off TOTAL");
        assertThat(sleeps.problems(Map.of("infra", 2, "ui", 1), 0, 5, "sleeps", "Wait.", "TOTAL"))
                .singleElement().asString().contains("take 5 off TOTAL:\n    ui 1");
    }

    @Test
    @DisplayName("the first numbers and their constant move together, so what one class gave up is not there for another")
    void theTotalIsExact() {
        RatchetList list = RatchetList.parse("s", "a/A.java 1200\n\nb/B.java 1000 +50 one more reason\n");
        assertThat(totalProblems(list, 1000, 1200, "TOTAL")).isEmpty();
        assertThat(totalProblems(list, 1000, 1199, "TOTAL")).singleElement().asString()
                .contains("was raised").doesNotContain("TOTAL = ");
        assertThat(totalProblems(list, 1000, 1201, "TOTAL")).singleElement().asString()
                .contains("only lowered or deleted").contains("TOTAL = 1200;");
    }

    @Test
    @DisplayName("a sleep is counted in code, however it is spelled, and not in a comment or a string")
    void whatASleepIs() {
        assertThat(sleepsIn("LockSupport.parkNanos(5); parkUntil(d); Thread.currentThread().sleep(5); unit.sleep(1);\n"
                + "MILLISECONDS\n .sleep(5); latch.await(5, SECONDS); nap(5); asleep(5);")).isEqualTo(5);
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

        // d is renamed inside its cycle, then a cycle of two is
        String line = root + "a " + root + "b " + root + "c " + root + "d";
        assertThat(cycleProblems(cycles(references), Set.of(Set.of(root + "a", root + "b", root + "c", root + "old")),
                references)).singleElement().asString().contains("no longer in the tree: " + root + "old")
                .contains("becomes\n    " + line).doesNotContain("gained");
        // two recorded cycles that joined say through what
        assertThat(cycleProblems(cycles(references), new java.util.LinkedHashSet<>(List.of(
                Set.of(root + "a", root + "b"), Set.of(root + "c", root + "d"))), references)).singleElement().asString()
                .contains("have joined").contains(root + "b names " + root + "c 1 time")
                .doesNotContain(root + "a names " + root + "b");

        sources.put(root + "c", List.of());
        sources.put(root + "b", List.of("import org.nmox.studio.a.A;"));
        references = references(sources);
        assertThat(cycleProblems(cycles(references), Set.of(Set.of(root + "a", root + "old")), references))
                .singleElement().asString().contains("becomes\n    " + root + "a " + root + "b");
        assertThat(cycleProblems(cycles(references), Set.of(abc), references)).singleElement().asString()
                .contains("smaller now").contains(root + "a " + root + "b");
        sources.put(root + "b", List.of());
        references = references(sources);
        assertThat(cycleProblems(cycles(references), Set.of(abc), references)).singleElement().asString().contains("is gone");
    }
}
