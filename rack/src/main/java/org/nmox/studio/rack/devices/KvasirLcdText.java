package org.nmox.studio.rack.devices;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * What KVASIR's LCD shows of an answer. Pure text in, pure text out.
 *
 * <p>A model answers in markdown, and the LCD is a plain-text sink: on a
 * real answer the faceplate read
 * {@code **Diagnosis:** The `/health` endpoint and the test disagre…} with
 * {@code **Fix:**} alone on the line under it, the fix itself cut off
 * (photographed 2026-12-23). So the LCD, and ONLY the LCD, gets the
 * emphasis marks taken out. VIEW, the Ask transcript, History, Copy and
 * the OUT jack keep the answer exactly as the model wrote it.
 *
 * <p>{@link #plain} removes four things and rewrites nothing else:
 * <ul>
 * <li>{@code **x**} and {@code __x__} become {@code x};</li>
 * <li>a leading heading mark ({@code #} to {@code ######} and its space)
 * is dropped;</li>
 * <li>the ticks around an inline code span are dropped, and what was
 * between them is never touched;</li>
 * <li>list bullets stay.</li>
 * </ul>
 * A {@code *} or {@code _} that is not emphasis survives: inside a word
 * ({@code snake_case}, {@code a**b}), in a path or a glob
 * ({@code **}{@code /*.js}), in a code span. Single {@code *x*} and
 * {@code _x_} are left as written: a lone star is a glob or a product
 * far more often than it is italics in an error explanation. And
 * {@code __name__} around ONE identifier is left as written too: that is
 * how Python spells {@code __init__}, and showing {@code init} would be a
 * wrong name, where four underscores too many are only noise.
 *
 * <p>{@link #glance} then picks the rows. Blank lines and code-fence marks
 * take no row. A line that is only a label ({@code Fix:}) is joined to the
 * line under it. When the answer has two or more labelled sections
 * ({@code Diagnosis: …}, {@code Fix: …}) the LCD shows the first sentence
 * of each, one per row, so the fix is on the glass and not below it;
 * otherwise it shows the first rows as they come. The LCD itself ends a
 * row that is too wide in an ellipsis.
 */
final class KvasirLcdText {

    /** How many rows of an answer the verdict LCD shows. */
    static final int ROWS = 3;

    /** Where emphasis may open: after nothing, a space, or one of these. */
    private static final String BEFORE = "([{\"'\u201C\u2018\u00AB>\u2014\u2013-:|";
    /** Where emphasis may close: before nothing, a space, or one of these. */
    private static final String AFTER = ".,;:!?)]}\"'\u201D\u2019\u00BB\u2014\u2013-|\u2026";

    /** One to three words and a colon: {@code Fix:}, {@code Root cause:}. */
    private static final Pattern LABEL = Pattern.compile("^\\p{L}[\\p{L}\\p{N}]*(?: [\\p{L}\\p{N}]+){0,2}:");
    private static final int LABEL_MAX = 24;
    private static final Pattern BULLET = Pattern.compile("^[-*+] +");
    /** A list mark, bulleted or numbered: looked past to find a label, never removed for it. */
    private static final Pattern ITEM = Pattern.compile("^(?:[-*+]|\\d{1,3}[.)]) +");
    private static final Pattern IDENTIFIER = Pattern.compile("[\\p{L}\\p{N}_]+");

    private KvasirLcdText() {
    }

    /** The rows the LCD shows for this answer, joined with line ends. */
    static String glance(String answer) {
        if (answer == null) {
            return "";
        }
        List<String> lines = new ArrayList<>();
        boolean fenced = false;
        for (String raw : answer.replace("\r\n", "\n").split("\n", -1)) {
            String trimmed = raw.strip();
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                fenced = !fenced; // the mark takes no row; what it fences is code, shown as written
                continue;
            }
            if (trimmed.isEmpty()) {
                continue;
            }
            lines.add((fenced ? raw : plain(raw)).stripTrailing());
        }
        List<String> rows = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (labelOnly(line) && i + 1 < lines.size() && !labelOnly(lines.get(i + 1))) {
                // "Fix:" over its own text: one row, and the text is no longer a list item
                line = line.strip() + " " + BULLET.matcher(lines.get(++i).strip()).replaceFirst("");
            }
            rows.add(line);
        }
        List<String> sections = new ArrayList<>();
        for (String row : rows) {
            if (labelled(row)) {
                sections.add(section(row.strip()));
            }
        }
        List<String> shown = sections.size() >= 2 ? sections : rows;
        return String.join("\n", shown.subList(0, Math.min(ROWS, shown.size())));
    }

    /** Whether the line opens (after a list mark, if it has one) with a short label and a colon. */
    static boolean labelled(String line) {
        String t = ITEM.matcher(line.strip()).replaceFirst("");
        java.util.regex.Matcher m = LABEL.matcher(t);
        return m.find() && m.end() <= LABEL_MAX + 1
                && (m.end() == t.length() || t.charAt(m.end()) == ' ');
    }

    /** A label and nothing after it: the line a model writes above a section. */
    static boolean labelOnly(String line) {
        String t = ITEM.matcher(line.strip()).replaceFirst("");
        java.util.regex.Matcher m = LABEL.matcher(t);
        return m.find() && m.end() == t.length() && m.end() <= LABEL_MAX + 1;
    }

    /**
     * A labelled row cut to its label and the first sentence after it. The
     * sentence is looked for AFTER the label, so the full stop of a list
     * number ({@code 1. Fix: …}) is not taken for its end.
     */
    private static String section(String row) {
        java.util.regex.Matcher item = ITEM.matcher(row);
        int from = item.find() ? item.end() : 0;
        java.util.regex.Matcher label = LABEL.matcher(row.substring(from));
        int head = label.find() ? from + label.end() : from;
        return row.substring(0, head) + firstSentence(row.substring(head));
    }

    /**
     * Up to the first full stop, question mark or exclamation mark that
     * ends a sentence: one followed by a space and then anything but a
     * lower-case letter (so {@code e.g. this} and {@code v1.2} do not end
     * one). The whole text when there is no such place.
     */
    static String firstSentence(String text) {
        for (int i = 0; i < text.length() - 1; i++) {
            char c = text.charAt(i);
            if ((c == '.' || c == '!' || c == '?') && text.charAt(i + 1) == ' ') {
                int next = i + 1;
                while (next < text.length() && text.charAt(next) == ' ') {
                    next++;
                }
                if (next < text.length() && !Character.isLowerCase(text.codePointAt(next))) {
                    return text.substring(0, i + 1);
                }
            }
        }
        return text;
    }

    /** One line with its markdown emphasis, heading mark and code ticks removed. */
    static String plain(String line) {
        int n = line.length();
        boolean[] code = new boolean[n]; // a tick of a code span, or what is between two
        boolean[] drop = new boolean[n];
        markCodeSpans(line, code, drop);
        markHeading(line, drop);
        markEmphasis(line, '*', code, drop);
        markEmphasis(line, '_', code, drop);
        StringBuilder out = new StringBuilder(n);
        for (int i = 0; i < n; i++) {
            if (!drop[i]) {
                out.append(line.charAt(i));
            }
        }
        return out.toString();
    }

    /** A run of N ticks opens a span that the next run of exactly N closes. */
    private static void markCodeSpans(String line, boolean[] code, boolean[] drop) {
        int n = line.length();
        int i = 0;
        while (i < n) {
            if (line.charAt(i) != '`') {
                i++;
                continue;
            }
            int run = run(line, i);
            int close = -1;
            for (int j = i + run; j < n; j++) {
                if (line.charAt(j) == '`') {
                    int length = run(line, j);
                    if (length == run) {
                        close = j;
                        break;
                    }
                    j += length - 1;
                }
            }
            if (close < 0 || close == i + run) {
                i += run; // ticks that open nothing stay as written
                continue;
            }
            for (int k = i; k < close + run; k++) {
                code[k] = true;
                drop[k] = k < i + run || k >= close;
            }
            i = close + run;
        }
    }

    private static void markHeading(String line, boolean[] drop) {
        int n = line.length();
        int start = 0;
        while (start < n && start < 3 && line.charAt(start) == ' ') {
            start++;
        }
        int end = start;
        while (end < n && line.charAt(end) == '#') {
            end++;
        }
        int marks = end - start;
        if (marks < 1 || marks > 6 || end >= n || line.charAt(end) != ' ') {
            return; // "#include", "#1" and a bare "#" are not headings
        }
        while (end < n && line.charAt(end) == ' ') {
            end++;
        }
        for (int k = start; k < end; k++) {
            drop[k] = true;
        }
    }

    /**
     * Pairs of exactly two {@code mark}s around something: the opener
     * stands where a word may begin and is followed by text, the closer
     * follows text and stands where a word may end. Anything else (a mark
     * inside a word, a glob, a power operator, a pair with nothing to
     * close it) is left alone.
     */
    private static void markEmphasis(String line, char mark, boolean[] code, boolean[] drop) {
        int n = line.length();
        int i = 0;
        while (i < n) {
            if (!opens(line, i, mark, code)) {
                i += line.charAt(i) == mark ? run(line, i) : 1;
                continue;
            }
            int close = -1;
            for (int j = i + 3; j < n; j++) {
                if (closes(line, j, mark, code)) {
                    close = j;
                    break;
                }
            }
            if (close < 0) {
                i += 2;
                continue;
            }
            boolean oneIdentifier = mark == '_' && IDENTIFIER.matcher(line.substring(i + 2, close)).matches();
            if (!oneIdentifier) {
                drop[i] = true;
                drop[i + 1] = true;
                drop[close] = true;
                drop[close + 1] = true;
            }
            i = close + 2;
        }
    }

    private static boolean opens(String line, int i, char mark, boolean[] code) {
        int n = line.length();
        if (line.charAt(i) != mark || code[i] || run(line, i) != 2) {
            return false;
        }
        if (i > 0) {
            char prev = line.charAt(i - 1);
            if (!Character.isWhitespace(prev) && BEFORE.indexOf(prev) < 0) {
                return false;
            }
        }
        if (i + 2 >= n) {
            return false;
        }
        // a path may be bold ("**/health** fails"); a glob that opens the same
        // way ("**" + "/build/**") is told apart where it would have to close
        return !Character.isWhitespace(line.charAt(i + 2));
    }

    private static boolean closes(String line, int j, char mark, boolean[] code) {
        int n = line.length();
        if (line.charAt(j) != mark || code[j] || run(line, j) != 2 || line.charAt(j - 1) == mark) {
            return false;
        }
        char prev = line.charAt(j - 1);
        if (Character.isWhitespace(prev) || prev == '/' || prev == '\\') {
            return false;
        }
        if (j + 2 >= n) {
            return true;
        }
        char next = line.charAt(j + 2);
        return Character.isWhitespace(next) || AFTER.indexOf(next) >= 0;
    }

    /** How many of the character at {@code i} stand in a row from there. */
    private static int run(String line, int i) {
        char c = line.charAt(i);
        int end = i;
        while (end < line.length() && line.charAt(end) == c) {
            end++;
        }
        return end - i;
    }
}
