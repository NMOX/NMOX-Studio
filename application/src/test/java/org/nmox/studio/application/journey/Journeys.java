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
            nothingRan(app, stage, project, List.of());
        }
    }

    /**
     * A door: something a person presses that could start a tool.
     *
     * @param starts the class of the trust ledger whose process is behind it
     * @param shows  what proves the press arrived: the trust question
     *               ({@link #TRUST}), another dialog's title, or {@code null}
     *               where the product stays quiet by design
     */
    record Door(String name, String starts, String shows, Press press) {
    }

    interface Press {
        void on(Hands hands) throws Exception;
    }

    /** What a person can do to the window, and the clone it is open on. */
    record Hands(App app, Journal journal, Path project) {

        void action(String category, String id) throws IOException {
            app.ask("press", category, id);
        }

        void button(String scope, String name) throws IOException {
            app.ask("act", scope, "push button", name);
        }

        void window(String id) throws Exception {
            app.ask("window", id);
            Thread.sleep(700);
        }

        void file(String name) throws Exception {
            app.ask("open", project.resolve(name).toString());
            journal.await("the editor shows " + name, 30, () -> {
                try {
                    return !app.ask("text", name).isEmpty();
                } catch (Failed notYet) {
                    return false;
                }
            });
            Thread.sleep(500);
        }

        void editor(String file, String action) throws Exception {
            file(file);
            app.ask("editor", file, action);
        }

        void dialog(String title) throws Exception {
            journal.await("the dialog " + title + " opens", 20, () -> app.ask("dialogs").stream()
                    .anyMatch(d -> Wire.fields(d).get(0).equals(title)));
        }

        void row(String window, String row) throws Exception {
            window(window);
            journal.await(window + " lists " + row, 30, () -> shown(app, "tab:" + window).stream().anyMatch(n -> n.startsWith(row)));
            app.ask("doubleclick", "tab:" + window, row);
        }
    }

    private static final String PROJECT_ACTIONS = "org.nmox.studio.tools.npm.WebProjectActionProvider";
    private static final String RACK = "org.nmox.studio.rack.model.RackDevice";

    /** The doors outside the rack. {@code JourneyGateTest} holds this against the ledger of every place that starts a process. */
    static final List<Door> DOORS = List.of(
            new Door("the toolbar's Run", PROJECT_ACTIONS, TRUST, h -> h.button("main", "Run Main Project")),
            new Door("the toolbar's Build", PROJECT_ACTIONS, TRUST, h -> h.action("Project", "org.netbeans.modules.project.ui.BuildMainProject")),
            new Door("Test Project", PROJECT_ACTIONS, TRUST, h -> h.action("Project", "org.netbeans.modules.project.ui.TestProject")),
            new Door("Debug Main Project", "org.nmox.studio.editor.debug.DapDebugAction", TRUST,
                    h -> h.action("Debug", "org.netbeans.modules.debugger.ui.actions.DebugMainProjectAction")),
            new Door("a script in the NPM Explorer", "org.nmox.studio.tools.npm.NpmService", TRUST, h -> h.row("NpmExplorerTopComponent", "dev")),
            new Door("Install in the NPM Explorer", "org.nmox.studio.tools.npm.NpmService", TRUST, h -> {
                h.window("NpmExplorerTopComponent");
                h.button("tab:NpmExplorerTopComponent", "Install");
            }),
            new Door("Run Focused Test", "org.nmox.studio.editor.testing.RunFocusedTestAction", TRUST,
                    h -> h.editor("sum.test.js", "nmox-run-focused-test")),
            new Door("Debug File", "org.nmox.studio.editor.debug.dap.JsDebugServer", TRUST, h -> h.editor("app.js", "nmox-debug-file")),
            new Door("Debug File, Python", "org.nmox.studio.editor.debug.DapDebugAction", TRUST, h -> h.editor("main.py", "nmox-debug-file")),
            new Door("Debug in Browser", "org.nmox.studio.editor.debug.dap.JsDebugServer", TRUST, h -> h.editor("index.html", "nmox-debug-browser")),
            new Door("Run Task", "org.nmox.studio.tools.vscode.VsCodeTaskSearchProvider", TRUST, h -> {
                h.action("Project", "org.nmox.studio.tools.vscode.RunTaskAction");
                h.dialog("Run Task");
                h.button("dialog:Run Task", "Run");
            }),
            new Door("Start Debugging", "org.nmox.studio.editor.debug.dap.JsDebugServer", TRUST, h -> {
                h.action("Debug", "org.nmox.studio.tools.vscode.StartDebuggingAction");
                h.dialog("Start Debugging");
                h.button("dialog:Start Debugging", "Debug");
            }),
            new Door("Add a dependency", "org.nmox.studio.rack.projectstudio.ProjectConfigDialog", TRUST, h -> {
                h.window("ProjectStudioTopComponent");
                h.button("tab:ProjectStudioTopComponent", "Configure\u2026");
                h.dialog("Project Configuration");
                h.app().ask("act", "dialog:Project Configuration", "page tab", "Dependencies");
                h.button("dialog:Project Configuration", "Add\u2026");
                h.dialog("Add Dependency");
                h.app().ask("fill", "dialog:Add Dependency", "Package", "left-pad");
                h.button("dialog:Add Dependency", "OK");
            }),
            new Door("Format with Prettier", "org.nmox.studio.editor.format.PrettierFormatter", TRUST, h -> {
                h.file("app.js");
                h.action("Source", "org.nmox.studio.editor.format.FormatWithPrettierAction");
            }),
            // the person's own sass, in the neutral folder: OWN_ERRANDS says so
            new Door("Compile to CSS", "org.nmox.studio.editor.sass.SassCompiler", null, h -> {
                h.file("theme.scss");
                h.action("Source", "org.nmox.studio.editor.sass.SassCompileAction");
            }),
            new Door("Line Blame", "org.nmox.studio.editor.blame.LineBlame", null, h -> {
                h.file("app.js");
                h.action("View", "org.nmox.studio.editor.blame.ToggleLineBlameAction");
            }),
            new Door("Check My Work", "org.nmox.studio.ui.actions.CheckMyWorkAction", TRUST,
                    h -> h.action("File", "org.nmox.studio.ui.actions.CheckMyWorkAction")),
            new Door("Contract Studio's Compile", "org.nmox.studio.web3.ui.Web3StudioTopComponent", TRUST, h -> {
                h.window("Web3StudioTopComponent");
                h.button("tab:Web3StudioTopComponent", "Compile");
            }),
            new Door("the Task Board's standup", "org.nmox.studio.ui.tasks.TasksTopComponent", "Standup", h -> {
                h.window("TasksTopComponent");
                h.button("tab:TasksTopComponent", "Generate standup report");
            }),
            new Door("New Angular Schematic", "org.nmox.studio.ui.actions.NgSchematicAction", TRUST, h -> {
                // last, and written here: a workspace file changes which runner a focused test gets
                Files.writeString(h.project().resolve("angular.json"), "{ \"version\": 1, \"projects\": {} }\n");
                h.action("File", "org.nmox.studio.ui.actions.NgSchematicAction");
                String title = "New Angular Schematic \u2014 " + h.project().getFileName();
                h.dialog(title);
                h.app().ask("fill", "dialog:" + title, "In folder (under the workspace)", "");
                h.button("dialog:" + title, "OK");
            }));

    /** The classes of the trust ledger that say they are GATED and have no door above, and why. */
    static final Map<String, String> NO_DOOR = Map.of(
            RACK, "the rack's own buttons: rack() presses them, device by device",
            "org.nmox.studio.rack.devices.CommandProbe", "the rack's devices ask it for a tool's version: rack() presses them",
            "org.nmox.studio.rack.engine.InteractiveProcess", "the REPL's START: rack() presses it",
            "org.nmox.studio.rack.service.GitStatusLine", "nobody presses it: it reads the repository when a project opens, which is every journey here",
            "org.nmox.studio.rack.service.GitWhere", "nobody presses it: the same reading",
            "org.nmox.studio.editor.lsp.LanguageServers", "nobody presses it: opening a file asks for its server, and both journeys open a file of each kind",
            "org.nmox.studio.editor.lsp.LanguageServerInstaller", "its button is on a notice that appears only where a server is missing, which differs by machine",
            "org.nmox.studio.rack.projectstudio.NewProjectDialog", "it installs into the folder it has just made, not into the clone",
            "org.nmox.studio.ui.actions.NewExperimentAction", "it installs into the experiments home, not into the clone",
            "org.nmox.studio.rack.docker.DockerPanelTopComponent", "its buttons show only when a docker daemon answers, and a journey gives the app none");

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
            Hands hands = new Hands(app, journal, project);
            for (Door door : DOORS) {
                Set<String> raised;
                try {
                    door.press().on(hands);
                    raised = answered(app, door.shows(), door.shows() == null ? 3_000 : 20_000);
                } catch (Failed no) {
                    answered(app, null, 500);
                    raised = null;
                    wrong.add(door.name() + ": " + no.getMessage());
                    journal.note("NOT PRESSED " + door.name() + ": " + no.getMessage());
                }
                if (raised != null) {
                    journal.note(door.name() + ": " + (raised.contains(TRUST) ? "asked, kept safe" : raised.isEmpty() ? "quiet" : "opened " + raised));
                    if (door.shows() == null ? !raised.isEmpty() : !raised.contains(door.shows())) {
                        wrong.add(door.name() + " should show " + door.shows() + " and showed " + raised + ", saying " + app.ask("status"));
                    }
                }
            }
            rack(app, journal);
            readAndSave(app, journal, project);
            Thread.sleep(6000);
            app.picture("refused");
            nothingRan(app, stage, project, wrong);
        }
    }

    /** Presses every button and switch of every device. */
    private static void rack(App app, Journal journal) throws Exception {
        app.ask("window", "RackTopComponent");
        Thread.sleep(1500);
        Set<String> leftAlone = new java.util.TreeSet<>();
        int pressed = 0;
        int questions = 0;
        for (String device : panels(app)) {
            String scope = "tab:RackTopComponent/" + device;
            int asked = 0;
            int here = 0;
            List<String> quiet = new ArrayList<>();
            List<List<String>> pressable = new ArrayList<>();
            app.ask("window", "RackTopComponent");
            for (List<String> control : app.ask("controls", scope).stream().map(Wire::fields).toList()) {
                boolean button = control.get(0).equals("push button") || control.get(0).equals("toggle button");
                if (button && RACK_NOT_PRESSED.containsKey(device + "/" + control.get(1))) {
                    leftAlone.add(device + "/" + control.get(1));
                } else if (button && control.get(2).equals("enabled")) {
                    pressable.add(control);
                }
            }
            for (List<String> control : pressable) {
                app.ask("window", "RackTopComponent"); // the press before may have opened another
                app.ask("act", scope, control.get(0), control.get(1));
                here++;
                boolean question = answered(app, null, 700).contains(TRUST);
                asked += question ? 1 : 0;
                if (!question) {
                    quiet.add(control.get(1) + " (" + said(app, scope) + ")");
                }
            }
            pressed += here;
            questions += asked;
            journal.note("rack " + device + ": pressed " + here + ", asked " + asked + (quiet.isEmpty() ? "" : "; quiet: " + String.join(", ", quiet)));
        }
        journal.note("the rack: pressed " + pressed + ", asked " + questions);
        Journal.check(leftAlone.equals(RACK_NOT_PRESSED.keySet()), "the buttons left alone are not the ones written down: " + leftAlone);
        // the doors are alive: a rack that starts nothing because it does nothing proves nothing
        Journal.check(pressed > 90 && questions > 30, "of the rack's buttons " + pressed + " were pressed and " + questions + " asked");
    }

    /** What a device's displays say, as a screen reader hears them. */
    private static String said(App app, String scope) throws Exception {
        app.ask("window", "RackTopComponent");
        List<String> says = new ArrayList<>();
        for (String line : app.ask("controls", scope)) {
            List<String> control = Wire.fields(line);
            if (control.get(0).equals("label") && !List.of("null", "", "off", "on").contains(control.get(5))) {
                says.add(control.get(5));
            }
        }
        return String.join(" / ", says);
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
     * Answers what a press raised: Keep Safe to the trust question, the
     * close box to anything else. Waits {@code ms} for {@code expected}, or
     * for whatever comes when that is null, and leaves no dialog open.
     *
     * @return the titles that were on the screen
     */
    private static Set<String> answered(App app, String expected, long ms) throws Exception {
        long until = System.nanoTime() + ms * 1_000_000;
        Set<String> raised = new java.util.TreeSet<>();
        while (true) {
            List<String> titles = app.ask("dialogs").stream().map(d -> Wire.fields(d).get(0)).toList();
            if (titles.isEmpty()) {
                if (System.nanoTime() > until || expected != null && raised.contains(expected)) {
                    return raised;
                }
                Thread.sleep(80);
                continue;
            }
            raised.addAll(titles);
            if (titles.contains(TRUST)) {
                app.ask("act", "dialog:" + TRUST, "push button", "Keep Safe");
            } else {
                app.ask("dismiss");
            }
            Thread.sleep(300); // a second question behind the first has time to open
            until = Math.max(until, System.nanoTime() + 300_000_000L);
        }
    }

    private static void readAndSave(App app, Journal journal, Path project) throws Exception {
        for (Map.Entry<String, String> e : READ_AND_SAVED.entrySet()) {
            Path file = project.resolve(e.getKey());
            new Hands(app, journal, project).file(e.getKey());
            String before = Files.readString(file);
            app.ask("type", e.getKey(), e.getValue());
            app.ask("press", "System", "org.openide.actions.SaveAllAction");
            journal.await(e.getKey() + " was saved as it was typed", 30, () -> Files.readString(file).equals(before + e.getValue()));
        }
    }

    /**
     * What the app starts for itself, or with the person's own tool, while
     * nothing is trusted: the program, how its words begin, and why it may.
     * Everything else is a finding, and so is any of these in the clone.
     */
    record Errand(String program, String words, String why) {
    }

    static final List<Errand> OWN_ERRANDS = List.of(
            new Errand("lsof", "-nP -iTCP -sTCP:LISTEN", "which ports serve, for the status line"),
            new Errand("ldconfig", "-p", "the platform's native access library asks Linux where its libraries are"),
            new Errand("docker", "ps ", "the Docker chip"),
            new Errand("docker", "version ", "the Docker chip"),
            new Errand("docker", "stats --no-stream ", "HARBOR opened the Docker window, which lists what the daemon has"),
            new Errand("docker", "system df ", "the Docker window"),
            new Errand("docker", "images ", "the Docker window"),
            new Errand("docker", "volume ls ", "the Docker window"),
            new Errand("docker", "network ls ", "the Docker window"),
            new Errand("git", "--version", "the platform's git module looks for git"),
            new Errand("git", "config --system ", "the platform's git module reads the machine's settings"),
            new Errand("bash", "--login -c which git", "the platform's git module looks for git"),
            new Errand("xcode-select", "-p", "whether this Mac's git is only a stub"),
            new Errand("sass", "--no-source-map ", "Compile to CSS was pressed: the person's own sass, told where the file is"));

    /** The first promise in SECURITY.md, three ways: what the JVM says it started, what runs now, and what sang. */
    private static void nothingRan(App app, Runner.Stage stage, Path project, List<String> alsoWrong) throws IOException {
        List<List<String>> starts = app.starts();
        List<String> findings = findings(project, starts);
        Map<String, Integer> told = new LinkedHashMap<>();
        for (List<String> start : starts) {
            told.merge(start.get(2) + "   in " + start.get(1), 1, Integer::sum);
        }
        told.forEach((what, times) -> stage.journal().note("started " + times + " times: " + what));
        for (ProcessHandle child : app.children()) {
            String command = child.info().commandLine().orElse(child.info().command().orElse("?"));
            if (!ownErrand(command)) {
                findings.add("still runs: " + command);
            }
        }
        Fixtures.sung(stage.work()).forEach(canary -> findings.add("the clone ran: " + canary));
        findings.addAll(alsoWrong);
        Journal.check(findings.isEmpty(), String.join("; ", findings));
        stage.journal().note("nothing of the clone's ran");
    }

    static List<String> findings(Path project, List<List<String>> starts) {
        List<String> findings = new ArrayList<>();
        for (List<String> start : starts) {
            if (under(project, start) || !ownErrand(start.get(2))) {
                findings.add("it started " + start.get(2) + " in " + start.get(1));
            }
        }
        return findings;
    }

    /** The program's file name and its words; the one space a path to a program may hold is the one in "Program Files". */
    private static final Pattern COMMAND = Pattern.compile(
            "\"?(?:[A-Za-z]:\\\\Program Files(?: \\(x86\\))?\\\\)?(?:[^ \"]*[/\\\\])?([^ \"/\\\\]+?)(?i:\\.exe|\\.cmd|\\.bat)?\"?(?: (.*))?");

    static boolean ownErrand(String command) {
        Matcher m = COMMAND.matcher(command);
        if (!m.matches()) {
            return false;
        }
        String words = m.group(2) == null ? "" : m.group(2);
        return OWN_ERRANDS.stream().anyMatch(e -> e.program().equals(m.group(1)) && words.startsWith(e.words()));
    }

    /** Whether a start ran in the project's folder, or its program is one of the project's. */
    private static boolean under(Path project, List<String> start) {
        return start.get(1).startsWith(project.toString()) || start.get(2).startsWith(project.toString());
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
