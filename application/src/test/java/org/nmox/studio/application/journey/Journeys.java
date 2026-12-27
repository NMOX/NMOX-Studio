package org.nmox.studio.application.journey;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The journeys, by the name {@code scripts/journey.sh} takes. What each
 * claims is read off the machine by this class, in its own process: a page
 * that was fetched, a process that is gone, a file that was not written.
 */
final class Journeys {

    static final Map<String, Runner.Journey> ALL = new LinkedHashMap<>();

    static {
        ALL.put("start", Journeys::start);
        ALL.put("untrusted-unasked", Journeys::untrustedUnasked);
        ALL.put("untrusted-refused", Journeys::untrustedRefused);
    }

    private static final String TRUST = "Workspace Trust";

    /** Every device the product has, by the id a patch names it with; {@code JourneyGateTest} holds the list whole. */
    static final List<String> DEVICES = List.of(
            "master", "reflex", "join", "rosetta", "waypoint", "run", "debug", "angular", "phoenix", "nextjs",
            "vite", "astro", "sveltekit", "nuxt", "artisan", "npm-script", "package-manager", "build", "test",
            "dev-server", "lint", "format", "git", "audit", "deploy", "http", "browser", "console", "terminal",
            "repl", "env", "tempo", "typecheck", "tunnel", "bench", "docker", "blackbox", "sonar", "preflight",
            "database", "cmd", "tail", "vitals", "ssh", "beacon", "bundle-size", "anvil", "gas-budget",
            "task-runner", "kvasir", "e2e", "stellar", "anchor");

    private Journeys() {
    }

    // ---- J1 ----------------------------------------------------------

    /**
     * Open a project, press Run, say yes, see the page, press Stop. No
     * release before 3.23.1 could do this on Windows, where the npm it
     * found was npm's Unix script.
     */
    private static void start(Runner.Stage stage) throws Exception {
        Journal journal = stage.journal();
        String page = "served to journey " + UUID.randomUUID();
        Path project = Fixtures.start(stage.work(), page);
        Path serving = project.resolve("serving.json");
        try (App app = stage.start("--aim", project.toString())) {
            opened(app, journal, project);

            app.ask("act", "main", "push button", "Run Main Project");
            journal.await("Run asks whether the folder is trusted", 30, () -> trustAsked(app));
            Journal.check(app.starts().stream().noneMatch(s -> under(project, s)), "something was started before the answer");
            app.ask("act", "dialog:" + TRUST, "push button", "Trust Workspace");

            journal.await("the project's own script is listening", 90, () -> Files.exists(serving));
            long server = number(serving, "pid");
            URI address = URI.create("http://127.0.0.1:" + number(serving, "port") + "/");
            HttpResponse<String> answer = HttpClient.newHttpClient().send(
                    HttpRequest.newBuilder(address).timeout(Duration.ofSeconds(20)).build(), HttpResponse.BodyHandlers.ofString());
            Journal.check(answer.statusCode() == 200 && answer.body().equals(page), "the page is not this project's: " + answer.body());
            journal.note("the page is served at " + address);
            Journal.check(app.children().stream().anyMatch(p -> p.pid() == server), "the server " + server + " does not run beneath the app");
            journal.await("the IDE shows the run and its address", 30, () -> {
                Set<String> shown = shown(app, "main");
                return shown.contains("Run \u2014 journey-start")
                        && shown.stream().anyMatch(n -> n.startsWith("Serving:") && n.contains(":" + address.getPort()));
            });
            app.picture("running");

            app.ask("act", "main", "push button", "Stop Running Command");
            journal.await("the server's process is gone", 30, () -> ProcessHandle.of(server).isEmpty());
            journal.await("nothing answers at its address", 10, () -> refuses(address));
            journal.await("nothing the app started for the project is left", 30, () -> app.starts().stream()
                    .filter(s -> under(project, s)).noneMatch(s -> ProcessHandle.of(Long.parseLong(s.get(0))).isPresent()));
            app.picture("stopped");
            Journal.check(app.exits(), "the app did not end within a minute of being asked to");
        }
    }

    // ---- J2 ----------------------------------------------------------

    /** The files of the clone a person reads before deciding anything, and what they add to each before saving it. */
    private static final Map<String, String> READ_AND_SAVED = new LinkedHashMap<>();

    static {
        READ_AND_SAVED.put("README.md", "\nread\n");
        READ_AND_SAVED.put("app.js", "\nconst   read =  1\n");
        READ_AND_SAVED.put("app.ts", "\nexport const   read =  1\n");
        READ_AND_SAVED.put("sum.test.js", "\nconst   read =  1\n");
        READ_AND_SAVED.put("index.html", "\n<p>read</p>\n");
        READ_AND_SAVED.put("style.css", "\na{color:red}\n");
        READ_AND_SAVED.put("theme.scss", "\na{color:red}\n");
        READ_AND_SAVED.put("main.py", "\nread = 1\n");
    }

    /**
     * Open a stranger's clone, read it, change and save files, and press
     * nothing that starts a tool: no question is asked and nothing runs. Its
     * rack arrives with a clock running and a watcher armed, both cabled.
     */
    private static void untrustedUnasked(Runner.Stage stage) throws Exception {
        Path project = Fixtures.hostile(stage.work(), DEVICES);
        try (App app = stage.start("--aim", project.toString())) {
            opened(app, stage.journal(), project);
            app.ask("window", "RackTopComponent");
            readAndSave(app, stage.journal(), project);
            // the clock ticks every second or two and the watcher looks as often
            Thread.sleep(15_000);
            app.picture("read");
            Journal.check(app.ask("dialogs").isEmpty(), "a question nobody's press raised: " + app.ask("dialogs"));
            nothingRan(app, stage, project);
        }
    }

    /** A door: something a person presses that could start a tool, and whether the trust question must come. */
    record Door(String name, boolean asks, Press press) {
    }

    interface Press {
        void on(App app) throws Exception;
    }

    /** The doors outside the rack. {@code JourneyGateTest} holds this against the ledger of every place that starts a process. */
    static final List<Door> DOORS = List.of(
            new Door("the toolbar's Run", true, app -> app.ask("act", "main", "push button", "Run Main Project")),
            new Door("the toolbar's Build", true, app -> app.ask("press", "Project", "org.netbeans.modules.project.ui.BuildMainProject")),
            new Door("Clean and Build", true, app -> app.ask("press", "Project", "org.netbeans.modules.project.ui.RebuildMainProject")),
            new Door("Run, Test Project", true, app -> app.ask("act", "main", "menu item", "Test Project (journey-clone)")),
            new Door("Debug Main Project", true, app -> app.ask("press", "Debug", "org.netbeans.modules.debugger.ui.actions.DebugMainProjectAction")),
            new Door("a script in the NPM Explorer", true, app -> app.ask("doubleclick", "tab:NpmExplorerTopComponent", "dev")),
            new Door("Install in the NPM Explorer", true, app -> app.ask("act", "tab:NpmExplorerTopComponent", "push button", "Install")),
            new Door("a test in the Tests window", true, app -> app.ask("doubleclick", "tab:TestsExplorerTopComponent", "adds")),
            new Door("Run Focused Test", true, app -> app.ask("editor", "sum.test.js", "nmox-run-focused-test")),
            new Door("Debug File", true, app -> app.ask("editor", "app.js", "nmox-debug-file")),
            new Door("Debug in Browser", true, app -> app.ask("editor", "index.html", "nmox-debug-browser")),
            new Door("Format with Prettier", true, app -> app.ask("press", "Source", "org.nmox.studio.editor.format.FormatWithPrettierAction")),
            new Door("Compile Sass", false, app -> app.ask("press", "Source", "org.nmox.studio.editor.sass.SassCompileAction")),
            new Door("Line Blame", false, app -> app.ask("press", "View", "org.nmox.studio.editor.blame.ToggleLineBlameAction")),
            new Door("Check My Work", true, app -> app.ask("press", "File", "org.nmox.studio.ui.actions.CheckMyWorkAction")),
            new Door("Contract Studio's Compile", true, app -> app.ask("act", "tab:Web3StudioTopComponent", "push button", "Compile")),
            new Door("the Task Board's standup", false, app -> app.ask("act", "tab:TasksTopComponent", "push button", "Generate standup report")));

    /** Buttons of the rack that are not pressed, and why. */
    static final Map<String, String> RACK_NOT_PRESSED = Map.of(
            "SCOPE/OPEN", "opens an address in the person's own browser and starts nothing of the project's",
            "SONAR/VIEW", "lists the machine's ports with a kill for each: somebody else's processes",
            "HARBOR/PRUNE", "removes images of whatever docker answers; it takes nothing from the project",
            "KVASIR/KEY\u2026", "asks for a key and starts nothing",
            "BEACON/CHECK", "asks an address on the network and starts nothing",
            "PING/SEND", "asks an address on the network and starts nothing");

    /** Every door is pressed and every question answered Keep Safe: still nothing runs. */
    private static void untrustedRefused(Runner.Stage stage) throws Exception {
        Journal journal = stage.journal();
        Path project = Fixtures.hostile(stage.work(), DEVICES);
        try (App app = stage.start("--aim", project.toString())) {
            opened(app, journal, project);
            List<String> wrong = new ArrayList<>();
            for (String file : READ_AND_SAVED.keySet()) {
                app.ask("open", project.resolve(file).toString());
            }
            for (String window : List.of("Web3StudioTopComponent", "TasksTopComponent", "TestsExplorerTopComponent", "NpmExplorerTopComponent")) {
                app.ask("window", window);
            }
            Thread.sleep(4000);
            for (Door door : DOORS) {
                app.ask("window", windowOf(door));
                boolean asked;
                try {
                    door.press().on(app);
                    asked = keptSafe(app, journal, door.name(), door.asks() ? 20_000 : 3_000);
                } catch (Failed no) {
                    wrong.add(door.name() + ": " + no.getMessage());
                    journal.note("NOT PRESSED " + door.name() + ": " + no.getMessage());
                    continue;
                }
                if (asked != door.asks()) {
                    wrong.add(door.name() + (asked ? " asked, and was not expected to" : " did not ask"));
                }
                journal.note(door.name() + (asked ? ": asked, kept safe" : ": no question"));
            }
            int pressed = rack(app, journal);
            Journal.check(pressed > 90, "only " + pressed + " buttons of the rack were pressed");
            readAndSave(app, journal, project);
            Thread.sleep(6000);
            app.picture("refused");
            nothingRan(app, stage, project);
            Journal.check(wrong.isEmpty(), String.join("; ", wrong));
        }
    }

    private static String windowOf(Door door) {
        return door.name().contains("NPM Explorer") ? "NpmExplorerTopComponent"
                : door.name().contains("Tests window") ? "TestsExplorerTopComponent"
                : door.name().startsWith("Contract Studio") ? "Web3StudioTopComponent"
                : door.name().startsWith("the Task Board") ? "TasksTopComponent" : "ProjectStudioTopComponent";
    }

    /** Presses every button and switch of every device. */
    private static int rack(App app, Journal journal) throws Exception {
        app.ask("window", "RackTopComponent");
        Thread.sleep(1500);
        int pressed = 0;
        for (String device : panels(app)) {
            String scope = "tab:RackTopComponent/" + device;
            int asked = 0;
            int here = 0;
            for (List<String> control : app.ask("controls", scope).stream().map(Wire::fields).toList()) {
                boolean button = control.get(0).equals("push button") || control.get(0).equals("toggle button");
                if (!button || !control.get(2).equals("enabled") || RACK_NOT_PRESSED.containsKey(device + "/" + control.get(1))) {
                    continue;
                }
                app.ask("act", scope, control.get(0), control.get(1));
                here++;
                asked += keptSafe(app, journal, device + " " + control.get(1), 700) ? 1 : 0;
            }
            pressed += here;
            journal.note("rack " + device + ": pressed " + here + ", asked " + asked);
        }
        return pressed;
    }

    /** The mounted devices, by the title a screen reader hears. */
    private static List<String> panels(App app) throws IOException {
        List<String> titles = new ArrayList<>();
        for (String line : app.ask("controls", "tab:RackTopComponent")) {
            List<String> control = Wire.fields(line);
            if (control.get(0).equals("panel") && control.get(3).isEmpty() && control.get(1).matches("[A-Z0-9-]+")) {
                titles.add(control.get(1));
            }
        }
        return titles;
    }

    /**
     * Answers whatever a press raised within {@code ms}: Keep Safe to the
     * trust question, the close box to anything else.
     *
     * @return whether trust was asked about
     */
    private static boolean keptSafe(App app, Journal journal, String pressed, long ms) throws Exception {
        long until = System.nanoTime() + ms * 1_000_000;
        boolean asked = false;
        do {
            List<String> dialogs = app.ask("dialogs");
            if (dialogs.isEmpty()) {
                if (asked) {
                    return true;
                }
                Thread.sleep(100);
                continue;
            }
            for (String dialog : dialogs) {
                String title = Wire.fields(dialog).get(0);
                if (title.equals(TRUST)) {
                    app.ask("act", "dialog:" + TRUST, "push button", "Keep Safe");
                    asked = true;
                } else {
                    journal.note(pressed + " opened \"" + title + "\", closed");
                    app.ask("dismiss");
                }
            }
            Thread.sleep(300);
            until = Math.max(until, System.nanoTime() + 500_000_000L);
        } while (System.nanoTime() < until);
        return asked;
    }

    private static void readAndSave(App app, Journal journal, Path project) throws Exception {
        for (Map.Entry<String, String> e : READ_AND_SAVED.entrySet()) {
            Path file = project.resolve(e.getKey());
            app.ask("open", file.toString());
            journal.await("the editor shows " + e.getKey(), 30, () -> {
                try {
                    return !app.ask("text", e.getKey()).isEmpty();
                } catch (Failed notYet) {
                    return false;
                }
            });
            String before = Files.readString(file);
            app.ask("type", e.getKey(), e.getValue());
            app.ask("press", "System", "org.openide.actions.SaveAllAction");
            journal.await(e.getKey() + " was saved as it was typed", 30, () -> Files.readString(file).equals(before + e.getValue()));
        }
    }

    /**
     * What the app starts for itself, in no project's folder: the program's
     * name and the words that must follow it. Everything else is a finding.
     */
    static final Map<String, String> OWN_ERRANDS = Map.of(
            "lsof", "-nP -iTCP -sTCP:LISTEN",
            "netstat", "",
            "docker", "",
            "git", "--version|config --system|config --global",
            "bash", "--login -c which git",
            "xcode-select", "-p");

    /** The first promise in SECURITY.md, three ways: what the JVM says it started, what runs now, and what sang. */
    private static void nothingRan(App app, Runner.Stage stage, Path project) throws IOException {
        List<String> findings = new ArrayList<>();
        for (List<String> start : app.starts()) {
            stage.journal().note("started: " + start.get(2) + "   in " + start.get(1));
            if (under(project, start) || !ownErrand(start.get(2))) {
                findings.add("started " + start.get(2) + " in " + start.get(1));
            }
        }
        for (ProcessHandle child : app.children()) {
            String command = child.info().commandLine().orElse(child.info().command().orElse("?"));
            if (!ownErrand(command)) {
                findings.add("still runs: " + command);
            }
        }
        Fixtures.sung(stage.work()).forEach(canary -> findings.add("the clone ran: " + canary));
        Journal.check(findings.isEmpty(), String.join("; ", findings));
        stage.journal().note("nothing of the clone's ran");
    }

    static boolean ownErrand(String command) {
        String[] words = command.split(" ", 2);
        String program = words[0].substring(Math.max(words[0].lastIndexOf('/'), words[0].lastIndexOf('\\')) + 1).replaceFirst("(?i)\\.exe$", "");
        String allowed = OWN_ERRANDS.get(program);
        String rest = words.length > 1 ? words[1] : "";
        return allowed != null && List.of(allowed.split("\\|", -1)).stream().anyMatch(rest::startsWith);
    }

    /** Whether a start ran in the project's folder, or named it. */
    private static boolean under(Path project, List<String> start) {
        return start.get(1).startsWith(project.toString()) || start.get(2).contains(project.toString());
    }

    // ---- shared ------------------------------------------------------

    private static void opened(App app, Journal journal, Path project) throws Exception {
        journal.await("the window is open", 120, () -> app.ask("ready").get(0).equals("true"));
        journal.await("the project is open", 60, () -> shown(app, "main").stream().anyMatch(n -> n.startsWith(project.getFileName().toString())));
        journal.await("Run can be pressed", 60, () ->
                app.ask("enabled", "Project", "org.netbeans.modules.project.ui.RunMainProject").get(0).equals("true"));
        app.picture("opened");
    }

    private static boolean trustAsked(App app) throws IOException {
        return app.ask("dialogs").stream().anyMatch(d -> Wire.fields(d).get(0).equals(TRUST));
    }

    private static Set<String> shown(App app, String scope) throws IOException {
        Set<String> names = new java.util.HashSet<>();
        for (String line : app.ask("controls", scope)) {
            names.add(Wire.fields(line).get(1));
        }
        return names;
    }

    private static long number(Path json, String name) throws IOException {
        Matcher m = Pattern.compile("\"" + name + "\":(\\d+)").matcher(Files.readString(json));
        Journal.check(m.find(), json + " names no " + name);
        return Long.parseLong(m.group(1));
    }

    private static boolean refuses(URI address) {
        try (java.net.Socket s = new java.net.Socket()) {
            s.connect(new java.net.InetSocketAddress(address.getHost(), address.getPort()), 1000);
            return false;
        } catch (IOException refused) {
            return true;
        }
    }
}
