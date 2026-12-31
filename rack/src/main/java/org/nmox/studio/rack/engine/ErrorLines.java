package org.nmox.studio.rack.engine;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.nmox.studio.core.secrets.SecretShapes;

/**
 * Which lines of a failed run say what went wrong.
 *
 * <p>KVASIR is given five lines, and they were the first five of stderr.
 * Measured 2026-12-31 with one wrong discount and four test tools:
 * {@code node --test} and {@code go test} print a failure on stdout, so it
 * was given nothing; cargo's five were "Compiling" and "Finished"; and
 * Python's unittest had not yet come to the reason. So both streams are
 * read, the lines that name a cause go first, then those that name what
 * failed, and any other line of stderr only fills up.
 *
 * <p>It is still at most {@link #MOST} lines, which is what the consent
 * promises. The words are those of tools, which speak English whatever
 * the reader's language is.
 */
final class ErrorLines {

    /** What the consent dialog says: up to five. */
    static final int MOST = 5;
    /** A line of a log can be a whole bundle. */
    static final int LONGEST = 400;
    /** Read of a line; more than is told, so that a secret is known before the line is cut. */
    private static final int READ = 4 * LONGEST;
    /** Of each rank, while a run goes on: a long log costs no memory. */
    private static final int KEPT = 40;

    /** Names a cause: an error or exception by name, two values that differ, a place in a file with a message behind it. */
    private static final Pattern CAUSE = Pattern.compile("\\b\\w*(?:Error|Exception)\\b|\\b(?i:error|fatal|panicked|panic)\\b[\\s:\\[]"
            + "|\\b(?i:assert\\w*|expected|actual|received|want|undefined|unresolved)\\b|(?i:cannot find|not found|no such file|permission denied)"
            + "|!==?|^\\s*(?:left|right): |^\\s*\\S{1,200}\\.\\w{1,8}:\\d+(?::\\d+)?: ");
    /** Names what failed. */
    private static final Pattern FAILED = Pattern.compile("[\u2716\u2717\u2718\u2715\u00d7\u25cf]|\\bFAIL(?:ED|URE)?\\b|\\bnot ok\\b|\\b[Ff]ailed\\b");
    /** Says nothing by itself: a stack frame, a count, a heading, a line that only draws. */
    private static final Pattern EMPTY = Pattern.compile("^\\s*at .*|^\\s*[\u2139#] .*|^\\W*(?i:fail(?:ed|ures?|ing)?(?: tests?)?)\\W*$|^[^\\p{L}]*\\p{L}?[^\\p{L}\\d]*$");
    /** A test that passed, whatever its name says: "throws an Error on null" is no cause. */
    private static final Pattern PASSED = Pattern.compile("^\\s*(?:[\u2713\u2714\u221a\u2705]|ok\\b|PASS\\b|--- PASS\\b).*|.*(?:\\.\\.\\. ok|\\bPASSED)\\s*(?:\\[.{0,20}\\])?$");
    /** Says that something failed and leaves the reason to the lines before it. */
    private static final Pattern SUMMARY = Pattern.compile("(?i)\\b(?:tests?|command|script|task|process) failed\\b|\\bdue to \\d+ previous|\\bexit(?:ed)? (?:with )?(?:code|status)\\b");
    private static final Pattern COLOUR = Pattern.compile("\u001b\\[[0-9;]{0,20}[A-Za-z]");

    private enum Rank { CAUSE, FAILED, OTHER }

    /** A line and what it is worth. */
    record Weighed(Rank rank, String text, boolean err) {
    }

    /** One that was kept, and where in the run it stood. */
    record Line(int at, String text, boolean err) {
    }

    private final Map<Rank, List<Line>> kept = new EnumMap<>(Rank.class);
    private int read;

    /**
     * What one printed line is worth, or null for a line that tells nothing.
     * A line of stdout counts only if it names a cause or a failure. Apart
     * from {@link #keep}, because it is the work and needs no lock.
     */
    static Weighed weigh(String raw, boolean err) {
        String plain = COLOUR.matcher(cut(raw, READ)).replaceAll("").stripTrailing();
        // what was cut off is known here only, so a long line is made ready here
        String text = raw.length() > READ ? told(plain, true) : plain;
        if (text.isBlank() || PASSED.matcher(text).matches() || EMPTY.matcher(text).matches() && !text.contains("!=")) {
            return null;
        }
        Rank rank = SUMMARY.matcher(text).find() ? Rank.OTHER : CAUSE.matcher(text).find() ? Rank.CAUSE
                : FAILED.matcher(text).find() ? Rank.FAILED : Rank.OTHER;
        return rank == Rank.OTHER && !err ? null : new Weighed(rank, text, err);
    }

    void keep(Weighed line) {
        if (line == null) {
            return;
        }
        int at = read++;
        List<Line> same = kept.computeIfAbsent(line.rank(), r -> new ArrayList<>());
        if (same.size() < KEPT && same.stream().noneMatch(l -> l.text().equals(line.text()))) {
            same.add(new Line(at, line.text(), line.err()));
        }
    }

    /** The best of them, in the order they were printed: what failed, then why, then whatever else there is. */
    List<Line> best() {
        List<Line> chosen = new ArrayList<>();
        List<Line> failed = kept.getOrDefault(Rank.FAILED, List.of());
        take(chosen, failed, 1);
        take(chosen, kept.getOrDefault(Rank.CAUSE, List.of()), MOST);
        take(chosen, failed, MOST);
        take(chosen, kept.getOrDefault(Rank.OTHER, List.of()), MOST);
        chosen.sort(Comparator.comparingInt(Line::at));
        return chosen;
    }

    /** The best of lines that are on the tape already: a run of an earlier session. */
    static List<String> best(List<String> lines) {
        ErrorLines all = new ErrorLines();
        lines.forEach(line -> all.keep(weigh(line, true)));
        return all.best().stream().map(Line::text).toList();
    }

    /**
     * A line as somebody else may read it. The order is the point: a secret
     * is looked for first and the line is cut after, because half a key has
     * no shape to be known by.
     */
    static String told(String line) {
        return told(cut(line, READ), line.length() > READ);
    }

    /** The same; with more of the line behind it, its end may be such a half and is not told. */
    private static String told(String read, boolean more) {
        String clean = SecretShapes.takenOut(read);
        int most = more ? Math.min(LONGEST, Math.max(0, clean.length() - LONGEST)) : LONGEST;
        return clean.length() <= most ? clean : cut(clean, most) + "\u2026";
    }

    private static void take(List<Line> chosen, List<Line> from, int most) {
        int taken = 0;
        for (Line line : from) {
            if (chosen.size() == MOST || taken == most) {
                return;
            }
            if (!chosen.contains(line)) {
                chosen.add(line);
                taken++;
            }
        }
    }

    /** The first characters of it, never half of one. */
    private static String cut(String text, int most) {
        if (text.length() <= most) {
            return text;
        }
        return text.substring(0, most > 0 && Character.isHighSurrogate(text.charAt(most - 1)) ? most - 1 : most);
    }
}
