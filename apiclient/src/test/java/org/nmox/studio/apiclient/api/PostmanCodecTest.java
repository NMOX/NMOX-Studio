package org.nmox.studio.apiclient.api;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.apiclient.model.ApiModel;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The Postman import's promises: folders keep identity in the name,
 * secrets follow the v1.97.0 law into the Auth field, Postman's own
 * {@code {{variables}}} survive verbatim, and everything the model
 * can't represent is refused BY NAME, never silently mangled.
 */
class PostmanCodecTest {

    private static String collection(String items) {
        return """
               {"info":{"name":"Pet API","schema":
               "https://schema.getpostman.com/json/collection/v2.1.0/collection.json"},
               "item":[%s]}""".formatted(items);
    }

    @Test
    @DisplayName("Folders flatten into 'Folder / Request' names, depth-first")
    void foldersKeepIdentity() {
        var got = PostmanCodec.parse(collection("""
                {"name":"Admin","item":[
                  {"name":"Users","item":[
                    {"name":"List","request":{"method":"GET",
                      "url":"https://api.example.com/users"}}]}]},
                {"name":"Ping","request":{"method":"GET",
                  "url":"https://api.example.com/ping"}}"""));
        assertThat(got.name()).isEqualTo("Pet API");
        assertThat(got.requests()).extracting(r -> r.name)
                .containsExactly("Admin / Users / List", "Ping");
    }

    @Test
    @DisplayName("Bearer auth lands in the Auth field — never a header row")
    void bearerFollowsTheSecretsLaw() {
        var got = PostmanCodec.parse(collection("""
                {"name":"Me","request":{"method":"GET",
                  "url":"https://api.example.com/me",
                  "auth":{"type":"bearer","bearer":[
                    {"key":"token","value":"sk-live-123"}]}}}"""));
        ApiModel.Request r = got.requests().get(0);
        assertThat(r.authType).isEqualTo(AuthType.BEARER);
        assertThat(r.authToken).isEqualTo("sk-live-123");
        assertThat(r.headers).noneMatch(
                h -> "Authorization".equalsIgnoreCase(h.name));
    }

    @Test
    @DisplayName("Collection-level auth is inherited; request-level wins")
    void authInheritance() {
        String json = """
               {"info":{"name":"C"},"auth":{"type":"bearer","bearer":[
                 {"key":"token","value":"inherited"}]},
                "item":[
                 {"name":"A","request":{"method":"GET","url":"https://x/a"}},
                 {"name":"B","request":{"method":"GET","url":"https://x/b",
                   "auth":{"type":"basic","basic":[
                     {"key":"username","value":"u"},
                     {"key":"password","value":"p"}]}}}]}""";
        var got = PostmanCodec.parse(json);
        assertThat(got.requests().get(0).authType).isEqualTo(AuthType.BEARER);
        assertThat(got.requests().get(0).authToken).isEqualTo("inherited");
        assertThat(got.requests().get(1).authType).isEqualTo(AuthType.BASIC);
        assertThat(got.requests().get(1).authToken).isEqualTo("u:p");
    }

    @Test
    @DisplayName("The query string moves to the params grid with Postman's enabled flags")
    void queryBecomesParams() {
        var got = PostmanCodec.parse(collection("""
                {"name":"Search","request":{"method":"GET","url":{
                  "raw":"https://api.example.com/search?q=cats&debug=1",
                  "query":[{"key":"q","value":"cats"},
                           {"key":"debug","value":"1","disabled":true}]}}}"""));
        ApiModel.Request r = got.requests().get(0);
        assertThat(r.url).isEqualTo("https://api.example.com/search");
        assertThat(r.params).hasSize(2);
        assertThat(r.params.get(0).enabled).isTrue();
        assertThat(r.params.get(1).enabled).isFalse();
    }

    @Test
    @DisplayName("Path :variables become {{variables}}; ports are untouched")
    void pathVariables() {
        var got = PostmanCodec.parse(collection("""
                {"name":"One","request":{"method":"GET",
                  "url":"http://localhost:8080/users/:userId/pets/:petId"}}"""));
        assertThat(got.requests().get(0).url)
                .isEqualTo("http://localhost:8080/users/{{userId}}/pets/{{petId}}");
    }

    @Test
    @DisplayName("Postman {{variables}} import verbatim — they ARE our syntax")
    void variablesVerbatim() {
        var got = PostmanCodec.parse(collection("""
                {"name":"V","request":{"method":"POST",
                  "url":"{{baseUrl}}/orders",
                  "header":[{"key":"X-Trace","value":"{{traceId}}"}],
                  "body":{"mode":"raw","raw":"{\\"id\\": \\"{{orderId}}\\"}"}}}"""));
        ApiModel.Request r = got.requests().get(0);
        assertThat(r.url).isEqualTo("{{baseUrl}}/orders");
        assertThat(r.headers.get(0).value).isEqualTo("{{traceId}}");
        assertThat(r.body).contains("{{orderId}}");
    }

    @Test
    @DisplayName("urlencoded renders faithfully; formdata becomes the form")
    void bodyModes() {
        var got = PostmanCodec.parse(collection("""
                {"name":"Form","request":{"method":"POST","url":"https://x/f",
                  "body":{"mode":"urlencoded","urlencoded":[
                    {"key":"a","value":"1"},
                    {"key":"skip","value":"no","disabled":true},
                    {"key":"b","value":"2"}]}}},
                {"name":"Upload","request":{"method":"POST","url":"https://x/u",
                  "body":{"mode":"formdata","formdata":[
                    {"key":"file","type":"file","src":"/tmp/x.png"}]}}}"""));
        assertThat(got.requests().get(0).body).isEqualTo("a=1&b=2");
        assertThat(got.requests().get(0).headers)
                .anyMatch(h -> "Content-Type".equalsIgnoreCase(h.name)
                        && h.value.contains("urlencoded"));
        assertThat(got.requests().get(1).body).isEmpty();
        ApiModel.Request upload = got.requests().get(1);
        assertThat(upload.sendsForm).isTrue();
        assertThat(upload.form).singleElement().satisfies(p -> {
            assertThat(p.name).isEqualTo("file");
            assertThat(p.file).isTrue();
            assertThat(p.value).isEqualTo("/tmp/x.png");
        });
    }

    @Test
    @DisplayName("A graphql body becomes the JSON envelope Postman actually sends")
    void graphqlEnvelope() {
        var got = PostmanCodec.parse(collection("""
                {"name":"G","request":{"method":"POST","url":"https://x/graphql",
                  "body":{"mode":"graphql","graphql":{
                    "query":"query { pets { id } }",
                    "variables":"{\\"limit\\": 5}"}}}}"""));
        String body = got.requests().get(0).body;
        assertThat(body).contains("\"query\"").contains("pets { id }")
                .contains("\"limit\": 5");
    }

    @Test
    @DisplayName("A script that is not a stock check is counted under its request's name, never dropped silently")
    void scriptsAreCounted() {
        var got = PostmanCodec.parse(collection("""
                {"name":"S","event":[{"listen":"test","script":{"exec":
                  ["pm.test('ok', function () {});"]}}],
                 "request":{"method":"GET","url":"https://x/s"}}"""));
        assertThat(got.notes()).anyMatch(n -> n.startsWith("0 of 1 Postman check translated"));
        assertThat(got.notes()).anyMatch(n -> n.startsWith("S: 1 check in its test script not translated"));
        assertThat(got.requests().get(0).tests).as("an empty test asserts nothing").isEmpty();
    }

    @Test
    @DisplayName("An apikey survives as a visible row that sends a SECRET variable: the key is not in the row, and the note says where it is")
    void apikeyBecomesASecretVariable() {
        var got = PostmanCodec.parse(collection("""
                {"name":"K","request":{"method":"GET","url":"https://x/k",
                  "auth":{"type":"apikey","apikey":[
                    {"key":"key","value":"X-Api-Key"},
                    {"key":"value","value":"abc123"},
                    {"key":"in","value":"header"}]}}}"""));
        ApiModel.Request r = got.requests().get(0);
        assertThat(r.headers).anyMatch(
                h -> "X-Api-Key".equals(h.name) && "{{X-Api-Key}}".equals(h.value));
        assertThat(r.headers).as("the key itself is in no row").noneMatch(h -> h.value.contains("abc123"));
        assertThat(got.variables()).containsEntry("X-Api-Key", "abc123");
        assertThat(got.secrets()).as("secret by its auth kind, whatever it is called").containsExactly("X-Api-Key");
        assertThat(got.notes()).contains("API-key auth imported as a X-Api-Key row that sends the secret variable"
                + " {{X-Api-Key}}: the key itself is kept in this machine's keychain, not in .nmoxapi.json.");
        assertThat(got.toString()).contains("X-Api-Key").doesNotContain("abc123");
        // and the merge routes it to the keychain's half, not the file's
        ApiModel.Workspace w = new ApiModel.Workspace();
        ImportMerge.Outcome merged = ImportMerge.variables(w, "K", got.variables(), got.secrets());
        assertThat(merged.target().secrets).containsExactly("X-Api-Key");
        assertThat(merged.target().variables).doesNotContainKey("X-Api-Key");
        assertThat(merged.secretValues()).containsEntry("X-Api-Key", "abc123");
        assertThat(WorkspaceIO.toJson(w)).doesNotContain("abc123");
    }

    @Test
    @DisplayName("An apikey that is already a {{variable}} keeps it, and that variable is a secret whatever its name")
    void apikeyThatIsAVariableMarksItSecret() {
        var got = PostmanCodec.parse("""
                {"info":{"name":"C","schema":"https://schema.getpostman.com/json/collection/v2.1.0/collection.json"},
                 "variable":[{"key":"gateway","value":"kkkk-1111"}],
                 "item":[{"name":"K","request":{"method":"GET","url":"https://x/k",
                  "auth":{"type":"apikey","apikey":[
                    {"key":"key","value":"X-Gateway"},
                    {"key":"value","value":"{{gateway}}"},
                    {"key":"in","value":"header"}]}}}]}""");
        assertThat(got.requests().get(0).headers)
                .anyMatch(h -> "X-Gateway".equals(h.name) && "{{gateway}}".equals(h.value));
        assertThat(got.secrets()).containsExactly("gateway");
        assertThat(CredentialNames.looksLikeCredential("gateway")).as("its name alone would not say so").isFalse();
        ImportMerge.Outcome merged = ImportMerge.variables(new ApiModel.Workspace(), "C", got.variables(), got.secrets());
        assertThat(merged.target().secrets).containsExactly("gateway");
        assertThat(merged.secretValues()).containsEntry("gateway", "kkkk-1111");
    }

    @Test
    @DisplayName("Two requests with two different keys under one header name each keep their own secret variable")
    void twoApikeysDoNotShareAVariable() {
        var got = PostmanCodec.parse("""
                {"info":{"name":"C","schema":"https://schema.getpostman.com/json/collection/v2.1.0/collection.json"},
                 "item":[
                  {"name":"A","request":{"method":"GET","url":"https://a/k",
                   "auth":{"type":"apikey","apikey":[{"key":"key","value":"X-Api-Key"},{"key":"value","value":"key-of-a"}]}}},
                  {"name":"B","request":{"method":"GET","url":"https://b/k",
                   "auth":{"type":"apikey","apikey":[{"key":"key","value":"X-Api-Key"},{"key":"value","value":"key-of-b"}]}}},
                  {"name":"A2","request":{"method":"GET","url":"https://a/again",
                   "auth":{"type":"apikey","apikey":[{"key":"key","value":"X-Api-Key"},{"key":"value","value":"key-of-a"}]}}}
                 ]}""");
        assertThat(got.requests().get(0).headers.get(0).value).isEqualTo("{{X-Api-Key}}");
        assertThat(got.requests().get(1).headers.get(0).value).isEqualTo("{{X-Api-Key_2}}");
        assertThat(got.requests().get(2).headers.get(0).value).as("the same key reuses its variable")
                .isEqualTo("{{X-Api-Key}}");
        assertThat(got.variables()).containsEntry("X-Api-Key", "key-of-a").containsEntry("X-Api-Key_2", "key-of-b");
        assertThat(got.secrets()).containsExactlyInAnyOrder("X-Api-Key", "X-Api-Key_2");
    }

    @Test
    @DisplayName("A credential-named path variable whose value differs is NOT written into the URL: it gets a secret variable of its own")
    void aCredentialPathVariableIsNotInlined() {
        var got = PostmanCodec.parse("""
                {"info":{"name":"C","schema":"https://schema.getpostman.com/json/collection/v2.1.0/collection.json"},
                 "item":[
                  {"name":"One","request":{"method":"GET","url":{"raw":"https://x/hooks/:token/a",
                    "variable":[{"key":"token","value":"tok-first-111"}]}}},
                  {"name":"Two","request":{"method":"GET","url":{"raw":"https://x/hooks/:token/b",
                    "variable":[{"key":"token","value":"tok-second-222"}]}}},
                  {"name":"Three","request":{"method":"GET","url":{"raw":"https://x/users/:id",
                    "variable":[{"key":"id","value":"7"}]}}},
                  {"name":"Four","request":{"method":"GET","url":{"raw":"https://x/users/:id",
                    "variable":[{"key":"id","value":"8"}]}}}
                 ]}""");
        assertThat(got.requests().get(0).url).isEqualTo("https://x/hooks/{{token}}/a");
        assertThat(got.requests().get(1).url).as("not the bytes of the token").isEqualTo("https://x/hooks/{{token_2}}/b");
        assertThat(got.variables()).containsEntry("token", "tok-first-111").containsEntry("token_2", "tok-second-222");
        assertThat(got.secrets()).contains("token_2");
        assertThat(got.notes()).contains("Two: path variable :token has a different value here than {{token}} has"
                + " elsewhere in this collection, and its name says credential, so it was imported as a secret"
                + " variable of its own, {{token_2}}.");
        // an ordinary path variable keeps the old rule: its own value, in its own URL
        assertThat(got.requests().get(3).url).isEqualTo("https://x/users/8");
        // and nothing a file would hold carries either token
        ApiModel.Workspace w = new ApiModel.Workspace();
        ApiModel.Collection c = new ApiModel.Collection();
        c.requests.addAll(got.requests());
        w.collections.add(c);
        ImportMerge.variables(w, "C", got.variables(), got.secrets());
        assertThat(WorkspaceIO.toJson(w)).doesNotContain("tok-first-111").doesNotContain("tok-second-222");
    }

    @Test
    @DisplayName("Collection variables come along; disabled ones don't")
    void collectionVariables() {
        var got = PostmanCodec.parse("""
                {"info":{"name":"V"},
                 "variable":[{"key":"baseUrl","value":"https://api.example.com"},
                             {"key":"old","value":"x","disabled":true}],
                 "item":[{"name":"A","request":"{{baseUrl}}/a"}]}""");
        assertThat(got.variables())
                .containsEntry("baseUrl", "https://api.example.com")
                .doesNotContainKey("old");
        // and the string-shorthand request imported as a GET
        assertThat(got.requests().get(0).method).isEqualTo("GET");
    }

    @Test
    @DisplayName("v1 collections and environment files are refused with the fix")
    void honestRefusals() {
        assertThatThrownBy(() -> PostmanCodec.parse(
                """
                {"id":"1","name":"Old","requests":[{"url":"https://x"}]}"""))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("v2.1");
        assertThatThrownBy(() -> PostmanCodec.parse(
                """
                {"name":"Env","values":[{"key":"a","value":"1"}]}"""))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("environment");
        assertThatThrownBy(() -> PostmanCodec.parse("not json at all"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PostmanCodec.parse(
                """
                {"info":{"name":"Empty"},"item":[]}"""))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("No requests");
    }
}
