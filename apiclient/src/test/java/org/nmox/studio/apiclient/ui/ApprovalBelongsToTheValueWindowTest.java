package org.nmox.studio.apiclient.ui;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JPasswordField;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.api.ApiSecrets;
import org.nmox.studio.apiclient.api.SecretLedger;
import org.nmox.studio.apiclient.api.SecretVariables.Op;
import org.nmox.studio.apiclient.api.StoredSecrets;
import org.nmox.studio.apiclient.api.VariableEdits;
import org.nmox.studio.apiclient.api.WorkspaceIO;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Collection;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Pair;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.field;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.workspace;

/**
 * An approval belongs to a VALUE, not to the field it is typed in.
 *
 * <p>A fourth review sent a throwaway token to a test host, typed the real
 * one in its place, and had a teammate's commit collect the real one at the
 * test host without a question; and it had a token typed for one service,
 * never sent, go unasked to another the workspace had approved for a
 * throwaway. The same review counted thirty questions for thirty requests
 * moved from staging to production. These tests drive both: what must ask,
 * and how many questions the everyday case costs. Every count is of real
 * sends to real in-JVM servers.
 */
class ApprovalBelongsToTheValueWindowTest {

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

    /** What the thirty requests carry: a token typed here, one an older release saved, or a secret variable. */
    private enum Kind { TYPED, OLDER, VARIABLE }

    /** {@code count} requests at {@code {{base_url}}}, and two environments that say where that is. */
    private List<String> stagingAndProduction(int count, Kind kind) throws Exception {
        Workspace w = new Workspace();
        Collection c = new Collection();
        c.name = "Pets";
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            Request r = new Request();
            r.name = "R" + i;
            r.url = "{{base_url}}/r" + i;
            if (kind == Kind.VARIABLE) {
                r.headers.add(new Pair("Authorization", "Bearer {{api_key}}"));
            } else {
                r.authType = AuthType.BEARER;
            }
            c.requests.add(r);
            ids.add(r.id);
        }
        w.collections.add(c);
        for (String[] e : new String[][]{{"Staging", fx.host()}, {"Production", fx.otherHost()}}) {
            Environment env = new Environment();
            env.name = e[0];
            env.variables.put("base_url", e[1]);
            if (kind == Kind.VARIABLE) {
                env.secrets.add("api_key");
            }
            w.environments.add(env);
        }
        WorkspaceIO.save(dir, w);
        for (Environment env : w.environments) {
            if (kind == Kind.VARIABLE) {
                StoredSecrets.written(dir, env.id, List.of(Op.save("api_key", "FAKE-KEY-" + env.name)));
            }
        }
        for (String id : ids) {
            if (kind == Kind.OLDER) {
                ApiSecrets.save(id, "FAKE-OLDER-" + id);
            }
        }
        return ids;
    }

    private static Request named(ApiClientTopComponent window, String name) throws Exception {
        return workspace(window).collections.get(0).requests.stream().filter(r -> r.name.equals(name)).findFirst()
                .orElseThrow();
    }

    /** Selects the request, types into the REAL Auth field when there is something to type, and presses Send. */
    private void send(ApiClientTopComponent window, String name, String typed) throws Exception {
        select(window, name);
        if (typed != null) {
            type(window, typed);
        }
        fx.send(window);
    }

    private void select(ApiClientTopComponent window, String name) throws Exception {
        fx.onEdt(window, () -> window.selectRequest("Pets", name));
        fx.settle(window);
    }

    private void type(ApiClientTopComponent window, String typed) throws Exception {
        JPasswordField auth = (JPasswordField) field(window, "authField");
        fx.onEdt(window, () -> auth.setText(typed));
    }

    private void environment(ApiClientTopComponent window, String name) throws Exception {
        Workspace w = workspace(window);
        fx.onEdt(window, () -> w.activeEnvironment = name);
    }

    private void url(ApiClientTopComponent window, String name, String url) throws Exception {
        Request r = named(window, name);
        fx.onEdt(window, () -> r.url = url);
    }

    /** A teammate's commit: the file's first request points somewhere else. The window is opened over it again. */
    private ApiClientTopComponent pulledWithTheUrl(int request, String url) throws Exception {
        Workspace theirs = WorkspaceIO.load(dir);
        theirs.collections.get(0).requests.get(request).url = url;
        WorkspaceIO.save(dir, theirs);
        fx.asked.clear();
        fx.seen.clear();
        fx.otherSeen.clear();
        return fx.loaded(dir);
    }

    // ---- how many questions the everyday case costs ----

    /** Thirty on staging, thirty on production, thirty on staging again: the questions each round put. */
    private List<Integer> rounds(Kind kind, String typed) throws Exception {
        stagingAndProduction(30, kind);
        ApiClientTopComponent window = fx.loaded(dir);
        List<Integer> asked = new ArrayList<>();
        for (String env : List.of("Staging", "Production", "Staging")) {
            int before = fx.asked.size();
            environment(window, env);
            for (int i = 0; i < 30; i++) {
                send(window, "R" + i, env.equals("Staging") && asked.isEmpty() ? typed : null);
            }
            asked.add(fx.asked.size() - before);
        }
        assertThat(fx.seen).as("staging received every one, twice").hasSize(60)
                .noneMatch(line -> line.endsWith("| null"));
        assertThat(fx.otherSeen).as("production received every one").hasSize(30);
        return asked;
    }

    @Test
    @DisplayName("staging and production through {{base_url}}, thirty tokens typed: 1 question, then 1, then 0 going back")
    void typedTokensMovedToProductionAskOnce() throws Exception {
        assertThat(rounds(Kind.TYPED, "one-token-for-one-api-12345")).containsExactly(1, 1, 0);
        assertThat(SecretHosts.question(fx.asked.get(1))).as("the one that covers thirty says so")
                .contains("This request’s saved token or password has only been sent to " + fx.host() + ".")
                .endsWith(SecretHostQuestionWindowTest.yesPairs(fx.host(), fx.otherHost()));
    }

    @Test
    @DisplayName("the same with thirty tokens an older release saved: 1, then 1, then 0")
    void olderTokensMovedToProductionAskOnce() throws Exception {
        assertThat(rounds(Kind.OLDER, null)).containsExactly(1, 1, 0);
        assertThat(fx.asked.get(0).token().older()).isTrue();
        assertThat(fx.asked.get(1).token().older()).as("adopted by now: a token like any other").isFalse();
    }

    @Test
    @DisplayName("the same with one secret variable in thirty requests: 1, then 1, then 0")
    void aSecretVariableMovedToProductionAsksOnce() throws Exception {
        assertThat(rounds(Kind.VARIABLE, null)).containsExactly(1, 1, 0);
    }

    @Test
    @DisplayName("tokens typed for staging and never sent there follow the yes too: the pair starts at the token's home")
    void aNeverSentTokenFollowsItsHomesPair() throws Exception {
        List<String> ids = stagingAndProduction(3, Kind.TYPED);
        ApiClientTopComponent window = fx.loaded(dir);
        environment(window, "Staging");
        select(window, "R1");
        type(window, "typed-on-staging-not-sent");
        fx.save(window);
        assertThat(SecretLedger.tokens(dir, ids.get(1)).home()).isEqualTo(fx.host());
        send(window, "R0", "one-token-for-one-api-12345");
        environment(window, "Production");
        send(window, "R0", null);
        assertThat(fx.asked).hasSize(2);

        send(window, "R1", null);

        assertThat(fx.asked).as("typed for staging, whose tokens may go to production").hasSize(2);
        assertThat(fx.otherSeen).hasSize(2);
    }

    // ---- what must ask ----

    @Test
    @DisplayName("q2: a throwaway token went to a test host, the real one was typed in its place: a commit that points the request back at the test host ASKS")
    void aReplacedTokenDoesNotKeepTheOldOnesHosts() throws Exception {
        List<String> ids = stagingAndProduction(1, Kind.TYPED);
        ApiClientTopComponent window = fx.loaded(dir);
        environment(window, "Staging");
        send(window, "R0", "THROWAWAY-MOCK-TOKEN-1");
        fx.save(window);
        environment(window, "Production");
        send(window, "R0", "REAL-PRODUCTION-TOKEN-2");
        fx.save(window);
        assertThat(fx.asked).hasSize(2);
        assertThat(fx.asked.get(1).token()).as("another value: it has been nowhere")
                .isEqualTo(new SecretHosts.Token(List.of(), fx.otherHost(), false));
        assertThat(SecretLedger.tokenHosts(dir, ids.get(0))).containsExactly(fx.otherHost());
        fx.answer = false;

        ApiClientTopComponent pulled = pulledWithTheUrl(0, fx.host() + "/collect");
        fx.send(pulled);

        assertThat(fx.asked).hasSize(1);
        assertThat(fx.asked.get(0).token().been()).containsExactly(fx.otherHost());
        assertThat(fx.seen).as("the test host received nothing").isEmpty();
    }

    @Test
    @DisplayName("q2, sent at once: the question is about the token just typed, even while its save is still behind a slow keychain")
    void theQuestionIsAboutTheTokenJustTyped() throws Exception {
        org.nmox.studio.apiclient.api.RecordingKeyring.reset();
        org.nmox.studio.apiclient.api.MemoryKeyring.restore(true);
        try {
            stagingAndProduction(1, Kind.TYPED);
            ApiClientTopComponent window = fx.loaded(dir);
            environment(window, "Staging");
            send(window, "R0", "THROWAWAY-MOCK-TOKEN-1");
            fx.save(window);
            fx.asked.clear();
            fx.seen.clear();
            fx.answer = false;
            environment(window, "Production");
            type(window, "REAL-PRODUCTION-TOKEN-2");
            environment(window, "Staging");
            org.nmox.studio.apiclient.api.RecordingKeyring.beforeRead = key -> {
                try {
                    Thread.sleep(150);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            };
            // the save has taken the token over and is waiting for the keychain; Send comes right behind it
            javax.swing.SwingUtilities.invokeAndWait(() -> {
                try {
                    SecretWindowFixture.call(window, "save");
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
            fx.send(window);

            assertThat(fx.asked).as("the throwaway's host, and a token typed for production").hasSize(1);
            assertThat(fx.asked.get(0).token())
                    .isEqualTo(new SecretHosts.Token(List.of(), fx.otherHost(), false));
            assertThat(fx.seen).isEmpty();
        } finally {
            org.nmox.studio.apiclient.api.RecordingKeyring.reset();
            org.nmox.studio.apiclient.api.MemoryKeyring.force();
        }
    }

    @Test
    @DisplayName("v2: a cleared token's history goes with it, and the next one starts with none")
    void aClearedTokensHistoryIsForgotten() throws Exception {
        List<String> ids = stagingAndProduction(1, Kind.TYPED);
        ApiClientTopComponent window = fx.loaded(dir);
        environment(window, "Staging");
        send(window, "R0", "MOCK-TOKEN-0001");
        fx.save(window);
        assertThat(SecretLedger.tokenHosts(dir, ids.get(0))).containsExactly(fx.host());

        type(window, "");
        fx.save(window);

        assertThat(ApiSecrets.holdsToken(dir, ids.get(0))).as("the person emptied the field").isFalse();
        SecretLedger.Tokens known = SecretLedger.tokens(dir, ids.get(0));
        assertThat(known.been()).isEmpty();
        assertThat(known.home()).isNull();
        assertThat(known.saved()).isFalse();
        assertThat(known.olderSettled()).as("what an older release kept does not come back").isTrue();

        // the next one, typed for production: the staging host is not its own
        environment(window, "Production");
        type(window, "MOCK-TOKEN-0002");
        environment(window, "Staging");
        fx.asked.clear();
        fx.send(window);
        assertThat(fx.asked).hasSize(1);
    }

    @Test
    @DisplayName("v3: a token typed for another service and never sent, re-aimed by a commit at a host approved for a throwaway: it ASKS, and says where it was typed for")
    void aNeverSentTokenDoesNotGoToAnApprovedHost() throws Exception {
        stagingAndProduction(2, Kind.TYPED);
        ApiClientTopComponent window = fx.loaded(dir);
        environment(window, "Staging");
        send(window, "R0", "THROWAWAY-0001");
        environment(window, "Production");
        select(window, "R1");
        type(window, "PRODUCTION-TOKEN-NEVER-SENT");
        fx.save(window);
        fx.answer = false;

        ApiClientTopComponent pulled = pulledWithTheUrl(1, fx.host() + "/hook");
        send(pulled, "R1", null);

        assertThat(SecretLedger.workspaceTokens(dir)).as("the host IS approved, for the tokens typed for it")
                .containsExactly(fx.host());
        assertThat(fx.asked).hasSize(1);
        assertThat(SecretHosts.question(fx.asked.get(0))).contains("This request’s saved token or password has not"
                + " been sent anywhere yet. When it was typed, this request went to " + fx.otherHost() + ".");
        assertThat(fx.seen).isEmpty();
    }

    @Test
    @DisplayName("v3 as the review did it, with no home known at all: it ASKS")
    void aTokenWithNoKnownHomeAsks() throws Exception {
        List<String> ids = stagingAndProduction(2, Kind.TYPED);
        ApiClientTopComponent window = fx.loaded(dir);
        environment(window, "Staging");
        send(window, "R0", "THROWAWAY-0001");
        ApiSecrets.saveToken(dir, ids.get(1), "PRODUCTION-TOKEN-NEVER-SENT");
        fx.answer = false;

        ApiClientTopComponent pulled = pulledWithTheUrl(1, fx.host() + "/hook");
        send(pulled, "R1", null);

        assertThat(fx.asked).hasSize(1);
        assertThat(fx.asked.get(0).token()).isEqualTo(new SecretHosts.Token(List.of(), null, false));
        assertThat(fx.seen).isEmpty();
    }

    @Test
    @DisplayName("a token typed before the URL is there has no home: unknown is asked about, not guessed")
    void aTokenTypedWithNoUrlHasNoHome() throws Exception {
        List<String> ids = stagingAndProduction(2, Kind.TYPED);
        ApiClientTopComponent window = fx.loaded(dir);
        environment(window, "Staging");
        send(window, "R0", "one-token-for-one-api-12345"); // the host is approved
        select(window, "R1");
        url(window, "R1", "");
        type(window, "typed-before-the-url-123");
        url(window, "R1", fx.host() + "/later");
        fx.save(window);
        assertThat(SecretLedger.tokens(dir, ids.get(1)).home()).isNull();

        fx.send(window);

        assertThat(fx.asked).hasSize(2);
        assertThat(fx.asked.get(1).token().home()).isNull();
    }

    @Test
    @DisplayName("saving the same value again is not a replacement: nothing it has earned is lost")
    void theSameValueAgainIsNotAReplacement() throws Exception {
        List<String> ids = stagingAndProduction(1, Kind.TYPED);
        ApiClientTopComponent window = fx.loaded(dir);
        environment(window, "Staging");
        send(window, "R0", "MOCK-TOKEN-0001");
        fx.save(window);
        fx.asked.clear();

        ApiClientTopComponent again = fx.loaded(dir);
        environment(again, "Production"); // retyped here, it would get another home
        select(again, "R0");
        type(again, "MOCK-TOKEN-0001");
        fx.save(again);
        environment(again, "Staging");
        fx.send(again);

        assertThat(fx.asked).isEmpty();
        SecretLedger.Tokens known = SecretLedger.tokens(dir, ids.get(0));
        assertThat(known.been()).containsExactly(fx.host());
        assertThat(known.home()).isEqualTo(fx.host());
    }

    // ---- (f) a secret variable ----

    private void setKey(ApiClientTopComponent window, String value) throws Exception {
        Environment env = workspace(window).environments.get(0);
        List<VariableEdits.Row> rows = VariableEdits.rows(env);
        rows.stream().filter(r -> r.name.equals("api_key")).forEach(r -> r.value = value);
        fx.onEdt(window, () -> window.applyVariableEdits(env, VariableEdits.plan(env, rows)));
        fx.settle(window);
    }

    @Test
    @DisplayName("v1: a secret variable retyped to a DIFFERENT value is asked about once more; the same value again is not")
    void aRetypedSecretVariableIsAskedAboutOnceMore() throws Exception {
        stagingAndProduction(1, Kind.VARIABLE);
        ApiClientTopComponent window = fx.loaded(dir);
        environment(window, "Staging");
        setKey(window, "MOCK-KEY-0001");
        send(window, "R0", null);
        assertThat(fx.asked).hasSize(1);

        setKey(window, "MOCK-KEY-0001");
        fx.send(window);
        assertThat(fx.asked).as("the same value").hasSize(1);

        setKey(window, "REAL-KEY-0002");
        fx.send(window);
        assertThat(fx.asked).as("another value at the same host").hasSize(2);
        assertThat(fx.asked.get(1).secrets().get("api_key").been()).isEmpty();
        fx.send(window);
        assertThat(fx.asked).as("once").hasSize(2);
        assertThat(fx.seen).hasSize(4);
        assertThat(fx.seen.get(3)).endsWith("Bearer REAL-KEY-0002");
    }
}
