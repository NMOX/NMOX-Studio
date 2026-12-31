package org.nmox.studio.rack.engine;

import java.io.IOException;
import java.net.ConnectException;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.util.Optional;
import java.util.prefs.Preferences;
import org.json.JSONObject;
import org.nmox.studio.rack.engine.KvasirProvider.Depth;
import org.openide.util.NbBundle.Messages;
import org.openide.util.NbPreferences;

/**
 * The settings of {@link KvasirProvider#LOCAL}, a model server the user
 * names, and the sentences it speaks when it cannot be asked.
 *
 * <p><b>Where the settings live.</b> In this install's preferences, never
 * in a project file: the address ({@code kvasir.local.url}, stored
 * normalised) and the two model names
 * ({@code kvasir.model.local.fast|deep}). A model name is free text here,
 * because a local server's ids are not URL-safe ({@code qwen2.5-coder:7b},
 * {@code lmstudio-community/…}); it is safe anyway, because it only ever
 * rides the JSON body, never a URL. DEEP falls back to FAST's name.
 *
 * <p><b>Every stored value is read through its law again.</b> A preference
 * is a file a person can edit, so {@link #endpoint()} parses the stored
 * address with {@link KvasirEndpoint} on every read and {@link #model}
 * re-checks the name: an address that was edited into plain http to
 * another machine is refused at the send, not trusted because it was once
 * saved.
 *
 * <p><b>The key is bound to the server it was typed for.</b> Saving a key
 * records the {@code host:port} it was saved under
 * ({@code kvasir.local.key.host}); when the address later names a
 * different one, the stored key is not sent there. A key for a company
 * gateway must not follow a changed address to another host.
 */
@Messages({
    "KvasirLocal_label=Your own model (OpenAI-compatible)",
    "KvasirLocal_notSet=No model server is set. Press KEY… on the KVASIR device and give its address and a model name.",
    "KvasirLocal_modelBlank=Name the model your server should use, exactly as the server lists it.",
    "KvasirLocal_modelBad=A model name is one line of at most 200 characters.",
    "# {0} - host:port",
    "KvasirLocal_refused=Nothing is listening at {0}. Is your model server running?",
    "# {0} - host name",
    "KvasirLocal_unresolved=The name {0} does not resolve to an address.",
    "# {0} - host:port",
    "KvasirLocal_tooSlow=The model at {0} took too long to answer. A model on your own machine can take a while to load: try again, or name a smaller model.",
    "# {0} - host:port",
    "KvasirLocal_tls=No trusted HTTPS connection could be made to {0}. Its certificate is not one this app trusts.",
    "# {0} - host:port",
    "# {1} - the Java exception's class name",
    "KvasirLocal_unreachable=Cannot reach {0} ({1}).",
    "# {0} - host:port",
    "KvasirLocal_redirect=The server at {0} answered with a redirect, and KVASIR does not follow one to another address. Type the address the model server itself answers at.",
    "# {0} - host:port",
    "# {1} - the model name that was asked for",
    "# {2} - /v1",
    "KvasirLocal_notFound=The server at {0} answered 404 (not found) when asked for the model {1}. Check the model name, and that the address ends where the API of the server begins, usually {2}.",
    "# {0} - host:port",
    "# {1} - the HTTP status",
    "KvasirLocal_keyRefused=The server at {0} refused the key (HTTP {1}).",
    "# {0} - host:port",
    "# {1} - the HTTP status",
    "KvasirLocal_keyWanted=The server at {0} asked for a key (HTTP {1}) and none is stored for it. Press KEY… on the KVASIR device to add one.",
    "# {0} - host:port",
    "# {1} - the HTTP status",
    "KvasirLocal_status=The server at {0} answered HTTP {1}.",
    "# {0} - the error message of the server, in its own words",
    "KvasirLocal_serverSaid=The server said: {0}",
    "# {0} - host:port",
    "# {1} - the model that answered",
    "KvasirLocal_testOk=The server at {0} answered as the model {1}.",
    "# {0} - host:port",
    "KvasirLocal_testNotChat=The server at {0} answered, but not the way an OpenAI-compatible chat endpoint does. Check the path of the address.",
    "KvasirLocal_keyUnsendable=The key holds a character an HTTP header cannot carry: a space in the middle, or one that is not plain ASCII (often invisible, pasted from a web page). Type or paste the key again.",
    "# {0} - the most tokens this app asks for, as a number already formatted for the reader",
    "KvasirLocal_thinkingOnly=The model spent its whole answer thinking and never answered. This app asks for at most {0} tokens for an answer, thinking included. Name a model that answers directly, or turn its thinking off on the server.",
    "# {0} - the size limit in megabytes, a whole number",
    "KvasirLocal_answerTooLong=The answer was longer than {0} MB, the most this app reads, so none of it is shown.",
    "# {0} - host:port",
    "KvasirLocal_stopped=Stopped. The connection to {0} was closed.",
    "KvasirLocal_stoppedUnsent=Stopped. Nothing was sent.",
    "# {0} - host:port",
    "KvasirLocal_tlsNotHttps=The server at {0} did not answer in HTTPS. If it speaks plain http, write http:// (allowed only on this machine).",
    "# {0} - host:port",
    "KvasirLocal_tlsName=The certificate of the server at {0} was issued for another name. Type the address with the name the certificate carries.",
    "# {0} - host:port",
    "# {1} - the reason in the words of the Java runtime, which are English",
    "KvasirLocal_tlsOther=No HTTPS connection could be made to {0}: {1}",
    "# {0} - host:port",
    "KvasirLocal_answeredBy=This answer came from the server at {0}, the address in force when the question was asked. The address has been changed since."
})
public final class KvasirLocal {

    /** The preference holding the address, normalised by {@link KvasirEndpoint}. */
    static final String URL_PREF = "kvasir.local.url";
    /** The server the stored key was saved for: scheme, host and port (the name predates the scheme). */
    static final String KEY_HOST_PREF = "kvasir.local.key.host";
    /** A model name's length cap: far past any real id, far short of a pasted file. */
    public static final int MAX_MODEL_CHARS = 200;
    /** A server's own error message is quoted up to this many characters. */
    static final int MAX_SAID_CHARS = 300;

    /**
     * How long a question may take IN ALL, in seconds: from the request
     * leaving to the last byte of the answer read. One deadline, not one
     * for the headers and another for the body. The hosted providers get
     * 30; a model on a laptop does not answer in 30. The request is not
     * streamed, so nothing arrives until the WHOLE answer has been
     * generated: a cold start first loads the weights (tens of seconds for
     * a model of several gigabytes), and a long answer at ten to twenty
     * tokens a second takes minutes on its own. Five minutes covers both
     * for FAST and DEEP alike (the depth is only which of the user's two
     * names is asked, so neither can be assumed quicker), and is a bound a
     * person can be told: past it the device says the model took too long,
     * and before it a second press of EXPLAIN stops the ask.
     */
    public static final int TIMEOUT_SECONDS = 300;

    /**
     * How long Test Connection waits in all. A test that outlasts a
     * person's patience is not a test: thirty seconds lets a small model
     * load and say one word. A model too large to load in that time fails
     * the test with "took too long" and may still answer a real ask.
     */
    public static final int TEST_TIMEOUT_SECONDS = 30;

    private KvasirLocal() {
    }

    // ---- reading ----------------------------------------------------------

    /**
     * The address as text; empty when none was ever saved. Inside an ask it
     * is the address the ask was opened with ({@link KvasirPin}).
     */
    public static String url() {
        KvasirPin pin = KvasirPin.held();
        return pin != null ? pin.localUrl() : storedUrl();
    }

    /** The address as stored this instant, pin or no pin. */
    static String storedUrl() {
        return node().get(URL_PREF, "").strip();
    }

    /** Scheme, host and port of the address as stored this instant; empty when it is not valid. */
    static String storedScope() {
        KvasirEndpoint.Verdict v = KvasirEndpoint.parse(storedUrl());
        return v.ok() ? v.endpoint().scope() : "";
    }

    /** The stored address read through the URL law, now. */
    public static KvasirEndpoint.Verdict endpoint() {
        return KvasirEndpoint.parse(url());
    }

    /** {@code host:port} of the stored address; empty when there is no valid one. */
    public static String authority() {
        KvasirEndpoint.Verdict v = endpoint();
        return v.ok() ? v.endpoint().authority() : "";
    }

    /**
     * Scheme, host and port of the stored address
     * ({@link KvasirEndpoint#scope()}): what a consent and a stored key
     * are bound to. Empty when there is no valid address.
     */
    public static String scope() {
        KvasirEndpoint.Verdict v = endpoint();
        return v.ok() ? v.endpoint().scope() : "";
    }

    /**
     * A scope as it was stored before the scheme was part of it
     * ({@code host:port}), read ONCE as the scheme of the address in force:
     * the scope of {@code now} when that address is the {@code host:port}
     * the old value names, and nothing otherwise. A value that cannot be
     * given a scheme is not guessed at; the caller forgets it, which costs
     * one more yes or one more press of KEY…, and sends nothing anywhere it
     * was not agreed to. A value that already carries a scheme comes back
     * as it is.
     */
    public static String withScheme(String kept, KvasirEndpoint.Verdict now) {
        if (kept == null || kept.isEmpty() || kept.contains("://")) {
            return kept == null ? "" : kept;
        }
        return now != null && now.ok() && now.endpoint().authority().equals(kept)
                ? now.endpoint().scope() : "";
    }

    /** True when the stored address is valid and is an address on this machine. */
    public static boolean onThisMachine() {
        KvasirEndpoint.Verdict v = endpoint();
        return v.ok() && v.endpoint().onThisMachine();
    }

    /** The model name as stored for a depth; empty when none (no DEEP fallback). */
    public static String storedModel(Depth depth) {
        KvasirPin pin = KvasirPin.held();
        return pin != null ? cleanModel(pin.localModel(depth)).orElse("") : storedModelNow(depth);
    }

    /** The model name as stored this instant, pin or no pin. */
    static String storedModelNow(Depth depth) {
        return cleanModel(node().get(KvasirProvider.LOCAL.modelPref(depth), "")).orElse("");
    }

    /** The model name a depth asks for: DEEP's own, else FAST's; empty when none is named. */
    public static String model(Depth depth) {
        String own = storedModel(depth);
        return own.isEmpty() && depth == Depth.DEEP ? storedModel(Depth.FAST) : own;
    }

    /**
     * A model name fit to send: stripped, one line, 1 to
     * {@value #MAX_MODEL_CHARS} characters, no control characters. Anything
     * else is empty. Slashes, colons, quotes and spaces are all fine: the
     * name travels as a JSON string and nowhere else.
     */
    public static Optional<String> cleanModel(String typed) {
        String name = typed == null ? "" : typed.strip();
        if (name.isEmpty() || name.length() > MAX_MODEL_CHARS
                || name.chars().anyMatch(Character::isISOControl)) {
            return Optional.empty();
        }
        return Optional.of(name);
    }

    /**
     * Why the server cannot be asked right now, as a sentence, or empty when
     * it can: no address, an address the law refuses, or no model name.
     */
    public static Optional<String> notReady() {
        return switch (setup()) {
            case READY -> Optional.empty();
            case NOT_SET -> Optional.of(Bundle.KvasirLocal_notSet());
            case ADDRESS_REFUSED -> Optional.of(endpoint().sentence());
            case NO_MODEL -> Optional.of(Bundle.KvasirLocal_modelBlank());
        };
    }

    /** Which of the things an ask needs is missing, for a face with room for a few words only. */
    public enum Setup {
        /** An address the law accepts and a model name. */
        READY,
        /** No address was ever saved. */
        NOT_SET,
        /** An address is stored and the URL law refuses it. */
        ADDRESS_REFUSED,
        /** The address is fine; no model is named. */
        NO_MODEL
    }

    /** What {@link #notReady()} is about, as a kind. */
    public static Setup setup() {
        if (url().isEmpty()) {
            return Setup.NOT_SET;
        }
        if (!endpoint().ok()) {
            return Setup.ADDRESS_REFUSED;
        }
        return model(Depth.FAST).isEmpty() ? Setup.NO_MODEL : Setup.READY;
    }

    // ---- the key as a header ----------------------------------------------

    /**
     * Why a key cannot be sent, as a sentence, or empty when it can (a
     * blank key is "no key", which is not this method's business). Every
     * provider's key rides an HTTP header, and the JDK refuses a header
     * value holding a character above U+00FF with an
     * {@code IllegalArgumentException} whose message QUOTES THE VALUE: a
     * key with a zero-width space pasted from a web page put itself into
     * the log and the exception balloon that way. So the key is asked here
     * first, when it is typed and again before every send: visible ASCII
     * only, edges trimmed. The sentence never repeats the key.
     */
    public static Optional<String> keyRefusal(char[] key) {
        return sendableKey(key) == null
                ? Optional.of(Bundle.KvasirLocal_keyUnsendable()) : Optional.empty();
    }

    /**
     * The key as a header may carry it: trimmed, and null when any
     * character left is not visible ASCII. Empty for no key.
     */
    public static String sendableKey(char[] key) {
        if (key == null) {
            return "";
        }
        int from = 0;
        int to = key.length;
        while (from < to && key[from] <= ' ') {
            from++;
        }
        while (to > from && key[to - 1] <= ' ') {
            to--;
        }
        for (int i = from; i < to; i++) {
            if (key[i] < 0x21 || key[i] > 0x7E) {
                return null;
            }
        }
        return new String(key, from, to - from);
    }

    /** The sentence for a key no header can carry. It never repeats the key. */
    public static String keyUnsendable() {
        return Bundle.KvasirLocal_keyUnsendable();
    }

    /**
     * The sentence for an answer that was all thinking. It used to advise
     * raising the token limit on the server, when the limit in force is the
     * one this app sends with every question ({@code max_tokens}); the
     * number is read from that constant, so the sentence cannot go stale.
     */
    static String thinkingOnly() {
        return Bundle.KvasirLocal_thinkingOnly(
                java.text.NumberFormat.getIntegerInstance().format(KvasirProvider.OUTPUT_TOKENS));
    }

    /** The sentence for an answer longer than the client reads; nothing of a cut answer is shown. */
    static String answerTooLong() {
        return Bundle.KvasirLocal_answerTooLong(
                org.nmox.studio.core.http.HttpBodies.DEFAULT_CAP_BYTES / (1024 * 1024));
    }

    /** The sentence for an ask its user stopped. */
    static String stopped(KvasirEndpoint at) {
        return Bundle.KvasirLocal_stopped(at.authority());
    }

    /** The sentence for an ask stopped before anything was sent: no connection was opened, so none is said to be closed. */
    static String stoppedUnsent() {
        return Bundle.KvasirLocal_stoppedUnsent();
    }

    /** The sentence for an ask that ran out its whole deadline. */
    static String tooSlow(KvasirEndpoint at) {
        return Bundle.KvasirLocal_tooSlow(at.authority());
    }

    /** The note under an answer from a server that is no longer the one stored. */
    static String answeredBy(String authority) {
        return Bundle.KvasirLocal_answeredBy(authority);
    }

    // ---- writing ----------------------------------------------------------

    /**
     * What is wrong with what was typed, as a sentence, or empty when it
     * may be saved. Pure, so a dialog asks it on every keystroke. A blank
     * DEEP name is fine (it means FAST's).
     */
    public static Optional<String> refusal(String typedUrl, String typedFast, String typedDeep) {
        KvasirEndpoint.Verdict v = KvasirEndpoint.parse(typedUrl);
        if (!v.ok()) {
            return Optional.of(v.sentence());
        }
        if (typedFast == null || typedFast.isBlank()) {
            return Optional.of(Bundle.KvasirLocal_modelBlank());
        }
        if (cleanModel(typedFast).isEmpty()) {
            return Optional.of(Bundle.KvasirLocal_modelBad());
        }
        boolean deepTyped = typedDeep != null && !typedDeep.isBlank();
        return deepTyped && cleanModel(typedDeep).isEmpty()
                ? Optional.of(Bundle.KvasirLocal_modelBad()) : Optional.empty();
    }

    /**
     * Saves the three settings, all or none: a refusal is returned as its
     * sentence and nothing is written. Preferences only, so it is safe on
     * the paint thread.
     */
    public static Optional<String> save(String typedUrl, String typedFast, String typedDeep) {
        Optional<String> why = refusal(typedUrl, typedFast, typedDeep);
        if (why.isPresent()) {
            return why;
        }
        Preferences node = node();
        node.put(URL_PREF, KvasirEndpoint.parse(typedUrl).endpoint().normalised());
        node.put(KvasirProvider.LOCAL.modelPref(Depth.FAST), cleanModel(typedFast).orElseThrow());
        Optional<String> deep = cleanModel(typedDeep);
        if (deep.isPresent()) {
            node.put(KvasirProvider.LOCAL.modelPref(Depth.DEEP), deep.get());
        } else {
            node.remove(KvasirProvider.LOCAL.modelPref(Depth.DEEP));
        }
        return Optional.empty();
    }

    /**
     * Saves only the settings that are handed over; {@code null} means
     * "leave what is stored". All or none: what would be stored afterwards
     * (each typed value, or the stored one where none was handed over) is
     * read through the same law as {@link #save}, and a refusal writes
     * nothing. A dialog uses it to write what the person changed THERE and
     * nothing else: a field it merely showed may have been changed
     * elsewhere since, and writing the shown value back would undo that.
     */
    public static Optional<String> saveChanged(String typedUrl, String typedFast, String typedDeep) {
        Preferences node = node();
        String url = typedUrl != null ? typedUrl : storedUrl();
        String fast = typedFast != null ? typedFast : node.get(KvasirProvider.LOCAL.modelPref(Depth.FAST), "");
        String deep = typedDeep != null ? typedDeep : node.get(KvasirProvider.LOCAL.modelPref(Depth.DEEP), "");
        Optional<String> why = refusal(url, fast, deep);
        if (why.isPresent()) {
            return why;
        }
        if (typedUrl != null) {
            node.put(URL_PREF, KvasirEndpoint.parse(typedUrl).endpoint().normalised());
        }
        if (typedFast != null) {
            node.put(KvasirProvider.LOCAL.modelPref(Depth.FAST), cleanModel(typedFast).orElseThrow());
        }
        if (typedDeep != null) {
            Optional<String> cleanDeep = cleanModel(typedDeep);
            if (cleanDeep.isPresent()) {
                node.put(KvasirProvider.LOCAL.modelPref(Depth.DEEP), cleanDeep.get());
            } else {
                node.remove(KvasirProvider.LOCAL.modelPref(Depth.DEEP));
            }
        }
        return Optional.empty();
    }

    // ---- the key's binding ------------------------------------------------

    /**
     * The server the stored key was saved for, as scheme, host and port
     * ({@link KvasirEndpoint#scope()}); empty when no key was saved. A
     * value stored before the scheme was part of it is migrated here, once
     * ({@link #withScheme}), against the address as stored this instant:
     * that is the address the key was saved beside.
     */
    public static String keyHost() {
        String here = thisSession;
        if (here != null) {
            return here;
        }
        String kept = node().get(KEY_HOST_PREF, "");
        if (kept.isEmpty() || kept.contains("://")) {
            return kept;
        }
        String read = withScheme(kept, KvasirEndpoint.parse(storedUrl()));
        bindKeyTo(read);
        return read;
    }

    /**
     * True when a key was saved for exactly this server: scheme, host and
     * port. Asked of a preference, never of the keychain, so it is safe on
     * the paint thread and cannot raise an unlock prompt.
     */
    public static boolean keyIsFor(String scope) {
        return scope != null && !scope.isEmpty() && scope.equals(keyHost());
    }

    /** Records which server ({@link KvasirEndpoint#scope()}) the key being saved belongs to. */
    public static void bindKeyTo(String scope) {
        thisSession = null;
        if (scope == null || scope.isEmpty()) {
            node().remove(KEY_HOST_PREF);
        } else {
            node().put(KEY_HOST_PREF, scope);
        }
    }

    /**
     * The same for a key the keychain did not take, which is held in memory:
     * nothing is written down, so after a restart no key is bound at all.
     */
    public static void bindForThisSession(String scope) {
        bindKeyTo("");
        thisSession = scope;
    }

    /** True while the bound key is the one in memory, and what the keychain holds is another server's. */
    public static boolean boundForThisSession() {
        return thisSession != null;
    }

    private static volatile String thisSession;

    // ---- the sentences of a failed send -----------------------------------

    /** The label of the provider, in the reader's language. */
    static String label() {
        return Bundle.KvasirLocal_label();
    }

    /**
     * The sentence for a request that never got an answer. Pure: the
     * exception's own message is never used, only its type, because a
     * transport message can echo a header.
     */
    static String unreachable(KvasirEndpoint at, IOException failed) {
        return unreachable(at, failed, "");
    }

    /**
     * As above, for a send that carried {@code secret} (the key): a failed
     * HTTPS handshake is the one failure whose own words are shown, with
     * the key taken out of them.
     */
    static String unreachable(KvasirEndpoint at, IOException failed, String secret) {
        String where = at.authority();
        if (failed instanceof HttpConnectTimeoutException) {
            return Bundle.KvasirLocal_unreachable(where, failed.getClass().getSimpleName());
        }
        if (failed instanceof HttpTimeoutException) {
            return Bundle.KvasirLocal_tooSlow(where);
        }
        if (failed instanceof ConnectException) {
            for (Throwable t = failed.getCause(); t != null; t = t.getCause()) {
                if (t instanceof java.nio.channels.UnresolvedAddressException) {
                    return Bundle.KvasirLocal_unresolved(at.host());
                }
            }
            return Bundle.KvasirLocal_refused(where);
        }
        if (failed instanceof javax.net.ssl.SSLException) {
            return tlsFailure(where, failed, secret);
        }
        return Bundle.KvasirLocal_unreachable(where, failed.getClass().getSimpleName());
    }

    /**
     * Which of four things a failed HTTPS connection was. Every one of them
     * used to read "its certificate is not one this app trusts", including
     * https typed against a server that speaks plain http, where no
     * certificate was involved at all. The shapes are the JDK's, measured
     * on JDK 25 (2026-12-23):
     * <ul>
     * <li>an answer that is not TLS: {@code SSLException} "Unrecognized SSL
     * message, plaintext connection?" (or "Unsupported or unrecognized SSL
     * message");</li>
     * <li>a certificate with no path to a trusted root: a
     * {@code CertPathBuilderException} or {@code CertPathValidatorException}
     * in the cause chain;</li>
     * <li>a trusted certificate for another name: a bare
     * {@code CertificateException} "No subject alternative … matching …" or
     * "No name matching …";</li>
     * <li>anything else (the server hung up, no protocol in common), told
     * in the runtime's own words, bounded and with the key taken out.</li>
     * </ul>
     */
    private static String tlsFailure(String where, IOException failed, String secret) {
        boolean notTls = false;
        boolean noPath = false;
        boolean otherName = false;
        boolean certificate = false;
        int depth = 0;
        for (Throwable t = failed; t != null && depth < 12; t = t.getCause(), depth++) {
            String said = t.getMessage() == null ? "" : t.getMessage();
            if (said.contains("nrecognized SSL message") || said.contains("plaintext connection")) {
                notTls = true;
            }
            if (t instanceof java.security.cert.CertPathBuilderException
                    || t instanceof java.security.cert.CertPathValidatorException) {
                noPath = true;
            }
            if (t instanceof java.security.cert.CertificateException) {
                certificate = true;
                if (said.startsWith("No subject alternative") || said.startsWith("No name matching")) {
                    otherName = true;
                }
            }
        }
        if (notTls) {
            return Bundle.KvasirLocal_tlsNotHttps(where);
        }
        if (noPath) {
            return Bundle.KvasirLocal_tls(where);
        }
        if (otherName) {
            return Bundle.KvasirLocal_tlsName(where);
        }
        if (certificate) {
            return Bundle.KvasirLocal_tls(where);
        }
        String own = failed.getMessage() == null ? "" : failed.getMessage();
        String reason = shown(failed.getClass().getSimpleName() + (own.isBlank() ? "" : ": " + own),
                secret, MAX_REASON_CHARS);
        return Bundle.KvasirLocal_tlsOther(where, reason);
    }

    /** The cap on a runtime's own reason inside a sentence. */
    static final int MAX_REASON_CHARS = 160;

    /**
     * Text that came from outside this app (a server's error message, the
     * runtime's reason for a failed handshake) made fit to show: the key
     * taken out, every control character and every character that
     * reorders or hides text removed, on one line, capped. A server could
     * otherwise send an escape sequence to a terminal the text is later
     * pasted into, or U+202E to make a sentence read backwards.
     */
    static String shown(String raw, String secret, int cap) {
        String text = raw == null ? "" : raw;
        if (secret != null && !secret.isEmpty()) {
            text = text.replace(secret, "\u2026");
        }
        StringBuilder kept = new StringBuilder(Math.min(text.length(), cap + 16));
        boolean space = false;
        for (int i = 0; i < text.length() && kept.length() <= cap; i++) {
            char c = text.charAt(i);
            if (Character.isWhitespace(c) || c == '\u00a0' || c == '\u2028' || c == '\u2029') {
                space = kept.length() > 0;
                continue;
            }
            if (Character.isISOControl(c) || isDirectionControl(c)) {
                continue;
            }
            if (space) {
                kept.append(' ');
                space = false;
            }
            kept.append(c);
        }
        return kept.length() > cap
                ? KvasirClient.CodeQuestion.truncate(kept.toString(), cap) + "\u2026" : kept.toString();
    }

    /**
     * The bidi marks, embeddings, overrides and isolates, and the other
     * invisible format characters; not the two joiners (U+200C, U+200D),
     * which Persian, the Indic scripts and emoji sequences need to read
     * right.
     */
    private static boolean isDirectionControl(char c) {
        if (c == '\u200c' || c == '\u200d') {
            return false;
        }
        return c == '\u061c' || c == '\u200e' || c == '\u200f'
                || (c >= '\u202a' && c <= '\u202e')
                || (c >= '\u2066' && c <= '\u2069')
                || Character.getType(c) == Character.FORMAT;
    }

    /**
     * The sentence for an answer that is not a success, or empty for a 2xx.
     * {@code model} is the name that was asked for; {@code keySent} says
     * whether a key rode the request; {@code said} is the server's own
     * error message, already stripped of the key, or empty.
     */
    static Optional<String> statusRefusal(KvasirEndpoint at, int status, String model,
            boolean keySent, String said) {
        String where = at.authority();
        String code = Integer.toString(status);
        if (status >= 200 && status < 300) {
            // an error in a body that came with a success status is still
            // the server's refusal: same words, same cap, same key-strip as
            // one that came with a 4xx or 5xx
            return said == null || said.isBlank() ? Optional.empty()
                    : Optional.of(Bundle.KvasirLocal_status(where, code)
                            + " " + Bundle.KvasirLocal_serverSaid(said));
        }
        String sentence;
        if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
            // the redirects, and only they: 304 "not modified" and the rest
            // of the 3xx range send nobody anywhere and get the plain line
            return Optional.of(Bundle.KvasirLocal_redirect(where));
        } else if (status == 401 || status == 403) {
            sentence = keySent ? Bundle.KvasirLocal_keyRefused(where, code)
                    : Bundle.KvasirLocal_keyWanted(where, code);
        } else if (status == 404) {
            sentence = Bundle.KvasirLocal_notFound(where, model, "/v1");
        } else {
            sentence = Bundle.KvasirLocal_status(where, code);
        }
        return Optional.of(said == null || said.isBlank()
                ? sentence : sentence + " " + Bundle.KvasirLocal_serverSaid(said));
    }

    /**
     * The server's own error message out of an error body: the
     * {@code error.message} OpenAI-compatible servers answer with, or the
     * bare {@code error} string some answer with instead. Empty for
     * anything else (an HTML error page is not quoted). Capped, on one
     * line, and with {@code secret} removed if the server echoed it.
     */
    static String serverSaid(String body, String secret) {
        String said = "";
        try {
            JSONObject root = new JSONObject(body == null ? "" : body);
            Object error = root.opt("error");
            if (error instanceof JSONObject object) {
                said = object.optString("message", "");
            } else if (error instanceof String text) {
                said = text;
            }
        } catch (RuntimeException notJson) {
            return "";
        }
        return shown(said, secret, MAX_SAID_CHARS);
    }

    // ---- plumbing ---------------------------------------------------------

    /** Test hook: every local setting forgotten (the model names go with the provider's reset). */
    static void resetForTest() {
        node().remove(URL_PREF);
        node().remove(KEY_HOST_PREF);
    }

    /** Test hook: a stored value as a hand-edited preferences file would leave it. */
    static void storeRawForTest(String key, String value) {
        node().put(key, value);
    }

    private static Preferences node() {
        return NbPreferences.forModule(KvasirProvider.class);
    }
}
