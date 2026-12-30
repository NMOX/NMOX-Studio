package org.nmox.studio.apiclient.ui;

import java.io.File;
import java.util.List;
import java.util.Map;
import javax.swing.SwingUtilities;
import org.nmox.studio.apiclient.api.ApiClient;
import org.nmox.studio.apiclient.api.ApiResponse;
import org.nmox.studio.apiclient.api.KeptValues;
import org.nmox.studio.apiclient.api.TestRunner;
import org.nmox.studio.apiclient.api.WorkspaceIO;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.ui.ApiClientTopComponent.TokenPush;
import org.openide.util.NbBundle.Messages;

import static org.nmox.studio.apiclient.ui.ApiClientTopComponent.SAVES;
import static org.nmox.studio.apiclient.ui.ApiClientTopComponent.SEND_RP;
import static org.nmox.studio.apiclient.ui.ApiClientTopComponent.olderTokenWaits;

/**
 * The way a request leaves API Studio. There is one: {@link #dispatch}. It
 * takes one copy of the request on the event thread, and everything after
 * that (what is refused, what a person is asked, what is read from the
 * keychain, what is dialled) is about that copy, on the send lane.
 *
 * <p>The order is the rule. Refusals that need no secret come first, then
 * the questions, each about the value it covers, then the keychain, then
 * the wire. A question is put through {@link Questions}; how it looks is the
 * window's business. How the send ended is told to a {@link Landing}.
 */
@Messages({
    "# {0} - how many",
    "ApiClientTopComponent_cookiesSent=Cookies sent: {0,number,0}.",
    "ApiClientTopComponent_unexpectedError=unexpected error",
    "ApiClientTopComponent_sendFailed=Send failed — {0}",
    "ApiClientTopComponent_tokenNotGiven=Not sent — this request has a saved token or password, and this machine’s keychain did not give it. Unlock the keychain, or allow the access, and press Send again; or type it again on the Auth tab.",
    // {0} is the HTTP status, {1} the URL the server pointed to
    "ApiClientTopComponent_redirectCredential={0} — not followed. The server pointed to another site, {1}, and this request carries a secret, a saved token or a credential in its URL. If that is where it belongs, send it there.",
    // {2} is the header's name as this request sets it
    "ApiClientTopComponent_redirectHeader={0} — not followed. This request sets the header {2}, and the server pointed to another site, {1}. If that is where it belongs, send it there.",
    "ApiClientTopComponent_redirectBody={0} — not followed. The server pointed to another site, {1}, and asked for this request’s body to be sent there. If that is where it belongs, send it there.",
    "ApiClientTopComponent_redirectCleartext={0} — not followed. The server pointed from https to plain http: {1}.",
    // {2} is the limit, a number
    "ApiClientTopComponent_redirectTooMany={0} — not followed. Redirects followed already: {2,number,0}, which is the limit. The server pointed on to {1}.",
    "ApiClientTopComponent_redirectScheme={0} — not followed. The server pointed to {1}, which is not an http or https address.",
    "ApiClientTopComponent_redirectUnreadable={0} — not followed. The server pointed to {1}, which cannot be read as an address.",
    // {0} is how many redirects were followed before the response shown
    "ApiClientTopComponent_redirectsFollowed=Redirects followed: {0,number,0}.",
    // {0} is the auth scheme's own name (Bearer, Basic)
    "ApiClientTopComponent_tokenMissing=Not sent — this request uses {0} authentication and this machine’s keychain holds no token for it. Tokens stay in each person’s own keychain, never in the shared file: enter yours on the Auth tab.",
    // {0} is the auth type's name as a newer version wrote it
    "ApiClientTopComponent_authUnknown=Not sent — this request’s authentication ({0}) was set by a newer NMOX Studio, and this version cannot apply it.",
    "# {0} is the authentication scheme, Bearer or Basic",
    "ApiClientTopComponent_tokenEmpty=Not sent — this request’s {0} credential resolves to nothing: a variable it names is unset or empty in the active environment.",
    "ApiClientTopComponent_basicNoColon=Not sent — this request’s Basic credential has no user:password colon once its variables resolve, so there is no header to send.",
    "ApiClientTopComponent_authHeaderEmpty=Not sent — the Authorization header resolves to no credential: a variable it names is unset or empty in the active environment."
})
final class SendPath {

    private final ApiClientTopComponent window;
    private final Questions questions;

    SendPath(ApiClientTopComponent window, Questions questions) {
        this.window = window;
        this.questions = questions;
    }

    /** EDT. Sends one request; see {@link #dispatch}. */
    void send(Request live, Environment environment, Landing landing) {
        dispatch(live, environment, landing);
    }

    /** The token this folder's slot has for a request, as the window looks it up. */
    String hydrateAuthNow(Request r, File dir) {
        return window.tokenFor(r, dir);
    }

    /** What one send came back with, made ready for the window off the EDT. */
    record Answer(Request sent, ApiResponse response, List<TestRunner.Result> results, String display,
            String followed, org.nmox.studio.apiclient.api.SecretRedaction.Disclosable disclosable, String notFollowed) {
    }

    /** Where a send's end is told: one of these, once, on the EDT, unless it was cancelled before it began. */
    interface Landing {

        /** Nothing was sent. @param byThePerson they were asked, and said no */
        void refused(String why, boolean byThePerson);

        void answered(Answer answer);

        /** Not sent yet, and why: somebody is signing in in the browser. */
        void waiting(String what);

        /** The send itself failed, in a way it does not know. */
        void broke(Request sent, String message);
    }

    /**
     * EDT. Sends one request, filled in from this environment, and tells
     * the landing how it ended. Every send there is goes through here.
     */
    private void dispatch(Request live, Environment environment, Landing landing) {
        // The model is EDT-confined, so the worker gets a COPY of the plain
        // variables and the secrets' names. The secrets' values are read
        // there, from the keychain, for this one send (SecretVariables):
        // they never enter the model, which is why the file, the history
        // and the copies cannot hold them.
        String environmentId = environment == null ? "" : environment.id;
        KeptValues kept = window.session.kept();
        // the values as they are now, and who would give the ones that are not there yet
        Map<String, KeptValues.One> have = kept.of(environmentId);
        Map<String, String> keepers = KeptValues.keepers(window.workspace, live);
        org.nmox.studio.apiclient.api.SecretVariables.Snapshot snapshot =
                org.nmox.studio.apiclient.api.SecretVariables.Snapshot.of(window.boundDir(), environment)
                        .keeping(have.keySet());
        // ONE copy of the request, taken here on the EDT. The worker asks
        // about, resolves and dials this copy and nothing else: it used to
        // hold the model's own object, which the EDT goes on editing, so
        // the URL asked about and the URL dialled were two reads of it.
        // A sign-in is written out here as the form it is, so every question
        // and rule below reads what will go out.
        Request request = org.nmox.studio.apiclient.api.OAuth.asSent(Request.snapshot(live));
        java.util.Set<org.nmox.studio.apiclient.api.OAuth.Ask> agreedSignIns = window.session.signIns();
        window.signsInNow = org.nmox.studio.apiclient.api.OAuth.opensBrowser(request);
        // the file's request ids: what says whether this folder still holds
        // the project this machine knew here (SecretLedger.takenOver)
        java.util.List<String> fileIds = WorkspaceFile.requestIds(window.workspace);
        // A token typed a moment ago is stored BEFORE the question, not by
        // the debounce after it: what the ledger remembers is about the
        // value in the keychain, and the question must be about this one.
        // One that a save already put on the lane is waited for as well.
        TokenPush push = window.workspaceReadOnly ? null : window.pushOf(live);
        java.util.concurrent.CompletableFuture<Boolean> inItsSlot = new java.util.concurrent.CompletableFuture<>();
        if (blank(request.authToken) && push == null) {
            inItsSlot.complete(true);
        } else {
            SAVES.save(() -> {
                try {
                    if (push != null) {
                        window.push(snapshot.workspaceDir(), push);
                    }
                } finally {
                    // false: a workspace that is read-only here, a keychain that did not keep it, a ledger
                    // that cannot be written. Then it is not the token the ledger knows this request by
                    inItsSlot.complete(blank(request.authToken)
                            || request.authToken.equals(window.keptTokens.get(live)));
                }
            });
        }
        String home = blank(live.authToken) ? null : window.homeOf(live);
        // this project's, to the end of this send, wherever the window goes meanwhile
        org.nmox.studio.apiclient.api.CookieJar jar = window.session.jar();
        window.inFlight = SEND_RP.post(() -> {
            boolean delivered = false;
            boolean[] saidNo = new boolean[1];
            SecretHosts.Asker door = ask -> {
                SecretHosts.Answer answer = askHost(ask);
                saidNo[0] = answer == SecretHosts.Answer.DONT;
                return answer;
            };
            String failure = Bundle.ApiClientTopComponent_unexpectedError();
            org.nmox.studio.apiclient.api.SecretVariables.Resolved resolved =
                    org.nmox.studio.apiclient.api.SecretVariables.Resolved.plain(snapshot.plain());
            org.nmox.studio.apiclient.api.SecretRedaction redaction = resolved.redaction(request);
            try {
                File dir = snapshot.workspaceDir();
                // Every refusal that needs no secret's value comes first, so
                // nothing is read from the keychain for a send that is going
                // to be refused anyway. First of all: a URL that is not http
                // or https, which no question should offer to send to.
                String refused = new SecretHosts(snapshot, request,
                        org.nmox.studio.apiclient.api.SecretVariables.named(request, snapshot.secrets()))
                        .schemeRefusal();
                if (refused == null && request.foreignAuthType != null) {
                    refused = credentialRefusal(request);
                }
                org.nmox.studio.apiclient.api.FormFiles.Found files =
                        org.nmox.studio.apiclient.api.FormFiles.find(request, dir);
                if (refused == null) {
                    refused = files.refusal();
                }
                boolean needsToken = request.authType == AuthType.BEARER || request.authType == AuthType.BASIC;
                boolean slotHasIt = false;
                if (refused == null && needsToken) {
                    try {
                        slotHasIt = inItsSlot.get();
                    } catch (InterruptedException cancelled) {
                        // Cancel, while the keychain was being asked: nothing was dialled, and nothing is now
                        Thread.currentThread().interrupt();
                        refused = Bundle.ApiClientTopComponent_cancelled();
                    } catch (java.util.concurrent.ExecutionException broken) {
                        slotHasIt = false; // asked about as a token that is in no slot
                    }
                }
                boolean looked = window.hydratedAuth.contains(live);
                if (refused == null && needsToken && blank(request.authToken)) {
                    // this workspace folder's own slot for the request: the
                    // read that showing the request makes, made here for one
                    // that was sent before it was shown. Its text is known
                    // BEFORE the question, so a {{variable}} it names is
                    // asked about like any other.
                    request.authToken = hydrateAuthNow(live, dir);
                    if (looked && blank(request.authToken) && window.notGiven(live, dir)) {
                        // the keychain was asked before and gave nothing,
                        // though this folder has one: the person was told
                        // to unlock it and press Send, so it is asked again,
                        // once per press
                        window.hydratedAuth.remove(live);
                        request.authToken = hydrateAuthNow(live, dir);
                    }
                    SwingUtilities.invokeLater(() -> {
                        if (window.current == live) {
                            if (!String.valueOf(live.authToken).contentEquals(
                                    java.nio.CharBuffer.wrap(window.authField.getPassword()))) {
                                window.withLoading(() -> window.authField.setText(live.authToken));
                            }
                            window.authTab.refreshTokenNote();
                        }
                    });
                }
                boolean held = needsToken && !blank(request.authToken);
                // the Auth tab's credential is a secret too (SecretHosts)
                SecretHosts.Saved saved = !held ? SecretHosts.Saved.NONE
                        : SecretHosts.onlyReferences(request.authToken) ? SecretHosts.Saved.NONE
                        : slotHasIt ? SecretHosts.Saved.HERE : SecretHosts.Saved.TYPED;
                if (refused == null && needsToken && !held) {
                    // Nothing typed and nothing in this workspace's slot. Is
                    // there one an older release kept under the bare id? A
                    // yes or a no, not the token. No means nothing is saved
                    // anywhere, and that is said before any question: a
                    // review was asked to approve a host for a token that
                    // did not exist.
                    if (olderTokenWaits(dir, request.id)) {
                        saved = SecretHosts.Saved.OLDER;
                    } else {
                        refused = window.notGiven(live, dir) ? Bundle.ApiClientTopComponent_tokenNotGiven()
                                : credentialRefusal(request);
                    }
                }
                java.util.List<String> named =
                        org.nmox.studio.apiclient.api.SecretVariables.named(request, snapshot.secrets());
                Map<String, KeptValues.One> used = KeptValues.used(have, request, snapshot.secrets());
                if (refused == null) {
                    java.util.Set<String> known = new java.util.HashSet<>(snapshot.plain().keySet());
                    known.addAll(snapshot.secrets());
                    known.addAll(have.keySet());
                    refused = KeptValues.notYet(request, keepers, known);
                }
                org.nmox.studio.apiclient.api.OAuth.Checked signIn = refused != null ? null : signInCheck(snapshot, request);
                if (signIn != null) {
                    refused = signIn.refusal();
                }
                if (refused == null) {
                    refused = keptMisplaced(snapshot, request, used);
                }
                if (refused == null && held && named.isEmpty()) {
                    refused = credentialRefusal(request, resolved.with(used).vars());
                }
                boolean takenOver = refused == null && (!named.isEmpty() || saved != SecretHosts.Saved.NONE)
                        && org.nmox.studio.apiclient.api.SecretLedger.takenOver(dir, fileIds);
                SecretHosts hosts = new SecretHosts(snapshot, request, named, saved, home, takenOver);
                if (refused == null && !named.isEmpty()) {
                    // a value typed or imported a moment ago is still on its
                    // way to the keychain on its lane: wait for it
                    SecretEdits.awaitKeychain();
                }
                if (refused == null) {
                    // where would they go, and in what? Asked before the
                    // keychain is read and before anything is dialled
                    refused = hosts.refusalBeforeKeychain(door);
                }
                boolean yes = hosts.answeredYes();
                if (refused == null && saved == SecretHosts.Saved.OLDER) {
                    // after a yes, and only then: what an older release kept
                    // under the bare id, copied to this workspace's slot
                    request.authToken = window.adoptOlderToken(live, dir);
                    if (!org.nmox.studio.apiclient.api.Variables.referenced(request.authToken).isEmpty()) {
                        // it names variables ("{{token}}" was a thing to type
                        // then as now), and they were not in the question
                        // above because the text was not known. They go
                        // through the same door before one is read.
                        named = org.nmox.studio.apiclient.api.SecretVariables.named(request, snapshot.secrets());
                        hosts = new SecretHosts(snapshot, request, named,
                                SecretHosts.onlyReferences(request.authToken) ? SecretHosts.Saved.NONE
                                        : SecretHosts.Saved.HERE, null, takenOver);
                        if (!named.isEmpty()) {
                            SecretEdits.awaitKeychain();
                        }
                        refused = hosts.refusalBeforeKeychain(door);
                        yes |= hosts.answeredYes();
                    }
                }
                if (yes && takenOver) {
                    // the person read "another project may have taken this
                    // folder over" and sent: this file is the folder's now
                    org.nmox.studio.apiclient.api.SecretLedger.knownIds(dir, fileIds);
                }
                if (refused == null && !named.isEmpty()) {
                    resolved = org.nmox.studio.apiclient.api.SecretVariables.resolve(snapshot, request);
                    redaction = resolved.redaction(request);
                    refused = secretRefusal(resolved);
                    if (refused == null) {
                        refused = hosts.refusalAfterKeychain(resolved.with(KeptValues.used(have, request, snapshot.secrets())));
                    }
                }
                if (refused == null) {
                    // an older token can have brought a name with it (above)
                    used = KeptValues.used(have, request, snapshot.secrets());
                    refused = keptMisplaced(snapshot, request, used);
                }
                if (refused == null) {
                    refused = keptRefusal(kept, used, snapshot, request, saidNo);
                    resolved = resolved.with(used);
                    redaction = resolved.redaction(request); // the token too, now that it is known
                }
                if (refused == null && !used.isEmpty() && !java.util.Objects.equals(
                        SecretHosts.originNow(snapshot, request), org.nmox.studio.apiclient.api.SecretLedger.originOf(
                                ApiClient.resolvedUrl(request, resolved.vars())))) {
                    refused = KeptValues.movesHost(used.keySet());
                }
                if (refused == null) {
                    refused = hosts.lineBreakRefusal(resolved);
                }
                Map<String, String> vars = resolved.vars();
                if (refused == null) {
                    refused = credentialRefusal(request, vars);
                }
                if (refused == null && !files.files().isEmpty()) {
                    // last of all: everything else that could stop this send has been settled
                    refused = fileRefusal(files.files(), snapshot, request, saidNo);
                }
                if (refused == null && signIn != null && signIn.ask() != null) {
                    // nothing can stop this send now but the person
                    refused = signInRefusal(signIn.ask(), agreedSignIns, saidNo);
                    if (refused == null) {
                        SwingUtilities.invokeLater(() -> landing.waiting(org.nmox.studio.apiclient.api.OAuth.waiting()));
                        org.nmox.studio.apiclient.api.OAuth.Brought brought =
                                org.nmox.studio.apiclient.api.OAuth.signIn(signIn.ask(), questions::openBrowser);
                        refused = brought == null ? Bundle.ApiClientTopComponent_cancelled() : brought.refusal();
                        if (refused == null) {
                            Map<String, KeptValues.One> all = new java.util.LinkedHashMap<>(used);
                            all.putAll(brought.values());
                            resolved = resolved.with(all);
                            redaction = resolved.redaction(request);
                        }
                    }
                }
                String refusal = refused;
                if (refusal != null) {
                    // 3.4: a teammate's clone has none of this person's
                    // tokens; sending anyway went out with no Authorization
                    // header and read as the API's fault. Refused, in words,
                    // and nothing is recorded — nothing was sent.
                    delivered = true;
                    SwingUtilities.invokeLater(() -> landing.refused(refusal, saidNo[0]));
                    return;
                }
                // the resolved-aware send: it refuses a missing secret itself
                // (the floor under the words above) and takes any secret's
                // value back out of a failure message before it is shown
                ApiClient.Outcome outcome = window.sender.apply(request, resolved, jar);
                redaction = resolved.redaction(request, outcome.cookies());
                ApiResponse response = outcome.response();
                List<TestRunner.Result> results = new java.util.ArrayList<>(TestRunner.run(request, response));
                results.addAll(kept.take(request, response, outcome.origin(), environmentId, snapshot.secrets()));
                // a login's own answer has the token in it: Explain holds it back like any other
                // and so are the ones beside it that no Keep row names, a refresh token for one
                Map<String, String> given = new java.util.LinkedHashMap<>(response.status() >= 400 ? Map.of()
                        : KeptValues.credentials(kept.of(environmentId), request));
                if (request.sendsSignIn() || !given.isEmpty()) {
                    org.nmox.studio.apiclient.api.OAuth.credentials(response.body()).forEach(given::putIfAbsent);
                }
                redaction = resolved.redaction(request, outcome.cookies(), given);
                // the pretty re-parse belongs HERE: on the EDT it froze
                // the paint thread for megabyte bodies (ledger 52a)
                String display = response.reached()
                        ? WorkspaceIO.prettyForDisplay(response.body()) : null;
                // what Explain may send on: here, where the values are known
                org.nmox.studio.apiclient.api.SecretRedaction.Disclosable disclosable =
                        redaction.disclosable(response);
                // a redirect that was not followed: say why, and where it
                // pointed. A server wrote that URL and may have put the
                // request's own secret in it, so it is redacted first.
                String notFollowed = redirectStopped(outcome, redaction);
                java.util.List<String> besides = new java.util.ArrayList<>();
                if (outcome.hops() > 0) {
                    besides.add(Bundle.ApiClientTopComponent_redirectsFollowed(outcome.hops()));
                }
                if (!outcome.cookies().values().isEmpty()) {
                    besides.add(Bundle.ApiClientTopComponent_cookiesSent(outcome.cookies().values().size()));
                }
                String followed = besides.isEmpty() ? null : besides(besides,
                        !java.awt.ComponentOrientation.getOrientation(java.util.Locale.getDefault()).isLeftToRight());
                delivered = true;
                SwingUtilities.invokeLater(() -> {
                    window.session.refresh();
                    landing.answered(new Answer(request, response, results,
                            display, followed, disclosable, notFollowed));
                });
            } catch (RuntimeException ex) {
                // neither the strip nor the log may carry a secret's value
                // that an exception happened to quote
                failure = redaction.text(String.valueOf(ex.getMessage()));
                java.util.logging.Logger.getLogger(ApiClientTopComponent.class.getName())
                        .log(java.util.logging.Level.WARNING, "API send worker failed", redaction.throwable(ex));
            } finally {
                if (!delivered) {
                    // a throwing worker must never leave Send dead and the
                    // status stuck on "Sending…" until restart
                    String message = Bundle.ApiClientTopComponent_sendFailed(failure);
                    SwingUtilities.invokeLater(() -> landing.broke(request, message));
                }
            }
        });
    }

    /**
     * The strip's notes in a row. In a right-to-left language each is
     * isolated: two Hebrew sentences with a dot between them are one run to
     * the bidi algorithm, and the first one's number came out at its far end.
     */
    static String besides(java.util.List<String> notes, boolean rightToLeft) {
        return notes.stream().map(n -> rightToLeft ? "\u2068" + n + "\u2069" : n)
                .collect(java.util.stream.Collectors.joining("  ·  "));
    }

    static boolean blank(String text) {
        return text == null || text.isBlank();
    }

    /** What a server wrote, for one line: no control characters, and an end. Redacted BEFORE it is cut. */
    private static String shortened(String text) {
        String line = text.replaceAll("\\p{Cntrl}+", " ");
        String cut = org.nmox.studio.apiclient.api.ResponseDisclosure.cap(line, 300);
        return cut.length() < line.length() ? cut + "…" : cut;
    }

    /**
     * The strip's words for a redirect that was not followed, or null. The
     * rule is {@code ApiClient.exchange}'s, one for every request; this
     * says which part of it stopped this one.
     */
    static String redirectStopped(ApiClient.Outcome outcome,
            org.nmox.studio.apiclient.api.SecretRedaction redaction) {
        if (outcome.stop() == ApiClient.Stop.NONE || outcome.pointedTo() == null) {
            return null;
        }
        int status = outcome.response().status();
        String to = shortened(redaction.text(outcome.pointedTo()));
        return switch (outcome.stop()) {
            case CREDENTIAL -> Bundle.ApiClientTopComponent_redirectCredential(status, to);
            // the header's name is the request's own text; a variable in it was filled in, so it is searched too
            case HEADER -> Bundle.ApiClientTopComponent_redirectHeader(status, to,
                    redaction.text(String.valueOf(outcome.header())));
            case BODY -> Bundle.ApiClientTopComponent_redirectBody(status, to);
            case CLEARTEXT -> Bundle.ApiClientTopComponent_redirectCleartext(status, to);
            case TOO_MANY -> Bundle.ApiClientTopComponent_redirectTooMany(status, to, ApiClient.MAX_HOPS);
            case SCHEME -> Bundle.ApiClientTopComponent_redirectScheme(status, to);
            case UNREADABLE -> Bundle.ApiClientTopComponent_redirectUnreadable(status, to);
            case NONE -> null;
        };
    }

    /**
     * Send worker: the question goes to the EDT and the worker waits for
     * the answer, with nothing dialled and no keychain lane held. A wait
     * that is cancelled (the Send button reads Cancel meanwhile) or breaks
     * is a no.
     */
    private SecretHosts.Answer askHost(SecretHosts.Ask ask) {
        return askAndWait(() -> questions.host(ask));
    }

    private static SecretHosts.Answer askAndWait(java.util.function.Supplier<SecretHosts.Answer> question) {
        SecretHosts.Answer[] answer = {SecretHosts.Answer.DONT};
        try {
            SwingUtilities.invokeAndWait(() -> answer[0] = question.get());
        } catch (InterruptedException cancelled) {
            Thread.currentThread().interrupt();
            return SecretHosts.Answer.DONT;
        } catch (java.lang.reflect.InvocationTargetException broken) {
            return SecretHosts.Answer.DONT;
        }
        return answer[0];
    }

    /**
     * Send worker. Why the form's files stay here, or null when they go: each
     * has been agreed to for this address, now or before, and only then is
     * a row given its file ({@code FormFiles.attach}).
     */
    private String fileRefusal(List<org.nmox.studio.apiclient.api.FormFiles.One> files,
            org.nmox.studio.apiclient.api.SecretVariables.Snapshot snapshot, Request request, boolean[] saidNo) {
        File dir = snapshot.workspaceDir();
        String origin = SecretHosts.originNow(snapshot, request);
        if (origin == null) {
            return org.nmox.studio.apiclient.api.FormFiles.noOrigin();
        }
        var ask = new org.nmox.studio.apiclient.api.FormFiles.Ask(origin,
                org.nmox.studio.apiclient.api.FormFiles.unasked(dir, files, origin));
        if (!ask.files().isEmpty()) {
            SecretHosts.Answer answer = askAndWait(() -> questions.files(ask));
            if (answer != SecretHosts.Answer.SEND) {
                saidNo[0] = answer == SecretHosts.Answer.DONT;
                return saidNo[0] ? org.nmox.studio.apiclient.api.FormFiles.declined(ask)
                        : org.nmox.studio.apiclient.api.FormFiles.nobody(ask);
            }
            org.nmox.studio.apiclient.api.FormFiles.allow(dir, ask.files(), origin);
        }
        return org.nmox.studio.apiclient.api.FormFiles.attach(request, dir, files);
    }

    static boolean browse(String url) {
        try {
            if (java.awt.Desktop.isDesktopSupported()
                    && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.BROWSE)) {
                java.awt.Desktop.getDesktop().browse(java.net.URI.create(url));
                return true;
            }
        } catch (java.io.IOException | RuntimeException none) {
            java.util.logging.Logger.getLogger(ApiClientTopComponent.class.getName()).log(
                    java.util.logging.Level.INFO, "no browser opened: {0}", none.getClass().getName());
        }
        return false;
    }

    /** Send worker. What stands in the way of a sign-in before anybody is asked, or null for a request that is not one. */
    private static org.nmox.studio.apiclient.api.OAuth.Checked signInCheck(
            org.nmox.studio.apiclient.api.SecretVariables.Snapshot snapshot, Request request) {
        java.util.Set<String> known = new java.util.HashSet<>(snapshot.plain().keySet());
        known.addAll(snapshot.secrets());
        known.addAll(snapshot.kept());
        return org.nmox.studio.apiclient.api.OAuth.check(request, snapshot.plain(), known,
                ApiClient.resolvedUrl(request, SecretHosts.standIns(snapshot)));
    }

    /** Send worker. Why no browser is opened, or null: this very sign-in was agreed to, now or since the project was opened. */
    private String signInRefusal(org.nmox.studio.apiclient.api.OAuth.Ask ask,
            java.util.Set<org.nmox.studio.apiclient.api.OAuth.Ask> agreed, boolean[] saidNo) {
        if (agreed.contains(ask)) {
            return null;
        }
        SecretHosts.Answer answer = askAndWait(() -> questions.signIn(ask));
        if (answer != SecretHosts.Answer.SEND) {
            saidNo[0] = answer == SecretHosts.Answer.DONT;
            return saidNo[0] ? org.nmox.studio.apiclient.api.OAuth.declined(ask) : org.nmox.studio.apiclient.api.OAuth.nobody();
        }
        agreed.add(ask);
        return null;
    }

    /** Why a value kept from an answer may not stand where the request has it, or null. */
    private static String keptMisplaced(org.nmox.studio.apiclient.api.SecretVariables.Snapshot snapshot,
            Request request, Map<String, KeptValues.One> used) {
        List<String> inAddress = SecretHosts.inAddress(snapshot, request, used.keySet());
        if (!inAddress.isEmpty()) {
            return KeptValues.inAddress(inAddress);
        }
        List<String> inName = org.nmox.studio.apiclient.api.SecretVariables.inHeaderNames(request, used.keySet());
        if (!inName.isEmpty()) {
            return KeptValues.inHeaderName(inName);
        }
        // the values themselves, every secret still a stand-in: does the URL go where it is written to go?
        String written = SecretHosts.originNow(snapshot, request);
        if (written == null) {
            return null; // said by what comes next
        }
        for (Map.Entry<String, KeptValues.One> e : used.entrySet()) {
            Map<String, String> vars = SecretHosts.standIns(snapshot);
            vars.put(e.getKey(), e.getValue().value());
            String url = ApiClient.resolvedUrl(request, vars);
            if (!SecretHosts.readable(url)) {
                return KeptValues.notUrl(List.of(e.getKey()));
            }
            if (!written.equals(org.nmox.studio.apiclient.api.SecretLedger.originOf(url))) {
                return KeptValues.movesHost(java.util.Set.of(e.getKey()));
            }
        }
        return null;
    }

    /** Send worker. Why the values kept from answers stay here, or null when they go. */
    private String keptRefusal(KeptValues kept, Map<String, KeptValues.One> used,
            org.nmox.studio.apiclient.api.SecretVariables.Snapshot snapshot, Request request, boolean[] saidNo) {
        if (used.isEmpty()) {
            return null;
        }
        String origin = SecretHosts.originNow(snapshot, request);
        if (origin == null) {
            return KeptValues.noOrigin();
        }
        KeptValues.Ask ask = kept.unasked(used, snapshot.environmentId(), origin);
        if (!ask.from().isEmpty()) {
            SecretHosts.Answer answer = askAndWait(() -> questions.kept(ask));
            if (answer != SecretHosts.Answer.SEND) {
                saidNo[0] = answer == SecretHosts.Answer.DONT;
                return saidNo[0] ? KeptValues.declined(ask) : KeptValues.nobody(ask);
            }
            kept.allow(ask, snapshot.environmentId());
        }
        return null;
    }

    /**
     * Why a send is refused for its secret variables, or null when it is
     * not: the request names a secret that has no value on this machine (a
     * teammate's clone, a second checkout, a value never set). It used to
     * be impossible to say, because a variable was always in the file; now
     * the alternative to refusing would be sending {@code {{api_key}}}
     * itself, or nothing, to a server.
     */
    static String secretRefusal(org.nmox.studio.apiclient.api.SecretVariables.Resolved resolved) {
        return resolved.missing().isEmpty() ? null : Bundle.ApiClientTopComponent_secretMissing(
                org.nmox.studio.apiclient.api.SecretVariables.braced(resolved.missing()));
    }

    /**
     * Why a request may not be sent as it stands, or null when it may
     * (3.4). Pure over the request after its token was looked up, so the
     * words are tested without a window.
     */
    static String credentialRefusal(Request request) {
        return credentialRefusal(request, Map.of());
    }

    /** The same, with the active environment's variables resolved (3.4). */
    static String credentialRefusal(Request request, Map<String, String> vars) {
        String scheme = request.authType == AuthType.BASIC ? "Basic" : "Bearer";
        return switch (ApiClient.credential(request, vars)) {
            case PRESENT -> null;
            case MISSING -> Bundle.ApiClientTopComponent_tokenMissing(scheme);
            case EMPTY -> Bundle.ApiClientTopComponent_tokenEmpty(scheme);
            case NO_COLON -> Bundle.ApiClientTopComponent_basicNoColon();
            case HEADER_EMPTY -> Bundle.ApiClientTopComponent_authHeaderEmpty();
            case UNKNOWN_TYPE -> Bundle.ApiClientTopComponent_authUnknown(request.foreignAuthType);
        };
    }
}
