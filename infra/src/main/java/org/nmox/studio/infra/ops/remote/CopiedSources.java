package org.nmox.studio.infra.ops.remote;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONException;

/**
 * What a Dockerfile's {@code COPY} and {@code ADD} lines take from the
 * project by name, as far as an upload needs to know it.
 *
 * <p>A folder of build output stays off the upload, because an image
 * builds its own. That is wrong for the Dockerfile that does not:
 * {@code COPY dist /usr/share/nginx/html} and
 * {@code COPY target/*.jar app.jar} take what was built on this machine,
 * and such a project could not be deployed at all (found by the first run
 * against a real docker, 2026-12-28). So what a line names travels, and
 * only that: the jar, not the rest of {@code target}.
 *
 * <p>A line this class does not understand (a variable in it, a path that
 * climbs, a here-document) names nothing. That is the older behaviour, and
 * the log names each folder that stayed.
 *
 * <p>Pure: text in, decisions out.
 */
final class CopiedSources {

    static final CopiedSources NONE = new CopiedSources(List.of());

    private final List<String[]> sources;

    private CopiedSources(List<String[]> sources) {
        this.sources = sources;
    }

    static CopiedSources parse(String dockerfile) {
        List<String[]> sources = new ArrayList<>();
        StringBuilder instruction = new StringBuilder();
        for (String raw : dockerfile.split("\r?\n", -1)) {
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) {
                continue; // docker drops these inside a continued instruction too
            }
            if (line.endsWith("\\")) {
                instruction.append(line, 0, line.length() - 1).append(' ');
                continue;
            }
            read(instruction.append(line).toString(), sources);
            instruction.setLength(0);
        }
        read(instruction.toString(), sources);
        return new CopiedSources(List.copyOf(sources));
    }

    private static void read(String instruction, List<String[]> sources) {
        String[] words = instruction.strip().split("\\s+", 2);
        String verb = words[0].toUpperCase(Locale.ROOT);
        if (words.length < 2 || !(verb.equals("COPY") || verb.equals("ADD"))) {
            return;
        }
        String rest = words[1];
        while (rest.startsWith("--")) {
            if (rest.startsWith("--from=")) {
                return; // from another stage or image, not from the project
            }
            String[] flag = rest.split("\\s+", 2);
            rest = flag.length < 2 ? "" : flag[1];
        }
        List<String> paths = new ArrayList<>();
        if (rest.startsWith("[")) {
            try {
                new JSONArray(rest).forEach(p -> paths.add(String.valueOf(p)));
            } catch (JSONException notAList) {
                return;
            }
        } else {
            paths.addAll(List.of(rest.split("\\s+")));
        }
        for (int i = 0; i < paths.size() - 1; i++) { // the last is where it goes
            String[] segments = segments(paths.get(i));
            if (segments != null) {
                sources.add(segments);
            }
        }
    }

    /** The path from the project's root, or null for one that names no folder this class can be sure of. */
    private static String[] segments(String path) {
        if (path.contains("$") || path.contains("\\") || path.contains("[") || path.startsWith("<<") || path.contains("://")) {
            return null;
        }
        List<String> segments = new ArrayList<>();
        for (String s : path.split("/")) {
            if (s.equals("..")) {
                return null;
            }
            if (!s.isEmpty() && !s.equals(".")) {
                segments.add(s);
            }
        }
        return segments.isEmpty() ? null : segments.toArray(new String[0]);
    }

    /**
     * Whether a line names this folder, or something in it. A bare
     * {@code *} names nothing: {@code COPY * /app} is {@code COPY . /app}
     * by another spelling, and says no more about build output.
     */
    boolean names(String folder) {
        String[] path = folder.split("/");
        return sources.stream().anyMatch(s -> s.length >= path.length && meets(s, path)
                && !s[path.length - 1].chars().allMatch(c -> c == '*' || c == '?'));
    }

    /** Whether a line takes this path: it is what the line names, under it, or on the way to it. */
    boolean take(String relative) {
        String[] path = relative.split("/");
        return sources.stream().anyMatch(s -> meets(s, path));
    }

    private static boolean meets(String[] source, String[] path) {
        for (int i = 0; i < Math.min(source.length, path.length); i++) {
            if (!DockerIgnore.segmentMatches(source[i], path[i])) {
                return false;
            }
        }
        return true;
    }
}
