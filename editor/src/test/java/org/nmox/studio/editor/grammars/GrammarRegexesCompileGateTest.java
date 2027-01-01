package org.nmox.studio.editor.grammars;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.eclipse.tm4e.core.internal.oniguruma.OnigRegExp;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.editor.grammars.GrammarDependenciesLoadGateTest.Registered;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every pattern of every registered grammar compiles in the engine the
 * editor runs (3.5.4).
 *
 * <p>TextMate grammars are written for Oniguruma. The editor runs TM4E over
 * joni, a Java port that compiles a look-behind only when each alternative
 * at its top level has a fixed length; recent Oniguruma takes more, and
 * upstream grammars use it. joni refuses such a pattern when the rule is
 * first needed and the platform's lexer does not catch the exception. For
 * Elixir and Haxe the pattern is among the first rules: in the published
 * 3.5.3 an Elixir file opened as an empty tab, with no text in it. A Svelte
 * file showed its text and lost its colour at the first {@code {#if}}.
 * Seventeen patterns in nine grammars, found by the test beside this one
 * tokenizing a single line of each grammar, and photographed in the product;
 * four more in two came with VS Code 1.151.1.
 *
 * <p>{@code scripts/rewrite-grammar-lookbehinds.py} holds the rewrites. This
 * gate compiles all of them, the fifteen thousand that never needed one
 * included, so a vendored grammar added or bumped fails here by name.
 */
class GrammarRegexesCompileGateTest {

    private record Pattern(String grammar, String where, String key, String source) {
    }

    private static void patterns(Object node, String grammar, String path, List<Pattern> out) {
        if (node instanceof JSONObject o) {
            for (String key : o.keySet()) {
                Object value = o.get(key);
                boolean regex = key.equals("match") || key.equals("begin") || key.equals("end") || key.equals("while");
                if (regex && value instanceof String source) {
                    out.add(new Pattern(grammar, path, key, source));
                } else {
                    patterns(value, grammar, path + "/" + key, out);
                }
            }
        } else if (node instanceof JSONArray a) {
            for (int i = 0; i < a.length(); i++) {
                patterns(a.get(i), grammar, path + "[" + i + "]", out);
            }
        }
    }

    /**
     * An end or while pattern may refer to what its begin captured
     * ({@code \1}); the engine puts the captured text in before compiling.
     */
    private static String asCompiled(Pattern p) {
        boolean referring = p.key().equals("end") || p.key().equals("while");
        return referring ? p.source().replaceAll("\\\\(\\d+)", "x") : p.source();
    }

    private static List<String> refused(List<Pattern> all) {
        List<String> refused = new ArrayList<>();
        for (Pattern p : all) {
            try {
                new OnigRegExp(asCompiled(p));
            } catch (RuntimeException e) {
                String why = String.valueOf(e.getMessage());
                int at = why.lastIndexOf("failed with");
                refused.add(p.grammar() + " " + p.where() + "/" + p.key() + ": " + p.source()
                        + " — " + (at < 0 ? why : why.substring(at)));
            }
        }
        return refused;
    }

    @Test
    @DisplayName("the gate reads match, begin, end and while, wherever a rule can be")
    void theGateReadsEveryPattern() {
        String unbounded = "(?<=a\\\\s*)b";
        JSONObject grammar = new JSONObject("""
                {"scopeName": "fixture",
                 "patterns": [{"match": "%1$s"}, {"begin": "%1$s", "end": "ok"}],
                 "injections": {"L:x": {"patterns": [{"begin": "ok", "end": "%1$s"}]}},
                 "repository": {"r": {"begin": "ok", "while": "%1$s",
                     "beginCaptures": {"1": {"patterns": [{"match": "%1$s"}]}}},
                   "refers": {"begin": "(a)", "end": "\\\\1"}}}
                """.formatted(unbounded));
        List<Pattern> all = new ArrayList<>();
        patterns(grammar, "fixture.json", "", all);

        List<String> refused = refused(all);
        assertThat(refused).as("one under each key, and one inside a capture").hasSize(5)
                .allMatch(line -> line.contains("invalid pattern in look-behind"));
        assertThat(refused).anyMatch(line -> line.contains("/match:"))
                .anyMatch(line -> line.contains("/begin:"))
                .anyMatch(line -> line.contains("/end:"))
                .anyMatch(line -> line.contains("/while:"))
                .anyMatch(line -> line.contains("beginCaptures"));
        assertThat(refused).as("an end that refers to its begin's capture is not a refusal")
                .noneMatch(line -> line.contains("refers"));
    }

    @Test
    @DisplayName("every pattern of every grammar this module registers compiles")
    void everyPatternCompiles() throws Exception {
        Registered set = GrammarDependenciesLoadGateTest.registered();
        List<Pattern> all = new ArrayList<>();
        int grammars = 0;
        for (var registration : set.resources().entrySet()) {
            if (!registration.getValue().startsWith("/org/nmox/")) {
                continue; // the platform's Markdown grammar is the platform's to keep
            }
            grammars++;
            try (InputStream in = set.open(registration.getKey())) {
                JSONObject grammar = new JSONObject(new String(in.readAllBytes(), StandardCharsets.UTF_8));
                String file = registration.getValue().substring(registration.getValue().lastIndexOf('/') + 1);
                patterns(grammar, file, "", all);
            }
        }
        assertThat(grammars).as("grammars read").isGreaterThan(120);
        assertThat(all.size()).as("patterns read").isGreaterThan(10_000);

        assertThat(refused(all))
                .as("patterns the editor's regex engine refuses; the editor throws where one is needed "
                        + "(scripts/rewrite-grammar-lookbehinds.py holds the rewrites)")
                .isEmpty();
    }

    /**
     * What joni takes for the letters it is written with, though Oniguruma
     * reads a character by it: {@code \\u200B}, {@code \\N}, {@code \\O},
     * {@code \\y}, and several code points or a range in one {@code \\x\{ \}}.
     */
    private static final java.util.regex.Pattern MISREAD = java.util.regex.Pattern.compile(
            "(?<!\\\\)(?:\\\\\\\\)*\\\\(?:u\\p{XDigit}{4}|[NOy]|[xo]\\{\\p{XDigit}+[^\\p{XDigit}}])");

    private static boolean finds(String pattern, String text) {
        return new OnigRegExp(pattern).search(org.eclipse.tm4e.core.internal.oniguruma.OnigString.of(text), 0) != null;
    }

    @Test
    @DisplayName("no pattern is written with an escape that the engine reads letter by letter")
    void nothingIsReadLetterByLetter() throws Exception {
        assertThat(finds("[\\x{2028}]", "a2b")).as("one code point is that code point").isFalse();
        assertThat(List.of(finds("[\\x{85 2028}]", "a2b"), finds("[\\x{41-43}]", "a4b"), finds("\\u200B", "u200B"), finds("\\N", "N")))
                .as("joni reads the letters of these; when one fails it has learned it, and the gate can let it go").containsOnly(true);
        assertThat(finds("\\N", "abc")).isFalse();
        assertThat(List.of("[^\\x{85 2028 2029}\\r]", "[\\x{41-43}]", "\\A\\u200B", "(?:\\N|x)", "\\\\\\N"))
                .allMatch(p -> MISREAD.matcher(p).find());
        assertThat(List.of("[^\\x{85}\\x{2028} ]", "\\\\u200B", "\\\\N", "\\no")).noneMatch(p -> MISREAD.matcher(p).find());

        Registered set = GrammarDependenciesLoadGateTest.registered();
        List<Pattern> all = new ArrayList<>();
        for (var registration : set.resources().entrySet()) {
            if (registration.getValue().startsWith("/org/nmox/")) {
                try (InputStream in = set.open(registration.getKey())) {
                    patterns(new JSONObject(new String(in.readAllBytes(), StandardCharsets.UTF_8)), registration.getValue(), "", all);
                }
            }
        }
        assertThat(all.size()).as("patterns read").isGreaterThan(10_000);
        assertThat(all).filteredOn(p -> MISREAD.matcher(p.source()).find()).isEmpty();
    }

    /** What a line may repeat: an opened bracket that is never closed, with and without something behind it, and what has no bracket. */
    private static final List<String> REPEATED = List.of("(", "( ", "(a, ", "[", "[ ", "{", "{ ", "<", "< ", "<a, ", "a ", "a.", "\"", "'", " ", "a",
            "[] ", "* ", "&", "1", ".a ", " a ", "a\\", ")\\", "\\aa", "/**/", ".a <b> ", "f");

    /** What the line has before them: a rule for a type's name begins at a name, and one for a class behind its word. */
    private static final List<String> BEFORE = List.of("x = ", "", "List", "class A ", ".", "#");

    /**
     * Whether the time doubles with each repetition of {@code unit} behind {@code before}. Forty of
     * them are then more steps than a machine makes in a day, and some
     * thousand when it does not double, so the limit does not ask how fast
     * the machine is. The engine's own limit for a line does not help: it is
     * asked between two searches, and this is one.
     */
    private static boolean doubles(org.joni.Regex pattern, String before, String unit, int seconds) {
        byte[] line = (before + unit.repeat(40) + "\n").getBytes(StandardCharsets.UTF_8);
        try {
            pattern.matcher(line, 0, line.length, java.util.concurrent.TimeUnit.SECONDS.toNanos(seconds))
                    .searchInterruptible(0, line.length, org.joni.Option.NONE);
            return false;
        } catch (InterruptedException tooLong) {
            return true;
        }
    }

    /** The engine's own, as it compiled and rewrote it. */
    private static org.joni.Regex engine(String pattern) {
        try {
            var compiled = OnigRegExp.class.getDeclaredField("regex");
            compiled.setAccessible(true);
            return (org.joni.Regex) compiled.get(new OnigRegExp(pattern));
        } catch (ReflectiveOperationException moved) {
            throw new AssertionError(moved);
        }
    }

    @Test
    @DisplayName("no pattern takes twice as long for each piece that a line repeats: an open bracket (3.24.22), a star, a digit (3.24.23)")
    void nothingDoubles() throws Exception {
        assertThat(doubles(engine("(?<tuple>\\s*\\((?:[^\\(\\)]|\\g<tuple>)+\\))"), "x = ", "( ", 1)).as("as the C# grammar had it").isTrue();
        assertThat(doubles(engine("([0-9]+(_?))+(\\.)([0-9]+)"), "x = ", "1", 1)).as("as the V grammar had a number").isTrue();

        Registered set = GrammarDependenciesLoadGateTest.registered();
        List<Pattern> all = new ArrayList<>();
        for (var registration : set.resources().entrySet()) {
            if (registration.getValue().startsWith("/org/nmox/")) {
                try (InputStream in = set.open(registration.getKey())) {
                    patterns(new JSONObject(new String(in.readAllBytes(), StandardCharsets.UTF_8)), registration.getValue(), "", all);
                }
            }
        }
        assertThat(all.size()).as("patterns read").isGreaterThan(10_000);
        List<String> doubling = java.util.Collections.synchronizedList(new ArrayList<>());
        all.parallelStream().forEach(p -> {
            org.joni.Regex engine = engine(asCompiled(p));
            for (String before : BEFORE) {
                for (String unit : REPEATED) {
                    if (doubling.size() < 5 && doubles(engine, before, unit, 5)) {
                        doubling.add(p.grammar() + " " + p.where() + "/" + p.key() + " on '" + before + "' and '" + unit + "': " + p.source());
                    }
                }
            }
        });
        assertThat(doubling).as("one such line holds the editor; two ways to take the same character are the reason "
                + "(scripts/rewrite-grammar-lookbehinds.py, C#)").isEmpty();
    }

    @Test
    @DisplayName("what these languages have learned lately is coloured (VS Code 1.151.1)")
    void newerSyntax() throws Exception {
        Registered set = GrammarDependenciesLoadGateTest.registered();
        assertThat(scopesOf(GrammarDependenciesLoadGateTest.tokenize(set, "source.css",
                ".outer {", "  &:hover > .x { top: 0 }", "}"), "hover"))
                .as("a rule inside a rule").contains("entity.other.attribute-name.pseudo-class.css");
        assertThat(scopesOf(GrammarDependenciesLoadGateTest.tokenize(set, "source.rust",
                "let c = c\"text\";", "let n: usize = 1;"), "usize"))
                .as("a number's type is coloured like the types of other languages").contains("storage.type.numeric.rust");
        assertThat(scopesOf(GrammarDependenciesLoadGateTest.tokenize(set, "source.swift",
                "class A { var n: Int { get async throws { 1 } } }"), "async"))
                .as("a property that is read with await").contains("storage.modifier.async.swift");
        assertThat(scopesOf(GrammarDependenciesLoadGateTest.tokenize(set, "source.php",
                "class A { public function __construct(public private(set) string $n) {} }"), "private(set)"))
                .as("a property that only its class may set").contains("storage.modifier.visibility.set.private.php");
    }

    @Test
    @DisplayName("CSS selectors are found after a line's start, a space, a brace and a comment")
    void cssSelectors() throws Exception {
        Registered set = GrammarDependenciesLoadGateTest.registered();
        List<String> css = GrammarDependenciesLoadGateTest.tokenize(set, "source.css",
                "main { color: red; } nav { top: 0 }", "  .card:hover > em { left: 0 }", "/* x */label { top: 0 }",
                ".outer {", "  &.inner { color: blue; }", "}");
        assertThat(scopesOf(css, "main")).contains("entity.name.tag.css");
        assertThat(scopesOf(css, "nav")).as("behind a closing brace and a space").contains("entity.name.tag.css");
        assertThat(scopesOf(css, "card")).contains("entity.other.attribute-name.class.css");
        assertThat(scopesOf(css, "label")).as("behind a comment").contains("entity.name.tag.css");
        assertThat(scopesOf(css, "color")).contains("support.type.property-name.css");
        assertThat(scopesOf(css, "inner")).as("a rule inside a rule").contains("entity.other.attribute-name.class.css");
    }

    @Test
    @DisplayName("a Ruby block's parameters are variables, behind a brace and behind do")
    void rubyBlockParameters() throws Exception {
        Registered set = GrammarDependenciesLoadGateTest.registered();
        List<String> ruby = GrammarDependenciesLoadGateTest.tokenize(set, "source.ruby",
                "a.each {|one| p one }", "a.each { |two| p two }", "a.each do |three|", "end", "a.each do   |four, five|", "end");
        for (String name : List.of("one", "two", "three", "four", "five")) {
            assertThat(scopesOf(ruby, name)).as(name).contains("variable.other.block.ruby");
        }
    }

    @Test
    @DisplayName("an operator behind Ruby's if is an operator, and the string behind it is a string")
    void rubyConditions() throws Exception {
        Registered set = GrammarDependenciesLoadGateTest.registered();
        List<String> ruby = GrammarDependenciesLoadGateTest.tokenize(set, "source.ruby",
                "p 1 if line =~ /x/", "while (node = queue.shift)", "end", "if val =\"a b c\"", "end", "last");
        assertThat(scopesOf(ruby, "=~")).contains("keyword.operator.comparison.ruby");
        assertThat(scopesOf(ruby, "=")).contains("keyword.operator.assignment.ruby");
        assertThat(scopesOf(ruby, "a b c")).contains("string.quoted.double");
        assertThat(scopesOf(ruby, "last")).doesNotContain("string.");
    }

    @Test
    @DisplayName("a Ruby heredoc in a language without a grammar here is a string")
    void rubyHeredocs() throws Exception {
        Registered set = GrammarDependenciesLoadGateTest.registered();
        for (String language : List.of("SQL", "HAML", "SLIM")) {
            List<String> ruby = GrammarDependenciesLoadGateTest.tokenize(set, "source.ruby",
                    "a = <<~" + language, "  select it", language, "puts a");
            assertThat(scopesOf(ruby, "  select it")).as(language).contains("string.unquoted.heredoc.ruby");
            assertThat(scopesOf(ruby, "puts")).as(language).doesNotContain("string.");
        }
    }

    private static String scopesOf(List<String> tokens, String text) {
        return tokens.stream().filter(t -> t.startsWith(text + " → ")).findFirst()
                .orElseThrow(() -> new AssertionError("no token '" + text + "' in " + tokens));
    }

    @Test
    @DisplayName("an Elixir file is coloured, and a function piped into without parentheses is a call")
    void elixirPipes() throws Exception {
        Registered set = GrammarDependenciesLoadGateTest.registered();
        List<String> tokens = GrammarDependenciesLoadGateTest.tokenize(set, "source.elixir",
                "list", "|> inspect", "|>    count", "|>      far");
        assertThat(scopesOf(tokens, "inspect")).contains("entity.name.function.call.local.pipe.elixir");
        assertThat(scopesOf(tokens, "count")).as("up to four characters of whitespace behind the name")
                .contains("entity.name.function.call.local.pipe.elixir");
        assertThat(scopesOf(tokens, "far")).as("past the bound it is a name like any other")
                .contains("variable.other.readwrite.elixir");
    }

    @Test
    @DisplayName("a Haxe file is coloured, and a method's return type is still a type")
    void haxeReturnTypes() throws Exception {
        Registered set = GrammarDependenciesLoadGateTest.registered();
        List<String> tokens = GrammarDependenciesLoadGateTest.tokenize(set, "source.hx",
                "class Main {", "  static function main():Void {", "  }", "}");
        assertThat(scopesOf(tokens, "main")).contains("entity.name.function.hx");
        // the fallback rule is switched off; the method rule's own return rule does this
        assertThat(scopesOf(tokens, ":")).contains("keyword.operator.type.annotation.hx");
        assertThat(scopesOf(tokens, "Void")).contains("support.class.builtin.hx");
    }

    @Test
    @DisplayName("a Svelte file's blocks hold TypeScript, and a directive's name is a function")
    void svelteBlocks() throws Exception {
        Registered set = GrammarDependenciesLoadGateTest.registered();
        List<String> tokens = GrammarDependenciesLoadGateTest.tokenize(set, "source.svelte",
                "{#if count > 0}", "  <p use:tooltip class:active={on}>x</p>", "{/if}",
                "{#each items as item}", "{@const double = item * 2}", "{/each}");
        assertThat(scopesOf(tokens, "count")).contains("meta.special.if.svelte")
                .contains("meta.embedded.expression.svelte").contains("variable.other.readwrite.ts");
        assertThat(scopesOf(tokens, "tooltip")).contains("variable.function.svelte");
        assertThat(scopesOf(tokens, "active")).contains("entity.other.attribute-name.class.svelte");
        assertThat(scopesOf(tokens, "items")).contains("meta.special.each.svelte");
        assertThat(scopesOf(tokens, "double")).contains("meta.special.const.svelte");
    }

    @Test
    @DisplayName("PureScript's data constructors, Haskell's foreign names and a using declaration")
    void theOtherThree() throws Exception {
        Registered set = GrammarDependenciesLoadGateTest.registered();
        List<String> purs = GrammarDependenciesLoadGateTest.tokenize(set, "source.purescript",
                "data Color = Red | Green", "data Shape", "  = Circle Number", "  | Square Number");
        for (String constructor : List.of("Red", "Green", "Circle", "Square")) {
            assertThat(scopesOf(purs, constructor)).contains("entity.name.tag.purescript");
        }

        List<String> hs = GrammarDependenciesLoadGateTest.tokenize(set, "source.haskell",
                "foreign import ccall \"math.h sin\" c_sin :: Double -> Double",
                "foreign import ccall unsafe", "    \"math.h cos\" c_cos :: Double -> Double");
        assertThat(scopesOf(hs, "c_sin")).contains("entity.name.function.haskell");
        assertThat(scopesOf(hs, "c_cos")).as("on a continuation line, behind the string")
                .contains("entity.name.function.haskell");
        assertThat(scopesOf(hs, "math.h sin")).contains("entity.name.foreign.haskell");

        for (String scope : List.of("source.ts", "source.tsx", "source.js", "source.js.jsx")) {
            String suffix = scope.substring(scope.indexOf('.') + 1);
            List<String> ts = GrammarDependenciesLoadGateTest.tokenize(set, scope,
                    "await using res = open();", "using file = open();", "const x = 1;");
            assertThat(scopesOf(ts, "await using")).as(scope).contains("storage.type." + suffix);
            assertThat(scopesOf(ts, "using")).as(scope).contains("storage.type." + suffix);
            assertThat(scopesOf(ts, "x")).as("the declaration ended where it should: " + scope)
                    .contains("variable.other.constant." + suffix);
        }
    }
}
