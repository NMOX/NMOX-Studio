package org.nmox.studio.application;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.netbeans.spi.keyring.KeyringProvider;

/**
 * The keychain the tests of this module get: it stays in this JVM's memory
 * and writes down the names it was asked for. It is registered for the
 * platform's own {@code Keyring} in {@code META-INF/services}, ahead of any
 * other, so nothing here can reach the keychain of the machine.
 */
public final class PinnedKeychain implements KeyringProvider {

    /** One call: what was asked ({@code save}, {@code read}, {@code delete}) and under which name. Never a value. */
    public record Call(String kind, String key) {
    }

    static final List<Call> CALLS = new CopyOnWriteArrayList<>();
    static final Map<String, char[]> HELD = new ConcurrentHashMap<>();
    /** A keychain that takes a save and keeps nothing: a denied prompt, a locked store. */
    static volatile boolean keepsNothing;

    @Override
    public boolean enabled() {
        return true;
    }

    @Override
    public char[] read(String key) {
        CALLS.add(new Call("read", key));
        char[] held = HELD.get(key);
        return held == null ? null : held.clone();
    }

    @Override
    public void save(String key, char[] password, String description) {
        CALLS.add(new Call("save", key));
        if (!keepsNothing) {
            HELD.put(key, password.clone());
        }
    }

    @Override
    public void delete(String key) {
        CALLS.add(new Call("delete", key));
        HELD.remove(key);
    }
}
