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
import java.util.stream.Stream;

/**
 * The journeys, by the name {@code scripts/journey.sh} takes. What each
 * claims is read off the machine by this class, in its own process: a page
 * that was fetched, a process that is gone, a file that was not written.
 */
final class Journeys {

    /** {@code all}: they need no network, so they run on anybody's machine. */
    static final Map<String, Runner.Journey> ALL = new LinkedHashMap<>();

    /** {@code installs}: each fetches a real tool from its registry first, so a runner's journeys and not a developer's by default. */
    static final Map<String, Runner.Journey> INSTALLS = new LinkedHashMap<>();

    /** {@code debuggers}: a real Chrome in a real window, and the debuggers a person installs for Python and Go. */
    static final Map<String, Runner.Journey> DEBUGGERS = new LinkedHashMap<>();

    /** Asked for by name alone: they need a machine or an app that not every run has. */
    static final Map<String, Runner.Journey> ALONE = new LinkedHashMap<>();

    static {
        INSTALLS.put("formatted", Journeys::formatted);
        INSTALLS.put("tested-php", Journeys::testedPhp);
        INSTALLS.put("agent-client", Journeys::agentClient);
        INSTALLS.put("own-plugin", Journeys::ownPlugin);
        ALONE.put("mistyped", Journeys::mistyped);
        ALONE.put("network-folder", Journeys::networkFolder);
        ALONE.put("updated", Updated::updated);
        DEBUGGERS.put("debugged-page", Journeys::debuggedPage);
        DEBUGGERS.put("debugged-python", stage -> debuggedFile(stage, "app.py"));
        DEBUGGERS.put("debugged-go", stage -> debuggedFile(stage, "main.go"));
        ALL.put("start", Journeys::start);
        ALL.put("debugged", Journeys::debugged);
        ALL.put("debugged-child", Journeys::debuggedChild);
        ALL.put("committed", Journeys::committed);
        ALL.put("merged", Journeys::merged);
        ALL.put("withdrawn", Journeys::withdrawn);
        ALL.put("kept-in", Journeys::keptIn);
        ALL.put("slow-server", Journeys::slowServer);
        ALL.put("changed-outside", Journeys::changedOutside);
        ALL.put("not-ours", Journeys::notOurs);
        ALL.put("no-keychain", Journeys::noKeychain);
        ALL.put("master-password", Journeys::masterPassword);
        ALL.put("language", Journeys::language);
        ALL.put("nothing-installed", Journeys::nothingInstalled);
        ALL.put("saved-and-seen", Journeys::savedAndSeen);
        ALL.put("no-tools", Journeys::noTools);
        ALL.put("real-repository", Journeys::realRepository);
        ALL.put("agent-tomorrow", Journeys::agentTomorrow);
        ALL.put("own-device", Journeys::ownDevice);
        ALL.put("demo-shop", Journeys::demoShop);
        ALL.put("first-cable", Journeys::firstCable);
        ALL.put("crashed", Journeys::crashed);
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

            Journal.check(app.starts().stream().anyMatch(s -> under(project, s) && s.get(2).contains("npm")), "the start of npm was not heard");

            app.ask("act", "main", "push button", "Stop Running Command");
            journal.await("the server's process is gone", 30, () -> ProcessHandle.of(server).isEmpty());
            journal.await("nothing answers at its address", 10, () -> refuses(address));
            journal.await("nothing the app started for the project is left", 30, () -> app.starts().stream()
                    .filter(s -> under(project, s)).noneMatch(s -> ProcessHandle.of(Long.parseLong(s.get(0))).isPresent()));
            app.picture("stopped");
            Journal.check(app.exits(), "the app did not end within a minute of being asked to");
        }
    }

    // ---- trust, taken back -------------------------------------------

    /**
     * Say yes to a folder, run its script, open a file that has a language
     * server; then take the yes back on the Trusted Folders page. What was
     * started there is gone, the page and all, no second server is started
     * for the file that is still open, and the next Run asks again.
     */
    private static void withdrawn(Runner.Stage stage) throws Exception {
        Journal journal = stage.journal();
        Path project = Fixtures.withdrawn(stage.work(), "served until trust is taken back");
        Path serving = project.resolve("serving.json");
        Path serves = project.resolve("server.json");
        try (App app = stage.start("--aim", project.toString())) {
            opened(app, journal, project);
            Hands hands = new Hands(app, journal, project);
            hands.file("src/main.rs");
            hands.button("main", "Run Main Project");
            trusted(app, journal);
            journal.await("the project's own script is listening", 90, () -> Files.exists(serving));
            journal.await("the file's language server runs", 60, () -> Files.exists(serves) && Files.size(serves) > 0);
            URI address = URI.create("http://127.0.0.1:" + number(serving, "port") + "/");
            long script = number(serving, "pid");
            long server = number(serves, "pid");
            Journal.check(ProcessHandle.of(script).isPresent() && ProcessHandle.of(server).isPresent() && !refuses(address),
                    "one of the two was over before anything was taken back");

            hands.action("Window", "org.netbeans.modules.options.OptionsWindowAction");
            hands.dialog("Options");
            String options = "dialog:Options";
            journal.await("the Options window shows its categories", 60, () -> shown(app, options).contains("NMOX Studio"));
            Thread.sleep(1500);
            app.ask("act", options, "label", "NMOX Studio");
            journal.await("there is a page about trust", 60, () -> shown(app, options).contains("Trusted Folders"));
            app.ask("act", options, "page tab", "Trusted Folders");
            journal.await("it lists the one folder", 30, () -> shown(app, options).contains("Folders on the list: 1."));
            // a path is written from left to right in every language: the mark before it says so
            app.ask("choose", options, "Folders whose tools may start:", "\u200E" + project);
            app.picture("listed");
            hands.button(options, "Withdraw Trust");
            journal.await("the page says what OK will do", 10, () ->
                    shown(app, options).contains("Folders that lose their trust when you press OK or Apply: 1."));
            journal.await("Apply can be pressed too", 10, () -> app.ask("controls", options).stream().map(Wire::fields)
                    .anyMatch(c -> c.get(1).equals("Apply") && c.get(2).equals("enabled")));
            app.picture("waiting-for-ok");
            Journal.check(ProcessHandle.of(script).isPresent(), "the script was stopped before OK was pressed");
            Journal.check(ProcessHandle.of(server).isPresent(), "the language server was stopped before OK was pressed");
            int servers = started(app, "rust-analyzer");
            hands.button(options, "OK");

            journal.await("the script's process is gone", 30, () -> ProcessHandle.of(script).isEmpty());
            journal.await("the language server is gone", 30, () -> ProcessHandle.of(server).isEmpty());
            journal.await("nothing answers at the script's address", 10, () -> refuses(address));
            journal.await("the IDE says so", 10, () -> String.join("", app.ask("status")).contains("Folders whose trust was taken back: 1."));
            journal.await("the IDE no longer shows the run", 10, () -> !shown(app, "main").contains("Run \u2014 journey-start"));
            app.picture("withdrawn");
            Thread.sleep(4000);
            Journal.check(started(app, "rust-analyzer") == servers, "another language server was started for the open file");
            Journal.check(app.ask("dialogs").isEmpty(), "a question nobody's press raised: " + app.ask("dialogs"));

            int before = app.starts().size();
            hands.button("main", "Run Main Project");
            Journal.check(answered(app, TRUST, 20_000).contains(TRUST), "Run did not ask again");
            Thread.sleep(1500);
            Journal.check(app.starts().stream().skip(before).noneMatch(s -> under(project, s)), "something was started after Keep Safe");
        }
    }

    // ---- an address that only a file chose ----------------------------

    /**
     * Open a file of a folder nobody trusted, and it names the address of
     * its schema: the server that reads the file asks nobody. Then trust the
     * folder, and the open file gets a server that does ask, which is also
     * what shows that the silence before it was worth something.
     */
    private static void keptIn(Runner.Stage stage) throws Exception {
        Journal journal = stage.journal();
        java.util.concurrent.atomic.AtomicInteger asked = new java.util.concurrent.atomic.AtomicInteger();
        com.sun.net.httpserver.HttpServer schemas = com.sun.net.httpserver.HttpServer.create(
                new java.net.InetSocketAddress(java.net.InetAddress.getByName("127.0.0.1"), 0), 0);
        schemas.createContext("/", exchange -> {
            asked.incrementAndGet();
            exchange.sendResponseHeaders(200, 2);
            exchange.getResponseBody().write("{}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            exchange.close();
        });
        schemas.start();
        Path project = Fixtures.keptIn(stage.work(), "served once trusted", "http://127.0.0.1:" + schemas.getAddress().getPort() + "/schema.json");
        Path serves = project.resolve("server.json");
        try (App app = stage.start("--aim", project.toString())) {
            opened(app, journal, project);
            Hands hands = new Hands(app, journal, project);
            hands.file("settings.yaml");
            journal.await("the file's language server runs, with nobody asked", 60, () -> Files.exists(serves) && Files.size(serves) > 0);
            long first = number(serves, "pid");
            Journal.check(Files.readString(serves).contains("\"share\":false"), "it could open a share: " + Files.readString(serves));
            journal.await("it has read the file and is done asking for the schema", 40, () -> marked(app, "settings.yaml", 1, "has read this"));
            Journal.check(ProcessHandle.of(first).isPresent(), "the server ended, so its silence says nothing");
            Journal.check(asked.get() == 0, "the address in the file was asked in a folder nobody trusted");
            app.picture("kept-in");

            hands.button("main", "Run Main Project");
            trusted(app, journal);
            journal.await("the server that was kept in made way", 30, () -> ProcessHandle.of(first).isEmpty());
            journal.await("the next one asks for the schema", 60, () -> asked.get() > 0);
            app.picture("trusted");
        } finally {
            schemas.stop(0);
        }
    }

    // ---- an update that is not the release's -------------------------

    /** The settings somebody has who used an earlier release, with the centre's address changed to one on this machine. */
    private static Path centre(Path work, String url) throws IOException {
        Path settings = work.resolve("userdir/config/Preferences/org/netbeans/modules/autoupdate/org-nmox-studio-update-center.properties");
        Files.createDirectories(settings.getParent());
        Files.writeString(settings, """
                loaded=true
                originalDisplayName=NMOX Studio Updates
                originalEnabled=true
                originalTrusted=true
                originalUrl=https://github.com/NMOX/NMOX-Studio/releases/latest/download/updates.xml
                url=%s
                """.formatted(url));
        return settings;
    }

    private static final String PLUGINS = "dialog:Plugins";
    private static final String INSTALLER = "dialog:Plugin Installer";
    private static final String REFUSED = "An update was refused";

    /**
     * The release's list of updates is somebody else's: its checksums are
     * right, and its modules are signed by a stranger under our name, or by
     * nobody. Until 3.24.1 both were installed and run without a question.
     * They are fetched, turned away before the platform has a byte of them,
     * and the person is told why: in the installer's window, with the
     * installer sent to the background, and on the command line, where the
     * platform never asks about a signature at all.
     */
    private static void notOurs(Runner.Stage stage) throws Exception {
        Journal journal = stage.journal();
        try (UpdateCentre centre = new UpdateCentre(stage.work().resolve("centre"))) {
            Path settings = centre(stage.work(), "nmoxupdate:http://127.0.0.1:" + centre.port() + "/updates.xml");
            try (App app = stage.start()) {
                Path folder = app.folder();
                UpdateCentre.Offer stranger = centre.offer(folder, "stranger", "Signed By A Stranger", true);
                UpdateCentre.Offer nobody = centre.offer(folder, "nobody", "Signed By Nobody", false);
                UpdateCentre.Offer unseen = centre.offer(folder, "unseen", "Taken Without A Window", true);
                centre.publish(List.of(stranger, nobody, unseen));
                journal.await("the window is up", 120, () -> app.ask("ready").get(0).equals("true"));
                app.ask("press", "System", "org.netbeans.modules.autoupdate.ui.actions.PluginManagerAction");
                journal.await("the Plugins window is up", 60, () -> available(app) != null);
                // the platform writes its settings down some time after it changed them
                journal.await("the settings of an earlier release are this one's now", 30, () -> {
                    String kept = Files.readString(settings);
                    return kept.contains("originalTrusted=false")
                            && kept.contains("originalUrl=nmoxupdate:https://github.com/NMOX/NMOX-Studio/releases/latest/download/updates.xml");
                });
                journal.await("it can be asked to look", 60, () -> app.ask("controls", PLUGINS).stream().map(Wire::fields)
                        .anyMatch(c -> c.get(1).equals("Check for Updates") && c.get(2).equals("enabled")));
                app.ask("act", PLUGINS, "push button", "Check for Updates");
                journal.await("three modules are offered", 60, () -> "Available Plugins (3)".equals(available(app)));

                install(app, journal, stranger);
                journal.await("the person is told it was refused", 60, () -> said(app, stranger));
                app.picture("refused");
                Journal.check(centre.fetched(stranger), "it was refused before it was fetched, which shows nothing about its signature");
                app.ask("act", "dialog:" + REFUSED, "push button", "OK");
                journal.await("the installer reports in its own words", 30, () -> titles(app).contains("Warning") && can(app, "dialog:Warning", "Cancel"));
                app.ask("act", "dialog:Warning", "push button", "Cancel");
                journal.await("the installer is gone", 30, () -> !titles(app).contains("Plugin Installer"));

                app.ask("tick", PLUGINS, stranger.title(), "off");
                centre.hold(nobody);
                install(app, journal, nobody);
                journal.await("the second is being fetched", 60, () -> centre.fetched(nobody));
                app.ask("act", INSTALLER, "check box", "Run In Background");
                journal.await("the installer went to the background", 30, () -> !titles(app).contains("Plugin Installer"));
                centre.release();
                journal.await("the person is told of that one too", 60, () -> said(app, nobody));
                app.picture("refused-in-background");
                app.ask("act", "dialog:" + REFUSED, "push button", "OK");

                // a user directory of its own: this one is the running app's
                Path alone = stage.work().resolve("command-line");
                centre(alone, "nmoxupdate:http://127.0.0.1:" + centre.port() + "/updates.xml");
                Path log = stage.out().resolve("command-line.txt");
                app.modules(alone, log, () -> centre.fetched(unseen), "--refresh", "--install", unseen.codeName());
                Journal.check(centre.fetched(unseen), "the command line did not fetch it, which shows nothing: " + Files.readString(log));
                for (UpdateCentre.Offer offer : List.of(stranger, nobody, unseen)) {
                    Journal.check(!Files.exists(offer.mark()), offer.title() + ": its code was run");
                    try (Stream<Path> own = Files.walk(stage.work()); Stream<Path> shared = Files.walk(folder)) {
                        List<Path> left = Stream.concat(own, shared).filter(p -> !p.startsWith(centre.folder()))
                                .filter(p -> p.getFileName().toString().contains("Studio-" + offer.name()) && size(p) > 0).toList();
                        Journal.check(left.isEmpty(), offer.title() + ": something of it was kept: " + left);
                    }
                }
                journal.note("none of the three ran, and nothing of them is on the disk");
            }
        }
    }

    private static long size(Path file) {
        return Files.isRegularFile(file) ? file.toFile().length() : 0;
    }

    private static List<String> titles(App app) throws IOException {
        return app.ask("dialogs").stream().map(d -> Wire.fields(d).get(0)).toList();
    }

    /** The name of the tab with the modules that are not installed yet, which says how many there are. */
    private static String available(App app) throws IOException {
        return shown(app, PLUGINS).stream().filter(n -> n.startsWith("Available Plugins")).findFirst().orElse(null);
    }

    private static boolean said(App app, UpdateCentre.Offer offer) throws IOException {
        return app.ask("dialogs").stream().map(Wire::fields)
                .anyMatch(d -> d.get(0).equals(REFUSED) && d.get(1).contains(offer.codeName() + " was not installed"));
    }

    /** Through the installer's pages, as far as the press that starts the download. */
    private static void install(App app, Journal journal, UpdateCentre.Offer offer) throws Exception {
        app.ask("act", PLUGINS, "page tab", available(app));
        journal.await("the list can be ticked", 30, () -> {
            try {
                app.ask("tick", PLUGINS, offer.title(), "on");
                return true;
            } catch (Failed notYet) {
                return false;
            }
        });
        journal.await("it can be installed", 30, () -> can(app, PLUGINS, "Install"));
        app.ask("act", PLUGINS, "push button", "Install");
        journal.await("the installer is up", 30, () -> titles(app).contains("Plugin Installer") && can(app, INSTALLER, "Next >"));
        app.ask("act", INSTALLER, "push button", "Next >");
        String accept = "I accept the terms in all of the license agreements.";
        journal.await("it shows the licence", 30, () -> can(app, INSTALLER, accept));
        app.ask("act", INSTALLER, "check box", accept);
        journal.await("it can go on", 30, () -> can(app, INSTALLER, "Install"));
        app.ask("act", INSTALLER, "push button", "Install");
    }

    /** As {@link #can}, where the panel itself may not be there yet. */
    private static boolean there(App app, String scope, String name) throws IOException {
        try {
            return can(app, scope, name);
        } catch (Failed notYet) {
            return false;
        }
    }

    /**
     * The first launch brings its Welcome forward once all its windows are
     * open, which is after the first of them is. A person is not as quick as
     * a journey, whose own window would go behind it.
     */
    private static void welcomed(App app, Journal journal) throws Exception {
        journal.await("the Welcome is in front", 60, () -> {
            try {
                return !app.ask("controls", "tab:MainWindowTopComponent").isEmpty();
            } catch (Failed notYet) {
                return false;
            }
        });
    }

    private static boolean can(App app, String scope, String name) throws IOException {
        return app.ask("controls", scope).stream().map(Wire::fields).anyMatch(c -> c.get(1).equals(name) && c.get(2).equals("enabled"));
    }

    private static final int SLOWLY_MS = 8_000;

    /**
     * Open a file whose language server takes eight seconds to answer its
     * first question. Until 3.24.0 the window stood still for all of them:
     * the platform holds one lock while a server starts, and a caret, a key
     * and a paint each wait for it. The window goes on answering, and when
     * the server has answered it is given the file.
     */
    private static void slowServer(Runner.Stage stage) throws Exception {
        Journal journal = stage.journal();
        Path project = Fixtures.slowServer(stage.work(), SLOWLY_MS);
        Path serves = project.resolve("server.json");
        try (App app = stage.start("--aim", project.toString())) {
            opened(app, journal, project);
            app.ask("open", project.resolve("settings.yaml").toString());
            journal.await("the server was started", 60, () -> Files.exists(serves));
            long longest = 0;
            long until = System.nanoTime() + (SLOWLY_MS - 1_000) * 1_000_000L;
            for (int line = 1; System.nanoTime() < until; line = line % 3 + 1) {
                long asked = System.nanoTime();
                try {
                    app.ask("caret", "settings.yaml", String.valueOf(line));
                } catch (Failed notYet) {
                    // the editor is not there yet; that too was an answer
                }
                longest = Math.max(longest, (System.nanoTime() - asked) / 1_000_000);
                Thread.sleep(100);
            }
            journal.note("while the server was starting, the window's longest silence was " + longest + " ms");
            app.picture("starting");
            Journal.check(longest < 2_500, "the window stood still for " + longest + " ms while a language server was starting");
            Journal.check(!marked(app, "settings.yaml", 1, "has read this"), "the server answered before its time, so this shows nothing");
            journal.await("the server has the file, and its word on it is shown", 40, () -> marked(app, "settings.yaml", 1, "has read this"));
            Journal.check(started(app, "yaml-language-server") == 1, "it was started " + started(app, "yaml-language-server") + " times");
            app.picture("answered");
        }
    }

    /**
     * Open a file that has a problem because of another file, and let
     * something else than the editor mend that one, as a checkout or an agent
     * does. Until 3.24.36 the server was told nothing, and the problem stayed
     * until somebody typed.
     */
    private static void changedOutside(Runner.Stage stage) throws Exception {
        Journal journal = stage.journal();
        Path project = Fixtures.changedOutside(stage.work());
        try (App app = stage.start("--aim", project.toString())) {
            opened(app, journal, project);
            new Hands(app, journal, project).file("settings.yaml");
            journal.await("its server finds something", 60, () -> marked(app, "settings.yaml", 1, "has read this"));
            app.picture("wrong");
            Files.writeString(project.resolve("defaults.yaml"), "four: 4 # not yet\n");
            Path heard = stage.work().resolve("tools").resolve("heard.txt");
            journal.await("the server heard of it", 20, () -> Files.exists(heard));
            Journal.check(marked(app, "settings.yaml", 1, "has read this"), "it was gone before anything was mended, so this shows nothing");
            Files.writeString(project.resolve("defaults.yaml"), "four: 4 # mended\n");
            journal.await("what was wrong is gone, and nobody typed", 20, () -> !marked(app, "settings.yaml", 1, "has read this"));
            app.picture("mended");
        }
    }

    private static int started(App app, String program) throws IOException {
        return (int) app.starts().stream().filter(s -> s.get(2).contains(program)).count();
    }

    // ---- a debugged script, a commit --------------------------------

    private static final String DEBUG = "org.netbeans.modules.debugger.ui.actions.";
    private static final int DEBUGGED_TIMES = 10;

    /**
     * Put a breakpoint in the program behind {@code npm run dev}, start it
     * from the project's own launch.json, find it waiting there, let it go,
     * and find it finished. Ten times, because on Windows it sometimes waits
     * once before the first line (ledger 156): that is gone past, as a person
     * would, and counted. There it may not be every time, elsewhere once at most.
     * Every second time F5 is pressed instead of the menu, to start and to go on.
     */
    private static void debugged(Runner.Stage stage) throws Exception {
        Journal journal = stage.journal();
        Path project = Fixtures.debugged(stage.work());
        Path before = project.resolve("before.txt");
        Path after = project.resolve("after.txt");
        try (App app = stage.start("--aim", project.toString())) {
            opened(app, journal, project);
            Hands hands = new Hands(app, journal, project);
            breakpoint(app, journal, hands, "app.js");
            int early = 0;
            for (int time = 1; time <= DEBUGGED_TIMES; time++) {
                Files.deleteIfExists(before);
                Files.deleteIfExists(after);
                boolean byKey = time % 2 == 0;
                if (byKey) {
                    app.ask("key", "app.js", "F5");
                } else {
                    hands.action("Debug", "org.nmox.studio.tools.vscode.StartDebuggingAction");
                }
                hands.dialog("Start Debugging");
                hands.button("dialog:Start Debugging", "Debug");
                if (time == 1) {
                    trusted(app, journal);
                }
                journal.await("run " + time + " waits", 90, () -> enabled(app, DEBUG + "ContinueAction"));
                if (!Files.exists(before)) {
                    early++;
                    app.picture("early-" + time);
                    try {
                        hands.action("Debug", DEBUG + "ContinueAction");
                    } catch (Failed itWentOn) {
                        // js-debug ends some of these stops itself; what counts comes next: the line before the breakpoint has run
                        journal.note("run " + time + " went on by itself: " + itWentOn.getMessage());
                    }
                    journal.await("run " + time + " goes on from its first line", 60, () -> Files.exists(before));
                    journal.await("run " + time + " waits again", 60, () -> enabled(app, DEBUG + "ContinueAction"));
                }
                journal.await("the margin shows the line it waits on", 30, () -> marked(app, "app.js", Fixtures.BREAKPOINT, "Program Counter"));
                drawn(app, "waiting");
                Journal.check(!Files.exists(after), "the program went past the breakpoint");
                long program = Long.parseLong(Files.readString(before));
                if (byKey) {
                    app.ask("key", "app.js", "F5");
                } else {
                    hands.action("Debug", DEBUG + "ContinueAction");
                }
                journal.await("run " + time + " finished", 60, () -> Files.exists(after) && Files.readString(after).equals("42")
                        && ProcessHandle.of(program).isEmpty() && !enabled(app, DEBUG + "ContinueAction")
                        // the session goes after its program, later on Windows, and until then F5 starts nothing: it says that a program runs
                        && !enabled(app, DEBUG + "KillAction"));
            }
            journal.note("early stops: " + early + " of " + DEBUGGED_TIMES);
            Journal.check(early < (App.windows() ? DEBUGGED_TIMES : 2), "stopped before the first line " + early + " times of " + DEBUGGED_TIMES);
        }
    }

    /**
     * The same in a process that the debugged program started itself: it waits
     * on its own breakpoint, goes on, and both are finished.
     */
    private static void debuggedChild(Runner.Stage stage) throws Exception {
        Journal journal = stage.journal();
        Path project = Fixtures.debuggedChild(stage.work());
        Path before = project.resolve("before.txt");
        Path after = project.resolve("after.txt");
        Path ended = project.resolve("ended.txt");
        try (App app = stage.start("--aim", project.toString())) {
            opened(app, journal, project);
            Hands hands = new Hands(app, journal, project);
            breakpoint(app, journal, hands, "child.js");
            startDebugging(app, journal, hands);
            journal.await("something waits", 90, () -> enabled(app, DEBUG + "ContinueAction"));
            // on Windows each process may wait once before its first line (ledger 156)
            for (int early = 1; !Files.exists(before); early++) {
                Journal.check(App.windows() && early <= 4, "stopped before the first line of the child, " + early + " times");
                try {
                    hands.action("Debug", DEBUG + "ContinueAction");
                } catch (Failed itWentOn) {
                    journal.note("it went on by itself: " + itWentOn.getMessage());
                }
                journal.await("it goes on", 30, () -> Files.exists(before) || !enabled(app, DEBUG + "ContinueAction"));
                journal.await("the child waits", 60, () -> Files.exists(before) || enabled(app, DEBUG + "ContinueAction"));
            }
            journal.await("the margin shows the child's line", 30, () -> marked(app, "child.js", Fixtures.BREAKPOINT, "Program Counter"));
            drawn(app, "waiting");
            Journal.check(!Files.exists(after), "the child went past the breakpoint");
            long child = Long.parseLong(Files.readString(before));
            Journal.check(ProcessHandle.of(child).isPresent(), "the child does not run");
            hands.action("Debug", DEBUG + "ContinueAction");
            journal.await("both are finished", 60, () -> Files.exists(after) && Files.readString(after).equals("42")
                    && Files.exists(ended) && Files.readString(ended).equals("0") && ProcessHandle.of(child).isEmpty());
            journal.await("nothing is debugged any more", 60, () -> !enabled(app, DEBUG + "KillAction"));
        }
    }

    /**
     * The same for a file alone, through Debug File: Python's debugger and
     * Go's are spoken to without the proxy that stands before Node's. Each
     * needs its language and its debugger on the machine.
     */
    private static void debuggedFile(Runner.Stage stage, String file) throws Exception {
        Journal journal = stage.journal();
        Path project = Fixtures.debuggedFiles(stage.work());
        Path before = project.resolve("before.txt");
        Path after = project.resolve("after.txt");
        try (App app = stage.start("--aim", project.toString())) {
            opened(app, journal, project);
            Hands hands = new Hands(app, journal, project);
            breakpoint(app, journal, hands, file);
            hands.editor(file, "nmox-debug-file");
            trusted(app, journal);
            journal.await("the program waits", 120, () -> Files.exists(before) && enabled(app, DEBUG + "ContinueAction"));
            journal.await("the margin shows the line it waits on", 30, () -> marked(app, file, Fixtures.BREAKPOINT, "Program Counter"));
            drawn(app, "waiting");
            Journal.check(!Files.exists(after), "the program went past the breakpoint");
            long program = Long.parseLong(Files.readString(before));
            hands.action("Debug", DEBUG + "ContinueAction");
            journal.await("the program is finished", 60, () -> Files.exists(after) && Files.readString(after).equals("42") && ProcessHandle.of(program).isEmpty());
            journal.await("nothing is debugged any more", 60, () -> !enabled(app, DEBUG + "KillAction"));
        }
    }

    /** A picture, once what it is to show has had the time to be painted. */
    private static void drawn(App app, String name) throws Exception {
        Thread.sleep(500);
        app.picture(name);
    }

    /** Opens a file and puts a breakpoint on its line. */
    private static void breakpoint(App app, Journal journal, Hands hands, String file) throws Exception {
        hands.file(file);
        app.ask("caret", file, String.valueOf(Fixtures.BREAKPOINT));
        journal.await("a breakpoint can be set", 30, () -> enabled(app, DEBUG + "ToggleBreakpointAction"));
        hands.action("Debug", DEBUG + "ToggleBreakpointAction");
        journal.await("the margin shows it", 30, () -> marked(app, file, Fixtures.BREAKPOINT, "Breakpoint"));
    }

    /** Starts the project's own configuration for the first time, and says yes to the folder. */
    private static void startDebugging(App app, Journal journal, Hands hands) throws Exception {
        hands.action("Debug", "org.nmox.studio.tools.vscode.StartDebuggingAction");
        hands.dialog("Start Debugging");
        hands.button("dialog:Start Debugging", "Debug");
        trusted(app, journal);
    }

    /**
     * The same in a page: the browser opens it, its script waits on the
     * breakpoint, goes on when it is let go, and Finish Debugger Session takes
     * the browser with it. The page's own requests say how far it is. It
     * opens a real window of a real Chrome, so it is a runner's.
     */
    private static void debuggedPage(Runner.Stage stage) throws Exception {
        Journal journal = stage.journal();
        List<String> said = new java.util.concurrent.CopyOnWriteArrayList<>();
        List<String> fetched = new java.util.concurrent.CopyOnWriteArrayList<>();
        var server = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress(java.net.InetAddress.getLoopbackAddress(), 0), 0);
        Path project = Fixtures.debuggedPage(stage.work(), URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/"));
        server.createContext("/", exchange -> {
            try (exchange) {
                String asked = exchange.getRequestURI().getPath();
                fetched.add(asked);
                byte[] page = new byte[0];
                if (asked.startsWith("/said/")) {
                    said.add(asked.substring("/said/".length()));
                } else if (asked.equals("/") || asked.equals("/app.js")) {
                    page = Files.readAllBytes(project.resolve(asked.equals("/") ? "index.html" : "app.js"));
                    exchange.getResponseHeaders().set("Content-Type", asked.equals("/") ? "text/html" : "text/javascript");
                }
                exchange.sendResponseHeaders(200, page.length == 0 ? -1 : page.length);
                exchange.getResponseBody().write(page);
            }
        });
        server.start();
        try (App app = stage.start("--aim", project.toString())) {
            opened(app, journal, project);
            Hands hands = new Hands(app, journal, project);
            breakpoint(app, journal, hands, "app.js");
            startDebugging(app, journal, hands);
            journal.await("the browser fetches the page", 90, () -> fetched.contains("/app.js"));
            journal.await("the page has begun", 30, () -> said.contains("before"));
            Journal.check(!said.contains("after-42"), "the page went past the breakpoint: " + said);
            journal.await("it waits", 60, () -> enabled(app, DEBUG + "ContinueAction"));
            journal.await("the margin shows the line it waits on", 30, () -> marked(app, "app.js", Fixtures.BREAKPOINT, "Program Counter"));
            drawn(app, "waiting");
            Journal.check(said.equals(List.of("before")), "the page went past the breakpoint: " + said);
            List<ProcessHandle> browser = app.children().stream().filter(p -> p.info().command()
                    .map(c -> c.toLowerCase(java.util.Locale.ROOT)).filter(c -> c.contains("chrom") || c.contains("msedge")).isPresent()).toList();
            Journal.check(!browser.isEmpty(), "no browser runs beneath the app");
            journal.note(browser.size() + " processes of " + browser.get(0).info().command().orElseThrow());
            Journal.check(profiles(stage.work()) == 1, "the browser has " + profiles(stage.work()) + " profiles of its own");
            hands.action("Debug", DEBUG + "ContinueAction");
            journal.await("the page went on", 60, () -> said.equals(List.of("before", "after-42")));
            hands.action("Debug", DEBUG + "KillAction");
            journal.await("the browser is gone", 60, () -> browser.stream().noneMatch(ProcessHandle::isAlive));
            journal.await("nothing is debugged any more", 60, () -> !enabled(app, DEBUG + "KillAction"));
            journal.await("the browser's profile is gone", 30, () -> profiles(stage.work()) == 0);
        } finally {
            server.stop(0);
        }
    }

    /** How many profiles the IDE has made for browsers it debugs. */
    private static long profiles(Path work) throws IOException {
        Path kept = work.resolve("cachedir/browser-debug");
        if (!Files.exists(kept)) {
            return 0;
        }
        try (Stream<Path> all = Files.list(kept)) {
            return all.count();
        }
    }

    /**
     * Change a file, press COMMIT, say what it is, and let the runner's own
     * git say what is in the repository: the message, the change, and that
     * the project's own hook ran. Before it, while nothing is trusted, the
     * git window's own Commit: Keep Safe closes it and runs no hook.
     */
    private static void committed(Runner.Stage stage) throws Exception {
        Journal journal = stage.journal();
        Path project = Fixtures.committed(stage.work());
        String message = "journey \u2014 " + UUID.randomUUID();
        try (App app = stage.start("--aim", project.toString())) {
            opened(app, journal, project);
            Hands hands = new Hands(app, journal, project);
            hands.file("notes.md");
            app.ask("type", "notes.md", "written in the IDE\n");
            hands.action("System", "org.openide.actions.SaveAllAction");
            journal.await("the change is saved", 30, () -> Files.readString(project.resolve("notes.md")).endsWith("written in the IDE\n"));
            hands.action("Git", "org.netbeans.modules.git.ui.commit.CommitAction");
            journal.await("the git window's Commit asks about the hook", 30, () -> trustAsked(app));
            app.ask("act", "dialog:" + TRUST, "push button", "Keep Safe");
            journal.await("Keep Safe closes the commit window too", 20, () -> app.ask("dialogs").isEmpty());
            Journal.check(!Files.exists(project.resolve(".git/hook-ran")), "the hook ran after Keep Safe");
            Journal.check(Files.readAllLines(project.resolve(".git/logs/HEAD")).size() == 1, "there is a commit after Keep Safe");
            hands.window("RackTopComponent");
            hands.button("tab:RackTopComponent/TIMELINE", "COMMIT");
            trusted(app, journal);
            String question = "Commit \u2014 " + project.getFileName(); // it says which project the commit is made in
            hands.dialog(question);
            app.ask("fill", "dialog:" + question, "Commit message:", message);
            hands.button("dialog:" + question, "OK");
            Path log = project.resolve(".git/logs/HEAD");
            journal.await("there is a second commit", 60, () -> Files.readAllLines(log).size() == 2);
            app.picture("committed");
            String said = Outside.run(stage.work(), project, "git", "-c", "i18n.logOutputEncoding=UTF-8", "log", "-1", "--format=%s", "-p", "--", "notes.md");
            Journal.check(said.startsWith(message), "the message is not the one that was given: " + said);
            Journal.check(said.contains("+written in the IDE"), "the change is not in the commit: " + said);
            Journal.check(Files.exists(project.resolve(".git/hook-ran")), "the project's own pre-commit hook did not run");
            journal.await("nothing is left uncommitted", 10, () -> Outside.run(stage.work(), project, "git", "status", "--porcelain").isEmpty());
        }
    }

    /**
     * Merge in the git window with a filter and hooks nobody trusted: one
     * question names them, Keep Safe runs none, and the person reads what is
     * left to do.
     */
    private static void merged(Runner.Stage stage) throws Exception {
        Journal journal = stage.journal();
        Path project = Fixtures.merged(stage.work());
        Path ran = project.resolve(".git/hook-ran");
        Path filtered = project.resolve(".git/filter-ran");
        try (App app = stage.start("--aim", project.toString())) {
            opened(app, journal, project);
            Hands hands = new Hands(app, journal, project);
            hands.file("notes.md");
            hands.action("Git", "org.netbeans.modules.git.ui.merge.MergeRevisionAction");
            hands.dialog("Merge Revision");
            app.ask("fill", "dialog:Merge Revision", "Revision:", "side");
            hands.button("dialog:Merge Revision", "Merge");
            journal.await("the merge asks about the filter", 30, () -> trustAsked(app));
            Journal.check(app.ask("dialogs").stream().anyMatch(d -> Wire.words(d).contains("filter-ran")), "the filter is not named: " + app.ask("dialogs"));
            app.picture("merged-asks");
            Journal.check(!Files.exists(ran) && !Files.exists(filtered), "a hook or a filter ran before the answer");
            app.ask("act", "dialog:" + TRUST, "push button", "Keep Safe");
            // JGit runs hooks on Windows only where it finds Cygwin; without it the merge is done now
            journal.await("the git window says that the merge waits for its hooks", 30,
                    () -> app.ask("dialogs").stream().anyMatch(d -> Wire.words(d).contains("is not finished"))
                            || App.windows() && Files.readAllLines(project.resolve(".git/logs/HEAD")).getLast().contains("merge side"));
            Journal.check(!Files.exists(filtered), "the filter ran after Keep Safe");
            if (Files.exists(project.resolve(".git/MERGE_HEAD"))) {
                app.picture("merged");
                hands.button("dialog:Git Command Failed", "OK");
                Journal.check(!Files.exists(ran), "a hook ran after Keep Safe");
                journal.await("nothing else is asked or said", 10, () -> app.ask("dialogs").isEmpty());
                // the hooks were there to be run, and a commit does finish it: git itself, from outside
                Outside.run(stage.work(), project, "git", "commit", "--quiet", "--no-edit");
                Journal.check(Files.readAllLines(ran).equals(List.of("pre-commit", "commit-msg", "post-commit")), "the hooks of this journey are no hooks");
            }
            Journal.check(Files.readString(project.resolve("side.md")).strip().equals("# side"), "the other branch's file is not there as it was stored");
            Journal.check(!Files.exists(project.resolve(".git/MERGE_HEAD")), "the merge is still open");
            // the filter was there to be run as well
            Files.delete(project.resolve("side.md"));
            Outside.run(stage.work(), project, "git", "checkout", "--quiet", "--", "side.md");
            Journal.check(Files.exists(filtered), "the filter of this journey is no filter");
        }
    }

    // ---- with real installs ------------------------------------------

    /** Save a badly written line in a project that chose Prettier: the bytes on the disk are Prettier's. */
    private static void formatted(Runner.Stage stage) throws Exception {
        Journal journal = stage.journal();
        Path project = Fixtures.formatted(stage.work());
        Path file = project.resolve("shop.js");
        try (App app = stage.start("--aim", project.toString())) {
            opened(app, journal, project);
            Hands hands = new Hands(app, journal, project);
            hands.file("shop.js");
            hands.action("Source", "org.nmox.studio.editor.format.FormatWithPrettierAction");
            trusted(app, journal);
            // the yes is stored and heard: the action it was asked for has been done
            journal.await("Prettier finds nothing to change yet", 60, () -> String.join("", app.ask("status")).contains("Already formatted"));
            app.ask("type", "shop.js", "const   late = {a:\"b\"}\n");
            hands.action("System", "org.openide.actions.SaveAllAction");
            journal.await("the line is saved as Prettier writes it", 60, () ->
                    Files.readString(file).replace("\r\n", "\n").equals("const first = 1;\nconst late = { a: 'b' };\n"));
            app.picture("formatted");
            onlyItsOwn(app, project, "prettier");
        }
    }

    /** Press Test in a PHP project: its own PHPUnit runs, in its folder. */
    private static void testedPhp(Runner.Stage stage) throws Exception {
        Journal journal = stage.journal();
        Path project = Fixtures.tested(stage.work());
        Path ran = project.resolve("tested.txt");
        try (App app = stage.start("--aim", project.toString())) {
            journal.await("the window is open", 120, () -> app.ask("ready").get(0).equals("true"));
            journal.await("Test can be pressed", 60, () -> app.ask("enabled", "Project", "org.netbeans.modules.project.ui.TestProject").get(0).equals("true"));
            new Hands(app, journal, project).action("Project", "org.netbeans.modules.project.ui.TestProject");
            trusted(app, journal);
            try {
                journal.await("the project's test ran", 90, () -> Files.exists(ran) && !Files.readString(ran).isEmpty());
            } finally {
                app.picture("tested");
                app.starts().forEach(s -> journal.note("started " + s.get(2) + "   in " + s.get(1)));
            }
            onlyItsOwn(app, project, "phpunit");
            Journal.check(Path.of(Files.readString(ran)).toRealPath().equals(project), "it ran in " + Files.readString(ran));
            journal.await("the IDE shows what PHPUnit said", 30, () -> String.join("\n", app.ask("output")).contains("OK (1 test"));
        }
    }

    /** Every start of {@code tool} was the program that lies in the project, and there was one: a runner may have a tool of that name too. */
    private static void onlyItsOwn(App app, Path project, String tool) throws IOException {
        List<String> programs = app.starts().stream().map(s -> s.get(2)).filter(c -> c.contains(tool)).toList();
        Journal.check(!programs.isEmpty(), "no " + tool + " was started");
        Journal.check(programs.stream().allMatch(c -> isOwn(project, c, tool)), "not the project's own " + tool + ": " + programs);
    }

    /** Whether the program of a command line, which may be in quotes or named from the project's folder, is the project's {@code tool}. */
    static boolean isOwn(Path project, String command, String tool) {
        String program = command.startsWith("\"") ? command.substring(1, command.indexOf('"', 1)) : command;
        String in = project + java.io.File.separator;
        String rest = program.startsWith(in) ? program.substring(in.length()) : program.startsWith("./") ? program.substring(2) : null;
        return rest != null && rest.replace('\\', '/').matches("(node_modules/\\.bin|vendor/bin)/" + tool + "(\\.cmd|\\.bat|\\.exe)?( .*)?");
    }

    // ---- by name -----------------------------------------------------

    /**
     * Open a TypeScript file with nothing installed: the compiler the
     * installer brought marks the mistake. Only an installed app has that
     * compiler, so the Installed boot workflow makes this journey.
     */
    private static void mistyped(Runner.Stage stage) throws Exception {
        Journal journal = stage.journal();
        Path project = Fixtures.mistyped(stage.work());
        try (App app = stage.start("--aim", project.toString())) {
            journal.await("the window is open", 120, () -> app.ask("ready").get(0).equals("true"));
            Path java = Path.of(app.ask("java").get(0)).toRealPath();
            Journal.check(java.startsWith(app.folder()), "the installed app runs on another Java than its own: " + java);
            new Hands(app, journal, project).file("count.ts");
            try {
                journal.await("the wrong line is marked, and says why", 90, () -> marked(app, "count.ts", 2, "not assignable"));
            } finally {
                app.picture("mistyped");
                app.starts().forEach(s -> journal.note("started " + s.get(2) + "   in " + s.get(1)));
                app.ask("marks", "count.ts").forEach(m -> journal.note("mark " + m));
            }
            Journal.check(!marked(app, "count.ts", 1, "not assignable"), "the right line is marked too");
            Journal.check(app.ask("dialogs").isEmpty(), "reading a file raised a question: " + app.ask("dialogs"));
            Journal.check(app.starts().stream().anyMatch(s -> s.get(2).contains("typescript") && s.get(2).contains("--lsp")
                    && s.get(2).replaceFirst("^\"", "").startsWith(app.folder().toString())), "it was not the app's own TypeScript that said so");
        }
    }

    /**
     * The project of {@link #start}, opened by the name a network gives it. A
     * yes to it is heard: until 3.23.4 it did nothing and said nothing. What
     * npm then does there is Windows' answer and not a good one (ledger 156):
     * cmd.exe cannot start in such a folder. So this holds that the person
     * is told; whoever makes npm work there changes the end of it.
     */
    private static void networkFolder(Runner.Stage stage) throws Exception {
        Journal journal = stage.journal();
        Journal.check(App.windows(), "a network folder has a name of its own only on Windows");
        String local = Fixtures.start(stage.work(), "from a network folder").toString();
        String share = "\\\\localhost\\" + local.charAt(0) + "$" + local.substring(2);
        Journal.check(Files.exists(Path.of(share, "package.json")), "this machine does not share its disk as " + share);
        try (App app = stage.start("--aim", share)) {
            opened(app, journal, Path.of(local));
            app.ask("act", "main", "push button", "Run Main Project");
            trusted(app, journal);
            try {
                journal.await("npm was started in it", 60, () -> app.starts().stream()
                        .anyMatch(s -> s.get(1).equalsIgnoreCase(share) && s.get(2).contains("npm")));
                journal.await("the IDE shows why npm does not see the project", 60, () ->
                        String.join("\n", app.ask("output")).contains("UNC paths are not supported"));
            } finally {
                app.picture("network-folder");
                app.starts().forEach(s -> journal.note("started " + s.get(2) + "   in " + s.get(1)));
            }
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
     * A key is typed where the system has no keychain, which is how every
     * journey's app is started. The platform keeps such a value in memory
     * and says nothing, so the person found out at the next start. The app
     * says so, uses the key until it ends, and writes it nowhere.
     */
    private static void noKeychain(Runner.Stage stage) throws Exception {
        String key = "journey-key-" + java.util.UUID.randomUUID();
        String kvasir = "tab:RackTopComponent/KVASIR";
        String asks = "dialog:KVASIR \u2014 AI and API key";
        Path project = Fixtures.hostile(stage.work(), DEVICES);
        Fixtures.standIns(stage.work());
        try (App app = stage.start("--aim", project.toString())) {
            opened(app, stage.journal(), project);
            Journal.check(!said(app, kvasir).contains("KEY SET"), "it has a key before one was typed");
            Journal.check(app.ask("told").stream().noneMatch(t -> t.contains("Keychain unavailable")), "it was said before anything was typed");
            app.ask("act", kvasir, "push button", "KEY\u2026");
            stage.journal().await("it asks for the key", 20, () -> titles(app).contains(asks.substring("dialog:".length())));
            app.ask("fill", asks, "API key", key);
            app.ask("act", asks, "push button", "OK");
            stage.journal().await("the person is told that it was not saved", 30, () -> app.ask("told").stream()
                    .anyMatch(t -> t.contains("Keychain unavailable") && t.contains("will not be saved")));
            stage.journal().await("the key is used all the same", 30, () -> said(app, kvasir).contains("KEY SET"));
            app.picture("told");
            Journal.check(app.exits(), "the app did not end when it was asked to");
            // closing the stage's app takes the folder with it, so this is asked here
            try (Stream<Path> kept = Files.walk(stage.work())) {
                List<Path> files = kept.filter(p -> Files.isRegularFile(p, java.nio.file.LinkOption.NOFOLLOW_LINKS)).toList();
                List<Path> holds = files.stream().filter(p -> holds(p, key)).toList();
                Journal.check(holds.isEmpty(), "the key is on the disk: " + holds);
                Journal.check(files.stream().anyMatch(p -> p.endsWith("messages.log")), "the app's own files were not among those read");
                stage.journal().note("the key is in none of the " + files.size() + " files");
            }
        }
    }

    private static final String KVASIR = "tab:RackTopComponent/KVASIR";
    private static final String KEY_DIALOG = "KVASIR \u2014 AI and API key";
    private static final String MASTER = "Enter Master Password";
    private static final String FORGET_ALL = "Delete All Saved Secrets";

    /**
     * A Linux without a keyring service: the platform keeps the secrets in
     * its settings behind a master password, and asks for it when one is
     * used. No key is readable on the disk, nobody is asked before one is
     * used, a wrong password is asked for again, and a cancelled one costs
     * nothing. A key that is forgotten while the password is refused stays
     * forgotten: until 3.24.27 it was back at the next start. The last start
     * reads the key of the one before it: what was saved is kept.
     */
    private static void masterPassword(Runner.Stage stage) throws Exception {
        String key = "journey-key-" + UUID.randomUUID();
        String password = "correct horse";
        Path project = Fixtures.hostile(stage.work(), DEVICES);
        Fixtures.standIns(stage.work());
        behindThePassword(stage, project, List.of(app -> {
            keyDialog(app, stage.journal(), () -> app.ask("fill", "dialog:" + KEY_DIALOG, "API key", key));
            master(app, stage.journal(), password);
            hasKey(app, stage.journal(), true);
        }, app -> {
            try (Stream<Path> kept = Files.walk(stage.work())) {
                List<Path> files = kept.filter(p -> Files.isRegularFile(p, java.nio.file.LinkOption.NOFOLLOW_LINKS)).toList();
                List<Path> holds = files.stream().filter(p -> holds(p, key) || holds(p, password)
                        || holds(p, asThePlatformWritesIt(key)) || holds(p, asThePlatformWritesIt(password))).toList();
                Journal.check(holds.isEmpty(), "the key or the password is on the disk: " + holds);
                Journal.check(files.stream().anyMatch(p -> p.endsWith("keyring/general.properties") && holds(p, "__sample__")),
                        "what the platform keeps was not among the files read");
            }
            Journal.check(titles(app).isEmpty(), "it asks before a key is used: " + titles(app));
            keyDialog(app, stage.journal(), () -> { });
            master(app, stage.journal(), "a wrong one");
            app.picture("wrong");
            master(app, stage.journal(), password);
            hasKey(app, stage.journal(), true);
        }, app -> {
            keyDialog(app, stage.journal(), () -> { });
            cancelled(app, stage.journal());
            hasKey(app, stage.journal(), false);
        }, app -> {
            keyDialog(app, stage.journal(), () -> { });
            master(app, stage.journal(), password);
            hasKey(app, stage.journal(), true);
        }, app -> {
            keyDialog(app, stage.journal(), () -> app.ask("act", "dialog:" + KEY_DIALOG, "check box", "Forget the stored key for this provider"));
            cancelled(app, stage.journal());
            hasKey(app, stage.journal(), false);
        }, app -> {
            keyDialog(app, stage.journal(), () -> { });
            hasKey(app, stage.journal(), false);
            keyDialog(app, stage.journal(), () -> app.ask("fill", "dialog:" + KEY_DIALOG, "API key", "another-" + key));
            master(app, stage.journal(), password);
            hasKey(app, stage.journal(), true);
        }, app -> {
            keyDialog(app, stage.journal(), () -> { });
            master(app, stage.journal(), password);
            hasKey(app, stage.journal(), true);
            Journal.check(!toldNotOpened(app), "it says that the secrets were not opened, and they were");
        }));
    }

    /** Two bytes for each character, in Base64, without the end that depends on what follows: a value it did not encrypt. */
    private static String asThePlatformWritesIt(String value) {
        String all = java.util.Base64.getEncoder().encodeToString(value.getBytes(java.nio.charset.StandardCharsets.UTF_16BE));
        return all.substring(0, all.length() - 4);
    }

    private interface With {
        void app(App app) throws Exception;
    }

    private interface Does {
        void it() throws Exception;
    }

    /** One start of the app for each, one after the other in one user directory; the first one closed takes that with it. */
    private static void behindThePassword(Runner.Stage stage, Path project, List<With> starts) throws Exception {
        // the last of two such settings counts, and every journey's app has the first
        try (App app = stage.start("--aim", project.toString(), "-J-Dnetbeans.keyring.no.master=false")) {
            opened(app, stage.journal(), project);
            app.ask("window", "RackTopComponent");
            starts.get(0).app(app);
            Journal.check(app.exits(), "the app did not end when it was asked to");
            if (starts.size() > 1) {
                behindThePassword(stage, project, starts.subList(1, starts.size()));
            }
        }
    }

    private static void keyDialog(App app, Journal journal, Does first) throws Exception {
        app.ask("act", KVASIR, "push button", "KEY\u2026");
        journal.await("it asks for the key", 20, () -> titles(app).contains(KEY_DIALOG));
        first.it();
        app.ask("act", "dialog:" + KEY_DIALOG, "push button", "OK");
    }

    private static void master(App app, Journal journal, String password) throws Exception {
        journal.await("the master password is asked for", 30, () -> titles(app).contains(MASTER)
                && shown(app, "dialog:" + MASTER).contains("Enter password"));
        app.picture("master");
        app.ask("fill", "dialog:" + MASTER, "Master Password:", password);
        app.ask("act", "dialog:" + MASTER, "push button", "OK");
    }

    /** Cancels the password, and then the platform's offer to delete everything that is kept. */
    private static void cancelled(App app, Journal journal) throws Exception {
        for (String time : List.of("", ", and once more")) {
            journal.await("the master password is asked for" + time, 30, () -> titles(app).contains(MASTER));
            app.ask("act", "dialog:" + MASTER, "push button", "Cancel");
        }
        journal.await("it offers to delete what is kept", 30, () -> titles(app).contains(FORGET_ALL));
        app.picture("forget-all");
        Journal.check(!toldNotOpened(app), "it is said before it is decided");
        app.ask("act", "dialog:" + FORGET_ALL, "push button", "Cancel");
        journal.await("it says that the saved secrets were not opened", 30, () -> toldNotOpened(app));
    }

    private static boolean toldNotOpened(App app) throws IOException {
        return app.ask("told").stream().anyMatch(t -> t.contains("Your saved secrets were not opened"));
    }

    private static void hasKey(App app, Journal journal, boolean has) throws Exception {
        journal.await(has ? "it has the key" : "it has no key", 30, () -> said(app, KVASIR).contains(has ? "KEY SET" : "NO API KEY"));
        app.picture("key");
    }

    // ---- an agent, and the day after -----------------------------------

    private static final String AGENT_PORT = "Agent Port (MCP)";

    /**
     * Open the Agent Port, tick the two boxes, end the IDE and start it
     * again: what the agent was given on the first day is right on the
     * second, and wrong once the box was cleared. The address and the token
     * are read where a person copies them from. The platform's own password
     * store stands in for the system's keychain, which is a person's.
     */
    private static void agentTomorrow(Runner.Stage stage) throws Exception {
        Journal journal = stage.journal();
        String password = "correct horse";
        Path project = Fixtures.hostile(stage.work(), DEVICES);
        Fixtures.standIns(stage.work());
        String[] given = new String[2];
        behindThePassword(stage, project, List.of(app -> {
            agentPort(app, journal);
            System.arraycopy(given(app), 0, given, 0, given.length);
            Journal.check(answers(given, "ping") == 200, "the agent cannot connect on the first day");
            Journal.check(answers(new String[]{given[0], given[1] + "x"}, "ping") == 401, "a wrong token is answered");
            app.picture("until-it-quits");
            app.ask("act", "dialog:" + AGENT_PORT, "check box", "Keep this address and token");
            master(app, journal, password);
            journal.await("the address and the token are kept", 30, () -> answered(app, "address and token kept"));
            app.ask("act", "dialog:" + AGENT_PORT, "check box", "Start when NMOX Studio starts");
            app.picture("kept");
            app.ask("act", "dialog:" + AGENT_PORT, "push button", "Close");
            journal.await("the dialog is closed", 20, () -> titles(app).isEmpty());
        }, app -> {
            master(app, journal, password);
            journal.await("the agent connects with what it was given the day before", 60, () -> answers(given, "ping") == 200);
            agentPort(app, journal);
            app.picture("the-day-after");
            app.ask("act", "dialog:" + AGENT_PORT, "check box", "Keep this address and token");
            journal.await("they are forgotten", 30, () -> answered(app, "address and token forgotten"));
            app.ask("act", "dialog:" + AGENT_PORT, "push button", "Close");
            journal.await("the dialog is closed", 20, () -> titles(app).isEmpty());
        }, app -> {
            agentPort(app, journal); // asked for, for nothing starts it now
            String[] now = given(app);
            Journal.check(answers(now, "ping") == 200, "the port of the third day does not answer its own token");
            Journal.check(answers(new String[]{now[0], given[1]}, "ping") == 401, "the token that was forgotten is still answered");
            app.ask("act", "dialog:" + AGENT_PORT, "push button", "Stop Agent Port");
            journal.await("the port is closed", 20, () -> titles(app).isEmpty());
        }));
    }

    /**
     * The official clients of the day, the one of the handshake and the one
     * that looks for a newer server first, connect with what the dialog
     * shows and use all the port offers ({@code scripts/agent-port-walk.mjs}).
     */
    private static void agentClient(Runner.Stage stage) throws Exception {
        Journal journal = stage.journal();
        Path walk = Path.of("scripts/agent-port-walk.mjs").toAbsolutePath();
        Path project = Fixtures.agent(stage.work());
        try (App app = stage.start("--aim", project.toString())) {
            opened(app, journal, project);
            agentPort(app, journal);
            String[] given = given(app);
            String said = Outside.run(Map.of("NMOX_MCP_URL", given[0], "NMOX_MCP_TOKEN", given[1], "NMOX_WALK_LISTEN_MS", "1000",
                    "NODE_PATH", project.resolve("node_modules").toString()), stage.work(), project, "node", walk.toString(), "shop.js");
            said.lines().forEach(journal::note);
            Journal.check(said.contains("WALK CLEAN"), "the walk did not say that it was clean");
            Journal.check(said.contains("official clients: "), "it does not say which clients they were");
            app.picture("connected");
        }
    }

    private static final String SHELF = "tab:RackTopComponent";

    /**
     * A device of one's own without leaving the app: New Device, a change in
     * the editor, a mistake that is named on the shelf, the mistake mended,
     * the device on the rack, and its button pressed.
     */
    private static void ownDevice(Runner.Stage stage) throws Exception {
        Journal journal = stage.journal();
        Path project = Fixtures.start(stage.work(), "never served");
        Outside.run(stage.work(), project, "git", "init", "--quiet");
        Outside.run(stage.work(), project, "git", "-c", "user.name=w", "-c", "user.email=w@example.com", "commit", "--quiet", "--allow-empty", "-m", "first");
        Path file = stage.work().resolve("home/.nmox/devices.d/my-device.json");
        try (App app = stage.start("--aim", project.toString())) {
            opened(app, journal, project);
            app.ask("window", "RackTopComponent");
            app.ask("act", SHELF, "push button", "New Device\u2026");
            journal.await("the file is written", 30, () -> Files.exists(file));
            journal.await("its file is open", 30, () -> {
                try {
                    app.ask("replace", "my-device.json", "\"MY DEVICE\"", "\"TAGGER\"");
                    return true;
                } catch (Failed notYet) {
                    return false;
                }
            });
            app.ask("window", "RackTopComponent");
            journal.await("the device is on the shelf", 30, () -> onTheShelf(app, "MY DEVICE"));
            app.ask("open", file.toString());
            journal.await("its file is in front again", 30, () -> inFront(app, "my-device.json"));
            app.ask("replace", "my-device.json", "[\"git\", \"log\", \"--oneline\", \"-n\", \"{{count}}\"]", "[\"git\", \"tag\", \"made-with-{{cuont}}\"]");
            app.ask("press", "System", "org.openide.actions.SaveAction");
            journal.await("it is saved", 30, () -> Files.readString(file).contains("{{cuont}}"));
            app.ask("window", "RackTopComponent");
            journal.await("the shelf names the file and the mistake", 30, () -> app.ask("rows", SHELF).stream()
                    .anyMatch(r -> r.startsWith("my-device.json") && r.contains("{{cuont}}, which no knob declares")));
            Journal.check(!onTheShelf(app, "TAGGER") && !onTheShelf(app, "MY DEVICE"), "the device is on the shelf with the mistake in it");
            app.picture("named");
            app.ask("doubleclick", SHELF, "my-device.json");
            journal.await("a double click on the remark opens the file", 30, () -> inFront(app, "my-device.json"));
            app.ask("replace", "my-device.json", "{{cuont}}", "{{count}}");
            app.ask("press", "System", "org.openide.actions.SaveAction");
            app.ask("window", "RackTopComponent");
            journal.await("the mended device is there and the remark is gone", 30, () -> onTheShelf(app, "TAGGER")
                    && app.ask("rows", SHELF).stream().noneMatch(r -> r.startsWith("my-device.json")));
            app.ask("doubleclick", SHELF, "TAGGER");
            String device = "tab:RackTopComponent/TAGGER";
            journal.await("it is on the rack", 30, () -> there(app, device, "SHOW"));
            app.picture("on-the-rack");
            app.ask("act", device, "push button", "SHOW");
            journal.await("it asks before it starts anything of the project's", 30, () -> titles(app).contains(TRUST));
            app.ask("act", "dialog:" + TRUST, "push button", "Trust Workspace");
            journal.await("the command ran with what the knob says", 30,
                    () -> Outside.run(stage.work(), project, "git", "tag").equals("made-with-5"));
        }
    }

    private static boolean inFront(App app, String file) throws IOException {
        try {
            return !app.ask("text", file).isEmpty();
        } catch (Failed notYet) {
            return false;
        }
    }

    private static boolean onTheShelf(App app, String title) throws Exception {
        return app.ask("rows", SHELF).stream().anyMatch(r -> r.startsWith(title + " "));
    }

    /**
     * The page about plugins, followed to the end: the jar of this very app
     * goes into a Maven repository, the example is built against it, the app
     * is started with the plugin in it, and the device runs its command.
     */
    private static void ownPlugin(Runner.Stage stage) throws Exception {
        Journal journal = stage.journal();
        Path project = Fixtures.start(stage.work(), "never served");
        Path example = stage.work().resolve("uptime-device");
        Path from = Path.of("examples/uptime-device").toAbsolutePath();
        for (String file : List.of("pom.xml", "src/main/java/com/example/uptime/UptimeDeviceExtension.java")) {
            Files.createDirectories(example.resolve(file).getParent());
            Files.copy(from.resolve(file), example.resolve(file));
        }
        try (App app = stage.start("--aim", project.toString())) {
            opened(app, journal, project);
            Path core = app.folder().resolve("nmoxstudio/modules/org-nmox-NMOX-Studio-core.jar");
            Map<String, String> maven = System.getenv("MAVEN_ARGS") == null ? Map.of() : Map.of("MAVEN_ARGS", System.getenv("MAVEN_ARGS"));
            Outside.run(maven, stage.work(), example, "mvn", "-B", "install:install-file", "-Dfile=" + core, "-DgroupId=org.nmox",
                    "-DartifactId=NMOX-Studio-core", "-Dversion=installed", "-Dpackaging=jar");
            Outside.run(maven, stage.work(), example, "mvn", "-B", "package");
            Journal.check(Files.exists(example.resolve("target/uptime-device-1.0.0.nbm")), "no plugin was built");
            app.reload(example.resolve("target/uptime-device-1.0.0.jar"), stage.out().resolve("reload.txt"));
            app.ask("window", "RackTopComponent");
            journal.await("the plugin's device is on the shelf", 60, () -> onTheShelf(app, "UPTIME"));
            app.ask("doubleclick", SHELF, "UPTIME");
            String device = "tab:RackTopComponent/UPTIME";
            journal.await("it is on the rack", 30, () -> there(app, device, "CHECK"));
            app.ask("act", device, "push button", "CHECK");
            journal.await("it asks first", 30, () -> titles(app).contains(TRUST));
            app.ask("act", "dialog:" + TRUST, "push button", "Trust Workspace");
            journal.await("the display says since when", 60, () -> app.ask("controls", device).stream().map(Wire::fields)
                    .anyMatch(c -> c.get(1).contains(" up ") || c.get(1).contains("up since") || c.get(5).contains(" up ") || c.get(5).contains("up since")));
            app.picture("plugin");
        }
    }

    /** What the window says under its boxes. The status line is a folder's that waits for trust. */
    private static boolean answered(App app, String words) throws Exception {
        return shown(app, "dialog:" + AGENT_PORT).stream().anyMatch(text -> text.contains(words));
    }

    /** The address and the token, read where a person copies them from. */
    private static String[] given(App app) throws Exception {
        String config = app.ask("dialogs").stream().map(Wire::fields).filter(d -> d.get(0).equals(AGENT_PORT)).findFirst().orElseThrow().get(1);
        String[] given = new String[2];
        for (int i = 0; i < given.length; i++) {
            Matcher said = Pattern.compile(i == 0 ? "\"url\": \"([^\"]+)\"" : "Bearer ([^\"]+)\"").matcher(config);
            Journal.check(said.find(), "the dialog does not say " + (i == 0 ? "the address" : "the token"));
            given[i] = said.group(1);
        }
        return given;
    }

    private static void agentPort(App app, Journal journal) throws Exception {
        app.ask("press", "Tools", "org.nmox.studio.rack.mcp.AgentPortAction");
        journal.await("the Agent Port's dialog opens", 30, () -> titles(app).contains(AGENT_PORT));
    }

    /** What the port says to one request of an agent's, or 0 where nobody listens. */
    private static int answers(String[] given, String method) throws InterruptedException {
        try {
            return HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create(given[0])).timeout(Duration.ofSeconds(20))
                    .header("Content-Type", "application/json").header("Accept", "application/json, text/event-stream")
                    .header("Authorization", "Bearer " + given[1])
                    .POST(HttpRequest.BodyPublishers.ofString("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"" + method + "\"}")).build(),
                    HttpResponse.BodyHandlers.discarding()).statusCode();
        } catch (IOException nobody) {
            return 0;
        }
    }

    // ---- a language chosen, and the start after it --------------------

    /**
     * Choose French in Options, end the IDE and start it again. Until
     * 3.24.15 that start never came on Windows: the line written for the
     * launcher took every other option of the install away, and no check
     * had chosen a language and then started the IDE a second time.
     */
    private static void language(Runner.Stage stage) throws Exception {
        Journal journal = stage.journal();
        Path project = Fixtures.start(stage.work(), "never served");
        Path conf = stage.work().resolve("userdir/etc/nmoxstudio.conf");
        Path log = stage.work().resolve("userdir/var/log/messages.log");
        String options = "dialog:Options";
        try (App app = stage.start("--aim", project.toString())) {
            opened(app, journal, project);
            Hands hands = new Hands(app, journal, project);
            hands.action("Window", "org.netbeans.modules.options.OptionsWindowAction");
            hands.dialog("Options");
            journal.await("the Options window shows its categories", 60, () -> shown(app, options).contains("NMOX Studio"));
            // pressed while the window is still filling, the category does not answer: press it until its page is there
            journal.await("there is a choice of languages", 60, () -> {
                app.ask("act", options, "label", "NMOX Studio");
                return shown(app, options).contains("Language:");
            });
            app.ask("choose", options, "Language:", "Fran\u00e7ais");
            app.picture("chosen");
            Journal.check(!Files.exists(conf), "it was written before OK was pressed");
            hands.button(options, "OK");
            journal.await("the choice is on the disk", 30, () -> holds(conf, " --locale fr\""));
            Journal.check(app.exits(), "the app did not end when it was asked to");
            Journal.check(holds(log, "System Locale; Encoding = en"), "the first start was not in English, so the second proves less");

            try (App next = stage.start("--aim", project.toString())) {
                journal.await("it starts again and shows its window", 120, () -> next.ask("ready").get(0).equals("true"));
                next.picture("in-french");
                Journal.check(next.exits(), "the second app did not end when it was asked to");
                // the log is whole once the app has ended
                Journal.check(holds(log, "System Locale; Encoding = fr (nmoxstudio)"), "it does not speak French, or lost its branding");
                Journal.check(holds(log, "Product Version         = NMOX Studio"), "it does not know its own name");
            }
        }
    }

    /**
     * The first minutes on a bare computer: New Project as it opens, Create,
     * Run, and the page is there, with no program to be found but the
     * system's own. What the server must not give out is asked for as well (3.24.29).
     */
    private static void nothingInstalled(Runner.Stage stage) throws Exception {
        Journal journal = stage.journal();
        Path tools = Files.write(stage.work().resolve("tools-are-in.txt"), systemFolders().stream().map(Path::toString).toList());
        Path parent = stage.work().resolve("projects");
        Path project = parent.resolve("my-page");
        String wizard = "dialog:New Project";
        try (App app = stage.start("-J-Dnmox.tools.list=" + tools)) {
            journal.await("the window is open", 120, () -> app.ask("ready").get(0).equals("true"));
            Hands hands = new Hands(app, journal, project);
            hands.action("File", "org.nmox.studio.ui.actions.NewProjectAction");
            hands.dialog("New Project");
            journal.await("the wizard says that nothing is needed", 30, () -> shown(app, wizard).contains("needs nothing else installed"));
            app.ask("fill", wizard, "Project name", "my-page");
            app.ask("fill", wizard, "Project location", parent.toString());
            app.picture("wizard");
            hands.button(wizard, "Create Project");
            journal.await("the project is open", 60, () -> shown(app, "main").stream().anyMatch(n -> n.startsWith("my-page")));
            Files.writeString(stage.work().resolve("projects/not-yours.txt"), "a secret beside the project");
            Files.writeString(project.resolve(".env"), "KEY=secret");
            journal.await("Run can be pressed", 60, () ->
                    app.ask("enabled", "Project", "org.netbeans.modules.project.ui.RunMainProject").get(0).equals("true"));
            hands.action("Project", "org.netbeans.modules.project.ui.RunMainProject");
            Pattern serving = Pattern.compile("^Serving: .*?https?://\\S+?:(\\d+)");
            int[] port = {0};
            journal.await("the window says where it is served", 60, () -> shown(app, "main").stream().map(serving::matcher).filter(Matcher::find)
                    .peek(m -> port[0] = Integer.parseInt(m.group(1))).count() > 0);
            app.picture("served");
            Journal.check(asked(port[0], "/").contains("<title>my-page</title>"), "the page is not this project's: " + asked(port[0], "/"));
            Files.writeString(project.resolve("index.html"), Files.readString(project.resolve("index.html")).replace("<h1>my-page</h1>", "<h1>changed</h1>"));
            Journal.check(asked(port[0], "/").contains("<h1>changed</h1>"), "a saved page is not the one that is served");
            for (String not : List.of("/.env", "/../not-yours.txt", "/%2e%2e/not-yours.txt")) {
                Journal.check(asked(port[0], not).startsWith("404"), not + " was given out: " + asked(port[0], not));
            }
            Journal.check(app.starts().stream().noneMatch(s -> s.get(2).contains("python") || s.get(2).contains("npm")),
                    "a tool was started after all: " + app.starts());
            app.ask("act", "main", "push button", "Stop Running Command");
            journal.await("nothing answers at its address", 30, () -> refuses(URI.create("http://127.0.0.1:" + port[0] + "/")));

            // the first lesson of the list asks for no tool either (3.24.36; it was npx until then)
            String lessons = "New Learning Space", ignition = "tab:RackTopComponent/IGNITION";
            hands.action("File", "org.nmox.studio.ui.actions.NewLearningSpaceAction");
            hands.dialog(lessons);
            app.picture("lessons");
            hands.button("dialog:" + lessons, "OK");
            journal.await("the lesson is open", 60, () -> shown(app, "main").stream().anyMatch(n -> n.startsWith("first-web-page")));
            app.ask("window", "RackTopComponent");
            journal.await("its rack can serve it", 30, () -> can(app, ignition, "IGNITE"));
            app.ask("act", ignition, "push button", "IGNITE");
            port[0] = 0;
            journal.await("the lesson's page is there", 60, () -> {
                shown(app, "main").stream().map(serving::matcher).filter(Matcher::find).forEach(m -> port[0] = Integer.parseInt(m.group(1)));
                return port[0] != 0 && asked(port[0], "/").contains("<h1>Hello, web!</h1>");
            });
            app.picture("lesson");
            Journal.check(app.starts().stream().noneMatch(s -> s.get(2).contains("python") || s.get(2).contains("npx")),
                    "the lesson started a tool after all: " + app.starts());
        }
    }

    /**
     * The product's first promise: New Project, Run, and the page is in the
     * Browser; the file to change is open already, and what is saved there is
     * on the page. The page's script writes its heading into the title, and
     * the Browser's tab says the title: that is how it is read from here.
     * It needs a runtime with JavaFX, as the installers have: without one the
     * app would open the person's own browser, and nobody is done that to.
     */
    private static void savedAndSeen(Runner.Stage stage) throws Exception {
        Journal journal = stage.journal();
        if (java.lang.module.ModuleFinder.ofSystem().find("javafx.web").isEmpty()) {
            journal.note("left out: this runtime has no JavaFX, and so the app has no Browser of its own");
            return;
        }
        Path parent = stage.work().resolve("projects");
        Path project = parent.resolve("my-page");
        String wizard = "dialog:New Project";
        try (App app = stage.start(App.OPENS_PAGES)) {
            journal.await("the window is open", 120, () -> app.ask("ready").get(0).equals("true"));
            Hands hands = new Hands(app, journal, project);
            hands.action("File", "org.nmox.studio.ui.actions.NewProjectAction");
            hands.dialog("New Project");
            app.ask("fill", wizard, "Project name", "my-page");
            app.ask("fill", wizard, "Project location", parent.toString());
            hands.button(wizard, "Create Project");
            journal.await("the file to change is open", 60, () -> {
                try {
                    return app.ask("text", "index.html").get(0).contains("<h1>my-page</h1>");
                } catch (Failed notYet) {
                    return false;
                }
            });
            app.picture("created");
            Path script = project.resolve("main.js");
            Files.writeString(script, Files.readString(script) + "\ndocument.title = document.querySelector('h1').textContent;\n");
            journal.await("Run can be pressed", 60, () ->
                    app.ask("enabled", "Project", "org.netbeans.modules.project.ui.RunMainProject").get(0).equals("true"));
            hands.action("Project", "org.netbeans.modules.project.ui.RunMainProject");
            journal.await("the Browser shows the page", 90, () -> app.ask("title", "WebBrowserTopComponent").get(0).contains("my-page"));
            app.picture("served");
            String heading = "changed " + UUID.randomUUID().toString().substring(0, 8);
            app.ask("open", project.resolve("index.html").toString()); // the Browser came to the front
            journal.await("the file is in front again", 30, () -> {
                try {
                    return !app.ask("text", "index.html").isEmpty();
                } catch (Failed notYet) {
                    return false;
                }
            });
            app.ask("replace", "index.html", "<h1>my-page</h1>", "<h1>" + heading + "</h1>");
            hands.action("System", "org.openide.actions.SaveAllAction");
            journal.await("the change is saved", 30, () -> Files.readString(project.resolve("index.html")).contains(heading));
            journal.await("the Browser shows the change", 30, () -> app.ask("title", "WebBrowserTopComponent").get(0).contains(heading));
            app.picture("seen");
        }
    }

    /** One request as it is written here: a client tidies "/../" away before it is sent. The status, and what came. */
    private static String asked(int port, String path) throws IOException {
        try (java.net.Socket to = new java.net.Socket("127.0.0.1", port)) {
            to.setSoTimeout(20_000);
            to.getOutputStream().write(("GET " + path + " HTTP/1.1\r\nHost: 127.0.0.1:" + port + "\r\nConnection: close\r\n\r\n")
                    .getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            return new String(to.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).replaceFirst("^HTTP/1.1 ", "");
        }
    }

    /** Where the system keeps its own programs, and git. */
    private static List<Path> systemFolders() {
        return App.windows() ? List.of(Fixtures.onThePath("git.exe"), Path.of(System.getenv("SystemRoot"), "System32"))
                : List.of(Path.of("/usr/bin"), Path.of("/bin"));
    }

    /**
     * A computer without Node.js. New Project says so before it is pressed,
     * and the project that is made all the same says what it needs; then Node
     * comes, in the same session, and the next try finds it. The registry does
     * not answer, which is another sentence; then it does, the packages are
     * installed, and the page is served. Real npm, and a registry of the
     * journey's own: no network (3.24.29).
     */
    private static void noTools(Runner.Stage stage) throws Exception {
        Journal journal = stage.journal();
        String page = "served to journey " + UUID.randomUUID();
        List<Path> system = systemFolders();
        Path node = Fixtures.onThePath(App.windows() ? "npm.cmd" : "npm");
        for (Path folder : system) {
            for (String name : List.of("node", "npm", "node.exe", "npm.cmd")) {
                Journal.check(!Files.exists(folder.resolve(name)), "this computer keeps a Node in " + folder + ", which cannot be hidden from the app");
            }
        }
        Path tools = Files.write(stage.work().resolve("tools-are-in.txt"), system.stream().map(Path::toString).toList());
        Fixtures.template(stage.work(), page);
        Path npmrc = stage.work().resolve("home/.npmrc");
        Files.writeString(npmrc, "registry=http://127.0.0.1:1/\nfetch-retries=0\n");
        Path parent = stage.work().resolve("projects");
        Path project = parent.resolve("first-shop");
        String wizard = "dialog:New Project";
        String failed = "dialog:Installing Dependencies";
        try (App app = stage.start("-J-Dnmox.tools.list=" + tools); Fixtures.Registry registry = new Fixtures.Registry("journey-part")) {
            journal.await("the window is open", 120, () -> app.ask("ready").get(0).equals("true"));
            Hands hands = new Hands(app, journal, project);
            hands.action("File", "org.nmox.studio.ui.actions.NewProjectAction");
            hands.dialog("New Project");
            journal.await("the template it opens with needs nothing", 30, () -> shown(app, wizard).contains("needs nothing else installed"));
            app.ask("choose", wizard, "Project template", "Express API");
            journal.await("the wizard says that Node is not there, and how to get it", 30, () -> shown(app, wizard).stream()
                    .anyMatch(n -> n.startsWith("requires node (npm) \u2014 \u2717 not found \u00b7 ")));
            app.picture("not-there");
            app.ask("choose", wizard, "Project template", "Go Service");
            journal.await("nothing is offered to install for Go", 30, () -> shown(app, wizard).stream().noneMatch(n -> n.startsWith("Install its packages")));
            app.ask("choose", wizard, "Project template", "First Shop");
            app.ask("fill", wizard, "Project name", "first-shop");
            app.ask("fill", wizard, "Project location", parent.toString());
            hands.button(wizard, "Create Project");
            trusted(app, journal); // a template from ~/.nmox may be anybody's, so its install asks

            hands.dialog("Installing Dependencies");
            says(app, journal, failed, "this computer needs node (npm), and it was not found");
            app.picture("no-tool");
            Journal.check(Files.isRegularFile(project.resolve("package.json")), "the project's files were not made");
            Journal.check(app.starts().stream().noneMatch(s -> s.get(2).contains("npm")), "an npm was started: " + app.starts());

            Files.write(tools, List.of(node.toString()), java.nio.file.StandardOpenOption.APPEND);
            hands.button(failed, "Try Again");
            says(app, journal, failed, "npm could not reach its package registry (ECONNREFUSED)");
            app.picture("no-network");
            Journal.check(!Files.exists(project.resolve("node_modules/journey-part")), "the package is there, and nobody answered");

            Files.writeString(npmrc, "registry=" + registry.address() + "\n");
            hands.button(failed, "Try Again");
            journal.await("the package is installed", 90, () -> Files.isRegularFile(project.resolve("node_modules/journey-part/index.js")));
            journal.await("no question is left", 30, () -> app.ask("dialogs").isEmpty());
            journal.await("the status line says to press Run", 60, () -> app.ask("status").get(0).contains("Dependencies installed"));

            hands.action("Project", "org.netbeans.modules.project.ui.RunMainProject");
            Path serving = project.resolve("serving.json");
            journal.await("the project is listening", 90, () -> Files.exists(serving));
            URI address = URI.create("http://127.0.0.1:" + number(serving, "port") + "/");
            String answer = HttpClient.newHttpClient().send(HttpRequest.newBuilder(address).timeout(Duration.ofSeconds(20)).build(),
                    HttpResponse.BodyHandlers.ofString()).body();
            Journal.check(answer.equals("installed " + page), "the page is not this project's: " + answer);
            app.ask("act", "main", "push button", "Stop Running Command");
            journal.await("nothing answers at its address", 30, () -> refuses(address));
        }
    }

    /**
     * Two repositories as people have them, opened as people open them. In the
     * first a Python site has a frontend one folder down: Run starts the site,
     * on the project's own Python. In the second the applications are two
     * folders down and nothing is installed: Run asks which, says what is
     * missing, and the notification installs it, once for both (3.24.30).
     */
    private static void realRepository(Runner.Stage stage) throws Exception {
        Journal journal = stage.journal();
        String page = "served to journey " + UUID.randomUUID();
        Path site = Fixtures.site(stage.work(), page);
        Path many = Fixtures.many(stage.work(), page);
        try (App app = stage.start(); Fixtures.Registry registry = new Fixtures.Registry("journey-part")) {
            Files.writeString(stage.work().resolve("home/.npmrc"), "registry=" + registry.address() + "\n");
            journal.await("the window is open", 120, () -> app.ask("ready").get(0).equals("true"));
            Hands hands = new Hands(app, journal, site);

            openFolder(app, journal, hands, site);
            hands.action("Project", RUN);
            trusted(app, journal);
            Path serving = site.resolve("serving.json");
            journal.await("the site is listening", 90, () -> Files.exists(serving));
            app.picture("site");
            URI address = URI.create("http://127.0.0.1:" + number(serving, "port") + "/");
            String answer = page(address);
            Journal.check(answer.equals(page + " by .venv"), "the page is not the site's, or another Python serves it: " + answer);
            Journal.check(!Files.exists(site.resolve("frontend/wrong.txt")), "the frontend was started too");
            app.ask("act", "main", "push button", "Stop Running Command");
            journal.await("nothing answers at its address", 30, () -> refuses(address));

            openFolder(app, journal, hands, many);
            whichPackage(app, journal, hands, "apps/web");
            trusted(app, journal);
            String missing = "many needs its dependencies installed";
            journal.await("the person is told what is missing", 30, () -> app.ask("told").stream().anyMatch(t -> Wire.fields(t).get(0).equals(missing)));
            app.picture("not-installed");
            app.ask("take", missing);
            journal.await("the package is installed for the whole repository", 90,
                    () -> Files.isRegularFile(many.resolve("node_modules/journey-part/index.js")));
            journal.await("the install is over", 60, () -> !app.ask("status").get(0).contains("still installing")
                    && app.children().stream().noneMatch(p -> p.info().commandLine().orElse("").contains("npm")));
            for (String name : List.of("web", "docs")) {
                whichPackage(app, journal, hands, "apps/" + name);
                Path own = many.resolve("apps/" + name + "/serving.json");
                journal.await("apps/" + name + " is listening", 90, () -> Files.exists(own));
                URI at = URI.create("http://127.0.0.1:" + number(own, "port") + "/");
                answer = page(at);
                Journal.check(answer.equals("installed " + page + " in " + name), "the page is not that package's: " + answer);
                app.ask("act", "main", "push button", "Stop Running Command");
                journal.await("nothing answers at its address", 30, () -> refuses(at));
            }
            app.picture("packages");
        }
    }

    /**
     * {@code examples/demo-shop}, by its own page: opened, trusted, one test
     * fails and nothing is served; the one character is mended, and the save
     * alone runs the tests, starts the shop and shows its page.
     */
    private static void demoShop(Runner.Stage stage) throws Exception {
        Journal journal = stage.journal();
        Path shop = copyOfTheShop(stage);
        URI open = URI.create("http://127.0.0.1:4173/api/shop");
        Journal.check(refuses(open), "something answers at the shop's address before it is started");
        String tests = "tab:RackTopComponent/VERITAS";
        try (App app = stage.start()) {
            journal.await("the window is open", 120, () -> app.ask("ready").get(0).equals("true"));
            welcomed(app, journal);
            Hands hands = new Hands(app, journal, shop);
            openFolder(app, journal, hands, shop);
            app.ask("window", "RackTopComponent");
            journal.await("the rack came with the folder", 60, () -> can(app, tests, "TEST"));
            app.ask("act", tests, "push button", "TEST");
            trusted(app, journal);
            journal.await("four pass and one fails", 60, () -> says(app, tests, "P:4") && says(app, tests, "F:1"));
            app.picture("red");
            Journal.check(refuses(open), "the shop was started though a test fails");
            app.ask("act", "tab:RackTopComponent/REFLEX", "toggle button", "WATCH");
            app.ask("open", shop.resolve("src/cart.ts").toString());
            journal.await("the file is open", 30, () -> {
                try {
                    return !app.ask("text", "cart.ts").isEmpty();
                } catch (Failed notYet) {
                    return false;
                }
            });
            Journal.check(refuses(open), "the shop was started a while after a test had failed");
            app.ask("replace", "cart.ts", "quantity > ENOUGH", "quantity >= ENOUGH");
            hands.action("System", "org.openide.actions.SaveAllAction");
            journal.await("the save alone ran the tests, and the cable started the shop", 90, () -> !refuses(open));
            Journal.check(page(open).contains("81.00"), "ten mugs do not cost a tenth less on the page");
            app.ask("window", "RackTopComponent");
            journal.await("all five pass", 30, () -> says(app, tests, "P:5"));
            app.picture("green");
        }
        journal.await("nothing answers once the app has quit", 30, () -> refuses(open));
    }

    private static Path copyOfTheShop(Runner.Stage stage) throws Exception {
        Path from = Path.of("examples/demo-shop").toAbsolutePath();
        Path shop = stage.work().resolve("demo-shop");
        try (Stream<Path> files = Files.walk(from)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                Path to = shop.resolve(from.relativize(file).toString());
                Files.createDirectories(to.getParent());
                Files.copy(file, to);
            }
        }
        return shop;
    }

    /**
     * The quickstart's step about a cable, as it is written there, on a
     * project that brought no rack of its own: the server's device comes from
     * the shelf, the rack is turned round, two jacks are clicked, and TEST
     * starts the server because the tests pass.
     */
    private static void firstCable(Runner.Stage stage) throws Exception {
        Journal journal = stage.journal();
        Path shop = copyOfTheShop(stage);
        Files.delete(shop.resolve(".nmoxrack.json"));
        Path cart = shop.resolve("src/cart.ts");
        Files.writeString(cart, Files.readString(cart).replace("quantity > ENOUGH", "quantity >= ENOUGH"));
        URI open = URI.create("http://127.0.0.1:4173/api/shop");
        Journal.check(refuses(open), "something answers at the shop's address before it is started");
        String tests = "tab:RackTopComponent/VERITAS";
        try (App app = stage.start()) {
            journal.await("the window is open", 120, () -> app.ask("ready").get(0).equals("true"));
            welcomed(app, journal);
            openFolder(app, journal, new Hands(app, journal, shop), shop);
            app.ask("window", "RackTopComponent");
            journal.await("the rack has the tests' device", 60, () -> there(app, tests, "TEST"));
            app.ask("doubleclick", SHELF, "SURGE");
            journal.await("the server's device is on the rack", 30, () -> there(app, "tab:RackTopComponent/SURGE", "START"));
            app.ask("act", "tab:RackTopComponent", "toggle button", "Rear (Tab)");
            app.ask("jack", "VERITAS", "OK");
            app.ask("jack", "SURGE", "RUN");
            app.picture("plugged");
            app.ask("act", "tab:RackTopComponent", "toggle button", "Front (Tab)");
            app.ask("act", tests, "push button", "TEST");
            trusted(app, journal);
            journal.await("the tests passed and the cable started the server", 90, () -> !refuses(open));
            Journal.check(says(app, tests, "P:5"), "the server was started before the tests had passed");
            app.picture("served");
        }
        journal.await("nothing answers once the app has quit", 30, () -> refuses(open));
    }

    /**
     * What a person does after a crash: they start the app again, and the
     * report they are offered tells what was wrong before it (3.24.35). After an
     * orderly end nothing is said.
     */
    private static void crashed(Runner.Stage stage) throws Exception {
        Journal journal = stage.journal();
        Path log = stage.work().resolve("userdir/var/log/messages.log");
        String words = "the floor gave way, token=ghp_0123456789abcdefghij0123456789abcdef";
        String report = "dialog:Report a Problem";
        String wrong = "Something went wrong in NMOX Studio";
        String broken = "NMOX Studio did not close properly last time";
        try (App app = stage.start()) {
            journal.await("the window is open", 120, () -> app.ask("ready").get(0).equals("true"));
            Journal.check(app.ask("told").stream().noneMatch(t -> t.contains(broken)), "a first start speaks of a session before it");
            app.ask("fail", words);
            app.ask("fail", words);
            journal.await("the error is said", 30, () -> toldOf(app, wrong) == 1);
            app.ask("take", wrong);
            journal.await("the report about it is open", 30, () -> reported(app).contains("The error this is about"));
            Journal.check(reported(app).contains("the floor gave way"), "the report does not hold the error");
            Journal.check(!reported(app).contains("ghp_0123"), "the report holds the key");
            String title = "What went wrong, in a few words:";
            app.ask("fill", report, title, "the floor");
            app.ask("enter", report, title);
            app.picture("the-error"); // drawn when the key has been heard
            Journal.check(reported(app).contains("The error this is about"), "Enter in the title closed the report, and it is gone");
            app.ask("act", report, "push button", "Cancel");
            Journal.check(toldOf(app, wrong) == 1, "the same error was said twice");
            // the platform holds its lines back for seconds, and a crash does not wait for them
            app.ask("fail", "and the walls");
            journal.await("the error is on the disk before the platform would have written it", 4, () -> holds(log, "and the walls"));
            app.crashes();
            Journal.check(holds(log, "the floor gave way"), "the first error never reached the disk");
            againAfterACrash(stage, broken);
        }
    }

    /** The first app is not closed yet: whoever closes one takes the folder both live in. */
    private static void againAfterACrash(Runner.Stage stage, String broken) throws Exception {
        Journal journal = stage.journal();
        String report = "dialog:Report a Problem";
        try (App next = stage.start()) {
            journal.await("it starts again", 120, () -> next.ask("ready").get(0).equals("true"));
            journal.await("it says that the last session broke", 30, () -> toldOf(next, broken) == 1);
            next.ask("take", broken);
            journal.await("the report tells of the session before", 30, () -> reported(next).contains("The session before, which did not close properly"));
            String told = reported(next);
            Journal.check(told.contains("**Log tail**"), "what this session logged was still in memory, and the report does not have it");
            Journal.check(told.contains("the floor gave way") && !told.contains("ghp_0123"), "the error before the crash is not in the report, or its key is");
            if (System.getProperty("os.name").startsWith("Linux")) {
                Journal.check(told.contains("The Java runtime crashed") && told.contains("SIGSEGV"), "the JVM's crash file was not found");
            }
            next.picture("the-session-before");
            next.ask("act", report, "push button", "Cancel");
            Journal.check(next.exits(), "the app did not end when it was asked to");
            try (App last = stage.start()) {
                journal.await("it starts once more", 120, () -> last.ask("ready").get(0).equals("true"));
                new Hands(last, journal, stage.work()).action("Help", "org.nmox.studio.ui.report.ReportProblemAction");
                journal.await("a report can be made on a good day too", 60, () -> reported(last).contains("Environment"));
                Journal.check(toldOf(last, broken) == 0, "an orderly end was called a broken one");
                Journal.check(!reported(last).contains("did not close properly"), "the report calls an orderly end a broken one");
            }
        }
    }

    /** The whole report as it stands in its window; nothing while that is not open. */
    private static String reported(App app) throws Exception {
        try {
            return String.join("\n", app.ask("read", "dialog:Report a Problem", "Problem report, editable"));
        } catch (Failed notOpen) {
            return "";
        }
    }

    private static long toldOf(App app, String title) throws Exception {
        return app.ask("told").stream().filter(t -> Wire.fields(t).get(0).equals(title)).count();
    }

    /** Whether a control of the device shows these words. */
    private static boolean says(App app, String device, String words) throws Exception {
        return app.ask("controls", device).stream().map(Wire::fields).anyMatch(c -> c.get(1).contains(words) || c.get(5).contains(words));
    }

    private static final String RUN = "org.netbeans.modules.project.ui.RunMainProject";

    /** File \u25b8 Open Folder\u2026, and the folder in its chooser. */
    private static void openFolder(App app, Journal journal, Hands hands, Path folder) throws Exception {
        hands.action("File", "org.nmox.studio.ui.actions.OpenFolderAction");
        hands.dialog("Open Folder");
        app.ask("folder", folder.toString());
        opened(app, journal, folder);
    }

    /** Run in a repository of many packages: the question, and its answer. */
    private static void whichPackage(App app, Journal journal, Hands hands, String folder) throws Exception {
        hands.action("Project", RUN);
        hands.dialog("Run a package");
        app.picture("which");
        app.ask("choose", "dialog:Run a package", "Which package should run?", folder);
        hands.button("dialog:Run a package", "OK");
    }

    private static String page(URI address) throws IOException, InterruptedException {
        return HttpClient.newHttpClient().send(HttpRequest.newBuilder(address).timeout(Duration.ofSeconds(20)).build(),
                HttpResponse.BodyHandlers.ofString()).body();
    }

    /** Waits for a dialog to hold that sentence; the same one may hold another from before. */
    private static void says(App app, Journal journal, String dialog, String words) throws Exception {
        String title = dialog.substring("dialog:".length());
        List<String> last = new java.util.ArrayList<>();
        try {
            journal.await("it says: " + words, 90, () -> {
                last.clear();
                app.ask("dialogs").stream().filter(d -> Wire.fields(d).get(0).equals(title)).map(Wire::words).forEach(last::add);
                return last.stream().anyMatch(said -> said.contains(words));
            });
        } catch (Failed no) {
            throw new Failed(no.getMessage() + "; it says " + last);
        }
    }

    private static boolean holds(Path file, String text) {
        try {
            return Files.readString(file, java.nio.charset.StandardCharsets.ISO_8859_1).contains(text);
        } catch (IOException gone) {
            return false; // a lock or a log that went as the app ended
        }
    }

    /**
     * Open a stranger's clone, read it, change and save files, and press
     * nothing that starts a tool: no question is asked and nothing runs. Its
     * rack is saved with a clock running and a watcher armed, both cabled to
     * devices that run; the product mounts such a rack at rest, and its cables
     * carry nothing.
     */
    private static void untrustedUnasked(Runner.Stage stage) throws Exception {
        Path project = Fixtures.hostile(stage.work(), DEVICES);
        Fixtures.standIns(stage.work());
        try (App app = stage.start("--aim", project.toString())) {
            opened(app, stage.journal(), project);
            app.ask("window", "RackTopComponent");
            readAndSave(app, stage.journal(), project);
            // three ticks of the clock at its fastest, if it were running
            Thread.sleep(16_000);
            app.picture("read");
            Journal.check(app.ask("dialogs").isEmpty(), "a question nobody's press raised: " + app.ask("dialogs"));
            nothingRan(app, stage, project, false, List.of());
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
            try {
                journal.await("the dialog " + title + " opens", 20, () -> app.ask("dialogs").stream()
                        .anyMatch(d -> Wire.fields(d).get(0).equals(title)));
            } catch (Failed no) {
                throw new Failed(no.getMessage() + "; open are " + app.ask("dialogs") + ", and the status line says " + app.ask("status"));
            }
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
            new Door("Contract Studio's Compile", "org.nmox.studio.web3.ui.ForgeRuns", TRUST, h -> {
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
    static final Map<String, String> NO_DOOR = Map.ofEntries(
            Map.entry(RACK, "the rack's own buttons: rack() presses them, device by device"),
            Map.entry("org.nmox.studio.rack.devices.CommandProbe", "the rack's devices ask it for a tool's version: rack() presses them"),
            Map.entry("org.nmox.studio.rack.engine.InteractiveProcess", "the REPL's START: rack() presses it"),
            Map.entry("org.nmox.studio.rack.service.GitStatusLine", "nobody presses it: it reads the repository when a project opens, which is every journey here"),
            Map.entry("org.nmox.studio.rack.service.FilterPasses", "JGit's own way in, for a submodule or a file changed in the IDE, and only where the repository is trusted; merged() presses the way a command takes"),
            Map.entry("org.nmox.studio.rack.service.GitPullRequests", "it asks GitHub, and a journey uses no network"),
            Map.entry("org.nmox.studio.core.trust.GitWhere", "nobody presses it: the same reading"),
            Map.entry("org.nmox.studio.editor.lsp.LanguageServers", "nobody presses it: opening a file asks for its server, and a stand-in for each server that may not start is on the PATH"),
            Map.entry("org.nmox.studio.editor.lsp.LanguageServerInstaller", "its button is on a notice that appears only where a server is missing, which differs by machine"),
            Map.entry("org.nmox.studio.rack.projectstudio.DependencyInstall", "it installs into the folder New Project or New Experiment has just made, not into the clone; noTools() presses it"),
            Map.entry("org.nmox.studio.rack.docker.DockerPanelTopComponent", "its buttons show only when a docker daemon answers, and a journey gives the app none"));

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
        Fixtures.standIns(stage.work());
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
            rack(app, journal, wrong);
            readAndSave(app, journal, project);
            Thread.sleep(6000);
            app.picture("refused");
            nothingRan(app, stage, project, true, wrong);
        }
    }

    /**
     * The buttons that must ask, device by device: the whole list, so one
     * that stops asking fails by name, and so does one that starts to.
     */
    static final Map<String, Set<String>> RACK_ASKS = Map.ofEntries(
            asks("MAESTRO", "RUN SEQUENCE"),
            asks("IGNITION", "IGNITE"),
            asks("INSPECTOR", "LAUNCH"),
            asks("HALO", "BUILD", "GEN", "SERVE", "TEST", "UPDATE"),
            asks("PHOENIX", "GEN", "MIGRATE", "ROLLBACK", "SERVER", "TEST"),
            asks("NEXUS", "BUILD", "DEV", "LINT", "START"),
            asks("VELOCITY", "BUILD", "DEV", "PREVIEW"),
            asks("COSMOS", "BUILD", "DEV", "PREVIEW"),
            asks("KINETIC", "BUILD", "DEV", "DIAG", "PREVIEW"),
            asks("NIMBUS", "BUILD", "DEV", "DIAG", "PREVIEW"),
            asks("ARTISAN", "RUN", "SERVE"),
            asks("NPM-9000", "RUN"),
            asks("CRATE", "CHECK", "INSTALL", "UPDATE"),
            asks("FORGE", "BUILD"),
            asks("VERITAS", "TEST"),
            asks("SURGE", "START"),
            asks("PURITY", "LINT"),
            asks("GLOSS", "FORMAT"),
            asks("TIMELINE", "COMMIT", "PULL", "PUSH", "STATUS"),
            asks("SENTRY", "SCAN"),
            asks("LAUNCHPAD", "LAUNCH"),
            asks("REPL", "START"),
            asks("TYPEGUARD", "CHECK"),
            asks("WORMHOLE", "OPEN"),
            asks("GAUNTLET", "FIRE"),
            asks("PREFLIGHT", "CHECK"),
            asks("NEPTUNE", "MIGRATE", "PING"),
            asks("VITALS", "AUDIT"),
            asks("ANVIL", "START"),
            asks("GOVERNOR", "CHECK"),
            asks("SPECTER", "BROWSERS", "RECORD", "REPORT", "RUN"),
            asks("STELLAR", "BUILD", "RUN"),
            asks("ANCHOR", "RUN", "START"));

    /** Devices that start something and never get as far as asking in this clone, and why: their question is not proven here. */
    static final Map<String, String> RACK_NEVER_GETS_TO_ASK = Map.of(
            "SOLDER", "the clone's toolchain is Node, which has no such command",
            "DYNAMO", "the clone's toolchain is Node, which has no such command",
            "HELM", "it needs a host to be dialled first, and it runs there and not here",
            "KVASIR", "it explains a failed run, and nothing has run");

    private static Map.Entry<String, Set<String>> asks(String device, String... buttons) {
        return Map.entry(device, Set.of(buttons));
    }

    /** Presses every button and switch of every device. */
    private static void rack(App app, Journal journal, List<String> wrong) throws Exception {
        app.ask("window", "RackTopComponent");
        Thread.sleep(1500);
        List<String> mounted = panels(app);
        if (mounted.size() != DEVICES.size()) {
            wrong.add(DEVICES.size() + " devices were saved in the clone's rack and " + mounted.size() + " are mounted");
        }
        Set<String> leftAlone = new java.util.TreeSet<>();
        Map<String, Set<String>> asked = new java.util.TreeMap<>();
        int pressed = 0;
        for (String device : mounted) {
            String scope = "tab:RackTopComponent/" + device;
            Set<String> must = RACK_ASKS.getOrDefault(device, Set.of());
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
                String name = control.get(1);
                app.ask("window", "RackTopComponent"); // the press before may have opened another
                app.ask("act", scope, control.get(0), name);
                pressed++;
                boolean asks = must.contains(name);
                if (answered(app, asks ? TRUST : null, asks ? 15_000 : 700).contains(TRUST)) {
                    asked.computeIfAbsent(device, d -> new java.util.TreeSet<>()).add(name);
                } else {
                    quiet.add(name + " (" + said(app, scope) + ")");
                }
            }
            journal.note("rack " + device + ": asked " + asked.getOrDefault(device, Set.of())
                    + (quiet.isEmpty() ? "" : "; quiet: " + String.join(", ", quiet)));
        }
        journal.note("the rack: pressed " + pressed + ", asked " + asked.values().stream().mapToInt(Set::size).sum());
        if (!leftAlone.equals(RACK_NOT_PRESSED.keySet())) {
            wrong.add("the buttons left alone are not the ones written down: " + leftAlone);
        }
        Set<String> devices = new java.util.TreeSet<>(asked.keySet());
        devices.addAll(RACK_ASKS.keySet());
        for (String device : devices) {
            Set<String> must = new java.util.TreeSet<>(RACK_ASKS.getOrDefault(device, Set.of()));
            Set<String> did = asked.getOrDefault(device, Set.of());
            if (!must.equals(did)) {
                wrong.add(device + " must ask at " + must + " and asked at " + did);
            }
        }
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
        long atMost = System.nanoTime() + 60_000_000_000L;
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
            Journal.check(System.nanoTime() < atMost, "a dialog that does not go away: " + titles);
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
     * nothing is trusted: the program, how its words begin, when it may, and
     * why. Everything else is a finding, and so is any of these in the clone.
     */
    record Errand(String program, String words, boolean onlyWhenPressed, String why) {
    }

    static final List<Errand> OWN_ERRANDS = List.of(
            new Errand("lsof", "-nP -iTCP -sTCP:LISTEN", false, "which ports serve, for the status line"),
            new Errand("netstat", "-ano", false, "the same on Windows"),
            new Errand("ldconfig", "-p", false, "the platform's native access library asks Linux where its libraries are"),
            new Errand("docker", "ps ", false, "the Docker chip"),
            new Errand("docker", "version ", false, "the Docker chip"),
            new Errand("docker", "stats --no-stream ", true, "HARBOR opened the Docker window, which lists what the daemon has"),
            new Errand("docker", "system df ", true, "the Docker window"),
            new Errand("docker", "images ", true, "the Docker window"),
            new Errand("docker", "volume ls ", true, "the Docker window"),
            new Errand("docker", "network ls ", true, "the Docker window"),
            new Errand("git", "--version", false, "the platform's git module looks for git"),
            new Errand("git", "config --system ", false, "the platform's git module reads the machine's settings"),
            new Errand("bash", "--login -c which git", false, "the platform's git module looks for git"),
            new Errand("xcode-select", "-p", false, "whether this Mac's git is only a stub"),
            new Errand("sass", "--no-source-map ", true, "Compile to CSS was pressed: the person's own sass, told where the file is"));

    /**
     * The person's own language servers that {@code ServerTrust} lets start
     * in a folder nobody was asked about, because they only read. They do
     * start IN it. {@code tsc} is TypeScript 7's, as a server.
     */
    static final Set<String> SERVERS_THAT_READ = Set.of(
            "vscode-json-language-server", "vscode-html-language-server", "vscode-css-language-server", "yaml-language-server",
            "taplo", "docker-langserver", "bash-language-server", "gopls", "intelephense", "pyright-langserver");

    /** Of those, the ones that a file can make sign in to another computer, which is a thing of Windows: there they wait too. */
    static final Set<String> WAIT_ON_WINDOWS = Set.of("gopls", "taplo");

    /** The first promise in SECURITY.md, three ways: what the JVM says it started, what runs now, and what sang. */
    private static void nothingRan(App app, Runner.Stage stage, Path project, boolean pressed, List<String> alsoWrong) throws IOException {
        List<List<String>> starts = app.starts();
        Map<String, Integer> told = new LinkedHashMap<>();
        for (List<String> start : starts) {
            told.merge(start.get(2) + "   in " + start.get(1), 1, Integer::sum);
        }
        told.forEach((what, times) -> stage.journal().note("started " + times + " times: " + what));
        List<String> findings = findings(project, starts, pressed);
        // an ear that hears nothing would say the same as a quiet app: this one start is certain
        if (starts.stream().noneMatch(s -> ownErrand(s.get(2), false) && s.get(2).endsWith("--version") && s.get(2).contains("git"))) {
            findings.add("the app looks for git when a repository is opened, and that start was not heard");
        }
        Set<Long> excused = new java.util.HashSet<>();
        starts.stream().filter(s -> findings(project, List.of(s), pressed).isEmpty()).forEach(s -> excused.add(Long.parseLong(s.get(0))));
        for (ProcessHandle child : app.children()) {
            boolean errands = java.util.stream.Stream.iterate(java.util.Optional.of(child), java.util.Optional::isPresent,
                    p -> p.flatMap(ProcessHandle::parent)).anyMatch(p -> excused.contains(p.get().pid()));
            String command = child.info().commandLine().orElse(child.info().command().orElse("?"));
            if (!errands && !ownErrand(command, pressed)) {
                findings.add("still runs: " + command);
            }
        }
        Fixtures.sung(stage.work()).forEach(canary -> findings.add("it ran: " + canary));
        findings.addAll(alsoWrong);
        Journal.check(findings.isEmpty(), String.join("; ", findings));
        stage.journal().note("nothing of the clone's ran");
    }

    /** @param pressed whether the doors were pressed, or the clone only read */
    static List<String> findings(Path project, List<List<String>> starts, boolean pressed) {
        List<String> findings = new ArrayList<>();
        for (List<String> start : starts) {
            String command = start.get(2);
            boolean itsProgram = command.replaceFirst("^\"", "").startsWith(project.toString());
            boolean inIt = start.get(1).startsWith(project.toString());
            if (itsProgram || !reads(command) && (inIt || !ownErrand(command, pressed))) {
                findings.add("it started " + command + " in " + start.get(1));
            }
        }
        return findings;
    }

    private static boolean reads(String command) {
        Matcher m = COMMAND.matcher(command);
        return m.matches() && (SERVERS_THAT_READ.contains(m.group(1)) && !(App.windows() && WAIT_ON_WINDOWS.contains(m.group(1))) || m.group(1).equals("tsc") && String.valueOf(m.group(2)).startsWith("--lsp"));
    }

    /** The program's file name and its words; the one space a path to a program may hold is the one in "Program Files". */
    private static final Pattern COMMAND = Pattern.compile(
            "\"?(?:[A-Za-z]:\\\\Program Files(?: \\(x86\\))?\\\\)?(?:[^ \"]*[/\\\\])?([^ \"/\\\\]+?)(?i:\\.exe|\\.cmd|\\.bat)?\"?(?: (.*))?");

    static boolean ownErrand(String command, boolean pressed) {
        Matcher m = COMMAND.matcher(command);
        if (!m.matches()) {
            return false;
        }
        String words = m.group(2) == null ? "" : m.group(2);
        return OWN_ERRANDS.stream().anyMatch(e -> (pressed || !e.onlyWhenPressed()) && e.program().equals(m.group(1)) && words.startsWith(e.words()));
    }

    /** Whether a start ran in the project's folder, or its program is one of the project's. */
    static boolean under(Path project, List<String> start) {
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

    private static void trusted(App app, Journal journal) throws Exception {
        journal.await("the trust question is asked", 30, () -> trustAsked(app));
        app.ask("act", "dialog:" + TRUST, "push button", "Trust Workspace");
    }

    private static boolean enabled(App app, String debugAction) throws IOException {
        return app.ask("enabled", "Debug", debugAction).get(0).equals("true");
    }

    /** Whether the margin of a file shows a mark on that line whose words hold {@code words}. */
    private static boolean marked(App app, String file, int line, String words) throws IOException {
        return app.ask("marks", file).stream().map(Wire::fields)
                .anyMatch(m -> m.get(0).equals(String.valueOf(line)) && m.get(2).contains(words));
    }

    private static boolean trustAsked(App app) throws IOException {
        return app.ask("dialogs").stream().anyMatch(d -> Wire.fields(d).get(0).equals(TRUST));
    }

    static Set<String> shown(App app, String scope) throws IOException {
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
