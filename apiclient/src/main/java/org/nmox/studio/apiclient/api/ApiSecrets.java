package org.nmox.studio.apiclient.api;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.netbeans.api.keyring.Keyring;

/**
 * Where API Studio auth tokens actually live: the OS keychain, via the
 * platform {@link Keyring}, under {@code "nmox.api." + requestId} — and,
 * since secret variables, where a secret variable's value lives, under
 * {@code "nmox.api.var." + } its {@link SecretVariables#slot slot}. The
 * {@code .nmoxapi.json} workspace file — which the module's own Auth
 * tab warns is committable — never carries a bearer token or a
 * user:password pair again (v1.97.0). This class is the only door,
 * exactly as {@code dbstudio.Passwords} and {@code web3.RpcSecrets}
 * are for their modules.
 *
 * <p><b>Honest fallback:</b> when no keyring backend is reachable
 * (headless test runs, a platform without a provider, a broken
 * keychain), every {@code Keyring} call is caught — any
 * {@code Throwable}, since a missing backend can surface as an error
 * as well as an exception — and the token is held in an in-memory,
 * process-lifetime map instead. Degraded tokens survive only until the
 * app exits; they are never silently written to disk. Tests force the
 * fallback with {@link #keyringUsable}.
 *
 * <p>Thread-safe and callable from any thread except the EDT (the
 * keyring may block on OS calls; UI code calls through the module's
 * RequestProcessor, same as every other IO here).
 */
@org.openide.util.NbBundle.Messages({
    "ApiSecrets_keychainUnavailable=Keychain unavailable",
    "ApiSecrets_tokensNotSaved=API Studio auth tokens and secret variables will not be saved this session."
})
public final class ApiSecrets {

    private static final Logger LOG = Logger.getLogger(ApiSecrets.class.getName());
    private static final String PREFIX = "nmox.api.";

    /** Process-lifetime fallback store, used only when the keyring fails. */
    private static final ConcurrentMap<String, char[]> MEMORY = new ConcurrentHashMap<>();

    /** Flipped false the first time the keyring throws, so a broken
     *  backend is probed once. Package-private test seam. */
    static volatile boolean keyringUsable = true;

    private ApiSecrets() {
    }

    /**
     * What every secret VARIABLE's slot starts with, after {@code nmox.api.}.
     * A request's slot is its bare id, which the workspace file supplies; a
     * request id that starts like this is re-minted at parse time
     * ({@code WorkspaceIO}), so no request in any file can name its way into
     * a variable's slot and have it sent as its Bearer token.
     */
    public static final String VARIABLE = "var.";

    /**
     * True for an id the request doors refuse: none at all, or one that
     * names a secret variable's slot. The parse-time re-mint keeps such an
     * id out of every workspace; this is the floor under it, at the door
     * itself, so that no caller of {@link #read} can be handed a variable's
     * value however it came by the id.
     */
    private static boolean notARequest(String requestId) {
        return requestId == null || requestId.startsWith(VARIABLE) || requestId.startsWith(REQUEST);
    }

    /**
     * What a request's Auth-tab credential's slot starts with since 3.14:
     * {@code req.<workspace folder's key>.<request id>}. Until then the slot
     * was the bare request id, which the shared file supplies: a file in
     * ANOTHER folder that reused an id was sent this person's token (a
     * review measured it). A request id that starts like this is re-minted
     * at parse time, like one that starts with {@link #VARIABLE}, and the
     * bare-id doors refuse it.
     */
    public static final String REQUEST = "req.";

    private static final String TOKEN = "NMOX Studio API Studio auth token";

    /**
     * The bare-id slot, as releases before 3.14 wrote it. Nothing in this
     * release stores there: the window saves through {@link #saveToken}.
     * It stays for the tests that stand in for an older release.
     */
    public static void save(String requestId, String token) {
        if (!notARequest(requestId)) {
            store(requestId, token, TOKEN);
        }
    }

    /** Disk work (the folder's key): the slot of one request's credential in one workspace folder. */
    static String tokenSlot(java.io.File workspaceDir, String requestId) {
        return REQUEST + org.nmox.studio.core.util.PersonalState.key(workspaceDir) + "." + requestId;
    }

    /** Stores (or, for a blank/null token, deletes) a request's Auth-tab credential for this workspace folder. */
    public static void saveToken(java.io.File workspaceDir, String requestId, String token) {
        if (!notARequest(requestId)) {
            store(tokenSlot(workspaceDir, requestId), token, TOKEN);
        }
    }

    /** A request's Auth-tab credential in this workspace folder, or {@code ""}. Never the bare-id slot. */
    public static String readToken(java.io.File workspaceDir, String requestId) {
        return notARequest(requestId) ? "" : fetch(tokenSlot(workspaceDir, requestId));
    }

    /** Removes a request's Auth-tab credential for this workspace folder. */
    public static void deleteToken(java.io.File workspaceDir, String requestId) {
        if (!notARequest(requestId)) {
            remove(tokenSlot(workspaceDir, requestId));
        }
    }

    /**
     * Off the EDT, and only AFTER the person said yes to sending this
     * request's saved credential from this workspace (the caller's law; see
     * {@code SecretHosts}): a token an older release kept under the bare
     * request id is copied to this workspace's slot, and the bare-id slot is
     * emptied once the copy reads back. Until that yes the bare-id slot is
     * not read at all, because any file anywhere can name it.
     *
     * @return the token, or {@code ""} when the bare-id slot holds none
     */
    public static String adoptLegacyToken(java.io.File workspaceDir, String requestId) {
        if (notARequest(requestId)) {
            return "";
        }
        String old = fetch(requestId);
        if (old.isEmpty()) {
            return "";
        }
        String slot = tokenSlot(workspaceDir, requestId);
        store(slot, old, TOKEN);
        if (old.equals(fetch(slot))) {
            remove(requestId);
        }
        return old;
    }

    /**
     * Stores a secret variable's value under its slot
     * ({@link SecretVariables#slot}); a blank or null value is a delete, so
     * "no value on this machine" has exactly one spelling in the keychain.
     */
    public static void saveVariable(String slot, String value) {
        if (isVariable(slot)) {
            store(slot, value, "NMOX Studio API Studio secret variable");
        }
    }

    /** A secret variable's value on this machine, or {@code ""} when it has none. */
    public static String readVariable(String slot) {
        return isVariable(slot) ? fetch(slot) : "";
    }

    /** Removes a secret variable's value from this machine. */
    public static void deleteVariable(String slot) {
        if (isVariable(slot)) {
            remove(slot);
        }
    }

    /** The variable doors take a variable's slot and nothing else: never a request's token. */
    private static boolean isVariable(String slot) {
        return slot != null && slot.startsWith(VARIABLE);
    }

    private static void store(String requestId, String token, String description) {
        if (requestId == null) {
            return;
        }
        if (token == null || token.isEmpty()) {
            remove(requestId);
            return;
        }
        String key = PREFIX + requestId;
        if (keyringUsable) {
            try {
                Keyring.save(key, token.toCharArray(), description);
                MEMORY.remove(key);
                return;
            } catch (Throwable t) {
                degrade(t);
            }
        }
        MEMORY.put(key, token.toCharArray());
    }

    /**
     * Reads the secret for a request, or {@code ""} when none is stored.
     * A secret variable's slot is not a request: asked for one, this
     * answers {@code ""} ({@link #readVariable} is that door, and {@code
     * SecretNeverLeaksCensusTest} lists everything that calls it).
     */
    public static String read(String requestId) {
        return notARequest(requestId) ? "" : fetch(requestId);
    }

    private static String fetch(String requestId) {
        String key = PREFIX + requestId;
        if (keyringUsable) {
            try {
                char[] fromKeyring = Keyring.read(key);
                if (fromKeyring != null) {
                    String s = new String(fromKeyring);
                    java.util.Arrays.fill(fromKeyring, '\0');
                    return s;
                }
            } catch (Throwable t) {
                degrade(t);
            }
        }
        char[] fromMemory = MEMORY.get(key);
        return fromMemory == null ? "" : new String(fromMemory);
    }

    /** Removes the stored secret for a request, if any. */
    public static void delete(String requestId) {
        if (!notARequest(requestId)) {
            remove(requestId);
        }
    }

    private static void remove(String requestId) {
        String key = PREFIX + requestId;
        if (keyringUsable) {
            try {
                Keyring.delete(key);
            } catch (Throwable t) {
                degrade(t);
            }
        }
        char[] stale = MEMORY.remove(key);
        if (stale != null) {
            java.util.Arrays.fill(stale, '\0');
        }
    }

    private static void degrade(Throwable t) {
        if (keyringUsable) {
            keyringUsable = false;
            LOG.log(Level.WARNING,
                    "Keyring backend unavailable; API auth tokens held in memory for this session only", t);
        }
        warnOnce();
    }

    private static final AtomicBoolean WARNED = new AtomicBoolean();

    private static void warnOnce() {
        if (!WARNED.compareAndSet(false, true)) {
            return;
        }
        try {
            org.openide.awt.NotificationDisplayer.getDefault().notify(
                    Bundle.ApiSecrets_keychainUnavailable(),
                    javax.swing.UIManager.getIcon("OptionPane.warningIcon"),
                    Bundle.ApiSecrets_tokensNotSaved(), null);
        } catch (RuntimeException | LinkageError ignored) {
            // notifications unavailable (tests, stripped platform)
        }
    }
}
