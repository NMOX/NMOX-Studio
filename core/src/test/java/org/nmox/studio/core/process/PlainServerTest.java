package org.nmox.studio.core.process;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.testsupport.LinkedFolder;

import static org.assertj.core.api.Assertions.assertThat;

/** What Run starts in a folder of plain pages, started as Run starts it and asked from outside. */
class PlainServerTest {

    @TempDir
    Path work;
    private Path site;
    private Process server;
    private int port;
    private com.sun.net.httpserver.HttpServer here;

    @BeforeEach
    void serve() throws Exception {
        site = Files.createDirectories(work.resolve("my site"));
        Files.writeString(site.resolve("index.html"), "<h1>one</h1>");
        server = ProcessSupport.builder(PlainServer.command(0)).directory(site.toFile()).redirectErrorStream(true).start();
        BufferedReader says = new BufferedReader(new InputStreamReader(server.getInputStream(), StandardCharsets.UTF_8));
        String first = says.readLine();
        Matcher banner = Pattern.compile("^Serving HTTP on 127\\.0\\.0\\.1 port (\\d+) ").matcher(String.valueOf(first));
        assertThat(banner.find()).as(first).isTrue();
        port = Integer.parseInt(banner.group(1));
        Thread.ofVirtual().start(() -> says.lines().forEach(line -> { })); // its log is read, or it would stop at a full pipe
    }

    @AfterEach
    void stop() throws Exception {
        server.destroyForcibly().waitFor();
        if (here != null) {
            here.stop(0);
        }
    }

    @Test
    @DisplayName("a page that was saved is the one that comes, and the browser is told to ask again")
    void freshPages() throws Exception {
        assertThat(ask("/")).startsWith("200").contains("<h1>one</h1>").containsIgnoringCase("cache-control: no-cache");
        Files.writeString(site.resolve("index.html"), "<h1>two</h1>");
        assertThat(ask("/index.html")).contains("<h1>two</h1>");
    }

    @Test
    @DisplayName("modules, style sheets and fonts come as what they are, or a browser refuses them")
    void types() throws Exception {
        for (String[] of : new String[][]{{"a.js", "text/javascript"}, {"a.mjs", "text/javascript"}, {"a.css", "text/css"}, {"A.MJS", "text/javascript"},
            {"a.woff2", "font/woff2"}, {"a.svg", "image/svg+xml"}, {"a.wasm", "application/wasm"}, {"a.webmanifest", "application/manifest+json"}}) {
            Files.writeString(site.resolve(of[0]), "x");
            assertThat(ask("/" + of[0])).as(of[0]).containsIgnoringCase("content-type: " + of[1]);
        }
    }

    /** What it refuses is asked of the same server on a thread of this test, where the coverage is counted. */
    private void inside() throws Exception {
        here = PlainServer.serve(site, 0, java.io.OutputStream.nullOutputStream());
        port = here.getAddress().getPort();
    }

    @Test
    @DisplayName("nothing outside the folder is given out, by no spelling and through no link, and no file that begins with a dot")
    void keepsToTheFolder() throws Exception {
        inside();
        Files.writeString(work.resolve("secret.txt"), "not yours");
        Path beside = Files.createDirectories(work.resolve("beside"));
        Files.writeString(beside.resolve("secret.txt"), "not yours");
        Files.writeString(site.resolve(".env"), "not yours");
        Files.writeString(Files.createDirectories(site.resolve(".git")).resolve("config"), "not yours");
        LinkedFolder.make(site.resolve("linked"), beside);
        for (String path : List.of("/../secret.txt", "/%2e%2e/secret.txt", "/..%2fsecret.txt", "/..%5csecret.txt", "/.env", "/%2eenv", "/.git/config",
                "/x/..%5c.env", "/./.env", "/ENV~1", "/GIT~1/config",
                "/linked/secret.txt", "//../secret.txt", "/x/../../secret.txt")) {
            assertThat(ask(path)).as(path).doesNotContain("not yours").doesNotStartWith("200");
        }
        assertThat(ask("/")).as("the same way of asking does get what may be had").startsWith("200");
    }

    @Test
    @DisplayName("a folder's page that is a link leads nowhere outside either, at the top or below")
    void theFoldersPage() throws Exception {
        inside();
        Path secret = Files.writeString(work.resolve("secret.txt"), "not yours");
        Files.writeString(site.resolve(".env"), "not yours");
        Files.writeString(Files.createDirectories(site.resolve("plain")).resolve("index.htm"), "<h1>three</h1>");
        Files.writeString(site.resolve("other.html"), "<h1>four</h1>");
        for (String[] of : new String[][]{{"a", "index.html"}, {"b", "index.htm"}}) {
            Files.createSymbolicLink(Files.createDirectories(site.resolve(of[0])).resolve(of[1]), secret);
            assertThat(ask("/" + of[0] + "/")).as(of[1]).startsWith("404").doesNotContain("not yours");
        }
        Files.createSymbolicLink(Files.createDirectories(site.resolve("c")).resolve("index.html"), site.resolve(".env"));
        assertThat(ask("/c/")).startsWith("404");
        Files.createSymbolicLink(Files.createDirectories(site.resolve("d")).resolve("index.html"), site.resolve("other.html"));
        assertThat(ask("/d/")).as("a link to a page of the folder's own").contains("<h1>four</h1>");
        assertThat(ask("/plain/")).contains("<h1>three</h1>");
        Files.delete(site.resolve("index.html"));
        Files.createSymbolicLink(site.resolve("index.html"), secret);
        assertThat(ask("/")).startsWith("404").doesNotContain("not yours");
    }

    @Test
    @DisplayName("a page of somebody else's, whose name leads to this computer, reads nothing")
    void otherNames() throws Exception {
        inside();
        for (String host : List.of("attacker.example", "attacker.example:8000", "localhost.attacker.example", "127.0.0.1.attacker.example",
                "notngrok.io", "trycloudflare.com.attacker.example", "", "1.2.3.4.5", "[x]", "attacker.local")) {
            assertThat(ask("/", host)).as(host).startsWith("403").doesNotContain("<h1>one</h1>");
        }
        for (String host : List.of("localhost", "LOCALHOST:8000", "127.0.0.1:8000", "[::1]:8000", "shop.localhost", "shop.test:8000",
                "host.docker.internal:8000", "random-words.trycloudflare.com", "a.ngrok-free.dev")) {
            assertThat(ask("/", host)).as(host).startsWith("200");
        }
    }

    @Test
    @DisplayName("it finds its own jar where the platform loads it, in a folder with a space too")
    void inTheApp() {
        String jar = work.resolve("NMOX Studio.app").resolve("core.jar").toString();
        String file = Path.of(jar).toUri().toString();
        assertThat(PlainServer.fileOf("jar:" + file + "!/")).isEqualTo(jar);
        assertThat(PlainServer.fileOf(file)).isEqualTo(jar);
    }

    @Test
    @DisplayName("a name that begins with a dot is asked of the name, not of the system: Windows calls no .env hidden")
    void dotNames() {
        for (String dot : List.of(".env", "a/.env", ".git/config", "a\\.env", "..", "a/../b", ".env::$DATA")) {
            assertThat(PlainServer.beginsWithADot(dot)).as(dot).isTrue();
        }
        for (String plain : List.of("", "index.html", "a/b.c", "./a", "a.", "a..b")) {
            assertThat(PlainServer.beginsWithADot(plain)).as(plain).isFalse();
        }
    }

    @Test
    @DisplayName("nobody on the network reaches it: it listens on this computer's own address only")
    void thisComputerOnly() throws Exception {
        List<InetAddress> others = NetworkInterface.networkInterfaces().flatMap(NetworkInterface::inetAddresses)
                .filter(address -> !address.isLoopbackAddress()).toList();
        // at once: an address that answers nothing at all, as a tunnel's may, takes its two seconds
        List<String> reached = new java.util.concurrent.CopyOnWriteArrayList<>();
        try (var each = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            others.forEach(address -> each.execute(() -> {
                try (Socket to = new Socket()) {
                    to.connect(new InetSocketAddress(address, port), 2000);
                    reached.add(address.toString());
                } catch (java.io.IOException refused) {
                    // as it should be
                }
            }));
        }
        assertThat(reached).isEmpty();
        inside();
        assertThat(here.getAddress().getAddress().isLoopbackAddress()).as("the address it listens on").isTrue();
    }

    @Test
    @org.junit.jupiter.api.Timeout(value = 60, threadMode = org.junit.jupiter.api.Timeout.ThreadMode.SEPARATE_THREAD)
    @DisplayName("a port that is taken is said, and the process ends")
    void takenPort() throws Exception {
        try (ServerSocket taken = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            Process second = ProcessSupport.builder(PlainServer.command(taken.getLocalPort())).directory(site.toFile()).redirectErrorStream(true).start();
            assertThat(new String(second.getInputStream().readAllBytes(), StandardCharsets.UTF_8))
                    .contains("Port " + taken.getLocalPort() + " is in use");
            assertThat(second.waitFor()).isEqualTo(1);
        }
    }

    @Test
    @DisplayName("Output names it in words, and leaves every other command as it is")
    void shown() {
        assertThat(PlainServer.shown(PlainServer.command(8001))).isEqualTo("NMOX Studio's own web server, port 8001");
        assertThat(PlainServer.shown(List.of("npm", "run", "dev"))).isNull();
    }

    /** The status and all that came, for a path exactly as it is written. */
    private String ask(String path) throws Exception {
        return ask(path, "localhost");
    }

    private String ask(String path, String host) throws Exception {
        try (Socket to = new Socket("127.0.0.1", port)) {
            to.setSoTimeout(20_000);
            to.getOutputStream().write(("GET " + path + " HTTP/1.1\r\nHost: " + host + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            return new String(to.getInputStream().readAllBytes(), StandardCharsets.UTF_8).replaceFirst("^HTTP/1.1 ", "");
        }
    }
}
