package org.nmox.studio.dbstudio.engine;

/**
 * What a server or a driver said to a yes-or-no question, or that it
 * would not say.
 *
 * <p>Three values on purpose. Apply asks whether a session is inside a
 * transaction, whether autocommit is on, how a backslash is read, and
 * "nobody would say" is an answer it acts on differently from "no":
 * a transaction is called lost only on {@link #NO}, never on
 * {@link #UNKNOWN}. A {@code Boolean} that may be null carried the same
 * three values until SpotBugs refused it (NP_BOOLEAN_RETURN_NULL), and it
 * was right to: a caller that unboxes one is a NullPointerException
 * waiting for the one server that does not answer.
 */
enum Answer {
    YES,
    NO,
    /** The server or the driver would not say. */
    UNKNOWN;

    static Answer of(boolean yes) {
        return yes ? YES : NO;
    }

    boolean yes() {
        return this == YES;
    }

    boolean no() {
        return this == NO;
    }

    boolean known() {
        return this != UNKNOWN;
    }
}
