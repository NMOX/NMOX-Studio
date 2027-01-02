package org.nmox.studio.application;

import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

/**
 * Every version the product or its build rests on, read from the files that
 * hold it: the poms, the workflows, the scripts, the live lane's images and
 * the NOTICE files. {@link DependencyTableGateTest} makes
 * {@code docs/engineering/dependencies.md} from it.
 *
 * <p>Nothing here is a list of what there is. Each reader knows a FORM (a
 * {@code <version>} element, a {@code uses:} line, an address with a version
 * in it, a NOTICE row), so a thing added in one of those forms is found
 * without anybody naming it. What a reader sees and cannot read goes to
 * {@link #unreadable}, which must stay empty.
 */
final class PinnedThings {

    enum Kind {
        LIBRARY("Libraries in the product"),
        BUILD("Test libraries and build plugins"),
        TOOL("The toolchain and its floors"),
        ACTION("GitHub actions"),
        DOWNLOAD("Fetched by a script or a workflow"),
        IMAGE("Container images"),
        VENDORED("Files kept in the tree"),
        GRAMMAR("Grammars kept in the tree");

        final String title;

        Kind(String title) {
            this.title = title;
        }
    }

    /** One file that holds a pin; {@code unread} says why no bot reads it there, and is null when one does. */
    record Place(String file, String unread) {
    }

    /** One pinned thing. {@code detail} is shown and is no part of what it is. */
    record Pin(Kind kind, String name, String version, Set<String> detail, Set<Place> places) {

        Set<String> files() {
            Set<String> files = new TreeSet<>();
            places.forEach(p -> files.add(p.file()));
            return files;
        }
    }

    static final String IN_A_SCRIPT = "The version stands in a script, or in a step of a workflow. Dependabot reads "
            + "poms and `uses:` lines and has no reader for these.";
    static final String AN_INPUT = "The version is an input of an action. Dependabot moves the action and never its inputs.";
    static final String A_FLOOR = "It is a floor or a target set by decision, not a version that ages.";
    static final String AN_IMAGE = "The tags name a major or a line on purpose, and each pull brings the newest of it. "
            + "A new major is a new line that somebody writes. Dependabot's docker reader is not switched on.";
    static final String A_FILE = "It is a file in the tree. No manifest names it, so there is nothing for a bot to read.";
    static final String OUTSIDE_THE_REACTOR = "The example's pom is not a module of the root pom, and Dependabot is told to "
            + "read the root and follows its modules.";
    static final String NO_ACTIONS_READER = "Dependabot is not told to read the workflows.";

    /** Scripts that fetch from an address known only when they run, and why it is no download. */
    private static final Map<String, String> ASKS_ITS_OWN = Map.of(
            "scripts/dockerize-proof.sh", "asks the containers it started for a page, on 127.0.0.1",
            "scripts/install-hints.py", "asks package registries whether the names in install-hints.txt are there, and keeps nothing of the answers",
            "scripts/live.sh", "asks the container it started whether it is ready, on the port docker gave it");

    private static final Pattern VERSION = Pattern.compile("(?<![\\d.])v?(\\d+(?:\\.\\d+)+)(?![\\d])");
    private static final Pattern ADDRESS = Pattern.compile("https?://([^/\\s\"'`<>|)\\\\]+)(/[^\\s\"'`<>|)\\\\]*)?");
    private static final Pattern FETCHES = Pattern.compile(
            "\\b(?:curl|wget)\\s+[-\"'$h]|\\bInvoke-(?:WebRequest|RestMethod)\\b|\\biwr\\s|\\burl(?:open|retrieve)\\(");
    private static final Pattern IMAGE = Pattern.compile("(?<![\\w.:/@$-])([a-z][a-z0-9._/-]*):(\\d[\\w.-]*)(?![\\w:/])");
    /** What an address or a name keeps where a value is only known when the script runs. */
    private static final String UNKNOWN = "\u2026";

    private final Path repo;
    private final Map<List<String>, Pin> pins = new LinkedHashMap<>();
    private final Map<String, Set<String>> loose = new TreeMap<>();
    private final List<String> unreadable = new ArrayList<>();
    private final List<String> secondHomes = new ArrayList<>();
    private final Set<String> managedPlugins = new TreeSet<>();
    private final Map<String, String> ignored = new LinkedHashMap<>();
    private boolean actionsAreRead;

    private PinnedThings(Path repo) {
        this.repo = repo;
    }

    static PinnedThings read(Path repo) throws Exception {
        PinnedThings all = new PinnedThings(repo);
        all.dependabot();
        all.poms();
        all.workflows();
        for (Path script : all.scripts()) {
            all.script(all.name(script), all.text(script));
        }
        all.notices();
        all.materials();
        return all;
    }

    /** Every pin, by kind and then by name. */
    List<Pin> pins() {
        return pins.values().stream().sorted(Comparator.comparing(Pin::kind)
                .thenComparing(p -> p.name().toLowerCase(Locale.ROOT)).thenComparing(Pin::version)).toList();
    }

    /** File to what it takes at the newest there is that day. */
    Map<String, Set<String>> loose() {
        return loose;
    }

    List<String> unreadable() {
        return unreadable;
    }

    /** Poms that write a version the root pom has a property for. */
    List<String> secondHomes() {
        return secondHomes;
    }

    /** The plugins whose version stands in the root pom's {@code pluginManagement}. */
    Set<String> managedPlugins() {
        return managedPlugins;
    }

    /** What the reader found of one name; a test's question. */
    List<Pin> named(String name) {
        return pins().stream().filter(p -> p.name().equals(name)).toList();
    }

    // ---------------------------------------------------------------- the bot

    /** What Dependabot is told to pass over, with the comment that stands above it. */
    private void dependabot() throws IOException {
        Path file = repo.resolve(".github/dependabot.yml");
        if (!Files.isRegularFile(file)) {
            return;
        }
        StringBuilder why = new StringBuilder();
        boolean named = false;
        for (String line : text(file).split("\n")) {
            String t = line.strip();
            Matcher name = Pattern.compile("- dependency-name:\\s*\"([^\"]+)\"").matcher(t);
            if (t.startsWith("#")) {
                if (named) {
                    why.setLength(0);
                    named = false;
                }
                why.append(why.isEmpty() ? "" : " ").append(t.substring(1).strip());
            } else if (name.matches()) {
                named = true;
                ignored.put(name.group(1), "Dependabot is told to leave it alone. The reason in `.github/dependabot.yml`: " + why);
                if (why.isEmpty()) {
                    unreadable.add(".github/dependabot.yml ignores " + name.group(1) + " and says no reason above it");
                }
            } else {
                why.setLength(0);
                named = false;
                actionsAreRead |= t.matches("- package-ecosystem:\\s*\"?github-actions\"?");
            }
        }
    }

    private String unreadInPom(String file, String artifact) {
        if (file.startsWith("examples/")) {
            return OUTSIDE_THE_REACTOR;
        }
        for (Map.Entry<String, String> rule : ignored.entrySet()) {
            if (artifact.matches(Pattern.quote(rule.getKey()).replace("*", "\\E.*\\Q"))) {
                return rule.getValue();
            }
        }
        return null;
    }

    // --------------------------------------------------------------- the poms

    private void poms() throws Exception {
        List<Path> files = new ArrayList<>(List.of(repo.resolve("pom.xml"), repo.resolve(".mvn/extensions.xml")));
        for (Path dir : List.of(repo, repo.resolve("examples"))) {
            if (Files.isDirectory(dir)) {
                try (Stream<Path> below = Files.list(dir)) {
                    below.map(d -> d.resolve("pom.xml")).filter(p -> !files.contains(p)).sorted().forEach(files::add);
                }
            }
        }
        Element root = xml(repo.resolve("pom.xml"));
        Map<String, String> rootProperties = properties(root);
        Map<String, String> propertyOf = new TreeMap<>();
        Map<String, List<String>> literalsOf = new TreeMap<>();
        for (Path file : files) {
            if (Files.isRegularFile(file)) {
                pom(file, rootProperties, propertyOf, literalsOf);
            }
        }
        propertyOf.forEach((artifact, property) -> literalsOf.getOrDefault(artifact, List.of())
                .forEach(where -> secondHomes.add(where + ", and the root pom has ${" + property + "} for it")));
    }

    private void pom(Path file, Map<String, String> rootProperties, Map<String, String> propertyOf,
            Map<String, List<String>> literalsOf) throws Exception {
        String where = name(file);
        Element pom = xml(file);
        Map<String, String> own = properties(pom);
        Set<String> used = new TreeSet<>();
        NodeList versions = pom.getElementsByTagName("version");
        // the artifacts of one group that one pom takes at one version are one thing
        Map<List<String>, Set<String>> literals = new LinkedHashMap<>();
        for (int i = 0; i < versions.getLength(); i++) {
            Element holder = (Element) versions.item(i).getParentNode();
            String version = versions.item(i).getTextContent().strip();
            String form = holder.getTagName();
            if (form.equals("project") || form.equals("parent")) {
                continue;
            }
            String artifact = child(holder, "artifactId");
            if (artifact == null) {
                add(Kind.TOOL, "`" + form + "` in " + where, version, null, where, A_FLOOR);
                continue;
            }
            boolean plugin = form.equals("plugin") || form.equals("extension");
            String group = child(holder, "groupId");
            group = group == null && plugin ? "org.apache.maven.plugins" : group;
            if ("org.nmox".equals(group) || "${project.groupId}".equals(group)) {
                continue;
            }
            String id = group + ":" + artifact;
            Kind kind = plugin || "test".equals(child(holder, "scope")) || within(holder, "plugin") ? Kind.BUILD : Kind.LIBRARY;
            if (plugin && within(holder, "pluginManagement") && where.equals("pom.xml")) {
                managedPlugins.add(id);
            }
            Matcher reference = Pattern.compile("\\$\\{([^}]+)}").matcher(version);
            if (!reference.matches()) {
                literals.computeIfAbsent(List.of(kind.name(), group, version, plugin ? artifact : ""), k -> new TreeSet<>()).add(artifact);
                if (!where.startsWith("examples/")) {
                    literalsOf.computeIfAbsent(id, k -> new ArrayList<>()).add(where + " writes " + id + " " + version);
                }
                continue;
            }
            String property = reference.group(1);
            used.add(property);
            boolean here = own.containsKey(property);
            String home = here ? where : "pom.xml";
            String value = here ? own.get(property) : rootProperties.get(property);
            if (value == null) {
                unreadable.add(where + " takes " + id + " at ${" + property + "}, which no pom defines");
                continue;
            }
            if (home.equals("pom.xml")) {
                propertyOf.put(id, property);
            }
            property(kind, property, value, group, id, home);
        }
        literals.forEach((key, artifacts) -> {
            String id = key.get(1) + ":" + String.join(", ", artifacts);
            add(Kind.valueOf(key.get(0)), id, key.get(2), null, where, unreadInPom(where, key.get(1) + ":" + artifacts.iterator().next()));
        });
        own.forEach((property, value) -> {
            if (property.startsWith("maven.compiler.")) {
                add(Kind.TOOL, "Java bytecode (`maven.compiler`)", value, null, where, A_FLOOR);
            }
        });
        if (where.equals("pom.xml")) {
            versionProperties = own.keySet().stream().filter(p -> p.toLowerCase(Locale.ROOT).endsWith("version"))
                    .filter(p -> !p.equals("spec.version")).collect(java.util.stream.Collectors.toCollection(TreeSet::new));
        }
        versionProperties.removeAll(used);
        rootValues = rootProperties;
    }

    /** Version properties of the root pom that no pom has used so far; {@code spec.version} is the product's own. */
    private Set<String> versionProperties = new TreeSet<>();
    private Map<String, String> rootValues = Map.of();

    /** What shares a property is one row, named after the property once it holds more than one artifact. */
    private void property(Kind kind, String property, String value, String group, String id, String home) {
        String name = "`" + property + "`";
        List<String> key = List.of("property", name, value);
        Pin before = pins.get(key);
        Kind highest = before != null && before.kind().compareTo(kind) < 0 ? before.kind() : kind;
        Set<String> detail = before == null ? new TreeSet<>() : before.detail();
        Set<Place> places = before == null ? new LinkedHashSet<>() : before.places();
        detail.add(group.startsWith("org.netbeans.") ? group : id);
        places.add(new Place(home, unreadInPom(home, id)));
        pins.put(key, new Pin(highest, name, value, detail, places));
    }

    private static Map<String, String> properties(Element pom) {
        Map<String, String> found = new LinkedHashMap<>();
        for (Node n = pom.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element e && e.getTagName().equals("properties")) {
                for (Node p = e.getFirstChild(); p != null; p = p.getNextSibling()) {
                    if (p instanceof Element one) {
                        found.put(one.getTagName(), one.getTextContent().strip());
                    }
                }
            }
        }
        return found;
    }

    private static String child(Element holder, String tag) {
        for (Node n = holder.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element e && e.getTagName().equals(tag)) {
                return e.getTextContent().strip();
            }
        }
        return null;
    }

    private static boolean within(Element e, String tag) {
        for (Node n = e.getParentNode(); n instanceof Element up; n = n.getParentNode()) {
            if (up.getTagName().equals(tag)) {
                return true;
            }
        }
        return false;
    }

    private Element xml(Path file) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        return factory.newDocumentBuilder().parse(new InputSource(new StringReader(text(file)))).getDocumentElement();
    }

    // ---------------------------------------------------------- the workflows

    private void workflows() throws IOException {
        for (Path file : below(".github/workflows", ".yml", ".yaml")) {
            String where = name(file);
            List<String> lines = GateSources.stripHashComments(text(file)).lines().toList();
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i).strip();
                Matcher action = Pattern.compile("(?:- )?uses:\\s*([\\w./-]+)@(\\S+)(?:\\s+#\\s*(\\S+))?.*").matcher(line);
                Matcher input = Pattern.compile("([a-z]+(?:-[a-z]+)*)-version:\\s*['\"]?([^'\"#\\s]+).*").matcher(line);
                Matcher runner = Pattern.compile("\\b(ubuntu|macos|windows)-(latest|\\d[\\w.]*)\\b").matcher(line);
                if (action.matches()) {
                    String commit = action.group(2);
                    String version = action.group(3) == null ? commit
                            : action.group(3) + " (" + commit.substring(0, Math.min(7, commit.length())) + ")";
                    add(Kind.ACTION, action.group(1), version, null, where, actionsAreRead ? null : NO_ACTIONS_READER);
                } else if (input.matches()) {
                    String maker = beside(lines, i, "distribution");
                    add(Kind.TOOL, input.group(1).equals("java") ? "JDK from `" + (maker == null ? "?" : maker) + "`"
                            : "`" + input.group(1) + "-version`", input.group(2), null, where, AN_INPUT);
                } else if (line.startsWith("runs-on:") || line.startsWith("os:") || line.startsWith("- os:")) {
                    while (runner.find()) {
                        if (runner.group(2).equals("latest")) {
                            loose.computeIfAbsent(".github/workflows/", k -> new TreeSet<>()).add("the runners' images");
                        } else {
                            add(Kind.TOOL, "the runner " + runner.group(1), runner.group(2), null, where, IN_A_SCRIPT);
                        }
                    }
                }
            }
        }
    }

    /** The value of a neighbouring key of the same block. */
    private static String beside(List<String> lines, int at, String key) {
        int indent = indent(lines.get(at));
        for (int step : new int[] {-1, 1}) {
            for (int i = at + step; i >= 0 && i < lines.size(); i += step) {
                String line = lines.get(i);
                if (!line.isBlank() && indent(line) < indent) {
                    break;
                }
                Matcher m = Pattern.compile("\\s*" + key + ":\\s*['\"]?([\\w.-]+).*").matcher(line);
                if (m.matches()) {
                    return m.group(1);
                }
            }
        }
        return null;
    }

    private static int indent(String line) {
        return line.length() - line.stripLeading().length();
    }

    // ------------------------------------------------------------ the scripts

    private List<Path> scripts() throws IOException {
        List<Path> found = new ArrayList<>();
        for (String dir : List.of(".github/workflows", "packaging", "scripts")) {
            found.addAll(below(dir, ".sh", ".ps1", ".yml", ".yaml", ".py", ".mjs", ".js", ".cmd", ".bat", ".iss", "Dockerfile"));
        }
        try (Stream<Path> top = Files.list(repo)) {
            top.filter(p -> p.toString().endsWith(".sh")).sorted().forEach(found::add);
        }
        return found;
    }

    /** One script or workflow: what it fetches, with the variables it names filled in. */
    private void script(String where, String text) {
        String code = where.endsWith("js") ? GateSources.stripComments(text)
                : GateSources.stripHashComments(text.replaceAll("(?s)<#.*?#>", ""));
        String joined = code.replaceAll("[ \t]+[\\\\`]\n\\s*", " ");
        Map<String, String> variables = variables(joined);
        Map<String, Set<String>> images = new TreeMap<>();
        for (String raw : joined.split("\n")) {
            if (raw.strip().matches("(?:- )?uses:.*")) {
                continue;
            }
            String line = filled(raw, variables);
            addresses(where, line);
            installers(where, line);
            images(line, images);
        }
        images.forEach((image, tags) -> add(Kind.IMAGE, image, String.join(", ", tags), null, where, AN_IMAGE));
    }

    private static Map<String, String> variables(String code) {
        Map<String, Set<String>> values = new TreeMap<>();
        Matcher m = Pattern.compile("(?m)^\\s*(?:export |readonly |local )?\\$?(\\w+)\\s*=\\s*(?:\"([^\"\n]*)\"|'([^'\n]*)'|([^\\s;\"']+))").matcher(code);
        while (m.find()) {
            String value = m.group(2) != null ? m.group(2) : m.group(3) != null ? m.group(3) : m.group(4);
            values.computeIfAbsent(m.group(1), k -> new TreeSet<>()).add(value.contains("$(") ? UNKNOWN : value);
        }
        Map<String, String> one = new TreeMap<>();
        values.forEach((name, all) -> one.put(name, all.size() == 1 ? all.iterator().next() : UNKNOWN));
        return one;
    }

    private static String filled(String line, Map<String, String> variables) {
        String now = line.replaceAll("\\$\\{\\{[^}]*}}", UNKNOWN);
        Pattern use = Pattern.compile("\\$(?:\\{(\\w+)(?::-([^}]*))?}|(\\w+))");
        for (int round = 0; round < 4; round++) {
            now = use.matcher(now).replaceAll(m -> {
                String name = m.group(1) != null ? m.group(1) : m.group(3);
                String value = variables.getOrDefault(name, m.group(2) == null ? UNKNOWN : m.group(2));
                return Matcher.quoteReplacement(value.contains("$" + name) || value.contains("${" + name) ? UNKNOWN : value);
            });
        }
        return now;
    }

    private void addresses(String where, String line) {
        boolean fetches = FETCHES.matcher(line).find();
        boolean seen = false;
        Matcher m = ADDRESS.matcher(line);
        while (m.find()) {
            String host = m.group(1);
            String path = m.group(2) == null ? "" : m.group(2);
            if (host.startsWith(UNKNOWN)) {
                continue;
            }
            seen = true;
            // its own machine, its own releases, and the name of a document type, which nobody fetches
            if (host.matches("(?:127\\.0\\.0\\.1|localhost|\\[::1])(?::.*)?") || path.startsWith("/NMOX/") || path.endsWith(".dtd")) {
                continue;
            }
            Matcher version = VERSION.matcher(path);
            if (version.find()) {
                merge(Kind.DOWNLOAD, named(host, path, version), version.group(1), where, IN_A_SCRIPT);
            } else if (fetches) {
                loose.computeIfAbsent(where, k -> new TreeSet<>()).add("a download from " + host);
            }
        }
        if (fetches && !seen && !ASKS_ITS_OWN.containsKey(where)) {
            unreadable.add(where + " fetches from an address this reader cannot see: " + line.strip());
        }
    }

    /** {@code owner/project} on GitHub; elsewhere the part of the path that stands before the version. */
    private static String named(String host, String path, Matcher version) {
        String[] parts = path.substring(1).split("/");
        if (host.equals("github.com") && parts.length > 2) {
            return parts[0] + "/" + parts[1];
        }
        String before = path.substring(0, version.start()).replaceAll("[-_.@/" + UNKNOWN + "]+$", "");
        String last = before.substring(before.lastIndexOf('/') + 1).replaceAll("[-_.]*" + UNKNOWN + ".*$", "");
        return last.isEmpty() ? host : last;
    }

    private void installers(String where, String line) {
        Matcher choco = Pattern.compile("\\bchoco install ([^;&|>]+)").matcher(line);
        while (choco.find()) {
            Matcher pinned = Pattern.compile("(\\S+) --version[ =](\\S+).*").matcher(choco.group(1));
            if (pinned.matches()) {
                add(Kind.DOWNLOAD, "Chocolatey: " + pinned.group(1), pinned.group(2), null, where, IN_A_SCRIPT);
            } else {
                loose(where, "Chocolatey");
            }
        }
        packages(where, line, "\\bnpm (?:install|i)\\b|\\bnpx(?=\\s)", "npm", "(@?[^@\\s]+)@([\\^~]?\\d\\S*)");
        packages(where, line, "\\bpip3? install\\b", "pip", "([^=\\s]+)==(\\S+)");
        packages(where, line, "\\bgo install\\b", "Go", "([^@\\s]+)@(v\\d\\S*)");
        packages(where, line, "\\bapt-get install\\b", "apt", "([^=\\s]+)=(\\S+)");
        Matcher release = Pattern.compile("\\bgh release download ([^;&|]+)").matcher(line);
        while (release.find()) {
            Matcher from = Pattern.compile("--repo[ =]\"?([\\w.-]+/[\\w.-]+)").matcher(release.group(1));
            Matcher tag = Pattern.compile("^\"?v?(\\d[\\w.]*)").matcher(release.group(1));
            boolean other = from.find() && !from.group(1).startsWith("NMOX/");
            if (other && tag.find()) {
                merge(Kind.DOWNLOAD, from.group(1), tag.group(1), where, IN_A_SCRIPT);
            } else if (other || line.contains("$1") || line.contains("--repo \"" + UNKNOWN + "\" -p \"" + UNKNOWN)) {
                loose(where, "releases on GitHub");
            }
        }
        if (line.contains("mvn")) {
            Matcher goal = Pattern.compile("(?<![\\w.])([a-z][\\w-]*(?:\\.[\\w-]+)+:[\\w.-]+):(\\d[\\w.-]*)(?=[:\\s\"]|$)").matcher(line);
            while (goal.find()) {
                add(Kind.DOWNLOAD, goal.group(1), goal.group(2), null, where, IN_A_SCRIPT);
            }
        }
    }

    /** The names behind one installer's command, up to the end of the command. */
    private void packages(String where, String line, String command, String installer, String pinned) {
        Matcher m = Pattern.compile("(?:" + command + ")([^;&|>)]*)").matcher(line);
        while (m.find()) {
            for (String word : m.group(1).strip().split("\\s+")) {
                String name = word.replaceAll("[\"']", "");
                Matcher version = Pattern.compile(pinned).matcher(name);
                if (name.isEmpty() || name.startsWith("-") || name.matches("\\d*") || name.startsWith(".") || name.contains("/dl/")) {
                    continue;
                }
                if (version.matches()) {
                    add(Kind.DOWNLOAD, installer + ": " + version.group(1), version.group(2), null, where, IN_A_SCRIPT);
                } else {
                    loose(where, installer);
                }
            }
        }
    }

    private void loose(String where, String what) {
        loose.computeIfAbsent(where, k -> new TreeSet<>()).add(what);
    }

    /** An image a {@code docker} command, a {@code FROM} line or a table row of the live lane names. */
    private static void images(String line, Map<String, Set<String>> images) {
        if (!line.matches(".*\\bdocker (?:run|pull|create|image)\\b.*|\\s*FROM .*|[\\w.-]+ \\| \\S+ \\| \\d+ \\| .*")) {
            return;
        }
        Matcher m = IMAGE.matcher(line);
        while (m.find()) {
            images.computeIfAbsent(m.group(1), k -> new TreeSet<>()).add(m.group(2));
        }
    }

    // ------------------------------------------------------- the NOTICE files

    private void notices() throws IOException {
        List<Path> files = new ArrayList<>();
        try (Stream<Path> top = Files.list(repo)) {
            for (Path start : top.sorted().toList()) {
                String name = start.getFileName().toString();
                if (Files.isRegularFile(start) && isNotice(start)) {
                    files.add(start);
                } else if (Files.isDirectory(start.resolve("src"))) {
                    try (Stream<Path> tree = Files.walk(start.resolve("src"))) {
                        tree.filter(PinnedThings::isNotice).sorted().forEach(files::add);
                    }
                } else if (name.equals("packaging")) {
                    files.addAll(below(name, "NOTICE", "NOTICE.txt", "NOTICE.md"));
                }
            }
        }
        for (Path file : files) {
            int before = noticed;
            notice(name(file), text(file));
            if (noticed == before) {
                unreadable.add(name(file) + " names no vendored thing in a form this reader knows: a table row that begins "
                        + "with the file, or a line \"Version:\"");
            }
        }
    }

    private int noticed;

    private static boolean isNotice(Path file) {
        return file.getFileName().toString().matches("NOTICE(?:[-.].*)?\\.(?:md|txt)|NOTICE");
    }

    private void notice(String where, String text) {
        Matcher one = Pattern.compile("(?m)^\\s*Version:\\s+v?(\\S+)").matcher(text);
        if (one.find()) {
            Matcher source = Pattern.compile("(?m)^\\s*Source:\\s+https://github\\.com/(\\S+)").matcher(text);
            noticed++;
            merge(Kind.VENDORED, source.find() ? source.group(1) : text.lines().findFirst().orElse("?"), one.group(1), where, A_FILE);
        }
        Matcher tag = Pattern.compile("tag \\*\\*(\\d+\\.\\d+\\.\\d+)\\*\\*").matcher(text);
        String editorsTag = tag.find() ? tag.group(1) : "not recorded";
        boolean table = false;
        for (String line : text.split("\n")) {
            Matcher row = Pattern.compile("\\| ([^|]*?\\.[a-zA-Z]\\w*)(?: \\([^|]*\\))? \\|(.*)\\|\\s*").matcher(line);
            if (row.matches()) {
                table = true;
                noticed++;
                vendored(where, row.group(1).strip(), row.group(2), editorsTag);
            }
        }
        if (!table && one.reset().find()) {
            return;
        }
        if (!table) {
            // running text: "OpenJFX 26.0.2", and not the number of a licence
            Matcher said = Pattern.compile("\\b([A-Z][A-Za-z]+)\\s+(\\d+(?:\\.\\d+)+)\\b").matcher(text);
            while (said.find()) {
                if (!said.group(1).equals("License")) {
                    noticed++;
                    merge(Kind.VENDORED, said.group(1), said.group(2), where, A_FILE);
                }
            }
        }
    }

    private void vendored(String where, String file, String rest, String editorsTag) {
        if (!file.endsWith(".tmLanguage.json")) {
            Matcher version = Pattern.compile("(.+?)-(\\d+(?:\\.\\d+)+).*").matcher(file);
            add(Kind.VENDORED, version.matches() ? version.group(1) : file, version.matches() ? version.group(2) : recorded(rest),
                    file, where, A_FILE);
            return;
        }
        List<String> grammars = Stream.of(file.replace(".tmLanguage.json", " ").split("[/\\s]+")).filter(s -> !s.isBlank()).toList();
        Matcher named = Pattern.compile("(?:VS Code|microsoft/vscode)(?: tag)? \\**(\\d+\\.\\d+\\.\\d+)").matcher(rest);
        String editor = named.find() ? named.group(1) : rest.strip().startsWith("extensions/") ? editorsTag : null;
        for (String grammar : grammars) {
            if (editor != null) {
                add(Kind.GRAMMAR, "VS Code's own", editor, grammar, where, A_FILE);
            } else {
                Matcher from = Pattern.compile("(?<![\\w/.-])([A-Za-z][\\w.-]*/[\\w.-]+)").matcher(rest);
                add(Kind.GRAMMAR, grammar, recorded(rest), from.find() ? from.group(1) : "origin not recorded", where, A_FILE);
            }
        }
    }

    /** The version a NOTICE row records, in the strongest form it has. */
    private static String recorded(String row) {
        Matcher tag = Pattern.compile("tag \\**v?(\\d+(?:\\.\\d+)+)").matcher(row);
        Matcher commit = Pattern.compile("\\b([0-9a-f]{40})\\b").matcher(row);
        Matcher hash = Pattern.compile("\\b([0-9a-f]{64})\\b").matcher(row);
        return tag.find() ? tag.group(1) : commit.find() ? "commit " + commit.group(1).substring(0, 7)
                : hash.find() ? "sha256 " + hash.group(1).substring(0, 8) : "not recorded";
    }

    /** The bill of materials the release writes by hand for what Maven cannot see. */
    private void materials() throws IOException {
        for (Path file : below(".github/workflows", ".yml", ".yaml")) {
            Matcher m = Pattern.compile("\"pkg:\\w+/([\\w./%@-]+)@v?(\\d[\\w.]*)\"").matcher(GateSources.stripHashComments(text(file)));
            while (m.find()) {
                merge(Kind.VENDORED, m.group(1), m.group(2), name(file), IN_A_SCRIPT);
            }
        }
        versionProperties.forEach(p -> add(Kind.BUILD, "`" + p + "`", rootValues.get(p), "no pom takes it", "pom.xml", A_FLOOR));
    }

    // ---------------------------------------------------------------- the rows

    private void add(Kind kind, String name, String version, String detail, String file, String unread) {
        Pin pin = pins.computeIfAbsent(List.of(kind.name(), name, version),
                k -> new Pin(kind, name, version, new TreeSet<>(), new LinkedHashSet<>()));
        if (detail != null) {
            pin.detail().add(detail);
        }
        pin.places().add(new Place(file, unread));
    }

    /** The same thing at the same version, fetched here and named in a NOTICE there, is one row under its first name. */
    private void merge(Kind kind, String name, String version, String file, String unread) {
        for (Pin pin : pins.values()) {
            if ((pin.kind() == Kind.DOWNLOAD || pin.kind() == Kind.VENDORED) && pin.version().equals(version) && last(pin.name()).equals(last(name))) {
                pin.places().add(new Place(file, pin.places().iterator().next().unread()));
                return;
            }
        }
        add(kind, name, version, null, file, unread);
    }

    private static String last(String name) {
        return name.substring(name.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
    }

    private Collection<Path> below(String dir, String... endings) throws IOException {
        Path start = repo.resolve(dir);
        if (!Files.isDirectory(start)) {
            return List.of();
        }
        try (Stream<Path> tree = Files.walk(start)) {
            return tree.filter(Files::isRegularFile).filter(p -> Stream.of(endings).anyMatch(e -> p.getFileName().toString().endsWith(e)))
                    .sorted().toList();
        }
    }

    private String name(Path file) {
        return repo.relativize(file).toString().replace('\\', '/');
    }

    private String text(Path file) throws IOException {
        return Files.readString(file, StandardCharsets.UTF_8).replace("\r\n", "\n");
    }
}
