package org.nmox.studio.infra.ops.remote;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.nmox.studio.core.util.HeavyDirs;

/**
 * What a Dockerfile's {@code COPY} and {@code ADD} lines take out of the
 * project's build folders by name, as far as an upload needs to know it.
 *
 * <p>A folder of build output stays off the upload, because an image
 * builds its own. That is wrong for the Dockerfile that does not:
 * {@code COPY dist /usr/share/nginx/html} and
 * {@code COPY target/*.jar app.jar} take what was built on this machine,
 * and such a project could not be deployed at all (found by the first run
 * against a real docker, 2026-12-28). So what a line names travels, and
 * only that: the jar, not the rest of {@code target}. The name may stand in
 * an {@code ARG} or {@code ENV} with a value, as Spring's own guide has it
 * ({@code ARG JAR_FILE=target/*.jar}).
 *
 * <p>A source this class cannot read names nothing and is in
 * {@link #unread()}, so the log can say so.
 *
 * <p>Pure: text in, decisions out. The text is a stranger's, so the
 * sources, and the length of each, are capped.
 */
final class CopiedSources {

    static final CopiedSources NONE = new CopiedSources(List.of(), List.of());

    /** Sources that could lie in a build folder; a real Dockerfile has a few. */
    private static final int MAX_SOURCES = 40;
    private static final int MAX_LENGTH = 160;
    private static final int MAX_UNREAD = 5;

    private static final Pattern VARIABLE = Pattern.compile("\\$\\{(\\w+)([^}$]*)}|\\$(\\w+)");
    private static final Pattern ASSIGNED = Pattern.compile("(\\w+)=(\"[^\"]*\"|'[^']*'|\\S*)");
    private static final Pattern HERE_DOCUMENT = Pattern.compile("<<-?[\"']?([A-Za-z_]\\w*)[\"']?");

    private final List<String[]> sources;
    private final List<String> unread;

    private CopiedSources(List<String[]> sources, List<String> unread) {
        this.sources = sources;
        this.unread = unread;
    }

    static CopiedSources parse(String dockerfile) {
        Reader reader = new Reader();
        List<String> lines = Arrays.stream(dockerfile.split("\n", -1)).map(String::strip).toList();
        StringBuilder instruction = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.isEmpty() || line.startsWith("#")) {
                continue; // docker drops these inside a continued instruction too
            }
            if (line.endsWith("\\")) {
                instruction.append(line, 0, line.length() - 1).append(' ');
                continue;
            }
            String whole = instruction.append(line).toString();
            instruction.setLength(0);
            reader.read(whole);
            i = pastHereDocuments(whole, lines, i);
        }
        reader.read(instruction.toString());
        return new CopiedSources(List.copyOf(reader.sources), List.copyOf(reader.unread));
    }

    /** The last line of what a {@code RUN <<EOF} carries with it: a script, and no instructions of docker's. */
    private static int pastHereDocuments(String instruction, List<String> lines, int at) {
        if (!instruction.contains("<<") || !instruction.regionMatches(true, 0, "RUN", 0, 3)
                && !instruction.regionMatches(true, 0, "COPY", 0, 4) && !instruction.regionMatches(true, 0, "ADD", 0, 3)) {
            return at;
        }
        Matcher word = HERE_DOCUMENT.matcher(instruction);
        if (!word.find()) {
            return at;
        }
        int end = lines.subList(at + 1, lines.size()).indexOf(word.group(1));
        return end < 0 ? at : at + 1 + end;
    }

    private static final class Reader {

        final List<String[]> sources = new ArrayList<>();
        final List<String> unread = new ArrayList<>();
        final Map<String, String> values = new HashMap<>();

        void read(String instruction) {
            String[] words = instruction.strip().split("\\s+", 2);
            if (words.length < 2) {
                return;
            }
            switch (words[0].toUpperCase(Locale.ROOT)) {
                case "COPY", "ADD" -> copy(words[1]);
                case "ARG", "ENV" -> assign(words[1]);
                default -> { }
            }
        }

        private void assign(String rest) {
            Matcher one = ASSIGNED.matcher(rest);
            if (!one.lookingAt()) {
                String[] spaced = rest.split("\\s+", 2); // ENV NAME value; ARG NAME has none and changes nothing
                if (spaced.length == 2) {
                    values.put(spaced[0], unquoted(spaced[1]));
                }
                return;
            }
            do {
                values.put(one.group(1), unquoted(one.group(2)));
            } while (one.find());
        }

        private void copy(String rest) {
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
                    notRead(rest);
                    return;
                }
            } else {
                paths.addAll(List.of(rest.split("\\s+")));
            }
            for (int i = 0; i < paths.size() - 1; i++) { // the last is where it goes
                source(paths.get(i));
            }
        }

        private void source(String written) {
            if (written.startsWith("<<") || written.contains("://")) {
                return; // nothing of the project's
            }
            String path = written.length() > MAX_LENGTH ? null : filledIn(unquoted(written));
            if (path == null || path.length() > MAX_LENGTH || path.chars().anyMatch(c -> "$\\[]\"'".indexOf(c) >= 0)) {
                notRead(written);
                return;
            }
            List<String> segments = new ArrayList<>();
            for (String s : path.split("/")) {
                if (s.equals("..")) {
                    notRead(written);
                    return;
                }
                if (!s.isEmpty() && !s.equals(".")) {
                    segments.add(s);
                }
            }
            if (segments.stream().noneMatch(s -> HeavyDirs.isHeavy(s) || isPattern(s))) {
                return; // not in a build folder, so not this class's business
            }
            if (sources.size() >= MAX_SOURCES) {
                notRead(written);
                return;
            }
            sources.add(segments.toArray(new String[0]));
        }

        /** The path with its variables' values in it, or null when one has none in this file. */
        private String filledIn(String path) {
            String filled = path;
            for (int round = 0; round < 3 && filled.contains("$"); round++) { // a value may name another
                Matcher m = VARIABLE.matcher(filled);
                StringBuilder b = new StringBuilder();
                while (m.find()) {
                    String value = values.getOrDefault(m.group(1) != null ? m.group(1) : m.group(3), otherwise(m.group(2)));
                    if (value == null || b.length() + value.length() > MAX_LENGTH) {
                        return null;
                    }
                    m.appendReplacement(b, Matcher.quoteReplacement(value));
                }
                filled = m.appendTail(b).toString();
            }
            return filled;
        }

        /** What {@code ${NAME:-this}} says to use when the name has no value, or null. */
        private static String otherwise(String afterTheName) {
            if (afterTheName == null) {
                return null;
            }
            return afterTheName.startsWith(":-") ? afterTheName.substring(2) : afterTheName.startsWith("-") ? afterTheName.substring(1) : null;
        }

        private void notRead(String source) {
            if (unread.size() < MAX_UNREAD) {
                unread.add(DockerIgnore.printable(source));
            }
        }

        private static String unquoted(String s) {
            boolean quoted = s.length() >= 2 && (s.charAt(0) == '"' || s.charAt(0) == '\'') && s.charAt(s.length() - 1) == s.charAt(0);
            return quoted ? s.substring(1, s.length() - 1) : s;
        }
    }

    private static boolean isPattern(String segment) {
        return segment.indexOf('*') >= 0 || segment.indexOf('?') >= 0;
    }

    /** Sources no answer here takes account of, as the file has them; the first few. */
    List<String> unread() {
        return unread;
    }

    boolean isEmpty() {
        return sources.isEmpty();
    }

    /**
     * The sources that name this folder, or something in it. A bare
     * {@code *} names nothing: {@code COPY * /app} is {@code COPY . /app}
     * by another spelling, and says no more about build output.
     */
    CopiedSources naming(String folder) {
        String[] path = folder.split("/");
        return new CopiedSources(sources.stream().filter(s -> s.length >= path.length && meets(s, path)
                && !s[path.length - 1].chars().allMatch(c -> c == '*' || c == '?')).toList(), List.of());
    }

    /** Whether a source takes this path: it is what the source names, under it, or on the way to it. */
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
