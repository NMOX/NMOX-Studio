package org.nmox.studio.dbstudio.engine;

import java.io.File;
import java.net.IDN;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.nmox.studio.core.secrets.ProjectSecrets;
import org.nmox.studio.core.secrets.SecretStore;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.openide.util.NbBundle.Messages;

/**
 * Where connection passwords actually live: the OS keychain, through
 * {@link SecretStore}, under {@code "nmox.project.db."}, the project
 * folder's key and the connection's id ({@link ProjectSecrets} says why the
 * folder is in it). The {@code .nmoxdb.json} workspace file never carries a
 * secret — this class is the only door. Releases through 3.24.7 used {@code
 * "nmox.db." + id}; what they kept is used after a yes ({@link #settle}).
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
    private static final String TLS = " (TLS)";

    /**
     * Flipped to false the first time the keyring throws, so a broken
     * backend is probed once, not on every call. Package-private as a
     * test seam: PasswordsTest forces the fallback path with it.
     */
    static volatile boolean keyringUsable = true;

    private Passwords() {
    }

    /**
     * Where a connection's password goes: its server and port, and whether the
     * way there is encrypted. The file that names them is shared, so this is
     * kept with the password, and is what a question shows.
     */
    public static String server(ConnectionSpec spec) {
        int port = spec.port() > 0 ? spec.port() : spec.engine().defaultPort();
        String host = spec.host() == null ? "" : spec.host().strip().replaceAll("\\p{Cntrl}", "").toLowerCase(Locale.ROOT);
        return written(host) + ":" + port + (spec.secure() && spec.engine().offersTls() ? TLS : "");
    }

    /** A host in the letters every reader can tell apart: a Cyrillic "a" looks like the Latin one and is another server. */
    private static String written(String host) {
        if (host.chars().allMatch(c -> c < 128)) {
            return host;
        }
        try {
            String ascii = IDN.toASCII(host);
            if (IDN.toUnicode(ascii).equals(host)) {
                return ascii;
            }
        } catch (IllegalArgumentException noSuchName) {
            // written out below
        }
        StringBuilder out = new StringBuilder();
        host.chars().forEach(c -> out.append(c < 128 ? String.valueOf((char) c) : String.format("\\u%04x", c)));
        return out.toString();
    }

    /**
     * Stores the password for a connection of a project, for the server the
     * connection names. A null password is a {@link #delete}. The caller keeps
     * ownership of the array (a copy is stored) and may wipe it afterwards.
     */
    public static void save(File project, ConnectionSpec spec, char[] password) {
        KEPT.save(project, spec.id(), server(spec), password);
    }

    /**
     * Reads the password for a connection of a project, or null when none is
     * stored for the server the connection names. The returned array is the
     * caller's copy — wipe it after building the connection.
     */
    public static char[] read(File project, ConnectionSpec spec) {
        return KEPT.read(project, spec.id(), server(spec));
    }

    /** Removes the stored password for a connection of a project, if any. See {@link ProjectSecrets#delete} for the answer. */
    public static String delete(File project, String specId) {
        return KEPT.delete(project, specId);
    }

    /** The person has edited the connection themselves and typed no new password: the one it has goes to the server they named. */
    public static void edited(File project, ConnectionSpec before, ConnectionSpec after) {
        if (!server(before).equals(server(after))) {
            KEPT.moved(project, after.id(), server(before), server(after));
        }
    }

    /**
     * Before a password is used: asks about one that a release through 3.24.7
     * kept, or one that was typed for another server. See {@link ProjectSecrets#settle}.
     */
    public static void settle(File project, ConnectionSpec spec, BooleanSupplier older, Predicate<String> elsewhere) {
        KEPT.settle(project, spec.id(), server(spec), older, elsewhere);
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
            "NMOX Studio database connection", (typedFor, now) -> now.equals(typedFor + TLS)); // encrypted now: no worse
}
