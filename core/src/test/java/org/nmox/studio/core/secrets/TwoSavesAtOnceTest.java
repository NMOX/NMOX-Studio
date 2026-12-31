package org.nmox.studio.core.secrets;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Two windows save one name at the same moment, and the keychain refuses neither. */
class TwoSavesAtOnceTest {

    @AfterEach
    void clean() {
        TestKeychain.refuses = false;
        TestKeychain.HELD.clear();
    }

    @Test
    @DisplayName("two saves of one name at once: the keychain's value and the one that is read are the same")
    void twoSavesAtOnce() throws Exception {
        int stale = 0;
        for (int i = 0; i < 500; i++) {
            SecretStore store = new SecretStore(() -> true, t -> { }, null);
            CountDownLatch go = new CountDownLatch(1);
            Thread[] both = new Thread[2];
            for (int t = 0; t < 2; t++) {
                String v = "made-up-" + t;
                both[t] = new Thread(() -> {
                    try {
                        go.await();
                    } catch (InterruptedException e) {
                        return;
                    }
                    store.saveText("probe", v, "probe");
                });
                both[t].start();
            }
            go.countDown();
            for (Thread b : both) {
                b.join(TimeUnit.SECONDS.toMillis(10));
            }
            if (!store.readText("probe").equals(TestKeychain.HELD.get("probe"))) {
                stale++;
            }
        }
        assertThat(stale).as("rounds in which memory hides what the keychain holds, no refusal anywhere").isZero();
    }
}
