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
 * answered as one that was. And the sixth's {@code Gate6} and
 * {@code Tree6}, where it was no statement of the user's that the server
 * left without an answer. The routes are taken at the same time, so this
 * costs one limit and not one each.
 */
final class TenSeconds {

    private static final String CLOSED = " DB Studio closed this connection, because it could not vouch"
            + " for the state it was left in. The next query opens a new one, without anything that was SET in the old"
            + " session. Changes that were not committed there are undone.";
    private static final String GIVEN_UP = "The server did not answer the Cancel, or the statement did not stop in time."
            + " Nothing after this statement was run, but the statement itself may still take effect on the server."
            + CLOSED;

    interface Laid {
        CancelRoute route(CancelRoute.Does does) throws java.io.IOException;
    }

    interface Over {
        DbClient client(CancelRoute route);
    }

    private TenSeconds() {
    }

    /** {@code next} is what the connection answered after it all, when it was still open. */
    private record Ran(CancelRoute.Does route, long millis, List<QueryResult> results, boolean open, long closing,
            List<List<String>> next) {
    }

    /** Runs {@code sleeps; insert} over two routes, and lists over two more, Cancel pressed in the first; {@code count} answers 2 without the insert. */
    static void check(Laid laid, Over over, String sleeps, String insert, String count, Supplier<DbClient> direct)
            throws Exception {
        ExecutorService pool = Executors.newCachedThreadPool();
        try {
            List<Future<Ran>> all = new ArrayList<>();
            for (CancelRoute.Does does : new CancelRoute.Does[]{CancelRoute.Does.SWALLOW, CancelRoute.Does.GO_SILENT}) {
                all.add(pool.submit(() -> run(pool, laid.route(does), does, over, sleeps + "; " + insert)));
            }
            Future<Ran> listing = pool.submit(() -> read(pool, laid.route(CancelRoute.Does.GO_SILENT), over, false));
            Future<Ran> disconnected = pool.submit(() -> read(pool, laid.route(CancelRoute.Does.GO_SILENT), over, true));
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
            for (Future<Ran> one : List.of(listing, disconnected)) {
                Ran ran = one.get(60, TimeUnit.SECONDS);
                boolean closed = one == disconnected;
                System.out.println("[live] a listing, " + (closed ? "Disconnect " : "Cancel ") + ran.millis()
                        + " ms, closed in " + ran.closing());
                assertThat(ran.millis()).as("a listing and two behind it, disconnected=%s", closed).isBetween(9_900L, 14_000L);
                assertThat(ran.results().get(0).error()).as("the run behind it")
                        .isEqualTo("Cancelled: this statement and any after it were not run.");
                assertThat(ran.open()).isFalse();
                assertThat(ran.closing()).isLessThan(closed ? 14_000L : 2_000L);
            }
            Ran ran = late.get(60, TimeUnit.SECONDS);
            System.out.println("[live] " + ran.route() + " " + ran.millis() + " ms");
            assertThat(ran.millis()).as("answered after four seconds").isBetween(3_900L, 8_000L);
            assertThat(ran.results()).as("the Cancel was for the script, so what is after it is not run").hasSize(2);
            assertThat(ran.results().get(1).error()).isEqualTo("Cancelled: this statement and any after it were not run.");
            assertThat(ran.open()).as("the same connection goes on").isTrue();
            assertThat(ran.next()).containsExactly(List.of("8"));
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
            List<List<String>> next = open ? client.runConsole("SELECT 8", 10).get(0).rows() : List.of();
            long closing = System.nanoTime();
            client.close();
            return new Ran(does, TimeUnit.NANOSECONDS.toMillis(back - pressed), results, open,
                    TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - closing), next);
        }
    }

    /** The server goes silent under an open connection, a table is expanded, then a second one, and Run is pressed. */
    private static Ran read(ExecutorService pool, CancelRoute route, Over over, boolean disconnect) throws Exception {
        try (route; DbClient client = over.client(route)) {
            assertThat(client.open()).isNull();
            org.nmox.studio.dbstudio.model.TableInfo table = client.listTables().get(0);
            route.silence();
            Future<?> first = pool.submit(() -> client.columns(table));
            Thread.sleep(300);
            Future<?> second = pool.submit(() -> client.columns(table));
            Future<List<QueryResult>> run = pool.submit(() -> client.runConsole("SELECT 7", 10));
            Thread.sleep(300);
            assertThat(first.isDone()).isFalse();
            long pressed = System.nanoTime();
            Future<?> press = pool.submit(disconnect ? client::close : client::cancel);
            first.get(50, TimeUnit.SECONDS);
            second.get(50, TimeUnit.SECONDS);
            List<QueryResult> results = run.get(50, TimeUnit.SECONDS);
            long back = System.nanoTime();
            press.get(50, TimeUnit.SECONDS);
            boolean open = client.isOpen();
            assertThat(client.gaveUp()).isEqualTo("The server did not answer the Cancel, or did not stop in time." + CLOSED);
            long closing = System.nanoTime();
            client.close();
            return new Ran(CancelRoute.Does.GO_SILENT, TimeUnit.NANOSECONDS.toMillis(back - pressed), results, open,
                    TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - closing), List.of());
        }
    }
}
