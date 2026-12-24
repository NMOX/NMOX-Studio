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
    "KvasirLocal_testNotChat=The server at {0} answered, but not the way an OpenAI-compatible chat endpoint does. Check the path of the address."
})
public final class KvasirLocal {

    /** The preference holding the address, normalised by {@link KvasirEndpoint}. */
    static final String URL_PREF = "kvasir.local.url";
    /** The {@code host:port} the stored key was saved for. */
    static final String KEY_HOST_PREF = "kvasir.local.key.host";
    /** A model name's length cap: far past any real id, far short of a pasted file. */
    public static final int MAX_MODEL_CHARS = 200;
    /** A server's own error message is quoted up to this many characters. */
    static final int MAX_SAID_CHARS = 300;

    /**
     * How long a question may take, in seconds. The hosted providers get 30;
     * a model on a laptop does not answer in 30. The request is not
     * streamed, so the response headers arrive only when the WHOLE answer
     * has been generated: a cold start first loads the weights (tens of
     * seconds for a model of several gigabytes), and a long answer at ten
     * to twenty tokens a second takes minutes on its own. Five minutes
     * covers both for FAST and DEEP alike (the depth is only which of the
     * user's two names is asked, so neither can be assumed quicker), and is
     * still a bound: past it the device says the model took too long.
     */
    public static final int TIMEOUT_SECONDS = 300;

    /**
     * How long Test Connection waits. Long enough for a cold model to load
     * and say one word, short enough to still be a test.
     */
    public static final int TEST_TIMEOUT_SECONDS = 60;

    private KvasirLocal() {
    }

    // ---- reading ----------------------------------------------------------

    /** The stored address as text; empty when none was ever saved. */
    public static String url() {
        return node().get(URL_PREF, "").strip();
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

    /** True when the stored address is valid and is an address on this machine. */
    public static boolean onThisMachine() {
        KvasirEndpoint.Verdict v = endpoint();
        return v.ok() && v.endpoint().onThisMachine();
    }

    /** The model name as stored for a depth; empty when none (no DEEP fallback). */
    public static String storedModel(Depth depth) {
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
        if (url().isEmpty()) {
            return Optional.of(Bundle.KvasirLocal_notSet());
        }
        KvasirEndpoint.Verdict v = endpoint();
        if (!v.ok()) {
            return Optional.of(v.sentence());
        }
        return model(Depth.FAST).isEmpty()
                ? Optional.of(Bundle.KvasirLocal_modelBlank()) : Optional.empty();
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

    // ---- the key's binding ------------------------------------------------

    /** The {@code host:port} the stored key was saved for; empty when no key was saved. */
    public static String keyHost() {
        return node().get(KEY_HOST_PREF, "");
    }

    /**
     * True when a key was saved for exactly this {@code host:port}. Asked
     * of a preference, never of the keychain, so it is safe on the paint
     * thread and cannot raise an unlock prompt.
     */
    public static boolean keyIsFor(String authority) {
        return authority != null && !authority.isEmpty() && authority.equals(keyHost());
    }

    /** Records which server the key being saved belongs to. */
    public static void bindKeyTo(String authority) {
        if (authority == null || authority.isEmpty()) {
            node().remove(KEY_HOST_PREF);
        } else {
            node().put(KEY_HOST_PREF, authority);
        }
    }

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
            return Bundle.KvasirLocal_tls(where);
        }
        return Bundle.KvasirLocal_unreachable(where, failed.getClass().getSimpleName());
    }

    /**
     * The sentence for an answer that is not a success, or empty for a 2xx.
     * {@code model} is the name that was asked for; {@code keySent} says
     * whether a key rode the request; {@code said} is the server's own
     * error message, already stripped of the key, or empty.
     */
    static Optional<String> statusRefusal(KvasirEndpoint at, int status, String model,
            boolean keySent, String said) {
        if (status >= 200 && status < 300) {
            return Optional.empty();
        }
        String where = at.authority();
        String code = Integer.toString(status);
        String sentence;
        if (status >= 300 && status < 400) {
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
        if (secret != null && !secret.isEmpty()) {
            said = said.replace(secret, "\u2026");
        }
        said = said.replaceAll("\\s+", " ").strip();
        return said.length() > MAX_SAID_CHARS
                ? KvasirClient.CodeQuestion.truncate(said, MAX_SAID_CHARS) + "\u2026" : said;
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
