package org.nmox.studio.rack.devices;

import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.rack.model.Rack;
import org.nmox.studio.rack.service.ServingRegistry;

import static org.assertj.core.api.Assertions.assertThat;

/** A server that prints no address: SURGE asks the chosen port, and says nothing before it answers. */
class SurgeAsksThePortTest {

    @TempDir
    Path dir;
    private final int within = DevServerDevice.printsWithin;
    private final int every = DevServerDevice.askedEvery;
    private final int asked = DevServerDevice.askedFor;

    @BeforeEach
    void soon() {
        DevServerDevice.printsWithin = 50;
        DevServerDevice.askedEvery = 50;
    }

    @AfterEach
    void asItWas() {
        DevServerDevice.printsWithin = within;
        DevServerDevice.askedEvery = every;
        DevServerDevice.askedFor = asked;
    }

    /** SURGE without a start: only its question to the port. */
    private DevServerDevice surge(Rack rack) throws Exception {
        Files.writeString(dir.resolve("package.json"), "{}");
        rack.setProjectDir(dir.toFile());
        DevServerDevice surge = new DevServerDevice();
        rack.addDevice(surge);
        return surge;
    }

    /** An announcement is registered as a server that is live; until one is, or the time is over. */
    private static boolean announcedWithin(DevServerDevice surge, long millis) throws InterruptedException {
        Semaphore changed = new Semaphore(0);
        ServingRegistry.Listener heard = changed::release;
        ServingRegistry.getDefault().addListener(heard);
        try {
            long end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(millis);
            while (surge.announcedUrl() == null) {
                if (!changed.tryAcquire(end - System.nanoTime(), TimeUnit.NANOSECONDS)) {
                    return surge.announcedUrl() != null;
                }
            }
            return true;
        } finally {
            ServingRegistry.getDefault().removeListener(heard);
        }
    }

    @Test
    @DisplayName("a silent server is announced when its port answers, not before")
    void whenItAnswers() throws Exception {
        Rack rack = new Rack();
        try (ServerSocket server = new ServerSocket()) {
            DevServerDevice surge = surge(rack);
            server.bind(new java.net.InetSocketAddress(InetAddress.getLoopbackAddress(), 0));
            int port = server.getLocalPort();
            server.close();
            surge.askLater(port);
            assertThat(announcedWithin(surge, 400)).as("nobody listens").isFalse();
            try (ServerSocket late = new ServerSocket(port, 5, InetAddress.getLoopbackAddress())) {
                assertThat(late.isBound()).isTrue();
                assertThat(announcedWithin(surge, 10_000)).isTrue();
                assertThat(surge.announcedUrl()).isEqualTo("http://localhost:" + port);
            }
        } finally {
            rack.shutdown();
        }
    }

    @Test
    @DisplayName("a port that answered before the start is somebody else's server, and is not announced")
    void somebodyElses() throws Exception {
        Rack rack = new Rack();
        try (ServerSocket other = new ServerSocket(0, 5, InetAddress.getLoopbackAddress())) {
            DevServerDevice surge = surge(rack);
            surge.askLater(other.getLocalPort());
            assertThat(announcedWithin(surge, 500)).isFalse();
        } finally {
            rack.shutdown();
        }
    }

    @Test
    @DisplayName("after the end of the run nobody is asked any more")
    void afterTheEnd() throws Exception {
        Rack rack = new Rack();
        try {
            DevServerDevice surge = surge(rack);
            int port;
            try (ServerSocket server = new ServerSocket(0, 5, InetAddress.getLoopbackAddress())) {
                port = server.getLocalPort();
            }
            surge.askLater(port);
            assertThat(announcedWithin(surge, 200)).isFalse();
            surge.onFinished(1);
            try (ServerSocket late = new ServerSocket(port, 5, InetAddress.getLoopbackAddress())) {
                assertThat(late.isBound()).isTrue();
                assertThat(announcedWithin(surge, 400)).isFalse();
            }
        } finally {
            rack.shutdown();
        }
    }

    private static int freePort() throws Exception {
        try (ServerSocket server = new ServerSocket(0, 5, InetAddress.getLoopbackAddress())) {
            return server.getLocalPort();
        }
    }

    @Test
    @DisplayName("a port the output names in words is asked, and the chosen one no more: a stranger may open that")
    void theNamedPort() throws Exception {
        Rack rack = new Rack();
        int chosen = freePort();
        try (ServerSocket its = new ServerSocket(0, 5, InetAddress.getLoopbackAddress())) {
            DevServerDevice surge = surge(rack);
            int named = freePort();
            surge.askLater(chosen);
            surge.onLine("Sinatra has taken the stage, listening on " + named);
            try (ServerSocket stranger = new ServerSocket(chosen, 5, InetAddress.getLoopbackAddress())) {
                assertThat(stranger.isBound()).isTrue();
                assertThat(announcedWithin(surge, 400)).as("somebody else opened the chosen port").isFalse();
            }
            surge.askLater(chosen);
            surge.onLine("listening on port " + its.getLocalPort());
            assertThat(announcedWithin(surge, 10_000)).isTrue();
            assertThat(surge.announcedUrl()).isEqualTo("http://localhost:" + its.getLocalPort());
        } finally {
            rack.shutdown();
        }
    }

    @Test
    @DisplayName("after three minutes nobody is asked: what opens the port so late is not the run's")
    void notForEver() throws Exception {
        assertThat(asked).isEqualTo(180_000);
        DevServerDevice.askedFor = 200;
        Rack rack = new Rack();
        try {
            DevServerDevice surge = surge(rack);
            int port = freePort();
            surge.askLater(port);
            assertThat(announcedWithin(surge, 600)).isFalse();
            try (ServerSocket late = new ServerSocket(port, 5, InetAddress.getLoopbackAddress())) {
                assertThat(late.isBound()).isTrue();
                assertThat(announcedWithin(surge, 400)).isFalse();
            }
        } finally {
            rack.shutdown();
        }
    }

    @Test
    @DisplayName("START while its own silent server is up is no stranger's server")
    void startAgain() throws Exception {
        boolean[] live = {false};
        Rack rack = new Rack();
        int port = freePort();
        try {
            Files.writeString(dir.resolve("package.json"), "{}");
            rack.setProjectDir(dir.toFile());
            DevServerDevice surge = new DevServerDevice() {
                @Override
                public boolean isLive() {
                    return live[0];
                }
            };
            rack.addDevice(surge);
            surge.askLater(port);
            assertThat(announcedWithin(surge, 300)).isFalse();
            live[0] = true;
            try (ServerSocket its = new ServerSocket(port, 5, InetAddress.getLoopbackAddress())) {
                assertThat(its.isBound()).isTrue();
                surge.askLater(port);
                assertThat(announcedWithin(surge, 10_000)).isTrue();
            }
        } finally {
            rack.shutdown();
        }
    }

    @Test
    @DisplayName("which lines name a port")
    void linesThatNameAPort() {
        for (String line : List.of("listening on 4567", "Listening on port 4567", "Server running at http://0.0.0.0:4567/", "API started on port: 4567",
                "Ready on [::]:4567", "serving at :4567", "Uvicorn running on http://0.0.0.0:4567 (Press CTRL+C to quit)")) {
            assertThat(DevServerDevice.namedPort(line)).as(line).isEqualTo(4567);
        }
        for (String line : List.of("", "Debugger listening on ws://127.0.0.1:9229/0b", "started 2027-01-01", "ready in 1234 ms", "compiled 4567 modules",
                "running on 16 cores", "started at 12:34:56", "proxy to port 4567", "listening on 99999", "started on 2027-01-02")) {
            assertThat(DevServerDevice.namedPort(line)).as(line).isZero();
        }
    }

    @Test
    @DisplayName("AUTO runs the script with the package manager that the project uses")
    void thePackageManager() throws Exception {
        for (String[] of : new String[][]{{"pnpm-lock.yaml", "pnpm"}, {"yarn.lock", "yarn"}, {"package-lock.json", "npm"}}) {
            Rack rack = new Rack();
            try {
                DevServerDevice surge = surge(rack);
                Files.writeString(dir.resolve("package.json"), "{\"scripts\":{\"dev\":\"vite\"}}");
                Files.writeString(dir.resolve(of[0]), "");
                assertThat(surge.buildCommand()).isEqualTo(List.of(of[1], "run", "dev"));
                Files.delete(dir.resolve(of[0]));
            } finally {
                rack.shutdown();
            }
        }
    }
}
