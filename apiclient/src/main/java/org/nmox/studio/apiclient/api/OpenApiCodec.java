package org.nmox.studio.apiclient.api;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.nmox.studio.apiclient.model.ApiModel;
import org.nmox.studio.apiclient.model.ApiModel.Pair;

/**
 * Reads an OpenAPI 3.x document (JSON form) into an API Studio
 * collection: one request per path+operation, the first server URL
 * offered as the {@code {{baseUrl}}} variable, query/header parameters
 * landing in the request tables, and JSON request-body examples
 * becoming the body. Pure text work — no network, no IO, no $ref
 * chasing beyond what an example field already spells out.
 *
 * <p>Both spec syntaxes import: JSON directly, and (since v1.191.0)
 * YAML through SnakeYAML's SafeConstructor — scalars, maps and lists
 * only, so a hostile {@code !!tag} is refused, never instantiated —
 * feeding the same pipeline so the two front doors cannot drift.
 * Honest limits, refused or noted rather than guessed: Swagger 2.0
 * (convert to OpenAPI 3), schema-only request bodies (imported as
 * {@code {}} with a note), and security schemes other than OAuth 2 (noted — a
 * spec never carries the actual token, so the Auth field is left for the
 * user's own secret). An OAuth 2 scheme becomes a request that signs in.
 */
@org.openide.util.NbBundle.Messages({
    "OpenApiCodec_multipleServers=Document lists {0,number,0} servers — imported the first as '{{'baseUrl'}}'.",
    "OpenApiCodec_securitySchemes=The API declares security schemes — a spec never carries the actual token, so set your secret in each request's Auth field.",
    "OpenApiCodec_schemaNoExample={0} {1}: request body has a schema but no example — imported '{}'.",
    "OpenApiCodec_contentTypeNotImported={0} {1}: body content type {2} not imported."
})
public final class OpenApiCodec {

    private OpenApiCodec() {
    }

    /** The parsed collection, its variables, and what the import skipped. */
    public record Imported(String title, List<ApiModel.Request> requests,
                           Map<String, String> variables, java.util.Set<String> secrets,
                           List<String> notes) {

        /** Names, never values: one shape for every importer's result. */
        @Override
        public String toString() {
            return "Imported[" + title + ", requests=" + requests.size() + ", variables=" + variables.keySet() + "]";
        }
    }

    private static final List<String> METHODS = List.of(
            "get", "put", "post", "delete", "options", "head", "patch", "trace");

    public static Imported parse(String text) {
        String head = text.stripLeading();
        JSONObject doc;
        if (head.startsWith("{")) {
            try {
                doc = new JSONObject(text);
            } catch (JSONException ex) {
                throw new IllegalArgumentException("Not valid JSON: " + ex.getMessage());
            }
        } else {
            // v1.191.0: the family's last honest refusal, closed — YAML
            // specs load through SnakeYAML's SafeConstructor (scalars,
            // maps, lists ONLY; a hostile !!tag throws instead of
            // instantiating) and join the SAME JSON pipeline below, so
            // the two front doors cannot drift apart.
            Object data;
            try {
                data = new org.yaml.snakeyaml.Yaml(
                        new org.yaml.snakeyaml.constructor.SafeConstructor(
                                new org.yaml.snakeyaml.LoaderOptions()))
                        .load(text);
            } catch (RuntimeException ex) {
                throw new IllegalArgumentException("Not valid YAML: " + ex.getMessage());
            }
            if (!(data instanceof Map<?, ?> map)) {
                throw new IllegalArgumentException(
                        "Not an OpenAPI document — the YAML root must be a mapping.");
            }
            doc = new JSONObject(map);
        }
        if (doc.has("swagger")) {
            throw new IllegalArgumentException(
                    "Swagger " + doc.optString("swagger")
                    + " documents aren't supported — convert to OpenAPI 3.");
        }
        if (!doc.has("openapi")) {
            throw new IllegalArgumentException(
                    "Not an OpenAPI document — no 'openapi' version field.");
        }

        List<String> notes = new ArrayList<>();
        Map<String, String> variables = new LinkedHashMap<>();
        JSONArray servers = doc.optJSONArray("servers");
        if (servers != null && !servers.isEmpty()) {
            variables.put("baseUrl", servers.getJSONObject(0).optString("url", ""));
            if (servers.length() > 1) {
                notes.add(Bundle.OpenApiCodec_multipleServers(servers.length()));
            }
        }

        String title = doc.optJSONObject("info") != null
                ? doc.getJSONObject("info").optString("title", "OpenAPI import")
                : "OpenAPI import";

        List<ApiModel.Request> requests = new ArrayList<>();
        JSONObject schemes = doc.optJSONObject("components") == null ? null
                : doc.getJSONObject("components").optJSONObject("securitySchemes");
        Map<String, Needs> needs = new LinkedHashMap<>();
        JSONObject paths = doc.optJSONObject("paths");
        if (paths != null) {
            for (String path : paths.keySet()) {
                JSONObject item = paths.optJSONObject(path);
                if (item == null) {
                    continue;
                }
                for (String method : METHODS) {
                    JSONObject op = item.optJSONObject(method);
                    if (op != null) {
                        ApiModel.Request r = request(path, method, op, item, notes);
                        requests.add(r);
                        signsIn(op.optJSONArray("security", doc.optJSONArray("security")), schemes, r, needs);
                    }
                }
            }
        }
        if (requests.isEmpty()) {
            throw new IllegalArgumentException("The document declares no operations.");
        }
        java.util.Set<String> secrets = new java.util.LinkedHashSet<>();
        ImportedSignIns signIns = new ImportedSignIns(variables, secrets, notes);
        needs.forEach((scheme, n) -> {
            ImportedSignIns.Written written = written(schemes.getJSONObject(scheme), n.scopes(), variables);
            n.requests().forEach(r -> signIns.use(r, written));
        });
        signIns.addTo(requests);
        if (doc.has("security") && schemes == null
                || schemes != null && !needs.keySet().containsAll(schemes.keySet())) {
            notes.add(Bundle.OpenApiCodec_securitySchemes());
        }
        return new Imported(title, requests, variables, secrets, notes);
    }

    /** The requests that need one scheme's token, and the scopes they need it for. */
    private record Needs(List<ApiModel.Request> requests, java.util.Set<String> scopes) {
    }

    /** The first requirement that one OAuth 2 token meets: a document lists its requirements as alternatives. */
    private static void signsIn(JSONArray security, JSONObject schemes, ApiModel.Request r, Map<String, Needs> needs) {
        for (int i = 0; security != null && schemes != null && i < security.length(); i++) {
            JSONObject requirement = security.optJSONObject(i);
            if (requirement == null || requirement.length() != 1) {
                continue; // {} asks for nothing, and two names ask for both
            }
            String name = requirement.keys().next();
            if (flow(schemes.optJSONObject(name)) == null) {
                continue;
            }
            Needs n = needs.computeIfAbsent(name, k -> new Needs(new ArrayList<>(), new java.util.LinkedHashSet<>()));
            n.requests().add(r);
            JSONArray scopes = requirement.optJSONArray(name);
            for (int s = 0; scopes != null && s < scopes.length(); s++) {
                n.scopes().add(scopes.optString(s));
            }
            return;
        }
    }

    /** The name of the flow to use of an OAuth 2 scheme, or null: a person's before the app's own. */
    private static String flow(JSONObject scheme) {
        JSONObject flows = scheme == null || !"oauth2".equals(scheme.optString("type")) ? null : scheme.optJSONObject("flows");
        for (String name : new String[]{"authorizationCode", "clientCredentials"}) {
            if (flows != null && flows.optJSONObject(name) != null) {
                return name;
            }
        }
        return null;
    }

    private static ImportedSignIns.Written written(JSONObject scheme, java.util.Set<String> scopes,
            Map<String, String> variables) {
        String name = flow(scheme);
        JSONObject flow = scheme.getJSONObject("flows").getJSONObject(name);
        boolean person = name.equals("authorizationCode");
        variables.putIfAbsent("client_id", "");
        if (!person) {
            variables.putIfAbsent("client_secret", "");
        }
        return new ImportedSignIns.Written(person, address(flow.optString("authorizationUrl", "")),
                address(flow.optString("tokenUrl", "")), "{{client_id}}", person ? "" : "{{client_secret}}",
                String.join(" ", scopes), "", false);
    }

    private static String address(String url) {
        return url.startsWith("/") ? "{{baseUrl}}" + url : url;
    }

    /** Types whose body is a file and never a text somebody types. */
    private static final java.util.regex.Pattern ONE_FILE =
            java.util.regex.Pattern.compile("(?i)(image|audio|video)/.+|application/(octet-stream|pdf|zip|gzip)");

    private static ApiModel.Request request(String path, String method,
            JSONObject op, JSONObject pathItem, List<String> notes) {
        ApiModel.Request r = new ApiModel.Request();
        r.method = method.toUpperCase(Locale.ROOT);
        // path templates {id} become {{id}} — API Studio's own variable
        // syntax, resolvable per environment
        r.url = "{{baseUrl}}" + path.replaceAll("\\{([^}]+)}", "{{$1}}");
        String summary = op.optString("summary", "");
        r.name = summary.isBlank() ? r.method + " " + path : summary;

        // parameters: operation-level wins, path-item-level fills in
        collectParams(pathItem.optJSONArray("parameters"), r);
        collectParams(op.optJSONArray("parameters"), r);

        JSONObject body = op.optJSONObject("requestBody");
        if (body != null) {
            JSONObject content = body.optJSONObject("content");
            JSONObject json = content != null ? content.optJSONObject("application/json") : null;
            if (json != null) {
                Object example = firstExample(json);
                if (example != null) {
                    r.body = example instanceof JSONObject o ? o.toString(2)
                            : example instanceof JSONArray a ? a.toString(2)
                            : String.valueOf(example);
                } else {
                    r.body = "{}";
                    notes.add(Bundle.OpenApiCodec_schemaNoExample(r.method, path));
                }
                r.headers.add(new Pair("Content-Type", "application/json"));
            } else if (content != null && content.keySet().stream().anyMatch(ONE_FILE.asMatchPredicate())) {
                List<String> types = content.keySet().stream().filter(ONE_FILE.asMatchPredicate()).toList();
                FormBody.useFile(r, ""); // which file is the person's to say, and Send asks for it
                if (types.size() == 1 && !types.get(0).contains("*")) {
                    r.headers.add(new Pair("Content-Type", types.get(0))); // of several, the file's name decides
                }
                content.keySet().stream().filter(ONE_FILE.asMatchPredicate().negate()).sorted().findFirst()
                        .ifPresent(other -> notes.add(Bundle.OpenApiCodec_contentTypeNotImported(r.method, path, other)));
            } else if (content != null && !content.keySet().isEmpty()) {
                notes.add(Bundle.OpenApiCodec_contentTypeNotImported(r.method, path,
                        content.keySet().iterator().next()));
            }
        }
        return r;
    }

    private static void collectParams(JSONArray params, ApiModel.Request r) {
        if (params == null) {
            return;
        }
        for (int i = 0; i < params.length(); i++) {
            JSONObject p = params.optJSONObject(i);
            if (p == null || !p.has("name")) {
                continue; // a bare $ref — nothing local to import
            }
            String name = p.getString("name");
            String in = p.optString("in", "query");
            String example = p.has("example") ? String.valueOf(p.get("example")) : "";
            switch (in) {
                case "query" -> {
                    if (r.params.stream().noneMatch(x -> name.equals(x.name))) {
                        Pair pair = new Pair(name, example);
                        pair.enabled = p.optBoolean("required", false);
                        r.params.add(pair);
                    }
                }
                case "header" -> {
                    if (r.headers.stream().noneMatch(x -> name.equalsIgnoreCase(x.name))) {
                        r.headers.add(new Pair(name, example));
                    }
                }
                default -> {
                    // path params already ride the {{var}} URL; cookie params
                    // are rare enough to leave to the user
                }
            }
        }
    }

    private static Object firstExample(JSONObject mediaType) {
        if (mediaType.has("example")) {
            return mediaType.get("example");
        }
        JSONObject examples = mediaType.optJSONObject("examples");
        if (examples != null) {
            for (String key : examples.keySet()) {
                JSONObject ex = examples.optJSONObject(key);
                if (ex != null && ex.has("value")) {
                    return ex.get("value");
                }
            }
        }
        return null;
    }
}
