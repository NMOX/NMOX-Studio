import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Edges: a program path with cmd syntax and no space, line breaks, a UNC folder, the old shim's block. */
public class BatchArgs {
    public static void main(String[] a) throws Exception {
        for (String folder : List.of("R&D", "a^b", "50%", "%OS%", "x(1)", "R&D x")) {
            Path dir = Files.createDirectories(Files.createTempDirectory("ba").resolve(folder));
            Files.writeString(dir.resolve("echo.cmd"), "@echo off\r\necho GOT %*\r\n");
            String p = dir.resolve("echo.cmd").toString();
            run("program raw   ", folder, dir, p, "x");
            run("program quoted", folder, dir, "\"" + p + "\"", "x");
            run("program+arg quoted", folder, dir, "\"" + p + "\"", "\"y|z\"");
        }
        Path dir = Files.createTempDirectory("bb");
        Files.writeString(dir.resolve("show.js"), "console.log(JSON.stringify(process.argv.slice(2)))\n");
        Files.writeString(dir.resolve("old.cmd"), "@IF EXIST \"%~dp0\\node.exe\" (\r\n  \"%~dp0\\node.exe\"  \"%~dp0\\show.js\" %*\r\n) ELSE (\r\n  @SETLOCAL\r\n  @SET PATHEXT=%PATHEXT:;.JS;=;%\r\n  node  \"%~dp0\\show.js\" %*\r\n)\r\n");
        String old = dir.resolve("old.cmd").toString();
        for (String s : List.of("(two)", "\"(two)\"", "a)b", "\"a)b\"", "a\nb", "\"a\nb\"", "\"a\n&echo RAN&b\"", "a\n&echo RAN&b", "\"a\r\necho RAN\"")) {
            run("old shim", s.replace("\n", "\\n").replace("\r", "\\r"), dir, old, s, "last");
        }
        String unc = "\\\\localhost\\" + dir.toString().replace(":", "$");
        Files.writeString(dir.resolve("where.cmd"), "@echo off\r\necho CWD %CD%\r\n");
        run("unc folder", unc, Path.of(unc), dir.resolve("where.cmd").toString());
        run("unc folder, exe", unc, Path.of(unc), "node", "-p", "process.cwd()");
    }
    static void run(String how, String what, Path dir, String... argv) {
        String got;
        try {
            ProcessBuilder pb = new ProcessBuilder(argv);
            pb.directory(dir.toFile()).redirectErrorStream(true).redirectInput(new File("NUL"));
            Process p = pb.start();
            got = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip() + " exit=" + p.waitFor();
        } catch (Exception e) { got = e.toString(); }
        System.out.println("MEASURED " + how + " [" + what + "] " + got.replace("\r\n", " / ").replace("\n", " / "));
    }
}
