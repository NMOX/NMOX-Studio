package org.nmox.studio.core.secrets;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;
import org.openide.util.NbPreferences;

/**
 * The names whose secret a person removed. The keychain may have kept it:
 * it is locked, or the person said no to it, and it reports neither. What is
 * there is not used again, in this start or a later one, until something new
 * is saved under the name. The same holds for a secret that was replaced in a
 * start that could not open the keychain.
 *
 * <p>Only a name's fingerprint is written down: a preference's key is at most
 * 80 characters, and a name can be longer.
 */
final class StillThere {

    private static final String NODE = "nmox/secrets/removed";

    private StillThere() {
    }

    static boolean contains(String name) {
        Preferences root = NbPreferences.root();
        try {
            return name != null && root.nodeExists(NODE) && root.node(NODE).getBoolean(print(name), false);
        } catch (BackingStoreException unreadable) {
            return false;
        }
    }

    /** Removed: nobody is given it from here on. */
    static void note(String name) {
        NbPreferences.root().node(NODE).putBoolean(print(name), true);
    }

    /** What is kept under the name now is something a person saved. */
    static void clear(String name) {
        if (contains(name)) {
            NbPreferences.root().node(NODE).remove(print(name));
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
}
