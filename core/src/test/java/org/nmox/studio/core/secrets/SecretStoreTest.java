package org.nmox.studio.core.secrets;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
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
        TestKeychain.refuses = false;
        TestKeychain.whileSaving = null;
        TestKeychain.whileDeleting = null;
        NoKeychain.chosen = false;
    }

    @AfterEach
    void asItWas() {
        TestKeychain.refuses = false;
        NoKeychain.chosen = false;
        store.forgetMemory(NAME); // one memory for every store
        StillThere.clear(NAME);
    }

    @Test
    @DisplayName("a secret the keychain refuses is said, used until the end, and offered to it again by the next save")
    void refused() {
        store.saveText(NAME, "old", "a test");
        TestKeychain.refuses = true;
        assertThat(store.saveText(NAME, "new", "a test")).as("kept").isFalse();
        assertThat(said).as("balloons").hasValue(1);
        assertThat(store.readText(NAME)).as("the one typed last, not the one the keychain still has").isEqualTo("new");
        assertThat(gaveUp).as("one no does not give up the keychain").isEmpty();
        assertThat(store.durable()).as("the Agent Port asks whether its token outlives the app").isFalse();
        SecretStore another = new SecretStore(() -> true, gaveUp::add, null);
        assertThat(another.readText(NAME)).as("another window's store has the same one").isEqualTo("new");
        assertThat(another.durable()).as("and is not asked about it").isTrue();

        TestKeychain.refuses = false;
        assertThat(store.saveText(NAME, "new", "a test")).isTrue();
        assertThat(TestKeychain.HELD).containsEntry(NAME, "new");
        assertThat(store.readMemory(NAME)).isNull();
        assertThat(store.durable()).isTrue();
    }

    @Test
    @DisplayName("a removed secret the keychain did not delete is given to nobody, in this start and the next, and the person is told")
    void removedAndStillThere() {
        store.saveText(NAME, "old", "a test");
        TestKeychain.refuses = true;
        store.saveText(NAME, "new", "a test");
        int before = balloons();
        assertThat(store.delete(NAME)).as("gone").isFalse();
        assertThat(TestKeychain.HELD).as("the keychain said no").containsEntry(NAME, "old");
        assertThat(store.read(NAME)).isNull();
        assertThat(store.readKeychain(NAME)).as("for an owner that looks there itself").isNull();
        assertThat(balloons()).as("balloons").isEqualTo(before + 1);

        SecretStore.startAgainForTest();
        assertThat(store.read(NAME)).as("the next start, and it still says no").isNull();
        SecretStore.startAgainForTest();
        TestKeychain.refuses = false;
        assertThat(store.read(NAME)).as("the start after it").isNull();
        assertThat(TestKeychain.HELD).as("asked once more, and gone").isEmpty();
        SecretStore.startAgainForTest();
        assertThat(StillThere.contains(NAME)).as("nothing is left to remember").isFalse();
    }

    @Test
    @DisplayName("a secret saved after one that could not be deleted is the one that counts")
    void savedAfterwards() {
        store.saveText(NAME, "old", "a test");
        TestKeychain.refuses = true;
        store.delete(NAME);
        assertThat(store.saveText(NAME, "new", "a test")).isFalse();
        assertThat(store.readText(NAME)).isEqualTo("new");
        store.forgetMemory(NAME);
        SecretStore.startAgainForTest();
        assertThat(store.read(NAME)).as("refused, so the next start has neither").isNull();

        TestKeychain.refuses = false;
        for (boolean handed : new boolean[]{true, false}) {
            TestKeychain.refuses = true;
            store.delete(NAME);
            TestKeychain.refuses = false;
            assertThat(handed ? store.handOver(NAME, "newer", "a test") : store.saveText(NAME, "newer", "a test")).isTrue();
            SecretStore.startAgainForTest();
            assertThat(store.readText(NAME)).as("handed over: " + handed).isEqualTo("newer");
        }
    }

    @Test
    @DisplayName("a reader that comes while a new secret is being saved does not take it away again")
    void readWhileItIsSaved() throws Exception {
        store.saveText(NAME, "old", "a test");
        TestKeychain.refuses = true;
        store.delete(NAME);
        TestKeychain.refuses = false;
        SecretStore.startAgainForTest();
        java.util.concurrent.CountDownLatch saving = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch goOn = new java.util.concurrent.CountDownLatch(1);
        TestKeychain.whileSaving = () -> {
            saving.countDown();
            try {
                goOn.await(10, java.util.concurrent.TimeUnit.SECONDS);
            } catch (InterruptedException over) {
                Thread.currentThread().interrupt();
            }
        };
        Thread saver = new Thread(() -> store.saveText(NAME, "new", "a test"));
        saver.start();
        assertThat(saving.await(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        assertThat(store.read(NAME)).as("not the removed one").isNull();
        TestKeychain.whileSaving = null;
        goOn.countDown();
        saver.join();
        assertThat(TestKeychain.HELD).containsEntry(NAME, "new");
        assertThat(store.readText(NAME)).isEqualTo("new");
    }

    @Test
    @DisplayName("a reader that comes while the secret is being removed is not given it any more")
    void readWhileItIsRemoved() throws Exception {
        store.saveText(NAME, "old", "a test");
        TestKeychain.refuses = true;
        java.util.concurrent.CountDownLatch goOn = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch removing = new java.util.concurrent.CountDownLatch(1);
        TestKeychain.whileDeleting = () -> {
            removing.countDown();
            try {
                goOn.await(10, java.util.concurrent.TimeUnit.SECONDS);
            } catch (InterruptedException over) {
                Thread.currentThread().interrupt();
            }
        };
        Thread remover = new Thread(() -> store.delete(NAME));
        remover.start();
        try {
            assertThat(removing.await(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            TestKeychain.whileDeleting = null;
            java.util.concurrent.FutureTask<String> reader = new java.util.concurrent.FutureTask<>(() -> store.readText(NAME));
            new Thread(reader).start();
            goOn.countDown();
            assertThat(reader.get(10, java.util.concurrent.TimeUnit.SECONDS)).isEmpty();
        } finally {
            goOn.countDown();
            remover.join();
        }
    }

    @Test
    @DisplayName("a secret saved while the one before it is being removed is there in the next start")
    void savedWhileItIsRemoved() {
        store.saveText(NAME, "old", "a test");
        TestKeychain.refuses = true;
        TestKeychain.whileDeleting = () -> {
            TestKeychain.whileDeleting = null;
            TestKeychain.whileSaving = () -> TestKeychain.refuses = false; // the person opened the keychain
            store.saveToKeychain(NAME, "new".toCharArray(), "a test"); // only queued: it runs after this delete
        };
        store.delete(NAME);
        SecretStore.startAgainForTest();
        assertThat(store.readText(NAME)).isEqualTo("new");
    }

    @Test
    @DisplayName("a system without a keychain has nothing to remember")
    void removedWhereThereIsNone() {
        store.saveText(NAME, "held", "a test");
        NoKeychain.chosen = true;
        usable.set(false);
        assertThat(store.delete(NAME)).isTrue();
        SecretStore.startAgainForTest();
        assertThat(StillThere.contains(NAME)).isFalse();
    }

    @Test
    @DisplayName("a delete while the keychain cannot be used holds for the next start")
    void removedWithoutAKeychain() {
        store.saveText(NAME, "old", "a test");
        aCallFails();
        store.delete(NAME);
        usable.set(true);
        SecretStore.startAgainForTest();
        assertThat(store.read(NAME)).isNull();
        assertThat(TestKeychain.HELD).isEmpty();
    }

    private static int balloons() {
        return Balloons.SHOWN.size();
    }

    @Test
    @DisplayName("several secrets refused together are one balloon, and one refused later is another")
    void refusedTogether() {
        TestKeychain.refuses = true;
        long[] now = {0};
        store.clock = () -> now[0];
        store.saveText(NAME, "a", "a test");
        store.saveText(NAME + ".two", "b", "a test");
        assertThat(said).hasValue(1);
        now[0] = SecretStore.TOGETHER + 1;
        store.saveText(NAME + ".three", "c", "a test");
        assertThat(said).hasValue(2);
    }

    @Test
    @DisplayName("where the system has no keychain nothing counts as kept, though the platform gives it back")
    void noKeychainAtAll() {
        NoKeychain nowhere = new NoKeychain();
        assertThat(nowhere.enabled()).isTrue(); // the platform asks this only when every other one has said no
        assertThat(store.saveText(NAME, "one", "a test")).isFalse();
        assertThat(store.durable()).isFalse();
        assertThat(said).hasValue(1);
        assertThat(store.readText(NAME)).isEqualTo("one");
        assertThat(store.saveAndCheck(NAME, "one".toCharArray(), "a test")).as("no older copy goes for this").isFalse();
        store.delete(NAME);
        assertThat(store.readText(NAME)).isEmpty();
    }

    @Test
    @DisplayName("an owner that reads back itself is told of a system without a keychain, and not of a refusal")
    void handedOver() {
        TestKeychain.refuses = true;
        assertThat(store.handOver(NAME, "one", "a test")).isTrue();
        assertThat(store.readText(NAME)).as("nothing was kept, and the owner sees it").isEmpty();
        assertThat(said).hasValue(0);

        NoKeychain.chosen = true;
        assertThat(store.handOver(NAME, "one", "a test")).isFalse();
        assertThat(store.readText(NAME)).isEqualTo("one");
        assertThat(said).hasValue(1);
    }

    @Test
    @DisplayName("the platform finds our provider last, after every keychain there is")
    void lastInLine() throws Exception {
        List<Class<?>> line = new ArrayList<>();
        org.openide.util.Lookup.getDefault().lookupAll(org.netbeans.spi.keyring.KeyringProvider.class)
                .forEach(p -> line.add(p.getClass()));
        assertThat(line).containsExactly(TestKeychain.class, NoKeychain.class);
        NoKeychain keeps = new NoKeychain();
        keeps.save("somebody.else", "x".toCharArray(), null);
        assertThat(keeps.read("somebody.else")).as("the platform's own windows keep theirs until the end").containsExactly('x');
        keeps.delete("somebody.else");
        assertThat(keeps.read("somebody.else")).isNull();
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
        assertThat(callers).containsExactlyInAnyOrder("SecretStore.java", "NoKeychain.java");
    }
}
