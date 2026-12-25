package org.nmox.studio.apiclient.api;

import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.apiclient.model.ApiModel;
import org.nmox.studio.apiclient.model.ApiModel.Assertion.Kind;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * "The import tells the truth": the Postman import's promises as a stranger
 * following docs/tutorials/migrating-from-postman.md would test them.
 *
 * <p>A read of the import against that page found it keeping secrets in
 * the committable file (an {@code Authorization} header typed on Postman's
 * Headers tab was a plain row), and dropping eight kinds of thing without a
 * word. Each test here is one of those, held from the export's side: the
 * JSON is what Postman writes, and the assertion is either "it arrived
 * meaning what it meant" or "the notes name it". The workspace file is
 * checked as TEXT where the claim is about the file.
 */
class PostmanImportTellsTheTruthTest {

    private static String collection(String items) {
        return collection("", items);
    }

    private static String collection(String rootExtras, String items) {
        return """
               {"info":{"name":"Pet API","schema":
               "https://schema.getpostman.com/json/collection/v2.1.0/collection.json"},
               %s "item":[%s]}""".formatted(rootExtras, items);
    }

    private static String get(String name, String extras) {
        return """
               {"name":"%s","request":{"method":"GET","url":"https://api.example.com/x"%s}}"""
                .formatted(name, extras);
    }

    /** The committable file, as the studio would write it for this import. */
    private static String fileFor(PostmanCodec.Imported got) {
        ApiModel.Workspace w = new ApiModel.Workspace();
        ApiModel.Collection c = new ApiModel.Collection();
        c.name = got.name();
        c.requests.addAll(got.requests());
        w.collections.add(c);
        ImportMerge.variables(w, got.name(), got.variables());
        return WorkspaceIO.toJson(w);
    }

    // ---- 1. secrets ----

    @Test
    @DisplayName("an Authorization: Bearer header row goes to the keychain-backed Auth field, and the token is not in the file")
    void bearerHeaderRowIsLifted() {
        var got = PostmanCodec.parse(collection(get("Me", """
                ,"header":[{"key":"Accept","value":"application/json"},
                           {"key":"Authorization","value":"Bearer sk-live-HEADER-123"}]""")));
        ApiModel.Request r = got.requests().get(0);
        assertThat(r.authType).isEqualTo(AuthType.BEARER);
        assertThat(r.authToken).isEqualTo("sk-live-HEADER-123");
        assertThat(r.headers).extracting(h -> h.name).containsExactly("Accept");
        assertThat(fileFor(got)).doesNotContain("sk-live-HEADER-123");
        assertThat(got.notes()).as("a lift is the promise kept, not a loss").isEmpty();
    }

    @Test
    @DisplayName("an Authorization: Basic header row is decoded into the Auth field, whatever the header's case")
    void basicHeaderRowIsLifted() {
        String encoded = Base64.getEncoder().encodeToString("ada:s3cret".getBytes());
        var got = PostmanCodec.parse(collection(get("Me", """
                ,"header":[{"key":"authorization","value":"Basic %s"}]""".formatted(encoded))));
        ApiModel.Request r = got.requests().get(0);
        assertThat(r.authType).isEqualTo(AuthType.BASIC);
        assertThat(r.authToken).isEqualTo("ada:s3cret");
        assertThat(r.headers).isEmpty();
        assertThat(fileFor(got)).doesNotContain(encoded).doesNotContain("s3cret");
    }

    @Test
    @DisplayName("an Authorization value the Auth field cannot hold stays a row, and the note names the request")
    void opaqueAuthorizationIsKeptAndNamed() {
        var got = PostmanCodec.parse(collection(get("Legacy / Sign", """
                ,"header":[{"key":"Authorization","value":"Token abc123"}]""")));
        ApiModel.Request r = got.requests().get(0);
        assertThat(r.authType).isEqualTo(AuthType.NONE);
        assertThat(r.headers).extracting(h -> h.name + ": " + h.value).containsExactly("Authorization: Token abc123");
        assertThat(got.notes()).containsExactly("Legacy / Sign: its Authorization header stays a plain header row,"
                + " saved in .nmoxapi.json — it is not a Bearer or Basic credential the Auth field (OS keychain) can hold.");
    }

    @Test
    @DisplayName("a switched-off Authorization header is not imported, and said — it is not turned on, and not kept in the file")
    void disabledAuthorizationIsDroppedAndNamed() {
        var got = PostmanCodec.parse(collection(get("Off", """
                ,"header":[{"key":"Authorization","value":"Bearer sk-OFF-9","disabled":true}]""")));
        ApiModel.Request r = got.requests().get(0);
        assertThat(r.authType).as("a header Postman was not sending must not start being sent").isEqualTo(AuthType.NONE);
        assertThat(r.headers).isEmpty();
        assertThat(fileFor(got)).doesNotContain("sk-OFF-9");
        assertThat(got.notes()).containsExactly("Off: a switched-off Authorization header was not imported"
                + " — its value would have been saved in .nmoxapi.json.");
    }

    @Test
    @DisplayName("the Authorization tab wins over a header row, as in Postman, and the row's value is not kept")
    void authTabSupersedesTheHeaderRow() {
        var got = PostmanCodec.parse(collection(get("Both", """
                ,"header":[{"key":"Authorization","value":"Bearer from-the-header"}],
                 "auth":{"type":"bearer","bearer":[{"key":"token","value":"from-the-tab"}]}""")));
        ApiModel.Request r = got.requests().get(0);
        assertThat(r.authToken).isEqualTo("from-the-tab");
        assertThat(r.headers).isEmpty();
        assertThat(fileFor(got)).doesNotContain("from-the-header");
        assertThat(got.notes()).containsExactly("Both: its Authorization header row was not imported"
                + " — the request's Auth setting takes its place, as it did in Postman.");
    }

    @Test
    @DisplayName("collection variables named like credentials are stored as SECRET variables: named in the file, their values not in it")
    void credentialNamedCollectionVariablesBecomeSecrets() {
        // 3.14.0 could only import these as plain text and say so: "a
        // variable has no keychain slot". It has one now.
        var got = PostmanCodec.parse(collection("""
                "variable":[{"key":"baseUrl","value":"https://api.example.com"},
                            {"key":"api_key","value":"k-123"},
                            {"key":"authToken","value":"t-456"},
                            {"key":"author","value":"ada"}],""", get("A", "")));
        assertThat(got.variables()).as("nothing is withheld: the requests that use them must still work")
                .containsEntry("api_key", "k-123").containsEntry("authToken", "t-456");
        assertThat(got.notes()).as("where they go is the merge's to say").isEmpty();

        ApiModel.Workspace w = new ApiModel.Workspace();
        ImportMerge.Outcome merged = ImportMerge.variables(w, got.name(), got.variables());
        assertThat(merged.target().variables).as("the plain ones, and only those")
                .containsOnlyKeys("baseUrl", "author");
        assertThat(merged.target().secrets).containsExactly("api_key", "authToken");
        assertThat(merged.secretValues()).as("what the window hands to the keychain")
                .containsEntry("api_key", "k-123").containsEntry("authToken", "t-456").hasSize(2);
        assertThat(merged.notes()).contains("Stored as secret variables: api_key, authToken."
                + " Their values are in this machine's keychain, not in .nmoxapi.json."
                + " The file records the names only: each teammate sets their own in Variables…");
        assertThat(WorkspaceIO.toJson(w)).as("the committable file")
                .contains("\"api_key\"").contains("\"authToken\"")
                .doesNotContain("k-123").doesNotContain("t-456");
    }

    @Test
    @DisplayName("an environment value named like a credential, or marked secret by Postman, is stored as a secret variable")
    void credentialNamedEnvironmentValuesBecomeSecrets() {
        var got = PostmanCodec.parseEnvironment("""
                {"name":"Staging","values":[
                  {"key":"host","value":"https://staging.example.com","enabled":true},
                  {"key":"CLIENT_SECRET","value":"shh","enabled":true},
                  {"key":"region","value":"hunter2","type":"secret","enabled":true}]}""");
        assertThat(got.values()).containsOnlyKeys("host", "CLIENT_SECRET", "region");
        assertThat(got.secrets()).containsExactly("region");
        assertThat(got.notes()).isEmpty();

        ApiModel.Workspace w = new ApiModel.Workspace();
        ImportMerge.Outcome merged = ImportMerge.environment(w, got.name(), got.values(), got.secrets());
        assertThat(merged.target().variables).containsOnlyKeys("host");
        assertThat(merged.target().secrets).containsExactly("CLIENT_SECRET", "region");
        assertThat(merged.notes()).anyMatch(n -> n.startsWith("Stored as secret variables: CLIENT_SECRET, region."));
        assertThat(WorkspaceIO.toJson(w)).doesNotContain("shh").doesNotContain("hunter2");
    }

    // ---- 5. tests ----

    @Test
    @DisplayName("stock checks land on the Tests tab; the report says N of M and names each request left with a script")
    void checksAreTranslatedAndTheRestNamed() {
        var got = PostmanCodec.parse(collection("""
                {"name":"Stock","event":[{"listen":"test","script":{"type":"text/javascript","exec":[
                   "pm.test(\\"Status code is 200\\", function () {",
                   "    pm.response.to.have.status(200);",
                   "});",
                   "pm.test(\\"Response time is less than 200ms\\", function () {",
                   "    pm.expect(pm.response.responseTime).to.be.below(200);",
                   "});"]}}],
                 "request":{"method":"GET","url":"https://x/stock"}},
                {"name":"Custom","event":[
                  {"listen":"prerequest","script":{"exec":["pm.variables.set('ts', Date.now());"]}},
                  {"listen":"test","script":{"exec":[
                   "pm.test('ok', function () { pm.response.to.have.status(201); });",
                   "pm.test('shape', function () { pm.expect(pm.response.json().id).to.be.a('number'); });"]}}],
                 "request":{"method":"POST","url":"https://x/custom"}},
                {"name":"Setter","event":[{"listen":"test","script":{"exec":[
                   "pm.environment.set('id', pm.response.json().id);"]}}],
                 "request":{"method":"GET","url":"https://x/setter"}}"""));
        assertThat(got.requests().get(0).tests).extracting(a -> a.kind + " " + a.target)
                .containsExactly("STATUS_IS 200", "TIME_UNDER_MS 200");
        assertThat(got.requests().get(1).tests).extracting(a -> a.kind).containsExactly(Kind.STATUS_IS);
        assertThat(got.requests().get(2).tests).isEmpty();
        assertThat(got.requests().get(2).keeps).singleElement().satisfies(k -> assertThat(k.name + k.from).isEqualTo("idid"));
        assertThat(got.notes()).containsExactly(
                "3 of 4 Postman checks translated to the Tests tab. Only Postman's stock checks have an exact"
                + " equivalent there; nothing else is guessed.",
                "Values the scripts kept for later requests: 1, now on the Keep tab. They are held in memory, and only"
                + " an answer below status 400 gives one.",
                "Custom: pre-request script not run — the Postman sandbox does not run here.",
                "Custom: 1 check in its test script not translated — re-create what you need on the Tests tab.");
    }

    // ---- 3. silent drops ----

    @Test
    @DisplayName("(a) a path variable's value arrives as the variable {{id}} names")
    void pathVariableValuesBecomeVariables() {
        var got = PostmanCodec.parse(collection("""
                {"name":"One user","request":{"method":"GET","url":{
                  "raw":"https://api.example.com/users/:id/posts/:postId?full=1",
                  "variable":[{"key":"id","value":"42"},{"key":"postId","value":"7"}]}}}"""));
        assertThat(got.requests().get(0).url).isEqualTo("https://api.example.com/users/{{id}}/posts/{{postId}}");
        assertThat(got.variables()).containsEntry("id", "42").containsEntry("postId", "7");
        assertThat(got.notes()).isEmpty();
    }

    @Test
    @DisplayName("(a) a path variable never clobbers: a second value for one name is written into that request's URL, and said")
    void pathVariableNeverClobbers() {
        var got = PostmanCodec.parse(collection("""
                "variable":[{"key":"tenant","value":"acme"}],""", """
                {"name":"User","request":{"method":"GET","url":{
                  "raw":"https://x/users/:id","variable":[{"key":"id","value":"42"}]}}},
                {"name":"Order","request":{"method":"GET","url":{
                  "raw":"https://x/orders/:id","variable":[{"key":"id","value":"77"}]}}},
                {"name":"Tenant","request":{"method":"GET","url":{
                  "raw":"https://x/t/:tenant","variable":[{"key":"tenant","value":"globex"}]}}},
                {"name":"Same","request":{"method":"GET","url":{
                  "raw":"https://x/again/:id","variable":[{"key":"id","value":"42"}]}}}"""));
        assertThat(got.requests()).extracting(r -> r.url).containsExactly(
                "https://x/users/{{id}}", "https://x/orders/77", "https://x/t/globex", "https://x/again/{{id}}");
        assertThat(got.variables()).containsEntry("id", "42").containsEntry("tenant", "acme");
        assertThat(got.notes()).containsExactly(
                "Order: path variable :id was written into the URL as its own value, because {{id}} already"
                + " holds a different value in this collection.",
                "Tenant: path variable :tenant was written into the URL as its own value, because {{tenant}}"
                + " already holds a different value in this collection.");
    }

    @Test
    @DisplayName("(a) a path variable with no value is named; one whose value is a {{variable}} is written through")
    void pathVariableEdges() {
        var got = PostmanCodec.parse(collection("""
                {"name":"Empty","request":{"method":"GET","url":{
                  "raw":"https://x/a/:slug","variable":[{"key":"slug","value":""}]}}},
                {"name":"Shorthand","request":"https://x/b/:other"},
                {"name":"Indirect","request":{"method":"GET","url":{
                  "raw":"https://x/c/:id","variable":[{"key":"id","value":"{{userId}}"}]}}},
                {"name":"Port","request":{"method":"GET","url":"http://localhost:8080/health"}}"""));
        assertThat(got.requests()).extracting(r -> r.url).containsExactly(
                "https://x/a/{{slug}}", "https://x/b/{{other}}", "https://x/c/{{userId}}",
                "http://localhost:8080/health");
        assertThat(got.variables()).isEmpty();
        assertThat(got.notes()).containsExactly(
                "Empty: path variable :slug has no value in the export — set {{slug}} in the active environment before sending.",
                "Shorthand: path variable :other has no value in the export — set {{other}} in the active environment before sending.");
    }

    @Test
    @DisplayName("(b) scripts on the collection itself and on a folder are named, and their checks count")
    void sharedScriptsAreNamed() {
        var got = PostmanCodec.parse(collection("""
                "event":[{"listen":"prerequest","script":{"exec":["pm.variables.set('a', 1);"]}},
                         {"listen":"test","script":{"exec":[
                            "pm.test('always', function () { pm.response.to.have.status(200); });"]}}],""", """
                {"name":"Admin","event":[{"listen":"test","script":{"exec":["console.log(1);"]}}],
                 "item":[%s]}""".formatted(get("List", ""))));
        assertThat(got.requests().get(0).tests).as("a shared script is never copied onto requests").isEmpty();
        assertThat(got.notes()).containsExactly(
                "0 of 1 Postman check translated to the Tests tab. Only Postman's stock checks have an exact"
                + " equivalent there; nothing else is guessed.",
                "Pet API: 2 scripts set on the collection or folder itself not run — in Postman they ran with"
                + " every request inside it.",
                "Admin: 1 script set on the collection or folder itself not run — in Postman they ran with"
                + " every request inside it.");
    }

    @Test
    @DisplayName("(c) saved response examples and descriptions are counted, wherever they sit")
    void examplesAndDescriptionsAreCounted() {
        var got = PostmanCodec.parse("""
                {"info":{"name":"Docs","description":"The whole API."},
                 "item":[{"name":"Folder","description":{"content":"Admin things","type":"text/markdown"},
                   "item":[{"name":"Get","request":{"method":"GET","description":"Reads one.",
                       "header":[{"key":"Accept","value":"*/*","description":"what we take"}],
                       "url":"https://x/get"},
                     "response":[
                       {"name":"200","originalRequest":{"description":"not counted: inside an example"},"body":"{}"},
                       {"name":"404","body":"{}"}]}]},
                  {"name":"Bare","request":{"method":"GET","url":"https://x/bare","description":"  "},"response":[]}]}""");
        assertThat(got.notes()).containsExactly(
                "2 saved response examples not imported — API Studio keeps no example responses.",
                "4 descriptions not imported — collections and requests here have no description field.");
    }

    @Test
    @DisplayName("(d) a long name arrives whole — folders and all")
    void longNamesArriveWhole() {
        String name = "Create a subscription for an existing customer with a trial period";
        var got = PostmanCodec.parse(collection("""
                {"name":"Billing and invoicing (v2)","item":[%s]}""".formatted(get(name, ""))));
        assertThat(got.requests().get(0).name).isEqualTo("Billing and invoicing (v2) / " + name);
    }

    @Test
    @DisplayName("(e) a raw body's language sets the Content-Type Postman would have sent, unless the request has one")
    void rawLanguageSetsContentType() {
        String[][] cases = {{"xml", "application/xml"}, {"text", "text/plain"}, {"html", "text/html"},
            {"javascript", "application/javascript"}, {"json", "application/json"}};
        for (String[] c : cases) {
            var got = PostmanCodec.parse(collection("""
                    {"name":"Raw","request":{"method":"POST","url":"https://x/raw",
                      "body":{"mode":"raw","raw":"<a/>","options":{"raw":{"language":"%s"}}}}}""".formatted(c[0])));
            assertThat(got.requests().get(0).headers).as(c[0]).extracting(h -> h.name + ": " + h.value)
                    .containsExactly("Content-Type: " + c[1]);
        }
        var own = PostmanCodec.parse(collection("""
                {"name":"Own","request":{"method":"POST","url":"https://x/raw",
                  "header":[{"key":"content-type","value":"application/soap+xml"}],
                  "body":{"mode":"raw","raw":"<a/>","options":{"raw":{"language":"xml"}}}}}"""));
        assertThat(own.requests().get(0).headers).extracting(h -> h.value).containsExactly("application/soap+xml");
        var none = PostmanCodec.parse(collection("""
                {"name":"None","request":{"method":"POST","url":"https://x/raw","body":{"mode":"raw","raw":"x"}}}"""));
        assertThat(none.requests().get(0).headers).as("no language declared: nothing is invented").isEmpty();
    }

    @Test
    @DisplayName("(f) switched-off urlencoded fields are counted under the request's name")
    void disabledFormFieldsAreNamed() {
        var got = PostmanCodec.parse(collection("""
                {"name":"Login","request":{"method":"POST","url":"https://x/login",
                  "body":{"mode":"urlencoded","urlencoded":[
                    {"key":"user","value":"ada"},
                    {"key":"debug","value":"1","disabled":true},
                    {"key":"trace","value":"1","disabled":true}]}}}"""));
        assertThat(got.requests().get(0).body).isEqualTo("user=ada");
        assertThat(got.notes()).containsExactly("Login: 2 switched-off form fields not imported"
                + " — the body here is one text, with no switch per field.");
    }

    @Test
    @DisplayName("a switched-off collection variable is counted, not dropped in silence")
    void disabledCollectionVariablesAreCounted() {
        var got = PostmanCodec.parse(collection("""
                "variable":[{"key":"on","value":"1"},{"key":"off","value":"2","disabled":true}],""", get("A", "")));
        assertThat(got.variables()).containsOnlyKeys("on");
        assertThat(got.notes()).containsExactly("1 disabled value skipped.");
    }

    @Test
    @DisplayName("the codec's notes lead with a credential left in the file, then the checks, then what was dropped")
    void theOrderOfTheReport() {
        var got = PostmanCodec.parse(collection("""
                "variable":[{"key":"token","value":"t"}],""", """
                {"name":"R","event":[{"listen":"test","script":{"exec":["tests['x'] = true;"]}}],
                 "request":{"method":"POST","url":"https://x/r",
                   "header":[{"key":"Authorization","value":"Hawk id=1"}],
                   "body":{"mode":"file","file":{"src":"/x"}}},
                 "response":[{"name":"ok"}]}"""));
        List<String> heads = got.notes().stream().map(n -> n.substring(0, Math.min(24, n.length()))).toList();
        // "token" is a secret variable now, and the merge says so ahead of
        // all of these (ImportLandsInTheWindowTest reads the whole report)
        assertThat(heads).containsExactly(
                "R: its Authorization hea", "0 of 1 Postman check tra",
                "R: 1 check in its test s", "POST https://x/r: file b", "1 saved response example");
    }
}
