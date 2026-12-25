package org.nmox.studio.apiclient.api;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Request;

import static org.assertj.core.api.Assertions.assertThat;

/** OAuth 2 out of the three formats that carry it. */
class ImportedSignInsTest {

    private static final String POSTMAN = """
            {"info":{"name":"Shop","schema":"https://schema.getpostman.com/json/collection/v2.1.0/collection.json"},
             "auth":{"type":"oauth2","oauth2":[{"key":"grant_type","value":"authorization_code_with_pkce"},
               {"key":"authUrl","value":"https://l.example/authorize"},{"key":"accessTokenUrl","value":"https://l.example/token"},
               {"key":"clientId","value":"shop"},{"key":"clientSecret","value":"MARKER-secret"},
               {"key":"scope","value":"read"},{"key":"client_authentication","value":"body"},
               {"key":"accessToken","value":"MARKER-old-token"},
               {"key":"redirect_uri","value":"https://oauth.pstmn.io/v1/callback"}]},
             "item":[{"name":"A","request":{"method":"GET","url":"https://a.example/a"}},
                     {"name":"B","request":{"method":"GET","url":"https://a.example/b"}},
                     {"name":"C","request":{"method":"GET","url":"https://a.example/c","auth":{"type":"oauth2","oauth2":[
                        {"key":"grant_type","value":"client_credentials"},{"key":"accessTokenUrl","value":"https://m.example/token"},
                        {"key":"clientId","value":"robot"},{"key":"clientSecret","value":"{{robot_word}}"},
                        {"key":"addTokenTo","value":"queryParams"}]}}},
                     {"name":"D","request":{"method":"GET","url":"https://a.example/d","auth":{"type":"oauth2","oauth2":[
                        {"key":"grant_type","value":"implicit"}]}}}]}""";

    @Test
    @DisplayName("Postman: each different sign-in is one request, first, and the others send its token")
    void postman() {
        PostmanCodec.Imported got = PostmanCodec.parse(POSTMAN);
        assertThat(got.requests()).extracting(r -> r.name).containsExactly("Sign in", "Sign in 2", "A", "B", "C", "D");
        Request person = got.requests().get(0);
        assertThat(person.signIn.browser).isTrue();
        assertThat(person.url).isEqualTo("https://l.example/token");
        assertThat(person.signIn.address).isEqualTo("https://l.example/authorize");
        assertThat(person.signIn.secretVariable).isEqualTo("client_secret");
        assertThat(person.signIn.redirect).isEmpty();
        assertThat(got.variables()).containsEntry("client_secret", "MARKER-secret");
        assertThat(got.secrets()).contains("client_secret", "robot_word");
        for (int i : new int[]{2, 3}) {
            assertThat(got.requests().get(i).authType).isEqualTo(AuthType.BEARER);
            assertThat(got.requests().get(i).authToken).isEqualTo("{{access_token}}");
        }
        // Postman's own default: the app says who it is in the header
        Request robot = got.requests().get(1);
        assertThat(robot.signIn.browser).isFalse();
        assertThat(robot.authType).isEqualTo(AuthType.BASIC);
        assertThat(robot.authToken).isEqualTo("robot:{{robot_word}}");
        assertThat(robot.signIn.secretVariable).isEmpty();
        assertThat(got.requests().get(4).params).extracting(p -> p.name + "=" + p.value)
                .containsExactly("access_token={{access_token_2}}");
        assertThat(got.requests().get(5).authType).isEqualTo(AuthType.NONE);
        String notes = String.join("\n", got.notes());
        assertThat(notes).contains("implicit").contains("http://127.0.0.1/callback").contains("\"Sign in 2\"")
                .doesNotContain("MARKER");
    }

    @Test
    @DisplayName("nothing the import wrote out of a credential is in the file")
    void theFile() {
        PostmanCodec.Imported got = PostmanCodec.parse(POSTMAN);
        var w = new org.nmox.studio.apiclient.model.ApiModel.Workspace();
        var c = new org.nmox.studio.apiclient.model.ApiModel.Collection();
        c.requests.addAll(got.requests());
        w.collections.add(c);
        ImportMerge.Outcome merged = ImportMerge.variables(w, "Shop", got.variables(), got.secrets());
        assertThat(merged.secretValues()).containsEntry("client_secret", "MARKER-secret");
        assertThat(WorkspaceIO.toJson(w)).contains("client_secret").doesNotContain("MARKER");
    }

    @Test
    @DisplayName("Insomnia: the sign-in is made after the environments, so it takes no name that is there")
    void insomnia() {
        InsomniaCodec.Imported got = InsomniaCodec.parse("""
                {"_type":"export","resources":[{"_id":"w","_type":"workspace","name":"W"},
                 {"_id":"r","_type":"request","parentId":"w","name":"A","url":"https://a.example/","authentication":{
                   "type":"oauth2","grantType":"client_credentials","accessTokenUrl":"{{ _.login }}/token",
                   "clientId":"robot","clientSecret":"MARKER-2","credentialsInBody":true}},
                 {"_id":"p","_type":"request","parentId":"w","name":"B","url":"https://a.example/","authentication":{
                   "type":"oauth2","grantType":"password"}},
                 {"_id":"e","_type":"environment","parentId":"w","data":{"client_secret":"another","access_token":"x","login":"https://l.example"}}]}""");
        Request s = got.requests().get(0);
        assertThat(s.url).isEqualTo("{{login}}/token");
        assertThat(s.signIn.secretVariable).isEqualTo("client_secret_2");
        assertThat(got.variables()).containsEntry("client_secret_2", "MARKER-2").containsEntry("client_secret", "another");
        assertThat(got.secrets()).containsExactly("client_secret_2");
        assertThat(got.requests().get(1).authToken).isEqualTo("{{access_token_2}}");
        assertThat(got.notes()).anyMatch(n -> n.contains("password"));
    }

    @Test
    @DisplayName("OpenAPI: a scheme becomes a sign-in with the scopes its operations need, and its app's ID to fill in")
    void openApi() {
        OpenApiCodec.Imported got = OpenApiCodec.parse("""
                {"openapi":"3.0.0","info":{"title":"T"},"servers":[{"url":"https://api.example"}],
                 "security":[{"login":["read"]}],
                 "paths":{"/a":{"get":{"summary":"A"},"post":{"summary":"B","security":[{"login":["write"]}]},
                                "put":{"summary":"C","security":[]}}},
                 "components":{"securitySchemes":{"login":{"type":"oauth2","flows":{"clientCredentials":{"tokenUrl":"/t","scopes":{}},
                   "authorizationCode":{"authorizationUrl":"https://l.example/a","tokenUrl":"/token",
                   "scopes":{"read":"","write":"","admin":""}}}}}}}""");
        Request s = got.requests().get(0);
        assertThat(s.sendsSignIn()).isTrue();
        assertThat(s.url).isEqualTo("{{baseUrl}}/token");
        assertThat(s.signIn.scope.split(" ")).containsExactlyInAnyOrder("read", "write");
        assertThat(s.signIn.clientId).isEqualTo("{{client_id}}");
        assertThat(got.variables()).containsEntry("client_id", "");
        for (Request r : got.requests().subList(1, 4)) {
            assertThat(r.authType).as(r.name).isEqualTo(r.name.equals("C") ? AuthType.NONE : AuthType.BEARER);
        }
        assertThat(got.notes()).noneMatch(n -> n.contains("security schemes"));
    }
}
