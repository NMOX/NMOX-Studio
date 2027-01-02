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
            assertThat(rows.get(3).detail()).isEqualTo("Nothing answers at this address. If the server is your own, start it first.");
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
            window.sender = (request, resolved, jar) -> {
                SwingUtilities.invokeLater(() -> {
                    try {
                        SecretWindowFixture.workspace(window).activeEnvironment = "Live";
                    } catch (Exception ex) {
                        throw new IllegalStateException(ex);
                    }
                });
                return real.apply(request, resolved, jar);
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
            window.sender = (request, resolved, jar) -> {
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
                return real.apply(request, resolved, jar);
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
            window.sender = (request, resolved, jar) -> {
                atOne.countDown();
                boolean waited = false;
                while (!waited) {
                    try {
                        waited = goOn.await(20, TimeUnit.SECONDS);
                    } catch (InterruptedException ignored) {
                        // an answer that arrives all the same is the case here
                    }
                }
                return real.apply(request, resolved, jar);
            };
            start(window);
            assertThat(atOne.await(20, TimeUnit.SECONDS)).isTrue();
            var task = (org.openide.util.RequestProcessor.Task) SecretWindowFixture.field(window, "inFlight");
            SwingUtilities.invokeAndWait(window::clearResponse); // what binding a workspace does first
            goOn.countDown();
            assertThat(task.waitFinished(20_000)).isTrue();
            f.settle(window);
            assertThat(f.seen).as("nothing more was sent").hasSize(1);
            assertThat(rows(window)).isEmpty();
            assertThat(((JTabbedPane) SecretWindowFixture.field(window, "responseTabs")).indexOfComponent(runPanel(window))).isNegative();
            assertThat(SecretWindowFixture.workspace(window).history)
                    .as("loaded again, it is the same project, and the request did go out").hasSize(1);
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
            window.sender = (request, resolved, jar) -> {
                sent.add(request.name);
                out.countDown();
                try {
                    goOn.await(20, TimeUnit.SECONDS);
                } catch (InterruptedException cancelled) {
                    sent.add("cancelled");
                }
                return real.apply(request, resolved, jar);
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

    /** Holds every send until told to go on, whatever interrupts it: a server that answers all the same. */
    private static final class Held {

        final CountDownLatch out = new CountDownLatch(1);
        final CountDownLatch goOn = new CountDownLatch(1);

        Held(ApiClientTopComponent window) {
            var real = window.sender;
            window.sender = (request, resolved, jar) -> {
                out.countDown();
                boolean waited = false;
                while (!waited) {
                    try {
                        waited = goOn.await(20, TimeUnit.SECONDS);
                    } catch (InterruptedException ignored) {
                        // answers all the same
                    }
                }
                return real.apply(request, resolved, jar);
            };
        }

        void awaitOut() throws Exception {
            assertThat(out.await(20, TimeUnit.SECONDS)).isTrue();
        }
    }

    private static void press(ApiClientTopComponent window, String method) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            try {
                SecretWindowFixture.call(window, method);
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
        });
    }

    @Test
    @DisplayName("with nothing selected nothing is run; with a request selected, its own collection is")
    void whatIsSelected() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            Workspace w = workspace(f.port, request("one", "{{base}}/one"));
            Collection second = new Collection();
            second.name = "Second";
            second.requests.add(request("two", "{{base}}/two"));
            w.collections.add(second);
            ApiClientTopComponent window = open(f, w);
            javax.swing.JTree tree = (javax.swing.JTree) SecretWindowFixture.field(window, "tree");
            SwingUtilities.invokeAndWait(tree::clearSelection);
            press(window, "runSelected");
            f.settle(window);
            assertThat(f.seen).as("not the first collection").isEmpty();
            assertThat(SecretWindowFixture.field(window, "run")).isNull();

            Request two = SecretWindowFixture.workspace(window).collections.get(1).requests.get(0);
            SwingUtilities.invokeAndWait(() -> window.showInTree(two));
            press(window, "runSelected");
            f.await("the run ends", () -> SecretWindowFixture.field(window, "run") == null);
            assertThat(f.seen).hasSize(1).allMatch(s -> s.startsWith("/two"));
        }
    }

    @Test
    @DisplayName("the platform's Show Editor Only chord is left alone: no key sends a collection")
    void noChord() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            ApiClientTopComponent window = open(f, workspace(f.port, request("one", "{{base}}/one")));
            var map = window.getInputMap(javax.swing.JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);
            for (int mask : new int[]{java.awt.event.InputEvent.META_DOWN_MASK, java.awt.event.InputEvent.CTRL_DOWN_MASK}) {
                assertThat(map.get(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ENTER,
                        mask | java.awt.event.InputEvent.SHIFT_DOWN_MASK))).isNull();
            }
        }
    }

    @Test
    @DisplayName("closing the tab ends the run: Cancel goes with it, so nothing more is sent")
    void theTabIsClosed() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            ApiClientTopComponent window = open(f, workspace(f.port,
                    request("one", "{{base}}/one"), request("two", "{{base}}/two")));
            Held held = new Held(window);
            start(window);
            held.awaitOut();
            var task = (org.openide.util.RequestProcessor.Task) SecretWindowFixture.field(window, "inFlight");
            SwingUtilities.invokeAndWait(window::componentClosed);
            held.goOn.countDown();
            assertThat(task.waitFinished(20_000)).isTrue();
            f.settle(window);
            assertThat(f.seen).as("the one that was out, and no other").hasSize(1);
            assertThat(SecretWindowFixture.strip(window)).isEqualTo("Shop: stopped after 0 of 2, 0 passed");
            assertThat(((JButton) SecretWindowFixture.field(window, "sendButton")).getText()).isEqualTo("Send");
            assertThat(SecretWindowFixture.workspace(window).history).as("what went out is in the history").hasSize(1);
        }
    }

    @Test
    @DisplayName("a variable changed half way does not send the rest of the run to another server")
    void aVariableChangedHalfWay() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            ApiClientTopComponent window = open(f, workspace(f.port,
                    request("one", "{{base}}/one"), request("two", "{{base}}/two")));
            Held held = new Held(window);
            start(window);
            held.awaitOut();
            SwingUtilities.invokeAndWait(() -> {
                try {
                    SecretWindowFixture.workspace(window).active().variables
                            .put("base", "http://127.0.0.1:" + f.otherPort);
                } catch (Exception ex) {
                    throw new IllegalStateException(ex);
                }
            });
            held.goOn.countDown();
            f.await("the run ends", () -> SecretWindowFixture.field(window, "run") == null);
            assertThat(f.seen).hasSize(2);
            assertThat(f.otherSeen).isEmpty();
        }
    }

    @Test
    @DisplayName("after a run was dropped, the button that reads Send sends, though the old worker is still held")
    void sendAfterADroppedRun() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            ApiClientTopComponent window = open(f, workspace(f.port,
                    request("one", "{{base}}/one"), request("two", "{{base}}/two")));
            var real = window.sender;
            Held held = new Held(window);
            start(window);
            held.awaitOut();
            SwingUtilities.invokeAndWait(window::clearResponse);
            window.sender = real;
            Request two = SecretWindowFixture.workspace(window).collections.get(0).requests.get(1);
            SwingUtilities.invokeAndWait(() -> window.showInTree(two));
            press(window, "send");
            f.await("the send arrives", () -> f.seen.stream().anyMatch(s -> s.startsWith("/two")));
            held.goOn.countDown();
            f.settle(window);
        }
    }

    @Test
    @DisplayName("an answer that comes after the window has gone to another project is not shown there, nor in its history")
    void anAnswerForAProjectThatWasLeft(@TempDir File another) throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            WorkspaceIO.save(another, workspace(f.port, request("theirs", "{{base}}/theirs")));
            ApiClientTopComponent window = open(f, workspace(f.port, request("one", "{{base}}/one")));
            Request one = SecretWindowFixture.workspace(window).collections.get(0).requests.get(0);
            SwingUtilities.invokeAndWait(() -> window.showInTree(one));
            Held held = new Held(window);
            press(window, "send");
            held.awaitOut();
            String home = System.getProperty("user.home");
            System.setProperty("user.home", another.getAbsolutePath());
            try {
                press(window, "onProjectReaimed");
                f.await("the other project is loaded", () -> !SecretWindowFixture.workspace(window).collections.isEmpty()
                        && SecretWindowFixture.workspace(window).collections.get(0).requests.get(0).name.equals("theirs"));
                held.goOn.countDown();
                f.await("the answer lands", () -> !(boolean) SecretWindowFixture.field(window, "sending"));
                f.settle(window);
            } finally {
                System.setProperty("user.home", home);
            }
            assertThat(SecretWindowFixture.workspace(window).history).isEmpty();
            assertThat(kept(project)).as("it went out, so its own project remembers it").containsExactly("one 200");
            assertThat(org.openide.awt.StatusDisplayer.getDefault().getStatusText()).isEqualTo(Bundle.ApiClientTopComponent_sendLeftKept("one"));
            org.nmox.studio.core.util.PersonalState.write(project, WorkspaceIO.PERSONAL_STUDIO, WorkspaceIO.personalJson(new Workspace()));
            apply(window, WorkspaceFile.readWorkspace(project), project);
            assertThat(SecretWindowFixture.workspace(window).history).as("it was on the disk, and was cleared there since").isEmpty();
            apply(window, WorkspaceFile.readWorkspace(another), another);
            assertThat(kept(another)).isEmpty();
            assertThat(SecretWindowFixture.strip(window)).isBlank();
            assertThat(((JButton) SecretWindowFixture.field(window, "sendButton")).getText()).isEqualTo("Send");
        }
    }

    @Test
    @DisplayName("a question a run asks names the request, and one a Send asks does not")
    void theQuestionNamesTheRequest() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            Workspace w = workspace(f.port, request("one", "{{base}}/one"), request("two", "{{base}}/two?k={{key}}"));
            w.environments.get(0).secrets.add("key");
            StoredSecrets.written(project, w.environments.get(0).id, List.of(Op.save("key", SecretWindowFixture.MARKER)));
            ApiClientTopComponent window = open(f, w);
            List<String> texts = Collections.synchronizedList(new ArrayList<>());
            window.hostQuestion = ask -> {
                texts.add(window.questionText(ask));
                return SecretHosts.Answer.DONT;
            };
            run(f, window);
            Request two = SecretWindowFixture.workspace(window).collections.get(0).requests.get(1);
            SwingUtilities.invokeAndWait(() -> window.showInTree(two));
            press(window, "send");
            f.await("the second question", () -> texts.size() == 2);
            f.settle(window);
            assertThat(texts.get(0)).startsWith("The run is at \"two\", request 2 of 2.\n\n");
            assertThat(texts.get(1)).doesNotContain("The run is at");
            assertThat(texts.get(0)).endsWith(texts.get(1));
        }
    }

    @Test
    @DisplayName("after a run, a single Send brings its own answer to the front")
    void theAnswerIsInFront() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            ApiClientTopComponent window = open(f, workspace(f.port, request("one", "{{base}}/one")));
            run(f, window);
            JTabbedPane tabs = (JTabbedPane) SecretWindowFixture.field(window, "responseTabs");
            assertThat(tabs.getSelectedComponent()).isSameAs(runPanel(window));
            Request one = SecretWindowFixture.workspace(window).collections.get(0).requests.get(0);
            SwingUtilities.invokeAndWait(() -> window.showInTree(one));
            press(window, "send");
            f.await("both are in the history", () -> SecretWindowFixture.workspace(window).history.size() == 2);
            f.settle(window);
            assertThat(tabs.getSelectedIndex()).isZero();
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

    @Test
    @DisplayName("the late answer of a run that was dropped does not move the run started after it")
    void aDroppedRunsAnswerIsNotTheNextRuns() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            ApiClientTopComponent window = open(f, workspace(f.port,
                    request("one", "{{base}}/one"), request("two", "{{base}}/two")));
            var real = window.sender;
            Held first = new Held(window);
            start(window);
            first.awaitOut();
            var dropped = (org.openide.util.RequestProcessor.Task) SecretWindowFixture.field(window, "inFlight");
            SwingUtilities.invokeAndWait(window::clearResponse);
            window.sender = real;
            Held second = new Held(window);
            start(window);
            second.awaitOut();
            Object running = SecretWindowFixture.field(window, "run");

            first.goOn.countDown();
            assertThat(dropped.waitFinished(20_000)).isTrue();
            f.settle(window);

            assertThat(f.seen).as("the second run is still at its first request").hasSize(1);
            assertThat(SecretWindowFixture.field(window, "run")).isSameAs(running);
            assertThat(SecretWindowFixture.strip(window)).as("and says so").isEqualTo("Sending 1 of 2: one");
            second.goOn.countDown();
            f.await("the run ends", () -> SecretWindowFixture.field(window, "run") == null);
            f.settle(window);
            assertThat(f.seen).extracting(s -> s.split(" ")[0]).containsExactly("/one", "/one", "/two");
        }
    }

    @Test
    @DisplayName("a run's answer that comes after the window has gone to another project is not in that project's history")
    void aRunsAnswerForAProjectThatWasLeft(@TempDir File another) throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            WorkspaceIO.save(another, workspace(f.port, request("theirs", "{{base}}/theirs")));
            ApiClientTopComponent window = open(f, workspace(f.port, request("one", "{{base}}/one")));
            Held held = new Held(window);
            start(window);
            held.awaitOut();
            var task = (org.openide.util.RequestProcessor.Task) SecretWindowFixture.field(window, "inFlight");
            String home = System.getProperty("user.home");
            System.setProperty("user.home", another.getAbsolutePath());
            try {
                press(window, "onProjectReaimed");
                f.await("the other project is loaded", () -> SecretWindowFixture.workspace(window)
                        .collections.get(0).requests.get(0).name.equals("theirs"));
                held.goOn.countDown();
                assertThat(task.waitFinished(20_000)).isTrue();
                f.settle(window);
            } finally {
                System.setProperty("user.home", home);
            }
            assertThat(f.seen).as("it did go out").hasSize(1);
            assertThat(SecretWindowFixture.workspace(window).history).isEmpty();
            assertThat(kept(project)).as("its own project remembers it").containsExactly("one 200");
            assertThat(kept(another)).isEmpty();
        }
    }

    /** This person's history of a project as it is on the disk: name and status, newest first. */
    private static List<String> kept(File dir) {
        Workspace w = new Workspace();
        WorkspaceIO.applyPersonal(w, org.nmox.studio.core.util.PersonalState.read(dir, WorkspaceIO.PERSONAL_STUDIO));
        return w.history.stream().map(e -> e.name + " " + e.status).toList();
    }

    @Test
    @DisplayName("back in the first project when the answer lands: the send is on its list, and the next one keeps it")
    void theProjectIsReadAgainWhenTheAnswerLands(@TempDir File another) throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            WorkspaceIO.save(another, workspace(f.port, request("theirs", "{{base}}/theirs")));
            ApiClientTopComponent window = open(f, workspace(f.port, request("one", "{{base}}/one")));
            Workspace first = SecretWindowFixture.workspace(window);
            first.history.add(org.nmox.studio.apiclient.model.SendHistory.of(5, request("older", "/older"), 204, 1));
            first.activeEnvironment = "Local";
            assertThat(kept(project)).as("only the window has the older row").isEmpty();
            SwingUtilities.invokeAndWait(() -> window.showInTree(first.collections.get(0).requests.get(0)));
            WorkspaceFile.Loaded began = WorkspaceFile.readWorkspace(project);
            Held held = new Held(window);
            press(window, "send");
            held.awaitOut();
            apply(window, WorkspaceFile.readWorkspace(another), another);
            held.goOn.countDown();
            f.await("the answer lands", () -> !(boolean) SecretWindowFixture.field(window, "sending"));
            f.settle(window);
            assertThat(kept(project)).as("the late send does not replace what only the window had")
                    .containsExactly("one 200", "older 204");
            Workspace disk = new Workspace();
            WorkspaceIO.applyPersonal(disk, org.nmox.studio.core.util.PersonalState.read(project, WorkspaceIO.PERSONAL_STUDIO));
            assertThat(disk.activeEnvironment).as("the chosen environment stays chosen").isEqualTo("Local");

            apply(window, began, project);
            assertThat(SecretWindowFixture.workspace(window).history).extracting(e -> e.name).containsExactly("one");
            apply(window, WorkspaceFile.readWorkspace(project), project);
            assertThat(SecretWindowFixture.workspace(window).history).as("once, not twice").extracting(e -> e.name)
                    .containsExactly("one", "older");
        }
    }

    private void record(ApiClientTopComponent window, String name, int size) throws Exception {
        Workspace asked = SecretWindowFixture.workspace(window);
        SwingUtilities.invokeAndWait(() -> {
            Request sent = request(name, "/" + name);
            sent.body = "x".repeat(size);
            window.recordHistory(sent, 200, 1, project, asked, () -> { });
        });
    }

    @Test
    @DisplayName("sends that fell off the end of a full document do not come back on top when the project is read again")
    void whatTheDiskDroppedStaysDropped() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            ApiClientTopComponent window = open(f, workspace(f.port));
            for (int i = 1; i <= 6; i++) {
                record(window, "s" + i, 300 * 1024);
            }
            f.settle(window);
            assertThat(kept(project)).containsExactly("s6 200", "s5 200", "s4 200");
            SwingUtilities.invokeAndWait(window::loadWorkspace); // as after a pull
            assertThat(SecretWindowFixture.workspace(window).history).extracting(e -> e.name).containsExactly("s6", "s5", "s4");
            record(window, "s7", 10);
            f.settle(window);
            assertThat(kept(project)).containsExactly("s7 200", "s6 200", "s5 200", "s4 200");
        }
    }

    @Test
    @DisplayName("a history that was cleared under the project's other name stays cleared")
    void clearedUnderItsOtherName(@TempDir File links) throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            ApiClientTopComponent window = open(f, workspace(f.port));
            record(window, "private", 10);
            f.settle(window);
            File alias = org.nmox.studio.testsupport.LinkedFolder.make(new File(links, "alias").toPath(), project.toPath()).toFile();
            apply(window, WorkspaceFile.readWorkspace(alias), alias);
            assertThat(SecretWindowFixture.workspace(window).history).hasSize(1);
            Workspace shown = SecretWindowFixture.workspace(window);
            SwingUtilities.invokeAndWait(() -> { // as Clear does after its question
                shown.history.clear();
                window.savePersonal();
            });
            f.settle(window);
            apply(window, WorkspaceFile.readWorkspace(project), project);
            assertThat(SecretWindowFixture.workspace(window).history).isEmpty();
        }
    }

    private static void apply(ApiClientTopComponent window, WorkspaceFile.Loaded loaded, File dir) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            try {
                var apply = ApiClientTopComponent.class.getDeclaredMethod("applyWorkspace", WorkspaceFile.Loaded.class, File.class);
                apply.setAccessible(true);
                var bound = org.nmox.studio.apiclient.api.ProjectRebind.class.getDeclaredField("bound");
                bound.setAccessible(true);
                bound.set(SecretWindowFixture.field(window, "rebind"), dir);
                apply.invoke(window, loaded, dir);
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
        });
    }
}
