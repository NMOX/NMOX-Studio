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
        for (String empty : List.of(chat(""), chat("   "), chat("<think>only thinking</think>"),
                chat("<think>never closed"), new JSONObject().put("choices", new org.json.JSONArray()).toString(),
                new JSONObject().toString(),
                "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":null}}]}")) {
            assertThatThrownBy(() -> LOCAL.parse(empty)).as(empty)
                    .isInstanceOf(IOException.class).hasMessage("KVASIR returned no explanation.");
        }
        assertThatThrownBy(() -> LOCAL.parse("<html>502 Bad Gateway</html>"))
                .isInstanceOf(IOException.class).hasMessageContaining("JSON");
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
        assertThat(KvasirLocal.unreachable(gw, new javax.net.ssl.SSLHandshakeException("SECRET-IN-MESSAGE")))
                .isEqualTo("No trusted HTTPS connection could be made to gateway.example.com:443. "
                        + "Its certificate is not one this app trusts.");
        assertThat(KvasirLocal.unreachable(gw, new IOException("SECRET-IN-MESSAGE")))
                .isEqualTo("Cannot reach gateway.example.com:443 (IOException).");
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
        for (int redirect : new int[]{301, 302, 307, 308}) {
            assertThat(KvasirLocal.statusRefusal(gw, redirect, "m", true, "ignored"))
                    .contains("The server at gateway.example.com:443 answered with a redirect, and KVASIR does "
                            + "not follow one to another address. Type the address the model server itself "
                            + "answers at.");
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
    @DisplayName("the timeouts are named, bounded, and longer than the hosted 30 seconds")
    void timeouts() {
        assertThat(KvasirLocal.TIMEOUT_SECONDS).isEqualTo(300);
        assertThat(KvasirLocal.TEST_TIMEOUT_SECONDS).isBetween(30, KvasirLocal.TIMEOUT_SECONDS);
    }
}
