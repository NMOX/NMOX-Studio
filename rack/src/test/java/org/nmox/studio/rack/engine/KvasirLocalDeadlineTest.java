package org.nmox.studio.rack.engine;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.nmox.studio.rack.engine.KvasirClient.Turn;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * An ask of the user's own model has ONE deadline and can be stopped.
 *
 * <p>The first cut gave the request five minutes to produce its response
 * headers and then gave the body its own idle deadline of five minutes,
 * re-armed by every byte up to four times over: twenty-five minutes in
 * all, on the one consult thread, with no way to take the question back.
 * These drive the production transport against a socket of the test's own
 * that behaves the two ways that used to hold it: it never answers, or it
 * answers and then trickles its body.
 */
@Timeout(60)
class KvasirLocalDeadlineTest {

    /** What the fake server does once it has read the request. */
    private enum Manner { SILENT, TRICKLE }

    private ServerSocket socket;
    private volatile Manner manner = Manner.SILENT;
    private final CountDownLatch requestRead = new CountDownLatch(1);
    private final CountDownLatch clientClosed = new CountDownLatch(1);
    private ExecutorService pool;

    @BeforeEach
    void start() throws IOException {
        KvasirProvider.resetForTest();
        pool = Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "kvasir-deadline-test");
            t.setDaemon(true);
            return t;
        });
        socket = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        pool.submit(() -> {
            while (!socket.isClosed()) {
                try {
                    Socket s = socket.accept();
                    pool.submit(() -> serve(s));
                } catch (IOException closed) {
                    return;
                }
            }
        });
    }

    @AfterEach
    void stop() throws IOException {
        socket.close();
        pool.shutdownNow();
        KvasirProvider.resetForTest();
    }

    private void serve(Socket s) {
        try (s) {
            InputStream in = s.getInputStream();
            // the request head, then its body by Content-Length
            StringBuilder head = new StringBuilder();
            int b;
            while ((b = in.read()) >= 0) {
                head.append((char) b);
                if (head.length() >= 4 && head.substring(head.length() - 4).equals("\r\n\r\n")) {
                    break;
                }
            }
            int length = 0;
            for (String line : head.toString().split("\r\n")) {
                if (line.toLowerCase(java.util.Locale.ROOT).startsWith("content-length:")) {
                    length = Integer.parseInt(line.substring("content-length:".length()).trim());
                }
            }
            in.readNBytes(length);
            requestRead.countDown();
            if (manner == Manner.TRICKLE) {
                OutputStream out = s.getOutputStream();
                out.write(("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n"
                        + "Transfer-Encoding: chunked\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1));
                out.flush();
                // one byte of body every 100 ms, for ever: always inside any idle deadline
                while (true) {
                    out.write("1\r\n \r\n".getBytes(StandardCharsets.ISO_8859_1));
                    out.flush();
                    Thread.sleep(100);
                }
            }
            // SILENT: say nothing, and notice when the other side hangs up
            if (in.read() < 0) {
                clientClosed.countDown();
            }
        } catch (IOException gone) {
            // a write to, or a read from, a connection the client closed: that is the signal
            clientClosed.countDown();
        } catch (InterruptedException ended) {
            Thread.currentThread().interrupt();
        }
    }

    private String base() {
        return "http://127.0.0.1:" + socket.getLocalPort() + "/v1";
    }

    private String where() {
        return "127.0.0.1:" + socket.getLocalPort();
    }

    @Test
    @DisplayName("the numbers a person is told: five minutes in all for an ask, thirty seconds in all for Test Connection")
    void theNumbers() {
        assertThat(KvasirLocal.TIMEOUT_SECONDS).isEqualTo(300);
        assertThat(KvasirLocal.TEST_TIMEOUT_SECONDS).isEqualTo(30);
    }

    @Test
    @DisplayName("STOP closes the connection: the waiting ask comes back saying it was stopped, and the server sees the hang-up")
    void stopClosesTheConnection() throws Exception {
        assertThat(KvasirLocal.save(base(), "m", "")).isEmpty();
        KvasirClient client = new KvasirClient(KvasirClient.httpTransport(), () -> KvasirProvider.LOCAL);
        Future<String> ask = pool.submit(() -> client.converse(List.of(new Turn("user", "why?")), "m", null));

        assertThat(requestRead.await(10, TimeUnit.SECONDS)).as("the question reached the server").isTrue();
        assertThat(ask.isDone()).as("the server is silent, so the ask is still waiting").isFalse();
        client.stop();

        assertThatThrownBy(() -> ask.get(10, TimeUnit.SECONDS))
                .hasRootCauseInstanceOf(IOException.class)
                .hasRootCauseMessage("Stopped. The connection to " + where() + " was closed.");
        assertThat(clientClosed.await(10, TimeUnit.SECONDS))
                .as("the connection was really closed, not merely forgotten").isTrue();
    }

    /** An address on this machine nothing listens at: an ask there fails as itself, at once. */
    private static String nothingListens() throws IOException {
        int closedPort;
        try (ServerSocket taken = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            closedPort = taken.getLocalPort();
        }
        assertThat(KvasirLocal.save("http://127.0.0.1:" + closedPort + "/v1", "m", "")).isEmpty();
        return "Nothing is listening at 127.0.0.1:" + closedPort + ". Is your model server running?";
    }

    @Test
    @DisplayName("A STOP BEFORE THE SEND REGISTERS IS KEPT: the send it was meant for ends the moment it registers, nothing reaches the server, and it says so without claiming a connection was closed")
    void aStopBeforeTheSendRegistersIsKept() throws Exception {
        // measured 2026-12-23: stop() 0 to 1 ms after ask() found nothing in
        // flight and was lost; the ask then waited its whole deadline
        assertThat(KvasirLocal.save(base(), "m", "")).isEmpty();
        KvasirClient client = new KvasirClient(KvasirClient.httpTransport(), () -> KvasirProvider.LOCAL);
        client.stop();

        long started = System.nanoTime();
        assertThatThrownBy(() -> client.converse(List.of(new Turn("user", "why?")), "m", null))
                .isInstanceOf(IOException.class)
                .hasMessage("Stopped. Nothing was sent.");
        assertThat(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)).isLessThan(5_000L);
        assertThat(requestRead.await(400, TimeUnit.MILLISECONDS)).as("the server never saw a request").isFalse();
    }

    @Test
    @DisplayName("a kept stop ends ONE send: the ask after it runs as itself")
    void aKeptStopEndsOneSend() throws IOException {
        KvasirClient client = new KvasirClient(KvasirClient.httpTransport(), () -> KvasirProvider.LOCAL);
        String nothingListens = nothingListens();
        client.stop();
        client.stop();
        assertThatThrownBy(() -> client.converse(List.of(new Turn("user", "why?")), "m", null))
                .isInstanceOf(IOException.class).hasMessage("Stopped. Nothing was sent.");
        assertThatThrownBy(() -> client.converse(List.of(new Turn("user", "why?")), "m", null))
                .as("the stop was used up: this ask fails as itself, not as 'stopped'")
                .isInstanceOf(IOException.class).hasMessage(nothingListens);
    }

    @Test
    @DisplayName("a stop whose ask is over is forgotten: it does not end an unrelated send later")
    void aForgottenStopEndsNothing() throws IOException {
        KvasirClient client = new KvasirClient(KvasirClient.httpTransport(), () -> KvasirProvider.LOCAL);
        String nothingListens = nothingListens();
        client.stop();
        client.forgetStop();
        assertThatThrownBy(() -> client.converse(List.of(new Turn("user", "why?")), "m", null))
                .isInstanceOf(IOException.class).hasMessage(nothingListens);
    }

    @Test
    @DisplayName("THE DEADLINE IS TOTAL: a server that never answers is given the whole deadline once, then told it took too long")
    void aSilentServerEndsAtTheDeadline() throws Exception {
        long started = System.nanoTime();
        assertThatThrownBy(() -> KvasirClient.localPost(base() + "/chat/completions", "{\"model\":\"m\"}", null, 1,
                new KvasirClient.Exchange()))
                .isInstanceOf(IOException.class)
                .hasMessage("The model at " + where() + " took too long to answer. A model on your own machine "
                        + "can take a while to load: try again, or name a smaller model.");
        assertThat(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)).isBetween(900L, 6_000L);
        assertThat(clientClosed.await(10, TimeUnit.SECONDS)).as("and the connection is closed").isTrue();
    }

    @Test
    @DisplayName("THE DEADLINE IS TOTAL: a body that keeps trickling does not buy itself more time (it used to get four more deadlines)")
    void aTricklingBodyEndsAtTheDeadline() throws Exception {
        manner = Manner.TRICKLE;
        long started = System.nanoTime();
        assertThatThrownBy(() -> KvasirClient.localPost(base() + "/chat/completions", "{\"model\":\"m\"}", null, 2,
                new KvasirClient.Exchange()))
                .isInstanceOf(IOException.class)
                .hasMessageStartingWith("The model at " + where() + " took too long to answer.");
        assertThat(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started))
                .as("one deadline of two seconds, not an idle clock re-armed by every byte")
                .isBetween(1_800L, 6_000L);
        assertThat(clientClosed.await(10, TimeUnit.SECONDS)).as("and the connection is closed").isTrue();
    }

    @Test
    @DisplayName("an exchange ended before it began sends nothing that is waited for: stop wins a race with the send")
    void anExchangeEndedFirstNeverWaits() throws InterruptedException {
        KvasirClient.Exchange ended = new KvasirClient.Exchange();
        ended.end(KvasirClient.Ended.Why.STOPPED);
        long started = System.nanoTime();
        assertThatThrownBy(() -> KvasirClient.localPost(base() + "/chat/completions", "{\"model\":\"m\"}", null, 30,
                ended))
                .isInstanceOf(IOException.class)
                .as("no connection was opened, so none is said to have been closed")
                .hasMessage("Stopped. Nothing was sent.");
        assertThat(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)).isLessThan(5_000L);
        assertThat(requestRead.await(400, TimeUnit.MILLISECONDS)).as("nothing reached the server").isFalse();
    }
}
