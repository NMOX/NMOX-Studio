package org.nmox.studio.core.process;

import com.sun.net.httpserver.Filter;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.SimpleFileServer;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.net.BindException;
import java.net.FileNameMap;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLConnection;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executors;
import org.nmox.studio.core.util.Containment;
import org.nmox.studio.core.util.FreePorts;

/**
 * What Run starts in a folder of plain pages: this class, in a process of its
 * own, on the Java the IDE itself runs on (3.24.29). It was
 * {@code python3 -m http.server} until then, so the one project that needs no
 * tool could not run on a computer without tools.
 *
 * <p>A process and not a thread of the IDE, because everything that follows a
 * run follows a process: Output, the stop button, the cables, the end of the
 * app. The server is the JDK's own file server, which answers GET and HEAD,
 * keeps to the folder, and says 404 for whatever a symbolic link leads to;
 * {@link Inside} says it for a junction, and for a name that begins with a dot,
 * which Java's own calls hidden everywhere but on Windows; there a listing
 * still shows that name. A page that asks under another name is refused
 * ({@link #answersTo}).
 * {@code PlainServerTest} holds each of these. It
 * listens on this computer only. Python's listened on every address.
 */
public final class PlainServer {

    /** The port tried first. Python's, so an address somebody wrote down is still right. */
    public static final int PORT = 8000;

    /** What Java's table does not know. A browser refuses a module or a style sheet that comes as plain bytes. */
    private static final Map<String, String> TYPES = Map.ofEntries(
            Map.entry("mjs", "text/javascript"), Map.entry("cjs", "text/javascript"), Map.entry("map", "application/json"),
            Map.entry("webmanifest", "application/manifest+json"), Map.entry("avif", "image/avif"), Map.entry("ico", "image/x-icon"),
            Map.entry("woff", "font/woff"), Map.entry("woff2", "font/woff2"), Map.entry("ttf", "font/ttf"), Map.entry("otf", "font/otf"));

    private PlainServer() {
    }

    /** The command that serves the folder it is started in, at the first free port from {@link #PORT} on. */
    public static List<String> command() {
        return command(FreePorts.firstFreeFrom(PORT));
    }

    static List<String> command(int port) {
        String java = new File(System.getProperty("java.home"), "bin/java" + (File.separatorChar == '\\' ? ".exe" : "")).getPath();
        return List.of(java, "-Xmx96m", "-XX:+UseSerialGC", "-XX:TieredStopAtLevel=1",
                "-cp", home(), PlainServer.class.getName(), String.valueOf(port));
    }

    /** What Output names such a command with, or null for any other: the argv is a page of a runtime's own paths. */
    public static String shown(List<String> command) {
        return command.contains(PlainServer.class.getName()) ? "NMOX Studio's own web server, port " + command.getLast() : null;
    }

    /** The jar this class is in. */
    private static String home() {
        return fileOf(PlainServer.class.getProtectionDomain().getCodeSource().getLocation().toString());
    }

    /** In the app, where the platform loads the modules, the place is {@code jar:file:/…/core.jar!/}; in a test it is a folder's. */
    static String fileOf(String place) {
        String file = place.startsWith("jar:") ? place.substring(4, place.lastIndexOf("!/")) : place;
        return new File(URI.create(file)).getPath();
    }

    /** Public suffixes under which a tunnel brings a page here, WORMHOLE's three carriers among them. */
    public static final List<String> TUNNELS = List.of("trycloudflare.com", "ngrok-free.app", "ngrok-free.dev", "ngrok.app",
            "ngrok.dev", "ngrok.io", "loca.lt");

    /**
     * Whether this server answers a request for that {@code Host}. A page
     * somewhere else can let its own name lead to this computer, and the
     * browser then lets it read what comes back. So the name has to be an
     * address, one that nobody can register, or a tunnel's: those lead where
     * their owner says.
     */
    static boolean answersTo(String host) {
        if (host == null) {
            return true; // no browser asks without one
        }
        String name = host.replaceFirst(":\\d*$", "").toLowerCase(Locale.ROOT);
        return name.matches("\\[[0-9a-f:.]+\\]|\\d{1,3}(\\.\\d{1,3}){3}") || name.equals("localhost")
                || List.of("localhost", "test", "internal").contains(name.substring(name.lastIndexOf('.') + 1))
                || TUNNELS.stream().anyMatch(tunnel -> name.endsWith("." + tunnel));
    }

    public static void main(String[] args) throws IOException {
        int port = Integer.parseInt(args[0]);
        FileNameMap javas = URLConnection.getFileNameMap();
        URLConnection.setFileNameMap(name -> {
            String ending = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
            return TYPES.getOrDefault(ending, javas.getContentTypeFor(name));
        });
        try {
            HttpServer server = serve(Path.of("").toAbsolutePath(), port, System.out);
            System.out.println("Serving HTTP on 127.0.0.1 port " + server.getAddress().getPort()
                    + " (http://127.0.0.1:" + server.getAddress().getPort() + "/), this computer only, until you press Stop");
        } catch (BindException taken) {
            System.err.println("Port " + port + " is in use: " + taken.getMessage());
            System.exit(1);
        }
    }

    /** Serves that folder from now on. A test calls it too, for what it refuses. */
    static HttpServer serve(Path folder, int port, OutputStream log) throws IOException {
        InetSocketAddress here = new InetSocketAddress(InetAddress.getByAddress(new byte[]{127, 0, 0, 1}), port);
        HttpServer server = HttpServer.create(here, 0, "/", SimpleFileServer.createFileHandler(folder),
                SimpleFileServer.createOutputFilter(log, SimpleFileServer.OutputLevel.INFO),
                new Inside(folder.toFile()),
                // a page that was just saved is the one that is shown
                Filter.beforeHandler("fresh", ask -> ask.getResponseHeaders().set("Cache-Control", "no-cache")));
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.start();
        return server;
    }

    /** Whether a part of this path does, with either stroke between the parts. */
    static boolean beginsWithADot(String path) {
        for (String part : path.split("[/\\\\]")) {
            if (part.startsWith(".") && !part.equals(".")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Says 404 for whatever lies outside the folder. Java's handler does so
     * for a symbolic link, and npm makes a junction on Windows, which Java
     * says is none: it would be walked through. And for a file or folder whose
     * name begins with a dot: Java's asks {@code Files.isHidden}, which on
     * Windows is a mark that nobody sets on an {@code .env}.
     */
    private static final class Inside extends Filter {

        private final File folder;

        Inside(File folder) {
            this.folder = folder;
        }

        @Override
        public void doFilter(HttpExchange ask, Chain chain) throws IOException {
            String path = ask.getRequestURI().getPath();
            String relative = path == null ? "" : path.replaceFirst("^/+", "");
            File file = relative.isEmpty() ? folder : Containment.resolve(folder, relative);
            if (!answersTo(ask.getRequestHeaders().getFirst("Host"))) {
                byte[] why = "This server answers only to names of this computer, as localhost, and to those of a tunnel."
                        .getBytes(StandardCharsets.US_ASCII);
                ask.getResponseHeaders().set("Content-Type", "text/plain");
                ask.sendResponseHeaders(403, ask.getRequestMethod().equals("HEAD") ? -1 : why.length);
                if (!ask.getRequestMethod().equals("HEAD")) {
                    ask.getResponseBody().write(why);
                }
                ask.close();
                return;
            }
            if (file == null || beginsWithADot(relative) || !mayBeSeen(file) || file.isDirectory() && !mayBeSeen(pageOf(file))) {
                ask.sendResponseHeaders(404, -1);
                ask.close();
                return;
            }
            chain.doFilter(ask);
        }

        /** The page Java's own gives for a folder, in its order; it does not ask whether that is a link. */
        private static File pageOf(File directory) {
            File page = new File(directory, "index.html");
            return page.exists() ? page : new File(directory, "index.htm");
        }

        /**
         * Whether the file it is on the disk lies in the folder, under no name
         * with a dot. Windows answers to a short name too, {@code ENV~1} for {@code .env}.
         */
        private boolean mayBeSeen(File file) throws IOException {
            Path root = folder.getCanonicalFile().toPath();
            Path found = file.getCanonicalFile().toPath();
            return found.startsWith(root) && !beginsWithADot(root.relativize(found).toString());
        }

        @Override
        public String description() {
            return "only what is in the folder";
        }
    }
}
