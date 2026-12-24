package org.nmox.studio.dbstudio.engine;

import java.lang.reflect.Proxy;
import java.sql.Statement;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A Cancel belongs to the statement it was pressed for. On MySQL and
 * MariaDB the driver delivers it as {@code KILL QUERY} on a second
 * connection, and the server kills whatever the session runs when that
 * ARRIVES: a kill still on its way when Apply returned landed in the
 * next Apply's first question, which was then refused as "already inside
 * a transaction" when it was not (9 of 16,500 rounds, MySQL 8.4).
 */
class CancelHookTest {

    @Test
    @Timeout(30)
    @DisplayName("a statement does not come back while a Cancel for it is still on its way, so nothing sent next can be what it kills")
    void theNextStatementWaitsForTheKill() throws Exception {
        List<String> order = new CopyOnWriteArrayList<>();
        CountDownLatch onItsWay = new CountDownLatch(1);
        CountDownLatch arrives = new CountDownLatch(1);
        Statement running = (Statement) Proxy.newProxyInstance(CancelHookTest.class.getClassLoader(),
                new Class<?>[]{Statement.class}, (p, method, args) -> {
                    assertThat(method.getName()).isEqualTo("cancel");
                    onItsWay.countDown();
                    assertThat(arrives.await(20, TimeUnit.SECONDS)).isTrue();
                    order.add("the kill has arrived");
                    return null;
                });
        JdbcCore.CancelHook hook = new JdbcCore.CancelHook();
        hook.park(running);
        Thread cancel = new Thread(hook::cancel, "Cancel");
        cancel.start();
        assertThat(onItsWay.await(20, TimeUnit.SECONDS)).isTrue();

        Thread worker = new Thread(() -> {
            hook.unpark();
            order.add("the next statement is sent");
        }, "Apply");
        worker.start();
        // until the worker waits for the kill, or (without the fix) is through already
        while (worker.getState() != Thread.State.BLOCKED && worker.getState() != Thread.State.TERMINATED) {
            Thread.onSpinWait();
        }
        arrives.countDown();
        worker.join();
        cancel.join();

        assertThat(order).containsExactly("the kill has arrived", "the next statement is sent");
        assertThat(hook.cancelRequested()).as("and the Cancel is still known to the ones not run yet").isTrue();
        hook.cancel(); // nothing is parked: the finished statement is not cancelled again
        assertThat(order).hasSize(2);
    }
}
