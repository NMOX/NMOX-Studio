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
        // a key on the element's text, or on one of its attributes
        // (data-i18n-alt, data-i18n-aria-label): both are asked of the catalog
        Matcher m = Pattern.compile("data-i18n(?:-[a-z-]+)?=\"([^\"]+)\"").matcher(html);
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
        assertThat(keyed + heard(html).size())
                .as("keyed elements and keyed attributes on the page, one at least for each key the catalog answers")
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
        for (Heard h : heard(html)) {
            seen.add(h.key());
            if (!h.said().equals(english.optString(h.key()))) {
                differs.add(h.key() + ": the page's " + h.attribute() + " says \"" + h.said()
                        + "\", en.json says \"" + english.optString(h.key()) + "\"");
            }
        }
        assertThat(seen).as("every key the English catalog answers was read off the page")
                .isEqualTo(english.keySet());
        assertThat(differs).as("a sentence the page shows before its script runs, and replaces after").isEmpty();
    }

    /**
     * Stripped of its keyed elements the page still said, in English whatever
     * language was chosen: "Skip to content", the copy button and its two
     * states, the four steps of the loop, three footer links and the tab's
     * title. The lists were held ({@link #gridAndReadOnAreKeyed}); the page
     * was not. So the law is the page's: every run of text in the body sits in
     * a keyed element, and what is left is counted here and is one of five
     * things that are the same in every language. The product's name and
     * GitHub's. A tool's name in the grid. A language button's code. The
     * install commands, which are typed as they are. And a run with no letter
     * in it (the separator dot, the decorative bar), which says nothing.
     */
    @Test
    @DisplayName("no sentence on the page is left without a key: what stays unkeyed is a name, a command or an ornament")
    void thePageHoldsNoUnkeyedWords() throws Exception {
        String html = source("index.html");
        List<String> locales = locales();
        assertThat(html).as("the tab's title is read too").containsPattern("<title data-i18n=\"[^\"]+\">[^<]+</title>");
        String body = html.substring(html.indexOf("<body"), html.indexOf("</body>"));
        assertThat(count(body, " data-i18n=\"")).as("the census read the page").isGreaterThan(40);

        List<String> words = new java.util.ArrayList<>();
        List<String> left = new java.util.ArrayList<>();
        for (String run : KEYED.matcher(body).replaceAll(" ").replaceAll("<[^>]+>", "\u0000").split("\u0000")) {
            String text = run.strip();
            if (text.isEmpty()) {
                continue;
            }
            left.add(text);
            boolean name = NAMES.contains(text) || TOOLS.contains(text);
            boolean language = text.matches("[A-Z]{2}") && locales.contains(text.toLowerCase(java.util.Locale.ROOT));
            boolean command = text.lines().allMatch(line -> line.startsWith("brew "));
            boolean ornament = text.codePoints().noneMatch(Character::isLetterOrDigit);
            if (!name && !language && !command && !ornament) {
                words.add(text);
            }
        }
        assertThat(left).as("the census found the page's names, or it read nothing")
                .contains("NMOX STUDIO", "GitHub", "·").containsAll(TOOLS);
        assertThat(words).as("text a visitor reads that no catalog can replace").isEmpty();
    }

    /** The product's name and the name of the site its source lives on. */
    private static final java.util.Set<String> NAMES = java.util.Set.of("NMOX STUDIO", "GitHub");

    /** The seven tools of the grid, by the name each has in every language's page. */
    private static final java.util.Set<String> TOOLS =
            java.util.Set.of("API", "DB", "Contract", "Infra", "Blocks", "Browser", "Tasks");

    /**
     * The helper set text and nothing else, so every picture's description
     * and every label a screen reader says stayed English: the reader who
     * cannot see the page was the one it did not translate for. An attribute
     * is keyed by its own name ({@code data-i18n-alt}), the helper names the
     * attributes it applies, and the list here is read from the helper, so a
     * key on an attribute it does not apply fails instead of doing nothing.
     * A language button is the one exception: it says its language's own
     * name, in that language, whoever is reading.
     */
    @Test
    @DisplayName("every alt and aria-label on the page carries a key the helper applies, and English is the markup's own text")
    void whatIsHeardIsKeyed() throws Exception {
        String html = source("index.html");
        JSONObject english = new JSONObject(source("locales/en.json"));
        List<String> applied = appliedAttributes();
        assertThat(applied).as("the attributes i18n.js translates").contains("alt", "aria-label");

        List<String> wrong = new java.util.ArrayList<>();
        int pictures = 0;
        Matcher tag = TAG.matcher(html);
        while (tag.find()) {
            java.util.Map<String, String> attrs = attributes(tag.group(2));
            for (String name : applied) {
                String said = attrs.get(name);
                String key = attrs.get("data-i18n-" + name);
                if (said == null && key == null) {
                    continue;
                }
                String where = "<" + tag.group(1) + " " + name + "=\"" + said + "\">";
                if (attrs.containsKey("data-setlocale")) {
                    if (key != null || !attrs.get("data-setlocale").equals(attrs.get("lang"))) {
                        wrong.add(where + " is a language's own name: unkeyed, and marked with its lang");
                    }
                } else if (key == null) {
                    wrong.add(where + " has no data-i18n-" + name);
                } else if (said == null || said.isBlank()) {
                    wrong.add(where + " says nothing before the script runs");
                } else if (!said.equals(english.optString(key))) {
                    wrong.add(where + " is not en.json's " + key + ": \"" + english.optString(key) + "\"");
                } else if (name.equals("alt")) {
                    pictures++;
                }
            }
            for (String attr : attrs.keySet()) {
                if (attr.startsWith("data-i18n-") && !applied.contains(attr.substring("data-i18n-".length()))) {
                    wrong.add("<" + tag.group(1) + " " + attr + "> keys an attribute i18n.js does not apply");
                }
            }
        }
        assertThat(wrong).as("words a screen reader says that no catalog can replace").isEmpty();
        assertThat(pictures).as("every picture on the page has a keyed description")
                .isEqualTo(count(html, "<img ")).isPositive();
    }

    /**
     * The copy button's three states were three English literals in
     * {@code site.js}: "copy", "copied", "select it". They are three keyed
     * spans in the button now, one of them shown, so the helper translates
     * them with everything else and each still says its English when no
     * catalog loaded. The script shows one and writes nothing; held two ways,
     * because either alone can be walked around: every literal in it is an
     * id on the page, an attribute on the page, an event or a loopback host,
     * and the only text it assigns is a state's own, copied into the one
     * polite live region so that the state is heard as well as seen.
     */
    @Test
    @DisplayName("site.js shows a visitor no word of its own: the copy button's states are keyed markup, and the script only reveals one")
    void theScriptWritesNoWordOfItsOwn() throws Exception {
        String html = source("index.html");
        JSONObject english = new JSONObject(source("locales/en.json"));
        String js = source("site.js").replaceAll("(?s)/\\*.*?\\*/", " ");

        String button = inside(html, "id=\"copy-install\"", "</button>");
        assertThat(keysOf(button, english)).as("the copy button's states, each a keyed span").hasSize(3);
        assertThat(unkeyedText(button)).as("text in the copy button that no catalog can replace").isEmpty();
        assertThat(count(button, "<span ") - count(button, " hidden"))
                .as("states the button shows at once before anyone clicks").isEqualTo(1);

        List<String> literals = new java.util.ArrayList<>();
        List<String> words = new java.util.ArrayList<>();
        Matcher quoted = Pattern.compile("'([^'\\n]*)'|\"([^\"\\n]*)\"|`([^`]*)`").matcher(js);
        while (quoted.find()) {
            String literal = quoted.group(1) != null ? quoted.group(1)
                    : quoted.group(2) != null ? quoted.group(2) : quoted.group(3);
            literals.add(literal);
            boolean id = html.contains(" id=\"" + literal + "\"");
            boolean attribute = literal.matches("\\[?[a-z-]+\\]?")
                    && html.contains(" " + literal.replaceAll("[\\[\\]]", "") + "=\"");
            if (!id && !attribute && !EVENTS.contains(literal) && !LOOPBACK.contains(literal)) {
                words.add(literal);
            }
        }
        assertThat(words).as("a literal in site.js that is no id, attribute, event or host: a word it could show").isEmpty();
        Matcher state = Pattern.compile("<span id=\"([^\"]+)\"").matcher(button);
        while (state.find()) {
            assertThat(literals).as("site.js can show the copy button's state %s", state.group(1)).contains(state.group(1));
        }
        assertThat(js).as("site.js assigns text to the page")
                .doesNotContainPattern("\\.(innerText|innerHTML|outerHTML|title|alt|placeholder|ariaLabel|value)\\s*=(?!=)")
                .doesNotContainPattern("\\b(setAttribute|insertAdjacent\\w+|createTextNode|append|prepend|write|alert|confirm|prompt)\\s*\\(");

        // The one text it may set is the live region's, and only to a
        // state's own text: a screen reader says the button's label, never
        // the state inside it, so a click that changed nothing it can hear
        // has told it nothing.
        Matcher live = TAG.matcher(html);
        java.util.Map<String, String> region = java.util.Map.of();
        int regions = 0;
        while (live.find()) {
            java.util.Map<String, String> has = attributes(live.group(2));
            if (has.containsKey("aria-live") || "status".equals(has.get("role"))) {
                region = has;
                regions++;
            }
        }
        assertThat(regions).as("live regions on the page: the copy button's, and no other").isEqualTo(1);
        assertThat(region.get("aria-live")).as("the region waits its turn").isEqualTo("polite");
        assertThat(region.get("role")).as("the region is a status").isEqualTo("status");
        String regionId = region.get("id");
        assertThat(button).as("the region is beside the button, not one of its states").doesNotContain("aria-live");
        assertThat(html).as("the region is empty until a click: it has no word of its own either")
                .containsPattern("<span\\b[^>]*\\bid=\"" + Pattern.quote(regionId) + "\"[^>]*></span>");
        assertThat(source("a11y.css")).as("the region is heard and not seen: its class is the kit's")
                .contains("." + region.get("class") + " {");
        Matcher bound = Pattern.compile("const (\\w+) = document\\.getElementById\\('" + Pattern.quote(regionId) + "'\\)")
                .matcher(js);
        assertThat(bound.find()).as("site.js reaches the live region %s", regionId).isTrue();
        Matcher assigned = Pattern.compile("(\\w+)\\.textContent\\s*=(?!=)([^;]*);").matcher(js);
        int feeds = 0;
        while (assigned.find()) {
            feeds++;
            assertThat(assigned.group(1)).as("the only element site.js sets the text of").isEqualTo(bound.group(1));
            assertThat(assigned.group(2)).as("what site.js says in the live region: a state's own text, or nothing")
                    .contains(".textContent").doesNotContainPattern("['\"`+]");
        }
        assertThat(feeds).as("times site.js feeds the live region").isEqualTo(1);
    }

    /**
     * Seen on the rendered page: the note under the install box says "Two
     * lines", and the box showed one. The line break between the two
     * commands is in the markup, where the copy button reads it, and HTML
     * folds a line break into a space unless the stylesheet keeps it. Under
     * Arabic and Hebrew the box also took the page's direction. A command is
     * typed left to right in every language, so the element says so itself.
     */
    @Test
    @DisplayName("the install commands show as the two lines they are, left to right in every language")
    void theInstallCommandsReadAsTyped() throws Exception {
        String html = source("index.html");
        Matcher code = Pattern.compile("<code id=\"install-line\"([^>]*)>([^<]*)</code>").matcher(html);
        assertThat(code.find()).as("the page has its install box").isTrue();
        assertThat(code.group(2).strip().lines()).as("the commands, one to a line")
                .hasSize(2).allSatisfy(line -> assertThat(line).startsWith("brew "));
        assertThat(code.group(1)).as("a command reads left to right on a right-to-left page")
                .contains(" dir=\"ltr\"");
        assertThat(source("site.css")).as("the stylesheet keeps the line break between the two commands")
                .containsPattern("\\.install code \\{[^}]*\\bwhite-space: pre(-line|-wrap)?;");
    }

    /**
     * Eleven catalogs told a visitor less than the English one: the three
     * long paragraphs had been translated from an older, shorter English,
     * so a German or Chinese reader never met KVASIR, ChatGPT, the JSON
     * drop-in or the live REPL. A length ratio cannot be a law (Chinese is
     * short when it is complete), so the law is what a short translation
     * loses first: every numeral and every name the English value writes
     * in Latin script is in the translation too. The tokens are derived
     * from the English value, not listed, so a new count or a new product
     * name is held the day it is written. A language that says a name in
     * its own words has a ledger entry that names those words, and they are
     * held instead; a count has no such entry, because a count written as a
     * word is the one a numeral gate cannot see ({@link #countsAreTrue}).
     */
    @Test
    @DisplayName("a translation keeps every numeral and every name its English value writes, or the ledger names what it says instead")
    void aTranslationKeepsEveryNumberAndName() throws Exception {
        JSONObject english = new JSONObject(source("locales/en.json"));
        List<String> unclassified = new java.util.ArrayList<>();
        java.util.Map<String, java.util.Set<String>> held = new java.util.TreeMap<>();
        for (String key : english.keySet()) {
            held.put(key, tokens(key, english.getString(key), unclassified));
        }
        assertThat(unclassified).as("a capitalised word inside an English sentence that is neither a name every "
                + "language keeps (KEPT) nor a word of a window, button or title the product translates (TRANSLATED)")
                .isEmpty();
        assertThat(held.values().stream().flatMap(java.util.Set::stream).distinct())
                .as("the kinds of token the English catalog holds a translation to")
                .contains("53", "93", "2x", "2.0", "KVASIR", "ChatGPT", "JSON", "REPL", "README", "macOS", "Claude", "curl");

        List<String> lost = new java.util.ArrayList<>();
        java.util.Set<Instead> used = new java.util.HashSet<>();
        for (String locale : locales()) {
            if (locale.equals("en")) {
                continue;
            }
            JSONObject catalog = new JSONObject(source("locales/" + locale + ".json"));
            for (java.util.Map.Entry<String, java.util.Set<String>> e : held.entrySet()) {
                String said = catalog.getString(e.getKey());
                for (String token : e.getValue()) {
                    if (writes(said, token)) {
                        continue;
                    }
                    Instead instead = INSTEAD.stream()
                            .filter(i -> i.language().equals(locale) && i.token().equals(token)).findFirst().orElse(null);
                    if (instead != null && said.contains(instead.says())) {
                        used.add(instead);
                        continue;
                    }
                    lost.add(locale + " " + e.getKey() + " lost " + token
                            + (instead == null ? "" : " (and does not say " + instead.says() + " instead)"));
                }
            }
        }
        assertThat(lost).as("a numeral or a name the English value writes and the translation does not").isEmpty();
        assertThat(INSTEAD).as("a ledger entry no translation needs any more").allMatch(used::contains);
        assertThat(INSTEAD).as("a count is a numeral in every language: the ledger excuses names only")
                .noneMatch(i -> NUMERAL.matcher(i.token()).find());
        assertThat(INSTEAD.stream().map(i -> i.language() + " " + i.token()))
                .as("two ledger entries for one name in one language").doesNotHaveDuplicates();
    }

    /**
     * What the token law cannot see: a sentence with no numeral and no name
     * in it. The abridged catalogs had neither "A failing test can trigger
     * its own explanation." nor "A green build can gate a ship.", and no
     * token would have said so. A translation may split a sentence and may
     * not lose one, so it ends at least as many as its English value does.
     * (It may still say less inside a sentence; that is read, not gated.)
     */
    @Test
    @DisplayName("a translation ends no fewer sentences than its English value")
    void aTranslationSaysNoFewerSentences() throws Exception {
        JSONObject english = new JSONObject(source("locales/en.json"));
        List<String> shorter = new java.util.ArrayList<>();
        int sentences = 0;
        for (String locale : locales()) {
            JSONObject catalog = new JSONObject(source("locales/" + locale + ".json"));
            for (String key : new java.util.TreeSet<>(english.keySet())) {
                long wanted = SENTENCE_END.matcher(english.getString(key)).results().count();
                long said = SENTENCE_END.matcher(catalog.getString(key)).results().count();
                sentences += locale.equals("en") ? (int) wanted : 0;
                if (said < wanted) {
                    shorter.add(locale + " " + key + " ends " + said + " of " + wanted + ": " + catalog.getString(key));
                }
            }
        }
        assertThat(sentences).as("sentences the English catalog ends: the law has something to hold").isGreaterThan(30);
        assertThat(shorter).as("a translation that ends fewer sentences than its English value").isEmpty();
    }

    /**
     * Where a sentence ends: a full-width mark anywhere, or a full stop,
     * question mark, exclamation mark, danda or Arabic question mark before
     * a space, a closing quote or the end. The dot in 2.0 ends nothing.
     */
    private static final Pattern SENTENCE_END =
            Pattern.compile("[\u3002\uff01\uff1f]|[.!?\u0964\u061f](?=$|\\s|[\u201d\u00bb\"\uff09)])");

    /**
     * The captions were written before the product had its translated
     * names, so the Spanish page showed "El Task Board" above a picture
     * whose alt said "Tablero de tareas", and the German one a board the
     * window itself calls something else. One name per window per language,
     * the one the window shows: the glossary the user guides are held to
     * ({@code TranslatedGuideGateTest.wordsMatchTheApp}) for the studios and
     * the rack, and the window's own bundle for the two the glossary does
     * not carry.
     */
    @Test
    @DisplayName("a caption or an alt that names a window uses the name the window shows in that language")
    void aCaptionCallsAWindowWhatItCallsItself() throws Exception {
        JSONObject glossary = new JSONObject(Files.readString(Path.of("..", "docs", "i18n", "glossary.json")));
        JSONObject english = new JSONObject(source("locales/en.json"));
        // the English names are the windows' own, read where they are declared
        for (String[] window : BUNDLE_NAMED) {
            assertThat(Files.readString(Path.of("..", window[1])))
                    .as("the window is still called %s in English", window[0])
                    .contains("\"" + window[3] + "=" + window[0] + "\"");
        }
        List<String> wrong = new java.util.ArrayList<>();
        java.util.Set<String> named = new java.util.TreeSet<>();
        for (String locale : locales()) {
            JSONObject catalog = new JSONObject(source("locales/" + locale + ".json"));
            java.util.Map<String, String> shown = new java.util.LinkedHashMap<>();
            for (String window : GLOSSARY_NAMED) {
                shown.put(window, locale.equals("en") ? window : glossary.getJSONObject(locale).getString(window));
            }
            for (String[] window : BUNDLE_NAMED) {
                String word = window[0];
                if (!locale.equals("en")) {
                    java.util.Properties bundle = new java.util.Properties();
                    try (java.io.Reader in = Files.newBufferedReader(
                            Path.of("..", window[2], "Bundle_" + locale + ".properties"))) {
                        bundle.load(in);
                    }
                    word = bundle.getProperty(window[3]);
                }
                assertThat(word).as("%s has a name in %s", window[0], locale).isNotBlank();
                shown.put(window[0], word);
            }
            for (String key : new java.util.TreeSet<>(english.keySet())) {
                if (!key.startsWith("site.see.")) {
                    continue;
                }
                for (java.util.Map.Entry<String, String> window : shown.entrySet()) {
                    if (!writes(english.getString(key), window.getKey())) {
                        continue;
                    }
                    named.add(window.getKey());
                    if (!catalog.getString(key).contains(window.getValue())) {
                        wrong.add(locale + " " + key + " does not say " + window.getValue()
                                + ": " + catalog.getString(key));
                    }
                }
            }
        }
        assertThat(named).as("the windows the English captions and alts name")
                .contains("Task Rack", "Task Board", "Contract Studio", "Browser");
        assertThat(wrong).as("a caption or an alt that calls a window something the window does not").isEmpty();
    }

    /**
     * What a crawler and a link preview read is never painted, so no reader
     * of the page checks it: the title is the catalog's, the picture is one
     * the site ships, and the address is the one the README gives. The
     * counts in the two descriptions are held with the body's, in
     * {@link #countsAreTrue}.
     */
    @Test
    @DisplayName("the head's title, picture and address are the page's own")
    void whatACrawlerReadsIsThePage() throws Exception {
        java.util.Map<String, String> meta = meta(source("index.html"));
        JSONObject english = new JSONObject(source("locales/en.json"));
        assertThat(meta.get("og:title")).as("the preview's title is the page's").isEqualTo(english.getString("site.title"));
        String address = meta.get("og:url");
        assertThat(Files.readString(Path.of("..", "README.md"))).as("the address the README gives").contains("<" + address + ">");
        assertThat(meta.get("og:image")).as("the preview's picture is under the site's address").startsWith(address);
        assertThat(SITE.resolve(meta.get("og:image").substring(address.length())))
                .as("the preview's picture ships with the site").isRegularFile();
        assertThat(meta.get("og:description")).as("the preview says what the search result says")
                .isNotBlank().isEqualTo(meta.get("description"));
        assertThat(meta.get("description")).as("the description names the platforms the page names")
                .endsWith(" macOS, Windows and Linux.");
        assertThat(english.getString("site.what")).as("the page names the platforms the description names")
                .endsWith(" macOS, Windows and Linux.");
    }

    /** The head's meta tags by name or property. */
    private static java.util.Map<String, String> meta(String html) {
        java.util.Map<String, String> meta = new java.util.LinkedHashMap<>();
        Matcher tag = TAG.matcher(html);
        while (tag.find()) {
            java.util.Map<String, String> has = attributes(tag.group(2));
            if (tag.group(1).equals("meta") && has.containsKey("content")) {
                meta.put(has.getOrDefault("name", has.get("property")), has.get("content"));
            }
        }
        return meta;
    }

    /** A count or a size as the site writes one: 53, 2x, 2.0. */
    private static final Pattern NUMERAL = Pattern.compile("(?<![A-Za-z0-9.])\\d+(?:\\.\\d+)?x?(?![A-Za-z0-9])");

    /** A run of Latin letters. */
    private static final Pattern LATIN = Pattern.compile("[A-Za-z][A-Za-z\u2019]*");

    /**
     * Names every language writes as English does, wherever they stand:
     * other people's products, the things a visitor types, and this
     * product's own that no bundle translates (the Agent Port, the Kitchen
     * Sink, Meridian). A word with two capitals (KVASIR, ChatGPT, macOS)
     * needs no entry: its shape says it is a name.
     */
    private static final java.util.Set<String> KEPT = java.util.Set.of(
            "Agent", "Angular", "Apache", "Apple", "Claude", "Components", "Gemini", "Go", "Homebrew", "Kitchen", "Linux",
            "Mac", "Meridian", "Port", "Python", "Ruby", "Rust", "Sink", "Windows", "curl", "tap",
            // SmartScreen's two buttons, as an English Windows shows them: a translation says them beside its own words
            "More", "Run");

    /**
     * Capitalised words inside an English sentence that are a word of a
     * window, a button, a menu row or a title the product shows translated
     * (Task Board, Check My Work, Open Source, Edit Style, Watch, Oversight,
     * Standup, the Output window, the Terminal, NMOX Studio Website, A Day
     * at Meridian). The translation says them as the product does, which
     * {@link #aCaptionCallsAWindowWhatItCallsItself} holds for the windows.
     * A word in neither set fails the build until someone decides.
     */
    private static final java.util.Set<String> TRANSLATED = java.util.Set.of(
            "Board", "Browser", "Check", "Day", "Edit", "Interact", "My", "Open", "Output", "Oversight", "Rack", "Source",
            "Standup", "Studio", "Style", "Task", "Terminal", "Watch", "Website", "Work");

    /** One name one language says in its own words: which, what it says instead, and why. */
    private record Instead(String language, String token, String says, String why) {
    }

    private static final List<Instead> INSTEAD = List.of(
            new Instead("ar", "AI", "الذكاء الاصطناعي", "the device is described in words; the FAQ line keeps AI"),
            new Instead("de", "AI", "KI", "German writes the abbreviation KI"),
            new Instead("es", "AI", "IA", "Spanish writes the abbreviation IA"),
            new Instead("fr", "AI", "IA", "French writes the abbreviation IA"),
            new Instead("pt", "AI", "IA", "Portuguese writes the abbreviation IA"),
            new Instead("ru", "AI", "ИИ", "Russian writes the abbreviation ИИ"),
            new Instead("uk", "AI", "ШІ", "Ukrainian writes the abbreviation ШІ"),
            new Instead("ar", "IDE", "بيئة تطوير", "Arabic names the thing; the abbreviation is not read"),
            new Instead("he", "IDE", "סביבת פיתוח", "Hebrew names the thing; the abbreviation is not read"),
            new Instead("ar", "DevTools", "أدوات المطورين", "the panel's own name in the Arabic bundle"),
            new Instead("he", "DevTools", "כלי פיתוח", "the panel's own name in the Hebrew bundle"),
            new Instead("ru", "LED", "светодиод", "Russian has the word"),
            new Instead("uk", "LED", "світлодіод", "Ukrainian has the word"),
            new Instead("ru", "LCD", "ЖК", "Russian writes the abbreviation ЖК"),
            new Instead("uk", "LCD", "РК", "Ukrainian writes the abbreviation РК"),
            new Instead("zh", "LCD", "液晶", "Chinese has the word"),
            new Instead("ru", "Components", "компоненты", "the standard's Russian name, веб-компоненты"),
            new Instead("uk", "Components", "компоненти", "the standard's Ukrainian name, вебкомпоненти"),
            new Instead("pl", "Mac", "Maca", "Polish declines the name"),
            new Instead("pl", "tap", "tapowi", "Polish declines the word"),
            new Instead("de", "tap", "Tap", "German capitalises a noun"));

    /** The windows the glossary names in every language. */
    private static final List<String> GLOSSARY_NAMED = List.of("Task Rack", "Contract Studio", "DB Studio", "API Studio");

    /**
     * The windows the glossary does not carry: the English name, the file
     * that declares it, the folder of its bundles, and its key.
     */
    private static final String[][] BUNDLE_NAMED = {
        {"Task Board", "ui/src/main/java/org/nmox/studio/ui/tasks/TasksTopComponent.java",
            "ui/src/main/resources/org/nmox/studio/ui/tasks", "CTL_TasksTopComponent"},
        {"Browser", "ui/src/main/java/org/nmox/studio/ui/browser/WebBrowserTopComponent.java",
            "ui/src/main/resources/org/nmox/studio/ui/browser", "CTL_WebBrowserTopComponent"},
    };

    /**
     * The numerals and names of one English value. A word a translation
     * must keep is one with two capitals, or one of {@link #KEPT}; a
     * capitalised word that does not open a sentence must be classified.
     */
    private static java.util.Set<String> tokens(String key, String value, List<String> unclassified) {
        java.util.Set<String> tokens = new java.util.LinkedHashSet<>();
        Matcher numeral = NUMERAL.matcher(value);
        while (numeral.find()) {
            tokens.add(numeral.group());
        }
        Matcher word = LATIN.matcher(value);
        while (word.find()) {
            String w = word.group();
            long capitals = w.chars().filter(Character::isUpperCase).count();
            if (capitals >= 2) {
                tokens.add(w.replaceFirst("(?<=[A-Z])s$", ""));
            } else if (KEPT.contains(w)) {
                tokens.add(w);
            } else if (capitals == 1 && Character.isUpperCase(w.charAt(0)) && !TRANSLATED.contains(w)) {
                String before = value.substring(0, word.start()).strip();
                if (!before.isEmpty() && ".\u2014:;?!".indexOf(before.charAt(before.length() - 1)) < 0) {
                    unclassified.add(key + ": " + w);
                }
            }
        }
        return tokens;
    }

    /** Whether a value writes a token as a word of its own (LEDs writes LED; MISLED does not). */
    private static boolean writes(String value, String token) {
        return Pattern.compile("(?<![A-Za-z0-9])" + Pattern.quote(token) + "s?(?![A-Za-z0-9])").matcher(value).find();
    }

    /** The DOM events site.js listens for. */
    private static final java.util.Set<String> EVENTS = java.util.Set.of("click");

    /** The hosts on which the page is being served by the app itself. */
    private static final java.util.Set<String> LOOPBACK = java.util.Set.of("127.0.0.1", "localhost", "[::1]", "::1");

    /** An opening tag: its name, its attributes. */
    private static final Pattern TAG = Pattern.compile("<(\\w+)\\b([^>]*)>");

    /** One attribute that a person reads or hears, with the key that translates it. */
    private record Heard(String attribute, String said, String key) {
    }

    /** Every keyed attribute on the page, with what it says before the script runs. */
    private static List<Heard> heard(String html) {
        List<Heard> heard = new java.util.ArrayList<>();
        Matcher tag = TAG.matcher(html);
        while (tag.find()) {
            java.util.Map<String, String> attrs = attributes(tag.group(2));
            for (java.util.Map.Entry<String, String> e : attrs.entrySet()) {
                if (e.getKey().startsWith("data-i18n-")) {
                    String name = e.getKey().substring("data-i18n-".length());
                    heard.add(new Heard(name, attrs.getOrDefault(name, ""), e.getValue()));
                }
            }
        }
        return heard;
    }

    /** A tag's attributes by name; one with no value (hidden) maps to the empty string. */
    private static java.util.Map<String, String> attributes(String inTag) {
        java.util.Map<String, String> attrs = new java.util.LinkedHashMap<>();
        Matcher a = Pattern.compile("([\\w-]+)(?:=\"([^\"]*)\")?").matcher(inTag);
        while (a.find()) {
            attrs.put(a.group(1), a.group(2) == null ? "" : a.group(2));
        }
        return attrs;
    }

    /** The attributes i18n.js translates, read from the helper's own list. */
    private static List<String> appliedAttributes() throws java.io.IOException {
        Matcher list = Pattern.compile("attributes: \\[([^\\]]*)\\]").matcher(source("i18n.js"));
        assertThat(list.find()).as("i18n.js names the attributes it translates").isTrue();
        List<String> names = new java.util.ArrayList<>();
        Matcher name = Pattern.compile("'([a-z-]+)'").matcher(list.group(1));
        while (name.find()) {
            names.add(name.group(1));
        }
        return names;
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
        // What a crawler reads is painted nowhere, so nobody reading the
        // page would see it go stale: the two descriptions state the counts
        // and are held to them, and state no other number.
        java.util.Map<String, String> meta = meta(html);
        for (String name : new String[] {"description", "og:description"}) {
            org.assertj.core.api.Assertions.assertThat(meta.get(name)).as("the head's " + name)
                    .contains(" " + devices + " devices ").contains(" " + spaces + " learning spaces.");
            org.assertj.core.api.Assertions.assertThat(NUMERAL.matcher(meta.get(name)).results().map(r -> r.group()))
                    .as("the numbers in the head's " + name)
                    .containsExactlyInAnyOrder(Long.toString(devices), Long.toString(spaces));
        }
        // Three more counts were English words ("Seven tools", "Six engines",
        // "Eleven chains") and translated words, where no numeral gate could
        // see them. Each is a numeral now, and each is held to the thing it
        // counts: the grid's own cells, the engines DB Studio connects to,
        // the chains the Contract Kit scaffolds.
        long cells = count(inside(html, "class=\"studio-grid\"", "</section>"), " role=\"listitem\"");
        java.util.Map<String, Long> counted = new java.util.LinkedHashMap<>();
        counted.put("site.studios.h", cells);
        counted.put("site.studios.db", (long) org.nmox.studio.dbstudio.model.DbEngine.values().length);
        counted.put("site.studios.contract",
                (long) org.nmox.studio.rack.projectstudio.ContractKit.Chain.values().length);
        org.assertj.core.api.Assertions.assertThat(cells).as("cells in the tools grid").isGreaterThan(1);
        String[] nouns = {" tools,", " engines,", " chains,"};
        int noun = 0;
        for (java.util.Map.Entry<String, Long> c : counted.entrySet()) {
            org.assertj.core.api.Assertions.assertThat(new JSONObject(source("locales/en.json")).getString(c.getKey()))
                    .as("en " + c.getKey()).startsWith(c.getValue() + nouns[noun++]);
            for (String locale : locales()) {
                String said = new JSONObject(source("locales/" + locale + ".json")).getString(c.getKey());
                org.assertj.core.api.Assertions.assertThat(NUMERAL.matcher(said).results().map(r -> r.group()))
                        .as(locale + " " + c.getKey() + " states its count, and no other number: " + said)
                        .containsExactly(Long.toString(c.getValue()));
            }
        }
        // UiCountLiteralGateTest lets the page, and only the page, write
        // "N learning spaces" because every one it writes is held here
        java.util.regex.Matcher claimed = java.util.regex.Pattern
                .compile("(\\d+) (?:[a-z][a-z-]* ){0,2}learning spaces").matcher(html);
        int claims = 0;
        while (claimed.find()) {
            claims++;
            org.assertj.core.api.Assertions.assertThat(Long.parseLong(claimed.group(1)))
                    .as("the page's \"" + claimed.group() + "\"").isEqualTo(spaces);
        }
        org.assertj.core.api.Assertions.assertThat(claims).as("times the page states the space count in words")
                .isEqualTo(2);
    }
}
