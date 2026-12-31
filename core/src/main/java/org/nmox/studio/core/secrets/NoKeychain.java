package org.nmox.studio.core.secrets;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.netbeans.spi.keyring.KeyringProvider;
import org.openide.util.lookup.ServiceProvider;

/**
 * What the platform uses where the system has no keychain for it: a Linux
 * without a keyring service, where the person has also refused the master
 * password that the platform then asks for. The platform has a stand-in of
 * its own for that. It holds every secret until the application ends, gives
 * it back when it is asked, and tells nobody (read from its bytecode,
 * RELEASE310), so a secret that was read back looked kept and was gone after
 * the next start (ledger 167).
 *
 * <p>This does the same for the platform's own windows, and is known: it is
 * the last in line, and the platform asks a provider whether it is {@link
 * #enabled} only after everyone before it has said no.
 */
@ServiceProvider(service = KeyringProvider.class) // no position: after all that have one
public final class NoKeychain implements KeyringProvider {

    /** True once the platform has come this far down the line. */
    static volatile boolean chosen;

    private final Map<String, char[]> held = new ConcurrentHashMap<>();

    @Override
    public boolean enabled() {
        reached();
        return true;
    }

    private static void reached() {
        chosen = true;
    }

    @Override
    public char[] read(String key) {
        char[] value = held.get(key);
        return value == null ? null : value.clone();
    }

    @Override
    public void save(String key, char[] password, String description) {
        held.put(key, password.clone());
    }

    @Override
    public void delete(String key) {
        held.remove(key);
    }
}
