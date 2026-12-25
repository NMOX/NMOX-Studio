package org.nmox.studio.apiclient.api;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * One naming rule for every importer: a name the user gave arrives whole,
 * and only a name made from a URL is kept short. Postman learned it in
 * 3.14.0; Insomnia and {@code .http} were still cutting typed names at 48
 * characters, each with its own copy of the cut.
 */
class ImportedNamesTest {

    /** 66 characters: what a person types, and what an importer used to cut at 48. */
    private static final String LONG = "Create a subscription for an existing customer with a trial period";

    private static final String LONG_URL = "https://api.example.com/a/very/long/path/that/keeps/going/and/going/and/going";

    @Test
    @DisplayName("the rule: given names whole and trimmed, made names at most 48 characters and an ellipsis")
    void theRule() {
        assertThat(LONG.length()).isGreaterThan(ImportedNames.MADE_MAX);
        assertThat(ImportedNames.of("  " + LONG + " ", "fallback")).isEqualTo(LONG);
        assertThat(ImportedNames.of("", "short")).isEqualTo("short");
        assertThat(ImportedNames.of(null, "short")).isEqualTo("short");
        String made = ImportedNames.of("   ", "x".repeat(60));
        assertThat(made).hasSize(49).endsWith("…").startsWith("x".repeat(48));
        assertThat(ImportedNames.made("x".repeat(48))).as("exactly at the limit: untouched").hasSize(48);
        assertThat(ImportedNames.made(null)).isEmpty();
    }

    @Test
    @DisplayName("Insomnia: a typed name arrives whole, folders and all; a nameless request is named from its URL, short")
    void insomnia() {
        var got = InsomniaCodec.parse("""
                {"_type":"export","__export_format":4,"resources":[
                 {"_type":"workspace","_id":"wrk_1","name":"Billing"},
                 {"_type":"request_group","_id":"fld_1","parentId":"wrk_1","name":"Subscriptions and their trials"},
                 {"_type":"request","_id":"req_1","parentId":"fld_1","name":"%s",
                  "method":"POST","url":"https://api.example.com/subscriptions"},
                 {"_type":"request","_id":"req_2","parentId":"wrk_1","name":"",
                  "method":"GET","url":"%s"}]}""".formatted(LONG, LONG_URL));
        assertThat(got.requests().get(0).name).isEqualTo("Subscriptions and their trials / " + LONG);
        assertThat(got.requests().get(1).name).hasSize(49).endsWith("…");
    }

    @Test
    @DisplayName(".http: a '### name' line arrives whole; a request with none is named from its URL, short")
    void httpFile() {
        var got = HttpFileCodec.parse("### " + LONG + "\nPOST https://api.example.com/subscriptions\n\n"
                + "###\nGET " + LONG_URL + "\n");
        assertThat(got.requests().get(0).name).isEqualTo(LONG);
        assertThat(got.requests().get(1).name).hasSize(49).endsWith("…");
    }

    @Test
    @DisplayName("HAR and curl name nothing themselves: their made names stay short")
    void harAndCurl() {
        var har = HarCodec.parse("""
                {"log":{"entries":[{"request":{"method":"GET","url":"%s"}}]}}""".formatted(LONG_URL));
        assertThat(har.requests().get(0).name).hasSize(49).startsWith("GET api.example.com/").endsWith("…");
        assertThat(CurlCodec.parse("curl " + LONG_URL).request().name).hasSize(49).endsWith("…");
    }

    @Test
    @DisplayName("Postman: unchanged by sharing the rule")
    void postman() {
        var got = PostmanCodec.parse("""
                {"info":{"name":"Billing"},"item":[
                 {"name":"%s","request":{"method":"POST","url":"https://api.example.com/subscriptions"}},
                 {"request":{"method":"GET","url":"%s"}}]}""".formatted(LONG, LONG_URL));
        assertThat(got.requests().get(0).name).isEqualTo(LONG);
        assertThat(got.requests().get(1).name).hasSize(49).endsWith("…");
    }

    @Test
    @DisplayName("no importer keeps a cut of its own: the only substring(0, 48) in the codecs is ImportedNames'")
    void oneCutInTheCode() throws IOException {
        File api = new File("src/main/java/org/nmox/studio/apiclient/api");
        List<String> cutters = new ArrayList<>();
        File[] sources = api.listFiles((d, n) -> n.endsWith(".java"));
        assertThat(sources).as("run from the module directory").isNotNull().hasSizeGreaterThan(20);
        for (File f : sources) {
            String text = Files.readString(f.toPath(), StandardCharsets.UTF_8);
            // any spelling of "cut a name": a literal 48, or the constant
            if (text.contains("substring(0, 48)") || text.contains("substring(0, MADE_MAX)")
                    || text.contains("length() > 48")) {
                cutters.add(f.getName());
            }
        }
        assertThat(cutters).containsExactly("ImportedNames.java");
    }
}
