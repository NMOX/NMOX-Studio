package org.nmox.studio.ui.report;

import org.nmox.studio.core.secrets.SecretShapes;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Report a Problem, the pure half: what a useful bug report carries
 * (version, OS, Java, the log's tail) and what it must never carry (the
 * user's home path and name, anything shaped like a credential). The
 * product composes the body, SHOWS it in full, and hands it to the user
 * — it never sends anything: the GitHub new-issue page opens with the
 * body pre-filled, and the user presses Submit there, or copies it.
 *
 * <p>Bounded twice: the log tail is the LAST {@code maxLines} lines,
 * and a body that would push the new-issue URL past GitHub's limit loses
 * the OLDEST lines of the log, with a line that says so, while the full
 * text stays on the clipboard path. (Until 3.24.14 it was cut from the end:
 * what went first was the error the report was about.)
 */
public final class ProblemReport {

    /** The repository's new-issue page. */
    public static final String NEW_ISSUE = "https://github.com/NMOX/NMOX-Studio/issues/new";
    /** Log lines kept from the end of messages.log. */
    public static final int MAX_LOG_LINES = 40;
    /** Longest URL we hand to a browser (GitHub refuses around 8k). */
    public static final int MAX_URL_CHARS = 7_500;
    /** What both kinds of clipping say, and what {@link #clipped} looks for. */
    private static final String TO_FIT = "to fit the issue URL \u2014 paste the copied report for the rest]";
    private static final String CLIP_MARKER = "\n\n[log tail clipped " + TO_FIT;
    private static final String OLDER_LEFT_OUT = "[older lines left out " + TO_FIT + "\n";
    private static final String LOG_START = "\n**Log tail** (redacted \u2014 paths under your home show as ~)\n\n```\n";
    private static final String BEFORE_START = "\n**The session before** (the end of its log, redacted)\n\n```\n";
    private static final String BROKEN_START = "\n**The session before, which did not close properly** (the end of its log, redacted)\n\n```\n";
    /** ... and the bundles among them once more, each in a line of its own. */
    private static final String BUNDLE = "INFO [org.netbeans.core.netigso.Netigso]: bundle ";
    /** Lines under a record that are no stack trace: the platform lists its modules so, more than 300 of them at each start. */
    static final int MAX_LISTED = 3;
    /** What is kept of an error that stands before the lines that are shown. */
    static final int MAX_ERROR_LINES = 14;
    /** Frames of one stack trace that are kept: the rest would push the next error out of the tail. */
    static final int MAX_FRAMES = 6;
    /** ... and so many of our own, wherever they stand: the first six are often all the JDK's. */
    static final int MAX_OWN_FRAMES = 4;
    private static final String OWN_FRAME = "org.nmox.";
    /** A log line longer than this is cut: one of them would fill the whole address. */
    static final int MAX_LINE_CHARS = 400;

    /** An address of a person. {@code git@host} is not one, and neither are {@code package@1.2.3} and {@code logo@home.png}. */
    private static final Pattern EMAIL = Pattern.compile(
            "(?<![\\w.+-])(?!git@)[\\w.+-]++(?:@|%40)[A-Za-z][\\w.-]*\\.(?!(?:png|jpe?g|gif|svg|webp|js|ts|css|json|html)\\b)[A-Za-z]{2,}\\b");
    private static final Pattern FRAME = Pattern.compile("\\s+at [^\\s(]+\\(.*\\).*|\\s+at .+:\\d+(?::\\d+)?\\)?");

    /** A line that belongs to the trace above it. */
    private static final Pattern OF_A_TRACE = Pattern.compile("\\s+at |\\t\\[\\d+ more frames\\]|\\s*\\.\\.\\. \\d+ more|\\[catch\\]|Caused(?: by)?: |\\s+Suppressed: ");
    private static final Pattern RECORD = Pattern.compile("[A-Z]{4,} \\[");

    private ProblemReport() {
    }

    /**
     * What the report says about the session before this one; each part is
     * redacted already, and empty where there is nothing to tell.
     *
     * @param broken whether it ended in a crash, a kill or a power cut
     * @param log the end of its log, or only its last error when it ended well
     * @param crash the head of the file the crashing JVM wrote
     */
    record Before(boolean broken, String log, String crash) {

        static final Before NOTHING = new Before(false, "", "");
    }

    /**
     * The last {@code maxLines} NON-BLANK lines of a log, in order — blank
     * lines never eat the budget, and neither does one long stack trace: its
     * first frames stay and the rest are one line with their number.
     */
    public static String tail(String log, int maxLines) {
        if (log == null || log.isBlank() || maxLines <= 0) {
            return "";
        }
        List<String> lines = foldLists(foldFrames(log.split("\\R"))).stream().filter(line -> !line.isBlank()).toList();
        if (lines.size() <= maxLines) {
            return String.join("\n", lines);
        }
        List<String> error = lastError(lines);
        int first = lines.size() - maxLines;
        int at = error.isEmpty() ? -1 : java.util.Collections.lastIndexOfSubList(lines, error);
        if (at < 0 || at >= first || error.size() + 1 >= maxLines) {
            return String.join("\n", lines.subList(first, lines.size()));
        }
        // what the report is about would be the first thing to go
        List<String> kept = new ArrayList<>(error);
        int rest = Math.max(lines.size() - (maxLines - error.size() - 1), at + error.size());
        if (rest > at + error.size()) {
            kept.add("[" + (rest - at - error.size()) + " lines left out]");
        }
        kept.addAll(lines.subList(rest, lines.size()));
        return String.join("\n", kept);
    }

    /**
     * The last error of a log with its stack trace, empty when it holds none;
     * called on text that is redacted. Something less than an error is taken
     * only where there is no error: a good deal is logged with a trace.
     */
    static String lastError(String log) {
        return String.join("\n", lastError(foldLists(foldFrames(log.split("\\R"))).stream().filter(line -> !line.isBlank()).toList()));
    }

    private static List<String> lastError(List<String> lines) {
        List<String> last = lastTrace(lines);
        List<String> trace = last;
        List<String> before = lines;
        while (!trace.isEmpty() && !trace.get(0).startsWith("SEVERE [")) {
            before = before.subList(0, java.util.Collections.lastIndexOfSubList(before, trace));
            trace = lastTrace(before);
        }
        return trace.isEmpty() ? last : trace;
    }

    private static List<String> lastTrace(List<String> lines) {
        int end = lines.size() - 1;
        while (end >= 0 && !FRAME.matcher(lines.get(end)).matches()) {
            end--;
        }
        int start = end;
        while (start >= 0 && OF_A_TRACE.matcher(lines.get(start)).lookingAt()) {
            start--;
        }
        if (end < 0 || start < 0) {
            return List.of();
        }
        while (end + 1 < lines.size() && OF_A_TRACE.matcher(lines.get(end + 1)).lookingAt()) {
            end++; // the line that says how many frames were left out
        }
        if (start > 0 && RECORD.matcher(lines.get(start - 1)).lookingAt() && !RECORD.matcher(lines.get(start)).lookingAt()) {
            start--; // what was being done stands a line above what went wrong
        }
        return lines.subList(start, Math.min(end + 1, start + MAX_ERROR_LINES));
    }

    /** A list in the log, cut to its first lines and their number. */
    private static List<String> foldLists(List<String> lines) {
        List<String> folded = new ArrayList<>();
        int listed = 0;
        for (String line : lines) {
            boolean item = line.startsWith(BUNDLE) || line.startsWith("\t") && !OF_A_TRACE.matcher(line).lookingAt();
            if (!item && listed > MAX_LISTED) {
                folded.add("\t[" + (listed - MAX_LISTED) + " more lines]");
            }
            listed = item ? listed + 1 : 0;
            if (listed <= MAX_LISTED) {
                folded.add(line);
            }
        }
        if (listed > MAX_LISTED) {
            folded.add("\t[" + (listed - MAX_LISTED) + " more lines]");
        }
        return folded;
    }

    private static List<String> foldFrames(String[] lines) {
        List<String> folded = new ArrayList<>();
        int frames = 0;
        int own = 0;
        int left = 0;
        for (String line : lines) {
            boolean frame = FRAME.matcher(line).matches();
            boolean ours = frame && line.contains(OWN_FRAME);
            frames = frame ? frames + 1 : 0;
            own = !frame ? 0 : ours ? own + 1 : own;
            if (frames > MAX_FRAMES && !(ours && own <= MAX_OWN_FRAMES)) {
                left++;
                continue;
            }
            left = moreFrames(folded, left);
            folded.add(line);
        }
        moreFrames(folded, left);
        return folded;
    }

    /** Says how many frames were left out here, and starts counting again. */
    private static int moreFrames(List<String> folded, int left) {
        if (left > 0) {
            folded.add("\t[" + left + " more frames]");
        }
        return 0;
    }

    /**
     * The end of a log as a report carries it. The order is the point: a
     * secret is looked for in the whole text, and only then is it cut. Half
     * a private key, or a value without its name, has no shape to be known by.
     */
    static String logPart(String log, String home, String user) {
        return shortLines(tail(redact(log, home, user), MAX_LOG_LINES));
    }

    /** The error lines of a failed run, read as one text for the same reason, each cut to a line's length. */
    static List<String> errorPart(List<String> lines, String home, String user) {
        return shortLines(redact(String.join("\n", lines), home, user)).lines().toList();
    }

    /**
     * The lines, each no longer than {@link #MAX_LINE_CHARS}. Called on text
     * that is redacted already: a secret cut in half would no longer have
     * the shape it is known by.
     */
    static String shortLines(String text) {
        return text.lines().map(line -> line.length() <= MAX_LINE_CHARS ? line
                : line.substring(0, line.offsetByCodePoints(0, line.codePointCount(0, MAX_LINE_CHARS))) + "\u2026")
                .collect(java.util.stream.Collectors.joining("\n"));
    }

    /**
     * Strips the user's identity and anything credential-shaped: the home
     * directory becomes {@code ~} however it is spelled (a log also writes
     * it as an address, with forward slashes or escaped), the login becomes
     * {@code <user>}, a mail address {@code <email>}, and a secret-shaped
     * token {@code [redacted]}.
     */
    public static String redact(String text, String home, String user) {
        if (text == null) {
            return "";
        }
        String out = text;
        if (home != null && !home.isBlank()) {
            // a Windows path is the same path in any case; a POSIX one is not
            int flags = home.indexOf('\\') >= 0 ? Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE : 0;
            for (String spelled : spellings(home)) {
                out = Pattern.compile(Pattern.quote(spelled), flags).matcher(out).replaceAll("~");
            }
            int folder = home.lastIndexOf('\\');
            if (folder > 0) {
                // the short name Windows gives the same folder, C:\Users\SOMEON~1, is six letters of it
                for (String spelled : spellings(home.substring(0, folder + 1))) {
                    out = Pattern.compile(Pattern.quote(spelled) + "[^\\\\/:\\s\"]{1,6}~\\d", flags).matcher(out).replaceAll("~");
                }
            }
        }
        out = SecretShapes.takenOut(out);
        out = EMAIL.matcher(out).replaceAll("<email>");
        if (user != null && user.length() >= 3) {
            // as a word: a login called "dev" is not in "developer"
            out = Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(user) + "(?![\\p{L}\\p{N}])")
                    .matcher(out).replaceAll("<user>");
        }
        return out;
    }

    /** Every way a log writes one folder, longest first. */
    private static List<String> spellings(String home) {
        String forward = home.replace('\\', '/');
        String address = URLEncoder.encode(forward, StandardCharsets.UTF_8).replace("+", "%20");
        return java.util.stream.Stream.of(home, home.replace("\\", "\\\\"), forward, forward.replace(" ", "%20"),
                        address, address.replace("%2F", "/").replace("%3A", ":"),
                        forward.replace(":", "%3A").replace("/", "%2F").replace(" ", "%20"))
                .distinct().sorted(java.util.Comparator.comparingInt(String::length).reversed()).toList();
    }

    /**
     * How the product came onto this machine, told by where it lies and
     * without saying where: the first question a report was sent back with.
     */
    static String howInstalled(String where) {
        String at = where == null ? "" : where.replace('\\', '/');
        if (at.contains(".app/Contents/")) {
            return "macOS app (disk image or Homebrew)";
        }
        if (at.startsWith("/opt/nmox-studio/")) {
            return ".deb package";
        }
        if (at.contains("/Programs/NMOX Studio")) {
            return "Windows setup";
        }
        return at.isBlank() ? "" : "portable zip, .tar.gz or built from source";
    }

    /**
     * The rack's last failed run, as the report carries it: what ran, how
     * it ended, and its last error lines — the same bounded record KVASIR
     * explains (FailureContext), never the whole transcript. Null when
     * nothing failed this session.
     */
    public record LastFailure(String device, String command, int exitCode,
            List<String> errorLines, long durationMs) {
    }

    /** The markdown body: environment table + the last failed run + fenced log tail. */
    public static String compose(String version, String os, String java, String logTail) {
        return compose(version, os, java, logTail, null);
    }

    /** The markdown body with the rack's last failed run, when there is one. */
    public static String compose(String version, String os, String java, String logTail,
            LastFailure failure) {
        return compose(version, os, java, List.of(), "", logTail, Before.NOTHING, failure);
    }

    /**
     * The whole body; {@code more} are further lines of the environment, each
     * {@code "Name: value"}, and {@code error} is the one the person clicked on.
     * What matters most stands last of the logs, because {@link #issueUrl} takes
     * lines away from the first: after a crash that is the session before.
     */
    static String compose(String version, String os, String java, List<String> more, String error, String logTail,
            Before before, LastFailure failure) {
        StringBuilder sb = new StringBuilder();
        sb.append("**What happened**\n\n(what you did, step by step, and what came of it)\n\n");
        sb.append("**What you expected**\n\n\n\n");
        sb.append("**Environment**\n\n");
        sb.append("- NMOX Studio: ").append(blankTo(version, "dev build")).append('\n');
        sb.append("- OS: ").append(blankTo(os, "unknown")).append('\n');
        sb.append("- Java: ").append(blankTo(java, "unknown")).append('\n');
        for (String line : more) {
            sb.append("- ").append(line).append('\n');
        }
        fenced(sb, "\n**The error this is about**\n\n```\n", error);
        fenced(sb, "\n**The Java runtime crashed** (the head of its crash file)\n\n```\n", before.crash());
        if (failure != null) {
            sb.append("\n**Last failed run** (from the rack's flight recorder)\n\n");
            sb.append("- Device: ").append(blankTo(failure.device(), "unknown")).append('\n');
            sb.append("- Command: `").append(blankTo(failure.command(), "unknown").replace("`", "'"))
                    .append("`\n");
            sb.append("- Exit code: ").append(failure.exitCode())
                    .append(failure.durationMs() > 0 ? " after " + failure.durationMs() + " ms" : "")
                    .append('\n');
            fenced(sb, "\n```\n", failure.errorLines() == null ? "" : String.join("\n", failure.errorLines()));
        }
        if (!before.broken()) {
            fenced(sb, BEFORE_START, before.log());
        }
        fenced(sb, LOG_START, logTail);
        if (before.broken()) {
            fenced(sb, BROKEN_START, before.log());
        }
        return sb.toString();
    }

    /** A block of text that somebody else wrote: no line of it can end the block. */
    private static void fenced(StringBuilder sb, String heading, String text) {
        if (text != null && !text.isBlank()) {
            sb.append(heading).append(text.replace("```", "'''")).append("\n```\n");
        }
    }

    /**
     * The new-issue URL with title and body pre-filled. A body that would
     * exceed {@link #MAX_URL_CHARS} loses the oldest lines of its logs first,
     * and the last error of a log only after every other line of them. One that is still too long, or has no log left to find because the
     * person rewrote it, is clipped from the end, so the environment block
     * always survives.
     */
    public static String issueUrl(String title, String body) {
        String base = NEW_ISSUE + "?title=" + encode(title) + "&body=";
        String candidate = base + encode(body);
        if (candidate.length() <= MAX_URL_CHARS) {
            return candidate;
        }
        String left = body;
        for (boolean errorStays : new boolean[]{true, false}) {
            for (int first = nextLog(left, 0); first >= 0; first = nextLog(left, first)) {
                int end = left.startsWith("```", first) ? first : left.indexOf("\n```", first) + 1;
                List<String> lines = left.substring(first, Math.max(first, end)).lines().filter(line -> !OLDER_LEFT_OUT.startsWith(line)).toList();
                List<String> error = errorStays ? lastError(lines) : List.of();
                String shorter = left;
                for (int gone = 1; gone < lines.size(); gone++) {
                    shorter = left.substring(0, first) + without(lines, gone, error) + left.substring(Math.max(first, end));
                    String url = base + encode(shorter);
                    if (url.length() <= MAX_URL_CHARS) {
                        return url;
                    }
                }
                left = shorter; // the whole of this log is not enough: on with the one after it
            }
        }
        // shrink the body until it fits; encoding inflates, so iterate on the encoded length
        int keep = left.length();
        while (keep > 0) {
            keep = keep * 3 / 4;
            String clipped = left.substring(0, keep) + CLIP_MARKER;
            String url = base + encode(clipped);
            if (url.length() <= MAX_URL_CHARS) {
                return url;
            }
        }
        return base + encode(CLIP_MARKER.strip());
    }

    /** The lines without the first {@code gone}, but with the error that was among those. */
    private static String without(List<String> lines, int gone, List<String> error) {
        int at = error.isEmpty() ? lines.size() : java.util.Collections.lastIndexOfSubList(lines, error);
        int from = gone <= at ? gone : Math.max(gone, at + error.size());
        String kept = gone <= at ? "" : String.join("\n", error) + "\n";
        return kept + OLDER_LEFT_OUT + lines.subList(from, lines.size()).stream().map(line -> line + "\n").collect(java.util.stream.Collectors.joining());
    }

    /** Where the first line of the next log stands at or after {@code from}, -1 when there is none. */
    private static int nextLog(String body, int from) {
        int first = -1;
        for (String heading : List.of(LOG_START, BEFORE_START, BROKEN_START)) {
            int at = body.indexOf(heading, from);
            if (at >= 0 && (first < 0 || at + heading.length() < first)) {
                first = at + heading.length();
            }
        }
        return first;
    }

    /** Whether {@link #issueUrl} had to clip this body. */
    public static boolean clipped(String url) {
        return url.contains(encode(TO_FIT));
    }

    private static String encode(String s) {
        return URLEncoder.encode(s == null ? "" : s, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static String blankTo(String s, String fallback) {
        return s == null || s.isBlank() ? fallback : s;
    }
}
