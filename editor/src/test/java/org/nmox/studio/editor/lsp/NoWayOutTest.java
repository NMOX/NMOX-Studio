package org.nmox.studio.editor.lsp;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.netbeans.api.project.Project;
import org.netbeans.modules.lsp.client.spi.LanguageServerProvider.LanguageServerDescription;
import org.nmox.studio.core.process.ToolLocator;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.util.BaseUtilities;
import org.openide.util.Lookup;
import org.openide.util.lookup.Lookups;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A server in a folder without trust has no way to the network, and gets it
 * with the trust. That the servers obey what they are given is for
 * {@code scripts/probes/servers-that-ask}, which asks the real ones; here a
 * stand-in says what it was given.
 */
class NoWayOutTest {

    private static final String SERVER = "yaml-language-server";

    @TempDir
    Path tmp;

    private final Predicate<File> realTrusted = ServerTrust.trusted;
    private final java.util.function.Consumer<Runnable> realLane = ServerTrust.lane;
    private final java.util.function.BooleanSupplier realRestart = ServerTrust.restart;
    private final java.util.function.Consumer<String> realStatus = ServerTrust.status;
    private final Predicate<File> realYes = ServerTrust.saidYes;
    private volatile boolean trusted;
    private final List<Boolean> aliveAtRestart = new ArrayList<>();
    private final List<Process> started = new ArrayList<>();
    private String before;
    private final java.util.function.Supplier<File> realGuard = NoWayOut.guard;
    private static final File GUARD = new File("src/main/release/lsp/no-shares.cjs").getAbsoluteFile();

    @BeforeEach
    void standIn() throws Exception {
        tmp = tmp.toRealPath();
        Path program = Files.createDirectory(tmp.resolve("tools")).resolve(BaseUtilities.isWindows() ? SERVER + ".cmd" : SERVER);
        // says its environment and its end, then waits for its input to end, as a server does
        Files.writeString(program, BaseUtilities.isWindows() ? "@echo off\r\nset\r\necho THAT=ALL\r\nset /p over=\r\n"
                : "#!/bin/sh\n/usr/bin/env\necho THAT=ALL\nexec /bin/cat > /dev/null\n");
        assertThat(program.toFile().setExecutable(true)).isTrue();
        before = located().put(SERVER, program.toString());
        NoWayOut.guard = () -> GUARD;
        ServerTrust.trusted = dir -> trusted;
        ServerTrust.saidYes = dir -> trusted;
        ServerTrust.lane = Runnable::run;
        ServerTrust.status = text -> { };
        ServerTrust.restart = () -> aliveAtRestart.add(started.get(started.size() - 1).isAlive());
    }

    @AfterEach
    void theRealOnes() throws Exception {
        NoWayOut.guard = realGuard;
        ServerTrust.trusted = realTrusted;
        ServerTrust.saidYes = realYes;
        ServerTrust.lane = realLane;
        ServerTrust.status = realStatus;
        ServerTrust.restart = realRestart;
        ServerTrust.forgetForTest();
        ServerTrust.tookRefusal();
        if (before == null) {
            located().remove(SERVER);
        } else {
            located().put(SERVER, before);
        }
        for (Process each : started) {
            each.descendants().forEach(ProcessHandle::destroyForcibly);
            each.destroyForcibly().waitFor();
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, String> located() throws Exception {
        Field cache = ToolLocator.class.getDeclaredField("FOUND");
        cache.setAccessible(true);
        return (Map<String, String>) cache.get(null);
    }

    /** Launches as an opened file does; the environment the server says it has. Null for a file in no project. */
    private Map<String, String> given(Path project) throws Exception {
        Lookup lookup = Lookup.EMPTY;
        if (project != null) {
            FileObject dir = FileUtil.toFileObject(project.toFile());
            lookup = Lookups.fixed(new Project() {
                @Override
                public FileObject getProjectDirectory() {
                    return dir;
                }

                @Override
                public Lookup getLookup() {
                    return Lookup.EMPTY;
                }
            });
        }
        LanguageServerDescription server = LanguageServers.provide(lookup, List.of(SERVER, "--stdio"));
        assertThat(server).isNotNull();
        Field f = server.getClass().getDeclaredField("process");
        f.setAccessible(true);
        Process process = (Process) f.get(server);
        started.add(process);
        Map<String, String> environment = new TreeMap<>();
        BufferedReader says = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
        for (String line = says.readLine(); line != null && !line.startsWith("THAT=ALL"); line = says.readLine()) {
            int equals = line.indexOf('=');
            if (equals > 0) {
                environment.put(line.substring(0, equals).toUpperCase(java.util.Locale.ROOT), line.substring(equals + 1));
            }
        }
        return environment;
    }

    private static void keptIn(Map<String, String> environment) {
        for (String proxy : List.of("HTTP_PROXY", "HTTPS_PROXY", "ALL_PROXY")) {
            assertThat(NoWayOut.NOWHERE.equals(environment.get(proxy))).as(proxy).isTrue();
        }
        assertThat("off".equals(environment.get("GOPROXY"))).as("GOPROXY").isTrue();
        assertThat("none".equals(environment.get("GONOPROXY"))).as("GONOPROXY").isTrue();
        assertThat("local".equals(environment.get("GOTOOLCHAIN"))).as("GOTOOLCHAIN").isTrue();
        assertThat(environment.getOrDefault("NODE_OPTIONS", "").contains("no-shares.cjs")).as("a share is a thing of Windows")
                .isEqualTo(BaseUtilities.isWindows());
    }

    private static void free(Map<String, String> environment) {
        assertThat(environment.values()).as("nothing of it").doesNotContain(NoWayOut.NOWHERE);
        assertThat("off".equals(environment.get("GOPROXY"))).isFalse();
        assertThat(environment.getOrDefault("NODE_OPTIONS", "").contains("no-shares.cjs")).isFalse();
    }

    @Test
    @DisplayName("without trust a server is kept in; the grant ends it before the editors ask again, and the next one is free")
    void untilTheFolderIsTrusted() throws Exception {
        Path project = Files.createDirectory(tmp.resolve("clone"));
        keptIn(given(project));

        trusted = true;
        assertThat(ServerTrust.granted(tmp.toFile())).as("a yes to the folder above counts").isTrue();
        assertThat(aliveAtRestart).as("the client asks again only where the last one is gone").containsExactly(false);
        free(given(project));

        assertThat(ServerTrust.granted(project.toFile())).as("a free one waits for nothing").isFalse();
        assertThat(started.get(1).isAlive()).isTrue();
    }

    @Test
    @DisplayName("the grant ends the server and not only the shell that npm starts it with")
    void theServerBehindItsShim() throws Exception {
        Files.writeString(Path.of(located().get(SERVER)), BaseUtilities.isWindows()
                ? "@echo off\r\necho THAT=ALL\r\nping -n 60 127.0.0.1 >nul\r\nexit /b 0\r\n"
                : "#!/bin/sh\necho THAT=ALL\n/bin/sleep 60\nexit 0\n");
        Path project = Files.createDirectory(tmp.resolve("clone"));
        given(project);
        Process shell = started.get(0);
        ProcessHandle server = null;
        for (long until = System.nanoTime() + 20_000_000_000L; server == null && System.nanoTime() < until; Thread.onSpinWait()) {
            server = shell.descendants().findFirst().orElse(null);
        }
        assertThat(server).as("the server the shell waits for").isNotNull();
        trusted = true;
        assertThat(ServerTrust.granted(project.toFile())).isTrue();
        assertThat(shell.isAlive()).as("the shell").isFalse();
        assertThat(server.isAlive()).as("the server").isFalse();
    }

    @Test
    @DisplayName("trust taken back while a free server is being started: that one ends, and one that is kept in serves the folder")
    void takenBackMeanwhile() throws Exception {
        Path project = Files.createDirectory(tmp.resolve("clone"));
        ServerTrust.saidYes = dir -> false;
        java.util.concurrent.atomic.AtomicInteger asked = new java.util.concurrent.atomic.AtomicInteger();
        ServerTrust.trusted = dir -> asked.getAndIncrement() == 0;
        keptIn(given(project));
        assertThat(org.nmox.studio.core.process.StartedIn.running(project.toFile().getAbsoluteFile()::equals))
                .as("no other serves it").containsExactly(started.get(0));
    }

    @Test
    @DisplayName("a trusted folder below one nobody answered about: free for a server that looks nowhere above, kept in for one that does")
    void somethingLiesAbove() throws Exception {
        Path project = Files.createDirectory(tmp.resolve("clone"));
        ServerTrust.saidYes = dir -> true; // and trusted stays no, for what lies above
        free(given(project));
        for (String looksAbove : List.of("gopls", "taplo", "pyright-langserver", "bash-language-server", "typescript-language-server")) {
            assertThat(ServerTrust.mayAsk(looksAbove, project.toFile())).as(looksAbove).isFalse();
        }
    }

    @Test
    @DisplayName("a file in no project has no folder to trust: its server is kept in")
    void aLoneFile() throws Exception {
        trusted = true;
        keptIn(given(null));
    }

    @Test
    @DisplayName("a yes that comes while the server is being started is not missed")
    void trustedMeanwhile() throws Exception {
        Path project = Files.createDirectory(tmp.resolve("clone"));
        // no to every question until the server is on the list of those that make way
        ServerTrust.trusted = dir -> {
            Process[] on = StandIns.running();
            if (on.length > 0) {
                started.addAll(List.of(on));
            }
            return on.length > 0;
        };
        LanguageServerDescription server = LanguageServers.provide(Lookups.fixed(new Project() {
            @Override
            public FileObject getProjectDirectory() {
                return FileUtil.toFileObject(project.toFile());
            }

            @Override
            public Lookup getLookup() {
                return Lookup.EMPTY;
            }
        }), List.of(SERVER, "--stdio"));
        assertThat(server).isNotNull();
        assertThat(aliveAtRestart).as("ended, and asked for again").containsExactly(false);
    }

    @Test
    @DisplayName("the person's own proxy, its exceptions and Go's settings are replaced, in either spelling, and nothing else is")
    void whatIsReplaced() throws Exception {
        Map<String, String> environment = new HashMap<>(Map.of("https_proxy", "http://proxy.example:3128", "NO_PROXY", "*",
                "no_proxy", "*", "GOPROXY", "direct", "GOPRIVATE", "*", "HOME", "/home/me"));
        NoWayOut.close(environment, false);
        Map<String, List<String>> any = new TreeMap<>();
        environment.forEach((name, value) -> any.computeIfAbsent(name.toUpperCase(java.util.Locale.ROOT), n -> new ArrayList<>()).add(value));
        assertThat(any.get("HTTPS_PROXY")).isNotEmpty().containsOnly(NoWayOut.NOWHERE);
        assertThat(any.get("HTTP_PROXY")).isNotEmpty().containsOnly(NoWayOut.NOWHERE);
        assertThat(any.get("NO_PROXY")).isNotEmpty().containsOnly("");
        assertThat(environment).containsEntry("GOPROXY", "off").containsEntry("HOME", "/home/me").containsEntry("GOPRIVATE", "*")
                .doesNotContainKeys("NODE_OPTIONS", "SHELLCHECK_PATH");
    }

    @Test
    @DisplayName("on Windows Node loads the file that refuses shares, after the person's own options; without that file no server starts")
    void onWindows() throws Exception {
        assertThat(GUARD).as("the file the product ships").isFile();
        Map<String, String> environment = new HashMap<>(Map.of("Node_Options", "--max-old-space-size=4096"));
        NoWayOut.guard = () -> new File("/Program Files/NMOX Studio/lsp/no-shares.cjs");
        NoWayOut.close(environment, true);
        String options = environment.entrySet().stream().filter(e -> e.getKey().equalsIgnoreCase("NODE_OPTIONS"))
                .map(Map.Entry::getValue).reduce((first, last) -> last).orElseThrow();
        assertThat(environment.getOrDefault("NODE_OPTIONS", options)).startsWith("--max-old-space-size=4096 --require \"")
                .endsWith("/Program Files/NMOX Studio/lsp/no-shares.cjs\"").doesNotContain("\\");
        assertThat(environment).containsEntry("SHELLCHECK_PATH", "");
        NoWayOut.guard = () -> null;
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> NoWayOut.close(new HashMap<>(), true))
                .isInstanceOf(java.io.IOException.class).hasMessageContaining("no-shares.cjs");
    }

    @Test
    @DisplayName("the probe gives the real servers what the product gives them")
    void theProbeAsksTheSame() throws Exception {
        String probe = Files.readString(Path.of("../scripts/probes/servers-that-ask/probe.mjs"), StandardCharsets.UTF_8);
        Map<String, String> environment = new HashMap<>();
        NoWayOut.close(environment, false);
        // Windows keeps one spelling of a name, whichever came last
        Map<String, String> given = new TreeMap<>();
        environment.forEach((name, value) -> given.put(name.toUpperCase(java.util.Locale.ROOT), value));
        assertThat(probe).contains("const NOWHERE = '" + NoWayOut.NOWHERE + "';");
        String line = probe.lines().filter(l -> l.startsWith("const NO = {")).findFirst().orElseThrow();
        given.forEach((name, value) -> assertThat(line)
                .contains(" " + name + ": " + (value.equals(NoWayOut.NOWHERE) ? "NOWHERE" : "'" + value + "'")));
        assertThat(probe).contains("const NO_SHARES = { NODE_OPTIONS: `--require \"${GUARD}\"`, SHELLCHECK_PATH: '' };")
                .contains("'../../../editor/src/main/release/lsp/no-shares.cjs'");
        assertThat(line.split(": ").length - 1).as("and no more").isEqualTo(given.size());
    }
}
