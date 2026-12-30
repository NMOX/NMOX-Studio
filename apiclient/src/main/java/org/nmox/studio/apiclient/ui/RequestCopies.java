package org.nmox.studio.apiclient.ui;

import java.io.File;
import java.util.Map;
import javax.swing.SwingUtilities;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.openide.util.NbBundle.Messages;

import static org.nmox.studio.apiclient.ui.ApiClientTopComponent.RP;

/**
 * The request or the answer as text for another tool: curl, fetch and
 * TypeScript types. A copy names a secret variable and never has its value.
 */
@Messages({
    "ApiClientTopComponent_typesNeedResponse=Send a request first — types come from the response on screen.",
    "ApiClientTopComponent_typesNotJson=The response is not a JSON object — nothing to type.",
    "ApiClientTopComponent_typesCopied=TypeScript interfaces copied.",
    "ApiClientTopComponent_curlCopied=curl command copied.",
    "# {0} - the names of form rows",
    "ApiClientTopComponent_curlLeftOut=Not in it, because curl cannot write them: {0}.",
    "ApiClientTopComponent_curlCopiedWithSecret=curl command copied — includes the auth secret.",
    "ApiClientTopComponent_fetchCopied=fetch() snippet copied.",
    "ApiClientTopComponent_fetchCopiedWithSecret=fetch() snippet copied — includes the auth secret.",
    "ApiClientTopComponent_secretsLeftAsWritten=Secret variables are copied as written, not filled in: {0}."
})
final class RequestCopies {

    private final ApiClientTopComponent window;

    RequestCopies(ApiClientTopComponent window) {
        this.window = window;
    }

    /** The token this folder's slot has for a request, as the window looks it up. */
    String hydrateAuthNow(Request r, File dir) {
        return window.tokenFor(r, dir);
    }

    /**
     * The JSON response on screen as TypeScript interfaces, to the
     * clipboard (v2.33.0) — the response pane's third export beside
     * curl and fetch. Pure emission via {@link
     * org.nmox.studio.apiclient.api.JsonTypes}; a non-JSON response
     * refuses on the status line rather than guessing.
     */
    void copyAsTypes() {
        String body = window.responseBody.getText();
        if (body == null || body.isBlank()) {
            window.status(Bundle.ApiClientTopComponent_typesNeedResponse());
            return;
        }
        String root = window.current != null && window.current.name != null && !window.current.name.isBlank()
                ? window.current.name.replaceAll("[^A-Za-z0-9_ -]", "") : "Response";
        String types = org.nmox.studio.apiclient.api.JsonTypes.interfacesFor(
                body, root.isBlank() ? "Response" : root);
        if (types == null) {
            window.status(Bundle.ApiClientTopComponent_typesNotJson());
            return;
        }
        window.clipboard.accept(types);
        window.status(Bundle.ApiClientTopComponent_typesCopied());
    }

    /** The current request as a terminal-ready curl command, to the clipboard. */
    void copyAsCurl() {
        window.commitEdits();
        if (window.current == null) {
            window.status(Bundle.ApiClientTopComponent_selectRequestFirst());
            return;
        }
        Environment env = window.workspace.active();
        // the PLAIN variables only: a secret variable stays {{name}} in the
        // copied text, and the strip says which (copyStatus)
        Map<String, String> vars = copied(env);
        java.util.Set<String> secrets = secretNames(env);
        Request target = window.current;
        File dir = window.boundDir();
        // the rendered command is what Send would run, auth included —
        // a lazily-unhydrated token loads NOW, for this request only
        // (v1.201.0), then the render and clipboard land back on the EDT
        RP.post(() -> {
            hydrateAuthNow(target, dir);
            String left = org.nmox.studio.apiclient.api.CurlCodec.leftOut(target, vars);
            String curl = org.nmox.studio.apiclient.api.CurlCodec.render(
                    org.nmox.studio.apiclient.api.FormFiles.absolute(target, dir), vars);
            SwingUtilities.invokeLater(() -> {
                window.clipboard.accept(curl);
                window.status(copyStatus(true, target, secrets)
                        + (left.isEmpty() ? "" : " " + Bundle.ApiClientTopComponent_curlLeftOut(left)));
                if (window.current == target) {
                    window.withLoading(() -> window.authField.setText(target.authToken));
                }
            });
        });
    }

    /** The current request as a fetch() snippet, to the clipboard (v2.31.0). */
    void copyAsFetch() {
        window.commitEdits();
        if (window.current == null) {
            window.status(Bundle.ApiClientTopComponent_selectRequestFirst());
            return;
        }
        Environment env = window.workspace.active();
        Map<String, String> vars = copied(env);
        java.util.Set<String> secrets = secretNames(env);
        Request target = window.current;
        File dir = window.boundDir();
        // same shape as copyAsCurl: hydrate the token off the EDT
        // (v1.201.0), render, clipboard + honest secret note on the EDT
        RP.post(() -> {
            hydrateAuthNow(target, dir);
            String code = org.nmox.studio.apiclient.api.FetchCodec.render(target, vars);
            SwingUtilities.invokeLater(() -> {
                window.clipboard.accept(code);
                window.status(copyStatus(false, target, secrets));
                if (window.current == target) {
                    window.withLoading(() -> window.authField.setText(target.authToken));
                }
            });
        });
    }

    /**
     * EDT. What Copy curl and Copy fetch resolve {@code {{vars}}} against: a
     * copy of the environment's PLAIN variables. A secret variable is not in
     * it, and cannot be: the model holds a secret's name and never its value
     * ({@code Environment.secrets}). So the copied text keeps
     * {@code {{api_key}}} as written, and a clipboard, a chat window and a
     * shell history get the placeholder. A user who wants the value in a
     * command line types it there.
     */
    static Map<String, String> copyVariables(Environment env) {
        return org.nmox.studio.apiclient.api.SecretVariables.Snapshot.of(null, env).plain();
    }

    /** EDT. The same without the names an answer gave: Send would not use the environment's value for those. */
    private Map<String, String> copied(Environment env) {
        Map<String, String> vars = copyVariables(env);
        vars = new java.util.LinkedHashMap<>(vars);
        vars.keySet().removeAll(window.session.kept().of(env == null ? "" : env.id).keySet());
        return vars;
    }

    static java.util.Set<String> secretNames(Environment env) {
        return env == null ? java.util.Set.of() : new java.util.LinkedHashSet<>(env.secrets);
    }

    /**
     * The strip's line after a copy. "Includes the auth secret" is said only
     * when the Auth field holds something that WAS written into the text; an
     * Auth field that is nothing but a secret variable was not, and the line
     * names every secret variable left as written.
     */
    static String copyStatus(boolean curl, Request target, java.util.Set<String> secrets) {
        String token = target.authToken == null ? "" : target.authToken;
        for (String name : org.nmox.studio.apiclient.api.Variables.referenced(token)) {
            if (secrets.contains(name)) {
                token = token.replaceAll("\\{\\{\\s*" + java.util.regex.Pattern.quote(name) + "\\s*}}", "");
            }
        }
        boolean withSecret = target.authType != AuthType.NONE && !token.isBlank();
        String base = curl
                ? (withSecret ? Bundle.ApiClientTopComponent_curlCopiedWithSecret() : Bundle.ApiClientTopComponent_curlCopied())
                : (withSecret ? Bundle.ApiClientTopComponent_fetchCopiedWithSecret() : Bundle.ApiClientTopComponent_fetchCopied());
        java.util.List<String> left = org.nmox.studio.apiclient.api.SecretVariables.mentioned(target,
                org.nmox.studio.apiclient.api.OAuth.leftAsWritten(target, secrets));
        return left.isEmpty() ? base : base + " " + Bundle.ApiClientTopComponent_secretsLeftAsWritten(
                org.nmox.studio.apiclient.api.SecretVariables.braced(left));
    }
}
