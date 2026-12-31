package org.nmox.studio.rack.engine;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import org.json.JSONArray;
import org.json.JSONObject;
import org.nmox.studio.core.http.HttpClientFactory;
import org.nmox.studio.core.http.LoopbackUrls;

/**
 * The KVASIR model call: it asks the configured {@link KvasirProvider} —
 * Claude (Anthropic), ChatGPT (OpenAI), Gemini (Google) or a model server
 * the user names ({@link KvasirProvider#LOCAL}) — to explain a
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
 * up to five lines of what it printed, the device name and the project name —
 * and nothing else: no source file, no environment, and what looks like a
 * secret is taken out of the command and the lines.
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
            // here and not at the callers: this record is everything that is sent
            command = command == null ? null : org.nmox.studio.core.secrets.SecretShapes.takenOut(command);
            errorLines = errorLines == null ? List.of() : ErrorLines.told(errorLines);
        }

        /**
         * Reconstructs the most recent failed run from the recorder: the
         * last EXIT_FAIL, the LAUNCH command that preceded it, and the
         * lines of that run that say why ({@link ErrorLines}). Empty when the last completed run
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
                } else if (e.kind() == FlightRecorder.Kind.ERROR && e.at() >= runStart && e.at() <= last.at()) {
                    errors.add(e.text());
                }
            }
            int code = FlightRecorder.parseExit(last.text());
            List<String> reason = rec.reasonOf(last);
            return java.util.Optional.of(new FailureContext(device, command, code,
                    reason != null ? reason : ErrorLines.best(errors), projectName, last.durationMs()));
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

        /**
         * Ends whatever this transport has in flight, closing its
         * connection; the post that was waiting throws. Nothing to do for a
         * transport that never waits, which is the default.
         */
        default void stop() {
        }

        /** A stop kept for a send that has not registered yet is discarded. Nothing to do by default. */
        default void forgetStop() {
        }
    }

    private final Transport transport;
    /** Read at SEND time, so a provider switch needs no new client. */
    private final Supplier<KvasirProvider> provider;
    private final java.util.concurrent.atomic.AtomicLong sends = new java.util.concurrent.atomic.AtomicLong();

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
        if (p.needsKey() && noKey(apiKey)) {
            return java.util.Optional.of(noKeySentence(p));
        }
        // a key no header can carry, said here so no consent is asked for a
        // request that cannot be made (and so the JDK never gets to refuse
        // it in words that quote the key)
        java.util.Optional<String> badKey = KvasirLocal.keyRefusal(apiKey);
        if (badKey.isPresent()) {
            return badKey;
        }
        return p.notReady();
    }

    /**
     * True for no key at all: null, empty, or nothing but spaces and
     * control characters. A key of spaces used to pass the "is there a
     * key" gate and went out as an empty header.
     */
    public static boolean noKey(char[] apiKey) {
        if (apiKey != null) {
            for (char c : apiKey) {
                if (c > ' ') {
                    return false;
                }
            }
        }
        return true;
    }

    private static String noKeySentence(KvasirProvider p) {
        return "No API key for " + p.label()
                + ". Set one on the KVASIR device (KEY…) or export " + p.envHint() + ".";
    }

    /**
     * Stops the ask this client has in flight, if any: its connection is
     * closed and the waiting call throws with a sentence saying it was
     * stopped. Safe from any thread.
     *
     * <p>A stop that arrives before the send has registered is KEPT: the
     * send it was meant for is ended the moment it registers, before
     * anything goes out. (It used to be lost: a stop in the instant between
     * "ask" and "the request is in flight" found nothing to end, and the
     * ask ran its whole deadline.) A kept stop ends one send and is then
     * used up; {@link #forgetStop()} discards one whose ask is over.
     */
    public void stop() {
        transport.stop();
    }

    /**
     * Discards a kept stop. A face with a stop gesture calls this when an
     * ask begins and again when it ends: a stop belongs to the ask it was
     * pressed during, and must not end an unrelated send later (the
     * device's follow-up window shares this client).
     */
    public void forgetStop() {
        transport.forgetStop();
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
        // one reading of the provider, the address and the model names for
        // the whole send. An engine has already opened the pin, and fetched
        // the key and the consent under it; this joins that one. A caller
        // that opened none gets its own here, so the three reads below can
        // never straddle a change
        try (KvasirPin pin = KvasirPin.open()) {
            KvasirProvider p = provider.get();
            // a provider that cannot be addressed posts nothing: the engines
            // ask setupRefusal() before the consent prompt, and this is the
            // same question asked again at the last moment, for the callers
            // that do not
            java.util.Optional<String> notReady = p.notReady();
            if (notReady.isPresent()) {
                throw new IOException(notReady.get());
            }
            String resolved = p.resolve(model);
            String url = p.endpoint(resolved);
            String body = p.requestBody(resolved, turns);
            // counted BEFORE the transport is called: from here on nobody
            // may say "nothing was sent" (see fault)
            sends.incrementAndGet();
            String response = transport.post(p, url, body, apiKey);
            return p.parse(response);
        }
    }

    /**
     * How many times this client has handed a request to its transport. A
     * face reads it before an ask and again when the ask breaks: unchanged
     * means this client sent nothing in between, and only then may the
     * person be told so.
     */
    public long sends() {
        return sends.get();
    }

    /** What a fault says when the request had already been handed to the transport. */
    public static final String FAULT_AFTER_SEND = "KVASIR could not answer: the answer could not be read. "
            + "That is a fault in this app, not in your question; asking again may work.";
    /** What a fault says when this client had sent nothing. */
    public static final String FAULT_BEFORE_SEND = "KVASIR did not ask: something failed in this app before "
            + "anything was sent. That is a fault in this app, not in your question; asking again may work.";

    /**
     * What a face says when something BROKE inside this app during an ask:
     * a fault in the key store, in the consent prompt, in reading the
     * answer, anywhere that throws something other than the refusals an ask
     * is built to give. Every engine entry point ends in it, so a face
     * waiting for an answer always gets one and can let the person type
     * again. (A parser that threw on one odd letter used to leave the Ask
     * window on "Thinking…" with its input off, for good.)
     *
     * <p>{@code sent} is whether the request had been handed to the
     * transport ({@link #sends()} moved during the ask). It used to say
     * "the answer could not be read" for a fault in the consent prompt,
     * when nothing had been sent and there was no answer.
     *
     * <p>Neither the sentence nor the log line repeats the fault's own
     * message: that can hold a piece of the answer, or a header's value,
     * which is where the key is. The log names the type and the place.
     *
     * <p>Almost everything is turned into the sentence, a
     * {@code StackOverflowError} included: the stack has unwound by the
     * time it is caught, and the window is still waiting. The exception is
     * the rest of {@code VirtualMachineError} (out of memory, an internal
     * error), which no ask may swallow and which is thrown on from here.
     */
    public static String fault(Throwable broke, boolean sent) {
        if (broke instanceof VirtualMachineError fatal && !(broke instanceof StackOverflowError)) {
            throw fatal;
        }
        StackTraceElement[] where = broke.getStackTrace();
        java.util.logging.Logger.getLogger(KvasirClient.class.getName()).log(java.util.logging.Level.INFO,
                "KVASIR: an ask ended in {0} at {1}, sent={2}", new Object[] {broke.getClass().getName(),
                    where.length > 0 ? where[0].getClassName() + ":" + where[0].getLineNumber() : "?", sent});
        return sent ? FAULT_AFTER_SEND : FAULT_BEFORE_SEND;
    }

    /**
     * Asked by a face that shows an answer as prose, INSIDE the ask's pin
     * and after the answer arrived: when the address was changed while the
     * model was answering, the sentence saying which server this answer
     * came from. The answer is still the answer to what was sent, so it is
     * shown; a person who has since pointed KVASIR elsewhere is told where
     * it came from. Empty when nothing changed, and for a hosted provider.
     * (The edit, completion and commit-message flows hand back text that is
     * inserted, not read, so they do not append it.)
     */
    public java.util.Optional<String> answeredElsewhere() {
        if (provider.get() != KvasirProvider.LOCAL) {
            return java.util.Optional.empty();
        }
        // compared with the scheme (who was asked), named without it
        String asked = KvasirLocal.scope();
        return asked.isEmpty() || asked.equals(KvasirLocal.storedScope())
                ? java.util.Optional.empty()
                : java.util.Optional.of(KvasirLocal.answeredBy(KvasirLocal.authority()));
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
                .append("no source files, no environment, and what looks like a secret was taken out.\n\n");
        sb.append("Project: ").append(nz(ctx.projectName())).append('\n');
        sb.append("Device (task lane): ").append(nz(ctx.device())).append('\n');
        sb.append("Command: ").append(nz(ctx.command())).append('\n');
        sb.append("Exit code: ").append(ctx.exitCode()).append('\n');
        if (ctx.errorLines().isEmpty()) {
            sb.append("Output: (none that names a cause)\n");
        } else {
            sb.append("Output (up to 5 lines, chosen for naming a cause):\n");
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
        return new HttpTransport();
    }

    /** The production transport: it knows what it has in flight, so a person can stop it. */
    private static final class HttpTransport implements Transport {

        private final Set<Exchange> running = ConcurrentHashMap.newKeySet();
        /** A stop that found nothing in flight, kept for the send it was meant for. */
        private volatile boolean stopKept;

        @Override
        public String post(String url, String jsonBody, char[] apiKey) throws IOException {
            return post(KvasirProvider.ANTHROPIC, url, jsonBody, apiKey);
        }

        @Override
        public String post(KvasirProvider p, String url, String jsonBody, char[] apiKey)
                throws IOException {
            Exchange exchange = new Exchange();
            // registered FIRST, then the kept stop is read: stop() sets the
            // flag and then walks the set, so whichever comes first, one of
            // the two sees the other
            running.add(exchange);
            try {
                if (stopKept) {
                    exchange.end(Ended.Why.STOPPED);
                }
                return httpPost(p, url, jsonBody, apiKey, exchange);
            } finally {
                running.remove(exchange);
                stopKept = false; // a stop ends one send
            }
        }

        @Override
        public void stop() {
            stopKept = true;
            for (Exchange exchange : running) {
                exchange.end(Ended.Why.STOPPED);
            }
        }

        @Override
        public void forgetStop() {
            stopKept = false;
        }
    }

    /**
     * One request in flight, and the two things that end it early: a person
     * (stop) and the clock (the total deadline). Ending it CLOSES the
     * connection: the pending send is cancelled, and a body being read has
     * its stream closed under the reader.
     */
    static final class Exchange {

        private volatile Ended.Why ended;
        private volatile CompletableFuture<?> pending;
        private volatile java.io.InputStream body;

        void end(Ended.Why why) {
            if (ended == null) {
                ended = why;
            }
            release();
        }

        /** The send now pending; cancelled at once if the exchange was already ended. */
        void sending(CompletableFuture<?> send) {
            pending = send;
            if (ended != null) {
                release();
            }
        }

        /** The body now being read; closed at once if the exchange was already ended. */
        void reading(java.io.InputStream in) {
            body = in;
            if (ended != null) {
                release();
            }
        }

        Ended.Why ended() {
            return ended;
        }

        private void release() {
            CompletableFuture<?> send = pending;
            if (send != null) {
                // true matters: it is what makes the JDK client abandon the
                // exchange and close its connection, not just forget the result
                send.cancel(true);
            }
            java.io.InputStream in = body;
            if (in != null) {
                try {
                    in.close();
                } catch (IOException alreadyGone) {
                    // closing is the whole point; a stream that is already closed is closed
                }
            }
        }
    }

    /** An exchange that was ended before it finished; never shown as it is, always turned into a sentence. */
    static final class Ended extends IOException {

        private static final long serialVersionUID = 1L;

        /** What ended it. */
        enum Why {
            /** A person stopped it. */
            STOPPED,
            /** The total deadline ran out. */
            TOO_SLOW,
            /** The thread was interrupted (a newer Test Connection click, shutdown). */
            INTERRUPTED
        }

        private final Why why;
        private final boolean sent;

        Ended(Why why) {
            this(why, true);
        }

        /** {@code sent} false: it was ended before the request was handed to the network at all. */
        Ended(Why why, boolean sent) {
            super(why.name());
            this.why = why;
            this.sent = sent;
        }

        Why why() {
            return why;
        }

        /** False when nothing was sent and no connection was opened for it. */
        boolean sent() {
            return sent;
        }
    }

    /** A status and the body that came with it. */
    private record Answer(int status, String body) {
    }

    /** The most of one answer that is read: {@link org.nmox.studio.core.http.HttpBodies#DEFAULT_CAP_BYTES}, 8 MB. */
    static final int ANSWER_CAP_BYTES = org.nmox.studio.core.http.HttpBodies.DEFAULT_CAP_BYTES;

    /** The answer went on past {@link #ANSWER_CAP_BYTES}; what was read of it is dropped. */
    private static final class TooLong extends IOException {

        private static final long serialVersionUID = 1L;

        TooLong() {
            super("TooLong");
        }
    }

    /**
     * Sends, and reads the whole answer, inside ONE deadline that covers
     * both. It used to be two: the request's timeout ended at the response
     * headers, and the body read then had its own idle deadline with a
     * fourfold ceiling for a body that keeps trickling, which for a local
     * ask added up to twenty-five minutes on the one consult thread with no
     * way to stop it. Now the send is awaited for at most {@code total},
     * whatever is left of {@code total} is all the body gets however it
     * arrives, and the exchange can be ended from another thread at any
     * moment.
     *
     * @throws Ended when it was stopped, ran out of time, or the thread was interrupted
     * @throws IOException the transport's own failure, for its TYPE only
     */
    private static Answer exchange(HttpClient client, HttpRequest request, Duration total,
            Exchange exchange) throws IOException {
        if (exchange.ended() != null) {
            // ended before it began (a stop that was already asked): the
            // request is never handed to the client, so nothing is sent
            throw new Ended(exchange.ended(), false);
        }
        long deadline = System.nanoTime() + total.toNanos();
        CompletableFuture<HttpResponse<java.io.InputStream>> send =
                client.sendAsync(request, HttpResponse.BodyHandlers.ofInputStream());
        exchange.sending(send);
        HttpResponse<java.io.InputStream> response;
        try {
            response = send.get(total.toNanos(), TimeUnit.NANOSECONDS);
        } catch (TimeoutException tooSlow) {
            exchange.end(Ended.Why.TOO_SLOW);
            throw new Ended(Ended.Why.TOO_SLOW);
        } catch (CancellationException cancelled) {
            throw new Ended(exchange.ended() == null ? Ended.Why.STOPPED : exchange.ended());
        } catch (InterruptedException interrupted) {
            exchange.end(Ended.Why.INTERRUPTED);
            Thread.currentThread().interrupt();
            throw new Ended(Ended.Why.INTERRUPTED);
        } catch (ExecutionException failed) {
            if (exchange.ended() != null) {
                throw new Ended(exchange.ended());
            }
            Throwable cause = failed.getCause();
            if (cause instanceof IOException io) {
                throw io;
            }
            // never the cause's message: a transport message can echo a header
            throw new IOException(cause == null ? "ExecutionException" : cause.getClass().getSimpleName());
        }
        long left = deadline - System.nanoTime();
        java.io.InputStream in = response.body();
        exchange.reading(in);
        if (left <= 0) {
            exchange.end(Ended.Why.TOO_SLOW);
        }
        // the alarm is what makes the deadline total: the body read below
        // re-arms its own clock while bytes arrive, and this does not
        CompletableFuture<Void> alarm = CompletableFuture.runAsync(
                () -> exchange.end(Ended.Why.TOO_SLOW),
                CompletableFuture.delayedExecutor(Math.max(1, left), TimeUnit.NANOSECONDS));
        try (in) {
            if (exchange.ended() != null) {
                throw new Ended(exchange.ended());
            }
            // bounded read: a misbehaving or hostile endpoint cannot OOM the
            // IDE. A real answer is tiny; 8 MB is orders of magnitude past it
            org.nmox.studio.core.http.HttpBodies.Capped read = org.nmox.studio.core.http.HttpBodies.readUtf8(in,
                    ANSWER_CAP_BYTES, Duration.ofNanos(Math.max(1, left)));
            if (exchange.ended() != null) {
                // a closed stream can read as a short body; it is not an answer
                throw new Ended(exchange.ended());
            }
            if (read.truncated()) {
                // the first 8 MB of a longer answer is not the answer: cut
                // in the middle it does not parse, and it used to be
                // reported as "did not answer with JSON"
                throw new TooLong();
            }
            return new Answer(response.statusCode(), read.text());
        } catch (org.nmox.studio.core.http.HttpBodies.StalledException stalled) {
            throw new Ended(exchange.ended() == null ? Ended.Why.TOO_SLOW : exchange.ended());
        } catch (IOException broken) {
            if (exchange.ended() != null) {
                throw new Ended(exchange.ended());
            }
            throw broken;
        } finally {
            alarm.cancel(false);
        }
    }

    /** What one question to the user's own model server came back as. */
    public record LocalProbe(boolean ok, String sentence) {
    }

    /**
     * Test Connection: ONE short fixed question to the address and model as
     * typed (not as saved), so a person can find out before pressing OK.
     * It sends none of the user's text, which is why it asks no consent.
     * It does send the key when one is given, to the host the same dialog
     * shows. Bounded by {@link KvasirLocal#TEST_TIMEOUT_SECONDS} in all;
     * blocking, so never on the paint thread; interrupting its thread
     * closes the connection. Every outcome is a sentence.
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
        String answer;
        try {
            // a key a header cannot carry is refused inside localPost, before
            // anything is sent, and its sentence comes back through the catch
            // below: it used to surface here as "answered, but not the way…"
            // about a server that had been sent nothing. ONE guard, in the
            // one place every local send passes (a second one here was the
            // same sentence twice, and no test could tell them apart)
            String body = KvasirProvider.localBody(model.get(),
                    List.of(new Turn("user", "Say OK.")), TEST_OUTPUT_TOKENS);
            answer = localPost(v.endpoint().chatCompletionsUrl(), body, apiKey,
                    KvasirLocal.TEST_TIMEOUT_SECONDS, new Exchange());
        } catch (IOException e) {
            return new LocalProbe(false, e.getMessage());
        }
        try {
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
     * The client a request to this endpoint is made with. An address on
     * this machine never consults a proxy selector
     * ({@link HttpClientFactory#unredirectedDirect()}): the law that lets
     * plain http through says the bytes stay here, and a selector could
     * hand them to another machine to deliver. An https address elsewhere
     * uses the machine's proxy settings like any other request (a company
     * gateway is often only reachable that way). Neither follows a redirect.
     */
    static HttpClient clientFor(KvasirEndpoint at) {
        return at.onThisMachine() ? HttpClientFactory.unredirectedDirect()
                : HttpClientFactory.unredirected();
    }

    /**
     * The URL the bytes are sent to. As typed, except that plain-http
     * {@code localhost} becomes a loopback ADDRESS
     * ({@link LoopbackUrls#literal}): the name is never put on the wire and
     * the machine's resolver is never asked what it means, so a hosts file
     * that maps it elsewhere changes nothing; and a server that bound only
     * {@code [::1]} (or only {@code 127.0.0.1}) is found either way. Blocking:
     * it probes a loopback port.
     */
    static String wireUrl(KvasirEndpoint at) {
        String typed = at.chatCompletionsUrl();
        if (at.https() || !"localhost".equals(at.host())) {
            return typed;
        }
        String origin = "http://localhost:" + at.port();
        String path = typed.substring(typed.indexOf('/', "http://".length()));
        return LoopbackUrls.literal(origin) + path;
    }

    /**
     * The post to a model server the user named. It differs from the
     * hosted post in these ways, each for a reason:
     * <ul>
     * <li>the address is read through {@link KvasirEndpoint} AGAIN here, so
     * no caller and no edited preference can post plain http to another
     * machine;</li>
     * <li>an address on this machine is connected to directly, as an
     * address, never through a proxy and never by the name
     * {@code localhost} ({@link #clientFor}, {@link #wireUrl});</li>
     * <li>no redirect is followed ({@link HttpClientFactory#unredirected()}):
     * the consent named one {@code host:port};</li>
     * <li>plain http is pinned to HTTP/1.1 ({@code CleartextHttp}: a
     * server that ignores the h2c upgrade would hang to the timeout);</li>
     * <li>the deadline is the caller's, minutes rather than seconds
     * ({@link KvasirLocal#TIMEOUT_SECONDS}), and it is one deadline for the
     * send and the answer together;</li>
     * <li>the status is read, because a compatible server's 404 for a
     * model it does not have is the commonest first-run failure and
     * deserves the model's name in the sentence;</li>
     * <li>an {@code error} in the body is the server's refusal whatever the
     * status says, and its words reach a person one way only: capped, on
     * one line, with the key taken out
     * ({@link KvasirLocal#serverSaid}).</li>
     * </ul>
     */
    static String localPost(String url, String jsonBody, char[] apiKey, int totalSeconds,
            Exchange exchange) throws IOException {
        KvasirEndpoint.Verdict verdict = KvasirEndpoint.parse(url);
        if (!verdict.ok()) {
            throw new IOException(verdict.sentence());
        }
        KvasirEndpoint at = verdict.endpoint();
        String keyHeader = KvasirLocal.sendableKey(apiKey);
        if (keyHeader == null) {
            throw new IOException(KvasirLocal.keyRefusal(apiKey).orElseThrow());
        }
        if (exchange.ended() == Ended.Why.STOPPED) {
            // stopped already: not even the loopback probe below is made
            throw new IOException(KvasirLocal.stoppedUnsent());
        }
        String target = wireUrl(at);
        Map<String, String> auth = KvasirProvider.LOCAL.authHeaders(keyHeader);
        HttpRequest request = request(target, jsonBody, auth, totalSeconds);
        Answer answer;
        try {
            answer = exchange(clientFor(at), request, Duration.ofSeconds(totalSeconds), exchange);
        } catch (Ended ended) {
            throw new IOException(switch (ended.why()) {
                // "the connection was closed" is said only when one may
                // have been opened
                case STOPPED -> ended.sent() ? KvasirLocal.stopped(at) : KvasirLocal.stoppedUnsent();
                case TOO_SLOW -> KvasirLocal.tooSlow(at);
                case INTERRUPTED -> "Interrupted while reaching KVASIR.";
            });
        } catch (TooLong tooLong) {
            throw new IOException(KvasirLocal.answerTooLong());
        } catch (IOException e) {
            // no cause chained; the transport's own words are used only for
            // a failed HTTPS handshake, bounded and with the key taken out
            throw new IOException(KvasirLocal.unreachable(at, e, keyHeader));
        }
        String asked = "";
        try {
            asked = new JSONObject(jsonBody).optString("model", "");
        } catch (RuntimeException notOurBody) {
            // the body is ours and is JSON; a caller's that is not names no model
        }
        java.util.Optional<String> refused = KvasirLocal.statusRefusal(at, answer.status(),
                asked, !auth.isEmpty(), KvasirLocal.serverSaid(answer.body(), keyHeader));
        if (refused.isPresent()) {
            throw new IOException(refused.get());
        }
        return answer.body();
    }

    /**
     * The request, with the key in its header. The JDK refuses a header
     * value it will not send by throwing an exception whose message quotes
     * the value; the key was checked before this, and if the JDK still
     * objects, what is thrown from here is our sentence and never its.
     */
    static HttpRequest request(String target, String jsonBody, Map<String, String> auth,
            int timeoutSeconds) throws IOException {
        try {
            HttpRequest.Builder builder = org.nmox.studio.core.http.CleartextHttp.pinVersion(
                    HttpRequest.newBuilder(URI.create(target)), target)
                    .timeout(Duration.ofSeconds(timeoutSeconds))
                    .header("content-type", "application/json");
            for (Map.Entry<String, String> h : auth.entrySet()) {
                builder.header(h.getKey(), h.getValue());
            }
            return builder
                    .POST(HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8))
                    .build();
        } catch (IllegalArgumentException refusedByTheJdk) {
            throw new IOException(KvasirLocal.keyUnsendable());
        }
    }

    private static String httpPost(KvasirProvider p, String url, String jsonBody, char[] apiKey,
            Exchange exchange) throws IOException {
        if (p == KvasirProvider.LOCAL) {
            return localPost(url, jsonBody, apiKey, KvasirLocal.TIMEOUT_SECONDS, exchange);
        }
        // The header API takes a String; the key is stringified only for
        // the lifetime of this request and never stored, logged, or
        // returned. It rides the provider's auth header only — never the
        // URL or the body. A key a header cannot carry is refused in our
        // own words first: the JDK's refusal quotes the value.
        String keyHeader = KvasirLocal.sendableKey(apiKey);
        if (keyHeader == null) {
            throw new IOException(KvasirLocal.keyUnsendable());
        }
        if (keyHeader.isEmpty()) {
            // a key of spaces is no key: never an empty auth header on the wire
            throw new IOException(noKeySentence(p));
        }
        HttpRequest request = request(url, jsonBody, p.authHeaders(keyHeader), TIMEOUT_SECONDS);
        try {
            // 4xx/5xx bodies from every vendor carry a JSON error we parse
            // for a real message; hand the body up rather than a status.
            // One deadline for the send and the body: a model API that
            // stalls mid-body held KVASIR's CONSULTING LED lit forever
            return exchange(HttpClientFactory.shared(), request,
                    Duration.ofSeconds(TIMEOUT_SECONDS), exchange).body();
        } catch (Ended ended) {
            throw new IOException(switch (ended.why()) {
                case STOPPED -> "Stopped. Nothing more is read from KVASIR.";
                case TOO_SLOW -> "Cannot reach KVASIR — HttpTimeoutException";
                case INTERRUPTED -> "Interrupted while reaching KVASIR.";
            });
        } catch (TooLong tooLong) {
            throw new IOException(KvasirLocal.answerTooLong());
        } catch (IOException e) {
            // no cause chained: a transport message could echo the key
            throw new IOException("Cannot reach KVASIR — " + e.getClass().getSimpleName());
        }
    }
}
