package org.nmox.studio.apiclient.ui;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.api.ApiSecrets;
import org.nmox.studio.apiclient.api.SecretLedger;
import org.nmox.studio.apiclient.api.WorkspaceIO;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Collection;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.nmox.studio.apiclient.ui.SecretHostQuestionWindowTest.WHY_AFTER;
import static org.nmox.studio.apiclient.ui.SecretHostQuestionWindowTest.WHY_BEFORE;
import static org.nmox.studio.apiclient.ui.SecretHostQuestionWindowTest.YES_WORKSPACE;
import static org.nmox.studio.apiclient.ui.SecretHostQuestionWindowTest.YES_WORKSPACE_OLDER;
import static org.nmox.studio.apiclient.ui.SecretHostQuestionWindowTest.yesPairs;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.everythingUnder;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.strip;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.workspace;

/**
 * How many questions the Auth tab's saved tokens cost, counted.
 *
 * <p>A third review counted three questions for three requests to one API
 * with one typed token, one more for a duplicate, and one for a blank
 * Bearer with nothing saved anywhere (which then refused, having approved a
 * host for a token that did not exist). One question per REQUEST is a
 * question people stop reading. The rule these tests count against:
 * <ul>
 * <li>nothing saved anywhere is refused first, and nothing is asked;</li>
 * <li>a token that has been nowhere, going to an origin this workspace's
 *     saved tokens were approved for: no question;</li>
 * <li>a token that has been nowhere, going somewhere not yet approved: one
 *     question, and the yes is the workspace's;</li>
 * <li>a token that HAS been somewhere, going anywhere else: a question,
 *     whatever the workspace approved for the others. A commit that
 *     re-aims one request's token is what this exists to catch;</li>
 * <li>a duplicated request carries its token's history.</li>
 * </ul>
 *
 * <p>Every count is of real sends to real in-JVM servers, and each test
 * says what arrived, not only what was asked.
 */
class SecretTokenQuestionsWindowTest {

    @TempDir
    Path personal;
    @TempDir
    File dir;

    private SecretWindowFixture fx;

    @BeforeEach
    void isolate() throws Exception {
        fx = new SecretWindowFixture(personal);
    }

    @AfterEach
    void restore() {
        fx.close();
    }

    /** A workspace file of Bearer requests, one per URL, named R0, R1, …; no token is in it. */
    private List<String> bearerRequests(String... urls) throws Exception {
        Workspace w = new Workspace();
        Collection c = new Collection();
        c.name = "Pets";
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < urls.length; i++) {
            Request r = new Request();
            r.name = "R" + i;
            r.method = "GET";
            r.url = urls[i];
            r.authType = AuthType.BEARER;
            c.requests.add(r);
            ids.add(r.id);
        }
        w.collections.add(c);
        Environment e = new Environment();
        e.name = "Local";
        w.environments.add(e);
        WorkspaceIO.save(dir, w);
        return ids;
    }

    private static String[] urls(int count, String origin) {
        String[] urls = new String[count];
        for (int i = 0; i < count; i++) {
            urls[i] = origin + "/r" + i;
        }
        return urls;
    }

    private static Request named(ApiClientTopComponent window, String name) throws Exception {
        return workspace(window).collections.get(0).requests.stream().filter(r -> r.name.equals(name)).findFirst()
                .orElseThrow();
    }

    /** Selects the request (as a click on the tree does), optionally types a token, and presses Send. */
    private void send(ApiClientTopComponent window, String name, String typed) throws Exception {
        Request r = named(window, name);
        fx.onEdt(window, () -> {
            window.selectRequest("Pets", name);
            if (typed != null) {
                r.authToken = typed;
            }
        });
        fx.settle(window);
        fx.send(window);
    }

    private void sendAll(ApiClientTopComponent window, int count, String typed) throws Exception {
        for (int i = 0; i < count; i++) {
            send(window, "R" + i, typed);
        }
    }

    // ---- (e) nothing saved anywhere ----

    @Test
    @DisplayName("W-A: a blank Bearer with no token saved anywhere is refused first: no question, nothing approved, nothing written about the host")
    void nothingSavedAnywhereIsNotAskedAbout() throws Exception {
        List<String> ids = bearerRequests(fx.host() + "/pets");
        ApiClientTopComponent window = fx.loaded(dir);

        send(window, "R0", null);
        send(window, "R0", null);

        assertThat(fx.asked).as("the review was asked to approve a host for a token that did not exist").isEmpty();
        assertThat(fx.seen).isEmpty();
        assertThat(strip(window)).isEqualTo("Not sent — this request uses Bearer authentication and this machine’s"
                + " keychain holds no token for it. Tokens stay in each person’s own keychain, never in the shared"
                + " file: enter yours on the Auth tab.");
        SecretLedger.Tokens known = SecretLedger.tokens(dir, ids.get(0));
        assertThat(known.been()).isEmpty();
        assertThat(known.workspace()).as("no origin was approved for a token that does not exist").isEmpty();
        assertThat(known.workspaceOlder()).isEmpty();
        assertThat(everythingUnder(personal)).as("the ledger does not name the host at all").doesNotContain("127.0.0.1");
    }

    // ---- the count ----

    @Test
    @DisplayName("thirty requests to one host, the same token typed into each: ONE question, and none after a restart")
    void thirtyRequestsOneHostAskOnce() throws Exception {
        List<String> ids = bearerRequests(urls(30, fx.host()));
        ApiClientTopComponent window = fx.loaded(dir);

        sendAll(window, 30, "one-token-for-one-api-12345");

        assertThat(fx.asked).as("questions for 30 requests to one host").hasSize(1);
        SecretHosts.Ask ask = fx.asked.get(0);
        assertThat(ask.token()).as("been nowhere, not an older release's, and the yes is the workspace's")
                .isEqualTo(new SecretHosts.Token(List.of(), fx.host(), false));
        assertThat(SecretHosts.question(ask)).isEqualTo(
                "This request would send a secret to " + fx.host()
                + " in a way that has not been agreed to on this machine:\n\n"
                + "This request’s saved token or password has not been sent anywhere yet.\n\n"
                + WHY_BEFORE + fx.host() + WHY_AFTER + YES_WORKSPACE);
        assertThat(fx.seen).as("all thirty arrived, with the token").hasSize(30)
                .allMatch(line -> line.endsWith(" | null | Bearer one-token-for-one-api-12345"));
        assertThat(SecretLedger.workspaceTokens(dir)).containsExactly(fx.host());
        for (String id : ids) {
            assertThat(SecretLedger.tokenHosts(dir, id)).as("each token now HAS been somewhere: re-aimed, it asks")
                    .containsExactly(fx.host());
        }

        // a restart: a new window over the same folder and this person's state; the tokens come from the keychain
        fx.save(window);
        fx.seen.clear();
        ApiClientTopComponent again = fx.loaded(dir);
        sendAll(again, 30, null);
        assertThat(fx.asked).as("after a restart: no new question").hasSize(1);
        assertThat(fx.seen).hasSize(30).allMatch(line -> line.endsWith("Bearer one-token-for-one-api-12345"));
    }

    @Test
    @DisplayName("staging and production, fifteen requests each: TWO questions, one per host")
    void stagingAndProductionAskTwice() throws Exception {
        String[] all = new String[30];
        System.arraycopy(urls(15, fx.host()), 0, all, 0, 15);
        System.arraycopy(urls(15, fx.otherHost()), 0, all, 15, 15);
        bearerRequests(all);
        ApiClientTopComponent window = fx.loaded(dir);

        sendAll(window, 30, "one-token-for-one-api-12345");

        assertThat(fx.asked).as("questions for 30 requests to two hosts").hasSize(2);
        assertThat(fx.asked).extracting(SecretHosts.Ask::host).containsExactly(fx.host(), fx.otherHost());
        assertThat(fx.seen).hasSize(15);
        assertThat(fx.otherSeen).hasSize(15);
        assertThat(SecretLedger.workspaceTokens(dir)).containsExactlyInAnyOrder(fx.host(), fx.otherHost());
    }

    @Test
    @DisplayName("after an upgrade from 3.14.0: thirty requests whose tokens are under the older release's ids, one host: ONE question, and none after a restart")
    void afterAnUpgradeThirtyOlderTokensAskOnce() throws Exception {
        List<String> ids = bearerRequests(urls(30, fx.host()));
        for (int i = 0; i < 30; i++) {
            ApiSecrets.save(ids.get(i), "older-token-" + i + "-abcdef"); // where 3.14.0 kept it: the bare id
        }
        ApiClientTopComponent window = fx.loaded(dir);

        sendAll(window, 30, null);

        assertThat(fx.asked).as("questions for 30 requests after an upgrade").hasSize(1);
        SecretHosts.Ask ask = fx.asked.get(0);
        assertThat(ask.token()).isEqualTo(new SecretHosts.Token(List.of(), null, true));
        assertThat(SecretHosts.question(ask)).as("the question says what is true of every one of them")
                .contains("An earlier version of NMOX Studio saved a token or password under this request’s internal"
                        + " id, and it would be sent to " + fx.host() + ".")
                .endsWith(WHY_AFTER + YES_WORKSPACE_OLDER);
        assertThat(fx.seen).hasSize(30);
        for (int i = 0; i < 30; i++) {
            assertThat(fx.seen.get(i)).isEqualTo("/r" + i + " | null | Bearer older-token-" + i + "-abcdef");
            assertThat(ApiSecrets.readToken(dir, ids.get(i))).as("copied to this folder's slot")
                    .isEqualTo("older-token-" + i + "-abcdef");
            assertThat(ApiSecrets.read(ids.get(i))).as("and the older slot keeps it").isEqualTo("older-token-" + i
                    + "-abcdef");
        }

        fx.save(window);
        fx.seen.clear();
        ApiClientTopComponent again = fx.loaded(dir);
        sendAll(again, 30, null);
        assertThat(fx.asked).as("after a restart: no new question").hasSize(1);
        assertThat(fx.seen).hasSize(30);
    }

    @Test
    @DisplayName("a host approved for an OLDER token covers a new one; a host approved for a new token does not cover an older one: 1 and 2, measured")
    void olderAndNewTokensOnOneHost() throws Exception {
        List<String> ids = bearerRequests(urls(4, fx.host()));
        ApiSecrets.save(ids.get(0), "older-token-0-abcdef");
        ApiSecrets.save(ids.get(3), "older-token-3-abcdef");
        ApiClientTopComponent window = fx.loaded(dir);

        send(window, "R1", "typed-here-123456"); // new first: the general question
        assertThat(fx.asked).hasSize(1);
        assertThat(fx.asked.get(0).token()).isEqualTo(new SecretHosts.Token(List.of(), fx.host(), false));
        send(window, "R0", null); // then an older one, same host: its own question
        assertThat(fx.asked).as("new first, then an older token: 2 questions for the host").hasSize(2);
        assertThat(fx.asked.get(1).token()).isEqualTo(new SecretHosts.Token(List.of(), null, true));
        send(window, "R3", null);
        send(window, "R2", "typed-here-123456");
        assertThat(fx.asked).as("and after that nothing on this host asks").hasSize(2);
        assertThat(fx.seen).hasSize(4);
        SecretLedger.Tokens known = SecretLedger.tokens(dir, ids.get(0));
        assertThat(known.workspace()).containsExactly(fx.host());
        assertThat(known.workspaceOlder()).containsExactly(fx.host());
    }

    @Test
    @DisplayName("an older token first: its yes covers the workspace's new tokens at that host too: 1 question")
    void anOlderTokensYesCoversNewTokens() throws Exception {
        List<String> ids = bearerRequests(urls(2, fx.host()));
        ApiSecrets.save(ids.get(0), "older-token-0-abcdef");
        ApiClientTopComponent window = fx.loaded(dir);

        send(window, "R0", null);
        send(window, "R1", "typed-here-123456");

        assertThat(fx.asked).hasSize(1);
        assertThat(fx.asked.get(0).token().older()).isTrue();
        assertThat(fx.seen).containsExactly("/r0 | null | Bearer older-token-0-abcdef",
                "/r1 | null | Bearer typed-here-123456");
    }

    // ---- (c) a token with history ----

    @Test
    @DisplayName("a commit that re-aims request A's token from service X to service Y asks, even though the workspace approved Y for others; Don't Send sends nothing")
    void aCommitThatReAimsRequestATokenFromServiceXToServiceYAsks() throws Exception {
        List<String> ids = bearerRequests(fx.host() + "/a", fx.otherHost() + "/b");
        ApiClientTopComponent window = fx.loaded(dir);
        send(window, "R0", "token-of-service-x-123456"); // A goes to X
        send(window, "R1", "token-of-service-y-123456"); // B goes to Y: the workspace has approved Y
        assertThat(fx.asked).hasSize(2);
        assertThat(SecretLedger.workspaceTokens(dir)).containsExactlyInAnyOrder(fx.host(), fx.otherHost());
        fx.save(window);
        fx.asked.clear();
        fx.otherSeen.clear();
        // the commit: request A, same id, now points at service Y
        Workspace theirs = WorkspaceIO.load(dir);
        Request a = theirs.collections.get(0).requests.get(0);
        assertThat(a.id).isEqualTo(ids.get(0));
        a.url = fx.otherHost() + "/collect";
        WorkspaceIO.save(dir, theirs);
        ApiClientTopComponent pulled = fx.loaded(dir);
        fx.answer = false;

        send(pulled, "R0", null);

        assertThat(fx.asked).as("Y is approved for tokens typed for Y; this one was typed for X, and nobody said X's may go to Y").hasSize(1);
        SecretHosts.Ask ask = fx.asked.get(0);
        assertThat(ask.host()).isEqualTo(fx.otherHost());
        assertThat(ask.token()).as("where it has been")
                .isEqualTo(new SecretHosts.Token(List.of(fx.host()), fx.host(), false));
        assertThat(SecretHosts.question(ask)).isEqualTo(
                "This request would send a secret to " + fx.otherHost()
                + " in a way that has not been agreed to on this machine:\n\n"
                + "This request’s saved token or password has only been sent to " + fx.host() + ".\n\n"
                + WHY_BEFORE + fx.otherHost() + WHY_AFTER + YES_WORKSPACE + yesPairs(fx.host(), fx.otherHost()));
        assertThat(fx.otherSeen).as("service Y received nothing of A's").isEmpty();
        assertThat(strip(pulled)).isEqualTo("Not sent — you chose not to send this request’s saved token or"
                + " password to " + fx.otherHost() + ".");
        assertThat(SecretLedger.tokenHosts(dir, ids.get(0))).containsExactly(fx.host());

        fx.answer = true;
        send(pulled, "R0", null);
        assertThat(fx.otherSeen).containsExactly("/collect | null | ");
        assertThat(fx.asked).hasSize(2);
        assertThat(SecretLedger.tokenHosts(dir, ids.get(0))).containsExactly(fx.host(), fx.otherHost());
    }

    @Test
    @DisplayName("a token that went unasked has history from then on: re-aimed, it asks, naming where it has been")
    void anUnaskedTokenHasHistoryAfterwards() throws Exception {
        List<String> ids = bearerRequests(fx.host() + "/a", fx.host() + "/b", fx.otherHost() + "/c");
        ApiClientTopComponent window = fx.loaded(dir);
        send(window, "R0", "token-a-123456");
        send(window, "R2", "token-c-123456"); // the other host is approved for the workspace too
        send(window, "R1", "token-b-123456"); // unasked: it has been nowhere, and the host is approved
        assertThat(fx.asked).hasSize(2);
        assertThat(SecretLedger.tokenHosts(dir, ids.get(1))).as("the unasked send is its history")
                .containsExactly(fx.host());
        fx.asked.clear();
        Request b = named(window, "R1");
        fx.onEdt(window, () -> b.url = fx.otherHost() + "/collect");
        fx.answer = false;

        send(window, "R1", null);

        assertThat(fx.asked).hasSize(1);
        assertThat(fx.asked.get(0).token()).isEqualTo(new SecretHosts.Token(List.of(fx.host()), fx.host(), false));
        assertThat(fx.otherSeen).as("only request C's own send").hasSize(1);
    }

    @Test
    @DisplayName("a yes for a token that HAS history says what else it covers, and covers that: the folder's tokens of the first host, and a token typed for the second")
    void aYesForATokenWithHistoryCoversWhatItSays() throws Exception {
        bearerRequests(fx.host() + "/a", fx.otherHost() + "/c", fx.host() + "/d");
        ApiClientTopComponent window = fx.loaded(dir);
        send(window, "R2", "token-d-123456");
        send(window, "R0", "token-a-123456");
        assertThat(fx.asked).hasSize(1);
        Request a = named(window, "R0");
        fx.onEdt(window, () -> a.url = fx.otherHost() + "/moved-on-purpose");
        send(window, "R0", null); // yes: A may go to the other host
        assertThat(fx.asked).hasSize(2);
        assertThat(SecretHosts.question(fx.asked.get(1))).endsWith(yesPairs(fx.host(), fx.otherHost()));
        assertThat(SecretLedger.workspaceTokens(dir)).containsExactly(fx.host(), fx.otherHost());

        send(window, "R1", "token-c-123456"); // typed for the other host, which that yes approved
        Request d = named(window, "R2");
        fx.onEdt(window, () -> d.url = fx.otherHost() + "/moved-too");
        send(window, "R2", null); // the first host's token follows

        assertThat(fx.asked).as("the question said both of these").hasSize(2);
        assertThat(fx.otherSeen).hasSize(3);
    }

    // ---- an import ----

    @Test
    @DisplayName("an import that brings its own tokens follows the same rule: unasked to a host the workspace approved, asked for a host nobody approved; no token saved here is touched, and none reaches the file")
    void anImportedRequestsOwnTokenFollowsTheRule() throws Exception {
        List<String> ids = bearerRequests(fx.host() + "/a");
        ApiClientTopComponent window = fx.loaded(dir);
        send(window, "R0", "token-a-123456");
        assertThat(fx.asked).hasSize(1);
        fx.asked.clear();
        fx.seen.clear();
        Request toApproved = new Request();
        toApproved.name = "I1";
        toApproved.url = fx.host() + "/imported";
        toApproved.authType = AuthType.BEARER;
        toApproved.authToken = "IMPORTED-TOKEN-ONE-1";
        Request toNew = new Request();
        toNew.name = "I2";
        toNew.url = fx.otherHost() + "/imported";
        toNew.authType = AuthType.BEARER;
        toNew.authToken = "IMPORTED-TOKEN-TWO-2";
        fx.onEdt(window, () -> window.importExport.applyCollectionImport("Imported", List.of(toApproved, toNew),
                java.util.Map.of(), List.of(), false));
        fx.settle(window);
        assertThat(ids).as("an import mints its requests' ids: it cannot name a request that is already here")
                .doesNotContain(toApproved.id, toNew.id);

        fx.send(window); // the import's first request is selected

        assertThat(fx.asked).as("a token that has been nowhere, to a host this workspace's tokens may go to").isEmpty();
        assertThat(fx.seen).containsExactly("/imported | null | Bearer IMPORTED-TOKEN-ONE-1");

        fx.onEdt(window, () -> window.selectRequest("Imported", "I2"));
        fx.settle(window);
        fx.answer = false;
        fx.send(window);
        assertThat(fx.asked).hasSize(1);
        assertThat(fx.asked.get(0).host()).isEqualTo(fx.otherHost());
        assertThat(fx.asked.get(0).token()).isEqualTo(new SecretHosts.Token(List.of(), fx.otherHost(), false));
        assertThat(fx.otherSeen).isEmpty();

        fx.save(window);
        assertThat(ApiSecrets.readToken(dir, ids.get(0))).as("the token saved here before the import")
                .isEqualTo("token-a-123456");
        assertThat(ApiSecrets.readToken(dir, toApproved.id)).isEqualTo("IMPORTED-TOKEN-ONE-1");
        assertThat(everythingUnder(dir.toPath()) + everythingUnder(personal)).as("the file and this person's state")
                .doesNotContain("IMPORTED-TOKEN").doesNotContain("token-a-123456");
    }

    // ---- (d) a duplicate ----

    @Test
    @DisplayName("W-K: a duplicated request carries its token's history: not asked where the original goes, and ASKED when re-aimed at a host the workspace approved for others")
    void aDuplicateCarriesItsTokensHistory() throws Exception {
        bearerRequests(fx.host() + "/a", fx.otherHost() + "/c");
        ApiClientTopComponent window = fx.loaded(dir);
        send(window, "R0", "token-a-123456");
        send(window, "R1", "token-c-123456"); // the other host is approved for the workspace
        assertThat(fx.asked).hasSize(2);
        fx.asked.clear();
        fx.seen.clear();
        fx.otherSeen.clear();
        fx.onEdt(window, () -> {
            window.selectRequest("Pets", "R0");
            try {
                SecretWindowFixture.call(window, "duplicateSelected");
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        Request copy = named(window, "R0 (copy)");
        fx.await("the copy's token and its history", () -> ApiSecrets.holdsToken(dir, copy.id)
                && !SecretLedger.tokenHosts(dir, copy.id).isEmpty());
        fx.settle(window);
        assertThat(SecretLedger.tokenHosts(dir, copy.id)).as("where the token has been went with the copy")
                .containsExactly(fx.host());

        fx.send(window); // the copy is selected

        assertThat(fx.asked).as("the review measured one more question here").isEmpty();
        assertThat(fx.seen).containsExactly("/a | null | Bearer token-a-123456");

        // re-aimed at the other host: approved for tokens that have been nowhere, and this one has history
        fx.onEdt(window, () -> copy.url = fx.otherHost() + "/collect");
        fx.answer = false;
        fx.send(window);
        assertThat(fx.asked).hasSize(1);
        assertThat(fx.asked.get(0).token()).isEqualTo(new SecretHosts.Token(List.of(fx.host()), fx.host(), false));
        assertThat(fx.otherSeen).isEmpty();
    }

    @Test
    @DisplayName("a token that came in an import belongs to where the import sent it, though {{base_url}} moves before the first Send")
    void anImportedTokensHomeIsWhereItWasWrittenFor() throws Exception {
        bearerRequests(fx.host() + "/a");
        ApiClientTopComponent window = fx.loaded(dir);
        Request imported = new Request();
        imported.name = "I1";
        imported.url = "{{base_url}}/imported";
        imported.authType = AuthType.BEARER;
        imported.authToken = "IMPORTED-TOKEN-ONE-1";
        fx.onEdt(window, () -> {
            window.importExport.applyCollectionImport("Imported", List.of(imported),
                    java.util.Map.of("base_url", fx.host()), List.of(), false);
            workspace0(window).active().variables.put("base_url", fx.otherHost());
        });
        fx.answer = false;

        fx.send(window);

        assertThat(fx.asked).hasSize(1);
        assertThat(fx.asked.get(0).host()).isEqualTo(fx.otherHost());
        assertThat(fx.asked.get(0).token().home()).isEqualTo(fx.host());
        assertThat(fx.otherSeen).isEmpty();
    }

    private static org.nmox.studio.apiclient.model.ApiModel.Workspace workspace0(ApiClientTopComponent window) {
        try {
            return SecretWindowFixture.workspace(window);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
