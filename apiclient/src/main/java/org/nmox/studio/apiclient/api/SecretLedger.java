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
 * What THIS machine knows about a workspace's secret variables, kept beside
 * the send history and never in the shared file: which names it has stored
 * a value for, and which hosts each has been sent to.
 *
 * <p><b>Why it exists.</b> The shared {@code .nmoxapi.json} says which
 * variables are secret, and anyone who can commit to the repository writes
 * that file. Two things followed, both measured by a review:
 * <ul>
 * <li>A request the file brings (an import, a teammate's commit that
 *     changes a host) could name a secret this machine already holds and
 *     have it sent wherever the request points. So a secret remembers the
 *     hosts it has gone to, and the first send to any other host asks.</li>
 * <li>A secret name that arrived with no value adopted whatever an older
 *     variable had left in the same keychain slot. The keychain cannot be
 *     listed, so this is the list: a slot is read only for a name this
 *     machine DEFINED.</li>
 * </ul>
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
 * there writes the developer's real user root.) It holds names, hosts and
 * times, never a value.
 *
 * <p>Disk work, every method: off the EDT. A document that cannot be read
 * is an empty one, which errs toward refusing and asking again.
 */
public final class SecretLedger {

    static final String STUDIO = "api-secrets";
    /** The newest hosts are kept; a secret sent to more than this many is asked about the oldest again. */
    public static final int MAX_HOSTS = 32;
    /** Names per environment; beyond it some are dropped, and their slots are then never read. */
    static final int MAX_NAMES = 2_000;
    /** How long a name the file no longer lists keeps its value. */
    public static final int RETENTION_DAYS = 30;

    private static final String HOSTS = "hosts";
    private static final String GONE = "gone";
    private static final Object LOCK = new Object();

    private SecretLedger() {
    }

    /** The names this machine has stored a value for, in this environment of this folder. */
    public static Set<String> defined(File dir, String environmentId) {
        synchronized (LOCK) {
            JSONObject env = load(dir).optJSONObject(environmentId);
            return env == null ? new LinkedHashSet<>() : new LinkedHashSet<>(env.keySet());
        }
    }

    /** The hosts ({@code host:port}) this secret has been sent to, oldest first. */
    public static List<String> hosts(File dir, String environmentId, String name) {
        synchronized (LOCK) {
            JSONObject env = load(dir).optJSONObject(environmentId);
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

    /** A value was stored under this name. Hosts it already had stay: a retyped value is the same secret. */
    static void define(File dir, String environmentId, String name) {
        change(dir, doc -> {
            JSONObject env = environment(doc, environmentId);
            JSONObject entry = env.optJSONObject(name);
            if (entry == null) {
                env.put(name, new JSONObject().put(HOSTS, new JSONArray()));
            } else {
                entry.remove(GONE);
            }
            trim(env);
        });
    }

    /** The name is gone, and so is where it has been. */
    static void forget(File dir, String environmentId, String name) {
        change(dir, doc -> {
            JSONObject env = doc.optJSONObject(environmentId);
            if (env != null) {
                env.remove(name);
                if (env.isEmpty()) {
                    doc.remove(environmentId);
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
        change(dir, doc -> {
            JSONObject env = environment(doc, environmentId);
            env.put(to, new JSONObject().put(HOSTS, new JSONArray(hosts(env.optJSONObject(from)))));
            trim(env);
        });
    }

    /** The user said this secret may go to this host. */
    public static void allow(File dir, String environmentId, String name, String host) {
        change(dir, doc -> {
            JSONObject env = doc.optJSONObject(environmentId);
            JSONObject entry = env == null ? null : env.optJSONObject(name);
            if (entry == null || host == null) {
                return; // not a secret this machine holds: nothing to remember it for
            }
            List<String> kept = hosts(entry);
            kept.remove(host);
            kept.add(host);
            while (kept.size() > MAX_HOSTS) {
                kept.remove(0);
            }
            entry.put(HOSTS, new JSONArray(kept));
        });
    }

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
            boolean changed = false;
            long limit = RETENTION_DAYS * 24L * 60 * 60 * 1000;
            for (String id : new ArrayList<>(doc.keySet())) {
                JSONObject env = doc.optJSONObject(id);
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
                    doc.remove(id);
                    changed = true;
                }
            }
            if (changed) {
                write(dir, doc);
            }
        }
        return expired;
    }

    /**
     * {@code host:port} of a resolved URL, lower-cased, with the scheme's
     * own port written out so {@code https://api.example.com} and
     * {@code https://api.example.com:443} are one host. Null when the URL
     * has none.
     */
    public static String hostOf(String resolvedUrl) {
        if (resolvedUrl == null) {
            return null;
        }
        try {
            java.net.URI uri = java.net.URI.create(resolvedUrl.trim());
            String host = uri.getHost();
            if (host == null || host.isBlank()) {
                return null;
            }
            int port = uri.getPort();
            if (port < 0) {
                String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
                port = scheme.equals("https") || scheme.equals("wss") ? 443 : 80;
            }
            return host.toLowerCase(Locale.ROOT) + ":" + port;
        } catch (IllegalArgumentException malformed) {
            return null;
        }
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
        String text = new JSONObject().put("version", 1).put("environments", doc).toString(2);
        try {
            PersonalState.write(dir, STUDIO, text);
        } catch (IOException ex) {
            // names and hosts only; losing them costs a question asked again
            java.util.logging.Logger.getLogger(SecretLedger.class.getName()).log(
                    java.util.logging.Level.WARNING,
                    "API Studio could not record its secret variables for " + dir, ex);
        }
    }

    private static JSONObject load(File dir) {
        String text = PersonalState.read(dir, STUDIO);
        if (text == null || text.isBlank()) {
            return new JSONObject();
        }
        try {
            JSONObject environments = new JSONObject(text).optJSONObject("environments");
            return environments == null ? new JSONObject() : environments;
        } catch (JSONException corrupt) {
            return new JSONObject();
        }
    }

    private static JSONObject environment(JSONObject doc, String environmentId) {
        JSONObject env = doc.optJSONObject(environmentId);
        if (env == null) {
            env = new JSONObject();
            doc.put(environmentId, env);
        }
        return env;
    }

    private static void trim(JSONObject env) {
        if (env.length() > MAX_NAMES) {
            List<String> names = new ArrayList<>(env.keySet());
            for (int i = 0; i < names.size() - MAX_NAMES; i++) {
                env.remove(names.get(i));
            }
        }
    }
}
