package org.nmox.studio.apiclient.api;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.apiclient.model.ApiModel;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The one Authorization lift every importer shares (curl, HAR, .http, and
 * since 3.14 Postman's header rows). What it lifts lands in the
 * keychain-backed Auth field; what it refuses leaves the request exactly as
 * it was, so each importer can keep, drop or name the header by its own
 * rule.
 */
class AuthorizationHeaderTest {

    private static String b64(String s) {
        return Base64.getEncoder().encodeToString(s.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("Bearer and Basic are lifted, scheme matched without regard to case")
    void lifts() {
        ApiModel.Request bearer = new ApiModel.Request();
        assertThat(AuthorizationHeader.lift(bearer, "bearer  abc.def ")).isTrue();
        assertThat(bearer.authType).isEqualTo(AuthType.BEARER);
        assertThat(bearer.authToken).isEqualTo("abc.def");

        ApiModel.Request variable = new ApiModel.Request();
        assertThat(AuthorizationHeader.lift(variable, "Bearer {{token}}")).isTrue();
        assertThat(variable.authToken).as("a variable resolves at send, from the Auth field too").isEqualTo("{{token}}");

        ApiModel.Request basic = new ApiModel.Request();
        assertThat(AuthorizationHeader.lift(basic, "Basic " + b64("ada:pa:ss"))).isTrue();
        assertThat(basic.authType).isEqualTo(AuthType.BASIC);
        assertThat(basic.authToken).isEqualTo("ada:pa:ss");
    }

    @Test
    @DisplayName("what the Auth field cannot hold is refused, and the request is untouched")
    void refuses() {
        for (String value : new String[]{null, "", "Token abc", "{{authHeader}}", "Bearer", "Bearer   ",
            "Basic not-base64!", "Basic " + b64("no-colon-here"), "AWS4-HMAC-SHA256 Credential=x"}) {
            ApiModel.Request r = new ApiModel.Request();
            assertThat(AuthorizationHeader.lift(r, value)).as(String.valueOf(value)).isFalse();
            assertThat(r.authType).as(String.valueOf(value)).isEqualTo(AuthType.NONE);
            assertThat(r.authToken).as(String.valueOf(value)).isEmpty();
        }
    }

    @Test
    @DisplayName("the header is recognised by name whatever its case, and nothing else is")
    void name() {
        assertThat(AuthorizationHeader.is("Authorization")).isTrue();
        assertThat(AuthorizationHeader.is(" authorization ")).isTrue();
        assertThat(AuthorizationHeader.is("AUTHORIZATION")).isTrue();
        assertThat(AuthorizationHeader.is("Proxy-Authorization")).isFalse();
        assertThat(AuthorizationHeader.is("X-Authorization")).isFalse();
        assertThat(AuthorizationHeader.is(null)).isFalse();
    }
}
