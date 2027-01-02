package org.nmox.studio.application.journey;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dialog;
import java.awt.EventQueue;
import java.awt.Graphics2D;
import java.awt.Window;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.lang.instrument.Instrumentation;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import javax.accessibility.Accessible;
import javax.accessibility.AccessibleAction;
import javax.accessibility.AccessibleContext;
import javax.accessibility.AccessibleState;
import javax.imageio.ImageIO;
import javax.swing.AbstractButton;
import javax.swing.Action;
import javax.swing.text.JTextComponent;
import jdk.jfr.consumer.RecordingStream;

/**
 * The hand inside the assembled app during a journey, loaded with
 * {@code -javaagent} and never shipped.
 *
 * <p>It presses, types, answers and says what is on the screen. It decides
 * nothing and proves nothing: what a journey claims is checked by the
 * {@link Runner}, outside. It connects OUT to the runner, so an app under a
 * journey listens for nobody.
 *
 * <p>It is written against the JDK alone and reaches the platform by name,
 * because its class loader is not a module's.
 */
public final class Agent {

    private static final long EDT_ANSWERS_WITHIN_S = 30;

    /**
     * Every process this JVM started, as the JDK itself reports them, and
     * none is too short to be seen. A start that FAILED is not among them:
     * a program that is not there leaves nothing here, which is why the
     * clone's journeys bring stand-ins.
     */
    static final List<String> STARTS = new CopyOnWriteArrayList<>();

    private Agent() {
    }

    public static void premain(String port, Instrumentation app) {
        app.redefineModule(Component.class.getModule(), Set.of(), java.util.Map.of(),
                java.util.Map.of("java.awt", Set.of(Agent.class.getModule())), Set.of(), java.util.Map.of());
        listen(); // before the product runs a line, and never closed: the stream is the evidence
        Thread t = new Thread(() -> converse(Integer.parseInt(port)), "journey-agent");
        t.setDaemon(true);
        t.start();
    }

    static RecordingStream listen() {
        RecordingStream starts = new RecordingStream();
        starts.enable("jdk.ProcessStart").withStackTrace();
        starts.onEvent("jdk.ProcessStart", e -> STARTS.add(Wire.line(List.of(
                String.valueOf(e.getLong("pid")), String.valueOf(e.getString("directory")), String.valueOf(e.getString("command")), askedBy(e)))));
        starts.startAsync();
        return starts;
    }

    private static void converse(int port) {
        try (Socket socket = new Socket(InetAddress.getLoopbackAddress(), port);
                BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                BufferedWriter out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))) {
            for (String line = in.readLine(); line != null; line = in.readLine()) {
                List<String> answer = new ArrayList<>();
                try {
                    answer.addAll(answer(Wire.fields(line)));
                    answer.add(0, "ok");
                } catch (Exception | LinkageError ex) {
                    answer.clear();
                    answer.add("no");
                    answer.add(ex instanceof Refused ? ex.getMessage() : ex.toString());
                }
                out.write(Wire.line(answer));
                out.newLine();
                out.flush();
            }
        } catch (IOException gone) {
            // the runner is gone, whatever ended it
        }
        // and nobody is left to stop this app: it does not stay behind on somebody's screen
        Runtime.getRuntime().halt(3);
    }

    /** What was asked cannot be done, in words for the journey's log. */
    private static final class Refused extends Exception {

        private static final long serialVersionUID = 1L;

        Refused(String why) {
            super(why);
        }
    }

    private static List<String> answer(List<String> ask) throws Exception {
        return switch (ask.get(0)) {
            case "pid" -> List.of(String.valueOf(ProcessHandle.current().pid()));
            case "ready" -> List.of(String.valueOf(onEdt(Agent::mainWindowShows)));
            case "starts" -> starts(File.separatorChar == '\\' ? System.getProperty("java.home") + "\\bin\\java.exe"
                    : System.getProperty("java.home") + "/bin/java", "-version"); // by path: this process's own program is the app's launcher on Windows
            case "dialogs" -> onEdt(Agent::dialogs);
            case "controls" -> onEdt(() -> controls(ask.get(1)));
            case "act" -> onEdt(() -> act(ask.get(1), ask.get(2), ask.get(3)));
            case "fill" -> onEdt(() -> fill(ask.get(1), ask.get(2), ask.get(3)));
            case "choose" -> onEdt(() -> choose(ask.get(1), ask.get(2), ask.get(3)));
            case "tick" -> onEdt(() -> tick(ask.get(1), ask.get(2), ask.get(3).equals("on")));
            case "press" -> onEdt(() -> press(ask.get(1), ask.get(2)));
            case "dismiss" -> onEdt(Agent::dismiss);
            case "enabled" -> onEdt(() -> List.of(String.valueOf(action(ask.get(1), ask.get(2)).isEnabled())));
            case "window" -> onEdt(() -> window(ask.get(1)));
            case "open" -> open(ask.get(1));
            case "status" -> onEdt(Agent::status);
            case "told" -> onEdt(Agent::told);
            case "take" -> onEdt(() -> take(ask.get(1)));
            case "folder" -> onEdt(() -> folder(new File(ask.get(1))));
            case "java" -> List.of(System.getProperty("java.home"));
            case "doubleclick" -> onEdt(() -> doubleClick(ask.get(1), ask.get(2)));
            case "jack" -> onEdt(() -> jack(ask.get(1), ask.get(2)));
            case "rows" -> onEdt(() -> rows(ask.get(1)));
            case "editor" -> onEdt(() -> editorAction(ask.get(1), ask.get(2)));
            case "type" -> onEdt(() -> type(ask.get(1), ask.get(2)));
            case "replace" -> onEdt(() -> replace(ask.get(1), ask.get(2), ask.get(3)));
            case "title" -> onEdt(() -> List.of(String.valueOf(platform("org.openide.windows.TopComponent")
                    .getMethod("getDisplayName").invoke(topComponent(ask.get(1))))));
            case "caret" -> onEdt(() -> caret(ask.get(1), Integer.parseInt(ask.get(2))));
            case "key" -> onEdt(() -> key(editor(ask.get(1)), ask.get(2)));
            case "enter" -> onEdt(() -> key(field(ask.get(1), ask.get(2)), "ENTER"));
            case "marks" -> onEdt(() -> marks(ask.get(1)));
            case "underlined" -> onEdt(() -> underlined(ask.get(1)));
            case "output" -> onEdt(Agent::output);
            case "text" -> onEdt(() -> text(ask.get(1)));
            case "picture" -> onEdt(() -> picture(new File(ask.get(1))));
            case "stands" -> stands();
            case "fail" -> fail(ask.get(1));
            case "read" -> onEdt(() -> read(ask.get(1), ask.get(2)));
            case "exit" -> exit();
            default -> throw new Refused("no such request: " + ask.get(0));
        };
    }

    // ---- threads -----------------------------------------------------

    /** Every window that is open, and what each thread is doing that is inside the product or the toolkit. Not asked on the event thread, which may be what stands. */
    private static List<String> stands() {
        List<String> out = new ArrayList<>();
        for (Window w : Window.getWindows()) {
            if (w.isShowing()) {
                out.add("open: " + w.getClass().getName() + " \"" + (w instanceof Dialog d ? d.getTitle() : w.getName()) + "\" " + w.getBounds());
            }
        }
        Thread.getAllStackTraces().forEach((thread, stack) -> {
            String all = java.util.Arrays.toString(stack);
            if (thread != Thread.currentThread() && (thread.getName().startsWith("AWT-EventQueue")
                    || all.contains("org.nmox.") || all.contains("sun.awt.shell") || all.contains("javax.swing"))) {
                out.add(thread.getName() + " " + thread.getState());
                for (int i = 0; i < Math.min(40, stack.length); i++) {
                    out.add("  at " + stack[i]);
                }
            }
        });
        return out;
    }

    /** On the event thread; one that does not answer is a finding, and its stack goes with it. */
    private static <T> T onEdt(Callable<T> work) throws Exception {
        FutureTask<T> task = new FutureTask<>(work);
        EventQueue.invokeLater(task);
        try {
            return task.get(EDT_ANSWERS_WITHIN_S, TimeUnit.SECONDS);
        } catch (TimeoutException ex) {
            StringBuilder where = new StringBuilder("the event thread did not answer in " + EDT_ANSWERS_WITHIN_S + " s:");
            Thread.getAllStackTraces().forEach((thread, stack) -> {
                if (thread.getName().startsWith("AWT-EventQueue")) {
                    for (int i = 0; i < Math.min(25, stack.length); i++) {
                        where.append("\n  at ").append(stack[i]);
                    }
                }
            });
            throw new Refused(where.toString());
        } catch (java.util.concurrent.ExecutionException ex) {
            throw ex.getCause() instanceof Exception cause ? cause : ex;
        }
    }

    // ---- what is on the screen ---------------------------------------

    private static boolean mainWindowShows() {
        for (Window w : Window.getWindows()) {
            if (w instanceof java.awt.Frame && w.isShowing() && w.getWidth() > 300) {
                return true;
            }
        }
        return false;
    }

    /** Each showing dialog: its title, its words, its buttons. */
    private static List<String> dialogs() {
        List<String> out = new ArrayList<>();
        for (Window w : Window.getWindows()) {
            if (w instanceof Dialog d && d.isShowing()) {
                List<String> words = new ArrayList<>();
                List<String> buttons = new ArrayList<>();
                components(d, c -> {
                    if (c instanceof AbstractButton b) {
                        buttons.add(b.getText());
                    } else if (c instanceof javax.swing.JLabel l && l.getText() != null) {
                        words.add(l.getText());
                    } else if (c instanceof JTextComponent t) {
                        words.add(t.getText());
                    }
                });
                out.add(Wire.line(List.of(String.valueOf(d.getTitle()), String.join(" ", words), String.join("|", buttons))));
            }
        }
        return out;
    }

    private static void components(Container root, java.util.function.Consumer<Component> each) {
        for (Component c : root.getComponents()) {
            each.accept(c);
            if (c instanceof Container inner) {
                components(inner, each);
            }
        }
    }

    /** Closes every showing dialog by its close box, which answers no question with a yes. */
    private static List<String> dismiss() {
        List<String> closed = new ArrayList<>();
        for (Window w : Window.getWindows()) {
            if (w instanceof Dialog d && d.isShowing()) {
                closed.add(String.valueOf(d.getTitle()));
                EventQueue.invokeLater(() -> d.dispatchEvent(new java.awt.event.WindowEvent(d, java.awt.event.WindowEvent.WINDOW_CLOSING)));
            }
        }
        return closed;
    }

    /** A control as a screen reader meets it. */
    private record Control(Accessible of, AccessibleContext at, String role, String name, boolean enabled, boolean acts, boolean on) {
    }

    /**
     * Where to look: {@code main}, {@code dialog:<title>}, or
     * {@code tab:<TopComponent id>}; {@code tab:<id>/<panel>} is the one
     * panel of that name in it. Only what shows is found.
     */
    private static List<Accessible> roots(String scope) throws Exception {
        List<Accessible> roots = new ArrayList<>();
        if (scope.startsWith("tab:")) {
            String[] path = scope.substring(4).split("/", 2);
            Component tc = topComponent(path[0]);
            if (!tc.isShowing()) {
                throw new Refused("the window " + path[0] + " is not showing");
            }
            if (path.length == 1) {
                roots.add((Accessible) tc);
                return roots;
            }
            components((Container) tc, c -> {
                if (c instanceof Accessible a && c instanceof javax.swing.JPanel && c.isShowing()
                        && path[1].equals(a.getAccessibleContext().getAccessibleName())) {
                    roots.add(a);
                }
            });
            if (roots.size() != 1) {
                throw new Refused(roots.size() + " panels in " + path[0] + " are named " + path[1]);
            }
            return roots;
        }
        for (Window w : Window.getWindows()) {
            boolean wanted = scope.equals("main") ? w instanceof java.awt.Frame
                    : w instanceof Dialog d && scope.equals("dialog:" + d.getTitle());
            if (wanted && w.isShowing() && w instanceof Accessible a) {
                roots.add(a);
            }
        }
        if (roots.isEmpty()) {
            throw new Refused("nothing on the screen is " + scope);
        }
        return roots;
    }

    private static List<Control> find(String scope) throws Exception {
        List<Control> found = new ArrayList<>();
        Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Accessible root : roots(scope)) {
            collect(root, 0, seen, found);
        }
        return found;
    }

    private static void collect(Accessible of, int depth, Set<Object> seen, List<Control> found) {
        AccessibleContext at = of.getAccessibleContext();
        if (at == null || depth > 60 || !seen.add(at)) {
            return;
        }
        var states = at.getAccessibleStateSet();
        AccessibleAction action = at.getAccessibleAction();
        boolean acts = action != null && action.getAccessibleActionCount() > 0;
        if (at.getAccessibleName() != null || acts) {
            found.add(new Control(of, at, String.valueOf(at.getAccessibleRole().toDisplayString(java.util.Locale.ROOT)),
                    String.valueOf(at.getAccessibleName()), states == null || states.contains(AccessibleState.ENABLED), acts,
                    states != null && states.contains(AccessibleState.CHECKED)));
        }
        for (int i = 0; i < at.getAccessibleChildrenCount(); i++) {
            Accessible child = at.getAccessibleChild(i);
            if (child instanceof Component c && !c.isVisible()) {
                continue; // a hidden tab or card: nobody can press what is in it
            }
            if (child != null) {
                collect(child, depth + 1, seen, found);
            }
        }
    }

    /** Each control as {role, name, enabled or disabled, "acts" or nothing, "on" or nothing, its description}. */
    private static List<String> controls(String scope) throws Exception {
        List<String> out = new ArrayList<>();
        for (Control c : find(scope)) {
            out.add(Wire.line(List.of(c.role(), c.name(), c.enabled() ? "enabled" : "disabled", c.acts() ? "acts" : "",
                    c.on() ? "on" : "", String.valueOf(c.at().getAccessibleDescription()))));
        }
        return out;
    }

    /** What stands in the text with that name, nothing while there is none. */
    private static List<String> read(String scope, String name) throws Exception {
        return find(scope).stream().filter(c -> c.name().equals(name) && c.of() instanceof JTextComponent)
                .map(c -> ((JTextComponent) c.of()).getText()).toList();
    }

    /** Presses the one control of that role and name. None, two, or a disabled one is a refusal, never a guess. */
    private static List<String> act(String scope, String role, String name) throws Exception {
        List<Control> hits = find(scope).stream()
                .filter(c -> c.role().equals(role) && c.name().equals(name)).toList();
        if (hits.size() != 1) {
            throw new Refused(hits.size() + " controls are a " + role + " named \"" + name + "\" in " + scope);
        }
        if (!hits.get(0).enabled()) {
            throw new Refused("the " + role + " \"" + name + "\" is disabled");
        }
        if (role.equals("page tab")) {
            AccessibleContext tab = hits.get(0).at();
            tab.getAccessibleParent().getAccessibleContext().getAccessibleSelection().addAccessibleSelection(tab.getAccessibleIndexInParent());
            return List.of();
        }
        // later, not now: a press may open a modal dialog, and the runner has to hear back first
        if (hits.get(0).acts()) {
            AccessibleAction action = hits.get(0).at().getAccessibleAction();
            EventQueue.invokeLater(() -> action.doAccessibleAction(0));
        } else if (hits.get(0).of() instanceof Component painted) {
            // the rack's switches name themselves and offer no action (ledger 157): the mouse, then
            mouse(painted, painted.getWidth() / 2, painted.getHeight() / 2, 1);
        } else {
            throw new Refused("the " + role + " \"" + name + "\" can be neither pressed nor clicked");
        }
        return List.of();
    }

    /** Writes into the one text field of that name. */
    private static List<String> fill(String scope, String name, String text) throws Exception {
        field(scope, name).setText(text);
        return List.of();
    }

    private static JTextComponent field(String scope, String name) throws Exception {
        List<Control> hits = find(scope).stream().filter(c -> c.of() instanceof JTextComponent && c.name().equals(name)).toList();
        if (hits.size() != 1) {
            throw new Refused(hits.size() + " fields are named \"" + name + "\" in " + scope);
        }
        return (JTextComponent) hits.get(0).of();
    }

    /** Selects the one row of the list of that name whose words begin so, as a click on it does. */
    private static List<String> choose(String scope, String name, String row) throws Exception {
        List<Control> boxes = find(scope).stream().filter(c -> c.of() instanceof javax.swing.JComboBox<?> && c.name().equals(name)).toList();
        if (boxes.size() == 1) {
            javax.swing.JComboBox<?> box = (javax.swing.JComboBox<?>) boxes.get(0).of();
            for (int i = 0; i < box.getItemCount(); i++) {
                if (box.isEnabled() && row.equals(box.getItemAt(i))) {
                    box.setSelectedIndex(i);
                    return List.of();
                }
            }
            throw new Refused("nothing in " + name + " reads \"" + row + "\", or it is disabled");
        }
        List<Control> hits = find(scope).stream().filter(c -> c.of() instanceof javax.swing.JList<?> && c.name().equals(name)).toList();
        if (hits.size() != 1) {
            throw new Refused(hits.size() + " lists are named \"" + name + "\" in " + scope);
        }
        javax.swing.JList<?> list = (javax.swing.JList<?>) hits.get(0).of();
        List<Integer> rows = new ArrayList<>();
        for (int i = 0; i < list.getModel().getSize(); i++) {
            String shown = drawn(list, i).replaceAll("<[^>]*>", " ").strip();
            if (shown.equals(row) || shown.startsWith(row + "  ")) {
                rows.add(i);
            }
        }
        if (rows.size() != 1 || !list.isEnabled()) {
            throw new Refused(rows.size() + " rows of " + name + " read \"" + row + "\", in a list that is " + (list.isEnabled() ? "enabled" : "disabled"));
        }
        list.ensureIndexIsVisible(rows.get(0));
        list.setSelectedIndex(rows.get(0));
        return List.of();
    }

    private static <T> String drawn(javax.swing.JList<T> list, int row) {
        Component cell = list.getCellRenderer().getListCellRendererComponent(list, list.getModel().getElementAt(row), row, false, false);
        return cell instanceof javax.swing.JLabel label ? String.valueOf(label.getText()) : "";
    }

    /** Sets the box of the one row that shows that text, in the one table there. */
    private static List<String> tick(String scope, String shown, boolean on) throws Exception {
        List<String> seen = new ArrayList<>();
        for (Accessible root : roots(scope)) {
            List<javax.swing.JTable> tables = new ArrayList<>();
            components((Container) root, c -> {
                if (c instanceof javax.swing.JTable t && t.isShowing()) {
                    tables.add(t);
                }
            });
            for (javax.swing.JTable table : tables) {
                for (int row = 0; row < table.getRowCount(); row++) {
                    for (int column = 0; column < table.getColumnCount(); column++) {
                        Component cell = table.prepareRenderer(table.getCellRenderer(row, column), row, column);
                        String text = cell instanceof javax.swing.JLabel label ? String.valueOf(label.getText()) : String.valueOf(table.getValueAt(row, column));
                        seen.add(text);
                        if (text.contains(shown)) {
                            table.setRowSelectionInterval(row, row);
                            for (int box = 0; box < table.getColumnCount(); box++) {
                                if (table.getValueAt(row, box) instanceof Boolean && table.isCellEditable(row, box)) {
                                    if (!table.getValueAt(row, box).equals(on)) {
                                        table.setValueAt(on, row, box);
                                    }
                                    return List.of();
                                }
                            }
                            throw new Refused("the row \"" + shown + "\" has no box to tick");
                        }
                    }
                }
            }
        }
        throw new Refused("no table in " + scope + " shows \"" + shown + "\", only " + seen);
    }

    /** Clicks a jack on the rear of a racked device, by the names both carry on the panel. */
    private static List<String> jack(String title, String label) throws Exception {
        List<Component> devices = new ArrayList<>();
        components((Container) topComponent("RackTopComponent"), c -> {
            if (c.isShowing() && deviceTitle(c).equals(title)) {
                devices.add(c);
            }
        });
        List<String> seen = new ArrayList<>();
        for (Component device : devices) {
            for (Object port : (List<?>) device.getClass().getMethod("getPorts").invoke(device)) {
                String name = String.valueOf(port.getClass().getMethod("getLabel").invoke(port));
                seen.add(name);
                if (name.equals(label)) {
                    mouse(device, (int) port.getClass().getMethod("getX").invoke(port), (int) port.getClass().getMethod("getY").invoke(port), 1);
                    return List.of();
                }
            }
        }
        throw new Refused(devices.size() + " devices are called " + title + ", with the jacks " + seen);
    }

    private static String deviceTitle(Component c) {
        try {
            c.getClass().getMethod("getPorts");
            return String.valueOf(c.getClass().getMethod("getTitle").invoke(c));
        } catch (ReflectiveOperationException noDevice) {
            return "";
        }
    }

    private static void mouse(Component on, int x, int y, int clicks) {
        // it comes over it first: the Options window's categories take no click from a mouse that never did
        for (int id : new int[]{java.awt.event.MouseEvent.MOUSE_ENTERED, java.awt.event.MouseEvent.MOUSE_PRESSED, java.awt.event.MouseEvent.MOUSE_RELEASED,
            java.awt.event.MouseEvent.MOUSE_CLICKED}) {
            java.awt.event.MouseEvent event = new java.awt.event.MouseEvent(on, id, System.currentTimeMillis(),
                    java.awt.event.InputEvent.BUTTON1_DOWN_MASK, x, y, clicks, false, java.awt.event.MouseEvent.BUTTON1);
            EventQueue.invokeLater(() -> on.dispatchEvent(event));
        }
    }

    // ---- the platform, by name ---------------------------------------

    private static Class<?> platform(String name) throws ClassNotFoundException {
        // the event thread's context loader sees every module
        return Class.forName(name, true, Thread.currentThread().getContextClassLoader());
    }

    private static Component topComponent(String id) throws Exception {
        Object windows = platform("org.openide.windows.WindowManager").getMethod("getDefault").invoke(null);
        Object tc = platform("org.openide.windows.WindowManager").getMethod("findTopComponent", String.class).invoke(windows, id);
        if (tc == null) {
            throw new Refused("the product has no window " + id);
        }
        return (Component) tc;
    }

    private static Action action(String category, String id) throws Exception {
        Object action = platform("org.openide.awt.Actions").getMethod("forID", String.class, String.class).invoke(null, category, id);
        if (action == null) {
            throw new Refused("the product has no action " + category + "/" + id);
        }
        return (Action) action;
    }

    /** What a menu row, a toolbar button or a chord bound to that action does. */
    private static List<String> press(String category, String id) throws Exception {
        Action action = action(category, id);
        if (!action.isEnabled()) {
            throw new Refused("the action " + id + " is disabled");
        }
        EventQueue.invokeLater(() -> action.actionPerformed(
                new java.awt.event.ActionEvent(Agent.class, java.awt.event.ActionEvent.ACTION_PERFORMED, "journey")));
        return List.of();
    }

    /** The status line, where the product says why it did not. */
    private static List<String> status() throws Exception {
        Object line = platform("org.openide.awt.StatusDisplayer").getMethod("getDefault").invoke(null);
        return List.of(String.valueOf(platform("org.openide.awt.StatusDisplayer").getMethod("getStatusText").invoke(line)));
    }

    private static List<String> window(String id) throws Exception {
        Component tc = topComponent(id);
        platform("org.openide.windows.TopComponent").getMethod("open").invoke(tc);
        platform("org.openide.windows.TopComponent").getMethod("requestActive").invoke(tc);
        return List.of();
    }

    /** A double click on the file in a tree: its loader's own open. */
    private static List<String> open(String path) throws Exception {
        Object[] cookie = new Object[1];
        onEdt(() -> {
            Object file = platform("org.openide.filesystems.FileUtil").getMethod("toFileObject", File.class).invoke(null, new File(path));
            if (file == null) {
                throw new Refused("the platform sees no file " + path);
            }
            Object data = platform("org.openide.loaders.DataObject")
                    .getMethod("find", platform("org.openide.filesystems.FileObject")).invoke(null, file);
            Object lookup = platform("org.openide.util.Lookup$Provider").getMethod("getLookup").invoke(data);
            Class<?> openCookie = platform("org.netbeans.api.actions.Openable");
            cookie[0] = platform("org.openide.util.Lookup").getMethod("lookup", Class.class).invoke(lookup, openCookie);
            if (cookie[0] == null) {
                throw new Refused("nothing opens " + path);
            }
            openCookie.getMethod("open").invoke(cookie[0]);
            return null;
        });
        return List.of();
    }

    /** The open editor of the file whose name is the document's title. */
    private static JTextComponent editor(String fileName) throws Exception {
        List<JTextComponent> hits = new ArrayList<>();
        for (Window w : Window.getWindows()) {
            if (w.isShowing()) {
                components(w, c -> {
                    if (c instanceof javax.swing.JEditorPane pane && pane.isShowing()) {
                        Object source = pane.getDocument().getProperty(javax.swing.text.Document.StreamDescriptionProperty);
                        if (source != null && names(source.toString(), fileName)) {
                            hits.add(pane);
                        }
                    }
                });
            }
        }
        if (hits.size() != 1) {
            throw new Refused(hits.size() + " open editors show " + fileName);
        }
        return hits.get(0);
    }

    /** A journey writes {@code src/main.rs}; the platform names the file by its path, with a backslash on Windows. */
    static boolean names(String document, String fileName) {
        return document.replace('\\', '/').contains(fileName);
    }

    /** A double click on the one tree row of that text, at the row, as the mouse gives it. */
    private static List<String> doubleClick(String scope, String row) throws Exception {
        List<javax.swing.JTree> trees = new ArrayList<>();
        for (Accessible root : roots(scope)) {
            components((Container) root, c -> {
                if (c instanceof javax.swing.JTree t && t.isShowing()) {
                    trees.add(t);
                }
            });
        }
        for (javax.swing.JTree tree : trees) {
            for (int i = 0; i < tree.getRowCount(); i++) {
                tree.expandRow(i);
                Component drawn = tree.getCellRenderer().getTreeCellRendererComponent(tree,
                        tree.getPathForRow(i).getLastPathComponent(), false, false, false, i, false);
                String shown = drawn.getAccessibleContext() == null ? null : drawn.getAccessibleContext().getAccessibleName();
                if (row.equals(shown)) {
                    java.awt.Rectangle at = tree.getRowBounds(i);
                    tree.setSelectionRow(i);
                    mouse(tree, at.x + 4, at.y + at.height / 2, 2);
                    return List.of();
                }
            }
        }
        List<javax.swing.JList<?>> lists = new ArrayList<>();
        for (Accessible root : roots(scope)) {
            components((Container) root, c -> {
                if (c instanceof javax.swing.JList<?> l && l.isShowing()) {
                    lists.add(l);
                }
            });
        }
        for (javax.swing.JList<?> list : lists) {
            for (int i = 0; i < list.getModel().getSize(); i++) {
                if (rowName(list, i).startsWith(row)) {
                    list.ensureIndexIsVisible(i);
                    list.setSelectedIndex(i);
                    java.awt.Rectangle at = list.getCellBounds(i, i);
                    mouse(list, at.x + at.width / 2, at.y + at.height / 2, 2);
                    return List.of();
                }
            }
        }
        throw new Refused("no tree and no list in " + scope + " shows a row \"" + row + "\"");
    }

    /** The rows of every list in the scope, by the names a screen reader gives them. */
    private static List<String> rows(String scope) throws Exception {
        List<String> rows = new ArrayList<>();
        for (Accessible root : roots(scope)) {
            components((Container) root, c -> {
                if (c instanceof javax.swing.JList<?> list && list.isShowing()) {
                    for (int i = 0; i < list.getModel().getSize(); i++) {
                        rows.add(rowName(list, i));
                    }
                }
            });
        }
        return rows;
    }

    @SuppressWarnings("unchecked")
    private static String rowName(javax.swing.JList<?> list, int i) {
        Component row = ((javax.swing.ListCellRenderer<Object>) list.getCellRenderer()).getListCellRendererComponent(
                (javax.swing.JList<Object>) list, list.getModel().getElementAt(i), i, false, false);
        String name = row.getAccessibleContext() == null ? null : row.getAccessibleContext().getAccessibleName();
        return name == null ? "" : name;
    }

    /** An action of the file's own editor, by the name its context menu and its chord know it by. */
    private static List<String> editorAction(String fileName, String name) throws Exception {
        JTextComponent pane = editor(fileName);
        pane.requestFocusInWindow();
        for (Action a : ((javax.swing.JEditorPane) pane).getEditorKit().getActions()) {
            if (name.equals(a.getValue(Action.NAME))) {
                EventQueue.invokeLater(() -> a.actionPerformed(
                        new java.awt.event.ActionEvent(pane, java.awt.event.ActionEvent.ACTION_PERFORMED, name)));
                return List.of();
            }
        }
        throw new Refused("the editor of " + fileName + " has no action " + name);
    }

    /** Types at the end of the file, where nothing completes or closes what is typed. */
    private static List<String> type(String fileName, String text) throws Exception {
        JTextComponent pane = editor(fileName);
        pane.requestFocusInWindow();
        pane.setCaretPosition(pane.getDocument().getLength());
        pane.getDocument().insertString(pane.getDocument().getLength(), text, null);
        return List.of();
    }

    /** Types over the one place in the file that says {@code old}. */
    private static List<String> replace(String fileName, String old, String text) throws Exception {
        JTextComponent pane = editor(fileName);
        int at = pane.getDocument().getText(0, pane.getDocument().getLength()).indexOf(old);
        if (at < 0) {
            throw new Refused(fileName + " does not say " + old);
        }
        pane.requestFocusInWindow();
        pane.select(at, at + old.length());
        pane.replaceSelection(text);
        return List.of();
    }

    /** Puts the caret at the start of a line, counted from one, as a click beside it does. */
    private static List<String> caret(String fileName, int line) throws Exception {
        JTextComponent pane = editor(fileName);
        Class<?> window = platform("org.openide.windows.TopComponent");
        window.getMethod("requestActive").invoke(javax.swing.SwingUtilities.getAncestorOfClass(window, pane));
        pane.requestFocusInWindow();
        focused(pane);
        pane.setCaretPosition(pane.getDocument().getDefaultRootElement().getElement(line - 1).getStartOffset());
        return List.of();
    }

    /**
     * Presses a key in the editor of that file. The keymap decides what it
     * means, as for a person: {@code dispatchEvent} hands a key to the
     * platform's own dispatchers before the editor sees it.
     */
    private static List<String> key(JTextComponent pane, String stroke) throws Exception {
        focused(pane);
        javax.swing.KeyStroke key = javax.swing.KeyStroke.getKeyStroke(stroke);
        for (int id : new int[]{java.awt.event.KeyEvent.KEY_PRESSED, java.awt.event.KeyEvent.KEY_RELEASED}) {
            // later, not now: what the key starts may open a modal dialog
            EventQueue.invokeLater(() -> pane.dispatchEvent(new java.awt.event.KeyEvent(pane, id, System.currentTimeMillis(),
                    key.getModifiers(), key.getKeyCode(), java.awt.event.KeyEvent.CHAR_UNDEFINED)));
        }
        return List.of();
    }

    /**
     * An app behind somebody's other windows is given no focus, and the
     * debugger's actions ask who has it. The window is not brought forward:
     * the JDK's own keeper of the focus is told, and the editor hears what a
     * click would tell it. Where the app is in front this does nothing.
     */
    private static void focused(Component component) throws ReflectiveOperationException {
        if (component.isFocusOwner()) {
            return;
        }
        java.lang.reflect.Method owner = java.awt.KeyboardFocusManager.class.getDeclaredMethod("setGlobalFocusOwner", Component.class);
        owner.setAccessible(true);
        owner.invoke(java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager(), component);
        java.awt.event.FocusEvent gained = new java.awt.event.FocusEvent(component, java.awt.event.FocusEvent.FOCUS_GAINED);
        for (java.awt.event.FocusListener listener : component.getFocusListeners()) {
            listener.focusGained(gained);
        }
    }

    /** What the editor's margin shows of the file: {line, kind of mark, its words}, a breakpoint, a paused line, an error. */
    private static List<String> marks(String fileName) throws Exception {
        javax.swing.text.Document document = editor(fileName).getDocument();
        Object annotations = document.getClass().getMethod("getAnnotations").invoke(document);
        Class<?> type = platform("org.netbeans.editor.Annotations");
        List<String> out = new ArrayList<>();
        int lines = document.getDefaultRootElement().getElementCount();
        for (int line = 0; line < lines; line++) {
            List<Object> here = new ArrayList<>();
            Object active = type.getMethod("getActiveAnnotation", int.class).invoke(annotations, line);
            if (active != null) {
                here.add(active);
            }
            Object[] behind = (Object[]) type.getMethod("getPassiveAnnotationsForLine", int.class).invoke(annotations, line);
            if (behind != null) {
                here.addAll(List.of(behind));
            }
            for (Object mark : here) {
                Class<?> described = platform("org.netbeans.editor.AnnotationDesc");
                out.add(Wire.line(List.of(String.valueOf(line + 1), String.valueOf(described.getMethod("getAnnotationType").invoke(mark)),
                        String.valueOf(described.getMethod("getShortDescription").invoke(mark)))));
            }
        }
        return out;
    }

    /** Each stretch of the file that the editor draws a wavy line under, as {line, its text}: read off what the view paints from. */
    private static List<String> underlined(String fileName) throws Exception {
        JTextComponent pane = editor(fileName);
        Class<?> managers = platform("org.netbeans.modules.editor.lib2.highlighting.HighlightingManager");
        Class<?> containers = platform("org.netbeans.spi.editor.highlighting.HighlightsContainer");
        Class<?> sequences = platform("org.netbeans.spi.editor.highlighting.HighlightsSequence");
        Object wave = platform("org.netbeans.api.editor.settings.EditorStyleConstants").getField("WaveUnderlineColor").get(null);
        Object manager = managers.getMethod("getInstance", JTextComponent.class).invoke(null, pane);
        int length = pane.getDocument().getLength();
        java.util.Set<String> out = new java.util.LinkedHashSet<>();
        for (String half : List.of("getBottomHighlights", "getTopHighlights")) {
            Object all = containers.getMethod("getHighlights", int.class, int.class).invoke(managers.getMethod(half).invoke(manager), 0, length);
            while ((Boolean) sequences.getMethod("moveNext").invoke(all)) {
                var looks = (javax.swing.text.AttributeSet) sequences.getMethod("getAttributes").invoke(all);
                if (looks != null && looks.getAttribute(wave) != null) {
                    int start = (Integer) sequences.getMethod("getStartOffset").invoke(all);
                    int end = Math.min(length, (Integer) sequences.getMethod("getEndOffset").invoke(all));
                    out.add(Wire.line(List.of(String.valueOf(pane.getDocument().getDefaultRootElement().getElementIndex(start) + 1),
                            pane.getDocument().getText(start, Math.max(0, end - start)))));
                }
            }
        }
        return List.copyOf(out);
    }

    /** Picks a folder in the one file chooser that is open, as its Open button does. */
    private static List<String> folder(File folder) throws Exception {
        List<javax.swing.JFileChooser> open = new ArrayList<>();
        for (Window w : Window.getWindows()) {
            if (w.isShowing()) {
                components(w, c -> {
                    if (c instanceof javax.swing.JFileChooser chooser) {
                        open.add(chooser);
                    }
                });
            }
        }
        if (open.size() != 1) {
            throw new Refused(open.size() + " file choosers are open");
        }
        open.get(0).setSelectedFile(folder);
        EventQueue.invokeLater(open.get(0)::approveSelection);
        return List.of();
    }

    /** An error that nobody catches, on the event thread, out of a class of ours. */
    private static List<String> fail(String words) {
        EventQueue.invokeLater(() -> {
            throw new IllegalStateException(words);
        });
        return List.of();
    }

    /** Clicks what a notification offers; its title says which. */
    private static List<String> take(String title) throws Exception {
        List<AbstractButton> offers = new ArrayList<>();
        for (Object one : notifications()) {
            Container balloon = (Container) one.getClass().getMethod("getBalloonComp").invoke(one);
            if (title.equals(one.getClass().getMethod("getTitle").invoke(one)) && balloon != null) {
                components(balloon, c -> {
                    if (c instanceof AbstractButton b && b.getText() != null && !b.getText().isBlank()) {
                        offers.add(b);
                    }
                });
            }
        }
        if (offers.size() != 1) {
            throw new Refused(offers.size() + " things to click in the notification \"" + title + "\"");
        }
        EventQueue.invokeLater(offers.get(0)::doClick);
        return List.of();
    }

    private static List<?> notifications() throws Exception {
        Class<?> centre = platform("org.netbeans.modules.notifications.center.NotificationCenterManager");
        java.lang.reflect.Method all = centre.getDeclaredMethod("getFilteredNotifications");
        all.setAccessible(true);
        return (List<?>) all.invoke(centre.getMethod("getInstance").invoke(null));
    }

    /** The notifications the app holds, as {title, words}: a balloon is gone after a while, and its window is not always open. */
    private static List<String> told() throws Exception {
        List<String> out = new ArrayList<>();
        for (Object one : notifications()) {
            List<String> words = new ArrayList<>();
            // a notification of the platform's own may have a title and no balloon
            Container balloon = (Container) one.getClass().getMethod("getBalloonComp").invoke(one);
            components(balloon == null ? new Container() : balloon, c -> {
                if (c instanceof javax.swing.JLabel l && l.getText() != null) {
                    words.add(l.getText());
                } else if (c instanceof AbstractButton b) {
                    words.add(b.getText());
                } else if (c instanceof JTextComponent t) {
                    words.add(t.getText());
                }
            });
            out.add(Wire.line(List.of((String) one.getClass().getMethod("getTitle").invoke(one), String.join(" ", words))));
        }
        return out;
    }

    /** What stands in the Output window, whichever run's tab is in front. */
    private static List<String> output() throws Exception {
        List<String> out = new ArrayList<>();
        components((Container) topComponent("output"), c -> {
            if (c instanceof JTextComponent t && t.isShowing()) {
                out.add(t.getText());
            }
        });
        return out;
    }

    private static List<String> text(String fileName) throws Exception {
        return List.of(editor(fileName).getText());
    }

    // ---- evidence ----------------------------------------------------

    /** The classes on the stack of a start, from the start outwards and without the JDK's own, separated by spaces. */
    private static String askedBy(jdk.jfr.consumer.RecordedEvent start) {
        if (start.getStackTrace() == null) {
            return "";
        }
        return start.getStackTrace().getFrames().stream().map(f -> f.getMethod().getType().getName().replaceFirst("\\$.*", ""))
                .filter(name -> !name.matches("(?:java|javax|jdk|sun|com\\.sun)\\..*")).distinct().collect(java.util.stream.Collectors.joining(" "));
    }

    /**
     * Every start heard so far. The agent starts a process itself and
     * answers once it has heard that one: what was started before is then
     * in the list too, and a list that is empty means that nothing was
     * started, not that nobody listened. Its own process is gone by then:
     * whoever asks next what still runs beneath the app would find it, and
     * did (Windows, the night of 2026-12-29).
     */
    static List<String> starts(String... program) throws Exception {
        int before = STARTS.size(); // a number can be given out again: only what is heard from here on can be this start
        Process own = new ProcessBuilder(program).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        String mark = String.valueOf(own.pid());
        try {
            for (int i = 0; i < 400; i++) {
                if (STARTS.stream().skip(before).anyMatch(s -> Wire.fields(s).get(0).equals(mark))) {
                    return STARTS.stream().filter(s -> !Wire.fields(s).get(3).equals(Agent.class.getName())).toList();
                }
                Thread.sleep(50);
            }
            throw new Refused("the census did not hear the agent's own start");
        } finally {
            own.destroyForcibly().waitFor();
        }
    }

    /** Every showing window, painted by Swing itself: no screen permission is needed. */
    private static List<String> picture(File prefix) throws IOException {
        int n = 0;
        for (Window w : Window.getWindows()) {
            if (w.isShowing() && w.getWidth() > 0 && w.getHeight() > 0) {
                BufferedImage image = new BufferedImage(w.getWidth(), w.getHeight(), BufferedImage.TYPE_INT_RGB);
                Graphics2D g = image.createGraphics();
                w.paint(g);
                g.dispose();
                ImageIO.write(image, "png", new File(prefix.getPath() + "-" + (n++) + ".png"));
            }
        }
        return List.of(String.valueOf(n));
    }

    private static List<String> exit() {
        EventQueue.invokeLater(() -> {
            try {
                Object cycle = platform("org.openide.LifecycleManager").getMethod("getDefault").invoke(null);
                platform("org.openide.LifecycleManager").getMethod("exit").invoke(cycle);
            } catch (ReflectiveOperationException ex) {
                ex.printStackTrace();
            }
        });
        return List.of();
    }
}
