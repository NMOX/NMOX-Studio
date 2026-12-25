package org.nmox.studio.apiclient.api;

import java.util.ArrayList;
import java.util.List;
import org.nmox.studio.apiclient.model.ApiModel.Assertion;
import org.nmox.studio.apiclient.model.ApiModel.Keep;

/**
 * Translates Postman's STOCK test snippets into Tests-tab assertions, and
 * nothing else.
 *
 * <p>A Postman test is JavaScript run in Postman's sandbox; API Studio has
 * no sandbox and will not grow one by guessing. But the snippets Postman's
 * own sidebar inserts are a closed, tiny language, and four of them say
 * exactly what an {@link Assertion} kind says:
 *
 * <pre>
 * pm.response.to.have.status(200)                        STATUS_IS 200
 * pm.expect(pm.response.code).to.eql(200)   / .to.equal  STATUS_IS 200
 * pm.expect(pm.response.responseTime).to.be.below(200)   TIME_UNDER_MS 200
 * pm.response.to.have.header("Content-Type")             HEADER_PRESENT
 * pm.expect(pm.response.text()).to.include("needle")     BODY_CONTAINS
 * </pre>
 *
 * <p><b>The rule is exactness.</b> A check is translated only when the whole
 * {@code pm.test("…", function () { … });} block is made of those lines and
 * only those, with literal arguments, and only while everything BEFORE it
 * in the script was also such a block (an unknown statement earlier could
 * return, throw, or change what a later line means). The first thing this
 * does not recognise ends translation for that script; the rest is counted
 * and reported, never approximated. Deliberately NOT translated:
 * {@code status("OK")} (a reason phrase, not a code), {@code header(name,
 * value)}, {@code oneOf}, {@code not}, chained {@code .and}, a template
 * literal, an octal-looking number, and every JSON check: chai's
 * {@code have.property} counts inherited names ({@code length},
 * {@code constructor}) and reads a dotted name as ONE key, where
 * {@code JSON_HAS_PATH} walks a path — the two are different questions.
 *
 * <p>One more thing a test script commonly does is keep a value for the
 * next request, and that is what a {@link Keep} row says:
 *
 * <pre>
 * const json = pm.response.json();          (or JSON.parse(responseBody))
 * pm.environment.set("token", json.data.token);
 * pm.collectionVariables.set("id", pm.response.json().items[0].id);
 * pm.environment.set("next", pm.response.headers.get("Location"));
 * </pre>
 * {@code pm.globals.set}, {@code pm.variables.set} and the old {@code
 * postman.setEnvironmentVariable} are read the same way. The value must be
 * a plain path into the JSON answer or one header; anything worked out
 * ({@code "Bearer " + json.token}) ends translation like any other code. A
 * Keep row holds for one project in memory and only below status 400,
 * which the import report says.
 *
 * <p>Pure text work: no JavaScript is evaluated, ever.
 */
public final class PostmanChecks {

    private PostmanChecks() {
    }

    /**
     * @param assertions the translated checks' assertions, in script order
     * @param translated how many {@code pm.test} blocks were translated
     * @param untranslated how many checks the untranslated remainder holds
     *        ({@code pm.test(} calls and legacy {@code tests[…]} rows)
     * @param leftover true when any code at all was left untranslated —
     *        possibly with no check in it ({@code console.log(…)})
     * @param keeps the values the script kept for later requests
     */
    public record Result(List<Assertion> assertions, int translated, int untranslated,
            boolean leftover, List<Keep> keeps) {

        public int checks() {
            return translated + untranslated;
        }
    }

    public static Result translate(String script) {
        return translate(script, java.util.Set.of());
    }

    /**
     * @param defined the collection's own variables. In Postman one of them
     *        stands before a global of its name, so a script that sets that
     *        global changes nothing a request sends, and no row is made
     */
    static Result translate(String script, java.util.Set<String> defined) {
        Scan s = new Scan(script == null ? "" : script);
        List<Assertion> all = new ArrayList<>();
        int translated = 0;
        List<Keep> keeps = new ArrayList<>();
        java.util.Set<String> json = new java.util.HashSet<>();
        while (true) {
            s.blank();
            if (s.atEnd()) {
                return new Result(all, translated, 0, false, keeps);
            }
            int start = s.pos;
            if (keeping(s, json, keeps, defined)) {
                continue;
            }
            s.pos = start;
            int before = keeps.size();
            List<Assertion> one = check(s, new java.util.HashSet<>(json), keeps, defined);
            if (one == null) {
                keeps.subList(before, keeps.size()).clear();
                return new Result(all, translated, countChecks(s.src, start), true, keeps);
            }
            all.addAll(one);
            translated++;
        }
    }

    /**
     * One statement that names the JSON answer or keeps a value of it, with
     * what ends it. False with the cursor anywhere when it is neither.
     *
     * @param json the names that hold the whole JSON answer
     */
    private static boolean keeping(Scan s, java.util.Set<String> json, List<Keep> keeps,
            java.util.Set<String> defined) {
        if (s.eat("const") || s.eat("let") || s.eat("var")) {
            s.blank();
            String name = s.name();
            if (name == null || !s.sym("=") || !wholeAnswer(s) || !s.ends()) {
                return false;
            }
            json.add(name);
            return true;
        }
        boolean global = s.eat("pm.globals.set") || s.eat("postman.setGlobalVariable");
        if (!(global || s.eat("pm.environment.set") || s.eat("pm.collectionVariables.set")
                || s.eat("pm.variables.set") || s.eat("postman.setEnvironmentVariable")) || !s.sym("(")) {
            return false;
        }
        String variable = s.string();
        if (global && defined.contains(variable)) {
            return false;
        }
        if (variable == null || variable.isEmpty() || !variable.chars().noneMatch(
                c -> c == '{' || c == '}' || Character.isWhitespace(c)) || !s.sym(",")) {
            return false;
        }
        s.blank();
        String from;
        boolean header = s.eat("pm.response.headers.get");
        if (header) {
            from = s.sym("(") ? s.string() : null;
            if (from == null || !from.matches("[A-Za-z0-9_-]+") || from.equalsIgnoreCase("Set-Cookie") || !s.sym(")")) {
                return false;
            }
        } else {
            int at = s.pos;
            if (!wholeAnswer(s)) {
                s.pos = at;
                if (!json.contains(String.valueOf(s.name()))) {
                    return false;
                }
            }
            from = s.path();
            if (from == null) {
                return false;
            }
        }
        if (!s.sym(")") || !s.ends()) {
            return false;
        }
        keeps.add(new Keep(variable, from, header));
        return true;
    }

    /** {@code pm.response.json()} or {@code JSON.parse(responseBody)}, the old form of it. */
    private static boolean wholeAnswer(Scan s) {
        s.blank();
        if (s.eat("pm.response.json")) {
            return s.sym("(") && s.sym(")");
        }
        return s.eat("JSON.parse") && s.sym("(") && s.sym("responseBody") && s.sym(")");
    }

    /** One whole {@code pm.test("name", function () { … });} — or null, consuming nothing useful. */
    private static List<Assertion> check(Scan s, java.util.Set<String> json, List<Keep> keeps,
            java.util.Set<String> defined) {
        if (!s.eat("pm.test") || !s.sym("(") || s.string() == null || !s.sym(",")) {
            return null;
        }
        s.blank();
        if (s.eat("function")) {
            if (!s.sym("(") || !s.sym(")")) {
                return null;
            }
        } else if (!(s.sym("(") && s.sym(")") && s.sym("=>"))) {
            return null;
        }
        if (!s.sym("{")) {
            return null;
        }
        List<Assertion> out = new ArrayList<>();
        while (true) {
            s.blank();
            if (s.eat("}")) {
                break;
            }
            int start = s.pos;
            int had = keeps.size();
            if (keeping(s, json, keeps, defined)) {
                if (keeps.size() > had && !out.isEmpty()) {
                    return null; // a check above it that fails ends the block before it: a row would not
                }
                continue;
            }
            s.pos = start;
            Assertion a = assertion(s);
            if (a == null) {
                return null;
            }
            out.add(a);
            s.blank();
            s.eat(";");
        }
        if (out.isEmpty() || !s.sym(")")) {
            return null; // an empty test asserts nothing: there is nothing to translate
        }
        s.blank();
        s.eat(";");
        return out;
    }

    private static Assertion assertion(Scan s) {
        if (s.eat("pm.response.to.have.status")) {
            String code = s.sym("(") ? s.integer() : null;
            return code != null && code.length() == 3 && s.sym(")")
                    ? new Assertion(Assertion.Kind.STATUS_IS, code) : null;
        }
        if (s.eat("pm.response.to.have.header")) {
            String name = s.sym("(") ? s.string() : null;
            return name != null && name.matches("[A-Za-z0-9_-]+") && s.sym(")")
                    ? new Assertion(Assertion.Kind.HEADER_PRESENT, name) : null;
        }
        if (!s.eat("pm.expect") || !s.sym("(")) {
            return null;
        }
        s.blank();
        if (s.eat("pm.response.code")) {
            if (!s.sym(")") || !(s.eat(".to.eql") || s.eat(".to.equal")) || !s.sym("(")) {
                return null;
            }
            String code = s.integer();
            return code != null && code.length() == 3 && s.sym(")")
                    ? new Assertion(Assertion.Kind.STATUS_IS, code) : null;
        }
        if (s.eat("pm.response.responseTime")) {
            if (!s.sym(")") || !s.eat(".to.be.below") || !s.sym("(")) {
                return null;
            }
            String millis = s.integer();
            return millis != null && s.sym(")")
                    ? new Assertion(Assertion.Kind.TIME_UNDER_MS, millis) : null;
        }
        if (s.eat("pm.response.text")) {
            if (!s.sym("(") || !s.sym(")") || !s.sym(")") || !s.eat(".to.include") || !s.sym("(")) {
                return null;
            }
            String needle = s.string();
            return needle != null && !needle.isEmpty() && s.sym(")")
                    ? new Assertion(Assertion.Kind.BODY_CONTAINS, needle) : null;
        }
        return null;
    }

    /**
     * The checks in the code from {@code from} on: {@code pm.test(} calls and
     * the legacy {@code tests["…"] =} rows, skipping comments and strings. A
     * count for the report, not a parse.
     */
    static int countChecks(String src, int from) {
        int n = 0;
        int i = from;
        while (i < src.length()) {
            char c = src.charAt(i);
            if (c == '/' && i + 1 < src.length() && src.charAt(i + 1) == '/') {
                int nl = src.indexOf('\n', i);
                i = nl < 0 ? src.length() : nl;
            } else if (c == '/' && i + 1 < src.length() && src.charAt(i + 1) == '*') {
                int end = src.indexOf("*/", i + 2);
                i = end < 0 ? src.length() : end + 2;
            } else if (c == '"' || c == '\'' || c == '`') {
                i++;
                while (i < src.length() && src.charAt(i) != c) {
                    i += src.charAt(i) == '\\' ? 2 : 1;
                }
                i++;
            } else if (startsWord(src, i, "pm.test") && nextSymbol(src, i + 7) == '(') {
                n++;
                i += 7;
            } else if (startsWord(src, i, "tests") && nextSymbol(src, i + 5) == '[') {
                n++;
                i += 5;
            } else {
                i++;
            }
        }
        return n;
    }

    private static boolean startsWord(String src, int at, String word) {
        return src.startsWith(word, at)
                && (at == 0 || !isNamePart(src.charAt(at - 1)) && src.charAt(at - 1) != '.');
    }

    private static char nextSymbol(String src, int at) {
        while (at < src.length() && Character.isWhitespace(src.charAt(at))) {
            at++;
        }
        return at < src.length() ? src.charAt(at) : '\0';
    }

    private static boolean isNamePart(char c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == '$';
    }

    /** A cursor over the script; every reader either consumes its token or leaves a failed parse. */
    private static final class Scan {

        final String src;
        int pos;

        Scan(String src) {
            this.src = src;
        }

        boolean atEnd() {
            return pos >= src.length();
        }

        /** Whitespace and comments. */
        void blank() {
            while (pos < src.length()) {
                char c = src.charAt(pos);
                if (Character.isWhitespace(c)) {
                    pos++;
                } else if (src.startsWith("//", pos)) {
                    int nl = src.indexOf('\n', pos);
                    pos = nl < 0 ? src.length() : nl;
                } else if (src.startsWith("/*", pos)) {
                    int end = src.indexOf("*/", pos + 2);
                    pos = end < 0 ? src.length() : end + 2;
                } else {
                    return;
                }
            }
        }

        /** The exact text here, and no name character after a name (pm.testing is not pm.test). */
        boolean eat(String token) {
            if (!src.startsWith(token, pos)) {
                return false;
            }
            int end = pos + token.length();
            if (isNamePart(token.charAt(token.length() - 1)) && end < src.length()
                    && isNamePart(src.charAt(end))) {
                return false;
            }
            pos = end;
            return true;
        }

        /** {@link #eat} after any blank space. */
        boolean sym(String token) {
            blank();
            return eat(token);
        }

        /** The end of a statement: a semicolon, a line's end, or what closes the block. */
        boolean ends() {
            while (pos < src.length() && (src.charAt(pos) == ' ' || src.charAt(pos) == '\t')) {
                pos++;
            }
            if (eat(";")) {
                return true;
            }
            int from = pos;
            blank();
            if (atEnd() || src.charAt(pos) == '}') {
                return true;
            }
            // no semicolon: the next line must not be able to go on with this one
            return src.substring(from, pos).indexOf('\n') >= 0 && isNamePart(src.charAt(pos))
                    && !startsWord(src, pos, "in ") && !startsWord(src, pos, "instanceof");
        }

        /** An identifier, or null. */
        String name() {
            int start = pos;
            while (pos < src.length() && isNamePart(src.charAt(pos))) {
                pos++;
            }
            String name = src.substring(start, pos);
            return name.isEmpty() || Character.isDigit(name.charAt(0)) ? null : name;
        }

        /**
         * {@code .data.items[0]["id"]} as {@code data.items.0.id}: one step
         * at least. Null for a call, and for a key a dotted path cannot say.
         */
        String path() {
            StringBuilder out = new StringBuilder();
            while (true) {
                String step;
                if (eat(".")) {
                    step = name();
                } else if (eat("[")) {
                    blank();
                    boolean text = pos < src.length() && !Character.isDigit(src.charAt(pos));
                    step = text ? string() : integer();
                    if (step == null || !sym("]")) {
                        return null;
                    }
                } else {
                    return out.isEmpty() || pos < src.length() && src.charAt(pos) == '(' ? null : out.toString();
                }
                // length is how many there are, not a key
                if (step == null || step.isEmpty() || step.indexOf('.') >= 0 || step.equals("length")) {
                    return null;
                }
                out.append(out.isEmpty() ? "" : ".").append(step);
            }
        }

        /** A decimal integer literal as JavaScript reads it: no sign, no leading zero, no fraction. */
        String integer() {
            blank();
            int start = pos;
            while (pos < src.length() && src.charAt(pos) >= '0' && src.charAt(pos) <= '9') {
                pos++;
            }
            String digits = src.substring(start, pos);
            boolean more = pos < src.length()
                    && (isNamePart(src.charAt(pos)) || src.charAt(pos) == '.');
            if (digits.isEmpty() || digits.length() > 9 || more
                    || (digits.length() > 1 && digits.charAt(0) == '0')) {
                return null;
            }
            return digits;
        }

        /**
         * A single- or double-quoted string literal, decoded. Null for a
         * template literal, an unterminated string, or an escape this does
         * not decode exactly (the value must be the one JavaScript sees).
         */
        String string() {
            blank();
            if (pos >= src.length()) {
                return null;
            }
            char quote = src.charAt(pos);
            if (quote != '"' && quote != '\'') {
                return null;
            }
            StringBuilder out = new StringBuilder();
            int i = pos + 1;
            while (i < src.length()) {
                char c = src.charAt(i);
                if (c == quote) {
                    pos = i + 1;
                    return out.toString();
                }
                if (c == '\n' || c == '\r') {
                    return null;
                }
                if (c != '\\') {
                    out.append(c);
                    i++;
                    continue;
                }
                if (i + 1 >= src.length()) {
                    return null;
                }
                char e = src.charAt(i + 1);
                switch (e) {
                    case 'n' -> out.append('\n');
                    case 't' -> out.append('\t');
                    case 'r' -> out.append('\r');
                    case '\\', '\'', '"', '/' -> out.append(e);
                    default -> {
                        return null;
                    }
                }
                i += 2;
            }
            return null;
        }
    }
}
