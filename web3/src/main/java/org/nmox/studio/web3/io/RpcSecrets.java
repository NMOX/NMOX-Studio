package org.nmox.studio.web3.io;

import java.io.File;
import java.util.function.BooleanSupplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.nmox.studio.core.secrets.ProjectSecrets;
import org.nmox.studio.core.secrets.SecretStore;

/**
 * Where secret RPC URLs actually live: the OS keychain, through
 * {@link SecretStore}, under {@code "nmox.project.web3."}, the project
 * folder's key and the network's name ({@link ProjectSecrets} says why the
 * folder is in it). The {@code .nmoxweb3.json} workspace file never carries
 * one — this class is the only door. Releases through 3.24.7 used {@code
 * "nmox.web3." + name}; what they kept is used after a yes ({@link #settleOlder}).
 *
 * <p>When the keychain cannot be used, {@link SecretStore} holds the value
 * in memory until the application ends, never in a file, and the balloon
 * below says so once. Tests switch {@link #keyringUsable} off and so never
 * reach the keychain of the machine they run on.
 *
 * <p>All methods are thread-safe and callable from any thread except
 * the EDT (the keyring may block on OS calls).
 */
@org.openide.util.NbBundle.Messages({
    "RpcSecrets_keychainUnavailableTitle=Keychain unavailable",
    "RpcSecrets_keychainUnavailableDetail=Secret RPC URLs will not be saved this session."
})
public final class RpcSecrets {

    private static final Logger LOG = Logger.getLogger(RpcSecrets.class.getName());

    /**
     * Flipped to false the first time the keyring throws, so a broken
     * backend is probed once, not on every call. Package-private as a
     * test seam: RpcSecretsTest forces the fallback path with it.
     */
    static volatile boolean keyringUsable = true;

    private RpcSecrets() {
    }

    /**
     * Stores the secret RPC URL for a network of a project. A null value is a
     * {@link #delete}. The caller keeps ownership of the array
     * (a copy is stored) and may wipe it afterwards.
     */
    public static void save(File project, String networkId, char[] url) {
        KEPT.save(project, networkId, null, url);
    }

    /**
     * Reads the secret RPC URL for a network of a project, or null when none
     * is stored. The returned array is the caller's copy — wipe it after
     * building the client.
     */
    public static char[] read(File project, String networkId) {
        return KEPT.read(project, networkId, null);
    }

    /** Removes the stored URL for a network of a project, if any. */
    public static String delete(File project, String networkId) {
        return KEPT.delete(project, networkId);
    }

    /** Before an address is used: asks about one that a release through 3.24.7 kept. See {@link ProjectSecrets#settle}. */
    public static void settleOlder(File project, String networkId, BooleanSupplier ask) {
        KEPT.settle(project, networkId, null, ask, typedFor -> false);
    }

    private static void degrade(Throwable t) {
        if (keyringUsable) {
            keyringUsable = false;
            LOG.log(Level.WARNING,
                    "Keyring backend unavailable; Web3 RPC secrets held in memory for this session only", t);
        }
    }

    private static final SecretStore STORE = new SecretStore(() -> keyringUsable, RpcSecrets::degrade,
            new SecretStore.Warning(Bundle::RpcSecrets_keychainUnavailableTitle, Bundle::RpcSecrets_keychainUnavailableDetail));

    private static final ProjectSecrets KEPT = new ProjectSecrets(STORE, "nmox.project.web3.", "nmox.web3.",
            "NMOX Studio Web3 RPC endpoint", (typedFor, now) -> false);
}
