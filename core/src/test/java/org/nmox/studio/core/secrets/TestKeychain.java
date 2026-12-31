package org.nmox.studio.core.secrets;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.netbeans.spi.keyring.KeyringProvider;

/** The only keychain on this module's test classpath: it lives in this JVM's memory. */
public final class TestKeychain implements KeyringProvider {

    static final Map<String, String> HELD = new ConcurrentHashMap<>();
    /** A keychain that takes a save and keeps what it had: it is locked, or the person said no. */
    static volatile boolean refuses;
    /** The array the platform handed over last, which it wipes after the call. */
    static volatile char[] handed;

    @Override
    public boolean enabled() {
        return true;
    }

    @Override
    public char[] read(String key) {
        String held = HELD.get(key);
        return held == null ? null : held.toCharArray();
    }

    @Override
    public void save(String key, char[] password, String description) {
        handed = password;
        if (!refuses) {
            HELD.put(key, new String(password));
        }
    }

    @Override
    public void delete(String key) {
        HELD.remove(key);
    }
}
