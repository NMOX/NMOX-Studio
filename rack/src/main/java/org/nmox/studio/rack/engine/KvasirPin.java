package org.nmox.studio.rack.engine;

import org.nmox.studio.rack.engine.KvasirProvider.Depth;

/**
 * What ONE ask is addressed to, read once: the provider, and for the
 * user's own model server its address and model names.
 *
 * <p>An ask is several steps, and each used to read the preferences for
 * itself: the key is fetched for the address stored then, the consent is
 * checked against the address stored then, and the request goes to the
 * address stored when it is finally sent. Each read was right on its own.
 * Between two of them the KEY… dialog or the Options panel can store
 * another address, and then the key fetched for one server rides a request
 * to another, or the yes given about one recipient covers a send to a
 * second. The same holds across providers: a ChatGPT key fetched a moment
 * before the provider was switched would be posted to the model server.
 *
 * <p>So an ask opens a pin first, on the thread that runs it, and every
 * read of those settings on that thread answers from the pin until it is
 * closed: {@link KvasirProvider#configured()}, {@link KvasirLocal#url()}
 * and the model names. The key is fetched for the pinned address
 * ({@code KvasirKeys} gives a key only for the {@code host:port} it was
 * saved for), the consent dialog names the pinned recipient and records a
 * yes about that one, and the request goes there. A change stored while
 * the ask runs takes effect at the next ask.
 *
 * <p>A pin belongs to its thread, and every step of an ask runs on one:
 * the consent dialog blocks the thread that raised it and builds its text
 * there. Opening a pin while one is held returns the held one, so a flow
 * that calls another flow shares a single reading. Always in
 * try-with-resources.
 */
public final class KvasirPin implements AutoCloseable {

    private static final ThreadLocal<KvasirPin> HELD = new ThreadLocal<>();

    private final KvasirProvider provider;
    private final String localUrl;
    private final String localFast;
    private final String localDeep;
    private int opens = 1;

    private KvasirPin(KvasirProvider provider, String localUrl, String localFast, String localDeep) {
        this.provider = provider;
        this.localUrl = localUrl;
        this.localFast = localFast;
        this.localDeep = localDeep;
    }

    /** Reads the settings now and holds them for this thread until closed. */
    public static KvasirPin open() {
        KvasirPin held = HELD.get();
        if (held != null) {
            held.opens++;
            return held;
        }
        KvasirPin pin = new KvasirPin(KvasirProvider.configured(), KvasirLocal.url(),
                KvasirLocal.storedModel(Depth.FAST), KvasirLocal.storedModel(Depth.DEEP));
        HELD.set(pin);
        return pin;
    }

    /**
     * Reads the settings now WITHOUT holding them on any thread: for an ask
     * that is checked on one thread and sent on another (the rack's cable
     * path checks consent on the signal router's thread and sends from the
     * consult lane). Each thread that works on the ask then holds this same
     * reading with {@link #hold()}.
     */
    public static KvasirPin take() {
        return new KvasirPin(KvasirProvider.stored(), KvasirLocal.storedUrl(),
                KvasirLocal.storedModelNow(Depth.FAST), KvasirLocal.storedModelNow(Depth.DEEP));
    }

    /**
     * Holds this reading on the calling thread until the returned scope is
     * closed: every read of the settings there answers from it, and a
     * {@link #open()} inside joins it. One thread at a time; a thread that
     * already holds another reading may not take a second.
     */
    public KvasirPin hold() {
        KvasirPin held = HELD.get();
        if (held == this) {
            opens++;
            return this;
        }
        if (held != null) {
            throw new IllegalStateException("this thread already holds another reading of KVASIR's settings");
        }
        opens = 1;
        HELD.set(this);
        return this;
    }

    /**
     * Whether what is stored NOW is still what this reading holds: the
     * same provider and, for the user's own model server, the same address
     * and model names. Read from the store, never from a held pin.
     */
    public boolean stillInForce() {
        if (KvasirProvider.stored() != provider) {
            return false;
        }
        return provider != KvasirProvider.LOCAL
                || (KvasirLocal.storedUrl().equals(localUrl)
                && KvasirLocal.storedModelNow(Depth.FAST).equals(localFast)
                && KvasirLocal.storedModelNow(Depth.DEEP).equals(localDeep));
    }

    /** The pin this thread holds, or null. */
    static KvasirPin held() {
        return HELD.get();
    }

    KvasirProvider provider() {
        return provider;
    }

    String localUrl() {
        return localUrl;
    }

    String localModel(Depth depth) {
        return depth == Depth.DEEP ? localDeep : localFast;
    }

    @Override
    public void close() {
        if (--opens <= 0) {
            HELD.remove();
        }
    }
}
