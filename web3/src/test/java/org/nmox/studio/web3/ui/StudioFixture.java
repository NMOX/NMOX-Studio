package org.nmox.studio.web3.ui;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dialog;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Function;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import javax.swing.text.JTextComponent;
import org.json.JSONArray;
import org.json.JSONObject;
import org.nmox.studio.core.spi.ProjectAim;
import org.nmox.studio.core.util.SaveLane;
import org.nmox.studio.core.util.SelfWriteTracker;
import org.nmox.studio.web3.engine.JsonRpcClient;
import org.nmox.studio.web3.io.Web3WorkspaceIO;
import org.nmox.studio.web3.model.AbiEntry;
import org.nmox.studio.web3.model.AbiParam;
import org.nmox.studio.web3.model.ContractArtifact;
import org.openide.DialogDescriptor;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.util.Lookup;
import org.openide.util.lookup.Lookups;
import org.openide.util.lookup.ProxyLookup;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Contract Studio's own window over a chain made of a map and a person made
 * of a queue of answers: the window, its forms, its parts and its worker
 * lanes are the product's; no socket is opened and no dialog is shown.
 *
 * <p>The window falls back to {@code user.home} when no project is aimed, so
 * that names the test's folder while the fixture is open.
 */
final class StudioFixture implements AutoCloseable {

    static final String LOCAL = "http://127.0.0.1:8545";
    static final String REMOTE = "https://rpc.example.test/v2/A-KEY-IN-THE-ADDRESS";
    static final String ACCOUNT = "0xf39fd6e51aad88f6f4ce6ab8827279cfffb92266";
    static final String CONTRACT = "0x00000000000000000000000000000000000000aa";
    static final String OTHER = "0x00000000000000000000000000000000000000bb";
    static final String TX = "0x" + "ab".repeat(32);

    /** One of each kind the forms make: a read, a write, a payable write, an event, a constructor. */
    static final ContractArtifact VAULT = new ContractArtifact("Vault", "src/Vault.sol", List.of(
            AbiEntry.constructor(List.of(AbiParam.of("cap", "uint256")), "payable"),
            AbiEntry.function("total", List.of(), List.of(AbiParam.of("", "uint256")), "view"),
            AbiEntry.function("close", List.of(AbiParam.of("id", "uint256")), List.of(), "nonpayable"),
            AbiEntry.function("fund", List.of(), List.of(), "payable"),
            AbiEntry.event("Funded", List.of(AbiParam.of("by", "address")))), "0x6001", "0x6001");

    final Web3StudioTopComponent window;
    final Person person = new Person();
    final Chain chain = new Chain();
    private final String home = System.getProperty("user.home");
    /** What the window keeps for this person: this test's, not the machine's. */
    private final java.nio.file.Path personal = java.nio.file.Files.createTempDirectory("nmox-web3-personal");
    final Aim aim = new Aim();
    private final List<Object> services = new ArrayList<>(List.of(person, aim));

    StudioFixture(File dir) throws Exception {
        org.nmox.studio.core.util.PersonalState.setBaseForTest(personal);
        System.setProperty("user.home", dir.getAbsolutePath());
        // the window probes the usual address of a local chain as it opens, and this machine may be running one
        Web3StudioTopComponent.dial = url -> !url.equals(LOCAL) ? new JsonRpcClient(url) : new JsonRpcClient(url, (to, body) -> {
            throw new java.net.ConnectException("no chain of this test's is there");
        });
        Web3StudioTopComponent[] made = new Web3StudioTopComponent[1];
        SwingUtilities.invokeAndWait(() -> made[0] = new Web3StudioTopComponent());
        window = made[0];
        aim.at = dir;
        bind(dir);
    }

    @Override
    public void close() throws Exception {
        chain.release();
        edt(() -> window.watch.stopWatch());
        settle();
        ((SaveLane) staticField("SAVES")).flush(5, TimeUnit.SECONDS);
        Web3StudioTopComponent.dial = JsonRpcClient::new;
        System.setProperty("user.home", home);
        org.nmox.studio.core.util.PersonalState.setBaseForTest(null);
        try (java.util.stream.Stream<java.nio.file.Path> all = java.nio.file.Files.walk(personal)) {
            all.map(java.nio.file.Path::toFile).sorted(java.util.Comparator.reverseOrder()).forEach(File::delete);
        }
    }

    /** Something the default lookup answers with while the test drives the event thread. */
    void provide(Object service) {
        services.add(service);
    }

    /** The window reads {@code dir}'s workspace, as a re-aim does, and all that follows from it is done. */
    void bind(File dir) throws Exception {
        bindNow(dir);
        settle();
    }

    /** The window reads {@code dir}'s workspace; what it posts to its lane is not waited for. */
    void bindNow(File dir) throws Exception {
        edt(() -> applyOnEdt(dir));
    }

    /** EDT, also inside a dialog: the window is bound to {@code dir}, as the end of a re-aim does it. */
    void applyOnEdt(File dir) {
        File file = new File(dir, Web3WorkspaceIO.FILENAME);
        SelfWriteTracker.Stamp seen = SelfWriteTracker.Stamp.of(file);
        call("applyReloadedWorkspace", new Class<?>[]{File.class, Web3WorkspaceIO.LoadOutcome.class,
            SelfWriteTracker.Stamp.class, boolean.class}, dir, Web3WorkspaceIO.loadGuarded(dir), seen,
                ChosenNetwork.isTrusted(dir));
    }

    /** One of the window's own methods, on this thread. */
    void call(String method, Class<?>[] types, Object... args) {
        try {
            Method m = Web3StudioTopComponent.class.getDeclaredMethod(method, types);
            m.setAccessible(true);
            m.invoke(window, args);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** EDT. What a scan of the build folder ends in. */
    void built(ContractArtifact... found) {
        List<ContractArtifact> list = List.of(found);
        call("applyArtifacts", new Class<?>[]{List.class, org.nmox.studio.web3.engine.EventMatcher.class},
                list, org.nmox.studio.web3.engine.EventMatcher.build(list));
    }

    /** EDT. */
    @SuppressWarnings("unchecked")
    void addToCombo(org.nmox.studio.web3.model.Network network) {
        try {
            ((javax.swing.JComboBox<org.nmox.studio.web3.model.Network>) field("networkCombo")).addItem(network);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** EDT. */
    void selectNetwork(org.nmox.studio.web3.model.Network network) {
        try {
            ((javax.swing.JComboBox<?>) field("networkCombo")).setSelectedItem(network);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * As if the window were on the screen, or not. {@code isShowing} asks for
     * a native peer, which no window has here; this one answers nothing.
     */
    void showing(boolean on) throws Exception {
        Field peer = Component.class.getDeclaredField("peer");
        peer.setAccessible(true);
        peer.set(window, !on ? null : Proxy.newProxyInstance(null, new Class<?>[]{peer.getType()}, (p, method, args) -> {
            Class<?> type = method.getReturnType();
            return type == boolean.class ? Boolean.FALSE : type == int.class ? (Object) 0 : null;
        }));
        assertThat(window.isShowing()).isEqualTo(on);
    }

    /** Fills the window's lane, so that what is posted from now on waits until the answer is run. */
    Runnable holdLane() throws InterruptedException {
        CountDownLatch held = new CountDownLatch(3);
        CountDownLatch go = new CountDownLatch(1);
        for (int i = 0; i < 3; i++) {
            Web3StudioTopComponent.RP.post(() -> {
                held.countDown();
                try {
                    go.await(20, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
        }
        assertThat(held.await(20, TimeUnit.SECONDS)).as("the lane is held").isTrue();
        return go::countDown;
    }

    /** The state a probe that answered leaves behind: a client, and the node's accounts. */
    void connect(String url, String... accounts) throws Exception {
        connect(url, chain, accounts);
    }

    void connect(String url, JsonRpcClient.Transport over, String... accounts) throws Exception {
        answered(0, url, over, accounts);
    }

    /** The answer of the probe before the last one. */
    void connectLate(String url, String... accounts) throws Exception {
        answered(1, url, chain, accounts);
    }

    private void answered(int behind, String url, JsonRpcClient.Transport over, String... accounts) throws Exception {
        settle(); // the probe the window made by itself has ended
        Method up = Web3StudioTopComponent.class.getDeclaredMethod("connectionUp", int.class,
                org.nmox.studio.web3.model.Network.class, JsonRpcClient.class, long.class, long.class, List.class);
        up.setAccessible(true);
        edt(() -> {
            try {
                up.invoke(window, (int) field("connectSeq") - behind, window.selectedNetwork(),
                        new JsonRpcClient(url, over), 31337L, 7L, List.of(accounts));
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        });
        settle();
    }

    Object field(String name) throws ReflectiveOperationException {
        Field f = Web3StudioTopComponent.class.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(window);
    }

    private static Object staticField(String name) throws ReflectiveOperationException {
        Field f = Web3StudioTopComponent.class.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(null);
    }

    static void flushSaves() throws Exception {
        ((SaveLane) staticField("SAVES")).flush(5, TimeUnit.SECONDS);
        SwingUtilities.invokeAndWait(() -> { });
    }

    /** On the event thread, with this fixture's person and services in the lookup. */
    void edt(Runnable gesture) throws Exception {
        SwingUtilities.invokeAndWait(() -> Lookups.executeWith(
                new ProxyLookup(Lookups.fixed(services.toArray()), Lookup.getDefault()), gesture));
    }

    /**
     * Until everything posted to the window's lane, and what that handed to
     * the event thread, is done. The lane has three places: three tasks that
     * wait for each other hold all of them only when nothing older runs.
     */
    void settle() throws Exception {
        for (int round = 0; round < 3; round++) {
            laneIdle();
            SwingUtilities.invokeAndWait(() -> { });
        }
    }

    /** Until everything posted to the window's lane is done; what that handed to the event thread may still wait. */
    static void laneIdle() {
        CyclicBarrier full = new CyclicBarrier(4);
        for (int i = 0; i < 3; i++) {
            Web3StudioTopComponent.RP.post(() -> {
                try {
                    full.await(20, TimeUnit.SECONDS);
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
        }
        try {
            full.await(20, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    String status() throws Exception {
        return ((JLabel) field("statusLabel")).getText();
    }

    // ---- the window as a person finds it ---------------------------------------------

    static <T extends Component> List<T> all(Component root, Class<T> type) {
        List<T> out = new ArrayList<>();
        if (type.isInstance(root)) {
            out.add(type.cast(root));
        }
        if (root instanceof Container c) {
            for (Component child : c.getComponents()) {
                out.addAll(all(child, type));
            }
        }
        return out;
    }

    static JButton button(Component root, String text) {
        List<JButton> found = all(root, JButton.class).stream().filter(b -> text.equals(b.getText())).toList();
        assertThat(found).as("one button that says " + text).hasSize(1);
        return found.get(0);
    }

    static <T extends Component> T named(Component root, Class<T> type, String accessibleName) {
        List<T> found = all(root, type).stream()
                .filter(c -> accessibleName.equals(c.getAccessibleContext().getAccessibleName())).toList();
        assertThat(found).as("one " + type.getSimpleName() + " named " + accessibleName).hasSize(1);
        return found.get(0);
    }

    static JTextComponent input(Component root, String accessibleName) {
        return named(root, JTextComponent.class, accessibleName);
    }

    JTable table(String accessibleName) {
        return named(window, JTable.class, accessibleName);
    }

    /** What the labels under {@code root} say, joined. */
    static String said(Component root) {
        return String.join("\n", all(root, JLabel.class).stream().map(JLabel::getText).toList());
    }

    /** Presses the button that says {@code text}, on the event thread. */
    void press(Component root, String text) throws Exception {
        edt(() -> button(root, text).doClick());
    }

    // ---- the project ---------------------------------------------------------------------

    /** The project the person has aimed at; null for none. The window hears of a new one by {@link #bind}. */
    static final class Aim implements ProjectAim {

        volatile File at;

        @Override
        public File projectDir() {
            return at;
        }

        @Override
        public void aim(File dir) {
            at = dir;
        }

        @Override
        public List<File> recentProjects() {
            return List.of();
        }

        @Override
        public void addListener(Listener listener) {
            // nothing is announced
        }

        @Override
        public void removeListener(Listener listener) {
            // nothing is announced
        }

        @Override
        public void addManifestListener(Consumer<List<Path>> listener) {
            // nothing is announced
        }

        @Override
        public void removeManifestListener(Consumer<List<Path>> listener) {
            // nothing is announced
        }
    }

    // ---- the person --------------------------------------------------------------------

    /** Answers each dialog with the next answer in the queue. One that was not expected fails the test. */
    static final class Person extends DialogDisplayer {

        final List<NotifyDescriptor> asked = new ArrayList<>();
        private final Deque<Function<NotifyDescriptor, Object>> answers = new ArrayDeque<>();

        Person then(Object answer) {
            answers.add(d -> answer);
            return this;
        }

        Person then(Function<NotifyDescriptor, Object> answer) {
            answers.add(answer);
            return this;
        }

        /** Types into an input line and presses OK. */
        Person types(String text) {
            return then(d -> {
                ((NotifyDescriptor.InputLine) d).setInputText(text);
                return NotifyDescriptor.OK_OPTION;
            });
        }

        /** Fills the form's fields by their accessible names and presses OK. */
        Person fills(Map<String, String> values) {
            return then(d -> {
                values.forEach((name, value) -> input((Component) d.getMessage(), name).setText(value));
                return NotifyDescriptor.OK_OPTION;
            });
        }

        String question(int i) {
            Object message = asked.get(i).getMessage();
            return message instanceof Component c ? said(c) + String.join("\n",
                    all(c, JTextComponent.class).stream().map(JTextComponent::getText).toList()) : String.valueOf(message);
        }

        @Override
        public Object notify(NotifyDescriptor descriptor) {
            assertThat(SwingUtilities.isEventDispatchThread()).as("a person is asked on the event thread").isTrue();
            asked.add(descriptor);
            assertThat(answers).as("a dialog nobody expected: " + descriptor.getTitle()).isNotEmpty();
            return answers.remove().apply(descriptor);
        }

        @Override
        public Dialog createDialog(DialogDescriptor descriptor) {
            throw new AssertionError("no dialog of its own is expected: " + descriptor.getTitle());
        }
    }

    // ---- the chain -----------------------------------------------------------------------

    /** Answers by method name; what it was sent is kept. A method nobody set is refused by the node. */
    static final class Chain implements JsonRpcClient.Transport {

        final List<JSONObject> requests = new CopyOnWriteArrayList<>();
        private final Map<String, Function<JSONArray, Object>> methods = new ConcurrentHashMap<>();
        private volatile CountDownLatch gate = new CountDownLatch(0);
        private volatile String held = "";
        private volatile CountDownLatch arrived = new CountDownLatch(1);

        Chain on(String method, Object result) {
            return on(method, params -> result);
        }

        Chain on(String method, Function<JSONArray, Object> result) {
            methods.put(method, result);
            return this;
        }

        /** A mined deploy or send. */
        Chain mines(String status, String contractAddress) {
            on("eth_sendTransaction", TX);
            return on("eth_getTransactionReceipt", new JSONObject().put("transactionHash", TX).put("status", status)
                    .put("contractAddress", contractAddress == null ? JSONObject.NULL : contractAddress)
                    .put("blockNumber", "0x7").put("gasUsed", "0x10"));
        }

        /** The next call of {@code method} is not answered until {@link #release()}. */
        void hold(String method) {
            arrived = new CountDownLatch(1);
            gate = new CountDownLatch(1);
            held = method;
        }

        void awaitHeld() throws InterruptedException {
            assertThat(arrived.await(10, TimeUnit.SECONDS)).as("the chain was asked " + held).isTrue();
        }

        void release() {
            held = "";
            gate.countDown();
        }

        List<JSONObject> sent(String method) {
            return requests.stream().filter(r -> method.equals(r.getString("method"))).toList();
        }

        @Override
        public String post(String url, String jsonBody) throws IOException {
            assertThat(SwingUtilities.isEventDispatchThread()).as("the chain is never asked on the event thread").isFalse();
            JSONObject request = new JSONObject(jsonBody);
            requests.add(request);
            String method = request.getString("method");
            if (method.equals(held)) {
                arrived.countDown();
                try {
                    gate.await(20, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IOException(e);
                }
            }
            Function<JSONArray, Object> answer = methods.get(method);
            JSONObject response = new JSONObject().put("jsonrpc", "2.0").put("id", 1);
            Object result = answer == null ? new Refusal(-32601, "the node has no " + method, null)
                    : answer.apply(request.optJSONArray("params"));
            if (result instanceof IOException unreachable) {
                throw unreachable;
            }
            return (result instanceof Refusal r
                    ? response.put("error", new JSONObject().put("code", r.code()).put("message", r.message()).putOpt("data", r.data()))
                    : response.put("result", result)).toString();
        }
    }

    /** The node's own error answer. */
    record Refusal(int code, String message, String data) {
    }

    /** One uint256 as a call returns it. */
    static String word(long n) {
        return "0x" + String.format("%064x", n);
    }

    /** One string as a call returns it. */
    static String text(String s) {
        StringBuilder hex = new StringBuilder();
        for (byte b : Arrays.copyOf(s.getBytes(java.nio.charset.StandardCharsets.UTF_8), 32)) {
            hex.append(String.format("%02x", b));
        }
        return "0x" + String.format("%064x", 32) + String.format("%064x", s.length()) + hex;
    }
}
