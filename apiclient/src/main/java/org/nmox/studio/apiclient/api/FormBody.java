package org.nmox.studio.apiclient.api;

import java.io.FileNotFoundException;
import java.net.URLConnection;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.nmox.studio.apiclient.model.ApiModel.Part;
import org.nmox.studio.apiclient.model.ApiModel.Request;

/**
 * A request's form as {@code multipart/form-data} (RFC 7578): the encoding
 * a browser uses for a form with a file in it. Files are streamed from the
 * disk, never held in memory.
 *
 * <p>A file part is written from {@link Part#onDisk} and from nothing else.
 * {@link FormFiles} sets it for one send, once the person has agreed to
 * where the file goes; a part that has none fails the send. The path in the
 * request is text that anybody who shares the workspace can write.
 */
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

    /** The file rows this request would send with {@code method}. */
    static List<Part> files(Request request, String method) {
        List<Part> out = new ArrayList<>();
        if (used(request) && ApiClient.sendsBody(method)) {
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
        request.body = "";
        request.headers.removeIf(h -> h.name != null && h.name.trim().equalsIgnoreCase("Content-Type")
                && isForm(h.value));
    }

    static boolean isForm(String contentType) {
        return contentType != null
                && contentType.trim().toLowerCase(java.util.Locale.ROOT).startsWith("multipart/form-data");
    }

    private static final Pattern BOUNDARY = Pattern.compile("(?i)boundary=(?:\"([^\"]+)\"|([^;\\s]+))");
    private static final Pattern NAME = Pattern.compile("(?i)[;\\s]name=\"([^\"]*)\"");
    private static final Pattern FILE_NAME = Pattern.compile("(?i)[;\\s]filename=\"([^\"]*)\"");
    /** The {@code .http} dialect's "the content of this file": {@code < ./photo.jpg}. */
    private static final Pattern REFERENCE = Pattern.compile("<(?:@\\S+)?[ \\t]+(\\S.*)");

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
            } else if (name.equals("content-type")) {
                part.type = header.substring(colon + 1).trim();
            }
        }
        if (!named || part.name.isBlank()) {
            return null;
        }
        String content = i >= lines.size() ? "" : String.join("\n", lines.subList(i + 1, lines.size()));
        Matcher ref = REFERENCE.matcher(content.strip());
        if (references && ref.matches()) {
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
            out.add(part.file ? HttpRequest.BodyPublishers.ofFile(part.onDisk)
                    : text(Variables.resolve(part.value == null ? "" : part.value, vars)));
            out.add(text("\r\n"));
        }
        out.add(text("--" + boundary + "--\r\n"));
        return HttpRequest.BodyPublishers.concat(out.toArray(HttpRequest.BodyPublisher[]::new));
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
        String p = path == null ? "" : path.trim();
        return p.substring(Math.max(p.lastIndexOf('/'), p.lastIndexOf('\\')) + 1);
    }

    /** By the name alone; nothing is read. */
    static String typeOf(String path) {
        String guess = URLConnection.guessContentTypeFromName(fileName(path));
        return guess == null ? "application/octet-stream" : guess;
    }
}
