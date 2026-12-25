package org.nmox.studio.apiclient.api;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.nmox.studio.apiclient.model.ApiModel;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Pair;

/**
 * Reads a Postman Collection (format v2.0/v2.1 JSON — the export every
 * Postman user has on disk) into API Studio requests. Pure text work —
 * no network, no IO.
 *
 * <p>The mapping is unusually direct because Postman's {@code
 * {{variable}}} syntax IS API Studio's: variables import verbatim and
 * resolve against the active environment. Folders flatten into
 * "Folder / Request" names. Auth follows the v1.97.0 secrets law:
 * bearer tokens and basic credentials land in the keychain-backed Auth
 * field, never as a plaintext header row — whether Postman held them on
 * its Authorization tab or as a typed {@code Authorization} header (the
 * second used to stay a plain row; {@link AuthorizationHeader} is the
 * lift curl, HAR and .http already shared). Collection-level auth is
 * inherited by requests that declare none, exactly as Postman resolves
 * it.
 *
 * <p><b>The import tells the truth.</b> Everything in the export either
 * arrives meaning what it meant, or is named in {@link Imported#notes}:
 * <ul>
 * <li>path variables ({@code /users/:id} with its {@code url.variable}
 *     value) arrive as {@code {{id}}} plus a variable holding the value;
 *     when two requests give one name two values, the later request gets
 *     its value written into its URL — what Postman would have sent;</li>
 * <li>test scripts are read by {@link PostmanChecks}: the stock snippets
 *     that mean exactly what a Tests-tab row means become rows, and every
 *     other script is reported by its request's name, never guessed at;</li>
 * <li>variables whose NAME says credential ({@link CredentialNames}),
 *     and environment values Postman marks secret, import as SECRET
 *     variables: {@link ImportMerge} puts the name in the file and hands
 *     the value to the keychain, and its note says which. (3.14.0 could
 *     only import the first kind as plain text and name them, and left
 *     the second kind out.) This codec just carries them;</li>
 * <li>multipart and file bodies, unsupported auth types, switched-off
 *     form fields, saved response examples, descriptions, and scripts on
 *     a folder or the collection itself are counted and named.</li>
 * </ul>
 * v1 collections and environment files are refused with the fix spelled
 * out.
 */
@org.openide.util.NbBundle.Messages({
    "PostmanCodec_disabledSkipped={0,choice,0#{0,number,0} disabled values|1#{0,number,0} disabled value|1<{0,number,0} disabled values} skipped.",
    // {0} is the header or query parameter's name, {1} a variable's name
    "PostmanCodec_apiKeyAsSecret=API-key auth imported as a {0} row that sends the secret variable '{{'{1}'}}': the key itself is kept in this machine''s keychain, not in .nmoxapi.json.",
    "PostmanCodec_pathVariableOwn={0}: path variable :{1} has a different value here than '{{'{1}'}}' has elsewhere in this collection, and its name says credential, so it was imported as a secret variable of its own, '{{'{2}'}}'.",
    "PostmanCodec_authTypeNotImported=Auth type \"{0}\" not imported — set the request''s Auth field by hand.",
    "PostmanCodec_fileBodyNotImported={0} {1}: the export does not name the file that is the body — choose it on the Body tab.",
    "PostmanCodec_authorizationKept={0}: its Authorization header stays a plain header row, saved in .nmoxapi.json — it is not a Bearer or Basic credential the Auth field (OS keychain) can hold.",
    "PostmanCodec_authorizationOff={0}: a switched-off Authorization header was not imported — its value would have been saved in .nmoxapi.json.",
    "PostmanCodec_authorizationSuperseded={0}: its Authorization header row was not imported — the request''s Auth setting takes its place, as it did in Postman.",
    "PostmanCodec_checksTranslated={0,number,0} of {1,choice,0#{1,number,0} Postman checks|1#{1,number,0} Postman check|1<{1,number,0} Postman checks} translated to the Tests tab. Only Postman''s stock checks have an exact equivalent there; nothing else is guessed.",
    "PostmanCodec_kept=Values the scripts kept for later requests: {0,number,0}, now on the Keep tab. They are held in memory, and only an answer below status 400 gives one.",
    "PostmanCodec_checksNotTranslated={0}: {1,choice,0#{1,number,0} checks|1#{1,number,0} check|1<{1,number,0} checks} in its test script not translated — re-create what you need on the Tests tab.",
    "PostmanCodec_scriptCodeNotRun={0}: test script code that is not a check is not run — the Postman sandbox does not run here.",
    "PostmanCodec_preRequestNotRun={0}: pre-request script not run — the Postman sandbox does not run here.",
    "PostmanCodec_sharedScriptsNotRun={0}: {1,choice,0#{1,number,0} scripts|1#{1,number,0} script|1<{1,number,0} scripts} set on the collection or folder itself not run — in Postman they ran with every request inside it.",
    "PostmanCodec_pathVariableInlined={0}: path variable :{1} was written into the URL as its own value, because '{{'{1}'}}' already holds a different value in this collection.",
    "PostmanCodec_pathVariableEmpty={0}: path variable :{1} has no value in the export — set '{{'{1}'}}' in the active environment before sending.",
    "PostmanCodec_examplesNotImported={0,choice,0#{0,number,0} saved response examples|1#{0,number,0} saved response example|1<{0,number,0} saved response examples} not imported — API Studio keeps no example responses.",
    "PostmanCodec_descriptionsNotImported={0,choice,0#{0,number,0} descriptions|1#{0,number,0} description|1<{0,number,0} descriptions} not imported — collections and requests here have no description field.",
    "PostmanCodec_disabledFormFields={0}: {1,choice,0#{1,number,0} switched-off form fields|1#{1,number,0} switched-off form field|1<{1,number,0} switched-off form fields} not imported — the body here is one text, with no switch per field."
})
public final class PostmanCodec {

    private PostmanCodec() {
    }

    /** The collection, its requests, and its collection-level variables. */
    public record Imported(String name, List<ApiModel.Request> requests,
                           Map<String, String> variables, java.util.Set<String> secrets,
                           List<String> notes) {

        /** Names, never values: the map can hold an API key the collection wrote out. */
        @Override
        public String toString() {
            return "Imported[" + name + ", requests=" + requests.size()
                    + ", variables=" + variables.keySet() + ", secrets=" + secrets + "]";
        }
    }

    /** What one parse gathers; the notes are grouped so the report leads with what matters. */
    private static final class Walk {

        final List<ApiModel.Request> requests = new ArrayList<>();
        final Map<String, String> variables = new LinkedHashMap<>();
        /** Variables that are secret whatever they are called: an API key's, by its auth kind. */
        final java.util.Set<String> secrets = new java.util.LinkedHashSet<>();
        /** Where a credential now lives in plain text. */
        final List<String> secretNotes = new ArrayList<>();
        /** Scripts, by request. */
        final List<String> scriptNotes = new ArrayList<>();
        /** Everything else that did not arrive whole. */
        final List<String> notes = new ArrayList<>();
        final ImportedSignIns signIns = new ImportedSignIns(variables, secrets, notes);
        int checks;
        int translated;
        int keeps;
        int examples;
    }

    public static Imported parse(String text) {
        JSONObject root;
        try {
            root = new JSONObject(text);
        } catch (JSONException ex) {
            throw new IllegalArgumentException(
                    "Not JSON: " + ex.getMessage());
        }
        // a Postman ENVIRONMENT export is {name, values:[...]} — close
        // enough to confuse, different enough to mangle
        if (root.has("values") && !root.has("item")) {
            throw new IllegalArgumentException("This is a Postman environment "
                    + "file, not a collection — use Import… ▸ Postman Environment…");
        }
        // the v1 format is {id, name, requests:[...]} — long dead in
        // Postman itself, still floating around in old repos
        if (root.has("requests") && !root.has("item")) {
            throw new IllegalArgumentException("This is a Postman v1 collection. "
                    + "Re-export it from Postman as Collection v2.1 and import that.");
        }
        JSONObject info = root.optJSONObject("info");
        if (info != null && info.optString("schema", "").contains("/v1")) {
            throw new IllegalArgumentException("Postman collection schema v1 is "
                    + "not supported — re-export as Collection v2.1.");
        }

        String name = info != null && !info.optString("name", "").isBlank()
                ? info.getString("name") : "Postman import";
        Walk w = new Walk();

        // collection variables FIRST: a path variable met during the walk
        // must see what {{its name}} already means in this collection
        int disabledVariables = 0;
        JSONArray vars = root.optJSONArray("variable");
        if (vars != null) {
            for (int i = 0; i < vars.length(); i++) {
                JSONObject v = vars.optJSONObject(i);
                if (v == null || !v.has("key")) {
                    continue;
                }
                if (v.optBoolean("disabled", false)) {
                    disabledVariables++;
                    continue;
                }
                w.variables.put(v.getString("key"), v.optString("value", ""));
            }
        }

        sharedScripts(root.optJSONArray("event"), name, w);
        walk(root.optJSONArray("item"), "", root.optJSONObject("auth"), w);
        if (w.requests.isEmpty()) {
            throw new IllegalArgumentException(
                    "No requests found in this collection.");
        }
        w.signIns.addTo(w.requests);

        List<String> notes = new ArrayList<>();
        notes.addAll(w.secretNotes);
        if (w.checks > 0) {
            notes.add(Bundle.PostmanCodec_checksTranslated(w.translated, w.checks));
        }
        if (w.keeps > 0) {
            notes.add(Bundle.PostmanCodec_kept(w.keeps));
        }
        notes.addAll(w.scriptNotes);
        notes.addAll(w.notes);
        if (disabledVariables > 0) {
            notes.add(Bundle.PostmanCodec_disabledSkipped(disabledVariables));
        }
        if (w.examples > 0) {
            notes.add(Bundle.PostmanCodec_examplesNotImported(w.examples));
        }
        int descriptions = descriptions(root);
        if (descriptions > 0) {
            notes.add(Bundle.PostmanCodec_descriptionsNotImported(descriptions));
        }
        return new Imported(name, w.requests, w.variables, w.secrets, notes);
    }

    /**
     * A Postman environment: its name, its values, the names Postman
     * itself marked secret, notes.
     */
    public record ImportedEnvironment(String name, Map<String, String> values,
                                      java.util.Set<String> secrets, List<String> notes) {

        /** Names, never values: a record's own toString would print the map, secrets included. */
        @Override
        public String toString() {
            return "ImportedEnvironment[" + name + ", values=" + values.keySet() + ", secrets=" + secrets + "]";
        }
    }

    /**
     * Reads a Postman ENVIRONMENT export ({@code {name, values:[…]}}).
     * Disabled rows are skipped and counted. A row Postman marks
     * {@code "type":"secret"} used to be left out, with a note sending the
     * user to the Auth field, because an environment had nowhere to keep
     * it but the committable file. It imports now, named in
     * {@link ImportedEnvironment#secrets}, and {@link ImportMerge} makes it
     * a secret variable: the name in the file, the value in the keychain.
     * So does a value Postman did NOT mark but whose name says credential.
     */
    public static ImportedEnvironment parseEnvironment(String text) {
        JSONObject root;
        try {
            root = new JSONObject(text);
        } catch (JSONException ex) {
            throw new IllegalArgumentException("Not JSON: " + ex.getMessage());
        }
        JSONArray values = root.optJSONArray("values");
        if (values == null) {
            throw new IllegalArgumentException(root.has("item")
                    ? "This is a Postman COLLECTION — use Import… ▸ Postman Collection…"
                    : "Not a Postman environment file — expected {name, values:[…]}.");
        }
        String name = root.optString("name", "").isBlank()
                ? "Postman environment" : root.getString("name");
        Map<String, String> out = new LinkedHashMap<>();
        List<String> notes = new ArrayList<>();
        java.util.Set<String> secrets = new java.util.LinkedHashSet<>();
        int disabled = 0;
        for (int i = 0; i < values.length(); i++) {
            JSONObject v = values.optJSONObject(i);
            if (v == null || v.optString("key", "").isBlank()) {
                continue;
            }
            if (!v.optBoolean("enabled", true)) {
                disabled++;
                continue;
            }
            String key = v.getString("key");
            if ("secret".equals(v.optString("type"))) {
                secrets.add(key);
            }
            out.put(key, v.optString("value", ""));
        }
        if (disabled > 0) {
            notes.add(Bundle.PostmanCodec_disabledSkipped(disabled));
        }
        if (out.isEmpty()) {
            throw new IllegalArgumentException("No importable values in this environment.");
        }
        return new ImportedEnvironment(name, out, secrets, notes);
    }

    /** Depth-first over items; folders contribute their name as a prefix. */
    private static void walk(JSONArray items, String prefix, JSONObject inheritedAuth, Walk w) {
        if (items == null) {
            return;
        }
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item == null) {
                continue;
            }
            if (item.has("item")) { // a folder
                String folder = item.optString("name", "").trim();
                String next = folder.isEmpty() ? prefix
                        : prefix.isEmpty() ? folder : prefix + " / " + folder;
                sharedScripts(item.optJSONArray("event"), next, w);
                JSONObject folderAuth = item.optJSONObject("auth");
                walk(item.optJSONArray("item"), next,
                        folderAuth != null ? folderAuth : inheritedAuth, w);
                continue;
            }
            if (!item.has("request")) {
                continue;
            }
            w.requests.add(request(item, prefix, inheritedAuth, w));
            JSONArray examples = item.optJSONArray("response");
            if (examples != null) {
                w.examples += examples.length();
            }
        }
    }

    private static ApiModel.Request request(JSONObject item, String prefix,
            JSONObject inheritedAuth, Walk w) {
        ApiModel.Request r = new ApiModel.Request();
        Object raw = item.get("request");
        JSONObject req = raw instanceof JSONObject o ? o : null;
        Object url = req == null ? raw : req.opt("url");

        // the name first: every note about this request says whose it is.
        // A name the user gave arrives whole (it was cut at 48 characters);
        // only a name MADE here, from the URL, is kept short: ImportedNames,
        // the rule every importer shares.
        String own = ImportedNames.of(item.optString("name", ""),
                PATH_VARIABLE.matcher(rawUrl(url).replaceFirst("\\?.*$", ""))
                        .replaceAll("{{$1}}").replaceFirst("^https?://", ""));
        r.name = prefix.isEmpty() ? own : prefix + " / " + own;

        if (req == null) { // the string shorthand: "request": "https://…"
            r.method = "GET";
            url(url, r, w);
        } else {
            r.method = req.optString("method", "GET").toUpperCase(Locale.ROOT);
            url(url, r, w);
            List<JSONObject> authorization = headers(req.optJSONArray("header"), r);
            JSONObject auth = req.optJSONObject("auth");
            auth(auth != null ? auth : inheritedAuth, r, w);
            authorizationHeaders(authorization, r, w);
            body(req.optJSONObject("body"), r, w);
        }
        scripts(item.optJSONArray("event"), r, w);
        return r;
    }

    private static String rawUrl(Object url) {
        if (url instanceof String s) {
            return s;
        }
        return url instanceof JSONObject u ? u.optString("raw", "") : "";
    }

    private static final Pattern PATH_VARIABLE = Pattern.compile("(?<=/):([A-Za-z_][A-Za-z0-9_]*)");

    /**
     * Postman's {@code /users/:id} path variables become {@code {{id}}} —
     * API Studio's own syntax — and the value Postman kept beside the URL
     * ({@code url.variable}) becomes the variable {@code id}. It was never
     * read before, so every such request reached Send as a literal
     * {@code {{id}}}.
     *
     * <p>A path variable is the request's own; an API Studio variable is
     * shared. So the first value seen for a name wins it, and a request
     * whose value differs from what {@code {{name}}} already holds (another
     * request's, or a collection variable of the same name) gets its value
     * written into its URL instead — exactly the bytes Postman sent — with a
     * note. A value that is itself {@code {{other}}} is written in the same
     * way: variables resolve once, not through each other. Ports
     * ({@code host:8080}) are untouched: the rewrite only fires on a colon
     * directly after a slash.
     */
    private static String pathVars(String url, JSONArray declared, ApiModel.Request r, Walk w) {
        Map<String, String> values = new LinkedHashMap<>();
        if (declared != null) {
            for (int i = 0; i < declared.length(); i++) {
                JSONObject v = declared.optJSONObject(i);
                if (v != null && !v.optString("key", "").isBlank()) {
                    values.put(v.getString("key"), v.optString("value", ""));
                }
            }
        }
        Matcher m = PATH_VARIABLE.matcher(url);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String name = m.group(1);
            String value = values.getOrDefault(name, "");
            String replacement = "{{" + name + "}}";
            if (value.isEmpty()) {
                if (!w.variables.containsKey(name)) {
                    w.notes.add(Bundle.PostmanCodec_pathVariableEmpty(r.name, name));
                }
            } else if (value.contains("{{")) {
                replacement = value;
            } else {
                String had = w.variables.putIfAbsent(name, value);
                if (had != null && !had.equals(value)) {
                    if (CredentialNames.looksLikeCredential(name)) {
                        // a credential is not written into a URL in the
                        // file: it gets a variable of its own, which the
                        // name makes a secret
                        String own = ownVariable(w, name + "_2", value);
                        w.secrets.add(own);
                        replacement = "{{" + own + "}}";
                        w.notes.add(Bundle.PostmanCodec_pathVariableOwn(r.name, name, own));
                    } else {
                        replacement = value;
                        w.notes.add(Bundle.PostmanCodec_pathVariableInlined(r.name, name));
                    }
                }
            }
            m.appendReplacement(out, Matcher.quoteReplacement(replacement));
        }
        m.appendTail(out);
        return out.toString();
    }

    private static void url(Object url, ApiModel.Request r, Walk w) {
        if (url instanceof String s) {
            splitQuery(pathVars(s, null, r, w), r, null);
            return;
        }
        if (!(url instanceof JSONObject u)) {
            return;
        }
        splitQuery(pathVars(u.optString("raw", ""), u.optJSONArray("variable"), r, w),
                r, u.optJSONArray("query"));
    }

    /** The query string moves off the URL into the params grid, keeping
     *  Postman's per-param enabled/disabled state when it's declared. */
    private static void splitQuery(String raw, ApiModel.Request r, JSONArray query) {
        int q = raw.indexOf('?');
        r.url = q < 0 ? raw : raw.substring(0, q);
        if (query != null) {
            for (int i = 0; i < query.length(); i++) {
                JSONObject p = query.optJSONObject(i);
                if (p == null || !p.has("key")) {
                    continue;
                }
                Pair pair = new Pair(p.getString("key"), p.optString("value", ""));
                pair.enabled = !p.optBoolean("disabled", false);
                r.params.add(pair);
            }
            return;
        }
        if (q < 0) {
            return;
        }
        for (String part : raw.substring(q + 1).split("&")) {
            if (part.isBlank()) {
                continue;
            }
            int eq = part.indexOf('=');
            r.params.add(eq < 0 ? new Pair(part, "")
                    : new Pair(part.substring(0, eq), part.substring(eq + 1)));
        }
    }

    /**
     * Every header row but {@code Authorization}, which is returned for
     * {@link #authorizationHeaders}: what happens to it depends on the auth
     * the request resolves to, and that is read next.
     */
    private static List<JSONObject> headers(JSONArray headers, ApiModel.Request r) {
        List<JSONObject> authorization = new ArrayList<>();
        if (headers == null) {
            return authorization;
        }
        for (int i = 0; i < headers.length(); i++) {
            JSONObject h = headers.optJSONObject(i);
            if (h == null || h.optString("key", "").isBlank()) {
                continue;
            }
            if (AuthorizationHeader.is(h.getString("key"))) {
                authorization.add(h);
                continue;
            }
            Pair pair = new Pair(h.getString("key"), h.optString("value", ""));
            pair.enabled = !h.optBoolean("disabled", false);
            r.headers.add(pair);
        }
        return authorization;
    }

    /**
     * The secrets law for a credential typed on Postman's Headers tab
     * (it used to become a plain row in the committable file):
     * <ul>
     * <li>switched off: not imported, and said — it was not being sent, and
     *     its value has no business in the file;</li>
     * <li>the request already resolved to Bearer/Basic from its Authorization
     *     tab: that wins, as in Postman, and the row is not imported;</li>
     * <li>{@code Bearer …} / {@code Basic …}: lifted into the keychain-backed
     *     Auth field by the lift every importer shares;</li>
     * <li>anything else ({@code Token …}, a signature, a bare
     *     {@code {{variable}}}): the Auth field cannot hold it, so the row
     *     stays — the request must still work — and the note names the
     *     request.</li>
     * </ul>
     */
    private static void authorizationHeaders(List<JSONObject> rows, ApiModel.Request r, Walk w) {
        for (JSONObject h : rows) {
            String value = h.optString("value", "");
            if (h.optBoolean("disabled", false)) {
                w.secretNotes.add(Bundle.PostmanCodec_authorizationOff(r.name));
            } else if (r.authType != AuthType.NONE) {
                w.secretNotes.add(Bundle.PostmanCodec_authorizationSuperseded(r.name));
            } else if (!AuthorizationHeader.lift(r, value.trim())) {
                r.headers.add(new Pair(h.getString("key"), value));
                w.secretNotes.add(Bundle.PostmanCodec_authorizationKept(r.name));
            }
        }
    }

    /**
     * The secrets law at import time: bearer/basic go to the keychain-backed
     * Auth field. An apikey is a header or query row, and a row has no
     * keychain slot, so the row sends a SECRET VARIABLE and the key itself
     * goes where every secret variable's value goes ({@link ImportMerge}):
     * the keychain. It was written into the row as plain text, with a note
     * saying so, when a variable had nowhere else to be kept.
     */
    private static void auth(JSONObject auth, ApiModel.Request r, Walk w) {
        List<String> notes = w.notes;
        if (auth == null) {
            return;
        }
        String type = auth.optString("type", "noauth");
        switch (type) {
            case "noauth" -> {
            }
            case "bearer" -> {
                String token = authValue(auth, "bearer", "token");
                if (!token.isEmpty()) {
                    r.authType = AuthType.BEARER;
                    r.authToken = token;
                }
            }
            case "basic" -> {
                String user = authValue(auth, "basic", "username");
                String pass = authValue(auth, "basic", "password");
                if (!user.isEmpty() || !pass.isEmpty()) {
                    r.authType = AuthType.BASIC;
                    r.authToken = user + ":" + pass;
                }
            }
            case "apikey" -> {
                String key = authValue(auth, "apikey", "key");
                String value = authValue(auth, "apikey", "value");
                if (key.isEmpty()) {
                    return;
                }
                String sent = value;
                List<String> named = Variables.referenced(value);
                if (!named.isEmpty()) {
                    // already a variable: whatever it is called, it is this
                    // request's API key, so it is a secret
                    w.secrets.addAll(named);
                } else {
                    String variable = ownVariable(w, VARIABLE_NAME.matcher(key).matches() ? key : "api_key", value);
                    w.secrets.add(variable);
                    sent = "{{" + variable + "}}";
                    note(notes, Bundle.PostmanCodec_apiKeyAsSecret(key, variable));
                }
                if ("query".equals(authValue(auth, "apikey", "in"))) {
                    r.params.add(new Pair(key, sent));
                } else {
                    r.headers.add(new Pair(key, sent));
                }
            }
            case "oauth2" -> oauth2(auth, r, w);
            default -> note(notes, Bundle.PostmanCodec_authTypeNotImported(type));
        }
    }

    /** What is not written out is what Postman's own dialog starts with: a person, and the header. */
    private static void oauth2(JSONObject auth, ApiModel.Request r, Walk w) {
        String grant = authValue(auth, "oauth2", "grant_type").replace("_with_pkce", "");
        grant = grant.isEmpty() ? "authorization_code" : grant;
        if (!w.signIns.known(grant, "authorization_code", "client_credentials")) {
            return;
        }
        String token = w.signIns.token(new ImportedSignIns.Written(grant.equals("authorization_code"),
                authValue(auth, "oauth2", "authUrl"), authValue(auth, "oauth2", "accessTokenUrl"),
                authValue(auth, "oauth2", "clientId"), authValue(auth, "oauth2", "clientSecret"),
                authValue(auth, "oauth2", "scope"), authValue(auth, "oauth2", "redirect_uri"),
                !"body".equals(authValue(auth, "oauth2", "client_authentication"))));
        List<String> extras = new ArrayList<>();
        for (String name : new String[]{"audience", "resource"}) {
            if (!authValue(auth, "oauth2", name).isBlank()) {
                extras.add(name);
            }
        }
        for (String rows : new String[]{"authRequestParams", "tokenRequestParams"}) {
            JSONArray written = array(authValue(auth, "oauth2", rows));
            for (int i = 0; i < written.length(); i++) {
                JSONObject row = written.optJSONObject(i);
                if (row != null && row.optBoolean("enabled", true) && !row.optString("key").isBlank()) {
                    extras.add(row.optString("key").trim());
                }
            }
        }
        w.signIns.leftOut(extras);
        if ("queryParams".equals(authValue(auth, "oauth2", "addTokenTo"))) {
            r.params.add(new Pair("access_token", token));
        } else {
            r.authType = AuthType.BEARER;
            r.authToken = token;
        }
    }

    private static JSONArray array(String written) {
        try {
            return written.isBlank() ? new JSONArray() : new JSONArray(written);
        } catch (org.json.JSONException notOne) {
            return new JSONArray();
        }
    }

    /** What a {@code {{variable}}} may be called and still be found by {@link Variables}. */
    private static final Pattern VARIABLE_NAME = Pattern.compile("[^{}\\s]{1,64}");

    /**
     * A collection variable for {@code value}: {@code base} when that name
     * is free or already holds this value, otherwise {@code base_2},
     * {@code base_3}… so two requests with two different keys under one
     * header name each keep their own.
     */
    private static String ownVariable(Walk w, String base, String value) {
        String name = base;
        for (int n = 2; n < 1_000; n++) {
            String had = w.variables.putIfAbsent(name, value);
            if (had == null || had.equals(value)) {
                return name;
            }
            name = base + "_" + n;
        }
        w.variables.put(name, value);
        return name;
    }

    /** v2.1 stores auth params as [{key,value}] arrays; v2.0 as an object. */
    private static String authValue(JSONObject auth, String section, String key) {
        Object sec = auth.opt(section);
        if (sec instanceof JSONArray a) {
            for (int i = 0; i < a.length(); i++) {
                JSONObject e = a.optJSONObject(i);
                if (e != null && key.equals(e.optString("key"))) {
                    return e.optString("value", "");
                }
            }
            return "";
        }
        if (sec instanceof JSONObject o) {
            return o.optString(key, "");
        }
        return "";
    }

    /** What Postman sends as Content-Type for each raw-body language. */
    private static final Map<String, String> RAW_LANGUAGE_TYPES = Map.of(
            "json", "application/json",
            "xml", "application/xml",
            "html", "text/html",
            "text", "text/plain",
            "javascript", "application/javascript");

    private static boolean hasContentType(ApiModel.Request r) {
        return r.headers.stream().anyMatch(h -> "Content-Type".equalsIgnoreCase(h.name));
    }

    private static void body(JSONObject body, ApiModel.Request r, Walk w) {
        if (body == null) {
            return;
        }
        switch (body.optString("mode", "")) {
            case "raw" -> {
                r.body = body.optString("raw", "");
                JSONObject options = body.optJSONObject("options");
                JSONObject rawOpt = options != null ? options.optJSONObject("raw") : null;
                // Postman adds the header itself at send time from the
                // language picker, so the export carries none: without this
                // an XML body arrived with no Content-Type at all
                String type = rawOpt == null ? null
                        : RAW_LANGUAGE_TYPES.get(rawOpt.optString("language"));
                if (type != null && !hasContentType(r)) {
                    r.headers.add(new Pair("Content-Type", type));
                }
            }
            case "urlencoded" -> {
                JSONArray fields = body.optJSONArray("urlencoded");
                StringBuilder sb = new StringBuilder();
                int off = 0;
                if (fields != null) {
                    for (int i = 0; i < fields.length(); i++) {
                        JSONObject f = fields.optJSONObject(i);
                        if (f == null || !f.has("key")) {
                            continue;
                        }
                        if (f.optBoolean("disabled", false)) {
                            off++;
                            continue;
                        }
                        if (sb.length() > 0) {
                            sb.append('&');
                        }
                        sb.append(f.getString("key")).append('=')
                                .append(f.optString("value", ""));
                    }
                }
                r.body = sb.toString();
                if (off > 0) {
                    w.notes.add(Bundle.PostmanCodec_disabledFormFields(r.name, off));
                }
                if (!hasContentType(r)) {
                    r.headers.add(new Pair("Content-Type",
                            "application/x-www-form-urlencoded"));
                }
            }
            case "graphql" -> {
                JSONObject gql = body.optJSONObject("graphql");
                if (gql != null) {
                    // send exactly what Postman sends: a JSON envelope
                    JSONObject envelope = new JSONObject()
                            .put("query", gql.optString("query", ""));
                    String vars = gql.optString("variables", "");
                    if (!vars.isBlank()) {
                        try {
                            envelope.put("variables", new JSONObject(vars));
                        } catch (JSONException notJson) {
                            envelope.put("variables", vars);
                        }
                    }
                    r.body = envelope.toString(2);
                    if (!hasContentType(r)) {
                        r.headers.add(new Pair("Content-Type", "application/json"));
                    }
                }
            }
            case "formdata" -> {
                List<ApiModel.Part> form = new ArrayList<>();
                JSONArray fields = body.optJSONArray("formdata");
                for (int i = 0; fields != null && i < fields.length(); i++) {
                    JSONObject f = fields.optJSONObject(i);
                    if (f == null || f.optString("key", "").isBlank()) {
                        continue;
                    }
                    boolean file = "file".equals(f.optString("type"));
                    // one row can hold several files; Postman sends a part for each, all under the row's key
                    JSONArray several = file ? f.optJSONArray("src") : null;
                    int count = several == null || several.isEmpty() ? 1 : several.length();
                    for (int n = 0; n < count; n++) {
                        ApiModel.Part p = new ApiModel.Part(f.optString("key"), !file ? f.optString("value", "")
                                : several != null ? several.optString(n, "") : f.isNull("src") ? "" : f.optString("src"), file);
                        p.enabled = !f.optBoolean("disabled", false);
                        p.type = f.optString("contentType", "");
                        form.add(p);
                    }
                }
                FormBody.use(r, form);
            }
            case "file" -> {
                JSONObject file = body.optJSONObject("file");
                String src = file != null && file.opt("src") instanceof String path ? path : "";
                FormBody.useFile(r, src);
                if (src.isBlank()) {
                    note(w.notes, Bundle.PostmanCodec_fileBodyNotImported(r.method, r.url));
                }
            }
            default -> {
            }
        }
    }

    /** A script's source: {@code exec} is an array of lines in v2.1, one string in older exports. */
    private static String source(JSONObject event) {
        JSONObject script = event == null ? null : event.optJSONObject("script");
        Object exec = script == null ? null : script.opt("exec");
        if (exec instanceof JSONArray lines) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < lines.length(); i++) {
                sb.append(lines.optString(i, "")).append('\n');
            }
            return sb.toString();
        }
        return exec instanceof String s ? s : "";
    }

    /**
     * A request's own scripts. A test script goes through
     * {@link PostmanChecks}: what it translates lands on the Tests tab,
     * what it does not is counted under this request's name. A pre-request
     * script has no equivalent here at all and is named.
     */
    private static void scripts(JSONArray events, ApiModel.Request r, Walk w) {
        if (events == null) {
            return;
        }
        for (int i = 0; i < events.length(); i++) {
            JSONObject e = events.optJSONObject(i);
            String src = source(e);
            if (src.isBlank()) {
                continue;
            }
            if (!"test".equals(e.optString("listen"))) {
                w.scriptNotes.add(Bundle.PostmanCodec_preRequestNotRun(r.name));
                continue;
            }
            PostmanChecks.Result got = PostmanChecks.translate(src, w.variables.keySet());
            r.tests.addAll(got.assertions());
            r.keeps.addAll(got.keeps());
            w.keeps += got.keeps().size();
            w.translated += got.translated();
            w.checks += got.checks();
            if (got.untranslated() > 0) {
                w.scriptNotes.add(Bundle.PostmanCodec_checksNotTranslated(r.name, got.untranslated()));
            } else if (got.leftover()) {
                w.scriptNotes.add(Bundle.PostmanCodec_scriptCodeNotRun(r.name));
            }
        }
    }

    /**
     * Scripts set on a folder or on the collection itself: Postman runs
     * them around every request inside. None is translated — one row would
     * have to be copied onto every request beneath it, and the script's
     * author never wrote that — so each is named where it sat. Their checks
     * still count toward the total, so "N of M translated" does not flatter.
     * (The collection's own scripts used not to be counted at all.)
     */
    private static void sharedScripts(JSONArray events, String owner, Walk w) {
        if (events == null) {
            return;
        }
        int scripts = 0;
        for (int i = 0; i < events.length(); i++) {
            JSONObject e = events.optJSONObject(i);
            String src = source(e);
            if (src.isBlank()) {
                continue;
            }
            scripts++;
            if ("test".equals(e.optString("listen"))) {
                w.checks += PostmanChecks.countChecks(src, 0);
            }
        }
        if (scripts > 0) {
            w.scriptNotes.add(Bundle.PostmanCodec_sharedScriptsNotRun(owner, scripts));
        }
    }

    /**
     * How many descriptions the export carries (collection, folder,
     * request, and the per-row ones on headers, params and variables). The
     * model has nowhere to put one. Saved response examples are counted on
     * their own and not looked inside.
     */
    private static int descriptions(Object node) {
        int n = 0;
        if (node instanceof JSONObject o) {
            for (String key : o.keySet()) {
                Object v = o.get(key);
                if ("description".equals(key)) {
                    String words = v instanceof JSONObject d ? d.optString("content", "")
                            : v instanceof String s ? s : "";
                    n += words.isBlank() ? 0 : 1;
                } else if (!"response".equals(key)) {
                    n += descriptions(v);
                }
            }
        } else if (node instanceof JSONArray a) {
            for (int i = 0; i < a.length(); i++) {
                n += descriptions(a.get(i));
            }
        }
        return n;
    }

    private static void note(List<String> notes, String note) {
        if (!notes.contains(note)) {
            notes.add(note);
        }
    }
}
