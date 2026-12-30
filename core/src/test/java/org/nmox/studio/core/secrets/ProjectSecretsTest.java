package org.nmox.studio.core.secrets;

import java.io.File;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.netbeans.api.keyring.Keyring;
import org.nmox.studio.core.util.PersonalState;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** A secret belongs to one project folder, and one an older release kept for "anybody" is used only after a yes. */
class ProjectSecretsTest {

    private static final String OLDER = "nmox.test.older.shop";

    @TempDir
    File ours;
    @TempDir
    File theirs;
    private final SecretStore store = new SecretStore(() -> true, t -> {
        throw new AssertionError(t);
    }, null);
    private final ProjectSecrets secrets = new ProjectSecrets(store, "nmox.test.project.", "nmox.test.older.", "a test");
    private final AtomicInteger asked = new AtomicInteger();

    @BeforeEach
    void empty() {
        settled();
        TestKeychain.HELD.clear();
    }

    /** A read waits for the saves and deletes that are queued ahead of it. */
    private static void settled() {
        Keyring.read("nmox.test.settle");
    }

    private BooleanSupplier says(boolean yes) {
        return () -> {
            asked.incrementAndGet();
            return yes;
        };
    }

    private String kept(File project) {
        char[] value = secrets.read(project, "shop");
        return value == null ? null : new String(value);
    }

    private static String name(File project) {
        return "nmox.test.project." + PersonalState.key(project) + ".shop";
    }

    @Test
    @DisplayName("two projects that name the same thing keep two secrets, and removing one leaves the other")
    void oneEach() {
        secrets.save(ours, "shop", "one".toCharArray());
        secrets.save(theirs, "shop", "two".toCharArray());
        assertThat(kept(ours)).isEqualTo("one");
        assertThat(kept(theirs)).isEqualTo("two");
        settled();
        assertThat(TestKeychain.HELD).containsOnlyKeys(name(ours), name(theirs));

        secrets.delete(ours, "shop");
        assertThat(kept(ours)).isNull();
        assertThat(kept(theirs)).isEqualTo("two");
        secrets.save(theirs, "shop", null);
        assertThat(kept(theirs)).as("null is a removal").isNull();
    }

    @Test
    @DisplayName("nothing an older release kept is handed out by a read: a copied project cannot name its way to it")
    void theOlderOneIsNotRead() {
        TestKeychain.HELD.put(OLDER, "old");
        assertThat(kept(ours)).isNull();
    }

    @Test
    @DisplayName("after a yes this project keeps a copy, the older one stays for the project it was typed in, and that one is asked for itself")
    void yes() {
        TestKeychain.HELD.put(OLDER, "old");
        secrets.settleOlder(ours, "shop", says(true));
        secrets.settleOlder(ours, "shop", says(true));
        assertThat(asked).as("asked once").hasValue(1);
        assertThat(kept(ours)).isEqualTo("old");
        assertThat(kept(theirs)).as("a yes is for one project").isNull();
        assertThat(TestKeychain.HELD).containsEntry(OLDER, "old");
        secrets.settleOlder(theirs, "shop", says(true));
        assertThat(asked).hasValue(2);
        assertThat(kept(theirs)).isEqualTo("old");
    }

    @Test
    @DisplayName("after a no nothing is kept here and nothing is asked again, and the older one stays")
    void no() {
        TestKeychain.HELD.put(OLDER, "old");
        secrets.settleOlder(ours, "shop", says(false));
        secrets.settleOlder(ours, "shop", says(true));
        assertThat(asked).hasValue(1);
        assertThat(kept(ours)).isNull();
        assertThat(TestKeychain.HELD).containsOnlyKeys(OLDER);
    }

    @Test
    @DisplayName("nobody is asked when this project keeps one, or when there is no older one")
    void nothingToAsk() {
        secrets.settleOlder(ours, "shop", says(true));
        secrets.save(ours, "shop", "mine".toCharArray());
        TestKeychain.HELD.put(OLDER, "old");
        secrets.settleOlder(ours, "shop", says(true));
        assertThat(asked).hasValue(0);
        assertThat(kept(ours)).isEqualTo("mine");
    }

    @Test
    @DisplayName("one typed while the question was open is newer than the one asked about, and stays")
    void typedMeanwhile() {
        TestKeychain.HELD.put(OLDER, "old");
        secrets.settleOlder(ours, "shop", () -> {
            secrets.save(ours, "shop", "typed".toCharArray());
            return true;
        });
        assertThat(kept(ours)).isEqualTo("typed");
    }

    @Test
    @DisplayName("a removal takes the older copy too when it is the same secret, and leaves another one alone")
    void removal() {
        TestKeychain.HELD.put(OLDER, "old");
        secrets.save(theirs, "shop", "another".toCharArray());
        secrets.delete(theirs, "shop");
        settled();
        assertThat(TestKeychain.HELD).as("not this project's").containsOnlyKeys(OLDER);
        secrets.delete(theirs, "shop");
        settled();
        assertThat(TestKeychain.HELD).as("nothing was kept here").containsOnlyKeys(OLDER);

        secrets.settleOlder(ours, "shop", says(true));
        secrets.delete(ours, "shop");
        settled();
        assertThat(TestKeychain.HELD).as("removed means removed").isEmpty();
    }

    @Test
    @DisplayName("today's names may not begin like the older ones: an item could then be named to reach another project's")
    void namesApart() {
        assertThatThrownBy(() -> new ProjectSecrets(store, "nmox.a.project.", "nmox.a.", "a test"))
                .isInstanceOf(IllegalArgumentException.class);
        secrets.save(ours, null, "x".toCharArray());
        secrets.delete(ours, null);
        secrets.settleOlder(ours, null, says(true));
        assertThat(secrets.read(ours, null)).isNull();
        assertThat(asked).hasValue(0);
    }
}
