package org.nmox.studio.apiclient.api;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.net.URLConnection;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.nmox.studio.apiclient.model.ApiModel.Part;
import org.nmox.studio.apiclient.model.ApiModel.Request;

/**
 * A request's body when it is not a text: its form as
 * {@code multipart/form-data} (RFC 7578), the encoding a browser uses for a
 * form with a file in it, or one file and nothing round it. Files are streamed from the
 * disk, never held in memory.
 *
 * <p>A file is written from {@link Part#onDisk} and from nothing else.
 * {@link FormFiles} sets it for one send, once the person has agreed to
 * where the file goes; a part that has none fails the send. The path in the
 * request is text that anybody who shares the workspace can write.
 */
@org.openide.util.NbBundle.Messages({
    "# {0} - the file's name",
    "FormBody_changed=Not sent whole — {0} changed while it was being sent. Press Send again."
})
public final class FormBody {

    private FormBody() {
    }

    /** True for a row that goes on the wire. */
    public static boolean sent(Part part) {
        return part != null && part.enabled && part.name != null && !part.name.isBlank();
    }

    /** True when this request's body is its form, and the form has a row to send. */
    public static boolean used(Request request) {
        return request.sendsForm && request.form.stream().anyMatch(FormBody::sent);
    }

    /** The files this request would send with {@code method}: its form's, or the one that is its body. */
    static List<Part> files(Request request, String method) {
        List<Part> out = new ArrayList<>();
        if (request.sendsBodyFile() && ApiClient.sendsBody(method)) {
            out.add(request.bodyFile);
        } else if (used(request) && ApiClient.sendsBody(method)) {
            for (Part part : request.form) {
                if (sent(part) && part.file) {
                    out.add(part);
                }
            }
        }
        return out;
    }

    /** The request's body becomes this form. A Content-Type row for it goes: it named a boundary that is made anew at each send. */
    static void use(Request request, List<Part> form) {
        if (form.isEmpty()) {
            return; // an export of a form nobody filled in is a request without a body
        }
        request.form.clear();
        request.form.addAll(form);
        request.sendsForm = true;
        request.sendsFile = false;
        request.body = "";
        request.headers.removeIf(h -> h.name != null && h.name.trim().equalsIgnoreCase("Content-Type")
                && isForm(h.value));
    }

    /** The request's body becomes the file at {@code path}. */
    static void useFile(Request request, String path) {
        request.bodyFile = new Part("", path, true);
        request.sendsFile = true;
        request.sendsForm = false;
        request.body = "";
    }

    /** The body file's bytes and nothing round them. */
    static HttpRequest.BodyPublisher whole(Request request) throws FileNotFoundException {
        if (request.bodyFile.onDisk == null) {
            throw new FileNotFoundException(request.bodyFile.value);
        }
        return file(request.bodyFile.onDisk, request.bodyFile.bytes);
    }

    /** The path a {@code .http} body names when it is {@code < path} and nothing else, or null. */
    static String reference(String body) {
        Matcher ref = REFERENCE.matcher(body);
        return ref.matches() && !ref.group(1).startsWith("{%") // a script, in JetBrains' dialect
                ? ref.group(1).stripTrailing() : null;
    }

    static boolean isForm(String contentType) {
        return contentType != null
                && contentType.trim().toLowerCase(java.util.Locale.ROOT).startsWith("multipart/form-data");
    }

    private static final Pattern BOUNDARY = Pattern.compile("(?i)boundary=(?:\"([^\"]+)\"|([^;\\s]+))");
    private static final Pattern NAME = Pattern.compile("(?i)[;\\s]name=\"([^\"]*)\"");
    private static final Pattern FILE_NAME = Pattern.compile("(?i)[;\\s]filename=\"([^\"]*)\"");
    /** The {@code .http} dialect's "the content of this file": {@code < ./photo.jpg}. */
    private static final Pattern REFERENCE = Pattern.compile("<[ \\t]+(\\S.*)");

    /** Headers of a part that change nothing about what is sent. */
    private static final Pattern SAYS_NOTHING =
            Pattern.compile("(?i)\\s*(content-length:.*|content-transfer-encoding:\\s*(binary|7bit|8bit)\\s*)");

    /**
     * The rows of a form written out as text, or null when it cannot be read
     * as one without losing something.
     *
     * @param references true for a {@code .http} file, where a part's content
     *        may be {@code < path}. A file part with its content written out
     *        has no row here that would hold it, so there it is unreadable;
     *        elsewhere it is a file row with the name and no more.
     */
    static List<Part> read(String body, String contentType, boolean references) {
        Matcher b = BOUNDARY.matcher(contentType == null ? "" : contentType);
        if (!isForm(contentType) || !b.find()) {
            return null;
        }
        String line = "--" + (b.group(1) != null ? b.group(1) : b.group(2));
        List<Part> out = new ArrayList<>();
        List<String> part = null;
        for (String raw : (body + "\n" + line + "--").split("\n", -1)) {
            String text = raw.endsWith("\r") ? raw.substring(0, raw.length() - 1) : raw;
            boolean last = text.equals(line + "--");
            if (!last && !text.equals(line)) {
                if (part != null) {
                    part.add(text);
                }
                continue;
            }
            if (part != null) {
                Part read = readPart(part, references);
                if (read == null) {
                    return null;
                }
                out.add(read);
            }
            if (last) {
                break;
            }
            part = new ArrayList<>();
        }
        return out.isEmpty() ? null : out;
    }

    private static Part readPart(List<String> lines, boolean references) {
        Part part = new Part();
        String fileName = null;
        int i = 0;
        boolean named = false;
        for (; i < lines.size() && !lines.get(i).isBlank(); i++) {
            String header = lines.get(i);
            int colon = header.indexOf(':');
            String name = colon < 0 ? "" : header.substring(0, colon).trim().toLowerCase(java.util.Locale.ROOT);
            if (name.equals("content-disposition")) {
                Matcher m = NAME.matcher(header);
                named = m.find();
                part.name = named ? unquoted(m.group(1)) : "";
                m = FILE_NAME.matcher(header);
                fileName = m.find() ? unquoted(m.group(1)) : null;
                if (header.toLowerCase(java.util.Locale.ROOT).contains("filename*")) {
                    return null; // a second name for the file, in an encoding a row does not hold
                }
            } else if (name.equals("content-type")) {
                part.type = header.substring(colon + 1).trim();
            } else if (!SAYS_NOTHING.matcher(header).matches()) {
                return null; // base64, a header of the server's own: a row has no place for it
            }
        }
        if (!named || part.name.isBlank()) {
            return null;
        }
        String content = i >= lines.size() ? "" : String.join("\n", lines.subList(i + 1, lines.size()));
        Matcher ref = REFERENCE.matcher(content.strip());
        if (references && content.strip().startsWith("<@")) {
            return null; // a file with variables filled in: here a file goes out as it is
        }
        if (references && ref.matches()) {
            if (fileName == null || !fileName.equals(fileName(ref.group(1)))) {
                return null; // sent under another name, or as a text: a row sends a file under its own
            }
            part.file = true;
            part.value = ref.group(1);
        } else if (fileName != null) {
            if (references) {
                return null;
            }
            part.file = true;
            part.value = fileName;
        } else {
            part.value = content;
        }
        return part;
    }

    /**
     * The form in the {@code .http} dialect, its Content-Type line first; null
     * when the dialect cannot hold it (a line that ends a request there, a
     * text that reads as a file). It is read back to know.
     */
    static String written(Request request) {
        String boundary = "NmoxFormBoundary";
        String type = "multipart/form-data; boundary=" + boundary;
        StringBuilder sb = new StringBuilder();
        List<Part> sent = request.form.stream().filter(FormBody::sent).toList();
        for (Part p : sent) {
            String partType = oneLine(p.type);
            sb.append("--").append(boundary).append("\nContent-Disposition: form-data; name=\"").append(quoted(p.name))
                    .append('"').append(p.file ? "; filename=\"" + quoted(fileName(p.value)) + "\"" : "")
                    .append(partType.isBlank() ? "" : "\nContent-Type: " + partType)
                    .append("\n\n").append(p.file ? "< " : "").append(p.value == null ? "" : p.value).append('\n');
        }
        sb.append("--").append(boundary).append("--\n");
        String text = sb.toString();
        List<Part> back = text.lines().anyMatch(l -> l.startsWith("###")) ? null : read(text, type, true);
        boolean same = back != null && back.size() == sent.size();
        for (int i = 0; same && i < sent.size(); i++) {
            Part a = sent.get(i);
            Part b = back.get(i);
            same = a.file == b.file && a.name.equals(b.name) && b.value.equals(a.value == null ? "" : a.value)
                    && oneLine(a.type).equals(b.type);
        }
        return same ? "Content-Type: " + type + "\n\n" + text : null;
    }

    static String boundary() {
        return "nmox-" + java.util.UUID.randomUUID();
    }

    /** The body, each part in its order. */
    static HttpRequest.BodyPublisher publisher(Request request, Map<String, String> vars, String boundary)
            throws FileNotFoundException {
        List<HttpRequest.BodyPublisher> out = new ArrayList<>();
        for (Part part : request.form) {
            if (!sent(part)) {
                continue;
            }
            StringBuilder head = new StringBuilder("--").append(boundary)
                    .append("\r\nContent-Disposition: form-data; name=\"")
                    .append(quoted(Variables.resolve(part.name, vars))).append('"');
            String type = oneLine(part.type);
            if (part.file) {
                if (part.onDisk == null) {
                    throw new FileNotFoundException(part.value);
                }
                head.append("; filename=\"").append(quoted(fileName(part.value))).append('"');
                if (type.isBlank()) {
                    type = typeOf(part.value);
                }
            }
            if (!type.isBlank()) {
                head.append("\r\nContent-Type: ").append(type);
            }
            head.append("\r\n\r\n");
            out.add(text(head.toString()));
            out.add(part.file ? file(part.onDisk, part.bytes)
                    : text(Variables.resolve(part.value == null ? "" : part.value, vars)));
            out.add(text("\r\n"));
        }
        out.add(text("--" + boundary + "--\r\n"));
        return HttpRequest.BodyPublishers.concat(out.toArray(HttpRequest.BodyPublisher[]::new));
    }

    /** The file that was agreed to: as many bytes as it had, and never what a link put in its place leads to. */
    private static HttpRequest.BodyPublisher file(Path real, long bytes) {
        return bytes <= 0 ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.fromPublisher(
                HttpRequest.BodyPublishers.ofInputStream(() -> new FileBytes(real, bytes)), bytes);
    }

    /** Opened at the first read, closed at the last. */
    private static final class FileBytes extends InputStream {

        private final Path real;
        private long left;
        private InputStream in;

        FileBytes(Path real, long bytes) {
            this.real = real;
            this.left = bytes;
        }

        @Override
        public int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) < 0 ? -1 : one[0] & 0xFF;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            if (left <= 0) {
                close();
                return -1;
            }
            if (in == null) {
                // on Windows a OneDrive file is a reparse point too, and a link needs a privilege to make
                in = File.separatorChar == '\\' ? Files.newInputStream(real)
                        : Files.newInputStream(real, LinkOption.NOFOLLOW_LINKS);
                // the agreed path was free of links: one that has a link in it now, in the name or above it, is another file
                if (!real.toRealPath().equals(real)) {
                    close();
                    throw new IOException(Bundle.FormBody_changed(FormFiles.said(real.getFileName().toString())));
                }
            }
            int n = in.read(b, off, (int) Math.min(len, left));
            if (n < 0 || n == left && in.read() >= 0) {
                close(); // before its last bytes go, so that no server takes a part for the whole
                throw new IOException(Bundle.FormBody_changed(FormFiles.said(real.getFileName().toString())));
            }
            left -= n;
            return n;
        }

        @Override
        public void close() throws IOException {
            if (in != null) {
                in.close();
            }
        }
    }

    private static HttpRequest.BodyPublisher text(String s) {
        return HttpRequest.BodyPublishers.ofByteArray(s.getBytes(StandardCharsets.UTF_8));
    }

    /** A name inside the quotes of a part's header, escaped as browsers do: it can neither end the quotes nor the line. */
    static String quoted(String name) {
        return name.replace("\r", "%0D").replace("\n", "%0A").replace("\"", "%22");
    }

    private static String unquoted(String name) {
        return name.replace("%0D", "\r").replace("%0A", "\n").replace("%22", "\"");
    }

    private static String oneLine(String type) {
        return type == null ? "" : type.replaceAll("\\p{Cntrl}", "").trim();
    }

    /** The last element of a path as somebody typed it, on whichever system they typed it. */
    static String fileName(String path) {
        String p = path == null ? "" : path;
        return p.substring(Math.max(p.lastIndexOf('/'), p.lastIndexOf('\\')) + 1);
    }

    /** By the name alone; nothing is read. */
    static String typeOf(String path) {
        String guess = URLConnection.guessContentTypeFromName(fileName(path));
        return guess == null ? "application/octet-stream" : guess;
    }
}
