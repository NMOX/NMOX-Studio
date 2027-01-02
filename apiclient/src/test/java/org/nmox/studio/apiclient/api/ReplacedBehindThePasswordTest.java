package org.nmox.studio.apiclient.api;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.netbeans.api.keyring.Keyring;
import org.netbeans.spi.keyring.KeyringProvider;
import org.nmox.studio.core.secrets.NoKeychain;
import org.nmox.studio.core.secrets.SecretStore;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Three starts: a secret is saved; the master password is refused and another
 * one is typed and allowed to a second server; the password is given again.
 * The first secret must not go to the second server: nobody was asked about
 * it (found by the review of 3.24.27). No value here is a real one.
 */
class ReplacedBehindThePasswordTest {

    private static final class Disk implements KeyringProvider {
        final Map<String, String> held = new ConcurrentHashMap<>();
        @Override public boolean enabled() { return true; }
        @Override public char[] read(String key) { return held.containsKey(key) ? held.get(key).toCharArray() : null; }
        @Override public void save(String key, char[] value, String description) { held.put(key, new String(value)); }
        @Override public void delete(String key) { held.remove(key); }
    }

    private final Disk disk = new Disk();
    private Object was;
    private boolean usable;
    private boolean foundNone;

    private static Field field(Class<?> of, String name) throws Exception {
        Field f = of.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    private static void start(KeyringProvider keychain) throws Exception {
        field(Keyring.class, "PROVIDER").set(null, keychain);
        field(NoKeychain.class, "chosen").set(null, keychain instanceof NoKeychain);
        ApiSecrets.keyringUsable = true;
        ((Map<?, ?>) field(SecretStore.class, "memory").get(null)).clear(); // what ends with the application
    }

    @BeforeEach
    void before() throws Exception {
        Keyring.read("nmox.test.settle");
        was = field(Keyring.class, "PROVIDER").get(null);
        usable = ApiSecrets.keyringUsable;
        foundNone = field(NoKeychain.class, "chosen").getBoolean(null);
    }

    @AfterEach
    void after() throws Exception {
        start(disk);
        Keyring.read("nmox.test.settle");
        field(Keyring.class, "PROVIDER").set(null, was);
        ApiSecrets.keyringUsable = usable;
        field(NoKeychain.class, "chosen").setBoolean(null, foundNone);
    }

    @Test
    @DisplayName("a token is not sent where only the one typed after it was allowed to go")
    void token(@TempDir Path folder) throws Exception {
        File dir = folder.toFile();
        start(disk);
        SavedTokens.store(dir, "r1", "first", "https://api.example");
        assertThat(ApiSecrets.readToken(dir, "r1")).isEqualTo("first");
        start(new NoKeychain());
        assertThat(SavedTokens.store(dir, "r1", "second", "https://staging.example")).isEqualTo(SavedTokens.Result.SAVED);
        assertThat(ApiSecrets.readToken(dir, "r1")).as("it can be used").isEqualTo("second");
        start(disk);
        assertThat(disk.held).as("the first one is still there").containsValue("first");
        assertThat(ApiSecrets.readToken(dir, "r1")).isEmpty();
    }

    @Test
    @DisplayName("a secret variable is not sent where only the one typed after it was allowed to go")
    void variable(@TempDir Path folder) throws Exception {
        File dir = folder.toFile();
        start(disk);
        StoredSecrets.written(dir, "env", List.of(SecretVariables.Op.save("key", "first")));
        start(new NoKeychain());
        StoredSecrets.written(dir, "env", List.of(SecretVariables.Op.save("key", "second")));
        assertThat(SecretVariables.read(dir, "env", List.of("key"))).containsEntry("key", "second");
        start(disk);
        assertThat(disk.held).containsValue("first");
        assertThat(SecretVariables.read(dir, "env", List.of("key")).values()).doesNotContain("first");
    }
}
