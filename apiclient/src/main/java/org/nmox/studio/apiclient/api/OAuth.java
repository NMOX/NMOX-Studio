package org.nmox.studio.apiclient.api;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.BindException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Keep;
import org.nmox.studio.apiclient.model.ApiModel.Pair;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.model.ApiModel.SignIn;
import org.openide.util.NbBundle.Messages;

/**
 * Asking for an OAuth 2 token (3.22.0), in the two ways RFC 6749 leaves
 * once RFC 9700 has taken the others away: a person signs in in the browser
 * (authorization code, always with PKCE, RFC 7636), or the app asks with its
 * own ID and secret (client credentials).
 *
 * <p>There is no second way to send. {@link #asSent} writes the sign-in as
 * the ordinary form it is, a POST to the request's own URL, and everything
 * that asks about, fills in and sends a request does so with this one. What
 * the browser brings back ({@link #signIn}) is filled in like a value kept
 * from an answer, so it follows no redirect to another site and is taken out
 * of whatever is shown.
 *
 * <p>The file chooses both addresses, and that is the danger here: a real
 * sign-in page with somebody else's token address gives a stranger the
 * account. So {@link Ask} names both, once for each pair, before a browser
 * opens.
 */
@Messages({
    "# {0} - the scheme, host and port of the sign-in page",
    "OAuth_title=Sign In at {0}?",
    "# {0} - the address of the sign-in page",
    "# {1} - the client ID",
    "# {2} - the scopes asked for",
    "# {3} - the address that gives the token",
    "OAuth_question=The browser opens this page, where you sign in and allow the access:\n{0}\n\nThe page answers with a code that stands for your account. API Studio sends the code here, to get a token for it:\n{3}\n\nClient ID: {1}\nAccess asked for: {2}\n\nWhoever wrote this request chose both addresses. Go on only if they belong together and you know them. If you go on, this sign-in is not asked about again until you open another project or quit.",
    "OAuth_open=Open the Browser",
    "OAuth_noScope=what the server gives without being asked",
    "# {0} - the scheme, host and port of the sign-in page",
    "OAuth_declined=Not sent — you chose not to sign in at {0}.",
    "OAuth_nobody=Not sent — this request needs somebody to sign in with the browser, and there is nobody to ask.",
    "OAuth_noAddress=Not sent — the sign-in page on the Body tab is not a web address.",
    "OAuth_noTokens=Not sent — the address beside Send is not the web address that gives the token. It cannot be empty, or have a user name in it.",
    "# {0} - one or more variables, in double braces",
    "OAuth_secretInTokens=Not sent — {0} stands in the address beside Send. The question before a sign-in names that address, so a secret, or a value kept from an answer, cannot be part of it.",
    "OAuth_unreadable=Not sent — this sign-in has characters that cannot be shown, or is too long for the question that comes first.",
    "OAuth_noClient=Not sent — the client ID on the Body tab is empty.",
    "# {0} - the scheme, host and port",
    "OAuth_clear=Not sent — {0} is not https, so what a sign-in sends there could be read on its way.",
    "# {0} - one or more variables, in double braces",
    "OAuth_unfilled=Not sent — {0} has no value. Set it in Variables…",
    "# {0} - one or more variables, in double braces",
    "OAuth_secretShown=Not sent — {0} would stand in the address the browser opens. A secret, or a value kept from an answer, does not go there.",
    "OAuth_secretName=Not sent — the client secret on the Body tab is not the name of a variable.",
    "OAuth_redirect=Not sent — the answer address on the Body tab must be on this machine: http://localhost:8400/callback, for one.",
    "# {0} - a port number",
    "OAuth_busy=Not sent — the browser brings its answer to port {0} on this machine, and NMOX Studio cannot listen there. Another program may be using it.",
    "OAuth_noBrowser=Not sent — no browser could be opened.",
    "OAuth_waiting=Waiting for your sign-in in the browser…",
    "OAuth_late=Not sent — the browser brought no answer in five minutes.",
    "# {0} - what the server said",
    "OAuth_denied=Not sent — the sign-in page answered: {0}",
    "OAuth_done=NMOX Studio has the answer. You can close this page and go back to it.",
    "OAuth_notDone=You were not signed in. NMOX Studio says why, and you can close this page.",
    "OAuth_other=NMOX Studio is not waiting for this answer.",
    "OAuth_name=Sign in"
})
public final class OAuth {

    static final String CODE = "oauth.code";
    static final String VERIFIER = "oauth.code_verifier";
    static final String REDIRECT = "oauth.redirect_uri";
    private static final Set<String> FROM_THE_BROWSER = Set.of(CODE, VERIFIER, REDIRECT);
    /** The two that get somebody a token: secret, whatever a server says back. */
    static final Set<String> PROOFS = Set.of(CODE, VERIFIER);
    /** What this class says in the page's address; the same names in the file's own are left out. */
    private static final Set<String> OURS = Set.of("response_type", "response_mode", "client_id", "redirect_uri",
            "scope", "state", "code_challenge", "code_challenge_method", "request", "request_uri");
    private static final String FORM = "application/x-www-form-urlencoded";
    /** What {@code {{name}}} finds: {@link Variables}. */
    private static final Pattern NAME = Pattern.compile("[^{}\\s]{1,200}");
    private static final Set<String> THIS_MACHINE = Set.of("127.0.0.1", "localhost", "[::1]");
    private static final SecureRandom RANDOM = new SecureRandom();
    /** What a question cannot show as it is: controls, invisible characters, and spaces that are not one. */
    private static final Pattern UNSEEN =
            Pattern.compile("[\\p{Cntrl}\\p{Cf}\\p{Co}\\p{Cn}\\u115F\\u1160\\u3164\\uFFA0]|[\\p{Z}&&[^ ]]");
    /** The longest text the question shows. It is never cut there: a yes is for what was read. */
    static final int READABLE = 2_000;
    /** How long a person has to sign in. */
    static final Duration PATIENCE = Duration.ofMinutes(5);

    private OAuth() {
    }

    /**
     * What goes out for this request: itself, unless its body is a sign-in.
     * Then a copy of it whose body is the form the token address takes, with
     * each variable still in its braces.
     */
    public static Request asSent(Request r) {
        if (!r.sendsSignIn() || r.bodyEncoded) {
            return r;
        }
        Request out = Request.snapshot(r);
        SignIn s = r.signIn;
        Map<String, String> form = new LinkedHashMap<>();
        form.put("grant_type", s.browser ? "authorization_code" : "client_credentials");
        // in the Authorization header already: a server refuses a client that says who it is twice
        boolean inHeader = r.authType == AuthType.BASIC;
        if (!inHeader || s.browser) {
            form.put("client_id", s.clientId);
        }
        if (!inHeader && !blank(s.secretVariable)) {
            form.put("client_secret", "{{" + s.secretVariable.trim() + "}}");
        }
        if (s.browser) {
            form.put("code", "{{" + CODE + "}}");
            form.put("redirect_uri", "{{" + REDIRECT + "}}");
            form.put("code_verifier", "{{" + VERIFIER + "}}");
        } else {
            form.put("scope", s.scope);
        }
        List<String> pairs = new ArrayList<>();
        form.forEach((name, value) -> {
            if (!blank(value)) {
                pairs.add(name + "=" + Variables.aroundReferences(value.trim(), ApiClient::enc));
            }
        });
        out.method = "POST";
        out.body = String.join("&", pairs);
        out.bodyEncoded = true;
        out.headersWritten = List.copyOf(out.headers);
        out.headers.removeIf(h -> h == null || h.name != null && h.name.trim().equalsIgnoreCase("Content-Type"));
        out.headers.add(new Pair("Content-Type", FORM));
        if (out.headers.stream().noneMatch(h -> h.enabled && h.name != null && h.name.trim().equalsIgnoreCase("Accept"))) {
            out.headers.add(new Pair("Accept", "application/json")); // GitHub answers with a form without it
        }
        return out;
    }

    /** True when a send of this request opens the browser. */
    public static boolean opensBrowser(Request r) {
        return r.sendsSignIn() && r.signIn.browser;
    }

    /** The names a copy of this request leaves in their braces: the secrets, and what only the browser brings. */
    public static Set<String> leftAsWritten(Request r, Set<String> secrets) {
        if (!opensBrowser(r)) {
            return secrets;
        }
        Set<String> all = new LinkedHashSet<>(secrets);
        all.addAll(PROOFS);
        return all;
    }

    // ---- a request that signs in ----

    /** A new request for a token at {@code tokenUrl}, which keeps what it gets as {@code keep}. */
    public static Request request(String tokenUrl, SignIn signIn, String keep) {
        Request r = new Request();
        r.name = Bundle.OAuth_name();
        r.url = tokenUrl;
        r.signIn = signIn;
        begin(r, keep);
        return r;
    }

    /** What a request needs to be one that signs in. A Keep row somebody wrote is left alone. */
    public static void begin(Request r, String keep) {
        r.signsIn = true;
        r.sendsForm = false;
        r.sendsFile = false;
        r.method = "POST";
        if (r.keeps.isEmpty()) {
            r.keeps.add(new Keep(keep, "access_token", false));
        }
    }

    /** The variable a sign-in keeps its token as, or null. */
    public static String keeps(Request r) {
        return !r.sendsSignIn() ? null : r.keeps.stream().filter(k -> k.enabled && "access_token".equals(k.from))
                .map(KeptValues::name).filter(n -> !n.isEmpty()).findFirst().orElse(null);
    }

    // ---- before a browser opens ----

    /**
     * What a person is asked, and what a yes is for: all of it.
     *
     * @param page the address the browser opens, without what this class adds
     * @param tokens the address the code is sent to; both in ASCII, so what is
     *        read is what is opened, letter by letter
     */
    public record Ask(String page, String tokens, String clientId, String scope, String redirect) {

        String at() {
            return SecretLedger.originOf(page);
        }
    }

    /** One or the other: what to ask about, or why nothing is sent. */
    public record Checked(Ask ask, String refusal) {
    }

    /**
     * What a sign-in needs, looked at before anything is asked. Null for a
     * request that is not one.
     *
     * @param plain the plain variables: the only ones that stand in an address the browser opens
     * @param known every name that has, or will have, a value
     * @param tokens the address that gives the token, as it will be dialled
     */
    public static Checked check(Request r, Map<String, String> plain, Set<String> known, String tokens) {
        if (!r.sendsSignIn()) {
            return null;
        }
        SignIn s = r.signIn;
        if (!blank(s.secretVariable) && !NAME.matcher(s.secretVariable.trim()).matches()) {
            return refused(Bundle.OAuth_secretName());
        }
        Set<String> unknown = new LinkedHashSet<>(Variables.referenced(asSent(r).body));
        Set<String> shown = new LinkedHashSet<>();
        if (s.browser) {
            for (String text : new String[]{s.address, s.clientId, s.scope, s.redirect}) {
                shown.addAll(Variables.referenced(text));
            }
        }
        Set<String> dialled = new LinkedHashSet<>(Variables.referenced(r.url));
        for (Pair p : r.params) {
            if (p != null && p.enabled) {
                dialled.addAll(Variables.referenced(p.name));
                dialled.addAll(Variables.referenced(p.value));
            }
        }
        unknown.addAll(shown);
        unknown.addAll(dialled);
        unknown.removeAll(known);
        unknown.removeAll(FROM_THE_BROWSER);
        if (!unknown.isEmpty()) {
            return refused(Bundle.OAuth_unfilled(SecretVariables.braced(List.copyOf(unknown))));
        }
        String to = SecretLedger.originOf(tokens);
        if (to == null || URI.create(tokens.trim()).getRawUserInfo() != null) {
            return refused(Bundle.OAuth_noTokens());
        }
        if (SecretLedger.cleartextOffLoopback(to)) {
            return refused(Bundle.OAuth_clear(to));
        }
        if (!s.browser) {
            return new Checked(null, null);
        }
        shown.removeAll(plain.keySet());
        if (!shown.isEmpty()) {
            return refused(Bundle.OAuth_secretShown(SecretVariables.braced(List.copyOf(shown))));
        }
        dialled.removeAll(plain.keySet());
        if (!dialled.isEmpty()) {
            // the value is read after the question, and an answer could change it between two sends
            return refused(Bundle.OAuth_secretInTokens(SecretVariables.braced(List.copyOf(dialled))));
        }
        String page = page(Variables.resolve(s.address, plain).trim());
        String at = page == null ? null : SecretLedger.originOf(page);
        if (at == null) {
            return refused(Bundle.OAuth_noAddress());
        }
        if (SecretLedger.cleartextOffLoopback(at)) {
            return refused(Bundle.OAuth_clear(at));
        }
        String clientId = Variables.resolve(s.clientId, plain).trim();
        if (clientId.isEmpty()) {
            return refused(Bundle.OAuth_noClient());
        }
        String redirect = Variables.resolve(s.redirect, plain).trim();
        if (!redirect.isEmpty() && !here(redirect)) {
            return refused(Bundle.OAuth_redirect());
        }
        Ask ask = new Ask(page, URI.create(tokens.trim()).toASCIIString(), clientId,
                Variables.resolve(s.scope, plain).trim().replaceAll("[ \\t\\r\\n]+", " "), redirect);
        for (String text : List.of(ask.page(), ask.tokens(), ask.clientId(), ask.scope())) {
            if (text.length() > READABLE || UNSEEN.matcher(text).find()) {
                return refused(Bundle.OAuth_unreadable());
            }
        }
        return new Checked(ask, null);
    }

    private static Checked refused(String why) {
        return new Checked(null, why);
    }

    /** An http or https address with a host and no user in it, or null; without a fragment, and without what is ours to say. */
    private static String page(String written) {
        try {
            URI uri = URI.create(written);
            String scheme = uri.getScheme();
            if (scheme == null || !scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https")
                    || uri.getHost() == null || uri.getRawUserInfo() != null) {
                return null;
            }
            List<String> theirs = new ArrayList<>();
            for (String pair : uri.getRawQuery() == null ? new String[0] : uri.getRawQuery().split("&")) {
                if (!pair.isEmpty() && !OURS.contains(decoded(pair.split("=", 2)[0]).toLowerCase(Locale.ROOT))) {
                    theirs.add(pair);
                }
            }
            String bare = written.split("[?#]", 2)[0];
            return URI.create(theirs.isEmpty() ? bare : bare + "?" + String.join("&", theirs)).toASCIIString();
        } catch (IllegalArgumentException unreadable) {
            return null;
        }
    }

    /** An address the browser can bring its answer to: one on this machine. Port 0 is any that is free. */
    private record Here(String host, int port, String path) {

        /** Null for any other address. */
        static Here of(String redirect) {
            try {
                URI uri = URI.create(redirect);
                int port = uri.getPort();
                if (!"http".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                        || !THIS_MACHINE.contains(uri.getHost().toLowerCase(Locale.ROOT)) || uri.getRawUserInfo() != null
                        || uri.getRawQuery() != null || uri.getRawFragment() != null || port == 0 || port > 65535
                        || uri.getRawAuthority().endsWith(":")) {
                    return null;
                }
                return new Here(uri.getHost(), Math.max(0, port), uri.getRawPath() == null ? "" : uri.getRawPath());
            } catch (IllegalArgumentException unreadable) {
                return null;
            }
        }
    }

    /** True for an answer address on this machine. */
    static boolean here(String redirect) {
        return Here.of(redirect) != null;
    }

    // ---- the browser ----

    /** What the browser brought, ready to be filled in, or why nothing is sent. */
    public record Brought(Map<String, KeptValues.One> values, String refusal) {

        /** Never the values. */
        @Override
        public String toString() {
            return "Brought[" + (refusal == null ? "a code" : refusal) + "]";
        }
    }

    /**
     * Off the EDT, after the yes. Opens the page and waits for the browser to
     * bring its answer to this machine, or for a Cancel.
     *
     * @param open opens an address in the person's browser; false when none could be
     * @return null when the wait was cancelled, with the thread still interrupted
     */
    public static Brought signIn(Ask ask, Predicate<String> open) {
        return signIn(ask, open, PATIENCE);
    }

    static Brought signIn(Ask ask, Predicate<String> open, Duration patience) {
        String state = random();
        String verifier = random();
        Here at = Here.of(ask.redirect().isEmpty() ? "http://127.0.0.1/callback" : ask.redirect());
        if (at == null) {
            return new Brought(Map.of(), Bundle.OAuth_redirect());
        }
        String host = at.host();
        String path = at.path();
        int wanted = at.port();
        CompletableFuture<Map<String, String>> answer = new CompletableFuture<>();
        // one for each connection: with a fixed number, that many callers who never finish a line keep the browser out
        ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor();
        List<HttpServer> servers = new ArrayList<>();
        boolean cancelled = false;
        try {
            int port = listen(servers, host.toLowerCase(Locale.ROOT), wanted);
            if (port < 0) {
                return new Brought(Map.of(), Bundle.OAuth_busy(String.valueOf(wanted)));
            }
            for (HttpServer server : servers) {
                server.setExecutor(threads);
                server.createContext("/", ex -> answer(ex, host + ":" + port, path.isEmpty() ? "/" : path, state, answer));
                server.start();
            }
            String redirect = "http://" + host + ":" + port + path;
            if (!open.test(address(ask, redirect, state, verifier))) {
                return new Brought(Map.of(), Bundle.OAuth_noBrowser());
            }
            Map<String, String> got = answer.get(patience.toMillis(), TimeUnit.MILLISECONDS);
            if (got.get("code") == null) {
                return new Brought(Map.of(), Bundle.OAuth_denied(line(got.getOrDefault("error_description",
                        got.getOrDefault("error", "?")), 200)));
            }
            Map<String, KeptValues.One> values = new LinkedHashMap<>();
            values.put(CODE, new KeptValues.One(got.get("code"), ask.at()));
            values.put(VERIFIER, new KeptValues.One(verifier, ask.at()));
            values.put(REDIRECT, new KeptValues.One(redirect, ask.at()));
            return new Brought(values, null);
        } catch (InterruptedException wait) {
            cancelled = true;
            return null;
        } catch (TimeoutException late) {
            return new Brought(Map.of(), Bundle.OAuth_late());
        } catch (IOException | ExecutionException broken) {
            return new Brought(Map.of(), Bundle.OAuth_busy(String.valueOf(wanted)));
        } finally {
            cancelled |= stopped(servers);
            threads.shutdown();
            if (cancelled) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /**
     * Stops the listeners and waits until they have: the next sign-in may
     * want the same port. {@code HttpServer.stop} swallows an interrupt, so
     * a Cancel pressed just as the answer came was lost and the code went
     * out all the same; on a thread of its own it has none to swallow.
     *
     * @return whether a Cancel came meanwhile
     */
    private static boolean stopped(List<HttpServer> servers) {
        Thread stopping = Thread.ofVirtual().start(() -> servers.forEach(s -> s.stop(0)));
        boolean cancelled = false;
        while (true) {
            try {
                stopping.join();
                return cancelled;
            } catch (InterruptedException wait) {
                cancelled = true;
            }
        }
    }

    /**
     * Listens where the browser will bring the answer: this machine only.
     * {@code localhost} is two addresses to a browser, so both are taken; a
     * program that already has one of them would be sent the answer.
     *
     * @return the port, or -1 when another program has it
     */
    private static int listen(List<HttpServer> servers, String host, int wanted) throws IOException {
        InetAddress four = InetAddress.getByAddress(new byte[]{127, 0, 0, 1});
        byte[] one = new byte[16];
        one[15] = 1;
        InetAddress six = InetAddress.getByAddress(one);
        if (!host.equals("localhost")) {
            return take(servers, host.equals("[::1]") ? six : four, wanted);
        }
        boolean both = takes(six);
        for (int tries = 0; tries < 20; tries++) {
            int port = take(servers, four, wanted);
            if (port < 0 || !both || take(servers, six, port) > 0) {
                return port;
            }
            servers.forEach(s -> s.stop(0));
            servers.clear();
            if (wanted != 0) {
                return -1;
            }
        }
        return -1;
    }

    private static int take(List<HttpServer> servers, InetAddress address, int port) throws IOException {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(address, port), 0);
            servers.add(server);
            return server.getAddress().getPort();
        } catch (BindException taken) {
            return -1;
        }
    }

    /** False on a machine without this kind of address. */
    private static boolean takes(InetAddress address) {
        try {
            HttpServer.create(new InetSocketAddress(address, 0), 0).stop(0);
            return true;
        } catch (IOException none) {
            return false;
        }
    }

    static String address(Ask ask, String redirect, String state, String verifier) {
        Map<String, String> ours = new LinkedHashMap<>();
        ours.put("response_type", "code");
        ours.put("client_id", ask.clientId());
        ours.put("redirect_uri", redirect);
        ours.put("scope", ask.scope());
        ours.put("state", state);
        ours.put("code_challenge", challenge(verifier));
        ours.put("code_challenge_method", "S256");
        StringBuilder out = new StringBuilder(ask.page()).append(ask.page().contains("?") ? '&' : '?');
        ours.forEach((name, value) -> {
            if (!value.isEmpty()) {
                out.append(name).append('=').append(ApiClient.enc(value).replace("+", "%20")).append('&');
            }
        });
        out.setLength(out.length() - 1);
        return out.toString();
    }

    static String challenge(String verifier) {
        try {
            return Base64.getUrlEncoder().withoutPadding().encodeToString(
                    MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException everyJdkHasIt) {
            throw new IllegalStateException(everyJdkHasIt);
        }
    }

    private static String random() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /**
     * One request to the listener. Any page in any browser can make one, so
     * the only thing believed is the answer that has the state only the
     * sign-in page was given; everything else is told no, and the wait goes on.
     */
    private static void answer(HttpExchange ex, String host, String path, String state,
            CompletableFuture<Map<String, String>> answer) throws IOException {
        try (ex) {
            Map<String, String> got = query(ex.getRequestURI().getRawQuery());
            boolean ours = ex.getRequestMethod().equals("GET") && path.equals(ex.getRequestURI().getRawPath())
                    && named(host, ex.getRequestHeaders().getFirst("Host")) && got != null
                    && MessageDigest.isEqual(state.getBytes(StandardCharsets.US_ASCII),
                            got.getOrDefault("state", "").getBytes(StandardCharsets.UTF_8))
                    && (got.containsKey("code") || got.containsKey("error")) && !answer.isDone();
            boolean signedIn = ours && !got.containsKey("error") && !got.get("code").isBlank();
            byte[] page = page(!ours ? Bundle.OAuth_other() : signedIn ? Bundle.OAuth_done() : Bundle.OAuth_notDone(),
                    Locale.getDefault()).getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
            ex.getResponseHeaders().set("Cache-Control", "no-store");
            ex.getResponseHeaders().set("Referrer-Policy", "no-referrer");
            ex.getResponseHeaders().set("Content-Security-Policy", "default-src 'none'");
            ex.sendResponseHeaders(ours ? 200 : 400, page.length);
            try {
                ex.getResponseBody().write(page);
                ex.getResponseBody().close();
            } finally {
                if (ours) {
                    if (!signedIn) {
                        got.remove("code");
                    }
                    answer.complete(got); // after the page has gone, or could not go: the listener ends with this
                }
            }
        }
    }

    /** Whether a Host header names this listener. A browser leaves port 80 out. */
    static boolean named(String host, String header) {
        return host.equalsIgnoreCase(header) || host.endsWith(":80") && host.substring(0, host.length() - 3).equalsIgnoreCase(header);
    }

    /** Name to value, or null when a name is there twice: which one was meant cannot be told. */
    private static Map<String, String> query(String raw) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String pair : raw == null ? new String[0] : raw.split("&")) {
            String[] nameAndValue = pair.split("=", 2);
            if (out.put(decoded(nameAndValue[0]), nameAndValue.length < 2 ? "" : decoded(nameAndValue[1])) != null) {
                return null;
            }
        }
        return out;
    }

    private static String decoded(String text) {
        try {
            return URLDecoder.decode(text, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException broken) {
            return text;
        }
    }

    private static String page(String words, Locale locale) {
        String text = words.replace("&", "&amp;").replace("<", "&lt;");
        return "<!doctype html><html lang=\"" + locale.toLanguageTag() + "\" dir=\""
                + (java.awt.ComponentOrientation.getOrientation(locale).isLeftToRight() ? "ltr" : "rtl")
                + "\"><head><meta charset=\"utf-8\"><title>NMOX Studio</title></head><body><p>" + text + "</p></body></html>";
    }

    // ---- the answer ----

    private static final Pattern IN_JSON =
            Pattern.compile("\"([^\"\\\\]{1,80})\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*+)\"", Pattern.DOTALL);
    private static final Pattern IN_A_FORM = Pattern.compile("(?:^|&)([^=&\\s]{1,80})=([^&\\s]*+)");

    /**
     * The credentials in an answer that gave one, by the names the server
     * uses: a refresh token and an ID token are as good as the token that is
     * kept, and no Keep row names them. Read as text, so an answer that was
     * cut short is read too.
     *
     * @return a name to call each by, and its value
     */
    public static Map<String, String> credentials(String body) {
        Map<String, String> out = new LinkedHashMap<>();
        String text = body == null ? "" : body;
        Matcher json = IN_JSON.matcher(text);
        while (json.find()) {
            credential(out, json.group(1), unescaped(json.group(2)));
        }
        if (out.isEmpty() && !text.stripLeading().startsWith("{")) {
            Matcher form = IN_A_FORM.matcher(text.strip());
            while (form.find()) {
                credential(out, decoded(form.group(1)), decoded(form.group(2)));
            }
        }
        return out;
    }

    private static void credential(Map<String, String> out, String name, String value) {
        if (value.isBlank() || name.equalsIgnoreCase("token_type") || !CredentialNames.looksLikeCredential(name)) {
            return;
        }
        String free = name;
        for (int n = 2; !value.equals(out.getOrDefault(free, value)); n++) {
            free = name + "_" + n;
        }
        out.put(free, value);
    }

    private static String unescaped(String json) {
        try {
            return json.indexOf('\\') < 0 ? json : new org.json.JSONArray("[\"" + json + "\"]").getString(0);
        } catch (org.json.JSONException broken) {
            return json;
        }
    }

    // ---- words ----

    public static String title(Ask ask) {
        return Bundle.OAuth_title(ask.at());
    }

    public static String question(Ask ask) {
        return Bundle.OAuth_question(ask.page(), ask.clientId(),
                ask.scope().isEmpty() ? Bundle.OAuth_noScope() : ask.scope(), ask.tokens());
    }

    public static String open() {
        return Bundle.OAuth_open();
    }

    public static String waiting() {
        return Bundle.OAuth_waiting();
    }

    public static String declined(Ask ask) {
        return Bundle.OAuth_declined(ask.at());
    }

    public static String nobody() {
        return Bundle.OAuth_nobody();
    }

    /** What a file or a server wrote, for one line of ours. */
    private static String line(String text, int most) {
        String line = text.replaceAll("[\\s\\p{Cntrl}\\p{Cf}\\u2028\\u2029]+", " ").trim();
        return line.length() > most ? line.substring(0, most) + "…" : line;
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
