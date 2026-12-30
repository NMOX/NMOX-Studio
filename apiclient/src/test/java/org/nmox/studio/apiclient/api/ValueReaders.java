package org.nmox.studio.apiclient.api;

import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.spi.ToolProvider;
import java.util.stream.Stream;

/**
 * Reads compiled classes for who can hold a secret's value: the scan
 * under {@link SecretNeverLeaksCensusTest}'s second population. The
 * bytecode is read with {@code javap} (the JDK's own disassembler, through
 * {@code ToolProvider}), not with a pattern over source: a source has
 * spellings, and the first census counted spellings.
 *
 * <p>Three findings for a tree of class files:
 * <ul>
 * <li>{@link Scan#rows}: {@code caller -> accessor}, with the number of
 *     call sites. The caller is its class from the module's root, its name
 *     and its DESCRIPTOR, so an overload is its own row and two classes of
 *     one simple name in two packages are two rows (a review planted {@code
 *     ui/SecretVariables.resolve} behind the listed {@code
 *     api/SecretVariables.resolve}; the first key was {@code
 *     SecretVariables.resolve}). A lambda's body counts for the method it
 *     was written in, found by following that method's {@code
 *     invokedynamic} to the bootstrap entry that names the lambda, so it is
 *     the right overload; and a method reference ({@code Resolved::vars})
 *     counts as a call site where it is written.</li>
 * <li>{@link Scan#reflection}: every reflective lookup of a member
 *     ({@code Class.getMethod}, {@code getDeclaredField}, a {@code
 *     MethodHandles.Lookup.find…}, {@code Class.forName}, …). A lookup
 *     names its target in a string the scan above cannot follow.</li>
 * <li>{@link Scan#keyring}: every class that mentions the platform
 *     keyring or {@code core}'s {@code SecretStore}, as a type or as a
 *     string that spells its package.</li>
 * </ul>
 */
final class ValueReaders {

    /** What a tree of classes holds. */
    record Scan(Map<String, Integer> rows, Set<String> reflection, Set<String> keyring) {

        /** Everything found, one line each: what a probe prints, and what a planted class adds. */
        Set<String> lines() {
            Set<String> out = new TreeSet<>();
            rows.forEach((row, sites) -> out.add(row + " x" + sites));
            reflection.forEach(r -> out.add("reflection: " + r));
            keyring.forEach(k -> out.add("keyring: " + k));
            return out;
        }
    }

    private static final String MODULE = "org/nmox/studio/apiclient/";

    private static final Pattern INSTRUCTION = Pattern.compile(
            "^\\s*\\d+: (invoke\\w+|getfield|getstatic)\\s+#\\d+(?:,\\s*\\d+)?\\s+// (Method|InterfaceMethod|Field) (\\S+?):(\\S+)$");
    private static final Pattern DYNAMIC = Pattern.compile(
            "^\\s*\\d+: invokedynamic\\s+#\\d+,\\s*\\d+\\s+// InvokeDynamic #(\\d+):.*$");
    private static final Pattern BOOTSTRAP = Pattern.compile("^  (\\d+): #\\d+ REF_\\w+ \\S+$");
    private static final Pattern BOOTSTRAP_ARGUMENT = Pattern.compile("^      #\\d+ REF_(\\w+) (\\S+?):(\\S+)$");
    /** A method handle in the constant pool: what a method reference compiles to. */
    private static final Pattern HANDLE = Pattern.compile(
            "^\\s*#\\d+ = MethodHandle\\s+\\d+:#\\d+\\s+// REF_(\\w+) (\\S+?):(\\S+)$");
    private static final Pattern STRING = Pattern.compile("^\\s*#\\d+ = (?:String|Utf8)\\s+(?:#\\d+\\s+// )?(.*)$");
    private static final Pattern CLASS = Pattern.compile("^\\s*#\\d+ = Class\\s+#\\d+\\s+// (\\S+)$");
    private static final Pattern LAMBDA = Pattern.compile("^lambda\\$.+\\$\\d+$");

    /** Looking a member up by its name: {@code owner.method}, or {@code owner.prefix*}. */
    private static final List<String> LOOKUPS = List.of(
            "java/lang/Class.forName",
            "java/lang/Class.getMethod", "java/lang/Class.getMethods",
            "java/lang/Class.getDeclaredMethod", "java/lang/Class.getDeclaredMethods",
            "java/lang/Class.getField", "java/lang/Class.getFields",
            "java/lang/Class.getDeclaredField", "java/lang/Class.getDeclaredFields",
            "java/lang/Class.getRecordComponents",
            "java/lang/ClassLoader.loadClass",
            "java/lang/invoke/MethodHandles.*",
            "java/lang/invoke/MethodHandles$Lookup.*",
            "java/lang/reflect/Method.invoke",
            "java/lang/reflect/Field.get",
            "java/lang/reflect/RecordComponent.getAccessor");

    private static final List<String> KEYRING = List.of(
            "org/netbeans/api/keyring", "org/netbeans/spi/keyring",
            "org.netbeans.api.keyring", "org.netbeans.spi.keyring",
            // the product's own door to it, which any class here could open for itself
            "org/nmox/studio/core/secrets", "org.nmox.studio.core.secrets");

    private ValueReaders() {
    }

    /** One method's code, as far as this scan reads it. */
    private static final class Body {
        /** {@code owner.member} of each field read and method call, in order. */
        final List<String[]> references = new ArrayList<>();
        /** The bootstrap entries its {@code invokedynamic}s name. */
        final List<Integer> dynamics = new ArrayList<>();
    }

    private static String relative(String internalName) {
        return internalName.startsWith(MODULE) ? internalName.substring(MODULE.length()) : internalName;
    }

    private static boolean lookup(String reference) {
        for (String entry : LOOKUPS) {
            if (entry.endsWith(".*") ? reference.startsWith(entry.substring(0, entry.length() - 1))
                    : reference.equals(entry)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Scans every class file of the module under {@code root}, a classes
     * directory.
     *
     * @param accessors {@code owner.member} in internal names: what counts
     *        as reading a value. A class's reads of its OWN fields are not
     *        rows (a record's accessor, equals and hashCode all read them);
     *        its calls to its own accessor methods are
     */
    static Scan scan(Path root, Set<String> accessors) throws IOException {
        Map<String, Integer> rows = new TreeMap<>();
        Set<String> reflection = new TreeSet<>();
        Set<String> keyring = new TreeSet<>();
        List<Path> classFiles;
        try (Stream<Path> walk = Files.walk(root.resolve(MODULE))) {
            classFiles = walk.filter(p -> p.toString().endsWith(".class")).sorted().toList();
        }
        if (classFiles.size() <= 50) {
            throw new AssertionError("compiled classes under " + root.toAbsolutePath() + ": only " + classFiles.size());
        }
        for (Path file : classFiles) {
            // root is a classes directory: a class's name is its path from there
            String owner = root.relativize(file).toString().replace(File.separatorChar, '/').replace(".class", "");
            scanClass(owner, disassembled(file).split("\\R"), accessors, rows, reflection, keyring);
        }
        return new Scan(rows, reflection, keyring);
    }

    /**
     * What javap says of a class file, by the file's bytes. A planted class is
     * scanned in the middle of the whole module, and the module's own classes
     * read the same each time.
     */
    private static final Map<ByteBuffer, String> SAID = new ConcurrentHashMap<>();

    private static String disassembled(Path file) throws IOException {
        ByteBuffer bytes = ByteBuffer.wrap(Files.readAllBytes(file));
        String said = SAID.get(bytes);
        if (said == null) {
            ToolProvider javap = ToolProvider.findFirst("javap").orElseThrow(
                    () -> new AssertionError("no javap: this census needs a JDK, not a JRE"));
            StringWriter out = new StringWriter();
            StringWriter err = new StringWriter();
            if (javap.run(new PrintWriter(out), new PrintWriter(err), "-p", "-c", "-v", file.toString()) != 0) {
                throw new AssertionError("javap " + file + ": " + err);
            }
            said = out.toString();
            SAID.put(bytes, said);
        }
        return said;
    }

    private static void scanClass(String owner, String[] lines, Set<String> accessors,
            Map<String, Integer> rows, Set<String> reflection, Set<String> keyring) {
        Map<String, Body> methods = new LinkedHashMap<>();
        Map<Integer, List<String[]>> bootstraps = new TreeMap<>();
        List<String[]> poolHandles = new ArrayList<>();
        Body body = null;
        String method = null;
        int bootstrap = -1;
        boolean inBootstraps = false;
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            if (line.equals("BootstrapMethods:")) {
                inBootstraps = true;
                body = null;
                continue;
            }
            if (inBootstraps) {
                Matcher entry = BOOTSTRAP.matcher(line);
                Matcher argument = BOOTSTRAP_ARGUMENT.matcher(line);
                if (entry.matches()) {
                    bootstrap = Integer.parseInt(entry.group(1));
                    bootstraps.put(bootstrap, new ArrayList<>());
                } else if (argument.matches() && bootstrap >= 0) {
                    bootstraps.get(bootstrap).add(new String[]{argument.group(1),
                        qualified(owner, argument.group(2)), argument.group(3)});
                } else if (!line.startsWith(" ")) {
                    inBootstraps = false; // InnerClasses:, SourceFile:, …
                }
                continue;
            }
            // the constant pool: a mention of the keyring, and method handles
            for (String spelling : KEYRING) {
                Matcher text = STRING.matcher(line);
                Matcher type = CLASS.matcher(line);
                if ((text.matches() && text.group(1).contains(spelling))
                        || (type.matches() && type.group(1).contains(spelling))) {
                    keyring.add(relative(owner));
                }
            }
            Matcher handle = HANDLE.matcher(line);
            if (handle.matches()) {
                poolHandles.add(new String[]{handle.group(1), qualified(owner, handle.group(2)), handle.group(3)});
                continue;
            }
            // a method: "  <modifiers> name(args);" followed by its descriptor
            if (line.startsWith("  ") && !line.startsWith("   ") && i + 1 < lines.length
                    && lines[i + 1].startsWith("    descriptor: (")) {
                int paren = line.indexOf('(');
                String name;
                if (paren < 0) {
                    name = "<clinit>";
                } else {
                    String head = line.substring(0, paren).trim();
                    name = head.substring(head.lastIndexOf(' ') + 1);
                    name = name.contains(".") ? "<init>" : name;
                }
                method = name + lines[i + 1].substring("    descriptor: ".length()).trim();
                body = new Body();
                methods.put(method, body);
                continue;
            }
            if (body == null) {
                continue;
            }
            Matcher instruction = INSTRUCTION.matcher(line);
            Matcher dynamic = DYNAMIC.matcher(line);
            if (instruction.matches()) {
                String reference = qualified(owner, instruction.group(3));
                body.references.add(new String[]{instruction.group(2), reference});
                if (lookup(reference)) {
                    reflection.add(relative(owner) + "." + method + " -> " + reference);
                }
            } else if (dynamic.matches()) {
                body.dynamics.add(Integer.parseInt(dynamic.group(1)));
            }
        }
        // each method that was WRITTEN, with the lambdas written inside it
        Set<String> attributed = new HashSet<>();
        Set<String> seenHandles = new HashSet<>();
        for (Map.Entry<String, Body> m : methods.entrySet()) {
            if (LAMBDA.matcher(nameOf(m.getKey())).matches()) {
                continue;
            }
            Map<String, Integer> sites = new TreeMap<>();
            collect(owner, m.getKey(), methods, bootstraps, accessors, sites, attributed, seenHandles);
            sites.forEach((accessor, count) -> rows.merge(
                    relative(owner) + "." + m.getKey() + " -> " + relative(accessor), count, Integer::sum));
        }
        // the floor: a lambda body no method's invokedynamic led to is still somebody's code
        for (Map.Entry<String, Body> m : methods.entrySet()) {
            if (!attributed.contains(m.getKey())) {
                Map<String, Integer> sites = new TreeMap<>();
                collect(owner, m.getKey(), methods, bootstraps, accessors, sites, attributed, seenHandles);
                sites.forEach((accessor, count) -> rows.merge(
                        relative(owner) + "." + m.getKey() + " (reached from nowhere) -> " + relative(accessor),
                        count, Integer::sum));
            }
        }
        // and a handle to an accessor that no bootstrap entry uses: a constant loaded some other way
        for (String[] handle : poolHandles) {
            if (reads(owner, handle[0].startsWith("get"), handle[1], accessors)
                    && !seenHandles.contains(handle[1] + ":" + handle[2])) {
                rows.merge(relative(owner) + ".(method handle constant) -> " + relative(handle[1]), 1, Integer::sum);
            }
        }
    }

    private static String nameOf(String methodKey) {
        return methodKey.substring(0, methodKey.indexOf('('));
    }

    private static String qualified(String owner, String reference) {
        // javap leaves the owner off a member of the class it is printing; a quoted "<init>" has no dot either
        return reference.contains(".") ? reference : owner + "." + reference;
    }

    private static boolean reads(String owner, boolean field, String reference, Set<String> accessors) {
        String target = reference.substring(0, reference.lastIndexOf('.'));
        return accessors.contains(reference) && !(field && target.equals(owner));
    }

    private static void collect(String owner, String method, Map<String, Body> methods,
            Map<Integer, List<String[]>> bootstraps, Set<String> accessors, Map<String, Integer> sites,
            Set<String> attributed, Set<String> seenHandles) {
        if (!attributed.add(method)) {
            return;
        }
        Body body = methods.get(method);
        for (String[] reference : body.references) {
            if (reads(owner, reference[0].equals("Field"), reference[1], accessors)) {
                sites.merge(reference[1], 1, Integer::sum);
            }
        }
        for (int index : body.dynamics) {
            for (String[] handle : bootstraps.getOrDefault(index, List.of())) {
                seenHandles.add(handle[1] + ":" + handle[2]);
                String target = handle[1].substring(0, handle[1].lastIndexOf('.'));
                String name = handle[1].substring(handle[1].lastIndexOf('.') + 1);
                String inner = name + handle[2];
                if (target.equals(owner) && LAMBDA.matcher(name).matches() && methods.containsKey(inner)) {
                    // the lambda's body: counted for the method it was written in
                    collect(owner, inner, methods, bootstraps, accessors, sites, attributed, seenHandles);
                } else if (reads(owner, handle[0].startsWith("get"), handle[1], accessors)) {
                    // Resolved::vars: a call site where it is written
                    sites.merge(handle[1], 1, Integer::sum);
                }
            }
        }
    }
}
