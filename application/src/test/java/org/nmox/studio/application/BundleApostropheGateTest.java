package org.nmox.studio.application;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * An apostrophe means two different things in a bundle, and which one
 * depends on whether the value is formatted.
 *
 * <p>The status line said "No import map found in this project''s entry
 * page", with both apostrophes, and a tooltip said "Click for every lines
 * author", with none. The first value takes no argument, so nothing ever
 * read {@code ''} as one apostrophe; the second takes three, so
 * {@code MessageFormat} read its single {@code '} as the start of a quoted
 * run and dropped it.
 *
 * <p>The rule is the platform's own, read from its bytecode and not from
 * folklore. {@code NbBundleProcessor} counts a value's parameters with
 * {@code while (value.contains("{" + i)) i++}, on the value in the
 * {@code @Messages} annotation. With none, the accessor it generates calls
 * {@code NbBundle.getMessage(Class, String)}, which is
 * {@code ResourceBundle.getString} and nothing else. With one or more it
 * calls the form that ends in {@code MessageFormat.format}. The accessor is
 * generated once, from English, so a translation is formatted exactly when
 * its English value is, whatever the translation itself contains.
 *
 * <p>Read from the assembled cluster, like its neighbours: what ships is
 * the generated {@code Bundle.properties} beside every translation of it.
 */
class BundleApostropheGateTest {

    private static final Path MODULES = Path.of("target", "nmoxstudio", "nmoxstudio", "modules");
    private static final Pattern BUNDLE = Pattern.compile("^(.*)/Bundle(?:_([a-z]{2}))?\\.properties$");

    /** One shipped value, and whether the platform formats it. */
    private record Value(String lang, String where, String key, String text, boolean formatted) {
        String name() {
            return lang + " " + where + " " + key + " = " + text;
        }
    }

    /** The processor's own test for "this value has a parameter". */
    static boolean takesArguments(String english) {
        return english.contains("{0");
    }

    @Test
    @DisplayName("a value shown as written holds no doubled apostrophe")
    void aValueShownAsWrittenHoldsNoDoubledApostrophe() throws IOException {
        List<String> wrong = new ArrayList<>();
        for (Value v : values()) {
            if (!v.formatted() && v.text().contains("''")) {
                wrong.add(v.name());
            }
        }
        assertThat(wrong).as("'' in a value no MessageFormat reads: the reader sees both").isEmpty();
    }

    @Test
    @DisplayName("a formatted value's single apostrophes quote braces, and nothing else")
    void aFormattedValueQuotesOnlyBraces() throws IOException {
        List<String> wrong = new ArrayList<>();
        for (Value v : values()) {
            if (!v.formatted()) {
                continue;
            }
            String why = misquoted(v.text());
            if (why == null) {
                try {
                    new MessageFormat(v.text());
                } catch (IllegalArgumentException e) {
                    why = "MessageFormat refuses it: " + e.getMessage();
                }
            }
            if (why != null) {
                wrong.add(v.name() + "   (" + why + ")");
            }
        }
        assertThat(wrong).as("a single ' in a formatted value that is not quoting a brace: MessageFormat "
                + "drops it, and everything up to the next one stops being formatted (write '' or \u2019)").isEmpty();
    }

    /**
     * The values a class reads by hand are formatted when the call passes
     * arguments, not when the value has a placeholder. The two halves above
     * stand on those being the same thing, so it is held: every call with a
     * literal key, to {@code NbBundle.getMessage} or to a local method that
     * forwards to it, passes arguments exactly when the English value takes
     * them.
     */
    @Test
    @DisplayName("a hand-written lookup passes arguments exactly when its value takes them")
    void aLookupPassesArgumentsExactlyWhenTheValueTakesThem() throws IOException {
        Map<String, Properties> english = new TreeMap<>();
        for (Path jar : jars()) {
            try (ZipFile zip = new ZipFile(jar.toFile())) {
                for (ZipEntry e : zip.stream().toList()) {
                    Matcher m = BUNDLE.matcher(e.getName());
                    if (m.matches() && m.group(2) == null) {
                        english.put(m.group(1), load(zip, e));
                    }
                }
            }
        }
        Pattern direct = Pattern.compile("NbBundle\\s*\\.\\s*getMessage\\s*\\(\\s*[\\w.]+\\.class\\s*,\\s*\"([^\"]+)\"\\s*([,)])");
        Pattern forwarder = Pattern.compile(
                "static String (\\w+)\\(String key(?:, Object\\.\\.\\. args)?\\) \\{\\s*return [^;]*NbBundle\\.getMessage\\(");
        List<String> wrong = new ArrayList<>();
        int calls = 0;
        for (Path file : mainSources()) {
            String source = Files.readString(file).replace("\r\n", "\n").replaceAll("(?s)/\\*.*?\\*/", " ");
            String unix = file.toString().replace('\\', '/');
            String pkg = unix.substring(unix.indexOf("src/main/java/") + "src/main/java/".length(), unix.lastIndexOf('/'));
            List<Pattern> lookups = new ArrayList<>(List.of(direct));
            Matcher f = forwarder.matcher(source);
            while (f.find()) {
                lookups.add(Pattern.compile("(?<![\\w.])" + f.group(1) + "\\(\\s*\"([^\"]+)\"\\s*([,)])"));
            }
            for (Pattern lookup : lookups) {
                Matcher call = lookup.matcher(source);
                while (call.find()) {
                    String key = call.group(1);
                    String value = english.containsKey(pkg) ? english.get(pkg).getProperty(key) : null;
                    if (value == null) {
                        // the class named is in another package: the key is still one bundle's
                        List<String> homes = english.entrySet().stream()
                                .filter(b -> b.getValue().containsKey(key)).map(Map.Entry::getKey).toList();
                        assertThat(homes).as("the bundle %s reads %s from", file.getFileName(), key).hasSize(1);
                        value = english.get(homes.get(0)).getProperty(key);
                    }
                    calls++;
                    boolean passes = call.group(2).equals(",");
                    if (passes != takesArguments(value)) {
                        wrong.add(file.getFileName() + " " + key + (passes ? " passes arguments to " : " passes none to ")
                                + value);
                    }
                }
            }
        }
        assertThat(calls).as("hand-written lookups read (a census that finds none proves nothing)").isGreaterThan(150);
        assertThat(wrong).as("a lookup whose arguments and whose value disagree: its apostrophes are read "
                + "the other way from how the gate above reads them").isEmpty();
    }

    /**
     * Why a formatted value's quoting is wrong, or null. {@code ''} is one
     * apostrophe; a single {@code '} opens a run MessageFormat copies as it
     * stands, which is only ever wanted around a brace.
     */
    static String misquoted(String pattern) {
        StringBuilder run = null;
        for (int i = 0; i < pattern.length(); i++) {
            char c = pattern.charAt(i);
            if (c == '\'') {
                if (i + 1 < pattern.length() && pattern.charAt(i + 1) == '\'') {
                    i++;
                    continue;
                }
                if (run == null) {
                    run = new StringBuilder();
                } else {
                    if (!run.toString().matches("[{}]+")) {
                        return "quotes \"" + run + "\"";
                    }
                    run = null;
                }
            } else if (run != null) {
                run.append(c);
            }
        }
        return run == null ? null : "a quote opened and never closed, before \"" + run + "\"";
    }

    private static List<Value> values() throws IOException {
        List<Value> out = new ArrayList<>();
        int formatted = 0;
        for (Path jar : jars()) {
            try (ZipFile zip = new ZipFile(jar.toFile())) {
                Map<String, Properties> english = new TreeMap<>();
                List<ZipEntry> bundles = new ArrayList<>();
                for (ZipEntry e : zip.stream().toList()) {
                    Matcher m = BUNDLE.matcher(e.getName());
                    if (m.matches()) {
                        bundles.add(e);
                        if (m.group(2) == null) {
                            english.put(m.group(1), load(zip, e));
                        }
                    }
                }
                for (ZipEntry e : bundles) {
                    Matcher m = BUNDLE.matcher(e.getName());
                    assertThat(m.matches()).isTrue();
                    Properties base = english.get(m.group(1));
                    Properties p = m.group(2) == null ? base : load(zip, e);
                    String where = jar.getFileName() + "!" + e.getName();
                    for (String key : p.stringPropertyNames()) {
                        String text = p.getProperty(key);
                        // a translation is formatted when its English is: the accessor is English's
                        String decides = base == null ? text : base.getProperty(key, text);
                        boolean takes = takesArguments(decides);
                        formatted += takes ? 1 : 0;
                        out.add(new Value(m.group(2) == null ? "en" : m.group(2), where, key, text, takes));
                    }
                }
            }
        }
        assertThat(formatted).as("formatted values read from the assembled cluster").isGreaterThan(10_000);
        assertThat(out.size() - formatted).as("unformatted values read from the assembled cluster").isGreaterThan(30_000);
        return out;
    }

    private static Properties load(ZipFile zip, ZipEntry e) throws IOException {
        Properties p = new Properties();
        try (InputStream in = zip.getInputStream(e)) {
            p.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
        return p;
    }

    private static List<Path> jars() throws IOException {
        try (Stream<Path> s = Files.list(MODULES)) {
            return s.filter(p -> p.getFileName().toString().startsWith("org-nmox-NMOX-Studio")
                    && p.getFileName().toString().endsWith(".jar")).sorted().toList();
        }
    }

    /** Every main source file of every module beside this one. */
    private static List<Path> mainSources() throws IOException {
        List<Path> files = new ArrayList<>();
        try (Stream<Path> modules = Files.list(Path.of(".."))) {
            for (Path module : modules.sorted().toList()) {
                Path main = module.resolve(Path.of("src", "main", "java"));
                if (Files.isDirectory(main)) {
                    try (Stream<Path> walk = Files.walk(main)) {
                        walk.filter(f -> f.toString().endsWith(".java")).sorted().forEach(files::add);
                    }
                }
            }
        }
        return files;
    }
}
