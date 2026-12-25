package org.nmox.studio.apiclient.api;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.nmox.studio.apiclient.model.ApiModel.Part;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.core.util.PersonalState;
import org.openide.util.NbBundle.Messages;

/**
 * The files a request's form names: where they are on this machine, and
 * which sites each has been sent to.
 *
 * <p>The path is in a file meant to be shared. A teammate's commit, or an
 * import, can name {@code ~/.ssh/id_ed25519} or the project's own
 * {@code .env} in a row called {@code photo}, and the request says where it
 * goes. So a file is like a secret variable here ({@link SecretLedger}):
 * the first send of a file to an origin asks, with the file's real path on
 * the question, and a yes is remembered for that file and that origin on
 * this machine only.
 *
 * <p>The REAL path, with every link followed, is what is asked about, what
 * is remembered and what is read.
 *
 * <p>Disk work: off the EDT.
 */
@Messages({
    "# {0} - the form row's name",
    "FormFiles_none=Not sent — the form row \"{0}\" has no file. Choose one on the Body tab.",
    "# {0} - the form row's name",
    "# {1} - the path",
    "FormFiles_missing=Not sent — the file for \"{0}\" is not on this machine: {1}",
    "# {0} - the form row's name",
    "# {1} - the path",
    "FormFiles_notAFile=Not sent — what \"{0}\" names is not a file that can be read: {1}",
    "# {0} - where the request goes, scheme, host and port",
    "# {1} - how many files",
    "FormFiles_title={1,choice,0#Send Files to {0}?|1#Send a File to {0}?|1<Send Files to {0}?}",
    "# {0} - where the request goes, scheme, host and port",
    "# {1} - how many files",
    "FormFiles_question={1,choice,0#This request sends files|1#This request sends a file|1<This request sends {1,number,0} files} from this computer to {0}. It has not been agreed to here before.",
    "# {0} - the size",
    "FormFiles_size={0,number,0} KB",
    "FormFiles_check=A request can arrive in an import or in a teammate’s commit, and it names both the file and the address. Send only if you know both.",
    "# {0} - where the request goes, scheme, host and port",
    "FormFiles_remembered=If you send, the same file may go to {0} again without another question.",
    "# {0} - the files' names",
    "# {1} - where the request goes, scheme, host and port",
    "FormFiles_declined=Not sent — you chose not to send {0} to {1}.",
    "# {0} - the files' names",
    "# {1} - where the request goes, scheme, host and port",
    "FormFiles_nobody=Not sent — this request sends {0} to {1}, which has not been agreed to on this computer, and there is nobody to ask. Send it once from the API Studio window.",
    "FormFiles_noOrigin=Not sent — this request sends a file, and its URL names no host once the variables are filled in."
})
public final class FormFiles {

    static final String STUDIO = "api-files";
    /** Files and origins remembered per workspace; the oldest go first and are asked about again. */
    static final int MAX = 1_000;

    private static final Object LOCK = new Object();
    /** What a failed write would have recorded: a yes holds while the IDE is open. */
    private static final Set<String> SESSION = new HashSet<>();

    private FormFiles() {
    }

    /** One file of a form: the row, and the file it really is. */
    public record One(Part part, Path real, long bytes) {
    }

    /** What the form's rows came to: the files, or why nothing is sent. */
    public record Found(List<One> files, String refusal) {
    }

    /** Looks each file up. A relative path starts at the workspace's folder, {@code ~/} at the home folder. */
    public static Found find(Request request, File dir) {
        List<One> out = new ArrayList<>();
        for (Part part : FormBody.files(request, request.method)) {
            String typed = part.value == null ? "" : part.value.trim();
            if (typed.isEmpty()) {
                return new Found(List.of(), Bundle.FormFiles_none(part.name));
            }
            try {
                Path real = path(typed, dir).toRealPath();
                if (!Files.isRegularFile(real) || !Files.isReadable(real)) {
                    return new Found(List.of(), Bundle.FormFiles_notAFile(part.name, typed));
                }
                out.add(new One(part, real, Files.size(real)));
            } catch (IOException | InvalidPathException absent) {
                return new Found(List.of(), Bundle.FormFiles_missing(part.name, typed));
            }
        }
        return new Found(out, null);
    }

    /** The path as typed, made absolute; nothing is looked up. */
    static Path path(String typed, File dir) {
        String home = System.getProperty("user.home");
        if (typed.startsWith("~/") || typed.startsWith("~\\")) {
            return Path.of(home, typed.substring(2));
        }
        Path p = Path.of(typed);
        return p.isAbsolute() ? p : (dir == null ? Path.of(home) : dir.toPath()).resolve(p);
    }

    /** The request with every file of its form named in full, for a command that may run in any folder. */
    public static Request absolute(Request request, File dir) {
        Request copy = Request.snapshot(request);
        for (Part p : copy.form) {
            if (p.file && p.value != null && !p.value.isBlank()) {
                try {
                    p.value = path(p.value.trim(), dir).normalize().toString();
                } catch (InvalidPathException asTyped) {
                    continue;
                }
            }
        }
        return copy;
    }

    /**
     * How a chosen file is written in the request: from the workspace's
     * folder when it is inside it, else from the home folder, because the
     * request is shared and a home folder's path holds a person's name.
     */
    public static String written(File chosen, File dir) {
        Path p = chosen.toPath().toAbsolutePath().normalize();
        String inside = dir == null ? null : below(dir.toPath(), p);
        if (inside != null) {
            return inside;
        }
        String home = below(Path.of(System.getProperty("user.home")), p);
        return home == null ? p.toString() : "~/" + home;
    }

    private static String below(Path folder, Path p) {
        Path root = folder.toAbsolutePath().normalize();
        return p.startsWith(root) && !p.equals(root)
                ? root.relativize(p).toString().replace(File.separatorChar, '/') : null;
    }

    /** Those of {@code files} that have not been sent to {@code origin} with the person's yes. */
    public static List<One> unasked(File dir, List<One> files, String origin) {
        if (files.isEmpty()) {
            return files;
        }
        synchronized (LOCK) {
            Set<String> known = load(dir).keySet();
            return files.stream().filter(f -> !known.contains(key(f, origin))
                    && !SESSION.contains(session(dir, key(f, origin)))).toList();
        }
    }

    /** The person said yes to these files going to {@code origin}. */
    public static void allow(File dir, List<One> files, String origin) {
        synchronized (LOCK) {
            Map<String, List<String>> known = load(dir);
            for (One f : files) {
                SESSION.add(session(dir, key(f, origin)));
                known.remove(key(f, origin));
                known.put(key(f, origin), List.of(f.real().toString(), origin));
            }
            List<List<String>> newest = new ArrayList<>(known.values());
            newest = newest.subList(Math.max(0, newest.size() - MAX), newest.size());
            JSONArray sent = new JSONArray();
            newest.forEach(pair -> sent.put(new JSONArray(pair)));
            try {
                PersonalState.write(dir, STUDIO, new JSONObject().put("version", 1).put("sent", sent).toString(1));
            } catch (IOException notWritten) {
                java.util.logging.Logger.getLogger(FormFiles.class.getName()).log(java.util.logging.Level.INFO,
                        "Where files were sent is remembered only until the IDE closes: {0}", notWritten.getMessage());
            }
        }
    }

    /** What would be sent, and where: what the person is asked about. */
    public record Ask(String origin, List<One> files) {
    }

    /**
     * The question, in words: each row, the file it really is, its size. A
     * name or a path that could turn the line round or break it is spelled
     * out: the row's name is a teammate's text and so may the file's be.
     */
    public static String question(Ask ask) {
        StringBuilder list = new StringBuilder();
        for (One f : ask.files()) {
            list.append("\n\u2066").append(visible(ResponseDisclosure.cap(f.part().name, 100))).append(": ")
                    .append(visible(f.real().toString())).append("\u2069  (")
                    .append(Bundle.FormFiles_size((f.bytes() + 1023) / 1024)).append(')');
        }
        return Bundle.FormFiles_question(ask.origin(), ask.files().size()) + '\n' + list + "\n\n" + Bundle.FormFiles_check()
                + "\n\n" + Bundle.FormFiles_remembered(ask.origin());
    }

    public static String title(Ask ask) {
        return Bundle.FormFiles_title(ask.origin(), ask.files().size());
    }

    public static String declined(Ask ask) {
        return Bundle.FormFiles_declined(names(ask), ask.origin());
    }

    public static String nobody(Ask ask) {
        return Bundle.FormFiles_nobody(names(ask), ask.origin());
    }

    public static String noOrigin() {
        return Bundle.FormFiles_noOrigin();
    }

    private static String names(Ask ask) {
        String names = String.join(", ", ask.files().stream()
                .map(f -> visible(String.valueOf(f.real().getFileName()))).toList());
        return ResponseDisclosure.cap(names, 200);
    }

    private static String visible(String text) {
        StringBuilder sb = new StringBuilder();
        text.codePoints().forEach(c -> {
            boolean turns = c == 0x061C || c == 0x200E || c == 0x200F || c >= 0x202A && c <= 0x202E
                    || c >= 0x2066 && c <= 0x2069 || c == 0x2028 || c == 0x2029;
            if (turns || Character.isISOControl(c)) {
                sb.append(String.format("\\u%04X", c));
            } else {
                sb.appendCodePoint(c);
            }
        });
        return sb.toString();
    }

    /** From here on each row is sent from its real file. The rows are one send's own copies. */
    public static void attach(List<One> files) {
        files.forEach(f -> f.part().onDisk = f.real());
    }

    static void forgetSession() {
        synchronized (LOCK) {
            SESSION.clear();
        }
    }

    private static String key(One file, String origin) {
        return origin + '\n' + file.real();
    }

    private static String session(File dir, String key) {
        return dir + "\n" + key;
    }

    /** A document that cannot be read remembers nothing, so everything is asked about again. */
    private static Map<String, List<String>> load(File dir) {
        Map<String, List<String>> out = new LinkedHashMap<>();
        String doc = PersonalState.read(dir, STUDIO);
        if (doc == null || doc.isBlank()) {
            return out;
        }
        try {
            JSONArray sent = new JSONObject(doc).optJSONArray("sent");
            for (int i = 0; sent != null && i < sent.length(); i++) {
                if (sent.opt(i) instanceof JSONArray pair && pair.length() == 2
                        && pair.opt(0) instanceof String path && pair.opt(1) instanceof String origin) {
                    out.put(origin + '\n' + path, List.of(path, origin));
                }
            }
        } catch (JSONException unreadable) {
            out.clear();
        }
        return out;
    }
}
