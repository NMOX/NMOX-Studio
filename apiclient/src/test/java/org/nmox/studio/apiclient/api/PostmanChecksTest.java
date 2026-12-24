package org.nmox.studio.apiclient.api;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.apiclient.model.ApiModel;
import org.nmox.studio.apiclient.model.ApiModel.Assertion;
import org.nmox.studio.apiclient.model.ApiModel.Assertion.Kind;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The Postman-test translator's one promise: a translated check means what
 * the original meant, and anything it is not sure of is counted, never
 * guessed.
 *
 * <p>Each stock snippet is pinned twice — to the assertion it becomes, and
 * (through {@link TestRunner}) to the verdict that assertion gives on a
 * response where the Postman original passes and one where it fails. The
 * refusals are the larger half: every near-miss here is a line Postman
 * users really write, and translating any of them would put a green row on
 * the Tests tab that asserts something else.
 */
class PostmanChecksTest {

    private static PostmanChecks.Result one(String body) {
        return PostmanChecks.translate("pm.test(\"t\", function () {\n    " + body + "\n});");
    }

    private static void becomes(String body, Kind kind, String target) {
        PostmanChecks.Result got = one(body);
        assertThat(got.assertions()).as(body).hasSize(1);
        assertThat(got.assertions().get(0).kind).as(body).isEqualTo(kind);
        assertThat(got.assertions().get(0).target).as(body).isEqualTo(target);
        assertThat(got.translated()).isEqualTo(1);
        assertThat(got.untranslated()).isZero();
        assertThat(got.leftover()).isFalse();
    }

    private static void refused(String body) {
        PostmanChecks.Result got = one(body);
        assertThat(got.assertions()).as("must NOT be translated: " + body).isEmpty();
        assertThat(got.translated()).as(body).isZero();
        assertThat(got.untranslated()).as("still counted as a check: " + body).isEqualTo(1);
        assertThat(got.leftover()).isTrue();
    }

    private static boolean verdict(Assertion a, int status, long millis, Map<String, List<String>> headers, String body) {
        ApiModel.Request r = new ApiModel.Request();
        r.tests.add(a);
        return TestRunner.run(r, new ApiResponse(status, millis, body.length(), headers, body, null)).get(0).passed();
    }

    @Test
    @DisplayName("status(200), and code eql/equal 200, become Status is 200 — and judge as Postman does")
    void statusEquals() {
        becomes("pm.response.to.have.status(200);", Kind.STATUS_IS, "200");
        becomes("pm.expect(pm.response.code).to.eql(201);", Kind.STATUS_IS, "201");
        becomes("pm.expect(pm.response.code).to.equal(404);", Kind.STATUS_IS, "404");
        Assertion a = one("pm.response.to.have.status(200);").assertions().get(0);
        assertThat(verdict(a, 200, 5, Map.of(), "")).isTrue();
        assertThat(verdict(a, 201, 5, Map.of(), "")).isFalse();
    }

    @Test
    @DisplayName("responseTime below N becomes Time under N ms: strictly below, as chai's below is")
    void timeBelow() {
        becomes("pm.expect(pm.response.responseTime).to.be.below(200);", Kind.TIME_UNDER_MS, "200");
        Assertion a = one("pm.expect(pm.response.responseTime).to.be.below(200);").assertions().get(0);
        assertThat(verdict(a, 200, 199, Map.of(), "")).isTrue();
        assertThat(verdict(a, 200, 200, Map.of(), "")).as("below is strict").isFalse();
    }

    @Test
    @DisplayName("have.header(name) becomes Header present, case-insensitive as Postman's lookup is")
    void headerPresent() {
        becomes("pm.response.to.have.header(\"Content-Type\");", Kind.HEADER_PRESENT, "Content-Type");
        becomes("pm.response.to.have.header('X-Request-Id')", Kind.HEADER_PRESENT, "X-Request-Id");
        Assertion a = one("pm.response.to.have.header(\"Content-Type\");").assertions().get(0);
        assertThat(verdict(a, 200, 5, Map.of("content-type", List.of("text/plain")), "")).isTrue();
        assertThat(verdict(a, 200, 5, Map.of("etag", List.of("1")), "")).isFalse();
    }

    @Test
    @DisplayName("text() include(needle) becomes Body contains, with the string JavaScript would see")
    void bodyContains() {
        becomes("pm.expect(pm.response.text()).to.include(\"ok\");", Kind.BODY_CONTAINS, "ok");
        becomes("pm.expect(pm.response.text()).to.include('say \\\"hi\\\"');", Kind.BODY_CONTAINS, "say \"hi\"");
        becomes("pm.expect(pm.response.text()).to.include(\"a\\\\b\");", Kind.BODY_CONTAINS, "a\\b");
        Assertion a = one("pm.expect(pm.response.text()).to.include(\"ok\");").assertions().get(0);
        assertThat(verdict(a, 200, 5, Map.of(), "{\"status\":\"ok\"}")).isTrue();
        assertThat(verdict(a, 200, 5, Map.of(), "{\"status\":\"OK\"}")).as("case-sensitive, as include is").isFalse();
    }

    @Test
    @DisplayName("a whole script of stock checks translates whole: arrows, comments, no semicolons, several lines to a test")
    void wholeScripts() {
        PostmanChecks.Result got = PostmanChecks.translate("""
                // generated by the snippets sidebar
                pm.test("Status code is 200", function () {
                    pm.response.to.have.status(200);
                });
                /* and quick */
                pm.test('fast', () => {
                    pm.expect(pm.response.responseTime).to.be.below(500)
                    pm.response.to.have.header("ETag")
                })
                """);
        assertThat(got.assertions()).extracting(a -> a.kind)
                .containsExactly(Kind.STATUS_IS, Kind.TIME_UNDER_MS, Kind.HEADER_PRESENT);
        assertThat(got.translated()).as("two pm.test blocks").isEqualTo(2);
        assertThat(got.untranslated()).isZero();
        assertThat(got.leftover()).isFalse();
    }

    @Test
    @DisplayName("near-misses are refused: a reason phrase, a header value, oneOf, not, a chain, an alias")
    void nearMissesAreNotGuessed() {
        refused("pm.response.to.have.status(\"OK\");");
        refused("pm.response.to.have.status(20);");
        refused("pm.response.to.have.status(200).and.be.json;");
        refused("pm.response.to.not.have.status(200);");
        refused("pm.response.to.have.header(\"Content-Type\", \"application/json\");");
        refused("pm.response.to.have.header(name);");
        // the Tests tab trims a header name before looking it up; Postman
        // does not, so a padded name fails there and would pass here
        refused("pm.response.to.have.header(\" Content-Type \");");
        refused("pm.response.to.have.header(\"\");");
        refused("pm.expect(pm.response.code).to.be.oneOf([200, 201]);");
        refused("pm.expect(pm.response.code).to.not.eql(500);");
        refused("pm.expect(pm.response.code).to.eql(\"200\");");
        refused("pm.expect(pm.response.code).to.equals(200);");
        refused("pm.expect(pm.response.responseTime).to.be.below(limit);");
        refused("pm.expect(pm.response.responseTime).to.be.below(0200);");
        refused("pm.expect(pm.response.responseTime).to.be.below(200.5);");
        refused("pm.expect(pm.response.responseTime).to.be.above(200);");
        refused("pm.expect(pm.response.text()).to.include(`ok`);");
        refused("pm.expect(pm.response.text()).to.include(\"\");");
        refused("pm.expect(pm.response.text()).to.include(\"caf\\u00e9\");");
        refused("pm.expect(pm.response.text()).to.not.include(\"error\");");
        refused("pm.expect(pm.response.text().toLowerCase()).to.include(\"ok\");");
        refused("pm.response.to.have.body(\"ok\");");
        refused("pm.response.to.be.ok;");
    }

    @Test
    @DisplayName("no JSON check is translated: have.property is not a path walk")
    void jsonChecksAreNotTranslated() {
        refused("pm.expect(pm.response.json()).to.have.property(\"id\");");
        refused("pm.expect(pm.response.json()).to.have.nested.property(\"data.id\");");
        refused("var jsonData = pm.response.json();\n    pm.expect(jsonData.value).to.eql(100);");
    }

    @Test
    @DisplayName("a test that mixes a stock line with anything else is not translated at all")
    void aMixedTestIsNotHalfTranslated() {
        refused("pm.response.to.have.status(200);\n    pm.expect(pm.response.json().id).to.eql(1);");
        refused("console.log('x');\n    pm.response.to.have.status(200);");
        PostmanChecks.Result empty = PostmanChecks.translate("pm.test('nothing', function () {});");
        assertThat(empty.assertions()).isEmpty();
        assertThat(empty.untranslated()).isEqualTo(1);
    }

    @Test
    @DisplayName("translation stops at the first statement it does not know: what follows could depend on it")
    void stopsAtTheFirstUnknownStatement() {
        PostmanChecks.Result got = PostmanChecks.translate("""
                pm.test("a", function () { pm.response.to.have.status(200); });
                if (pm.response.code === 404) { return; }
                pm.test("b", function () { pm.response.to.have.header("ETag"); });
                pm.test("c", function () { pm.expect(pm.response.json().ok).to.be.true; });
                """);
        assertThat(got.assertions()).extracting(a -> a.kind).containsExactly(Kind.STATUS_IS);
        assertThat(got.translated()).isEqualTo(1);
        assertThat(got.untranslated()).as("b sits behind a return it may never reach; c is custom").isEqualTo(2);
        assertThat(got.checks()).isEqualTo(3);
    }

    @Test
    @DisplayName("code that holds no check is leftover, not a check; legacy tests[] rows are checks")
    void countingTheRest() {
        PostmanChecks.Result setter = PostmanChecks.translate(
                "pm.environment.set(\"token\", pm.response.json().token);");
        assertThat(setter.untranslated()).isZero();
        assertThat(setter.leftover()).isTrue();

        PostmanChecks.Result legacy = PostmanChecks.translate(
                "tests[\"Status code is 200\"] = responseCode.code === 200;\n"
                + "tests['fast'] = responseTime < 200;");
        assertThat(legacy.untranslated()).isEqualTo(2);

        // a pm.test( inside a comment or a string is not a check
        PostmanChecks.Result quoted = PostmanChecks.translate(
                "// pm.test('old', ...)\nconsole.log(\"pm.test(\"); /* pm.test( */ mypm.test(1);");
        assertThat(quoted.untranslated()).isZero();
        assertThat(quoted.leftover()).isTrue();
    }

    @Test
    @DisplayName("nothing, blank and comment-only scripts are nothing")
    void nothing() {
        for (String s : new String[]{null, "", "  \n", "// just a note\n/* and another */"}) {
            PostmanChecks.Result got = PostmanChecks.translate(s);
            assertThat(got.checks()).isZero();
            assertThat(got.leftover()).isFalse();
            assertThat(got.assertions()).isEmpty();
        }
    }

    @Test
    @DisplayName("a shape that is not a plain test call is refused: skip, a done callback, a name that only starts like it")
    void testCallShapes() {
        for (String s : new String[]{
            "pm.test.skip(\"t\", function () { pm.response.to.have.status(200); });",
            "pm.test(\"t\", function (done) { pm.response.to.have.status(200); });",
            "pm.test(\"t\", async function () { pm.response.to.have.status(200); });",
            "pm.testing(\"t\", function () { pm.response.to.have.status(200); });",
            "pm.test(name, function () { pm.response.to.have.status(200); });",
            "pm.test(\"t\", function () { pm.response.to.have.status(200); }"}) {
            assertThat(PostmanChecks.translate(s).assertions()).as(s).isEmpty();
            assertThat(PostmanChecks.translate(s).leftover()).as(s).isTrue();
        }
    }
}
