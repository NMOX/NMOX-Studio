package org.nmox.studio.application;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.netbeans.api.keyring.Keyring;
import org.netbeans.spi.keyring.KeyringProvider;
import org.nmox.studio.rack.engine.KvasirProvider;
import org.nmox.studio.rack.service.KvasirKeys;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * What becomes of a secret when the keychain refuses a call in between, or
 * two windows write it at once. The platform answers null to a refused read,
 * as it does when nothing is there; so an older copy that was left behind was
 * once written over the newer secret (found by the review of 3.24.6, whose
 * probes these are). No value here is a real one.
 */
@Timeout(60)
class SecretReplacedOrRefusedTest {

    static final Map<String, char[]> HELD = new ConcurrentHashMap<>();
    /** The reads that are refused, by name: the platform logs it and answers null. */
    static final java.util.Set<String> REFUSED = ConcurrentHashMap.newKeySet();
    static volatile CountDownLatch reading, goOn;

    static final class Chain implements KeyringProvider {
        public boolean enabled() { return true; }
        public char[] read(String key) {
            char[] held = HELD.get(key);
            char[] answer = REFUSED.contains(key) || held == null ? null : held.clone();
            CountDownLatch r = reading, g = goOn;
            if (r != null && key.startsWith("nmox.cloud.")) {
                reading = null;
                r.countDown();
                try { g.await(20, TimeUnit.SECONDS); } catch (InterruptedException e) { throw new IllegalStateException(e); }
            }
            return answer;
        }
        public void save(String key, char[] password, String description) { HELD.put(key, password.clone()); }
        public void delete(String key) { HELD.remove(key); }
    }

    Field provider;
    Object was;
    Class<?> tokens;
    final String prefKey = "hetznerToken";
    final String name = "nmox.cloud." + prefKey;

    @BeforeEach
    void ours() throws Exception {
        Keyring.read("nmox.test.settle");
        provider = Keyring.class.getDeclaredField("PROVIDER");
        provider.setAccessible(true);
        was = provider.get(null);
        provider.set(null, new Chain());
        HELD.clear();
        REFUSED.clear();
        reading = goOn = null;
        tokens = Class.forName("org.nmox.studio.infra.api.CloudTokens");
        for (Class<?> c : new Class<?>[]{tokens, KvasirKeys.class}) {
            Field f = c.getDeclaredField("keyringUsable");
            f.setAccessible(true);
            f.set(null, true);
        }
        Field env = KvasirKeys.class.getDeclaredField("env");
        env.setAccessible(true);
        env.set(null, (java.util.function.Function<String, String>) n -> null);
        m(tokens, "forgetForTest", String.class).invoke(null, prefKey);
    }

    @AfterEach
    void back() throws Exception {
        Keyring.read("nmox.test.settle");
        m(tokens, "forgetForTest", String.class).invoke(null, prefKey);
        provider.set(null, was);
    }

    static Method m(Class<?> c, String n, Class<?>... p) throws Exception {
        Method m = c.getDeclaredMethod(n, p);
        m.setAccessible(true);
        return m;
    }

    String token() throws Exception {
        Object hetzner = Class.forName("org.nmox.studio.infra.api.CloudProvider").getEnumConstants()[1];
        return (String) m(hetzner.getClass(), "token").invoke(hetzner);
    }

    void options(String value) throws Exception {
        Class<?> panel = Class.forName("org.nmox.studio.rack.options.RackOptionsPanelController");
        m(panel, "storeIfSet", char[].class, String.class).invoke(panel.getDeclaredConstructor().newInstance(), value.toCharArray(), prefKey);
    }

    static void settle() { Keyring.read("nmox.test.settle"); }

    @Test
    @DisplayName("a refused read after Options wrote does not take the session's working token away")
    void aRefusedReadKeepsTheWorkingToken() throws Exception {
        HELD.put(name, "old".toCharArray());
        assertThat(token()).isEqualTo("old");
        REFUSED.add(name);
        options("new");
        settle();
        assertThat(HELD.get(name)).containsExactly('n', 'e', 'w');
        assertThat(token()).as("some token, as before the change").isNotNull();
    }

    @Test
    @DisplayName("where there is no keychain, a token typed in Options does not take the plain copy of an old release away")
    void noKeychainKeepsNothing() throws Exception {
        Field chosen = org.nmox.studio.core.secrets.NoKeychain.class.getDeclaredField("chosen");
        chosen.setAccessible(true);
        java.util.prefs.Preferences old = org.openide.util.NbPreferences.root().node("nmox/cloud");
        old.put(prefKey, "legacy");
        provider.set(null, new org.nmox.studio.core.secrets.NoKeychain());
        chosen.set(null, true);
        try {
            options("typed-now");
            assertThat(token()).as("until the end of this start").isEqualTo("typed-now");
            assertThat(old.get(prefKey, null)).isEqualTo("legacy");
        } finally {
            chosen.set(null, false);
            old.remove(prefKey);
            provider.set(null, new Chain());
            options("kept"); // ends the note that the one before it was replaced
        }
    }

    @Test
    @DisplayName("a token replaced in Options while the first read is still waiting for the keychain is the one used")
    void aFirstReadUnderWay() throws Exception {
        HELD.put(name, "old".toCharArray());
        CountDownLatch r = new CountDownLatch(1);
        goOn = new CountDownLatch(1);
        reading = r;
        CompletableFuture<String> first = CompletableFuture.supplyAsync(() -> {
            try { return token(); } catch (Exception e) { throw new IllegalStateException(e); }
        });
        assertThat(r.await(10, TimeUnit.SECONDS)).isTrue();
        CompletableFuture<Void> opts = CompletableFuture.runAsync(() -> {
            try { options("new"); } catch (Exception e) { throw new IllegalStateException(e); }
        });
        try { opts.get(1, TimeUnit.SECONDS); } catch (TimeoutException waitsForTheFirstRead) { }
        goOn.countDown();
        first.get(10, TimeUnit.SECONDS);
        opts.get(10, TimeUnit.SECONDS);
        settle();
        assertThat(HELD.get(name)).containsExactly('n', 'e', 'w');
        assertThat(token()).as("until a restart").isEqualTo("new");
    }

    @Test
    @DisplayName("a token stored in the designer while Options' read is under way is the one used")
    void twoWindowsAtOnce() throws Exception {
        HELD.put(name, "old".toCharArray());
        token();
        CountDownLatch r = new CountDownLatch(1);
        goOn = new CountDownLatch(1);
        reading = r;
        CompletableFuture<Void> opts = CompletableFuture.runAsync(() -> {
            try { options("from-options"); } catch (Exception e) { throw new IllegalStateException(e); }
        });
        assertThat(r.await(10, TimeUnit.SECONDS)).isTrue();
        CompletableFuture<Void> designer = CompletableFuture.runAsync(() -> {
            try { m(tokens, "store", String.class, String.class, String.class).invoke(null, prefKey, "from-designer", "a test"); }
            catch (Exception e) { throw new IllegalStateException(e); }
        });
        try { designer.get(1, TimeUnit.SECONDS); } catch (TimeoutException waits) { }
        goOn.countDown();
        opts.get(10, TimeUnit.SECONDS);
        designer.get(10, TimeUnit.SECONDS);
        settle();
        assertThat(token()).as("what the keychain holds").isEqualTo(new String(HELD.get(name)));
    }

    @Test
    @DisplayName("one refused read-back does not leave the plain-text token on disk for good")
    void noPlainCopyIsLeft() throws Exception {
        java.util.prefs.Preferences old = org.openide.util.NbPreferences.root().node("nmox/cloud");
        String made = "probe" + System.nanoTime();
        old.put(made, "legacy");
        try {
            Method read = m(tokens, "read", String.class, String.class);
            REFUSED.add("nmox.cloud." + made);
            read.invoke(null, made, "a test");
            settle();
            REFUSED.clear();
            assertThat(read.invoke(null, made, "a test")).isEqualTo("legacy");
            assertThat(read.invoke(null, made, "a test")).isEqualTo("legacy");
            assertThat(HELD).containsKey("nmox.cloud." + made);
            assertThat(old.get(made, null)).as("the plain copy beside the keychain's").isNull();
        } finally {
            old.remove(made);
        }
    }

    @Test
    @DisplayName("after one refused read-back a second refused read does not write the older token over a newer one")
    void aNewerTokenIsNotWrittenOver() throws Exception {
        java.util.prefs.Preferences old = org.openide.util.NbPreferences.root().node("nmox/cloud");
        String made = "probe" + System.nanoTime();
        String key = "nmox.cloud." + made;
        old.put(made, "legacy");
        try {
            Method read = m(tokens, "read", String.class, String.class);
            REFUSED.add(key);
            read.invoke(null, made, "a test"); // migrated, the read-back refused
            settle();
            REFUSED.clear();
            read.invoke(null, made, "a test"); // a good session in between
            HELD.put(key, "newer".toCharArray()); // what Options writes
            REFUSED.add(key);
            read.invoke(null, made, "a test");
            settle();
            assertThat(new String(HELD.get(key))).as("the newer token, in the keychain").isEqualTo("newer");
        } finally {
            old.remove(made);
        }
    }

    @Test
    @DisplayName("the same for a KVASIR key from before 2.95.0: a newer key is not written over")
    void aNewerKeyIsNotWrittenOver() throws Exception {
        HELD.put("nmox.oracle.apikey", "legacy".toCharArray());
        REFUSED.add("nmox.kvasir.apikey");
        KvasirKeys.read(KvasirProvider.ANTHROPIC);
        settle();
        REFUSED.clear();
        KvasirKeys.read(KvasirProvider.ANTHROPIC);
        KvasirKeys.save(KvasirProvider.ANTHROPIC, "newer".toCharArray());
        settle();
        REFUSED.add("nmox.kvasir.apikey");
        KvasirKeys.read(KvasirProvider.ANTHROPIC);
        settle();
        assertThat(new String(HELD.get("nmox.kvasir.apikey"))).isEqualTo("newer");
    }

    @Test
    @DisplayName("a token replaced in Options before anything read it retires the older plain copy, which is not written over it later")
    void replacedBeforeTheFirstRead() throws Exception {
        java.util.prefs.Preferences old = org.openide.util.NbPreferences.root().node("nmox/cloud");
        String made = "probe" + System.nanoTime();
        String key = "nmox.cloud." + made;
        old.put(made, "legacy");
        try {
            HELD.put(key, "newer".toCharArray());
            org.nmox.studio.core.secrets.SecretStore.writtenElsewhere(key);
            assertThat(old.get(made, null)).isNull();
            REFUSED.add(key);
            m(tokens, "read", String.class, String.class).invoke(null, made, "a test");
            settle();
            assertThat(new String(HELD.get(key))).isEqualTo("newer");
        } finally {
            old.remove(made);
        }
    }
}
