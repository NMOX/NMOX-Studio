package org.nmox.studio.core.secrets;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.netbeans.spi.keyring.KeyringProvider;

/** The only keychain on this module's test classpath: it lives in this JVM's memory. */
public final class TestKeychain implements KeyringProvider {

    static final Map<String, String> HELD = new ConcurrentHashMap<>();
    /** A keychain that takes a save or a delete and keeps what it had: it is locked, or the person said no. */
    static volatile boolean refuses;
    /** One that is locked, or was told Deny: it takes nothing, and shows nothing, without a word. */
    static volatile boolean locked;
    /** Runs inside a read, before it is answered. */
    static volatile Runnable whileReading;
    /** Runs inside the next save, before anything is kept. */
    static volatile Runnable whileSaving;
    /** Runs inside the next delete, before anything is removed. */
    static volatile Runnable whileDeleting;
    /** The array the platform handed over last, which it wipes after the call. */
    static volatile char[] handed;

    @Override
    public boolean enabled() {
        return true;
    }

    @Override
    public char[] read(String key) {
        Runnable first = whileReading;
        if (first != null && !key.equals("nmox.nothing")) {
            first.run();
        }
        String held = locked ? null : HELD.get(key);
        return held == null ? null : held.toCharArray();
    }

    @Override
    public void save(String key, char[] password, String description) {
        handed = password;
        Runnable first = whileSaving;
        if (first != null) {
            first.run();
        }
        if (!refuses && !locked) {
            HELD.put(key, new String(password));
        }
    }

    @Override
    public void delete(String key) {
        Runnable first = whileDeleting;
        if (first != null) {
            first.run();
        }
        if (!refuses && !locked) {
            HELD.remove(key);
        }
    }
}
