package org.nmox.studio.rack.mcp;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.nmox.studio.core.secrets.SecretShapes;

/**
 * What the runs print, as an agent may read it while they print it (3.24.28).
 *
 * <p>{@link SecretShapes} reads a text, because a credential lies across
 * lines: the name on one and the value on the next, a private key over fifty.
 * Here the lines come one at a time and each is sent at once. So each stream
 * keeps the lines before that a shape could begin in and a new one is read
 * together with them; and from the first line of a private key until its last,
 * nothing of that stream is told.
 *
 * <p>A stream is a device, one of its two outputs, and the thread that reads
 * it: every run reads each of its outputs on a thread of its own, and two runs
 * may print under one name at the same time. The review of this class ended the
 * silence in the middle of a key with the end of another run of that name.
 *
 * <p>What has been sent cannot be taken back, so a key whose first line was
 * printed before the port was started is not known for one.
 */
final class StreamSecrets {

    private static final String REDACTED = "[redacted]";
    /** Kept of the line before: its end, which is where a name without its value stands. */
    private static final int OF_THE_LINE_BEFORE = 300;
    /** Lines kept that say nothing themselves and so may stand between a name and its value. */
    private static final int BETWEEN = 20;
    /** How long a list of cookies may be, in characters, as in the shape. */
    private static final int OF_A_LIST = 4_000;
    /** A private key is shorter than this; a first line that nothing ends must not silence a run. */
    private static final int OF_A_KEY = 200;
    /** Streams remembered, the longest unused one forgotten first. */
    private static final int STREAMS = 128;

    private static final Pattern KEY_BEGINS = Pattern.compile("-----BEGIN [A-Z ]{0,40}PRIVATE KEY-----");
    private static final Pattern KEY_ENDS = Pattern.compile("-----END [A-Z ]{0,40}PRIVATE KEY-----");
    private static final Pattern LIST_BEGINS = Pattern.compile("(?i)(?:authorization|cookie)[^\\[\\]]{0,60}\\[[^\\]]*+\\z");
    private static final Pattern SAYS_SOMETHING = Pattern.compile("[\\p{L}\\p{N}]");

    private static final class Heard {
        final List<String> before = new ArrayList<>();
        int ofAList;
        int ofAKey;
    }

    private final Map<String, Heard> streams = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Heard> eldest) {
            return size() > STREAMS;
        }
    };

    /**
     * Takes a line in, on the thread that read it, and answers how to make of
     * it what may be told. Taking it in is cheap and must happen for each
     * line; the rest is work, and only for a line that somebody will read.
     */
    synchronized Supplier<String> heard(String device, String line, boolean err) {
        Heard stream = streams.computeIfAbsent(Thread.currentThread().threadId() + (err ? "e" : "o") + device, d -> new Heard());
        if (stream.ofAKey > 0) {
            // two keys with no line break between them end and begin in one line
            stream.ofAKey = beginsAKey(line) ? OF_A_KEY : KEY_ENDS.matcher(line).find() ? 0 : stream.ofAKey - 1;
            return () -> REDACTED;
        }
        List<String> text = new ArrayList<>(stream.before);
        text.add(line);
        keep(stream, line);
        return () -> told(text, line);
    }

    private static void keep(Heard stream, String line) {
        if (beginsAKey(line)) {
            stream.ofAKey = OF_A_KEY;
            stream.ofAList = 0;
            stream.before.clear();
            return;
        }
        if (stream.ofAList > 0 && line.indexOf(']') < 0) {
            stream.ofAList -= line.length() + 1;
            if (stream.ofAList > 0) {
                return; // its first line is enough to know the next one by
            }
        }
        stream.ofAList = 0;
        Matcher list = LIST_BEGINS.matcher(line);
        if (list.find() && line.length() - list.start() < OF_A_LIST) {
            stream.before.clear();
            stream.before.add(line.substring(list.start()));
            stream.ofAList = OF_A_LIST - (line.length() - list.start());
            return;
        }
        if (SAYS_SOMETHING.matcher(line).find() || stream.before.size() > BETWEEN) {
            stream.before.clear();
        }
        stream.before.add(line.length() <= OF_THE_LINE_BEFORE ? line : line.substring(line.length() - OF_THE_LINE_BEFORE));
    }

    /** The line without what is secret in it; one that lost its beginning to the line before says so. */
    private static String told(List<String> text, String line) {
        String told = SecretShapes.takenOut(text).getLast();
        return told.equals(line) || told.contains(REDACTED) ? told : REDACTED + told;
    }

    /** Whether a key begins in this line and does not end in it. */
    private static boolean beginsAKey(String line) {
        Matcher begins = KEY_BEGINS.matcher(line);
        int at = -1;
        while (begins.find()) {
            at = begins.end();
        }
        return at >= 0 && !KEY_ENDS.matcher(line).find(at);
    }
}
