package org.nmox.studio.apiclient.api;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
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
    "KeptValues_isSecret={0} is a secret variable, and an answer does not replace one. Delete it in Variables… to use the answer’s",
    "KeptValues_isCookie=cookies are kept without a row: see the Session tab",
    "KeptValues_cutShort=the answer was too long to keep whole, and a part of one cannot be read",
    "KeptValues_noName=the row does not name a variable",
    "# {0} - one or more variables, in double braces",
    "# {1} - the name of the request that keeps them",
    "KeptValues_notYet=Not sent — {0} comes from the answer to \"{1}\". Send that request first.",
    "# {0} - one or more variables, in double braces",
    "KeptValues_inAddress=Not sent — {0} was kept from an answer, and an answer does not choose the host a request goes to. Use a variable of the environment there. If it has one of this name, delete the kept value on the Session tab.",
    "# {0} - one or more variables, in double braces",
    "KeptValues_inHeaderName=Not sent — {0} was kept from an answer and cannot be the name of a header.",
    "# {0} - one or more variables, in double braces",
    "KeptValues_movesHost=Not sent — with the value of {0} filled in, this URL goes to another host.",
    "# {0} - one or more variables, in double braces",
    "KeptValues_notUrl=Not sent — the value of {0} has a character in it that a URL cannot carry there, such as a space.",
    "KeptValues_noOrigin=Not sent — it cannot be told which host this URL goes to.",
    "# {0} - the scheme, host and port the request goes to",
    "KeptValues_title=Send a Kept Value to {0}?",
    "# {0} - the scheme, host and port the request goes to",
    "# {1} - one line for each value: the variable, and where it came from",
    "KeptValues_question=This request sends to {0} what another server answered:\n\n{1}\n\nSend only if the two belong together. If you send, the same variable may go from there to {0} again without another question, until you open another project or quit.",
    "# {0} - the variable as a request writes it, in double braces",
    "# {1} - where in the answer it was: data.token",
    "# {2} - the name of the request that was answered",
    "# {3} - the scheme, host and port it came from",
    "KeptValues_line={0}: {1} in the answer to \"{2}\", from {3}",
    "# {0} - the variable as a request writes it, in double braces",
    "# {1} - a header’s name",
    "# {2} - the name of the request that was answered",
    "# {3} - the scheme, host and port it came from",
    "KeptValues_lineHeader={0}: the header {1} of the answer to \"{2}\", from {3}",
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

    /**
     * A value and where it came from. Its text has everything but the value.
     *
     * @param from the row's path or header, as written
     * @param request the name of the request whose answer it was
     * @param giver what that request was, as written: see {@link #giver}
     */
    public record One(String value, String origin, String from, boolean header, String request, String giver) {

        One(String value, String origin) {
            this(value, origin, "", false, "", "");
        }

        @Override
        public String toString() {
            return "One[" + from + ", " + origin + "]";
        }
    }

    /** What is on show: never the value. */
    public record Shown(String name, String environmentId, String origin) {
    }

    /** What is asked: these would go to {@code to}, and came from somewhere else. */
    public record Ask(String to, Map<String, One> values) {

        /** Name to the origin that gave it. */
        public Map<String, String> from() {
            Map<String, String> out = new LinkedHashMap<>();
            values.forEach((name, one) -> out.put(name, one.origin()));
            return out;
        }
    }

    private record Key(String environmentId, String name) {
    }

    /**
     * What a yes is for: this variable, from this row of this request, to
     * this origin. A name alone says nothing: a review agreed to send a
     * {@code locale} on, and a second request then kept the token under it.
     */
    private record Agreed(Key key, String origin, String from, boolean header, String giver, String to) {

        Agreed(String environmentId, String name, One one, String to) {
            this(new Key(environmentId, name), one.origin(), one.from(), one.header(), one.giver(), to);
        }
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
        // a format character can turn a question's line around
        return !name.isEmpty() && name.chars().noneMatch(c -> c == '}' || c == '{' || Character.isWhitespace(c)
                || Character.isISOControl(c) || Character.getType(c) == Character.FORMAT);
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
        String giver = null;
        Object body = null;
        boolean read = false;
        for (Keep k : request.keeps) {
            if (Thread.currentThread().isInterrupted()) {
                break; // cancelled: nobody is waiting for the rest
            }
            if (!k.enabled || blank(k.name) && blank(k.from)) {
                continue;
            }
            String name = name(k);
            String from = k.from == null ? "" : k.from.trim();
            String why = !usable(name) ? Bundle.KeptValues_noName()
                    : secrets.contains(name) ? Bundle.KeptValues_isSecret(braced(name)) : null;
            String value = null;
            if (why == null && k.header && from.toLowerCase(Locale.ROOT).startsWith("set-cookie")) {
                why = Bundle.KeptValues_isCookie();
            } else if (why == null && k.header) {
                value = header(r, from);
                why = value == null ? Bundle.KeptValues_noHeader(from) : null;
            } else if (why == null) {
                if (!read) {
                    body = TestRunner.parsed(r.body()); // once: it can be megabytes, and the rows many
                    read = true;
                }
                Object at = TestRunner.at(body, from);
                at = at == null ? TestRunner.at(body, plain(from)) : at;
                boolean group = at instanceof JSONObject || at instanceof JSONArray;
                value = at == null || at == JSONObject.NULL || at.equals("") || group ? null
                        : at instanceof Number n ? number(n) : String.valueOf(at);
                why = group ? Bundle.KeptValues_notOne(from) : value != null ? null
                        : r.truncated() ? Bundle.KeptValues_cutShort() : Bundle.KeptValues_nothingThere(from);
            }
            if (value != null && (value.length() > MAX_LENGTH || value.chars().anyMatch(Character::isISOControl))) {
                why = Bundle.KeptValues_notALine();
            }
            if (why == null) {
                giver = giver == null ? giver(request) : giver;
                put(new Key(environmentId, name), new One(value, origin, from, k.header, request.name, giver));
            }
            out.add(why == null
                    ? new TestRunner.Result(Bundle.KeptValues_kept(braced(name)), true, Bundle.KeptValues_from(from))
                    : new TestRunner.Result(Bundle.KeptValues_notKept(braced(name)), false, why));
        }
        return out;
    }

    /**
     * The request as it is written, without what it checks and keeps, as a
     * digest. Another request to the same server can answer with something
     * else at the same path, so a yes is for this one; an edited request is
     * another one.
     */
    private static String giver(Request request) {
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                    .digest(WorkspaceIO.sent(request).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException everyJdkHasIt) {
            throw new IllegalStateException(everyJdkHasIt);
        }
    }

    /** As a script would write it: {@code 1} for {@code 1.0}, and every digit of a long id. */
    private static String number(Number n) {
        java.math.BigDecimal d = new java.math.BigDecimal(n.toString()).stripTrailingZeros();
        int exponent = d.precision() - d.scale() - 1;
        if (d.signum() == 0) {
            return "0";
        }
        if (!(n instanceof Double || n instanceof Float || n instanceof java.math.BigDecimal)
                || exponent < 21 && exponent >= -7) {
            return d.toPlainString();
        }
        String digits = d.unscaledValue().abs().toString();
        return (d.signum() < 0 ? "-" : "") + digits.charAt(0) + (digits.length() > 1 ? "." + digits.substring(1) : "")
                + (exponent < 0 ? "e" : "e+") + exponent;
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
        String p = path.startsWith("$.") || path.startsWith("$[") ? path.substring(1) : path;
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
     * Of what this request keeps, the credentials, by the variable's name or
     * by where in the answer they were: a file calls its variables as it likes.
     */
    public static Map<String, String> credentials(Map<String, One> kept, Request request) {
        Map<String, String> out = new LinkedHashMap<>();
        for (Keep k : request.keeps) {
            One one = k.enabled ? kept.get(name(k)) : null;
            String from = one == null ? "" : one.from();
            if (one != null && (CredentialNames.looksLikeCredential(name(k))
                    || CredentialNames.looksLikeCredential(from.substring(from.lastIndexOf('.') + 1)))) {
                out.put(name(k), one.value());
            }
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
        return keepers(w, null);
    }

    /** The same for one request, which cannot be waiting for itself: a list pages on with its own answer. */
    public static Map<String, String> keepers(org.nmox.studio.apiclient.model.ApiModel.Workspace w, Request waiting) {
        Map<String, String> out = new LinkedHashMap<>();
        for (org.nmox.studio.apiclient.model.ApiModel.Collection c : w.collections) {
            for (Request r : c.requests) {
                for (Keep k : r == waiting ? List.<Keep>of() : r.keeps) {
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
        Map<String, One> values = new LinkedHashMap<>(used);
        values.entrySet().removeIf(e -> e.getValue().origin().equals(to)
                || agreed.contains(new Agreed(environmentId, e.getKey(), e.getValue(), to)));
        return new Ask(to, values);
    }

    public synchronized void allow(Ask ask, String environmentId) {
        ask.values().forEach((name, one) -> agreed.add(new Agreed(environmentId, name, one, ask.to())));
    }

    // ---- words ----

    public static String title(Ask ask) {
        return Bundle.KeptValues_title(ask.to());
    }

    public static String question(Ask ask) {
        List<String> lines = new ArrayList<>();
        ask.values().forEach((name, one) -> lines.add(one.header()
                ? Bundle.KeptValues_lineHeader(braced(name), shown(one.from()), shown(one.request()), one.origin())
                : Bundle.KeptValues_line(braced(name), shown(one.from()), shown(one.request()), one.origin())));
        return Bundle.KeptValues_question(ask.to(), String.join("\n", lines));
    }

    /** What a file wrote, for one line of a question. */
    private static String shown(String text) {
        String line = text == null ? "" : text.replaceAll("[\\p{Cntrl}\\p{Cf}\\u2028\\u2029]+", " ").trim();
        return line.length() > 80 ? line.substring(0, 80) + "…" : line;
    }

    public static String notUrl(List<String> names) {
        return Bundle.KeptValues_notUrl(SecretVariables.braced(names));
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
