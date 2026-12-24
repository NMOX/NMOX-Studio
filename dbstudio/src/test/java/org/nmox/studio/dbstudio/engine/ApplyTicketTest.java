package org.nmox.studio.dbstudio.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.nmox.studio.dbstudio.model.ColumnInfo;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.nmox.studio.dbstudio.model.DbEngine;
import org.nmox.studio.dbstudio.model.TableInfo;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * One Apply's Cancel, and what a connection waits for before it goes.
 *
 * <p>The origin is the second review of ledger 146: a Cancel pressed in
 * the moment between the button being enabled and the worker reaching
 * the driver was forgotten, and Apply committed after the status line
 * had said the cancel was requested; and a re-aim or a window close in
 * the middle of an Apply emptied the window's map, so Cancel found no
 * backend, and the Apply still committed when its lock wait ended.
 * {@code PostgresLiveTest.aCancelAskedBeforeTheDriverIsReached} and
 * {@code aConnectionThatLeavesCancelsItsApplyFirst} run both against a
 * real lock.
 */
class ApplyTicketTest {

    private static final TableInfo USERS = new TableInfo("", "", "users", "TABLE");

    /** A backend whose Apply parks until it is cancelled or released, and logs what happens to it. */
    private static class Parked implements DbBackend {
        final List<String> log = Collections.synchronizedList(new ArrayList<>());
        final CountDownLatch entered = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        volatile boolean ignoresCancel;

        @Override
        public ApplyOutcome applyEdits(TableInfo table, List<String> statements, List<ReadBack> readBacks,
                boolean writtenForBackslashEscapes, BooleanSupplier cancelled, long readOn) {
            log.add("apply begins, cancelled=" + cancelled.getAsBoolean());
            entered.countDown();
            try {
                release.await(20, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            log.add("apply ends, cancelled=" + cancelled.getAsBoolean());
            return cancelled.getAsBoolean() ? ApplyOutcome.nothingChanged("cancelled")
                    : new ApplyOutcome(ApplyOutcome.State.APPLIED, "");
        }

        @Override
        public long session() {
            return 1;
        }

        @Override
        public void cancel() {
            log.add("cancel");
            if (!ignoresCancel) {
                release.countDown();
            }
        }

        @Override
        public void close() {
            log.add("close");
        }

        @Override
        public ConnectionSpec spec() {
            return null;
        }

        @Override
        public String test() {
            return null;
        }

        @Override
        public String open() {
            return null;
        }

        @Override
        public boolean isOpen() {
            return true;
        }

        @Override
        public List<TableInfo> listContainers() {
            return List.of();
        }

        @Override
        public List<ColumnInfo> columns(TableInfo container) {
            return List.of();
        }

        @Override
        public List<QueryResult> runConsole(String text, int maxRows) {
            return List.of();
        }

        @Override
        public DbEngine.Kind kind() {
            return DbEngine.Kind.SQL;
        }
    }

    private static EditSession session() {
        QueryResult grid = new QueryResult(List.of("id", "name"), List.of(List.of("1", "ada")),
                1, -1, false, 1, null, "SELECT * FROM users;");
        EditSession session = new EditSession(grid, USERS, List.of(
                new ColumnInfo("id", "INTEGER", 10, false, true),
                new ColumnInfo("name", "TEXT", 0, true, false)));
        session.edit(0, 1, "lovelace");
        return session;
    }

    @Test
    @DisplayName("a Cancel is kept on the ticket from the moment it is asked until the Apply reports, and the Apply reads it through the ticket")
    void aCancelIsKeptUntilTheReport() {
        ApplyTicket ticket = new ApplyTicket("c1");
        assertThat(ticket.cancelled()).isFalse();
        assertThat(ticket.hasReported()).isFalse();

        ticket.cancel(); // pressed before the worker has even started
        Parked backend = new Parked();
        backend.release.countDown();
        EditSession session = session();
        ApplyOutcome outcome = session.applyTo(backend, session.statements(DbEngine.SQLITE), ticket);

        assertThat(backend.log).as("the backend was handed this Apply's own Cancel, already asked")
                .containsExactly("apply begins, cancelled=true", "apply ends, cancelled=true");
        assertThat(outcome).isEqualTo(ApplyOutcome.nothingChanged("cancelled"));
        assertThat(ticket.hasReported()).as("and the ticket knows there is an outcome").isTrue();
        assertThat(ticket.specId()).isEqualTo("c1");
    }

    @Test
    @DisplayName("an Apply that throws has still reported: nothing waits for it")
    void anApplyThatThrowsHasReported() {
        ApplyTicket ticket = new ApplyTicket("c1");
        Parked throwing = new Parked() {
            @Override
            public ApplyOutcome applyEdits(TableInfo table, List<String> statements, List<ReadBack> readBacks,
                    boolean writtenForBackslashEscapes, BooleanSupplier cancelled, long readOn) {
                throw new IllegalStateException("boom");
            }
        };
        EditSession session = session();

        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> session.applyTo(throwing, session.statements(DbEngine.SQLITE), ticket))
                .isInstanceOf(IllegalStateException.class);
        assertThat(ticket.hasReported()).isTrue();
    }

    @Test
    @Timeout(30)
    @DisplayName("a connection that leaves while an Apply runs on it cancels the Apply first, waits for its report, and is closed only then")
    void aConnectionLeavesAfterItsApplyReports() throws Exception {
        ApplyTicket ticket = new ApplyTicket("c1");
        Parked backend = new Parked();
        EditSession session = session();
        ApplyOutcome[] outcome = new ApplyOutcome[1];
        Thread worker = new Thread(() -> {
            outcome[0] = session.applyTo(backend, session.statements(DbEngine.SQLITE), ticket);
            backend.log.add("reported");
        });
        worker.start();
        assertThat(backend.entered.await(10, TimeUnit.SECONDS)).isTrue();

        ApplyTicket.retire(ticket, List.of(backend), 10, TimeUnit.SECONDS);
        worker.join(10_000);

        assertThat(ticket.cancelled()).isTrue();
        assertThat(outcome[0]).isEqualTo(ApplyOutcome.nothingChanged("cancelled"));
        assertThat(backend.log.indexOf("cancel")).as("the driver is told to stop").isPositive();
        assertThat(backend.log.indexOf("close"))
                .as("and the connection goes only after the Apply said what happened")
                .isGreaterThan(backend.log.indexOf("apply ends, cancelled=true"));
    }

    @Test
    @Timeout(30)
    @DisplayName("the wait for a report is bounded: an Apply that will not stop does not hold a closing window for ever, and it stays cancelled")
    void theWaitIsBounded() throws Exception {
        ApplyTicket ticket = new ApplyTicket("c1");
        Parked stuck = new Parked();
        stuck.ignoresCancel = true;
        EditSession session = session();
        Thread worker = new Thread(() -> session.applyTo(stuck, session.statements(DbEngine.SQLITE), ticket));
        worker.start();
        assertThat(stuck.entered.await(10, TimeUnit.SECONDS)).isTrue();

        long began = System.nanoTime();
        ApplyTicket.retire(ticket, List.of(stuck), 200, TimeUnit.MILLISECONDS);
        long waitedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - began);

        assertThat(waitedMs).isBetween(150L, 5_000L);
        assertThat(stuck.log).contains("cancel", "close");
        assertThat(ticket.cancelled()).as("when its wait does end, it will not commit").isTrue();
        stuck.release.countDown();
        worker.join(10_000);
        assertThat(stuck.log).contains("apply ends, cancelled=true");
    }

    /** A run behind a listing the server does not answer: it has reached no backend, and nothing else would end the listing. */
    @Test
    @Timeout(30)
    @DisplayName("what a run is still waiting behind is cancelled too, so its report need not be waited for in vain")
    void whatARunWaitsBehind() {
        ApplyTicket waiting = new ApplyTicket("c1");
        Parked listing = new Parked() {
            @Override
            public void cancel() {
                super.cancel();
                waiting.reported(); // the listing is over, and the run after it
            }
        };
        long began = System.nanoTime();
        ApplyTicket.retire(waiting, List.of(listing), 20, TimeUnit.SECONDS);
        assertThat(listing.log).containsExactly("cancel", "close");
        assertThat(TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - began)).isLessThan(15);
    }

    @Test
    @DisplayName("with no Apply running, or one that has reported, a connection is simply closed and nothing is cancelled")
    void nothingRunningNothingCancelled() {
        Parked idle = new Parked();
        ApplyTicket.retire(null, List.of(idle), 10, TimeUnit.SECONDS);
        assertThat(idle.log).containsExactly("close");

        ApplyTicket done = new ApplyTicket("c1");
        done.runningOn(idle);
        done.reported();
        Parked other = new Parked();
        ApplyTicket.retire(done, List.of(other), 10, TimeUnit.SECONDS);
        assertThat(done.cancelled()).as("an Apply that is over is not cancelled after the fact").isFalse();
        assertThat(other.log).containsExactly("close");
        assertThat(idle.log).as("and its backend is not told to cancel whatever runs there now")
                .containsExactly("close");
    }

    @Test
    @DisplayName("which Apply a leaving connection concerns: the one running on that connection, or any, and never one that has reported")
    void whichApplyALeavingConnectionConcerns() {
        ApplyTicket running = new ApplyTicket("c1");

        assertThat(ApplyTicket.runsOn(running, "c1")).isSameAs(running);
        assertThat(ApplyTicket.runsOn(running, "c2")).as("another connection's edit or removal").isNull();
        assertThat(ApplyTicket.runsOn(running, null)).as("a re-aim or a close takes every connection").isSameAs(running);
        assertThat(ApplyTicket.runsOn(null, "c1")).isNull();
        running.reported();
        assertThat(ApplyTicket.runsOn(running, "c1")).isNull();
        assertThat(ApplyTicket.runsOn(running, null)).isNull();
    }
}
