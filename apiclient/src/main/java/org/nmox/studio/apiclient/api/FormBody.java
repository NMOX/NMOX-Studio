package org.nmox.studio.apiclient.api;

import java.io.FileNotFoundException;
import java.net.URLConnection;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
