package org.nmox.studio.dbstudio.engine;

import java.util.logging.Level;
import java.util.logging.Logger;
import org.nmox.studio.core.secrets.SecretStore;
import org.openide.util.NbBundle.Messages;

/**
 * Where connection passwords actually live: the OS keychain, via the
 * platform {@link Keyring}, under {@code "nmox.db." + specId}. The
 * {@code .nmoxdb.json} workspace file never carries a secret — this
 * class is the only door.
 *
 * <p><b>Honest fallback:</b> when no keyring backend is reachable
 * (headless test runs, a platform without a provider, a broken
 * keychain), every {@code Keyring} call is caught — any
 * {@code Throwable}, because a missing backend can surface as errors
 * as well as exceptions — and the password is kept in an in-memory,
 * process-lifetime map instead. That means "saved" passwords survive
 * only until the app exits in that degraded mode; they are never
 * silently written to disk. Tests exercise the fallback directly so
 * they never need the OS keychain.
 *
 * <p>All methods are thread-safe and callable from any thread except
 * the EDT (the keyring may block on OS calls; UI code should call
 * through a worker, same as every other engine entry point).
 */
@Messages({
    // chrome (shift-2970): the one balloon this class raises.
    "Passwords_keychainUnavailableTitle=Keychain unavailable",
    "Passwords_keychainUnavailableDetail=Database passwords will not be saved this session."
})
public final class Passwords {

    private static final Logger LOG = Logger.getLogger(Passwords.class.getName());
    private static final String PREFIX = "nmox.db.";

    /**
     * Flipped to false the first time the keyring throws, so a broken
     * backend is probed once, not on every call. Package-private as a
     * test seam: PasswordsTest forces the fallback path with it.
     */
    static volatile boolean keyringUsable = true;

    private Passwords() {
    }

    /**
     * Stores the password for a connection spec. A null password is a
     * {@link #delete(String)}. The caller keeps ownership of the array
     * (a copy is stored) and may wipe it afterwards.
     */
    public static void save(String specId, char[] password) {
        if (specId == null) {
            return;
        }
        if (password == null) {
            delete(specId);
            return;
        }
        STORE.save(PREFIX + specId, password, "NMOX Studio database connection " + specId);
    }

    /**
     * Reads the password for a connection spec, or null when none is
     * stored. The returned array is the caller's copy — wipe it after
     * building the connection.
     */
    public static char[] read(String specId) {
        if (specId == null) {
            return null;
        }
        return STORE.read(PREFIX + specId);
    }

    /** Removes the stored password for a connection spec, if any. */
    public static void delete(String specId) {
        if (specId == null) {
            return;
        }
        STORE.delete(PREFIX + specId);
    }

    private static void degrade(Throwable t) {
        if (keyringUsable) {
            keyringUsable = false;
            LOG.log(Level.WARNING,
                    "Keyring backend unavailable; DB passwords held in memory for this session only", t);
        }
    }

    private static final SecretStore STORE = new SecretStore(() -> keyringUsable, Passwords::degrade,
            new SecretStore.Warning(Bundle::Passwords_keychainUnavailableTitle, Bundle::Passwords_keychainUnavailableDetail));
}
