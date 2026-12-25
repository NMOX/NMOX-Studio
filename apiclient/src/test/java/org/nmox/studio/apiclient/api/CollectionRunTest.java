package org.nmox.studio.apiclient.api;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.apiclient.model.ApiModel.Collection;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;

import static org.assertj.core.api.Assertions.assertThat;

/** What a run says of each request, without a window or a server. */
class CollectionRunTest {

    private final Workspace workspace = new Workspace();
    private final Collection collection = new Collection();

    private Request add(String name) {
        Request r = new Request();
        r.name = name;
        collection.requests.add(r);
        return r;
    }

    private CollectionRun run() {
        collection.name = "Shop";
        workspace.collections.add(collection);
        return new CollectionRun(workspace, collection);
    }

    private static ApiResponse status(int status) {
        return new ApiResponse(status, 12, 2, Map.of(), "{}", null);
    }

    private static TestRunner.Result check(boolean passed) {
        return new TestRunner.Result("Status is 404", passed, "was 200");
    }

    @Test
    @DisplayName("a request's own checks judge it, an expected 404 included; without checks the status does")
    void whoJudges() {
        Request r = add("r");
        for (int i = 0; i < 5; i++) {
            add("more " + i);
        }
        CollectionRun run = run();
        run.answered(r, status(404), List.of(check(true)), null);
        run.answered(r, status(200), List.of(check(true), check(false)), null);
        run.answered(r, status(204), List.of(), null);
        run.answered(r, status(500), List.of(), null);
        assertThat(run.rows()).extracting(CollectionRun.Row::verdict).containsExactly(CollectionRun.Verdict.PASSED,
                CollectionRun.Verdict.FAILED, CollectionRun.Verdict.PASSED, CollectionRun.Verdict.FAILED);
        assertThat(run.rows()).extracting(CollectionRun.Row::detail).containsExactly("", "Status is 404 (was 200)", "", "");
        assertThat(run.passed()).isEqualTo(2);
    }

    @Test
    @DisplayName("a redirect that was not followed is no success, though its status is below 400, and the row says why")
    void aRedirectNotFollowed() {
        Request r = add("r");
        add("s");
        CollectionRun run = run();
        run.answered(r, status(302), List.of(), "302 — not followed.");
        run.answered(r, status(302), List.of(check(true)), "302 — not followed.");
        assertThat(run.rows().get(0).verdict()).isEqualTo(CollectionRun.Verdict.FAILED);
        assertThat(run.rows().get(1).verdict()).as("asked for by a check").isEqualTo(CollectionRun.Verdict.PASSED);
        assertThat(run.rows()).extracting(CollectionRun.Row::detail).containsOnly("302 — not followed.");
    }

    @Test
    @DisplayName("an answer that broke off is not \"no answer\": its status came, and is shown")
    void brokeOff() {
        Request r = add("r");
        CollectionRun run = run();
        run.answered(r, ApiResponse.bodyBroken(7, 200, Map.of(), "the connection closed after 4 of 1,000 bytes"), List.of(), null);
        assertThat(run.rows().get(0).verdict()).isEqualTo(CollectionRun.Verdict.BROKE_OFF);
        assertThat(run.rows().get(0).status()).isEqualTo(200);
        assertThat(run.passed()).isZero();
    }

    @Test
    @DisplayName("a check that holds a whole page is one line of the table")
    void aLongCheck() {
        Request r = add("r");
        CollectionRun run = run();
        run.answered(r, status(200), List.of(new TestRunner.Result("x".repeat(200_000), false, "")), null);
        assertThat(run.rows().get(0).detail()).hasSizeLessThan(600);
    }

    @Test
    @DisplayName("a request deleted while the collection runs is not sent and says so; one that was added is not sent either")
    void theListIsTakenAtTheStart() {
        Request one = add("one");
        Request two = add("two");
        Request three = add("three");
        CollectionRun run = run();
        assertThat(run.next()).isSameAs(one);
        run.answered(one, status(200), List.of(), null);
        collection.requests.remove(two);
        add("four");
        assertThat(run.next()).isSameAs(three);
        assertThat(run.rows().get(1).verdict()).isEqualTo(CollectionRun.Verdict.NOT_SENT);
        assertThat(run.rows().get(1).detail()).isEqualTo("It was deleted while the collection ran.");
        run.answered(three, status(200), List.of(), null);
        assertThat(run.next()).isNull();
        assertThat(run.cutShort()).isFalse();
    }

    @Test
    @DisplayName("a stopped run gives no more requests, and is cut short only if some were left")
    void stopped() {
        Request one = add("one");
        add("two");
        CollectionRun run = run();
        run.answered(one, ApiResponse.failure(5, "cancelled"), List.of(), null);
        run.stop();
        assertThat(run.next()).isNull();
        assertThat(run.cutShort()).isTrue();
        assertThat(run.rows().get(0).verdict()).isEqualTo(CollectionRun.Verdict.NO_ANSWER);
        assertThat(run.rows().get(0).status()).isZero();
        assertThat(run.rows().get(0).detail()).isEqualTo("You cancelled it.");
        assertThat(run.sent()).isEqualTo(1);
        run.refused(one, "no");
        assertThat(run.sent()).as("a refused one did not go out").isEqualTo(1);
        assertThat(run.cutShort()).as("nothing was left").isFalse();
    }
}
