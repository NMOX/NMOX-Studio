package org.nmox.studio.rack.engine;

import org.nmox.studio.core.process.ProcessSupport;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.openide.util.NbBundle.Messages;

/**
 * The port radar: who is listening on localhost, by port, with the
 * process that owns it. lsof says it on macOS and Linux - the flags nobody
 * remembers, remembered once, here - and netstat on Windows.
 */
@Messages({
    "# {0} - the program's name, lsof or netstat",
    "PortScanner_missing=SONAR could not look at the ports: {0} could not be started. Is it installed and on your PATH?",
    "# {0} - the program's name, lsof or netstat",
    "PortScanner_failed=SONAR could not look at the ports: {0} gave no answer.",
    "# {0} - the port",
    "# {1} - the process number",
    "PortScanner_nameless=The system does not say which program holds port {0} (process {1}), so SONAR does not end it."
})
public final class PortScanner {

    /** One listening socket: the port and the process holding it; the command is "" where the system does not name it. */
    public record PortInfo(int port, long pid, String command) {
    }

    /**
     * What one look came to. No ports and no reason is a machine with
     * nothing listening; a reason is a look that did not happen, which was
     * told as the same thing until ledger 158.
     *
     * @param why why nothing was looked at, for a person to read, or null
     */
    public record Sweep(List<PortInfo> ports, String why) {

        public boolean looked() {
            return why == null;
        }
    }

    private PortScanner() {
    }

    /**
     * All listening TCP ports; or why they could not be looked at. A port
     * is one row for each program on it: two may hold one, each on an
     * address of its own. A program's own children share its socket, and so
     * its address, and are not listed again.
     */
    public static CompletableFuture<Sweep> scan() {
        boolean windows = org.openide.util.BaseUtilities.isWindows();
        return CompletableFuture.supplyAsync(() -> sweep(windows ? List.of("netstat", "-ano")
                : List.of("lsof", "-nP", "-iTCP", "-sTCP:LISTEN", "-F", "pctn"), windows));
    }

    /** One look with this command, whose answer is netstat's or lsof's. Off the event thread; {@link #scan} is the one door. */
    static Sweep sweep(List<String> command, boolean netstat) {
        String tool = command.get(0);
        ProcessSupport.BoundedResult r;
        try {
            // runBounded: waitFor FIRST while both streams drain on their
            // own threads (stderr included — it was never consumed here
            // before), forcible kill on timeout, UTF-8 explicit. A wedged
            // lsof used to pin a commonPool thread per sweep until the
            // whole pool starved app-wide.
            r = ProcessSupport.runBounded(command, null, java.time.Duration.ofSeconds(10));
        } catch (java.io.IOException notStarted) {
            return new Sweep(List.of(), Bundle.PortScanner_missing(tool));
        }
        if (netstat ? !r.ok() : lsofFailed(r)) {
            return new Sweep(List.of(), Bundle.PortScanner_failed(tool));
        }
        try {
            return new Sweep(netstat ? parseNetstat(r.stdout(), PortScanner::nameOf) : parse(r.stdout()), null);
        } catch (NumberFormatException notItsAnswer) {
            return new Sweep(List.of(), Bundle.PortScanner_failed(tool));
        }
    }

    /**
     * lsof ends with 1 when it found nothing, and also when it could not
     * look; then it says so, and a line that is only a warning is not that.
     * Anything it did list counts, whatever its code.
     */
    private static boolean lsofFailed(ProcessSupport.BoundedResult r) {
        return r.timedOut() || !r.stdout().isBlank() && !PROCESS.matcher(r.stdout()).find()
                || r.stdout().isBlank() && (r.exitCode() > 1
                || r.stderr().lines().anyMatch(l -> l.startsWith("lsof:") && !l.contains("WARNING")));
    }

    /** The line each program begins with. BusyBox's lsof knows no option and lists every open file instead. */
    private static final Pattern PROCESS = Pattern.compile("(?m)^p\\d+\\s*$");

    /** The program a process runs, without its folder, or "" where the system does not say. */
    private static String nameOf(long pid) {
        return ProcessHandle.of(pid).flatMap(p -> p.info().command())
                .map(path -> path.substring(Math.max(path.lastIndexOf('\\'), path.lastIndexOf('/')) + 1)).orElse("");
    }

    /**
     * {@code netstat -ano}'s listening rows. The word for "listening" is in
     * the system's language, so a row is known by its far end, which has
     * port 0 while nobody is there. Pure; tested on canned output.
     */
    static List<PortInfo> parseNetstat(String out, java.util.function.LongFunction<String> nameOf) {
        Rows rows = new Rows();
        Matcher m = LISTENS.matcher(out);
        while (m.find()) {
            long pid = Long.parseLong(m.group(3));
            rows.add(m.group(1), Integer.parseInt(m.group(2)), pid, () -> nameOf.apply(pid));
        }
        return rows.byPort();
    }

    /** TCP, the address and its port, a far end with port 0, the state's word or words, the process. */
    private static final Pattern LISTENS =
            Pattern.compile("(?m)^\\s*TCP\\s+(\\S+):(\\d{1,5})\\s+\\S+:0\\s.*?(\\d{1,18})\\s*$");

    /**
     * Parses lsof -F pctn machine output: p<pid>, c<command>, t<type>,
     * n<name> lines, where the name carries host:port. It writes * for every
     * address, of IPv4 and of IPv6, and only the type says which. Pure;
     * tested on canned output.
     */
    static List<PortInfo> parse(String out) {
        Rows rows = new Rows();
        long pid = -1;
        String command = "";
        String type = "";
        for (String line : out.split("\n")) {
            if (line.isEmpty()) {
                continue;
            }
            char tag = line.charAt(0);
            String value = line.substring(1);
            switch (tag) {
                case 'p' -> pid = Long.parseLong(value.trim());
                case 'c' -> command = value.trim();
                case 'f' -> type = "";
                case 't' -> type = value.trim();
                case 'n' -> {
                    String name = value.trim();
                    int colon = name.lastIndexOf(':');
                    if (colon >= 0 && name.substring(colon + 1).matches("\\d{1,9}")) {
                        String program = command;
                        rows.add(type + " " + name.substring(0, colon), Integer.parseInt(name.substring(colon + 1)), pid, () -> program);
                    }
                }
                default -> {
                    // other field tags are noise for our purposes
                }
            }
        }
        return rows.byPort();
    }

    /** One row for each program on a port; whoever listens on an address first has it. */
    private static final class Rows {

        private final List<PortInfo> rows = new ArrayList<>();
        private final java.util.Set<String> taken = new java.util.HashSet<>();

        void add(String address, int port, long pid, java.util.function.Supplier<String> name) {
            if (taken.add(address + " " + port)
                    && rows.stream().noneMatch(r -> r.port() == port && r.pid() == pid)) {
                rows.add(new PortInfo(port, pid, name.get()));
            }
        }

        List<PortInfo> byPort() {
            rows.sort(java.util.Comparator.comparingInt(PortInfo::port));
            return rows;
        }
    }

    /** Why a port whose program the system does not name is left alone. */
    public static String nameless(String port, String pid) {
        return Bundle.PortScanner_nameless(port, pid);
    }

    /** SIGTERM the owner of a port; the caller confirms first. */
    public static boolean kill(long pid) {
        return ProcessHandle.of(pid).map(ProcessHandle::destroy).orElse(false);
    }
}
