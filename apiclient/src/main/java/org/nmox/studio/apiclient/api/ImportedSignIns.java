package org.nmox.studio.apiclient.api;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.model.ApiModel.SignIn;
import org.openide.util.NbBundle.Messages;

/**
 * OAuth 2 as another tool keeps it: written into every request that uses it.
 * Here a token is asked for by one request ({@link OAuth}), so each
 * different sign-in in an import becomes one, before the requests that use
 * its token.
 *
 * <p>A client secret written out in the import becomes a secret variable. A
 * token the other tool had already fetched is not taken over: it is a
 * credential, and it was one person's.
 */
@Messages({
    "# {0} - the name of the request that signs in",
    "ImportedSignIns_made=OAuth 2: the request \"{0}\" gets the token, and the requests that need it send it. Send that one first.",
    "ImportedSignIns_redirect=OAuth 2: the import's answer address was not on this machine, so it was left out. The server may have to be told http://127.0.0.1/callback, or the address you put on the Body tab.",
    "# {0} - the kind of sign-in, in the words of the protocol",
    "ImportedSignIns_grant=OAuth 2 \"{0}\" not imported: API Studio signs in with the browser, or with the app''s own ID and secret.",
    "# {0} - names, such as audience",
    "ImportedSignIns_leftOut=OAuth 2: the import also asks with {0}, which a sign-in here does not send. The server may refuse, or give a token for something else.",
    "ImportedSignIns_secret=OAuth 2: the client secret was made of several parts and was not imported. Choose a secret variable on the Body tab."
})
final class ImportedSignIns {

    private static final Pattern ONE_VARIABLE = Pattern.compile("\\{\\{\\s*([^}\\s]+)\\s*}}");

    /**
     * One sign-in, as the other tool wrote it.
     *
     * @param inHeader the app says who it is in the Authorization header, not in the form
     */
    record Written(boolean browser, String address, String tokens, String clientId, String secret, String scope,
            String redirect, boolean inHeader) {
    }

    private final Map<Written, Request> made = new LinkedHashMap<>();
    private final Map<String, String> variables;
    private final Set<String> secrets;
    private final List<String> notes;

    /**
     * @param variables the import's, which a client secret is added to
     * @param secrets the names among them that are secret whatever they are called
     */
    ImportedSignIns(Map<String, String> variables, Set<String> secrets, List<String> notes) {
        this.variables = variables;
        this.secrets = secrets;
        this.notes = notes;
    }

    /** True, for a kind of sign-in there is; otherwise it is noted. */
    boolean known(String grant, String browser, String app) {
        boolean known = grant.equals(browser) || grant.equals(app);
        if (!known) {
            note(Bundle.ImportedSignIns_grant(grant));
        }
        return known;
    }

    /** Says which of the import's own additions no sign-in here has a place for. */
    void leftOut(List<String> names) {
        if (!names.isEmpty()) {
            note(Bundle.ImportedSignIns_leftOut(String.join(", ", new java.util.LinkedHashSet<>(names))));
        }
    }

    /** Has the request send the token of this sign-in. */
    void use(Request r, Written written) {
        r.authType = AuthType.BEARER;
        r.authToken = token(written);
    }

    /** What stands for the token of this sign-in, in its braces. */
    String token(Written written) {
        return "{{" + OAuth.keeps(made.computeIfAbsent(written, this::make)) + "}}";
    }

    private Request make(Written w) {
        SignIn s = new SignIn();
        s.browser = w.browser();
        s.address = w.address();
        s.clientId = w.clientId();
        s.scope = w.scope();
        if (w.browser() && !w.redirect().isBlank()) {
            if (OAuth.here(w.redirect().trim()) || w.redirect().contains("{{")) {
                s.redirect = w.redirect().trim();
            } else {
                note(Bundle.ImportedSignIns_redirect());
            }
        }
        String secret = secret(w.secret());
        if (!w.inHeader()) {
            s.secretVariable = secret;
        }
        String token = "access_token";
        for (int n = 2; taken(token); n++) {
            token = "access_token_" + n;
        }
        Request r = OAuth.request(w.tokens(), s, token);
        if (made.size() > 0) {
            r.name += " " + (made.size() + 1);
        }
        if (w.inHeader() && !secret.isEmpty()) {
            r.authType = AuthType.BASIC;
            r.authToken = w.clientId() + ":{{" + secret + "}}";
        }
        note(Bundle.ImportedSignIns_made(r.name));
        return r;
    }

    private boolean taken(String token) {
        return variables.containsKey(token) || made.values().stream().anyMatch(r -> token.equals(OAuth.keeps(r)));
    }

    /** The name of the variable the client secret is in, or "". */
    private String secret(String written) {
        if (written.isBlank()) {
            return "";
        }
        Matcher one = ONE_VARIABLE.matcher(written.trim());
        if (one.matches()) {
            secrets.add(one.group(1));
            return one.group(1);
        }
        if (!Variables.referenced(written).isEmpty()) {
            note(Bundle.ImportedSignIns_secret());
            return "";
        }
        String name = "client_secret";
        for (int n = 2; variables.containsKey(name) && !written.equals(variables.get(name)); n++) {
            name = "client_secret_" + n;
        }
        variables.put(name, written);
        secrets.add(name);
        return name;
    }

    /** The import's requests, the sign-ins first: Run Collection goes from the top. */
    void addTo(List<Request> requests) {
        requests.addAll(0, made.values());
    }

    private void note(String note) {
        if (!notes.contains(note)) {
            notes.add(note);
        }
    }
}
