package org.nmox.studio.apiclient.api;

import java.util.Map;

import org.nmox.studio.apiclient.model.ApiModel;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Pair;

/**
 * Copy as fetch (v2.31.0, the full-stack wishlist): {@link CurlCodec}
 * speaks to the terminal; this codec speaks to the CODE the request
 * will live in — a {@code fetch()} call with the same URL, headers,
 * auth, and body {@code send()} would use, {@code {{vars}}} resolved.
 *
 * <p>Same auth stance as the curl side: the Authorization value lands
 * INLINE because the developer asked for a runnable snippet — the
 * consent is the click — but the string placed on the clipboard is
 * theirs to guard, exactly like Copy curl's.
 */
public final class FetchCodec {

    private FetchCodec() {
    }

    /** The fetch() call a client file would make for this request. */
    public static String render(ApiModel.Request request, Map<String, String> vars) {
        ApiModel.Request r = OAuth.asSent(request);
        boolean rows = FormBody.used(r) && ApiClient.sendsBody(r.method);
        StringBuilder sb = new StringBuilder(rows ? form(r, vars) : "").append("const response = await fetch(");
        sb.append(js(ApiClient.appendParamsForCopy(
                Variables.resolve(r.url, vars), r.params, vars)));
        boolean file = r.sendsBodyFile() && ApiClient.sendsBody(r.method);
        boolean bodied = ApiClient.sendsBody(r.method) && r.sendsText() && r.body != null && !r.body.isBlank();
        boolean hasHeaders = r.headers.stream()
                .anyMatch(h -> copied(h, rows))
                || (r.authType == AuthType.BEARER && !r.authToken.isBlank())
                || (r.authType == AuthType.BASIC && !r.authToken.isBlank());
        boolean plainGet = "GET".equals(r.method) && !bodied && !hasHeaders;
        if (plainGet) {
            return sb.append(");\n").toString();
        }
        sb.append(", {\n");
        if (!"GET".equals(r.method) || bodied) {
            sb.append("  method: ").append(js(r.method)).append(",\n");
        }
        if (hasHeaders) {
            sb.append("  headers: {\n");
            for (Pair h : r.headers) {
                if (copied(h, rows)) {
                    sb.append("    ").append(js(h.name)).append(": ")
                            .append(js(Variables.resolve(
                                    h.value == null ? "" : h.value, vars)))
                            .append(",\n");
                }
            }
            if (r.authType == AuthType.BEARER && !r.authToken.isBlank()) {
                sb.append("    ").append(js("Authorization")).append(": ")
                        .append(js("Bearer "
                                + Variables.resolve(r.authToken, vars).trim()))
                        .append(",\n");
            } else if (r.authType == AuthType.BASIC && !r.authToken.isBlank()) {
                sb.append("    ").append(js("Authorization")).append(": ")
                        .append("\"Basic \" + btoa(")
                        .append(js(Variables.resolve(r.authToken, vars)))
                        .append("),\n");
            }
            sb.append("  },\n");
        }
        if (rows) {
            sb.append("  body: form,\n");
        }
        if (file) {
            sb.append("  body: fileInput.files[0], // ").append(comment(r.bodyFile.value)).append('\n');
        }
        if (bodied) {
            sb.append("  body: ").append(js(ApiClient.text(r, vars)))
                    .append(",\n");
        }
        return sb.append("});\n").toString();
    }

    /** With a form the browser writes the Content-Type, because it makes the boundary. */
    private static boolean copied(Pair h, boolean rows) {
        return h.enabled && h.name != null && !h.name.isBlank()
                && !(rows && h.name.trim().equalsIgnoreCase("Content-Type"));
    }

    /** The form, with a place for each file: code in a page cannot open a path. */
    private static String form(ApiModel.Request r, Map<String, String> vars) {
        StringBuilder sb = new StringBuilder("const form = new FormData();\n");
        for (ApiModel.Part p : r.form) {
            if (!FormBody.sent(p)) {
                continue;
            }
            sb.append("form.append(").append(js(Variables.resolve(p.name, vars))).append(", ");
            String type = p.type == null ? "" : p.type.trim();
            if (p.file) {
                sb.append("fileInput.files[0]); // ").append(comment(p.value)).append('\n');
                continue;
            }
            String text = js(Variables.resolve(p.value == null ? "" : p.value, vars));
            sb.append(type.isEmpty() ? text : "new Blob([" + text + "], { type: " + js(type) + " })").append(");\n");
        }
        return sb.append('\n').toString();
    }

    /** A file's name behind {@code //}: it cannot end the line. */
    private static String comment(String path) {
        return FormBody.fileName(path).replaceAll("[\\p{Cntrl}\\u2028\\u2029]", " ");
    }

    /** A JS double-quoted string literal, escapes complete. */
    static String js(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.append('"').toString();
    }
}
