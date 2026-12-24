package org.nmox.studio.dbstudio.engine;

import java.util.concurrent.atomic.AtomicLong;

/**
 * The identity of one connection to a database, as DB Studio made it:
 * a number minted each time a backend connects, never used twice in
 * the life of the IDE, by any backend.
 *
 * <p><b>Why.</b> A result grid belongs to the session that read it.
 * What the grid shows was shaped by that session: its time zone decided
 * the text of a TIMESTAMP, its temporary tables decided which table a
 * name meant, its character set decided the letters. {@link DbClient}
 * opens a new connection without a word when the old one is gone, and
 * a grid read on the old one was applied on the new one (measured in
 * the third review of 3.14, on MariaDB 11.8 and MySQL 8.4: a grid of a
 * TEMPORARY table, the connection killed, Apply pressed twice, and the
 * second Apply rewrote the real table of that name; a TIMESTAMP key
 * read under one time zone and applied under another rewrote the wrong
 * row). The window had the same hole one level up: a connection edited
 * to point at another database kept its id, and a grid read on staging
 * was applied to production.
 *
 * <p>The JDBC {@code Connection} object is not the identity: it is not
 * a value a result can carry, and a backend that wraps someone else's
 * connection has none of its own. So every result carries the number
 * of the session it was read on ({@link QueryResult#session}), the edit
 * gate arms a grid only when that is still the backend's
 * ({@link DbBackend#session}), and Apply runs only on that session:
 * a different one is a refusal, and nothing dials.
 */
public final class SessionIds {

    /** No session: a backend that is not connected, a result nobody read through one. */
    public static final long NONE = 0L;

    private static final AtomicLong LAST = new AtomicLong();

    private SessionIds() {
    }

    /** The next identity: greater than every one handed out before, never {@link #NONE}. */
    public static long next() {
        return LAST.incrementAndGet();
    }
}
