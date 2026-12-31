package org.nmox.studio.application;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * SpotBugs reports what threads do to each other, and what it may keep to
 * itself is named one place at a time.
 *
 * <p>Two of its groups were off for the whole product from the day they were
 * new, because the first findings were false. When they were read (work order
 * 3.25, S1) three of seventy-nine were not: among them the REPL, which wrote
 * to its program on the event thread, so that a busy one held the window. A
 * line without a class would switch a group off again for everybody.
 */
class ThreadExclusionsGateTest {

    private static final Path REPO = Path.of("..");

    /** SpotBugs' "multithreaded correctness" patterns, by how their names begin: all of those of 4.10.5 are met. */
    private static final Pattern OF_THREADS = Pattern.compile("(AT|USO|IS|IS2|VO|DC|DL|LI|ML|MWN|MSF|NN|NO|NP_SYNC|RS|RU|SC|SP|"
            + "SWL|STCAL|TLW|UG|UL|UW|WA|WL|JLM|JML|ESync|DM_MONITOR|DM_USELESS|"
            + "CWO|SSD|WS_WRITEOBJECT|RV_RETURN_VALUE_OF_PUTIFABSENT)_\\w+");

    /** What a line of the filter is made of here. Or, And, Not, Package, Rank and the rest say more than one place. */
    private static final java.util.Set<String> PLAIN = java.util.Set.of("Class", "Field", "Method", "Bug");

    private record Kept(String pattern, String type, boolean field, List<String> members) {
    }

    /** The exclusions about threads; {@code problems} takes the ones that are not about one place. */
    private static List<Kept> read(String xml, List<String> problems) throws Exception {
        Element root = DocumentBuilderFactory.newDefaultInstance().newDocumentBuilder()
                .parse(new java.io.ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))).getDocumentElement();
        List<Kept> kept = new ArrayList<>();
        for (Element match : in(root)) {
            List<String> made = in(match).stream().map(Element::getTagName).toList();
            if (!match.getTagName().equals("Match") || !PLAIN.containsAll(made) || in(match).stream().anyMatch(e -> !in(e).isEmpty())) {
                problems.add("say it with a Match of a Class, a Field or a Method, and a Bug: " + match.getTagName() + " of " + made);
                continue;
            }
            NodeList bugs = match.getElementsByTagName("Bug");
            if (bugs.getLength() == 0 && !name(match, "Class").equals("~.*Test")) {
                problems.add("everything is off for '" + name(match, "Class") + "'"); // the tests are the one exception
            }
            for (int j = 0; j < bugs.getLength(); j++) {
                Element bug = (Element) bugs.item(j);
                if (bug.getAttribute("pattern").isEmpty() || bug.getAttributes().getLength() != 1) {
                    problems.add("a whole group is off: " + bug.getAttribute("category") + bug.getAttribute("code"));
                }
                for (String pattern : bug.getAttribute("pattern").split(",")) {
                    if (!OF_THREADS.matcher(pattern).matches()) {
                        if (pattern.startsWith("~")) {
                            problems.add("a pattern of patterns: " + pattern);
                        }
                        continue;
                    }
                    String type = name(match, "Class").replaceFirst("\\\\\\$\\\\d\\+$", "").replace("\\", "").replaceFirst("^~", "");
                    String member = name(match, "Field") + name(match, "Method");
                    if (!type.matches("org\\.nmox\\.studio(\\.\\w+)+(\\$\\w+)*")) {
                        problems.add(pattern + " is off without the class it was read in: '" + type + "'");
                    } else if (!member.matches("~?\\w+(\\|\\w+)*")) {
                        problems.add(pattern + " is off for all of " + type + ": '" + member + "'");
                    } else {
                        kept.add(new Kept(pattern, type, !name(match, "Field").isEmpty(), List.of(member.replaceFirst("^~", "").split("\\|"))));
                    }
                }
            }
        }
        return kept;
    }

    private static List<Element> in(Element of) {
        List<Element> children = new ArrayList<>();
        for (org.w3c.dom.Node n = of.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element e) {
                children.add(e);
            }
        }
        return children;
    }

    /** Whether the source declares it: a comment that names it, a use of it, or a namesake of the other kind is not enough. */
    private static boolean declares(String source, String member, boolean field) {
        String code = Pattern.compile("\"\"\"[\\s\\S]*?\"\"\"|\"(?:\\\\.|[^\"\\\\\\n])*\"|//[^\\n]*|/\\*[\\s\\S]*?\\*/")
                .matcher(source).replaceAll("0");
        return Pattern.compile("(?<!\\b(?:return|new|else|throw|case|yield))(?<=[\\w>\\]])\\s+" + member + (field ? "\\s*[=;,]" : "\\s*\\("))
                .matcher(code).find();
    }

    private static String name(Element match, String tag) {
        NodeList of = match.getElementsByTagName(tag);
        return of.getLength() == 1 ? ((Element) of.item(0)).getAttribute("name") : "";
    }

    @Test
    @DisplayName("nothing about threads is switched off without a class and a field or method, and each is still there")
    void eachIsAboutOnePlace() throws Exception {
        List<String> problems = new ArrayList<>();
        List<Kept> kept = read(Files.readString(REPO.resolve("config/spotbugs-exclude.xml"), StandardCharsets.UTF_8), problems);

        for (Kept one : kept) {
            String file = one.type().replaceFirst("\\$.*", "").replace('.', '/') + ".java";
            String source = source(file);
            if (source == null) {
                problems.add(one.type() + " is gone, and so is what was read in it");
                continue;
            }
            for (String member : one.members()) {
                if (!declares(source, member, one.field())) {
                    problems.add(one.type() + " has no " + member + " any more");
                }
            }
        }
        assertThat(problems).as("say which threads reach the field, in config/spotbugs-exclude.xml").isEmpty();
        assertThat(kept).as("the reading of it found something").hasSizeGreaterThan(20);
    }

    @Test
    @DisplayName("a whole group, a whole product, a whole class and a line that is put together are each refused")
    void theWideOnesAreRefused() throws Exception {
        for (String wide : List.of(
                "<Match><Bug pattern=\"AT_STALE_THREAD_WRITE_OF_PRIMITIVE\"/></Match>",
                "<Match><Bug category=\"MT_CORRECTNESS\"/></Match>",
                "<Match><Bug code=\"AT\"/></Match>",
                "<Match><Bug/></Match>",
                "<Match><Class name=\"org.nmox.studio.rack.model.RackDevice\"/></Match>",
                "<Match><Class name=\"~.*\"/></Match>",
                "<Match><Package name=\"~org\\.nmox\\.studio\\.rack\\..*\"/></Match>",
                "<Match><Rank value=\"1\"/></Match>",
                "<Match><Confidence value=\"3\"/></Match>",
                "<Match><Or><Class name=\"a.B\"/><Class name=\"a.C\"/></Or><Bug pattern=\"DLS_DEAD_LOCAL_STORE\"/></Match>",
                "<Match><And><Bug pattern=\"IS2_INCONSISTENT_SYNC\"/></And></Match>",
                "<Match><Not><Class name=\"~.*Test\"/></Not></Match>",
                "<Match><Bug pattern=\"SSD_DO_NOT_USE_INSTANCE_LOCK_ON_SHARED_STATIC_DATA\"/></Match>",
                "<Match><Bug pattern=\"CWO_CLOSED_WITHOUT_OPENED\"/></Match>",
                "<Match><Bug pattern=\"WS_WRITEOBJECT_SYNC\"/></Match>",
                "<Match><Bug pattern=\"RV_RETURN_VALUE_OF_PUTIFABSENT_IGNORED\"/></Match>",
                "<Match><Bug pattern=\"~AT_.*\"/></Match>",
                "<Match><Class name=\"~org\\.nmox\\.studio\\.rack\\..*\"/><Field name=\"x\"/><Bug pattern=\"USO_UNSAFE_METHOD_SYNCHRONIZATION\"/></Match>",
                "<Match><Class name=\"org.nmox.studio.rack.model.RackDevice\"/><Bug pattern=\"DM_DEFAULT_ENCODING,IS2_INCONSISTENT_SYNC\"/></Match>",
                "<Match><Class name=\"org.nmox.studio.rack.model.RackDevice\"/><Field name=\"~.*\"/><Bug pattern=\"VO_VOLATILE_INCREMENT\"/></Match>")) {
            List<String> problems = new ArrayList<>();
            assertThat(read("<FindBugsFilter>" + wide + "</FindBugsFilter>", problems)).as(wide).isEmpty();
            assertThat(problems).as(wide).hasSize(1);
        }
    }

    @Test
    @DisplayName("a member is there when it is declared, not when it is spoken of")
    void whatIsThere() {
        String source = "/* the int gone; was here */ class A { // private int gone;\n"
                + "  String s = \"int gone;\"; private volatile java.util.List<String> kept = x(); int[] many;\n"
                + "  synchronized <T> List<T> made(int a) { return used(gone); } }";
        assertThat(List.of(declares(source, "kept", true), declares(source, "many", true), declares(source, "made", false)))
                .containsOnly(true);
        assertThat(List.of(declares(source, "gone", true), declares(source, "used", false), declares(source, "made", true),
                declares(source, "kept", false))).containsOnly(false);
    }

    /**
     * What the exclusions about locks rest on: SpotBugs asks who else could
     * hold the lock of a class whose methods are synchronized.
     */
    @Test
    @DisplayName("no class takes the lock of another class")
    void nobodyTakesAnothersLock() throws IOException {
        Pattern onAClass = Pattern.compile("synchronized\\s*\\(\\s*([\\w.]+)\\.class\\s*\\)");
        List<String> found = new ArrayList<>();
        try (Stream<Path> modules = Files.list(REPO)) {
            for (Path module : modules.map(m -> m.resolve("src/main/java")).filter(Files::isDirectory).toList()) {
                try (Stream<Path> files = Files.walk(module)) {
                    for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                        Matcher m = onAClass.matcher(Files.readString(file, StandardCharsets.UTF_8));
                        while (m.find()) {
                            if (!file.getFileName().toString().equals(m.group(1) + ".java")) {
                                found.add(file.getFileName() + " locks " + m.group(1));
                            }
                        }
                    }
                }
            }
        }
        assertThat(found).isEmpty();
    }

    private static String source(String file) throws IOException {
        try (Stream<Path> modules = Files.list(REPO)) {
            for (Path module : modules.toList()) {
                Path at = module.resolve("src/main/java").resolve(file);
                if (Files.isRegularFile(at)) {
                    return Files.readString(at, StandardCharsets.UTF_8);
                }
            }
        }
        return null;
    }
}
