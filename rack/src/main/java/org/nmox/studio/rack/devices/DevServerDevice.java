package org.nmox.studio.rack.devices;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.nmox.studio.core.http.LoopbackUrls;
import org.nmox.studio.rack.engine.PortBusy;
import org.nmox.studio.rack.model.Port;
import org.nmox.studio.rack.model.Signal;
import org.nmox.studio.rack.model.SignalType;
import org.nmox.studio.rack.service.ServingRegistry;
import org.nmox.studio.rack.ui.controls.Knob;
import org.nmox.studio.rack.ui.controls.Led;
import org.nmox.studio.rack.ui.controls.RackButton;
import org.nmox.studio.rack.ui.controls.RackStyle;
import org.openide.util.RequestProcessor;

/**
 * SURGE Dev Server: starts and stops the local development server.
 * While the server lives, the RUNNING gate is high; the READY trigger
 * fires once the server has printed its address, and URL emits that address
 * just before - patch both into SCOPE Browser Link to open it. A server that
 * prints none is asked at the chosen port.
 */
public class DevServerDevice extends CommandDevice {

    private static final String[] SERVERS = {"auto", "vite", "http-server", "serve"};
    private static final String[] PORTS = {"3000", "4200", "5173", "8000", "8080", "9000"};

    private final Knob serverKnob;
    private final Knob portKnob;
    private final Led liveLed;

    /** Asks whether the chosen port answers, for a server that prints no address. */
    private static final RequestProcessor PORT_ASKED = new RequestProcessor("SURGE port", 2, true);
    /** How long a server has to print its address before its port is asked, and how often it is asked then. */
    static int printsWithin = 4000;
    static int askedEvery = 1000;
    /** When nobody is asked any more: what opens the port so late is not this run's. */
    static int askedFor = 180_000;
    /** The port this run named in its output, 0 while it has named none. It is asked instead of the chosen one. */
    private volatile int named;
    /** The chosen port that did not answer before this run: what answers there since may be the run's own. */
    private volatile int ours;
    /** Whether this run has said that its port is in use. */
    private volatile boolean busy;
    /** The run the port is asked for; the next start, and the end of this one, make it another. */
    private final AtomicInteger asking = new AtomicInteger();

    public DevServerDevice() {
        super("dev-server", "SURGE", "DEV SERVER", new Color(64, 156, 255), 2);

        RackButton start = place(new RackButton("START", RackStyle.GO), RackStyle.TRANSPORT_X, 52);
        start.setCommandPreview(this::commandPreview);
        RackButton stop = place(new RackButton("STOP", RackStyle.STOP), RackStyle.TRANSPORT_STOP_X, 52);
        serverKnob = place(new Knob("SERVER", SERVERS, 0), 180, 40);
        portKnob = place(new Knob("PORT", PORTS, 2), 254, 40);
        liveLed = place(new Led("LIVE", new Color(64, 200, 255)), 330, 58);

        start.addActionListener(e -> primaryAction());
        stop.addActionListener(e -> shutdown());

        addInPort("stop", "STOP", SignalType.TRIGGER);
        addInPort("enable", "ENABLE", SignalType.GATE);
        addOutPort("running", "RUNNING", SignalType.GATE);
        addOutPort("ready", "READY", SignalType.TRIGGER);
        addOutPort("url", "URL", SignalType.DATA);

        param("server", serverKnob);
        param("port", portKnob);
    }

    /** Static servers (http-server, serve) happily serve plain folders. */
    @Override
    protected boolean requiresProjectManifest() {
        String server = serverKnob.getSelectedOption();
        return !"http-server".equals(server) && !"serve".equals(server);
    }

    private String port() {
        return PORTS[portKnob.getSelectedIndex()];
    }

    @Override
    protected void primaryAction() {
        askLater(Integer.parseInt(port()));
        if (launch(buildCommand())) {
            emit("running", Signal.gate(true));
            onEdt(() -> liveLed.setBlinking(true));
        } else {
            asking.incrementAndGet();
        }
    }

    /** Before the start: a port that answers already is somebody else's server and will not be asked, if it is not this device's last run. */
    void askLater(int port) {
        int run = asking.incrementAndGet();
        named = 0;
        busy = false;
        boolean again = isLive() && ours == port;
        PORT_ASKED.execute(() -> {
            boolean free = again || !LoopbackUrls.answers(port);
            ours = free ? port : 0;
            if (free) {
                ask(run, port);
            }
        });
    }

    /** A server that prints no address is at that port, if it answers; it is given time to print one first. */
    private void ask(int run, int port) {
        long end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(askedFor);
        PORT_ASKED.schedule(() -> askAgain(run, port, end), printsWithin, TimeUnit.MILLISECONDS);
    }

    private void askAgain(int run, int port, long end) {
        if (run != asking.get() || announcedUrl() != null || isDisposed() || named != 0 && named != port || System.nanoTime() - end > 0) {
            return;
        }
        if (LoopbackUrls.answers(port)) {
            live("http://localhost:" + port);
        } else {
            PORT_ASKED.schedule(() -> askAgain(run, port, end), askedEvery, TimeUnit.MILLISECONDS);
        }
    }

    private static final Pattern NAMES_ITS_PORT = Pattern.compile(
            "(?i)\\b(?:listening|running|started|serving|ready|available)\\b[^\\d]{0,60}?(?:\\bon |\\bport[ =:]{1,2}|:)(\\d{4,5})(?![\\w.:-])");

    /** The port a server says it is at without an address one can open, as in "listening on 4567"; 0 for any other line. */
    static int namedPort(String line) {
        if (line.contains("ws://") || line.toLowerCase(Locale.ROOT).contains("debugger")) {
            return 0; // Node's inspector says it in the same words
        }
        Matcher m = NAMES_ITS_PORT.matcher(line.replaceAll("\\b\\d{1,3}(?:\\.\\d{1,3}){3}\\b", "host"));
        int port = m.find() ? Integer.parseInt(m.group(1)) : 0;
        return port <= 65535 ? port : 0;
    }

    /** Once for each address: URL and READY, one home (CommandDevice), and only now is it open to a cable. */
    private void live(String url) {
        if (announceServing(url, ServingRegistry.Kind.WEB)) {
            onEdt(() -> {
                liveLed.setBlinking(false);
                liveLed.setOn(true);
                statusLcd.setText("UP  " + url);
            });
        }
    }

    private void shutdown() {
        stopByUser();
    }

    /** AUTO resolves to the project's dev/start script, else vite, else a static server. */
    private String effectiveServer() {
        String server = serverKnob.getSelectedOption();
        if (!"auto".equals(server)) {
            return server;
        }
        if (ProjectInspector.hasScript(projectDir(), "dev")
                || ProjectInspector.hasScript(projectDir(), "start")) {
            return "npm-script";
        }
        if (ProjectInspector.firstDependency(projectDir(), "vite") != null) {
            return "vite";
        }
        return "http-server";
    }

    /** npm speaks from the package.json directory, monorepo or not. */
    @Override
    protected java.io.File commandDir() {
        return ProjectInspector.kindDir(projectDir(), ProjectInspector.ProjectKind.NODE);
    }

    @Override
    protected List<String> buildCommand() {
        List<String> cmd = new ArrayList<>();
        switch (effectiveServer()) {
            case "vite" -> cmd.addAll(List.of("npx", "vite", "--port", port()));
            case "http-server" -> cmd.addAll(List.of("npx", "http-server", "-p", port()));
            case "serve" -> cmd.addAll(List.of("npx", "serve", "-l", port()));
            // npm, pnpm and yarn all know "run"; the project says which of them is its own
            default -> cmd.addAll(List.of(ProjectInspector.nodePackageManager(projectDir()), "run",
                    ProjectInspector.hasScript(projectDir(), "dev") ? "dev" : "start"));
        }
        return cmd;
    }

    @Override
    protected void onLine(String line) {
        // the most common real-world serve failure deserves a real answer
        if (line.contains("EADDRINUSE") || line.toLowerCase(Locale.ROOT).contains("address already in use")) {
            int taken = PortBusy.portIn(line);
            if (taken == 0 && busy) {
                return; // Node says it again without the number, and the number was said
            }
            busy = true;
            // a script of the project's own has its own port, which the knob does not change (3.24.33)
            boolean dialled = taken == 0 || taken == Integer.parseInt(port());
            onEdt(() -> {
                statusLcd.setTextColor(new Color(255, 90, 80));
                statusLcd.setText(dialled ? "PORT " + port() + " IN USE — DIAL ANOTHER OR STOP THE OTHER SERVER"
                        : "PORT " + taken + " IN USE — STOP THE OTHER PROGRAM, THEN START");
            });
            return;
        }
        // The address the server itself prints, and no guess (3.24.29). The first
        // line was taken for the sign until then, and with npm that is npm's echo
        // of the script, before anything listens: READY fires once a run, so the
        // browser opened a guessed address too early and never the real one.
        String plain = line.replaceAll("\u001B?\\[[;\\d]*m", ""); // without its colours
        String real = ServeUrls.firstLocalUrl(plain);
        int port = real == null && named == 0 && announcedUrl() == null ? namedPort(plain) : 0;
        if (real != null) {
            live(real);
        } else if (port != 0) {
            named = port;
            ask(asking.get(), port);
        }
    }

    @Override
    protected void onFinished(int exitCode) {
        asking.incrementAndGet();
        deregisterServing();
        emit("running", Signal.gate(false));
        onEdt(() -> {
            liveLed.setBlinking(false);
            liveLed.setOn(false);
        });
    }

    @Override
    public void receive(Port in, Signal signal) {
        if ("stop".equals(in.getId())) {
            shutdown();
        } else if ("enable".equals(in.getId())) {
            enableGate(signal.high(), this::primaryAction, this::shutdown);
        } else {
            super.receive(in, signal);
        }
    }

    @Override
    public void dispose() {
        super.dispose();
    }
}
