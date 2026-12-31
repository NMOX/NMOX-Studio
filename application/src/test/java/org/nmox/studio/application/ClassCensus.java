package org.nmox.studio.application;

import java.io.IOException;
import java.lang.classfile.Attributes;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.CodeElement;
import java.lang.classfile.MethodModel;
import java.lang.classfile.constantpool.ClassEntry;
import java.lang.classfile.constantpool.PoolEntry;
import java.lang.classfile.constantpool.StringEntry;
import java.lang.classfile.instruction.ConstantInstruction;
import java.lang.classfile.instruction.InvokeDynamicInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDesc;
import java.lang.constant.DirectMethodHandleDesc;
import java.lang.reflect.AccessFlag;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * What the product's COMPILED classes call (3.17.0): every method a class
 * invokes, every method it hands on as a reference, every class it names
 * as a literal and every string it carries, read from each module's
 * {@code target/classes} with the JDK's class-file API.
 *
 * <p>The spawn ledgers counted their sites with regular expressions over
 * source, and source was out-spelled twice: a census that looked for
 * {@code ProcessSupport.runBounded(} did not see a static import and a
 * bare {@code runBounded(}, one that looked for
 * {@code Runtime.getRuntime().exec(} did not see the same call on a local
 * variable, and {@code this::execDecided} was not a call at all. A
 * compiled class has one spelling for each of those.
 *
 * <p>What it cannot see: a name assembled at run time and handed to
 * reflection (a name written whole is a string constant, and is seen), a
 * process started by a library the product calls, and native code.
 */
final class ClassCensus {

    /** A method, or with the name {@code class} a class literal: {@code owner} is an internal name, with slashes. */
    record Ref(String owner, String name) {

        String simpleOwner() {
            return owner.substring(owner.lastIndexOf('/') + 1);
        }
    }

    /**
     * One reference from one method body.
     *
     * @param source the class the source file is named after, in full ({@link #sourceClass})
     * @param hidden the method is private or the compiler's own (a lambda's body): not a door of its class
     * @param how {@code invoke}, {@code handle} (a method reference or a lambda) or {@code literal}
     */
    record Site(String module, String source, String type, String method, boolean hidden, Ref ref, String how) {

        String from() {
            return type + "." + method;
        }
    }

    /** A method a class declares, with its descriptor. */
    record Declared(String module, String source, String type, String method, String descriptor, boolean hidden) {
    }

    private final List<Site> sites = new ArrayList<>();
    private final List<Declared> declared = new ArrayList<>();
    private final Map<String, List<String>> strings = new TreeMap<>();
    private final Map<String, String> superOf = new HashMap<>();
    private final Map<String, List<String>> interfacesOf = new HashMap<>();
    private final Map<String, String> moduleOf = new HashMap<>();
    private final Map<String, String> sourceOf = new HashMap<>();
    private final Map<String, Set<String>> fieldsOf = new TreeMap<>();

    /** Reads {@code <root>/<module>/target/classes} for each module that has Java of its own. */
    static ClassCensus ofModules(Path root, List<String> modules) throws IOException {
        ClassCensus census = new ClassCensus();
        for (String module : modules) {
            if (!Files.isDirectory(root.resolve(module).resolve("src").resolve("main").resolve("java"))) {
                continue; // branding and the application module ship no Java of their own
            }
            Path classes = root.resolve(module).resolve("target").resolve("classes");
            if (!Files.isDirectory(classes)) {
                throw new IOException(classes + " is missing: this census reads compiled classes. "
                        + "Build from the root (mvn -o clean verify), not this module alone");
            }
            census.read(module, classes);
        }
        return census;
    }

    /** Reads every class file beneath {@code classes} as {@code module}'s. */
    ClassCensus read(String module, Path classes) throws IOException {
        try (Stream<Path> files = Files.walk(classes)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".class")).toList()) {
                scan(module, Files.readAllBytes(file));
            }
        }
        return this;
    }

    /** Reads one compiled class as {@code module}'s. */
    void scan(String module, byte[] bytes) {
        ClassModel model = ClassFile.of().parse(bytes);
        String type = model.thisClass().asInternalName();
        String source = sourceClass(type, model.findAttribute(Attributes.sourceFile())
                .map(attribute -> attribute.sourceFile().stringValue()).orElse(null));
        moduleOf.put(type, module);
        sourceOf.put(type, source);
        model.fields().forEach(field -> {
            String descriptor = field.fieldType().stringValue();
            if (descriptor.startsWith("L")) {
                fieldsOf.computeIfAbsent(source, k -> new TreeSet<>())
                        .add(descriptor.substring(1, descriptor.length() - 1));
            }
        });
        model.superclass().ifPresent(parent -> superOf.put(type, parent.asInternalName()));
        interfacesOf.put(type, model.interfaces().stream().map(ClassEntry::asInternalName).toList());
        for (PoolEntry entry : model.constantPool()) {
            if (entry instanceof StringEntry string) {
                strings.computeIfAbsent(source, k -> new ArrayList<>()).add(string.stringValue());
            }
        }
        for (MethodModel method : model.methods()) {
            String name = method.methodName().stringValue();
            boolean hidden = method.flags().has(AccessFlag.PRIVATE) || method.flags().has(AccessFlag.SYNTHETIC);
            declared.add(new Declared(module, source, type, name, method.methodType().stringValue(), hidden));
            method.code().ifPresent(code -> {
                for (CodeElement element : code) {
                    Ref ref = null;
                    String how = null;
                    if (element instanceof InvokeInstruction invoke) {
                        ref = new Ref(invoke.owner().asInternalName(), invoke.name().stringValue());
                        how = "invoke";
                    } else if (element instanceof InvokeDynamicInstruction dynamic) {
                        for (ConstantDesc argument : dynamic.bootstrapArgs()) {
                            if (argument instanceof DirectMethodHandleDesc handle) {
                                sites.add(new Site(module, source, type, name, hidden,
                                        new Ref(internal(handle.owner()), handle.methodName()), "handle"));
                            }
                        }
                    } else if (element instanceof ConstantInstruction constant) {
                        if (constant.constantValue() instanceof ClassDesc literal) {
                            ref = new Ref(internal(literal), "class");
                            how = "literal";
                        } else if (constant.constantValue() instanceof DirectMethodHandleDesc handle) {
                            ref = new Ref(internal(handle.owner()), handle.methodName());
                            how = "handle";
                        }
                    }
                    if (ref != null) {
                        sites.add(new Site(module, source, type, name, hidden, ref, how));
                    }
                }
            });
        }
    }

    /**
     * The class a source file is named after, in full: the package and the
     * file's name. A file's name alone is not an identity: the product has
     * two files called {@code Numbers.java}, and a row argued for one would
     * have covered the other.
     */
    static String sourceClass(String type, String file) {
        String pkg = type.substring(0, type.lastIndexOf('/') + 1).replace('/', '.');
        String name = file == null ? type.substring(type.lastIndexOf('/') + 1) : file;
        return pkg + (name.endsWith(".java") ? name.substring(0, name.length() - ".java".length()) : name);
    }

    private static String internal(ClassDesc type) {
        String descriptor = type.descriptorString();
        return descriptor.startsWith("L") ? descriptor.substring(1, descriptor.length() - 1) : descriptor;
    }

    List<Site> sites() {
        return sites;
    }

    List<Declared> declared() {
        return declared;
    }

    /** Which module compiled {@code type}, or null for a class that is not the product's. */
    String moduleOf(String type) {
        return moduleOf.get(type);
    }

    /** The full name of the class {@code type}'s source file is named after, or null for a class that is not the product's. */
    String sourceOf(String type) {
        return sourceOf.get(type);
    }

    /** The full name of the class a source file is named after → the classes its fields are declared as, in internal form. */
    Map<String, Set<String>> fieldsOf() {
        return fieldsOf;
    }

    /** What {@code type} extends, in internal form, or null. */
    String superOf(String type) {
        return superOf.get(type);
    }

    /** Every class read, in internal form. */
    Set<String> types() {
        return new TreeSet<>(moduleOf.keySet());
    }

    /** The full name of the class a source file is named after → how many sites match, a call and a reference alike. */
    Map<String, Integer> count(Predicate<Site> match) {
        Map<String, Integer> found = new TreeMap<>();
        for (Site site : sites) {
            if (match.test(site)) {
                found.merge(site.source(), 1, Integer::sum);
            }
        }
        return found;
    }

    /** Every string constant of the source file named after {@code source}. */
    Set<String> stringsOf(String source) {
        return new TreeSet<>(strings.getOrDefault(source, List.of()));
    }

    /** The full name of the class a source file is named after → how many of its string constants match. */
    Map<String, Integer> countStrings(Predicate<String> match) {
        Map<String, Integer> found = new TreeMap<>();
        strings.forEach((source, values) -> {
            int n = (int) values.stream().filter(match).count();
            if (n > 0) {
                found.put(source, n);
            }
        });
        return found;
    }

    /**
     * The methods of {@code module} that reach a site matching {@code base}
     * through calls and references inside the module, as
     * {@code internal/Type.method}: the transitive closure. A call through
     * a supertype or an interface counts as a call of every implementation
     * the module holds, which errs towards naming too many.
     */
    Set<String> closure(String module, Predicate<Site> base) {
        Set<String> reaching = new TreeSet<>();
        for (Site site : sites) {
            if (site.module().equals(module) && base.test(site)) {
                reaching.add(site.from());
            }
        }
        boolean grew = true;
        while (grew) {
            grew = false;
            for (Site site : sites) {
                if (site.module().equals(module) && !reaching.contains(site.from()) && reaches(site.ref(), reaching)) {
                    reaching.add(site.from());
                    grew = true;
                }
            }
        }
        return reaching;
    }

    /** Whether {@code ref} can land in one of {@code methods}: the same name, on that type, a subtype or a supertype. */
    boolean reaches(Ref ref, Set<String> methods) {
        if (!moduleOf.containsKey(ref.owner())) {
            return false;
        }
        for (String method : methods) {
            int dot = method.lastIndexOf('.');
            String type = method.substring(0, dot);
            if (method.substring(dot + 1).equals(ref.name())
                    && (type.equals(ref.owner()) || inherits(type, ref.owner()) || inherits(ref.owner(), type))) {
                return true;
            }
        }
        return false;
    }

    private boolean inherits(String type, String from) {
        Deque<String> queue = new ArrayDeque<>(List.of(type));
        Set<String> seen = new HashSet<>();
        while (!queue.isEmpty()) {
            String next = queue.pop();
            if (!seen.add(next)) {
                continue;
            }
            if (next.equals(from) && !next.equals(type)) {
                return true;
            }
            if (superOf.get(next) != null) {
                queue.add(superOf.get(next));
            }
            queue.addAll(interfacesOf.getOrDefault(next, List.of()));
        }
        return false;
    }
}
