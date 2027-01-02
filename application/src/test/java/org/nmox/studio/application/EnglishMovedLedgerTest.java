package org.nmox.studio.application;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * An English sentence that changes leaves fourteen translations saying the
 * old one, and the parity gate sees nothing: the key is there, and so is
 * every placeholder (3.24.34).
 *
 * <p>{@code english.txt} holds a short sum of each English sentence as the
 * translations were made from it. Where the English is another now, the
 * sentence has to be named in {@code docs/i18n/behind.txt}, with the sum of
 * what it says today; the failure prints that line, so a contributor pastes
 * it and needs no translator. The sentences are those of the bundles and of the
 * website; what stands in the code or in a page is not seen. Whoever brings a language up to date writes its
 * code behind the line. When all fourteen stand there, or the meaning never
 * changed, the maintainer takes the line away and runs this test with
 * {@code -Dnmox.docs.write=true}, which takes the English of today as read.
 */
class EnglishMovedLedgerTest {

    private static final Path SUMS = Path.of("src/test/resources/org/nmox/studio/application/english.txt");
    private static final Path BEHIND = Path.of("../docs/i18n/behind.txt");
    private static final Set<String> LANGUAGES = Set.of("ar", "de", "es", "fr", "he", "hi", "id", "pl", "pt", "ru", "tl", "uk", "vi", "zh");

    @Test
    @DisplayName("an English sentence that changed is named in behind.txt until its translations have followed")
    void everyChangeIsWrittenDown() throws Exception {
        Set<String> lost = new TreeSet<>();
        Map<String, String> now = english(lost);
        assertThat(now).as("the English sentences of the assembled app").hasSizeGreaterThan(4_000);
        if (!lost.isEmpty()) {
            // a second build without clean leaves the sentences of @Messages out, and the list must never be written from that
            throw new AssertionError("These are translated and the built app has no English for them. Build it with"
                    + " `./build.sh` and run this again; if they are gone on purpose, take their translations out.\n"
                    + String.join("\n", lost));
        }
        Map<String, String> behind = rows(BEHIND);
        if (Boolean.getBoolean("nmox.docs.write")) {
            write(now, behind);
        }
        List<String> wrong = problems(rows(SUMS), now, behind);
        if (!wrong.isEmpty()) {
            throw new AssertionError("""
                    A line that begins with a package goes into docs/i18n/behind.txt as it is; what is over comes out of there,
                    and where the sentence only has another name now, its line goes on under the new one.
                    For what is new or gone, and for a sentence whose translations changed with it, run this test with -Dnmox.docs.write=true
                    """ + String.join("\n", wrong));
        }
    }

    @Test
    @DisplayName("a changed sentence, one that changed again, a new one and a row that is over are told apart")
    void toldApart() {
        Map<String, String> read = Map.of("p/A", "1", "p/B", "2", "p/C", "3");
        assertThat(problems(read, Map.of("p/A", "1", "p/B", "2", "p/C", "3"), Map.of())).isEmpty();
        assertThat(problems(read, Map.of("p/A", "9", "p/B", "2", "p/C", "3"), Map.of())).containsExactly("p/A 9");
        assertThat(problems(read, Map.of("p/A", "9", "p/B", "2", "p/C", "3"), Map.of("p/A", "9 de fr"))).isEmpty();
        assertThat(problems(read, Map.of("p/A", "8", "p/B", "2", "p/C", "3"), Map.of("p/A", "9 de fr"))).containsExactly("p/A 8");
        assertThat(problems(read, Map.of("p/A", "1", "p/B", "2", "p/C", "3"), Map.of("p/A", "9"))).containsExactly("over: p/A");
        assertThat(problems(read, Map.of("p/A", "9", "p/B", "2", "p/C", "3"), Map.of("p/A", "9 de klingon", "gallery/some-rack", "")))
                .as("a rack's row is CommunityRacksSpeakTest's").containsExactly("no language of ours: p/A klingon");
        assertThat(problems(read, Map.of("p/A", "1", "p/B", "2"), Map.of("p/C", "9"))).containsExactly("gone: p/C", "over: p/C");
        assertThat(problems(read, Map.of("p/A", "1", "p/B", "2", "p/C", "3", "p/D", "4"), Map.of()))
                .as("one that nobody wrote down could change unseen").containsExactly("new: p/D");
    }

    /** A line to paste for each sentence that moved unsaid, each that came or went, and each row that is no longer needed. */
    static List<String> problems(Map<String, String> read, Map<String, String> now, Map<String, String> behind) {
        List<String> wrong = new ArrayList<>();
        new TreeMap<>(now).forEach((key, sum) -> {
            String before = read.get(key);
            if (before == null) {
                wrong.add("new: " + key);
            } else if (!before.equals(sum) && !sum.equals(behind.getOrDefault(key, "").split(" ")[0])) {
                wrong.add(key + " " + sum);
            }
        });
        new TreeMap<>(read).forEach((key, sum) -> {
            if (!now.containsKey(key)) {
                wrong.add("gone: " + key);
            }
        });
        new TreeMap<>(behind).forEach((key, row) -> {
            if (key.startsWith("gallery/")) {
                return;
            }
            String[] done = row.split(" ");
            for (int i = 1; i < done.length; i++) {
                if (!LANGUAGES.contains(done[i])) {
                    wrong.add("no language of ours: " + key + " " + done[i]);
                }
            }
            if (!now.containsKey(key) || now.get(key).equals(read.get(key))) {
                wrong.add("over: " + key);
            }
        });
        return wrong;
    }

    /** The English of today as read, except for what behind.txt still names. */
    private static void write(Map<String, String> now, Map<String, String> behind) throws IOException {
        Map<String, String> read = new TreeMap<>(now);
        Map<String, String> before = Files.exists(SUMS) ? rows(SUMS) : Map.of();
        behind.keySet().stream().filter(before::containsKey).forEach(key -> read.put(key, before.get(key)));
        read.forEach((key, sum) -> {
            if (before.containsKey(key) && !before.get(key).equals(sum)) {
                System.out.println("taken as translated: " + key);
            }
        });
        StringBuilder text = new StringBuilder("# A sum of each English sentence as its translations were made from it.\n"
                + "# Written by EnglishMovedLedgerTest; never by hand.\n");
        String shown = "";
        for (Map.Entry<String, String> e : read.entrySet()) {
            int at = e.getKey().lastIndexOf('/');
            if (!shown.equals(e.getKey().substring(0, at))) {
                shown = e.getKey().substring(0, at);
                text.append(shown).append("/\n");
            }
            text.append(' ').append(e.getKey().substring(at + 1)).append(' ').append(e.getValue()).append('\n');
        }
        Files.writeString(SUMS, text);
    }

    /** Key to what stands behind it; a line with one space in front belongs to the package above it. */
    private static Map<String, String> rows(Path file) throws IOException {
        Map<String, String> rows = new TreeMap<>();
        String in = "";
        for (String line : Files.readAllLines(file)) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            if (line.endsWith("/")) {
                in = line;
                continue;
            }
            String[] of = line.strip().split(" ", 2);
            rows.put(line.startsWith(" ") ? in + of[0] : of[0], of.length > 1 ? of[1].strip() : "");
        }
        return rows;
    }

    /**
     * Package and key to the sum of the English, for every package that is
     * translated, and the website's. What German has and English has not goes
     * to {@code lost}.
     */
    private static Map<String, String> english(Set<String> lost) throws Exception {
        Map<String, String> found = new TreeMap<>();
        Set<String> inTheCode = SeamKeyPrefixes.all();
        Path modules = Path.of("target/nmoxstudio/nmoxstudio/modules");
        assertThat(modules).as("the assembled app, made by package").isDirectory();
        try (Stream<Path> jars = Files.list(modules)) {
            for (Path jar : jars.filter(j -> j.getFileName().toString().endsWith(".jar")).sorted().toList()) {
                try (ZipFile zip = new ZipFile(jar.toFile())) {
                    for (ZipEntry e : zip.stream().filter(e -> e.getName().endsWith("/Bundle.properties")).toList()) {
                        String folder = e.getName().substring(0, e.getName().length() - "Bundle.properties".length());
                        if (zip.getEntry(folder + "Bundle_de.properties") == null) {
                            continue;
                        }
                        Properties words = words(zip, e);
                        for (String key : words(zip, zip.getEntry(folder + "Bundle_de.properties")).stringPropertyNames()) {
                            if (!words.containsKey(key) && inTheCode.stream().noneMatch(key::startsWith)) {
                                lost.add(folder + key);
                            }
                        }
                        for (String key : words.stringPropertyNames()) {
                            found.put(folder + key.replace(' ', '_'), sum(words.getProperty(key)));
                        }
                    }
                }
            }
        }
        org.json.JSONObject site = new org.json.JSONObject(Files.readString(Path.of("../ui/src/main/release/website/locales/en.json")));
        for (String key : site.keySet()) {
            found.put("website/" + key, sum(site.getString(key)));
        }
        return found;
    }

    private static Properties words(ZipFile zip, ZipEntry bundle) throws IOException {
        Properties words = new Properties();
        try (InputStream in = zip.getInputStream(bundle)) {
            words.load(in);
        }
        return words;
    }

    private static String sum(String words) throws Exception {
        byte[] all = MessageDigest.getInstance("SHA-256").digest(words.getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(all).substring(0, 8);
    }
}
