package org.nmox.studio.apiclient.api;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.NoSuchFileException;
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
 * The files a request names, in its form or as its whole body: where they
 * are on this machine, and which sites each has been sent to.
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
    "FormFiles_noneWhole=Not sent — the body is a file, and none is chosen. Choose one on the Body tab.",
    "# {0} - the method",
    "FormFiles_noBody=Not sent — the body is a file, and a request with {0} goes out without one. Choose POST, PUT or PATCH, or Text on the Body tab.",
    "# {0} - the form row's name, or the request's when the file is its whole body",
    "# {1} - the path",
    "FormFiles_missing=Not sent — the file for \"{0}\" is not on this machine: {1}",
    "# {0} - the form row's name",
    "# {1} - the path",
    "FormFiles_notAFile=Not sent — what \"{0}\" names is not a file that can be read: {1}",
    "# {0} - the path",
    "FormFiles_noName=Not sent — a file in the form has no name for the server: {0}. Give its row one on the Body tab.",
    "# {0} - the form row's name",
    "# {1} - the path",
    "FormFiles_share=Not sent — the file for \"{0}\" is on another computer: {1}. Copy it to this one first.",
    "# {0} - the form row's name",
    "# {1} - the path",
    "FormFiles_changed=Not sent — the path for \"{0}\" leads to another file than a moment ago: {1}. Press Send again.",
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

    /** One file: the row, what the person knows it by, and the file it really is. */
    public record One(Part part, String name, Path real, long bytes) {
    }

    /** What the rows came to: the files, or why nothing is sent. */
    public record Found(List<One> files, String refusal) {
    }

    /** Looks each file up. A relative path starts at the workspace's folder, {@code ~/} at the home folder. */
    public static Found find(Request request, File dir) {
        List<One> out = new ArrayList<>();
        boolean whole = request.sendsBodyFile();
        if (whole && !ApiClient.sendsBody(request.method) && request.bodyFile.value != null && !request.bodyFile.value.isBlank()) {
            return new Found(out, Bundle.FormFiles_noBody(said(request.method))); // sent without it, the answer would read as the file's
        }
        List<Part> rows = !ApiClient.sendsBody(request.method) ? List.of()
                : whole ? List.of(request.bodyFile) : request.sendsForm ? request.form : List.of();
        for (Part part : rows) {
            if (part == null || !part.enabled || !part.file) {
                continue;
            }
            String typed = part.value == null ? "" : part.value;
            String known = whole ? request.name : part.name; // a body has no row, so it goes by the request's name
            boolean named = whole || known != null && !known.isBlank();
            String name = said(known);
            String refusal = null;
            if (typed.isBlank()) {
                refusal = whole ? Bundle.FormFiles_noneWhole() : named ? Bundle.FormFiles_none(name) : null;
            } else if (!named) {
                refusal = Bundle.FormFiles_noName(said(typed)); // the row would be left out, and nobody told
            } else {
                try {
                    Path p = path(typed, dir);
                    if (elsewhere(p, dir)) {
                        refusal = Bundle.FormFiles_share(name, said(typed));
                    } else {
                        Path real = p.toRealPath();
                        if (Files.isRegularFile(real) && Files.isReadable(real)) {
                            out.add(new One(part, known, real, Files.size(real)));
                        } else {
                            refusal = Bundle.FormFiles_notAFile(name, said(typed));
                        }
                    }
                } catch (NoSuchFileException | InvalidPathException absent) {
                    refusal = Bundle.FormFiles_missing(name, said(typed));
                } catch (IOException shut) {
                    refusal = Bundle.FormFiles_notAFile(name, said(typed));
                }
            }
            if (refusal != null) {
                return new Found(List.of(), refusal);
            }
        }
        return new Found(out, null);
    }

    /**
     * True for a path on another computer ({@code \\\\host\\share}, on
     * Windows) that neither the workspace nor the home folder is on. Looking
     * such a path up signs in to that host with the person's own account,
     * and the path is a teammate's text: so it is refused before the look.
     */
    private static boolean elsewhere(Path p, File dir) {
        return onAnotherHost(root(p), root(dir == null ? null : dir.toPath().toAbsolutePath()),
                root(Path.of(System.getProperty("user.home"))));
    }

    static boolean onAnotherHost(String root, String... ours) {
        return root.startsWith("\\\\") && java.util.Arrays.stream(ours).noneMatch(root::equalsIgnoreCase);
    }

    private static String root(Path p) {
        return p == null || p.getRoot() == null ? "" : p.getRoot().toString();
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

    /** The request with every file it sends named in full, for a command that may run in any folder. */
    public static Request absolute(Request request, File dir) {
        Request copy = Request.snapshot(request);
        List<Part> rows = new ArrayList<>(copy.form);
        rows.add(copy.bodyFile);
        for (Part p : rows) {
            if (p.file && p.value != null && !p.value.isBlank()) {
                try {
                    p.value = path(p.value, dir).normalize().toString();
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
            return inside.startsWith("~") ? "./" + inside : inside; // a folder of that name, not the home folder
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
            Path project = project(dir);
            return files.stream().filter(f -> !known.contains(key(f, origin))
                    && !SESSION.contains(session(dir, key(f, origin))))
                    .sorted(java.util.Comparator.comparing(f -> project != null && f.real().startsWith(project)))
                    .toList(); // those from outside the project first: a long list scrolls
        }
    }

    private static Path project(File dir) {
        try {
            return dir == null ? null : dir.toPath().toRealPath();
        } catch (IOException gone) {
            return null;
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
            list.append("\n\u2066\"").append(visible(ResponseDisclosure.cap(f.name() == null ? "" : f.name(), 100)).replace("\"", "\\\""))
                    .append("\": ")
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

    /** A teammate's text inside a sentence of ours. */
    static String said(String text) {
        return visible(ResponseDisclosure.cap(text == null ? "" : text, 200));
    }

    /** Whatever turns the line round, breaks it or takes room without showing is spelled out; an ordinary space is not. */
    private static String visible(String text) {
        StringBuilder sb = new StringBuilder();
        text.codePoints().forEach(c -> {
            int kind = Character.getType(c);
            boolean unseen = kind == Character.FORMAT || kind == Character.CONTROL || kind == Character.UNASSIGNED
                    || kind == Character.LINE_SEPARATOR || kind == Character.PARAGRAPH_SEPARATOR
                    || kind == Character.SPACE_SEPARATOR && c != ' '
                    || c == 0x2800 || c == 0x3164 || c == 0xFFA0 || c == 0x115F || c == 0x1160;
            if (unseen) {
                sb.append(String.format("\\u%04X", c));
            } else {
                sb.appendCodePoint(c);
            }
        });
        return sb.toString();
    }

    /**
     * Looks once more, and from here on each row is sent from its real file;
     * or why not. The question may have been up for minutes, and a checkout
     * can put a link where the file was: what goes is what {@code agreed}
     * names, or nothing. The rows are one send's own copies.
     */
    public static String attach(Request request, File dir, List<One> agreed) {
        Found now = find(request, dir);
        if (now.refusal() != null) {
            return now.refusal();
        }
        for (int i = 0; i < agreed.size(); i++) {
            One was = agreed.get(i);
            if (now.files().size() != agreed.size() || !now.files().get(i).real().equals(was.real())) {
                return Bundle.FormFiles_changed(said(was.name()), said(was.part().value));
            }
        }
        now.files().forEach(f -> {
            f.part().onDisk = f.real();
            f.part().bytes = f.bytes();
        });
        return null;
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
