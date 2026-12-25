package org.nmox.studio.apiclient.api;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONObject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.apiclient.api.SecretVariables.Resolved;
import org.nmox.studio.apiclient.model.ApiModel.Collection;
import org.nmox.studio.apiclient.model.ApiModel.Keep;
import org.nmox.studio.apiclient.model.ApiModel.Pair;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;

import static org.assertj.core.api.Assertions.assertThat;

/** What a request keeps of its answer, and where it may go from there. */
class KeptValuesTest {

    private static final String AUTH = "https://auth.test:443";
    private final KeptValues kept = new KeptValues();

    private static ApiResponse answer(int status, String body) {
        return new ApiResponse(status, 5, body.length(), Map.of("Location", List.of("/items/9"), "X-Two", List.of("a\tb")),
                body, null);
    }

    private static Request keeping(Keep... rows) {
        Request r = new Request();
        r.name = "Log in";
        r.keeps.addAll(List.of(rows));
        return r;
    }

    private List<TestRunner.Result> take(int status, String body, Keep... rows) {
        return kept.take(keeping(rows), answer(status, body), AUTH, "e1", Set.of("api_key"));
    }

    @Test
    @DisplayName("a text, a number, a boolean and a header are kept, by a path as this app or another writes it")
    void taken() {
        String body = "{\"data\":{\"token\":\"t-1\",\"n\":12345678901,\"ok\":true,\"list\":[{\"id\":7}]},\"a[0]\":\"odd\"}";
        List<TestRunner.Result> said = take(200, body, new Keep("token", "data.token", false),
                new Keep("{{ n }}", "$.data.n", false), new Keep("ok", "data.ok", false),
                new Keep("id", "$.data.list[0].id", false), new Keep("odd", "a[0]", false),
                new Keep("next", "location", true));
        assertThat(said).allMatch(TestRunner.Result::passed);
        assertThat(said.get(0).description()).isEqualTo("Kept {{token}}");
        assertThat(said.get(0).detail()).isEqualTo("from data.token");
        assertThat(said.toString()).as("what is said has no value in it").doesNotContain("t-1");
        assertThat(kept.of("e1")).extractingByKeys("token", "n", "ok", "id", "odd", "next")
                .extracting(KeptValues.One::value)
                .containsExactly("t-1", "12345678901", "true", "7", "odd", "/items/9");
        assertThat(kept.of("e2")).as("another environment has its own").isEmpty();
        assertThat(kept.of("e1").toString() + kept.shown()).doesNotContain("t-1").contains(AUTH);
    }

    @Test
    @DisplayName("what cannot be kept is said for each row, and the value from before stays")
    void notTaken() {
        take(200, "{\"token\":\"old\"}", new Keep("token", "token", false));
        String body = "{\"token\":null,\"empty\":\"\",\"user\":{\"id\":1},\"all\":[1],\"lines\":\"a\\nb\",\"long\":\""
                + "x".repeat(KeptValues.MAX_LENGTH + 1) + "\"}";
        assertThat(take(200, body, new Keep("token", "token", false), new Keep("token", "gone.x", false),
                new Keep("token", "empty", false), new Keep("token", "user", false), new Keep("token", "all", false),
                new Keep("token", "lines", false), new Keep("token", "long", false), new Keep("token", "X-None", true),
                new Keep("token", "x-two", true), new Keep("api_key", "user.id", false), new Keep("", "user.id", false),
                new Keep("a b", "user.id", false)))
                .noneMatch(TestRunner.Result::passed)
                .extracting(TestRunner.Result::detail).containsExactly(
                        "the answer has nothing at token", "the answer has nothing at gone.x",
                        "the answer has nothing at empty", "user is a list or a group, not one value",
                        "all is a list or a group, not one value",
                        "the value is too long, or has a line break in it",
                        "the value is too long, or has a line break in it", "the answer has no header X-None",
                        "the value is too long, or has a line break in it",
                        "{{api_key}} is a secret variable, and an answer does not replace one."
                                + " Delete it in Variables… to use the answer’s",
                        "the row does not name a variable", "the row does not name a variable");
        assertThat(kept.of("e1")).containsOnlyKeys("token");
        assertThat(kept.of("e1").get("token").value()).isEqualTo("old");
        assertThat(take(200, "<html>", new Keep("t", "token", false))).singleElement()
                .satisfies(r -> assertThat(r.passed()).isFalse());
    }

    @Test
    @DisplayName("an answer of 400 or more, a switched-off row and an empty one keep nothing and say nothing")
    void silent() {
        assertThat(take(401, "{\"token\":\"x\"}", new Keep("token", "token", false))).isEmpty();
        Keep off = new Keep("token", "token", false);
        off.enabled = false;
        assertThat(take(200, "{\"token\":\"x\"}", off, new Keep())).isEmpty();
        assertThat(take(399, "{\"token\":\"x\"}", new Keep("token", "token", false))).hasSize(1);
        assertThat(kept.take(keeping(new Keep("t", "token", false)), ApiResponse.failure(1, "no"), AUTH, "e1", Set.of()))
                .isEmpty();
    }

    @Test
    @DisplayName("back to where it came from without a question; elsewhere only after one, which is remembered for that pair and that environment")
    void asked() {
        take(200, "{\"token\":\"x\"}", new Keep("token", "token", false));
        Map<String, KeptValues.One> used = kept.of("e1");
        assertThat(kept.unasked(used, "e1", AUTH).from()).isEmpty();
        KeptValues.Ask ask = kept.unasked(used, "e1", "https://api.test:443");
        assertThat(ask.from()).containsExactly(Map.entry("token", AUTH));
        assertThat(ask.toString()).doesNotContain("x]");
        assertThat(KeptValues.title(ask)).isEqualTo("Send a Kept Value to https://api.test:443?");
        assertThat(KeptValues.question(ask)).contains("{{token}}: token in the answer to \"Log in\", from " + AUTH).doesNotContain("\"x\"");
        kept.allow(ask, "e1");
        assertThat(kept.unasked(used, "e1", "https://api.test:443").from()).isEmpty();
        assertThat(kept.unasked(used, "e2", "https://api.test:443").from()).isNotEmpty();
        assertThat(kept.unasked(used, "e1", "https://api.test:444").from()).isNotEmpty();
        kept.take(keeping(new Keep("token", "token", false)), answer(200, "{\"token\":\"y\"}"), "https://other.test:443",
                "e1", Set.of());
        assertThat(kept.unasked(kept.of("e1"), "e1", "https://api.test:443").from()).as("another giver, another question")
                .containsEntry("token", "https://other.test:443");
        kept.clear();
        assertThat(kept.unasked(used, "e1", "https://api.test:443").from()).as("cleared with the values").isNotEmpty();
    }

    @Test
    @DisplayName("a yes is for the row and the request it was shown with: another row, a header of the name, or an edited request asks again")
    void yesIsForWhatWasShown() {
        String body = "{\"locale\":\"en\",\"token\":\"t\"}";
        Request settings = keeping(new Keep("v", "locale", false));
        settings.url = "https://auth.test/me";
        java.util.function.Consumer<Request> answered =
                r -> kept.take(r, answer(200, body), AUTH, "e1", Set.of());
        java.util.function.Supplier<KeptValues.Ask> ask =
                () -> kept.unasked(kept.of("e1"), "e1", "https://api.test:443");
        answered.accept(settings);
        kept.allow(ask.get(), "e1");
        answered.accept(settings);
        assertThat(ask.get().from()).as("the same again").isEmpty();
        settings.keeps.get(0).from = "token";
        answered.accept(settings);
        assertThat(ask.get().from()).as("another place in the same answer").containsKey("v");
        settings.keeps.get(0).from = "Location";
        settings.keeps.get(0).header = true;
        answered.accept(settings);
        assertThat(KeptValues.question(ask.get())).contains("the header Location of the answer to \"Log in\"");
        settings.keeps.get(0).from = "locale";
        settings.keeps.get(0).header = false;
        answered.accept(settings);
        assertThat(ask.get().from()).as("back to what was agreed").isEmpty();
        settings.url = "https://auth.test/me?as=admin";
        answered.accept(settings);
        assertThat(ask.get().from()).as("another request, the same row").containsKey("v");
    }

    @Test
    @DisplayName("a login's token is a credential by the variable's name or by its place in the answer, whatever the file calls it")
    void credentialInTheAnswer() {
        Request login = keeping(new Keep("x", "data.access_token", false), new Keep("password", "p", false),
                new Keep("id", "id", false));
        kept.take(login, answer(200, "{\"data\":{\"access_token\":\"a\"},\"p\":\"b\",\"id\":7}"), AUTH, "e1", Set.of());
        assertThat(KeptValues.credentials(kept.of("e1"), login)).containsOnlyKeys("x", "password");
    }

    @Test
    @DisplayName("a value nobody has kept yet is refused by the name of the request that gives it; one the environment has is not")
    void notYet() {
        Workspace w = new Workspace();
        Collection c = new Collection();
        c.requests.add(keeping(new Keep("token", "token", false), new Keep("a b", "x", false)));
        Request again = keeping(new Keep("token", "t", false), new Keep("id", "id", false));
        again.name = "Create";
        Keep off = new Keep("off", "x", false);
        off.enabled = false;
        again.keeps.add(off);
        c.requests.add(again);
        w.collections.add(c);
        Map<String, String> keepers = KeptValues.keepers(w);
        assertThat(keepers).containsExactly(Map.entry("token", "Log in"), Map.entry("id", "Create"));
        Request me = new Request();
        me.url = "https://api.test/{{id}}";
        me.headers.add(new Pair("Authorization", "Bearer {{token}}"));
        assertThat(KeptValues.notYet(me, keepers, Set.of("id")))
                .isEqualTo("Not sent — {{token}} comes from the answer to \"Log in\". Send that request first.");
        assertThat(KeptValues.notYet(me, keepers, Set.of("id", "token"))).isNull();
    }

    @Test
    @DisplayName("a request that sends a kept value does not follow a redirect to another origin, and Explain holds a token back and not an id")
    void redirectAndExplain() {
        Request me = new Request();
        me.url = "https://api.test/{{id}}";
        Resolved id = Resolved.plain(Map.of()).with(Map.of("id", new KeptValues.One("product-0042", AUTH)));
        assertThat(id.vars()).containsEntry("id", "product-0042");
        assertThat(id.toString()).doesNotContain("0042");
        SecretVariables.Snapshot s = new SecretVariables.Snapshot(null, "e1", Map.of("id", "1", "h", "2"), Set.of("k"))
                .keeping(Set.of("id", "k"));
        assertThat(s.plain()).as("a plain variable of the name stands back").containsOnlyKeys("h");
        assertThat(s.kept()).as("a secret one does not").containsExactly("id");
        assertThat(ApiClient.stop(me, id, "https://api.test/x", "https://api.test/y", false, 0)).isEqualTo(ApiClient.Stop.NONE);
        assertThat(ApiClient.stop(me, id, "https://api.test/x", "https://else.test/y", false, 0))
                .isEqualTo(ApiClient.Stop.CREDENTIAL);
        ApiResponse echo = answer(200, "saw product-0042 and v-long-enough");
        assertThat(id.redaction(me).disclosable(echo).withheld()).isEqualTo(SecretRedaction.Withheld.NOTHING);

        Request header = new Request();
        header.url = "https://api.test/";
        header.headers.add(new Pair("X-Who", "{{v}}"));
        Resolved v = Resolved.plain(Map.of()).with(Map.of("v", new KeptValues.One("v-long-enough", AUTH)));
        SecretRedaction.Disclosable out = v.redaction(header).disclosable(echo);
        assertThat(out.withheld()).isEqualTo(SecretRedaction.Withheld.BY_DEFAULT);
        assertThat(out.response().body()).isEqualTo("saw product-0042 and {{v}}");
        Request url = new Request();
        url.url = "https://api.test/?t={{token}}";
        Resolved token = Resolved.plain(Map.of()).with(Map.of("token", new KeptValues.One("v-long-enough", AUTH)));
        assertThat(token.redaction(url).disclosable(echo).withheld()).as("by its name")
                .isEqualTo(SecretRedaction.Withheld.BY_DEFAULT);
    }

    @Test
    @DisplayName("a workspace whose request keeps something is version 4 and comes back whole, rows of any shape survived; one without is what it was")
    void file() {
        Workspace w = new Workspace();
        Collection c = new Collection();
        Request r = keeping(new Keep("token", "data.token", false), new Keep("next", "Location", true));
        r.keeps.get(1).enabled = false;
        c.requests.add(r);
        w.collections.add(c);
        String json = WorkspaceIO.toJson(w);
        assertThat(new JSONObject(json).getInt("version")).isEqualTo(4);
        List<Keep> back = WorkspaceIO.fromJson(json).collections.get(0).requests.get(0).keeps;
        assertThat(back).extracting(k -> k.name + " " + k.from + " " + k.header + " " + k.enabled)
                .containsExactly("token data.token false true", "next Location true false");
        assertThat(Request.snapshot(r).keeps).hasSize(2).isNotSameAs(r.keeps).doesNotContainAnyElementsOf(new ArrayList<>(r.keeps));
        Workspace merged = WorkspaceIO.fromJson(json.replaceFirst("\"version\"\\s*:\\s*4", "\"version\": 3"));
        assertThat(merged.rewriteSecrets).as("written back with its own version").isTrue();
        assertThat(WorkspaceIO.fromJson("{\"version\":4,\"collections\":[{\"name\":\"C\",\"requests\":[{\"name\":\"R\","
                + "\"keep\":[5,null,{\"name\":\"a\"},[]]}]}]}").collections.get(0).requests.get(0).keeps)
                .singleElement().satisfies(k -> assertThat(k.name).isEqualTo("a"));
        r.keeps.clear();
        json = WorkspaceIO.toJson(w);
        assertThat(new JSONObject(json).getInt("version")).isEqualTo(1);
        assertThat(json).doesNotContain("keep");
    }

    private static List<String> script(String text) {
        PostmanChecks.Result got = PostmanChecks.translate(text);
        List<String> out = new ArrayList<>();
        got.keeps().forEach(k -> out.add(k.name + "=" + (k.header ? "header " : "") + k.from));
        if (got.leftover()) {
            out.add("and more");
        }
        return out;
    }

    @Test
    @DisplayName("the ways a Postman script keeps a plain value are Keep rows; anything worked out is not, and nothing after it is")
    void postman() {
        assertThat(script("const json = pm.response.json();\npm.environment.set(\"token\", json.data.token);\n"
                + "pm.collectionVariables.set('id', json.items[0][\"id\"])\n"
                + "pm.globals.set('g', pm.response.json().g); // why\n"
                + "pm.environment.set('next', pm.response.headers.get('Location'));"))
                .containsExactly("token=data.token", "id=items.0.id", "g=g", "next=header Location");
        assertThat(script("var jsonData = JSON.parse(responseBody);\npostman.setEnvironmentVariable(\"t\", jsonData.t);"))
                .containsExactly("t=t");
        assertThat(script("pm.test('in', () => { let b = pm.response.json();"
                + " pm.environment.set('t', b.t); pm.response.to.have.status(200) });")).containsExactly("t=t");
        for (String not : List.of("pm.environment.set('t', 'Bearer ' + pm.response.json().t);",
                "pm.environment.set('t', pm.response.json().t + 1);", "pm.environment.set('t', pm.response.json().t.trim());",
                "pm.environment.set('t', pm.response.json());", "pm.environment.set('t', other.t);",
                "pm.environment.set('t', pm.response.json()['a.b']);", "pm.environment.set('a b', pm.response.json().t);",
                "pm.environment.set('t', pm.response.json().t) || 1;", "pm.environment.set('t', pm.response.json().t)\n(1);",
                "const { t } = pm.response.json();", "const j = pm.response.json().data;",
                "if (x) { pm.environment.set('t', pm.response.json().t); }")) {
            assertThat(script(not)).as(not).containsExactly("and more");
        }
        assertThat(script("pm.test('b', () => { let j = pm.response.json(); pm.environment.set('t', j.t); go(); });"))
                .as("a block that is not translated keeps nothing").containsExactly("and more");
        String global = "pm.globals.set('g', pm.response.json().g);";
        assertThat(PostmanChecks.translate(global, Set.of("g")).keeps()).as("the collection's own stands before it").isEmpty();
        assertThat(PostmanChecks.translate(global, Set.of("h")).keeps()).hasSize(1);
        assertThat(script("pm.test('b', () => { let j = pm.response.json(); pm.response.to.have.status(200); });\n"
                + "pm.environment.set('t', j.t);")).as("a name ends with its block").containsExactly("and more");
    }
}
