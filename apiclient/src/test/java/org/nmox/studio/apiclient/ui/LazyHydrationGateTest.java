package org.nmox.studio.apiclient.ui;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The lazy-hydration laws (v1.201.0, David-approved after a live
 * prompt-storm): API Studio must not bulk-read every request's keychain
 * token at tab open — after any binary change (every upgrade) that
 * fired a macOS password prompt at startup. Tokens load per request on
 * first display/send/duplicate/copy-curl instead. The wiring lives in
 * one Swing class, so these are source gates (the DialogSafetyTest
 * idiom), each half proven by mutation.
 */
class LazyHydrationGateTest {

    private static String source() throws Exception {
        return Files.readString(Path.of("src", "main", "java", "org", "nmox",
                "studio", "apiclient", "ui", "ApiClientTopComponent.java"));
    }

    private static String method(String src, String signature) {
        int at = src.indexOf(signature);
        assertThat(at).as(signature + " exists").isGreaterThan(0);
        int end = src.indexOf("\n    private ", at + 1);
        return src.substring(at, end > 0 ? end : src.length());
    }

    @Test
    @DisplayName("workspace load never bulk-reads the keychain — the prompt storm stays dead")
    void reconcileDoesNotBulkRead() throws Exception {
        String body = method(source(), "private void reconcileSecrets(");
        assertThat(body)
                .as("re-adding ApiSecrets.read to the load loop recreates the "
                        + "at-startup password prompt after every upgrade")
                .doesNotContain("ApiSecrets.read");
        assertThat(body)
                .as("the legacy plaintext migration WRITE must stay — old files "
                        + "still need their tokens moved into the keychain")
                .contains("SavedTokens.store(");
    }

    @Test
    @DisplayName("every consumer hydrates its own request on first use")
    void consumersHydrate() throws Exception {
        String src = source();
        assertThat(method(src, "private void bindRequest("))
                .as("selection shows the real token once loaded").contains("hydrateAuth(");
        // each names the workspace folder: the slot is this folder's own for
        // the request since 3.14 (a bare id was any folder's to claim)
        String send = method(src, "private void dispatch(");
        assertThat(send)
                .as("a send loads the token on the send lane, off the EDT")
                .contains("File dir = snapshot.workspaceDir();")
                .contains("request.authToken = hydrateAuthNow(live, dir);");
        // This folder's OWN slot is read before the question: its text may name a {{variable}}
        // (the Auth tab says they resolve), and a secret one has to be IN the question. What an
        // older release kept under the bare id, which any folder's file can name, is read only
        // after a yes; before it, only whether one is there.
        assertThat(send.indexOf("request.authToken = hydrateAuthNow(live, dir);"))
                .as("before the question, so the variables the token names are asked about")
                .isBetween(0, send.indexOf("hosts.refusalBeforeKeychain("));
        assertThat(send.indexOf("adoptOlderToken(live, dir)"))
                .as("the older release's token: only after the question of where it would go has been answered")
                .isGreaterThan(send.indexOf("hosts.refusalBeforeKeychain("));
        assertThat(send.indexOf("olderTokenWaits(dir, request.id)"))
                .as("and before it, a yes or a no").isBetween(0, send.indexOf("hosts.refusalBeforeKeychain("));
        assertThat(send).as("the send reaches the keychain through those doors only")
                .doesNotContain("ApiSecrets.read").doesNotContain("adoptLegacyToken(");
        assertThat(method(src, "private void duplicateSelected("))
                .as("duplicating an untouched request must still carry its secret")
                .contains("hydrateAuthNow(source, dir)");
        assertThat(src)
                .as("copy-curl renders what Send would run — auth included")
                .contains("hydrateAuthNow(target, dir)");
    }

    @Test
    @DisplayName("save() skips never-hydrated requests — no keychain entry is wiped with an empty push")
    void saveSkipsUnhydrated() throws Exception {
        // save() and saveNow() both end in this one: the write a secret
        // variable's edit waits on reports back through its argument
        String body = method(source(), "private void save(java.util.concurrent.CompletableFuture<Written> written)");
        assertThat(body).as("a save asks tokenPush what the keychain is owed, and nothing else")
                .contains("tokenPush(r)").doesNotContain("ApiSecrets.save").doesNotContain("SavedTokens.clear");
        assertThat(method(source(), "private TokenPush tokenPush("))
                .as("pushing the blank token of a request nobody looked at, or whose look-up found nothing, "
                        + "would remove its keychain entry on the first autosave — the silent "
                        + "token-destruction path. Only over a token that was on this screen "
                        + "(KeychainGaveNothingWindowTest drives it)")
                .contains("return keptTokens.remove(r) == null ? null : new TokenPush(r, r.id, \"\", null);");
    }

    @Test
    @DisplayName("a consulted id is never consulted again — a denied prompt stays denied")
    void deniedPromptCachedPerSession() throws Exception {
        String body = method(source(), "private String hydrateAuthNow(");
        assertThat(body)
                .as("the add-and-check is the once-per-session guarantee: "
                        + "without it every selection re-fires the OS prompt "
                        + "the user already denied")
                .contains("if (!hydratedAuth.contains(r)) {");
        assertThat(body.indexOf("hydratedAuth.add(r);"))
                .as("marked once the keychain has answered: marked before, a save in between deletes the token"
                        + " (TokenLookupTest)")
                .isGreaterThan(body.indexOf("ApiSecrets.readToken("));
        assertThat(body)
                .as("this workspace's own slot, never the bare request id a shared file supplies")
                .contains("ApiSecrets.readToken(dir, r.id)").doesNotContain("ApiSecrets.read(");
    }
}
