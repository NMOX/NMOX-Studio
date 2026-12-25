package org.nmox.studio.apiclient.api;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.apiclient.api.SecretLedger.Place;
import org.nmox.studio.apiclient.api.SecretVariables.Resolved;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Pair;
import org.nmox.studio.apiclient.model.ApiModel.Part;
import org.nmox.studio.apiclient.model.ApiModel.Request;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Holds {@code SecretVariables.places} to what {@code ApiClient} really
 * puts on the wire.
 *
 * <p>The question a person answers names the places a secret would be put
 * in. That list is worked out from the request's text before anything is
 * read from the keychain, and the request is built somewhere else, later.
 * Two lists kept in step by hand drift: a field the builder sends and the
 * list forgot would be a secret sent somewhere nobody was asked about.
 *
 * <p>So a marker is sent from every field of a request, one field at a
 * time, to a real server that records the request line, every header (name
 * and value) and the body. For each field, where the marker ARRIVED must
 * be exactly where {@code places} said it would go; a header's name, which
 * is no place at all, must be what {@code inHeaderNames} reports; and a
 * field the builder does not send must be reported as nowhere.
 */
class SecretPlacesFollowTheWireTest {

    private static final String MARK = "WIREMARK9034";
    private static final Set<String> SECRETS = Set.of("k");

    /** What one request looked like when it arrived. */
    private record Arrived(String uri, Map<String, String> headers, String body) {
    }

    private static HttpServer server;
    private static final List<Arrived> arrived = new ArrayList<>();

    @BeforeAll
    static void serve() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> {
            Map<String, String> headers = new LinkedHashMap<>();
            ex.getRequestHeaders().forEach((name, values) -> headers.put(name, String.join(",", values)));
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            synchronized (arrived) {
                arrived.add(new Arrived(ex.getRequestURI().toString(), headers, body));
            }
            ex.sendResponseHeaders(204, -1);
            ex.close();
        });
        server.start();
    }

    @AfterAll
    static void stop() {
        server.stop(0);
    }

    private static String base() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    /** What the marker's arrival says about where it was put; a header's NAME is reported apart. */
    private record Seen(Set<Place> places, boolean headerName) {
    }

    private static Seen send(Request r) {
        synchronized (arrived) {
            arrived.clear();
        }
        Resolved resolved = new Resolved(Map.of("k", MARK), List.of(), Map.of("k", MARK));
        ApiResponse response = new ApiClient().send(r, resolved);
        assertThat(response.error()).as("the send reached the server").isNull();
        Arrived got;
        synchronized (arrived) {
            assertThat(arrived).hasSize(1);
            got = arrived.get(0);
        }
        Set<Place> places = EnumSet.noneOf(Place.class);
        boolean name = false;
        String lower = MARK.toLowerCase(Locale.ROOT);
        if (got.uri().contains(MARK)) {
            places.add(Place.URL);
        }
        if (got.body().contains(MARK)) {
            places.add(Place.BODY);
        }
        for (Map.Entry<String, String> h : got.headers().entrySet()) {
            name |= h.getKey().toLowerCase(Locale.ROOT).contains(lower);
            String value = h.getValue();
            if (value.startsWith("Basic ")) {
                value = new String(Base64.getDecoder().decode(value.substring(6)), StandardCharsets.UTF_8);
            }
            if (value.contains(MARK)) {
                places.add(Place.CREDENTIAL);
            }
        }
        return new Seen(places, name);
    }

    private static Request request(String method, Consumer<Request> shape) {
        Request r = new Request();
        r.method = method;
        r.url = base() + "/x";
        shape.accept(r);
        return r;
    }

    private static Pair off(String name, String value) {
        Pair p = new Pair(name, value);
        p.enabled = false;
        return p;
    }

    /** One field, alone: what places() says, what inHeaderNames() says, and what arrived. */
    private static void holds(String field, Request r, Set<Place> expected, boolean inName) {
        Map<String, Set<Place>> said = SecretVariables.places(r, SECRETS);
        List<String> names = SecretVariables.inHeaderNames(r, SECRETS);
        Seen seen = send(r);
        assertThat(seen.places()).as("%s: where the marker ARRIVED", field).isEqualTo(expected);
        assertThat(said.getOrDefault("k", Set.of())).as("%s: where places() said it would go", field)
                .isEqualTo(expected);
        assertThat(seen.headerName()).as("%s: the marker in a header's name on the wire", field).isEqualTo(inName);
        assertThat(names).as("%s: inHeaderNames()", field).isEqualTo(inName ? List.of("k") : List.of());
    }

    @Test
    @DisplayName("the URL box: a secret in the path or the query arrives in the request line, and is reported as the URL")
    void theUrlBox() {
        holds("path", request("GET", r -> r.url = base() + "/x/{{k}}/y"), EnumSet.of(Place.URL), false);
        holds("query", request("GET", r -> r.url = base() + "/x?key={{k}}"), EnumSet.of(Place.URL), false);
        holds("fragment-less query name", request("GET", r -> r.url = base() + "/x?{{k}}=1"), EnumSet.of(Place.URL),
                false);
    }

    @Test
    @DisplayName("a Params row: its value and its name arrive in the query; a switched-off row and a row with no name arrive nowhere")
    void theParamsRows() {
        holds("param value", request("GET", r -> r.params.add(new Pair("key", "{{k}}"))), EnumSet.of(Place.URL),
                false);
        holds("param name", request("GET", r -> r.params.add(new Pair("{{k}}", "1"))), EnumSet.of(Place.URL), false);
        holds("param off", request("GET", r -> r.params.add(off("key", "{{k}}"))), Set.of(), false);
        holds("param with no name", request("GET", r -> r.params.add(new Pair(" ", "{{k}}"))), Set.of(), false);
    }

    @Test
    @DisplayName("a Headers row: its value arrives as a header's value; its NAME is reported apart; switched off or nameless, nothing arrives")
    void theHeadersRows() {
        holds("header value", request("GET", r -> r.headers.add(new Pair("X-Api-Key", "{{k}}"))),
                EnumSet.of(Place.CREDENTIAL), false);
        holds("header name", request("GET", r -> r.headers.add(new Pair("X-{{k}}", "1"))), Set.of(), true);
        holds("header off", request("GET", r -> r.headers.add(off("X-Api-Key", "{{k}}"))), Set.of(), false);
        holds("header name off", request("GET", r -> r.headers.add(off("X-{{k}}", "1"))), Set.of(), false);
        holds("header with no name", request("GET", r -> r.headers.add(new Pair("", "{{k}}"))), Set.of(), false);
    }

    @Test
    @DisplayName("the body: it arrives for POST, PUT and PATCH, and for no other method, and places() says the same of each")
    void theBody() {
        for (String method : new String[] {"POST", "PUT", "PATCH"}) {
            holds(method + " body", request(method, r -> r.body = "{\"text\":\"{{k}}\"}"), EnumSet.of(Place.BODY),
                    false);
            holds(method + " text body", request(method, r -> r.body = "note={{k}}"), EnumSet.of(Place.BODY), false);
        }
        for (String method : new String[] {"GET", "DELETE", "HEAD", "OPTIONS"}) {
            holds(method + " body", request(method, r -> r.body = "{\"text\":\"{{k}}\"}"), Set.of(), false);
            assertThat(ApiClient.sendsBody(method)).as(method).isFalse();
        }
        assertThat(ApiClient.sendsBody(null)).isFalse();
    }

    @Test
    @DisplayName("a form: a text row's value and name arrive in the body, a file row's name too; its path, a switched-off row, and the text body beside it arrive nowhere")
    void theForm() throws Exception {
        java.nio.file.Path file = java.nio.file.Files.createTempFile("form", ".txt");
        holds("form value", form("POST", new Part("n", "{{k}}", false)), EnumSet.of(Place.BODY), false);
        holds("form name", form("PUT", new Part("{{k}}", "v", false)), EnumSet.of(Place.BODY), false);
        Part named = new Part("{{k}}", "x", true);
        named.onDisk = file;
        holds("file name of the row", form("POST", named), EnumSet.of(Place.BODY), false);
        Part path = new Part("n", "{{k}}/a.txt", true);
        path.onDisk = file;
        holds("a file's path is not filled in", form("POST", path), EnumSet.noneOf(Place.class), false);
        Part off = new Part("n", "{{k}}", false);
        off.enabled = false;
        holds("switched off", form("POST", off, new Part("m", "v", false)), EnumSet.noneOf(Place.class), false);
        holds("GET", form("GET", new Part("n", "{{k}}", false)), EnumSet.noneOf(Place.class), false);
        Request beside = form("POST", new Part("n", "v", false));
        beside.body = "{{k}}";
        holds("the text body a form is sent instead of", beside, EnumSet.noneOf(Place.class), false);
        Request text = form("POST", new Part("n", "{{k}}", false));
        text.sendsForm = false;
        text.body = "x";
        holds("the form a text body is sent instead of", text, EnumSet.noneOf(Place.class), false);
        Request whole = request("POST", r -> {
            r.sendsFile = true;
            r.bodyFile = new Part("", "{{k}}/a.txt", true);
            r.bodyFile.onDisk = file;
            r.body = "{{k}}";
            r.form.add(new Part("n", "{{k}}", false));
        });
        holds("one file, and the text and the form it is sent instead of", whole, EnumSet.noneOf(Place.class), false);
        java.nio.file.Files.delete(file);
    }

    private static Request form(String method, Part... parts) {
        return request(method, r -> {
            r.sendsForm = true;
            r.form.addAll(List.of(parts));
        });
    }

    @Test
    @DisplayName("the Auth tab: Bearer and Basic arrive in Authorization; with auth set to None the field's text arrives nowhere")
    void theAuthTab() {
        holds("bearer", request("GET", r -> {
            r.authType = AuthType.BEARER;
            r.authToken = "{{k}}";
        }), EnumSet.of(Place.CREDENTIAL), false);
        holds("basic", request("GET", r -> {
            r.authType = AuthType.BASIC;
            r.authToken = "deploy:{{k}}";
        }), EnumSet.of(Place.CREDENTIAL), false);
        holds("auth off", request("GET", r -> {
            r.authType = AuthType.NONE;
            r.authToken = "{{k}}";
        }), Set.of(), false);
    }

    @Test
    @DisplayName("every place at once: the three are reported together, and each arrived where it was said to")
    void everyPlaceAtOnce() {
        holds("all", request("POST", r -> {
            r.url = base() + "/x?key={{k}}";
            r.headers.add(new Pair("X-Api-Key", "{{k}}"));
            r.body = "{{k}}";
        }), EnumSet.allOf(Place.class), false);
    }

    @Test
    @DisplayName("only a secret is a place: a plain variable of the same shape is reported nowhere, and null inputs are empty")
    void onlySecretsArePlaces() {
        Request r = request("POST", q -> {
            q.url = base() + "/x?key={{page}}";
            q.headers.add(new Pair("X-{{page}}", "{{page}}"));
            q.body = "{{page}}";
        });
        assertThat(SecretVariables.places(r, SECRETS)).isEmpty();
        assertThat(SecretVariables.inHeaderNames(r, SECRETS)).isEmpty();
        assertThat(SecretVariables.places(null, SECRETS)).isEmpty();
        assertThat(SecretVariables.places(r, null)).isEmpty();
        assertThat(SecretVariables.places(r, Set.of())).isEmpty();
        assertThat(SecretVariables.inHeaderNames(null, SECRETS)).isEmpty();
        assertThat(SecretVariables.inHeaderNames(r, null)).isEmpty();
    }
}
