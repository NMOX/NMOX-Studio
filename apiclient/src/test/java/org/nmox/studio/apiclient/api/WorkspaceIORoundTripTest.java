package org.nmox.studio.apiclient.api;

import org.nmox.studio.apiclient.model.ApiModel;
import org.nmox.studio.apiclient.model.SendHistory;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.model.ApiModel.Assertion;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Collection;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Pair;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Workspace persistence: everything toJson writes, fromJson restores
 * with nothing lost - and fields from a newer file degrade to a polite
 * skip instead of a crash.
 */
class WorkspaceIORoundTripTest {

    private static Workspace richWorkspace() {
        Workspace w = new Workspace();

        Collection users = new Collection();
        users.name = "Users API";
        Request create = new Request();
        create.name = "Create user";
        create.method = "POST";
        create.url = "{{base}}/users";
        create.body = "{\"name\":\"ada\"}";
        create.params.add(new Pair("expand", "profile"));
        Pair debug = new Pair("debug", "1");
        debug.enabled = false;
        create.params.add(debug);
        create.headers.add(new Pair("X-Api-Key", "{{key}}"));
        Pair trace = new Pair("X-Trace", "off");
        trace.enabled = false;
        create.headers.add(trace);
        create.authType = AuthType.BASIC;
        create.authToken = "user:pass";
        create.tests.add(new Assertion(Assertion.Kind.STATUS_IS, "201"));
        create.tests.add(new Assertion(Assertion.Kind.TIME_UNDER_MS, "500"));
        create.tests.add(new Assertion(Assertion.Kind.BODY_CONTAINS, "id"));
        create.tests.add(new Assertion(Assertion.Kind.JSON_HAS_PATH, "data.id"));
        create.tests.add(new Assertion(Assertion.Kind.HEADER_PRESENT, "Location"));
        users.requests.add(create);
        w.collections.add(users);

        Collection empty = new Collection();
        empty.name = "Drafts";
        w.collections.add(empty);

        Environment local = new Environment();
        local.name = "Local";
        local.variables.put("base", "http://localhost:3000");
        local.variables.put("key", "dev-key");
        w.environments.add(local);
        Environment prod = new Environment();
        prod.name = "Prod";
        prod.variables.put("base", "https://api.x.dev");
        prod.variables.put("key", "prod-key");
        w.environments.add(prod);
        w.activeEnvironment = "Prod";
        return w;
    }

    @Test
    @DisplayName("A fully-loaded workspace survives toJson/fromJson with nothing lost")
    void fullRoundTrip() {
        Workspace source = richWorkspace();
        String json = WorkspaceIO.toJson(source);
        Workspace back = WorkspaceIO.fromJson(json);

        assertThat(back.collections).extracting(c -> c.name)
                .containsExactly("Users API", "Drafts");
        assertThat(back.collections.get(1).requests).isEmpty();

        Request req = back.collections.get(0).requests.get(0);
        assertThat(req.name).isEqualTo("Create user");
        assertThat(req.method).isEqualTo("POST");
        assertThat(req.url).isEqualTo("{{base}}/users");
        assertThat(req.body).isEqualTo("{\"name\":\"ada\"}");
        assertThat(req.authType).isEqualTo(AuthType.BASIC);
        // authToken is NOT round-tripped through the file (v1.97.0): the
        // secret lives in the OS keychain, keyed by the request id. The
        // id IS round-tripped so that key is stable across loads.
        assertThat(req.id).isEqualTo(source.collections.get(0).requests.get(0).id);
        assertThat(req.authToken).as("no secret survives the file").isEmpty();
        assertThat(json).as("the token literal must never appear in the JSON")
                .doesNotContain("user:pass");

        assertThat(req.params).hasSize(2);
        assertThat(req.params.get(0).name).isEqualTo("expand");
        assertThat(req.params.get(0).enabled).isTrue();
        assertThat(req.params.get(1).name).isEqualTo("debug");
        assertThat(req.params.get(1).enabled).as("disabled param stays disabled").isFalse();

        assertThat(req.headers).hasSize(2);
        assertThat(req.headers.get(0).value).isEqualTo("{{key}}");
        assertThat(req.headers.get(1).enabled).as("disabled header stays disabled").isFalse();

        assertThat(req.tests).extracting(a -> a.kind).containsExactly(
                Assertion.Kind.STATUS_IS, Assertion.Kind.TIME_UNDER_MS,
                Assertion.Kind.BODY_CONTAINS, Assertion.Kind.JSON_HAS_PATH,
                Assertion.Kind.HEADER_PRESENT);
        assertThat(req.tests).extracting(a -> a.target)
                .containsExactly("201", "500", "id", "data.id", "Location");

        assertThat(back.environments).extracting(e -> e.name).containsExactly("Local", "Prod");
        assertThat(back.activeEnvironment)
                .as("3.4: the pick is one person's state — the shared file no longer carries it")
                .isEmpty();
        assertThat(json).doesNotContain("activeEnvironment").doesNotContain("\"history\"");

        WorkspaceIO.applyPersonal(back, WorkspaceIO.personalJson(source));
        assertThat(back.activeEnvironment).isEqualTo("Prod");
        assertThat(back.active()).isNotNull();
        assertThat(back.active().variables)
                .containsEntry("base", "https://api.x.dev")
                .containsEntry("key", "prod-key");
    }

    @Test
    @DisplayName("save writes .nmoxapi.json beside the project and load reads the same workspace back")
    void saveAndLoad(@TempDir Path dir) throws Exception {
        WorkspaceIO.save(dir.toFile(), richWorkspace());

        assertThat(dir.resolve(WorkspaceIO.FILENAME)).exists();
        assertThat(Files.readString(dir.resolve(WorkspaceIO.FILENAME))).contains("\"version\": 1");

        Workspace back = WorkspaceIO.load(dir.toFile());
        assertThat(back).isNotNull();
        assertThat(back.environments).extracting(e -> e.name).containsExactly("Local", "Prod");
        assertThat(back.collections.get(0).requests.get(0).tests).hasSize(5);
    }

    @Test
    @DisplayName("save swaps atomically: repeated saves leave only the workspace file, no temp siblings")
    void saveLeavesNoTempSiblings(@TempDir Path dir) throws Exception {
        // a torn or leftover temp file would be read by the file pulse (and
        // classified as a foreign edit) — the directory must stay clean
        WorkspaceIO.save(dir.toFile(), richWorkspace());
        WorkspaceIO.save(dir.toFile(), richWorkspace());

        try (var files = Files.list(dir)) {
            assertThat(files.map(p -> p.getFileName().toString()))
                    .containsExactly(WorkspaceIO.FILENAME);
        }
    }

    @Test
    @DisplayName("A corrupt .nmoxapi.json is copied to .bak BEFORE the empty fallback")
    void corruptFileIsBackedUpBeforeEmptyFallback(@TempDir Path dir) throws Exception {
        String corrupt = "{ \"collections\": [ definitely-not-json";
        Files.writeString(dir.resolve(WorkspaceIO.FILENAME), corrupt);

        WorkspaceIO.LoadOutcome outcome = WorkspaceIO.loadGuarded(dir.toFile());

        assertThat(outcome.workspace()).as("the fallback is empty (caller starts fresh)").isNull();
        assertThat(outcome.backup()).isNotNull();
        assertThat(outcome.backup().getName()).isEqualTo(WorkspaceIO.FILENAME + ".bak");
        assertThat(Files.readString(outcome.backup().toPath()))
                .as("the backup carries the original bytes").isEqualTo(corrupt);
    }

    @Test
    @DisplayName("A missing file makes no backup and no workspace; a clean file makes no backup")
    void guardedLoadHandlesMissingAndCleanFiles(@TempDir Path dir) throws Exception {
        WorkspaceIO.LoadOutcome missing = WorkspaceIO.loadGuarded(dir.toFile());
        assertThat(missing.workspace()).isNull();
        assertThat(missing.backup()).isNull();
        assertThat(dir.resolve(WorkspaceIO.FILENAME + ".bak")).doesNotExist();

        WorkspaceIO.save(dir.toFile(), richWorkspace());
        WorkspaceIO.LoadOutcome clean = WorkspaceIO.loadGuarded(dir.toFile());
        assertThat(clean.workspace()).isNotNull();
        assertThat(clean.workspace().environments).hasSize(2);
        assertThat(clean.readOnly()).isFalse();
        assertThat(clean.backup()).isNull();
        assertThat(dir.resolve(WorkspaceIO.FILENAME + ".bak")).doesNotExist();
    }

    @Test
    @DisplayName("Unknown fields, assertion kinds and auth types from a newer file are skipped, not fatal")
    void newerFileDegradesPolitely() {
        String futureJson = """
            {
              "version": 9,
              "futureFlag": true,
              "activeEnvironment": "Local",
              "collections": [{
                "name": "c",
                "pinned": true,
                "requests": [{
                  "name": "r",
                  "method": "POST",
                  "url": "https://x.dev",
                  "authType": "OAUTH2",
                  "retryPolicy": {"count": 3},
                  "tests": [
                    {"kind": "REGEX_MATCHES", "target": ".*"},
                    {"kind": "STATUS_IS", "target": "200"}
                  ]
                }]
              }],
              "environments": [{"name": "Local", "variables": {"a": "1"}}]
            }
            """;

        Workspace back = WorkspaceIO.fromJson(futureJson);

        Request req = back.collections.get(0).requests.get(0);
        assertThat(req.authType).as("unknown auth type falls back to NONE")
                .isEqualTo(AuthType.NONE);
        assertThat(req.tests).as("only the known assertion kind survives").hasSize(1);
        assertThat(req.tests.get(0).kind).isEqualTo(Assertion.Kind.STATUS_IS);
        assertThat(back.active().variables).containsEntry("a", "1");
    }

    @Test
    @DisplayName("An empty JSON object loads as an empty workspace with no active environment")
    void emptyObjectLoadsEmpty() {
        Workspace back = WorkspaceIO.fromJson("{}");

        assertThat(back.collections).isEmpty();
        assertThat(back.environments).isEmpty();
        assertThat(back.activeEnvironment).isEmpty();
        assertThat(back.active()).isNull();
    }

    @Test
    @DisplayName("The active environment is found by name; a dangling name resolves to null")
    void danglingActiveEnvironmentIsNull() {
        Workspace w = richWorkspace();
        w.activeEnvironment = "Ghost";

        Workspace back = WorkspaceIO.fromJson(WorkspaceIO.toJson(w));
        WorkspaceIO.applyPersonal(back, WorkspaceIO.personalJson(w));

        assertThat(back.activeEnvironment).isEqualTo("Ghost");
        assertThat(back.active()).isNull();
    }
    @org.junit.jupiter.api.Test
    @org.junit.jupiter.api.DisplayName("duplicate request ids heal at parse — first keeps the keychain slot (v2.9.0 law)")
    void duplicateIdsHealAtParse() {
        String json = """
            {"collections":[{"name":"c","requests":[
              {"id":"dup-1","name":"first","method":"GET","url":"http://a"},
              {"id":"dup-1","name":"second","method":"GET","url":"http://b"}
            ]}]}""";
        var w = WorkspaceIO.fromJson(json);
        var reqs = w.collections.get(0).requests;
        org.assertj.core.api.Assertions.assertThat(reqs.get(0).id)
                .as("the FIRST occurrence keeps the id and therefore the stored token")
                .isEqualTo("dup-1");
        org.assertj.core.api.Assertions.assertThat(reqs.get(1).id)
                .as("the duplicate is re-minted — deleting either can no longer wipe the sibling's secret")
                .isNotEqualTo("dup-1").isNotBlank();
    }

    @Test
    @DisplayName("a send for a project no window shows goes on top of what the disk has; what the window held counts only without it")
    void withSend() {
        ApiModel.Workspace held = new ApiModel.Workspace();
        held.activeEnvironment = "Old";
        SendHistory.record(held.history, entry("held"));
        ApiModel.Workspace disk = new ApiModel.Workspace();
        disk.activeEnvironment = "New";
        SendHistory.record(disk.history, entry("disk"));
        ApiModel.Workspace w = new ApiModel.Workspace();
        WorkspaceIO.applyPersonal(w, WorkspaceIO.withSend(WorkspaceIO.personalJson(disk), WorkspaceIO.personalJson(held), entry("late")));
        assertThat(w.history).extracting(e -> e.name).containsExactly("late", "disk");
        assertThat(w.activeEnvironment).isEqualTo("New");
        WorkspaceIO.applyPersonal(w, WorkspaceIO.withSend(null, WorkspaceIO.personalJson(held), entry("late")));
        assertThat(w.history).extracting(e -> e.name).containsExactly("late", "held");
    }

    private static SendHistory.Entry entry(String name) {
        ApiModel.Request r = new ApiModel.Request();
        r.name = name;
        r.url = "/" + name;
        return SendHistory.of(5, r, 200, 1);
    }
}
