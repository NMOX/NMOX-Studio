package org.nmox.studio.apiclient.api;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.nmox.studio.apiclient.model.ApiModel;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Pair;

/**
 * Reads a HAR 1.2 archive (browser devtools' "Save all as HAR") into
 * API Studio requests — the fastest path from "I watched my app do it
 * in the Network tab" to "I can replay and assert on it". Pure text
 * work — no network, no IO.
 *
 * <p>A HAR of a real session is full of things a request workbench
 * must NOT keep: session cookies, live Authorization headers, and
 * hundreds of page-asset fetches. The rules, in the order they bite:
 * {@code Cookie} headers are dropped and counted (a captured session
 * cookie in a committable workspace file is a leaked credential);
 * {@code Authorization} Bearer/Basic is lifted into the keychain-backed
 * Auth field (the v1.97.0 secrets law); when the capture marks resource
 * types (Chrome's {@code _resourceType}), only XHR/fetch entries import
 * and the page assets are counted out loud; repeated method+URL pairs
 * collapse to the first occurrence; and non-replayable schemes
 * ({@code data:}, {@code blob:}, {@code ws:}) are skipped by name.
 */
@org.openide.util.NbBundle.Messages({
    "HarCodec_assetsSkipped={0,number,0} page-asset entries skipped (kept XHR/fetch only).",
    "HarCodec_dupesCollapsed={0,number,0} repeated method+URL entries collapsed.",
    "HarCodec_cookiesDropped={0,choice,0#{0,number,0} Cookie headers|1#{0,number,0} Cookie header|1<{0,number,0} Cookie headers} dropped — a captured session cookie is a credential and never lands in the workspace file.",
    "HarCodec_unreplayableSkipped={0,number,0} non-HTTP entries (data:/blob:/ws:) skipped.",
    "HarCodec_overflowNotImported={0,number,0} entries beyond the first {1,number,0} not imported.",
    "HarCodec_authDropped=A captured Authorization header that isn't Bearer/Basic was DROPPED — recorded credentials never land in the workspace file; set the request's Auth field yourself.",
    "HarCodec_multipartUnreadable={0} {1}: the form in it cannot be read, so the request has no body.",
    "HarCodec_formFiles={0} {1}: a recording has a file''s name and not where it is. Choose the file on the Body tab.",
    "HarCodec_bodyOverCap={0} {1}: body over {2,number,0} chars not imported — paste it in if you really need it."
})
public final class HarCodec {

    /** A page load can carry thousands of entries; this is a workbench. */
    public static final int MAX_REQUESTS = 200;
    /** Enough body to replay any hand-made API call. */
    public static final int MAX_BODY_CHARS = 100_000;

    private HarCodec() {
    }

    public record Imported(List<ApiModel.Request> requests, List<String> notes) {
    }

    public static Imported parse(String text) {
        JSONObject root;
        try {
            root = new JSONObject(text);
        } catch (JSONException ex) {
            throw new IllegalArgumentException("Not JSON: " + ex.getMessage());
        }
        JSONObject log = root.optJSONObject("log");
        JSONArray entries = log != null ? log.optJSONArray("entries") : null;
        if (entries == null) {
            throw new IllegalArgumentException(
                    "Not a HAR file — expected log.entries.");
        }

        // Chrome tags entries with _resourceType; when ANY entry carries
        // it, we can separate the API traffic from the page assets
        boolean typed = false;
        for (int i = 0; i < entries.length() && !typed; i++) {
            JSONObject e = entries.optJSONObject(i);
            typed = e != null && e.has("_resourceType");
        }

        List<ApiModel.Request> requests = new ArrayList<>();
        List<String> notes = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        int assets = 0, dupes = 0, cookies = 0, unreplayable = 0, overflow = 0;

        for (int i = 0; i < entries.length(); i++) {
            JSONObject entry = entries.optJSONObject(i);
            JSONObject req = entry != null ? entry.optJSONObject("request") : null;
            if (req == null) {
                continue;
            }
            if (typed) {
                String type = entry.optString("_resourceType", "");
                if (!"xhr".equals(type) && !"fetch".equals(type)) {
                    assets++;
                    continue;
                }
            }
            String url = req.optString("url", "");
            String scheme = url.indexOf(':') > 0
                    ? url.substring(0, url.indexOf(':')).toLowerCase(Locale.ROOT) : "";
            if (!"http".equals(scheme) && !"https".equals(scheme)) {
                unreplayable++;
                continue;
            }
            String method = req.optString("method", "GET").toUpperCase(Locale.ROOT);
            if (!seen.add(method + " " + url)) {
                dupes++;
                continue;
            }
            if (requests.size() >= MAX_REQUESTS) {
                overflow++;
                continue;
            }
            ApiModel.Request r = new ApiModel.Request();
            r.method = method;
            int q = url.indexOf('?');
            r.url = q < 0 ? url : url.substring(0, q);
            // a capture names nothing: this name is made, so it is kept short
            r.name = ImportedNames.made(r.method + " " + r.url.replaceFirst("^https?://", ""));

            JSONArray query = req.optJSONArray("queryString");
            if (query != null) {
                for (int j = 0; j < query.length(); j++) {
                    JSONObject p = query.optJSONObject(j);
                    if (p != null && p.has("name")) {
                        r.params.add(new Pair(p.getString("name"),
                                p.optString("value", "")));
                    }
                }
            }

            cookies += headers(req.optJSONArray("headers"), r, notes);
            body(req.optJSONObject("postData"), r, notes);
            requests.add(r);
        }

        if (requests.isEmpty()) {
            throw new IllegalArgumentException(typed && assets > 0
                    ? "No XHR/fetch entries found — this capture is all page assets."
                    : "No importable requests found in this HAR.");
        }
        if (assets > 0) {
            notes.add(Bundle.HarCodec_assetsSkipped(assets));
        }
        if (dupes > 0) {
            notes.add(Bundle.HarCodec_dupesCollapsed(dupes));
        }
        if (cookies > 0) {
            notes.add(Bundle.HarCodec_cookiesDropped(cookies));
        }
        if (unreplayable > 0) {
            notes.add(Bundle.HarCodec_unreplayableSkipped(unreplayable));
        }
        if (overflow > 0) {
            notes.add(Bundle.HarCodec_overflowNotImported(overflow, MAX_REQUESTS));
        }
        return new Imported(requests, notes);
    }

    /** @return how many Cookie headers were dropped */
    private static int headers(JSONArray headers, ApiModel.Request r, List<String> notes) {
        if (headers == null) {
            return 0;
        }
        int cookies = 0;
        for (int i = 0; i < headers.length(); i++) {
            JSONObject h = headers.optJSONObject(i);
            if (h == null) {
                continue;
            }
            String name = h.optString("name", "");
            String value = h.optString("value", "");
            if (name.isBlank() || name.startsWith(":")) {
                continue; // HTTP/2 pseudo-headers aren't request headers
            }
            if ("Cookie".equalsIgnoreCase(name)) {
                cookies++;
                continue;
            }
            // recomputed by any client at send time; replaying stale copies
            // breaks requests
            if ("Host".equalsIgnoreCase(name) || "Content-Length".equalsIgnoreCase(name)
                    || "Connection".equalsIgnoreCase(name)
                    || "Accept-Encoding".equalsIgnoreCase(name)) {
                continue;
            }
            if (AuthorizationHeader.is(name)) {
                if (AuthorizationHeader.lift(r, value)) {
                    continue;
                }
                // 2026-07-26 review find: a HAR is a RECORDING, so any
                // Authorization value in it is a live credential. The
                // liftable schemes go to the keychain above; everything
                // else ("Token …", AWS SigV4, an opaque blob) follows the
                // Cookie rule — dropped and counted, never a plaintext row
                // in the committable workspace file. This deliberately
                // differs from the curl import, where the user TYPED the
                // header and keeping it is honoring their input.
                if (!notes.contains(AUTH_NOTE)) {
                    notes.add(AUTH_NOTE);
                }
                continue;
            }
            r.headers.add(new Pair(name, value));
        }
        return cookies;
    }

    /** From the list of rows when the browser wrote one, else from the body's text. */
    private static List<ApiModel.Part> form(JSONObject postData, String mime) {
        List<ApiModel.Part> out = new ArrayList<>();
        JSONArray params = postData.optJSONArray("params");
        for (int i = 0; params != null && i < params.length(); i++) {
            JSONObject f = params.optJSONObject(i);
            if (f == null || f.optString("name", "").isBlank()) {
                continue;
            }
            String fileName = f.optString("fileName", "");
            ApiModel.Part p = new ApiModel.Part(f.optString("name"),
                    fileName.isEmpty() ? f.optString("value", "") : fileName, !fileName.isEmpty());
            p.type = f.optString("contentType", "");
            out.add(p);
        }
        String text = postData.optString("text", "");
        return !out.isEmpty() ? out : text.length() > MAX_BODY_CHARS ? null : FormBody.read(text, mime, false);
    }

    private static final String AUTH_NOTE = Bundle.HarCodec_authDropped();

    private static void body(JSONObject postData, ApiModel.Request r, List<String> notes) {
        if (postData == null) {
            return;
        }
        String mime = postData.optString("mimeType", "");
        if (mime.toLowerCase(Locale.ROOT).startsWith("multipart/")) {
            List<ApiModel.Part> form = form(postData, mime);
            if (form == null) {
                notes.add(Bundle.HarCodec_multipartUnreadable(r.method, r.url));
                return;
            }
            FormBody.use(r, form);
            if (form.stream().anyMatch(p -> p.file)) {
                notes.add(Bundle.HarCodec_formFiles(r.method, r.url));
            }
            return;
        }
        String text = postData.optString("text", "");
        if (text.length() > MAX_BODY_CHARS) {
            // an over-cap body is REFUSED, not truncated: a silently cut
            // payload would replay as a DIFFERENT request and "work"
            notes.add(Bundle.HarCodec_bodyOverCap(r.method, r.url, MAX_BODY_CHARS));
            return;
        }
        r.body = text;
        if (!mime.isBlank() && r.headers.stream()
                .noneMatch(h -> "Content-Type".equalsIgnoreCase(h.name))) {
            r.headers.add(new Pair("Content-Type", mime));
        }
    }
}
