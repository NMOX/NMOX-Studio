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
        StoredSecrets.define(dir, "e", "k");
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
        StoredSecrets.define(dir, "e", "old");
        SecretLedger.allow(dir, "e", "old", X, EnumSet.of(Place.BODY, Place.URL));

        StoredSecrets.renamed(dir, "e", Map.of("old", "new"));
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

        SecretLedger.approveToken(dir, null, List.of(), X, false);
        assertThat(SecretLedger.tokens(dir, "r").workspace()).containsExactly(X);
        assertThat(SecretLedger.tokens(dir, "r").workspaceOlder()).as("not for a token that may be another project's")
                .isEmpty();

        SecretLedger.approveToken(dir, null, List.of(), Y, true);
        assertThat(SecretLedger.tokens(dir, "r").workspace()).containsExactly(X, Y);
        assertThat(SecretLedger.tokens(dir, "r").workspaceOlder()).containsExactly(Y);
        assertThat(SecretLedger.workspaceTokens(dir)).containsExactly(X, Y);

        SecretLedger.approveToken(dir, null, List.of(), null, true);
        assertThat(SecretLedger.workspaceTokens(dir)).as("no origin, nothing remembered").containsExactly(X, Y);
        assertThat(SecretLedger.tokens(otherDir, "r").workspace()).as("another folder is another workspace").isEmpty();
        assertThat(SecretLedger.tokens(dir, "r").been()).as("approving the workspace is not this token's history")
                .isEmpty();
    }

    @Test
    @DisplayName("the workspace's list is bounded: the newest 256 origins are kept")
    void theWorkspaceListIsBounded() {
        for (int i = 0; i < SecretLedger.MAX_WORKSPACE_HOSTS + 3; i++) {
            SecretLedger.approveToken(dir, null, List.of(), "https://h" + i + ".example.com:443", i % 2 == 0);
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

        SecretLedger.settle(dir, List.of("a"));

        assertThat(SecretLedger.tokens(dir, "a").olderSettled()).isTrue();
        assertThat(SecretLedger.tokens(dir, "b").olderSettled()).isFalse();
        assertThat(SecretLedger.unsettled(dir, List.of("a", "b"))).containsExactly("b");
        assertThat(SecretLedger.tokenHosts(dir, "a")).as("settling is not a history").isEmpty();

        SecretLedger.allowToken(dir, "a", X);
        assertThat(SecretLedger.tokens(dir, "a").olderSettled()).as("a later yes does not unsettle it").isTrue();
        assertThat(SecretLedger.tokens(dir, "a").been()).containsExactly(X);

        // one write, and none when nothing changes
        String once = PersonalState.read(dir, SecretLedger.STUDIO);
        SecretLedger.settle(dir, List.of("a"));
        SecretLedger.settle(dir, List.of());
        java.util.ArrayList<String> withNull = new java.util.ArrayList<>();
        withNull.add(null);
        SecretLedger.settle(dir, withNull);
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
    @DisplayName("X14: the known ids are bounded at 500, newest kept, and one file's first 500 stand for it: a file does not choose how many are kept")
    void theKnownIdsAreBounded() {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < SecretLedger.MAX_FILE_IDS; i++) {
            ids.add("id" + i);
        }
        SecretLedger.knownIds(dir, ids);
        SecretLedger.knownIds(dir, List.of("n0", "n1", "n2", "n3", "n4"));

        assertThat(SecretLedger.takenOver(dir, List.of("id0", "id4"))).as("the oldest five fell off").isTrue();
        assertThat(SecretLedger.takenOver(dir, List.of("id5"))).isFalse();
        assertThat(SecretLedger.takenOver(dir, List.of("n4"))).isFalse();

        // one file with more than that: the first ones, and the same file is the same project, without a write each time
        List<String> many = new ArrayList<>();
        for (int i = 0; i < 5 * SecretLedger.MAX_FILE_IDS; i++) {
            many.add("m" + i);
        }
        SecretLedger.knownIds(dir, many);
        assertThat(SecretLedger.takenOver(dir, many)).isFalse();
        assertThat(SecretLedger.takenOver(dir, List.of("m" + SecretLedger.MAX_FILE_IDS))).isTrue();
        String known = PersonalState.read(dir, SecretLedger.STUDIO);
        assertThat(SecretLedger.sameProject(dir, many)).isTrue();
        assertThat(PersonalState.read(dir, SecretLedger.STUDIO)).as("no write").isEqualTo(known);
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
        SecretLedger.settle(dir, List.of("settled-new"));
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
        SecretLedger.approveToken(dir, null, List.of(), Y, false);
        List<String> planted = new ArrayList<>();
        for (int i = 0; i < SecretLedger.MAX_NAMES + 5; i++) {
            planted.add("planted" + i);
        }

        SecretLedger.settle(dir, planted); // what a save does once the file's tokens were adopted

        org.json.JSONObject now = new org.json.JSONObject(PersonalState.read(dir, SecretLedger.STUDIO));
        assertThat(now.getJSONObject("requests").length()).as("still bounded, and what a file adds by itself has a bound of its own")
                .isEqualTo(SecretLedger.MAX_UNTRAVELLED + 1);
        assertThat(SecretLedger.tokens(dir, "mine").been())
                .as("forgotten, it would go unasked to %s, which the workspace approved for others", Y)
                .containsExactly(X);
        assertThat(SecretLedger.tokens(dir, "planted0").olderSettled()).as("the oldest of the others went").isFalse();
    }

    // ---- the rule: each way a token may go unasked, alone ----

    @Test
    @DisplayName("its own history, alone: where THIS token has been, whatever the workspace approved")
    void itsOwnHistoryAlone() {
        SecretLedger.allowToken(dir, "r", X);
        SecretLedger.Tokens known = SecretLedger.tokens(dir, "r");
        assertThat(known.workspace()).isEmpty();
        assertThat(known.mayGo(X)).isTrue();
        assertThat(known.mayGo(Y)).isFalse();
        assertThat(SecretLedger.tokens(dir, "another").mayGo(X)).isFalse();
    }

    @Test
    @DisplayName("its home, alone: only when the workspace approved that origin, and an approved origin only when it is its home")
    void itsHomeAlone() {
        SecretLedger.tokenStored(dir, "r", X);
        assertThat(SecretLedger.tokens(dir, "r").home()).isEqualTo(X);
        assertThat(SecretLedger.tokens(dir, "r").mayGo(X)).as("nobody approved it").isFalse();

        SecretLedger.approveToken(dir, "other", List.of(), Y, false);
        assertThat(SecretLedger.tokens(dir, "r").mayGo(Y)).as("approved, and not this token's home").isFalse();
        SecretLedger.approveToken(dir, "other", List.of(), X, false);
        assertThat(SecretLedger.tokens(dir, "r").mayGo(X)).as("both").isTrue();
        assertThat(SecretLedger.tokens(dir, "r").been()).isEmpty();
        assertThat(SecretLedger.tokens(dir, "no-home").mayGo(X)).as("a home nobody knows matches nothing").isFalse();
    }

    @Test
    @DisplayName("a pair from its home, alone; one direction only, and from no place the token does not belong to")
    void aPairFromItsHomeAlone() {
        SecretLedger.tokenStored(dir, "at-x", X);
        SecretLedger.tokenStored(dir, "at-y", Y);
        SecretLedger.approveToken(dir, null, List.of(X), Y, false);

        assertThat(SecretLedger.tokens(dir, "at-x").mayGo(Y)).isTrue();
        assertThat(SecretLedger.tokens(dir, "at-y").mayGo(X)).as("Y to X was not what was asked").isFalse();
        assertThat(SecretLedger.tokens(dir, "no-home").mayGo(Y)).isFalse();
        SecretLedger.tokenStored(dir, "at-z", "https://z.example.com:443");
        assertThat(SecretLedger.tokens(dir, "at-z").mayGo(Y))
                .as("typed for a place no pair starts at: X to Y is not Z to Y").isFalse();
    }

    @Test
    @DisplayName("the same value again keeps what it has earned; another value starts with nothing, its home too when its URL did not resolve")
    void sameValueAndAnotherValue() {
        RecordingKeyring.reset();
        MemoryKeyring.restore(true);
        try {
            assertThat(SavedTokens.store(dir, "r", "FAKE-ONE", X)).isEqualTo(SavedTokens.Result.SAVED);
            SecretLedger.allowToken(dir, "r", Y);

            assertThat(SavedTokens.store(dir, "r", "FAKE-ONE", "https://z.example.com:443"))
                    .isEqualTo(SavedTokens.Result.SAVED);
            assertThat(SecretLedger.tokens(dir, "r").home()).isEqualTo(X);
            assertThat(SecretLedger.tokens(dir, "r").been()).containsExactly(Y);

            assertThat(SavedTokens.store(dir, "r", "FAKE-TWO", null)).isEqualTo(SavedTokens.Result.SAVED);
            assertThat(SecretLedger.tokens(dir, "r").home()).as("where the OLD one was typed for").isNull();
            assertThat(SecretLedger.tokens(dir, "r").been()).isEmpty();
        } finally {
            RecordingKeyring.reset();
            MemoryKeyring.force();
        }
    }

    @Test
    @DisplayName("a rename onto a name whose own value the keychain does not give is refused: what cannot be read could not be put back")
    void aRenameOverAValueThatIsNotGivenIsRefused() {
        RecordingKeyring.reset();
        MemoryKeyring.restore(true);
        try {
            StoredSecrets.written(dir, "e", List.of(SecretVariables.Op.save("a", "FAKE-A"),
                    SecretVariables.Op.save("b", "FAKE-B")));
            String b = "nmox.api." + SecretVariables.slot(dir, "e", "b");
            RecordingKeyring.denies = b::equals;

            org.assertj.core.api.Assertions.assertThatThrownBy(() -> SecretVariables.store(dir, "e",
                    List.of(SecretVariables.Op.delete("b"), SecretVariables.Op.move("a", "b"))))
                    .isInstanceOf(SecretVariables.NotGivenException.class).hasMessageNotContaining("FAKE");

            RecordingKeyring.denies = null;
            assertThat(StoredSecrets.slot(dir, "e", "a").equals("FAKE-A")).isTrue();
            assertThat(StoredSecrets.slot(dir, "e", "b").equals("FAKE-B")).isTrue();
        } finally {
            RecordingKeyring.reset();
            MemoryKeyring.force();
        }
    }

    @Test
    @DisplayName("a file of thousands of requests: its first five hundred ids are kept, a load that brings nothing new writes nothing, and another file's join them within the bound")
    void theFilesIdsAreBounded() throws Exception {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < 3_000; i++) {
            ids.add("id-" + i);
        }
        SecretLedger.knownIds(dir, ids);
        String first = PersonalState.read(dir, SecretLedger.STUDIO);
        assertThat(new org.json.JSONObject(first).getJSONObject("file").getJSONArray("ids").toList())
                .hasSize(500).contains("id-0").doesNotContain("id-2999");
        java.nio.file.attribute.FileTime then = java.nio.file.attribute.FileTime.fromMillis(1_000_000_000_000L);
        java.nio.file.Files.setLastModifiedTime(PersonalState.fileFor(dir, SecretLedger.STUDIO), then);

        assertThat(SecretLedger.sameProject(dir, ids)).isTrue();
        assertThat(java.nio.file.Files.getLastModifiedTime(PersonalState.fileFor(dir, SecretLedger.STUDIO)))
                .as("not written again").isEqualTo(then);

        SecretLedger.knownIds(dir, List.of("one-more"));
        assertThat(new org.json.JSONObject(PersonalState.read(dir, SecretLedger.STUDIO)).getJSONObject("file")
                .getJSONArray("ids").toList()).hasSize(500).contains("one-more");
    }

    @Test
    @DisplayName("a pair from its history, alone: a token with no known home that has been at X")
    void aPairFromItsHistoryAlone() {
        SecretLedger.allowToken(dir, "been-x", X);
        SecretLedger.approveToken(dir, null, List.of(X), Y, false);

        assertThat(SecretLedger.tokens(dir, "been-x").home()).isNull();
        assertThat(SecretLedger.tokens(dir, "been-x").mayGo(Y)).isTrue();
        assertThat(SecretLedger.tokens(dir, "been-x").mayGo("https://z.example.com:443")).isFalse();
    }

    @Test
    @DisplayName("an older release's token before it is adopted: its own list, and neither the workspace's nor a pair")
    void anOlderTokenHasItsOwnList() {
        SecretLedger.approveToken(dir, null, List.of(X), Y, false);
        assertThat(SecretLedger.tokens(dir, "r").olderMayGo(Y)).isFalse();
        SecretLedger.approveToken(dir, null, List.of(), Y, true);
        assertThat(SecretLedger.tokens(dir, "r").olderMayGo(Y)).isTrue();
        assertThat(SecretLedger.tokens(dir, "r").olderMayGo(X)).isFalse();
    }

    @Test
    @DisplayName("one yes is one write that says all of it: history, the origin, and a pair from each other place")
    void oneYes() {
        SecretLedger.approveToken(dir, "r", List.of(X, "https://z.example.com:443", Y), Y, false);
        SecretLedger.Tokens known = SecretLedger.tokens(dir, "r");
        assertThat(known.been()).containsExactly(Y);
        assertThat(known.workspace()).containsExactly(Y);
        assertThat(known.workspaceOlder()).isEmpty();
        assertThat(known.pairs()).containsExactlyInAnyOrder(List.of(X, Y), List.of("https://z.example.com:443", Y));
    }

    @Test
    @DisplayName("the pairs are bounded, newest kept: a forgotten one is asked about again")
    void thePairsAreBounded() throws Exception {
        org.json.JSONArray pairs = new org.json.JSONArray();
        for (int i = 0; i < SecretLedger.MAX_PAIRS; i++) {
            pairs.put(new org.json.JSONArray().put("https://h" + i + ".example.com:443").put(Y));
        }
        PersonalState.write(dir, SecretLedger.STUDIO, new org.json.JSONObject().put("tokens",
                new org.json.JSONObject().put("pairs", pairs)).toString());
        SecretLedger.approveToken(dir, null, List.of(X), Y, false);
        Set<List<String>> kept = SecretLedger.tokens(dir, null).pairs();
        assertThat(kept).hasSize(SecretLedger.MAX_PAIRS).contains(List.of(X, Y))
                .doesNotContain(List.of("https://h0.example.com:443", Y));
    }
}
