package org.nmox.studio.apiclient.ui;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.nmox.studio.apiclient.api.ApiClient;
import org.nmox.studio.apiclient.api.SecretLedger;
import org.nmox.studio.apiclient.api.SecretVariables;
import org.nmox.studio.apiclient.model.ApiModel.Request;

/**
 * One send's question: may these secret variables go to this host?
 *
 * <p>A secret goes wherever the request's URL points, and the request is
 * in a file meant to be shared. A review measured it: an imported
 * {@code .http} request that named an existing {@code {{api_key}}} sent it
 * to the import's own host, with nothing in the report and nothing asked. A
 * teammate's commit that changes a request's host does the same.
 *
 * <p>So each secret remembers, on this machine only ({@link SecretLedger}),
 * the hosts it has been sent to, and the first send to any other host
 * stops and asks. The very first send asks too: one question, and it names
 * the host. A yes is remembered for that secret and that host.
 *
 * <p>The host is the RESOLVED url's ({@code {{base_url}}} can move it). It
 * is worked out and asked about BEFORE the keychain is read whenever it
 * does not depend on a secret's own value, which is nearly always; a
 * request whose host is itself a secret is asked about after the read,
 * with the real host. Either way nothing has been dialled yet.
 *
 * <p>Send worker only (the ledger is a file): never the EDT.
 */
final class SecretHosts {

    /**
     * What is asked.
     *
     * @param host {@code host:port} the request would go to
     * @param secrets each secret that has not been there, with the hosts it
     *        HAS been sent to (none: it has never been sent)
     */
    record Ask(String host, Map<String, List<String>> secrets) {
    }

    /** Puts the question to the user and waits; true means send. Called off the EDT. */
    interface Asker {
        boolean send(Ask ask);
    }

    private final SecretVariables.Snapshot snapshot;
    private final Request request;
    private final List<String> named;
    /** The host the user has already said yes to in this send. */
    private String approved;

    /** @param named the secrets the request names: {@code SecretVariables.named} */
    SecretHosts(SecretVariables.Snapshot snapshot, Request request, List<String> named) {
        this.snapshot = snapshot;
        this.request = request;
        this.named = named;
    }

    /**
     * Before the keychain is read. Null to go on; otherwise the strip's
     * words for a send the user refused. Asks nothing when a named secret
     * has no value on this machine (the resolve refuses that, in its own
     * words) or when the host cannot be known without a secret's value.
     */
    String refusalBeforeKeychain(Asker asker) {
        if (!SecretLedger.defined(dir(), snapshot.environmentId()).containsAll(named)) {
            return null;
        }
        String one = hostWith("0");
        if (one == null || !one.equals(hostWith("1"))) {
            return null;
        }
        return ask(one, asker);
    }

    /**
     * After the keychain was read, with the URL as it will be dialled. Asks
     * only if that host was not the one already approved.
     */
    String refusalAfterKeychain(SecretVariables.Resolved resolved, Asker asker) {
        String host = SecretLedger.hostOf(ApiClient.resolvedUrl(request, resolved.vars()));
        if (host == null) {
            return Bundle.ApiClientTopComponent_secretHostUnknown();
        }
        return host.equals(approved) ? null : ask(host, asker);
    }

    private File dir() {
        return snapshot.workspaceDir();
    }

    /** The host with every secret standing in as {@code stand}: equal for two stand-ins means no secret is in it. */
    private String hostWith(String stand) {
        Map<String, String> vars = new LinkedHashMap<>(snapshot.plain());
        for (String name : snapshot.secrets()) {
            vars.put(name, stand);
        }
        return SecretLedger.hostOf(ApiClient.resolvedUrl(request, vars));
    }

    private String ask(String host, Asker asker) {
        Map<String, List<String>> fresh = new LinkedHashMap<>();
        for (String name : named) {
            List<String> been = SecretLedger.hosts(dir(), snapshot.environmentId(), name);
            if (!been.contains(host)) {
                fresh.put(name, been);
            }
        }
        if (!fresh.isEmpty()) {
            if (!asker.send(new Ask(host, fresh))) {
                return Bundle.ApiClientTopComponent_secretHostRefused(
                        SecretVariables.braced(List.copyOf(fresh.keySet())), host);
            }
            for (String name : fresh.keySet()) {
                SecretLedger.allow(dir(), snapshot.environmentId(), name, host);
            }
        }
        approved = host;
        return null;
    }

    /** The question's words: the host, a line per secret saying where it has been, and why this is asked. */
    static String question(Ask ask) {
        StringBuilder text = new StringBuilder(Bundle.ApiClientTopComponent_secretHostAsk(ask.host()))
                .append("\n\n");
        ask.secrets().forEach((name, been) -> text.append(been.isEmpty()
                ? Bundle.ApiClientTopComponent_secretHostLineFirst("{{" + name + "}}")
                : Bundle.ApiClientTopComponent_secretHostLineBefore("{{" + name + "}}", String.join(", ", been)))
                .append('\n'));
        return text.append('\n').append(Bundle.ApiClientTopComponent_secretHostWhy(ask.host())).toString();
    }
}
