package org.nmox.studio.application;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONObject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The bundled website's SOURCE truth (v2.40.0): its kit files ARE the
 * kits' own output byte-for-byte ("checked by its own kits" as a
 * build law, not a slogan), and its i18n catalogs carry exactly the
 * keys the markup asks for — the I18nKitTest same-keys law, applied
 * to our own site. The did-it-actually-ship half reads the assembled
 * cluster and lives in {@link PackagedSiteGateTest} at
 * integration-test phase, after package.
 */
class SiteShipsTest {

    private static final Path SITE =
            Path.of("../ui/src/main/release/website");

    @Test
    @DisplayName("a11y.css and i18n.js ARE the kits' own output, byte-for-byte")
    void kitParity() throws Exception {
        assertThat(Files.readString(SITE.resolve("a11y.css")))
                .isEqualTo(org.nmox.studio.rack.projectstudio.A11yKit.stylesheet());
        assertThat(Files.readString(SITE.resolve("i18n.js")))
                .isEqualTo(org.nmox.studio.rack.projectstudio.I18nKit.helper());
    }

    @Test
    @DisplayName("the markup's data-i18n keys equal both catalogs' key sets")
    void i18nKeysAgree() throws Exception {
        String html = Files.readString(SITE.resolve("index.html"));
        Matcher m = Pattern.compile("data-i18n=\"([^\"]+)\"").matcher(html);
        java.util.Set<String> markup = new java.util.TreeSet<>();
        while (m.find()) {
            markup.add(m.group(1));
        }
        // v2.105.0: the population is the DIRECTORY, not a hand-kept pair.
        // The site spoke two languages while the IDE spoke thirteen, and a
        // gate naming en and es could never have said so.
        assertThat(markup).isNotEmpty();
        java.util.List<String> locales = locales();
        assertThat(locales).as("the site's catalogs").hasSizeGreaterThanOrEqualTo(13).contains("en");
        for (String locale : locales) {
            JSONObject cat = new JSONObject(Files.readString(SITE.resolve("locales/" + locale + ".json")));
            assertThat(cat.keySet()).as("%s must answer exactly the markup's keys", locale)
                    .isEqualTo(markup);
            for (String key : cat.keySet()) {
                assertThat(cat.getString(key)).as("%s.%s is blank", locale, key).isNotBlank();
                assertThat(cat.getString(key))
                        .as("%s.%s uses a bare ASCII apostrophe — the v2.98.0 rule", locale, key)
                        .doesNotContain("'");
            }
        }
        // every catalog on disk is reachable from the page, and every button
        // it offers has a catalog behind it — a picker that names a missing
        // locale warns to the console and silently stays where it was
        String footer = Files.readString(SITE.resolve("index.html"));
        for (String locale : locales) {
            assertThat(footer).as("no button for %s — the catalog is unreachable", locale)
                    .contains("data-setlocale=\"" + locale + "\"");
        }
        java.util.regex.Matcher b = java.util.regex.Pattern
                .compile("data-setlocale=\"([a-z]{2})\"").matcher(footer);
        while (b.find()) {
            assertThat(locales).as("the picker offers %s with no catalog behind it", b.group(1))
                    .contains(b.group(1));
        }
        // and the page carries the a11y kit's structural bits
        assertThat(html).contains("skip-link").contains("lang=\"en\"").contains("id=\"main\"");
    }

    /** An element that carries a key, and holds text only: its tag, its key, its text. */
    private static final Pattern KEYED =
            Pattern.compile("<(\\w+)\\b[^>]*\\bdata-i18n=\"([^\"]+)\"[^>]*>([^<]*)</\\1>");

    /**
     * The seven tools and the nine "Read on" links stayed English while the
     * rest of the page spoke fifteen languages: {@link #i18nKeysAgree} holds
     * the keys the markup HAS against the catalogs, and a sentence with no key
     * at all is in neither set, so the law passed over the two lists a visitor
     * reads last.
     * This one starts from the text instead: inside the grid and the list,
     * whatever a visitor can read sits in an element with a key, a tool's
     * name aside (API, DB, Contract… are names, the same in every language).
     * The English catalog says what the markup says, so the page reads the
     * same before the script runs and after.
     */
    @Test
    @DisplayName("every sentence in the studio grid and every Read on link carries a key, and English is the markup's own text")
    void gridAndReadOnAreKeyed() throws Exception {
        String html = source("index.html");
        JSONObject english = new JSONObject(source("locales/en.json"));

        String grid = inside(html, "class=\"studio-grid\"", "</section>");
        List<String> names = new java.util.ArrayList<>();
        Matcher h3 = Pattern.compile("<h3>([^<]*)</h3>").matcher(grid);
        while (h3.find()) {
            names.add(h3.group(1));
        }
        assertThat(names).as("the grid's tools, by name").isNotEmpty()
                .allSatisfy(name -> assertThat(name)
                        .as("a heading left without a key is a name, one Latin word, the same in every language")
                        .matches("[A-Z][A-Za-z]+"));
        List<String> gridKeys = keysOf(grid, english);
        assertThat(gridKeys).as("one keyed sentence for each tool in the grid")
                .hasSize(count(grid, "role=\"listitem\"")).hasSameSizeAs(names)
                .allSatisfy(key -> assertThat(key).startsWith("site.studios."));
        assertThat(unkeyedText(grid.replaceAll("<h3>[^<]*</h3>", "")))
                .as("text in the studio grid that no catalog can replace").isEmpty();

        String list = inside(html, "class=\"readon-list\"", "</ul>");
        List<String> listKeys = keysOf(list, english);
        assertThat(listKeys).as("one keyed link for each row of Read on").isNotEmpty()
                .hasSize(count(list, "<li>"))
                .allSatisfy(key -> assertThat(key).startsWith("site.readon."));
        assertThat(unkeyedText(list)).as("text in the Read on list that no catalog can replace").isEmpty();
    }

    /**
     * {@code applyTranslations} sets {@code textContent}, which replaces
     * everything inside the element: a key on a {@code <li>} would erase the
     * link inside it, and a key on a paragraph would erase its
     * {@code <strong>}. So a key sits on the element that holds the words and
     * nothing else; on a link that is the {@code <a>}, whose {@code href} is an
     * attribute and stays.
     */
    @Test
    @DisplayName("a key sits on an element that holds only text, so applying a catalog erases no link and no markup")
    void aKeyedElementHoldsOnlyText() throws Exception {
        String html = source("index.html");
        JSONObject english = new JSONObject(source("locales/en.json"));
        Matcher open = Pattern.compile("<(\\w+)\\b[^>]*\\bdata-i18n=\"([^\"]+)\"[^>]*>").matcher(html);
        List<String> erased = new java.util.ArrayList<>();
        int keyed = 0;
        while (open.find()) {
            keyed++;
            int next = Math.max(open.end(), html.indexOf('<', open.end()));
            if (!html.startsWith("</" + open.group(1) + ">", next)) {
                erased.add(open.group(2) + " is on a <" + open.group(1) + "> that holds "
                        + html.substring(next, Math.min(html.length(), next + 40)));
            }
        }
        assertThat(keyed).as("keyed elements on the page, one at least for each key the catalog answers")
                .isGreaterThanOrEqualTo(english.length());
        assertThat(erased).as("a keyed element whose children the catalog's text would replace").isEmpty();
        assertThat(html).as("a Read on link keeps its address beside its key")
                .containsPattern("<a href=\"https://[^\"]+\" data-i18n=\"site\\.readon\\.[a-z]+\">");
    }

    /**
     * The page said "One line." under a two-line install command, in the
     * markup only: all fifteen catalogs said "Two lines: one trusts the tap,
     * one installs". The script paints the catalog's text over the markup, so
     * a visitor with a browser never saw the stale sentence, and a search
     * engine, a link preview and a reader without scripts saw nothing else
     * (measured in 3.15.0: 2 of the page's 48 keyed elements disagreed).
     * So the English catalog and the markup are one text, for every key on
     * the page, not only for the lists the last change touched.
     */
    @Test
    @DisplayName("what the page says before its script runs is what the English catalog says, for every key")
    void theMarkupIsTheEnglishCatalog() throws Exception {
        String html = source("index.html");
        JSONObject english = new JSONObject(source("locales/en.json"));
        List<String> differs = new java.util.ArrayList<>();
        java.util.Set<String> seen = new java.util.TreeSet<>();
        Matcher m = KEYED.matcher(html);
        while (m.find()) {
            seen.add(m.group(2));
            String shown = m.group(3).strip().replaceAll("\\s+", " ");
            String answered = english.optString(m.group(2)).strip().replaceAll("\\s+", " ");
            if (!shown.equals(answered)) {
                differs.add(m.group(2) + ": the page says \"" + shown + "\", en.json says \"" + answered + "\"");
            }
        }
        assertThat(seen).as("every key the English catalog answers was read off the page")
                .isEqualTo(english.keySet());
        assertThat(differs).as("a sentence the page shows before its script runs, and replaces after").isEmpty();
    }

    /** A site file as text, line ends normalised: the Windows lane checks the tree out with CRLF. */
    private static String source(String file) throws java.io.IOException {
        return Files.readString(SITE.resolve(file)).replace("\r\n", "\n");
    }

    /** What lies inside the element whose opening tag carries {@code marker}, up to {@code close}. */
    private static String inside(String html, String marker, String close) {
        int at = html.indexOf(marker);
        assertThat(at).as("the page has an element with %s", marker).isGreaterThanOrEqualTo(0);
        int from = html.indexOf('>', at) + 1;
        int to = html.indexOf(close, from);
        assertThat(to).as("%s closes", marker).isGreaterThan(from);
        return html.substring(from, to);
    }

    /** The keys of a block's keyed elements, each held to the English catalog's value on the way. */
    private static List<String> keysOf(String block, JSONObject english) {
        List<String> keys = new java.util.ArrayList<>();
        Matcher m = KEYED.matcher(block);
        while (m.find()) {
            keys.add(m.group(2));
            assertThat(english.optString(m.group(2)))
                    .as("en.json's %s is the text the markup shows before the script runs", m.group(2))
                    .isEqualTo(m.group(3).strip().replaceAll("\\s+", " "));
        }
        assertThat(keys).as("a key used twice in one list").doesNotHaveDuplicates();
        return keys;
    }

    /** The text a block still shows once its keyed elements are taken out: nothing, when all of it is keyed. */
    private static String unkeyedText(String block) {
        return KEYED.matcher(block).replaceAll("").replaceAll("<[^>]+>", " ").strip();
    }

    private static int count(String text, String part) {
        int n = 0;
        for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + part.length())) {
            n++;
        }
        return n;
    }

    /** Every catalog the site ships, by language tag, from the directory. */
    private static java.util.List<String> locales() throws Exception {
        try (java.util.stream.Stream<java.nio.file.Path> s =
                java.nio.file.Files.list(SITE.resolve("locales"))) {
            return s.map(p -> p.getFileName().toString())
                    .filter(n -> n.matches("[a-z]{2}\\.json"))
                    .map(n -> n.substring(0, 2)).sorted().toList();
        }
    }

    /**
     * The website's counts are bound to the same ground truth the docs
     * are (v2.91.0): "Ninety-two ways in" sat a space stale for thirty
     * releases because a word is invisible to a numeral gate — so the
     * site says its counts in numerals, in both catalogs, and this reads
     * them against the learning catalog and the generated device
     * reference exactly the way DocsCountGateTest does.
     */
    @org.junit.jupiter.api.Test
    @org.junit.jupiter.api.DisplayName("the site's device and space counts equal the catalogs, in every language")
    void countsAreTrue() throws Exception {
        String catalog = java.nio.file.Files.readString(java.nio.file.Path.of("..", "rack", "src", "main", "resources",
                "org", "nmox", "studio", "rack", "projectstudio", "learn-catalog.json"));
        long spaces = java.util.regex.Pattern.compile("\"slug\"\\s*:").matcher(catalog).results().count();
        long devices = java.nio.file.Files.readAllLines(java.nio.file.Path.of("..", "docs", "devices.md")).stream()
                .filter(l -> l.startsWith("### ")).count();
        // the word after the numeral is different in every language, so the
        // numeral itself is what every catalog is held to — a stale 92 fails
        // here exactly as it did when only two languages were checked
        for (String locale : locales()) {
            String text = java.nio.file.Files.readString(SITE.resolve("locales/" + locale + ".json"));
            org.assertj.core.api.Assertions.assertThat(text)
                    .as(locale + " names the device count").containsPattern("\\b" + devices + "\\b");
            org.assertj.core.api.Assertions.assertThat(text)
                    .as(locale + " names the space count").containsPattern("\\b" + spaces + "\\b");
        }
        // English and Spanish keep the stronger, word-anchored form they had
        for (String[] pair : new String[][] {{"en", "devices"}, {"es", "dispositivos"}}) {
            String text = java.nio.file.Files.readString(SITE.resolve("locales/" + pair[0] + ".json"));
            java.util.regex.Matcher d = java.util.regex.Pattern
                    .compile("(\\d+) " + pair[1]).matcher(text);
            org.assertj.core.api.Assertions.assertThat(d.find()).as(pair[0] + " names a device count").isTrue();
            org.assertj.core.api.Assertions.assertThat(Long.parseLong(d.group(1)))
                    .as(pair[0] + " device count").isEqualTo(devices);
        }
        String html = java.nio.file.Files.readString(SITE.resolve("index.html"));
        org.assertj.core.api.Assertions.assertThat(html).contains(devices + " devices").contains(spaces + " ways in");
    }
}
