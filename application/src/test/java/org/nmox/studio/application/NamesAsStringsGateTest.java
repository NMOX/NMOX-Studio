package org.nmox.studio.application;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.constantpool.PoolEntry;
import java.lang.classfile.constantpool.StringEntry;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A class, an action or a window the product names in a string is there in
 * the assembled app (package D1 of {@code architecture-plan-3.24.md}).
 *
 * <p>A module that does not depend on another reaches it by name: the VS
 * Code extensions sheet names the studios' windows, Quick Search names the
 * platform's actions, the docs forge names the windows it photographs, and
 * a dozen classes load a platform class by reflection. No compiler reads
 * those names. A class that is renamed, or that a platform bump takes away,
 * leaves a lookup that answers null and a row that says "not installed
 * here".
 *
 * <p>The population is the compiled classes in the assembled app's own
 * jars: every string constant shaped like the full name of a class of the
 * product or the platform, every one shaped like a window's id, and every
 * id that reaches {@code findTopComponent}, handed over directly or through
 * a method that passes its parameter on. A lookup whose id cannot be read
 * that way fails until {@link #UNREAD} says where its ids come from. So a
 * new class that names another one is held from its first build.
 *
 * <p>{@link ActionIdsResolveTest} holds the pair an {@code Actions.forID}
 * is called with, category and id together, where both can be read in the
 * source. This one holds what that cannot: a name that is passed on, kept
 * in a table, or used for something other than an action. Neither sees a
 * name that is put together at run time.
 */
class NamesAsStringsGateTest {

    private static final Path APP = Path.of("target", "nmoxstudio");
    private static final Path OWN = APP.resolve("nmoxstudio").resolve("modules");

    /** The full name of something of ours or the platform's: a package, then a name with a capital. */
    private static final Pattern FULL_NAME = Pattern.compile("org\\.(?:nmox|netbeans|openide)(?:\\.\\w+)*\\.[A-Z][\\w.$]*");
    private static final Pattern WINDOW_ID = Pattern.compile("[A-Z][A-Za-z0-9]*TopComponent");

    /** Constants that are the beginning of a class's name, compared with {@code startsWith}. */
    private static final Map<String, String> BEGINNINGS = Map.of(
            "org.netbeans.modules.search.ui.Basic",
            "SearchResultsSplit looks for the platform's search and replace panels by the start both names share");

    /** Constants that have the shape of a class's name and name none: a preference key, a system property. */
    private static final Map<String, String> KEYS = Map.of(
            "org.netbeans.spi.editor.highlighting.HighlightsContainer.ATTR_EXTENDS_EOL",
            "the platform's own key for a highlight that reaches the end of its line; its constant holds this text");

    /**
     * A call whose constant is a window's id.
     *
     * @param method the method called, in the class the row is for
     * @param fromEnd how many arguments come after the id
     * @param receiver the static field it is called on, or null for any
     */
    private record Source(String method, int fromEnd, String receiver) {
    }

    /**
     * The lookups in one class whose id the gate cannot read.
     *
     * @param lookups how many there are, exactly
     * @param reason why they cannot be read
     * @param sources by class, the calls the ids come from: each one's constant is held like any window id
     */
    private record Unread(int lookups, String reason, Map<String, Source> sources) {
    }

    private static final Map<String, Unread> UNREAD = Map.of(
            "org.nmox.studio.ui.DocsShots", new Unread(1, "walks the table of pictures, window id to file name",
                    Map.of("org.nmox.studio.ui.DocsShots", new Source("put", 1, "SHOTS"))),
            "org.nmox.studio.ui.MainWindow", new Unread(2, "the door buttons and the Getting Started steps look their "
                    + "window up when they are pressed, from a listener",
                    Map.of("org.nmox.studio.ui.MainWindow", new Source("windowLink", 0, null),
                            "org.nmox.studio.ui.gettingstarted.GettingStarted", new Source("window", 0, null))),
            "org.nmox.studio.ui.actions.OpenFolderAction", new Unread(1, "looks windows up through a field a test replaces",
                    Map.of("org.nmox.studio.ui.actions.OpenFolderAction", new Source("apply", 0, "windows"))));

    /** The four the package names; each must be seen to name something, or the census is not reading them. */
    private static final List<String> KNOWN_NAMERS = List.of(
            "org.nmox.studio.tools.vscode.ExtensionDoors", "org.nmox.studio.tools.npm.LaunchFailure",
            "org.nmox.studio.ui.search.VsCodeCommandSearchProvider", "org.nmox.studio.ui.DocsShots");

    /** A string constant of ours to the classes that hold it. */
    private static final Map<String, Set<String>> NAMED = new TreeMap<>();
    private static final WindowLookups LOOKUPS = new WindowLookups();
    private static final Set<String> CLASSES = new HashSet<>();
    /** The code names of the modules: {@code org.nmox.NMOX.Studio.ui} has the shape of a class's name. */
    private static final Set<String> MODULES = new HashSet<>();
    private static final Set<String> WINDOWS = new HashSet<>();

    @BeforeAll
    static void readTheApp() throws Exception {
        assertThat(OWN).as("the assembled app. Build it from the root first: mvn -o package -DskipTests").isDirectory();
        List<Path> jars;
        try (Stream<Path> files = Files.walk(APP)) {
            jars = files.filter(f -> f.toString().endsWith(".jar")).toList();
        }
        Set<String> hidden = new HashSet<>();
        for (Path path : jars) {
            boolean own = path.startsWith(OWN);
            try (JarFile jar = new JarFile(path.toFile())) {
                for (JarEntry entry : Collections.list(jar.entries())) {
                    String name = entry.getName();
                    if (name.endsWith(".class")) {
                        CLASSES.add(name.substring(0, name.length() - ".class".length()).replace('/', '.'));
                        if (own && name.startsWith("org/nmox/")) {
                            readClass(bytes(jar, entry));
                        }
                    }
                }
                readModule(jar, hidden);
            }
        }
        WINDOWS.removeAll(hidden);
    }

    @Test
    @DisplayName("every full name the product keeps in a string is a class, an action or a module of the assembled app")
    void everyFullNameIsThere() throws Exception {
        Set<String> actions = new HashSet<>();
        for (String file : ActionIdsResolveTest.registeredActions()) {
            actions.add(file.substring(file.lastIndexOf('/') + 1).replace(".instance", ""));
        }
        Map<String, Set<String>> names = new TreeMap<>();
        NAMED.forEach((name, by) -> {
            if (FULL_NAME.matcher(name).matches()) {
                names.put(name, by);
            }
        });
        Set<String> namers = new HashSet<>();
        names.values().forEach(namers::addAll);
        assertThat(names).as("full names found in the product's string constants").hasSizeGreaterThan(80);
        assertThat(namers).as("classes that name others in strings").containsAll(KNOWN_NAMERS);
        assertThat(nameProblems(names, name -> CLASSES.contains(name) || MODULES.contains(name)
                || actions.contains(name.replace('.', '-')), KEYS)).as("full names in strings").isEmpty();
    }

    /** The names nothing answers to, and the excused keys that need no excuse. */
    private static List<String> nameProblems(Map<String, Set<String>> names, Predicate<String> there,
            Map<String, String> keys) {
        List<String> out = new ArrayList<>();
        names.forEach((name, by) -> {
            if (!there.test(name) && !BEGINNINGS.containsKey(name) && !keys.containsKey(name)) {
                out.add(name + ", named by " + String.join(", ", by) + ": nothing in the assembled app answers to it. "
                        + "Correct the name where it is written. If it is no class's name, give it a row with the reason in "
                        + "NamesAsStringsGateTest: KEYS for a preference key or a property, BEGINNINGS for the start of a name");
            }
        });
        keys.forEach((key, why) -> {
            if (!names.containsKey(key)) {
                out.add(key + " (" + why + ") is no longer in the product; delete its row from KEYS");
            } else if (there.test(key)) {
                out.add(key + " (" + why + ") is a name the assembled app answers to; delete its row from KEYS");
            }
        });
        return out;
    }

    @Test
    @DisplayName("a key shaped like a class's name can be excused with a reason, and an excuse nobody needs is refused")
    void keysAreExcused() {
        String key = "org.nmox.studio.ui.MainWindow.lastTab";
        Map<String, Set<String>> names = Map.of(key, Set.of("A"), "org.nmox.studio.ui.MainWindow", Set.of("B"));
        Predicate<String> there = "org.nmox.studio.ui.MainWindow"::equals;
        assertThat(nameProblems(names, there, Map.of())).singleElement().asString().startsWith(key + ", named by A").contains("KEYS");
        assertThat(nameProblems(names, there, Map.of(key, "a preference"))).isEmpty();
        assertThat(nameProblems(names, there, Map.of(key, "a preference", "org.nmox.Gone", "a property")))
                .singleElement().asString().contains("no longer in the product");
        assertThat(nameProblems(names, there, Map.of(key, "a preference", "org.nmox.studio.ui.MainWindow", "a property")))
                .singleElement().asString().contains("answers to");
    }

    @Test
    @DisplayName("every window the product names in a string is one a layer declares")
    void everyWindowIsThere() {
        assertThat(WINDOWS).as("windows the layers declare").hasSizeGreaterThan(30);
        LOOKUPS.resolve();
        Map<String, Set<String>> asked = new TreeMap<>(LOOKUPS.ids());
        List<String> unread = new ArrayList<>();
        Set<String> classes = new TreeSet<>(LOOKUPS.unread().keySet());
        classes.addAll(UNREAD.keySet());
        for (String type : classes) {
            List<String> lookups = LOOKUPS.unread().getOrDefault(type, List.of());
            Unread row = UNREAD.get(type);
            if (lookups.size() != (row == null ? 0 : row.lookups())) {
                unread.add(type + " has " + lookups.size() + " findTopComponent lookup(s) whose id this gate cannot read, "
                        + (row == null ? "and no row" : "and its row says " + row.lookups()) + ": " + lookups
                        + ". Hand the constant over directly, or through a method that passes its parameter on; or say in "
                        + "UNREAD how many there are, why, and where the ids come from");
            }
        }
        UNREAD.forEach((type, row) -> row.sources().forEach((from, source) -> {
            Set<String> ids = new TreeSet<>();
            for (List<String> arguments : LOOKUPS.calls(from, source.method())) {
                if (source.receiver() != null && !arguments.contains(WindowLookups.FIELD + source.receiver())) {
                    continue; // the same method on something else
                }
                String id = WindowLookups.argument(arguments, source.fromEnd());
                assertThat(WindowLookups.isText(id)).as("a call of " + source.method() + " in " + from
                        + " whose window id cannot be read, for " + type + ", which " + row.reason()).isTrue();
                ids.add(WindowLookups.text(id));
            }
            assertThat(ids).as("window ids " + type + " takes from " + from + "." + source.method()).isNotEmpty();
            ids.forEach(id -> asked.computeIfAbsent(id, k -> new TreeSet<>()).add(from));
        }));
        NAMED.forEach((name, by) -> {
            if (WINDOW_ID.matcher(name).matches()) {
                asked.merge(name, by, (a, b) -> {
                    Set<String> both = new TreeSet<>(a);
                    both.addAll(b);
                    return both;
                });
            }
        });
        List<String> problems = new ArrayList<>(unread);
        asked.forEach((name, by) -> {
            if (!WINDOWS.contains(name)) {
                problems.add("no window has the id " + name + ", named by " + String.join(", ", by) + ": findTopComponent "
                        + "answers with null. Correct it where it is written; a window's id is the preferredID of its "
                        + "@TopComponent.Description");
            }
        });
        assertThat(problems).as("window ids in strings").isEmpty();
        assertThat(asked).as("windows the product names").hasSizeGreaterThan(15).containsKey("sessionsView");
    }

    @Test
    @DisplayName("an excused beginning is still the beginning of a class's name, and still used")
    void beginningsAreTrue() {
        BEGINNINGS.forEach((start, why) -> {
            assertThat(CLASSES).as(start + ": " + why).anyMatch(name -> name.startsWith(start));
            assertThat(NAMED).as(start + " is no longer in the product; delete its row").containsKey(start);
        });
    }

    private static void readClass(byte[] bytes) {
        ClassModel model = ClassFile.of().parse(bytes);
        String type = model.thisClass().asInternalName().replace('/', '.');
        String outer = type.contains("$") ? type.substring(0, type.indexOf('$')) : type;
        for (PoolEntry entry : model.constantPool()) {
            if (entry instanceof StringEntry string) {
                NAMED.computeIfAbsent(string.stringValue(), k -> new TreeSet<>()).add(outer);
            }
        }
        LOOKUPS.read(model, outer);
    }

    /** The module's code name, and the windows its layers declare or hide. */
    private static void readModule(JarFile jar, Set<String> hidden) throws Exception {
        if (jar.getManifest() == null) {
            return;
        }
        Attributes manifest = jar.getManifest().getMainAttributes();
        String module = manifest.getValue("OpenIDE-Module");
        if (module == null) {
            return;
        }
        MODULES.add(module.replaceFirst("/.*", "").strip());
        for (String layer : new String[] {manifest.getValue("OpenIDE-Module-Layer"), "META-INF/generated-layer.xml"}) {
            JarEntry entry = layer == null ? null : jar.getJarEntry(layer);
            if (entry == null) {
                continue;
            }
            NodeList files = parse(bytes(jar, entry)).getElementsByTagName("file");
            for (int i = 0; i < files.getLength(); i++) {
                Element file = (Element) files.item(i);
                if (!"Windows2/Components".equals(folderOf(file))) {
                    continue;
                }
                String name = file.getAttribute("name");
                if (name.endsWith(".settings")) {
                    WINDOWS.add(name.substring(0, name.length() - ".settings".length()));
                } else if (name.endsWith(".settings_hidden")) {
                    hidden.add(name.substring(0, name.length() - ".settings_hidden".length()));
                }
            }
        }
    }

    private static String folderOf(Element file) {
        String path = "";
        for (Element up = (Element) file.getParentNode(); "folder".equals(up.getTagName()); up = (Element) up.getParentNode()) {
            path = up.getAttribute("name") + (path.isEmpty() ? "" : "/" + path);
        }
        return path;
    }

    private static byte[] bytes(JarFile jar, JarEntry entry) throws Exception {
        try (InputStream in = jar.getInputStream(entry)) {
            return in.readAllBytes();
        }
    }

    private static Document parse(byte[] xml) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        factory.setExpandEntityReferences(false);
        return factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml));
    }
}
