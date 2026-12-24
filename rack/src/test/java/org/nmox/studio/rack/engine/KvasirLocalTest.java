package org.nmox.studio.rack.engine;

import java.io.IOException;
import java.net.ConnectException;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.nio.channels.UnresolvedAddressException;
import java.util.List;
import java.util.Optional;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.rack.engine.KvasirClient.Turn;
import org.nmox.studio.rack.engine.KvasirProvider.Depth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * KVASIR's own-model provider without a socket: its settings (and that a
 * stored value is read through its law again), its place in the provider
 * table, its envelope and parse, and every sentence a failed send speaks.
 * The wire itself is {@link KvasirLocalWireTest}.
 */
class KvasirLocalTest {

    private static final KvasirProvider LOCAL = KvasirProvider.LOCAL;

    @BeforeEach
    @AfterEach
    void reset() {
        KvasirProvider.resetForTest();
    }

    private static KvasirEndpoint at(String url) {
        return KvasirEndpoint.parse(url).endpoint();
    }

    // ---- the provider table ------------------------------------------------

    @Test
    @DisplayName("LOCAL is the LAST provider, and the three before it keep their places and ids")
    void localIsAppended() {
        assertThat(KvasirProvider.values()).containsExactly(
                KvasirProvider.ANTHROPIC, KvasirProvider.OPENAI, KvasirProvider.GOOGLE, LOCAL);
        assertThat(List.of(KvasirProvider.ANTHROPIC.id(), KvasirProvider.OPENAI.id(),
                KvasirProvider.GOOGLE.id(), LOCAL.id()))
                .containsExactly("anthropic", "openai", "google", "local");
        assertThat(LOCAL.keyringName()).isEqualTo("nmox.kvasir.local.apikey");
        assertThat(LOCAL.envVars()).as("no environment variable: it could not say which server it is for")
                .isEmpty();
        assertThat(LOCAL.needsKey()).isFalse();
        for (KvasirProvider hosted : List.of(KvasirProvider.ANTHROPIC, KvasirProvider.OPENAI,
                KvasirProvider.GOOGLE)) {
            assertThat(hosted.needsKey()).as("%s still needs its key", hosted).isTrue();
            assertThat(hosted.notReady()).as("%s is always addressable", hosted).isEmpty();
        }
    }

    @Test
    @DisplayName("a provider choice saved before LOCAL existed reads back as itself; LOCAL round-trips by id")
    void oldSavedChoicesAreUnaffected() {
        for (KvasirProvider old : List.of(KvasirProvider.ANTHROPIC, KvasirProvider.OPENAI,
                KvasirProvider.GOOGLE)) {
            // what an older build wrote: the id string, never an index
            KvasirLocal.storeRawForTest(KvasirProvider.PROVIDER_PREF, old.id());
            assertThat(KvasirProvider.configured()).isEqualTo(old);
        }
        KvasirProvider.remember(LOCAL);
        assertThat(KvasirProvider.configured()).isEqualTo(LOCAL);
        assertThat(KvasirProvider.fromId("local")).contains(LOCAL);
        KvasirLocal.storeRawForTest(KvasirProvider.PROVIDER_PREF, "3");
        assertThat(KvasirProvider.configured()).as("an index is not an id: junk reads as Claude")
                .isEqualTo(KvasirProvider.ANTHROPIC);
    }

    @Test
    @DisplayName("the label is the product's sentence for it, and is the same word wherever a name is wanted")
    void label() {
        assertThat(LOCAL.label()).isEqualTo("Your own model (OpenAI-compatible)");
        assertThat(LOCAL.vendor()).isEqualTo(LOCAL.label());
        assertThat(LOCAL.product()).isEqualTo(LOCAL.label());
    }

    // ---- settings ----------------------------------------------------------

    @Test
    @DisplayName("nothing set: not ready, and it says to give an address and a model name")
    void notSet() {
        assertThat(KvasirLocal.url()).isEmpty();
        assertThat(LOCAL.notReady()).contains("No model server is set. Press KEY… on the KVASIR device "
                + "and give its address and a model name.");
        assertThat(LOCAL.model(Depth.FAST)).isEmpty();
        assertThat(LOCAL.endpoint("anything")).isEmpty();
        assertThat(LOCAL.depthLabel(Depth.FAST)).as("a dash until a model is named").isEqualTo("\u2014");
        assertThat(KvasirLocal.authority()).isEmpty();
        assertThat(KvasirLocal.onThisMachine()).isFalse();
    }

    @Test
    @DisplayName("save stores the normalised address and the names; DEEP blank means FAST's model")
    void saveAndRead() {
        assertThat(KvasirLocal.save("  HTTP://LocalHost:11434/v1/ ", " qwen2.5-coder:7b ", "  ")).isEmpty();
        assertThat(KvasirLocal.url()).isEqualTo("http://localhost:11434/v1");
        assertThat(LOCAL.model(Depth.FAST)).isEqualTo("qwen2.5-coder:7b");
        assertThat(LOCAL.model(Depth.DEEP)).as("DEEP defaults to FAST's value").isEqualTo("qwen2.5-coder:7b");
        assertThat(KvasirLocal.storedModel(Depth.DEEP)).as("nothing was stored for DEEP").isEmpty();
        assertThat(LOCAL.notReady()).isEmpty();
        assertThat(LOCAL.endpoint(LOCAL.model(Depth.FAST)))
                .isEqualTo("http://localhost:11434/v1/chat/completions");
        assertThat(KvasirLocal.authority()).isEqualTo("localhost:11434");
        assertThat(KvasirLocal.onThisMachine()).isTrue();
        assertThat(LOCAL.depthLabel(Depth.FAST)).isEqualTo("qwen2.5-coder:7b");

        assertThat(KvasirLocal.save("https://models.example.com/v1", "small", "lmstudio-community/big-GGUF")).isEmpty();
        assertThat(LOCAL.model(Depth.DEEP)).isEqualTo("lmstudio-community/big-GGUF");
        assertThat(KvasirLocal.onThisMachine()).isFalse();
        assertThat(KvasirLocal.save("https://models.example.com/v1", "small", "")).isEmpty();
        assertThat(LOCAL.model(Depth.DEEP)).as("clearing DEEP falls back to FAST again").isEqualTo("small");
    }

    @Test
    @DisplayName("a refused save writes NOTHING and returns the sentence: a bad address, no model, a bad model")
    void refusedSaveWritesNothing() {
        assertThat(KvasirLocal.save("http://localhost:11434/v1", "llama3.2", "")).isEmpty();

        assertThat(KvasirLocal.save("http://models.example.com/v1", "other", "deep"))
                .hasValueSatisfying(s -> assertThat(s).contains("models.example.com").contains("https://"));
        assertThat(KvasirLocal.save("http://localhost:11434/v1", "   ", ""))
                .contains("Name the model your server should use, exactly as the server lists it.");
        assertThat(KvasirLocal.save("http://localhost:11434/v1", "two\nlines", ""))
                .contains("A model name is one line of at most 200 characters.");
        assertThat(KvasirLocal.save("http://localhost:11434/v1", "ok", "x".repeat(201)))
                .contains("A model name is one line of at most 200 characters.");
        assertThat(KvasirLocal.save("", "ok", "")).isPresent();

        assertThat(KvasirLocal.url()).as("none of the five refused saves changed anything")
                .isEqualTo("http://localhost:11434/v1");
        assertThat(LOCAL.model(Depth.FAST)).isEqualTo("llama3.2");
        assertThat(KvasirLocal.cleanModel("x".repeat(200))).isPresent();
    }

    @Test
    @DisplayName("a stored address is read through the URL law again: one edited into plain http elsewhere is not trusted")
    void aStoredAddressIsReadThroughTheLaw() {
        assertThat(KvasirLocal.save("http://localhost:11434/v1", "llama3.2", "")).isEmpty();
        KvasirLocal.storeRawForTest(KvasirLocal.URL_PREF, "http://models.example.com/v1");
        assertThat(LOCAL.notReady())
                .hasValueSatisfying(s -> assertThat(s).contains("models.example.com").contains("https://"));
        assertThat(LOCAL.endpoint("llama3.2")).as("no URL is built from a refused address").isEmpty();
        assertThat(KvasirLocal.authority()).isEmpty();

        KvasirLocal.storeRawForTest(KvasirLocal.URL_PREF, "https://key:secret@models.example.com/v1");
        assertThat(LOCAL.notReady()).isPresent();
        KvasirLocal.storeRawForTest(KvasirLocal.URL_PREF, "http://localhost:11434/v1");
        KvasirLocal.storeRawForTest(LOCAL.modelPref(Depth.FAST), "x".repeat(KvasirLocal.MAX_MODEL_CHARS + 1));
        assertThat(LOCAL.model(Depth.FAST)).as("a stored name is re-checked too").isEmpty();
        assertThat(LOCAL.notReady()).contains("Name the model your server should use, exactly as the server lists it.");
    }

    // ---- model resolution --------------------------------------------------

    @Test
    @DisplayName("LOCAL sends its own names as they are, and maps another provider's remembered id onto its own depth")
    void resolve() {
        KvasirLocal.save("http://localhost:11434/v1", "qwen2.5-coder:7b", "hf.co/acme/Big Model:Q4_K_M");
        assertThat(LOCAL.resolve("qwen2.5-coder:7b")).isEqualTo("qwen2.5-coder:7b");
        assertThat(LOCAL.resolve("hf.co/acme/Big Model:Q4_K_M")).as("slashes, spaces and colons are fine")
                .isEqualTo("hf.co/acme/Big Model:Q4_K_M");
        assertThat(LOCAL.resolve("")).isEqualTo("qwen2.5-coder:7b");
        assertThat(LOCAL.resolve(KvasirClient.MODEL_SONNET)).as("a remembered Claude DEEP is LOCAL's DEEP")
                .isEqualTo("hf.co/acme/Big Model:Q4_K_M");
        assertThat(LOCAL.resolve("gpt-5-mini")).as("a retired foreign id is still a depth")
                .isEqualTo("qwen2.5-coder:7b");
        assertThat(LOCAL.resolve("some-other:tag")).as("an explicit custom name passes").isEqualTo("some-other:tag");
        assertThat(LOCAL.resolve("two\nlines")).isEqualTo("qwen2.5-coder:7b");
        assertThat(KvasirProvider.ANTHROPIC.resolve("qwen2.5-coder:7b"))
                .as("and LOCAL's name never rides a Claude request").isEqualTo(KvasirClient.MODEL_HAIKU);
        assertThat(KvasirProvider.GOOGLE.resolve("hf.co/acme/Big Model:Q4_K_M"))
                .isEqualTo(KvasirProvider.GOOGLE.model(Depth.DEEP));
    }

    @Test
    @DisplayName("an unset LOCAL claims no id: a blank is nobody's model, on any provider")
    void blankIsNobodysModel() {
        assertThat(LOCAL.depthOf("")).isEmpty();
        assertThat(LOCAL.depthOf("   ")).isEmpty();
        assertThat(KvasirProvider.depthOfAny("")).isEmpty();
        assertThat(KvasirProvider.depthOfAny("never-shipped-by-anyone")).isEmpty();
    }

    // ---- envelope and parse ------------------------------------------------

    @Test
    @DisplayName("the envelope is model, messages, stream:false, max_tokens: the fields every compatible server takes")
    void envelope() {
        KvasirLocal.save("http://localhost:11434/v1", "llama3.2", "");
        JSONObject body = new JSONObject(LOCAL.requestBody("llama3.2",
                List.of(new Turn("user", "hello"), new Turn("assistant", "hi"), new Turn("user", "why"))));
        assertThat(body.keySet()).containsExactlyInAnyOrder("model", "messages", "stream", "max_tokens");
        assertThat(body.getString("model")).isEqualTo("llama3.2");
        assertThat(body.getBoolean("stream")).isFalse();
        assertThat(body.getInt("max_tokens")).isEqualTo(KvasirProvider.OUTPUT_TOKENS);
        assertThat(body.has("max_completion_tokens")).as("LM Studio's parameter list does not have it").isFalse();
        assertThat(body.getJSONArray("messages").length()).isEqualTo(3);
        assertThat(body.getJSONArray("messages").getJSONObject(1).getString("role")).isEqualTo("assistant");
    }

    @Test
    @DisplayName("a model name with quotes, a backslash and a slash is a JSON string value, escaped, and nothing else")
    void aHostileModelNameStaysAString() {
        String name = "evil\",\"stream\":true,\"x\":\"\\/../v2";
        assertThat(KvasirLocal.save("http://localhost:11434/v1", name, "")).isEmpty();
        String raw = LOCAL.requestBody(LOCAL.model(Depth.FAST), List.of(new Turn("user", "q")));
        JSONObject body = new JSONObject(raw);
        assertThat(body.getString("model")).isEqualTo(name);
        assertThat(body.getBoolean("stream")).as("the name could not add or change a field").isFalse();
        assertThat(body.keySet()).containsExactlyInAnyOrder("model", "messages", "stream", "max_tokens");
        assertThat(raw).contains("evil\\\",\\\"stream\\\":true");
        assertThat(LOCAL.endpoint(name)).as("and it never reaches the URL")
                .isEqualTo("http://localhost:11434/v1/chat/completions");
    }

    private static String chat(String content) {
        return new JSONObject().put("choices", new org.json.JSONArray().put(new JSONObject()
                .put("message", new JSONObject().put("role", "assistant").put("content", content))
                .put("finish_reason", "stop"))).toString();
    }

    @Test
    @DisplayName("the answer is choices[0].message.content; a leading <think> block is dropped")
    void parse() throws IOException {
        assertThat(LOCAL.parse(chat("  Fix the import.  "))).isEqualTo("Fix the import.");
        assertThat(LOCAL.parse(chat("<think>\nthe user wants X\n</think>\n\nFix the import.")))
                .isEqualTo("Fix the import.");
        assertThat(LOCAL.parse(chat("Use <think> tags in your prompt.")))
                .as("only a LEADING block is thinking").isEqualTo("Use <think> tags in your prompt.");
        assertThat(KvasirProvider.OPENAI.parse(chat("<think>x</think>kept")))
                .as("OpenAI's own parse is untouched").isEqualTo("<think>x</think>kept");
    }

    @Test
    @DisplayName("an empty answer is an error, never an empty string: blank, null, all thinking, no choices")
    void anEmptyAnswerIsAnError() {
        for (String empty : List.of(chat(""), chat("   "),
                new JSONObject().put("choices", new org.json.JSONArray()).toString(),
                new JSONObject().toString(),
                "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":null}}]}")) {
            assertThatThrownBy(() -> LOCAL.parse(empty)).as(empty)
                    .isInstanceOf(IOException.class).hasMessage("KVASIR returned no explanation.");
        }
        assertThatThrownBy(() -> LOCAL.parse("<html>502 Bad Gateway</html>"))
                .isInstanceOf(IOException.class).hasMessageContaining("JSON");
    }

    private static final String THINKING_ONLY = "The model spent its whole answer thinking and never answered. "
            + "This app asks for at most 4,096 tokens for an answer, thinking included. "
            + "Name a model that answers directly, or turn its thinking off on the server.";

    @Test
    @DisplayName("THE THINKING-ONLY SENTENCE IS TRUE OF THIS APP: it names the cap the app itself sends, read from the constant the request is built with, and does not send the person to raise a limit on the server")
    void theThinkingOnlySentenceNamesTheAppsOwnCap() {
        // it used to say "Raise its token limit on the server": the limit in
        // force is the max_tokens this app puts in every request
        assertThat(KvasirLocal.thinkingOnly()).isEqualTo(THINKING_ONLY).doesNotContain("Raise");
        assertThat(KvasirProvider.OUTPUT_TOKENS).isEqualTo(4096);
        assertThat(KvasirLocal.thinkingOnly())
                .as("the number is the constant's, formatted for the reader")
                .contains(java.text.NumberFormat.getIntegerInstance().format(KvasirProvider.OUTPUT_TOKENS));
        String body = LOCAL.requestBody("m", List.of(new KvasirClient.Turn("user", "q")));
        assertThat(new org.json.JSONObject(body).getInt("max_tokens"))
                .as("and it is the cap the request carries").isEqualTo(KvasirProvider.OUTPUT_TOKENS);
    }

    @Test
    @DisplayName("A THINK TAG IS ASCII: <thınk> with a dotless i and <thin\u212A> with a Kelvin sign are the answer's own text, not thought blocks (Unicode case folding made both tags)")
    void aThinkTagIsAsciiOnly() throws IOException {
        String dotless = "<th\u0131nk>not a tag</th\u0131nk> and the answer";
        String kelvin = "<thin\u212A>not a tag</thin\u212A> and the answer";
        assertThat(KvasirProvider.withoutThinking(dotless)).isEqualTo(dotless);
        assertThat(KvasirProvider.withoutThinking(kelvin)).isEqualTo(kelvin);
        assertThat(LOCAL.parse(chat(dotless))).as("it is shown, not dropped as thinking").isEqualTo(dotless);
        assertThat(LOCAL.parse(chat(kelvin))).isEqualTo(kelvin);
        // a real opener is closed only by a real closer
        assertThat(KvasirProvider.withoutThinking("<think>a</th\u0131nk>b</think>c")).isEqualTo("c");
        assertThat(KvasirProvider.withoutThinking("<think>a</thin\u212A>b</THINK>c")).isEqualTo("c");
        // and ASCII case still does not matter
        assertThat(KvasirProvider.withoutThinking("<ThInK>x</tHiNk>answer")).isEqualTo("answer");
    }

    @Test
    @DisplayName("ALL THINKING SAYS SO: a block never closed, a block with nothing after it, or reasoning in its own field, says why there is no answer and what to change")
    void allThinkingSaysWhy() {
        for (String thought : List.of(
                chat("<think>I was cut off at max_tokens"),
                chat("<think>only thinking</think>"),
                chat("<THINK>shouting, and never closed"),
                chat("\n\n<think>a</think>\n<think>b</think>\n"),
                "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"\",\"reasoning_content\":\"thinking\"}}]}",
                "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"  \",\"reasoning\":\"thinking\"}}]}")) {
            assertThatThrownBy(() -> LOCAL.parse(thought)).as(thought)
                    .isInstanceOf(IOException.class).hasMessage(THINKING_ONLY);
        }
        // DECIDED: an answer that merely begins with the literal tag and never
        // closes it cannot be told from a thought cut short, and is read as one
        assertThatThrownBy(() -> LOCAL.parse(chat("<think> is the tag DeepSeek uses for its reasoning")))
                .isInstanceOf(IOException.class).hasMessage(THINKING_ONLY);
    }

    @Test
    @DisplayName("A LETTER THAT GROWS WHEN LOWER-CASED CUTS NOTHING: one dotted capital I (U+0130) in the thinking leaves the answer whole, and fifty do not throw")
    void aLetterThatGrowsInLowerCaseCutsNothing() throws IOException {
        // measured 2026-12-23: the closing tag was found in a lower-cased copy
        // and the original cut at that index. U+0130 lower-cases to TWO
        // characters, so one of them ate the answer's first letter and fifty
        // threw StringIndexOutOfBounds out of every engine
        assertThat(LOCAL.parse(chat("<think>\u0130stanbul</think>Fix the import.")))
                .isEqualTo("Fix the import.");
        assertThat(LOCAL.parse(chat("<think>" + "\u0130".repeat(50) + "</think>ok"))).isEqualTo("ok");
        assertThat(LOCAL.parse(chat("<think>a</think>\u0130zmir is the answer")))
                .as("and one in the answer is the answer's").isEqualTo("\u0130zmir is the answer");
        assertThat(KvasirProvider.withoutThinking("<THINK>\u0130</THINK> \u0130 <think> stays"))
                .isEqualTo("\u0130 <think> stays");
    }

    @Test
    @DisplayName("the thinking is dropped in ONE pass: four hundred thousand leading blocks, and one block of four megabytes, are read in the time a linear scan takes")
    void thinkingIsDroppedInOnePass() {
        // measured 2026-12-23: 400,000 leading <think></think> blocks (6 MB,
        // under the answer cap) did not finish in 25 s: every block copied and
        // lower-cased everything after it. That is about 10^12 character
        // copies; a single pass is 6 * 10^6. The budget below is a thousand
        // times what the single pass takes and a thousandth of the old cost.
        String manyBlocks = "<think></think>".repeat(400_000) + "answer";
        String oneLongBlock = "<think>" + "<".repeat(4_000_000) + "</think>answer";
        String neverClosed = "<think></think>".repeat(200_000) + "<think>" + "</thin".repeat(300_000);
        org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(java.time.Duration.ofSeconds(20), () -> {
            assertThat(KvasirProvider.withoutThinking(manyBlocks)).isEqualTo("answer");
            assertThat(KvasirProvider.withoutThinking(oneLongBlock)).isEqualTo("answer");
            assertThat(KvasirProvider.withoutThinking(neverClosed)).isEmpty();
        });
    }

    @Test
    @DisplayName("no answer text with the thinking in its own field says 'spent its whole answer thinking' whether the content is empty, null or absent")
    void thinkingInItsOwnFieldWithNoContent() {
        for (String thought : List.of(
                "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":null,\"reasoning_content\":\"thinking\"}}]}",
                "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"reasoning_content\":\"thinking\"}}]}",
                "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":null,\"reasoning\":\"thinking\"}}]}")) {
            assertThatThrownBy(() -> LOCAL.parse(thought)).as(thought)
                    .isInstanceOf(IOException.class).hasMessage(THINKING_ONLY);
        }
    }

    @Test
    @DisplayName("every LEADING think block is dropped, in any letter case; one in the middle of an answer, or nested, is left as written")
    void thinkBlocks() throws IOException {
        assertThat(LOCAL.parse(chat("<THINK>x</THINK>answer"))).isEqualTo("answer");
        assertThat(LOCAL.parse(chat("<Think>x</tHINK>\n\nanswer"))).isEqualTo("answer");
        assertThat(LOCAL.parse(chat("<think>a</think><think>b</think>answer")))
                .as("a second leading block is thinking too").isEqualTo("answer");
        assertThat(LOCAL.parse(chat("<think>a</think>\n \n<THINK>b</THINK>\n\nanswer"))).isEqualTo("answer");
        assertThat(LOCAL.parse(chat("Sure. <think>a</think>answer")))
                .as("not leading: left alone").isEqualTo("Sure. <think>a</think>answer");
        assertThat(LOCAL.parse(chat("<think>a<think>b</think>c</think>answer")))
                .as("nested: the first close ends the block, the rest is the answer as written")
                .isEqualTo("c</think>answer");
        assertThat(LOCAL.parse(chat("<think> is the tag; close it with </think> and the answer follows")))
                .isEqualTo("and the answer follows");
        assertThat(LOCAL.parse("{\"error\":null,\"choices\":[{\"message\":{\"content\":\"ok\"}}]}"))
                .as("a null error is no error").isEqualTo("ok");
        assertThat(LOCAL.parse("{\"choices\":[{\"message\":{\"content\":\"answer\",\"reasoning_content\":\"t\"}}]}"))
                .as("reasoning beside a real answer changes nothing").isEqualTo("answer");
    }

    @Test
    @DisplayName("a server's error handed up by any transport is capped and on one line, whatever the status was")
    void aParsedErrorIsCapped() {
        String long1200 = "x".repeat(1200);
        for (String body : List.of("{\"error\":\"boom\\n" + long1200 + "\"}",
                "{\"error\":{\"message\":\"boom\\n" + long1200 + "\"}}")) {
            assertThatThrownBy(() -> LOCAL.parse(body)).isInstanceOf(IOException.class)
                    .satisfies(e -> {
                        assertThat(e.getMessage()).startsWith("KVASIR error: boom x").doesNotContain("\n");
                        assertThat(e.getMessage().length())
                                .isLessThanOrEqualTo("KVASIR error: ".length() + KvasirLocal.MAX_SAID_CHARS + 1);
                    });
        }
    }

    @Test
    @DisplayName("an error is the server's own words, whether it is an object or a bare string")
    void errorShapes() {
        assertThatThrownBy(() -> LOCAL.parse("{\"error\":{\"message\":\"context length exceeded\"}}"))
                .isInstanceOf(IOException.class).hasMessage("KVASIR error: context length exceeded");
        assertThatThrownBy(() -> LOCAL.parse("{\"error\":\"model is loading\"}"))
                .isInstanceOf(IOException.class).hasMessage("KVASIR error: model is loading");
    }

    // ---- the sentences of a failed send -------------------------------------

    @Test
    @DisplayName("connection refused: nothing is listening at host:port; is your model server running?")
    void refusedSentence() {
        assertThat(KvasirLocal.unreachable(at("http://localhost:11434/v1"), new ConnectException("Connection refused")))
                .isEqualTo("Nothing is listening at localhost:11434. Is your model server running?");
    }

    @Test
    @DisplayName("each way of not getting an answer has its own sentence, and none repeats the transport's message")
    void unreachableSentences() {
        KvasirEndpoint gw = at("https://gateway.example.com/v1");
        ConnectException unresolved = new ConnectException("SECRET-IN-MESSAGE");
        unresolved.initCause(new UnresolvedAddressException());
        assertThat(KvasirLocal.unreachable(gw, unresolved))
                .isEqualTo("The name gateway.example.com does not resolve to an address.");
        assertThat(KvasirLocal.unreachable(gw, new HttpTimeoutException("SECRET-IN-MESSAGE")))
                .isEqualTo("The model at gateway.example.com:443 took too long to answer. A model on your own "
                        + "machine can take a while to load: try again, or name a smaller model.");
        assertThat(KvasirLocal.unreachable(gw, new HttpConnectTimeoutException("SECRET-IN-MESSAGE")))
                .isEqualTo("Cannot reach gateway.example.com:443 (HttpConnectTimeoutException).");
        assertThat(KvasirLocal.unreachable(gw, new IOException("SECRET-IN-MESSAGE")))
                .isEqualTo("Cannot reach gateway.example.com:443 (IOException).");
    }

    private static javax.net.ssl.SSLHandshakeException handshake(String said, Throwable cause) {
        javax.net.ssl.SSLHandshakeException failed = new javax.net.ssl.SSLHandshakeException(said);
        failed.initCause(cause);
        return failed;
    }

    @Test
    @DisplayName("A FAILED HTTPS CONNECTION SAYS WHICH FAILURE: not HTTPS at all, a certificate nobody vouches for, a certificate for another name, or the runtime's own reason")
    void httpsFailuresSayWhich() {
        // measured 2026-12-23: https typed against a server that speaks plain
        // http said "Its certificate is not one this app trusts", with no
        // certificate involved. The shapes below are JDK 25's own.
        KvasirEndpoint gw = at("https://gateway.example.com/v1");
        String notHttps = "The server at gateway.example.com:443 did not answer in HTTPS. If it speaks plain "
                + "http, write http:// (allowed only on this machine).";
        assertThat(KvasirLocal.unreachable(gw,
                new javax.net.ssl.SSLException("Unrecognized SSL message, plaintext connection?")))
                .isEqualTo(notHttps);
        assertThat(KvasirLocal.unreachable(gw,
                new javax.net.ssl.SSLException("Unsupported or unrecognized SSL message")))
                .isEqualTo(notHttps);

        String untrusted = "No trusted HTTPS connection could be made to gateway.example.com:443. "
                + "Its certificate is not one this app trusts.";
        assertThat(KvasirLocal.unreachable(gw, handshake("(certificate_unknown) PKIX path building failed",
                new java.security.cert.CertificateException("PKIX path building failed",
                        new java.security.cert.CertPathBuilderException("unable to find valid certification path")))))
                .as("no path to a trusted root (self-signed, a private CA)").isEqualTo(untrusted);
        assertThat(KvasirLocal.unreachable(gw, handshake("PKIX path validation failed",
                new java.security.cert.CertPathValidatorException("validity check failed"))))
                .as("expired, revoked").isEqualTo(untrusted);
        assertThat(KvasirLocal.unreachable(gw, handshake("bad_certificate",
                new java.security.cert.CertificateException("some other certificate fault"))))
                .as("any other fault of the certificate").isEqualTo(untrusted);

        String otherName = "The certificate of the server at gateway.example.com:443 was issued for another "
                + "name. Type the address with the name the certificate carries.";
        for (String jdkSays : List.of("No subject alternative DNS name matching gateway.example.com found.",
                "No subject alternative names matching IP address 10.0.0.7 found",
                "No subject alternative names present", "No name matching gateway.example.com found")) {
            assertThat(KvasirLocal.unreachable(gw, handshake(jdkSays,
                    new java.security.cert.CertificateException(jdkSays)))).as(jdkSays).isEqualTo(otherName);
        }

        assertThat(KvasirLocal.unreachable(gw,
                new javax.net.ssl.SSLHandshakeException("Remote host terminated the handshake")))
                .as("anything else, in the runtime's own words")
                .isEqualTo("No HTTPS connection could be made to gateway.example.com:443: "
                        + "SSLHandshakeException: Remote host terminated the handshake");
        assertThat(KvasirLocal.unreachable(gw, new javax.net.ssl.SSLException((String) null)))
                .isEqualTo("No HTTPS connection could be made to gateway.example.com:443: SSLException");
    }

    @Test
    @DisplayName("the runtime's own reason is shown with the key taken out, no control or direction characters, and capped")
    void theRuntimesReasonIsMadeFitToShow() {
        KvasirEndpoint gw = at("https://gateway.example.com/v1");
        assertThat(KvasirLocal.unreachable(gw,
                new javax.net.ssl.SSLException("alert near sk-local-123\u001b[31m \u202Edesrever\n line two"),
                "sk-local-123"))
                .isEqualTo("No HTTPS connection could be made to gateway.example.com:443: "
                        + "SSLException: alert near \u2026[31m desrever line two");
        String capped = KvasirLocal.unreachable(gw, new javax.net.ssl.SSLException("x".repeat(5000)), "");
        assertThat(capped).hasSize(("No HTTPS connection could be made to gateway.example.com:443: ").length()
                + KvasirLocal.MAX_REASON_CHARS + 1).endsWith("\u2026");
    }

    @Test
    @DisplayName("a 404 says which model was asked for, and where the address should end")
    void notFoundSentence() {
        assertThat(KvasirLocal.statusRefusal(at("http://localhost:11434/v1"), 404, "llama9:70b", false, ""))
                .contains("The server at localhost:11434 answered 404 (not found) when asked for the model "
                        + "llama9:70b. Check the model name, and that the address ends where the API of the "
                        + "server begins, usually /v1.");
        assertThat(KvasirLocal.statusRefusal(at("http://localhost:11434/v1"), 404, "llama9:70b", false,
                "model \"llama9:70b\" not found, try pulling it first").orElseThrow())
                .endsWith("usually /v1. The server said: model \"llama9:70b\" not found, try pulling it first");
    }

    @Test
    @DisplayName("401 and 403 say whether a key was sent; a redirect is not followed; any other status is named")
    void statusSentences() {
        KvasirEndpoint gw = at("https://gateway.example.com/v1");
        assertThat(KvasirLocal.statusRefusal(gw, 200, "m", false, "")).isEmpty();
        assertThat(KvasirLocal.statusRefusal(gw, 204, "m", false, "")).isEmpty();
        assertThat(KvasirLocal.statusRefusal(gw, 401, "m", true, ""))
                .contains("The server at gateway.example.com:443 refused the key (HTTP 401).");
        assertThat(KvasirLocal.statusRefusal(gw, 403, "m", false, ""))
                .contains("The server at gateway.example.com:443 asked for a key (HTTP 403) and none is stored "
                        + "for it. Press KEY… on the KVASIR device to add one.");
        for (int redirect : new int[]{301, 302, 303, 307, 308}) {
            assertThat(KvasirLocal.statusRefusal(gw, redirect, "m", true, "ignored"))
                    .contains("The server at gateway.example.com:443 answered with a redirect, and KVASIR does "
                            + "not follow one to another address. Type the address the model server itself "
                            + "answers at.");
        }
        // 304 "not modified" sends nobody anywhere, and neither do the other
        // 3xx codes that are not redirects: each is named as the status it is
        for (int notARedirect : new int[]{300, 304, 305, 306, 399}) {
            assertThat(KvasirLocal.statusRefusal(gw, notARedirect, "m", true, ""))
                    .contains("The server at gateway.example.com:443 answered HTTP " + notARedirect + ".");
        }
        assertThat(KvasirLocal.statusRefusal(gw, 500, "m", true, "out of memory"))
                .contains("The server at gateway.example.com:443 answered HTTP 500. The server said: out of memory");
        assertThat(KvasirLocal.statusRefusal(gw, 503, "m", true, null))
                .contains("The server at gateway.example.com:443 answered HTTP 503.");
    }

    @Test
    @DisplayName("the server's own message is quoted from error.message or a bare error string, capped, never with the key")
    void serverSaid() {
        assertThat(KvasirLocal.serverSaid("{\"error\":{\"message\":\"model not found\"}}", "")).isEqualTo("model not found");
        assertThat(KvasirLocal.serverSaid("{\"error\":\"model  is\\nloading\"}", null))
                .as("one line").isEqualTo("model is loading");
        assertThat(KvasirLocal.serverSaid("<html>404 page not found</html>", "")).as("a page is not quoted").isEmpty();
        assertThat(KvasirLocal.serverSaid("{\"detail\":\"x\"}", "")).isEmpty();
        assertThat(KvasirLocal.serverSaid(null, "")).isEmpty();
        assertThat(KvasirLocal.serverSaid("{\"error\":{\"message\":\"bad key sk-local-123 given\"}}", "sk-local-123"))
                .as("a server that echoes the key does not get it repeated").isEqualTo("bad key \u2026 given");
        String longSaid = KvasirLocal.serverSaid(
                new JSONObject().put("error", "x".repeat(5000)).toString(), "");
        assertThat(longSaid.length()).isEqualTo(KvasirLocal.MAX_SAID_CHARS + 1);
    }

    @Test
    @DisplayName("A SERVER'S WORDS CANNOT STEER THE SCREEN: escape sequences, other control characters and the characters that reorder or hide text are taken out; the joiners a script needs stay")
    void aServersWordsCannotSteerTheScreen() {
        // measured 2026-12-23: ESC and U+202E in error.message reached the
        // LCD, the status line and whatever the sentence was pasted into
        String steered = new JSONObject().put("error", new JSONObject().put("message",
                "bad\u001b[2J request \u202Edesrever\u202C \u2066iso\u2069 \u200Fmark\u0007 \u0000nul \u009Bcsi "
                + "soft\u00ADhyphen bom\uFEFF")).toString();
        assertThat(KvasirLocal.serverSaid(steered, ""))
                .isEqualTo("bad[2J request desrever iso mark nul csi softhyphen bom");
        // U+200C between two Persian letters decides how they join
        String persian = "\u0645\u06CC\u200C\u062E\u0648\u0627\u0647\u0645";
        assertThat(KvasirLocal.serverSaid(new JSONObject().put("error", persian).toString(), ""))
                .isEqualTo(persian);
        assertThat(KvasirLocal.serverSaid(new JSONObject().put("error", "a\u00A0b\u2028c\u2029d\te").toString(), ""))
                .as("every kind of space and line end is one space").isEqualTo("a b c d e");
        assertThat(KvasirLocal.shown("  \u001b  ", "", 10)).isEmpty();
    }

    // ---- the setup gate the engines ask -------------------------------------

    @Test
    @DisplayName("the setup gate: a hosted provider needs its key; LOCAL needs none but needs an address and a model")
    void setupGate() {
        KvasirClient.Transport never = (url, body, key) -> {
            throw new AssertionError("the setup gate posts nothing");
        };
        KvasirClient claude = new KvasirClient(never, () -> KvasirProvider.ANTHROPIC);
        assertThat(claude.setupRefusal(null)).contains("No API key for Claude (Anthropic). Set one on the "
                + "KVASIR device (KEY…) or export ANTHROPIC_API_KEY / CLAUDE_API_KEY.");
        assertThat(claude.setupRefusal(new char[0])).isPresent();
        assertThat(claude.setupRefusal("sk".toCharArray())).isEmpty();
        // a key of nothing but spaces is no key: it used to pass this gate
        // and go out as an empty header
        for (String blank : List.of(" ", "   ", "\t", " \r\n ", "\u0000")) {
            assertThat(claude.setupRefusal(blank.toCharArray())).as("a key of %d blank characters", blank.length())
                    .hasValueSatisfying(s -> assertThat(s).startsWith("No API key for Claude (Anthropic)."));
            assertThat(KvasirClient.noKey(blank.toCharArray())).isTrue();
        }
        assertThat(KvasirClient.noKey(null)).isTrue();
        assertThat(KvasirClient.noKey(new char[0])).isTrue();
        assertThat(KvasirClient.noKey(" k ".toCharArray())).isFalse();

        KvasirClient local = new KvasirClient(never, () -> LOCAL);
        assertThat(local.setupRefusal(null)).as("no address yet")
                .hasValueSatisfying(s -> assertThat(s).startsWith("No model server is set."));
        KvasirLocal.save("http://localhost:11434/v1", "llama3.2", "");
        assertThat(local.setupRefusal(null)).as("no key is not a refusal for LOCAL").isEmpty();
        assertThat(local.setupRefusal(new char[0])).isEmpty();
        assertThat(local.setupRefusal("optional".toCharArray())).isEmpty();
    }

    @Test
    @DisplayName("an unset LOCAL posts nothing even when a caller skips the gate: send refuses with the same sentence")
    void sendRefusesWhenNotReady() {
        boolean[] posted = {false};
        KvasirClient local = new KvasirClient((url, body, key) -> {
            posted[0] = true;
            return chat("should never be asked");
        }, () -> LOCAL);
        assertThatThrownBy(() -> local.converse(List.of(new Turn("user", "q")), "", null))
                .isInstanceOf(IOException.class).hasMessageStartingWith("No model server is set.");
        assertThat(posted[0]).isFalse();
        Optional<String> ready = KvasirLocal.save("http://localhost:11434/v1", "llama3.2", "");
        assertThat(ready).isEmpty();
    }

    @Test
    @DisplayName("the timeouts are named and total: five minutes for an ask, thirty seconds for Test Connection")
    void timeouts() {
        assertThat(KvasirLocal.TIMEOUT_SECONDS).isEqualTo(300);
        assertThat(KvasirLocal.TEST_TIMEOUT_SECONDS).isEqualTo(30);
    }

    @Test
    @DisplayName("what is missing, as a kind: nothing set, an address the law refuses, no model named, ready")
    void setupKinds() {
        assertThat(KvasirLocal.setup()).isEqualTo(KvasirLocal.Setup.NOT_SET);
        assertThat(KvasirLocal.save("http://localhost:11434/v1", "llama3.2", "")).isEmpty();
        assertThat(KvasirLocal.setup()).isEqualTo(KvasirLocal.Setup.READY);
        assertThat(KvasirLocal.notReady()).isEmpty();
        KvasirLocal.storeRawForTest(KvasirLocal.URL_PREF, "http://models.example.com/v1");
        assertThat(KvasirLocal.setup()).isEqualTo(KvasirLocal.Setup.ADDRESS_REFUSED);
        assertThat(KvasirLocal.notReady()).hasValueSatisfying(s -> assertThat(s).contains("models.example.com"));
        KvasirLocal.storeRawForTest(KvasirLocal.URL_PREF, "http://localhost:11434/v1");
        KvasirLocal.storeRawForTest(LOCAL.modelPref(Depth.FAST), "");
        assertThat(KvasirLocal.setup()).isEqualTo(KvasirLocal.Setup.NO_MODEL);
    }

    // ---- one ask, read once (the pin) ---------------------------------------

    /** Records what was posted, and runs a hook first: the place a test changes the settings mid-ask. */
    private static final class Spy implements KvasirClient.Transport {

        final java.util.List<String> urls = new java.util.ArrayList<>();
        final java.util.List<String> keys = new java.util.ArrayList<>();
        final java.util.List<String> models = new java.util.ArrayList<>();
        Runnable beforeAnswering = () -> { };

        @Override
        public String post(String url, String jsonBody, char[] apiKey) {
            urls.add(url);
            keys.add(apiKey == null ? null : new String(apiKey));
            models.add(new JSONObject(jsonBody).optString("model"));
            beforeAnswering.run();
            return chat("Fix the import.");
        }
    }

    @Test
    @DisplayName("ONE ASK, READ ONCE: an address changed between the key being fetched and the send does not redirect the send (the key was fetched for the first server)")
    void theSendGoesWhereTheKeyWasFetchedFor() {
        assertThat(KvasirLocal.save("https://gateway.example.com/v1", "corp-model", "")).isEmpty();
        Spy spy = new Spy();
        KvasirClient client = new KvasirClient(spy, KvasirProvider::configured);
        KvasirProvider.remember(LOCAL);
        // the key source stands for the keychain read: it answers for the
        // server in force, and by the time it returns the person has
        // pointed KVASIR at another server
        AskKvasirEngine engine = new AskKvasirEngine(client, () -> {
            char[] key = ("key-for-" + KvasirLocal.authority()).toCharArray();
            assertThat(KvasirLocal.save("http://localhost:11434/v1", "llama3.2", "")).isEmpty();
            return key;
        }, convo -> true);
        KvasirConversation convo = new KvasirConversation(
                new KvasirClient.CodeQuestion("A.java", "text/x-java", "int a;", "why?"));
        AskKvasirEngine.Result result = engine.converse(convo, "why?", LOCAL.model(Depth.FAST));

        // THE NOTE IS THIS APP'S, NOT THE MODEL'S: it stands under the answer
        // for the reader and is never sent back as something the model said
        // (it used to be recorded as the model's turn and re-sent on follow-ups)
        String note = "This answer came from the server at gateway.example.com:443, the address in force "
                + "when the question was asked. The address has been changed since.";
        assertThat(convo.history().get(1).text()).as("the model's turn is the model's words")
                .isEqualTo("Fix the import.");
        assertThat(convo.noteUnder(1)).isEqualTo(note);
        assertThat(convo.noteUnder(0)).isEmpty();
        assertThat(convo.outgoing("and then?")).extracting(Turn::text)
                .as("what a follow-up sends").noneMatch(text -> text.contains("This answer came from"));

        assertThat(spy.urls).as("the request went to the server the key belongs to")
                .containsExactly("https://gateway.example.com/v1/chat/completions");
        assertThat(spy.keys).containsExactly("key-for-gateway.example.com:443");
        assertThat(spy.models).containsExactly("corp-model");
        assertThat(result.status()).isEqualTo(AskKvasirEngine.Status.ANSWERED);
        assertThat(result.text()).as("and the person is told which server answered")
                .startsWith("Fix the import.")
                .endsWith("This answer came from the server at gateway.example.com:443, the address in force "
                        + "when the question was asked. The address has been changed since.");
        assertThat(KvasirLocal.url()).as("outside the ask the new address is the address")
                .isEqualTo("http://localhost:11434/v1");
    }

    @Test
    @DisplayName("ONE ASK, READ ONCE: the consent is asked about, and the request sent to, the same server, even when the address moves while the dialog is up")
    void theConsentAndTheSendAgree() {
        assertThat(KvasirLocal.save("http://localhost:1234/v1", "first", "")).isEmpty();
        Spy spy = new Spy();
        KvasirClient client = new KvasirClient(spy, KvasirProvider::configured);
        KvasirProvider.remember(LOCAL);
        String[] askedAbout = new String[1];
        AskKvasirEngine engine = new AskKvasirEngine(client, () -> null, convo -> {
            askedAbout[0] = KvasirLocal.authority();
            // while the consent dialog is open, another window saves another address
            assertThat(KvasirLocal.save("https://elsewhere.example.com/v1", "second", "")).isEmpty();
            return true;
        });
        engine.converse(new KvasirConversation(
                new KvasirClient.CodeQuestion("A.java", "text/x-java", "int a;", "why?")), "why?",
                LOCAL.model(Depth.FAST));

        assertThat(askedAbout[0]).isEqualTo("localhost:1234");
        assertThat(spy.urls).containsExactly("http://localhost:1234/v1/chat/completions");
        assertThat(spy.models).containsExactly("first");
    }

    @Test
    @DisplayName("a provider switched while an ask is running does not change who that ask is sent to; an unchanged address adds no note")
    void theProviderIsPinnedToo() throws IOException {
        assertThat(KvasirLocal.save("http://localhost:1234/v1", "first", "")).isEmpty();
        KvasirProvider.remember(LOCAL);
        Spy spy = new Spy();
        KvasirClient client = new KvasirClient(spy, KvasirProvider::configured);
        try (KvasirPin pin = KvasirPin.open()) {
            KvasirProvider.remember(KvasirProvider.OPENAI);
            assertThat(KvasirProvider.configured()).as("inside the ask").isEqualTo(LOCAL);
            assertThat(KvasirProvider.stored()).as("what is stored").isEqualTo(KvasirProvider.OPENAI);
            assertThat(client.converse(List.of(new KvasirClient.Turn("user", "why?")), "first", null))
                    .isEqualTo("Fix the import.");
            assertThat(client.answeredElsewhere()).as("the address did not change").isEmpty();
            try (KvasirPin again = KvasirPin.open()) {
                assertThat(again).as("an ask inside an ask joins it").isSameAs(pin);
            }
            assertThat(KvasirProvider.configured()).as("the inner close does not end the outer ask").isEqualTo(LOCAL);
        }
        assertThat(spy.urls).containsExactly("http://localhost:1234/v1/chat/completions");
        assertThat(KvasirProvider.configured()).as("after the ask").isEqualTo(KvasirProvider.OPENAI);
        assertThat(KvasirPin.held()).isNull();
    }
}
