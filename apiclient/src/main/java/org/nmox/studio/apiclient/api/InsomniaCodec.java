package org.nmox.studio.apiclient.api;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.nmox.studio.apiclient.model.ApiModel;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Pair;

/**
 * Reads an Insomnia v4 export ("Export Data" JSON) into API Studio
 * requests — the third migration source after Postman and the browser.
 * Pure text work — no network, no IO.
 *
 * <p>Insomnia's flat {@code resources[]} list becomes structure again
 * by chasing {@code parentId} chains: request-group ancestry turns
 * into "Folder / Request" names, exactly like the Postman import.
 * Insomnia's template syntax {@code {{ _.name }}} is rewritten to API
 * Studio's {@code {{name}}}; the base environment's plain values come
 * along for the never-clobber environment offer. The secrets law
 * holds at the border: bearer/basic authentication lands in the
 * keychain-backed Auth field, never a plaintext header row, and other
 * auth types are named as not-imported rather than mangled.
 */
@org.openide.util.NbBundle.Messages({
    "InsomniaCodec_webSocketNotImported=WebSocket requests not imported — API Studio speaks HTTP.",
    "InsomniaCodec_grpcNotImported=gRPC requests not imported — API Studio speaks HTTP.",
    "InsomniaCodec_authTypeNotImported=Auth type \"{0}\" not imported — set the request''s Auth field by hand."
})
public final class InsomniaCodec {

    private InsomniaCodec() {
    }

    public record Imported(String name, List<ApiModel.Request> requests,
                           Map<String, String> variables, java.util.Set<String> secrets, List<String> notes) {

        /** Names, never values: an exported environment can hold a key. */
        @Override
        public String toString() {
            return "Imported[" + name + ", requests=" + requests.size() + ", variables=" + variables.keySet() + "]";
        }
    }

    public static Imported parse(String text) {
        JSONObject root;
        try {
            root = new JSONObject(text);
        } catch (JSONException ex) {
            throw new IllegalArgumentException("Not JSON: " + ex.getMessage());
        }
        JSONArray resources = root.optJSONArray("resources");
        if (resources == null || !"export".equals(root.optString("_type"))) {
            throw new IllegalArgumentException("Not an Insomnia export — "
                    + "expected {_type: \"export\", resources: […]} (Insomnia ▸ "
                    + "Preferences ▸ Data ▸ Export).");
        }

        // first pass: name every container so parent chains resolve
        Map<String, JSONObject> byId = new HashMap<>();
        String workspaceName = "Insomnia import";
        for (int i = 0; i < resources.length(); i++) {
            JSONObject r = resources.optJSONObject(i);
            if (r == null) {
                continue;
            }
            byId.put(r.optString("_id"), r);
            if ("workspace".equals(r.optString("_type"))) {
                String n = r.optString("name", "");
                if (!n.isBlank()) {
                    workspaceName = n;
                }
            }
        }

        List<ApiModel.Request> requests = new ArrayList<>();
        List<JSONObject> written = new ArrayList<>();
        Map<String, String> variables = new LinkedHashMap<>();
        List<String> notes = new ArrayList<>();
        java.util.Set<String> secrets = new java.util.LinkedHashSet<>();
        List<JSONObject> baseEnvs = new ArrayList<>();
        List<JSONObject> subEnvs = new ArrayList<>();

        for (int i = 0; i < resources.length(); i++) {
            JSONObject r = resources.optJSONObject(i);
            if (r == null) {
                continue;
            }
            switch (r.optString("_type")) {
                case "request" -> written.add(r);
                case "environment" -> {
                    // the base environment hangs off the WORKSPACE; sub
                    // environments hang off the base. The v1.189.0 review
                    // caught the first cut merging in resources[] order
                    // while CLAIMING to favor the base — Insomnia doesn't
                    // guarantee export order, so a sub-env listed first
                    // would have won. Bucket now, merge base-first below.
                    JSONObject parent = byId.get(r.optString("parentId"));
                    boolean base = parent != null
                            && "workspace".equals(parent.optString("_type"));
                    (base ? baseEnvs : subEnvs).add(r);
                }
                case "websocket_request" -> note(notes, Bundle.InsomniaCodec_webSocketNotImported());
                case "grpc_request" -> note(notes, Bundle.InsomniaCodec_grpcNotImported());
                default -> {
                }
            }
        }
        for (JSONObject env : baseEnvs) {
            mergeEnv(env, variables);
        }
        for (JSONObject env : subEnvs) {
            mergeEnv(env, variables);
        }
        // after the environments: a sign-in's client secret must not take the name of a variable that is there
        ImportedSignIns signIns = new ImportedSignIns(variables, secrets, notes);
        for (JSONObject r : written) {
            requests.add(request(r, byId, signIns, notes));
        }
        signIns.addTo(requests);
        if (requests.isEmpty()) {
            throw new IllegalArgumentException("No HTTP requests found in this export.");
        }
        return new Imported(workspaceName, requests, variables, secrets, notes);
    }

    private static ApiModel.Request request(JSONObject req,
            Map<String, JSONObject> byId, ImportedSignIns signIns, List<String> notes) {
        ApiModel.Request r = new ApiModel.Request();
        r.method = req.optString("method", "GET").toUpperCase(Locale.ROOT);
        r.url = templates(req.optString("url", ""));

        JSONArray params = req.optJSONArray("parameters");
        if (params != null) {
            for (int i = 0; i < params.length(); i++) {
                JSONObject p = params.optJSONObject(i);
                if (p == null || p.optString("name", "").isBlank()) {
                    continue;
                }
                Pair pair = new Pair(p.getString("name"),
                        templates(p.optString("value", "")));
                pair.enabled = !p.optBoolean("disabled", false);
                r.params.add(pair);
            }
        }

        JSONArray headers = req.optJSONArray("headers");
        if (headers != null) {
            for (int i = 0; i < headers.length(); i++) {
                JSONObject h = headers.optJSONObject(i);
                if (h == null || h.optString("name", "").isBlank()) {
                    continue;
                }
                Pair pair = new Pair(h.getString("name"),
                        templates(h.optString("value", "")));
                pair.enabled = !h.optBoolean("disabled", false);
                r.headers.add(pair);
            }
        }

        JSONObject auth = req.optJSONObject("authentication");
        if (auth != null && !auth.optBoolean("disabled", false)) {
            switch (auth.optString("type", "")) {
                case "" -> {
                }
                case "bearer" -> {
                    String token = templates(auth.optString("token", ""));
                    if (!token.isEmpty()) {
                        r.authType = AuthType.BEARER;
                        r.authToken = token;
                    }
                }
                case "basic" -> {
                    String user = templates(auth.optString("username", ""));
                    String pass = templates(auth.optString("password", ""));
                    if (!user.isEmpty() || !pass.isEmpty()) {
                        r.authType = AuthType.BASIC;
                        r.authToken = user + ":" + pass;
                    }
                }
                case "oauth2" -> {
                    String grant = auth.optString("grantType", "authorization_code");
                    if (signIns.known(grant, "authorization_code", "client_credentials")) {
                        signIns.use(r, new ImportedSignIns.Written(grant.equals("authorization_code"),
                                templates(auth.optString("authorizationUrl", "")),
                                templates(auth.optString("accessTokenUrl", "")),
                                templates(auth.optString("clientId", "")),
                                templates(auth.optString("clientSecret", "")),
                                templates(auth.optString("scope", "")),
                                templates(auth.optString("redirectUrl", "")),
                                !auth.optBoolean("credentialsInBody", false)));
                        signIns.leftOut(java.util.stream.Stream.of("audience", "resource")
                                .filter(name -> !auth.optString(name, "").isBlank()).toList());
                    }
                }
                default -> note(notes, Bundle.InsomniaCodec_authTypeNotImported(auth.optString("type")));
            }
        }

        JSONObject body = req.optJSONObject("body");
        if (body != null) {
            String mime = body.optString("mimeType", "");
            if (mime.toLowerCase(Locale.ROOT).startsWith("multipart/")) {
                List<ApiModel.Part> form = new ArrayList<>();
                JSONArray rows = body.optJSONArray("params");
                for (int i = 0; rows != null && i < rows.length(); i++) {
                    JSONObject f = rows.optJSONObject(i);
                    if (f == null || f.optString("name", "").isBlank()) {
                        continue;
                    }
                    boolean file = "file".equals(f.optString("type"));
                    ApiModel.Part p = new ApiModel.Part(templates(f.optString("name")),
                            file ? f.optString("fileName", "") : templates(f.optString("value", "")), file);
                    p.enabled = !f.optBoolean("disabled", false);
                    form.add(p);
                }
                FormBody.use(r, form);
            } else {
                String file = body.isNull("fileName") ? "" : body.optString("fileName", "");
                if (file.isBlank()) {
                    r.body = templates(body.optString("text", ""));
                } else {
                    FormBody.useFile(r, file);
                }
                if (!mime.isBlank() && (r.sendsFile || !r.body.isBlank()) && r.headers.stream()
                        .noneMatch(h -> "Content-Type".equalsIgnoreCase(h.name))) {
                    r.headers.add(new Pair("Content-Type", mime));
                }
            }
        }

        // the name the user gave arrives whole, folders and all; it was cut
        // at 48 characters, prefix included (ImportedNames)
        String own = ImportedNames.of(req.optString("name", ""), r.url.replaceFirst("^https?://", ""));
        String prefix = folderPath(req.optString("parentId"), byId);
        r.name = prefix.isEmpty() ? own : prefix + " / " + own;
        return r;
    }

    /** Walks request_group ancestry into "Outer / Inner"; cycles bail. */
    private static String folderPath(String parentId, Map<String, JSONObject> byId) {
        List<String> chain = new ArrayList<>();
        String id = parentId;
        for (int hops = 0; hops < 16 && id != null; hops++) {
            JSONObject parent = byId.get(id);
            if (parent == null || !"request_group".equals(parent.optString("_type"))) {
                break;
            }
            String n = parent.optString("name", "").trim();
            if (!n.isEmpty()) {
                chain.add(0, n);
            }
            id = parent.optString("parentId", null);
        }
        return String.join(" / ", chain);
    }

    /** Plain values only; first-wins, and callers order base before sub. */
    private static void mergeEnv(JSONObject env, Map<String, String> variables) {
        JSONObject data = env.optJSONObject("data");
        if (data == null) {
            return;
        }
        for (String key : data.keySet()) {
            Object v = data.get(key);
            if (v instanceof String || v instanceof Number || v instanceof Boolean) {
                variables.putIfAbsent(key, String.valueOf(v));
            }
        }
    }

    /** Insomnia's {@code {{ _.name }}} becomes API Studio's {@code {{name}}}. */
    static String templates(String text) {
        return text == null ? ""
                : text.replaceAll("\\{\\{\\s*_\\.([A-Za-z0-9_]+)\\s*\\}\\}", "{{$1}}");
    }

    private static void note(List<String> notes, String note) {
        if (!notes.contains(note)) {
            notes.add(note);
        }
    }
}
