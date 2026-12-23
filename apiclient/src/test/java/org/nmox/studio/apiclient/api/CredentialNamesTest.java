package org.nmox.studio.apiclient.api;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Which variable names the import report calls credentials. Matched word by
 * word, so a name that merely CONTAINS "auth" or "token" is left alone.
 */
class CredentialNamesTest {

    @Test
    @DisplayName("the listed words, through every separator and camelCase hump")
    void credentials() {
        for (String name : new String[]{"token", "TOKEN", "access_token", "accessToken", "AccessToken",
            "refresh-token", "client.secret", "CLIENT_SECRET", "password", "db_passwd", "apiKey", "api_key",
            "API_KEY", "X-API-Key", "APIKey", "apikey", "api key", "auth", "authToken", "OAuthToken", "bearer",
            "bearerValue", "credential", "awsCredentials", "private_key", "privateKey", "PRIVATE KEY",
            "token2", "jwt", "Authorization", "secrets"}) {
            assertThat(CredentialNames.looksLikeCredential(name)).as(name).isTrue();
        }
    }

    @Test
    @DisplayName("names that only contain a listed word, and plain ones, are not credentials")
    void notCredentials() {
        for (String name : new String[]{"baseUrl", "base_url", "id", "author", "authorName", "tokenizer",
            "secretary", "key", "sort_key", "keyboard", "passwordless", "host", "", null, "api", "private",
            "bearing", "userId", "page"}) {
            assertThat(CredentialNames.looksLikeCredential(name)).as(String.valueOf(name)).isFalse();
        }
    }

    @Test
    @DisplayName("a name is cut into words the way a reader cuts it")
    void words() {
        assertThat(CredentialNames.words("OAuthToken")).containsExactly("o", "auth", "token");
        assertThat(CredentialNames.words("X-API-Key")).containsExactly("x", "api", "key");
        assertThat(CredentialNames.words("APIKey2Go")).containsExactly("api", "key", "go");
        assertThat(CredentialNames.words("client.secret_v2")).containsExactly("client", "secret", "v");
    }
}
