package org.nmox.studio.core.secrets;

import java.io.File;
import java.util.Arrays;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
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
 * person said yes for this project ({@link #settleOlder}), and it is copied
 * then, not moved: the project it was typed in may be another one, which has
 * not been opened since.
 *
 * <p>Worker threads only: the folder's key is disk work, the keychain may
 * wait for a person, and {@link #settleOlder} waits for an answer.
 */
public final class ProjectSecrets {

    private final SecretStore store;
    private final String prefix;
    private final String olderPrefix;
    private final String description;
    /** The names a person said no for: not asked again until the application is started again. */
    private final Set<String> declined = ConcurrentHashMap.newKeySet();

    /**
     * @param store       the owner's own
     * @param prefix      what today's names start with; must not start with {@code olderPrefix}, or a file could
     *                    name its way from one to the other
     * @param olderPrefix what names through 3.24.7 started with, the item's name being the rest
     * @param description what the keychain's own list shows, the item's name after it
     */
    public ProjectSecrets(SecretStore store, String prefix, String olderPrefix, String description) {
        if (prefix.startsWith(olderPrefix)) {
            throw new IllegalArgumentException(prefix);
        }
        this.store = store;
        this.prefix = prefix;
        this.olderPrefix = olderPrefix;
        this.description = description;
    }

    private String name(File project, String item) {
        return prefix + PersonalState.key(project) + "." + item;
    }

    /** Keeps a copy of the value for this project; null is a {@link #delete}. The array stays the caller's. */
    public void save(File project, String item, char[] value) {
        if (item == null) {
            return;
        }
        if (value == null) {
            delete(project, item);
            return;
        }
        store.save(name(project, item), value, description + " " + item);
    }

    /** What this project keeps, or null. Never what an older release kept. The array is the caller's to wipe. */
    public char[] read(File project, String item) {
        return item == null ? null : store.read(name(project, item));
    }

    /**
     * Removes what this project keeps. The older copy goes with it when it
     * is the same value: it is this secret then, and a person who removes a
     * connection is told that its password is deleted. Any other is
     * somebody else's and stays.
     */
    public void delete(File project, String item) {
        if (item == null) {
            return;
        }
        char[] ours = read(project, item);
        char[] older = store.read(olderPrefix + item);
        boolean same = ours != null && Arrays.equals(ours, older);
        wipe(ours);
        wipe(older);
        store.delete(name(project, item));
        if (same) {
            store.delete(olderPrefix + item);
        }
    }

    /**
     * Before the secret is used: when this project keeps none and an older
     * release kept one under the item's name, {@code ask} is asked, once,
     * whether it may be used here. After a yes this project keeps a copy;
     * after a no nothing is read again until the next start.
     *
     * <p>One question at a time: two connections opened together would put
     * two dialogs over each other. So never call this on the event thread,
     * which has to show the question a worker holds this for.
     */
    public synchronized void settleOlder(File project, String item, BooleanSupplier ask) {
        if (item == null) {
            return;
        }
        String name = name(project, item);
        if (declined.contains(name) || holds(name) || !holds(olderPrefix + item)) {
            return;
        }
        if (!ask.getAsBoolean()) {
            declined.add(name);
            return;
        }
        if (holds(name)) {
            return; // typed here while the question was open: newer than what was asked about
        }
        char[] older = store.read(olderPrefix + item);
        if (older != null) {
            store.save(name, older, description + " " + item);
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
