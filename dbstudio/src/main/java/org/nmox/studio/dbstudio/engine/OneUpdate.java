package org.nmox.studio.dbstudio.engine;

import java.util.List;

/**
 * Whether a piece of text is one {@code UPDATE} and nothing after it, read
 * the way one session reads its quotes.
 *
 * <p><b>Why a second reader.</b> {@link SqlSplitter} reads a backslash as
 * an ordinary character, which is right for the console and for most
 * sessions. A session with {@code standard_conforming_strings=off}
 * (PostgreSQL), or a MySQL or MariaDB session in its default mode, reads
 * {@code \'} as a quote that does NOT close the literal. Measured on
 * PostgreSQL 16 for 3.14: the text
 * {@code SET "body" = 'x\''; COMMIT; DELETE …; --' WHERE "id" = 1} is one
 * statement to the splitter and three to that session, and the
 * {@code COMMIT} in the middle kept what Apply then reported as rolled
 * back. So before Apply runs anything, every statement is read here under
 * the reading the session itself reports from inside Apply's transaction,
 * and under every reading it could be using when it will not say.
 *
 * <p><b>Strict on purpose.</b> The only writer of these statements is
 * {@link UpdateBuilder}, and outside a quote it writes nothing but
 * keywords, numbers and {@code = , . ( ) + -}. Anything else outside a
 * quote is refused: no comment can open ({@code --}, {@code #} and
 * {@code /*} are all refused), no dollar quote, no bracket, and one
 * semicolon at most, with nothing after it. A reader that accepts only
 * what the builder writes has no syntax to be wrong about.
 */
final class OneUpdate {

    private OneUpdate() {
    }

    /**
     * How a session reads the quotes of a statement.
     *
     * @param backslashEscapes    a backslash inside an ordinary
     *                            {@code '…'} literal escapes the next
     *                            character
     * @param escapeStrings       {@code E'…'} is a literal in which a
     *                            backslash always escapes (PostgreSQL)
     * @param doubleQuotedStrings {@code "…"} is a string literal, read
     *                            like {@code '…'} (MySQL and MariaDB
     *                            without {@code ANSI_QUOTES}); otherwise
     *                            it is an identifier
     * @param backticks           a backtick quotes an identifier
     */
    record Reading(boolean backslashEscapes, boolean escapeStrings, boolean doubleQuotedStrings,
            boolean backticks) {

        /** SQLite: a backslash is always itself. */
        static final Reading SQLITE = new Reading(false, false, false, true);

        static Reading postgres(boolean standardConformingStrings) {
            return new Reading(!standardConformingStrings, true, false, false);
        }

        static Reading mySql(boolean backslashEscapes, boolean ansiQuotes) {
            return new Reading(backslashEscapes, false, !ansiQuotes, true);
        }
    }

    /** True when the text is one UPDATE under every one of the readings; an empty list is "no". */
    static boolean reads(String text, List<Reading> readings) {
        if (readings.isEmpty()) {
            return false;
        }
        for (Reading reading : readings) {
            if (!reads(text, reading)) {
                return false;
            }
        }
        return true;
    }

    /** True when the text is one UPDATE, optionally closed by one semicolon, under this reading. */
    static boolean reads(String text, Reading reading) {
        if (text == null) {
            return false;
        }
        int n = text.length();
        int i = 0;
        while (i < n && blank(text.charAt(i))) {
            i++;
        }
        if (!text.regionMatches(true, i, "UPDATE", 0, 6) || i + 6 >= n || !blank(text.charAt(i + 6))) {
            return false;
        }
        i += 6;
        boolean closed = false;
        while (i < n) {
            char c = text.charAt(i);
            if (closed) {
                if (!blank(c)) {
                    return false; // something follows the semicolon
                }
                i++;
            } else if (c == ';') {
                closed = true;
                i++;
            } else if (c == '\'') {
                boolean escapes = reading.backslashEscapes()
                        || (reading.escapeStrings() && escapePrefix(text, i));
                i = closeOf(text, i, '\'', escapes);
            } else if (c == '"') {
                i = closeOf(text, i, '"', reading.doubleQuotedStrings() && reading.backslashEscapes());
            } else if (c == '`' && reading.backticks()) {
                i = closeOf(text, i, '`', false);
            } else if (c == '-' && i + 1 < n && text.charAt(i + 1) == '-') {
                return false; // a comment
            } else if (bare(c)) {
                i++;
            } else {
                return false;
            }
            if (i < 0) {
                return false; // a quote that never closes
            }
        }
        return true;
    }

    /** The index just past the quote that closes the one at {@code open}, or -1 when none does. */
    private static int closeOf(String text, int open, char quote, boolean backslashEscapes) {
        int n = text.length();
        int i = open + 1;
        while (i < n) {
            char c = text.charAt(i);
            if (backslashEscapes && c == '\\') {
                i += 2; // whatever follows is part of the literal, a quote included
            } else if (c == quote) {
                if (i + 1 < n && text.charAt(i + 1) == quote) {
                    i += 2; // a doubled quote is one quote inside
                } else {
                    return i + 1;
                }
            } else {
                i++;
            }
        }
        return -1;
    }

    /** True when the quote at {@code quote} is opened by a standalone {@code E}: PostgreSQL's escape string. */
    private static boolean escapePrefix(String text, int quote) {
        if (quote < 1) {
            return false;
        }
        char e = text.charAt(quote - 1);
        if (e != 'E' && e != 'e') {
            return false;
        }
        return quote < 2 || !word(text.charAt(quote - 2));
    }

    private static boolean blank(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r';
    }

    private static boolean word(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
                || c == '_' || c == '$' || c >= 0x80;
    }

    /** What {@link UpdateBuilder} writes outside a quote, and nothing else. */
    private static boolean bare(char c) {
        return blank(c) || (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
                || c == '=' || c == ',' || c == '.' || c == '(' || c == ')' || c == '+' || c == '-';
    }
}
