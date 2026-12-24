package org.nmox.studio.apiclient.ui;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.nmox.studio.apiclient.api.ApiClient;
import org.nmox.studio.apiclient.api.SecretLedger;
import org.nmox.studio.apiclient.api.SecretVariables;
import org.nmox.studio.apiclient.api.Variables;
import org.nmox.studio.apiclient.model.ApiModel.Request;

/**
 * One send's question: may these secrets go to this site?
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
 * other stops and asks. The very first send asks too: one question, and it
 * names the origin. Only a yes is remembered.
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
     * What is asked.
     *
     * @param host the origin the request would go to, {@code scheme://host:port}
     * @param secrets each secret variable that has not been there, with the
     *        origins it HAS been sent to (none: it has never been sent)
     * @param token the request's Auth-tab credential when it has not been
     *        there either, else null
     * @param cleartext the origin is plain http to another machine
     * @param elsewhere one of these secrets has been sent somewhere before,
     *        so this may be another project that has taken the folder over
     */
    record Ask(String host, Map<String, List<String>> secrets, Token token, boolean cleartext,
            boolean elsewhere) {

        Ask(String host, Map<String, List<String>> secrets) {
            this(host, secrets, null, false, false);
        }
    }

    /**
     * A request's Auth-tab credential in a question.
     *
     * @param been the origins it has been sent to from this workspace
     * @param held false when none is in memory: there may be one in this
     *        workspace's own slot for the request, or under the bare request
     *        id where an older release kept it, and neither is read until
     *        the answer is yes
     */
    record Token(List<String> been, boolean held) {
    }

    /** Puts the question to the user and waits; true means send. Called off the EDT. */
    interface Asker {
        boolean send(Ask ask);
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
    /** Non-null when the request would send, or look up, an Auth-tab credential. */
    private final Boolean tokenHeld;
    /** The origin the user has already said yes to in this send. */
    private String approved;

    /** @param named the secrets the request names: {@code SecretVariables.named} */
    SecretHosts(SecretVariables.Snapshot snapshot, Request request, List<String> named) {
        this(snapshot, request, named, null);
    }

    /**
     * @param request the request as it was when Send was pressed: a copy,
     *        never the model's own object
     * @param tokenHeld null when the request has no Auth-tab credential;
     *        true when this workspace holds it; false when only an older
     *        release's bare-id slot could
     */
    SecretHosts(SecretVariables.Snapshot snapshot, Request request, List<String> named, Boolean tokenHeld) {
        this.snapshot = snapshot;
        this.request = request;
        this.named = named;
        this.tokenHeld = tokenHeld;
    }

    /**
     * Before the keychain is read. Null to go on; otherwise the strip's
     * words for a send that is refused, by the user or because of what it
     * is. Every refusal that needs no secret's value is made here.
     */
    String refusalBeforeKeychain(Asker asker) {
        if (named.isEmpty() && tokenHeld == null) {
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
        }
        String origin = SecretLedger.originOf(ApiClient.resolvedUrl(request, standIns()));
        if (origin == null) {
            return Bundle.ApiClientTopComponent_secretHostUnknown();
        }
        return ask(origin, asker);
    }

    /**
     * After the keychain was read, with the URL as it will be dialled. It
     * must come to the origin that was asked about. A value can still move
     * it from a place {@link #secretsInAddress} does not look
     * ({@code https://user:{{pw}}@host/} with an {@code @} in the value):
     * that is refused in the same words, and the origin the value made is
     * never shown or stored.
     */
    String refusalAfterKeychain(SecretVariables.Resolved resolved) {
        String origin = SecretLedger.originOf(ApiClient.resolvedUrl(request, resolved.vars()));
        if (origin != null && origin.equals(approved)) {
            return null;
        }
        List<String> inUrl = new ArrayList<>();
        for (String name : Variables.referenced(request.url)) {
            if (named.contains(name)) {
                inUrl.add(name);
            }
        }
        return inUrl.isEmpty() ? Bundle.ApiClientTopComponent_secretHostUnknown()
                : Bundle.ApiClientTopComponent_secretInHost(SecretVariables.braced(inUrl));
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

    /** The scheme and the host-and-port of a URL as text: everything a request's destination is read from. */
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
        Map<String, List<String>> fresh = new LinkedHashMap<>();
        boolean elsewhere = false;
        for (String name : named) {
            List<String> been = SecretLedger.hosts(dir(), snapshot.environmentId(), name);
            if (!been.contains(origin)) {
                fresh.put(name, been);
                elsewhere |= !been.isEmpty();
            }
        }
        Token token = null;
        if (tokenHeld != null) {
            List<String> been = SecretLedger.tokenHosts(dir(), request.id);
            if (!been.contains(origin)) {
                token = new Token(been, tokenHeld);
                elsewhere |= !been.isEmpty();
            }
        }
        if (!fresh.isEmpty() || token != null) {
            if (!asker.send(new Ask(origin, fresh, token,
                    SecretLedger.cleartextOffLoopback(origin), elsewhere))) {
                List<String> what = new ArrayList<>();
                if (!fresh.isEmpty()) {
                    what.add(SecretVariables.braced(List.copyOf(fresh.keySet())));
                }
                if (token != null) {
                    what.add(Bundle.ApiClientTopComponent_secretHostTokenName());
                }
                return Bundle.ApiClientTopComponent_secretHostRefused(String.join(", ", what), origin);
            }
            for (String name : fresh.keySet()) {
                SecretLedger.allow(dir(), snapshot.environmentId(), name, origin);
            }
            if (token != null) {
                SecretLedger.allowToken(dir(), request.id, origin);
            }
        } else {
            // nothing to ask: these are the ones in use, for the day the ledger must drop its oldest
            SecretLedger.used(dir(), snapshot.environmentId(), named, tokenHeld == null ? null : request.id);
        }
        approved = origin;
        return null;
    }

    /**
     * The question's words: the origin, a line per secret saying where it
     * has been, what the person should know about this origin, and why
     * this is asked.
     */
    static String question(Ask ask) {
        StringBuilder text = new StringBuilder(Bundle.ApiClientTopComponent_secretHostAsk(ask.host()))
                .append("\n\n");
        ask.secrets().forEach((name, been) -> text.append(been.isEmpty()
                ? Bundle.ApiClientTopComponent_secretHostLineFirst("{{" + name + "}}")
                : Bundle.ApiClientTopComponent_secretHostLineBefore("{{" + name + "}}", String.join(", ", been)))
                .append('\n'));
        Token token = ask.token();
        if (token != null) {
            text.append(!token.held() && token.been().isEmpty()
                    ? Bundle.ApiClientTopComponent_secretHostTokenOlder()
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
        return text.append('\n').append(Bundle.ApiClientTopComponent_secretHostWhy(ask.host())).toString();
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
