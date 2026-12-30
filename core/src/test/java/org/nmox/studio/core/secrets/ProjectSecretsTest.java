package org.nmox.studio.core.secrets;

import java.io.File;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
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
    private final ProjectSecrets secrets = new ProjectSecrets(store, "nmox.test.project.", "nmox.test.older.", "a test",
            (from, to) -> to.equals(from + "+"));
    private static final Predicate<String> NOWHERE = from -> {
        throw new AssertionError("asked about another place");
    };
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
        char[] value = secrets.read(project, "shop", null);
        return value == null ? null : new String(value);
    }

    private static String name(File project) {
        return "nmox.test.project." + PersonalState.key(project) + ".shop";
    }

    @Test
    @DisplayName("two projects that name the same thing keep two secrets, and removing one leaves the other")
    void oneEach() {
        secrets.save(ours, "shop", null, "one".toCharArray());
        secrets.save(theirs, "shop", null, "two".toCharArray());
        assertThat(kept(ours)).isEqualTo("one");
        assertThat(kept(theirs)).isEqualTo("two");
        settled();
        assertThat(TestKeychain.HELD).containsOnlyKeys(name(ours), name(theirs));

        secrets.delete(ours, "shop");
        assertThat(kept(ours)).isNull();
        assertThat(kept(theirs)).isEqualTo("two");
        secrets.save(theirs, "shop", null, null);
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
        secrets.settle(ours, "shop", null, says(true), NOWHERE);
        secrets.settle(ours, "shop", null, says(true), NOWHERE);
        assertThat(asked).as("asked once").hasValue(1);
        assertThat(kept(ours)).isEqualTo("old");
        assertThat(kept(theirs)).as("a yes is for one project").isNull();
        assertThat(TestKeychain.HELD).containsEntry(OLDER, "old");
        secrets.settle(theirs, "shop", null, says(true), NOWHERE);
        assertThat(asked).hasValue(2);
        assertThat(kept(theirs)).isEqualTo("old");
    }

    @Test
    @DisplayName("after a no nothing is kept here and nothing is asked again, and the older one stays")
    void no() {
        TestKeychain.HELD.put(OLDER, "old");
        secrets.settle(ours, "shop", null, says(false), NOWHERE);
        secrets.settle(ours, "shop", null, says(true), NOWHERE);
        assertThat(asked).hasValue(1);
        assertThat(kept(ours)).isNull();
        assertThat(TestKeychain.HELD).containsOnlyKeys(OLDER);
    }

    @Test
    @DisplayName("nobody is asked when this project keeps one, or when there is no older one")
    void nothingToAsk() {
        secrets.settle(ours, "shop", null, says(true), NOWHERE);
        secrets.save(ours, "shop", null, "mine".toCharArray());
        TestKeychain.HELD.put(OLDER, "old");
        secrets.settle(ours, "shop", null, says(true), NOWHERE);
        assertThat(asked).hasValue(0);
        assertThat(kept(ours)).isEqualTo("mine");
    }

    @Test
    @DisplayName("one typed while the question was open is newer than the one asked about, and stays")
    void typedMeanwhile() {
        TestKeychain.HELD.put(OLDER, "old");
        secrets.settle(ours, "shop", null, () -> {
            secrets.save(ours, "shop", null, "typed".toCharArray());
            return true;
        }, NOWHERE);
        assertThat(kept(ours)).isEqualTo("typed");
    }

    @Test
    @DisplayName("a removal takes this project's only, and names the older copy that stays: a copied project does not take the password from the one it was typed in")
    void removal() {
        secrets.save(theirs, "shop", null, "another".toCharArray());
        assertThat(secrets.delete(theirs, "shop")).as("nothing older").isNull();
        TestKeychain.HELD.put(OLDER, "old");
        secrets.settle(ours, "shop", null, says(true), NOWHERE);
        assertThat(secrets.delete(ours, "shop")).isEqualTo(OLDER);
        settled();
        assertThat(TestKeychain.HELD).containsOnlyKeys(OLDER);
        secrets.settle(theirs, "shop", null, says(true), NOWHERE);
        assertThat(kept(theirs)).as("where it was typed").isEqualTo("old");
    }

    @Test
    @DisplayName("two connections opened together ask one after the other")
    void oneQuestionAtATime() throws Exception {
        TestKeychain.HELD.put(OLDER, "old");
        TestKeychain.HELD.put(OLDER + "2", "old");
        java.util.concurrent.CountDownLatch open = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch answer = new java.util.concurrent.CountDownLatch(1);
        AtomicInteger second = new AtomicInteger();
        Thread one = new Thread(() -> secrets.settle(ours, "shop", null, () -> {
            open.countDown();
            try {
                return answer.await(20, java.util.concurrent.TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                return false;
            }
        }, NOWHERE));
        Thread two = new Thread(() -> secrets.settle(ours, "shop2", null, () -> second.incrementAndGet() > 0, NOWHERE));
        one.start();
        assertThat(open.await(20, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        two.start();
        while (two.getState() != Thread.State.BLOCKED && two.isAlive()) {
            Thread.onSpinWait();
        }
        assertThat(second).as("while the first is open").hasValue(0);
        answer.countDown();
        one.join();
        two.join();
        assertThat(second).hasValue(1);
    }

    @Test
    @DisplayName("today's names may not begin like the older ones: an item could then be named to reach another project's")
    void namesApart() {
        assertThatThrownBy(() -> new ProjectSecrets(store, "nmox.a.project.", "nmox.a.", "a test", (from, to) -> false))
                .isInstanceOf(IllegalArgumentException.class);
        secrets.save(ours, null, null, "x".toCharArray());
        secrets.delete(ours, null);
        secrets.settle(ours, null, null, says(true), NOWHERE);
        assertThat(secrets.read(ours, null, null)).isNull();
        assertThat(asked).hasValue(0);
    }

    private static final BooleanSupplier NO_OLDER = () -> {
        throw new AssertionError("asked about an older one");
    };

    private String keptFor(String place) {
        char[] value = secrets.read(ours, "shop", place);
        return value == null ? null : new String(value);
    }

    @Test
    @DisplayName("a secret with a place is given out for that place only, and for one that is no worse")
    void onePlace() {
        secrets.save(ours, "shop", "db:1", "one\nline".toCharArray());
        assertThat(keptFor("db:1")).isEqualTo("one\nline");
        assertThat(keptFor("db:1+")).isEqualTo("one\nline");
        assertThat(keptFor("db:12")).isNull();
        assertThat(keptFor("evil:1")).isNull();
        secrets.settle(ours, "shop", "db:1", NO_OLDER, NOWHERE);
        secrets.settle(ours, "shop", "db:1+", NO_OLDER, NOWHERE);
        assertThatThrownBy(() -> secrets.save(ours, "shop", "a\nb", "x".toCharArray()))
                .isInstanceOf(IllegalArgumentException.class);
        secrets.delete(ours, "shop");
        assertThat(keptFor("db:1")).isNull();
    }

    @Test
    @DisplayName("another place is asked about with the one it was typed for: a no is remembered for that place, a yes makes it this place's")
    void anotherPlace() {
        secrets.save(ours, "shop", "db:1", "one".toCharArray());
        java.util.List<String> from = new java.util.ArrayList<>();
        secrets.settle(ours, "shop", "evil:1", NO_OLDER, was -> !from.add(was));
        secrets.settle(ours, "shop", "evil:1", NO_OLDER, NOWHERE);
        assertThat(keptFor("evil:1")).isNull();
        assertThat(keptFor("db:1")).as("a no loses nothing").isEqualTo("one");

        secrets.settle(ours, "shop", "new:1", NO_OLDER, from::add);
        assertThat(from).containsExactly("db:1", "db:1");
        assertThat(keptFor("new:1")).isEqualTo("one");
        assertThat(keptFor("db:1")).as("it has one place").isNull();
    }

    @Test
    @DisplayName("one typed while that question was open stays as it was typed")
    void typedForAnotherPlaceMeanwhile() {
        secrets.save(ours, "shop", "db:1", "one".toCharArray());
        secrets.settle(ours, "shop", "new:1", NO_OLDER, was -> {
            secrets.save(ours, "shop", "third:1", "typed".toCharArray());
            return true;
        });
        assertThat(keptFor("third:1")).isEqualTo("typed");
        assertThat(keptFor("new:1")).isNull();
    }

    @Test
    @DisplayName("a place the person changes by hand takes the secret along, unless it was typed for neither")
    void byHand() {
        secrets.moved(ours, "shop", "db:1", "new:1");
        assertThat(keptFor("new:1")).as("there was none").isNull();
        secrets.save(ours, "shop", "db:1", "one".toCharArray());
        secrets.moved(ours, "shop", "evil:1", "evil:2");
        assertThat(keptFor("evil:2")).isNull();
        secrets.moved(ours, "shop", "db:1", "new:1");
        assertThat(keptFor("new:1")).isEqualTo("one");
    }

    @Test
    @DisplayName("an older one is kept for the place that was named in its question, and a removal leaves it")
    void olderWithAPlace() {
        TestKeychain.HELD.put(OLDER, "old");
        secrets.settle(ours, "shop", "db:1", says(true), NOWHERE);
        assertThat(keptFor("db:1")).isEqualTo("old");
        assertThat(keptFor("evil:1")).isNull();
        secrets.delete(ours, "shop");
        settled();
        assertThat(TestKeychain.HELD).containsOnlyKeys(OLDER);
    }
}
