import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** How arguments reach node through an npm-shaped .cmd: as given, and quoted first. */
public class BatchArgs {
    public static void main(String[] a) throws Exception {
        for (String folder : List.of("plain", "with space", "R&D (x)")) {
            Path dir = Files.createDirectories(Files.createTempDirectory("ba").resolve(folder));
            Files.writeString(dir.resolve("show.js"), "console.log(JSON.stringify(process.argv.slice(2)))\n");
            // the shape npm's cmd-shim writes
            Files.writeString(dir.resolve("show.cmd"), "@ECHO off\r\nGOTO start\r\n:find_dp0\r\nSET dp0=%~dp0\r\nEXIT /b\r\n:start\r\nSETLOCAL\r\nCALL :find_dp0\r\n\r\n"
                + "IF EXIST \"%dp0%\\node.exe\" (\r\n  SET \"_prog=%dp0%\\node.exe\"\r\n) ELSE (\r\n  SET \"_prog=node\"\r\n  SET PATHEXT=%PATHEXT:;.JS;=;%\r\n)\r\n\r\n"
                + "endLocal & goto #_undefined_# 2>NUL || title %COMSPEC% & \"%_prog%\"  \"%dp0%\\show.js\" %*\r\n");
            Path canary = dir.resolve("canary");
            for (String arg : List.of("plain", "a b", "", "a&echo x>" + "canary", "a b&echo x>canary", "^name$", "^a b$", "x|y", "(a|b)",
                    "a\"b", "a \"b\" c", "a\"&echo x>canary", "a \"&echo x>canary", "100%", "%OS%", "a %OS% b", "%%OS%%", "!OS!", "C:\\dir\\", "C:\\a dir\\", "a,b;c=d", "it's (ok) + *.js", "caf\u00e9 \u05d0", "\"q\"", "--filter=^adds \\(two\\)$")) {
                run(dir, canary, "raw   ", arg, arg);
                run(dir, canary, "quoted", arg, quote(arg));
            }
        }
    }
    static String quote(String arg) {
        StringBuilder out = new StringBuilder("\"");
        int slashes = 0;
        for (char c : arg.toCharArray()) {
            if (c == '\\') { slashes++; out.append(c); continue; }
            if (c == '"') { out.append("\\".repeat(slashes)).append("\"\""); }
            else if (c == '%') { out.append("%%cd:~,%"); }
            else out.append(c);
            slashes = 0;
        }
        return out.append("\\".repeat(slashes)).append('"').toString();
    }
    static void run(Path dir, Path canary, String how, String want, String arg) {
        String got; String verdict;
        try {
            Files.deleteIfExists(canary);
            ProcessBuilder pb = new ProcessBuilder(dir.resolve("show.cmd").toString(), arg, "last");
            pb.directory(dir.toFile()).redirectErrorStream(true).redirectInput(new File("NUL"));
            Process p = pb.start();
            got = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
            p.waitFor();
            String json = "[\"" + want.replace("\\", "\\\\").replace("\"", "\\\"") + "\",\"last\"]";
            verdict = Files.exists(canary) ? "RAN-A-COMMAND" : got.equals(json) ? "ok" : "WRONG";
        } catch (Exception e) { got = e.toString(); verdict = "THREW"; }
        System.out.println("MEASURED " + how + " " + verdict + " in[" + dir.getFileName() + "] want=" + want + " got=" + got.replace("\r\n", " / "));
    }
}
