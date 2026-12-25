package org.nmox.studio.apiclient.api;

import java.util.ArrayList;
import java.util.List;
import org.nmox.studio.apiclient.model.ApiModel.Collection;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;
import org.openide.util.NbBundle.Messages;

/**
 * A collection's requests, sent one after the other in the order they
 * stand in, and what became of each (3.19.0).
 *
 * <p>It sends nothing itself. The window hands it the end of each send and
 * asks for the next request, so a request in a run goes through exactly
 * the send a person starts: the same questions about secrets, the same
 * refusals, the same rules for redirects. One send at a time.
 *
 * <p>The list of requests and the environment are taken when the run
 * starts. Choosing another environment half way does not send the rest of
 * a run somewhere else.
 */
@Messages({
    "CollectionRun_deleted=It was deleted while the collection ran.",
    "CollectionRun_cancelled=You cancelled it."
})
public final class CollectionRun {

    /** What a row says of its request. */
    public enum Verdict {
        /** Every check held; with no checks, the answer was a success. */
        PASSED,
        /** A check did not hold; with no checks, the answer was an error. */
        FAILED,
        /** The window refused to send it, or the person said not to. */
        NOT_SENT,
        /** It was sent and no answer came back. */
        NO_ANSWER,
        /** A status came back, and then the rest of the answer broke off. */
        BROKE_OFF
    }

    /**
     * @param request the request itself, so that a row can lead back to it
     * @param name    its name when it ended
     * @param status  the HTTP status, or 0 without an answer
     * @param detail  what went wrong, in words, or empty
     */
    public record Row(Request request, String name, Verdict verdict, int status, long millis, String detail) {
    }

    /** One line of a table and its tooltip: a check in a shared file can hold a whole page. */
    private static final int MAX_DETAIL = 500;

    private final Workspace workspace;
    private final Environment environment;
    private final String name;
    private final List<Request> requests;
    private final List<Row> rows = new ArrayList<>();
    private boolean stopped;

    public CollectionRun(Workspace workspace, Collection collection) {
        this.workspace = workspace;
        this.environment = copy(workspace.active());
        this.name = collection.name;
        this.requests = List.copyOf(collection.requests);
    }

    /**
     * The environment as it is now. The model's own is edited while the run
     * goes on, and a changed {@code base_url} would send the second half of
     * a run to another server than the first.
     */
    private static Environment copy(Environment live) {
        if (live == null) {
            return null;
        }
        Environment copy = new Environment();
        copy.id = live.id;
        copy.name = live.name;
        copy.variables.putAll(live.variables);
        copy.secrets.addAll(live.secrets);
        return copy;
    }

    public String name() {
        return name;
    }

    /** The environment every request of this run is filled in from, or null. */
    public Environment environment() {
        return environment;
    }

    public int total() {
        return requests.size();
    }

    public List<Row> rows() {
        return List.copyOf(rows);
    }

    /** How many went out, whatever became of them. */
    public long sent() {
        return rows.stream().filter(r -> r.verdict() != Verdict.NOT_SENT).count();
    }

    public long passed() {
        return rows.stream().filter(r -> r.verdict() == Verdict.PASSED).count();
    }

    /**
     * The next request to send, or null when the run is over. One that was
     * deleted since the run began is passed over: it is no longer anybody's
     * wish to send it.
     */
    public Request next() {
        while (!stopped && rows.size() < requests.size()) {
            Request next = requests.get(rows.size());
            if (workspace.collections.stream().anyMatch(c -> c.requests.contains(next))) {
                return next;
            }
            rows.add(new Row(next, next.name, Verdict.NOT_SENT, 0, 0, Bundle.CollectionRun_deleted()));
        }
        return null;
    }

    /** Sends nothing more; what has been sent keeps its row. */
    public void stop() {
        stopped = true;
    }

    /** True when it was stopped with requests still to send. */
    public boolean cutShort() {
        return stopped && rows.size() < requests.size();
    }

    /** The request {@link #next()} gave was not sent, for this reason. */
    public void refused(Request request, String why) {
        rows.add(new Row(request, request.name, Verdict.NOT_SENT, 0, 0, why));
    }

    /**
     * The request {@link #next()} gave was sent and this came back.
     *
     * @param results     what its own checks said of it
     * @param notFollowed why a redirect was not followed, or null; the answer
     *                    is then the redirect and not what the request is for
     */
    public void answered(Request request, ApiResponse response, List<TestRunner.Result> results,
            String notFollowed) {
        if (response.bodyBroke()) {
            rows.add(new Row(request, request.name, Verdict.BROKE_OFF, response.headStatus(), response.millis(),
                    String.valueOf(response.error())));
            return;
        }
        if (!response.reached()) {
            rows.add(new Row(request, request.name, Verdict.NO_ANSWER, 0, response.millis(),
                    ApiClient.CANCELLED.equals(response.error()) ? Bundle.CollectionRun_cancelled()
                            : String.valueOf(response.error())));
            return;
        }
        List<String> said = new ArrayList<>(results.stream().filter(r -> !r.passed())
                .map(r -> r.description() + " (" + r.detail() + ")").toList());
        // the request's own checks are the judge where it has any: a request
        // that expects a 404 passes on one
        boolean passed = results.isEmpty() ? response.ok() && notFollowed == null : said.isEmpty();
        if (notFollowed != null) {
            said.add(notFollowed);
        }
        rows.add(new Row(request, request.name, passed ? Verdict.PASSED : Verdict.FAILED,
                response.status(), response.millis(), ResponseDisclosure.cap(String.join(", ", said), MAX_DETAIL)));
    }
}
