package org.nmox.studio.application.journey;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;

/** What a journey did, one line per step, on the console and in {@code steps.txt}. */
final class Journal implements AutoCloseable {

    private final long from = System.nanoTime();
    private final PrintStream file;
    private Callable<List<String>> whereItStands = List::of;

    Journal(Path out) throws IOException {
        file = new PrintStream(Files.newOutputStream(out.resolve("steps.txt")), true, StandardCharsets.UTF_8);
    }

    void note(String text) {
        String line = String.format(java.util.Locale.ROOT, "%6.1fs  %s", (System.nanoTime() - from) / 1e9, text);
        System.out.println(line);
        file.println(line);
    }

    @Override
    public void close() {
        file.close();
    }

    /** Who is asked, when an outcome never comes, what the app was doing instead. */
    void whereItStands(Callable<List<String>> app) {
        whereItStands = app;
    }

    private void tellWhereItStands() {
        try {
            whereItStands.call().forEach(this::note);
        } catch (Exception | LinkageError ex) {
            note("where the app stood could not be asked: " + ex);
        }
    }

    /** Waits for an outcome, and says how long it took or what never came. */
    void await(String outcome, int seconds, Callable<Boolean> there) throws Exception {
        long until = System.nanoTime() + seconds * 1_000_000_000L;
        while (!there.call()) {
            if (System.nanoTime() > until) {
                tellWhereItStands();
                throw new Failed("not within " + seconds + " s: " + outcome);
            }
            Thread.sleep(200);
        }
        note(outcome);
    }

    static void check(boolean holds, String otherwise) {
        if (!holds) {
            throw new Failed(otherwise);
        }
    }
}
