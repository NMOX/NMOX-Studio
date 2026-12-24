package org.nmox.studio.dbstudio.engine;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * A route to a live server that does to a Cancel what the test says, and
 * passes everything else. The drivers send a Cancel on a connection of
 * its own: {@code KILL QUERY} on MySQL and MariaDB, sixteen bytes on
 * PostgreSQL.
 */
final class CancelRoute implements AutoCloseable {

    enum Does {
        /** The Cancel's connection opens, and nothing said on it after the Cancel arrives. */
        SWALLOW,
        /** The Cancel arrives four seconds late. */
        DELAY,
        /** From {@link #silence()} on nothing arrives on any connection, in either direction. */
        GO_SILENT
    }

    private final ServerSocket door;
    private final Does does;
    private final List<Socket> open = new CopyOnWriteArrayList<>();
    private volatile boolean silent;
    /** True once a Cancel has come by. */
    volatile boolean cancelSeen;

    CancelRoute(int server, Does does) throws IOException {
        this.does = does;
        door = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        daemon(() -> {
            while (true) {
                Socket in = door.accept();
                Socket out = new Socket("127.0.0.1", server);
                open.add(in);
                open.add(out);
                daemon(() -> pump(in, out));
                daemon(() -> pump(out, in));
            }
        });
    }

    int port() {
        return door.getLocalPort();
    }

    void silence() {
        silent = true;
    }

    private static void daemon(Callable<?> work) {
        Thread t = new Thread(() -> {
            try {
                work.call();
            } catch (Exception closed) {
                // the test is over
            }
        }, "route");
        t.setDaemon(true);
        t.start();
    }

    /** PostgreSQL's CancelRequest: length 16, then 80877102. */
    private static boolean isCancel(byte[] said, int n) {
        return n == 16 && said[3] == 16 && said[4] == 4 && said[5] == (byte) 210 && said[6] == 22 && said[7] == 46
                || new String(said, 0, n, StandardCharsets.ISO_8859_1).contains("KILL QUERY");
    }

    private Void pump(Socket from, Socket to) throws Exception {
        byte[] buffer = new byte[8192];
        boolean cut = false;
        int n;
        while ((n = from.getInputStream().read(buffer)) >= 0) {
            if (isCancel(buffer, n)) {
                cancelSeen = true;
                cut = does == Does.SWALLOW;
                if (does == Does.DELAY) {
                    Thread.sleep(4_000);
                }
            }
            if (!cut && !silent) {
                to.getOutputStream().write(buffer, 0, n);
            }
        }
        if (!cut && !silent) {
            to.shutdownOutput(); // pgJDBC reads its Cancel's connection to the end, and that is the answer
        }
        return null;
    }

    @Override
    public void close() throws IOException {
        door.close();
        for (Socket socket : open) {
            socket.close();
        }
    }
}
