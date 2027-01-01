package org.nmox.studio.rack;

import java.io.File;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;

/**
 * A program for a test to start that every system has: a {@code main} of
 * the test's own, run by the Java the tests run on. A test that starts
 * {@code /bin/sh} instead cannot run on Windows, and what it proves about
 * the product is then proven nowhere but on a Mac and on Linux.
 */
public final class JavaChild {

    private JavaChild() {
    }

    /** The command that runs {@code main}'s own main method; the class must need nothing but the JDK. */
    public static List<String> command(Class<?> main, String... args) {
        List<String> command = new ArrayList<>(List.of(
                ProcessHandle.current().info().command().orElseThrow(), "-cp",
                new File(URI.create(main.getProtectionDomain().getCodeSource().getLocation().toString())).getPath(),
                main.getName()));
        command.addAll(List.of(args));
        return command;
    }

    /** The same as a person types it, and as a REPL's saved state carries it. */
    public static String line(Class<?> main, String... args) {
        return "\"" + String.join("\" \"", command(main, args)) + "\"";
    }

    /** It makes the file it is given, and nothing else. */
    public static final class Makes {

        public static void main(String[] file) throws Exception {
            java.nio.file.Files.createFile(java.nio.file.Path.of(file[0]));
        }
    }

    /** It prints each variable it is asked for as {@code NAME=value}, all on one line; one that is not set is empty. */
    public static final class Prints {

        public static void main(String[] names) {
            StringBuilder line = new StringBuilder();
            for (String name : names) {
                String value = System.getenv(name);
                line.append(line.isEmpty() ? "" : " ").append(name).append('=').append(value == null ? "" : value);
            }
            System.out.println(line);
        }
    }

    /** It says each argument on a line of its own; one that begins with {@code err:} goes to the error stream. */
    public static final class Says {

        public static void main(String[] lines) {
            for (String line : lines) {
                (line.startsWith("err:") ? System.err : System.out).println(line.replaceFirst("^err:", ""));
            }
        }
    }

    /** It gives back every line it reads, and ends when there is nothing more to read. */
    public static final class Repeats {

        public static void main(String[] args) throws Exception {
            java.io.BufferedReader in = new java.io.BufferedReader(new java.io.InputStreamReader(System.in));
            for (String line = in.readLine(); line != null; line = in.readLine()) {
                System.out.println(line);
            }
        }
    }

    /** It keeps every line it reads, and writes them to the file it is given when there is nothing more to read. */
    public static final class Remembers {

        public static void main(String[] args) throws Exception {
            java.io.BufferedReader in = new java.io.BufferedReader(new java.io.InputStreamReader(System.in));
            System.out.println("up");
            StringBuilder kept = new StringBuilder();
            for (String line = in.readLine(); line != null; line = in.readLine()) {
                kept.append(line).append('\n');
            }
            java.nio.file.Files.writeString(java.nio.file.Path.of(args[0]), kept);
        }
    }

    /** It says the number and the text of every line it reads, an empty one too, and ends after {@code end}. */
    public static final class Counts {

        public static void main(String[] args) throws Exception {
            java.io.BufferedReader in = new java.io.BufferedReader(new java.io.InputStreamReader(System.in));
            int number = 0;
            for (String line = in.readLine(); line != null; line = in.readLine()) {
                System.out.println(++number + " [" + line + "]");
                if ("end".equals(line)) {
                    return;
                }
            }
        }
    }

    /** It says its arguments and then does nothing for a minute, unless somebody ends it. */
    public static final class Waits {

        public static void main(String[] lines) throws Exception {
            Says.main(lines);
            Thread.sleep(60_000);
        }
    }

    /** It starts another program, says that one's number, and waits as {@link Waits} does. */
    public static final class WaitsWithAChild {

        public static void main(String[] args) throws Exception {
            Process child = new ProcessBuilder(command(Waits.class)).redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            Waits.main(new String[] {Long.toString(child.pid())});
        }
    }

    /**
     * A server's shape: it makes the file it is given, so that a test sees
     * it run, and lives while the second one is there. Asked to end, it
     * leaves with 0, as a server that shuts down cleanly does; Windows has
     * no way to ask, and there it is simply over.
     */
    public static final class Serves {

        public static void main(String[] files) throws Exception {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> Runtime.getRuntime().halt(0)));
            java.nio.file.Files.createFile(java.nio.file.Path.of(files[0]));
            while (java.nio.file.Files.exists(java.nio.file.Path.of(files[1]))) {
                Thread.sleep(20);
            }
        }
    }

    /**
     * It reads a block of lines (how many is its second word) each time
     * {@link MayRead} lets it, and says which it has read. It ends with its
     * input; once nobody is there to let it, it reads what is left.
     */
    public static final class ReadsWhenItMay {

        public static void main(String[] args) throws Exception {
            java.io.BufferedReader in = new java.io.BufferedReader(new java.io.InputStreamReader(System.in));
            try (java.net.Socket may = new java.net.Socket()) {
                may.connect(new java.net.InetSocketAddress(java.net.InetAddress.getLoopbackAddress(), Integer.parseInt(args[0])), 30_000);
                System.out.println("up");
                for (int i = 0;; i++) {
                    may.getInputStream().read(); // one byte lets it read one block, and the end of them all that is left
                    for (int line = Integer.parseInt(args[1]); line > 0; line--) {
                        if (in.readLine() == null) {
                            return;
                        }
                    }
                    System.out.println("read " + i);
                }
            }
        }
    }

    /** The side of the test: lets a {@link ReadsWhenItMay} read. */
    public static final class MayRead implements AutoCloseable {

        private final java.net.ServerSocket server;
        private java.net.Socket reader;

        public MayRead() throws java.io.IOException {
            server = new java.net.ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress());
            server.setSoTimeout(30_000);
        }

        public String port() {
            return Integer.toString(server.getLocalPort());
        }

        public void blocks(int count) throws java.io.IOException {
            if (reader == null) {
                reader = server.accept();
            }
            reader.getOutputStream().write(new byte[count]);
        }

        /** And everything that is left. */
        @Override
        public void close() throws java.io.IOException {
            try (server; java.net.Socket ends = reader) {
                reader = null;
            }
        }
    }

    /** It closes its own input, says so, and lives on for a minute. */
    public static final class ClosesItsInput {

        public static void main(String[] args) throws Exception {
            System.in.close();
            Waits.main(new String[] {"closed"});
        }
    }
}
