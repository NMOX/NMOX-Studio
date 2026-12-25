package org.nmox.studio.apiclient.api;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.nmox.studio.core.util.PersonalState;

/**
 * What THIS machine knows about a workspace's secrets, kept beside the send
 * history and never in the shared file: which secret variables it has
 * stored a value for, and which sites each of them, and each request's
 * Auth-tab credential, has been sent to.
 *
 * <p><b>Why it exists.</b> The shared {@code .nmoxapi.json} says which
 * variables are secret, and anyone who can commit to the repository writes
 * that file. Two things followed, both measured by a review:
 * <ul>
 * <li>A request the file brings (an import, a teammate's commit that
 *     changes a host) could name a secret this machine already holds and
 *     have it sent wherever the request points. So a secret remembers the
 *     sites it has gone to, and the first send to any other asks.</li>
 * <li>A secret name that arrived with no value adopted whatever an older
 *     variable had left in the same keychain slot. The keychain cannot be
 *     listed, so this is the list: a slot is read only for a name this
 *     machine DEFINED.</li>
 * </ul>
 *
 * <p><b>A site is an origin</b>: {@code scheme://host:port}, the way a
 * browser keys a credential. The first cut keyed by {@code host:port}, and
 * a second review measured the cost: a yes to {@code https://api.example.com}
 * also covered {@code http://api.example.com:443}, so a secret went out in
 * cleartext unasked. The path is not part of the key.
 *
 * <p><b>A yes is for a secret, an origin and a PLACE.</b> A third review
 * measured what a yes to an origin alone let through: a secret approved as
 * a header to an API was moved, by a teammate's commit, into the BODY of a
 * POST to the same origin, and the API relayed it to a third party with no
 * question. So each origin a secret has been sent to carries the places it
 * was sent in ({@link Place}): as a credential, in the URL, in the body. A
 * secret in a place it has not been in at that origin is asked about again.
 * An origin recorded with no place (the shape before this) covers none.
 *
 * <p><b>An approval belongs to a VALUE, not to the field it is typed in.</b>
 * A fourth review measured what the field's list let through: a throwaway
 * token was sent to a test host, a real one typed in its place, and a commit
 * that pointed the request back at the test host was sent the real one
 * unasked. So a token or a secret variable whose value is replaced by a
 * different one starts with nothing ({@link #forgetToken}, {@link #record});
 * and a saved token has a HOME, the origin its request resolved to when the
 * person typed it (or it arrived in the file or an import).
 *
 * <p><b>Saved tokens are asked about once per origin, not once per
 * request.</b> The third review counted three questions for three requests
 * to one API, and the fourth counted thirty when a person moved thirty
 * requests from staging to production. {@link Tokens#mayGo} is the whole
 * rule: a token goes unasked where it has been; or to its own home, when the
 * workspace approved that origin for saved tokens; or from its home, or a
 * place it has been, to an origin the person approved as the place that
 * folder's tokens ALSO go to (a pair, X to Y). Anything else asks. A token an
 * older release kept under the bare request id belongs to nobody provably,
 * so the origins approved for those are a list of their own.
 *
 * <p><b>A name the file stops listing</b> stays, value and all. The file
 * changes under a {@code git checkout}, a merge or a mistyped line; the
 * value in the keychain may be the only copy. A first cut emptied a slot
 * whose name had been unlisted for thirty days, and a review lost a value
 * three ways that nobody had asked for: the file missing for a day at each
 * end of the month, the file malformed, and a clock that was wrong once. So
 * nothing here, and nothing at a load, removes a value: only the person
 * does, in Variables… or the Auth tab.
 *
 * <p><b>Where.</b> {@link PersonalState}, document {@code api-secrets}, one
 * per workspace folder: outside the project, bounded on read, atomic on
 * write, and redirected by tests. (Not {@code Preferences}: a unit test
 * there writes the developer's real user root.) It holds names, request
 * ids, origins and counters, never a value. No release shipped an earlier
 * shape of it, so there is nothing to migrate: an entry written with a
 * bare {@code host:port} matches no origin and is asked about again.
 *
 * <p><b>The shared file cannot fill it.</b> A review put ten request ids of
 * a hundred kilobytes in a file; the document went over the size it is read
 * with, every later write failed, and a value the person set was "not on
 * this machine" with nothing said. So every text the file chooses is kept as
 * itself only when it is short and plain, and as a fixed-length hash
 * otherwise ({@link #key}); what the file alone can add is bounded; and a
 * document that would still be too large drops the entries that have been
 * nowhere before anything else ({@link #fitted}).
 *
 * <p><b>A write that fails</b> is told to the person once per folder, and
 * what it would have recorded is kept in memory until a write succeeds or
 * the IDE closes, so that a yes is not asked for at every send. A value that
 * REPLACES another is not stored while the ledger cannot record that the old
 * one's approvals are over: after a restart they would pass to the new one.
 *
 * <p>Disk work, every method: off the EDT. A document that cannot be read
 * is an empty one, which errs toward refusing and asking again.
 */
@org.openide.util.NbBundle.Messages({
    "SecretLedger_notWrittenTitle=API Studio cannot record where this project’s secrets were sent",
    // {0} is the file's full path
    "SecretLedger_notWritten=The file {0} could not be written. Until it can, a host you agree to is remembered only while NMOX Studio is open, and a new value that replaces a saved token or secret variable is not saved in the keychain: you would have to type it again after a restart. Check the free space on the disk and who may write to that folder."
})
public final class SecretLedger {

    static final String STUDIO = "api-secrets";
    /** The newest origins are kept; a secret sent to more than this many is asked about the oldest again. */
    public static final int MAX_HOSTS = 32;
    /**
     * Names per environment, and request ids per workspace; beyond it the
     * LEAST RECENTLY USED are dropped (a dropped variable's slot is then
     * never read; a dropped request is asked about again).
     */
    static final int MAX_NAMES = 2_000;

    /** Origins a workspace may have approved for its saved tokens; the oldest go first. */
    static final int MAX_WORKSPACE_HOSTS = 256;
    /** Pairs "the tokens used at X may also go to Y" per workspace; the oldest go first. */
    static final int MAX_PAIRS = 512;
    /** Request entries with no history at all, the only kind a file adds by itself; the least recently used go first. */
    static final int MAX_UNTRAVELLED = 500;
    /** Request ids kept to tell this folder's project from another one. */
    static final int MAX_FILE_IDS = 500;
    /** No real host is longer (a DNS name is at most 253 characters), and the file chooses the text. */
    static final int MAX_ORIGIN = 300;

    /** Where in a request a secret variable is put. A yes covers one origin and the places it named. */
    public enum Place {
        /** A header's value, or the Auth tab: what a server treats as a credential. */
        CREDENTIAL,
        /** The path or the query of the URL: what servers and proxies write to their logs. */
        URL,
        /** The body: what a server may store, show or pass on. */
        BODY;

        String code() {
            return name().toLowerCase(Locale.ROOT);
        }

        static Place of(Object code) {
            for (Place p : values()) {
                if (p.code().equals(code)) {
                    return p;
                }
            }
            return null;
        }
    }

    private static final String ENVIRONMENTS = "environments";
    private static final String REQUESTS = "requests";
    private static final String TOKENS = "tokens";
    private static final String FILE = "file";
    private static final String IDS = "ids";
    private static final String OLDER = "older";
    private static final String PLACES = "places";
    private static final String TICK = "tick";
    private static final String HOSTS = "hosts";
    private static final String HOME = "home";
    private static final String PAIRS = "pairs";
    private static final String SAVED = "saved";
    /** When the entry was last defined, approved or sent: a count, not a time, so two in one millisecond still have an order. */
    private static final String USED = "used";
    private static final Object LOCK = new Object();

    private SecretLedger() {
    }

    // ---- secret variables ----

    /**
     * What an id or a name is filed under: itself when it is short and
     * plain, which every id this IDE mints is, and otherwise a hash. The
     * shared file chooses these texts, so their length is not its to choose
     * too. A hash starts with a character no plain text here has.
     */
    static String key(String text) {
        String name = text == null ? "" : text;
        if (name.matches("[A-Za-z0-9._-]{1,64}")) {
            return name;
        }
        try {
            return "#" + java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                    .digest(name.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is a required JDK algorithm", impossible);
        }
    }

    /** Those of these names this machine has stored a value for, in this environment of this folder. */
    public static Set<String> defined(File dir, String environmentId, java.util.Collection<String> names) {
        Set<String> out = new LinkedHashSet<>();
        if (names.isEmpty()) {
            return out;
        }
        Set<String> keys = keys(dir, environmentId);
        for (String name : names) {
            if (keys.contains(key(name))) {
                out.add(name);
            }
        }
        return out;
    }

    /** What the names of one environment are filed under ({@link #key}). */
    static Set<String> keys(File dir, String environmentId) {
        synchronized (LOCK) {
            JSONObject env = environments(load(dir)).optJSONObject(key(environmentId));
            return env == null ? new LinkedHashSet<>() : new LinkedHashSet<>(env.keySet());
        }
    }

    /** The origins ({@code scheme://host:port}) this secret has been sent to, oldest first. */
    public static List<String> hosts(File dir, String environmentId, String name) {
        synchronized (LOCK) {
            JSONObject env = environments(load(dir)).optJSONObject(key(environmentId));
            return hosts(env == null ? null : env.optJSONObject(key(name)));
        }
    }

    private static List<String> hosts(JSONObject entry) {
        return strings(entry == null ? null : entry.optJSONArray(HOSTS));
    }

    private static List<String> strings(JSONArray array) {
        List<String> out = new ArrayList<>();
        if (array != null) {
            for (int i = 0; i < array.length(); i++) {
                if (array.opt(i) instanceof String s && !s.isBlank()) {
                    out.add(s);
                }
            }
        }
        return out;
    }

    /**
     * Each origin this secret has been sent to, oldest first, with the
     * places it was sent in there. An origin with no place is one an
     * earlier shape of this file recorded: it covers nothing.
     */
    public static Map<String, Set<Place>> places(File dir, String environmentId, String name) {
        synchronized (LOCK) {
            JSONObject env = environments(load(dir)).optJSONObject(key(environmentId));
            return places(env == null ? null : env.optJSONObject(key(name)));
        }
    }

    private static Map<String, Set<Place>> places(JSONObject entry) {
        Map<String, Set<Place>> out = new LinkedHashMap<>();
        JSONObject places = entry == null ? null : entry.optJSONObject(PLACES);
        for (String origin : hosts(entry)) {
            Set<Place> at = java.util.EnumSet.noneOf(Place.class);
            for (String code : strings(places == null ? null : places.optJSONArray(origin))) {
                Place place = Place.of(code);
                if (place != null) {
                    at.add(place);
                }
            }
            out.put(origin, at);
        }
        return out;
    }

    /** One entry's origins and places, as the document keeps them. */
    private static JSONObject entry(Map<String, Set<Place>> been, long used) {
        JSONObject places = new JSONObject();
        been.forEach((origin, at) -> {
            if (!at.isEmpty()) {
                JSONArray codes = new JSONArray();
                at.forEach(place -> codes.put(place.code()));
                places.put(origin, codes);
            }
        });
        return new JSONObject().put(HOSTS, new JSONArray(been.keySet())).put(PLACES, places).put(USED, used);
    }

    /**
     * What one edit does to the names of an environment, as ONE step and
     * one write, before the keychain is given anything.
     *
     * @param forget names that no longer have a value here
     * @param renames old name to new: where the secret has been goes with
     *        it. Every source is read before any target is written: done one
     *        after another, two secrets that swap names both ended with the
     *        first one's approvals (a review measured it)
     * @param replaced names given a value that is not the one they had: a
     *        different value is a different secret, and has been nowhere
     * @param kept names given a value they already had: nothing changes but
     *        that they are known to have one
     * @return false when it could not be written: nothing may be stored then
     */
    static boolean record(File dir, String environmentId, java.util.Collection<String> forget,
            Map<String, String> renames, java.util.Collection<String> replaced, java.util.Collection<String> kept) {
        if (forget.isEmpty() && renames.isEmpty() && replaced.isEmpty() && kept.isEmpty()) {
            return true;
        }
        return change(dir, doc -> {
            JSONObject env = environment(doc, environmentId);
            Map<String, Map<String, Set<Place>>> been = new LinkedHashMap<>();
            renames.keySet().forEach(from -> been.put(from, places(env.optJSONObject(key(from)))));
            forget.forEach(name -> env.remove(key(name)));
            renames.forEach((from, to) -> env.put(key(to), entry(been.get(from), tick(doc))));
            replaced.forEach(name -> env.put(key(name), entry(Map.of(), tick(doc))));
            kept.forEach(name -> env.put(key(name), entry(places(env.optJSONObject(key(name))), tick(doc))));
            trim(env, MAX_NAMES);
            if (env.isEmpty()) {
                environments(doc).remove(key(environmentId));
            }
        });
    }

    /** These names are gone, and so is where each has been. */
    static void forget(File dir, String environmentId, java.util.Collection<String> names) {
        record(dir, environmentId, names, Map.of(), List.of(), List.of());
    }

    /**
     * A refused edit: each of these names gets back the origins, and the
     * places at each, that it had before the edit put another value there.
     */
    static boolean restoreHosts(File dir, String environmentId, Map<String, Map<String, Set<Place>>> hostsBefore) {
        if (hostsBefore.isEmpty()) {
            return true;
        }
        return change(dir, doc -> {
            JSONObject env = environment(doc, environmentId);
            hostsBefore.forEach((name, been) -> env.put(key(name), entry(been, tick(doc))));
        });
    }

    /** The user said this secret may go to this origin, in these places of a request. */
    public static void allow(File dir, String environmentId, String name, String origin, Set<Place> in) {
        change(dir, doc -> {
            JSONObject env = environments(doc).optJSONObject(key(environmentId));
            JSONObject entry = env == null ? null : env.optJSONObject(key(name));
            if (entry == null || origin == null) {
                return; // not a secret this machine holds: nothing to remember it for
            }
            Map<String, Set<Place>> been = places(entry);
            Set<Place> at = java.util.EnumSet.noneOf(Place.class);
            if (been.containsKey(origin)) {
                at.addAll(been.remove(origin));
            }
            at.addAll(in);
            been.put(origin, at); // the newest is last
            while (been.size() > MAX_HOSTS) {
                been.remove(been.keySet().iterator().next());
            }
            JSONObject fresh = entry(been, tick(doc));
            entry.put(HOSTS, fresh.get(HOSTS)).put(PLACES, fresh.get(PLACES)).put(USED, fresh.get(USED));
        });
    }

    /**
     * These secrets were just used in a send: they are the most recently
     * used now. Written only when that changes the order, so a run of sends
     * of one request costs one write.
     */
    public static void used(File dir, String environmentId, List<String> names, String requestId) {
        synchronized (LOCK) {
            JSONObject doc = load(dir);
            JSONObject env = environments(doc).optJSONObject(key(environmentId));
            List<JSONObject> entries = new ArrayList<>();
            for (String name : names) {
                JSONObject entry = env == null ? null : env.optJSONObject(key(name));
                if (entry != null) {
                    entries.add(entry);
                }
            }
            JSONObject request = requestId == null ? null : requests(doc).optJSONObject(key(requestId));
            if (request != null) {
                entries.add(request);
            }
            long newest = doc.optLong(TICK, 0);
            boolean stale = false;
            for (JSONObject entry : entries) {
                stale |= entry.optLong(USED, 0) <= newest - entries.size();
            }
            if (stale) {
                for (JSONObject entry : entries) {
                    entry.put(USED, tick(doc));
                }
                write(dir, doc);
            }
        }
    }

    // ---- a request's Auth-tab credential ----

    /**
     * The origins this request's saved token or password has been sent to
     * from this workspace, oldest first. Empty for a request that has never
     * been asked about, which is every request the first time: a token that
     * an older release kept under the bare request id is asked about once
     * before it is read ({@code ApiSecrets}).
     */
    public static List<String> tokenHosts(File dir, String requestId) {
        synchronized (LOCK) {
            return hosts(requests(load(dir)).optJSONObject(key(requestId)));
        }
    }

    /** This request's credential goes to this origin: from now on that is where it has been. */
    public static void allowToken(File dir, String requestId, String origin) {
        if (requestId == null || origin == null) {
            return;
        }
        change(dir, doc -> been(doc, requestId, origin));
    }

    private static void been(JSONObject doc, String requestId, String origin) {
        JSONObject entry = request(doc, requestId);
        entry.put(HOSTS, new JSONArray(newest(hosts(entry), origin, MAX_HOSTS)));
        entry.put(USED, tick(doc));
        trimRequests(doc);
    }

    /** The request's entry, made when there is none. */
    private static JSONObject request(JSONObject doc, String requestId) {
        JSONObject all = requests(doc);
        JSONObject entry = all.optJSONObject(key(requestId));
        if (entry == null) {
            entry = new JSONObject().put(HOSTS, new JSONArray());
            all.put(key(requestId), entry);
        }
        return entry;
    }

    /**
     * The person said yes to a saved token going to {@code origin}, in one
     * write: it has been there; that origin is approved for the workspace's
     * saved tokens; and, for each other place this token belongs to, the
     * folder's tokens of that place may go there too. The question said each
     * of these ({@code SecretHosts.question}).
     *
     * @param requestId null for a token that is only in the window and not
     *        in the keychain: the entry is about the one the keychain holds
     * @param from the token's home and the origins it has been sent to
     * @param older the yes was to the question about a token an older
     *        release kept. That question says more than the other one (the
     *        token may be another project's), so its yes covers both lists;
     *        a yes to the other one does not cover this.
     */
    public static void approveToken(File dir, String requestId, java.util.Collection<String> from, String origin,
            boolean older) {
        if (origin == null) {
            return;
        }
        change(dir, doc -> {
            if (requestId != null) {
                been(doc, requestId, origin);
            }
            JSONObject all = section(doc, TOKENS);
            all.put(HOSTS, new JSONArray(newest(hosts(all), origin, MAX_WORKSPACE_HOSTS)));
            if (older) {
                all.put(OLDER, new JSONArray(newest(strings(all.optJSONArray(OLDER)), origin, MAX_WORKSPACE_HOSTS)));
            }
            Set<List<String>> pairs = pairs(all);
            for (String x : from) {
                if (!x.equals(origin)) {
                    pairs.remove(List.of(x, origin));
                    pairs.add(List.of(x, origin));
                }
            }
            while (pairs.size() > MAX_PAIRS) {
                pairs.remove(pairs.iterator().next());
            }
            if (!pairs.isEmpty()) {
                all.put(PAIRS, new JSONArray(pairs));
            }
        });
    }

    private static Set<List<String>> pairs(JSONObject tokens) {
        Set<List<String>> out = new LinkedHashSet<>();
        JSONArray all = tokens.optJSONArray(PAIRS);
        for (int i = 0; all != null && i < all.length(); i++) {
            List<String> pair = strings(all.optJSONArray(i));
            if (pair.size() == 2) {
                out.add(pair);
            }
        }
        return out;
    }

    /**
     * Another value is about to be this request's saved token: where the
     * old one had been, and where it was typed for, end here.
     *
     * @return false when the file on disk says where the OLD value may go
     *         and could not be changed: the new value must not be stored,
     *         or a restart would hand it the old one's approvals
     */
    static boolean forgetToken(File dir, String requestId) {
        synchronized (LOCK) {
            if (knowsNothing(load(dir), requestId) && knowsNothing(onDisk(dir), requestId)) {
                return true;
            }
            return change(dir, doc -> {
                JSONObject entry = request(doc, requestId);
                entry.put(HOSTS, new JSONArray()).put(USED, tick(doc)).remove(HOME);
            }) || knowsNothing(onDisk(dir), requestId);
        }
    }

    private static boolean knowsNothing(JSONObject doc, String requestId) {
        JSONObject entry = requests(doc).optJSONObject(key(requestId));
        return entry == null || (hosts(entry).isEmpty() && !entry.has(HOME));
    }

    /**
     * The new value is in the slot, read back. It has been nowhere;
     * {@code home} is the origin its request resolved to when it was typed
     * (null: the URL did not resolve).
     */
    static void tokenStored(File dir, String requestId, String home) {
        change(dir, doc -> {
            JSONObject entry = request(doc, requestId);
            entry.put(OLDER, true).put(SAVED, true).put(USED, tick(doc));
            if (home != null) {
                entry.put(HOME, home);
            }
            trimRequests(doc);
        });
    }

    /**
     * The person emptied the Auth field, or deleted the request: there is no
     * saved token, and nothing is remembered about the one there was. That
     * the older release's is not to be looked at again stays.
     */
    static void clearTokens(File dir, java.util.Collection<String> requestIds) {
        synchronized (LOCK) {
            JSONObject doc = load(dir);
            JSONObject all = requests(doc);
            boolean changed = false;
            for (String id : requestIds) {
                JSONObject entry = all.optJSONObject(key(id));
                if (entry != null) {
                    changed = true;
                    entry.put(HOSTS, new JSONArray()).remove(HOME);
                    entry.remove(SAVED);
                    if (!entry.optBoolean(OLDER, false)) {
                        all.remove(key(id));
                    }
                }
            }
            if (changed) {
                write(dir, doc);
            }
        }
    }

    private static List<String> newest(List<String> kept, String origin, int max) {
        kept.remove(origin);
        kept.add(origin);
        while (kept.size() > max) {
            kept.remove(0);
        }
        return kept;
    }

    /**
     * What a send needs to know about one request's saved token, in one read.
     *
     * @param been the origins THIS token has been sent to
     * @param home the origin its request resolved to when it was typed or
     *        arrived; null when that is not known
     * @param pairs X and Y: the person said the folder's tokens used at X
     *        may also go to Y
     * @param workspace the origins the person approved for this workspace's
     *        saved tokens
     * @param workspaceOlder the origins approved for tokens an older release
     *        kept under the bare request id
     * @param olderSettled true when the older release's token for this
     *        request is not to be looked at again here: it was adopted, or
     *        this workspace has had a token of its own for the request since
     * @param saved this folder's own keychain slot was seen to hold a token
     *        for the request, and nobody has cleared it since
     */
    public record Tokens(List<String> been, String home, Set<List<String>> pairs, Set<String> workspace,
            Set<String> workspaceOlder, boolean olderSettled, boolean saved) {

        /** The places this token belongs to: its home, and where it has been. */
        public Set<String> from() {
            Set<String> from = new LinkedHashSet<>();
            if (home != null) {
                from.add(home);
            }
            from.addAll(been);
            return from;
        }

        /**
         * May it go to {@code origin} without a question? Where it has
         * been; its home, once the workspace approved it; or from one of its
         * places along a pair the person approved.
         */
        public boolean mayGo(String origin) {
            if (been.contains(origin)) {
                return true;
            }
            if (workspace.contains(origin) && origin.equals(home)) {
                return true;
            }
            for (String x : from()) {
                if (pairs.contains(List.of(x, origin))) {
                    return true;
                }
            }
            return false;
        }

        /** The same, for a token that is an older release's and not adopted yet: those have their own list. */
        public boolean olderMayGo(String origin) {
            return been.contains(origin) || (been.isEmpty() && workspaceOlder.contains(origin));
        }

        /** The same workspace, asked about a token that is not the one this entry is about. */
        public Tokens of(String otherHome) {
            return new Tokens(List.of(), otherHome, pairs, workspace, workspaceOlder, olderSettled, saved);
        }
    }

    public static Tokens tokens(File dir, String requestId) {
        synchronized (LOCK) {
            JSONObject doc = load(dir);
            JSONObject entry = requestId == null ? null : requests(doc).optJSONObject(key(requestId));
            JSONObject all = section(doc, TOKENS);
            return new Tokens(hosts(entry), entry == null ? null : entry.optString(HOME, null), pairs(all),
                    new LinkedHashSet<>(hosts(all)), new LinkedHashSet<>(strings(all.optJSONArray(OLDER))),
                    entry != null && entry.optBoolean(OLDER, false), entry != null && entry.optBoolean(SAVED, false));
        }
    }

    /** The origins the person approved for this workspace's saved tokens. */
    public static Set<String> workspaceTokens(File dir) {
        return tokens(dir, null).workspace();
    }

    /** A request was duplicated with its token: where the token has been, and its home, go with the copy. */
    static void copyToken(File dir, String fromRequestId, String toRequestId) {
        if (fromRequestId == null || toRequestId == null) {
            return;
        }
        change(dir, doc -> {
            JSONObject from = requests(doc).optJSONObject(key(fromRequestId));
            if (from == null) {
                return;
            }
            JSONObject to = request(doc, toRequestId);
            to.put(HOSTS, new JSONArray(hosts(from))).put(USED, tick(doc));
            to.remove(HOME);
            if (from.has(HOME)) {
                to.put(HOME, from.getString(HOME));
            }
            trimRequests(doc);
        });
    }

    /**
     * Each of these requests has a token in this folder's own keychain slot:
     * it was seen there. So the one an older release kept under the bare id
     * is not looked at again in this workspace (without this a token the
     * person CLEARED would come back from the older slot, which is never
     * emptied, {@code ApiSecrets.adoptLegacyToken}), and a look-up that
     * finds nothing later means the keychain did not give it, not that there
     * is none. One write, and none when nothing changes.
     */
    public static void settle(File dir, java.util.Collection<String> requestIds) {
        synchronized (LOCK) {
            List<String> fresh = unsettled(dir, requestIds);
            if (fresh.isEmpty()) {
                return;
            }
            change(dir, doc -> {
                for (String id : fresh) {
                    request(doc, id).put(OLDER, true).put(SAVED, true).put(USED, tick(doc));
                }
                trimRequests(doc);
            });
        }
    }

    /**
     * Those of these requests that are not settled yet ({@link #settle}):
     * the ones a save still has to check, once, for a token that really
     * reached the keychain. One read.
     */
    public static List<String> unsettled(File dir, java.util.Collection<String> requestIds) {
        List<String> out = new ArrayList<>();
        if (requestIds.isEmpty()) {
            return out;
        }
        synchronized (LOCK) {
            JSONObject all = requests(load(dir));
            for (String id : requestIds) {
                JSONObject entry = id == null ? null : all.optJSONObject(key(id));
                if (id != null && (entry == null || !entry.optBoolean(OLDER, false)
                        || !entry.optBoolean(SAVED, false))) {
                    out.add(id);
                }
            }
        }
        return out;
    }

    // ---- which file this is ----

    /**
     * True when this folder's file is, by its request ids, not the one this
     * machine knew here: ids are known and none of the file's is among
     * them. A folder taken over by another project looks like that, and so
     * does nothing else a person does in passing (a new request is one new
     * id among the known). False for a folder with no known ids yet.
     */
    public static boolean takenOver(File dir, java.util.Collection<String> fileIds) {
        synchronized (LOCK) {
            List<String> known = strings(section(load(dir), FILE).optJSONArray(IDS));
            return !known.isEmpty() && !fileIds.isEmpty()
                    && fileIds.stream().map(SecretLedger::key).noneMatch(new java.util.HashSet<>(known)::contains);
        }
    }

    /**
     * A load or a save of this folder's file: when it is still the project
     * this machine knew here (or the first one it sees here), its ids join
     * the known ones. A file that is none of them is left out until the
     * person has said yes to a question that told them so ({@link #knownIds}).
     *
     * @return false when the folder looks taken over
     */
    public static boolean sameProject(File dir, java.util.Collection<String> fileIds) {
        synchronized (LOCK) {
            if (takenOver(dir, fileIds)) {
                return false;
            }
            knownIds(dir, fileIds);
            return true;
        }
    }

    /** These request ids are this folder's project: after a load that found it the same, a save, or a yes. */
    public static void knownIds(File dir, java.util.Collection<String> fileIds) {
        synchronized (LOCK) {
            JSONObject doc = load(dir);
            JSONObject file = section(doc, FILE);
            Set<String> known = new LinkedHashSet<>(strings(file.optJSONArray(IDS)));
            // the first ones are enough to know the file by, and a file does not choose how many are kept
            List<String> some = fileIds.stream().limit(MAX_FILE_IDS).map(SecretLedger::key).toList();
            if (known.containsAll(some)) {
                return;
            }
            known.removeAll(some);
            known.addAll(some);
            List<String> kept = new ArrayList<>(known);
            if (kept.size() > MAX_FILE_IDS) {
                kept = kept.subList(kept.size() - MAX_FILE_IDS, kept.size());
            }
            file.put(IDS, new JSONArray(kept));
            write(dir, doc);
        }
    }

    // ---- origins ----

    /**
     * {@code scheme://host:port} of a resolved URL, lower-cased, with the
     * scheme's own port written out, so {@code https://api.example.com} and
     * {@code https://api.example.com:443} are one origin and
     * {@code http://api.example.com:443} is another. Null when the URL has
     * no scheme or no host, or one longer than any host is.
     */
    public static String originOf(String resolvedUrl) {
        if (resolvedUrl == null) {
            return null;
        }
        try {
            java.net.URI uri = java.net.URI.create(resolvedUrl.trim());
            String host = uri.getHost();
            String scheme = uri.getScheme();
            if (host == null || host.isBlank() || scheme == null || scheme.isBlank()) {
                return null;
            }
            scheme = scheme.toLowerCase(Locale.ROOT);
            int port = uri.getPort();
            if (port < 0) {
                port = scheme.equals("https") || scheme.equals("wss") ? 443 : 80;
            }
            String origin = scheme + "://" + host.toLowerCase(Locale.ROOT) + ":" + port;
            return origin.length() > MAX_ORIGIN ? null : origin;
        } catch (IllegalArgumentException malformed) {
            return null;
        }
    }

    /**
     * True for an origin a secret would reach unencrypted over a network:
     * plain {@code http} (or {@code ws}) to anything but this machine. By
     * the host's text alone; nothing is looked up.
     */
    public static boolean cleartextOffLoopback(String origin) {
        if (origin == null || !(origin.startsWith("http://") || origin.startsWith("ws://"))) {
            return false;
        }
        String host = origin.substring(origin.indexOf("://") + 3);
        int port = host.lastIndexOf(':');
        host = port < 0 ? host : host.substring(0, port);
        boolean loopback = host.equals("localhost") || host.endsWith(".localhost")
                || host.matches("127(\\.\\d{1,3}){3}") || host.equals("[::1]")
                || host.equals("[0:0:0:0:0:0:0:1]");
        return !loopback;
    }

    // ---- the document ----

    private interface Edit {
        void apply(JSONObject doc);
    }

    /** @return false when it could not be written; it is then remembered in memory ({@link #UNWRITTEN}) */
    private static boolean change(File dir, Edit edit) {
        synchronized (LOCK) {
            JSONObject doc = load(dir);
            edit.apply(doc);
            return write(dir, doc);
        }
    }

    /** By the ledger's file: what a failed write would have said, until one succeeds or the IDE closes. */
    private static final Map<String, String> UNWRITTEN = new java.util.HashMap<>();
    /** The files whose failure was told. */
    private static final Set<String> TOLD = new java.util.HashSet<>();

    /** Tests only: the IDE was closed. */
    static void forgetUnwritten() {
        synchronized (LOCK) {
            UNWRITTEN.clear();
            TOLD.clear();
        }
    }

    /** Tells the person that the ledger cannot be written: title, text. A field so a headless test can read it. */
    static volatile java.util.function.BiConsumer<String, String> notice = SecretLedger::tell;

    static void tell(String title, String text) {
        try {
            org.openide.awt.NotificationDisplayer.getDefault().notify(title,
                    javax.swing.UIManager.getIcon("OptionPane.warningIcon"), text, null,
                    org.openide.awt.NotificationDisplayer.Priority.HIGH);
        } catch (RuntimeException | LinkageError ignored) {
            // notifications unavailable (tests, stripped platform): the log has it
        }
    }

    private static boolean write(File dir, JSONObject doc) {
        doc.put("version", 4);
        String file = PersonalState.fileFor(dir, STUDIO).toString();
        String text = fitted(doc);
        try {
            PersonalState.write(dir, STUDIO, text);
            UNWRITTEN.remove(file);
            return true;
        } catch (IOException ex) {
            UNWRITTEN.put(file, text);
            java.util.logging.Logger.getLogger(SecretLedger.class.getName()).log(
                    java.util.logging.Level.WARNING,
                    "API Studio could not record its secret variables for " + dir, ex);
            if (TOLD.add(file)) {
                notice.accept(Bundle.SecretLedger_notWrittenTitle(), Bundle.SecretLedger_notWritten(file));
            }
            return false;
        }
    }

    /**
     * The document as text, small enough to be read back. The bounds keep it
     * far under the limit in use; this is the floor under them, for what
     * they do not add up to. The entries that have been nowhere go first
     * (to forget one is to ask), then the ids a file is known by, then the
     * requests used longest ago. The names of secret variables never go: a
     * forgotten one is a value the person has to set again.
     */
    private static String fitted(JSONObject doc) {
        String text = doc.toString();
        if (PersonalState.fits(text)) {
            return text;
        }
        JSONObject all = requests(doc);
        List<String> order = inOrderOfLoss(all);
        long nowhere = order.stream().filter(id -> hosts(all.optJSONObject(id)).isEmpty()).count();
        order.stream().limit(nowhere).forEach(all::remove);
        text = doc.toString();
        if (PersonalState.fits(text)) {
            return text;
        }
        doc.remove(FILE);
        List<String> rest = order.subList((int) nowhere, order.size());
        while (!PersonalState.fits(text = doc.toString()) && !rest.isEmpty()) {
            int some = Math.max(1, rest.size() / 4);
            rest.subList(0, some).forEach(all::remove);
            rest = rest.subList(some, rest.size());
        }
        return text;
    }

    /** The whole document as this session knows it; an unreadable one is empty. */
    private static JSONObject load(File dir) {
        String unwritten = UNWRITTEN.get(PersonalState.fileFor(dir, STUDIO).toString());
        return unwritten == null ? onDisk(dir) : new JSONObject(unwritten);
    }

    /** The whole document as the next start of the IDE will read it. */
    private static JSONObject onDisk(File dir) {
        String text = PersonalState.read(dir, STUDIO);
        if (text == null || text.isBlank()) {
            return new JSONObject();
        }
        try {
            return new JSONObject(text);
        } catch (JSONException corrupt) {
            return new JSONObject();
        }
    }

    private static JSONObject section(JSONObject doc, String key) {
        JSONObject section = doc.optJSONObject(key);
        if (section == null) {
            section = new JSONObject();
            doc.put(key, section);
        }
        return section;
    }

    private static JSONObject environments(JSONObject doc) {
        return section(doc, ENVIRONMENTS);
    }

    private static JSONObject requests(JSONObject doc) {
        return section(doc, REQUESTS);
    }

    private static JSONObject environment(JSONObject doc, String environmentId) {
        return section(environments(doc), key(environmentId));
    }

    /** The next count: larger than every stamp in the document. */
    private static long tick(JSONObject doc) {
        long next = doc.optLong(TICK, 0) + 1;
        doc.put(TICK, next);
        return next;
    }

    /**
     * Past the cap, entries that have been nowhere go first, then the least
     * recently used. The order matters for a request's token: to forget
     * where one has been is to ask again, and a person who is asked for no
     * reason stops reading.
     */
    private static void trim(JSONObject entries, int max) {
        if (entries.length() <= max) {
            return;
        }
        List<String> order = inOrderOfLoss(entries);
        order.subList(0, order.size() - max).forEach(entries::remove);
    }

    /**
     * The requests' own bounds. A shared file can add entries by itself (a
     * token written into each of its requests is adopted and settled), and
     * none of those has been anywhere: that kind has a cap of its own, so
     * they push out each other and never a token's history.
     */
    private static void trimRequests(JSONObject doc) {
        JSONObject all = requests(doc);
        List<String> nowhere = inOrderOfLoss(all).stream()
                .filter(id -> hosts(all.optJSONObject(id)).isEmpty()).toList();
        if (nowhere.size() > MAX_UNTRAVELLED) {
            nowhere.subList(0, nowhere.size() - MAX_UNTRAVELLED).forEach(all::remove);
        }
        trim(all, MAX_NAMES);
    }

    /** Been nowhere before been somewhere; then the least recently used first. */
    private static List<String> inOrderOfLoss(JSONObject entries) {
        List<String> names = new ArrayList<>(entries.keySet());
        names.sort(java.util.Comparator.comparingInt((String name) -> hosts(entries.optJSONObject(name)).isEmpty() ? 0 : 1)
                .thenComparing(name -> stamp(entries, name)));
        return names;
    }

    private static long stamp(JSONObject entries, String name) {
        JSONObject entry = entries.optJSONObject(name);
        return entry == null ? 0 : entry.optLong(USED, 0);
    }
}
