package org.nmox.studio.application;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.CodeElement;
import java.lang.classfile.PseudoInstruction;
import java.lang.classfile.constantpool.PoolEntry;
import java.lang.classfile.constantpool.StringEntry;
import java.lang.classfile.instruction.ConstantInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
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
 * constant handed straight to {@code findTopComponent}. So a new class that
 * names another one is held from its first build.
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

    /** The four the package names; each must be seen to name something, or the census is not reading them. */
    private static final List<String> KNOWN_NAMERS = List.of(
            "org.nmox.studio.tools.vscode.ExtensionDoors", "org.nmox.studio.tools.npm.LaunchFailure",
            "org.nmox.studio.ui.search.VsCodeCommandSearchProvider", "org.nmox.studio.ui.DocsShots");

    /** A string constant of ours to the classes that hold it. */
    private static final Map<String, Set<String>> NAMED = new TreeMap<>();
    /** A constant handed to {@code findTopComponent} to the classes that do so. */
    private static final Map<String, Set<String>> OPENED = new TreeMap<>();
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
        Set<String> namers = new HashSet<>();
        List<String> missing = new ArrayList<>();
        int names = 0;
        for (Map.Entry<String, Set<String>> named : NAMED.entrySet()) {
            String name = named.getKey();
            if (!FULL_NAME.matcher(name).matches()) {
                continue;
            }
            names++;
            namers.addAll(named.getValue());
            if (!CLASSES.contains(name) && !MODULES.contains(name) && !actions.contains(name.replace('.', '-'))
                    && !BEGINNINGS.containsKey(name)) {
                missing.add(name + ", named by " + String.join(", ", named.getValue()));
            }
        }
        assertThat(names).as("full names found in the product's string constants").isGreaterThan(80);
        assertThat(namers).as("classes that name others in strings").containsAll(KNOWN_NAMERS);
        assertThat(missing).as("names in strings that nothing in the assembled app answers to. Correct the name "
                + "where it is written, or, if it is only the beginning of one, add it to BEGINNINGS here with the reason")
                .isEmpty();
    }

    @Test
    @DisplayName("every window the product names in a string is one a layer declares")
    void everyWindowIsThere() {
        assertThat(WINDOWS).as("windows the layers declare").hasSizeGreaterThan(30);
        Map<String, Set<String>> asked = new TreeMap<>(OPENED);
        NAMED.forEach((name, by) -> {
            if (WINDOW_ID.matcher(name).matches()) {
                asked.merge(name, by, (a, b) -> {
                    Set<String> both = new TreeSet<>(a);
                    both.addAll(b);
                    return both;
                });
            }
        });
        assertThat(asked).as("windows the product names").hasSizeGreaterThan(15)
                .containsKeys("RackTopComponent", "output", "localsView");
        assertThat(asked.get("WebBrowserTopComponent")).as("the docs forge's table").contains("org.nmox.studio.ui.DocsShots");
        List<String> missing = new ArrayList<>();
        asked.forEach((name, by) -> {
            if (!WINDOWS.contains(name)) {
                missing.add(name + ", named by " + String.join(", ", by));
            }
        });
        assertThat(missing).as("window ids that findTopComponent answers with null. Correct the id where it is written; "
                + "a window's id is the preferredID of its @TopComponent.Description").isEmpty();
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
        model.methods().forEach(method -> method.code().ifPresent(code -> {
            String last = null;
            for (CodeElement element : code) {
                if (element instanceof PseudoInstruction) {
                    continue; // a line number or a label between the constant and the call
                }
                if (last != null && element instanceof InvokeInstruction call
                        && call.name().equalsString("findTopComponent")) {
                    OPENED.computeIfAbsent(last, k -> new TreeSet<>()).add(outer);
                }
                last = element instanceof ConstantInstruction constant
                        && constant.constantValue() instanceof String value ? value : null;
            }
        }));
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
