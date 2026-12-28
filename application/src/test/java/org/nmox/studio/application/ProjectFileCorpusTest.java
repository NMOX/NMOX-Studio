package org.nmox.studio.application;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.nmox.studio.apiclient.api.HttpFileCodec;
import org.nmox.studio.apiclient.api.HttpLibrary;
import org.nmox.studio.apiclient.api.WorkspaceIO;
import org.nmox.studio.apiclient.model.ApiModel;
import org.nmox.studio.apiclient.model.SendHistory;
import org.nmox.studio.core.util.Versions;
import org.nmox.studio.dbstudio.io.DbWorkspaceIO;
import org.nmox.studio.rack.devices.UserDevices;
import org.nmox.studio.rack.docker.DockerRecipes;
import org.nmox.studio.rack.projectstudio.LearningCatalog;
import org.nmox.studio.rack.projectstudio.UserPresets;
import org.nmox.studio.rack.projectstudio.UserProbes;
import org.nmox.studio.rack.projectstudio.UserTemplates;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * One full example of every file a person keeps, frozen as a release wrote
 * it, under {@code src/test/resources/compat/<release>/}. Every one of them
 * must still open with nothing lost, for as long as the product is used:
 * once somebody has a file, its format is forever
 * ({@code docs/engineering/compatibility.md}).
 *
 * <p>When a format gains a field: raise its version, so that an older NMOX
 * Studio opens the file read-only instead of dropping the field on its next
 * save, put something in the field in {@link ProjectFile#full}, and freeze the
 * next release's folder with {@code -Dnmox.compat.write=<release>}. Never
 * edit a folder of a release that is out.
 */
class ProjectFileCorpusTest {

    private static final Path CORPUS = Path.of("src", "test", "resources", "compat");

    private static final String PERSONAL_API = "personal-api.json";
    private static final String PERSONAL_DB = "personal-db.json";

    @TempDir
    Path dir;

    /** The file's name in the corpus: without its dot, or git and people would not see it. */
    private static String frozen(ProjectFile f) {
        return f.fileName.substring(1);
    }

    private static List<Path> releases() throws Exception {
        try (Stream<Path> all = Files.list(CORPUS)) {
            return all.filter(Files::isDirectory)
                    .sorted(Comparator.comparing(p -> p.getFileName().toString(), Versions::compare)).toList();
        }
    }

    @BeforeAll
    static void freeze() throws Exception {
        String release = System.getProperty("nmox.compat.write", "");
        if (release.isEmpty()) {
            return;
        }
        assertThat(release).as("-Dnmox.compat.write takes the version of the coming release").matches("\\d+\\.\\d+\\.\\d+");
        // a folder is what a release wrote; writing it again would make the past agree with the present
        assertThat(CORPUS.resolve(release)).as("frozen already; to write it again before it is out, delete it first").doesNotExist();
        List<Path> before = releases();
        Path folder = Files.createDirectory(CORPUS.resolve(release));
        copy(before.get(before.size() - 1).resolve("drop-ins"), folder.resolve("drop-ins"));
        for (ProjectFile f : ProjectFile.values()) {
            Files.writeString(folder.resolve(frozen(f)), f.written(f.full()) + "\n");
        }
        Files.writeString(folder.resolve(PERSONAL_API), WorkspaceIO.personalJson(sends()) + "\n");
        Files.writeString(folder.resolve(PERSONAL_DB), DbWorkspaceIO.personalJson(runs()) + "\n");
    }

    // ---- nothing is lost ----

    @ParameterizedTest
    @EnumSource(ProjectFile.class)
    @DisplayName("every release's file opens, may be written, and keeps everything it held")
    void nothingLost(ProjectFile f) throws Exception {
        int read = 0;
        for (Path release : releases()) {
            Path file = release.resolve(frozen(f));
            if (!Files.exists(file)) {
                continue; // the format is younger than that release
            }
            read++;
            String then = Files.readString(file);
            Files.writeString(f.in(dir.toFile()).toPath(), then);
            ProjectFile.Read now = f.read(dir.toFile());
            assertThat(now.readOnly()).as("%s of %s opens read-only", f.fileName, release.getFileName()).isFalse();
            assertThat(now.kept()).as("%s of %s was taken for a broken file", f.fileName, release.getFileName()).isFalse();
            assertThat(lost(new JSONObject(then), new JSONObject(now.json())))
                    .as("%s of %s: what the next save would drop or change", f.fileName, release.getFileName()).isEmpty();
        }
        assertThat(read).as("the corpus holds %s", f.fileName).isPositive();
    }

    @Test
    @DisplayName("every release's own-user files (send history, active environment, console history) keep everything")
    void nothingPersonalLost() throws Exception {
        for (Path release : releases()) {
            String api = Files.readString(release.resolve(PERSONAL_API));
            ApiModel.Workspace w = new ApiModel.Workspace();
            WorkspaceIO.applyPersonal(w, api);
            assertThat(lost(new JSONObject(api), new JSONObject(WorkspaceIO.personalJson(w)))).isEmpty();
            String db = Files.readString(release.resolve(PERSONAL_DB));
            assertThat(lost(new JSONObject(db),
                    new JSONObject(DbWorkspaceIO.personalJson(DbWorkspaceIO.personalHistory(db))))).isEmpty();
        }
    }

    /** What {@code then} says and {@code now} does not, as {@code path: then → now}. The version may move. */
    private static List<String> lost(JSONObject then, JSONObject now) {
        List<String> out = new ArrayList<>();
        for (String key : then.keySet()) {
            if (!key.equals("version")) {
                lost(key, then.get(key), now.opt(key), out);
            }
        }
        return out;
    }

    private static void lost(String at, Object then, Object now, List<String> out) {
        if (then instanceof JSONObject o && now instanceof JSONObject n) {
            o.keySet().forEach(key -> lost(at + "." + key, o.get(key), n.opt(key), out));
        } else if (then instanceof JSONArray o && now instanceof JSONArray n) {
            for (int i = 0; i < o.length(); i++) {
                lost(at + "[" + i + "]", o.get(i), n.opt(i), out);
            }
        } else if (!String.valueOf(then).equals(String.valueOf(now))) {
            out.add(at + ": " + then + " → " + now);
        }
    }

    // ---- a format does not grow by accident ----

    /** Keys that name a device's switch, a node's setting or a piece's field: what the catalogs hold, not the format. */
    private static Set<String> format(String document) {
        Set<String> out = new TreeSet<>(ProjectFile.keys(document));
        out.removeIf(k -> k.matches(".*\\.(state|props|params|variables)\\..*"));
        return out;
    }

    @ParameterizedTest
    @EnumSource(ProjectFile.class)
    @DisplayName("today's file has the keys and the version of the newest one frozen")
    void sameAsFrozen(ProjectFile f) throws Exception {
        List<Path> all = releases();
        String then = Files.readString(all.get(all.size() - 1).resolve(frozen(f)));
        String now = f.written(f.full());
        String how = "%s is written differently from release %s. If a field was added, removed or renamed, raise the"
                + " version it writes, so an older NMOX Studio opens it read-only and drops nothing; then freeze the"
                + " coming release with -Dnmox.compat.write=<release>";
        assertThat(format(now)).as(how, f.fileName, all.get(all.size() - 1).getFileName()).isEqualTo(format(then));
        assertThat(new JSONObject(now).getInt("version")).as(how, f.fileName, all.get(all.size() - 1).getFileName())
                .isEqualTo(new JSONObject(then).getInt("version")).isEqualTo(f.writes);
    }

    @ParameterizedTest
    @EnumSource(ProjectFile.class)
    @DisplayName("between two releases, a file with other keys has a higher version")
    void newKeysNewVersion(ProjectFile f) throws Exception {
        String before = null;
        for (Path release : releases()) {
            Path file = release.resolve(frozen(f));
            if (!Files.exists(file)) {
                continue;
            }
            String here = Files.readString(file);
            if (before != null) {
                assertGrewWithItsVersion(f.fileName + " of " + release.getFileName(), before, here);
            }
            before = here;
        }
    }

    private static void assertGrewWithItsVersion(String what, String before, String here) {
        if (!format(here).equals(format(before))) {
            assertThat(new JSONObject(here).getInt("version"))
                    .as("%s has other keys than the release before it. Raise the version it writes and freeze it again:"
                            + " the older NMOX Studio opens a higher version read-only, and would drop the new keys from"
                            + " this one on its next save", what)
                    .isGreaterThan(new JSONObject(before).getInt("version"));
        }
    }

    @Test
    @DisplayName("and that check can fail: one more key under the same version is caught, under a higher one it is not")
    void theCheckBites() {
        assertThatThrownBy(() -> assertGrewWithItsVersion("a file", "{\"version\": 1}", "{\"version\": 1, \"added\": 1}"))
                .hasMessageContaining("Raise the version");
        assertGrewWithItsVersion("a file", "{\"version\": 1}", "{\"version\": 2, \"added\": 1}");
        assertGrewWithItsVersion("a file", "{\"version\": 1, \"a\": 1}", "{\"version\": 1, \"a\": 2}");
    }

    @Test
    @DisplayName("the newest folder holds every device, every node kind and every piece there is")
    void theCatalogsAreFrozen() throws Exception {
        List<Path> all = releases();
        Path newest = all.get(all.size() - 1);
        for (ProjectFile f : List.of(ProjectFile.RACK, ProjectFile.INFRA, ProjectFile.BLOCKS)) {
            assertThat(named(Files.readString(newest.resolve(frozen(f)))))
                    .as("%s: a catalog has grown; freeze the coming release with -Dnmox.compat.write=<release>", f.fileName)
                    .containsAll(named(f.written(f.full())));
        }
    }

    /** Every {@code type} and {@code kind} a document names. */
    private static Set<String> named(String document) {
        Set<String> out = new TreeSet<>();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"(?:type|kind)\": \"([^\"]+)\"").matcher(document);
        while (m.find()) {
            out.add(m.group(1));
        }
        return out;
    }

    // ---- the example is a full one ----

    /** Fields no file holds, and why. */
    private static final Map<String, String> NOT_IN_THE_FILE = new TreeMap<>(Map.ofEntries(
            Map.entry("Workspace.activeEnvironment", "one person's, in the personal file"),
            Map.entry("Workspace.credentialsSaid", "one person's, in the personal file"),
            Map.entry("Workspace.history", "one person's, in the personal file"),
            Map.entry("Workspace.rewriteSecrets", "tells the window to save; never written"),
            Map.entry("Request.bodyEncoded", "set for one send"),
            Map.entry("Request.headersWritten", "set for one send"),
            Map.entry("Request.foreignAuthType", "a newer version's sign-in, kept so Send can refuse"),
            Map.entry("Part.onDisk", "found again for each send"),
            Map.entry("Part.bytes", "found again for each send"),
            Map.entry("InfraNode.status", "asked of the cloud"),
            Map.entry("InfraGraph.listeners", "the canvas"),
            Map.entry("Card.unmatchedOwners", "only for a file two people's merge left uneven"),
            Map.entry("Card.readSessions", "counts what was read"),
            Map.entry("TaskBoard.readFormat", "the version the file said it is of"),
            Map.entry("Session.legacy", "only for a board from before 3.4"),
            Map.entry("BlockWorkspace.active", "one person's, in the preferences")));

    @ParameterizedTest
    @EnumSource(value = ProjectFile.class, names = "RACK", mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("the example has something in every field of the model, so a new field cannot be missing from it")
    void everyFieldIsFilled(ProjectFile f) throws Exception {
        filled(f.full(), f.fileName);
    }

    @Test
    @DisplayName("and so has the example of one person's own state")
    void everyPersonalFieldIsFilled() throws Exception {
        filled(sends().history, PERSONAL_API);
        filled(runs(), PERSONAL_DB);
    }

    private static void filled(Object example, String fileName) throws Exception {
        Map<String, Boolean> filled = new TreeMap<>();
        look(example, filled, new IdentityHashMap<>());
        List<String> empty = filled.entrySet().stream().filter(e -> !e.getValue()).map(Map.Entry::getKey)
                .filter(name -> !NOT_IN_THE_FILE.containsKey(name)).toList();
        assertThat(filled).isNotEmpty();
        assertThat(empty).as("%s: put something in these in ProjectFile.full(), or say in NOT_IN_THE_FILE why no file"
                + " holds them", fileName).isEmpty();
    }

    /** Notes for each field of the product's own classes whether any object has something in it. */
    private static void look(Object o, Map<String, Boolean> filled, Map<Object, Object> seen) throws Exception {
        if (o == null || seen.put(o, o) != null) {
            return;
        }
        if (o instanceof Iterable<?> all) {
            for (Object one : all) {
                look(one, filled, seen);
            }
            return;
        }
        if (o instanceof Map<?, ?> all) {
            for (Object one : all.values()) {
                look(one, filled, seen);
            }
            return;
        }
        Class<?> type = o.getClass();
        if (!type.getName().startsWith("org.nmox.studio.") || o instanceof Enum) {
            return;
        }
        Object fresh = fresh(type);
        for (Field field : type.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) || field.isSynthetic()) {
                continue;
            }
            field.setAccessible(true);
            Object value = field.get(o);
            boolean something = fresh == null ? !blank(value)
                    : !blank(value) && !value.equals(field.get(fresh)) || value instanceof Boolean && !value.equals(field.get(fresh));
            filled.merge(type.getSimpleName() + "." + field.getName(), something, Boolean::logicalOr);
            look(value, filled, seen);
        }
    }

    private static Object fresh(Class<?> type) {
        try {
            var make = type.getDeclaredConstructor();
            make.setAccessible(true);
            return make.newInstance();
        } catch (ReflectiveOperationException needsSomething) {
            return null;
        }
    }

    private static boolean blank(Object value) {
        return value == null || "".equals(value) || Boolean.FALSE.equals(value)
                || value instanceof Number n && n.longValue() == 0
                || value instanceof java.util.Collection<?> c && c.isEmpty()
                || value instanceof Map<?, ?> m && m.isEmpty();
    }

    // ---- the drop-ins ----

    @ParameterizedTest(name = "with a byte-order mark: {0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("every release's drop-ins in ~/.nmox still load: a device, a template, a probe, a recipe, a lesson, a preset, a request")
    void dropIns(boolean mark) throws Exception {
        String home = System.getProperty("user.home");
        for (Path release : releases()) {
            Path mine = Files.createDirectories(dir.resolve(release.getFileName()));
            copy(release.resolve("drop-ins"), mine.resolve(".nmox"));
            Files.createDirectories(mine.resolve(".nmox/presets.d"));
            Files.copy(release.resolve(frozen(ProjectFile.RACK)), mine.resolve(".nmox/presets.d/all.nmoxrack.json"));
            if (mark) {
                try (Stream<Path> all = Files.walk(mine)) {
                    for (Path p : all.filter(p -> p.toString().endsWith(".json")).toList()) {
                        Files.writeString(p, "\uFEFF" + Files.readString(p));
                    }
                }
            }
            Set<ProcessHandle> before = ProcessHandle.current().descendants().collect(java.util.stream.Collectors.toSet());
            try {
                System.setProperty("user.home", mine.toString());
                UserDevices.invalidate();
                assertThat(UserDevices.all()).as("devices.d").hasSize(1);
                assertThat(UserTemplates.all()).as("templates.d").singleElement()
                        .satisfies(t -> assertThat(t.files()).hasSize(2));
                assertThat(UserProbes.load(Set.of()).probes()).as("doctor.d").singleElement()
                        .satisfies(p -> assertThat(p.args()).hasSize(2));
                assertThat(DockerRecipes.load().recipes()).as("dockerize.d").singleElement()
                        .satisfies(r -> assertThat(r.files()).hasSize(2));
                assertThat(LearningCatalog.find("zig")).as("learn-catalog.d").isNotNull()
                        .satisfies(z -> {
                            assertThat(z.files()).hasSize(1);
                            assertThat(z.install()).hasSize(3);
                            assertThat(z.translations()).containsKey("de");
                        });
                assertThat(UserPresets.list()).as("presets.d").extracting(UserPresets.Custom::name).containsExactly("all");
                assertThat(HttpLibrary.list()).as("api-library.d").singleElement()
                        .satisfies(e -> assertThat(HttpFileCodec.parse(Files.readString(e.file().toPath())).requests())
                                .hasSize(2));
            } finally {
                System.setProperty("user.home", home);
                UserDevices.invalidate();
                // a tool some other test asked for its version is started in the home folder, which was this one for a moment
                ProcessHandle.current().descendants().filter(p -> !before.contains(p))
                        .forEach(p -> p.onExit().completeOnTimeout(p, 10, java.util.concurrent.TimeUnit.SECONDS).join());
            }
        }
    }

    private static void copy(Path from, Path to) throws Exception {
        try (Stream<Path> all = Files.walk(from)) {
            for (Path p : all.toList()) {
                Path target = to.resolve(from.relativize(p).toString());
                if (Files.isDirectory(p)) {
                    Files.createDirectories(target);
                } else {
                    Files.copy(p, target);
                }
            }
        }
    }

    // ---- one person's own ----

    private static ApiModel.Workspace sends() {
        ApiModel.Workspace w = new ApiModel.Workspace();
        w.activeEnvironment = "Local";
        w.credentialsSaid.add("api_key");
        SendHistory.Entry e = new SendHistory.Entry();
        e.timestamp = 1_766_880_000_000L;
        e.name = "Create";
        e.method = "POST";
        e.url = "{{base}}/users";
        e.body = "{}";
        ApiModel.Pair page = new ApiModel.Pair("page", "2");
        page.enabled = false;
        e.params.add(page);
        e.headers.add(new ApiModel.Pair("Accept", "*/*"));
        ApiModel.Part part = new ApiModel.Part("picture", "cat.png", true);
        part.type = "image/png";
        part.enabled = false;
        e.form.add(part);
        e.sendsForm = true;
        e.bodyFile.value = "users.csv";
        e.sendsFile = true;
        e.signIn.browser = false;
        e.signIn.address = "https://id.example.com/authorize";
        e.signIn.clientId = "studio";
        e.signIn.secretVariable = "client_secret";
        e.signIn.scope = "openid";
        e.signIn.redirect = "http://127.0.0.1:8123/";
        e.signsIn = true;
        e.authType = ApiModel.AuthType.BEARER;
        e.status = 201;
        e.durationMs = 84;
        w.history.add(e);
        return w;
    }

    private static List<DbWorkspaceIO.HistoryEntry> runs() {
        return List.of(new DbWorkspaceIO.HistoryEntry("select 1", "PostgreSQL", 1_766_880_000_000L));
    }
}
