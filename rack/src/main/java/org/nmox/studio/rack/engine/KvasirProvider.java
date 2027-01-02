package org.nmox.studio.rack.engine;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.prefs.Preferences;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;
import org.nmox.studio.rack.engine.KvasirClient.Turn;
import org.openide.util.NbPreferences;

/**
 * The model behind KVASIR: Claude (Anthropic), ChatGPT (OpenAI), Gemini
 * (Google), or a model server the user names ({@link #LOCAL}: any
 * OpenAI-compatible endpoint, on this machine or their own gateway).
 * One provider is configured for the whole product at a time —
 * the device's KEY… dialog and Options ▸ Rack &amp; Cloud pick it — and
 * every KVASIR face (EXPLAIN, Ask, Edit, Complete, Draft Commit Message,
 * the studio explainers) follows that choice on its next send.
 *
 * <p>Each constant owns the whole wire contract for its vendor: the
 * endpoint, the header the key rides in, the request envelope built from
 * the same {@link Turn} list every engine already produces, and the
 * response parse with the same honest failure modes (a refusal, an API
 * error, an empty answer — each an {@link IOException} the UI turns into a
 * status line, never an empty string pretending to be an answer).
 * The prompts themselves are provider-independent by construction: the
 * engines assemble text, this enum only wraps it.
 *
 * <p><b>What stays the same across providers:</b> the key is keychain-only
 * (one entry per provider — {@link #keyringName()}), the key travels in a
 * request header only (never the URL, never the body), every consent is
 * granted per provider (a yes given to send output to Anthropic is not a
 * yes to send it to Google), and nothing reaches the network without the
 * button press. {@link #LOCAL} keeps every one of these and adds two of its
 * own: its consent and its key are bound to the {@code host:port} they
 * were given for, and with no key stored it sends no auth header at all.
 *
 * <p><b>Model ids rot.</b> The two ids per provider ({@link Depth#FAST},
 * {@link Depth#DEEP}) are the vendors' stable aliases at ship time; a user
 * whose vendor retired one can pin another without waiting for a release
 * through the preference {@code kvasir.model.<provider>.<fast|deep>} in
 * this class's NbPreferences node (an id that is not URL-safe is ignored,
 * so a typo can never build a bad request).
 */
public enum KvasirProvider {

    /** Claude — the Anthropic Messages API (the original KVASIR wire). */
    ANTHROPIC("anthropic", "Claude (Anthropic)", "Anthropic", "Claude",
            // measured 2026-11-13: both ids are in the account's model list
            // and answer through this wire. The ids shipped before them
            // (claude-haiku-4-5, claude-sonnet-5) are still served.
            "claude-haiku-5-5", "Haiku", "claude-sonnet-5-5", "Sonnet",
            List.of("claude-haiku-4-5"), List.of("claude-sonnet-5"),
            "nmox.kvasir.apikey", "ANTHROPIC_API_KEY", "CLAUDE_API_KEY"),
    /** ChatGPT — the OpenAI Chat Completions API. */
    OPENAI("openai", "ChatGPT (OpenAI)", "OpenAI", "ChatGPT",
            // measured 2026-11-13: OpenAI's deprecations page shuts gpt-5
            // and gpt-5-mini down on 2026-12-11 and names these two as their
            // replacements; both answer on chat completions with this body.
            "gpt-6.1-terra", "GPT-6.1 Terra", "gpt-6.1-sol", "GPT-6.1 Sol",
            List.of("gpt-5-mini"), List.of("gpt-5"),
            // CHATGPT_API_KEY is honored beside the SDK's name for the same
            // reason CLAUDE_API_KEY is beside ANTHROPIC_API_KEY: it is what
            // people actually export (measured on David's box, v2.96.1)
            "nmox.kvasir.openai.apikey", "OPENAI_API_KEY", "CHATGPT_API_KEY"),
    /** Gemini — the Google Generative Language API. */
    GOOGLE("google", "Gemini (Google)", "Google", "Gemini",
            // measured 2026-09-07 against the live API: 2.5-pro answers 404
            // "no longer available to new users"; 3.1-pro-preview answers.
            //
            // NOT MOVED on 2026-11-13, and the trigger is written here: Google
            // lists gemini-2.5-flash as deprecated and reroutes its requests
            // to gemini-3.5-flash-lite on 2026-12-01 (a reroute, so this id
            // keeps answering); 3.1-pro-preview is a preview with no date.
            // Google recommends gemini-4-hydrogen for new work and calls
            // gemini-4-carbon its strongest reasoner, with gemini-4-argon
            // between them. All three are in the model list, and none could
            // be asked a question: the account's prepaid credits were spent
            // (RESOURCE_EXHAUSTED on every id, these two included). An id
            // nobody has seen answer through this wire is not shipped as a
            // default; kvasir.model.google.fast / .deep pins one today.
            "gemini-2.5-flash", "Flash", "gemini-3.1-pro-preview", "Pro",
            List.of(), List.of(),
            "nmox.kvasir.google.apikey", "GEMINI_API_KEY", "GOOGLE_API_KEY"),
    /**
     * A model server the user names: anything that speaks the OpenAI Chat
     * Completions wire (Ollama, LM Studio, llama.cpp, vLLM, a gateway).
     *
     * <p>LAST, and it stays last: the two provider combos select by
     * ordinal, and although the choice itself is stored by {@link #id()},
     * a constant added above the first three would still move what an open
     * dialog shows.
     *
     * <p>Everything the other three fix at ship time is the user's here,
     * and lives in {@link KvasirLocal}: the address (read through
     * {@link KvasirEndpoint}'s URL law on every send), the two model names
     * (free text, so no shipped default and nothing to retire) and an
     * OPTIONAL key (no environment variable: a variable cannot say which
     * server it is for, and this key is bound to one). Its words for a
     * person are translated, so they are not literals here.
     */
    LOCAL("local", "", "", "", "", "", "", "", List.of(), List.of(),
            "nmox.kvasir.local.apikey");

    /** The two depths every provider offers: cheap-and-quick, or stronger. */
    public enum Depth { FAST, DEEP }

    /** The OpenAI Chat Completions endpoint — HTTPS, fixed, no secrets in the URL. */
    static final String OPENAI_ENDPOINT = "https://api.openai.com/v1/chat/completions";
    /** The Gemini endpoint prefix; the model id joins the path, the key never does. */
    static final String GOOGLE_ENDPOINT_PREFIX =
            "https://generativelanguage.googleapis.com/v1beta/models/";
    /** Output cap for the two vendors whose models spend part of it thinking. */
    static final int OUTPUT_TOKENS = 4096;
    /** The preference naming the configured provider (by {@link #id()}). */
    static final String PROVIDER_PREF = "kvasir.provider";
    /** A model id that can join a URL path and a JSON string without escaping. */
    private static final Pattern URL_SAFE_ID = Pattern.compile("[A-Za-z0-9._-]{1,120}");

    private final String id;
    private final String label;
    private final String vendor;
    private final String product;
    private final String fastModel;
    private final String fastLabel;
    private final String deepModel;
    private final String deepLabel;
    private final List<String> retiredFast;
    private final List<String> retiredDeep;
    private final String keyringName;
    private final String[] envVars;

    KvasirProvider(String id, String label, String vendor, String product,
            String fastModel, String fastLabel, String deepModel, String deepLabel,
            List<String> retiredFast, List<String> retiredDeep,
            String keyringName, String... envVars) {
        this.id = id;
        this.label = label;
        this.vendor = vendor;
        this.product = product;
        this.fastModel = fastModel;
        this.fastLabel = fastLabel;
        this.deepModel = deepModel;
        this.deepLabel = deepLabel;
        this.retiredFast = retiredFast;
        this.retiredDeep = retiredDeep;
        this.keyringName = keyringName;
        this.envVars = envVars;
    }

    /** The stable lowercase id the preference stores ({@code anthropic|openai|google|local}). */
    public String id() {
        return id;
    }

    /** The combo-box label: product first, vendor in parentheses. */
    public String label() {
        return this == LOCAL ? KvasirLocal.label() : label;
    }

    /** The company whose API receives the request — what the consent dialog names. */
    public String vendor() {
        return this == LOCAL ? KvasirLocal.label() : vendor;
    }

    /** The product name users know: Claude, ChatGPT, Gemini. */
    public String product() {
        return this == LOCAL ? KvasirLocal.label() : product;
    }

    /**
     * False only for {@link #LOCAL}: many model servers on one's own
     * machine ask for no key, so its absence is not a reason to refuse.
     * When none is stored, no auth header is sent at all.
     */
    public boolean needsKey() {
        return this != LOCAL;
    }

    /**
     * Why this provider cannot be asked right now, as a sentence, or empty
     * when it can. Only {@link #LOCAL} has such a state (no address, an
     * address the URL law refuses, no model name); the hosted three are
     * always addressable and are gated by their key alone.
     */
    public Optional<String> notReady() {
        return this == LOCAL ? KvasirLocal.notReady() : Optional.empty();
    }

    /** The keychain entry this provider's key lives under. */
    public String keyringName() {
        return keyringName;
    }

    /** The environment fallbacks, first non-blank wins. */
    public String[] envVars() {
        return envVars.clone();
    }

    /** The env-var names joined for a status line: {@code A / B}. */
    public String envHint() {
        return String.join(" / ", envVars);
    }

    /** What is answered where there is no key for it, and nothing more: a window that gets this says it in the reader's language. */
    public String noKey() {
        return "No API key for " + label() + ". Set one on the KVASIR device (KEY…) or export " + envHint() + ".";
    }

    /** The vendor's own name for a depth ("Haiku", "GPT-5 mini", "Flash"). */
    public String depthLabel(Depth depth) {
        if (this == LOCAL) {
            // the user's own name for it; a dash until one is typed
            String named = KvasirLocal.model(depth);
            return named.isEmpty() ? "\u2014" : named;
        }
        return depth == Depth.DEEP ? deepLabel : fastLabel;
    }

    /** The shipped default id for a depth — what {@link #model} returns unless pinned. */
    public String defaultModel(Depth depth) {
        return depth == Depth.DEEP ? deepModel : fastModel;
    }

    /**
     * The model id for a depth: the user's pinned override when it is a
     * well-formed id, else the shipped default. Never blank, always
     * URL-safe, so a request built from it is always well-formed.
     */
    public String model(Depth depth) {
        if (this == LOCAL) {
            // the user's own name, free text: it rides the JSON body only.
            // Blank until one is typed, and notReady() refuses before a send
            return KvasirLocal.model(depth);
        }
        String pinned = Prefs.node().get(modelPref(depth), "");
        return pinned != null && URL_SAFE_ID.matcher(pinned.trim()).matches()
                ? pinned.trim() : defaultModel(depth);
    }

    /** The preference key a user pins a model under. */
    String modelPref(Depth depth) {
        return "kvasir.model." + id + "." + depth.name().toLowerCase(Locale.ROOT);
    }

    /** Which depth a model id is FOR THIS provider, if it is one of ours. */
    public Optional<Depth> depthOf(String modelId) {
        // blank is nobody's id: LOCAL ships no default, and its empty
        // "default" must not claim every empty string as its FAST model
        if (modelId == null || modelId.isBlank()) {
            return Optional.empty();
        }
        for (Depth d : Depth.values()) {
            if (modelId.equals(model(d)) || modelId.equals(defaultModel(d))) {
                return Optional.of(d);
            }
        }
        return Optional.empty();
    }

    /**
     * The depth a model id USED to be this provider's shipped default for.
     *
     * <p>A default is a vendor's id, and vendors retire ids (OpenAI shuts
     * gpt-5 and gpt-5-mini down on 2026-12-11). Whatever an older build
     * remembered, a saved preference or a conversation's model, still holds
     * the old id, and {@link #resolve} would have passed it through as "one
     * of ours" for ever. A retired default means its depth, nothing more.
     * A user who wants the old id itself pins it, and a pin is honoured
     * before this is asked.
     */
    public Optional<Depth> retiredDepthOf(String modelId) {
        if (modelId == null) {
            return Optional.empty();
        }
        if (retiredFast.contains(modelId)) {
            return Optional.of(Depth.FAST);
        }
        return retiredDeep.contains(modelId) ? Optional.of(Depth.DEEP) : Optional.empty();
    }

    /** Which depth a model id is for ANY provider — the cross-provider bridge. */
    public static Optional<Depth> depthOfAny(String modelId) {
        for (KvasirProvider p : values()) {
            Optional<Depth> d = p.depthOf(modelId);
            if (d.isPresent()) {
                return d;
            }
        }
        for (KvasirProvider p : values()) {
            Optional<Depth> d = p.retiredDepthOf(modelId);
            if (d.isPresent()) {
                return d;
            }
        }
        return Optional.empty();
    }

    /**
     * The id this provider actually sends for a requested model: blank →
     * FAST; one of ours → itself; another provider's id, or a default any
     * provider has since retired → OUR id at the same depth (a remembered
     * Claude depth becomes the matching Gemini depth, never a Claude id in
     * a Gemini request, and never an id its vendor has shut down);
     * anything else → passed through as an explicit custom id, provided it
     * is URL-safe.
     */
    public String resolve(String requested) {
        if (requested == null || requested.isBlank()) {
            return model(Depth.FAST);
        }
        String r = requested.trim();
        if (depthOf(r).isPresent()) {
            return r;
        }
        Optional<Depth> foreign = depthOfAny(r);
        if (foreign.isPresent()) {
            return model(foreign.get());
        }
        boolean sendable = this == LOCAL
                ? KvasirLocal.cleanModel(r).isPresent() : URL_SAFE_ID.matcher(r).matches();
        return sendable ? r : model(Depth.FAST);
    }

    // ---- the wire: endpoint, auth, envelope, parse ------------------------

    /** The POST target for a (resolved) model id. Never carries a secret. */
    public String endpoint(String model) {
        return switch (this) {
            case ANTHROPIC -> KvasirClient.ENDPOINT;
            case OPENAI -> OPENAI_ENDPOINT;
            case GOOGLE -> GOOGLE_ENDPOINT_PREFIX + resolve(model) + ":generateContent";
            case LOCAL -> {
                // empty when no valid address is stored: the client refuses
                // with notReady()'s sentence before anything is posted
                KvasirEndpoint.Verdict v = KvasirLocal.endpoint();
                yield v.ok() ? v.endpoint().chatCompletionsUrl() : "";
            }
        };
    }

    /**
     * The request headers that carry the key — and only them. The key
     * appears in exactly one header value; the transport adds
     * content-type itself. The String form of the key lives only for the
     * request's lifetime. {@link #LOCAL} with no key returns NO header:
     * its map is empty.
     */
    public Map<String, String> authHeaders(String apiKey) {
        Map<String, String> h = new LinkedHashMap<>();
        String key = apiKey == null ? "" : apiKey;
        switch (this) {
            case ANTHROPIC -> {
                h.put("x-api-key", key);
                h.put("anthropic-version", KvasirClient.API_VERSION);
            }
            case OPENAI -> h.put("Authorization", "Bearer " + key);
            case GOOGLE -> h.put("x-goog-api-key", key);
            case LOCAL -> {
                // no key, no header: "Authorization: Bearer " with nothing
                // after it is refused by some servers and means nothing to
                // the rest
                if (!key.isBlank()) {
                    h.put("Authorization", "Bearer " + key);
                }
            }
        }
        return h;
    }

    /** The request envelope for a whole conversation, in this vendor's shape. */
    public String requestBody(String model, List<Turn> turns) {
        String m = resolve(model);
        return switch (this) {
            case ANTHROPIC -> KvasirClient.requestBodyConversation(m, turns);
            case OPENAI -> openAiBody(m, turns);
            case GOOGLE -> geminiBody(turns);
            case LOCAL -> localBody(m, turns, OUTPUT_TOKENS);
        };
    }

    /** The answer text out of this vendor's response, or an honest exception. */
    public String parse(String responseJson) throws IOException {
        return switch (this) {
            case ANTHROPIC -> KvasirClient.parseExplanation(responseJson);
            case OPENAI -> parseOpenAi(responseJson);
            case GOOGLE -> parseGemini(responseJson);
            case LOCAL -> parseLocal(responseJson);
        };
    }

    // ---- an OpenAI-compatible server the user names --------------------------

    /**
     * {@code {model, messages:[{role,content}], stream:false, max_tokens}}:
     * the four fields every compatible server takes. NOT OpenAI's own
     * envelope above, on purpose: {@code max_completion_tokens} is what
     * OpenAI's reasoning models insist on, and LM Studio's documented
     * parameter list does not have it (read 2026-12-23: Ollama's
     * compatibility page lists both names, LM Studio's lists
     * {@code max_tokens} only). {@code stream:false} is spelled out because
     * the answer is read as one JSON document. No temperature: the server's
     * own default for the model is the user's choice, not ours. The model
     * name is a JSON string value, so a quote or a slash in it is escaped
     * by the writer and can never reach a URL.
     */
    static String localBody(String model, List<Turn> turns, int maxTokens) {
        JSONArray messages = new JSONArray();
        for (Turn t : turns) {
            messages.put(new JSONObject().put("role", t.role()).put("content", t.text()));
        }
        return new JSONObject()
                .put("model", model)
                .put("messages", messages)
                .put("stream", false)
                .put("max_tokens", maxTokens)
                .toString();
    }

    /**
     * The OpenAI parse, with the two things compatible servers do
     * differently: an {@code error} that is a bare string rather than an
     * object, and a reasoning model's scratch work arriving inside the
     * answer as a leading {@code <think>…</think>} block, which is dropped
     * the way Gemini's thought parts are. An answer that is nothing but
     * thinking is no answer.
     */
    static String parseLocal(String responseJson) throws IOException {
        JSONObject root = rootOf(responseJson);
        // the server's own error, in either shape, through the ONE reader of
        // server-supplied sentences: capped and on one line. (The production
        // transport has already refused such a body with the key stripped
        // from it; this is for a transport that hands the body up.)
        String said = KvasirLocal.serverSaid(responseJson, "");
        if (!said.isEmpty()) {
            throw new IOException("KVASIR error: " + said);
        }
        if (thoughtElsewhere(root)) {
            throw new IOException(KvasirLocal.thinkingOnly());
        }
        String answer = withoutThinking(parseChat(root));
        if (answer.isBlank()) {
            // it began with <think> and nothing came after the thinking
            throw new IOException(KvasirLocal.thinkingOnly());
        }
        return answer;
    }

    /**
     * True for an answer whose {@code content} is empty while the server put
     * the model's thinking in a field of its own ({@code reasoning_content}
     * or {@code reasoning}): the token limit ran out before any answer.
     */
    private static boolean thoughtElsewhere(JSONObject root) {
        JSONArray choices = root.optJSONArray("choices");
        JSONObject first = choices == null ? null : choices.optJSONObject(0);
        JSONObject message = first == null ? null : first.optJSONObject("message");
        if (message == null) {
            return false;
        }
        // no answer text: an empty string, a JSON null, or no content at all
        // (servers write all three when the limit ran out mid-thought)
        Object content = message.opt("content");
        boolean noAnswer = content == null || content == JSONObject.NULL
                || (content instanceof String written && written.isBlank());
        if (!noAnswer) {
            return false;
        }
        return !message.optString("reasoning_content", "").isBlank()
                || !message.optString("reasoning", "").isBlank();
    }

    /**
     * Drops every LEADING {@code <think>…</think>} block, in any letter
     * case; what is left is the answer. A block that is never closed is all
     * thinking (a model cut off at its token limit mid-thought), so nothing
     * is left.
     *
     * <p>Decided: an answer that merely BEGINS with the text {@code <think>}
     * is read as a thought block, because from the bytes alone it cannot be
     * told from one, and every model that emits the tag means it. A real
     * answer about the tag that opens with it and never closes it is
     * therefore reported as "the model spent its whole answer thinking".
     * Blocks in the middle of an answer are left as written, and so is a
     * block nested inside another.
     */
    static String withoutThinking(String text) {
        // ONE forward pass over the text as it is. It used to look for the
        // closing tag in a lower-cased COPY and cut the original at that
        // index: lower-casing can change a text's length (U+0130, a dotted
        // capital I, becomes two characters), so one such letter in the
        // thinking cut the answer short and fifty threw
        // StringIndexOutOfBounds. It also copied the whole remainder once per
        // block, which is quadratic in an answer of many blocks.
        int at = afterSpace(text, 0);
        while (isTag(text, at, THINK_OPEN)) {
            int close = -1;
            for (int i = at + THINK_OPEN.length(); i <= text.length() - THINK_CLOSE.length(); i++) {
                if (text.charAt(i) == '<' && isTag(text, i, THINK_CLOSE)) {
                    close = i;
                    break;
                }
            }
            if (close < 0) {
                return "";
            }
            at = afterSpace(text, close + THINK_CLOSE.length());
        }
        return text.substring(at).strip();
    }

    private static final String THINK_OPEN = "<think>";
    private static final String THINK_CLOSE = "</think>";

    /**
     * Whether {@code tag} (lower-case ASCII) stands at {@code at}, in
     * either case of the ASCII letters and of nothing else.
     * {@code regionMatches(true, …)} folds case the Unicode way, under
     * which a dotless {@code ı} equals {@code i} and the Kelvin sign
     * equals {@code k}: {@code <thınk>} was read as a think tag.
     */
    private static boolean isTag(String text, int at, String tag) {
        if (at < 0 || at > text.length() - tag.length()) {
            return false;
        }
        for (int i = 0; i < tag.length(); i++) {
            char c = text.charAt(at + i);
            if (c >= 'A' && c <= 'Z') {
                c = (char) (c + ('a' - 'A'));
            }
            if (c != tag.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    private static int afterSpace(String text, int from) {
        int i = from;
        while (i < text.length() && Character.isWhitespace(text.charAt(i))) {
            i++;
        }
        return i;
    }

    // ---- OpenAI Chat Completions ------------------------------------------

    /** {@code {model, max_completion_tokens, messages:[{role,content}]}}. */
    static String openAiBody(String model, List<Turn> turns) {
        JSONArray messages = new JSONArray();
        for (Turn t : turns) {
            messages.put(new JSONObject().put("role", t.role()).put("content", t.text()));
        }
        return new JSONObject()
                .put("model", model)
                // max_tokens is refused by the reasoning models; this is the
                // name every current chat model accepts
                .put("max_completion_tokens", OUTPUT_TOKENS)
                .put("messages", messages)
                .toString();
    }

    /**
     * {@code choices[0].message.content}; a non-empty {@code refusal} or a
     * {@code content_filter} finish is a refusal; an {@code error} object
     * is the API's own message (key-free — the key is header-only).
     */
    static String parseOpenAi(String responseJson) throws IOException {
        return parseChat(rootOf(responseJson));
    }

    /** The chat-completions answer out of an already-parsed response. */
    private static String parseChat(JSONObject root) throws IOException {
        JSONObject error = root.optJSONObject("error");
        if (error != null) {
            throw new IOException("KVASIR error: " + error.optString("message", "unknown"));
        }
        JSONArray choices = root.optJSONArray("choices");
        if (choices == null || choices.isEmpty()) {
            throw new IOException("KVASIR returned no explanation.");
        }
        JSONObject first = choices.optJSONObject(0);
        JSONObject message = first == null ? null : first.optJSONObject("message");
        if (message == null) {
            throw new IOException("KVASIR returned no explanation.");
        }
        String refusal = message.optString("refusal", "");
        if (!refusal.isBlank() || "content_filter".equals(first.optString("finish_reason", ""))) {
            throw new IOException("KVASIR declined to answer this one.");
        }
        Object content = message.opt("content");
        String text;
        if (content instanceof JSONArray parts) {
            // the content-parts form some compatible servers answer with
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < parts.length(); i++) {
                JSONObject part = parts.optJSONObject(i);
                if (part != null) {
                    sb.append(part.optString("text", ""));
                }
            }
            text = sb.toString();
        } else {
            text = message.optString("content", "");
        }
        if (text.isBlank()) {
            throw new IOException("KVASIR returned no explanation.");
        }
        return text.trim();
    }

    // ---- Google Gemini generateContent ------------------------------------

    /**
     * {@code {contents:[{role:user|model, parts:[{text}]}], generationConfig}}.
     * Gemini calls the assistant side {@code model}; the model id rides
     * the URL, not the body.
     */
    static String geminiBody(List<Turn> turns) {
        JSONArray contents = new JSONArray();
        for (Turn t : turns) {
            contents.put(new JSONObject()
                    .put("role", "assistant".equals(t.role()) ? "model" : "user")
                    .put("parts", new JSONArray().put(new JSONObject().put("text", t.text()))));
        }
        return new JSONObject()
                .put("contents", contents)
                .put("generationConfig", new JSONObject().put("maxOutputTokens", OUTPUT_TOKENS))
                .toString();
    }

    /** The finish reasons that mean the model would not answer. */
    private static final List<String> GEMINI_REFUSALS = List.of(
            "SAFETY", "RECITATION", "PROHIBITED_CONTENT", "BLOCKLIST", "SPII", "IMAGE_SAFETY");

    /**
     * The text parts of {@code candidates[0]} (thought parts skipped); a
     * blocked prompt or a safety finish with no text is a refusal; an
     * {@code error} object is the API's own message.
     */
    static String parseGemini(String responseJson) throws IOException {
        JSONObject root = rootOf(responseJson);
        JSONObject error = root.optJSONObject("error");
        if (error != null) {
            throw new IOException("KVASIR error: " + error.optString("message", "unknown"));
        }
        JSONObject feedback = root.optJSONObject("promptFeedback");
        if (feedback != null && !feedback.optString("blockReason", "").isBlank()) {
            throw new IOException("KVASIR declined to answer this one.");
        }
        JSONArray candidates = root.optJSONArray("candidates");
        JSONObject first = candidates == null || candidates.isEmpty()
                ? null : candidates.optJSONObject(0);
        if (first == null) {
            throw new IOException("KVASIR returned no explanation.");
        }
        StringBuilder sb = new StringBuilder();
        JSONObject content = first.optJSONObject("content");
        JSONArray parts = content == null ? null : content.optJSONArray("parts");
        if (parts != null) {
            for (int i = 0; i < parts.length(); i++) {
                JSONObject part = parts.optJSONObject(i);
                if (part != null && !part.optBoolean("thought", false)) {
                    sb.append(part.optString("text", ""));
                }
            }
        }
        String text = sb.toString();
        if (text.isBlank()) {
            if (GEMINI_REFUSALS.contains(first.optString("finishReason", ""))) {
                throw new IOException("KVASIR declined to answer this one.");
            }
            throw new IOException("KVASIR returned no explanation.");
        }
        return text.trim();
    }

    private static JSONObject rootOf(String responseJson) throws IOException {
        try {
            return new JSONObject(responseJson == null ? "" : responseJson);
        } catch (RuntimeException notJson) {
            throw new IOException("KVASIR did not answer with JSON.");
        }
    }

    // ---- the configured provider ------------------------------------------

    /**
     * The provider every KVASIR face uses now; ANTHROPIC until chosen
     * otherwise. Inside an ask it is the provider the ask was opened with
     * ({@link KvasirPin}): the key is fetched for it and the request goes
     * to it, whatever is stored meanwhile.
     */
    public static KvasirProvider configured() {
        KvasirPin pin = KvasirPin.held();
        return pin != null ? pin.provider() : stored();
    }

    /** The provider as stored this instant, pin or no pin. */
    static KvasirProvider stored() {
        return fromId(Prefs.node().get(PROVIDER_PREF, "")).orElse(ANTHROPIC);
    }

    /** Remembers the provider for every later send. */
    public static void remember(KvasirProvider provider) {
        Prefs.node().put(PROVIDER_PREF, provider.id);
    }

    /** The provider for a stored id; empty for junk. */
    public static Optional<KvasirProvider> fromId(String id) {
        if (id == null) {
            return Optional.empty();
        }
        String wanted = id.trim().toLowerCase(Locale.ROOT);
        for (KvasirProvider p : values()) {
            if (p.id.equals(wanted)) {
                return Optional.of(p);
            }
        }
        return Optional.empty();
    }

    /** Test hook: forget the provider choice and every pinned model id. */
    static void resetForTest() {
        Prefs.node().remove(PROVIDER_PREF);
        for (KvasirProvider p : values()) {
            for (Depth d : Depth.values()) {
                Prefs.node().remove(p.modelPref(d));
            }
        }
        KvasirLocal.resetForTest();
    }

    /** Test hook: pin a model id the way a user's preference would. */
    static void pinModelForTest(KvasirProvider p, Depth d, String modelId) {
        Prefs.node().put(p.modelPref(d), modelId);
    }

    /** Lazy holder: the node is touched on first use, never at class load. */
    private static final class Prefs {

        static Preferences node() {
            return NbPreferences.forModule(KvasirProvider.class);
        }
    }
}
