package org.nmox.studio.core.secrets;

import java.io.File;
import java.util.Arrays;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import org.nmox.studio.core.util.PersonalState;

/**
 * Secrets that belong to one project on this machine: a database password, a
 * secret network address. Each is filed under the project folder's key and the
 * item's own name.
 *
 * <p><b>Why the folder is in the name.</b> The item's name comes from a file
 * that is meant to be shared (a connection's id in {@code .nmoxdb.json}, a
 * network's name in {@code .nmoxweb3.json}). Through 3.24.7 it was the whole
 * name, so a copied repository that kept a connection's id and changed its
 * server was handed the password typed for the first, and a second project's
 * "mainnet" replaced the address the first one connects to. API Studio's
 * tokens had the same fault until 3.17.0.
 *
 * <p><b>What an older release kept</b> is under the item's name alone, and
 * nobody can say which project it was typed in. It is used only after a
 * person said yes for this project ({@link #settle}), and it is copied
 * then, not moved: the project it was typed in may be another one, which has
 * not been opened since.
 *
 * <p><b>Where it may go.</b> The same shared file says which server a
 * password is sent to. A secret with a place is kept together with the place
 * it was typed for, in one entry, and {@link #read} gives it out for that
 * place only. When the file names another one, {@link #settle} asks. A
 * secret that is itself the place, like an address, has none: null.
 *
 * <p>Worker threads only: the folder's key is disk work, the keychain may
 * wait for a person, and {@link #settle} waits for an answer.
 */
public final class ProjectSecrets {

    private final SecretStore store;
    private final String prefix;
    private final String olderPrefix;
    private final String description;
    private final BiPredicate<String, String> covers;
    /** What a person said no to: not asked again until the application is started again. */
    private final Set<String> declined = ConcurrentHashMap.newKeySet();

    /**
     * @param store       the owner's own
     * @param prefix      what today's names start with; must not start with {@code olderPrefix}, or a file could
     *                    name its way from one to the other
     * @param olderPrefix what names through 3.24.7 started with, the item's name being the rest
     * @param description what the keychain's own list shows, the item's name after it
     * @param covers      whether a secret typed for the first place may go to the second, another one, unasked
     */
    public ProjectSecrets(SecretStore store, String prefix, String olderPrefix, String description,
            BiPredicate<String, String> covers) {
        if (prefix.startsWith(olderPrefix)) {
            throw new IllegalArgumentException(prefix);
        }
        this.store = store;
        this.prefix = prefix;
        this.olderPrefix = olderPrefix;
        this.description = description;
        this.covers = covers;
    }

    private String name(File project, String item) {
        return prefix + PersonalState.key(project) + "." + item;
    }

    /** One entry: the place, a line end, the value. Together, so that no refused write can leave them apart. */
    private void keep(String name, String item, String place, char[] value) {
        if (place == null) {
            store.save(name, value, description + " " + item);
            return;
        }
        char[] both = Arrays.copyOf((place + "\n").toCharArray(), place.length() + 1 + value.length);
        System.arraycopy(value, 0, both, place.length() + 1, value.length);
        store.save(name, both, description + " " + item);
        wipe(both);
    }

    /** What an entry holds. The value is wiped by whoever opened it. */
    private record Kept(String place, char[] value) {
    }

    private Kept open(String name, boolean placed) {
        char[] both = store.read(name);
        if (both == null || !placed) {
            return both == null ? null : new Kept(null, both);
        }
        int end = 0;
        while (end < both.length && both[end] != '\n') {
            end++;
        }
        Kept kept = end == both.length ? null
                : new Kept(new String(both, 0, end), Arrays.copyOfRange(both, end + 1, both.length));
        wipe(both);
        return kept;
    }

    private boolean mayGo(String typedFor, String place) {
        return place == null || place.equals(typedFor) || covers.test(typedFor, place);
    }

    private static void check(String place) {
        if (place != null && place.indexOf('\n') >= 0) {
            throw new IllegalArgumentException("a place is one line");
        }
    }

    /** Keeps a copy of the value for this project; null is a {@link #delete}. The array stays the caller's. */
    public synchronized void save(File project, String item, String place, char[] value) {
        check(place);
        if (item == null) {
            return;
        }
        if (value == null) {
            delete(project, item, place != null);
            return;
        }
        keep(name(project, item), item, place, value);
    }

    /**
     * What this project keeps for this place, or null: also when it was typed
     * for another place. Never what an older release kept. The array is the
     * caller's to wipe.
     */
    public char[] read(File project, String item, String place) {
        Kept kept = item == null ? null : open(name(project, item), place != null);
        if (kept == null) {
            return null;
        }
        if (mayGo(kept.place(), place)) {
            return kept.value();
        }
        wipe(kept.value());
        return null;
    }

    /**
     * Removes what this project keeps. The older copy goes with it when it
     * is the same value: it is this secret then, and a person who removes a
     * connection is told that its password is deleted. Any other is
     * somebody else's and stays.
     */
    public synchronized void delete(File project, String item, boolean placed) {
        if (item == null) {
            return;
        }
        Kept ours = open(name(project, item), placed);
        char[] older = store.read(olderPrefix + item);
        boolean same = ours != null && Arrays.equals(ours.value(), older);
        if (ours != null) {
            wipe(ours.value());
        }
        wipe(older);
        store.delete(name(project, item));
        if (same) {
            store.delete(olderPrefix + item);
        }
    }

    /** The person has named another place themselves, by hand: what is kept from {@code from} may go there. */
    public synchronized void moved(File project, String item, String from, String to) {
        check(to);
        Kept kept = item == null ? null : open(name(project, item), true);
        if (kept == null) {
            return;
        }
        if (mayGo(kept.place(), from)) { // not one typed for a place the file has left meanwhile
            keep(name(project, item), item, to, kept.value());
        }
        wipe(kept.value());
    }

    /**
     * Before the secret is used. Asks at most one question, and never the
     * same one twice before the next start:
     * <ul>
     * <li>this project keeps none and an older release kept one under the
     * item's name: {@code older}, whether it may be used here. After a yes
     * this project keeps a copy;</li>
     * <li>this project keeps one that was typed for another place: {@code
     * elsewhere}, given that place, whether it may go to {@code place} now.
     * After a yes it is this place's.</li>
     * </ul>
     *
     * <p>One question at a time: two connections opened together would put
     * two dialogs over each other. So never call this on the event thread,
     * which has to show the question a worker holds this for.
     */
    public void settle(File project, String item, String place, BooleanSupplier older, Predicate<String> elsewhere) {
        check(place);
        if (item == null) {
            return;
        }
        synchronized (asking) {
            String name = name(project, item);
            String question = name + "\n" + place;
            if (declined.contains(question)) {
                return;
            }
            Kept kept = open(name, place != null);
            if (kept != null) {
                wipe(kept.value());
                if (mayGo(kept.place(), place)) {
                    return;
                }
                if (elsewhere.test(kept.place())) {
                    moved(project, item, kept.place(), place);
                } else {
                    declined.add(question);
                }
            } else if (holds(olderPrefix + item)) {
                if (older.getAsBoolean()) {
                    adopt(name, item, place);
                } else {
                    declined.add(question);
                }
            }
        }
    }

    /** Held while a question is open. Not {@code this}: a password typed meanwhile must be saved, not wait. */
    private final Object asking = new Object();

    private synchronized void adopt(String name, String item, String place) {
        if (holds(name)) {
            return; // typed here while the question was open: newer than what was asked about
        }
        char[] older = store.read(olderPrefix + item);
        if (older != null) {
            keep(name, item, place, older);
            wipe(older);
        }
    }

    /** The keyring has no such question, so the value is read, looked at and wiped here. */
    private boolean holds(String name) {
        char[] kept = store.read(name);
        boolean there = kept != null && kept.length > 0;
        wipe(kept);
        return there;
    }

    private static void wipe(char[] value) {
        if (value != null) {
            Arrays.fill(value, '\0');
        }
    }
}
