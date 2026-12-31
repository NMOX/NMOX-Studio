package org.nmox.studio.testsupport;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.junit.jupiter.api.extension.AnnotatedElementContext;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.io.TempDirDeletionStrategy;

/**
 * What happens to a test's {@code @TempDir} when the test is over, in every
 * module (3.24.10, work order P1): the folder goes, and a test that left
 * something of it open fails with the name of the file.
 *
 * <p>Windows deletes no file that is open and no folder a process stands in;
 * macOS and Linux delete both without a word. So a test that did not wait for
 * what it had started failed now and then on Windows only, five times in
 * three weeks, and the {@code rack} module had been told to ignore it.
 *
 * <p><b>The wait.</b> What a test started may be ending at this moment: a
 * worker that closes a connection, a {@code git} that has its answer already,
 * a Windows process whose folder is held a little longer than the process
 * lives. The folder is asked again for at most {@link #PATIENCE}. A wait that
 * was needed is printed, with the file and the test, and is no failure. What
 * is still open at the end of it is a leak, and the test fails.
 *
 * <p><b>Who sees a leak.</b> Windows, by its refusal. Linux, because this
 * class asks {@code /proc} what this JVM has open beneath the folder and
 * which process stands in it. macOS has no such list to read, only
 * {@code lsof}, which takes a tenth of a second each time: it is asked when
 * the run says {@code -Dnmox.test.openfiles=true}, as {@code scripts/soak.sh}
 * does.
 *
 * <p>There is one copy of this file. The root pom compiles it into the tests
 * of every module and names it to JUnit; {@code NothingLeftOpenGateTest}
 * holds both.
 */
public final class NothingLeftOpen implements TempDirDeletionStrategy {

    /** How long a thing that is ending may take. A leak costs its test this long, and nothing else does. */
    static final Duration PATIENCE = Duration.ofSeconds(10);

    /** Set to look on macOS too. */
    static final String LOOK = "nmox.test.openfiles";

    /** What is open beneath a folder now, each as {@code file (who)}; empty where nobody can say. */
    interface Look {
        List<String> beneath(Path folder) throws IOException;
    }

    private final Look look;
    private final TempDirDeletionStrategy delete;
    private final Duration patience;

    /** JUnit makes one through this. */
    public NothingLeftOpen() {
        this(lookOfThisSystem(), Standard.INSTANCE, PATIENCE);
    }

    NothingLeftOpen(Look look, TempDirDeletionStrategy delete, Duration patience) {
        this.look = look;
        this.delete = delete;
        this.patience = patience;
    }

    @Override
    public DeletionResult delete(Path folder, AnnotatedElementContext element, ExtensionContext context)
            throws IOException {
        long start = System.nanoTime();
        Path real = folder.toRealPath();
        TreeSet<String> waitedFor = new TreeSet<>();

        List<String> open = look.beneath(real);
        while (!open.isEmpty() && !over(start)) {
            waitedFor.addAll(open);
            pause();
            open = look.beneath(real);
        }
        DeletionResult result = delete.delete(folder, element, context);
        while (!result.isSuccessful() && !over(start)) {
            waitedFor.addAll(refused(real, result));
            pause();
            if (Files.notExists(folder)) {
                result = DeletionResult.builder(folder).build();
            } else {
                result = delete.delete(folder, element, context);
            }
        }

        if (open.isEmpty() && result.isSuccessful()) {
            if (!waitedFor.isEmpty()) {
                System.out.println("[left open] for " + millis(start) + " ms after " + nameOf(context) + ": "
                        + String.join(", ", waitedFor));
            }
            return result;
        }
        TreeSet<String> left = new TreeSet<>(open);
        left.addAll(refused(real, result));
        IOException leak = new IOException(nameOf(context) + " left something open in its temporary folder. "
                + millis(start) + " ms after its end still open: " + String.join(", ", left) + "."
                + stillRunning() + " Let the test, or its fixture's close, wait for what it started.");
        result.failures().forEach(f -> leak.addSuppressed(f.cause()));
        throw leak;
    }

    private boolean over(long start) {
        return System.nanoTime() - start > patience.toNanos();
    }

    private static long millis(long start) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
    }

    private static void pause() throws IOException {
        try {
            Thread.sleep(50);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted while a temporary folder was being deleted", ex);
        }
    }

    private static String nameOf(ExtensionContext context) {
        String type = context.getTestClass().map(Class::getSimpleName).orElse("a test");
        return context.getTestMethod().map(m -> type + "." + m.getName()).orElse(type);
    }

    /** The paths the system would not delete, without the folders that are only not empty because of them. */
    private static List<String> refused(Path real, DeletionResult result) {
        List<Path> paths = result.failures().stream().map(DeletionFailure::path).toList();
        return result.failures().stream()
                .filter(f -> paths.stream().noneMatch(p -> !p.equals(f.path()) && p.startsWith(f.path())))
                .map(f -> within(real, f.path()) + " (" + f.cause().getClass().getSimpleName() + ")")
                .toList();
    }

    private static String within(Path folder, Path path) {
        // JUnit names the path as the test was given it, which may not be the real one (macOS, Windows 8.3)
        for (Path p = path; p != null; p = p.getParent()) {
            if (p.getFileName() != null && p.getFileName().equals(folder.getFileName())) {
                return p.equals(path) ? "the folder itself" : p.relativize(path).toString();
            }
        }
        return path.toString();
    }

    /**
     * The programs this JVM started that have not ended: on Windows, the
     * likely holder. Not {@code conhost.exe}: Windows gives one to every
     * program with a console, this JVM included, and it holds nothing.
     */
    private static String stillRunning() {
        String names = ProcessHandle.current().descendants()
                .map(p -> p.info().command().map(c -> Path.of(c).getFileName().toString()).orElse("?")
                        + " (pid " + p.pid() + ")")
                .filter(name -> !name.startsWith("conhost.exe "))
                .collect(Collectors.joining(", "));
        return names.isEmpty() ? " No process of this test JVM is running, so a thread of its own holds it."
                : " Processes of this test JVM that still run: " + names + ".";
    }

    static Look lookOfThisSystem() {
        if (Files.isDirectory(Path.of("/proc/self/fd"))) {
            return NothingLeftOpen::askProc;
        }
        if (Boolean.getBoolean(LOOK) && Files.isExecutable(LSOF)) {
            return NothingLeftOpen::askLsof;
        }
        return folder -> List.of();
    }

    /** Linux: what this JVM has open, and which process stands in the folder. */
    private static List<String> askProc(Path folder) throws IOException {
        TreeSet<String> open = new TreeSet<>();
        try (DirectoryStream<Path> fds = Files.newDirectoryStream(Path.of("/proc/self/fd"))) {
            for (Path fd : fds) {
                note(open, folder, target(fd), "this JVM");
            }
        }
        try (DirectoryStream<Path> processes = Files.newDirectoryStream(Path.of("/proc"), "[0-9]*")) {
            for (Path process : processes) {
                note(open, folder, target(process.resolve("cwd")), programOf(process) + ", stands there");
            }
        }
        return List.copyOf(open);
    }

    /** Where a link of {@code /proc} points, or nothing: it was closed, ended, or is not ours to read. */
    private static String target(Path link) {
        try {
            return Files.readSymbolicLink(link).toString();
        } catch (IOException | RuntimeException goneOrNotOurs) {
            return "";
        }
    }

    /** The program behind a folder of {@code /proc}, with its number. */
    private static String programOf(Path process) {
        String name;
        try {
            name = Files.readString(process.resolve("comm")).strip();
        } catch (IOException ended) {
            name = "a process";
        }
        return name + ", pid " + process.getFileName();
    }

    private static final Path LSOF = Path.of("/usr/sbin/lsof");

    /** macOS: the same question to {@code lsof}, about this JVM and what it started. */
    private static List<String> askLsof(Path folder) throws IOException {
        String pids = java.util.stream.Stream.concat(java.util.stream.Stream.of(ProcessHandle.current()),
                ProcessHandle.current().descendants()).map(p -> Long.toString(p.pid())).collect(Collectors.joining(","));
        Process lsof = new ProcessBuilder(LSOF.toString(), "-nPw", "-p", pids, "-Fpcfn")
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        String said = new String(lsof.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        lsof.onExit().join(); // or it is itself the program that still runs
        TreeSet<String> open = new TreeSet<>();
        String own = Long.toString(ProcessHandle.current().pid());
        String pid = own;
        String program = "";
        String kind = "";
        for (String line : said.split("\n")) {
            if (line.startsWith("p")) {
                pid = line.substring(1);
            } else if (line.startsWith("c")) {
                program = line.substring(1);
            } else if (line.startsWith("f")) {
                kind = line.substring(1);
            } else if (line.startsWith("n")) {
                note(open, folder, line.substring(1), pid.equals(own) ? "this JVM"
                        : program + ", pid " + pid + ("cwd".equals(kind) ? ", stands there" : ""));
            }
        }
        return new ArrayList<>(open);
    }

    private static void note(TreeSet<String> open, Path folder, String file, String who) {
        String beneath = folder + "/";
        if (file.equals(folder.toString())) {
            open.add("the folder itself (" + who + ")");
        } else if (file.startsWith(beneath)) {
            open.add(file.substring(beneath.length()) + " (" + who + ")");
        }
    }
}
