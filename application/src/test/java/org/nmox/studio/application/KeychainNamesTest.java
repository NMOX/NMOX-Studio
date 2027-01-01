package org.nmox.studio.application;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import java.util.function.Function;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.netbeans.api.keyring.Keyring;
import org.netbeans.spi.keyring.KeyringProvider;
import org.nmox.studio.apiclient.api.ApiSecrets;
import org.nmox.studio.core.util.PersonalState;
import org.nmox.studio.dbstudio.engine.Passwords;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.nmox.studio.dbstudio.model.DbEngine;
import org.nmox.studio.rack.engine.KvasirProvider;
import org.nmox.studio.rack.service.KvasirKeys;
import org.nmox.studio.ui.irc.engine.IrcSecrets;
import org.nmox.studio.web3.io.RpcSecrets;
import org.openide.util.Lookup;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A changed keychain name is a person's secret silently gone: the old entry
 * is still there and nothing asks for it. So every name each studio files a
 * secret under is written out here, whole, and each is seen where it counts:
 * in the call the platform's keyring makes to the keychain, for a save, a
 * read and a delete.
 *
 * <p>{@link CompatibilityPageGateTest} holds the page people read against the
 * names in the source; this holds what the source does.
 */
class KeychainNamesTest {

    private static final String VALUE = "a-test-value";

    @TempDir
    Path personal;
    @TempDir
    File workspace;
    private final List<Runnable> undo = new ArrayList<>();

    @BeforeEach
    void ourKeychain() throws Exception {
        KeyringProvider first = Lookup.getDefault().lookupAll(KeyringProvider.class).stream()
                .filter(KeyringProvider::enabled).findFirst().orElse(null);
        assertThat(first).as("the keychain the platform will choose is this test's own").isInstanceOf(PinnedKeychain.class);
        for (Class<?> c : List.of(ApiSecrets.class, Passwords.class, KvasirKeys.class, IrcSecrets.class, RpcSecrets.class,
                Class.forName("org.nmox.studio.infra.api.CloudTokens"))) {
            set(c, "keyringUsable", true);
        }
        set(KvasirKeys.class, "env", (Function<String, String>) name -> null);
        PersonalState.setBaseForTest(personal);
        forget();
    }

    @AfterEach
    void putBack() {
        undo.forEach(Runnable::run);
        PersonalState.setBaseForTest(null);
        forget();
    }

    private void set(Class<?> c, String field, Object value) throws Exception {
        Field f = c.getDeclaredField(field);
        f.setAccessible(true);
        Object was = f.get(null);
        f.set(null, value);
        undo.add(() -> {
            try {
                f.set(null, was);
            } catch (IllegalAccessException ex) {
                throw new AssertionError(ex);
            }
        });
    }

    private static void forget() {
        settle();
        PinnedKeychain.keepsNothing = false;
        PinnedKeychain.CALLS.clear();
        PinnedKeychain.HELD.clear();
        try { // and what was removed: an older key is found by a user directory that has removed none
            org.openide.util.NbPreferences.root().node("nmox/secrets/removed").clear();
        } catch (java.util.prefs.BackingStoreException ex) {
            throw new AssertionError(ex);
        }
    }

    /** Saves and deletes are only queued; a read waits for what is queued ahead of it. */
    private static void settle() {
        Keyring.read("nmox.test.settle");
        PinnedKeychain.CALLS.removeIf(c -> c.key().equals("nmox.test.settle"));
    }

    private interface Doing {
        void run() throws Exception;
    }

    /** The name a save, then a read, then a delete go to: one and the same, and the value is found under it. */
    private static void filedUnder(String name, Doing save, Doing read, Doing delete) throws Exception {
        filedUnder(name, VALUE, save, read, delete);
    }

    private static void filedUnder(String name, String kept, Doing save, Doing read, Doing delete) throws Exception {
        forget();
        save.run();
        settle();
        assertThat(PinnedKeychain.HELD).as("what the save left in the keychain").containsOnlyKeys(name);
        assertThat(new String(PinnedKeychain.HELD.get(name))).isEqualTo(kept);
        PinnedKeychain.CALLS.clear();
        read.run();
        settle();
        assertThat(PinnedKeychain.CALLS).as("the read").contains(new PinnedKeychain.Call("read", name));
        delete.run();
        settle();
        assertThat(PinnedKeychain.HELD).as("after the delete").isEmpty();
        assertThat(PinnedKeychain.CALLS).as("the delete").contains(new PinnedKeychain.Call("delete", name));
    }

    @Test
    @DisplayName("a database password is filed under nmox.project.db.<folder>.<connection>, after its server and a line end; the one from before 3.24.8, under nmox.db.<connection>, is copied after a yes")
    void databasePasswords() throws Exception {
        String name = "nmox.project.db." + PersonalState.key(workspace) + ".orders";
        ConnectionSpec orders = new ConnectionSpec("orders", "orders", DbEngine.POSTGRES, "db.example", -1, "", "", "");
        String kept = "db.example:5432\n" + VALUE;
        filedUnder(name, kept, () -> Passwords.save(workspace, orders, VALUE.toCharArray()),
                () -> assertThat(Passwords.read(workspace, orders)).containsExactly(VALUE.toCharArray()),
                () -> Passwords.delete(workspace, "orders"));
        olderIsCopied("nmox.db.orders", name, kept, () -> Passwords.settle(workspace, orders, () -> true, typedFor -> false));
    }

    @Test
    @DisplayName("a secret RPC address is filed under nmox.project.web3.<folder>.<network>; the one from before 3.24.8, under nmox.web3.<network>, is copied after a yes")
    void rpcAddresses() throws Exception {
        String name = "nmox.project.web3." + PersonalState.key(workspace) + ".sepolia";
        filedUnder(name, () -> RpcSecrets.save(workspace, "sepolia", VALUE.toCharArray()),
                () -> assertThat(RpcSecrets.read(workspace, "sepolia")).containsExactly(VALUE.toCharArray()),
                () -> RpcSecrets.delete(workspace, "sepolia"));
        olderIsCopied("nmox.web3.sepolia", name, VALUE, () -> RpcSecrets.settleOlder(workspace, "sepolia", () -> true));
    }

    private static void olderIsCopied(String older, String name, String kept, Doing settle) throws Exception {
        forget();
        PinnedKeychain.HELD.put(older, VALUE.toCharArray());
        settle.run();
        settle();
        assertThat(PinnedKeychain.HELD).containsOnlyKeys(older, name);
        assertThat(new String(PinnedKeychain.HELD.get(name))).isEqualTo(kept);
    }

    @Test
    @DisplayName("a NickServ password is filed under nmox.irc.<network>")
    void ircPasswords() throws Exception {
        filedUnder("nmox.irc.libera", () -> IrcSecrets.save("libera", VALUE),
                () -> assertThat(IrcSecrets.read("libera")).isEqualTo(VALUE), () -> IrcSecrets.delete("libera"));
    }

    @Test
    @DisplayName("API Studio files a token under nmox.api.req.<folder>.<request>, an older one under nmox.api.<request>, a variable under nmox.api.var.<...>")
    void apiStudio() throws Exception {
        String folder = PersonalState.key(workspace);
        filedUnder("nmox.api.req." + folder + ".r-1", () -> ApiSecrets.saveToken(workspace, "r-1", VALUE),
                () -> assertThat(ApiSecrets.readToken(workspace, "r-1")).isEqualTo(VALUE),
                () -> ApiSecrets.deleteToken(workspace, "r-1"));
        filedUnder("nmox.api.r-1", () -> ApiSecrets.save("r-1", VALUE),
                () -> assertThat(ApiSecrets.read("r-1")).isEqualTo(VALUE), () -> ApiSecrets.delete("r-1"));
        filedUnder("nmox.api.var.f.e.key", () -> ApiSecrets.saveVariable("var.f.e.key", VALUE),
                () -> assertThat(ApiSecrets.readVariable("var.f.e.key")).isEqualTo(VALUE),
                () -> ApiSecrets.deleteVariable("var.f.e.key"));
    }

    @Test
    @DisplayName("each KVASIR provider's key has its own name, and the one from before 2.95.0 is still read")
    void kvasirKeys() throws Exception {
        TreeMap<String, String> names = new TreeMap<>();
        for (KvasirProvider p : KvasirProvider.values()) {
            names.put(p.name(), p.keyringName());
        }
        assertThat(names).containsExactlyInAnyOrderEntriesOf(new TreeMap<>(java.util.Map.of(
                "ANTHROPIC", "nmox.kvasir.apikey",
                "OPENAI", "nmox.kvasir.openai.apikey",
                "GOOGLE", "nmox.kvasir.google.apikey",
                "LOCAL", "nmox.kvasir.local.apikey")));
        for (KvasirProvider p : List.of(KvasirProvider.ANTHROPIC, KvasirProvider.OPENAI, KvasirProvider.GOOGLE)) {
            filedUnder(names.get(p.name()), () -> KvasirKeys.save(p, VALUE.toCharArray()),
                    () -> assertThat(KvasirKeys.read(p)).containsExactly(VALUE.toCharArray()), () -> KvasirKeys.delete(p));
        }
        forget();
        PinnedKeychain.HELD.put("nmox.oracle.apikey", VALUE.toCharArray());
        assertThat(KvasirKeys.read(KvasirProvider.ANTHROPIC)).containsExactly(VALUE.toCharArray());
        settle();
        assertThat(PinnedKeychain.HELD).as("moved to today's name, once").containsOnlyKeys("nmox.kvasir.apikey");
    }

    @Test
    @DisplayName("a cloud token is filed under nmox.cloud.<provider's own word>, from both windows that take one")
    void cloudTokens() throws Exception {
        Class<?> tokens = Class.forName("org.nmox.studio.infra.api.CloudTokens");
        Method store = method(tokens, "store", String.class, String.class, String.class);
        Method read = method(tokens, "read", String.class, String.class);
        // a made-up provider: a real one's name would clear the old preference of whoever runs this
        filedUnder("nmox.cloud.probeToken", () -> store.invoke(null, "probeToken", VALUE, "a test"),
                () -> assertThat(read.invoke(null, "probeToken", "a test")).isEqualTo(VALUE),
                () -> store.invoke(null, "probeToken", "", "a test"));

        List<String> words = new ArrayList<>();
        Class<?> providers = Class.forName("org.nmox.studio.infra.api.CloudProvider");
        Field word = providers.getDeclaredField("prefKey");
        word.setAccessible(true);
        for (Object provider : providers.getEnumConstants()) {
            words.add((String) word.get(provider));
        }
        assertThat(words).containsExactly("doToken", "hetznerToken", "cloudflareToken");

        // Options ▸ Rack takes the same three tokens
        Class<?> panel = Class.forName("org.nmox.studio.rack.options.RackOptionsPanelController");
        Method storeIfSet = method(panel, "storeIfSet", char[].class, String.class);
        Object controller = panel.getDeclaredConstructor().newInstance();
        for (String w : words) {
            forget();
            storeIfSet.invoke(controller, VALUE.toCharArray(), w);
            settle();
            assertThat(PinnedKeychain.HELD).containsOnlyKeys("nmox.cloud." + w);
        }
    }

    @Test
    @DisplayName("a KVASIR key from before 2.95.0 stays where it was when the keychain does not keep the new entry")
    void anOlderKeyIsNotLostWhenTheKeychainKeepsNothing() {
        PinnedKeychain.HELD.put("nmox.oracle.apikey", VALUE.toCharArray());
        PinnedKeychain.keepsNothing = true;
        assertThat(KvasirKeys.read(KvasirProvider.ANTHROPIC)).as("still usable now").containsExactly(VALUE.toCharArray());
        settle();
        assertThat(PinnedKeychain.HELD).as("the only copy there is").containsOnlyKeys("nmox.oracle.apikey");

        PinnedKeychain.keepsNothing = false;
        assertThat(KvasirKeys.read(KvasirProvider.ANTHROPIC)).containsExactly(VALUE.toCharArray());
        settle();
        assertThat(PinnedKeychain.HELD).as("moved the next time").containsOnlyKeys("nmox.kvasir.apikey");
    }

    @Test
    @DisplayName("a cloud token from before 1.36 leaves the settings file only once the keychain really holds it")
    void anOlderCloudTokenIsNotLost() throws Exception {
        Method read = method(Class.forName("org.nmox.studio.infra.api.CloudTokens"), "read", String.class, String.class);
        java.util.prefs.Preferences old = org.openide.util.NbPreferences.root().node("nmox/cloud");
        String made = "probeToken" + System.nanoTime();
        old.put(made, VALUE);
        undo.add(() -> old.remove(made));

        PinnedKeychain.keepsNothing = true;
        assertThat(read.invoke(null, made, "a test")).isEqualTo(VALUE);
        assertThat(old.get(made, null)).as("the only copy there is").isEqualTo(VALUE);

        PinnedKeychain.keepsNothing = false;
        assertThat(read.invoke(null, made, "a test")).isEqualTo(VALUE);
        assertThat(old.get(made, null)).as("no plain copy beside the keychain's").isNull();
        assertThat(PinnedKeychain.HELD).containsOnlyKeys("nmox.cloud." + made);
    }

    @Test
    @DisplayName("a cloud token replaced in Options is the one the next deploy uses: the designer does not keep the old one until a restart")
    void aTokenReplacedInOptionsIsUsed() throws Exception {
        Method forget = method(Class.forName("org.nmox.studio.infra.api.CloudTokens"), "forgetForTest", String.class);
        forget.invoke(null, "hetznerToken");
        undo.add(() -> {
            try {
                forget.invoke(null, "hetznerToken");
            } catch (ReflectiveOperationException ex) {
                throw new AssertionError(ex);
            }
        });
        PinnedKeychain.HELD.put("nmox.cloud.hetznerToken", "the-old-one".toCharArray());
        Object hetzner = Class.forName("org.nmox.studio.infra.api.CloudProvider").getEnumConstants()[1];
        Method token = method(hetzner.getClass(), "token");
        assertThat(token.invoke(hetzner)).isEqualTo("the-old-one");

        Class<?> panel = Class.forName("org.nmox.studio.rack.options.RackOptionsPanelController");
        method(panel, "storeIfSet", char[].class, String.class)
                .invoke(panel.getDeclaredConstructor().newInstance(), "the-new-one".toCharArray(), "hetznerToken");

        assertThat(token.invoke(hetzner)).isEqualTo("the-new-one");
    }

    @Test
    @DisplayName("the Agent Port's token is filed under nmox.agentport.token")
    void agentPort() throws Exception {
        Class<?> keep = Class.forName("org.nmox.studio.rack.mcp.AgentPortKeep");
        Field key = keep.getDeclaredField("TOKEN_KEY");
        key.setAccessible(true);
        assertThat(key.get(null)).isEqualTo("nmox.agentport.token");
        Class<?> keychain = Class.forName("org.nmox.studio.rack.mcp.AgentPortKeep$KeyringSecrets");
        Field instance = keychain.getDeclaredField("INSTANCE");
        instance.setAccessible(true);
        Object it = instance.get(null);
        String name = (String) key.get(null);
        filedUnder("nmox.agentport.token",
                () -> method(keychain, "save", String.class, char[].class, String.class).invoke(it, name, VALUE.toCharArray(), "a test"),
                () -> assertThat((char[]) method(keychain, "read", String.class).invoke(it, name)).containsExactly(VALUE.toCharArray()),
                () -> method(keychain, "delete", String.class).invoke(it, name));
    }

    private static Method method(Class<?> c, String name, Class<?>... parameters) throws Exception {
        Method m = c.getDeclaredMethod(name, parameters);
        m.setAccessible(true);
        return m;
    }
}
