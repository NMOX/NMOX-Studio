package org.nmox.studio.apiclient.ui;

import java.io.File;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.api.SecretVariables.Op;
import org.nmox.studio.apiclient.api.StoredSecrets;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Pair;
import org.nmox.studio.apiclient.model.ApiModel.Request;

import static org.assertj.core.api.Assertions.assertThat;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.everythingUnder;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.first;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.strip;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.workspace;

/**
 * A secret whose VALUE holds a character a URL cannot carry, used in the
 * path or the query of the URL box.
 *
 * <p>A third review measured what that said: "the address of this URL (its
 * scheme, host or port) uses a secret variable: {{api_key}} … Make it a
 * plain variable." The secret was not in the address, and the advice was to
 * take a password out of the keychain and write it into a shared file.
 *
 * <p>What the client does for a PLAIN variable in the URL box, measured
 * here: it is put in exactly as stored, not encoded, and the JDK refuses
 * the result with a message that quotes the URL. A secret is treated the
 * same way (used as stored, so one rule holds for both kinds and a value
 * that is already encoded is not encoded twice), except that its refusal is
 * said in words that name the variable and never the value: encode it, or
 * move it to a Params row, which encodes. Never "make it plain".
 */
class SecretValueInUrlWindowTest {

    private static final String NOT_URL_BEFORE = "Not sent — the value of ";
    private static final String NOT_URL_AFTER = " has a character in it that a URL cannot carry (a space, for example). In the"
            + " URL box a variable is used exactly as stored: percent-encode the value in Variables…, or move it to a"
            + " row on the Params tab, which encodes it for you.";

    @TempDir
    Path personal;
    @TempDir
    File dir;

    private SecretWindowFixture fx;
    private Environment onDisk;

    @BeforeEach
    void isolate() throws Exception {
        fx = new SecretWindowFixture(personal);
    }

    @AfterEach
    void restore() {
        fx.close();
    }

    private ApiClientTopComponent window(String value) throws Exception {
        onDisk = fx.workspaceOnDisk(dir, "/pets");
        StoredSecrets.written(dir, onDisk.id, List.of(Op.save("api_key", value)));
        // every place agreed already: what is under test is the refusal, not the question
        StoredSecrets.allow(dir, onDisk.id, "api_key", fx.host());
        return fx.loaded(dir);
    }

    private void refusedForItsValue(ApiClientTopComponent window, String value) throws Exception {
        assertThat(strip(window)).isEqualTo(NOT_URL_BEFORE + "{{api_key}}" + NOT_URL_AFTER);
        assertThat(strip(window)).as("the review's sentence, and its advice, are gone")
                .doesNotContain("address").doesNotContainIgnoringCase("plain").doesNotContain(value);
        assertThat(fx.seen).as("nothing was sent").isEmpty();
        assertThat(workspace(window).history).isEmpty();
        assertThat(everythingUnder(dir.toPath()) + everythingUnder(personal)).doesNotContain(value);
    }

    @Test
    @DisplayName("W-I: a secret with a space, in the PATH of the URL box: refused for what is true (its value cannot go in a URL), never as a secret in the address")
    void aValueWithASpaceInThePath() throws Exception {
        ApiClientTopComponent window = window("has space AAAA-BBBB");
        Request r = first(window);
        fx.onEdt(window, () -> {
            r.headers.clear();
            r.url = "{{base_url}}/p/{{api_key}}";
        });

        fx.send(window);

        refusedForItsValue(window, "AAAA-BBBB");
    }

    @Test
    @DisplayName("W-I: a password with % and ^, in a QUERY typed into the URL box: the same true refusal")
    void aValueWithAPercentAndACaretInTheQuery() throws Exception {
        ApiClientTopComponent window = window("p%ss^AAAA-BBBB");
        Request r = first(window);
        fx.onEdt(window, () -> {
            r.headers.clear();
            r.url = "{{base_url}}/login?password={{api_key}}";
        });

        fx.send(window);

        refusedForItsValue(window, "AAAA-BBBB");
    }

    @Test
    @DisplayName("the same value in a Params row is encoded and sent, which is what the refusal tells the person to do")
    void theSameValueInAParamsRowIsSent() throws Exception {
        ApiClientTopComponent window = window("p%ss^AAAA BBBB");
        Request r = first(window);
        fx.onEdt(window, () -> {
            r.headers.clear();
            r.url = "{{base_url}}/login";
            r.params.add(new Pair("password", "{{api_key}}"));
        });

        fx.send(window);

        assertThat(fx.seen).containsExactly("/login?password=p%25ss%5EAAAA+BBBB | null | null");
        assertThat(strip(window)).doesNotContain("Not sent");
    }

    @Test
    @DisplayName("a value that is already percent-encoded goes into the URL box as stored: it is not encoded twice")
    void anEncodedValueIsUsedAsStored() throws Exception {
        ApiClientTopComponent window = window("p%25ss%5EAAAA%20BBBB");
        Request r = first(window);
        fx.onEdt(window, () -> {
            r.headers.clear();
            r.url = "{{base_url}}/login?password={{api_key}}";
        });

        fx.send(window);

        assertThat(fx.seen).containsExactly("/login?password=p%25ss%5EAAAA%20BBBB | null | null");
    }

    @Test
    @DisplayName("what a PLAIN variable does in the URL box, for comparison: used as stored too, and the JDK's refusal names the URL; a secret's never does")
    void aPlainVariableIsUsedAsStoredToo() throws Exception {
        ApiClientTopComponent window = window("unused-secret-123456");
        Request r = first(window);
        Environment env = workspace(window).active();
        fx.onEdt(window, () -> {
            env.variables.put("page", "has space");
            r.headers.clear();
            r.url = "{{base_url}}/p/{{page}}";
        });

        fx.send(window);

        assertThat(fx.seen).as("not encoded for the person, and not sent").isEmpty();
        assertThat(strip(window)).as("the JDK's own words, which quote the URL: fine for a value the file holds")
                .contains("Illegal character in path").contains("has space")
                .doesNotContain("Not sent — the value of");
    }

    @Test
    @DisplayName("two secrets in the URL, one of them unusable: the refusal names that one only")
    void onlyTheOneThatCannotBeCarriedIsNamed() throws Exception {
        ApiClientTopComponent window = window("fine-value-123456");
        Request r = first(window);
        Environment env = workspace(window).active();
        fx.onEdt(window, () -> {
            env.secrets.add("tenant");
            r.headers.clear();
            r.url = "{{base_url}}/t/{{tenant}}?key={{api_key}}";
        });
        StoredSecrets.written(dir, onDisk.id, List.of(Op.save("tenant", "two words")));
        StoredSecrets.allow(dir, onDisk.id, "tenant", fx.host());

        fx.send(window);

        assertThat(strip(window)).isEqualTo(NOT_URL_BEFORE + "{{tenant}}" + NOT_URL_AFTER);
        assertThat(fx.seen).isEmpty();
    }
}
