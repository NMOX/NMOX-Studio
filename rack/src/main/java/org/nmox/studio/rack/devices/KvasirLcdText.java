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
 * take no row. A line that is only a label ({@code Fix:}, {@code ## Fix})
 * is joined to the line under it. When the answer has two or more labelled sections
 * ({@code Diagnosis: …}, {@code Fix: …}) the LCD shows the first sentence
 * of each, so the fix is on the glass and not below it, and the third row
 * takes the end of a sentence that is too wide for its own;
 * otherwise it shows the first rows as they come. The LCD itself ends a
 * row that is too wide in an ellipsis.
 *
 * <p>"Plain-text sink" is the display's doing, not this class's: nothing
 * here removes HTML. The glass paints characters, and the tooltip that
 * shows a cut row whole refuses markup at the component
 * ({@code LcdDisplay.createToolTip} and {@code getToolTipText}, held by
 * {@code LcdTooltipPlainTest}). Until 2026-12-23 that tooltip rendered an
 * answer beginning {@code <html>} and fetched its images.
 *
 * <p>{@link #glance} reads the head of an answer and no more: its first
 * {@link #MAX_CHARS} characters, each line to {@link #MAX_LINE_CHARS}. A
 * labelled section that begins past that is not looked for.
 */
final class KvasirLcdText {

    /** How many rows of an answer the verdict LCD shows. */
    static final int ROWS = 3;
    /** How much of an answer {@link #glance} reads: its first 16,384 characters. */
    static final int MAX_CHARS = 16_384;
    /** How much of one line {@link #glance} reads: a row shows about sixty characters. */
    static final int MAX_LINE_CHARS = 2_000;

    /** Where emphasis may open: after nothing, a space, or one of these. */
    private static final String BEFORE = "([{\"'\u201C\u2018\u00AB>\u2014\u2013-:|";
    /** Where emphasis may close: before nothing, a space, or one of these. */
    private static final String AFTER = ".,;:!?)]}\"'\u201D\u2019\u00BB\u2014\u2013-|\u2026";

    /** One to three words, as every script writes them: a vowel sign of Hindi is a combining mark, not a letter. */
    private static final String WORDS = "\\p{L}[\\p{L}\\p{M}\\p{N}\\uE000]*(?: [\\p{L}\\p{M}\\p{N}]+){0,2}";
    /**
     * Those words and a colon: {@code Fix:}, {@code Root cause:}. French sets
     * a space before the colon, and Chinese has a colon of its own with no
     * space after it.
     */
    private static final Pattern LABEL = Pattern.compile("^" + WORDS + "(?:[ \\u00A0\\u202F]?:|\\uFF1A)");
    /**
     * A label written as a heading or as a bold line of its own, with no colon:
     * {@code ## Fix}, {@code **Fix**}. One bold line alone is no title: it is
     * the command to run or the name that matters ({@code **npm install**}).
     */
    private static final Pattern TITLE = Pattern.compile("^(?:#{1,6} +.*|\\*\\*[^*]+\\*\\*|__[^_]+__)$");
    /** The English word a model adds to a heading of another language: {@code ## निदान (Diagnosis)}. */
    private static final Pattern HEADING = Pattern.compile("^#{1,6} +.*");
    private static final Pattern GLOSS = Pattern.compile(" \\([^()]*\\)$");
    /**
     * A line that is a title may be longer than a label in running text:
     * Vietnamese writes a space between syllables, and its "most likely
     * cause" is six words.
     */
    private static final Pattern TITLE_WORDS = Pattern.compile("^\\p{L}[\\p{L}\\p{M}\\p{N}]*(?: [\\p{L}\\p{M}\\p{N}]+){0,6}$");
    private static final Pattern SHORT_TITLE = Pattern.compile("^" + WORDS + "$");
    private static final int TITLE_MAX = 40;
    /** Stands for a space inside a title while the rows are chosen, so that the title is one word of a label. */
    private static final char JOINT = '\uE000';
    /** The colon a title ends in, which may stand after its gloss: {@code **निदान (क्या गलत हुआ):**}. */
    private static final Pattern TITLE_COLON = Pattern.compile("[ \\u00A0\\u202F]?[:\\uFF1A]$");
    private static final int LABEL_MAX = 24;
    private static final Pattern BULLET = Pattern.compile("^[-*+] +");
    /** A list mark, bulleted or numbered: looked past to find a label, never removed for it. */
    private static final Pattern ITEM = Pattern.compile("^(?:[-*+]|\\d{1,3}[.)]) +");
    /** The first two steps of a numbered list. */
    private static final Pattern FIRST = Pattern.compile("^1[.)] +");
    private static final Pattern SECOND = Pattern.compile("(?:^| )2[.)] ");
    private static final Pattern IDENTIFIER = Pattern.compile("[\\p{L}\\p{N}_]+");

    private KvasirLcdText() {
    }

    /** The rows the LCD shows for this answer, joined with line ends. */
    static String glance(String answer) {
        if (answer == null) {
            return "";
        }
        // Only the head of the answer is read: three rows of a faceplate
        // cannot show more of it, and the answer may be megabytes (the cap
        // on a response is 8 MB). Measured 2026-12-23, before this bound and
        // the single pass in markEmphasis: 200 kB of "**a " on one line held
        // the consult lane for 12 s, and 1 MB did not finish in 20 s.
        String head = answer.length() > MAX_CHARS ? answer.substring(0, MAX_CHARS) : answer;
        List<String> lines = new ArrayList<>();
        List<String> bold = new ArrayList<>(); // for each line, what it says as a title; null where it is none
        boolean headed = false;
        boolean fenced = false;
        for (String whole : head.replace("\r\n", "\n").split("\n", -1)) {
            String raw = whole.length() > MAX_LINE_CHARS ? whole.substring(0, MAX_LINE_CHARS) : whole;
            String trimmed = raw.strip();
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                fenced = !fenced; // the mark takes no row; what it fences is code, shown as written
                continue;
            }
            if (trimmed.isEmpty()) {
                continue;
            }
            String line = (fenced ? raw : plain(raw)).stripTrailing();
            String named = TITLE_COLON.matcher(line.strip()).replaceFirst("");
            String words = GLOSS.matcher(named).replaceFirst("");
            boolean title = !fenced && TITLE.matcher(trimmed).matches()
                    && words.length() <= TITLE_MAX && TITLE_WORDS.matcher(words).matches();
            String colon = line.strip().substring(named.length());
            // a short heading is a title, and so is a bold line that ends in a colon; a long
            // heading alone is a sentence, and a title only beside another title
            boolean heading = title && (!colon.isEmpty()
                    || HEADING.matcher(trimmed).matches() && words.length() <= LABEL_MAX && SHORT_TITLE.matcher(words).matches());
            words = words.replace(' ', JOINT) + (colon.isEmpty() ? ":" : colon);
            headed |= heading;
            lines.add(heading ? words : line);
            bold.add(title && !heading ? words : null);
        }
        if (headed || bold.stream().filter(java.util.Objects::nonNull).count() > 1) {
            for (int i = 0; i < lines.size(); i++) {
                lines.set(i, bold.get(i) == null ? lines.get(i) : bold.get(i));
            }
        }
        List<String> rows = new ArrayList<>();
        java.util.Set<Integer> listed = new java.util.HashSet<>(); // rows whose text stood under its label as a list's first step
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (labelOnly(line) && i + 1 < lines.size() && !labelOnly(lines.get(i + 1))) {
                // "Fix:" over its own text: one row, and the text is no longer a list item
                String under = lines.get(++i).strip();
                if (FIRST.matcher(under).find()) {
                    listed.add(rows.size());
                }
                line = line.strip() + " " + BULLET.matcher(under).replaceFirst("");
            }
            rows.add(line);
        }
        List<String> sections = new ArrayList<>();
        boolean own = false; // a section that is no item of a list: the items after it are its steps
        for (int i = 0; i < rows.size(); i++) {
            String row = rows.get(i);
            boolean step = ITEM.matcher(row.strip()).find();
            if (labelled(row) && !(own && step)) {
                boolean list = listed.contains(i) || SECOND.matcher(row).find()
                        || i + 1 < rows.size() && rows.get(i + 1).strip().matches("2[.)] .*");
                sections.add(section(row.strip(), list));
                own |= !step;
            }
        }
        List<String> shown = sections.size() >= 2 ? overSpareRows(sections) : rows;
        return String.join("\n", shown.subList(0, Math.min(ROWS, shown.size()))).replace(JOINT, ' ');
    }

    /**
     * Two sections leave a row of the glass empty while the diagnosis ends
     * in an ellipsis: a section too wide for its row goes on in the next one
     * while there is a row to spare. The last one first: that is the fix, and
     * what to do is worth more than the rest of what went wrong.
     */
    private static List<String> overSpareRows(List<String> sections) {
        java.util.LinkedList<String> out = new java.util.LinkedList<>();
        int spare = ROWS - sections.size();
        for (String section : sections.reversed()) {
            int cut = spare > 0 && columns(section) > KvasirDevice.LCD_COLUMNS ? rowEnd(section) : -1;
            if (cut > 0) {
                out.addFirst(section.substring(cut).stripLeading());
                out.addFirst(section.substring(0, cut));
                spare--;
            } else {
                out.addFirst(section);
            }
        }
        return out;
    }

    /** Where the first row of a wide section ends: at a space, or beside an ideograph, which needs none; never right after the label. */
    private static int rowEnd(String section) {
        java.util.regex.Matcher item = ITEM.matcher(section);
        int text = item.find() ? item.end() : 0;
        java.util.regex.Matcher label = LABEL.matcher(section.substring(text));
        text += label.find() ? label.end() + 1 : 1;
        int end = -1;
        int used = 0;
        for (int i = 0; i < section.length() && used <= KvasirDevice.LCD_COLUMNS; i++) {
            char c = section.charAt(i);
            if (i >= text && (c == ' ' || ideograph(c) || wide(section.charAt(i - 1)) && !wide(c) && Character.isLetterOrDigit(c))) {
                end = i;
            }
            used += wide(c) ? 2 : 1;
        }
        return end;
    }

    /** How many columns of the glass a text takes: the characters of Chinese, Japanese and Korean take two. */
    static int columns(String text) {
        return text.length() + (int) text.chars().filter(c -> wide((char) c)).count();
    }

    private static boolean wide(char c) {
        return c >= '\u1100' && c <= '\u115F' || c >= '\u2E80' && c <= '\uA4CF' || c >= '\uAC00' && c <= '\uD7A3'
                || c >= '\uF900' && c <= '\uFAFF' || c >= '\uFF00' && c <= '\uFF60';
    }

    /** A wide character that may open a row: a word's, not a full stop's or a comma's. */
    private static boolean ideograph(char c) {
        return wide(c) && Character.isLetter(c);
    }

    private static int labelMax(String line) {
        return line.indexOf(JOINT) >= 0 ? TITLE_MAX : LABEL_MAX;
    }

    /** Whether the line opens (after a list mark, if it has one) with a short label and a colon. */
    static boolean labelled(String line) {
        String t = ITEM.matcher(line.strip()).replaceFirst("");
        java.util.regex.Matcher m = LABEL.matcher(t);
        return m.find() && m.end() <= labelMax(t) + 1
                && (m.end() == t.length() || t.charAt(m.end()) == ' ' || t.charAt(m.end() - 1) == '\uFF1A');
    }

    /** A label and nothing after it: the line a model writes above a section. */
    static boolean labelOnly(String line) {
        String t = ITEM.matcher(line.strip()).replaceFirst("");
        java.util.regex.Matcher m = LABEL.matcher(t);
        return m.find() && m.end() == t.length() && m.end() <= labelMax(t) + 1;
    }

    /**
     * A labelled row cut to its label and the first sentence after it. The
     * sentence is looked for AFTER the label, so the full stop of a list
     * number ({@code 1. Fix: …}) is not taken for its end. A number after
     * the label goes only where a list begins: in {@code Exit code: 1. The
     * test failed.} it is the answer.
     */
    private static String section(String row, boolean list) {
        java.util.regex.Matcher item = ITEM.matcher(row);
        int from = item.find() ? item.end() : 0;
        java.util.regex.Matcher label = LABEL.matcher(row.substring(from));
        int head = label.find() ? from + label.end() : from;
        // "Fix: 1. Run it again." is the first step of a list: its number is not the sentence
        String text = BULLET.matcher(row.substring(head).strip()).replaceFirst("");
        text = list ? FIRST.matcher(text).replaceFirst("") : text;
        return text.isEmpty() ? row.substring(0, head) : row.substring(0, head) + " " + firstSentence(text);
    }

    /**
     * Up to the first full stop, question mark or exclamation mark that
     * ends a sentence: one followed by a space and then anything but a
     * lower-case letter (so {@code e.g. this} and {@code v1.2} do not end
     * one). The full stops of Chinese and Hindi end one wherever they stand.
     * The whole text when there is no such place.
     */
    static String firstSentence(String text) {
        for (int i = 0; i < text.length() - 1; i++) {
            char c = text.charAt(i);
            if ("\u3002\uFF01\uFF1F\u0964".indexOf(c) >= 0) {
                return text.substring(0, i + 1);
            }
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

    /**
     * One line with its markdown emphasis, heading mark and code ticks
     * removed. The emphasis and heading scans read the line once, front to
     * back; the code-span scan re-reads only for a tick run whose length
     * has no partner, which a line of {@link #MAX_LINE_CHARS} bounds. (A
     * {@code CharSequence} so a test can count the reads.)
     */
    static String plain(CharSequence line) {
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
    private static void markCodeSpans(CharSequence line, boolean[] code, boolean[] drop) {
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

    private static void markHeading(CharSequence line, boolean[] drop) {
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
    private static void markEmphasis(CharSequence line, char mark, boolean[] code, boolean[] drop) {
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
                // Whether a place closes is a fact about that place, not
                // about the opener looking for it. None from here to the
                // end means none for any later opener either, so the scan
                // is over. (It used to go on to the next opener and read to
                // the end again: quadratic in a line of unclosed pairs.)
                return;
            }
            boolean oneIdentifier = mark == '_' && IDENTIFIER.matcher(line.subSequence(i + 2, close)).matches();
            if (!oneIdentifier) {
                drop[i] = true;
                drop[i + 1] = true;
                drop[close] = true;
                drop[close + 1] = true;
            }
            i = close + 2;
        }
    }

    private static boolean opens(CharSequence line, int i, char mark, boolean[] code) {
        int n = line.length();
        if (line.charAt(i) != mark || code[i] || !exactlyTwo(line, i)) {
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

    private static boolean closes(CharSequence line, int j, char mark, boolean[] code) {
        int n = line.length();
        if (line.charAt(j) != mark || code[j] || line.charAt(j - 1) == mark || !exactlyTwo(line, j)) {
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

    /**
     * Whether the character at {@code i} stands exactly twice from there:
     * the same question as {@code run(line, i) == 2}, asked by reading at
     * most three characters. Counting the whole run at every place inside a
     * long run of marks is quadratic in the run.
     */
    private static boolean exactlyTwo(CharSequence line, int i) {
        int n = line.length();
        char c = line.charAt(i);
        return i + 1 < n && line.charAt(i + 1) == c && (i + 2 >= n || line.charAt(i + 2) != c);
    }

    /** How many of the character at {@code i} stand in a row from there. */
    private static int run(CharSequence line, int i) {
        char c = line.charAt(i);
        int end = i;
        while (end < line.length() && line.charAt(end) == c) {
            end++;
        }
        return end - i;
    }
}
