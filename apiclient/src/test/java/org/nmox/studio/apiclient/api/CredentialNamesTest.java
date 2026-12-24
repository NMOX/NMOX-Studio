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
    @DisplayName("the names a review found imported as plain text, each one by name")
    void theNamesAReviewFound() {
        for (String name : new String[]{"authtoken", "accesstoken", "clientsecret", "dbpassword", "DB_PASS",
            "pass", "cookie", "session_id", "signing_key", "subscription_key", "app_key", "secretkey",
            "apitoken"}) {
            assertThat(CredentialNames.looksLikeCredential(name)).as(name).isTrue();
        }
    }

    @Test
    @DisplayName("run-together and two-word credentials: every spelling of one name, with and without its separators")
    void runTogetherAndPairs() {
        for (String name : new String[]{"AuthToken", "AUTHTOKEN", "auth.token", "Ocp-Apim-Subscription-Key",
            "subscriptionkey", "SigningKey", "signingkey", "appkey", "APP-KEY", "sessionid", "SessionId",
            "SESSION-ID", "privatekey", "clientkey", "consumer_key", "master_key", "encryption_key",
            "webhook_signing_key", "deploy_key", "ssh_key", "hmac_key", "license_key", "service_account_key",
            "refreshtoken", "useraccesstoken", "dbpass", "rootpassword", "adminpwd", "csrftoken", "Cookies",
            "session_cookie", "userpass", "passphrase", "basicauth", "oauthsecret"}) {
            assertThat(CredentialNames.looksLikeCredential(name)).as(name).isTrue();
        }
    }

    @Test
    @DisplayName("the words that only LOOK like one stay plain: passenger, compass, keyboard, monkey and their kind")
    void theFalsePositivesNotAccepted() {
        for (String name : new String[]{"passenger", "compass", "keyboard", "monkey", "passport", "passive",
            "bypass", "passenger_count", "encompass", "turkey", "hockey", "keynote", "keyword", "cookiecutter",
            "tokenizer", "tokenize", "secretariat", "primary_key", "public_key", "publickey", "sort_key",
            "partition_key", "foreign_key", "cache_key", "idempotency_key_name", "key_id", "session",
            "session_count", "sessions", "user_id", "userid", "client_id", "clientid", "app_id", "appid",
            "account_id", "database", "db_host", "api_version", "apiversion", "access_level", "refresh_rate",
            "signing_region", "subscription_plan", "author", "authority", "oauth_url", "basic", "root",
            "admin", "service", "passed", "passes"}) {
            assertThat(CredentialNames.looksLikeCredential(name)).as(name).isFalse();
        }
    }

    @Test
    @DisplayName("the false positives that ARE accepted, by name, so the cost stated in the class is a measured one")
    void theFalsePositivesAccepted() {
        // each is masked and leaves the file until someone unticks Secret:
        // the price of not writing DB_PASS or a cookie into a committed file
        for (String name : new String[]{"auth_url", "pass_count", "cookie_banner", "first_pass", "pass_through",
            "token_count", "secret_santa"}) {
            assertThat(CredentialNames.looksLikeCredential(name)).as(name).isTrue();
        }
    }

    @Test
    @DisplayName("a run-together word is cut only when EVERY piece is a known word, longest first, and not at all past forty characters")
    void pieces() {
        assertThat(CredentialNames.pieces("accesstoken")).containsExactly("access", "token");
        assertThat(CredentialNames.pieces("dbpassword")).containsExactly("db", "password");
        assertThat(CredentialNames.pieces("apitoken")).containsExactly("api", "token");
        assertThat(CredentialNames.pieces("secretkey")).containsExactly("secret", "key");
        assertThat(CredentialNames.pieces("useraccesstoken")).containsExactly("user", "access", "token");
        assertThat(CredentialNames.pieces("passenger")).as("'enger' is no word here").isNull();
        assertThat(CredentialNames.pieces("compass")).isNull();
        assertThat(CredentialNames.pieces("monkey")).isNull();
        assertThat(CredentialNames.pieces("token")).as("a known word is not cut").isNull();
        assertThat(CredentialNames.pieces("apikey")).as("a listed word is not cut").isNull();
        assertThat(CredentialNames.pieces("token".repeat(8))).hasSize(8);
        assertThat(CredentialNames.pieces("token".repeat(8) + "x")).as("41 characters: not searched").isNull();
        assertThat(CredentialNames.looksLikeCredential("token".repeat(9))).isFalse();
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
