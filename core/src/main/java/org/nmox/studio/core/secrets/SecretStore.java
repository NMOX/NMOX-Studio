package org.nmox.studio.core.secrets;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.netbeans.api.keyring.Keyring;
import org.openide.util.NbBundle.Messages;

/**
 * The one way this product keeps a secret: in the keychain of the system,
 * through the platform's {@link Keyring}. Each studio has a class that owns
 * its names there ({@code Passwords}, {@code RpcSecrets}, {@code ApiSecrets},
 * {@code CloudTokens}, {@code IrcSecrets}, {@code KvasirKeys}, the Agent
 * Port's token), and each of those keeps one of these.
 *
 * <p><b>When the keychain cannot be used</b> (its classes are missing, a call
 * throws) the secret is held in memory until the application ends, and never
 * written to a file. The first time that happens it is logged and said once
 * in a balloon, because a secret that is silently not kept is a person typing
 * it again tomorrow and not knowing why. Any {@link Throwable} counts: a
 * missing backend shows as an error as often as an exception.
 *
 * <p><b>What the platform does not say.</b> {@code Keyring.save} and {@code
 * delete} only queue their work and return, and a keychain that refuses is
 * logged by the platform and not reported (read from its bytecode,
 * RELEASE310). So {@link #save} reads the value back, which waits for what
 * is queued ahead of it. One that was not kept is held in memory and said in
 * the same balloon, and the next save tries the keychain again. Somebody who
 * has just refused the keychain may be asked a second time by that read. The
 * window asks as soon as it uses the secret in any case, and a password that
 * is gone tomorrow without a word is worse.
 *
 * <p><b>Where the system has no keychain</b> the platform holds secrets in
 * memory and gives them back as if they were kept. {@link NoKeychain} is how
 * this class knows. It is the same for a person who did not give the master
 * password; their secrets are still there then, and the next start may have
 * them again.
 *
 * <p><b>What is left behind.</b> Deleting an item deletes its secret, by the
 * class that owns the name. Nothing sweeps the keychain on its own: an entry
 * whose item cannot be found may belong to a project on a disk that is not
 * plugged in, so a sweep may list such entries and removes one only when a
 * person asks for that one.
 *
 * <p><b>What was removed is not used again.</b> A delete can be refused as
 * well, and a keychain that is locked or was told Deny answers a read as if
 * nothing were there. So {@link #delete} always notes the name ({@link
 * StillThere}), no reader gets what the keychain has under it, and only a
 * value that was saved there and read back ends the note. Where the keychain
 * shows that the secret is still there, the person is told.
 *
 * <p>Thread-safe. The keychain may wait for a person to unlock it, so call
 * from a worker, never from the event thread. Nothing here logs a value.
 */
@Messages({
    "SecretStore_notOpenedTitle=Your saved secrets were not opened",
    "SecretStore_notOpenedDetail=NMOX Studio did not get the master password, so it works without them until you start it again. They are still stored.",
    "SecretStore_stillThereTitle=A secret you removed is still in the keychain",
    "SecretStore_stillThereDetail=The system did not delete it. NMOX Studio does not use it any more. In the system's keychain its name begins with nmox, if you want to delete it there yourself."
})
public final class SecretStore {

    /** The balloon a person sees once when their secrets are held in memory only. */
    public record Warning(Supplier<String> title, Supplier<String> detail) {
    }

    private final BooleanSupplier usable;
    private final Consumer<Throwable> gaveUp;
    private final Warning warning;
    private final AtomicBoolean warned = new AtomicBoolean();
    /** Refusals closer together than this, in nanoseconds, are one balloon: a dialog can save several secrets. */
    static final long TOGETHER = 5_000_000_000L;
    java.util.function.LongSupplier clock = System::nanoTime;
    /** When a refusal was said last, or null. Guarded by {@link #memory}. */
    private Long refusedAt;
    /** The same for a secret that was not deleted. */
    private Long stillThereAt;
    /**
     * What the keychain did not take, for the whole application: a name two
     * windows write has one value, wherever it was typed. Guarded by itself:
     * a reader must never copy an array that is being wiped.
     */
    private static final Map<String, char[]> memory = new HashMap<>();
    /** The names this owner has saved. Guarded by {@link #memory}. */
    private final java.util.Set<String> saved = new java.util.HashSet<>();
    /** How often each name was written or removed. A save whose number is not the last has nothing to say about it. */
    private static final Map<String, Long> writes = new HashMap<>();
    /** Held only while a call is queued and counted, never while the keychain is waited for. */
    private static final Object QUEUEING = new Object();

    /**
     * The first two belong to the class that owns the names: there they are a
     * field and a method the tests use, so that no test reaches the keychain
     * of the machine it runs on.
     *
     * @param usable  false once a call has failed: a broken backend is tried once, not on every call
     * @param gaveUp  a call has failed, and why: the owner makes {@code usable} false and logs it once, saying what
     *                is held in memory now. The exception names the backend, never a value
     * @param warning the balloon, or null for an owner that tells the person itself ({@link #durable})
     */
    public SecretStore(BooleanSupplier usable, Consumer<Throwable> gaveUp, Warning warning) {
        this.usable = usable;
        this.gaveUp = gaveUp;
        this.warning = warning;
    }

    /** False while a secret this owner saved is held in memory only, all or one that was refused: it is gone when the application ends. */
    public boolean durable() {
        synchronized (memory) {
            return usable.getAsBoolean() && saved.stream().noneMatch(memory::containsKey);
        }
    }

    /**
     * What is kept under a name, or null. Memory first: what is there was
     * refused by the keychain, which may still have the value before it. The
     * array is the caller's to wipe.
     */
    public char[] read(String name) {
        char[] held = readMemory(name);
        return held != null ? held : readKeychain(name);
    }

    /** {@link #read} as text, {@code ""} when there is nothing. */
    public String readText(String name) {
        char[] value = read(name);
        if (value == null) {
            return "";
        }
        String text = new String(value);
        Arrays.fill(value, '\0');
        return text;
    }

    /**
     * Keeps a copy of the value under a name.
     *
     * @param description what the keychain's own list shows beside the name; never the value
     * @return true when the keychain has it, false when it is held in memory only, which the person is told
     */
    public boolean save(String name, char[] value, String description) {
        long mine = queue(name, value, description);
        boolean kept = mine > 0 && holds(name, value);
        synchronized (QUEUEING) {
            if (mine > 0 && writes.get(name) != mine) {
                return true; // written again or removed since: that call looks after the name
            }
            if (kept) {
                forgetMemory(name);
                return true;
            }
            replacedUnopened(name);
            holdInMemory(name, value);
        }
        if (usable.getAsBoolean() && !NoKeychain.chosen) { // where there is none it was said already
            sayRefused();
        }
        return false;
    }

    /**
     * For an owner that reads each value back itself and tells the person in
     * its own words: the value goes to the keychain, and whether that kept it
     * is not looked at. Where there is no keychain it is held in memory, as
     * {@link #save} does. Only after something was removed under this name
     * is it looked at: until the new value is known to be there, a reader
     * gets nothing, and not the removed one.
     *
     * @return false when it is held in memory only
     */
    public boolean handOver(String name, String value, String description) {
        char[] chars = value.toCharArray();
        try {
            lookOnce();
            if (keychainThere() && saveToKeychain(name, chars, description)) {
                forgetMemory(name);
                if (StillThere.contains(name)) {
                    holds(name, chars);
                }
                return true;
            }
            replacedUnopened(name);
            holdInMemory(name, chars);
            return false;
        } finally {
            wipe(chars);
        }
    }

    /**
     * A new value, in a start that did not get at the keychain: the one
     * before it may lie there, and is not used again either. It would be
     * the next start's, for a place that was agreed to for the new one.
     * Only where there is none for certain: a keychain that is locked may
     * have taken the new value and only not shown it.
     */
    private static void replacedUnopened(String name) {
        if (NoKeychain.chosen) {
            StillThere.note(name);
        }
    }

    /** {@link #save} for text. */
    public boolean saveText(String name, String value, String description) {
        char[] chars = value.toCharArray();
        try {
            return save(name, chars, description);
        } finally {
            wipe(chars);
        }
    }

    /**
     * Removes what is kept under a name, from the keychain and from memory.
     * From here on nobody is given it, also where the keychain keeps it.
     * Where the keychain shows that it does, the person is told.
     *
     * @return false when the keychain still shows it. True is no proof: one that is locked, or that was told Deny,
     *         shows nothing either
     */
    public boolean delete(String name) {
        if (name == null) {
            deleteFromKeychain(null); // fails, and the owner hears of it
            forgetMemory(null);
            return false;
        }
        long mine;
        synchronized (QUEUEING) {
            StillThere.note(name); // first: the application may end while the keychain asks
            forgetMemory(name);
            mine = deleteFromKeychain(name) ? writes.get(name) : 0;
        }
        char[] kept = ask(name);
        boolean there = kept != null && kept.length > 0;
        wipe(kept);
        synchronized (QUEUEING) {
            if (NoKeychain.chosen) {
                return true; // the note stays: behind a master password that was not given it may be kept all the same
            }
            if (writes.getOrDefault(name, 0L) != mine) {
                return !there; // written again or removed since: that call looks after the name
            }
        }
        if (there) {
            sayStillThere();
        }
        return !there;
    }

    // ---- the keychain alone, for a secret that is moved from an older place

    /** What the keychain holds under a name, or null when it holds nothing, cannot be used, or has what was removed. */
    public char[] readKeychain(String name) {
        char[] kept = StillThere.contains(name) ? null : ask(name);
        if (kept != null && NoKeychain.chosen) { // it gives back what it was given, and keeps nothing
            wipe(kept);
            return null;
        }
        return kept;
    }

    private char[] ask(String name) {
        if (usable.getAsBoolean()) {
            try {
                return Keyring.read(name);
            } catch (Throwable t) {
                failed(t);
            }
        }
        return null;
    }

    /** Hands a value to the keychain and nowhere else. False when it cannot be used: nothing is held then. */
    public boolean saveToKeychain(String name, char[] value, String description) {
        return queue(name, value, description) > 0;
    }

    /** The number of this write, or 0 when the keychain cannot be used. The platform's call only queues. */
    private long queue(String name, char[] value, String description) {
        if (usable.getAsBoolean()) {
            try {
                synchronized (QUEUEING) {
                    // a copy: the platform wipes the array it is given
                    Keyring.save(name, value.clone(), description);
                    return writes.merge(name, 1L, Long::sum);
                }
            } catch (Throwable t) {
                failed(t);
            }
        }
        return 0;
    }

    /**
     * Hands a value to the keychain and reads it back. True only when the
     * keychain really holds it: this is the save that earns the removal of
     * another copy. {@link #saveToKeychain} alone is true for a keychain that
     * is locked, or whose prompt the person refused.
     */
    public boolean saveAndCheck(String name, char[] value, String description) {
        return saveToKeychain(name, value, description) && holds(name, value);
    }

    /**
     * Whether the keychain gives this value back. It waits for what is
     * queued ahead of it. Then the name holds what a person saved, and is
     * read again. Nothing else ends a note of something removed.
     */
    private boolean holds(String name, char[] value) {
        long asked;
        synchronized (QUEUEING) {
            asked = writes.getOrDefault(name, 0L);
        }
        char[] kept = ask(name);
        boolean same = Arrays.equals(kept, value) && keychainThere();
        wipe(kept);
        synchronized (QUEUEING) {
            if (same && writes.getOrDefault(name, 0L) == asked) { // else removed or written since
                StillThere.clear(name);
            }
        }
        return same;
    }

    /**
     * False, and the keychain is given up, where the platform has found none
     * on this system. Ask after a read: the platform looks for a keychain at
     * the first call, on its own lane, and a read waits for that.
     */
    private boolean keychainThere() {
        if (NoKeychain.chosen) {
            failed(new IllegalStateException("this system has no keychain the platform can use"));
            return false; // also for an owner that gives up nothing, as Options does
        }
        return usable.getAsBoolean();
    }

    /** Has the platform look for a keychain, once. */
    private void lookOnce() {
        if (!looked) {
            ask(NOTHING);
            looked = true;
        }
    }

    private static volatile boolean looked;
    /** A name nothing is kept under. The platform's own providers find out in this way whether they work. */
    private static final String NOTHING = "nmox.nothing";

    /** Asks the keychain to remove a name. False when it cannot be used. */
    public boolean deleteFromKeychain(String name) {
        if (usable.getAsBoolean()) {
            try {
                synchronized (QUEUEING) {
                    Keyring.delete(name);
                    writes.merge(name, 1L, Long::sum);
                    return true;
                }
            } catch (Throwable t) {
                failed(t);
            }
        }
        return false;
    }

    // ---- memory

    /** What is held in memory under a name, or null. The array is the caller's copy. */
    public char[] readMemory(String name) {
        synchronized (memory) {
            char[] held = memory.get(name);
            return held == null ? null : held.clone();
        }
    }

    /** Holds a copy in memory under a name, and leaves the keychain alone. */
    public void holdInMemory(String name, char[] value) {
        synchronized (memory) {
            wipe(memory.put(name, value.clone()));
            saved.add(name);
        }
    }

    /** Drops what is held in memory under a name, and leaves the keychain alone. */
    public void forgetMemory(String name) {
        synchronized (memory) {
            wipe(memory.remove(name));
        }
    }

    private static void wipe(char[] value) {
        if (value != null) {
            Arrays.fill(value, '\0');
        }
    }

    // ---- a name two windows write

    private static final List<Consumer<String>> LISTENERS = new CopyOnWriteArrayList<>();

    /** For a class that remembers what it read: told the name when another class has written it. */
    public static void whenWrittenElsewhere(Consumer<String> name) {
        LISTENERS.add(name);
    }

    /**
     * Said by a class that writes a name another class owns, after the
     * write, on the same worker: whoever remembers the old value reads again
     * before this returns.
     */
    public static void writtenElsewhere(String name) {
        LISTENERS.forEach(l -> l.accept(name));
    }

    // ---- saying so, once

    private void failed(Throwable t) {
        gaveUp.accept(t);
        if (warned.compareAndSet(false, true)) {
            say();
        }
    }

    private void sayRefused() {
        long now = clock.getAsLong();
        synchronized (memory) {
            if (refusedAt != null && now - refusedAt <= TOGETHER) {
                return;
            }
            refusedAt = now;
        }
        say();
    }

    private void sayStillThere() {
        long now = clock.getAsLong();
        synchronized (memory) {
            if (stillThereAt != null && now - stillThereAt <= TOGETHER) {
                return;
            }
            stillThereAt = now;
        }
        balloon(Bundle.SecretStore_stillThereTitle(), Bundle.SecretStore_stillThereDetail());
    }

    /** Said by {@link NoKeychain}: what was saved in earlier starts is there, and this one has none of it. */
    static void sayNotOpened() {
        balloon(Bundle.SecretStore_notOpenedTitle(), Bundle.SecretStore_notOpenedDetail());
    }

    private void say() {
        if (warning != null) {
            balloon(warning.title().get(), warning.detail().get());
        }
    }

    private static void balloon(String title, String detail) {
        try {
            org.openide.awt.NotificationDisplayer.getDefault().notify(title,
                    javax.swing.UIManager.getIcon("OptionPane.warningIcon"), detail, null);
        } catch (RuntimeException | LinkageError ignored) {
            // no notifications here (tests, a stripped platform): the log has it
        }
    }
}
