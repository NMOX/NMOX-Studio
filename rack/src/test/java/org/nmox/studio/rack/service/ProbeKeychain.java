package org.nmox.studio.rack.service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.netbeans.spi.keyring.KeyringProvider;

/** A keychain in this JVM's memory that can refuse. */
public final class ProbeKeychain implements KeyringProvider {
    public static final Map<String, String> HELD = new ConcurrentHashMap<>();
    public static volatile boolean refusesSaves;
    public static volatile boolean refusesDeletes;

    @Override public boolean enabled() {
        return true;
    }

    @Override public char[] read(String key) {
        String v = HELD.get(key);
        return v == null ? null : v.toCharArray();
    }

    @Override public void save(String key, char[] password, String description) {
        if (!refusesSaves) {
            HELD.put(key, new String(password));
        }
    }

    @Override public void delete(String key) {
        if (!refusesDeletes) {
            HELD.remove(key);
        }
    }
}
