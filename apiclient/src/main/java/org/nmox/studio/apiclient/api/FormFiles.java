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
    "# {0} - the form row''s name",
    "FormFiles_none=Not sent: the form row \"{0}\" has no file. Choose one on the Body tab.",
    "# {0} - the form row''s name",
    "# {1} - the path",
    "FormFiles_missing=Not sent: the file for \"{0}\" is not on this machine: {1}",
    "# {0} - the form row''s name",
    "# {1} - the path",
    "FormFiles_notAFile=Not sent: what \"{0}\" names is not a file that can be read: {1}"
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

    /** How a chosen file is written in the request: from the workspace's folder when it is inside it. */
    public static String written(File chosen, File dir) {
        Path p = chosen.toPath().toAbsolutePath().normalize();
        if (dir != null) {
            Path root = dir.toPath().toAbsolutePath().normalize();
            if (p.startsWith(root) && !p.equals(root)) {
                return root.relativize(p).toString().replace(File.separatorChar, '/');
            }
        }
        return p.toString();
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
