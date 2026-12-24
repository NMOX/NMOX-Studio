package org.nmox.studio.dbstudio.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The limit a Cancel has, against a live server: the fifth review's
 * {@code N9}, where a script on a route gone silent was still running
 * after 35 seconds, and where pgJDBC reported a Cancel nobody had
 * answered as one that was. The three routes are taken at the same time,
 * so this costs one limit and not three.
 */
final class TenSeconds {

    private static final String GIVEN_UP = "The server did not answer the Cancel in time, or the statement did not stop,"
            + " so nothing after this statement was run. DB Studio closed this connection, because it could not vouch"
            + " for the state it was left in. The next query opens a new one, without anything that was SET in the old"
            + " session.";

    interface Laid {
        CancelRoute route(CancelRoute.Does does) throws java.io.IOException;
    }

    interface Over {
        DbClient client(CancelRoute route);
    }

    private TenSeconds() {
    }

    private record Ran(CancelRoute.Does route, long millis, List<QueryResult> results, boolean open, long closing) {
    }

    /** Runs {@code sleeps; insert} over each route, Cancel pressed in the first; {@code count} answers 2 without the insert. */
    static void check(Laid laid, Over over, String sleeps, String insert, String count, Supplier<DbClient> direct)
            throws Exception {
        ExecutorService pool = Executors.newCachedThreadPool();
        try {
            List<Future<Ran>> all = new ArrayList<>();
            for (CancelRoute.Does does : new CancelRoute.Does[]{CancelRoute.Does.SWALLOW, CancelRoute.Does.GO_SILENT}) {
                all.add(pool.submit(() -> run(pool, laid.route(does), does, over, sleeps + "; " + insert)));
            }
            Future<Ran> late = pool.submit(() -> run(pool, laid.route(CancelRoute.Does.DELAY), CancelRoute.Does.DELAY,
                    over, sleeps + "; SELECT 7"));

            for (Future<Ran> one : all) {
                Ran ran = one.get(60, TimeUnit.SECONDS);
                System.out.println("[live] " + ran.route() + " " + ran.millis() + " ms, closed in " + ran.closing());
                assertThat(ran.millis()).as("%s, from the press", ran.route()).isBetween(9_900L, 14_000L);
                assertThat(ran.results()).as("%s", ran.route()).hasSize(2);
                assertThat(ran.results().get(1).error()).as("%s", ran.route()).isEqualTo(GIVEN_UP);
                assertThat(ran.open()).as("%s: the connection", ran.route()).isFalse();
                assertThat(ran.closing()).as("%s: closing has nothing to wait for", ran.route()).isLessThan(2_000L);
            }
            Ran ran = late.get(60, TimeUnit.SECONDS);
            System.out.println("[live] " + ran.route() + " " + ran.millis() + " ms");
            assertThat(ran.millis()).as("answered after four seconds").isBetween(3_900L, 8_000L);
            assertThat(ran.results()).hasSize(2);
            assertThat(ran.results().get(1).rows()).as("the same connection goes on").containsExactly(List.of("7"));
            assertThat(ran.open()).isTrue();
        } finally {
            pool.shutdownNow();
        }
        try (DbClient client = direct.get()) {
            assertThat(client.runConsole(count, 10).get(0).rows()).as("nothing more was run").containsExactly(List.of("2"));
        }
    }

    private static Ran run(ExecutorService pool, CancelRoute route, CancelRoute.Does does, Over over, String script)
            throws Exception {
        try (route; DbClient client = over.client(route)) {
            assertThat(client.open()).isNull();
            Future<List<QueryResult>> running = pool.submit(() -> client.runConsole(script, 10));
            Thread.sleep(700); // the first statement sleeps for thirty seconds
            if (does == CancelRoute.Does.GO_SILENT) {
                route.silence();
            }
            long pressed = System.nanoTime();
            pool.submit(client::cancel);
            List<QueryResult> results = running.get(50, TimeUnit.SECONDS);
            long back = System.nanoTime();
            boolean open = client.isOpen();
            client.close();
            return new Ran(does, TimeUnit.NANOSECONDS.toMillis(back - pressed), results, open,
                    TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - back));
        }
    }
}
