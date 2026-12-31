package org.nmox.studio.testsupport;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * A program at a path a test chose, on every system (3.24.16, ledger 163):
 * for the places where the product, or a script, starts a file by its own
 * path and a {@code java -cp} command line would not do.
 *
 * <p>macOS and Linux start any script that is executable. Windows starts an
 * {@code .exe} there and nothing else, so on Windows this is one: compiled
 * once a test run from the few lines below by the C# compiler that is part
 * of Windows ({@code .NET Framework 4}), and copied to each place. What a
 * copy does is in the file {@code <its own name>.does} beside it.
 */
public final class StandIn {

    /** In a file's name or a text: the number of the process. */
    public static final String PID = "{pid}";

    private static final boolean WINDOWS = File.separatorChar == '\\';

    private final Path at;
    private final List<String[]> does = new ArrayList<>();

    private StandIn(Path at) {
        this.at = at;
    }

    /** @param at where it lies; on Windows {@code .exe} is added to a name without it */
    public static StandIn at(Path at) {
        return new StandIn(WINDOWS && !at.toString().endsWith(".exe") ? at.resolveSibling(at.getFileName() + ".exe") : at);
    }

    /** Where it will lie. */
    public Path path() {
        return at;
    }

    /** It writes {@code text} into {@code file}, whole or not at all. Both may hold {@link #PID}. */
    public StandIn writes(Path file, String text) {
        does.add(new String[] {"text", file.toString(), text});
        return this;
    }

    /** It writes what the environment says of {@code variable} into {@code file}; {@code unset} where it says nothing. */
    public StandIn writesVariable(Path file, String variable) {
        does.add(new String[] {"variable", file.toString(), variable});
        return this;
    }

    /** It reads its input to the end, as a server does, and keeps it in {@code file}; null: nowhere. */
    public StandIn reads(Path file) {
        does.add(new String[] {"read", file == null ? "" : file.toString(), ""});
        return this;
    }

    /** Puts it there and says where that is. */
    public Path make() throws IOException {
        Files.createDirectories(at.getParent());
        if (WINDOWS) {
            Files.write(at.resolveSibling(at.getFileName() + ".does"),
                    does.stream().map(d -> String.join("\t", d)).toList(), StandardCharsets.UTF_8);
            Files.copy(Compiled.EXE, at);
        } else {
            Files.writeString(at, "#!/bin/sh\n" + does.stream().map(StandIn::line).collect(Collectors.joining()));
            if (!at.toFile().setExecutable(true)) {
                throw new IOException("cannot be made a program: " + at);
            }
        }
        return at;
    }

    /** What a shell does for one step; the programs by their whole path, for the product may hand on a PATH of its own. */
    private static String line(String[] step) {
        String file = quoted(step[1]);
        String print = switch (step[0]) {
            case "text" -> "printf '%s' " + quoted(step[2]);
            case "variable" -> "printf '%s' \"${" + step[2] + "-unset}\"";
            default -> null;
        };
        return print == null ? "/bin/cat > " + (step[1].isEmpty() ? "/dev/null" : file) + "\n"
                : print + " > " + file + ".part && /bin/mv " + file + ".part " + file + "\n";
    }

    private static String quoted(String text) {
        return "'" + text.replace("'", "'\\''").replace(PID, "'$$'") + "'";
    }

    /** The one that is copied, made when the first is asked for. */
    private static final class Compiled {

        static final Path EXE = compile();

        private static final String SOURCE = """
                using System; using System.Diagnostics; using System.IO; using System.Text;
                static class StandIn {
                  static int Main() {
                    string own = Process.GetCurrentProcess().MainModule.FileName;
                    string pid = Process.GetCurrentProcess().Id.ToString();
                    foreach (string line in File.ReadAllLines(own + ".does", new UTF8Encoding(false))) {
                      string[] step = line.Split('\\t');
                      string file = step[1].Replace("{pid}", pid);
                      if (step[0] == "read") {
                        using (Stream input = Console.OpenStandardInput())
                        using (Stream kept = file == "" ? Stream.Null : new FileStream(file, FileMode.Create, FileAccess.Write, FileShare.ReadWrite)) {
                          input.CopyTo(kept);
                        }
                        continue;
                      }
                      string text = step[0] == "text" ? step[2].Replace("{pid}", pid)
                          : Environment.GetEnvironmentVariable(step[2]) ?? "unset";
                      File.WriteAllText(file + ".part", text, new UTF8Encoding(false));
                      File.Delete(file);
                      File.Move(file + ".part", file);
                    }
                    return 0;
                  }
                }
                """;

        private static Path compile() {
            try {
                Path folder = Files.createTempDirectory("nmox-stand-in");
                Path source = Files.writeString(folder.resolve("StandIn.cs"), SOURCE);
                Path exe = folder.resolve("StandIn.exe");
                Path compiler = Path.of(System.getenv("SystemRoot"), "Microsoft.NET", "Framework64", "v4.0.30319", "csc.exe");
                Process csc = new ProcessBuilder(compiler.toString(), "/nologo", "/target:exe", "/out:" + exe, source.toString())
                        .redirectErrorStream(true).start();
                String said = new String(csc.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
                if (csc.waitFor() != 0) {
                    throw new IOException(compiler + " would not compile the stand-in: " + said);
                }
                for (Path made : List.of(folder, source, exe)) {
                    made.toFile().deleteOnExit(); // the last one named goes first
                }
                return exe;
            } catch (IOException ex) {
                throw new UncheckedIOException(ex);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(ex);
            }
        }
    }
}
