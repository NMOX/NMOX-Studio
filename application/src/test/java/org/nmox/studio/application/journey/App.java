package org.nmox.studio.application.journey;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * The assembled app under a journey: started in a home, a user directory
 * and a preference store of its own, with nothing of the machine's but its
 * tools, and spoken to through the {@link Agent} inside it.
 */
final class App implements AutoCloseable {

    /**
     * What the app is given of this machine's environment. An allowlist:
     * a developer's shell holds keys and tokens, a coding agent's sets
     * GIT_EDITOR so that every commit fails, and a journey that passes only
     * with somebody's variables proves something about them.
     */
    private static final Set<String> ENVIRONMENT = Set.of(
            "PATH", "PATHEXT", "SYSTEMROOT", "SYSTEMDRIVE", "WINDIR", "COMSPEC", "PROCESSOR_ARCHITECTURE",
            "NUMBER_OF_PROCESSORS", "OS", "PROGRAMFILES", "PROGRAMFILES(X86)", "PROGRAMW6432", "PROGRAMDATA",
            "TMPDIR", "TEMP", "TMP", "LANG", "DISPLAY", "XAUTHORITY", "JAVA_HOME");

    private final Path folder;
    private final Path agentJar;
    private final Path jdk;
    private final Path work;
    private final Path out;
    private final Process launcher;
    private final Socket socket;
    private final BufferedReader in;
    private final BufferedWriter toApp;
    private final long pid;
    private final Journal journal;

    /** The place a journey keeps its project in: beside the home, as a clone in ~/code would be inside it. */
    static Path work(Path parent) throws IOException {
        // the real path: on macOS and Windows a temporary folder's usual name is another spelling of it
        return Files.createTempDirectory(parent, "nmox-journey-").toRealPath();
    }

    /** @param jdk what the app runs on, or null for the runtime an installer put beside it */
    App(Path appDir, Path agentJar, Path jdk, Path work, Path out, Journal journal, List<String> arguments) throws IOException {
        this.folder = appDir;
        this.agentJar = agentJar;
        this.jdk = jdk;
        this.work = work;
        this.out = out;
        this.journal = journal;
        Path home = Files.createDirectories(work.resolve("home"));
        Path userDir = Files.createDirectories(work.resolve("userdir"));
        // the page a Run serves is fetched by the journey; no browser of any kind is opened for it
        Path preferences = userDir.resolve("config/Preferences/org/nmox/NMOX/Studio/rack.properties");
        Files.createDirectories(preferences.getParent());
        Files.writeString(preferences, "run.openServedPage=false\n");

        boolean windows = windows();
        Path program = appDir.resolve("bin").resolve(windows ? "nmoxstudio64.exe" : "nmoxstudio");
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            List<String> command = command(program, work, home);
            command.addAll(List.of("-J-javaagent:" + agentJar + "=" + server.getLocalPort(),
                    // the event stream keeps its files here and not in the machine's temporary folder
                    "-J-XX:FlightRecorderOptions:repository=" + Files.createDirectories(work.resolve("events"))));
            if (jdk != null) {
                command.addAll(List.of("--jdkhome", jdk.toString()));
            }
            command.addAll(arguments);
            ProcessBuilder pb = new ProcessBuilder(command);
            pb.environment().clear();
            pb.environment().putAll(environment(System.getenv(), home, work.resolve("tools")));
            if (jdk == null) {
                pb.environment().remove("JAVA_HOME");
            }
            pb.directory(home.toFile());
            pb.redirectErrorStream(true).redirectOutput(out.resolve("launcher-output.txt").toFile());
            launcher = pb.start();
            try {
                server.setSoTimeout(120_000);
                socket = server.accept();
                socket.setSoTimeout(120_000);
            } catch (IOException never) {
                List<ProcessHandle> left = new ArrayList<>(launcher.descendants().toList());
                left.add(launcher.toHandle());
                left.forEach(ProcessHandle::destroyForcibly);
                throw new Failed("the app did not come up: " + never.getMessage());
            }
        }
        in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        toApp = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
        pid = Long.parseLong(ask("pid").get(0));
    }

    static boolean windows() {
        return System.getProperty("os.name").toLowerCase(Locale.ROOT).startsWith("windows");
    }

    /** @param tools programs that come before the machine's, where that folder is there */
    static Map<String, String> environment(Map<String, String> machine, Path home, Path tools) {
        Map<String, String> env = new TreeMap<>();
        machine.forEach((name, value) -> {
            if (ENVIRONMENT.contains(name.toUpperCase(Locale.ROOT))) {
                env.put(name, name.equalsIgnoreCase("PATH") && Files.isDirectory(tools) ? tools + File.pathSeparator + value : value);
            }
        });
        env.put("HOME", home.toString());
        env.put("USERPROFILE", home.toString());
        env.put("APPDATA", home.resolve("AppData/Roaming").toString());
        env.put("LOCALAPPDATA", home.resolve("AppData/Local").toString());
        // Rust's own programs look for their toolchain in the home; it is one of the machine's tools
        String rustup = machine.getOrDefault("RUSTUP_HOME", Path.of(System.getProperty("user.home"), ".rustup").toString());
        if (Files.isDirectory(Path.of(rustup))) {
            env.put("RUSTUP_HOME", rustup);
        }
        // an address nothing listens on: a developer's containers are no part of a journey
        env.put("DOCKER_HOST", "tcp://127.0.0.1:9");
        // npm asks its registry for a newer npm after a script; a journey asks nobody anything
        env.put("NO_UPDATE_NOTIFIER", "1");
        return env;
    }

    /** Where the app itself lies. */
    Path folder() {
        return folder;
    }

    Path home() {
        return work.resolve("home");
    }

    long pid() {
        return pid;
    }

    /** One request and its answer; a refusal is the journey's failure, in the agent's words. */
    List<String> ask(String... request) throws IOException {
        toApp.write(Wire.line(List.of(request)));
        toApp.newLine();
        toApp.flush();
        String line = in.readLine();
        if (line == null) {
            throw new Failed("the app went away while asked to " + String.join(" ", request));
        }
        List<String> answer = Wire.fields(line);
        if (!answer.get(0).equals("ok")) {
            throw new Failed("asked to " + String.join(" ", request) + ": " + answer.get(1));
        }
        return answer.subList(1, answer.size());
    }

    /** Every process the app has started so far, as {pid, folder, command}. */
    List<List<String>> starts() throws IOException {
        return ask("starts").stream().map(Wire::fields).toList();
    }

    /** What runs beneath the app now, seen from outside. */
    List<ProcessHandle> children() {
        try (Stream<ProcessHandle> all = ProcessHandle.of(pid).stream().flatMap(ProcessHandle::descendants)) {
            return all.toList();
        }
    }

    void picture(String name) {
        try {
            ask("picture", out.resolve(name).toString());
        } catch (IOException | Failed ex) {
            journal.note("no picture " + name + ": " + ex.getMessage());
        }
    }

    /** What every start of the program under a journey has in common: nothing it keeps is this machine's. */
    private static List<String> command(Path program, Path work, Path home) {
        return new ArrayList<>(List.of(program.toString(), "--nosplash",
                "--userdir", work.resolve("userdir").toString(), "--cachedir", work.resolve("cachedir").toString(), "--locale", "en",
                "-J-Djava.util.prefs.PreferencesFactory=" + MemoryPreferences.class.getName(),
                "-J-Duser.home=" + home,
                "-J-Dplugin.manager.check.updates=false", "-J-Dnmox.update.check=false",
                // no keychain of this machine's is opened, and no master password asked for
                "-J-Dnetbeans.keyring.no.native=true", "-J-Dnetbeans.keyring.no.master=true"));
    }

    /**
     * The platform's own command line for modules: the program again, beside
     * this app and with a user directory of its own under {@code alone}, asked
     * to do one thing without a window. It has been measured to stay long
     * after it did it, so it is given twenty seconds from {@code done} and ended.
     */
    void modules(Path alone, Path log, java.util.function.BooleanSupplier done, String... asked) throws IOException, InterruptedException {
        Path home = work.resolve("home");
        List<String> command = command(folder.resolve("bin").resolve(windows() ? "nmoxstudio64.exe" : "nmoxstudio"), alone, home);
        // the preference store comes from the agent's jar, and there is no agent here to bring it
        command.addAll(List.of("-J-Xbootclasspath/a:" + agentJar, "-J-Djava.awt.headless=true", "-J-Dnetbeans.close=true"));
        if (jdk != null) {
            command.addAll(List.of("--jdkhome", jdk.toString()));
        }
        command.add("--modules");
        command.addAll(List.of(asked));
        ProcessBuilder pb = new ProcessBuilder(command);
        pb.environment().clear();
        pb.environment().putAll(environment(System.getenv(), home, work.resolve("tools")));
        if (jdk == null) {
            pb.environment().remove("JAVA_HOME");
        }
        pb.directory(home.toFile());
        Process program = pb.redirectErrorStream(true).redirectOutput(log.toFile()).start();
        try {
            for (int i = 0; i < 90 && program.isAlive() && !done.getAsBoolean(); i++) {
                program.waitFor(1, TimeUnit.SECONDS);
            }
            program.waitFor(20, TimeUnit.SECONDS);
        } finally {
            List<ProcessHandle> left = new ArrayList<>(program.descendants().toList());
            left.add(program.toHandle());
            left.forEach(ProcessHandle::destroyForcibly);
            program.waitFor(20, TimeUnit.SECONDS);
        }
    }

    /** Asks the app to end as File, Exit does, and says how it went. */
    boolean exits() throws IOException, InterruptedException {
        ask("exit");
        return launcher.waitFor(60, TimeUnit.SECONDS);
    }

    @Override
    public void close() throws IOException {
        // children first: once the app is gone nothing says which they were
        List<ProcessHandle> left = new ArrayList<>(children());
        ProcessHandle.of(pid).ifPresent(left::add);
        left.addAll(launcher.descendants().toList());
        left.add(launcher.toHandle());
        left.forEach(ProcessHandle::destroyForcibly);
        for (ProcessHandle p : left) {
            try {
                p.onExit().get(20, TimeUnit.SECONDS);
            } catch (Exception ex) {
                journal.note("still running after it was stopped: " + p.pid());
            }
        }
        socket.close();
        Path log = work.resolve("userdir/var/log/messages.log");
        if (Files.exists(log)) {
            Files.copy(log, out.resolve("messages.log"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
        delete(work, journal);
    }

    static void delete(Path folder, Journal journal) throws IOException {
        List<Path> all;
        try (Stream<Path> walk = Files.walk(folder)) {
            all = walk.sorted(Comparator.reverseOrder()).toList();
        }
        for (Path p : all) {
            File f = p.toFile();
            if (!f.delete() && Files.exists(p, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                f.setWritable(true);
                if (!f.delete()) {
                    journal.note("left behind: " + p);
                    return;
                }
            }
        }
    }
}
