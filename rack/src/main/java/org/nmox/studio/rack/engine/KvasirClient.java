package org.nmox.studio.rack.engine;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;
import org.json.JSONArray;
import org.json.JSONObject;
import org.nmox.studio.core.http.HttpClientFactory;

/**
 * The KVASIR model call: it asks the configured {@link KvasirProvider} —
 * Claude (Anthropic), ChatGPT (OpenAI) or Gemini (Google) — to explain a
 * failed run, in plain HTTPS+JSON over the IDE's shared HTTP pool. No SDK,
 * no key material held here beyond the single call. The prompt assembly
 * and the Anthropic envelope/parse live here as the original wire; the
 * other two vendors' shapes live on the enum, and every send routes
 * through the provider read at send time so a switch in Options takes
 * effect on the next press without a restart.
 *
 * <p><b>The seam</b> ({@link Transport}) is the {@code JsonRpcClient}
 * idiom: production posts over {@link HttpClientFactory#shared()}; tests
 * inject a canned transport that never opens a socket, so prompt assembly
 * and response parsing are unit-testable with zero network.
 *
 * <p><b>The key</b> travels only in the provider's auth header
 * ({@code x-api-key}, {@code Authorization: Bearer}, {@code x-goog-api-key}),
 * never in the URL (the endpoints are fixed HTTPS constants) and never in
 * the request body (which carries only the failure context). It is never
 * logged, thrown, or {@link #toString()}ed. The prompt sent to the model
 * is exactly {@link FailureContext} — a failing command, its exit code,
 * up to five sampled error lines, the device name and the project name —
 * and nothing else: no source, no environment, no secrets.
 *
 * <p><b>The fourth provider</b> ({@link KvasirProvider#LOCAL}) is a model
 * server the user names, so its endpoint is not a constant: it is read
 * through {@link KvasirEndpoint}'s URL law at every send, posted without
 * following redirects, given minutes rather than seconds, and sent an
 * {@code Authorization} header only when a key was stored for that very
 * {@code host:port} (see {@code localPost}).
 *
 * <p>Synchronous; never call from the EDT.
 */
public final class KvasirClient {

    /** The Anthropic Messages endpoint — HTTPS, fixed, no secrets in the URL. */
    static final String ENDPOINT = "https://api.anthropic.com/v1/messages";
    /** The API version pin the Messages API requires. */
    static final String API_VERSION = "2023-06-01";
    /** The cheap default; the SONNET knob position swaps in {@link #MODEL_SONNET}. */
    public static final String MODEL_HAIKU = "claude-haiku-5-5";
    /** The stronger alternate — a bare alias, no date suffix (dossier §3). */
    public static final String MODEL_SONNET = "claude-sonnet-5-5";
    private static final int MAX_TOKENS = 1024;
    private static final int TIMEOUT_SECONDS = 30;

    /**
     * Everything KVASIR sends, and the whole of it. Assembled from the
     * flight recorder's already-captured, already-bounded context; this
     * record IS the disclosure the consent dialog and user guide promise.
     */
    public record FailureContext(String device, String command, int exitCode,
            List<String> errorLines, String projectName, long durationMs) {

        public FailureContext {
            errorLines = errorLines == null ? List.of() : List.copyOf(errorLines);
        }

        /**
         * Reconstructs the most recent failed run from the recorder: the
         * last EXIT_FAIL, the LAUNCH command that preceded it, and that
         * run's sampled ERROR lines. Empty when the last completed run
         * passed, or nothing has run yet.
         */
        public static java.util.Optional<FailureContext> fromRecorder(
                FlightRecorder rec, String projectName) {
            FlightRecorder.Event last = rec.last();
            if (last == null || last.kind() != FlightRecorder.Kind.EXIT_FAIL) {
                return java.util.Optional.empty();
            }
            String device = last.device();
            long runStart = last.at() - Math.max(0, last.durationMs());
            String command = "";
            List<String> errors = new ArrayList<>();
            for (FlightRecorder.Event e : rec.timeline()) {
                if (!e.device().equals(device)) {
                    continue;
                }
                if (e.kind() == FlightRecorder.Kind.LAUNCH && e.at() <= last.at()) {
                    command = e.text(); // keep the latest launch at or before the failure
                } else if (e.kind() == FlightRecorder.Kind.ERROR && e.at() >= runStart) {
                    errors.add(e.text());
                }
            }
            int code = FlightRecorder.parseExit(last.text());
            return java.util.Optional.of(new FailureContext(
                    device, command, code, errors, projectName, last.durationMs()));
        }
    }

    /**
     * Everything the editor's Ask KVASIR sends, and the whole of it: the
     * SELECTED code (capped), the file's name and language, and the
     * user's question. Nothing else — not the rest of the file, not other
     * files, not the environment. This record IS the disclosure the code
     * consent dialog promises, exactly as {@link FailureContext} is for
     * the failure flow.
     */
    public record CodeQuestion(String fileName, String language, String code,
            String question) {

        /** The selection cap: enough for any honest "explain this" ask. */
        public static final int MAX_CODE_CHARS = 8_000;
        static final int MAX_QUESTION_CHARS = 500;

        public CodeQuestion {
            code = code == null ? "" : code;
            if (code.length() > MAX_CODE_CHARS) {
                code = truncate(code, MAX_CODE_CHARS) + "\n[selection truncated]";
            }
            question = question == null ? "" : question;
            if (question.length() > MAX_QUESTION_CHARS) {
                question = truncate(question, MAX_QUESTION_CHARS);
            }
        }

        /** Cuts on a CODE POINT boundary — a cap landing mid-emoji must
         *  not emit a lone surrogate the API would reject as bad JSON. */
        static String truncate(String s, int max) {
            if (s.length() <= max) {
                return s;
            }
            int cut = Character.isHighSurrogate(s.charAt(max - 1)) ? max - 1 : max;
            return s.substring(0, cut);
        }
    }

    /** How a request body reaches the API; the seam tests inject. */
    public interface Transport {

        /**
         * POSTs the JSON body with the API key in the provider's auth
         * header, returning the response body. Test spies implement this
         * three-argument form; the URL tells them which provider posted.
         *
         * @throws IOException when the API can't be reached — the message
         *         must never contain the key
         */
        String post(String url, String jsonBody, char[] apiKey) throws IOException;

        /**
         * The provider-aware post the client actually calls: production
         * places the key in {@link KvasirProvider#authHeaders}; the
         * default folds down to the spy form above.
         */
        default String post(KvasirProvider provider, String url, String jsonBody, char[] apiKey)
                throws IOException {
            return post(url, jsonBody, apiKey);
        }
    }

    private final Transport transport;
    /** Read at SEND time, so a provider switch needs no new client. */
    private final Supplier<KvasirProvider> provider;

    /** Production client over the IDE's shared HTTP pool, following the configured provider. */
    public KvasirClient() {
        this(httpTransport(), KvasirProvider::configured);
    }

    /** Seam constructor — tests hand in a canned transport; the provider is Claude. */
    public KvasirClient(Transport transport) {
        this(transport, () -> KvasirProvider.ANTHROPIC);
    }

    /** Seam constructor with an explicit provider source. */
    public KvasirClient(Transport transport, Supplier<KvasirProvider> provider) {
        this.transport = Objects.requireNonNull(transport, "transport");
        this.provider = Objects.requireNonNull(provider, "provider");
    }

    /** The provider the next send will use. */
    public KvasirProvider provider() {
        return provider.get();
    }

    /**
     * The setup gate every engine asks FIRST, before the consent prompt and
     * before anything is sent: why the provider cannot be asked with this
     * key, as the sentence to show, or empty when it can. A hosted provider
     * needs its key. The user's own model server needs none, but needs an
     * address the URL law accepts and a model name.
     */
    public java.util.Optional<String> setupRefusal(char[] apiKey) {
        KvasirProvider p = provider.get();
        if (p.needsKey() && (apiKey == null || apiKey.length == 0)) {
            return java.util.Optional.of("No API key for " + p.label()
                    + ". Set one on the KVASIR device (KEY…) or export " + p.envHint() + ".");
        }
        return p.notReady();
    }

    /**
     * Explains a failed run. {@code model} is a bare model id
     * ({@link #MODEL_HAIKU}/{@link #MODEL_SONNET}); {@code apiKey} is the
     * Anthropic key. The caller keeps ownership of the key array.
     *
     * @throws IOException on transport failure, an API error, or a model
     *         refusal — the device turns each into an honest status line
     */
    public String explain(FailureContext ctx, String model, char[] apiKey) throws IOException {
        return send(List.of(new Turn("user", assemblePrompt(ctx))), model, apiKey);
    }

    /**
     * Answers a question about selected code — the editor's Ask KVASIR.
     * Same contract as {@link #explain}: the caller owns the key array,
     * and every failure mode surfaces as an {@link IOException} the UI
     * turns into an honest message.
     */
    public String ask(CodeQuestion q, String model, char[] apiKey) throws IOException {
        return send(List.of(new Turn("user", assembleCodePrompt(q))), model, apiKey);
    }

    /**
     * The one path to the network: the provider read now, the model
     * resolved to that provider's own id (a remembered Claude depth
     * becomes the Gemini depth — never a Claude id in a Gemini request),
     * the vendor's envelope, the vendor's parse.
     */
    private String send(List<Turn> turns, String model, char[] apiKey) throws IOException {
        KvasirProvider p = provider.get();
        // a provider that cannot be addressed posts nothing: the engines ask
        // setupRefusal() before the consent prompt, and this is the same
        // question asked again at the last moment, for the callers that do
        // not (and for a preference edited between the two)
        java.util.Optional<String> notReady = p.notReady();
        if (notReady.isPresent()) {
            throw new IOException(notReady.get());
        }
        String resolved = p.resolve(model);
        String response = transport.post(p, p.endpoint(resolved),
                p.requestBody(resolved, turns), apiKey);
        return p.parse(response);
    }

    // ---- pure, unit-testable core -----------------------------------------

    /**
     * The prompt, a pure function of the failure context. Deterministic
     * and side-effect free so a test can assert it verbatim. Spells out
     * to the model exactly the bounded facts it is given.
     */
    static String assemblePrompt(FailureContext ctx) {
        StringBuilder sb = new StringBuilder();
        sb.append("A command failed while developing a software project. ")
                .append("Explain in plain language what most likely went wrong and ")
                .append("the concrete next step to fix it. Be concise: a short ")
                .append("diagnosis, then a fix. You are given only what is below — ")
                .append("no source files, no environment, no secrets.\n\n");
        sb.append("Project: ").append(nz(ctx.projectName())).append('\n');
        sb.append("Device (task lane): ").append(nz(ctx.device())).append('\n');
        sb.append("Command: ").append(nz(ctx.command())).append('\n');
        sb.append("Exit code: ").append(ctx.exitCode()).append('\n');
        if (ctx.errorLines().isEmpty()) {
            sb.append("Error output: (none captured)\n");
        } else {
            sb.append("Error output (up to 5 sampled lines):\n");
            for (String line : ctx.errorLines()) {
                sb.append("  ").append(line).append('\n');
            }
        }
        sb.append(answerLanguage());
        return sb.toString();
    }

    private static String nz(String s) {
        return s == null || s.isBlank() ? "(unknown)" : s;
    }

    /**
     * The code-question prompt, a pure function of the {@link CodeQuestion}.
     * Deterministic so a test asserts it verbatim; states the boundary to
     * the model the same way the consent dialog states it to the user.
     */
    static String assembleCodePrompt(CodeQuestion q) {
        StringBuilder sb = new StringBuilder();
        sb.append("You are helping a developer understand code inside their IDE. ")
                .append("You are given ONLY the selection below — not the rest of ")
                .append("the file, not the project. Answer concisely and concretely; ")
                .append("if the selection alone cannot answer the question, say so ")
                .append("and name what is missing.\n\n");
        sb.append("File: ").append(nz(q.fileName())).append('\n');
        sb.append("Language: ").append(nz(q.language())).append('\n');
        sb.append("Question: ").append(q.question().isBlank()
                ? "Explain what this code does." : q.question()).append('\n');
        sb.append("Selected code:\n").append(q.code()).append('\n');
        sb.append(answerLanguage());
        return sb.toString();
    }

    /**
     * The reader's language rides every explain-style prompt (v2.162.0):
     * a Hebrew IDE asked for a diagnosis in English and got one — the
     * prompts never said which language the developer reads. Empty for
     * English (the prompts above are English already, and the verbatim
     * tests stay verbatim); otherwise one line naming the language in
     * English, the form a model follows most reliably. Read from the JVM
     * default so a live language switch (v2.103.0) moves it too. Applies
     * to the failure, code and disclosure flows only — a commit message or
     * a completion is code, not prose for the reader.
     */
    static String answerLanguage() {
        return answerLanguage(java.util.Locale.getDefault());
    }

    /** Pure form of {@link #answerLanguage()}; pinned by KvasirClientTest. */
    static String answerLanguage(java.util.Locale locale) {
        if (locale == null || locale.getLanguage().isBlank() || "en".equals(locale.getLanguage())) {
            return "";
        }
        return "\nAnswer in " + locale.getDisplayLanguage(java.util.Locale.ENGLISH)
                + " \u2014 the language the developer's IDE is set to.\n";
    }

    /** The Messages request envelope: model, token cap, one user turn. */
    static String requestBody(String model, String prompt) {
        return requestBodyConversation(model,
                List.of(new Turn("user", prompt)));
    }

    /** One conversation turn — the Messages API's role/content pair. */
    public record Turn(String role, String text) {

        public Turn {
            if (!"user".equals(role) && !"assistant".equals(role)) {
                throw new IllegalArgumentException("role must be user|assistant: " + role);
            }
        }
    }

    /** The envelope for a whole conversation: alternating turns, in order. */
    static String requestBodyConversation(String model, List<Turn> turns) {
        JSONArray messages = new JSONArray();
        for (Turn t : turns) {
            messages.put(new JSONObject().put("role", t.role()).put("content", t.text()));
        }
        return new JSONObject()
                .put("model", model == null || model.isBlank() ? MODEL_HAIKU : model)
                .put("max_tokens", MAX_TOKENS)
                .put("messages", messages)
                .toString();
    }

    /**
     * Continues a conversation: the full turn list goes up, the next
     * assistant turn comes back. Same contract as {@link #ask} — the
     * caller owns the key array; failures are honest {@link IOException}s.
     */
    public String converse(List<Turn> turns, String model, char[] apiKey) throws IOException {
        return send(turns, model, apiKey);
    }

    /**
     * Pulls {@code content[0].text} out of a Messages response. A refusal
     * ({@code stop_reason == "refusal"}) or a response with no text block
     * is surfaced as an honest {@link IOException}, never an empty string
     * pretending to be an answer. An API error object is surfaced too.
     */
    static String parseExplanation(String responseJson) throws IOException {
        JSONObject root;
        try {
            root = new JSONObject(responseJson == null ? "" : responseJson);
        } catch (RuntimeException notJson) {
            throw new IOException("KVASIR did not answer with JSON.");
        }
        JSONObject error = root.optJSONObject("error");
        if (error != null) {
            // the API's own error message — carries no key (key is header-only)
            throw new IOException("KVASIR error: " + error.optString("message", "unknown"));
        }
        if ("refusal".equals(root.optString("stop_reason", ""))) {
            throw new IOException("KVASIR declined to answer this one.");
        }
        JSONArray content = root.optJSONArray("content");
        if (content != null) {
            for (int i = 0; i < content.length(); i++) {
                JSONObject block = content.optJSONObject(i);
                if (block != null && "text".equals(block.optString("type", "text"))) {
                    String text = block.optString("text", "");
                    if (!text.isBlank()) {
                        return text.trim();
                    }
                }
            }
        }
        throw new IOException("KVASIR returned no explanation.");
    }

    // ---- the production transport -----------------------------------------

    /** POST over the shared pool; failures never echo the key. */
    static Transport httpTransport() {
        return new Transport() {
            @Override
            public String post(String url, String jsonBody, char[] apiKey) throws IOException {
                return post(KvasirProvider.ANTHROPIC, url, jsonBody, apiKey);
            }

            @Override
            public String post(KvasirProvider p, String url, String jsonBody, char[] apiKey)
                    throws IOException {
                return httpPost(p, url, jsonBody, apiKey);
            }
        };
    }

    /** What one question to the user's own model server came back as. */
    public record LocalProbe(boolean ok, String sentence) {
    }

    /**
     * Test Connection: ONE short fixed question to the address and model as
     * typed (not as saved), so a person can find out before pressing OK.
     * It sends none of the user's text, which is why it asks no consent.
     * It does send the key when one is given, to the host the same dialog
     * shows. Bounded by {@link KvasirLocal#TEST_TIMEOUT_SECONDS}; blocking,
     * so never on the paint thread. Every outcome is a sentence.
     */
    public static LocalProbe testLocal(String typedUrl, String typedModel, char[] apiKey) {
        KvasirEndpoint.Verdict v = KvasirEndpoint.parse(typedUrl);
        if (!v.ok()) {
            return new LocalProbe(false, v.sentence());
        }
        java.util.Optional<String> model = KvasirLocal.cleanModel(typedModel);
        if (model.isEmpty()) {
            return new LocalProbe(false, KvasirLocal.refusal(typedUrl, typedModel, "").orElse(""));
        }
        String where = v.endpoint().authority();
        try {
            String body = KvasirProvider.localBody(model.get(),
                    List.of(new Turn("user", "Say OK.")), TEST_OUTPUT_TOKENS);
            String answer = localPost(v.endpoint().chatCompletionsUrl(), body, apiKey,
                    KvasirLocal.TEST_TIMEOUT_SECONDS);
            JSONObject root = new JSONObject(answer);
            JSONArray choices = root.optJSONArray("choices");
            if (choices == null || choices.isEmpty()) {
                return new LocalProbe(false, Bundle.KvasirLocal_testNotChat(where));
            }
            // the server's own name for what answered, when it gives one:
            // a gateway that maps the asked name onto another says so here
            String answered = root.optString("model", "");
            return new LocalProbe(true, Bundle.KvasirLocal_testOk(where,
                    KvasirLocal.cleanModel(answered).orElse(model.get())));
        } catch (IOException e) {
            return new LocalProbe(false, e.getMessage());
        } catch (RuntimeException notJson) {
            return new LocalProbe(false, Bundle.KvasirLocal_testNotChat(where));
        }
    }

    /**
     * The test question's output cap. A handful of tokens is all "OK"
     * needs; a reasoning model may spend them thinking and say nothing,
     * which is why the test counts a well-formed answer, not its text.
     */
    static final int TEST_OUTPUT_TOKENS = 8;

    /**
     * The post to a model server the user named. It differs from the
     * hosted post in five ways, each for a reason:
     * <ul>
     * <li>the address is read through {@link KvasirEndpoint} AGAIN here, so
     * no caller and no edited preference can post plain http to another
     * machine;</li>
     * <li>no redirect is followed ({@link HttpClientFactory#unredirected()}):
     * the consent named one {@code host:port};</li>
     * <li>plain http is pinned to HTTP/1.1 ({@code CleartextHttp}: a
     * server that ignores the h2c upgrade would hang to the timeout);</li>
     * <li>the deadline is the caller's, minutes rather than seconds
     * ({@link KvasirLocal#TIMEOUT_SECONDS});</li>
     * <li>the status is read, because a compatible server's 404 for a
     * model it does not have is the commonest first-run failure and
     * deserves the model's name in the sentence.</li>
     * </ul>
     * The body read is capped and deadlined exactly as the hosted one.
     */
    private static String localPost(String url, String jsonBody, char[] apiKey, int timeoutSeconds)
            throws IOException {
        KvasirEndpoint.Verdict verdict = KvasirEndpoint.parse(url);
        if (!verdict.ok()) {
            throw new IOException(verdict.sentence());
        }
        KvasirEndpoint at = verdict.endpoint();
        String target = at.chatCompletionsUrl();
        String keyHeader = apiKey == null ? "" : new String(apiKey);
        HttpRequest.Builder builder = org.nmox.studio.core.http.CleartextHttp.pinVersion(
                HttpRequest.newBuilder(URI.create(target)), target)
                .timeout(Duration.ofSeconds(timeoutSeconds))
                .header("content-type", "application/json");
        Map<String, String> auth = KvasirProvider.LOCAL.authHeaders(keyHeader);
        for (Map.Entry<String, String> h : auth.entrySet()) {
            builder.header(h.getKey(), h.getValue());
        }
        HttpRequest request = builder
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8))
                .build();
        HttpResponse<java.io.InputStream> response;
        try {
            response = HttpClientFactory.unredirected()
                    .send(request, HttpResponse.BodyHandlers.ofInputStream());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while reaching KVASIR.");
        } catch (IOException e) {
            // no cause chained and no transport message: only its type
            throw new IOException(KvasirLocal.unreachable(at, e));
        }
        String body;
        try (java.io.InputStream in = response.body()) {
            // the request timeout ends at the headers. A server that sends
            // them early and the answer when the model has finished (a
            // gateway in front of one) is given the same patience again for
            // the body, and no more: the read is deadlined as well as capped
            body = org.nmox.studio.core.http.HttpBodies.readUtf8(in,
                    org.nmox.studio.core.http.HttpBodies.DEFAULT_CAP_BYTES,
                    Duration.ofSeconds(timeoutSeconds)).text();
        }
        String asked = "";
        try {
            asked = new JSONObject(jsonBody).optString("model", "");
        } catch (RuntimeException notOurBody) {
            // the body is ours and is JSON; a caller's that is not names no model
        }
        java.util.Optional<String> refused = KvasirLocal.statusRefusal(at, response.statusCode(),
                asked, !auth.isEmpty(), KvasirLocal.serverSaid(body, keyHeader));
        if (refused.isPresent()) {
            throw new IOException(refused.get());
        }
        return body;
    }

    private static String httpPost(KvasirProvider p, String url, String jsonBody, char[] apiKey)
            throws IOException {
        if (p == KvasirProvider.LOCAL) {
            return localPost(url, jsonBody, apiKey, KvasirLocal.TIMEOUT_SECONDS);
        }
        {
            // The header API takes a String; the key is stringified only for
            // the lifetime of this request and never stored, logged, or
            // returned. It rides the provider's auth header only — never the
            // URL or the body.
            String keyHeader = apiKey == null ? "" : new String(apiKey);
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(TIMEOUT_SECONDS))
                    .header("content-type", "application/json");
            for (Map.Entry<String, String> h : p.authHeaders(keyHeader).entrySet()) {
                builder.header(h.getKey(), h.getValue());
            }
            HttpRequest request = builder
                    .POST(HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8))
                    .build();
            HttpResponse<java.io.InputStream> response;
            try {
                response = HttpClientFactory.shared()
                        .send(request, HttpResponse.BodyHandlers.ofInputStream());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("Interrupted while reaching KVASIR.");
            } catch (IOException e) {
                // no cause chained: a transport message could echo the key
                throw new IOException("Cannot reach KVASIR — " + e.getClass().getSimpleName());
            }
            // bounded read: ofString() buffered the whole body, so a
            // misbehaving or hostile endpoint could OOM the IDE. A real
            // Messages response is tiny; 8 MB is orders of magnitude past it.
            try (java.io.InputStream in = response.body()) {
                // 4xx/5xx bodies from every vendor carry a JSON error we parse
                // for a real message; hand the body up rather than a status.
                // the request timeout ends at the headers; a model API that
                // stalls mid-body held KVASIR's CONSULTING LED lit forever
                return org.nmox.studio.core.http.HttpBodies.readUtf8(in,
                        org.nmox.studio.core.http.HttpBodies.DEFAULT_CAP_BYTES,
                        Duration.ofSeconds(TIMEOUT_SECONDS)).text();
            }
        }
    }
}
