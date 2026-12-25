package org.nmox.studio.apiclient.api;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;
import org.nmox.studio.apiclient.model.ApiModel.Keep;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.openide.util.NbBundle.Messages;

/**
 * Values requests have kept from their answers: the token a login gives,
 * the id of what was just created. A later request names one as
 * {@code {{token}}}, like any variable.
 *
 * <p>In memory only, for one project and one environment, like the
 * {@link CookieJar}: a token is a credential, and it is in no file.
 *
 * <p>A SERVER wrote each of these, and that decides where one may go.
 * <ul>
 * <li>Back to the origin that gave it: without a question.</li>
 * <li>To another origin: after a question that names both, once.</li>
 * <li>Never into the scheme, host or port of a URL, nor a header's name:
 *     an answer does not choose where the next request goes.</li>
 * <li>Never on, with a redirect to another origin.</li>
 * </ul>
 */
@Messages({
    "# {0} - the variable as a request writes it, in double braces",
    "KeptValues_kept=Kept {0}",
    "# {0} - the variable as a request writes it, in double braces",
    "KeptValues_notKept=Keep {0}",
    "# {0} - where in the answer the value was: data.token, or a header’s name",
    "KeptValues_from=from {0}",
    "# {0} - where in the answer the value should be: data.token",
    "KeptValues_nothingThere=the answer has nothing at {0}",
    "# {0} - where in the answer it is: data.user",
    "KeptValues_notOne={0} is a list or a group, not one value",
    "# {0} - a header’s name",
    "KeptValues_noHeader=the answer has no header {0}",
    "KeptValues_notALine=the value is too long, or has a line break in it",
    "# {0} - the variable as a request writes it, in double braces",
    "KeptValues_isSecret={0} is a secret variable, and an answer does not replace one",
    "KeptValues_noName=the row does not name a variable",
    "# {0} - one or more variables, in double braces",
    "# {1} - the name of the request that keeps them",
    "KeptValues_notYet=Not sent — {0} comes from the answer to \"{1}\". Send that request first.",
    "# {0} - one or more variables, in double braces",
    "KeptValues_inAddress=Not sent — {0} was kept from an answer, and an answer does not choose the host a request goes to. Use a variable of the environment there.",
    "# {0} - one or more variables, in double braces",
    "KeptValues_inHeaderName=Not sent — {0} was kept from an answer and cannot be the name of a header.",
    "# {0} - one or more variables, in double braces",
    "KeptValues_movesHost=Not sent — with the value of {0} filled in, this URL goes to another host.",
    "KeptValues_noOrigin=Not sent — it cannot be told which host this URL goes to.",
    "# {0} - the scheme, host and port the request goes to",
    "KeptValues_title=Send a Kept Value to {0}?",
    "# {0} - the scheme, host and port the request goes to",
    "# {1} - one line for each value: the variable, and where it came from",
    "KeptValues_question=This request sends to {0} what another server answered:\n\n{1}\n\nSend only if the two belong together. If you send, the same variable may go from there to {0} again without another question, until you open another project or quit.",
    "# {0} - the variable as a request writes it, in double braces",
    "# {1} - the scheme, host and port it came from",
    "KeptValues_line={0}, from {1}",
    "# {0} - one or more variables, in double braces",
    "# {1} - the scheme, host and port the request goes to",
    "KeptValues_declined=Not sent — you chose not to send {0} to {1}.",
    "# {0} - one or more variables, in double braces",
    "# {1} - the scheme, host and port the request goes to",
    "KeptValues_nobody=Not sent — {0} would go to {1}, which did not give it, and there is nobody to ask."
})
public final class KeptValues {

    /** A signed token is the longest thing worth keeping. */
    static final int MAX_LENGTH = 16 * 1024;
    private static final int MAX_KEPT = 500;

    /** A value and the origin that answered with it. Its text is the origin alone. */
    public record One(String value, String origin) {

        @Override
        public String toString() {
            return "One[" + origin + "]";
        }
    }

    /** What is on show: never the value. */
    public record Shown(String name, String environmentId, String origin) {
    }

    /** What is asked: these would go to {@code to}, and came from somewhere else. */
    public record Ask(String to, Map<String, String> from) {
    }

    private record Key(String environmentId, String name) {
    }

    private record Agreed(Key key, String from, String to) {
    }

    private final Map<Key, One> kept = new LinkedHashMap<>();
    private final Set<Agreed> agreed = new LinkedHashSet<>();

    /** This environment's, as they are now: what one send works from. */
    public synchronized Map<String, One> of(String environmentId) {
        Map<String, One> out = new LinkedHashMap<>();
        kept.forEach((k, v) -> {
            if (k.environmentId().equals(environmentId)) {
                out.put(k.name(), v);
            }
        });
        return out;
    }

    public synchronized List<Shown> shown() {
        List<Shown> out = new ArrayList<>();
        kept.forEach((k, v) -> out.add(new Shown(k.name(), k.environmentId(), v.origin())));
        return out;
    }

    public synchronized void remove(Shown one) {
        kept.remove(new Key(one.environmentId(), one.name()));
    }

    public synchronized void clear() {
        kept.clear();
        agreed.clear();
    }

    /** The names a request keeps under, as typed or in the braces it is used with. */
    static String name(Keep k) {
        String name = k.name == null ? "" : k.name.trim();
        return name.startsWith("{{") && name.endsWith("}}") ? name.substring(2, name.length() - 2).trim() : name;
    }

    private static boolean usable(String name) {
        return !name.isEmpty() && name.chars().noneMatch(c -> c == '}' || c == '{' || Character.isWhitespace(c));
    }

    /**
     * Takes what this request keeps out of its answer, one line for each
     * row, for the Tests tab and a run's verdict. An answer of 400 or more
     * keeps nothing and says nothing: what is wrong with it is not that.
     *
     * @param origin where the LAST answer came from, after any redirect
     */
    public List<TestRunner.Result> take(Request request, ApiResponse r, String origin, String environmentId,
            Set<String> secrets) {
        List<TestRunner.Result> out = new ArrayList<>();
        if (!r.reached() || r.status() >= 400 || origin == null) {
            return out;
        }
        for (Keep k : request.keeps) {
            if (!k.enabled || blank(k.name) && blank(k.from)) {
                continue;
            }
            String name = name(k);
            String from = k.from == null ? "" : k.from.trim();
            String why = !usable(name) ? Bundle.KeptValues_noName()
                    : secrets.contains(name) ? Bundle.KeptValues_isSecret(braced(name)) : null;
            String value = null;
            if (why == null && k.header) {
                value = header(r, from);
                why = value == null ? Bundle.KeptValues_noHeader(from) : null;
            } else if (why == null) {
                Object at = TestRunner.at(r.body(), from);
                at = at == null ? TestRunner.at(r.body(), plain(from)) : at;
                boolean group = at instanceof JSONObject || at instanceof JSONArray;
                value = at == null || at == JSONObject.NULL || at.equals("") || group ? null : String.valueOf(at);
                why = group ? Bundle.KeptValues_notOne(from) : value == null ? Bundle.KeptValues_nothingThere(from) : null;
            }
            if (value != null && (value.length() > MAX_LENGTH || value.chars().anyMatch(Character::isISOControl))) {
                why = Bundle.KeptValues_notALine();
            }
            if (why == null) {
                put(new Key(environmentId, name), new One(value, origin));
            }
            out.add(why == null
                    ? new TestRunner.Result(Bundle.KeptValues_kept(braced(name)), true, Bundle.KeptValues_from(from))
                    : new TestRunner.Result(Bundle.KeptValues_notKept(braced(name)), false, why));
        }
        return out;
    }

    private synchronized void put(Key key, One one) {
        kept.remove(key);
        kept.put(key, one);
        if (kept.size() > MAX_KEPT) {
            kept.remove(kept.keySet().iterator().next());
        }
    }

    private static boolean blank(String text) {
        return text == null || text.isBlank();
    }

    private static String header(ApiResponse r, String name) {
        for (Map.Entry<String, List<String>> h : r.headers().entrySet()) {
            if (h.getKey() != null && h.getKey().equalsIgnoreCase(name) && !h.getValue().isEmpty()) {
                return h.getValue().get(0);
            }
        }
        return null;
    }

    /** {@code $.items[0].id} as {@code items.0.id}: people paste a path from elsewhere. */
    static String plain(String path) {
        String p = path.startsWith("$") ? path.substring(1) : path;
        p = p.replaceAll("\\[(\\d+)]", ".$1");
        return p.startsWith(".") ? p.substring(1) : p;
    }

    /**
     * Which of the kept values a request sends, name to value. The request's
     * names that are secrets of the environment are the keychain's.
     */
    public static Map<String, One> used(Map<String, One> kept, Request request, Set<String> secrets) {
        Set<String> names = new LinkedHashSet<>(kept.keySet());
        names.removeAll(secrets);
        Map<String, One> out = new LinkedHashMap<>();
        for (String name : SecretVariables.named(request, names)) {
            out.put(name, kept.get(name));
        }
        return out;
    }

    /**
     * Why a request is refused for a value nobody has kept yet, or null.
     *
     * @param keepers the names the workspace's requests keep, each with the
     *        name of the first request that does
     * @param known the names that have a value already
     */
    public static String notYet(Request request, Map<String, String> keepers, Set<String> known) {
        Set<String> waiting = new LinkedHashSet<>(keepers.keySet());
        waiting.removeAll(known);
        List<String> named = SecretVariables.named(request, waiting);
        if (named.isEmpty()) {
            return null;
        }
        String from = keepers.get(named.get(0));
        named.removeIf(n -> !from.equals(keepers.get(n)));
        return Bundle.KeptValues_notYet(SecretVariables.braced(named), from);
    }

    /** The names the requests of a workspace keep, each with the request that does. */
    public static Map<String, String> keepers(org.nmox.studio.apiclient.model.ApiModel.Workspace w) {
        Map<String, String> out = new LinkedHashMap<>();
        for (org.nmox.studio.apiclient.model.ApiModel.Collection c : w.collections) {
            for (Request r : c.requests) {
                for (Keep k : r.keeps) {
                    if (k.enabled && usable(name(k))) {
                        out.putIfAbsent(name(k), r.name);
                    }
                }
            }
        }
        return out;
    }

    /** Those of {@code used} that this origin did not give, and that nobody has agreed to send it. */
    public synchronized Ask unasked(Map<String, One> used, String environmentId, String to) {
        Map<String, String> from = new LinkedHashMap<>();
        used.forEach((name, one) -> {
            if (!one.origin().equals(to)
                    && !agreed.contains(new Agreed(new Key(environmentId, name), one.origin(), to))) {
                from.put(name, one.origin());
            }
        });
        return new Ask(to, from);
    }

    public synchronized void allow(Ask ask, String environmentId) {
        ask.from().forEach((name, from) -> agreed.add(new Agreed(new Key(environmentId, name), from, ask.to())));
    }

    // ---- words ----

    public static String title(Ask ask) {
        return Bundle.KeptValues_title(ask.to());
    }

    public static String question(Ask ask) {
        List<String> lines = new ArrayList<>();
        ask.from().forEach((name, from) -> lines.add(Bundle.KeptValues_line(braced(name), from)));
        return Bundle.KeptValues_question(ask.to(), String.join("\n", lines));
    }

    public static String declined(Ask ask) {
        return Bundle.KeptValues_declined(names(ask.from().keySet()), ask.to());
    }

    public static String nobody(Ask ask) {
        return Bundle.KeptValues_nobody(names(ask.from().keySet()), ask.to());
    }

    public static String inAddress(List<String> names) {
        return Bundle.KeptValues_inAddress(SecretVariables.braced(names));
    }

    public static String inHeaderName(List<String> names) {
        return Bundle.KeptValues_inHeaderName(SecretVariables.braced(names));
    }

    public static String movesHost(Set<String> names) {
        return Bundle.KeptValues_movesHost(names(names));
    }

    public static String noOrigin() {
        return Bundle.KeptValues_noOrigin();
    }

    private static String names(Set<String> names) {
        return SecretVariables.braced(List.copyOf(names));
    }

    private static String braced(String name) {
        return SecretVariables.braced(List.of(name));
    }
}
