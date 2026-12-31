package org.nmox.studio.application.journey;

import java.io.IOException;
import java.net.InetAddress;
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
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Every starter the New Project wizard offers, made with the wizard and used
 * the way its first minutes go: created, installed, run, tested, built. The
 * folder it is made in has a space in its name, as "My Projects" does.
 *
 * <p>They fetch what the starters name from npm's registry and Packagist, so
 * they are for a runner. {@code template-go-service}, {@code -rust-cli},
 * {@code -elixir-mix} and the two classic ones name nothing and need only
 * their own language, so they run without a network too.
 */
final class Templates {

    /** By the name {@code scripts/journey.sh} takes. */
    static final Map<String, Runner.Journey> ALL = new LinkedHashMap<>();

    /** By the product's own constant, what the wizard's list calls it. */
    static final Map<String, String> LISTED = new LinkedHashMap<>();

    private static final String ID = "org.netbeans.modules.project.ui.";
    private static final Map<String, String> ACTIONS = Map.of("Run", ID + "RunMainProject", "Build", ID + "BuildMainProject",
            "Test", ID + "TestProject");
    /** Typed as a person writes it; the wizard makes a folder's name of it. */
    private static final String TYPED = "Journey Shop";
    private static final String NAME = "journey-shop";
    private static final String TITLE = "<title>" + NAME + "</title>";

    /** An npm install and an Angular build on a Windows runner take minutes. */
    private static final int LONG = 600;

    private Templates() {
    }

    interface Use {
        void of(Made made) throws Exception;
    }

    static {
        String exe = App.windows() ? ".exe" : "";
        template("VANILLA", "Vanilla Web", made -> {
            made.installed();
            made.offers("Run");
            made.served("npm run dev", "", TITLE, "main.js", "#counter");
        });
        vite("VITE_REACT", "Vite + React", "src/main.jsx", "createRoot");
        vite("VITE_VUE", "Vite + Vue", "src/App.vue", "clicks");
        template("EXPRESS_API", "Express API", made -> {
            made.installed();
            made.offers("Run", "Test");
            made.served("npm run dev", "", "{\"name\":\"" + NAME + "\",\"status\":\"ok\"}", "health", "\"up\":true");
            made.ended("Test", "npm test", "pass 1");
        });
        vite("VITE_SOLID", "Vite + Solid", "src/index.jsx", "setCount");
        vite("VITE_SVELTE", "Vite + Svelte", "src/App.svelte", "clicks");
        template("TS_LIBRARY", "TypeScript Library", made -> {
            made.installed();
            made.offers("Run", "Build", "Test");
            made.refused("Run", "no dev, start or serve script");
            made.built("npm run build", "dist/index.js", "export function greet");
            made.holds("dist/index.d.ts", "greet(who: string): string");
            made.ended("Test", "npm test", "1 passed");
        });
        template("PYTHON_CLI", "Python CLI", made -> {
            made.offers("Run", "Test");
            made.ended("Run", "python3 -u main.py", "Hello, NMOX!");
            made.ended("Test", "python3 -m pytest", "1 passed");
        });
        template("GO_SERVICE", "Go Service", made -> {
            made.offers("Run", "Build", "Test");
            made.served("go run .", "", "Hello, NMOX!");
            made.ended("Test", "go test ./...", "ok ");
            made.built("go build ./...", "journeyshop" + exe, "");
        });
        template("RUST_CLI", "Rust CLI", made -> {
            made.offers("Run", "Build", "Test");
            made.ended("Run", "cargo run", "Hello, NMOX!");
            made.ended("Test", "cargo test", "1 passed");
            made.built("cargo build", "target/debug/" + NAME + exe, "");
            made.leaves("Cargo.lock");
        });
        template("ANGULAR", "Angular (standalone)", made -> {
            made.installed();
            made.offers("Run", "Build", "Test");
            made.served("npm start", "", "<app-root>", "main.js", "zoneless");
            made.ended("Test", "npm test", "1 passed");
            made.built("npm run build", "dist/" + NAME + "/browser/index.html", "<app-root>");
            made.underlined("src/app/app.component.html", "doubled()", "doubledd()",
                    "Property 'doubledd' does not exist on type 'App'", "npm", "install", "--save-dev", "--no-audit", "--no-fund",
                    "@angular/language-server", "@angular/language-service");
        });
        template("ELIXIR_MIX", "Elixir (mix)", made -> {
            made.offers("Run", "Build", "Test");
            made.ended("Run", "mix run");
            made.ended("Test", "mix test", "2 passed");
            made.holds("_build/test/lib/journey_shop/ebin/journey_shop.app", "");
            made.built("mix compile", "_build/dev/lib/journey_shop/ebin/journey_shop.app", "");
        });
        template("PHP_WEB", "PHP Web (LEMP)", made -> {
            made.pressed("CRATE", "INSTALL", "composer install");
            made.offers("Run", "Test");
            made.served("php -S 127.0.0.1:", "", TITLE, "api/health", "{\"ok\":true}");
            made.ended("Test", "./vendor/bin/phpunit", "OK (");
            made.leaves("composer.lock");
        });
        classic("CLASSIC_WEB_JQUERY", "Classic Web (jQuery)", "vendor/jquery-3.7.1.min.js", "jQuery v3.7.1");
        classic("CLASSIC_WEB_MOOTOOLS", "Classic Web (MooTools)", "vendor/mootools-core-1.6.0-compat.min.js", "MooTools");
    }

    private static void vite(String constant, String listed, String source, String says) {
        template(constant, listed, made -> {
            made.installed();
            made.offers("Run", "Build", "Test");
            made.served("npm run dev", "", TITLE, source, says);
            made.ended("Test", "npm test", "1 passed");
            made.built("npm run build", "dist/index.html", TITLE);
        });
    }

    private static void classic(String constant, String listed, String library, String says) {
        template(constant, listed, made -> {
            made.offers("Run");
            made.served("python3 -u -m http.server", "", TITLE, library, says);
        });
    }

    private static void template(String constant, String listed, Use use) {
        LISTED.put(constant, listed);
        ALL.put("template-" + constant.toLowerCase(Locale.ROOT).replace('_', '-'), stage -> make(stage, listed, use));
    }

    private static void make(Runner.Stage stage, String listed, Use use) throws Exception {
        Journal journal = stage.journal();
        Path parent = stage.work().resolve("my projects");
        Path project = parent.resolve(NAME);
        try (App app = stage.start()) {
            journal.await("the window is open", 120, () -> app.ask("ready").get(0).equals("true"));
            Journeys.Hands hands = new Journeys.Hands(app, journal, project);
            hands.action("File", "org.nmox.studio.ui.actions.NewProjectAction");
            hands.dialog("New Project");
            String wizard = "dialog:New Project";
            app.ask("fill", wizard, "Project name", TYPED);
            app.ask("fill", wizard, "Project location", parent.toString());
            app.ask("choose", wizard, "Project template", listed);
            app.picture("wizard");
            hands.button(wizard, "Create Project");
            Made made = new Made(stage, app, project, hands, new TreeSet<>());
            try {
                journal.await("the wizard has closed", 60, () -> app.ask("dialogs").isEmpty());
                journal.await("the project is open", 60, () -> Journeys.shown(app, "main").stream().anyMatch(n -> n.startsWith(NAME)));
                Journal.check(made.git("log", "--format=%s").equals("Initial commit \u2014 scaffolded by NMOX Studio"),
                        "it is not one commit of the wizard's: " + made.git("log", "--format=%s"));
                use.of(made);
                Set<String> left = new TreeSet<>(made.git("status", "--porcelain").lines().toList());
                Journal.check(left.equals(made.left()), "git shows " + left + " after all of it, and not " + made.left());
                Journal.check(app.ask("dialogs").isEmpty(), "a question or a warning came up: " + app.ask("dialogs"));
            } finally {
                evidence(stage, app);
            }
        }
    }

    /** What is kept of it either way; an app that is gone has nothing to say, and must not hide why. */
    private static void evidence(Runner.Stage stage, App app) {
        try {
            app.picture("used");
            stage.journal().note("dialogs " + app.ask("dialogs"));
            programs(app).forEach(p -> stage.journal().note("started " + p));
            Files.writeString(stage.out().resolve("output.txt"), String.join("\n----\n", app.ask("output")));
        } catch (IOException | Failed ex) {
            stage.journal().note("no more to see: " + ex.getMessage());
        }
    }

    /** Everything the app has started but git, which it asks for the state of the folder whenever it likes. */
    private static List<String> programs(App app) throws IOException {
        return app.starts().stream().map(s -> s.get(2)).filter(p -> !p.contains("git")).toList();
    }

    /** A project the wizard has made, and what a person does with it. {@code left}: what git may show at the end. */
    record Made(Runner.Stage stage, App app, Path project, Journeys.Hands hands, Set<String> left) {

        String git(String... words) throws Exception {
            List<String> line = new ArrayList<>(List.of("git", "--no-optional-locks", "-c", "i18n.logOutputEncoding=UTF-8"));
            line.addAll(List.of(words));
            return Outside.run(stage.work(), project, line.toArray(String[]::new));
        }

        /** The wizard's own npm install came to its end, and its lockfile is in the first commit. */
        void installed() throws Exception {
            journal().await("npm install has ended", LONG, () -> {
                if (!app.ask("dialogs").isEmpty()) {
                    throw new Failed("the install brought up " + app.ask("dialogs"));
                }
                return gone(" install");
            });
            journal().await("its lockfile is in the wizard's commit", 60, () -> git("ls-files", "package-lock.json").equals("package-lock.json")
                    && git("status", "--porcelain").isEmpty() && git("log", "--format=%s").lines().count() == 1);
        }

        /** Of Run, Build and Test exactly these can be pressed. */
        void offers(String... those) throws Exception {
            Set<String> can = new TreeSet<>();
            try {
                journal().await("exactly " + List.of(those) + " can be pressed", 60, () -> {
                    can.clear();
                    for (Map.Entry<String, String> action : ACTIONS.entrySet()) {
                        if (app.ask("enabled", "Project", action.getValue()).get(0).equals("true")) {
                            can.add(action.getKey());
                        }
                    }
                    return can.equals(Set.of(those));
                });
            } catch (Failed no) {
                throw new Failed(no.getMessage() + "; there were " + can);
            }
        }

        /** Presses it, and waits for the command to end with a zero and to have said those words. */
        void ended(String action, String command, String... words) throws Exception {
            hands.action("Project", ACTIONS.get(action));
            String said = end(command);
            Journal.check(said.contains("[exit 0]"), command + " did not end well: " + tail(said));
            Journal.check(!said.contains("no tests to run"), command + " ran no test: " + tail(said));
            for (String word : words) {
                Journal.check(said.contains(word), command + " did not say \"" + word + "\": " + tail(said));
            }
        }

        /** Presses Build: that file is written by it, and not by the Run before it, whose copy is taken away first. */
        void built(String command, String file, String text) throws Exception {
            Files.deleteIfExists(project.resolve(file));
            ended("Build", command);
            holds(file, text);
        }

        /** Presses it: nothing is started, and the status line says why. */
        void refused(String action, String why) throws Exception {
            List<String> before = programs(app);
            hands.action("Project", ACTIONS.get(action));
            journal().await(action + " says why it does nothing", 30, () -> app.ask("status").get(0).contains(why));
            Journal.check(programs(app).equals(before), action + " started something: " + programs(app) + " and not " + before);
        }

        /**
         * Installs a language server the way the catalogue says, misspells a
         * word in a file, opens it and finds that word underlined, with the
         * server's reason in the margin, because a spell checker draws the
         * same line; then takes it all back (ledger 140).
         */
        void underlined(String file, String right, String wrong, String says, String... install) throws Exception {
            Outside.run(stage.work(), project, install);
            Path source = project.resolve(file);
            String was = Files.readString(source);
            Journal.check(was.contains(right), file + " does not hold " + right);
            Files.writeString(source, was.replace(right, wrong));
            String name = source.getFileName().toString();
            new Journeys.Hands(app, journal(), source.getParent()).file(name);
            String word = wrong.substring(0, wrong.indexOf('('));
            List<String> waves = new ArrayList<>();
            try {
                journal().await(word + " is underlined in " + name, 120, () -> {
                    waves.clear();
                    waves.addAll(app.ask("underlined", name));
                    return waves.stream().map(w -> Wire.fields(w).get(1)).anyMatch(word::equals)
                            && app.ask("marks", name).stream().anyMatch(m -> Wire.fields(m).get(2).contains(says));
                });
            } catch (Failed no) {
                throw new Failed(no.getMessage() + "; underlined: " + waves + "; the margin: " + app.ask("marks", name) + "; told: " + app.ask("told"));
            } finally {
                app.picture("underlined");
            }
            journal().note("underlined " + waves + ", the margin says " + app.ask("marks", name));
            git("checkout", "--", ".");
        }

        private String end(String command) throws Exception {
            String[] said = {""};
            try {
                journal().await(command + " has ended", LONG, () -> {
                    String all = String.join("\n", app.ask("output"));
                    int from = all.lastIndexOf("$ " + command);
                    said[0] = from < 0 ? "" : all.substring(from);
                    return said[0].contains("[exit ");
                });
            } catch (Failed no) {
                throw new Failed(no.getMessage() + ": " + tail(said[0]));
            }
            return said[0];
        }

        /** Presses a button of the starter's own rack, and waits for what it started to be gone. */
        void pressed(String device, String button, String command) throws Exception {
            hands.window("RackTopComponent");
            hands.button("tab:RackTopComponent/" + device, button);
            journal().await(command + " has ended", LONG, () -> gone(command.substring(command.indexOf(' '))));
        }

        /** Whether a program was started in the project with those last words, and has ended. */
        private boolean gone(String words) throws IOException {
            List<List<String>> starts = app.starts().stream().filter(s -> Journeys.under(project, s) && s.get(2).endsWith(words)).toList();
            return !starts.isEmpty() && noneLeft(starts);
        }

        /** By the app's own children: Windows gives a number that is free to the next program at once. */
        private boolean noneLeft(List<List<String>> starts) {
            Set<String> now = new TreeSet<>();
            app.children().forEach(p -> now.add(String.valueOf(p.pid())));
            return starts.stream().noneMatch(s -> now.contains(s.get(0)));
        }

        /**
         * Presses Run, reads the address off the window, fetches from it, and
         * presses Stop.
         *
         * @param pages a path and what its answer must hold, and so on
         */
        void served(String command, String... pages) throws Exception {
            hands.action("Project", ACTIONS.get("Run"));
            String[] at = new String[1];
            Pattern url = Pattern.compile("^Serving: .*?(https?://\\S+?:\\d+)");
            try {
                journal().await("the window says where it is served", 180, () -> {
                    for (String name : Journeys.shown(app, "main")) {
                        Matcher m = url.matcher(name);
                        if (m.find()) {
                            at[0] = m.group(1);
                        }
                    }
                    return at[0] != null;
                });
            } catch (Failed no) {
                throw new Failed(no.getMessage() + ": " + tail(String.join("\n", app.ask("output"))));
            }
            for (int i = 0; i < pages.length; i += 2) {
                String[] answers = {""};
                String page = at[0] + "/" + pages[i];
                String holds = pages[i + 1];
                try {
                    journal().await(page + " holds " + holds, 60, () -> {
                        List<Answer> all = fetched(URI.create(page));
                        answers[0] = all.toString();
                        return all.stream().anyMatch(a -> a.status() == 200 && a.body().contains(holds));
                    });
                } catch (Failed no) {
                    throw new Failed(no.getMessage() + "; it is " + tail(answers[0]));
                }
            }
            Journal.check(String.join("\n", app.ask("output")).contains("$ " + command), "Run did not start " + command);
            app.picture("served");
            app.ask("act", "main", "push button", "Stop Running Command");
            journal().await("nothing answers there after Stop", 30, () -> fetched(URI.create(at[0] + "/")).isEmpty());
            journal().await("nothing it started is left", 30, () -> noneLeft(app.starts().stream().filter(s -> Journeys.under(project, s)).toList()));
        }

        void holds(String file, String text) throws IOException {
            Path built = project.resolve(file);
            Journal.check(Files.isRegularFile(built), file + " was not written");
            Journal.check(Files.size(built) > 0 && (text.isEmpty() || Files.readString(built).contains(text)), file + " does not hold " + text);
            journal().note(file + " was built");
        }

        /** What git may show at the end: a lockfile the person commits. */
        void leaves(String file) {
            left.add("?? " + file);
        }

        private Journal journal() {
            return stage.journal();
        }
    }

    /** What an address said; {@code status} is 0 where it was reached and did not get to an answer. */
    record Answer(int status, String body) {
    }

    /**
     * What each address of the host says: "localhost" is two, and a server
     * may listen on either. Empty where every one refuses the connection,
     * which is the only way to know that nobody is there.
     */
    static List<Answer> fetched(URI page) throws IOException, InterruptedException {
        List<Answer> answers = new ArrayList<>();
        for (InetAddress address : InetAddress.getAllByName(page.getHost())) {
            String host = address instanceof java.net.Inet6Address ? "[" + address.getHostAddress() + "]" : address.getHostAddress();
            URI there = URI.create(page.getScheme() + "://" + host + ":" + page.getPort() + page.getPath());
            try {
                // Java's client asks a plain address to change to HTTP/2 by default, and a dev server that waits
                // for web sockets never answers that (the product's CleartextHttp is why its own requests do not ask)
                HttpResponse<String> answer = HttpClient.newHttpClient().send(
                        HttpRequest.newBuilder(there).version(HttpClient.Version.HTTP_1_1).timeout(Duration.ofSeconds(20)).build(),
                        HttpResponse.BodyHandlers.ofString());
                answers.add(new Answer(answer.statusCode(), answer.body()));
            } catch (java.net.ConnectException refused) {
                // the other address, then
            } catch (IOException cutOff) {
                answers.add(new Answer(0, String.valueOf(cutOff)));
            }
        }
        return answers;
    }

    private static String tail(String text) {
        String line = text.strip();
        return line.length() < 700 ? line : "\u2026" + line.substring(line.length() - 700);
    }
}
