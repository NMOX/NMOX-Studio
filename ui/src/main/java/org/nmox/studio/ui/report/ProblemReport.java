package org.nmox.studio.ui.report;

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
    /** Frames of one stack trace that are kept: the rest would push the next error out of the tail. */
    static final int MAX_FRAMES = 6;
    /** A log line longer than this is cut: one of them would fill the whole address. */
    static final int MAX_LINE_CHARS = 400;

    /**
     * Credential shapes that must never leave the machine in a bug report;
     * the whole match goes. One after the other over 64 KB of a log that
     * anything may have written into, so each begins where a word does and
     * none can read a long run of one character again from each of them.
     */
    private static final List<Pattern> SECRETS = java.util.stream.Stream.of(
            "-----BEGIN [A-Z ]{0,40}PRIVATE KEY-----(?s:.*?)(?:-----END [A-Z ]{0,40}PRIVATE KEY-----|\\z)",
            // a token known by how it starts, as a word of its own
            "(?<![A-Za-z0-9])(?:sk-[A-Za-z0-9_-]{16,}|[sr]k_(?:live|test)_[A-Za-z0-9]{8,}|whsec_[A-Za-z0-9+/=]{8,}"
            + "|gh[pousr]_[A-Za-z0-9]{8,}|github_pat_[A-Za-z0-9_]{8,}|glpat-[A-Za-z0-9_-]{8,}"
            + "|xox[a-z]-[A-Za-z0-9-]{8,}|AKIA[A-Z0-9]{16}|AIza[A-Za-z0-9_-]{20,}|npm_[A-Za-z0-9]{20,}"
            + "|do[a-z]_v1_[A-Za-z0-9]{8,}|hf_[A-Za-z0-9]{16,}|eyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9._-]+)",
            // a header, with or without its scheme
            "(?i)authorization[\"']?\\s*[=:]\\s*[\"']?(?:basic |bearer |digest |token )?[^\\s\"',]+",
            "(?i)bearer\\s+[A-Z0-9._~+/=-]{8,}",
            // name = value and "name": "value", whatever stands before the name (DB_PASSWORD, client_secret)
            "(?i)(?:api[_-]?key|access[_-]?key|private[_-]?key|token|secret(?:[_-]?key)?|passw(?:or)?d|passphrase)"
            + "[\"']?\\s*[=:]\\s*(?:\"[^\"\\n]*\"|'[^'\\n]*'|\\S{4,})",
            // --password value
            "(?i)(?<![\\w-])-[\\w-]{0,40}(?:api-?key|token|secret|passw(?:or)?d|passphrase)[\\w-]{0,40}[ \\t]+[^\\s-]\\S{3,}")
            .map(Pattern::compile).toList();

    /** Who signs in where, in an address: {@code scheme://name:password@host}. */
    private static final Pattern USER_INFO = Pattern.compile("://[^\\s/@\"']+@");
    /** An address of a person. {@code git@host} is not one, and neither is {@code package@1.2.3}. */
    private static final Pattern EMAIL = Pattern.compile(
            "(?<![\\w.+-])(?!git@)[\\w.+-]++@[A-Za-z][\\w.-]*\\.[A-Za-z]{2,}\\b");
    private static final Pattern FRAME = Pattern.compile("\\s+at [^\\s(]+\\(.*\\).*|\\s+at .+:\\d+(?::\\d+)?\\)?");

    private ProblemReport() {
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
        List<String> lines = foldFrames(log.split("\\R"));
        List<String> kept = new ArrayList<>();
        for (int i = lines.size() - 1; i >= 0 && kept.size() < maxLines; i--) {
            if (!lines.get(i).isBlank()) {
                kept.add(0, lines.get(i));
            }
        }
        return String.join("\n", kept);
    }

    private static List<String> foldFrames(String[] lines) {
        List<String> folded = new ArrayList<>();
        int frames = 0;
        for (String line : lines) {
            boolean frame = FRAME.matcher(line).matches();
            if (!frame && frames > MAX_FRAMES) {
                folded.add(moreFrames(frames));
            }
            frames = frame ? frames + 1 : 0;
            if (frames <= MAX_FRAMES) {
                folded.add(line);
            }
        }
        if (frames > MAX_FRAMES) {
            folded.add(moreFrames(frames));
        }
        return folded;
    }

    private static String moreFrames(int frames) {
        return "\t[" + (frames - MAX_FRAMES) + " more frames]";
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
        }
        for (Pattern secret : SECRETS) {
            out = secret.matcher(out).replaceAll("[redacted]");
        }
        out = USER_INFO.matcher(out).replaceAll("://[redacted]@");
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
        return java.util.stream.Stream.of(home, home.replace("\\", "\\\\"), forward, forward.replace(" ", "%20"),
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
        if (at.startsWith("/opt/nmox-studio")) {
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
        return compose(version, os, java, List.of(), logTail, failure);
    }

    /** The whole body; {@code more} are further lines of the environment, each {@code "Name: value"}. */
    static String compose(String version, String os, String java, List<String> more, String logTail,
            LastFailure failure) {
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
        if (failure != null) {
            sb.append("\n**Last failed run** (from the rack's flight recorder)\n\n");
            sb.append("- Device: ").append(blankTo(failure.device(), "unknown")).append('\n');
            sb.append("- Command: `").append(blankTo(failure.command(), "unknown").replace("`", "'"))
                    .append("`\n");
            sb.append("- Exit code: ").append(failure.exitCode())
                    .append(failure.durationMs() > 0 ? " after " + failure.durationMs() + " ms" : "")
                    .append('\n');
            if (failure.errorLines() != null && !failure.errorLines().isEmpty()) {
                sb.append("\n```\n");
                for (String line : failure.errorLines()) {
                    sb.append(line).append('\n');
                }
                sb.append("```\n");
            }
        }
        if (logTail != null && !logTail.isBlank()) {
            sb.append(LOG_START).append(logTail).append("\n```\n");
        }
        return sb.toString();
    }

    /**
     * The new-issue URL with title and body pre-filled. A body that would
     * exceed {@link #MAX_URL_CHARS} loses the oldest lines of its log first.
     * One that is still too long, or has no log left to find because the
     * person rewrote it, is clipped from the end, so the environment block
     * always survives.
     */
    public static String issueUrl(String title, String body) {
        String base = NEW_ISSUE + "?title=" + encode(title) + "&body=";
        String candidate = base + encode(body);
        if (candidate.length() <= MAX_URL_CHARS) {
            return candidate;
        }
        int log = body.indexOf(LOG_START);
        if (log >= 0) {
            int first = log + LOG_START.length();
            for (int next = body.indexOf('\n', first); next >= 0 && !body.startsWith("```", next + 1);
                    next = body.indexOf('\n', next + 1)) {
                String url = base + encode(body.substring(0, first) + OLDER_LEFT_OUT + body.substring(next + 1));
                if (url.length() <= MAX_URL_CHARS) {
                    return url;
                }
            }
        }
        // shrink the body until it fits; encoding inflates, so iterate on the encoded length
        int keep = body.length();
        while (keep > 0) {
            keep = keep * 3 / 4;
            String clipped = body.substring(0, keep) + CLIP_MARKER;
            String url = base + encode(clipped);
            if (url.length() <= MAX_URL_CHARS) {
                return url;
            }
        }
        return base + encode(CLIP_MARKER.strip());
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
