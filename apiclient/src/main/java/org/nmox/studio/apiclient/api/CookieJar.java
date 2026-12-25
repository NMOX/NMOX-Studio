package org.nmox.studio.apiclient.api;

import java.net.URI;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.LongSupplier;
import org.nmox.studio.core.util.Collate;

/**
 * The cookies servers set while a project is open: log in with one request
 * and the next one is logged in, as in a browser (RFC 6265).
 *
 * <p>In memory only. A session cookie is a credential, so it is in no file,
 * no history, no copied command, and it ends with the window's project or
 * the IDE. A project gets its own jar, and a send keeps the jar it began
 * with: an answer that arrives after the window moved on lands in the old
 * one.
 *
 * <p>Stricter than the RFC in two places. A cookie that arrived over https
 * is never sent over http, whether or not the server wrote {@code Secure},
 * except to this machine itself. And a {@code Domain} of one label, or on a numeric address, is refused:
 * there is no public suffix list here, so {@code co.uk} itself is not
 * recognised (ledger 153).
 *
 * <p>{@code Secure} from an http server is taken from this machine only,
 * as browsers do: a development server often writes it.
 */
public final class CookieJar {

    /** One name and value longer than this is not kept (RFC 6265bis, and every browser). */
    static final int MAX_LENGTH = 4096;
    /** For one host; the oldest goes first. */
    static final int MAX_PER_HOST = 50;
    static final int MAX_ALL = 1000;
    /** No cookie lives longer than this, whatever it says. */
    private static final long LONGEST = 400L * 24 * 60 * 60 * 1000;

    /**
     * What is on show of a cookie. Never its value: {@link #toString} is a
     * record's own and could end up in a log.
     *
     * @param expires epoch millis, or 0 for one that lasts as long as the jar
     */
    public record Shown(String name, String host, String path, long expires) {
    }

    /** The values one send put on the wire: for {@link SecretRedaction} alone, so its own text is a count. */
    public record Sent(List<String> values) {

        static final Sent NOTHING = new Sent(List.of());

        static Sent of(java.util.Collection<Map.Entry<String, String>> cookies) {
            return new Sent(cookies.stream().map(Map.Entry::getValue).toList());
        }

        @Override
        public String toString() {
            return "Sent[" + values.size() + "]";
        }
    }

    /** @param domain the host, or the domain when {@code sub} (its subdomains get it too) */
    private record Key(String name, String domain, String path) {
    }

    private static final class Kept {
        String value;
        boolean sub;
        boolean secure;
        long expires;
        long order;
    }

    private final Map<Key, Kept> kept = new LinkedHashMap<>();
    private final LongSupplier clock;
    private long next;

    public CookieJar() {
        this(System::currentTimeMillis);
    }

    CookieJar(LongSupplier clock) {
        this.clock = clock;
    }

    /** What to send to this address: name to value, the longer path first. Empty when there is nothing. */
    public synchronized List<Map.Entry<String, String>> forUrl(String url) {
        URI uri = uri(url);
        if (uri == null) {
            return List.of();
        }
        dropExpired();
        String host = host(uri);
        String path = uri.getRawPath() == null || uri.getRawPath().isEmpty() ? "/" : uri.getRawPath();
        boolean safe = https(uri) || loopback(host);
        List<Map.Entry<Key, Kept>> found = new ArrayList<>();
        for (Map.Entry<Key, Kept> e : kept.entrySet()) {
            Key k = e.getKey();
            if ((k.domain().equals(host) || e.getValue().sub && under(host, k.domain()))
                    && onPath(path, k.path()) && (safe || !e.getValue().secure)) {
                found.add(e);
            }
        }
        found.sort(Comparator.<Map.Entry<Key, Kept>>comparingInt(e -> -e.getKey().path().length())
                .thenComparingLong(e -> e.getValue().order));
        List<Map.Entry<String, String>> out = new ArrayList<>();
        for (Map.Entry<Key, Kept> e : found) {
            out.add(Map.entry(e.getKey().name(), e.getValue().value));
        }
        return out;
    }

    /** Takes in what an answer from this address set, one {@code Set-Cookie} line each. */
    public synchronized void take(String url, List<String> setCookies) {
        URI uri = uri(url);
        if (uri == null) {
            return;
        }
        for (String line : setCookies) {
            take(uri, line);
        }
        dropExpired();
        while (kept.size() > MAX_ALL) {
            dropOldest(null);
        }
    }

    private void take(URI from, String line) {
        String[] parts = line.split(";", -1);
        int eq = parts[0].indexOf('=');
        if (eq < 0) {
            return;
        }
        String name = parts[0].substring(0, eq).trim();
        String value = parts[0].substring(eq + 1).trim();
        if (name.isEmpty() || name.length() + value.length() > MAX_LENGTH || !sendable(name) || !sendable(value)) {
            return;
        }
        String host = host(from);
        String domain = host;
        String path = null;
        boolean sub = false;
        boolean secure = false;
        boolean rooted = false;
        Long age = null;
        Long until = null;
        for (int i = 1; i < parts.length; i++) {
            int at = parts[i].indexOf('=');
            String key = (at < 0 ? parts[i] : parts[i].substring(0, at)).trim().toLowerCase(Locale.ROOT);
            String text = at < 0 ? "" : parts[i].substring(at + 1).trim();
            switch (key) {
                case "domain" -> {
                    String d = (text.startsWith(".") ? text.substring(1) : text).toLowerCase(Locale.ROOT);
                    domain = d.isEmpty() ? host : d;
                    sub = !d.isEmpty();
                }
                case "path" -> {
                    path = text.startsWith("/") ? text : null;
                    rooted = text.equals("/");
                }
                case "secure" -> secure = true;
                case "max-age" -> age = text.matches("-?[0-9]{1,18}") ? Long.valueOf(text) : age;
                case "expires" -> {
                    Long read = date(text);
                    until = read == null ? until : read;
                }
                default -> {
                    // HttpOnly and SameSite are about scripts and pages: there are none here
                }
            }
        }
        if (sub && (numeric(host) || !domain.contains("."))) {
            if (!domain.equals(host)) {
                return;
            }
            sub = false; // the host itself, spelled as a domain
        }
        if (sub && !domain.equals(host) && !under(host, domain)) {
            return; // a server speaks for itself and its parents, for nobody else
        }
        if (secure && !https(from) && !loopback(host)) {
            return;
        }
        if (name.startsWith("__Secure-") && !secure
                || name.startsWith("__Host-") && (!secure || sub || !rooted)) {
            return; // the name is a promise the attributes do not keep
        }
        long now = clock.getAsLong();
        long expires = age != null ? (age <= 0 ? now : now + Math.min(age, LONGEST / 1000) * 1000)
                : until != null ? Math.min(until, now + LONGEST) : 0;
        Key key = new Key(name, domain, path == null ? defaultPath(from) : path);
        Kept old = kept.get(key);
        if (old != null && old.secure && !https(from) && !loopback(host)) {
            return; // whoever answers in clear does not replace what came encrypted
        }
        if (!https(from) && !loopback(host) && kept.entrySet().stream().anyMatch(e -> e.getValue().secure
                && e.getKey().name().equals(name) && onPath(key.path(), e.getKey().path())
                && (under(key.domain(), e.getKey().domain()) || under(e.getKey().domain(), key.domain())
                        || key.domain().equals(e.getKey().domain())))) {
            return; // nor stands in front of it: the longer path is sent first
        }
        kept.remove(key);
        if ((age != null || until != null) && expires <= now) {
            return; // how a server signs somebody out
        }
        Kept k = new Kept();
        k.value = value;
        k.sub = sub;
        k.secure = secure || https(from);
        k.expires = expires;
        k.order = old == null ? next++ : old.order;
        kept.put(key, k);
        if (kept.keySet().stream().filter(x -> x.domain().equals(key.domain())).count() > MAX_PER_HOST) {
            dropOldest(key.domain());
        }
    }

    /** What is in the jar, by host and then name. */
    public synchronized List<Shown> shown() {
        dropExpired();
        List<Shown> out = new ArrayList<>();
        kept.forEach((k, v) -> out.add(new Shown(k.name(), k.domain(), k.path(), v.expires)));
        out.sort(Collate.byDisplayName(Shown::host).thenComparing(Collate.byDisplayName(Shown::name))
                .thenComparing(Collate.byDisplayName(Shown::path)));
        return out;
    }

    public synchronized void remove(Shown one) {
        kept.remove(new Key(one.name(), one.host(), one.path()));
    }

    public synchronized void clear() {
        kept.clear();
    }

    /** The {@code Cookie} header for these. */
    static String header(List<Map.Entry<String, String>> cookies) {
        StringBuilder b = new StringBuilder();
        cookies.forEach(c -> b.append(b.isEmpty() ? "" : "; ").append(c.getKey()).append('=').append(c.getValue()));
        return b.toString();
    }

    private void dropExpired() {
        long now = clock.getAsLong();
        kept.values().removeIf(k -> k.expires != 0 && k.expires <= now);
    }

    private void dropOldest(String domain) {
        kept.entrySet().stream().filter(e -> domain == null || e.getKey().domain().equals(domain))
                .min(Comparator.comparingLong(e -> e.getValue().order))
                .map(Map.Entry::getKey).ifPresent(kept::remove);
    }

    private static URI uri(String url) {
        try {
            URI uri = URI.create(url.trim());
            return uri.getHost() == null ? null : uri;
        } catch (IllegalArgumentException notAnAddress) {
            return null;
        }
    }

    private static String host(URI uri) {
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        return host.endsWith(".") ? host.substring(0, host.length() - 1) : host;
    }

    private static boolean https(URI uri) {
        return "https".equalsIgnoreCase(uri.getScheme());
    }

    /** By how it is written; nothing is looked up. */
    private static boolean loopback(String host) {
        return host.equals("localhost") || host.endsWith(".localhost")
                || host.matches("\\[(::1|(0{1,4}:){7}0{0,3}1)]") || host.matches("127(\\.[0-9]{1,3}){3}");
    }

    private static boolean numeric(String host) {
        return host.startsWith("[") || host.matches("[0-9.]+");
    }

    private static boolean under(String host, String domain) {
        return host.endsWith("." + domain) && !numeric(host);
    }

    /** RFC 6265, 5.1.4: {@code /shop} covers {@code /shop} and {@code /shop/cart}, not {@code /shopping}. */
    private static boolean onPath(String asked, String path) {
        return asked.equals(path) || asked.startsWith(path)
                && (path.endsWith("/") || asked.charAt(path.length()) == '/');
    }

    private static String defaultPath(URI from) {
        String path = from.getRawPath();
        int last = path == null ? 0 : path.lastIndexOf('/');
        return last <= 0 ? "/" : path.substring(0, last);
    }

    /** Printable ASCII and what servers write besides, but nothing that ends a header line. */
    private static boolean sendable(String text) {
        return text.chars().allMatch(c -> c >= 0x20 && c < 0x7f || c >= 0x80 && c <= 0xff);
    }

    private static final java.util.regex.Pattern CLOCK = java.util.regex.Pattern.compile("(\\d{1,2}):(\\d{1,2}):(\\d{1,2})");
    private static final String MONTHS = "jan feb mar apr may jun jul aug sep oct nov dec";

    /** RFC 6265, 5.1.1: the parts of a date in any order, since servers write it five ways. Null when it is none. */
    static Long date(String text) {
        int day = 0;
        int month = 0;
        int year = -1;
        int[] time = null;
        for (String token : text.toLowerCase(Locale.ROOT).split("[^a-z0-9:]+")) {
            java.util.regex.Matcher clock = CLOCK.matcher(token);
            if (time == null && clock.lookingAt()) {
                time = new int[]{Integer.parseInt(clock.group(1)), Integer.parseInt(clock.group(2)),
                    Integer.parseInt(clock.group(3))};
            } else if (day == 0 && token.matches("[0-9]{1,2}")) {
                day = Integer.parseInt(token);
            } else if (month == 0 && token.length() >= 3 && MONTHS.indexOf(token.substring(0, 3)) % 4 == 0) {
                month = MONTHS.indexOf(token.substring(0, 3)) / 4 + 1;
            } else if (year < 0 && token.matches("[0-9]{2}|[0-9]{4}")) {
                year = Integer.parseInt(token);
                year += token.length() == 4 ? 0 : year < 70 ? 2000 : 1900;
            }
        }
        if (time == null || month == 0 || year < 0) {
            return null;
        }
        try {
            return ZonedDateTime.of(year, month, day, time[0], time[1], time[2], 0, ZoneOffset.UTC)
                    .toInstant().toEpochMilli();
        } catch (java.time.DateTimeException noSuchDay) {
            return null;
        }
    }
}
