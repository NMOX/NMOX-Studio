package org.nmox.studio.apiclient.api;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The environment import's one hard law: API Studio environments live
 * in the COMMITTABLE .nmoxapi.json, so a value Postman marks secret
 * never crosses the border — counted and pointed at the keychain
 * instead. (The v1.177.0 refusal for these files is closed by this
 * feature; the refusal now points at the menu item.)
 */
class PostmanEnvironmentTest {

    @Test
    @DisplayName("Name and plain values import; the file's identity is kept")
    void happyPath() {
        var got = PostmanCodec.parseEnvironment("""
                {"name":"Staging","values":[
                  {"key":"baseUrl","value":"https://staging.example.com","enabled":true},
                  {"key":"tenant","value":"acme","type":"default"}]}""");
        assertThat(got.name()).isEqualTo("Staging");
        assertThat(got.values())
                .containsEntry("baseUrl", "https://staging.example.com")
                .containsEntry("tenant", "acme");
        assertThat(got.notes()).isEmpty();
    }

    @Test
    @DisplayName("A secret-typed value is carried, MARKED secret: the merge sends it to the keychain")
    void secretTypedValuesAreMarked() {
        // until secret variables existed this row was left out, with a
        // note sending the user to the Auth field: an environment had
        // nowhere to keep it but the committable file
        var got = PostmanCodec.parseEnvironment("""
                {"name":"Prod","values":[
                  {"key":"baseUrl","value":"https://api.example.com"},
                  {"key":"region","value":"eu-1","type":"secret"},
                  {"key":"old","value":"x","enabled":false}]}""");
        assertThat(got.values()).containsOnlyKeys("baseUrl", "region");
        assertThat(got.secrets()).as("Postman's own mark, on a name no credential rule would flag")
                .containsExactly("region");
        assertThat(got.notes()).noneMatch(n -> n.contains("secret-typed"));
        assertThat(got.notes()).anyMatch(n -> n.contains("disabled"));

        // and the merge is where the mark becomes a keychain value
        var w = new org.nmox.studio.apiclient.model.ApiModel.Workspace();
        var merged = ImportMerge.environment(w, got.name(), got.values(), got.secrets());
        assertThat(merged.target().variables).containsOnlyKeys("baseUrl");
        assertThat(merged.target().secrets).containsExactly("region");
        assertThat(merged.secretValues()).containsExactly(java.util.Map.entry("region", "eu-1"));
    }

    @Test
    @DisplayName("An environment of secrets only imports; collections and non-environments refuse with the fix")
    void honestRefusals() {
        var allSecret = PostmanCodec.parseEnvironment("""
                {"name":"P","values":[
                  {"key":"k","value":"v","type":"secret"}]}""");
        assertThat(allSecret.secrets()).containsExactly("k");
        assertThatThrownBy(() -> PostmanCodec.parseEnvironment("""
                {"info":{"name":"C"},"item":[]}"""))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Postman Collection");
        assertThatThrownBy(() -> PostmanCodec.parseEnvironment("{\"x\":1}"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("values");
    }

    @Test
    @DisplayName("The collection import's refusal now points at this feature")
    void refusalPointsAtTheMenuItem() {
        assertThatThrownBy(() -> PostmanCodec.parse("""
                {"name":"Env","values":[{"key":"a","value":"1"}]}"""))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Postman Environment…");
    }
}
