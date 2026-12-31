package org.nmox.studio.application;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledIfSystemProperty;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * No test JVM can see a credential the product would fall back to (3.15).
 *
 * <p>Two stores read the process environment when the keychain holds
 * nothing: KVASIR's keys ({@code KvasirKeys.read}) and the infrastructure
 * designer's cloud tokens ({@code CloudProvider.token}). A developer's
 * shell usually holds real ones. A test that reaches the fallback hands a
 * real key to a spy transport, and a failing assertion on that spy prints
 * what it was given: measured 2026-12-23, when a reviewer's probe printed
 * two. So surefire drops those variables from every test JVM (root
 * {@code pom.xml}, {@code excludedEnvironmentVariables}).
 *
 * <p>The first version of this law compared the pom with a list written
 * by hand, which covered KVASIR's six names and missed the three cloud
 * tokens that had been read the same way since v1.36. A list kept by hand
 * is as complete as its author's memory, so this one is DERIVED, twice:
 * <ol>
 *   <li>every main source file that names {@code getenv} is a site, and
 *       every site is classified here: it reads credentials (and the file
 *       that declares their names is read for them), or it does not, with
 *       the reason. A new site fails until it is classified.</li>
 *   <li>every string literal in any main source that is shaped like a
 *       credential's variable name ({@code …_TOKEN}, {@code …_API_KEY},
 *       {@code …_PASSWORD}, …) is either dropped by the pom or classified
 *       here as not a variable of the process. That catches a name read
 *       through a door the first walk does not know.</li>
 * </ol>
 *
 * <p>It NEVER puts a variable's value into an assertion: only whether one
 * is present, and its name.
 */
class TestJvmSecretsLedgerTest {

    private static final Path REPO = Path.of("..").toAbsolutePath().normalize();
    private static final String JAVA = "src/main/java/org/nmox/studio/";

    /** What a file that names {@code getenv} does with it. */
    private record Site(boolean credentials, String namesDeclaredIn, String why) {

        static Site credentials(String namesDeclaredIn, String why) {
            return new Site(true, namesDeclaredIn, why);
        }

        static Site other(String why) {
            return new Site(false, null, why);
        }
    }

    private static final String KVASIR_PROVIDER = "rack/" + JAVA + "rack/engine/KvasirProvider.java";
    private static final String CLOUD_PROVIDER = "infra/" + JAVA + "infra/api/CloudProvider.java";

    /** Every main source file that names {@code getenv}, classified. */
    private static final Map<String, Site> SITES = Map.ofEntries(
            Map.entry("rack/" + JAVA + "rack/service/KvasirKeys.java", Site.credentials(KVASIR_PROVIDER,
                    "the key store's fallback: each hosted provider's envVars(), declared in KvasirProvider")),
            Map.entry(CLOUD_PROVIDER, Site.credentials(CLOUD_PROVIDER,
                    "token(): the stored token, else the provider's variable, declared on the enum constant")),
            Map.entry("core/" + JAVA + "core/process/ToolLocator.java", Site.other(
                    "PATH, by its literal name: where a tool is looked for")),
            Map.entry("core/" + JAVA + "core/process/BatchCommand.java", Site.other(
                    "NoDefaultCurrentDirectoryInExePath: Windows' switch for where cmd.exe looks for a program, handed on as the person set it")),
            Map.entry("editor/" + JAVA + "editor/debug/BrowserLocator.java", Site.other(
                    "the whole map, read for PROGRAMFILES, PROGRAMFILES(X86) and LOCALAPPDATA: "
                    + "where a browser is installed on Windows")),
            Map.entry("editor/" + JAVA + "editor/vscode/ImportVsCodeSettingsAction.java", Site.other(
                    "APPDATA and XDG_CONFIG_HOME (VsCodeUserSettings): where VS Code keeps its settings")),
            Map.entry("core/" + JAVA + "core/trust/GitProgram.java", Site.other(
                    "DEVELOPER_DIR, by its literal name: where Apple's git looks for the developer tools")),
            Map.entry("tools/" + JAVA + "tools/vscode/VsCodeLaunchSearchProvider.java", Site.other(
                    "${env:NAME} in the user's own launch.json: the names are the file's, none is built in, "
                    + "and the value goes to the process the user asked to start")),
            Map.entry("tools/" + JAVA + "tools/vscode/VsCodeTasks.java", Site.other(
                    "${env:NAME} in the user's own tasks.json: as for launch.json")),
            Map.entry("ui/" + JAVA + "ui/report/ReportProblemAction.java", Site.other(
                    "XDG_SESSION_TYPE and XDG_CURRENT_DESKTOP, by their literal names: which Linux desktop a report is about")),
            Map.entry("rack/" + JAVA + "rack/service/HookReader.java", Site.other(
                    "none of its own: it stands in front of JGit's reader of the computer and hands each name on, GIT_SSH among them"))
    );

    /** A string literal that is all capitals with at least one underscore: the shape of a variable's name. */
    private static final Pattern CAPITALS = Pattern.compile("\"([A-Z][A-Z0-9]*(?:_[A-Z0-9]+)+)\"");

    /**
     * All-capital literals in a names file that are not variables. Each
     * is here by name, so a new variable cannot hide among them.
     */
    private static final Map<String, String> NOT_VARIABLES = Map.of(
            "PROHIBITED_CONTENT", "a Gemini block reason (KvasirProvider's refusal reader)",
            "IMAGE_SAFETY", "a Gemini block reason (KvasirProvider's refusal reader)");

    /** A literal anywhere in the main sources that is shaped like a credential's variable. */
    private static final Pattern CREDENTIAL_SHAPED = Pattern.compile(
            "\"([A-Z][A-Z0-9]*(?:_[A-Z0-9]+)*_(?:API_KEY|APIKEY|KEY|TOKEN|SECRET|PASSWORD|PASS|PAT|CREDENTIALS))\"");

    /** Credential-shaped literals that are never asked of the process environment. */
    private static final Map<String, String> NOT_OF_THE_PROCESS = Map.of(
            "DB_PASSWORD", "a key of the PROJECT'S .env FILE, parsed from the file (dbstudio EnvConnections); "
                    + "the process environment is never asked for it");

    @Test
    @DisplayName("EVERY getenv SITE IS CLASSIFIED: a main source file that asks the process environment is in the ledger, and the ledger names no file that stopped asking")
    void everyGetenvSiteIsClassified() throws IOException {
        Set<String> found = new TreeSet<>();
        for (Path file : mainSources()) {
            if (read(file).contains("getenv")) {
                found.add(relative(file));
            }
        }
        assertThat(found).as("the walk found the two credential stores (a walk that finds nothing proves nothing)")
                .contains("rack/" + JAVA + "rack/service/KvasirKeys.java", CLOUD_PROVIDER);
        assertThat(found)
                .as("a file that names getenv and is missing from the ledger is UNCLASSIFIED: decide whether "
                        + "it reads a credential (then name the file that declares the variable names, and the "
                        + "pom must drop them) or not (then say what it reads), and add it to SITES")
                .isEqualTo(new TreeSet<>(SITES.keySet()));
    }

    @Test
    @DisplayName("THE POM DROPS EVERY CREDENTIAL VARIABLE THE PRODUCT READS: the names are derived from the sources, never listed by hand")
    void thePomDropsEveryCredentialVariable() throws IOException {
        Set<String> read = credentialVariables();
        assertThat(read).as("derived from the sources: KVASIR's six and the three cloud tokens at least")
                .hasSizeGreaterThanOrEqualTo(9)
                .contains("ANTHROPIC_API_KEY", "GOOGLE_API_KEY", "DIGITALOCEAN_TOKEN", "HCLOUD_TOKEN",
                        "CLOUDFLARE_API_TOKEN");
        Set<String> missing = new TreeSet<>(read);
        missing.removeAll(dropped());
        assertThat(missing)
                .as("production code reads these variables as credentials and the root pom's surefire "
                        + "excludedEnvironmentVariables does not drop them (names only)")
                .isEmpty();
    }

    @Test
    @DisplayName("NO CREDENTIAL-SHAPED NAME GOES UNSEEN: every …_TOKEN, …_API_KEY or …_PASSWORD literal in the main sources is dropped by the pom, or classified as not a variable of the process")
    void noCredentialShapedNameGoesUnseen() throws IOException {
        Map<String, String> where = new TreeMap<>();
        for (Path file : mainSources()) {
            Matcher m = CREDENTIAL_SHAPED.matcher(read(file));
            while (m.find()) {
                where.putIfAbsent(m.group(1), relative(file));
            }
        }
        assertThat(where).as("the sweep sees the names the first walk derives").containsKey("HCLOUD_TOKEN");
        List<String> unseen = new ArrayList<>();
        Set<String> dropped = dropped();
        where.forEach((name, file) -> {
            if (!dropped.contains(name) && !NOT_OF_THE_PROCESS.containsKey(name)) {
                unseen.add(name + " (" + file + ")");
            }
        });
        assertThat(unseen)
                .as("credential-shaped names the pom does not drop: if the process environment is asked for "
                        + "one, drop it in the root pom; if not, say why in NOT_OF_THE_PROCESS")
                .isEmpty();
        assertThat(where.keySet()).as("NOT_OF_THE_PROCESS names nothing that is gone")
                .containsAll(NOT_OF_THE_PROCESS.keySet());
    }

    @Test
    @DisabledIfSystemProperty(named = "nmox.kvasir.env", matches = "true",
            disabledReason = "a by-hand live run asked for the developer's environment")
    @DisplayName("NONE OF THEM IS VISIBLE HERE: every credential variable the product reads is absent from this test JVM's environment")
    void noneIsVisibleToThisJvm() throws IOException {
        List<String> visible = new ArrayList<>();
        for (String name : credentialVariables()) {
            if (System.getenv(name) != null) { // presence only: the value is never read into a message
                visible.add(name);
            }
        }
        assertThat(visible).as("these variables reach the test JVM (names only)").isEmpty();
    }

    @Test
    @DisplayName("THE OPENER TAKES ONE VALUE: the profile that lets the variables through activates on nmox.kvasir.env=true, not on the property's presence")
    void theOpenerTakesOneValue() throws IOException {
        String xml = read(REPO.resolve("pom.xml"));
        int at = xml.indexOf("<id>kvasir-live-environment</id>");
        assertThat(at).as("the root pom has the kvasir-live-environment profile").isPositive();
        int end = xml.indexOf("</activation>", at);
        String activation = xml.substring(at, end).replaceAll("\\s+", "");
        assertThat(activation)
                .as("a profile activated by <name> alone is activated by =false and =0 too")
                .contains("<property><name>nmox.kvasir.env</name><value>true</value></property>");
    }

    // ---- the derivations ---------------------------------------------------

    /** Every variable name a credential site's names file declares. */
    private static Set<String> credentialVariables() throws IOException {
        Set<String> names = new TreeSet<>();
        for (Site site : SITES.values()) {
            if (!site.credentials()) {
                continue;
            }
            Path declared = REPO.resolve(site.namesDeclaredIn());
            assertThat(declared).as("the file a credential site's names are declared in").isRegularFile();
            Matcher m = CAPITALS.matcher(read(declared));
            while (m.find()) {
                if (!NOT_VARIABLES.containsKey(m.group(1))) {
                    names.add(m.group(1));
                }
            }
        }
        return names;
    }

    /** The names the root pom's surefire configuration drops: the first list in the file. */
    private static Set<String> dropped() throws IOException {
        String xml = read(REPO.resolve("pom.xml"));
        int from = xml.indexOf("<excludedEnvironmentVariables>");
        int to = xml.indexOf("</excludedEnvironmentVariables>", from);
        assertThat(from).as("the root pom configures excludedEnvironmentVariables").isPositive();
        assertThat(to).isGreaterThan(from);
        Set<String> dropped = new TreeSet<>();
        Matcher m = Pattern.compile("<excludedEnvironmentVariable>([^<]+)</excludedEnvironmentVariable>")
                .matcher(xml.substring(from, to));
        while (m.find()) {
            dropped.add(m.group(1).strip());
        }
        return dropped;
    }

    /** Every {@code .java} file under {@code src/main/java} of every module the root pom builds. */
    private static List<Path> mainSources() throws IOException {
        List<Path> all = new ArrayList<>();
        Matcher m = Pattern.compile("<module>([^<]+)</module>").matcher(read(REPO.resolve("pom.xml")));
        int modules = 0;
        while (m.find()) {
            Path src = REPO.resolve(m.group(1).strip()).resolve(Path.of("src", "main", "java"));
            if (!Files.isDirectory(src)) {
                continue;
            }
            modules++;
            try (Stream<Path> files = Files.walk(src)) {
                files.filter(p -> p.toString().endsWith(".java")).forEach(all::add);
            }
        }
        assertThat(modules).as("modules with main sources, from the root pom").isGreaterThanOrEqualTo(10);
        return all;
    }

    private static String relative(Path file) {
        return REPO.relativize(file.toAbsolutePath().normalize()).toString().replace('\\', '/');
    }

    private static String read(Path file) throws IOException {
        return Files.readString(file, StandardCharsets.UTF_8).replace("\r\n", "\n");
    }
}
