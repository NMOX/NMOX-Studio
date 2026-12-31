package org.nmox.studio.rack.engine;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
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
 * <p>Nothing is judged while the run goes on. Its beginning and its end are
 * kept, and only when it has failed are the secrets taken out of them, as one
 * text, because a private key lies across lines; then the lines are chosen.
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
    /** Kept of a run while it goes on, in characters: the first error of a build is near its start, that of a crash at its end. */
    private static final int BEGINNING = 64 * 1024;
    private static final int END = 128 * 1024;
    /** What a line costs beside its characters. */
    private static final int LINE = 48;

    /** Names a cause: an error or exception by name, two values that differ, a place in a file with a message behind it. */
    private static final Pattern CAUSE = Pattern.compile("\\b\\w*(?:Error|Exception)\\b|\\b(?i:error|fatal|panicked|panic)\\b[\\s:\\[]"
            + "|\\b(?i:assert\\w*|expected|actual|received|want|undefined|unresolved)\\b|(?i:cannot find|not found|no such file|permission denied)"
            + "|!==?|^\\s*(?:left|right): |^\\s*\\S{1,200}\\.\\w{1,8}:(?:\\d+(?::\\d+)?|\\[\\d+,\\d+\\]):? ");
    /** Names what failed. */
    private static final Pattern FAILED = Pattern.compile("[\u2716\u2717\u2718\u2715\u00d7\u25cf]|\\bFAIL(?:ED|URE)?\\b|\\bnot ok\\b|\\b[Ff]ailed\\b");
    /** How Maven and sbt begin a line that is one; what follows is judged by itself. */
    private static final Pattern LEVEL = Pattern.compile("^\\[(?i:(error|fatal)|warn(?:ing)?|info)\\]\\s*");
    /** Says nothing by itself: a stack frame, a count, a heading, a test that begins, a line that only draws. */
    private static final Pattern EMPTY = Pattern.compile("^\\s*at .*|^\\s*[\u2139#] .*|^\\W*(?i:fail(?:ed|ures?|ing)?(?: tests?)?)\\W*$"
            + "|^\\s*\u25cf Console\\s*$|^=== (?:RUN|PAUSE|CONT|NAME)\\b.*|^(?:BUILD FAILURE|COMPILATION ERROR)\\W*$"
            + "|^(?:-> )?\\[Help \\d+\\].*|^(?:To see the full stack trace|Re-run Maven|For more information about the errors|See ).*"
            + "|^[^\\p{L}]*+\\p{L}?+[^\\p{L}\\d]*+$");
    /** A line of a key whose first line was not seen. */
    private static final Pattern KEY = Pattern.compile("^\\s*[A-Za-z0-9+/]{40,}={0,2}\\s*$");
    /** A test that passed, whatever its name says: "throws an Error on null" is no cause. */
    private static final Pattern PASSED = Pattern.compile("^\\s*(?:[\u2713\u2714\u221a\u2705]|ok\\b|PASS\\b|--- PASS\\b|\\(pass\\)|Passed )"
            + ".*|^Test Case '.*' passed\\b.*|.*(?:\\.\\.\\. ok|\\bPASSED)\\s*(?:\\[.{0,20}\\]|\\(.{0,20}\\))?$");
    /** Says that something failed and leaves the reason to the lines before it. */
    private static final Pattern SUMMARY = Pattern.compile("(?i)\\b(?:tests?|command|script|task|process) failed\\b|\\bdue to \\d+ previous|\\bexit(?:ed)? (?:with )?(?:code|status)\\b"
            + "|^npm (?:err!|error) (?:code (?:ELIFECYCLE|\\d+)|errno|path|command|workspace|location|lifecycle|a complete log)\\b|^Tests run:");
    private static final Pattern COLOUR = Pattern.compile("\u001b\\[[0-9;]{0,20}[A-Za-z]");
    private static final Pattern NUMBER = Pattern.compile("\\d+");

    private enum Rank { CAUSE, FAILED, OTHER }

    /** One printed line, and where in the run it stood. */
    private record Line(int at, String text, boolean err) {
    }

    private final List<Line> beginning = new ArrayList<>();
    private final Deque<Line> end = new ArrayDeque<>();
    private int beginningSize;
    private int endSize;
    private int read;
    private boolean someAreGone;

    /**
     * A line as it is kept. Apart from {@link #keep}, because a long line is
     * work and needs no lock: it is cut, so its secrets go before that.
     */
    static String kept(String raw) {
        if (raw.length() <= READ) {
            return raw;
        }
        String clean = SecretShapes.takenOut(plain(cut(raw, READ)));
        // the end of what was read may be half a secret, which has no shape to be known by
        return shorter(clean, Math.min(LONGEST, Math.max(0, clean.length() - LONGEST)));
    }

    /** Keeps what {@link #kept} made of a line. */
    void keep(String text, boolean err) {
        Line line = new Line(read++, text, err);
        int size = text.length() + LINE;
        if (end.isEmpty() && beginningSize + size <= BEGINNING) {
            beginning.add(line);
            beginningSize += size;
            return;
        }
        end.addLast(line);
        endSize += size;
        while (endSize > END) {
            endSize -= end.removeFirst().text().length() + LINE;
            someAreGone = true;
        }
    }

    /**
     * The lines that say why, as somebody else may read them and in the order
     * they were printed: what failed, then why, then whatever else there is.
     * This is the work; call it outside a lock that others wait for.
     */
    List<String> best() {
        List<Line> clean = new ArrayList<>();
        if (someAreGone) {
            // two texts then, and what a name before the gap belongs to is not known
            clean.addAll(clean(beginning, 0));
            clean.addAll(clean(List.copyOf(end), 1));
        } else {
            List<Line> all = new ArrayList<>(beginning);
            all.addAll(end);
            clean.addAll(clean(all, 0));
        }
        clean.sort(Comparator.comparingInt(Line::at));

        Map<Rank, List<Line>> ranked = new EnumMap<>(Rank.class);
        Set<String> seen = new HashSet<>();
        for (Line line : clean) {
            Rank rank = rank(line);
            if (rank != null && seen.add(line.text())) {
                ranked.computeIfAbsent(rank, r -> new ArrayList<>()).add(line);
            }
        }
        List<Line> chosen = new ArrayList<>();
        List<Line> failed = ranked.getOrDefault(Rank.FAILED, List.of());
        chosen.addAll(failed.subList(0, Math.min(1, failed.size())));
        take(chosen, ranked.getOrDefault(Rank.CAUSE, List.of()));
        take(chosen, failed);
        take(chosen, ranked.getOrDefault(Rank.OTHER, List.of()));
        chosen.sort(Comparator.comparingInt(Line::at));
        return chosen.stream().map(line -> shorter(line.text(), LONGEST)).toList();
    }

    /** The best of lines that are on the tape already: a run of an earlier session. */
    static List<String> best(List<String> lines) {
        ErrorLines all = new ErrorLines();
        lines.forEach(line -> all.keep(kept(line), true));
        return all.best();
    }

    /**
     * Lines as somebody else may read them, whoever chose them. The order is
     * the point: a secret is looked for first, in all of them as one text, and
     * a line is cut after.
     */
    static List<String> told(List<String> lines) {
        return SecretShapes.takenOut(lines.stream().map(line -> plain(kept(line))).toList()).stream()
                .filter(line -> !line.isBlank()).map(line -> shorter(line, LONGEST)).toList();
    }

    /** What a line of the run is worth, or null for one that tells nothing. A line of stdout counts only if it names a cause or a failure. */
    private static Rank rank(Line line) {
        Matcher level = LEVEL.matcher(line.text());
        boolean named = level.find();
        String text = named ? line.text().substring(level.end()) : line.text();
        if (text.replace("[redacted]", "").isBlank() || KEY.matcher(text).matches() || PASSED.matcher(text).matches()
                || EMPTY.matcher(text).matches() && !text.contains("!=")) {
            return null;
        }
        Rank rank = SUMMARY.matcher(text).find() ? Rank.OTHER : CAUSE.matcher(text).find() ? Rank.CAUSE
                : FAILED.matcher(text).find() ? Rank.FAILED : named && level.group(1) != null ? Rank.CAUSE : Rank.OTHER;
        return rank == Rank.OTHER && !line.err() ? null : rank;
    }

    /** Each stream is a text of its own: a line of the other one may stand in the middle of a key. */
    private static List<Line> clean(List<Line> lines, int skipped) {
        List<Line> clean = new ArrayList<>();
        for (boolean err : new boolean[]{true, false}) {
            List<Line> own = lines.stream().filter(line -> line.err() == err).skip(skipped).toList();
            List<String> texts = SecretShapes.takenOut(own.stream().map(line -> plain(line.text())).toList());
            for (int i = 0; i < own.size(); i++) {
                clean.add(new Line(own.get(i).at(), texts.get(i), err));
            }
        }
        return clean;
    }

    /**
     * Fills up from both ends in turn, because a compiler's first error is
     * the one that matters and a crash is the last. Lines that differ in
     * their numbers only are one line at first: a server's sixty "404 not
     * found" would leave no place for why it stopped.
     */
    private static void take(List<Line> chosen, List<Line> from) {
        Set<String> looks = new HashSet<>();
        for (boolean everyLook : new boolean[]{false, true}) {
            for (int i = 0; i < from.size() && chosen.size() < MOST; i++) {
                Line line = from.get(i % 2 == 0 ? i / 2 : from.size() - 1 - i / 2);
                if (!chosen.contains(line) && (looks.add(NUMBER.matcher(line.text()).replaceAll("#")) || everyLook)) {
                    chosen.add(line);
                }
            }
        }
    }

    private static String plain(String text) {
        return COLOUR.matcher(text).replaceAll("").stripTrailing();
    }

    private static String shorter(String text, int most) {
        return text.length() <= most ? text : cut(text, most) + "\u2026";
    }

    /** The first characters of it, never half of one. */
    private static String cut(String text, int most) {
        if (text.length() <= most) {
            return text;
        }
        return text.substring(0, most > 0 && Character.isHighSurrogate(text.charAt(most - 1)) ? most - 1 : most);
    }
}
