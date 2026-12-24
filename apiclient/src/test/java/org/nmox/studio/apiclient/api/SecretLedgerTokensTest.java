package org.nmox.studio.apiclient.api;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.api.SecretLedger.Place;
import org.nmox.studio.core.util.PersonalState;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What the ledger keeps for the questions' three newer rules: the PLACES a
 * secret was sent in at each origin, the origins a WORKSPACE approved for
 * its saved tokens (two lists: tokens saved here, and tokens an older
 * release kept under a bare request id), and the request ids that say this
 * folder still holds the project this machine knew here.
 */
class SecretLedgerTokensTest {

    private static final String X = "https://x.example.com:443";
    private static final String Y = "https://y.example.com:443";

    @TempDir
    Path personal;
    @TempDir
    File dir;
    @TempDir
    File otherDir;

    @BeforeEach
    void isolate() {
        PersonalState.setBaseForTest(personal);
    }

    @AfterEach
    void restore() {
        PersonalState.setBaseForTest(null);
    }

    // ---- places ----

    @Test
    @DisplayName("a yes is for the places named: they add up per origin, and one origin's places are not another's")
    void placesAddUpPerOrigin() {
        SecretLedger.define(dir, "e", "k");
        assertThat(SecretLedger.places(dir, "e", "k")).isEmpty();

        SecretLedger.allow(dir, "e", "k", X, EnumSet.of(Place.CREDENTIAL));
        SecretLedger.allow(dir, "e", "k", Y, EnumSet.of(Place.BODY));
        SecretLedger.allow(dir, "e", "k", X, EnumSet.of(Place.URL));

        Map<String, Set<Place>> been = SecretLedger.places(dir, "e", "k");
        assertThat(been).containsOnlyKeys(X, Y);
        assertThat(been.get(X)).containsExactlyInAnyOrder(Place.CREDENTIAL, Place.URL);
        assertThat(been.get(Y)).containsExactly(Place.BODY);
        assertThat(SecretLedger.hosts(dir, "e", "k")).as("the newest yes is last").containsExactly(Y, X);
        assertThat(SecretLedger.places(dir, "e", "other")).isEmpty();
        assertThat(SecretLedger.places(dir, "nobody", "k")).isEmpty();
    }

    @Test
    @DisplayName("an origin recorded without places (an earlier shape of the file) covers nothing: the secret is asked about there again, in every place")
    void anOriginWithNoPlaceCoversNothing() throws Exception {
        PersonalState.write(dir, SecretLedger.STUDIO, new org.json.JSONObject().put("version", 2)
                .put("environments", new org.json.JSONObject().put("e", new org.json.JSONObject().put("k",
                        new org.json.JSONObject().put("hosts", new org.json.JSONArray().put(X)).put("used", 1))))
                .toString());

        Map<String, Set<Place>> been = SecretLedger.places(dir, "e", "k");

        assertThat(been).containsOnlyKeys(X);
        assertThat(been.get(X)).isEmpty();
    }

    @Test
    @DisplayName("places go with a rename and come back with a refused edit; a place code nobody knows is no place")
    void placesGoWithARename() throws Exception {
        SecretLedger.define(dir, "e", "old");
        SecretLedger.allow(dir, "e", "old", X, EnumSet.of(Place.BODY, Place.URL));

        SecretLedger.copy(dir, "e", "old", "new");
        assertThat(SecretLedger.places(dir, "e", "new").get(X)).containsExactlyInAnyOrder(Place.BODY, Place.URL);

        SecretLedger.restoreHosts(dir, "e", Map.of("new", Map.of(Y, EnumSet.of(Place.CREDENTIAL))));
        assertThat(SecretLedger.places(dir, "e", "new")).containsOnlyKeys(Y);
        assertThat(SecretLedger.places(dir, "e", "new").get(Y)).containsExactly(Place.CREDENTIAL);

        assertThat(Place.of("no-such-place")).isNull();
        for (Place place : Place.values()) {
            assertThat(Place.of(place.code())).as(place.name()).isEqualTo(place);
        }
    }

    // ---- the workspace's saved tokens ----

    @Test
    @DisplayName("a workspace's approvals are two lists: a yes about tokens saved here does not cover an older release's, and a yes about an older one covers both")
    void twoListsOfWorkspaceApprovals() {
        assertThat(SecretLedger.tokens(dir, "r").workspace()).isEmpty();
        assertThat(SecretLedger.tokens(dir, "r").workspaceOlder()).isEmpty();

        SecretLedger.allowWorkspaceTokens(dir, X, false);
        assertThat(SecretLedger.tokens(dir, "r").workspace()).containsExactly(X);
        assertThat(SecretLedger.tokens(dir, "r").workspaceOlder()).as("not for a token that may be another project's")
                .isEmpty();

        SecretLedger.allowWorkspaceTokens(dir, Y, true);
        assertThat(SecretLedger.tokens(dir, "r").workspace()).containsExactly(X, Y);
        assertThat(SecretLedger.tokens(dir, "r").workspaceOlder()).containsExactly(Y);
        assertThat(SecretLedger.workspaceTokens(dir)).containsExactly(X, Y);

        SecretLedger.allowWorkspaceTokens(dir, null, true);
        assertThat(SecretLedger.workspaceTokens(dir)).as("no origin, nothing remembered").containsExactly(X, Y);
        assertThat(SecretLedger.tokens(otherDir, "r").workspace()).as("another folder is another workspace").isEmpty();
        assertThat(SecretLedger.tokens(dir, "r").been()).as("approving the workspace is not this token's history")
                .isEmpty();
    }

    @Test
    @DisplayName("the workspace's list is bounded: the newest 256 origins are kept")
    void theWorkspaceListIsBounded() {
        for (int i = 0; i < SecretLedger.MAX_WORKSPACE_HOSTS + 3; i++) {
            SecretLedger.allowWorkspaceTokens(dir, "https://h" + i + ".example.com:443", i % 2 == 0);
        }
        Set<String> kept = SecretLedger.workspaceTokens(dir);
        assertThat(SecretLedger.MAX_WORKSPACE_HOSTS).isEqualTo(256);
        assertThat(kept).hasSize(256).doesNotContain("https://h0.example.com:443", "https://h2.example.com:443")
                .contains("https://h3.example.com:443", "https://h258.example.com:443");
        assertThat(SecretLedger.tokens(dir, "r").workspaceOlder()).hasSizeLessThanOrEqualTo(256);
    }

    @Test
    @DisplayName("a duplicate takes its original's history under its own id; a request with none gives none")
    void aCopyTakesTheHistory() {
        SecretLedger.allowToken(dir, "a", X);
        SecretLedger.allowToken(dir, "a", Y);

        SecretLedger.copyToken(dir, "a", "a-copy");
        SecretLedger.copyToken(dir, "never-sent", "b-copy");
        SecretLedger.copyToken(dir, null, "c-copy");
        SecretLedger.copyToken(dir, "a", null);

        assertThat(SecretLedger.tokenHosts(dir, "a-copy")).containsExactly(X, Y);
        assertThat(SecretLedger.tokenHosts(dir, "a")).containsExactly(X, Y);
        assertThat(SecretLedger.tokenHosts(dir, "b-copy")).isEmpty();
        assertThat(SecretLedger.tokenHosts(dir, "c-copy")).isEmpty();
    }

    @Test
    @DisplayName("settled: a request whose older token was adopted, or that has its own token here, is not looked at again; a yes for it afterwards keeps it settled")
    void settledStaysSettled() throws Exception {
        assertThat(SecretLedger.tokens(dir, "a").olderSettled()).isFalse();
        assertThat(SecretLedger.unsettled(dir, List.of("a", "b"))).containsExactly("a", "b");
        assertThat(SecretLedger.unsettled(dir, List.of())).isEmpty();

        SecretLedger.settleOlder(dir, List.of("a"));

        assertThat(SecretLedger.tokens(dir, "a").olderSettled()).isTrue();
        assertThat(SecretLedger.tokens(dir, "b").olderSettled()).isFalse();
        assertThat(SecretLedger.unsettled(dir, List.of("a", "b"))).containsExactly("b");
        assertThat(SecretLedger.tokenHosts(dir, "a")).as("settling is not a history").isEmpty();

        SecretLedger.allowToken(dir, "a", X);
        assertThat(SecretLedger.tokens(dir, "a").olderSettled()).as("a later yes does not unsettle it").isTrue();
        assertThat(SecretLedger.tokens(dir, "a").been()).containsExactly(X);

        // one write, and none when nothing changes
        String once = PersonalState.read(dir, SecretLedger.STUDIO);
        SecretLedger.settleOlder(dir, List.of("a"));
        SecretLedger.settleOlder(dir, List.of());
        java.util.ArrayList<String> withNull = new java.util.ArrayList<>();
        withNull.add(null);
        SecretLedger.settleOlder(dir, withNull);
        assertThat(PersonalState.read(dir, SecretLedger.STUDIO)).isEqualTo(once);
        assertThat(SecretLedger.unsettled(dir, withNull)).isEmpty();
    }

    // ---- which file this is ----

    @Test
    @DisplayName("taken over: ids are known here and NONE of the file's is among them; a new request among the known, an empty file and a first load are not that")
    void takenOverIsNoneOfTheKnownIds() {
        assertThat(SecretLedger.takenOver(dir, List.of("a", "b"))).as("nothing known yet").isFalse();
        assertThat(SecretLedger.sameProject(dir, List.of("a", "b"))).as("the first file seen here").isTrue();

        assertThat(SecretLedger.takenOver(dir, List.of("a", "b", "c"))).as("a new request among the known").isFalse();
        assertThat(SecretLedger.takenOver(dir, List.of("b"))).as("one was deleted").isFalse();
        assertThat(SecretLedger.takenOver(dir, List.of())).as("an empty file names no project").isFalse();
        assertThat(SecretLedger.takenOver(dir, List.of("x", "y"))).as("none of them").isTrue();
        assertThat(SecretLedger.takenOver(otherDir, List.of("x", "y"))).as("another folder knows nothing").isFalse();
    }

    @Test
    @DisplayName("a file that looks taken over does not teach the folder its ids by being loaded or saved; a yes does")
    void onlyAYesMakesATakenOverFileKnown() throws Exception {
        SecretLedger.sameProject(dir, List.of("a", "b"));
        String before = PersonalState.read(dir, SecretLedger.STUDIO);

        assertThat(SecretLedger.sameProject(dir, List.of("x", "y"))).isFalse();
        assertThat(PersonalState.read(dir, SecretLedger.STUDIO)).as("nothing written").isEqualTo(before);
        assertThat(SecretLedger.takenOver(dir, List.of("x", "y"))).as("still").isTrue();

        SecretLedger.knownIds(dir, List.of("x", "y"));
        assertThat(SecretLedger.takenOver(dir, List.of("x", "y"))).isFalse();
        assertThat(SecretLedger.takenOver(dir, List.of("a"))).as("the old project's ids are still known").isFalse();

        String known = PersonalState.read(dir, SecretLedger.STUDIO);
        SecretLedger.sameProject(dir, List.of("a", "x"));
        assertThat(PersonalState.read(dir, SecretLedger.STUDIO)).as("known already: no write").isEqualTo(known);
    }

    @Test
    @DisplayName("X14: the known ids are bounded at 2,000, newest kept")
    void theKnownIdsAreBounded() {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < SecretLedger.MAX_NAMES + 5; i++) {
            ids.add("id" + i);
        }
        SecretLedger.knownIds(dir, ids);

        assertThat(SecretLedger.takenOver(dir, List.of("id0", "id4"))).as("the oldest five fell off").isTrue();
        assertThat(SecretLedger.takenOver(dir, List.of("id5"))).isFalse();
        assertThat(SecretLedger.takenOver(dir, List.of("id" + (SecretLedger.MAX_NAMES + 4)))).isFalse();
    }

    @Test
    @DisplayName("X14: the requests are bounded at 2,000: one more drops the LEAST RECENTLY USED, and a yes or a use makes a request recent")
    void theRequestsAreBounded() throws Exception {
        assertThat(SecretLedger.MAX_NAMES).isEqualTo(2_000);
        // a full table, written in one go (two thousand yeses are two thousand file writes)
        org.json.JSONObject requests = new org.json.JSONObject();
        for (int i = 0; i < SecretLedger.MAX_NAMES; i++) {
            requests.put("r" + i, new org.json.JSONObject().put("hosts", new org.json.JSONArray().put(X))
                    .put("used", i + 1));
        }
        PersonalState.write(dir, SecretLedger.STUDIO, new org.json.JSONObject().put("version", 3)
                .put("tick", SecretLedger.MAX_NAMES).put("requests", requests).toString());
        assertThat(SecretLedger.tokenHosts(dir, "r0")).containsExactly(X);

        SecretLedger.used(dir, "e", List.of(), "r0"); // r0 was the oldest; now r1 is
        SecretLedger.allowToken(dir, "one-more", Y);

        assertThat(SecretLedger.tokenHosts(dir, "one-more")).containsExactly(Y);
        assertThat(SecretLedger.tokenHosts(dir, "r0")).as("used a moment ago: kept").containsExactly(X);
        assertThat(SecretLedger.tokenHosts(dir, "r1")).as("the least recently used went: asked about again").isEmpty();
        assertThat(SecretLedger.tokenHosts(dir, "r2")).containsExactly(X);
        org.json.JSONObject now = new org.json.JSONObject(PersonalState.read(dir, SecretLedger.STUDIO));
        assertThat(now.getJSONObject("requests").length()).isEqualTo(SecretLedger.MAX_NAMES);

        // settling and copying are bounded by the same rule
        SecretLedger.settleOlder(dir, List.of("settled-new"));
        SecretLedger.copyToken(dir, "r0", "r0-copy");
        now = new org.json.JSONObject(PersonalState.read(dir, SecretLedger.STUDIO));
        assertThat(now.getJSONObject("requests").length()).isEqualTo(SecretLedger.MAX_NAMES);
        assertThat(SecretLedger.tokenHosts(dir, "r0-copy")).containsExactly(X);
        assertThat(SecretLedger.tokens(dir, "settled-new").olderSettled())
                .as("two thousand others have been somewhere: the one that has not gives way").isFalse();
    }

    @Test
    @DisplayName("past the bound, entries that have been nowhere go first: two thousand tokens a file brought cannot make this machine forget where a token has been")
    void historyOutlivesEntriesThatHaveBeenNowhere() throws Exception {
        SecretLedger.allowToken(dir, "mine", X); // the oldest entry there is
        SecretLedger.allowWorkspaceTokens(dir, Y, false);
        List<String> planted = new ArrayList<>();
        for (int i = 0; i < SecretLedger.MAX_NAMES + 5; i++) {
            planted.add("planted" + i);
        }

        SecretLedger.settleOlder(dir, planted); // what a save does once the file's tokens were adopted

        org.json.JSONObject now = new org.json.JSONObject(PersonalState.read(dir, SecretLedger.STUDIO));
        assertThat(now.getJSONObject("requests").length()).as("still bounded").isEqualTo(SecretLedger.MAX_NAMES);
        assertThat(SecretLedger.tokens(dir, "mine").been())
                .as("forgotten, it would go unasked to %s, which the workspace approved for others", Y)
                .containsExactly(X);
        assertThat(SecretLedger.tokens(dir, "planted0").olderSettled()).as("the oldest of the others went").isFalse();
    }
}
