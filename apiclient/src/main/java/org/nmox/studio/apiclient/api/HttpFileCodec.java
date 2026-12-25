package org.nmox.studio.apiclient.api;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.nmox.studio.apiclient.model.ApiModel;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Pair;

/**
 * Reads the {@code .http}/{@code .rest} request-file dialect (the VS
 * Code REST Client / JetBrains HTTP-client format) into API Studio
 * requests. Pure text work — no network, no IO.
 *
 * <p>The dialect maps almost one-to-one onto the studio's own model:
 * requests separated by {@code ###} (the separator line's trailing text
 * is the request name), a {@code METHOD url [HTTP/x]} start line,
 * headers until the first blank line, body after it, {@code #} and
 * {@code //} comments, and — the happy accident that makes this import
 * lossless — {@code {{variables}}} in exactly API Studio's syntax, kept
 * verbatim. File-level {@code @name = value} definitions are returned
 * separately so the UI can offer them into an environment. An
 * {@code Authorization: Bearer/Basic} header is lifted into the Auth
 * field, same as the curl import (the v1.97.0 secrets law).
 */
@org.openide.util.NbBundle.Messages({
    "HttpFileCodec_malformedVariable=Ignored malformed variable line: {0}",
    "HttpFileCodec_malformedHeader=Ignored malformed header line: {0}",
    "HttpFileCodec_trailingText=Ignored trailing text on request line: {0}",
    "HttpFileCodec_authorizationKept=Authorization header kept as a header — consider the Auth field, which stores the secret in the OS keychain.",
    "HttpFileCodec_bodyFileReference=Body file reference ({0}) not imported — paste the payload into the request."
})
public final class HttpFileCodec {

    private HttpFileCodec() {
    }

    /** Parsed requests plus any file-level {@code @var = value} definitions. */
    public record Imported(List<ApiModel.Request> requests,
                           Map<String, String> variables,
                           List<String> notes) {

        /** Names, never values: a file-level variable can be a key. */
        @Override
        public String toString() {
            return "Imported[requests=" + requests.size() + ", variables=" + variables.keySet() + "]";
        }
    }

    private static final java.util.Set<String> METHODS = java.util.Set.of(
            "GET", "POST", "PUT", "PATCH", "DELETE", "HEAD", "OPTIONS", "TRACE");

    public static Imported parse(String text) {
        List<ApiModel.Request> requests = new ArrayList<>();
        Map<String, String> variables = new LinkedHashMap<>();
        List<String> notes = new ArrayList<>();

        String pendingName = null;
        ApiModel.Request cur = null;
        boolean inBody = false;
        StringBuilder body = new StringBuilder();

        for (String rawLine : text.split("\n", -1)) {
            String line = rawLine.stripTrailing();
            if (line.startsWith("###")) {
                finish(requests, cur, body, notes);
                cur = null;
                inBody = false;
                String name = line.substring(3).trim();
                pendingName = name.isEmpty() ? null : name;
                continue;
            }
            if (cur == null || !inBody) {
                // comments only count outside the body — a JSON body line
                // could legitimately start with //
                String t = line.trim();
                if (t.startsWith("#") || t.startsWith("//")) {
                    continue;
                }
                if (cur == null && t.startsWith("@")) {
                    int eq = t.indexOf('=');
                    if (eq > 1) {
                        variables.put(t.substring(1, eq).trim(), t.substring(eq + 1).trim());
                    } else {
                        notes.add(Bundle.HttpFileCodec_malformedVariable(t));
                    }
                    continue;
                }
            }
            if (cur == null) {
                if (line.isBlank()) {
                    continue;
                }
                cur = startLine(line, pendingName, notes);
                pendingName = null;
                continue;
            }
            if (!inBody) {
                if (line.isBlank()) {
                    inBody = true;
                    continue;
                }
                int colon = line.indexOf(':');
                if (colon < 1) {
                    notes.add(Bundle.HttpFileCodec_malformedHeader(line.trim()));
                    continue;
                }
                liftOrAdd(cur, line.substring(0, colon).trim(),
                        line.substring(colon + 1).trim(), notes);
                continue;
            }
            body.append(rawLine).append('\n');
        }
        finish(requests, cur, body, notes);
        if (requests.isEmpty()) {
            throw new IllegalArgumentException(
                    "No requests found — expected a 'METHOD url' line.");
        }
        return new Imported(requests, variables, notes);
    }

    private static ApiModel.Request startLine(String line, String name, List<String> notes) {
        String[] parts = line.trim().split("\\s+");
        ApiModel.Request r = new ApiModel.Request();
        if (parts.length >= 2 && METHODS.contains(parts[0].toUpperCase(java.util.Locale.ROOT))) {
            r.method = parts[0].toUpperCase(java.util.Locale.ROOT);
            r.url = parts[1];
            if (parts.length > 2 && !parts[2].toUpperCase(java.util.Locale.ROOT).startsWith("HTTP/")) {
                notes.add(Bundle.HttpFileCodec_trailingText(parts[2]));
            }
        } else {
            // the dialect allows a bare URL line meaning GET
            r.method = "GET";
            r.url = parts[0];
        }
        // unnamed requests: no method prefix — the tree renderer adds it
        // a "### name" line arrives whole (it was cut at 48 characters)
        r.name = ImportedNames.of(name, r.url.replaceFirst("^https?://", ""));
        return r;
    }

    /** Same Authorization lift as the curl import — secrets go keychain-side. */
    private static void liftOrAdd(ApiModel.Request r, String name, String value,
            List<String> notes) {
        if (AuthorizationHeader.is(name)) {
            // the dialect allows both raw base64 AND "Basic user pass"
            if (value.regionMatches(true, 0, "Basic ", 0, 6)
                    && value.substring(6).trim().contains(" ")) {
                r.authType = AuthType.BASIC;
                r.authToken = value.substring(6).trim().replaceFirst("\\s+", ":");
                return;
            }
            // everything else is the shared lift; what it refuses (a
            // {{var}}, an opaque scheme) stays a header, with the note
            if (AuthorizationHeader.lift(r, value)) {
                return;
            }
            notes.add(Bundle.HttpFileCodec_authorizationKept());
        }
        r.headers.add(new Pair(name, value));
    }

    /**
     * Renders a collection as a {@code .http} file in the same dialect
     * {@link #parse} reads — the export half of the v1.166.0 import.
     * {@code {{variables}}} stay verbatim (both dialects share the
     * syntax); enabled params rejoin the URL's query string; disabled
     * rows are omitted, because the dialect has no disabled concept and
     * exporting them live would change what Send does.
     *
     * <p>Auth is deliberately NOT exported. The secret lives in the OS
     * keychain (v1.97.0) and a shareable text file is exactly where it
     * must never land; each authed request carries a comment saying
     * what to re-add. That makes render→parse deliberately LOSSY on
     * auth alone — a written exception to the round-trip law, not a bug.
     */
    public static String render(ApiModel.Collection c) {
        StringBuilder sb = new StringBuilder();
        sb.append("# ").append(c.name).append('\n');
        sb.append("# Exported by NMOX Studio API Studio — {{variables}} resolve\n");
        sb.append("# against your environment/@variables.\n");
        for (ApiModel.Request request : c.requests) {
            ApiModel.Request r = OAuth.asSent(request);
            // a multi-line name would smear into the request block; the
            // separator line carries exactly one line of name
            sb.append("\n### ").append(r.name == null ? ""
                    : r.name.replaceAll("\\s+", " ").trim()).append('\n');
            if (r.authType == AuthType.BEARER) {
                sb.append("# Auth not exported (OS keychain): re-add "
                        + "'Authorization: Bearer <token>'\n");
            } else if (r.authType == AuthType.BASIC) {
                sb.append("# Auth not exported (OS keychain): re-add "
                        + "'Authorization: Basic <user:password base64>'\n");
            }
            if (OAuth.opensBrowser(request)) {
                sb.append("# OAuth 2: {{oauth.…}} below comes from signing in in a browser at ")
                        .append(request.signIn.address.replaceAll("\\s+", " ").trim()).append('\n');
            }
            sb.append(r.method).append(' ').append(urlWithParams(r)).append('\n');
            boolean form = FormBody.used(r);
            for (Pair h : r.headers) {
                if (h.enabled && h.name != null && !h.name.isBlank()
                        && !(form && h.name.trim().equalsIgnoreCase("Content-Type"))) {
                    sb.append(h.name).append(": ")
                            .append(h.value == null ? "" : h.value).append('\n');
                }
            }
            if (form) {
                String written = FormBody.written(r);
                sb.append(written != null ? written : "# Body not exported: this dialect cannot hold one of the "
                        + "form's values — build the form again.\n");
            } else if (r.sendsBodyFile()) {
                String path = r.bodyFile.value == null ? "" : r.bodyFile.value;
                sb.append(path.isBlank() ? "" : path.equals(FormBody.reference("< " + path)) ? "\n< " + path + "\n"
                        : "# Body not exported: this dialect cannot hold the name of its file — choose the file again.\n");
            } else if (r.sendsText() && r.body != null && !r.body.isBlank()) {
                // 2026-07-26 review find, proven failing-first: a body LINE
                // starting with ### reads back as a request separator — the
                // round trip returned TWO requests with the body destroyed.
                // The dialect has no escape for it, so the honest move is
                // the auth move: omit and say so, never mangle.
                if (r.body.lines().anyMatch(l -> l.startsWith("###"))) {
                    sb.append("# Body not exported: it contains a line starting "
                            + "with '###', which this dialect reads as a request "
                            + "separator — paste the body back in.\n");
                } else {
                    sb.append('\n').append(r.body.stripTrailing()).append('\n');
                }
            }
        }
        return sb.toString();
    }

    /** Enabled params rejoin the query string, {{vars}} untouched. */
    private static String urlWithParams(ApiModel.Request r) {
        StringBuilder url = new StringBuilder(r.url == null ? "" : r.url);
        char sep = url.indexOf("?") >= 0 ? '&' : '?';
        for (Pair p : r.params) {
            if (p.enabled && p.name != null && !p.name.isBlank()) {
                url.append(sep).append(p.name).append('=')
                        .append(p.value == null ? "" : p.value);
                sep = '&';
            }
        }
        return url.toString();
    }

    private static void finish(List<ApiModel.Request> requests, ApiModel.Request cur,
            StringBuilder body, List<String> notes) {
        if (cur == null) {
            body.setLength(0);
            return;
        }
        String b = body.toString().strip();
        // the dialect's file reference is "< path" / "<@encoding path" —
        // angle bracket THEN whitespace/@. A bare "<" is a legitimate
        // XML/HTML body and must import as one (2026-07-26 review find:
        // startsWith("<") refused every XML payload)
        String file = FormBody.reference(b);
        if (file != null) {
            FormBody.useFile(cur, file);
            b = "";
        } else if (b.startsWith("< ") || b.startsWith("<@")) {
            notes.add(Bundle.HttpFileCodec_bodyFileReference(b.split("\n", 2)[0]));
            b = "";
        }
        cur.body = b;
        for (Pair h : cur.headers) {
            if (h.name.equalsIgnoreCase("Content-Type")) {
                List<ApiModel.Part> form = FormBody.read(b, h.value, true);
                if (form != null) {
                    FormBody.use(cur, form); // it takes the row away, so the walk ends here
                    break;
                }
            }
        }
        body.setLength(0);
        requests.add(cur);
    }
}
