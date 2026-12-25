package org.nmox.studio.apiclient.api;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.apiclient.model.ApiModel;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The disclosure is a promise: whatever these tests allow through is
 * exactly what leaves the machine when a user presses Explain.
 */
class ResponseDisclosureTest {

    private static ApiResponse response(int status, Map<String, List<String>> headers, String body) {
        return new ApiResponse(status, 12L, body.length(), headers, body, null, false);
    }

    @Test
    @DisplayName("Credential headers never appear in the disclosure")
    void credentialHeadersWithheld() {
        var r = response(200, Map.of(
                "Authorization", List.of("Bearer super-secret-token"),
                "Set-Cookie", List.of("session=abc123"),
                "X-Api-Key", List.of("k-9999"),
                "Content-Type", List.of("application/json")), "{}");
        String text = ResponseDisclosure.body("GET", "https://h/x", r);
        assertThat(text)
                .doesNotContain("super-secret-token")
                .doesNotContain("abc123")
                .doesNotContain("k-9999")
                .contains("Content-Type: application/json")
                .contains("credential headers withheld");
    }

    @Test
    @DisplayName("Query values are masked, parameter names survive")
    void queryValuesMasked() {
        String masked = ResponseDisclosure.maskUrl(
                "https://api.example.com/v1/orders?api_key=SECRET123&limit=10");
        assertThat(masked)
                .doesNotContain("SECRET123")
                .doesNotContain("10")
                .contains("api_key=…")
                .contains("limit=…")
                .contains("/v1/orders");
    }

    @Test
    @DisplayName("A URL with no query passes through untouched")
    void noQueryUnchanged() {
        assertThat(ResponseDisclosure.maskUrl("https://h/health"))
                .isEqualTo("https://h/health");
    }

    /** Each URL as a person types it, with {@code deploy} and {@code hunter} as its user name and password. */
    private static final Map<String, String> TYPED = new java.util.LinkedHashMap<>();

    static {
        TYPED.put("https://deploy:hunter@api.example.com/v1", "https://…@api.example.com/v1");
        TYPED.put("HTTPS://deploy:hunter@api.example.com:8443/v1?q=1", "HTTPS://…@api.example.com:8443/v1?q=…");
        TYPED.put("https://hunter@api.example.com", "https://…@api.example.com");
        TYPED.put("https://:hunter@api.example.com", "https://…@api.example.com");
        TYPED.put("  https://deploy:hunter@h", "  https://…@h");
        // no scheme, half a scheme, the wrong slashes
        TYPED.put("deploy:hunter@api.example.com/v1", "…@api.example.com/v1");
        TYPED.put("//deploy:hunter@api.example.com/v1", "//…@api.example.com/v1");
        TYPED.put("http:deploy:hunter@h/v1", "…@h/v1");
        TYPED.put("http:/deploy:hunter@h/v1", "http:/…@h/v1");
        TYPED.put("http:\\\\deploy:hunter@h/v1", "http:\\\\…@h/v1");
        // variables, anywhere in it
        TYPED.put("{{scheme}}://deploy:hunter@{{host}}/v1", "{{scheme}}://…@{{host}}/v1");
        TYPED.put("{{scheme}}//deploy:hunter@{{host}}/v1", "{{scheme}}//…@{{host}}/v1");
        TYPED.put("https://deploy:{{pw}}hunter@{{host}}/v1", "https://…@{{host}}/v1");
        TYPED.put("https://{{user}}:hunter/x@{{host}}/v1", "https://…@{{host}}/v1");
        TYPED.put("{{user}}:hunter@{{host}}", "…@{{host}}");
        TYPED.put("https://{{user}}:{{pw}}/hunter@{{host}}/v1", "https://…@{{host}}/v1");
        // a password nobody percent-encoded
        TYPED.put("https://deploy:hun@hunter@h/v1", "https://…@h/v1");
        TYPED.put("https://deploy:x/hunter@h/v1", "https://…@h/v1");
        TYPED.put("https://deploy:8/hunter@h/v1", "https://…@h/v1");
        TYPED.put("https://deploy:hunter?x@h/v1?a=b", "https://…@h/v1?a=…");
        TYPED.put("https://deploy:hunter#x@h/v1", "https://…@h/v1");
        TYPED.put("https://deploy:x@hunter/y@h/v1", "https://…@h/v1");
        TYPED.put("https://deploy:hunter w@h/v1", "https://…@h/v1");
        TYPED.put("https://deploy%3Ahunter@h/v1", "https://…@h/v1");
        TYPED.put("deploy:hunter://x@h/v1", "…@h/v1");
        // in the path and in the query, where a proxy's target is
        TYPED.put("https://proxy.example.com/https://deploy:hunter@h/v1",
                "https://proxy.example.com/https://…@h/v1");
        TYPED.put("https://proxy.example.com/?deploy:hunter@h", "https://proxy.example.com/?…@h");
        TYPED.put("https://proxy.example.com/?to=https://deploy:hunter@h", "https://proxy.example.com/?to=…");
    }

    @Test
    @DisplayName("a user name and password in the URL never leave, however the URL was typed")
    void userAndPasswordMasked() {
        TYPED.forEach((typed, masked) -> {
            assertThat(ResponseDisclosure.maskUrl(typed)).as(typed).isEqualTo(masked)
                    .doesNotContain("hunter").doesNotContain("deploy");
            for (String text : List.of(
                    ResponseDisclosure.body("GET", typed, response(200, Map.of(), "{}")),
                    ResponseDisclosure.body("GET", typed, new SecretRedaction.Disclosable(
                            response(200, Map.of(), "{}"), SecretRedaction.Withheld.BY_DEFAULT)),
                    ResponseDisclosure.included("GET", typed, new SecretRedaction.Disclosable(
                            response(200, Map.of(), "{}"), SecretRedaction.Withheld.BY_DEFAULT)))) {
                assertThat(text).as(typed).contains("Request: GET " + masked + "\n").doesNotContain("hunter");
            }
        });
    }

    @Test
    @DisplayName("a password whose slash stands right before the at sign, or a user name in broken brackets: no host and port reads like that, so all of it is masked")
    void aSlashRightBeforeTheAtSign() {
        assertThat(ResponseDisclosure.maskUrl("https://deploy:hunter/@h.example.com/x")).isEqualTo("https://…@h.example.com/x");
        assertThat(ResponseDisclosure.maskUrl("https://deploy:12a/@h.example.com/x")).isEqualTo("https://…@h.example.com/x");
        assertThat(ResponseDisclosure.maskUrl("https://[deploy/@h.example.com/x")).isEqualTo("https://…@h.example.com/x");
        assertThat(ResponseDisclosure.maskUrl("https://[deploy]/@h.example.com/x")).isEqualTo("https://…@h.example.com/x");
        assertThat(ResponseDisclosure.maskUrl("http://[::1]:80/@me")).isEqualTo("http://[::1]:80/@me");
    }

    @Test
    @DisplayName("a URL with no password keeps its shape: ports, IPv6, @ in a path, an address in a query")
    void ordinaryUrlsKeepTheirShape() {
        for (String url : List.of("https://h", "http://localhost:3000/users/@me", "http://localhost:3000",
                "{{base_url}}/npm/@scope/pkg", "http://{{host}}:{{port}}/v1", "http://[::1]:8080/v1",
                "https://registry.npmjs.org/@angular/core", "/relative/path", "", "h:80/x")) {
            assertThat(ResponseDisclosure.maskUrl(url)).as(url).isEqualTo(url);
        }
        assertThat(ResponseDisclosure.maskUrl("http://localhost:3000/find?mail=a@b.com&limit=1"))
                .isEqualTo("http://localhost:3000/find?mail=…&limit=…");
        assertThat(ResponseDisclosure.maskUrl("https://api.example.com/users/ann@example.com/mail"))
                .as("only the name before the at sign goes").isEqualTo("https://api.example.com/users/…@example.com/mail");
        assertThat(ResponseDisclosure.maskUrl(null)).isEmpty();
    }

    @Test
    @DisplayName("the failure text made on this machine quotes the URL: its password and its query values are masked there too")
    void theFailureTextIsMasked() {
        ApiModel.Request r = new ApiModel.Request();
        r.method = "GET";
        r.url = "http://deploy:hunter 2@127.0.0.1:1/x?key=QUERY-VALUE";
        ApiResponse got = new ApiClient().send(r, Map.of());
        assertThat(got.error()).as("the JDK really quotes it").contains("hunter 2@");

        for (String text : List.of(ResponseDisclosure.body("GET", r.url, got),
                ResponseDisclosure.body("GET", r.url, new SecretRedaction.Disclosable(got,
                        SecretRedaction.Withheld.BY_DEFAULT)))) {
            assertThat(text).contains("no route — ").contains("at index").contains("…@127.0.0.1:1/x?key=…")
                    .doesNotContain("hunter").doesNotContain("deploy").doesNotContain("QUERY-VALUE");
        }
        assertThat(ResponseDisclosure.maskError("connection refused")).isEqualTo("connection refused");
        assertThat(ResponseDisclosure.maskError("unsupported URI ftp://deploy:hunter@h/x"))
                .isEqualTo("unsupported URI ftp://…@h/x");
        assertThat(ResponseDisclosure.maskError("cannot reach deploy:hunter@h")).isEqualTo("…@h");
        assertThat(ResponseDisclosure.maskError("deploy:hunter@h, then http://h/x")).doesNotContain("hunter");
        assertThat(ResponseDisclosure.maskError("Illegal character in scheme name at index 0: 1 deploy:hunter@h/x"))
                .isEqualTo("Illegal character in scheme name at index 0: …@h/x");
        assertThat(ResponseDisclosure.maskError(null)).isEqualTo("unknown error");
    }

    @Test
    @DisplayName("The body cap is code-point-safe and marked when truncated")
    void bodyCapIsCodePointSafe() {
        String emoji = "🚀".repeat(4_000); // 2 chars each: the cap lands mid-pair
        var r = response(500, Map.of(), emoji);
        String text = ResponseDisclosure.body("POST", "https://h/x", r);
        assertThat(text).contains("[body truncated]");
        // no lone surrogate survived the cap (v1.149.0's lesson)
        String capped = ResponseDisclosure.cap(emoji, ResponseDisclosure.MAX_BODY_CHARS);
        assertThat(Character.isHighSurrogate(capped.charAt(capped.length() - 1))).isFalse();
    }

    @Test
    @DisplayName("A no-route response is disclosed as the error, not a fake status")
    void noRouteIsHonest() {
        var r = ApiResponse.failure(5L, "connection refused");
        String text = ResponseDisclosure.body("GET", "https://h/x", r);
        assertThat(text).contains("no route").contains("connection refused")
                .doesNotContain("Status:");
    }

    @Test
    @DisplayName("The consent line matches what the body actually carries")
    void consentLineIsTrue() {
        String what = ResponseDisclosure.what(null);
        assertThat(what)
                .contains("method and URL")
                .contains("query values masked")
                .contains("credentials removed")
                .contains(String.valueOf(ResponseDisclosure.MAX_BODY_CHARS));
    }
}
