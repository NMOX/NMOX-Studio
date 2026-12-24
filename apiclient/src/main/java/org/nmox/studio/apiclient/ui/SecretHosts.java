package org.nmox.studio.apiclient.ui;

import java.io.File;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.nmox.studio.apiclient.api.ApiClient;
import org.nmox.studio.apiclient.api.SecretLedger;
import org.nmox.studio.apiclient.api.SecretLedger.Place;
import org.nmox.studio.apiclient.api.SecretVariables;
import org.nmox.studio.apiclient.api.Variables;
import org.nmox.studio.apiclient.model.ApiModel.Request;

/**
 * One send's question: may these secrets go to this site, in this way?
 *
 * <p>A secret goes wherever the request's URL points, and the request is
 * in a file meant to be shared. A review measured it: an imported
 * {@code .http} request that named an existing {@code {{api_key}}} sent it
 * to the import's own host, with nothing in the report and nothing asked. A
 * teammate's commit that changes a request's host does the same. A second
 * review measured the same of the Auth tab's own token, which is kept in
 * the keychain per request: a file that reused a request's id, or changed
 * its host, was sent the token with no question at all.
 *
 * <p>So each secret variable, and each request's Auth-tab credential,
 * remembers on this machine only ({@link SecretLedger}) the ORIGINS it has
 * been sent to ({@code scheme://host:port}), and the first send to any
 * other stops and asks. Only a yes is remembered.
 *
 * <p><b>Where in the request a secret is put is part of what was agreed.</b>
 * A third review moved an approved {@code {{api_key}}} from a header into
 * the BODY of a POST to the same origin, an endpoint that passes its body
 * on, and nothing was asked. A yes is for a secret, an origin and a
 * {@link Place}: as a credential (a header's value, the Auth tab), in the
 * URL (path or query), in the body. A secret in a place it has not been in
 * at that origin asks again, and the question says which place in plain
 * words. A header's NAME built from a secret is refused outright: no yes
 * makes a header name a place to keep one.
 *
 * <p><b>One question per site for saved tokens, not one per request.</b>
 * The same review counted three questions for three requests to one API.
 * The rule ({@link #ask}): a token that has been nowhere goes unasked to an
 * origin this workspace's saved tokens were approved for; one that has been
 * nowhere and is going somewhere new asks once, and that yes is the
 * workspace's; one that HAS been somewhere asks before it goes anywhere
 * else, whatever the workspace approved for the others, because a commit
 * that re-aims one request's token is exactly what this exists to catch. A
 * token an older release kept under the bare request id is nobody's
 * provably, so those have an approval list, and a question, of their own.
 * And nothing saved anywhere is not asked about at all: the window refuses
 * first, with "no token is saved" ({@link Saved#NONE} never reaches here
 * for a request that needs a token).
 *
 * <p><b>Where a request goes cannot itself be secret.</b> The origin is on
 * the question, on the strip and in the ledger file, so a secret variable
 * in the scheme, host or port of a URL is refused before anything is read
 * ({@link #secretsInAddress}); the first cut asked "with the real host"
 * after the read and so printed the secret. What is asked about is worked
 * out from the URL with every secret standing as a placeholder, before the
 * keychain is opened, and the URL as it will really be dialled must come
 * to the same origin afterwards or the send is refused.
 *
 * <p><b>Nothing is read before a refusal that needs no value.</b> A secret
 * with no value on this machine, a secret in the address, a URL with no
 * host: each is said first, and the keychain is not opened.
 *
 * <p>Send worker only (the ledger is a file): never the EDT.
 */
final class SecretHosts {

    /**
     * One secret variable in a question.
     *
     * @param been the OTHER origins it has been sent to (none: nowhere else)
     * @param before the places it has been sent in at THIS origin (none: it
     *        has not been here)
     * @param now the places this request would put it in that it has not
     *        been in here: what a yes approves
     */
    record Line(List<String> been, Set<Place> before, Set<Place> now) {
    }

    /**
     * What is asked.
     *
     * @param host the origin the request would go to, {@code scheme://host:port}
     * @param secrets each secret variable that has not been there in the
     *        place this request puts it
     * @param token the request's Auth-tab credential when that is asked
     *        about too, else null
     * @param cleartext the origin is plain http to another machine
     * @param elsewhere something asked about has been sent somewhere else
     *        before AND the file's request ids are none of those this
     *        machine knew in this folder: another project may have taken
     *        the folder over
     */
    record Ask(String host, Map<String, Line> secrets, Token token, boolean cleartext, boolean elsewhere) {
    }

    /**
     * A request's Auth-tab credential in a question.
     *
     * @param been the origins it has been sent to from this workspace
     * @param older it is the one an older release kept under the bare
     *        request id: known to exist ({@code ApiSecrets.holdsOlderToken}),
     *        not read until the answer is yes
     * @param workspace a yes will also be remembered for the workspace's
     *        saved tokens at this origin (it is asked for a token that has
     *        been nowhere)
     */
    record Token(List<String> been, boolean older, boolean workspace) {
    }

    /** Which saved token, if any, this send would use for the Auth tab. */
    enum Saved {
        /** None, or Auth-tab text that is only {@code {{variables}}}: the variables are asked about, not the text. */
        NONE,
        /** One typed here or kept in this workspace folder's own slot. */
        HERE,
        /** Only the one an older release kept under the bare request id. */
        OLDER
    }

    /** What became of a question. */
    enum Answer {
        SEND,
        /** The person chose not to. */
        DONT,
        /** There was nobody to ask (no display): not sent, and said as that. */
        NOBODY
    }

    /** Puts the question to the user and waits. Called off the EDT. */
    interface Asker {
        Answer send(Ask ask);
    }

    /**
     * Stands for one secret while the address is looked at: no URL holds
     * it by chance. A private-use character, not a control one: the URL is
     * trimmed on its way here, and {@code trim()} takes control characters
     * off the ends, which hid a secret used as the scheme.
     */
    private static final String MARK = "\uE000\uE000";

    private final SecretVariables.Snapshot snapshot;
    private final Request request;
    private final List<String> named;
    private final Saved saved;
    private final boolean takenOver;
    /** The origin the user has already said yes to in this send. */
    private String approved;
    private boolean answeredYes;

    /** @param named the secrets the request names: {@code SecretVariables.named} */
    SecretHosts(SecretVariables.Snapshot snapshot, Request request, List<String> named) {
        this(snapshot, request, named, Saved.NONE, false);
    }

    /**
     * @param request the request as it was when Send was pressed: a copy,
     *        never the model's own object
     * @param saved the Auth-tab credential this send would use
     * @param takenOver the folder's file is, by its request ids, not the
     *        one this machine knew here ({@code SecretLedger.takenOver})
     */
    SecretHosts(SecretVariables.Snapshot snapshot, Request request, List<String> named, Saved saved,
            boolean takenOver) {
        this.snapshot = snapshot;
        this.request = request;
        this.named = named;
        this.saved = saved;
        this.takenOver = takenOver;
    }

    /** True once a question of this send was answered yes: the person has taken this file as the folder's project. */
    boolean answeredYes() {
        return answeredYes;
    }

    /**
     * Before anything else, for every request: a URL that is not http or
     * https is refused in words. It used to reach the JDK ("invalid URI
     * scheme ws"), after a question that offered to send a secret to
     * {@code ws://host:80}. Null when the scheme is one this sends, or when
     * there is none to read (that has its own words further on).
     */
    String schemeRefusal() {
        if (!named.isEmpty() && !secretsInAddress().isEmpty()) {
            return null; // the scheme may be the secret itself: refused as that, below
        }
        String url = ApiClient.resolvedUrl(request, standIns());
        int colon = url.indexOf(':');
        if (colon <= 0 || !url.substring(0, colon).matches("[A-Za-z][A-Za-z0-9+.-]*")) {
            return null;
        }
        String scheme = url.substring(0, colon).toLowerCase(Locale.ROOT);
        return scheme.equals("http") || scheme.equals("https") ? null
                : Bundle.ApiClientTopComponent_schemeRefused(scheme + (url.startsWith("//", colon + 1) ? "://" : ":"));
    }

    /**
     * Before the keychain is read. Null to go on; otherwise the strip's
     * words for a send that is refused, by the user or because of what it
     * is. Every refusal that needs no secret's value is made here.
     */
    String refusalBeforeKeychain(Asker asker) {
        if (named.isEmpty() && saved == Saved.NONE) {
            return null;
        }
        if (!named.isEmpty()) {
            List<String> missing = new ArrayList<>(named);
            missing.removeAll(SecretLedger.defined(dir(), snapshot.environmentId()));
            if (!missing.isEmpty()) {
                return Bundle.ApiClientTopComponent_secretMissing(SecretVariables.braced(missing));
            }
            List<String> inAddress = secretsInAddress();
            if (!inAddress.isEmpty()) {
                return Bundle.ApiClientTopComponent_secretInHost(SecretVariables.braced(inAddress));
            }
            List<String> inHeaderName = SecretVariables.inHeaderNames(request, snapshot.secrets());
            if (!inHeaderName.isEmpty()) {
                return Bundle.ApiClientTopComponent_secretInHeaderName(SecretVariables.braced(inHeaderName));
            }
        }
        String origin = SecretLedger.originOf(ApiClient.resolvedUrl(request, standIns()));
        if (origin == null) {
            return Bundle.ApiClientTopComponent_secretHostUnknown();
        }
        return ask(origin, asker);
    }

    /**
     * After the keychain was read, with the URL as it will be dialled. It
     * must come to the origin that was asked about, and a VALUE can still
     * keep it from that, in two ways, each said as what it is and neither
     * by showing the value or the URL it made:
     * <ul>
     * <li>the value holds a character a URL cannot carry (a space, a
     *     {@code ^}, a {@code %} that starts no escape), in the path or the
     *     query. A variable in the URL box is used as stored, plain or
     *     secret, and the JDK refuses the result. A review measured what
     *     this said before: "the address of this URL uses a secret
     *     variable … Make it a plain variable", of a password that was not
     *     in the address at all;</li>
     * <li>the value moves the address ({@code https://user:{{pw}}@host/}
     *     with an {@code @} in the value).</li>
     * </ul>
     */
    String refusalAfterKeychain(SecretVariables.Resolved resolved) {
        String origin = SecretLedger.originOf(ApiClient.resolvedUrl(request, resolved.vars()));
        if (origin != null && origin.equals(approved)) {
            return null;
        }
        List<String> cannotCarry = new ArrayList<>();
        List<String> moves = new ArrayList<>();
        for (String name : named) {
            String value = resolved.secretValues().get(name);
            if (value == null) {
                continue;
            }
            // this one secret's real value, every other secret still a letter
            Map<String, String> vars = standIns();
            vars.put(name, value);
            String alone = ApiClient.resolvedUrl(request, vars);
            if (!readable(alone)) {
                cannotCarry.add(name);
            } else if (!java.util.Objects.equals(approved, SecretLedger.originOf(alone))) {
                moves.add(name);
            }
        }
        if (!cannotCarry.isEmpty()) {
            return Bundle.ApiClientTopComponent_secretValueNotUrl(SecretVariables.braced(cannotCarry));
        }
        return moves.isEmpty() ? Bundle.ApiClientTopComponent_secretHostUnknown()
                : Bundle.ApiClientTopComponent_secretValueMovesHost(SecretVariables.braced(moves));
    }

    private static boolean readable(String url) {
        try {
            java.net.URI.create(url.trim());
            return true;
        } catch (IllegalArgumentException illegal) {
            return false;
        }
    }

    private File dir() {
        return snapshot.workspaceDir();
    }

    /** The plain variables, and every secret as a letter no address is changed by. */
    private Map<String, String> standIns() {
        Map<String, String> vars = new LinkedHashMap<>(snapshot.plain());
        for (String name : snapshot.secrets()) {
            vars.put(name, "s");
        }
        return vars;
    }

    /**
     * The secrets the URL's address names: its scheme, host or port, read
     * from the text of the URL with the plain variables filled in. Anything
     * before the first {@code /}, {@code ?} or {@code #} that follows
     * {@code ://} counts, less the user information before an {@code @}; a
     * secret straight after the host with no slash between
     * ({@code https://api.example.com{{suffix}}}) is in it, because its
     * value would be part of the host.
     */
    List<String> secretsInAddress() {
        List<String> out = new ArrayList<>();
        for (String name : named) {
            Map<String, String> vars = standIns();
            vars.put(name, MARK);
            if (address(Variables.resolve(request.url, vars).trim()).contains(MARK)) {
                out.add(name);
            }
        }
        return out;
    }

    /**
     * The scheme and the host-and-port of a URL as text: everything a
     * request's destination is read from. The user information ends at the
     * LAST {@code @} of the authority, which is where the JDK ends it.
     */
    static String address(String url) {
        int scheme = url.indexOf("://");
        int from = scheme < 0 ? 0 : scheme + 3;
        int end = url.length();
        for (char stop : new char[]{'/', '?', '#'}) {
            int at = url.indexOf(stop, from);
            if (at >= 0) {
                end = Math.min(end, at);
            }
        }
        String authority = url.substring(from, end);
        int at = authority.lastIndexOf('@');
        return url.substring(0, from) + (at < 0 ? authority : authority.substring(at + 1));
    }

    private String ask(String origin, Asker asker) {
        Map<String, Set<Place>> places = SecretVariables.places(request, snapshot.secrets());
        Map<String, Line> fresh = new LinkedHashMap<>();
        boolean history = false;
        for (String name : named) {
            Set<Place> now = EnumSet.noneOf(Place.class);
            now.addAll(places.getOrDefault(name, Set.of()));
            Map<String, Set<Place>> been = SecretLedger.places(dir(), snapshot.environmentId(), name);
            Set<Place> before = been.getOrDefault(origin, Set.of());
            now.removeAll(before);
            if (!now.isEmpty()) {
                List<String> others = new ArrayList<>(been.keySet());
                others.remove(origin);
                fresh.put(name, new Line(others, before, now));
                history |= !others.isEmpty();
            }
        }
        Token token = null;
        boolean unasked = false;
        if (saved != Saved.NONE) {
            SecretLedger.Tokens known = SecretLedger.tokens(dir(), request.id);
            if (!known.been().contains(origin)) {
                boolean older = saved == Saved.OLDER;
                boolean nowhere = known.been().isEmpty();
                if (nowhere && (older ? known.workspaceOlder() : known.workspace()).contains(origin)) {
                    unasked = true; // it has been nowhere, and this workspace's tokens may go here
                } else {
                    token = new Token(known.been(), older, nowhere);
                    history |= !nowhere;
                }
            }
        }
        if (!fresh.isEmpty() || token != null) {
            Answer answer = asker.send(new Ask(origin, fresh, token, SecretLedger.cleartextOffLoopback(origin),
                    takenOver && history));
            if (answer == Answer.NOBODY) {
                return Bundle.ApiClientTopComponent_secretHostNobody(origin);
            }
            if (answer != Answer.SEND) {
                List<String> what = new ArrayList<>();
                if (!fresh.isEmpty()) {
                    what.add(SecretVariables.braced(List.copyOf(fresh.keySet())));
                }
                if (token != null) {
                    what.add(Bundle.ApiClientTopComponent_secretHostTokenName());
                }
                return Bundle.ApiClientTopComponent_secretHostRefused(String.join(", ", what), origin);
            }
            answeredYes = true;
            fresh.forEach((name, line) ->
                    SecretLedger.allow(dir(), snapshot.environmentId(), name, origin, line.now()));
            if (token != null) {
                SecretLedger.allowToken(dir(), request.id, origin);
                if (token.workspace()) {
                    SecretLedger.allowWorkspaceTokens(dir(), origin, token.older());
                }
            }
        }
        if (unasked) {
            // from now on this token HAS been somewhere: re-aimed, it asks
            SecretLedger.allowToken(dir(), request.id, origin);
        } else if (fresh.isEmpty() && token == null) {
            // nothing to ask: these are the ones in use, for the day the ledger must drop its oldest
            SecretLedger.used(dir(), snapshot.environmentId(), named, saved == Saved.NONE ? null : request.id);
        }
        approved = origin;
        return null;
    }

    /**
     * The question's words: the origin, a line per secret saying where it
     * has been and where this request puts it, what the person should know
     * about this origin, why this is asked, and what a yes is remembered
     * for. Don't Send is the answer that changes nothing.
     */
    static String question(Ask ask) {
        StringBuilder text = new StringBuilder(Bundle.ApiClientTopComponent_secretHostAsk(ask.host()))
                .append("\n\n");
        ask.secrets().forEach((name, line) -> {
            String braced = "{{" + name + "}}";
            String now = places(line.now());
            text.append(!line.before().isEmpty()
                    ? Bundle.ApiClientTopComponent_secretHostLinePlace(braced, places(line.before()), now)
                    : line.been().isEmpty() ? Bundle.ApiClientTopComponent_secretHostLineFirst(braced, now)
                    : Bundle.ApiClientTopComponent_secretHostLineBefore(braced, String.join(", ", line.been()), now))
                    .append('\n');
        });
        Token token = ask.token();
        if (token != null) {
            text.append(token.older() ? Bundle.ApiClientTopComponent_secretHostTokenOlder(ask.host())
                    : token.been().isEmpty() ? Bundle.ApiClientTopComponent_secretHostTokenFirst()
                    : Bundle.ApiClientTopComponent_secretHostTokenBefore(String.join(", ", token.been())))
                    .append('\n');
        }
        if (ask.cleartext()) {
            text.append('\n').append(Bundle.ApiClientTopComponent_secretHostCleartext(ask.host())).append('\n');
        }
        if (ask.elsewhere()) {
            text.append('\n').append(Bundle.ApiClientTopComponent_secretHostElsewhere()).append('\n');
        }
        text.append('\n').append(Bundle.ApiClientTopComponent_secretHostWhy(ask.host()));
        if (!ask.secrets().isEmpty()) {
            text.append(' ').append(Bundle.ApiClientTopComponent_secretHostYesSecret());
        }
        if (token != null) {
            text.append(' ').append(!token.workspace() ? Bundle.ApiClientTopComponent_secretHostYesToken()
                    : token.older() ? Bundle.ApiClientTopComponent_secretHostYesWorkspaceOlder()
                    : Bundle.ApiClientTopComponent_secretHostYesWorkspace());
        }
        return text.toString();
    }

    /** The places, each in plain words, in a fixed order. */
    static String places(Set<Place> places) {
        List<String> out = new ArrayList<>();
        for (Place place : Place.values()) {
            if (places.contains(place)) {
                out.add(switch (place) {
                    case CREDENTIAL -> Bundle.ApiClientTopComponent_secretPlaceCredential();
                    case URL -> Bundle.ApiClientTopComponent_secretPlaceUrl();
                    case BODY -> Bundle.ApiClientTopComponent_secretPlaceBody();
                });
            }
        }
        return String.join("; ", out);
    }

    /** True for Auth-tab text that is nothing but {@code {{variables}}}: the variables are the secrets then, not the text. */
    static boolean onlyReferences(String token) {
        if (token == null) {
            return false;
        }
        Set<String> names = Set.copyOf(Variables.referenced(token));
        if (names.isEmpty()) {
            return false;
        }
        Map<String, String> blank = new LinkedHashMap<>();
        names.forEach(name -> blank.put(name, ""));
        // "{{user}}:{{password}}" is only references; "deploy:{{password}}" has a typed half
        return Variables.resolve(token, blank).replace(":", "").isBlank();
    }
}
