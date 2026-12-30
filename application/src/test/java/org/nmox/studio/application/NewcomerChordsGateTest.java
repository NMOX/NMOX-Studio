package org.nmox.studio.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.application.VsCodeKeymapResolutionTest.Os;
import org.nmox.studio.core.util.Chords;

/**
 * A chord in a page a newcomer reads fires, on the system it is written for,
 * the action {@code newcomer-chords.txt} says. The quickstart told Windows and
 * Linux in fifteen languages that Ctrl+F6 tests the project (3.1.0 to 3.24.8);
 * it is Alt+F6 there, and Ctrl+F6 tests one file: {@code O} in a layer is
 * Control on macOS and Alt elsewhere. {@code DocsMenuDoorsTest} walks the same
 * pages' menu paths and read no chord.
 *
 * <p>The keymap is the assembled cluster's, replayed by {@link
 * VsCodeKeymapResolutionTest}. The pages are the quickstart, "Coming from VS
 * Code" and the user guide's first three sections. English is checked against
 * the table; a translation has to name the same chords as English, and its
 * pairs, "⌃F6 (Alt+F6 …)", are checked in its own words.
 */
class NewcomerChordsGateTest {

    private static final String QUICKSTART = "quickstart";
    private static final String FROM_VSCODE = "coming-from-vscode";
    private static final String GUIDE = "user-guide";
    private static final List<String> PAGES = List.of(QUICKSTART, FROM_VSCODE, GUIDE);
    private static final String VSCODE_SECTION = "The VS Code keymap profile";

    private static final String KEY = "(?:F\\d{1,2}|Space|Tab|Esc|Enter|[A-Z0-9](?![A-Za-z])|\\\\?[`\\\\]|[./;\\[\\]]|-(?![\\p{L}])|[↑↓←→↩])";
    private static final Pattern MAC = Pattern.compile(
            "⌘; C\\b|(?:⌘K )?[⌃⌥⇧⌘]+" + KEY + "|(?<![⌃⌥⇧])⌘,|(?<![A-Za-z\\d+⌃⌥⇧⌘])F\\d{1,2}\\b");
    private static final Pattern PC = Pattern.compile(
            "Ctrl\\+[;K] (?:Ctrl\\+(?:Alt\\+|Shift\\+)*)?[A-Z]\\b|(?:(?:Ctrl|Alt|Shift)\\+)+(?:,|" + KEY + ")");
    /** "⌃F6 (Alt+F6 on Windows and Linux)", or "⌃F6 (on Windows and Linux Alt+F6)": the two are one action. */
    private static final Pattern PAIR = Pattern.compile("(" + MAC.pattern() + ")\\*{0,2}[ \\u00a0]?[(（][^()（）⌃⌥⇧⌘+]{0,40}?(" + PC.pattern() + ")");

    private static final VsCodeKeymapResolutionTest KEYMAP = new VsCodeKeymapResolutionTest();

    @BeforeAll
    static void theAssembledKeymap() throws Exception {
        KEYMAP.load();
    }

    /** One line of the table: in these profiles, each of these chords fires the action. */
    private record Row(int line, List<String> profiles, Set<String> mac, Set<String> pc, Set<Os> pcOn, String action) {
    }

    private static List<Row> rows() throws IOException {
        List<Row> out = new ArrayList<>();
        int n = 0;
        for (String line : Files.readAllLines(Path.of("src/test/resources/org/nmox/studio/application/newcomer-chords.txt"),
                StandardCharsets.UTF_8)) {
            n++;
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            String[] c = line.split(" \\| ", -1);
            assertThat(c).as("newcomer-chords.txt:%s has five columns", n).hasSize(5);
            Set<Os> on = switch (c[3].strip()) {
                case "" -> Set.of(Os.WINDOWS, Os.LINUX);
                default -> Set.of(Os.valueOf(c[3].strip()));
            };
            out.add(new Row(n, List.of(c[0].strip().split(" ")), chords(c[1]), chords(c[2]), on, c[4].strip()));
        }
        return out;
    }

    private static Set<String> chords(String cell) {
        Set<String> out = new LinkedHashSet<>();
        for (String s : cell.strip().split(" ~ ")) {
            if (!s.isBlank()) {
                out.add(s.strip());
            }
        }
        return out;
    }

    // ---- what a chord fires ----------------------------------------------

    private static final Map<String, String> KEYS = Map.ofEntries(Map.entry("`", "BACK_QUOTE"), Map.entry("\\", "BACK_SLASH"),
            Map.entry(".", "PERIOD"), Map.entry(",", "COMMA"), Map.entry("/", "SLASH"), Map.entry(";", "SEMICOLON"),
            Map.entry("[", "OPEN_BRACKET"), Map.entry("]", "CLOSE_BRACKET"), Map.entry("-", "MINUS"), Map.entry("↑", "UP"),
            Map.entry("↓", "DOWN"), Map.entry("←", "LEFT"), Map.entry("→", "RIGHT"), Map.entry("↩", "ENTER"),
            Map.entry("Esc", "ESCAPE"));

    /** "⌥⌘O" or "Ctrl+Alt+O" the way the replay spells it: "alt+meta|O". */
    private static String strokes(String chord) {
        List<String> out = new ArrayList<>();
        for (String stroke : chord.split(" ")) {
            Set<String> mods = new TreeSet<>();
            String rest = stroke;
            for (Map.Entry<String, String> m : Map.of("⌃", "ctrl", "⌥", "alt", "⇧", "shift", "⌘", "meta",
                    "Ctrl+", "ctrl", "Alt+", "alt", "Shift+", "shift").entrySet()) {
                if (rest.contains(m.getKey())) {
                    mods.add(m.getValue());
                    rest = rest.replace(m.getKey(), "");
                }
            }
            out.add(String.join("+", mods) + "|" + KEYS.getOrDefault(rest, rest).toUpperCase(java.util.Locale.ROOT));
        }
        return String.join(" ", out);
    }

    /** What precedes the product's action where every editor has a meaning of its own for the chord. */
    private static final String OUTSIDE = "outside an editor: ";

    /** What the chord does in an editor, in an editor of one language, and in the product. */
    private static Set<String> fires(String profile, String chord, Os os) {
        String seq = strokes(chord);
        Set<String> out = new LinkedHashSet<>();
        for (String mime : KEYMAP.editorMimes(profile)) {
            String action = KEYMAP.editorOf(profile, mime, os).get(seq);
            if (action != null) {
                out.add(action);
            }
        }
        // the editor's own binding is asked first while the caret is in one
        String where = KEYMAP.editorOf(profile, "", os).containsKey(seq) ? OUTSIDE : "";
        for (String action : KEYMAP.globalFires(profile, seq, os)) {
            out.add(where + action.substring(action.lastIndexOf('/') + 1).replaceFirst("\\.\\w+$", ""));
        }
        if (out.isEmpty()) {
            out.add(isFirstStroke(profile, seq, os) ? "first-stroke" : "nothing");
        }
        return out;
    }

    /** Whether a longer chord of the profile begins with this one: "⌘;" of "⌘; C". */
    private static boolean isFirstStroke(String profile, String seq, Os os) {
        Set<String> longer = new LinkedHashSet<>();
        KEYMAP.globalsOf(profile).values().forEach(b -> longer.add(VsCodeKeymapResolutionTest.sequence(b[0], os)));
        KEYMAP.editorMimes(profile).forEach(mime -> longer.addAll(KEYMAP.editorOf(profile, mime, os).keySet()));
        return longer.stream().anyMatch(s -> s != null && s.startsWith(seq + " "));
    }

    // ---- what the pages say ----------------------------------------------

    private static List<String> languages() throws IOException {
        return TranslatedNewcomerDocsTest.languages();
    }

    /** The page in one way of writing: no direction marks, German key names in English. */
    private static String text(String page, String lang) throws IOException {
        String s = Files.readString(Path.of("..", "docs", page + (lang.isEmpty() ? "" : "." + lang) + ".md"), StandardCharsets.UTF_8)
                .replace("\r", "").replaceAll("[\\u200e\\u200f\\u202a-\\u202e\\u2066-\\u2069\\u061c]", "")
                .replaceAll("\\b(?:Strg)(?=\\+)", "Ctrl").replaceAll("\\bUmschalt(?=\\+)", "Shift")
                .replaceAll("(?<=[⌃⌥⇧⌘+])(?:Leertaste)", "Space").replaceAll("(?<=\\+)Eingabetaste", "Enter");
        if (page.equals(GUIDE)) {
            int from = s.indexOf("\n## 1. ");
            int to = s.indexOf("\n## 4. ");
            assertThat(from).as(page + " " + lang + " has a first section").isPositive();
            assertThat(to).as(page + " " + lang + " has a fourth section").isGreaterThan(from);
            s = s.substring(from, to);
        }
        return s;
    }

    private static final String CELL = " | ";

    /** Paragraphs and table rows; a cell under a heading that names VS Code is VS Code's own chord and is left out. */
    static List<String> passages(String text) {
        List<String> out = new ArrayList<>();
        StringBuilder paragraph = new StringBuilder();
        List<Boolean> theirs = null;
        for (String line : (text + "\n\n").split("\n", -1)) {
            if (line.startsWith("|")) {
                String[] cells = line.substring(1).split("(?<!\\\\)\\|");
                if (theirs == null) {
                    theirs = new ArrayList<>();
                    for (String cell : cells) {
                        theirs.add(cell.contains("VS Code"));
                    }
                    continue;
                }
                StringBuilder ours = new StringBuilder();
                for (int i = 0; i < cells.length; i++) {
                    if (i >= theirs.size() || !theirs.get(i)) {
                        ours.append(cells[i]).append(CELL);
                    }
                }
                out.add(ours.toString());
                continue;
            }
            theirs = null;
            if (line.isBlank() || line.startsWith("#")) {
                if (!paragraph.isEmpty()) {
                    out.add(paragraph.toString());
                    paragraph.setLength(0);
                }
            } else {
                paragraph.append(line.strip()).append(' ');
            }
        }
        return out;
    }

    private static List<String> find(Pattern p, String text) {
        List<String> out = new ArrayList<>();
        Matcher m = p.matcher(text);
        while (m.find()) {
            out.add(spelled(m.group()));
        }
        return out;
    }

    /** Markdown's backslash before a back-tick or a backslash, and the order of the modifiers, are not part of the chord. */
    private static String spelled(String chord) {
        String c = chord.replaceFirst("\\\\(?=[`\\\\])", "");
        if (!c.contains("+")) {
            // the glyphs in the order a macOS menu writes them
            return Pattern.compile("[⌃⌥⇧⌘]+").matcher(c).replaceAll(m -> "⌃⌥⇧⌘".chars().filter(g -> m.group().indexOf(g) >= 0)
                    .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString());
        }
        List<String> strokes = new ArrayList<>();
        for (String stroke : c.split(" ")) {
            String key = stroke.replaceAll("(?:Ctrl|Alt|Shift)\\+", "");
            strokes.add((stroke.contains("Ctrl+") ? "Ctrl+" : "") + (stroke.contains("Alt+") ? "Alt+" : "")
                    + (stroke.contains("Shift+") ? "Shift+" : "") + key);
        }
        return String.join(" ", strokes);
    }

    private static boolean inVsCodeProfile(String page, String text, String passage) {
        if (!page.equals(FROM_VSCODE)) {
            return false;
        }
        int from = text.indexOf("### " + VSCODE_SECTION);
        int to = text.indexOf("\n## ", from);
        assertThat(from).as("the section on the VS Code profile").isPositive();
        return passages(text.substring(from, to)).contains(passage);
    }

    // ---- the laws --------------------------------------------------------

    @Test
    @DisplayName("each chord of the table fires its action, on macOS and on Windows and Linux")
    void theTableIsTrue() throws IOException {
        List<String> problems = new ArrayList<>();
        for (Row row : rows()) {
            for (String profile : row.profiles()) {
                Map<Os, Set<String>> pressed = new TreeMap<>();
                pressed.put(Os.MAC, row.mac());
                row.pcOn().forEach(os -> pressed.put(os, row.pc()));
                pressed.forEach((os, chords) -> chords.forEach(chord -> {
                    Set<String> fires = fires(profile, chord, os);
                    if (!fires.contains(row.action())) {
                        problems.add("line " + row.line() + ": " + chord + " on " + os + " in " + profile + " fires " + fires
                                + ", not " + row.action());
                    }
                }));
            }
        }
        assertThat(problems).isEmpty();
    }

    @Test
    @DisplayName("each chord an English page names is in the table, and the table holds no chord no page names")
    void everyChordIsInTheTable() throws IOException {
        List<Row> rows = rows();
        List<String> missing = new ArrayList<>();
        Set<String> named = new TreeSet<>();
        for (String page : PAGES) {
            String text = text(page, "");
            for (String passage : passages(text)) {
                boolean vscode = inVsCodeProfile(page, text, passage);
                List<Row> here = rows.stream().filter(r -> r.profiles().contains(VsCodeKeymapResolutionTest.VSCODE) == vscode).toList();
                String profile = vscode ? VsCodeKeymapResolutionTest.VSCODE : "NetBeans";
                for (String chord : find(MAC, passage)) {
                    named.add(profile + " " + chord);
                    if (here.stream().noneMatch(r -> r.mac().contains(chord))) {
                        missing.add(page + ": " + profile + " | " + chord + " |  |  | " + fires(profile, chord, Os.MAC)
                                + " in: " + around(passage, chord));
                    }
                }
                for (String chord : find(PC, passage)) {
                    named.add(profile + " " + chord);
                    if (here.stream().noneMatch(r -> r.pc().contains(chord))) {
                        missing.add(page + ": " + profile + " |  | " + chord + " |  | " + fires(profile, chord, Os.WINDOWS)
                                + fires(profile, chord, Os.LINUX) + " in: " + around(passage, chord));
                    }
                }
            }
        }
        assertThat(missing).as("chords no line of newcomer-chords.txt holds").isEmpty();
        assertThat(named).as("the pages were read").hasSizeGreaterThan(100);
        List<String> idle = new ArrayList<>();
        for (Row row : rows) {
            String profile = row.profiles().contains(VsCodeKeymapResolutionTest.VSCODE) ? VsCodeKeymapResolutionTest.VSCODE : "NetBeans";
            Set<String> both = new LinkedHashSet<>(row.mac());
            both.addAll(row.pc());
            both.stream().filter(c -> !named.contains(profile + " " + c)).forEach(c -> idle.add("line " + row.line() + ": " + c));
        }
        assertThat(idle).as("chords in the table that no page names").isEmpty();
    }

    private static String around(String passage, String chord) {
        int at = Math.max(0, passage.indexOf(chord));
        return passage.substring(Math.max(0, at - 40), Math.min(passage.length(), at + 40));
    }

    @Test
    @DisplayName("a chord with its Windows and Linux form in brackets beside it is one action, in every language")
    void aPairIsOneAction() throws IOException {
        List<Row> rows = rows();
        List<String> problems = new ArrayList<>();
        for (String page : PAGES) {
            for (String lang : allLanguages()) {
                int pairs = 0;
                for (String passage : passages(text(page, lang))) {
                    Matcher m = PAIR.matcher(passage);
                    while (m.find()) {
                        pairs++;
                        String mac = spelled(m.group(1));
                        String pc = spelled(m.group(2));
                        if (rows.stream().noneMatch(r -> r.mac().contains(mac) && r.pc().contains(pc))) {
                            problems.add(page + " " + (lang.isEmpty() ? "en" : lang) + ": " + mac + " is " + fires("NetBeans", mac, Os.MAC)
                                    + " and " + pc + " is " + fires("NetBeans", pc, Os.WINDOWS));
                        }
                    }
                }
                if (page.equals(QUICKSTART)) {
                    assertThat(pairs).as("pairs read in the quickstart " + lang).isGreaterThanOrEqualTo(2);
                }
            }
        }
        assertThat(problems).isEmpty();
    }

    /**
     * The quickstart and the guide are read on every system. Where they give a
     * Mac chord alone, the reader swaps the glyphs by the guide's own rule
     * ({@link Chords#forOs}), so that has to land on the same action, or the
     * passage has to say what the other chord is.
     */
    @Test
    @DisplayName("a Mac chord given alone is the same action when its glyphs are read as Ctrl, Alt and Shift")
    void theGlyphRuleHolds() throws IOException {
        List<Row> rows = rows();
        List<String> problems = new ArrayList<>();
        for (String page : List.of(QUICKSTART, GUIDE)) {
            for (String passage : passages(text(page, ""))) {
                List<String> said = find(PC, passage);
                for (String mac : find(MAC, passage)) {
                    String swapped = swapped(mac);
                    for (Row row : rows) {
                        if (row.mac().contains(mac) && row.profiles().contains("NetBeans")
                                && said.stream().noneMatch(row.pc()::contains)
                                && !fires("NetBeans", swapped, Os.WINDOWS).contains(row.action())) {
                            problems.add(page + ": " + mac + " reads as " + swapped + ", which is "
                                    + fires("NetBeans", swapped, Os.WINDOWS) + ", not " + row.action());
                        }
                    }
                }
            }
        }
        assertThat(problems).isEmpty();
    }

    /** The guide's rule, stroke by stroke. The key is held apart: forOs reads a full stop after a glyph as the sentence's. */
    private static String swapped(String mac) {
        List<String> out = new ArrayList<>();
        for (String stroke : mac.split(" ")) {
            String key = stroke.replaceAll("[⌃⌥⇧⌘]", "");
            String glyphs = stroke.substring(0, stroke.length() - key.length());
            out.add(glyphs.isEmpty() ? key : Chords.forOs(glyphs + "A", false).replaceFirst("A$", Matcher.quoteReplacement(key)));
        }
        return String.join(" ", out);
    }

    @Test
    @DisplayName("a translation names the chords the English page names")
    void theTranslationsNameTheSameChords() throws IOException {
        List<String> problems = new ArrayList<>();
        for (String page : PAGES) {
            Map<String, Integer> english = counted(text(page, ""));
            for (String lang : languages()) {
                Map<String, Integer> theirs = counted(text(page, lang));
                if (page.equals(GUIDE)) {
                    // the translated guide is shorter by design: it may leave a chord out, never add one
                    Set<String> added = new TreeSet<>(theirs.keySet());
                    added.removeAll(english.keySet());
                    if (!added.isEmpty()) {
                        problems.add(page + " " + lang + " names " + added);
                    }
                    assertThat(theirs).as(page + " " + lang).hasSizeGreaterThan(10);
                } else {
                    Set<String> only = new TreeSet<>(theirs.keySet());
                    only.removeAll(english.keySet());
                    Set<String> left = new TreeSet<>(english.keySet());
                    left.removeAll(theirs.keySet());
                    if (!only.isEmpty() || !left.isEmpty()) {
                        problems.add(page + " " + lang + " names " + only + " and leaves out " + left);
                    }
                    if (!rowChords(text(page, lang)).equals(rowChords(text(page, "")))) {
                        problems.add(page + " " + lang + ": a table's row has other chords than the English row");
                    }
                }
            }
        }
        assertThat(problems).isEmpty();
    }

    private static Map<String, Integer> counted(String text) {
        Map<String, Integer> out = new TreeMap<>();
        for (String passage : passages(text)) {
            find(MAC, passage).forEach(c -> out.merge(c, 1, Integer::sum));
            find(PC, passage).forEach(c -> out.merge(c, 1, Integer::sum));
        }
        return out;
    }

    /** The chords of each table row, row by row. */
    private static List<List<String>> rowChords(String text) {
        List<List<String>> out = new ArrayList<>();
        for (String passage : passages(text)) {
            if (passage.endsWith(CELL)) {
                List<String> row = find(MAC, passage);
                row.addAll(find(PC, passage));
                out.add(row);
            }
        }
        return out;
    }

    private static List<String> allLanguages() throws IOException {
        List<String> out = new ArrayList<>(List.of(""));
        out.addAll(languages());
        return out;
    }
}
