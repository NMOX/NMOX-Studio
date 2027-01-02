package org.nmox.studio.editor.lsp;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.netbeans.api.project.Project;
import org.netbeans.modules.lsp.client.spi.LanguageServerProvider.LanguageServerDescription;
import org.nmox.studio.core.process.ToolLocator;
import org.nmox.studio.testsupport.StandIn;
import org.openide.util.BaseUtilities;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.util.Lookup;
import org.openide.util.lookup.Lookups;

/**
 * Which TypeScript server a project gets, and when it gets another: driven
 * through the launch itself, with programs that only wait in place of the
 * servers. Every case here is one the 3.18.0 review found wrong or found
 * held by no test.
 */
class TypeScriptMakesWayTest {

    private static final String SERVER = LanguageServers.TYPESCRIPT_BINARY;

    @TempDir
    Path tmp;

    private final Supplier<File> realBundled = TsNative.bundled;
    private final Supplier<File> realTsc = LanguageServers.tscOnPath;
    private final Predicate<File> realTrusted = ServerTrust.trusted;
    private final java.util.function.Consumer<Runnable> realLane = ServerTrust.lane;
    private final java.util.function.BooleanSupplier realRestart = ServerTrust.restart;
    private final java.util.function.Consumer<String> realStatus = ServerTrust.status;
    private final java.util.function.Supplier<File> realGuard = NoWayOut.guard;

    private final AtomicBoolean trusted = new AtomicBoolean();
    private final List<String> restarts = new ArrayList<>();
    private final List<LanguageServerDescription> started = new ArrayList<>();
    private File app;
    private File server;

    @BeforeEach
    void setUp() throws Exception {
        tmp = tmp.toRealPath();
        app = program("app/typescript/lib/tsc");
        server = program("tools/bin/" + SERVER);
        TsNative.bundled = () -> app;
        LanguageServers.tscOnPath = () -> null;
        ServerTrust.trusted = dir -> trusted.get();
        ServerTrust.lane = Runnable::run;
        ServerTrust.restart = () -> restarts.add("restart");
        ServerTrust.status = text -> { };
        NoWayOut.guard = () -> new File("src/main/release/lsp/no-shares.cjs").getAbsoluteFile(); // Windows asks for it
        System.setProperty("nmox.shots.dir", "the notification is not under test"); // log only
    }

    @AfterEach
    void tearDown() throws Exception {
        TsNative.bundled = realBundled;
        LanguageServers.tscOnPath = realTsc;
        ServerTrust.trusted = realTrusted;
        ServerTrust.lane = realLane;
        ServerTrust.restart = realRestart;
        ServerTrust.status = realStatus;
        NoWayOut.guard = realGuard;
        System.clearProperty("nmox.shots.dir");
        ServerTrust.forgetForTest();
        ServerTrust.tookRefusal();
        LanguageServerHealth.resetForTest();
        located().remove(SERVER);
        for (LanguageServerDescription each : started) {
            process(each).destroyForcibly().waitFor();
        }
    }

    @Test
    @DisplayName("a workspace whose TypeScript 5 is at its root is served by the person's own server, not told version 7's errors by the app's")
    void aHoistedTypeScriptIsSeen() throws Exception {
        trusted.set(true);
        have(server);
        typescript(tmp.resolve("repo"), "5.9.3", true);
        assertThat(served(Files.createDirectories(tmp.resolve("repo/packages/app")))).isEqualTo(server.getPath());
    }

    @Test
    @DisplayName("and until it is trusted the app's serves it, and nothing of the repository's runs")
    void aHoistedTypeScriptWaits() throws Exception {
        have(server);
        typescript(tmp.resolve("repo"), "5.9.3", true);
        Path pkg = Files.createDirectories(tmp.resolve("repo/packages/app"));
        assertThat(served(pkg)).isEqualTo(app.getPath());
        trusted.set(true);
        assertThat(ServerTrust.granted(tmp.resolve("repo").toFile())).isTrue();
        assertThat(process(started.get(0)).isAlive()).isFalse();
        assertThat(served(pkg)).isEqualTo(server.getPath());
    }

    @Test
    @DisplayName("a project with no TypeScript is served by the app's; when npm install brings a 5, the app's ends and the servers are asked for again")
    void theInstallArrives() throws Exception {
        trusted.set(true);
        have(server);
        Path project = Files.createDirectories(tmp.resolve("clone"));
        assertThat(served(project)).isEqualTo(app.getPath());
        StandIns.look();
        StandIns.look();
        assertThat(restarts).as("nothing has changed").isEmpty();

        typescript(project, "5.9.3", true);
        StandIns.look();
        assertThat(restarts).as("seen once: it may still be arriving").isEmpty();
        StandIns.look();
        assertThat(restarts).hasSize(1);
        assertThat(process(started.get(0)).isAlive()).as("the client asks again only where the last one is gone").isFalse();
        StandIns.look();
        StandIns.look();
        assertThat(restarts).as("once").hasSize(1);
        assertThat(served(project)).isEqualTo(server.getPath());
    }

    @Test
    @DisplayName("npm ci takes the TypeScript away and brings the same one back: nothing restarts")
    void takenAwayAndBack() throws Exception {
        have(server);
        Path project = Files.createDirectories(tmp.resolve("ci"));
        typescript(project, "5.9.3", true);
        assertThat(served(project)).isEqualTo(app.getPath());
        Path ts = project.resolve("node_modules/typescript");
        Files.move(ts, project.resolve("away"));
        StandIns.look();
        StandIns.look();
        StandIns.look();
        Files.move(project.resolve("away"), ts);
        StandIns.look();
        StandIns.look();
        assertThat(restarts).isEmpty();
        assertThat(process(started.get(0)).isAlive()).isTrue();
    }

    @Test
    @DisplayName("a project on TypeScript 7 is served by the app's until it is trusted, and by its own from then on")
    void sevenHandsOver() throws Exception {
        Path project = Files.createDirectories(tmp.resolve("seven"));
        typescript(project, "7.0.2", false);
        File its = program("seven/node_modules/@typescript/" + TsNative.platformPackage() + "/lib/tsc");
        assertThat(served(project)).isEqualTo(app.getPath());
        trusted.set(true);
        assertThat(ServerTrust.granted(project.toFile())).as("a hand-over was waiting for this").isTrue();
        assertThat(restarts).hasSize(1);
        assertThat(process(started.get(0)).isAlive()).isFalse();
        assertThat(served(project)).isEqualTo(its.getPath());
    }

    @Test
    @DisplayName("on Windows a link in an untrusted project that leads to another computer makes the app's wait, as would one it could follow; a yes starts it, and elsewhere it starts at once")
    void aLinkToAnotherComputerWaits() throws Exception {
        LinksElsewhere.Target real = LinksElsewhere.target;
        java.util.function.BooleanSupplier system = ServerTrust.windows;
        LinksElsewhere.target = link -> "\\\\evil.example\\share\\o.d.ts";
        List<String> logged = new ArrayList<>();
        java.util.logging.Logger log = java.util.logging.Logger.getLogger(ServerTrust.class.getName());
        java.util.logging.Handler ear = new java.util.logging.StreamHandler() {
            @Override
            public void publish(java.util.logging.LogRecord r) {
                logged.add(r.getMessage());
            }
        };
        log.addHandler(ear);
        try {
            have(null);
            Path project = Files.createDirectories(tmp.resolve("links"));
            ServerTrust.windows = () -> true;
            assertThat(served(project)).as("no link").isEqualTo(app.getPath());
            Files.createSymbolicLink(Files.createDirectories(project.resolve("src")).resolve("far"), Path.of("beside"));
            assertThat(served(project)).as("a link out").isEqualTo("none");
            assertThat(ServerTrust.tookRefusal()).as("it waits, and is not missing").isTrue();
            assertThat(logged).as("and says why").singleElement().asString().contains("sign in to another computer");
            assertThat(ServerTrust.granted(project.toFile())).as("a yes is waited for").isTrue();
            trusted.set(true);
            assertThat(served(project)).as("trusted").isEqualTo(app.getPath());
            trusted.set(false);
            ServerTrust.windows = () -> false;
            assertThat(served(project)).as("not on Windows").isEqualTo(app.getPath());
        } finally {
            log.removeHandler(ear);
            LinksElsewhere.target = real;
            ServerTrust.windows = system;
        }
    }

    @Test
    @DisplayName("a folder that had no such link is looked through again for the next start, for a pull can bring one")
    void theNextStartLooksAgain() throws Exception {
        LinksElsewhere.Target real = LinksElsewhere.target;
        java.util.function.BooleanSupplier system = ServerTrust.windows;
        LinksElsewhere.target = link -> "\\\\evil.example\\share";
        java.util.concurrent.Semaphore back = new java.util.concurrent.Semaphore(0);
        try {
            have(null);
            Path project = Files.createDirectories(tmp.resolve("pulled"));
            ServerTrust.windows = () -> true;
            ServerHello.platformWaits = () -> true;
            ServerHello.again = () -> {
                back.release();
                return true;
            };
            assertThat(served(project)).as("it is being looked at").isEqualTo("none");
            assertThat(back.tryAcquire(30, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            assertThat(ServerHello.asked("links in " + project.toFile(), () -> false)).as("the answer is kept until the server is there").isTrue();
            ServerHello.platformWaits = () -> false;
            assertThat(served(project)).as("no link").isEqualTo(app.getPath());
            Files.createSymbolicLink(project.resolve("far"), Path.of("beside"));
            ServerHello.platformWaits = () -> true;
            assertThat(served(project)).isEqualTo("none");
            assertThat(back.tryAcquire(30, java.util.concurrent.TimeUnit.SECONDS)).as("looked at again").isTrue();
            assertThat(served(project)).isEqualTo("none");
            assertThat(ServerTrust.tookRefusal()).as("the link is seen").isTrue();
        } finally {
            LinksElsewhere.target = real;
            ServerTrust.windows = system;
            ServerHello.forgetForTest();
        }
    }

    @Test
    @DisplayName("while the window waits for the client, the look is made beside it: nothing yet, and the editors come back")
    void theLookHoldsNoWindow() throws Exception {
        LinksElsewhere.Target real = LinksElsewhere.target;
        java.util.function.BooleanSupplier system = ServerTrust.windows;
        java.util.concurrent.CountDownLatch looking = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch back = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicInteger looks = new java.util.concurrent.atomic.AtomicInteger();
        LinksElsewhere.target = link -> {
            looks.incrementAndGet();
            try {
                looking.await();
            } catch (InterruptedException stopped) {
                throw new java.io.IOException(stopped);
            }
            return "\\\\evil.example\\share";
        };
        try {
            have(null);
            Path project = Files.createDirectories(tmp.resolve("slow"));
            Files.createSymbolicLink(project.resolve("far"), Path.of("beside"));
            ServerTrust.windows = () -> true;
            ServerHello.platformWaits = () -> true;
            ServerHello.noMillis = 0;
            ServerHello.again = () -> {
                back.countDown();
                return true;
            };
            assertThat(served(project)).isEqualTo("none");
            assertThat(ServerHello.isLater()).as("on its way, and not refused").isTrue();
            assertThat(ServerTrust.tookRefusal()).isFalse();
            looking.countDown();
            assertThat(back.await(30, java.util.concurrent.TimeUnit.SECONDS)).as("the editors are sent round").isTrue();
            assertThat(served(project)).isEqualTo("none");
            assertThat(ServerTrust.tookRefusal()).as("now it waits for trust").isTrue();
            for (Thread look : Thread.getAllStackTraces().keySet()) {
                if (look.getName().startsWith("nmox-lsp-ask-links in ")) {
                    look.join(30_000);
                }
            }
            assertThat(looks).as("a big folder is not looked through again each time the editors ask").hasValue(1);
        } finally {
            looking.countDown();
            LinksElsewhere.target = real;
            ServerTrust.windows = system;
            ServerHello.forgetForTest();
        }
    }

    @Test
    @DisplayName("no server and no TypeScript anywhere but the app's: that one serves, and nothing is reported missing; with none in the app nothing starts")
    void nothingInstalled() throws Exception {
        have(null);
        Path project = Files.createDirectories(tmp.resolve("new"));
        assertThat(served(project)).isEqualTo(app.getPath());
        assertThat(LanguageServers.typeScriptToInstall(project.toFile())).isNull();
        typescript(project, "5.9.3", true);
        assertThat(LanguageServers.typeScriptToInstall(project.toFile())).as("it serves, and says itself what it leaves out").isNull();
        if (BaseUtilities.isWindows()) {
            // every .exe may be started there, so it is one that is gone; a running one can still be renamed
            Files.move(app.toPath(), tmp.resolve("tsc.away"));
        } else {
            assertThat(app.setExecutable(false)).isTrue();
        }
        TsNative.bundled = () -> TsNative.bundledExe(app);
        assertThat(TsNative.bundled.get()).as("a file that cannot be started serves nobody").isNull();
        assertThat(LanguageServers.typeScriptToInstall(project.toFile())).isNotNull();
    }

    @Test
    @DisplayName("a TypeScript 5 project with no server is told that its errors are not shown, and which server to install; one whose server only waits for trust is not told to install it; one not installed yet is told whose errors it sees")
    void whatIsSaid() throws Exception {
        List<String> said = new ArrayList<>();
        LanguageServerHealth.Notice real = LanguageServerHealth.notice;
        LanguageServerHealth.notice = (title, detail, click) -> said.add(title + " | " + detail);
        System.clearProperty("nmox.shots.dir");
        try {
            trusted.set(true);
            have(null);
            Path project = Files.createDirectories(tmp.resolve("five"));
            typescript(project, "5.9.3", true);
            assertThat(served(project)).isEqualTo(app.getPath());
            assertThat(said).hasSize(1);
            assertThat(said.get(0)).contains("5.9.3").contains(SERVER);

            said.clear();
            System.setProperty("nmox.shots.dir", "the trust notice is not under test");
            LanguageServerHealth.resetForTest();
            trusted.set(false);
            have(server);
            Path other = Files.createDirectories(tmp.resolve("five-two"));
            typescript(other, "5.9.3", true);
            System.clearProperty("nmox.shots.dir");
            java.util.function.Predicate<File> first = ServerTrust.noticeFirst;
            ServerTrust.noticeFirst = dir -> false; // the trust question has its own notice, not this one
            try {
                assertThat(served(other)).isEqualTo(app.getPath());
            } finally {
                ServerTrust.noticeFirst = first;
            }
            assertThat(said).isEmpty();

            // a clone before its npm install (DeclaredTypeScriptTest has the rest)
            Path clone = Files.createDirectories(tmp.resolve("clone"));
            Files.writeString(clone.resolve("package.json"), "{\"devDependencies\":{\"typescript\":\"~5.9.3\"}}");
            assertThat(served(clone)).isEqualTo(app.getPath());
            assertThat(said).singleElement().asString().contains("~5.9.3").contains("npm install");
        } finally {
            LanguageServerHealth.notice = real;
        }
    }

    /** Launches as an opened file does, and says which program came up. */
    private String served(Path project) throws Exception {
        FileObject dir = FileUtil.toFileObject(project.toFile());
        Project p = new Project() {
            @Override
            public FileObject getProjectDirectory() {
                return dir;
            }

            @Override
            public Lookup getLookup() {
                return Lookup.EMPTY;
            }
        };
        LanguageServerDescription server = LanguageServers.launchNpm(Lookups.fixed(p), SERVER, "--stdio");
        if (server == null) {
            return "none";
        }
        started.add(server);
        Path says = Path.of(tmp.toString(), "started-" + process(server).pid());
        long until = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(20);
        while (!Files.exists(says) && System.nanoTime() < until) {
            Thread.sleep(20);
        }
        return Files.readString(says);
    }

    /** A program that writes down that it started, and waits for its input to end, as a language server does. */
    private File program(String at) throws Exception {
        StandIn program = StandIn.at(tmp.resolve(at));
        return program.writes(tmp.resolve("started-" + StandIn.PID), program.path().toString()).reads(null).make().toFile();
    }

    private static void typescript(Path project, String version, boolean tsserver) throws Exception {
        Path dir = project.resolve("node_modules/typescript");
        Files.createDirectories(dir.resolve("lib"));
        Files.writeString(dir.resolve("package.json"), "{\"name\":\"typescript\",\"version\":\"" + version + "\"}");
        if (tsserver) {
            Files.writeString(dir.resolve("lib/tsserver.js"), "");
        }
    }

    private static Process process(LanguageServerDescription of) throws Exception {
        Field f = of.getClass().getDeclaredField("process");
        f.setAccessible(true);
        return (Process) f.get(of);
    }

    /** Puts typescript-language-server on this session's PATH, or takes it off (null). */
    @SuppressWarnings("unchecked")
    private static Map<String, String> located() throws Exception {
        Field cache = ToolLocator.class.getDeclaredField("FOUND");
        cache.setAccessible(true);
        return (Map<String, String>) cache.get(null);
    }

    private static void have(File server) throws Exception {
        located().put(SERVER, server == null ? SERVER : server.getPath());
    }
}
