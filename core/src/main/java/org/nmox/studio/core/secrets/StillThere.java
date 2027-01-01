package org.nmox.studio.core.secrets;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;
import org.openide.util.NbPreferences;

/**
 * The names whose secret a person removed and the keychain did not delete:
 * it is locked, or the person said no to it. What is kept there is not used
 * again, in this start or the next, until something is saved under the name.
 *
 * <p>Only a name's fingerprint is written down: a preference's key is at most
 * 80 characters, and a name can be longer.
 */
final class StillThere {

    private static final String NODE = "nmox/secrets/removed";
    /** The names of this start, for a settings file that cannot be written. */
    private static final Set<String> NOW = ConcurrentHashMap.newKeySet();

    private StillThere() {
    }

    static boolean contains(String name) {
        return name != null && (NOW.contains(name) || kept(name));
    }

    /** Removed, and not yet known to be gone: nobody is given it from here on. */
    static void suspect(String name) {
        NOW.add(name);
    }

    /** It is still there, and the next start has to know. */
    static void keep(String name) {
        NbPreferences.root().node(NODE).putBoolean(print(name), true);
    }

    /** It is gone, or something else is kept under the name now. */
    static void clear(String name) {
        NOW.remove(name);
        if (kept(name)) {
            NbPreferences.root().node(NODE).remove(print(name));
        }
    }

    private static boolean kept(String name) {
        Preferences root = NbPreferences.root();
        try {
            return root.nodeExists(NODE) && root.node(NODE).getBoolean(print(name), false);
        } catch (BackingStoreException unreadable) {
            return false;
        }
    }

    private static String print(String name) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(name.getBytes(StandardCharsets.UTF_8)), 0, 20);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is a required JDK algorithm", impossible);
        }
    }

    /** What the next start knows. */
    static void startAgainForTest() {
        NOW.clear();
    }
}
