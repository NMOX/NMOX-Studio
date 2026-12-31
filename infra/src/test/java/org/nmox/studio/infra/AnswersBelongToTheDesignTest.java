package org.nmox.studio.infra;

import java.awt.EventQueue;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import javax.swing.SwingUtilities;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.core.util.SaveLane;
import org.nmox.studio.infra.api.DigitalOceanClient;
import org.nmox.studio.infra.model.GraphIO;
import org.nmox.studio.infra.model.InfraGraph;
import org.nmox.studio.infra.model.InfraGraph.InfraNode;
import org.nmox.studio.infra.model.NodeKind;
import org.openide.DialogDescriptor;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.util.Lookup;
import org.openide.util.lookup.Lookups;
import org.openide.util.lookup.ProxyLookup;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A modal question runs the event thread, so the designer can load another
 * project's design, or this one's as a pull left it, while the question is
 * open. The answer is about the design that was shown. No cloud is reached:
 * the client's wire writes down what would have been sent.
 */
class AnswersBelongToTheDesignTest {

    /** What the cloud answers; an exception is its refusal. */
    private interface Reply {
        String to(String path) throws java.io.IOException;
    }

    @TempDir File ours;
    @TempDir File theirs;
    private final String home = System.getProperty("user.home");
    private InfraDesignerTopComponent window;
    /** "HETZNER POST /servers", one for each request that would have gone out. */
    private final List<String> sent = new CopyOnWriteArrayList<>();
    private Reply reply = path -> "{}";
    private final List<Function<NotifyDescriptor, Object>> answers = new ArrayList<>();
    private final List<String> asked = new ArrayList<>();
    private final List<String> texts = new ArrayList<>();
    private final List<String> balloons = new ArrayList<>();

    static String text(Object m) {
        if (m instanceof javax.swing.text.JTextComponent t) { return t.getText(); }
        if (m instanceof javax.swing.JLabel l) { return l.getText(); }
        if (m instanceof java.awt.Container c) {
            StringBuilder sb = new StringBuilder();
            for (java.awt.Component k : c.getComponents()) { sb.append(text(k)); }
            return sb.toString();
        }
        return String.valueOf(m);
    }

    private final org.openide.awt.NotificationDisplayer notes = new org.openide.awt.NotificationDisplayer() {
        @Override
        public org.openide.awt.Notification notify(String title, javax.swing.Icon icon, String detail,
                java.awt.event.ActionListener action, Priority priority) {
            balloons.add(title + " | " + detail);
            return new org.openide.awt.Notification() { @Override public void clear() { } };
        }

        @Override
        public org.openide.awt.Notification notify(String title, javax.swing.Icon icon,
                javax.swing.JComponent a, javax.swing.JComponent b, Priority priority) {
            balloons.add(title);
            return new org.openide.awt.Notification() { @Override public void clear() { } };
        }
    };
    private String ourServer;
    private String theirServer;

    @BeforeEach
    void setUp() throws Exception {
        ourServer = design(ours, "ours-1", null);
        theirServer = design(theirs, "theirs-1", null);
        aim(ours);
        DigitalOceanClient client = new DigitalOceanClient(provider -> (method, path, body) -> {
            sent.add(provider + " " + method + " " + path);
            return new JSONObject(reply.to(path));
        });
        SwingUtilities.invokeAndWait(() -> window = new InfraDesignerTopComponent(client, provider -> true));
        call("load");
        reply = path -> "{\"server\":{\"id\":4711,\"public_net\":{\"ipv4\":{\"ip\":\"203.0.113.9\"}}}}";
    }

    @AfterEach
    void tearDown() throws Exception {
        settle();
        System.setProperty("user.home", home);
    }

    /** Without a rack the aim is the home folder. */
    private static void aim(File dir) {
        System.setProperty("user.home", dir.getAbsolutePath());
    }

    /** A design of one Hetzner server; its node id. */
    private static String design(File dir, String label, String cloudId) throws Exception {
        InfraGraph graph = new InfraGraph();
        InfraNode node = graph.addNode(NodeKind.HZ_SERVER, 10, 20);
        node.label = label;
        node.doId = cloudId;
        GraphIO.save(graph, new File(dir, GraphIO.DEFAULT_FILENAME));
        return node.id;
    }

    private InfraNode onDisk(File dir, String nodeId) {
        InfraGraph graph = new InfraGraph();
        GraphIO.loadGuarded(graph, new File(dir, GraphIO.DEFAULT_FILENAME));
        return graph.node(nodeId);
    }

    private static String deployLog(File dir) throws Exception {
        File log = new File(dir, ".nmox/deploy-log");
        return log.isFile() ? Files.readString(log.toPath(), StandardCharsets.UTF_8) : "";
    }

    private void invoke(String name) {
        try {
            Method m = InfraDesignerTopComponent.class.getDeclaredMethod(name);
            m.setAccessible(true);
            m.invoke(window);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private void call(String name) throws Exception {
        SwingUtilities.invokeAndWait(() -> invoke(name));
    }

    /** EDT, also under a question: the rack is aimed at {@code dir}. */
    private void reaim(File dir) {
        aim(dir);
        invoke("onProjectReaimed");
    }

    private boolean idle() {
        try {
            Field f = InfraDesignerTopComponent.class.getDeclaredField("opsInFlight");
            f.setAccessible(true);
            return f.getInt(window) == 0;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The gesture, with this test's dialogs; the events it leaves behind see them as well. */
    private void press(Runnable gesture) throws Exception {
        DialogDisplayer dialogs = new DialogDisplayer() {
            @Override
            public Object notify(NotifyDescriptor question) {
                asked.add(question.getTitle());
                texts.add(text(question.getMessage()));
                return answers.isEmpty() ? NotifyDescriptor.CLOSED_OPTION : answers.remove(0).apply(question);
            }

            @Override
            public java.awt.Dialog createDialog(DialogDescriptor descriptor) {
                throw new UnsupportedOperationException();
            }
        };
        List<Throwable> thrown = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> Lookups.executeWith(
                new ProxyLookup(Lookups.fixed(dialogs, notes), Lookup.getDefault()), () -> {
                    try {
                        gesture.run();
                        pump(this::idle);
                    } catch (Throwable t) {
                        thrown.add(t);
                    }
                }));
        assertThat(thrown).isEmpty();
        settle();
    }

    /** EDT: runs the event thread as an open dialog does, until {@code done} holds. */
    private static void pump(BooleanSupplier done) {
        long limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (!done.getAsBoolean()) {
            assertThat(System.nanoTime()).as("the operation ends").isLessThan(limit);
            java.awt.SecondaryLoop loop = java.awt.Toolkit.getDefaultToolkit().getSystemEventQueue()
                    .createSecondaryLoop();
            EventQueue.invokeLater(loop::exit);
            loop.enter();
        }
    }

    private void settle() throws Exception {
        Field lane = InfraDesignerTopComponent.class.getDeclaredField("SAVES");
        lane.setAccessible(true);
        for (int round = 0; round < 3; round++) {
            ((SaveLane) lane.get(null)).flush(5, TimeUnit.SECONDS);
            SwingUtilities.invokeAndWait(() -> { });
        }
        InfraDesignerTopComponent.awaitDeployLog();
    }

    private Function<NotifyDescriptor, Object> yes(Runnable meanwhile) {
        return question -> {
            meanwhile.run();
            return question.getOptions()[0]; // Deploy, or Yes
        };
    }

    @Test
    @DisplayName("a plan nobody left is deployed, and its id is in its own file")
    void theOrdinaryDeploy() throws Exception {
        answers.add(yes(() -> { }));
        press(window.cloud::deploy);
        assertThat(sent).contains("HETZNER POST /servers");
        assertThat(onDisk(ours, ourServer).doId).isEqualTo("4711");
        assertThat(deployLog(ours)).contains("ours-1").contains("[4711]");
    }

    @Test
    @DisplayName("Deploy, answered after another project was opened, creates nothing")
    void aDeployForTheProjectThatWasLeft() throws Exception {
        answers.add(yes(() -> reaim(theirs)));
        press(window.cloud::deploy);
        assertThat(sent).as("requests").isEmpty();
        assertThat(deployLog(theirs)).as("the other project's log").isEmpty();
        assertThat(asked).as("no report of a deploy that did not run").hasSize(1);
        assertThat(org.openide.awt.StatusDisplayer.getDefault().getStatusText())
                .isEqualTo(Bundle.InfraDesigner_askedElsewhere());
    }

    @Test
    @DisplayName("Deploy, answered after a pull changed this design, creates nothing: the plan shown was the old one")
    void aDeployOfADesignThatWasReadAgain() throws Exception {
        answers.add(yes(() -> invoke("load")));
        press(window.cloud::deploy);
        assertThat(sent).isEmpty();
    }

    @Test
    @DisplayName("Destroy stack, answered after another project was opened, destroys nothing")
    void aDestroyForTheProjectThatWasLeft() throws Exception {
        ourServer = design(ours, "ours-1", "88");
        call("load");
        answers.add(yes(() -> reaim(theirs)));
        press(window.cloud::destroyStack);
        assertThat(sent).isEmpty();
        assertThat(onDisk(ours, ourServer).doId).isEqualTo("88");
    }

    @Test
    @DisplayName("Wire to\u2026, answered after another project was opened, draws no wire in its design")
    void aWireForTheProjectThatWasLeft() throws Exception {
        for (File project : List.of(ours, theirs)) {
            InfraGraph graph = new InfraGraph();
            graph.connect(graph.addNode(NodeKind.VPC, 0, 0), graph.addNode(NodeKind.DROPLET, 200, 0));
            graph.disconnect(graph.getWires().get(0));
            GraphIO.save(graph, new File(project, GraphIO.DEFAULT_FILENAME));
        }
        call("load");
        Field f = InfraDesignerTopComponent.class.getDeclaredField("canvas");
        f.setAccessible(true);
        org.nmox.studio.infra.ui.FlowCanvas canvas = (org.nmox.studio.infra.ui.FlowCanvas) f.get(window);
        InfraNode vpc = window.getGraph().getNodes().stream().filter(n -> n.kind == NodeKind.VPC).findFirst().orElseThrow();
        answers.add(question -> {
            reaim(theirs);
            return NotifyDescriptor.OK_OPTION;
        });
        press(() -> canvas.wireFrom(vpc));

        assertThat(asked).hasSize(1);
        assertThat(window.getGraph().getNodes()).as("the other design is shown").hasSize(2).doesNotContain(vpc);
        assertThat(window.getGraph().getWires()).isEmpty();
        assertThat(org.openide.awt.StatusDisplayer.getDefault().getStatusText())
                .isEqualTo(Bundle.InfraDesigner_askedElsewhere());
    }

    @Test
    @DisplayName("Destroy from the node menu: a menu, too, stays open while the design changes")
    void aMenuOfTheProjectThatWasLeft() throws Exception {
        ourServer = design(ours, "ours-1", "88");
        call("load");
        InfraNode node = window.getGraph().node(ourServer);
        int shown = window.designRead();
        answers.add(yes(() -> reaim(theirs)));
        press(() -> window.cloud.destroyNode(node, shown));
        assertThat(sent).as("the design changed under the question").isEmpty();

        // the design changed under the menu, before its row was chosen
        answers.add(yes(() -> { }));
        press(() -> window.cloud.destroyNode(node, shown));
        assertThat(sent).as("the design changed under the menu").isEmpty();
        assertThat(asked).as("and it is not asked about").hasSize(1);
        assertThat(onDisk(ours, ourServer).doId).isEqualTo("88");
    }

    @Test
    @DisplayName("Forget the links, answered after another project was opened, forgets none and writes neither file")
    void aRefreshForTheProjectThatWasLeft() throws Exception {
        ourServer = design(ours, "ours-1", "88");
        theirServer = design(theirs, "theirs-1", "99");
        call("load");
        reply = path -> {
            throw new java.io.IOException("HTTP 404: gone");
        };
        InfraNode node = window.getGraph().node(ourServer);
        answers.add(yes(() -> {
            // the question comes a moment before the check lets go of the
            // canvas; a dialog runs the event thread, so that goes by first
            pump(this::idle);
            reaim(theirs);
        }));
        press(window.cloud::refreshDrift);
        assertThat(asked).hasSize(1);
        assertThat(node.doId).as("the link").isEqualTo("88");
        assertThat(onDisk(ours, ourServer).doId).isEqualTo("88");
        assertThat(onDisk(theirs, theirServer).doId).isEqualTo("99");
    }

    @Test
    @DisplayName("a project opened while a deploy runs: the log and the id go to the project it was for")
    void anOperationCarriesItsProject() throws Exception {
        answers.add(yes(() -> { }));
        reply = path -> {
            try {
                SwingUtilities.invokeAndWait(() -> reaim(theirs));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            return "{\"server\":{\"id\":4711,\"public_net\":{\"ipv4\":{\"ip\":\"203.0.113.9\"}}}}";
        };
        press(window.cloud::deploy);
        assertThat(onDisk(ours, ourServer).doId).isEqualTo("4711");
        assertThat(deployLog(ours)).contains("NMOX deploy", "ours-1")
                .as("the id was saved, and is not said to be lost").doesNotContain("is not in the saved");
        assertThat(deployLog(theirs)).isEmpty();
        assertThat(window.getGraph().node(theirServer)).as("the re-aim was followed at the end").isNotNull();
    }

    @Test
    @DisplayName("a tab closed and opened again while a deploy runs waits for it before it reads a design")
    void aTabOpenedAgainDuringADeploy() throws Exception {
        CountDownLatch checked = new CountDownLatch(1);
        List<Boolean> stillOurs = new CopyOnWriteArrayList<>();
        answers.add(yes(() -> { }));
        reply = path -> {
            try {
                SwingUtilities.invokeAndWait(() -> {
                    invoke("componentClosed");
                    aim(theirs);
                    invoke("componentOpened");
                    stillOurs.add(window.getGraph().node(ourServer) != null);
                });
            } catch (Exception e) {
                throw new IllegalStateException(e);
            } finally {
                checked.countDown();
            }
            return "{\"server\":{\"id\":4711,\"public_net\":{\"ipv4\":{\"ip\":\"203.0.113.9\"}}}}";
        };
        press(window.cloud::deploy);
        assertThat(checked.await(1, TimeUnit.SECONDS)).isTrue();
        call("componentClosed");
        assertThat(stillOurs).containsExactly(true);
        assertThat(onDisk(ours, ourServer).doId).isEqualTo("4711");
        assertThat(window.getGraph().node(theirServer)).isNotNull();
    }

    @Test
    @DisplayName("a save refused for the project that was left takes no edit from the one that is shown")
    void anOldRefusal() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            // a teammate's version is there, so the save is refused; the news
            // of that is behind the re-aim on the event thread
            try {
                design(ours, "a teammate's", null);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            window.getGraph().node(ourServer).label = "ours-2";
            window.save();
            reaim(theirs);
            window.getGraph().node(theirServer).label = "typed a moment ago";
        });
        settle();
        assertThat(window.getGraph().node(theirServer).label).isEqualTo("typed a moment ago");
    }

    /** The check reacts only in an open tab, which a headless test cannot give it: read from the source. */
    @Test
    @DisplayName("a look at the file of the project that was left says nothing about the one that is shown")
    void anOldLook() throws Exception {
        String src = Files.readString(java.nio.file.Path.of(
                "src/main/java/org/nmox/studio/infra/InfraDesignerTopComponent.java"),
                StandardCharsets.UTF_8).replaceAll("\\s+", " ");
        int start = src.indexOf("private void checkExternalEdit()");
        assertThat(src.substring(start, src.indexOf("private void handleExternalStamp(", start)))
                .contains("int seq = loadSeq; SAVES.classify(")
                .contains("if (seq == loadSeq) { // else it is news of a design no longer shown handleExternalStamp(stamp);");
    }

    /** The conflict balloon stops the pending save, so nothing but the question itself knows of the edits. */
    @org.junit.jupiter.params.ParameterizedTest(name = "{0}")
    @org.junit.jupiter.params.provider.ValueSource(strings = {"another project", "the tab is closed"})
    @DisplayName("edits held by a conflict go through the save when the window leaves them")
    void heldEditsAreNotDropped(String leaving) throws Exception {
        Field f = InfraDesignerTopComponent.class.getDeclaredField("designSync");
        f.setAccessible(true);
        org.nmox.studio.infra.model.DesignSync sync = (org.nmox.studio.infra.model.DesignSync) f.get(window);
        SwingUtilities.invokeAndWait(() -> {
            window.getGraph().node(ourServer).label = "held by the balloon";
            sync.check(new org.nmox.studio.infra.model.DesignSync.Stamp(1, 1), true);
            if (leaving.startsWith("another")) {
                reaim(theirs);
            } else {
                window.componentClosed();
            }
        });
        settle();
        assertThat(Files.readString(ours.toPath().resolve(GraphIO.DEFAULT_FILENAME))).contains("held by the balloon");
    }

    @Test
    @DisplayName("the balloon of one design's conflict does not reload another")
    void anOldBalloon() throws Exception {
        java.awt.event.ActionListener[] click = new java.awt.event.ActionListener[1];
        SwingUtilities.invokeAndWait(() -> click[0] = window.reloadOffer());
        SwingUtilities.invokeAndWait(() -> reaim(theirs));
        SwingUtilities.invokeAndWait(() -> {
            window.getGraph().node(theirServer).label = "typed a moment ago";
            click[0].actionPerformed(null);
        });
        assertThat(window.getGraph().node(theirServer).label).isEqualTo("typed a moment ago");
    }

    @Test
    @DisplayName("the client runs no plan over a graph that lacks one of its nodes")
    void aPlanForAnotherGraph() {
        InfraGraph first = new InfraGraph();
        first.addNode(NodeKind.HZ_SERVER, 0, 0).label = "ours-1";
        InfraGraph second = new InfraGraph();
        second.addNode(NodeKind.DROPLET, 0, 0);
        List<String> out = new ArrayList<>();
        List<String> said = new ArrayList<>();
        DigitalOceanClient client = new DigitalOceanClient(provider -> (method, path, body) -> {
            out.add(provider + " " + path);
            return new JSONObject();
        });
        boolean ok = client.execute(org.nmox.studio.infra.api.DeployPlanner.plan(first), second,
                (node, message) -> said.add(message));
        assertThat(ok).isFalse();
        assertThat(out).isEmpty();
        assertThat(said).singleElement().asString().contains("ours-1");
    }

    @Test
    @DisplayName("a design from a newer version is read-only: a deploy of it must not make a server whose id is kept nowhere")
    void deployOfAReadOnlyDesign() throws Exception {
        Path f = ours.toPath().resolve(GraphIO.DEFAULT_FILENAME);
        Files.writeString(f, Files.readString(f).replace("\"version\": 1", "\"version\": 2"));
        assertThat(Files.readString(f)).contains("\"version\": 2");
        call("load");
        answers.add(yes(() -> { }));
        press(window.cloud::deploy);
        assertThat(sent).isEmpty();
        assertThat(texts).containsExactly(Bundle.InfraDesigner_designNewer(GraphIO.DEFAULT_FILENAME));
    }

    @Test
    @DisplayName("where the deploy log cannot be written nothing is created, for an id could be kept nowhere")
    void deployWithoutALog() throws Exception {
        Files.writeString(ours.toPath().resolve(".nmox"), "a file where the folder goes");
        answers.add(yes(() -> { }));
        press(window.cloud::deploy);
        assertThat(sent).isEmpty();
        assertThat(texts).last().isEqualTo(Bundle.InfraDesigner_deployNoRecord());
        assertThat(onDisk(ours, ourServer).doId).isNull();
    }

    @Test
    @DisplayName("No to 'forget them?', answered after another project was opened, writes nothing there")
    void noAfterTheProjectWasLeft() throws Exception {
        ourServer = design(ours, "ours-1", "88");
        call("load");
        Files.delete(theirs.toPath().resolve(GraphIO.DEFAULT_FILENAME));
        reply = path -> {
            throw new java.io.IOException("HTTP 404: gone");
        };
        answers.add(q -> {
            pump(this::idle);
            reaim(theirs);
            return NotifyDescriptor.NO_OPTION;
        });
        press(window.cloud::refreshDrift);
        assertThat(new File(theirs, GraphIO.DEFAULT_FILENAME)).doesNotExist();
    }

    @Test
    @DisplayName("the client refuses another design's plan also when the node ids are the counted ones of before 3.4")
    void countedIds() {
        InfraGraph a = new InfraGraph();
        a.restoreNode("hz_server-1", NodeKind.HZ_SERVER, 0, 0).label = "ours-1";
        InfraGraph b = new InfraGraph();
        InfraNode live = b.restoreNode("hz_server-1", NodeKind.HZ_SERVER, 0, 0);
        live.label = "theirs-1";
        live.doId = "99";
        assertThat(new DigitalOceanClient(provider -> (method, path, body) -> {
            sent.add(provider + " " + method + " " + path + " " + body);
            return new JSONObject(reply.to(path));
        }).execute(org.nmox.studio.infra.api.DeployPlanner.plan(a), b, (n, m) -> { })).isFalse();
        assertThat(sent).isEmpty();
        live.doId = null; // the same id, and not made yet: still another project's server
        assertThat(new DigitalOceanClient(provider -> (method, path, body) -> {
            sent.add(provider + " " + method + " " + path + " " + body);
            return new JSONObject(reply.to(path));
        }).execute(org.nmox.studio.infra.api.DeployPlanner.plan(a), b, (n, m) -> { })).isFalse();
        assertThat(sent).isEmpty();
    }

    @Test
    @DisplayName("a save refused for the project that was left does not say the shown design was reloaded")
    void refusalOfTheProjectThatWasLeft() throws Exception {
        press(() -> {
            try {
                design(ours, "a teammate's", null);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            window.getGraph().node(ourServer).label = "ours-2";
            window.save();
            reaim(theirs);
            long until = System.nanoTime() + 1_000_000_000L;
            pump(() -> !balloons.isEmpty() || System.nanoTime() > until);
        });
        assertThat(balloons).noneMatch(b -> b.contains("the design was reloaded as it is now"))
                .anyMatch(b -> b.contains(ours.getName()));
    }

    @Test
    @DisplayName("deploy, re-aim meanwhile, and the save refused: the id is said and in the log of its project")
    void refusedSaveAndReaim() throws Exception {
        answers.add(yes(() -> { }));
        reply = path -> {
            try {
                SwingUtilities.invokeAndWait(() -> reaim(theirs));
                InfraGraph g = new InfraGraph();
                g.addNode(NodeKind.HZ_SERVER, 1, 1).label = "a teammate's, and a longer one";
                GraphIO.save(g, new File(ours, GraphIO.DEFAULT_FILENAME));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            return "{\"server\":{\"id\":4711,\"public_net\":{\"ipv4\":{\"ip\":\"203.0.113.9\"}}}}";
        };
        press(window.cloud::deploy);
        assertThat(deployLog(ours)).contains("4711");
        assertThat(deployLog(theirs)).isEmpty();
        assertThat(onDisk(theirs, theirServer).doId).isNull();
    }

    @Test
    @DisplayName("the tab closed and opened during a Refresh, same project: Yes to 'forget them?' forgets them")
    void refreshWithTheTabReopened() throws Exception {
        ourServer = design(ours, "ours-1", "88");
        call("load");
        reply = path -> {
            try {
                SwingUtilities.invokeAndWait(() -> {
                    invoke("componentClosed");
                    invoke("componentOpened");
                });
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            throw new java.io.IOException("HTTP 404: gone");
        };
        answers.add(yes(() -> pump(this::idle)));
        press(window.cloud::refreshDrift);
        call("componentClosed");
        assertThat(onDisk(ours, ourServer).doId).isNull();
    }

    @Test
    @DisplayName("the aim has moved and the window has not heard yet: the shown design is deployed, saved and logged as its own")
    void deployBeforeTheNewsOfTheAim() throws Exception {
        String before = Files.readString(theirs.toPath().resolve(GraphIO.DEFAULT_FILENAME));
        aim(theirs);
        answers.add(yes(() -> { }));
        press(window.cloud::deploy);
        assertThat(onDisk(ours, ourServer).doId).isEqualTo("4711");
        assertThat(deployLog(ours)).contains("ours-1");
        assertThat(deployLog(theirs)).isEmpty();
        assertThat(Files.readString(theirs.toPath().resolve(GraphIO.DEFAULT_FILENAME))).isEqualTo(before);
    }

    @Test
    @DisplayName("a stack destroyed while another project is opened: each file keeps what is true of it")
    void destroyAndReaim() throws Exception {
        ourServer = design(ours, "ours-1", "88");
        theirServer = design(theirs, "theirs-1", "99");
        call("load");
        reply = path -> {
            try {
                SwingUtilities.invokeAndWait(() -> reaim(theirs));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            return "{}";
        };
        answers.add(yes(() -> { }));
        press(window.cloud::destroyStack);
        assertThat(sent).containsExactly("HETZNER DELETE /servers/88");
        assertThat(onDisk(ours, ourServer).doId).isNull();
        assertThat(onDisk(theirs, theirServer).doId).isEqualTo("99");
    }
}
