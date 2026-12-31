package org.nmox.studio.core.trust;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;

/**
 * The folders the person said yes to, as they are kept. What a yes is worth
 * is {@link TrustRule}'s, which is the one class that changes this.
 * {@link FoldersAbove} keeps its own answers beside it, under the same node.
 *
 * <p>Deliberately stored in GLOBAL {@code java.util.prefs}, not
 * {@code NbPreferences.forModule}: trust must survive userdir wipes/resets (a
 * fresh userdir must not silently re-trust nothing the user granted), so do
 * not "normalize" this to NbPreferences.
 */
final class TrustStore {

    private TrustStore() {
    }

    /**
     * Legacy storage: every trusted path joined into ONE preference value with
     * {@link File#pathSeparator}. java.util.prefs caps a single value at
     * {@link Preferences#MAX_VALUE_LENGTH} (8 KB); a long-lived install that
     * trusted enough projects would overflow it and every subsequent trust()
     * would throw "Value too long". Read once for migration, then removed.
     */
    private static final String LEGACY_JOINED_KEY = "trusted_workspaces";
    /** Every stored yes: the path as stored, and the same path with {@code .} and {@code ..} worked out. */
    private static final Map<String, Path> trustedPaths = new LinkedHashMap<>();
    /**
     * Where every version has kept the grants. A name on people's machines,
     * like a keychain name: it never changes, wherever this class lies.
     * Asked for by the class it would move with the class, and every grant
     * would be forgotten with no error.
     */
    static final String NODE = "org/nmox/studio/rack/service";
    private static final Preferences prefs = Preferences.userRoot().node(NODE);
    /**
     * Current storage: one entry per trusted path under this child node —
     * key = a short stable hash (Preferences keys are capped at 80 chars, and
     * paths are not), value = the path (a single path is always well under the
     * per-value limit). This grows one small entry at a time and can never
     * overflow a value the way the joined string could.
     */
    private static final Preferences trustedNode = prefs.node("trusted");

    /**
     * Ledger 69 (fixed v1.225.0): tests used to clear the REAL trusted
     * node, so every local {@code mvn verify} deleted the developer's
     * own trust grants — and the dev app's trust-gated features
     * silently stopped until re-granted. The first {@link
     * #clearForTest} call now flips the class into test mode for the
     * rest of the JVM: the in-memory set is cleared and every
     * subsequent write lands in this scratch child instead, leaving
     * the real grants untouched. In the product only the run that
     * paints the documents' pictures calls it, for a store of its own, so
     * nothing changes for users. (Since 3.17.0 a test JVM has a
     * preference store of its own as well: {@code TestPreferencesGateTest}.)
     */
    private static final Preferences testScratchNode = prefs.node("trusted-test");
    private static volatile boolean testMode = false;

    static {
        load();
    }

    /** The node writes go to: the real store, or the test scratch. */
    private static Preferences store() {
        return testMode ? testScratchNode : trustedNode;
    }

    private static synchronized void load() {
        // Migrate the legacy joined value (if any) to per-path entries, then
        // drop it so the overflow-prone key never comes back.
        String legacy = prefs.get(LEGACY_JOINED_KEY, "");
        if (!legacy.isEmpty()) {
            for (String path : legacy.split(File.pathSeparator)) {
                if (!path.isBlank()) {
                    remember(path.trim());
                }
            }
            prefs.remove(LEGACY_JOINED_KEY);
            flush(prefs);
            flush(trustedNode);
        }
        try {
            for (String key : trustedNode.keys()) {
                String path = trustedNode.get(key, "");
                if (!path.isBlank()) {
                    trustedPaths.put(path, OwnFolders.written(new File(path)));
                }
            }
        } catch (BackingStoreException ignore) {
            // best effort; the in-memory set still holds for this session
        }
    }

    /** Stores a yes and has it written now. */
    static synchronized void keep(String path) {
        remember(path);
        flush(store());
    }

    /**
     * Takes the yes for each of {@code folders} out of the store, by what is
     * stored and not by how it is spelled there or under which key: what the
     * rule counts and the person can see must be gone when this returns.
     *
     * @return whether that was written: false, and it may be back in the next session
     */
    static synchronized boolean drop(Collection<File> folders) {
        java.util.Set<File> taken = new java.util.HashSet<>(folders);
        for (String name : List.copyOf(trustedPaths.keySet())) {
            if (taken.contains(new File(name))) {
                trustedPaths.remove(name);
                store().remove(keyFor(name));
            }
        }
        boolean gone = true;
        try {
            for (String key : store().keys()) {
                String name = store().get(key, "");
                if (!name.isBlank() && taken.contains(new File(name))) {
                    store().remove(key);
                }
            }
        } catch (BackingStoreException ex) {
            gone = notKept(ex); // what was taken out above is written all the same
        }
        try {
            store().flush();
            return gone;
        } catch (BackingStoreException ex) {
            return notKept(ex);
        }
    }

    private static boolean notKept(BackingStoreException ex) {
        Logger.getLogger(TrustStore.class.getName()).log(Level.WARNING, "what was taken back could not be stored", ex);
        return false;
    }

    /** Records one trusted path as its own preference entry (in memory + store). */
    static synchronized void remember(String path) {
        trustedPaths.put(path, OwnFolders.written(new File(path)));
        store().put(keyFor(path), path);
    }

    /** A short, stable, collision-resistant key for a path (fits the 80-char key cap). */
    static String keyFor(String path) {
        try {
            byte[] h = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(path.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(24);
            for (int i = 0; i < 12; i++) {
                sb.append(Character.forDigit((h[i] >> 4) & 0xF, 16));
                sb.append(Character.forDigit(h[i] & 0xF, 16));
            }
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException impossible) {
            // SHA-256 is a required algorithm on every conformant JVM (JCA spec),
            // so this branch is unreachable — fail loudly rather than fall back
            // to a weaker key.
            throw new AssertionError("SHA-256 unavailable", impossible);
        }
    }

    static void flush(Preferences node) {
        try {
            // Persist now. java.util.prefs flushes lazily / on clean exit, so
            // without this an abrupt quit loses the grant and the user is asked
            // to trust the same folder again on the next launch.
            node.flush();
        } catch (BackingStoreException ignore) {
            // best effort; the in-memory set still holds for this session
        }
    }

    /** Every stored yes, as it is stored and in the order it was given: a copy. */
    static synchronized List<String> names() {
        return new ArrayList<>(trustedPaths.keySet());
    }

    /** Test hook: the paths in the store itself, which is what the next start of the app reads. */
    static List<String> storedForTest() throws BackingStoreException {
        List<String> out = new ArrayList<>();
        for (String key : store().keys()) {
            out.add(store().get(key, ""));
        }
        out.sort(null);
        return out;
    }

    /** Test hook: an empty store, and from here on the scratch one. */
    static synchronized void clearForTest() {
        testMode = true;
        trustedPaths.clear();
        try {
            testScratchNode.clear();
            flush(testScratchNode);
        } catch (BackingStoreException ignore) {
            // best effort
        }
    }
}
