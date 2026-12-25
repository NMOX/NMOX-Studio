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
 * <p><b>Saved tokens are asked about once per origin, not once per
 * request.</b> The same review counted three questions for three requests
 * to one API. Each request's token still keeps its own list of origins, and
 * the workspace keeps the origins the person has approved for saved tokens
 * at all ({@link #workspaceTokens}): a token that has been nowhere goes to
 * such an origin unasked; a token that HAS been somewhere asks before it
 * goes anywhere else, whatever the workspace approved for the others. A
 * token an older release kept under the bare request id belongs to nobody
 * provably, so the origins approved for those are a list of their own.
 *
 * <p><b>A name the file stops listing</b> is not removed at once. The file
 * changes under a {@code git checkout}: a secret added on one branch is
 * absent on another, and deleting its value on the way out would destroy
 * the only copy before the way back. The name is marked gone with the
 * time; it is removed, value and all, once it has stayed gone for {@link
 * #RETENTION_DAYS} days ({@link SecretVariables#reconcile}). A name the
 * user removes in the Variables dialog is removed then and there.
 *
 * <p><b>Where.</b> {@link PersonalState}, document {@code api-secrets}, one
 * per workspace folder: outside the project, bounded on read, atomic on
 * write, and redirected by tests. (Not {@code Preferences}: a unit test
 * there writes the developer's real user root.) It holds names, request
 * ids, origins and counters, never a value. No release shipped an earlier
 * shape of it, so there is nothing to migrate: an entry written with a
 * bare {@code host:port} matches no origin and is asked about again.
 *
 * <p>Disk work, every method: off the EDT. A document that cannot be read
 * is an empty one, which errs toward refusing and asking again.
 */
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
    /** How long a name the file no longer lists keeps its value. */
    public static final int RETENTION_DAYS = 30;

    /** Origins a workspace may have approved for its saved tokens; the oldest go first. */
    static final int MAX_WORKSPACE_HOSTS = 256;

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
    private static final String GONE = "gone";
    /** When the entry was last defined, approved or sent: a count, not a time, so two in one millisecond still have an order. */
    private static final String USED = "used";
    private static final Object LOCK = new Object();

    private SecretLedger() {
    }

    // ---- secret variables ----

    /** The names this machine has stored a value for, in this environment of this folder. */
    public static Set<String> defined(File dir, String environmentId) {
        synchronized (LOCK) {
            JSONObject env = environments(load(dir)).optJSONObject(environmentId);
            return env == null ? new LinkedHashSet<>() : new LinkedHashSet<>(env.keySet());
        }
    }

    /** The origins ({@code scheme://host:port}) this secret has been sent to, oldest first. */
    public static List<String> hosts(File dir, String environmentId, String name) {
        synchronized (LOCK) {
            JSONObject env = environments(load(dir)).optJSONObject(environmentId);
            return hosts(env == null ? null : env.optJSONObject(name));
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
            JSONObject env = environments(load(dir)).optJSONObject(environmentId);
            return places(env == null ? null : env.optJSONObject(name));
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

    /** A value was stored under this name. Origins it already had stay: a retyped value is the same secret. */
    static void define(File dir, String environmentId, String name) {
        change(dir, doc -> {
            JSONObject env = environment(doc, environmentId);
            JSONObject entry = env.optJSONObject(name);
            if (entry == null) {
                entry = new JSONObject().put(HOSTS, new JSONArray());
                env.put(name, entry);
            } else {
                entry.remove(GONE);
            }
            entry.put(USED, tick(doc));
            trim(env);
        });
    }

    /** The name is gone, and so is where it has been. */
    static void forget(File dir, String environmentId, String name) {
        change(dir, doc -> {
            JSONObject env = environments(doc).optJSONObject(environmentId);
            if (env != null) {
                env.remove(name);
                if (env.isEmpty()) {
                    environments(doc).remove(environmentId);
                }
            }
        });
    }

    /**
     * The same secret is about to be known under a second name: where it
     * has been goes with it. The first name stays until the rename is in
     * the file ({@link #forget} then).
     */
    static void copy(File dir, String environmentId, String from, String to) {
        copyAll(dir, environmentId, Map.of(from, to));
    }

    /**
     * Several renames of one edit, as ONE step: every source is read before
     * any target is written. Done one after another, two secrets that swap
     * names both ended with the first one's approvals (a review measured
     * it): {@code a -> b} wrote b, and {@code b -> a} then copied that.
     */
    static void copyAll(File dir, String environmentId, Map<String, String> fromTo) {
        if (fromTo.isEmpty()) {
            return;
        }
        change(dir, doc -> {
            JSONObject env = environment(doc, environmentId);
            Map<String, Map<String, Set<Place>>> been = new LinkedHashMap<>();
            fromTo.keySet().forEach(from -> been.put(from, places(env.optJSONObject(from))));
            fromTo.forEach((from, to) -> env.put(to, entry(been.get(from), tick(doc))));
            trim(env);
        });
    }

    /**
     * A refused edit: each of these names gets back the origins, and the
     * places at each, that it had before the edit renamed another secret
     * over it.
     */
    static void restoreHosts(File dir, String environmentId, Map<String, Map<String, Set<Place>>> hostsBefore) {
        if (hostsBefore.isEmpty()) {
            return;
        }
        change(dir, doc -> {
            JSONObject env = environment(doc, environmentId);
            hostsBefore.forEach((name, been) -> env.put(name, entry(been, tick(doc))));
        });
    }

    /** The user said this secret may go to this origin, in these places of a request. */
    public static void allow(File dir, String environmentId, String name, String origin, Set<Place> in) {
        change(dir, doc -> {
            JSONObject env = environments(doc).optJSONObject(environmentId);
            JSONObject entry = env == null ? null : env.optJSONObject(name);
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
            JSONObject env = environments(doc).optJSONObject(environmentId);
            List<JSONObject> entries = new ArrayList<>();
            for (String name : names) {
                JSONObject entry = env == null ? null : env.optJSONObject(name);
                if (entry != null) {
                    entries.add(entry);
                }
            }
            JSONObject request = requestId == null ? null : requests(doc).optJSONObject(requestId);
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
            return hosts(requests(load(dir)).optJSONObject(requestId));
        }
    }

    /** The user said this request's credential may go to this origin. */
    public static void allowToken(File dir, String requestId, String origin) {
        if (requestId == null || origin == null) {
            return;
        }
        change(dir, doc -> {
            JSONObject all = requests(doc);
            JSONObject entry = all.optJSONObject(requestId);
            if (entry == null) {
                entry = new JSONObject().put(HOSTS, new JSONArray());
                all.put(requestId, entry);
            }
            entry.put(HOSTS, new JSONArray(newest(hosts(entry), origin, MAX_HOSTS)));
            entry.put(USED, tick(doc));
            trim(all);
        });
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
     * @param workspace the origins the person approved for this workspace's
     *        saved tokens
     * @param workspaceOlder the origins approved for tokens an older release
     *        kept under the bare request id
     * @param olderSettled true when the older release's token for this
     *        request is not to be looked at again here: it was adopted, or
     *        this workspace has had a token of its own for the request since
     */
    public record Tokens(List<String> been, Set<String> workspace, Set<String> workspaceOlder,
            boolean olderSettled) {
    }

    public static Tokens tokens(File dir, String requestId) {
        synchronized (LOCK) {
            JSONObject doc = load(dir);
            JSONObject entry = requestId == null ? null : requests(doc).optJSONObject(requestId);
            JSONObject all = section(doc, TOKENS);
            return new Tokens(hosts(entry), new LinkedHashSet<>(hosts(all)),
                    new LinkedHashSet<>(strings(all.optJSONArray(OLDER))),
                    entry != null && entry.optBoolean(OLDER, false));
        }
    }

    /** The origins the person approved for this workspace's saved tokens. */
    public static Set<String> workspaceTokens(File dir) {
        return tokens(dir, null).workspace();
    }

    /**
     * The user said a saved token of this workspace may go to this origin:
     * the next one that has been nowhere goes there unasked.
     *
     * @param older the yes was to the question about a token an older
     *        release kept. That question says more than the other one (the
     *        token may be another project's), so its yes covers both lists;
     *        a yes to the other one does not cover this.
     */
    public static void allowWorkspaceTokens(File dir, String origin, boolean older) {
        if (origin == null) {
            return;
        }
        change(dir, doc -> {
            JSONObject all = section(doc, TOKENS);
            all.put(HOSTS, new JSONArray(newest(hosts(all), origin, MAX_WORKSPACE_HOSTS)));
            if (older) {
                all.put(OLDER, new JSONArray(newest(strings(all.optJSONArray(OLDER)), origin, MAX_WORKSPACE_HOSTS)));
            }
        });
    }

    /** A request was duplicated with its token: where the token has been goes with the copy. */
    public static void copyToken(File dir, String fromRequestId, String toRequestId) {
        if (fromRequestId == null || toRequestId == null) {
            return;
        }
        change(dir, doc -> {
            JSONObject all = requests(doc);
            List<String> been = hosts(all.optJSONObject(fromRequestId));
            if (!been.isEmpty()) {
                all.put(toRequestId, new JSONObject().put(HOSTS, new JSONArray(been)).put(USED, tick(doc)));
                trim(all);
            }
        });
    }

    /**
     * For each of these requests, the token an older release kept under the
     * bare id is not looked at again in this workspace: it was adopted, or
     * the person saved a token of their own here. Without this a token the
     * person CLEARED would come back from the older slot, which is never
     * emptied ({@code ApiSecrets.adoptLegacyToken}). One write, and none
     * when nothing changes.
     */
    public static void settleOlder(File dir, java.util.Collection<String> requestIds) {
        if (requestIds.isEmpty()) {
            return;
        }
        synchronized (LOCK) {
            JSONObject doc = load(dir);
            JSONObject all = requests(doc);
            boolean changed = false;
            for (String id : requestIds) {
                JSONObject entry = id == null ? null : all.optJSONObject(id);
                if (id == null || (entry != null && entry.optBoolean(OLDER, false))) {
                    continue;
                }
                if (entry == null) {
                    entry = new JSONObject().put(HOSTS, new JSONArray()).put(USED, tick(doc));
                    all.put(id, entry);
                }
                entry.put(OLDER, true);
                changed = true;
            }
            if (changed) {
                trim(all);
                write(dir, doc);
            }
        }
    }

    /**
     * Those of these requests that are not settled yet ({@link
     * #settleOlder}): the ones a save still has to check, once, for a token
     * that really reached the keychain. One read.
     */
    public static List<String> unsettled(File dir, java.util.Collection<String> requestIds) {
        List<String> out = new ArrayList<>();
        if (requestIds.isEmpty()) {
            return out;
        }
        synchronized (LOCK) {
            JSONObject all = requests(load(dir));
            for (String id : requestIds) {
                JSONObject entry = id == null ? null : all.optJSONObject(id);
                if (id != null && (entry == null || !entry.optBoolean(OLDER, false))) {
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
            return !known.isEmpty() && !fileIds.isEmpty() && java.util.Collections.disjoint(known, fileIds);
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
            if (known.containsAll(fileIds)) {
                return;
            }
            known.addAll(fileIds);
            List<String> kept = new ArrayList<>(known);
            if (kept.size() > MAX_NAMES) {
                kept = kept.subList(kept.size() - MAX_NAMES, kept.size());
            }
            file.put(IDS, new JSONArray(kept));
            write(dir, doc);
        }
    }

    // ---- reconcile ----

    /**
     * A workspace was read: its file lists {@code listed} (environment id to
     * secret names). A name this machine holds that the file does not list
     * is marked gone, a gone name that is listed again is not gone any
     * more, and the names gone for {@link #RETENTION_DAYS} days come back
     * for the caller to delete from the keychain; they are forgotten here.
     *
     * @return environment id to the names whose time is up
     */
    static Map<String, List<String>> reconcile(File dir, Map<String, Set<String>> listed, long now) {
        Map<String, List<String>> expired = new LinkedHashMap<>();
        synchronized (LOCK) {
            JSONObject doc = load(dir);
            JSONObject all = environments(doc);
            boolean changed = false;
            long limit = RETENTION_DAYS * 24L * 60 * 60 * 1000;
            for (String id : new ArrayList<>(all.keySet())) {
                JSONObject env = all.optJSONObject(id);
                if (env == null) {
                    continue;
                }
                Set<String> here = listed.getOrDefault(id, Set.of());
                for (String name : new ArrayList<>(env.keySet())) {
                    JSONObject entry = env.optJSONObject(name);
                    if (entry == null) {
                        env.remove(name);
                        changed = true;
                    } else if (here.contains(name)) {
                        if (entry.has(GONE)) {
                            entry.remove(GONE);
                            changed = true;
                        }
                    } else if (!entry.has(GONE)) {
                        entry.put(GONE, now);
                        changed = true;
                    } else if (now - entry.optLong(GONE, now) >= limit) {
                        expired.computeIfAbsent(id, k -> new ArrayList<>()).add(name);
                        env.remove(name);
                        changed = true;
                    }
                }
                if (env.isEmpty()) {
                    all.remove(id);
                    changed = true;
                }
            }
            if (changed) {
                write(dir, doc);
            }
        }
        return expired;
    }

    // ---- origins ----

    /**
     * {@code scheme://host:port} of a resolved URL, lower-cased, with the
     * scheme's own port written out, so {@code https://api.example.com} and
     * {@code https://api.example.com:443} are one origin and
     * {@code http://api.example.com:443} is another. Null when the URL has
     * no scheme or no host.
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
            return scheme + "://" + host.toLowerCase(Locale.ROOT) + ":" + port;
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

    private static void change(File dir, Edit edit) {
        synchronized (LOCK) {
            JSONObject doc = load(dir);
            edit.apply(doc);
            write(dir, doc);
        }
    }

    private static void write(File dir, JSONObject doc) {
        doc.put("version", 3);
        try {
            PersonalState.write(dir, STUDIO, doc.toString(2));
        } catch (IOException ex) {
            // names and origins only; losing them costs a question asked again
            java.util.logging.Logger.getLogger(SecretLedger.class.getName()).log(
                    java.util.logging.Level.WARNING,
                    "API Studio could not record its secret variables for " + dir, ex);
        }
    }

    /** The whole document; an unreadable one is empty. */
    private static JSONObject load(File dir) {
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
        return section(environments(doc), environmentId);
    }

    /** The next count: larger than every stamp in the document. */
    private static long tick(JSONObject doc) {
        long next = doc.optLong(TICK, 0) + 1;
        doc.put(TICK, next);
        return next;
    }

    /**
     * Past the cap, entries that have been nowhere go first, then the least
     * recently used. The order matters for a request's token: one with no
     * history goes unasked to an origin the workspace approved, so to forget
     * where a token has been is to stop asking when it is re-aimed. A shared
     * file can add two thousand entries on its own (a token written into each
     * of two thousand requests is adopted and settled); none of those has
     * been anywhere, so they push out each other and never a token's history.
     */
    private static void trim(JSONObject entries) {
        if (entries.length() <= MAX_NAMES) {
            return;
        }
        List<String> names = new ArrayList<>(entries.keySet());
        names.sort(java.util.Comparator.comparingInt((String name) -> hosts(entries.optJSONObject(name)).isEmpty() ? 0 : 1)
                .thenComparing(name -> stamp(entries, name)));
        for (int i = 0; i < names.size() - MAX_NAMES; i++) {
            entries.remove(names.get(i));
        }
    }

    private static long stamp(JSONObject entries, String name) {
        JSONObject entry = entries.optJSONObject(name);
        return entry == null ? 0 : entry.optLong(USED, 0);
    }
}
