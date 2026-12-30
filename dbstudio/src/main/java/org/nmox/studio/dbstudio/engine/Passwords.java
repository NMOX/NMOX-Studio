package org.nmox.studio.dbstudio.engine;

import java.io.File;
import java.util.function.BooleanSupplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.nmox.studio.core.secrets.ProjectSecrets;
import org.nmox.studio.core.secrets.SecretStore;
import org.openide.util.NbBundle.Messages;

/**
 * Where connection passwords actually live: the OS keychain, through
 * {@link SecretStore}, under {@code "nmox.project.db."}, the project
 * folder's key and the connection's id ({@link ProjectSecrets} says why the
 * folder is in it). The {@code .nmoxdb.json} workspace file never carries a
 * secret — this class is the only door. Releases through 3.24.7 used {@code
 * "nmox.db." + id}; what they kept is used after a yes ({@link #settleOlder}).
 *
 * <p>When the keychain cannot be used, {@link SecretStore} holds the value
 * in memory until the application ends, never in a file, and the balloon
 * below says so once. Tests switch {@link #keyringUsable} off and so never
 * reach the keychain of the machine they run on.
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

    /**
     * Flipped to false the first time the keyring throws, so a broken
     * backend is probed once, not on every call. Package-private as a
     * test seam: PasswordsTest forces the fallback path with it.
     */
    static volatile boolean keyringUsable = true;

    private Passwords() {
    }

    /**
     * Stores the password for a connection of a project. A null password is a
     * {@link #delete}. The caller keeps ownership of the array
     * (a copy is stored) and may wipe it afterwards.
     */
    public static void save(File project, String specId, char[] password) {
        KEPT.save(project, specId, password);
    }

    /**
     * Reads the password for a connection of a project, or null when none is
     * stored. The returned array is the caller's copy — wipe it after
     * building the connection.
     */
    public static char[] read(File project, String specId) {
        return KEPT.read(project, specId);
    }

    /** Removes the stored password for a connection of a project, if any. */
    public static void delete(File project, String specId) {
        KEPT.delete(project, specId);
    }

    /** Before a password is used: asks about one that a release through 3.24.7 kept. See {@link ProjectSecrets#settleOlder}. */
    public static void settleOlder(File project, String specId, BooleanSupplier ask) {
        KEPT.settleOlder(project, specId, ask);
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

    private static final ProjectSecrets KEPT = new ProjectSecrets(STORE, "nmox.project.db.", "nmox.db.",
            "NMOX Studio database connection");
}
