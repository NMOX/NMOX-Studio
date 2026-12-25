package org.nmox.studio.apiclient.ui;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.swing.JButton;
import javax.swing.JTabbedPane;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.api.CollectionRun;
import org.nmox.studio.apiclient.api.SecretVariables.Op;
import org.nmox.studio.apiclient.api.StoredSecrets;
import org.nmox.studio.apiclient.api.WorkspaceIO;
import org.nmox.studio.apiclient.model.ApiModel.Assertion;
import org.nmox.studio.apiclient.model.ApiModel.Collection;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;

import static org.assertj.core.api.Assertions.assertThat;

/** Run Collection in the real window, against the fixture's in-JVM servers. */
class CollectionRunWindowTest {

    @TempDir
    Path personal;
    @TempDir
    File project;

    private static Request request(String name, String url, String... statuses) {
        Request r = new Request();
        r.name = name;
        r.url = url;
        for (String status : statuses) {
            r.tests.add(new Assertion(Assertion.Kind.STATUS_IS, status));
        }
        return r;
    }

    private static Workspace workspace(int port, Request... requests) {
        Workspace w = new Workspace();
        Collection c = new Collection();
        c.name = "Shop";
        c.requests.addAll(List.of(requests));
        w.collections.add(c);
        Environment env = new Environment();
        env.name = "Local";
        env.variables.put("base", "http://127.0.0.1:" + port);
        w.environments.add(env);
        w.activeEnvironment = "Local";
        return w;
    }

    private ApiClientTopComponent open(SecretWindowFixture f, Workspace w) throws Exception {
        WorkspaceIO.save(project, w);
        ApiClientTopComponent window = f.loaded(project);
        SwingUtilities.invokeAndWait(() -> {
            try {
                SecretWindowFixture.workspace(window).activeEnvironment = "Local";
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
        });
        return window;
    }

    private static List<CollectionRun.Row> rows(ApiClientTopComponent window) throws Exception {
        List<CollectionRun.Row> rows = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> rows.addAll(runPanel(window).shown()));
        return rows;
    }

    private static RunPanel runPanel(ApiClientTopComponent window) {
        try {
            return (RunPanel) SecretWindowFixture.field(window, "runPanel");
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static void start(ApiClientTopComponent window) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            try {
                window.runCollection(SecretWindowFixture.workspace(window).collections.get(0));
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
        });
    }

    private static void run(SecretWindowFixture f, ApiClientTopComponent window) throws Exception {
        start(window);
        f.await("the run ends", () -> SecretWindowFixture.field(window, "run") == null);
        f.settle(window);
    }

    @Test
    @DisplayName("every request is sent once, in order, and each row says what its own checks said")
    void inOrder() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            ApiClientTopComponent window = open(f, workspace(f.port,
                    request("one", "{{base}}/one", "200"),
                    request("two", "{{base}}/two", "404"),
                    request("three", "{{base}}/three"),
                    request("four", "http://127.0.0.1:1/nobody")));
            Request selected = (Request) SecretWindowFixture.field(window, "current");

            run(f, window);

            assertThat(f.seen).extracting(s -> s.split(" ")[0]).containsExactly("/one", "/two", "/three");
            List<CollectionRun.Row> rows = rows(window);
            assertThat(rows).extracting(CollectionRun.Row::name).containsExactly("one", "two", "three", "four");
            assertThat(rows).extracting(CollectionRun.Row::verdict).containsExactly(CollectionRun.Verdict.PASSED,
                    CollectionRun.Verdict.FAILED, CollectionRun.Verdict.PASSED, CollectionRun.Verdict.NO_ANSWER);
            assertThat(rows.get(1).detail()).isEqualTo("Status is 404 (was 200)");
            assertThat(rows.get(3).detail()).isEqualTo("Nothing answers at this address.");
            assertThat(SecretWindowFixture.strip(window)).isEqualTo("Shop: 2 of 4 passed");
            assertThat(((JButton) SecretWindowFixture.field(window, "sendButton")).getText()).isEqualTo("Send");
            assertThat((Request) SecretWindowFixture.field(window, "current")).as("the request on screen stays").isSameAs(selected);
            assertThat(SecretWindowFixture.workspace(window).history).as("each send leaves its line").hasSize(4);
        }
    }

    @Test
    @DisplayName("the environment of the start is the environment of the whole run")
    void anotherEnvironmentHalfWay() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            Workspace w = workspace(f.port, request("one", "{{base}}/one"), request("two", "{{base}}/two"));
            Environment live = new Environment();
            live.name = "Live";
            live.variables.put("base", "http://127.0.0.1:" + f.otherPort);
            w.environments.add(live);
            ApiClientTopComponent window = open(f, w);
            var real = window.sender;
            window.sender = (request, resolved) -> {
                SwingUtilities.invokeLater(() -> {
                    try {
                        SecretWindowFixture.workspace(window).activeEnvironment = "Live";
                    } catch (Exception ex) {
                        throw new IllegalStateException(ex);
                    }
                });
                return real.apply(request, resolved);
            };
            run(f, window);
            assertThat(f.seen).hasSize(2);
            assertThat(f.otherSeen).isEmpty();
        }
    }

    @Test
    @DisplayName("Cancel ends the run and not only the request it is at, and the rows so far stay")
    void cancel() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            ApiClientTopComponent window = open(f, workspace(f.port, request("one", "{{base}}/one"),
                    request("two", "{{base}}/two"), request("three", "{{base}}/three")));
            var real = window.sender;
            CountDownLatch atTwo = new CountDownLatch(1);
            List<String> sent = Collections.synchronizedList(new ArrayList<>());
            window.sender = (request, resolved) -> {
                sent.add(request.name);
                if (request.name.equals("two")) {
                    atTwo.countDown();
                    try {
                        Thread.sleep(30_000);
                    } catch (InterruptedException cancelled) {
                        return new org.nmox.studio.apiclient.api.ApiClient.Outcome(
                                org.nmox.studio.apiclient.api.ApiResponse.failure(5, "cancelled"), 0,
                                org.nmox.studio.apiclient.api.ApiClient.Stop.NONE, null, null);
                    }
                }
                return real.apply(request, resolved);
            };
            start(window);
            assertThat(atTwo.await(20, TimeUnit.SECONDS)).isTrue();
            JButton send = (JButton) SecretWindowFixture.field(window, "sendButton");
            assertThat(send.getText()).isEqualTo("Cancel");
            f.send(window); // the button reads Cancel
            f.await("the run ends", () -> SecretWindowFixture.field(window, "run") == null);
            assertThat(sent).containsExactly("one", "two");
            assertThat(rows(window)).extracting(CollectionRun.Row::name).containsExactly("one", "two");
            assertThat(SecretWindowFixture.strip(window)).isEqualTo("Shop: stopped after 2 of 3, 1 passed");
            assertThat(send.getText()).isEqualTo("Send");
        }
    }

    @Test
    @DisplayName("a secret is asked about in a run as in a send; a no sends nothing and ends the run")
    void aNoEndsTheRun() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            Workspace w = workspace(f.port, request("one", "{{base}}/one?k={{key}}"), request("two", "{{base}}/two?k={{key}}"));
            w.environments.get(0).secrets.add("key");
            StoredSecrets.written(project, w.environments.get(0).id, List.of(Op.save("key", SecretWindowFixture.MARKER)));
            ApiClientTopComponent window = open(f, w);
            f.answer = false;
            run(f, window);
            assertThat(f.asked).hasSize(1);
            assertThat(f.seen).isEmpty();
            assertThat(rows(window)).extracting(CollectionRun.Row::verdict).containsExactly(CollectionRun.Verdict.NOT_SENT);
            assertThat(rows(window).get(0).detail()).startsWith("Not sent");

            f.answer = true;
            run(f, window);
            assertThat(f.seen).as("a yes sends both").hasSize(2);
        }
    }

    @Test
    @DisplayName("another workspace ends the run, and its results do not stay on screen")
    void theWindowMovesOn() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            ApiClientTopComponent window = open(f, workspace(f.port,
                    request("one", "{{base}}/one"), request("two", "{{base}}/two")));
            var real = window.sender;
            CountDownLatch atOne = new CountDownLatch(1);
            CountDownLatch goOn = new CountDownLatch(1);
            window.sender = (request, resolved) -> {
                atOne.countDown();
                boolean waited = false;
                while (!waited) {
                    try {
                        waited = goOn.await(20, TimeUnit.SECONDS);
                    } catch (InterruptedException ignored) {
                        // an answer that arrives all the same is the case here
                    }
                }
                return real.apply(request, resolved);
            };
            start(window);
            assertThat(atOne.await(20, TimeUnit.SECONDS)).isTrue();
            SwingUtilities.invokeAndWait(window::clearResponse); // what binding a workspace does first
            var task = (org.openide.util.RequestProcessor.Task) SecretWindowFixture.field(window, "inFlight");
            goOn.countDown();
            assertThat(task.waitFinished(20_000)).isTrue();
            f.settle(window);
            assertThat(f.seen).as("nothing more was sent").hasSize(1);
            assertThat(rows(window)).isEmpty();
            assertThat(((JTabbedPane) SecretWindowFixture.field(window, "responseTabs")).indexOfComponent(runPanel(window))).isNegative();
            assertThat(SecretWindowFixture.workspace(window).history).as("nor is it this workspace's history").isEmpty();
        }
    }

    @Test
    @DisplayName("while a send is out, Run Collection sends nothing, says so, and leaves the send alone")
    void whileASendIsOut() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            ApiClientTopComponent window = open(f, workspace(f.port,
                    request("one", "{{base}}/one"), request("two", "{{base}}/two")));
            var real = window.sender;
            CountDownLatch out = new CountDownLatch(1);
            CountDownLatch goOn = new CountDownLatch(1);
            List<String> sent = Collections.synchronizedList(new ArrayList<>());
            window.sender = (request, resolved) -> {
                sent.add(request.name);
                out.countDown();
                try {
                    goOn.await(20, TimeUnit.SECONDS);
                } catch (InterruptedException cancelled) {
                    sent.add("cancelled");
                }
                return real.apply(request, resolved);
            };
            Request first = SecretWindowFixture.workspace(window).collections.get(0).requests.get(0);
            SwingUtilities.invokeAndWait(() -> window.showInTree(first));
            SwingUtilities.invokeAndWait(() -> {
                try {
                    SecretWindowFixture.call(window, "send");
                } catch (Exception ex) {
                    throw new IllegalStateException(ex);
                }
            });
            assertThat(out.await(20, TimeUnit.SECONDS)).isTrue();
            start(window);
            assertThat(SecretWindowFixture.field(window, "run")).as("no run was started").isNull();
            goOn.countDown();
            f.settle(window);
            assertThat(sent).containsExactly("one");
        }
    }

    @Test
    @DisplayName("Enter on a row goes to its request, and an empty collection says that it is empty")
    void rowsLeadBack() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            ApiClientTopComponent window = open(f, workspace(f.port,
                    request("same name", "{{base}}/one"), request("same name", "{{base}}/two")));
            run(f, window);
            Request second = SecretWindowFixture.workspace(window).collections.get(0).requests.get(1);
            SwingUtilities.invokeAndWait(() -> {
                var table = runPanel(window).table;
                table.setRowSelectionInterval(1, 1);
                Object key = table.getInputMap(javax.swing.JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                        .get(javax.swing.KeyStroke.getKeyStroke("ENTER"));
                table.getActionMap().get(key).actionPerformed(null);
            });
            assertThat((Request) SecretWindowFixture.field(window, "current")).as("by itself, not by its name").isSameAs(second);

            Collection empty = new Collection();
            empty.name = "Nothing yet";
            SwingUtilities.invokeAndWait(() -> window.runCollection(empty));
            assertThat(SecretWindowFixture.strip(window)).isEqualTo("The collection \"Nothing yet\" has no requests to run.");
            assertThat(SecretWindowFixture.field(window, "run")).isNull();
        }
    }
}
