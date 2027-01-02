package org.nmox.studio.rack.engine;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Carries structured problems from rack tools (eslint, tsc) to anyone
 * who can show them - the editor module subscribes and turns them
 * into in-editor squiggles. Each tool replaces its own previous batch
 * per run, so stale problems vanish when a clean run completes.
 */
public final class DiagnosticsBus {

    /** One problem at a location. Line and column count from 1; column 0 means that the tool named none. */
    public record Problem(File file, int line, String message, boolean error, int column) {

        public Problem(File file, int line, String message, boolean error) {
            this(file, line, message, error, 0);
        }
    }

    public interface Listener {
        /** A tool published a fresh batch (possibly empty = all clear). */
        void published(String tool, List<Problem> problems);
    }

    private static final Map<String, List<Problem>> BY_TOOL = new ConcurrentHashMap<>();
    private static final List<Listener> LISTENERS = new CopyOnWriteArrayList<>();

    private DiagnosticsBus() {
    }

    public static void publish(String tool, List<Problem> problems) {
        BY_TOOL.put(tool, List.copyOf(problems));
        for (Listener l : LISTENERS) {
            l.published(tool, problems);
        }
    }

    public static void addListener(Listener l) {
        LISTENERS.add(l);
        // late subscribers get the current state
        for (Map.Entry<String, List<Problem>> e : BY_TOOL.entrySet()) {
            l.published(e.getKey(), e.getValue());
        }
    }

    /** The add's inverse (v2.84.0, the Agent Port's watch — listener symmetry). */
    public static void removeListener(Listener l) {
        LISTENERS.remove(l);
    }

    /** A defensive snapshot of every tool's current findings — the
     *  Agent Port's read (v2.54.0); batches are already immutable. */
    public static Map<String, List<Problem>> all() {
        return Map.copyOf(BY_TOOL);
    }

    /**
     * All problems for a file, across every tool. The squiggle layer
     * does not paint all of these: a language server's are the
     * platform client's to paint ({@code RackSquiggler.squiggled}).
     */
    public static List<Problem> problemsFor(File file) {
        List<Problem> result = new ArrayList<>();
        for (List<Problem> batch : BY_TOOL.values()) {
            for (Problem p : batch) {
                if (p.file().equals(file)) {
                    result.add(p);
                }
            }
        }
        return result;
    }
}
