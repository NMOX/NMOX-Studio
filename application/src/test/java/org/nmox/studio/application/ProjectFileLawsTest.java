package org.nmox.studio.application;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The laws of a file the product keeps beside a project, asked of all seven
 * at once. Such a file is somebody's work: it is checked in, merged, edited by
 * hand and shared between people on different versions, and the window that
 * shows it also writes it. Whatever cannot be read must never be written over.
 *
 * <p>Each window's own tests say how it speaks; this says what may happen to
 * the bytes. A new project file needs a row in {@link ProjectFile}.
 */
class ProjectFileLawsTest {

    @TempDir
    Path dir;

    private Path put(ProjectFile f, String text) throws Exception {
        return put(f, text.getBytes(StandardCharsets.UTF_8));
    }

    private Path put(ProjectFile f, byte[] bytes) throws Exception {
        return Files.write(dir.resolve(f.fileName), bytes);
    }

    private List<String> beside(ProjectFile f) throws Exception {
        try (Stream<Path> all = Files.list(dir)) {
            return all.map(p -> p.getFileName().toString()).filter(n -> !n.equals(f.fileName)).sorted().toList();
        }
    }

    private String fullDocument(ProjectFile f) {
        return f.written(f.full());
    }

    /** The window will not write, the bytes are as they were, and nothing was put beside them. */
    private void leftAlone(ProjectFile f, Path file, byte[] bytes, String why) throws Exception {
        ProjectFile.Read read = f.read(dir.toFile());
        assertThat(read.readOnly()).as("%s %s: the window must not write it", f.fileName, why).isTrue();
        assertThat(Files.readAllBytes(file)).as("%s %s: its bytes", f.fileName, why).isEqualTo(bytes);
        assertThat(beside(f)).as("%s %s: nothing beside it", f.fileName, why).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(ProjectFile.class)
    @DisplayName("what is saved is what is read back, and the window may write it")
    void roundTrip(ProjectFile f) throws Exception {
        String document = fullDocument(f);
        f.save(dir.toFile(), document);
        ProjectFile.Read read = f.read(dir.toFile());
        assertThat(read.readOnly()).isFalse();
        assertThat(read.kept()).isFalse();
        assertThat(new JSONObject(read.json()).similar(new JSONObject(document))).isTrue();
        assertThat(beside(f)).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(ProjectFile.class)
    @DisplayName("a file that is too big, or is not text, is not read and not written over")
    void unreadable(ProjectFile f) throws Exception {
        byte[] big = new byte[8 * 1024 * 1024 + 1];
        Arrays.fill(big, (byte) ' ');
        leftAlone(f, put(f, big), big, "over the cap");
        byte[] notText = {'{', (byte) 0xFF, (byte) 0xFE, '}'};
        leftAlone(f, put(f, notText), notText, "not UTF-8");
    }

    @ParameterizedTest
    @EnumSource(ProjectFile.class)
    @DisplayName("a merge git has not finished holds both people's work: not read, not copied, not written over")
    void conflicted(ProjectFile f) throws Exception {
        String text = "{\n<<<<<<< HEAD\n  \"version\": 1\n=======\n  \"version\": 1,\n>>>>>>> theirs\n}\n";
        leftAlone(f, put(f, text), text.getBytes(StandardCharsets.UTF_8), "conflicted");
    }

    @ParameterizedTest
    @EnumSource(ProjectFile.class)
    @DisplayName("a broken file is copied aside byte for byte before anything may be written over it")
    void broken(ProjectFile f) throws Exception {
        for (String text : List.of("{ not json at all", "\uFEFF{ not json at all", "[".repeat(100_000), "[1, 2]")) {
            for (String old : beside(f)) {
                Files.delete(dir.resolve(old));
            }
            Path file = put(f, text);
            ProjectFile.Read read = f.read(dir.toFile());
            assertThat(read.kept()).as(f.fileName).isTrue();
            assertThat(read.readOnly()).as(f.fileName).isFalse();
            assertThat(Files.readString(file)).isEqualTo(text);
            assertThat(beside(f)).containsExactly(f.fileName + ".bak");
            assertThat(Files.readString(dir.resolve(f.fileName + ".bak"))).isEqualTo(text);
        }
    }

    @ParameterizedTest
    @EnumSource(ProjectFile.class)
    @DisplayName("a broken file that cannot be copied is the only copy: the window must not write it")
    void brokenAndNoCopy(ProjectFile f) throws Exception {
        // every name a copy could take is taken by an earlier one
        Files.writeString(dir.resolve(f.fileName + ".bak"), "an earlier one");
        for (int n = 2; n <= 1000; n++) {
            Files.writeString(dir.resolve(f.fileName + "." + n + ".bak"), "an earlier one");
        }
        Path file = put(f, "{ not json at all");
        ProjectFile.Read read = f.read(dir.toFile());
        assertThat(read.kept()).as(f.fileName).isFalse();
        assertThat(read.readOnly()).as("%s: there is no copy of it anywhere", f.fileName).isTrue();
        assertThat(Files.readString(file)).isEqualTo("{ not json at all");
    }

    @ParameterizedTest
    @EnumSource(ProjectFile.class)
    @DisplayName("a newer NMOX Studio's file is not written over, whether or not this one can make sense of it")
    void newer(ProjectFile f) throws Exception {
        JSONObject readable = new JSONObject(fullDocument(f)).put("version", f.writes + 1).put("addedLater", "x");
        String text = readable.toString(2);
        leftAlone(f, put(f, text), text.getBytes(StandardCharsets.UTF_8), "newer");

        // the newer one keeps something else where this one looks for its own
        JSONObject strange = new JSONObject().put("version", f.writes + 1);
        for (String key : readable.keySet()) {
            Object was = readable.get(key);
            if (was instanceof JSONArray) {
                strange.put(key, new JSONArray(List.of("now", "names")));
            } else if (!key.equals("version")) {
                strange.put(key, new JSONArray(List.of(1)));
            }
        }
        text = strange.toString(2);
        leftAlone(f, put(f, text), text.getBytes(StandardCharsets.UTF_8), "newer, in another shape");
        text = new JSONObject().put("version", f.writes + 1).toString();
        leftAlone(f, put(f, text), text.getBytes(StandardCharsets.UTF_8), "newer, with none of today's keys");
    }

    @ParameterizedTest
    @EnumSource(ProjectFile.class)
    @DisplayName("line ends from Windows and a byte-order mark change nothing")
    void windowsText(ProjectFile f) throws Exception {
        String document = fullDocument(f);
        for (String text : List.of(document.replace("\n", "\r\n"), "\uFEFF" + document)) {
            put(f, text);
            ProjectFile.Read read = f.read(dir.toFile());
            assertThat(read.kept()).as("%s was taken for a broken file", f.fileName).isFalse();
            assertThat(read.readOnly()).isFalse();
            assertThat(new JSONObject(read.json()).similar(new JSONObject(document))).isTrue();
        }
    }

    @ParameterizedTest
    @EnumSource(ProjectFile.class)
    @DisplayName("a save puts a new file in the old one's place, so nobody ever reads half of one")
    void atomic(ProjectFile f) throws Exception {
        Path file = put(f, "the old bytes");
        Path old = Files.createLink(dir.resolve("old"), file);
        f.save(dir.toFile(), fullDocument(f));
        assertThat(Files.readString(old)).as("%s was written into, not replaced", f.fileName).isEqualTo("the old bytes");
        assertThat(beside(f)).containsExactly("old");
    }

    @ParameterizedTest
    @EnumSource(ProjectFile.class)
    @DisplayName("no key and no password is ever in the file, wherever the model holds one")
    void noSecret(ProjectFile f) {
        assertThat(fullDocument(f)).doesNotContain(ProjectFile.SECRET);
    }

    @Test
    @DisplayName("every file the product keeps beside a project is one of these seven")
    void allOfThem() throws Exception {
        Pattern named = Pattern.compile("\"(\\.nmox[a-z0-9]+\\.json)\"");
        TreeSet<String> found = new TreeSet<>();
        for (String module : List.of("core", "editor", "tools", "rack", "infra", "apiclient", "dbstudio", "web3",
                "project", "ui")) {
            Path main = Path.of("..", module, "src", "main", "java");
            try (Stream<Path> all = Files.walk(main)) {
                for (Path p : all.filter(p -> p.toString().endsWith(".java")).toList()) {
                    Matcher m = named.matcher(Files.readString(p));
                    while (m.find()) {
                        found.add(m.group(1));
                    }
                }
            }
        }
        // a suffix in another file's name, not a file of its own, is the rack's
        assertThat(found).as("a new project file needs a row in ProjectFile, so these laws are asked of it")
                .containsExactlyElementsOf(new TreeSet<>(Stream.of(ProjectFile.values()).map(f -> f.fileName).toList()));
    }
}
