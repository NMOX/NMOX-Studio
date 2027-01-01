package org.nmox.studio.rack.service;

import java.text.BreakIterator;
import org.eclipse.jgit.api.errors.AbortedByHookException;

/**
 * Stops a git command as a hook that refuses would, because the person did
 * not say yes to the hook (ledger 166).
 *
 * <p>JGit's own exception and not one of ours, because the git window knows
 * it: it shows the message and ends the command. An exception it does not
 * know becomes "an unexpected error" with a stack trace. The window prints
 * either the message or the exception itself, so both are the sentences. It
 * prints them as they are, into a box that does not wrap, so they come in
 * lines ({@link #inLines}).
 */
final class HookRefused extends AbortedByHookException {

    private static final long serialVersionUID = 1L;

    private final String sentence;

    HookRefused(String sentence, String hook) {
        super(sentence, hook, 1);
        this.sentence = inLines(sentence);
    }

    /** Throws one. JGit declares no exception where it is asked and hands this one on: it is its own, for a hook that refuses. */
    static void refuse(String sentence, String hook) {
        HookRefused.<RuntimeException>sneak(new HookRefused(sentence, hook));
    }

    @SuppressWarnings("unchecked")
    private static <T extends Throwable> void sneak(Throwable refused) throws T {
        throw (T) refused;
    }

    /** What fits on a line of the git window's box, in letters of the Latin kind: about 75. */
    private static final int LINE = 70;

    /** Broken at spaces, and between characters that need none. A word, a path among them, keeps its length. */
    static String inLines(String text) {
        BreakIterator places = BreakIterator.getLineInstance();
        places.setText(text);
        StringBuilder lines = new StringBuilder();
        int used = 0;
        for (int from = 0, to = places.next(); to != BreakIterator.DONE; from = to, to = places.next()) {
            String piece = text.substring(from, to);
            int wide = piece.stripTrailing().codePoints().map(c -> twoWide(c) ? 2 : 1).sum();
            // a hyphen is a place as well, and one in a folder's name is not to be used
            boolean here = from > 0 && (Character.isWhitespace(text.codePointBefore(from)) || twoWide(text.codePointBefore(from)));
            if (here && used + wide > LINE) {
                lines.setLength(lines.toString().stripTrailing().length());
                lines.append('\n');
                used = 0;
            }
            lines.append(piece);
            used += wide + (piece.length() - piece.stripTrailing().length());
        }
        return lines.toString();
    }

    /** A Chinese character, and the punctuation between them. */
    private static boolean twoWide(int c) {
        return Character.isIdeographic(c) || c >= 0x3000 && c < 0x3040 || c >= 0xFF00 && c < 0xFF61;
    }

    @Override
    public String getMessage() {
        return sentence;
    }

    @Override
    public String toString() {
        return sentence;
    }
}
