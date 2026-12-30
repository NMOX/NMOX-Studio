package org.nmox.studio.core.secrets;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.netbeans.api.keyring.Keyring;

import static org.assertj.core.api.Assertions.assertThat;

/** The policy every studio's secrets share: the keychain, else memory, never a file, and said once. */
class SecretStoreTest {

    private static final String NAME = "nmox.test.one";
    private final AtomicBoolean usable = new AtomicBoolean(true);
    private final List<Throwable> gaveUp = new ArrayList<>();
    private final AtomicInteger said = new AtomicInteger();
    private final SecretStore store = new SecretStore(usable::get, t -> {
        gaveUp.add(t);
        usable.set(false);
    }, new SecretStore.Warning(() -> {
        said.incrementAndGet();
        return "Keychain unavailable";
    }, () -> "Not saved this session."));

    @BeforeEach
    void empty() {
        Keyring.read(NAME); // what an earlier test queued
        TestKeychain.HELD.clear();
    }

    /** A call that fails: the platform refuses a name that is not there before it asks any keychain. */
    private void aCallFails() {
        store.readKeychain(null);
        assertThat(usable).isFalse();
    }

    @Test
    @DisplayName("a saved secret is in the keychain, comes back as a copy, and is gone from there after a delete")
    void theKeychain() {
        char[] mine = "one".toCharArray();
        assertThat(store.save(NAME, mine, "a test")).as("handed to the keychain").isTrue();
        assertThat(store.read(NAME)).containsExactly('o', 'n', 'e');
        assertThat(TestKeychain.HELD).containsEntry(NAME, "one");
        assertThat(mine).as("the caller's own array is left to the caller").containsExactly('o', 'n', 'e');
        assertThat(store.readMemory(NAME)).as("nothing is held beside the keychain").isNull();
        assertThat(store.durable()).isTrue();

        store.delete(NAME);
        assertThat(store.read(NAME)).isNull();
        assertThat(store.readText(NAME)).isEmpty();
        assertThat(TestKeychain.HELD).isEmpty();
        assertThat(gaveUp).isEmpty();
        assertThat(said).hasValue(0);
    }

    @Test
    @DisplayName("after a failed call secrets are held in memory only: the keychain is not asked again, and nothing is lost before the end")
    void memoryAfterAFailure() {
        aCallFails();

        assertThat(store.durable()).isFalse();
        assertThat(store.saveText(NAME, "two", "a test")).as("held in memory only").isFalse();
        assertThat(store.readText(NAME)).isEqualTo("two");
        char[] copy = store.read(NAME);
        java.util.Arrays.fill(copy, 'x');
        assertThat(store.readText(NAME)).as("a wiped copy does not reach what is held").isEqualTo("two");
        Keyring.read(NAME);
        assertThat(TestKeychain.HELD).as("the keychain was left alone").isEmpty();

        assertThat(store.saveToKeychain(NAME, "three".toCharArray(), "a test")).isFalse();
        assertThat(store.readText(NAME)).as("a save for the keychain alone holds nothing in memory").isEqualTo("two");
        assertThat(store.deleteFromKeychain(NAME)).isFalse();

        store.delete(NAME);
        assertThat(store.read(NAME)).isNull();
    }

    @Test
    @DisplayName("every kind of call that fails gives up the keychain, and the person is told once however often it happens")
    void saidOnce() {
        store.save(null, new char[]{'a'}, "a test");
        assertThat(gaveUp).hasSize(1);
        assertThat(store.readMemory(null)).as("and the secret is not lost").containsExactly('a');
        usable.set(true);
        store.delete(null);
        assertThat(gaveUp).hasSize(2);
        usable.set(true);
        store.read(null);
        assertThat(gaveUp).hasSize(3);
        assertThat(said).as("balloons").hasValue(1);
    }

    @Test
    @DisplayName("an owner without a balloon is not given one")
    void noBalloon() {
        SecretStore quiet = new SecretStore(() -> true, gaveUp::add, null);
        assertThat(quiet.read(null)).isNull();
        assertThat(gaveUp).hasSize(1);
    }

    @Test
    @DisplayName("a secret that reaches the keychain at last leaves memory, so an old value cannot come back")
    void memoryIsForgottenOnceTheKeychainHasIt() {
        store.holdInMemory(NAME, "old".toCharArray());
        store.saveText(NAME, "new", "a test");
        store.deleteFromKeychain(NAME);
        assertThat(store.read(NAME)).isNull();
    }

    @Test
    @DisplayName("what reads from memory never sees a value half wiped")
    void neverHalfWiped() throws Exception {
        aCallFails();
        AtomicBoolean stop = new AtomicBoolean();
        List<String> wrong = java.util.Collections.synchronizedList(new ArrayList<>());
        Thread reader = new Thread(() -> {
            while (!stop.get()) {
                String text = store.readText(NAME);
                if (!text.isEmpty() && !text.equals("a".repeat(4096))) {
                    wrong.add("a value of " + text.length() + " with other characters in it");
                }
            }
        });
        reader.start();
        for (int i = 0; i < 3000; i++) {
            store.saveText(NAME, "a".repeat(4096), "a test");
            store.delete(NAME);
        }
        stop.set(true);
        reader.join();
        assertThat(wrong).isEmpty();
    }

    @Test
    @DisplayName("ONE DOOR: no other class of the product calls the platform's keyring")
    void oneDoor() throws Exception {
        List<String> callers = new ArrayList<>();
        int read = 0;
        try (Stream<Path> modules = Files.list(Path.of(".."))) {
            for (Path src : modules.map(m -> m.resolve("src/main/java")).filter(Files::isDirectory).toList()) {
                try (Stream<Path> all = Files.walk(src)) {
                    for (Path java : all.filter(f -> f.toString().endsWith(".java")).toList()) {
                        read++;
                        String text = Files.readString(java);
                        if (text.contains("netbeans.api.keyring") || text.contains("netbeans.spi.keyring")) {
                            callers.add(java.getFileName().toString());
                        }
                    }
                }
            }
        }
        assertThat(read).isGreaterThan(900);
        assertThat(callers).containsExactly("SecretStore.java");
    }
}
