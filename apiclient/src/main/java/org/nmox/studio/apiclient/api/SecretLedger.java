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

    private static final String ENVIRONMENTS = "environments";
    private static final String REQUESTS = "requests";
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
        List<String> out = new ArrayList<>();
        JSONArray hosts = entry == null ? null : entry.optJSONArray(HOSTS);
        if (hosts != null) {
            for (int i = 0; i < hosts.length(); i++) {
                if (hosts.opt(i) instanceof String s && !s.isBlank()) {
                    out.add(s);
                }
            }
        }
        return out;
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
            Map<String, List<String>> been = new LinkedHashMap<>();
            fromTo.keySet().forEach(from -> been.put(from, hosts(env.optJSONObject(from))));
            fromTo.forEach((from, to) -> env.put(to, new JSONObject()
                    .put(HOSTS, new JSONArray(been.get(from))).put(USED, tick(doc))));
            trim(env);
        });
    }

    /** A refused edit: each of these names gets back the origins it had before the edit renamed another secret over it. */
    static void restoreHosts(File dir, String environmentId, Map<String, List<String>> hostsBefore) {
        if (hostsBefore.isEmpty()) {
            return;
        }
        change(dir, doc -> {
            JSONObject env = environment(doc, environmentId);
            hostsBefore.forEach((name, been) -> env.put(name, new JSONObject()
                    .put(HOSTS, new JSONArray(been)).put(USED, tick(doc))));
        });
    }

    /** The user said this secret may go to this origin. */
    public static void allow(File dir, String environmentId, String name, String origin) {
        change(dir, doc -> {
            JSONObject env = environments(doc).optJSONObject(environmentId);
            JSONObject entry = env == null ? null : env.optJSONObject(name);
            if (entry == null || origin == null) {
                return; // not a secret this machine holds: nothing to remember it for
            }
            remember(doc, entry, origin);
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
            remember(doc, entry, origin);
            trim(all);
        });
    }

    private static void remember(JSONObject doc, JSONObject entry, String origin) {
        List<String> kept = hosts(entry);
        kept.remove(origin);
        kept.add(origin);
        while (kept.size() > MAX_HOSTS) {
            kept.remove(0);
        }
        entry.put(HOSTS, new JSONArray(kept));
        entry.put(USED, tick(doc));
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
        doc.put("version", 2);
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

    /** Past the cap, the least recently used entries go. */
    private static void trim(JSONObject entries) {
        if (entries.length() <= MAX_NAMES) {
            return;
        }
        List<String> names = new ArrayList<>(entries.keySet());
        names.sort((a, b) -> Long.compare(stamp(entries, a), stamp(entries, b)));
        for (int i = 0; i < names.size() - MAX_NAMES; i++) {
            entries.remove(names.get(i));
        }
    }

    private static long stamp(JSONObject entries, String name) {
        JSONObject entry = entries.optJSONObject(name);
        return entry == null ? 0 : entry.optLong(USED, 0);
    }
}
