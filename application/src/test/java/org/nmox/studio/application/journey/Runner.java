package org.nmox.studio.application.journey;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Runs journeys: scripted uses of the ASSEMBLED app whose outcome is
 * checked from outside it. Started by {@code scripts/journey.sh}.
 *
 * <p>Each journey is one attempt in one throwaway app. A failure keeps its
 * pictures, its log and its steps; nothing is tried again, so a journey
 * that fails one time in twenty is seen failing.
 */
public final class Runner {

    /** What a journey is handed. */
    record Stage(Path work, Path out, Journal journal, Starter starter) {

        App start(String... arguments) throws IOException {
            return starter.start(this, List.of(arguments));
        }
    }

    interface Starter {
        App start(Stage stage, List<String> arguments) throws IOException;
    }

    interface Journey {
        void travel(Stage stage) throws Exception;
    }

    private Runner() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 5) {
            System.err.println("usage: Runner <app dir> <agent jar> <jdk|own> <out dir> <journey|all|installs|debuggers|templates|talk>");
            System.exit(2);
        }
        Path app = Path.of(args[0]).toRealPath();
        Path agent = Path.of(args[1]).toRealPath();
        Path jdk = args[2].equals("own") ? null : Path.of(args[2]).toRealPath();
        Path out = Files.createDirectories(Path.of(args[3])).toRealPath();
        Starter starter = (stage, arguments) ->
                new App(app, agent, jdk, stage.work(), stage.out(), stage.journal(), arguments);
        if (args[4].equals("talk")) {
            talk(out, starter);
            return;
        }
        // a run that ends early must not leave an older run's word behind
        Files.deleteIfExists(out.resolve("verdict.txt"));
        Map<String, Journey> journeys = new java.util.LinkedHashMap<>(Journeys.ALL);
        journeys.putAll(Journeys.INSTALLS);
        journeys.putAll(Journeys.DEBUGGERS);
        journeys.putAll(Templates.ALL);
        journeys.putAll(Journeys.ALONE);
        List<String> names = switch (args[4]) {
            case "all" -> List.copyOf(Journeys.ALL.keySet());
            case "installs" -> List.copyOf(Journeys.INSTALLS.keySet());
            case "debuggers" -> List.copyOf(Journeys.DEBUGGERS.keySet());
            case "templates" -> List.copyOf(Templates.ALL.keySet());
            default -> List.of(args[4]);
        };
        List<String> failures = new ArrayList<>();
        for (String name : names) {
            if (!journeys.containsKey(name)) {
                System.err.println("no journey is called " + name + "; there are " + journeys.keySet());
                System.exit(2);
            }
            String why = run(name, journeys.get(name), Files.createDirectories(out.resolve(name)), starter);
            if (why != null) {
                failures.add(name + ": " + why);
            }
        }
        failures.forEach(f -> System.out.println("FAILED " + f));
        String verdict = verdict(names.size(), failures.size());
        Files.writeString(out.resolve("verdict.txt"), String.join("\n", failures) + (failures.isEmpty() ? "" : "\n") + verdict + "\n");
        System.out.println(verdict);
        System.exit(failures.isEmpty() ? 0 : 1);
    }

    static String verdict(int run, int failed) {
        return "Journeys run: " + run + ", Failures: " + failed;
    }

    /** @return why it failed, or null */
    static String run(String name, Journey journey, Path out, Starter starter) throws IOException {
        System.out.println("== journey " + name);
        Journal journal = new Journal(out);
        Path work = App.work(Path.of(System.getProperty("java.io.tmpdir")));
        List<App> apps = new java.util.concurrent.CopyOnWriteArrayList<>();
        // somebody presses Ctrl-C: what this journey started and made goes with it
        Thread onStop = new Thread(() -> {
            try {
                Outside.stop();
                for (App app : apps) {
                    app.close();
                }
                if (Files.exists(work)) {
                    App.delete(work, journal);
                }
            } catch (IOException ex) {
                System.err.println("left behind: " + work);
            }
        });
        Runtime.getRuntime().addShutdownHook(onStop);
        try {
            journey.travel(new Stage(work, out, journal, (stage, arguments) -> {
                App app = starter.start(stage, arguments);
                apps.add(app);
                return app;
            }));
            List<List<String>> starts = apps.stream().flatMap(app -> app.census().stream()).toList();
            starts.stream().map(s -> s.get(3)).distinct().sorted().forEach(who -> journal.note("processes were started by " + who));
            Starts.check(starts);
            journal.note("arrived");
            return null;
        } catch (Exception | LinkageError ex) {
            String why = ex instanceof Failed ? ex.getMessage() : ex.toString();
            journal.note("FAILED " + why);
            return why;
        } finally {
            Runtime.getRuntime().removeShutdownHook(onStop);
            if (Files.exists(work)) {
                App.delete(work, journal);
            }
            journal.close();
        }
    }

    /**
     * For writing a journey: an app that is spoken to by hand, one request
     * a line on the standard input, fields separated by tabs.
     */
    private static void talk(Path out, Starter starter) throws Exception {
        Journal journal = new Journal(out);
        Path work = App.work(Path.of(System.getProperty("java.io.tmpdir")));
        journal.note("work " + work);
        Fixtures.debugged(work);
        Fixtures.merged(work);
        Fixtures.committed(work);
        Fixtures.start(work, "hello");
        Fixtures.hostile(work, Journeys.DEVICES);
        Fixtures.standIns(work);
        BufferedReader in = new BufferedReader(new java.io.InputStreamReader(System.in, StandardCharsets.UTF_8));
        String[] arguments = in.readLine().replace("{work}", work.toString()).split("\t");
        try (App app = starter.start(new Stage(work, out, journal, starter), List.of(arguments))) {
            journal.note("app " + app.pid());
            for (String line = in.readLine(); line != null; line = in.readLine()) {
                try {
                    app.ask(line.replace("{work}", work.toString()).split("\t")).forEach(System.out::println);
                } catch (Failed no) {
                    System.out.println("NO " + no.getMessage());
                }
                System.out.println("--");
            }
        }
    }
}
