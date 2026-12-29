package org.nmox.studio.dbstudio.engine;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.nmox.studio.dbstudio.model.ColumnInfo;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.nmox.studio.dbstudio.model.DbEngine;
import org.nmox.studio.dbstudio.model.TableInfo;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link CouchBackend} against a REAL CouchDB, which until this test it had
 * never met (debt ledger 11). Skipped unless
 * {@code -Dnmox.couch.live=host:port} names a server; the Live workflow
 * does so every night ({@code scripts/live.sh couchdb-3}). It signs in as
 * {@code root} with {@link LivePassword}'s password and OWNS the databases
 * whose names begin with {@code nmox_live}.
 */
@EnabledIfSystemProperty(named = "nmox.couch.live", matches = ".+:\\d+")
class CouchLiveTest {

    private static final String SERVER = "nmox.couch.live";
    private static final String DOCS = "nmox_live";
    private static final String EMPTY = "nmox_live_empty";
    /** CouchDB allows these in a name, and every one of them means something in a URL. */
    private static final String AWKWARD = "nmox_live/a+b$(c)";

    private static CouchBackend backend(String database, String password) {
        String[] at = System.getProperty(SERVER).split(":");
        return new CouchBackend(new ConnectionSpec("live", "live", DbEngine.COUCHDB,
                at[0], Integer.parseInt(at[1]), database, "root", ""), password.toCharArray());
    }

    private static CouchBackend backend(String database) {
        return backend(database, LivePassword.of(SERVER));
    }

    /** The test's own hand on the server; nothing of the class under test. */
    private static int admin(String method, String path, String body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://" + System.getProperty(SERVER) + path))
                .header("Authorization", CouchBackend.basicAuth("root", LivePassword.of(SERVER).toCharArray()))
                .header("Content-Type", "application/json")
                .method(method, HttpRequest.BodyPublishers.ofString(body)).build();
        HttpResponse<String> answer = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
        // a wrong password is said at once: CouchDB locks an account after five of them, and then says only that
        if (answer.statusCode() >= 400 && !(method.equals("DELETE") && answer.statusCode() == 404)) {
            throw new AssertionError(method + " " + path + " " + answer.statusCode() + " " + answer.body());
        }
        return answer.statusCode();
    }

    private static String path(String database) {
        return "/" + URLEncoder.encode(database, StandardCharsets.UTF_8);
    }

    @BeforeAll
    static void databases() throws Exception {
        leaveNothingBehind();
        for (String database : List.of(DOCS, EMPTY, AWKWARD)) {
            admin("PUT", path(database), "");
        }
        StringBuilder docs = new StringBuilder("{\"docs\":[");
        for (int i = 0; i < 60; i++) {
            docs.append(i == 0 ? "" : ",").append("{\"_id\":\"d").append(String.format("%02d", i)).append("\",\"n\":").append(i)
                    .append(",\"name\":\"n\\u00e4me ").append(i).append("\",\"even\":").append(i % 2 == 0)
                    .append(",\"tags\":[\"a\",\"b\"],\"at\":{\"x\":1},\"none\":null}");
        }
        admin("POST", path(DOCS) + "/_bulk_docs", docs.append("]}").toString());
        admin("POST", path(AWKWARD) + "/_bulk_docs", "{\"docs\":[{\"_id\":\"only\",\"n\":7}]}");
    }

    /** The server may be somebody's: what this class made is taken away again. */
    @AfterAll
    static void leaveNothingBehind() throws Exception {
        for (String database : List.of(DOCS, EMPTY, AWKWARD)) {
            admin("DELETE", path(database), "");
        }
    }

    @Test
    @DisplayName("live: the server is known for a CouchDB, and its databases are in the tree, the odd name among them")
    void connectsAndLists() {
        try (CouchBackend couch = backend("")) {
            assertThat(couch.test()).isNull();
            assertThat(couch.open()).isNull();
            assertThat(couch.isOpen()).isTrue();
            assertThat(couch.listContainers()).extracting(TableInfo::name).contains(DOCS, EMPTY, AWKWARD)
                    .noneMatch(name -> name.startsWith("_"));
            QueryResult all = couch.runConsole("_all_dbs", 100).get(0);
            assertThat(all.error()).isNull();
            assertThat(all.rows()).contains(List.of(DOCS), List.of(AWKWARD));
        }
    }

    @Test
    @DisplayName("live: a database's columns are the first document's fields, and an empty one has none")
    void columns() {
        try (CouchBackend couch = backend(DOCS)) {
            assertThat(couch.columns(new TableInfo("", "", DOCS, "DATABASE"))).extracting(ColumnInfo::name)
                    .contains("_id", "_rev", "n", "name", "even", "tags", "at", "none");
            assertThat(couch.columns(new TableInfo("", "", EMPTY, "DATABASE"))).isEmpty();
            assertThat(couch.columns(new TableInfo("", "", AWKWARD, "DATABASE"))).extracting(ColumnInfo::name).contains("n");
        }
    }

    @Test
    @DisplayName("live: a selector finds, past the 25 documents CouchDB gives when nobody says how many, and a capped read says so")
    void finds() {
        try (CouchBackend couch = backend(DOCS)) {
            QueryResult all = couch.runConsole("{}", 1000).get(0);
            assertThat(all.error()).isNull();
            assertThat(all.rowCount()).isEqualTo(60);
            assertThat(all.truncated()).isFalse();

            QueryResult capped = couch.runConsole("{\"n\": {\"$gte\": 10}}", 20).get(0);
            assertThat(capped.error()).isNull();
            assertThat(capped.rowCount()).isEqualTo(20);
            assertThat(capped.truncated()).isTrue();

            QueryResult one = couch.runConsole("{\"selector\": {\"_id\": \"d07\"}, \"fields\": [\"n\", \"name\", \"even\"]}", 10).get(0);
            assertThat(one.error()).isNull();
            assertThat(one.columnNames()).containsExactlyInAnyOrder("n", "name", "even");
            assertThat(one.rows().get(0)).containsExactlyInAnyOrder("7", "n\u00e4me 7", "false");
        }
        try (CouchBackend awkward = backend(AWKWARD)) {
            assertThat(awkward.runConsole("{\"n\": 7}", 10).get(0).rowCount()).isEqualTo(1);
        }
    }

    @Test
    @DisplayName("live: what CouchDB refuses is said in its own words, and the next query is answered")
    void refuses() {
        try (CouchBackend couch = backend(DOCS)) {
            QueryResult unknown = couch.runConsole("{\"n\": {\"$nope\": 1}}", 10).get(0);
            QueryResult unsorted = couch.runConsole("{\"selector\": {\"n\": {\"$gt\": 1}}, \"sort\": [{\"n\": \"asc\"}]}", 10).get(0);
            System.out.println("[live] " + unknown.error());
            System.out.println("[live] " + unsorted.error());
            assertThat(unknown.error()).contains("$nope");
            assertThat(unsorted.error()).contains("no_usable_index");
            assertThat(couch.runConsole("{\"n\": 3}", 10).get(0).rowCount()).isEqualTo(1);
        }
        try (CouchBackend nowhere = backend("nmox_live_absent")) {
            assertThat(nowhere.runConsole("{}", 10).get(0).error()).contains("not_found");
        }
    }

    @Test
    @DisplayName("live: a wrong password lists nothing, and the reason is the server's")
    void aWrongPassword() {
        try (CouchBackend couch = backend(DOCS, "not-" + LivePassword.of(SERVER))) {
            String why = couch.open();
            System.out.println("[live] " + why);
            assertThat(why).contains("Name or password is incorrect");
            assertThat(couch.isOpen()).isFalse();
            assertThat(couch.listContainers()).isEmpty();
        }
    }
}
