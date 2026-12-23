package org.nmox.studio.apiclient.api;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.nmox.studio.apiclient.model.ApiModel;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;

/**
 * The one place an imported {@code Authorization} header becomes the
 * keychain-backed Auth field (the v1.97.0 secrets law at every import
 * border). curl, HAR and .http each carried a copy of this; the Postman
 * import read header rows without one, so a {@code Bearer} token typed
 * into Postman's Headers tab landed in the committable
 * {@code .nmoxapi.json}. One implementation, so a fourth importer cannot
 * forget it and a fix reaches every border.
 *
 * <p>What an importer does with a value this REFUSES to lift is its own
 * decision and differs on purpose: curl and .http keep the row the user
 * typed (with a note), a HAR drops it (a recording's credential), Postman
 * keeps it and names the request.
 */
final class AuthorizationHeader {

    private AuthorizationHeader() {
    }

    static boolean is(String headerName) {
        return headerName != null && "Authorization".equalsIgnoreCase(headerName.trim());
    }

    /**
     * Moves a {@code Bearer <token>} or {@code Basic <base64 of user:pass>}
     * value into the request's Auth field.
     *
     * @return true when the value was lifted; false when it is neither
     *         (an opaque scheme, a bare {@code {{variable}}}, base64 that
     *         is not {@code user:password}) and the request is untouched
     */
    static boolean lift(ApiModel.Request r, String value) {
        if (value == null) {
            return false;
        }
        if (value.regionMatches(true, 0, "Bearer ", 0, 7)) {
            String token = value.substring(7).trim();
            if (token.isEmpty()) {
                return false;
            }
            r.authType = AuthType.BEARER;
            r.authToken = token;
            return true;
        }
        if (value.regionMatches(true, 0, "Basic ", 0, 6)) {
            try {
                String decoded = new String(Base64.getDecoder()
                        .decode(value.substring(6).trim()), StandardCharsets.UTF_8);
                if (decoded.contains(":")) {
                    r.authType = AuthType.BASIC;
                    r.authToken = decoded;
                    return true;
                }
            } catch (IllegalArgumentException notBase64) {
                // not a credential this field can hold: the caller decides
            }
        }
        return false;
    }
}
