package org.nmox.studio.rack.engine;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.openide.util.NbBundle.Messages;

/**
 * The URL law for a model server the user names (KVASIR's fourth provider,
 * {@link KvasirProvider#LOCAL}). Pure: no socket, no DNS, no preference, so
 * it can run on the paint thread on every keystroke and be tested
 * exhaustively.
 *
 * <p><b>What is accepted.</b> {@code https://} to any host. Plain
 * {@code http://} only to this machine, because a key or a selection of
 * source code sent over plain HTTP to another machine is readable by every
 * hop between the two.
 *
 * <p><b>What "this machine" means.</b> Only the LITERAL loopback forms
 * count: the name {@code localhost}, a dotted quad in {@code 127.0.0.0/8},
 * and the IPv6 loopback written {@code [::1]}, in full
 * ({@code [0:0:0:0:0:0:0:1]}) or IPv4-mapped ({@code [::ffff:127.0.0.1]}).
 * A host name that merely RESOLVES to loopback does not count, and nothing
 * here looks one up: a lookup on the paint thread can hang, and a name's
 * answer can change between the check and the send (the resolver decides
 * where {@code dev.example.com} points, not this class). The same goes for
 * the shorthand a resolver would accept ({@code 127.1},
 * {@code 2130706433}, {@code [0::1]}) and for {@code *.localhost}: over
 * plain HTTP each is refused, and the refusal says what to type instead.
 *
 * <p><b>{@code localhost} is not trusted by name.</b> This class accepts
 * the word; the sender ({@code KvasirClient.wireUrl}) never puts it on the
 * wire over plain http and never asks the machine's resolver what it
 * means. It connects to {@code 127.0.0.1} or {@code [::1]} itself,
 * whichever is listening, so a hosts file or a resolver that maps
 * {@code localhost} to another machine changes nothing, and a server that
 * bound only one of the two stacks is found. Over https the name is kept,
 * because the certificate is checked against it: a recipient that is not
 * the one named fails that check. Either way a request to an address on
 * this machine is made directly and is never handed to a proxy.
 *
 * <p><b>What is refused, each with its own sentence.</b> A user name or
 * password in the address (a secret in a URL ends up in preferences and
 * logs; the key field keeps it in the keychain), a query string, a
 * fragment, a scheme other than http or https, a port outside 1 to 65535,
 * and anything {@link URI} cannot read as scheme, host and path.
 *
 * <p><b>The request URL.</b> {@link #chatCompletionsUrl()} never doubles a
 * segment: a bare origin gets {@code /v1/chat/completions} (where Ollama,
 * LM Studio, llama.cpp and vLLM all serve it), an address that already has
 * a path gets {@code /chat/completions} after that path (the path is the
 * user's word for where their API begins, so a gateway's {@code /openai}
 * stays as typed), and an address that already ends in
 * {@code /chat/completions} is used as it stands. Trailing slashes are
 * dropped first.
 */
@Messages({
    "# {0} - an example address",
    "KvasirEndpoint_blank=Type the address of your model server, for example {0}.",
    "# {0} - an example address",
    "KvasirEndpoint_unreadable=That is not an address KVASIR can read. It needs a host name, as in {0}.",
    "# {0} - https://",
    "# {1} - http://",
    "KvasirEndpoint_scheme=The address must start with {0} or {1}.",
    "KvasirEndpoint_userinfo=Take the user name and password out of the address. A key belongs in the key field, which keeps it in the OS keychain.",
    "KvasirEndpoint_query=Take the query string out of the address: everything from the question mark on.",
    "KvasirEndpoint_fragment=Take the fragment out of the address: everything from the # sign on.",
    "KvasirEndpoint_port=The port in the address must be a number from 1 to 65535.",
    "# {0} - http://",
    "# {1} - the literal loopback forms",
    "# {2} - the host that was typed",
    "# {3} - https://",
    "KvasirEndpoint_plainHttp=Plain {0} is accepted only for this machine, written as {1}. {2} is not one of those, so your code and key could cross the network unencrypted. If the server is on this machine, write its address one of those ways; otherwise use {3}."
})
public final class KvasirEndpoint {

    /** Why an address was refused. Each has one sentence ({@link Verdict#sentence()}). */
    public enum Refusal {
        /** Nothing was typed. */
        BLANK,
        /** Not a URL with a host: bad syntax, no host, or a host URI cannot read. */
        UNREADABLE,
        /** A scheme other than http or https, or none. */
        SCHEME,
        /** {@code user:password@} in the address. */
        USERINFO,
        /** A {@code ?query}. */
        QUERY,
        /** A {@code #fragment}. */
        FRAGMENT,
        /** A port that is not 1 to 65535. */
        PORT,
        /** Plain http to a host that is not a literal loopback form. */
        PLAIN_HTTP_ELSEWHERE
    }

    /** The address every refusal that shows an example shows. */
    public static final String EXAMPLE = "http://localhost:11434/v1";
    /** The loopback forms a refusal lists. */
    static final String LOOPBACK_FORMS = "localhost, 127.0.0.1, [::1]";
    private static final String CHAT_COMPLETIONS = "/chat/completions";

    private static final Pattern DOTTED_QUAD =
            Pattern.compile("(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})");
    /** {@code 0:0:0:0:0:0:0:1} with any zero padding. */
    private static final Pattern V6_LOOPBACK_FULL = Pattern.compile("(0{1,4}:){7}0{0,3}1");
    private static final String V4_MAPPED_PREFIX = "::ffff:";

    /**
     * The answer to "may KVASIR post here": an endpoint, or a refusal with
     * the host it was about (the host is empty unless the refusal names
     * one).
     */
    public record Verdict(KvasirEndpoint endpoint, Refusal refusal, String host) {

        /** True when the address was accepted. */
        public boolean ok() {
            return endpoint != null;
        }

        /** The refusal in the reader's language; empty when accepted. */
        public String sentence() {
            if (refusal == null) {
                return "";
            }
            return switch (refusal) {
                case BLANK -> Bundle.KvasirEndpoint_blank(EXAMPLE);
                case UNREADABLE -> Bundle.KvasirEndpoint_unreadable(EXAMPLE);
                case SCHEME -> Bundle.KvasirEndpoint_scheme("https://", "http://");
                case USERINFO -> Bundle.KvasirEndpoint_userinfo();
                case QUERY -> Bundle.KvasirEndpoint_query();
                case FRAGMENT -> Bundle.KvasirEndpoint_fragment();
                case PORT -> Bundle.KvasirEndpoint_port();
                case PLAIN_HTTP_ELSEWHERE ->
                    Bundle.KvasirEndpoint_plainHttp("http://", LOOPBACK_FORMS, host, "https://");
            };
        }
    }

    private final boolean https;
    private final String host;
    private final int port;
    private final String path;
    private final boolean loopback;

    private KvasirEndpoint(boolean https, String host, int port, String path, boolean loopback) {
        this.https = https;
        this.host = host;
        this.port = port;
        this.path = path;
        this.loopback = loopback;
    }

    /** Reads what the user typed. Never throws, never touches the network. */
    public static Verdict parse(String typed) {
        String text = typed == null ? "" : typed.strip();
        if (text.isEmpty()) {
            return refuse(Refusal.BLANK);
        }
        // asked of the text before URI is: "127.0.0.1:11434" is not a URI at
        // all (a scheme cannot start with a digit) and "localhost:11434" is
        // one with the scheme "localhost", and what is wrong with both is
        // the same thing, said the same way
        if (!startsWith(text, "http://") && !startsWith(text, "https://")) {
            return refuse(Refusal.SCHEME);
        }
        URI uri;
        try {
            uri = new URI(text);
        } catch (URISyntaxException unreadable) {
            return refuse(Refusal.UNREADABLE);
        }
        String authority = uri.getRawAuthority();
        if (authority == null || authority.isEmpty()) {
            return refuse(Refusal.UNREADABLE);
        }
        // asked of the RAW authority: URI reports no user info at all for an
        // authority it could not read as a server, and a secret must be
        // refused there too
        if (authority.indexOf('@') >= 0) {
            return refuse(Refusal.USERINFO);
        }
        String rawHost = uri.getHost();
        if (rawHost == null || rawHost.isEmpty()) {
            return refuse(portIsTheFault(authority) ? Refusal.PORT : Refusal.UNREADABLE);
        }
        if (uri.getRawQuery() != null) {
            return refuse(Refusal.QUERY);
        }
        if (uri.getRawFragment() != null) {
            return refuse(Refusal.FRAGMENT);
        }
        int typedPort = uri.getPort();
        if (typedPort == 0 || typedPort > 65535) {
            return refuse(Refusal.PORT);
        }
        boolean https = startsWith(text, "https://");
        String host = rawHost.toLowerCase(Locale.ROOT);
        boolean loopback = isLoopbackLiteral(host);
        if (!https && !loopback) {
            return new Verdict(null, Refusal.PLAIN_HTTP_ELSEWHERE, host);
        }
        int port = typedPort > 0 ? typedPort : https ? 443 : 80;
        String path = uri.getRawPath() == null ? "" : uri.getRawPath();
        while (path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        return new Verdict(new KvasirEndpoint(https, host, port, path, loopback), null, "");
    }

    private static boolean startsWith(String text, String prefix) {
        return text.regionMatches(true, 0, prefix, 0, prefix.length());
    }

    private static Verdict refuse(Refusal why) {
        return new Verdict(null, why, "");
    }

    /**
     * URI gives up on the whole authority when the port is not a small
     * number ({@code host:abc}, {@code host:99999999999}) and reports no
     * host at all. Where what follows the last colon is not one to five
     * digits, the port is what was wrong, and the refusal should say so.
     */
    private static boolean portIsTheFault(String authority) {
        int colon = authority.lastIndexOf(':');
        if (colon <= 0 || colon < authority.lastIndexOf(']')) {
            return false;
        }
        return !authority.substring(colon + 1).matches("\\d{0,5}");
    }

    /**
     * True only for the literal loopback forms the class comment lists.
     * {@code host} is lower-case, an IPv6 literal in its brackets, as
     * {@link URI#getHost()} gives it.
     */
    static boolean isLoopbackLiteral(String host) {
        if (host == null) {
            return false;
        }
        if (host.equals("localhost")) {
            return true;
        }
        if (host.startsWith("[") && host.endsWith("]")) {
            String v6 = host.substring(1, host.length() - 1);
            if (v6.equals("::1") || V6_LOOPBACK_FULL.matcher(v6).matches()) {
                return true;
            }
            return v6.startsWith(V4_MAPPED_PREFIX)
                    && isLoopbackQuad(v6.substring(V4_MAPPED_PREFIX.length()));
        }
        return isLoopbackQuad(host);
    }

    /** Four decimal octets, each 0 to 255, the first 127. */
    private static boolean isLoopbackQuad(String host) {
        Matcher m = DOTTED_QUAD.matcher(host);
        if (!m.matches()) {
            return false;
        }
        for (int i = 1; i <= 4; i++) {
            if (Integer.parseInt(m.group(i)) > 255) {
                return false;
            }
        }
        return Integer.parseInt(m.group(1)) == 127;
    }

    /** True for https. */
    public boolean https() {
        return https;
    }

    /** The host, lower-case; an IPv6 literal keeps its brackets. */
    public String host() {
        return host;
    }

    /** The port the request goes to: the typed one, else 443 or 80. */
    public int port() {
        return port;
    }

    /** True when the host is a literal loopback form: the address is on this machine. */
    public boolean onThisMachine() {
        return loopback;
    }

    /**
     * {@code host:port}, always with the port. It is what an error
     * sentence and the consent prompt name: two servers on one host are
     * two recipients. What a consent and a stored key are BOUND to is
     * {@link #scope()}, which adds the scheme.
     */
    public String authority() {
        return host + ":" + port;
    }

    /**
     * Who is asked, as a consent and a stored key are bound to it: the
     * scheme, the host and the port, always all three
     * ({@code https://localhost:8443}). The scheme is part of who is
     * asked: until 3.15's fourth review the scope was {@link #authority()},
     * and a key saved for {@code https://localhost:8443} was sent in the
     * clear to {@code http://localhost:8443} (measured on real sockets,
     * 2026-12-23; plain http is allowed on this machine only, so only
     * there). Error sentences still name {@code host:port}.
     */
    public String scope() {
        return (https ? "https://" : "http://") + authority();
    }

    /** The address as stored: scheme, host, the port unless it is the scheme's own, the path without a trailing slash. */
    public String normalised() {
        return origin() + path;
    }

    /** The one URL a request is posted to. See the class comment for the three cases. */
    public String chatCompletionsUrl() {
        if (path.isEmpty()) {
            return origin() + "/v1" + CHAT_COMPLETIONS;
        }
        return path.endsWith(CHAT_COMPLETIONS) ? origin() + path : origin() + path + CHAT_COMPLETIONS;
    }

    private String origin() {
        boolean ownPort = port == (https ? 443 : 80);
        return (https ? "https://" : "http://") + host + (ownPort ? "" : ":" + port);
    }

    @Override
    public String toString() {
        return normalised();
    }
}
