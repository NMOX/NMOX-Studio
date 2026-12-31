package org.nmox.studio.application;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every installer carries TypeScript 7, one pinned version of it, checked
 * before it is unpacked (3.18.0).
 *
 * <p>Origin: a person coming from VS Code opened a .ts file and got no
 * hover until they had installed Node and a language server (the 3.14
 * product reading). An installer that quietly stopped carrying the
 * compiler would look exactly like that again, and no test of the editor
 * would notice, because a copy built from source has never carried it.
 */
class BundledTypeScriptGateTest {

    private static String read(String path) throws IOException {
        return Files.readString(Path.of("..", path), StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    private static String version(String script) {
        Matcher m = Pattern.compile("(?m)^TS_VERSION=\"([0-9.]+)\"$").matcher(script);
        assertThat(m.find()).as("the script names one version").isTrue();
        return m.group(1);
    }

    @Test
    @DisplayName("each of the three installer lanes runs the script on the tree it packs")
    void everyInstallerCarriesIt() throws Exception {
        String call = "./packaging/tools/bundle-typescript.sh ";
        assertThat(GateSources.stripHashComments(read("packaging/macos/build-dmg.sh")))
                .contains(call + "\"$BUNDLE/Contents/Resources/nmoxstudio\"");
        String linux = GateSources.stripHashComments(read("packaging/linux/build-packages.sh"));
        assertThat(linux).contains(call + "\"$TAR_STAGE/nmox-studio-$VERSION\"");
        assertThat(linux).as("the .deb takes the tar.gz's")
                .contains("nmoxstudio/typescript\" \"$DEB_STAGE/opt/nmox-studio/nmoxstudio/typescript\"");
        String release = GateSources.stripHashComments(read(".github/workflows/release.yml"));
        int windows = release.indexOf(call + "application/target/nmoxstudio");
        assertThat(windows).as("the Windows lane").isPositive()
                .as("before Inno Setup packs the tree").isLessThan(release.indexOf("ISCC.exe"));
        String mac = GateSources.stripHashComments(read("packaging/macos/build-dmg.sh"));
        assertThat(mac.indexOf(call)).as("before the macOS build signs what is in the app")
                .isLessThan(mac.lastIndexOf("sign_bundle_with_identity"));
    }

    @Test
    @DisplayName("one hash per system, checked before the archive is opened")
    void verifiedFirst() throws Exception {
        String s = GateSources.stripHashComments(read("packaging/tools/bundle-typescript.sh"));
        for (String platform : new String[] {"darwin-arm64", "linux-x64", "win32-x64"}) {
            assertThat(s).contains("TS_PLATFORM=\"" + platform + "\"");
        }
        Matcher integrity = Pattern.compile("TS_INTEGRITY=\"([A-Za-z0-9+/]{86}==)\"").matcher(s);
        Set<String> hashes = new HashSet<>();
        while (integrity.find()) {
            hashes.add(integrity.group(1));
        }
        assertThat(hashes).as("a sha512 for each, and none twice").hasSize(3);
        assertThat(s.indexOf("[ \"$ACTUAL\" = \"$TS_INTEGRITY\" ] || {")).isPositive()
                .isLessThan(s.indexOf("tar -xzf"));
    }

    @Test
    @DisplayName("the script, NOTICE and the software bill of materials name one version")
    void oneVersion() throws Exception {
        String version = version(read("packaging/tools/bundle-typescript.sh"));
        assertThat(read("NOTICE")).contains("The installers also carry the TypeScript " + version + " compiler");
        assertThat(read(".github/workflows/release.yml")).contains("\"purl\": \"pkg:npm/typescript@" + version + "\"")
                .contains("\"name\": \"typescript\",\n                \"version\": \"" + version + "\"");
    }

    @Test
    @DisplayName("each installed copy is asked, with the release it is, so that an older one is not failed for it")
    void eachInstallerIsAsked() throws Exception {
        String boot = GateSources.stripHashComments(read(".github/workflows/installed-boot.yml"));
        Matcher asked = Pattern.compile("run: scripts/bundled-typescript-check\\.sh (.*) \"\\$\\{\\{ steps\\.pick\\.outputs\\.tag }}\"").matcher(boot);
        Set<String> places = new HashSet<>();
        while (asked.find()) {
            places.add(asked.group(1));
        }
        assertThat(places).as("Windows, Linux and macOS").hasSize(3);
    }

    @Test
    @DisplayName("every pull request fetches it and asks it a question on the three systems, before there is a tag")
    void triedBeforeTheTag() throws Exception {
        String build = GateSources.stripHashComments(read(".github/workflows/build-and-test.yml"));
        assertThat(build).contains("./packaging/tools/bundle-typescript.sh \"$CLUSTER\"")
                .contains("./scripts/bundled-typescript-check.sh \"$CLUSTER\"")
                .contains("ALL='[\"ubuntu-latest\",\"macos-latest\",\"windows-latest\"]'")
                .contains("os: ${{ fromJSON(needs.systems.outputs.os) }}");
    }

    private record Run(int exit, String said) {
    }

    /** Runs a script of the repository with the two things a test may set, and no key of anybody's. */
    private static Run run(Path work, java.util.Map<String, String> env, String... command) throws Exception {
        ProcessBuilder b = new ProcessBuilder(command).directory(Path.of("..").toFile()).redirectErrorStream(true);
        GitShell.clean(b.environment());
        b.environment().put("TMPDIR", work.toString());
        b.environment().putAll(env);
        Process p = b.start();
        String said = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        return new Run(p.waitFor(), said);
    }

    @Test
    @DisplayName("run: an archive with another hash is refused and nothing is installed; an unknown system is passed over by hand and refused on a build machine")
    void theScriptRefuses(@org.junit.jupiter.api.io.TempDir Path work) throws Exception {
        Path cluster = Files.createDirectories(work.resolve("app/nmoxstudio")).getParent();
        // on Windows the lane is Windows' own: the script asks its shell where it is, as at a release
        boolean windows = org.openide.util.BaseUtilities.isWindows();
        String platform = windows ? "win32-x64" : "linux-x64";
        Path served = work.resolve("npm/@typescript/typescript-" + platform + "/-/typescript-" + platform + "-"
                + version(read("packaging/tools/bundle-typescript.sh")) + ".tgz");
        Files.createDirectories(served.getParent());
        Files.writeString(served, "not what was pinned");
        String[] script = {GitShell.named("bash"), "packaging/tools/bundle-typescript.sh", cluster.toString()};

        java.util.Map<String, String> here = new java.util.HashMap<>(java.util.Map.of(
                "nmox_npm_registry", work.resolve("npm").toUri().toString().replaceAll("/$", "")));
        if (!windows) {
            here.put("nmox_uname", "Linux-x86_64");
        }
        Run wrong = run(work, here, script);
        assertThat(wrong.said()).contains("sha512 mismatch for " + platform);
        assertThat(wrong.exit()).isEqualTo(1);
        assertThat(cluster.resolve("nmoxstudio/typescript")).doesNotExist();

        Run byHand = run(work, java.util.Map.of("nmox_uname", "Plan9-mips"), script);
        assertThat(byHand.exit()).as(byHand.said()).isZero();
        Run runner = run(work, java.util.Map.of("nmox_uname", "Plan9-mips", "CI", "true"), script);
        assertThat(runner.exit()).as(runner.said()).isEqualTo(1);
    }

    @Test
    @DisplayName("run: the check passes over a release before 3.18.0 and fails a later one that carries nothing")
    void theCheckKnowsWhichReleases(@org.junit.jupiter.api.io.TempDir Path work) throws Exception {
        for (String old : new String[] {"v3.17.0", "3.9.0", "v2.99.9"}) {
            assertThat(run(work, java.util.Map.of(), GitShell.named("bash"), "scripts/bundled-typescript-check.sh", work.toString(), old).exit()).as(old).isZero();
        }
        for (String since : new String[] {"v3.18.0", "3.100.0", "v4.0.0", ""}) {
            Run asked = run(work, java.util.Map.of(), GitShell.named("bash"), "scripts/bundled-typescript-check.sh", work.toString(), since);
            assertThat(asked.exit()).as(since).isEqualTo(1);
            assertThat(asked.said()).as(since).contains("FAIL: the app carries no TypeScript at ");
        }
    }

    @Test
    @DisplayName("the script puts it where the editor looks for it")
    void oneFolder() throws Exception {
        assertThat(read("packaging/tools/bundle-typescript.sh")).contains("TARGET=\"$CLUSTER/nmoxstudio/typescript\"");
        assertThat(read("editor/src/main/java/org/nmox/studio/editor/lsp/TsNative.java"))
                .contains("static final String BUNDLED = \"typescript/lib/\";");
    }
}
