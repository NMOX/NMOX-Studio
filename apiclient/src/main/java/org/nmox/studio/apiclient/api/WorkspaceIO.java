package org.nmox.studio.apiclient.api;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;
import org.nmox.studio.apiclient.model.ApiModel.Assertion;
import org.nmox.studio.apiclient.model.ApiModel.Keep;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Collection;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Pair;
import org.nmox.studio.apiclient.model.ApiModel.Part;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.model.ApiModel.SignIn;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;
import org.nmox.studio.apiclient.model.SendHistory;
import org.nmox.studio.core.util.AtomicFiles;

/**
 * Reads and writes the workspace as {@code .nmoxapi.json} beside the
 * project - the file is meant to be committed and shared, so it carries
 * no secret this module knows to be one: a request's auth token is in the
 * OS keychain (v1.97.0), and so is the value of a variable marked secret,
 * of which the file records the name ({@link SecretVariables}). A PLAIN
 * variable is written as typed, whatever it holds; the window says which
 * plain variables are named like credentials.
 *
 * <p>Since 3.4 the file holds only what a team means to share —
 * collections and environments. One person's state (the send history and
 * the active environment) is written by {@link #personalJson} into
 * {@code core.util.PersonalState}, outside the project.
 */
public final class WorkspaceIO {

    public static final String FILENAME = ".nmoxapi.json";

    /** The studio key this workspace's per-person document is filed under. */
    public static final String PERSONAL_STUDIO = "api";

    /**
     * The {@code version} this build writes. A file whose version is higher
     * came from a newer NMOX Studio and binds read-only (3.4): a newer
     * version may add a FIELD this one does not know, and the parse keeps
     * only what it knows, so the next save would drop that field for
     * everyone who shares the file — a teammate's request descriptions and
     * retry counts, gone on a Send.
     */
    public static final int FORMAT_VERSION = 6;

    /** What a workspace with a request whose body is one file, and none that signs in, is written as. */
    static final int FILES_VERSION = 5;

    /** What a workspace with a request that keeps a value, and none whose body is a file, is written as. */
    static final int KEEPS_VERSION = 4;

    /** What a workspace with a form, and no request that keeps a value, is written as. */
    static final int FORMS_VERSION = 3;

    /** What a workspace with a secret variable and no form is written as. */
    static final int SECRETS_VERSION = 2;

    /**
     * The version a workspace with no secret variable is written as: the
     * one every release since 3.4 reads and writes. Version 2 added two
     * fields to an environment, {@code id} and {@code secrets}, and a
     * release that does not know them would drop both on its next save, so
     * a file that HAS a secret variable says 2 and an older release binds
     * it read-only. A file without one stays byte for byte what it was, so
     * a team does not have to upgrade together for a feature it is not
     * using. Version 3 added a request's form, version 4 the values a
     * request keeps, version 5 a body that is one file and version 6 a
     * request for an OAuth 2 token, and a file with one says so for the
     * same reason.
     */
    public static final int PLAIN_VERSION = 1;

    /** The version this workspace must be written as: the lowest that loses nothing. */
    static int versionFor(Workspace w) {
        if (anyRequest(w, r -> r.signsIn || signInJson(r.signIn) != null)) {
            return FORMAT_VERSION;
        }
        if (anyRequest(w, r -> r.sendsFile || !blank(r.bodyFile.value))) {
            return FILES_VERSION;
        }
        if (anyRequest(w, r -> !r.keeps.isEmpty())) {
            return KEEPS_VERSION;
        }
        if (hasForm(w)) {
            return FORMS_VERSION;
        }
        for (Environment e : w.environments) {
            if (!e.secrets.isEmpty()) {
                return SECRETS_VERSION;
            }
        }
        return PLAIN_VERSION;
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    private static boolean hasForm(Workspace w) {
        return anyRequest(w, r -> r.sendsForm || !r.form.isEmpty());
    }

    private static boolean anyRequest(Workspace w, java.util.function.Predicate<Request> holds) {
        return w.collections.stream().flatMap(c -> c.requests.stream()).anyMatch(holds);
    }

    private static final java.util.logging.Logger LOG =
            java.util.logging.Logger.getLogger(WorkspaceIO.class.getName());

    private WorkspaceIO() {
    }

    /**
     * The SHARED file: collections and environments, the things a team
     * means to share. Since 3.4 it no longer carries the send history or
     * the active environment — both are one person's state, both were
     * rewritten on every Send and every pick, and so every merge of
     * {@code .nmoxapi.json} between two people conflicted over state
     * neither meant to share. They live in {@link #personalJson} now; a
     * file written before 3.4 still has them and {@link #fromJson} still
     * reads them once, so the first load migrates.
     */
    public static String toJson(Workspace w) {
        JSONObject root = new JSONObject();
        root.put("version", versionFor(w));

        JSONArray cols = new JSONArray();
        for (Collection c : w.collections) {
            JSONObject cj = new JSONObject();
            cj.put("name", c.name);
            JSONArray reqs = new JSONArray();
            for (Request r : c.requests) {
                reqs.put(requestJson(r));
            }
            cj.put("requests", reqs);
            cols.put(cj);
        }
        root.put("collections", cols);

        JSONArray envs = new JSONArray();
        for (Environment e : w.environments) {
            JSONObject ej = new JSONObject();
            ej.put("name", e.name);
            // A secret variable is a NAME here and nothing else: its value
            // is in the OS keychain (SecretVariables). The model has no
            // field for the value, and a name the model somehow holds both
            // ways is written as the secret it is marked, without the value.
            Map<String, String> plain = new LinkedHashMap<>(e.variables);
            plain.keySet().removeAll(e.secrets);
            ej.put("variables", new JSONObject(plain));
            if (!e.secrets.isEmpty()) {
                ej.put("id", e.id);
                ej.put("secrets", new JSONArray(e.secrets));
            }
            envs.put(ej);
        }
        root.put("environments", envs);
        return root.toString(2);
    }

    /**
     * One person's state about this workspace (3.4): the active environment
     * and the send history. Written to {@code core.util.PersonalState},
     * never into the committed file.
     */
    public static String personalJson(Workspace w) {
        JSONObject root = new JSONObject();
        root.put("version", 1);
        root.put("activeEnvironment", w.activeEnvironment == null ? "" : w.activeEnvironment);
        if (!w.credentialsSaid.isEmpty()) {
            // names only: which plain variables this person was already
            // told look like credentials (SecretVariables.plainCredentials)
            root.put("credentialsSaid", new JSONArray(w.credentialsSaid));
        }
        JSONArray history = historyJson(w.history);
        root.put("history", history);
        String doc = root.toString(2);
        // The document must fit the cap it is read back with
        // (PersonalState.MAX_BYTES): fifty sends with a 24 KB body made 1.2 MB,
        // the next load read nothing and the next save made the loss
        // permanent. The OLDEST rows go first (the list is newest-first); a
        // row too large to fit even alone is not kept at all.
        while (!org.nmox.studio.core.util.PersonalState.fits(doc) && history.length() > 0) {
            history.remove(history.length() - 1);
            doc = root.toString(2);
        }
        return doc;
    }

    /**
     * Applies a {@link #personalJson} document over a loaded workspace: its
     * active environment and history replace whatever the shared file
     * carried (a pre-3.4 file's legacy copy). A document that does not
     * parse changes nothing — it is ours, it is small, and the next save
     * rewrites it.
     */
    public static void applyPersonal(Workspace w, String personal) {
        if (w == null || personal == null || personal.isBlank()) {
            return;
        }
        JSONObject root;
        try {
            root = new JSONObject(personal);
        } catch (RuntimeException malformed) {
            LOG.log(java.util.logging.Level.WARNING,
                    "Ignoring an unreadable personal API Studio state ({0})", malformed.getMessage());
            return;
        }
        w.activeEnvironment = root.optString("activeEnvironment", "");
        w.credentialsSaid.clear();
        JSONArray said = root.optJSONArray("credentialsSaid");
        if (said != null) {
            for (int i = 0; i < said.length(); i++) {
                if (said.opt(i) instanceof String name) {
                    w.credentialsSaid.add(name);
                }
            }
        }
        w.history.clear();
        readHistory(root.optJSONArray("history"), w.history);
    }

    /**
     * A {@link #personalJson} document with one more send on top: for a
     * project no window shows any more, whose document is on the disk only.
     *
     * @param personal what the disk has, or null when there is none yet or it cannot be read
     * @param held     the document as the window last held it, which counts only then
     */
    public static String withSend(String personal, String held, SendHistory.Entry sent) {
        Workspace w = new Workspace();
        applyPersonal(w, held);
        applyPersonal(w, personal);
        SendHistory.record(w.history, sent);
        return personalJson(w);
    }

    // send history (v1.197.0): AUTHORED fields + outcome only. The Entry
    // type has no token field, so the secrets law holds by construction —
    // this loop cannot write what the model cannot hold.
    private static JSONArray historyJson(List<SendHistory.Entry> history) {
        JSONArray hist = new JSONArray();
        for (SendHistory.Entry e : history) {
            JSONObject hj = new JSONObject();
            hj.put("timestamp", e.timestamp);
            hj.put("name", e.name);
            hj.put("method", e.method);
            hj.put("url", e.url);
            hj.put("body", e.body);
            putForm(hj, e.form, e.sendsForm);
            putFile(hj, e.bodyFile, e.sendsFile);
            putSignIn(hj, e.signIn, e.signsIn);
            hj.put("authType", e.authType.name());
            hj.put("params", pairsJson(e.params));
            hj.put("headers", pairsJson(e.headers));
            hj.put("status", e.status);
            hj.put("durationMs", e.durationMs);
            hist.put(hj);
        }
        return hist;
    }

    /** What a request sends, as written: no checks, no kept rows, and like the file no token. */
    static String sent(Request r) {
        JSONObject json = requestJson(r);
        json.remove("tests");
        json.remove("keep");
        return json.toString();
    }

    private static JSONObject requestJson(Request r) {
        JSONObject rj = new JSONObject();
        rj.put("id", r.id);
        rj.put("name", r.name);
        rj.put("method", r.method);
        rj.put("url", r.url);
        rj.put("body", r.body);
        putForm(rj, r.form, r.sendsForm);
        putFile(rj, r.bodyFile, r.sendsFile);
        putSignIn(rj, r.signIn, r.signsIn);
        rj.put("authType", r.authType.name());
        // authToken is DELIBERATELY not serialized (v1.97.0): the secret
        // lives in the OS keychain via ApiSecrets, keyed by r.id. The
        // TopComponent pushes it there on save.
        rj.put("params", pairsJson(r.params));
        rj.put("headers", pairsJson(r.headers));
        JSONArray tests = new JSONArray();
        for (Assertion a : r.tests) {
            tests.put(new JSONObject().put("kind", a.kind.name()).put("target", a.target));
        }
        rj.put("tests", tests);
        if (!r.keeps.isEmpty()) {
            JSONArray keeps = new JSONArray();
            for (Keep k : r.keeps) {
                keeps.put(new JSONObject().put("name", k.name).put("from", k.from)
                        .put("header", k.header).put("enabled", k.enabled));
            }
            rj.put("keep", keeps);
        }
        return rj;
    }

    /** The form's rows, only where there are any: a request without one reads as it always did. */
    private static void putForm(JSONObject into, List<Part> form, boolean sendsForm) {
        if (form.isEmpty() && !sendsForm) {
            return;
        }
        JSONArray rows = new JSONArray();
        for (Part p : form) {
            JSONObject row = new JSONObject().put("name", p.name == null ? "" : p.name)
                    .put("value", p.value == null ? "" : p.value)
                    .put("enabled", p.enabled).put("file", p.file);
            if (p.type != null && !p.type.isBlank()) {
                row.put("type", p.type);
            }
            rows.put(row);
        }
        into.put("form", rows).put("sendsForm", sendsForm);
    }

    /** The path of the file that is the body, only where there is one. */
    private static void putFile(JSONObject into, Part file, boolean sendsFile) {
        if (sendsFile || !blank(file.value)) {
            into.put("bodyFile", file.value == null ? "" : file.value).put("sendsFile", sendsFile);
        }
    }

    /** The fields of a sign-in that say something, or null when none does. */
    private static JSONObject signInJson(SignIn s) {
        JSONObject out = new JSONObject();
        String[][] fields = {{"address", s.address}, {"clientId", s.clientId}, {"secretVariable", s.secretVariable},
            {"scope", s.scope}, {"redirect", s.redirect}};
        for (String[] f : fields) {
            if (!blank(f[1])) {
                out.put(f[0], f[1]);
            }
        }
        return out.isEmpty() ? null : out.put("browser", s.browser);
    }

    private static void putSignIn(JSONObject into, SignIn s, boolean signsIn) {
        JSONObject fields = signInJson(s);
        if (signsIn || fields != null) {
            into.put("signIn", fields == null ? new JSONObject().put("browser", s.browser) : fields).put("signsIn", signsIn);
        }
    }

    private static SignIn readSignIn(JSONObject from) {
        SignIn s = new SignIn();
        JSONObject f = from.optJSONObject("signIn");
        if (f != null) {
            s.browser = f.optBoolean("browser", true);
            s.address = f.optString("address", "");
            s.clientId = f.optString("clientId", "");
            s.secretVariable = f.optString("secretVariable", "");
            s.scope = f.optString("scope", "");
            s.redirect = f.optString("redirect", "");
        }
        return s;
    }

    /** What is not a row of a form is skipped: a merge or a hand can leave the field in any shape. */
    private static boolean readForm(JSONObject from, List<Part> into) {
        JSONArray rows = from.optJSONArray("form");
        for (int i = 0; rows != null && i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row != null) {
                Part p = new Part(row.optString("name", ""), row.optString("value", ""), row.optBoolean("file", false));
                p.enabled = row.optBoolean("enabled", true);
                p.type = row.optString("type", "");
                into.add(p);
            }
        }
        return from.optBoolean("sendsForm", false);
    }

    private static JSONArray pairsJson(List<Pair> pairs) {
        JSONArray arr = new JSONArray();
        for (Pair p : pairs) {
            arr.put(new JSONObject().put("name", p.name == null ? "" : p.name)
                    .put("value", p.value == null ? "" : p.value)
                    .put("enabled", p.enabled));
        }
        return arr;
    }

    public static Workspace fromJson(String json) {
        return parse(json, new ArrayList<>());
    }

    /**
     * The parse, noting in {@code newer} every value this version does not
     * know (an auth type or an assertion kind a newer NMOX Studio wrote).
     * Each is kept in memory as best the model can, but a workspace with
     * any at all must be bound read-only: the next save would drop them for
     * everyone who shares the file (3.4).
     */
    static Workspace parse(String json, List<String> newer) {
        Workspace w = new Workspace();
        JSONObject root = new JSONObject(json);
        int version = root.optInt("version", FORMAT_VERSION);
        if (version > FORMAT_VERSION) {
            // a newer NMOX Studio wrote this file (3.4): what it added cannot
            // be told from what it kept, so none of it is saved over
            newer.add("version " + version);
        }
        // legacy per-person field: read so a pre-3.4 file migrates
        w.activeEnvironment = root.optString("activeEnvironment", "");
        JSONArray cols = root.optJSONArray("collections");
        if (cols != null) {
            for (int i = 0; i < cols.length(); i++) {
                w.collections.add(collection(cols.getJSONObject(i), newer));
            }
        }
        JSONArray envs = root.optJSONArray("environments");
        List<String> writtenIds = new ArrayList<>();
        if (envs != null) {
            for (int i = 0; i < envs.length(); i++) {
                w.environments.add(environment(envs.getJSONObject(i)));
                writtenIds.add(envs.getJSONObject(i).optString("id", ""));
            }
        }
        // legacy per-person field, as above
        readHistory(root.optJSONArray("history"), w.history);
        healDuplicateIds(w);
        // `secrets` is read whatever the version says. A file that has
        // them and says 1 (a merge of an older side with a newer one), or
        // whose environment's id had to be minted here, is written back
        // by the window: see Workspace.rewriteSecrets.
        for (int i = 0; i < w.environments.size(); i++) {
            Environment e = w.environments.get(i);
            if (!e.secrets.isEmpty() && version <= FORMAT_VERSION
                    && (version < SECRETS_VERSION || !e.id.equals(writtenIds.get(i)))) {
                w.rewriteSecrets = true;
            }
        }
        if (version < versionFor(w) && versionFor(w) >= FORMS_VERSION) {
            w.rewriteSecrets = true;
        }
        return w;
    }

    /** What an environment id may be: what this build mints, and nothing a slot could be confused by. */
    private static final java.util.regex.Pattern ENVIRONMENT_ID =
            java.util.regex.Pattern.compile("[A-Za-z0-9-]{1,64}");

    /**
     * One environment, healed as it is read (the v2.9.0 law). The
     * {@code secrets} marker is a checked-in field a merge or a hand can
     * leave in any shape, and none of them may lose a value or fail the
     * load:
     * <ul>
     * <li>anything but an array is read as no marker at all;</li>
     * <li>an entry that is not a non-blank string is skipped;</li>
     * <li>a name the file marks secret AND gives a value stays a plain
     *     variable with that value. The file is the truth about what is in
     *     the file: calling it a secret would hide a value that is sitting
     *     in a committable file, and dropping the value would lose it. (A
     *     load never moves a value into the keychain on its own; the window
     *     says which plain variables look like credentials.)</li>
     * <li>an {@code id} this build would not have minted is replaced, so
     *     no file chooses the text of a keychain slot.</li>
     * </ul>
     * A plain value that is a number or a boolean is read as its text: it
     * used to fail the whole load into a {@code .bak} and a starter.
     */
    private static Environment environment(JSONObject ej) {
        Environment e = new Environment();
        e.name = ej.optString("name", "env");
        String id = ej.optString("id", "");
        if (ENVIRONMENT_ID.matcher(id).matches()) {
            e.id = id;
        }
        JSONObject vars = ej.optJSONObject("variables");
        if (vars != null) {
            for (String key : vars.keySet()) {
                Object value = vars.opt(key);
                if (value instanceof JSONObject || value instanceof JSONArray) {
                    // not a value a variable can hold; getString said so by
                    // throwing, and this build still does
                    throw new org.json.JSONException("variable \"" + key + "\" is not a text");
                }
                e.variables.put(key, value == null || JSONObject.NULL.equals(value)
                        ? "" : String.valueOf(value));
            }
        }
        JSONArray secrets = ej.optJSONArray("secrets");
        if (secrets != null) {
            for (int i = 0; i < secrets.length(); i++) {
                Object entry = secrets.opt(i);
                if (entry instanceof String name && !name.isBlank() && !e.variables.containsKey(name)) {
                    e.secrets.add(name);
                }
            }
        }
        return e;
    }

    private static void readHistory(JSONArray hist, List<SendHistory.Entry> into) {
        if (hist == null) {
            return;
        }
        for (int i = 0; i < hist.length() && into.size() < SendHistory.CAP; i++) {
            JSONObject hj = hist.getJSONObject(i);
            SendHistory.Entry e = new SendHistory.Entry();
            e.timestamp = hj.optLong("timestamp", 0L);
            e.name = hj.optString("name", "");
            e.method = hj.optString("method", "GET");
            e.url = hj.optString("url", "");
            e.body = hj.optString("body", "");
            e.sendsForm = readForm(hj, e.form);
            e.bodyFile.value = hj.optString("bodyFile", "");
            e.sendsFile = hj.optBoolean("sendsFile", false);
            e.signIn = readSignIn(hj);
            e.signsIn = hj.optBoolean("signsIn", false);
            try {
                e.authType = AuthType.valueOf(hj.optString("authType", "NONE"));
            } catch (IllegalArgumentException ex) {
                // a history row only restores a request's SHAPE; its auth
                // type is re-chosen when the restored request is saved
                e.authType = AuthType.NONE;
            }
            readPairs(hj.optJSONArray("params"), e.params);
            readPairs(hj.optJSONArray("headers"), e.headers);
            e.status = hj.optInt("status", 0);
            e.durationMs = hj.optLong("durationMs", 0L);
            into.add(e);
        }
    }

    /**
     * The parse-time heal this file owed since ids became keychain keys
     * (the v2.9.0 law: every runtime invariant over a checked-in file
     * needs a parse-time heal). The runtime never makes two requests
     * share an id — but a keep-both git merge of {@code .nmoxapi.json}
     * can, and then deleting either request wipes the OS-keychain token
     * BOTH resolve (ApiSecrets is keyed by id): silent secret loss on
     * the survivor. The first occurrence keeps the id and therefore the
     * stored token; every later duplicate is re-minted — it shows as
     * needing its auth re-entered, which is honest, recoverable, and
     * structurally sound.
     *
     * <p>Environments got ids with secret variables, and the same merge can
     * double one: two environments would then read and write each other's
     * secret values. The first keeps the id; a later one is re-minted and
     * asks for its values again.
     */
    private static void healDuplicateIds(Workspace w) {
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (var c : w.collections) {
            for (var r : c.requests) {
                if (!seen.add(r.id)) {
                    r.id = java.util.UUID.randomUUID().toString();
                }
            }
        }
        java.util.Set<String> environments = new java.util.HashSet<>();
        for (Environment e : w.environments) {
            if (!environments.add(e.id)) {
                e.id = java.util.UUID.randomUUID().toString();
            }
        }
    }

    private static Collection collection(JSONObject cj, List<String> newer) {
        Collection c = new Collection();
        c.name = cj.optString("name", "collection");
        JSONArray reqs = cj.optJSONArray("requests");
        if (reqs != null) {
            for (int i = 0; i < reqs.length(); i++) {
                c.requests.add(request(reqs.getJSONObject(i), newer));
            }
        }
        return c;
    }

    private static Request request(JSONObject rj, List<String> newer) {
        Request r = new Request();
        // Keep an existing id; mint one for a pre-v1.97.0 file so its
        // keychain slot is stable from now on.
        // An id that starts like a secret variable's slot is not kept: the id
        // is this request's keychain key, and a file must not be able to
        // name a variable's value as some request's Bearer token.
        String id = rj.optString("id", "");
        if (!id.isEmpty() && !id.startsWith(ApiSecrets.VARIABLE) && !id.startsWith(ApiSecrets.REQUEST)) {
            r.id = id;
        }
        r.name = rj.optString("name", "request");
        r.method = rj.optString("method", "GET");
        r.url = rj.optString("url", "");
        r.body = rj.optString("body", "");
        r.sendsForm = readForm(rj, r.form);
        r.bodyFile.value = rj.optString("bodyFile", "");
        r.sendsFile = rj.optBoolean("sendsFile", false);
        r.signIn = readSignIn(rj);
        r.signsIn = rj.optBoolean("signsIn", false);
        String authType = rj.optString("authType", "NONE");
        try {
            r.authType = AuthType.valueOf(authType);
        } catch (IllegalArgumentException fromNewerVersion) {
            // a newer NMOX Studio's auth type (3.4): NONE in memory, but the
            // name is kept so Send refuses rather than going out without it,
            // and the workspace binds read-only so no save turns it into
            // NONE for everyone who shares the file
            r.authType = AuthType.NONE;
            r.foreignAuthType = authType;
            newer.add("authType " + authType);
        }
        // A pre-v1.97.0 file may still carry a plaintext authToken; keep
        // it in memory as the migration carrier — the TopComponent moves
        // it to the keychain on load and the next save drops it from the
        // file (it is never re-serialized). New files have no such key.
        r.authToken = rj.optString("authToken", "");
        readPairs(rj.optJSONArray("params"), r.params);
        readPairs(rj.optJSONArray("headers"), r.headers);
        JSONArray tests = rj.optJSONArray("tests");
        if (tests != null) {
            for (int i = 0; i < tests.length(); i++) {
                JSONObject tj = tests.getJSONObject(i);
                try {
                    r.tests.add(new Assertion(
                            Assertion.Kind.valueOf(tj.optString("kind", "STATUS_IS")),
                            tj.optString("target", "")));
                } catch (IllegalArgumentException fromNewerVersion) {
                    // an assertion kind from a newer file: this version
                    // cannot model it, so the workspace binds read-only and
                    // no save can drop it (3.4)
                    newer.add("assertion " + tj.optString("kind", ""));
                }
            }
        }
        JSONArray keeps = rj.optJSONArray("keep");
        for (int i = 0; keeps != null && i < keeps.length(); i++) {
            JSONObject kj = keeps.optJSONObject(i);
            if (kj != null) { // a merge or a hand can leave a row in any shape
                Keep k = new Keep(kj.optString("name", ""), kj.optString("from", ""), kj.optBoolean("header", false));
                k.enabled = kj.optBoolean("enabled", true);
                r.keeps.add(k);
            }
        }
        return r;
    }

    private static void readPairs(JSONArray arr, List<Pair> into) {
        if (arr == null) {
            return;
        }
        for (int i = 0; i < arr.length(); i++) {
            JSONObject pj = arr.getJSONObject(i);
            Pair p = new Pair(pj.optString("name", ""), pj.optString("value", ""));
            p.enabled = pj.optBoolean("enabled", true);
            into.add(p);
        }
    }

    public static void save(File dir, Workspace w) throws IOException {
        // atomic rename, never truncate-then-write: the file pulse (and any
        // foreign reader) must never observe a torn .nmoxapi.json
        AtomicFiles.writeString(new File(dir, FILENAME).toPath(), toJson(w));
    }

    public static Workspace load(File dir) throws IOException {
        File f = new File(dir, FILENAME);
        if (!f.isFile()) {
            return null;
        }
        // .nmoxapi.json sits beside the project and travels with a clone
        return fromJson(org.nmox.studio.core.util.BoundedReads.readOwn(f.toPath()));
    }

    /**
     * A guarded load: {@code workspace} is null when the file is
     * missing, unreadable or conflicted (callers substitute a stand-in);
     * {@code backup} is non-null when the file EXISTED but failed to
     * parse and was copied aside first; {@code unreadable} is true when
     * the file EXISTS and its bytes could not be read at all;
     * {@code conflicted} when it holds git's unresolved merge conflict;
     * {@code newerFormat} when it parsed but carries values a newer NMOX
     * Studio wrote (the workspace is handed back, to show, not to save).
     *
     * <p>Unreadable and malformed are different failures and were treated
     * as one. A PARSE failure hands back bytes we have seen and kept as
     * {@code .bak}, so the starter workspace may replace them. A READ
     * failure — a permission error, a transient fault, or
     * {@link org.nmox.studio.core.util.BoundedReads.TooLarge}, which is
     * an {@link IOException} like any other — hands back nothing at all,
     * and the null workspace it used to come with was indistinguishable
     * from a fresh project: {@code ApiClientTopComponent.readWorkspace}
     * caught the throw, substituted the starter, stamped the file as its
     * own, and the next edit wrote a three-request starter over every
     * collection, environment and history row. Measured through the real
     * window on an over-cap file: 9,437,184 bytes became 550.
     *
     * <p>A conflicted file (3.4) was treated as a malformed one: copied to
     * {@code .bak}, replaced by the starter, and written over by the next
     * Send, so {@code git commit} recorded the starter as the merge.
     */
    public record LoadOutcome(Workspace workspace, File backup, boolean unreadable,
            boolean conflicted, boolean newerFormat) {

        /** The pre-3.4 shape: no conflict, nothing from a newer version. */
        public LoadOutcome(Workspace workspace, File backup, boolean unreadable) {
            this(workspace, backup, unreadable, false, false);
        }

        /**
         * True when the file exists and must not be written: it could not
         * be read, it holds git's unresolved merge conflict, or it carries
         * values a newer NMOX Studio wrote. The studio binds read-only and
         * says which.
         */
        public boolean readOnly() {
            return unreadable || conflicted || newerFormat;
        }
    }

    /**
     * Disk work, bounded: does the workspace file in {@code dir} record an
     * environment under this id? A secret's keychain slot is filed under
     * its environment's id, and an environment that never had a secret has
     * none in the file: the id is minted afresh at every load, so a value
     * stored under it while the file was not written belongs to nothing.
     * False for a file that is missing, unreadable or not JSON: what cannot
     * be shown to hold the id is treated as not holding it.
     */
    public static boolean holdsEnvironment(File dir, String environmentId) {
        File f = new File(dir, FILENAME);
        if (environmentId == null || environmentId.isEmpty() || !f.isFile()) {
            return false;
        }
        try {
            JSONArray envs = new JSONObject(org.nmox.studio.core.util.BoundedReads.readOwn(f.toPath()))
                    .optJSONArray("environments");
            for (int i = 0; envs != null && i < envs.length(); i++) {
                JSONObject env = envs.optJSONObject(i);
                if (env != null && environmentId.equals(env.optString("id", ""))) {
                    return true;
                }
            }
        } catch (IOException | RuntimeException unreadable) {
            return false;
        }
        return false;
    }

    /**
     * Loads like {@link #load}, but guards the user's file against the
     * corrupt-load → empty-model → autosave-clobbers-original sequence:
     * when the file exists and fails to parse, the unreadable original
     * is copied aside BEFORE the empty outcome is returned, so the
     * studio's next autosave can never destroy the only copy. A file that
     * cannot be READ comes back marked {@link LoadOutcome#unreadable()}
     * instead, one holding git's merge conflict {@link
     * LoadOutcome#conflicted()} and one a newer version wrote {@link
     * LoadOutcome#newerFormat()}, because in all three the caller must
     * not write the file. None of those make a backup. Never throws.
     */
    public static LoadOutcome loadGuarded(File dir) {
        File f = new File(dir, FILENAME);
        if (!f.isFile()) {
            return new LoadOutcome(null, null, false);
        }
        String text;
        try {
            text = org.nmox.studio.core.util.BoundedReads.readOwn(f.toPath());
        } catch (IOException unreadable) {
            // No .bak here, and that is deliberate: the parse failure copies
            // the bytes aside because they are about to be replaced, while a
            // file we could not read must not be written over at all — so
            // there is nothing to rescue it from. (Copying would also
            // duplicate the very file the cap refused, and would fail
            // outright on the permission errors that land here beside it.)
            LOG.log(java.util.logging.Level.WARNING,
                    "Unreadable {0}; the workspace is read-only until it can be read ({1})",
                    new Object[]{f, unreadable.getMessage()});
            return new LoadOutcome(null, null, true);
        }
        if (org.nmox.studio.core.util.MergeConflicts.hasMarkers(text)) {
            // git's unresolved merge (3.4): both people's work is IN this
            // file, so it is neither corrupt nor ours to repair. Nothing is
            // copied aside and nothing is parsed; the studio binds
            // read-only until the file changes on disk (resolved in git),
            // and the file pulse reloads it then.
            LOG.log(java.util.logging.Level.WARNING,
                    "{0} has unresolved merge conflicts; read-only until they are resolved", f);
            return new LoadOutcome(null, null, false, true, false);
        }
        try {
            List<String> newer = new ArrayList<>();
            Workspace parsed = parse(text, newer);
            if (!newer.isEmpty()) {
                LOG.log(java.util.logging.Level.WARNING,
                        "{0} holds values a newer NMOX Studio wrote ({1}); read-only",
                        new Object[]{f, newer});
            }
            return new LoadOutcome(parsed, null, false, false, !newer.isEmpty());
        } catch (RuntimeException malformed) {
            if (org.nmox.studio.core.util.NewerFile.is(text, FORMAT_VERSION)) {
                return new LoadOutcome(null, null, false, false, true); // in a shape this one cannot read
            }
            LOG.log(java.util.logging.Level.WARNING,
                    "Malformed {0}; keeping a .bak and starting empty ({1})",
                    new Object[]{FILENAME, malformed.getMessage()});
            File kept = backupCorrupt(f);
            return new LoadOutcome(null, kept, kept == null); // with no copy, this is the only one
        }
    }

    /**
     * Copies the corrupt file aside — {@code <name>.bak}, or the first
     * free numbered sibling when an earlier rescue holds that name (3.4: a
     * second rescue used to overwrite the first); null when even that fails.
     */
    private static File backupCorrupt(File file) {
        try {
            return org.nmox.studio.core.util.Backups.copyAside(file);
        } catch (IOException e) {
            LOG.log(java.util.logging.Level.SEVERE, "Could not back up corrupt " + file, e);
            return null;
        }
    }

    /** Indents a JSON body for the response viewer; non-JSON passes through. */
    public static String pretty(String body) {
        return org.nmox.studio.core.util.JsonUtil.pretty(body);
    }

    /**
     * The pretty of the WORKER thread. The response viewer used to call
     * {@link #pretty} on the EDT for every send: a multi-megabyte body
     * froze the paint thread for the length of the re-parse, and a
     * deeply-nested one threw {@link StackOverflowError} (an Error the
     * parse's RuntimeException guard never catches) straight through
     * it. Bodies past the size guard show raw — a viewer doesn't owe a
     * 2MB+ payload indentation — and a recursion blowup degrades to
     * raw instead of killing the thread.
     */
    public static String prettyForDisplay(String body) {
        if (body == null) {
            return "";
        }
        if (body.length() > 2_000_000) {
            return body;
        }
        try {
            return pretty(body);
        } catch (StackOverflowError deeplyNested) {
            // org.json descends one stack frame per nesting level
            return body;
        }
    }
}
