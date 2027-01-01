package org.nmox.studio.editor.lsp;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.netbeans.api.editor.mimelookup.MimeRegistration;
import org.netbeans.api.editor.mimelookup.MimeRegistrations;
import org.netbeans.api.project.Project;
import org.netbeans.modules.lsp.client.spi.LanguageServerProvider;
import org.netbeans.modules.lsp.client.spi.MultiMimeLanguageServerProvider;
import org.nmox.studio.core.process.ToolLocator;
import org.openide.filesystems.FileUtil;
import org.openide.util.Lookup;

/**
 * Real language intelligence: each provider launches the language's
 * own server over stdio and hands it to the platform's LSP client -
 * definitions, hover, semantic completion, rename and live
 * diagnostics arrive wholesale. Servers are found through ToolLocator
 * (Homebrew, npm, cargo, go, dotnet tool, coursier, gem installs); a
 * missing server degrades silently to the TextMate-level experience.
 *
 * Where an ecosystem has competing servers the provider tries them in
 * preference order (ruby-lsp before solargraph, csharp-ls before
 * OmniSharp) so whichever one the developer actually installed wins.
 */
public final class LanguageServers {

    // -J-Dorg.nmox.studio.editor.level=FINE lands these in messages.log (v2.63.0: the platform logger, not stderr)
    private static final java.util.logging.Logger LOG =
            java.util.logging.Logger.getLogger(LanguageServers.class.getName());

    private LanguageServers() {
    }

    /** Launches a server command in the project root; null when unavailable. */
    static LanguageServerProvider.LanguageServerDescription launch(Lookup lookup, List<String> command) {
        return launch(lookup, command, (org.json.JSONObject) null);
    }

    /**
     * As {@link #launch}; a non-null {@code initOptions} additionally
     * rewrites the client's initialize request to carry those
     * server-specific {@code initializationOptions} — deno lsp needs
     * {@code enable:true}, Vue's language server needs
     * {@code typescript.tsdk} + {@code vue.hybridMode:false}; without
     * them each server boots and stays silent (see
     * {@link InitOptionsInjector}).
     */
    static LanguageServerProvider.LanguageServerDescription launch(Lookup lookup,
            List<String> command, org.json.JSONObject initOptions) {
        return launch(lookup, command, initOptions, null);
    }

    /**
     * How {@link PullDiagnostics} sits between the client and a server
     * that reports a file's problems only when asked. One server needs it
     * today, TypeScript 7's, and it is switched on per server because it
     * was measured per server: a server that also publishes by itself
     * would have every problem reported twice.
     *
     * @param shown which of the problems reach the client
     * @param heldBack told when a project's settings hold them back; may be null
     * @param standIn whether this server is not the project's own, and
     *        makes way when the project's may serve or has arrived ({@link StandIns})
     * @param offline whether it may start no program, and so fetch
     *        nothing ({@link TsNative#offline})
     */
    record Asking(PullDiagnostics.Shown shown, Runnable heldBack, boolean standIn, boolean offline) {

        /** TypeScript 7 for a project that is written for it, or that names no TypeScript. */
        static Asking all(boolean standIn, boolean offline) {
            return new Asking(PullDiagnostics.Shown.ALL, null, standIn, offline);
        }
    }

    /** Starts a TypeScript 7 ({@link TsNative}): every launch of one goes through here. */
    private static LanguageServerProvider.LanguageServerDescription launchTypeScript7(Lookup lookup, File exe, Asking asking) {
        File dir = projectDir(lookup);
        String command = TsNative.command(exe).get(0);
        if (ServerTrust.followsLinks(command, dir)) {
            Boolean stays = ServerHello.asked("links in " + dir, () -> !LinksElsewhere.mayLead(dir));
            if (stays == null) {
                return null; // it is being looked at, and the editors come back
            }
            if (!stays) {
                ServerTrust.waits(command, dir, true);
                return null;
            }
        }
        return launch(lookup, TsNative.command(exe), asking.offline() ? TsNative.fetchNothing() : null, asking);
    }

    /** As above, for a server that is asked for problems; {@code asking} is null for every other. */
    static LanguageServerProvider.LanguageServerDescription launch(Lookup lookup,
            List<String> command, org.json.JSONObject initOptions, Asking asking) {
        ServerHello.begins();
        try {
            File dir = projectDir(lookup);
            // nothing a project controls runs before the project is trusted:
            // most servers build, expand or load what they analyse (3.5.6)
            if (ServerTrust.refuses(command.get(0), dir)) {
                return null;
            }
            // without trust it may read, and is given no way to the network (3.24.11)
            NoWayOut kept = NoWayOut.in(command.get(0), dir);
            // asked for while the platform's client holds the lock the window
            // waits for, a server is greeted beside it: see ServerHello (3.24.0).
            // (A file in no project is not: the client roots it where we cannot see.)
            boolean waits = ServerHello.platformWaits.getAsBoolean();
            ServerHello.Key hello = dir != null && waits ? new ServerHello.Key(List.copyOf(command), dir,
                    initOptions + (asking == null ? "" : " " + asking.shown()) + kept) : null;
            if (dir == null && waits && ServerHello.wasSilent(command)) {
                return null;
            }
            if (hello != null) {
                ServerHello.Server ready = ServerHello.take(hello);
                if (ready != null) {
                    return described(command.get(0), ready.process, ready.in(), ready.out());
                }
                if (ServerHello.notYet(hello)) {
                    return null;
                }
            }
            List<String> resolved = ToolLocator.resolveCommand(command);
            if (refusesCommand(resolved.get(0), command.get(0))) {
                return null;
            }
            ProcessBuilder pb = new ProcessBuilder(org.nmox.studio.core.process.BatchCommand.toStart(resolved));
            // a file in no project: the server starts in the person's home, not
            // in whatever folder the IDE was launched from (3.14.0)
            // (null is the neutral folder.) Whatever git the server starts is
            // kept below the trusted folder: see ProcessSupport.startIn (3.17.0)
            org.nmox.studio.core.process.ProcessSupport.startIn(pb, dir);
            org.nmox.studio.core.process.ProcessSupport.setVariable(pb.environment(), "PATH", asking != null && asking.offline() ? "" : ToolLocator.augmentedPath());
            kept.close(pb.environment());
            // stderr is drained into a bounded tail, never DISCARDed: a
            // server that crashes says why in the log and on the status
            // line (3.4) — see ServerStderr
            Process process = org.nmox.studio.core.process.StartedIn.keep(dir, pb.start());
            // asked again now that it is on the list: a server that runs what
            // it reads does not outlive trust taken back meanwhile (3.24.0)
            if (ServerTrust.refuses(command.get(0), dir)) {
                org.nmox.studio.core.process.ProcessSupport.killTree(process);
                return null;
            }
            if (kept.endsWhatIsTooFree(command.get(0), process)) {
                return launch(lookup, command, initOptions, asking);
            }
            ServerStderr.watch(process, new File(command.get(0)).getName(), ServerStderr::toStatusLine);
            if (asking != null && asking.standIn() && dir != null) {
                StandIns.add(dir, process);
            }
            kept.untilTrusted(command.get(0), process);
            java.io.OutputStream serverIn = process.getOutputStream();
            java.io.InputStream serverOut = process.getInputStream();
            if (asking != null) {
                PullDiagnostics asks = new PullDiagnostics(serverIn, serverOut,
                        new File(command.get(0)).getName(), asking.shown(), asking.heldBack());
                serverIn = asks.toServer();
                serverOut = asks.fromServer();
            }
            if (initOptions != null) {
                serverIn = new InitOptionsInjector(serverIn, initOptions);
            }
            if (hello != null && ServerHello.greet(hello, new File(command.get(0)).getName(), process, serverIn, serverOut)) {
                return null; // it is on its way, and is handed over when it has answered
            }
            if (dir == null && waits) {
                serverOut = ServerHello.limited(command, new File(command.get(0)).getName(), process, serverOut);
            }
            return described(command.get(0), process, serverIn, serverOut);
        } catch (IOException ex) {
            // no popup: a missing language server is a normal condition, but
            // the log should say why intelligence is absent for this mime
            java.util.logging.Logger.getLogger(LanguageServers.class.getName())
                    .log(java.util.logging.Level.INFO,
                            "Language server failed to launch: {0} ({1})",
                            new Object[]{command, ex.getMessage()});
            return null;
        }
    }

    private static LanguageServerProvider.LanguageServerDescription described(String command, Process process,
            java.io.OutputStream serverIn, java.io.InputStream serverOut) {
        // the Lookup carries the languageId mapping: without it the
        // client sends the RAW MIME as didOpen's languageId and
        // id-keyed servers (ngserver above all) silently ignore the
        // document — see LspLanguageIds
        // the server's problems also reach Action Items (3.1.0): every
        // byte passes through unchanged — see DiagnosticsTap
        return LanguageServerProvider.LanguageServerDescription.create(
                new DiagnosticsTap(serverOut, command), serverIn, process,
                org.openide.util.lookup.Lookups.fixed(new LspLanguageIds()));
    }

    /**
     * Whether a launch that returned nothing is a server that is missing.
     * One waiting for trust is installed, and so is one that is still
     * being greeted.
     */
    private static boolean missing(LanguageServerProvider.LanguageServerDescription result) {
        boolean refused = ServerTrust.tookRefusal();
        return result == null && !refused && !ServerHello.isLater();
    }

    /** A single-server provider call: launch, and on failure tell the user how to install it. */
    static LanguageServerProvider.LanguageServerDescription provide(Lookup lookup, List<String> command) {
        return reported(launch(lookup, command), command.get(0));
    }

    /** As a launch that found nothing, where none was tried: an earlier one on this thread has no say. */
    static LanguageServerProvider.LanguageServerDescription without(String primaryBinary) {
        ServerHello.begins();
        return reported(null, primaryBinary);
    }

    /** Notifies (once per session) how to install {@code primaryBinary} when the server didn't start. */
    static LanguageServerProvider.LanguageServerDescription reported(
            LanguageServerProvider.LanguageServerDescription result, String primaryBinary) {
        if (missing(result)) {
            LanguageServerHealth.reportMissing(primaryBinary);
        }
        return result;
    }

    /**
     * Servers that are a package inside an interpreter: Perl's, R's,
     * Julia's, Racket's.
     *
     * <p>The interpreter being on PATH says nothing about the package.
     * Without it the "server" starts, prints that it cannot find the
     * package, and exits; the LSP client then fails its handshake on a
     * closed stream and tries again for the next feature that asks. A
     * machine with Racket and no {@code racket-langserver} did that five
     * times for one opened file, wrote each failure to the log, and never
     * showed the notification that says what to install, because the
     * launch itself had succeeded (3.5.5; the rust-analyzer proxy was
     * the same shape, v1.351.0).
     *
     * <p>The rule is one-sided on purpose. A probe that runs to its end
     * and exits non-zero is a definite no. Anything else (no such
     * interpreter, a probe still running at the limit) is "not known",
     * and the launch goes ahead as it always did: a slow machine must
     * not lose a server that works.
     */
    static final class Hosted {

        private static final Set<String> PRESENT = java.util.concurrent.ConcurrentHashMap.newKeySet();
        private static final java.time.Duration LIMIT = java.time.Duration.ofSeconds(6);

        private Hosted() {
        }

        /**
         * True when the probe says the package is not there. A package
         * once seen is not asked for again this session; an absent one
         * is asked for every time, so installing it needs no restart.
         */
        static boolean absent(String server, List<String> probe) {
            if (PRESENT.contains(server)) {
                return false;
            }
            Boolean there = ServerHello.asked(server, () -> !saysNo(probe, LIMIT));
            if (there == null || !there) {
                return true; // not there, or not known yet: ServerHello.isLater tells the two apart
            }
            PRESENT.add(server);
            return false;
        }

        static boolean saysNo(List<String> probe, java.time.Duration limit) {
            try {
                List<String> resolved = ToolLocator.resolveCommand(probe);
                org.nmox.studio.core.process.ProcessSupport.BoundedResult result =
                        org.nmox.studio.core.process.ProcessSupport.runBounded(resolved, null, limit);
                return !result.timedOut() && result.exitCode() != 0;
            } catch (Exception notRunnable) {
                return false; // no interpreter at all: launch() refuses that and says so
            }
        }

        static void forgetForTest() {
            PRESENT.clear();
        }
    }

    /** The first candidate that launches wins; null when none can. */
    @SafeVarargs
    static LanguageServerProvider.LanguageServerDescription launchFirst(
            Lookup lookup, List<String>... candidates) {
        for (List<String> candidate : candidates) {
            LanguageServerProvider.LanguageServerDescription server = launch(lookup, candidate);
            if (server != null || ServerHello.isLater()) {
                return server;
            }
        }
        return null;
    }

    /**
     * For npm-distributed servers: prefer the project's own
     * node_modules/.bin install over the global binary, so the server
     * version matches what the project pinned.
     */
    static LanguageServerProvider.LanguageServerDescription launchNpm(
            Lookup lookup, String bin, String... args) {
        ServerHello.begins(); // what is on its way is asked below, also where nothing is launched
        File dir = projectDir(lookup);
        File local = dir == null ? null : inBin(new File(dir, "node_modules/.bin"), bin);
        // A committed node_modules/.bin/<server> is attacker-controlled
        // code in a cloned repo; running it on file-open is RCE. Only
        // prefer the project-LOCAL binary when the workspace is trusted
        // (a SILENT check — the LSP client calls this constantly, so it
        // must never prompt); untrusted, fall back to the user's own
        // global tool on PATH. The debug actions already gate their
        // spawns; the LSP layer must too.
        boolean useLocal = local != null
                && org.nmox.studio.rack.service.WorkspaceTrust.mayStart(dir);
        List<String> cmd = new ArrayList<>();
        cmd.add(useLocal ? local.getAbsolutePath() : bin);
        cmd.addAll(List.of(args));
        org.json.JSONObject loneFile = null;
        // report the package name, not the resolved node_modules path
        if ("typescript-language-server".equals(bin)) {
            // which TypeScript is here decides which server serves it
            // (v2.85.0 named the wall; 3.10.0 put the door in it): a
            // TypeScript with a tsserver gets typescript-language-server,
            // and one without (7, the Go port) gets its own native server
            String resolved = useLocal ? local.getAbsolutePath() : ToolLocator.resolve(bin);
            File serverBin = resolved == null ? null : new File(resolved);
            boolean haveServer = serverBin != null && serverBin.isAbsolute();
            TsServerPrecheck.Verdict v = TsServerPrecheck.check(dir, haveServer ? serverBin : null);
            if (v.kind() == TsServerPrecheck.Kind.NO_TSSERVER) {
                return nativeTypeScript(lookup, dir, v);
            }
            if (v.kind() == TsServerPrecheck.Kind.NOT_FOUND) {
                // none where the older server would look: the user's own 7 serves, or the app's
                File reader = TsNative.reader(tscOnPath.get(), dir);
                if (reader != null) {
                    boolean trusted = dir != null && ServerTrust.trusted.test(dir);
                    return DeclaredTypeScript.explained(dir, reader,
                            launchTypeScript7(lookup, reader, Asking.all(true, TsNative.offline(reader, trusted))));
                }
                if (!haveServer) {
                    // nothing on this machine serves TypeScript or JavaScript:
                    // one package does, and it is not the older server
                    LanguageServerHealth.reportMissing("typescript", LanguageServerHealth.OWN_TYPESCRIPT,
                            eslintToInstall(dir));
                    return null;
                }
            }
            if (v.kind() == TsServerPrecheck.Kind.SERVEABLE) {
                LanguageServerProvider.LanguageServerDescription standIn = standIn(lookup, dir, v, haveServer);
                if (standIn != null || ServerHello.isLater()) {
                    return standIn;
                }
            }
            if (dir == null && haveServer) {
                // a file in no project: the platform tells the server that the file's own
                // folder is the workspace, and the server would load a TypeScript that lies
                // there or in any folder above it, with nobody asked. So it is told which one
                // to load: its own. One that has none does not start (3.17.0)
                File own = TsServerPrecheck.ownTsserver(serverBin);
                if (own == null) {
                    ServerTrust.refusesLoneFile(bin);
                    ServerTrust.tookRefusal();
                    return null;
                }
                loneFile = new org.json.JSONObject()
                        .put("tsserver", new org.json.JSONObject().put("path", own.getAbsolutePath()));
            }
        }
        LanguageServerProvider.LanguageServerDescription server = launch(lookup, cmd, loneFile);
        if (missing(server)) {
            // a project that uses TypeScript and ESLint and has neither server is
            // offered both in one notice, whichever of the two is asked for first
            LanguageServerCatalog.Server also = "typescript-language-server".equals(bin) ? eslintToInstall(dir)
                    : ESLINT_BINARY.equals(bin) ? typeScriptToInstall(dir) : null;
            LanguageServerHealth.reportMissing(bin, LanguageServerCatalog.forBinary(bin), also);
        }
        return server;
    }

    /**
     * A TypeScript 7 for a project whose own TypeScript is 5 or 6, while
     * that one's server is not installed or may not run here yet
     * ({@link TsNative#standsIn}); null when the project's own is to
     * serve, or there is no TypeScript 7. It ends when the project is
     * trusted or its server is installed, and the project's takes over.
     */
    private static LanguageServerProvider.LanguageServerDescription standIn(
            Lookup lookup, File dir, TsServerPrecheck.Verdict v, boolean haveServer) {
        boolean runsProject = ServerTrust.runsHere(TYPESCRIPT_BINARY, dir);
        boolean trusted = dir != null && ServerTrust.trusted.test(dir);
        File reader = TsNative.reader(tscOnPath.get(), dir);
        if (!TsNative.standsIn(haveServer, runsProject, trusted, reader != null)) {
            return null;
        }
        if (haveServer) {
            // installed, and waiting only for the project to be trusted: that is
            // asked as it always was, and the reader gives what it can meanwhile
            ServerTrust.waits(TYPESCRIPT_BINARY, dir);
            ServerTrust.tookRefusal();
        }
        PullDiagnostics.Shown shown = TsNative.shownFor(v.version());
        Runnable say = haveServer ? null : () -> LanguageServerHealth.reportErrorsNotShown(
                v.version(), TsNative.versionOf(reader), eslintToInstall(dir));
        LanguageServerProvider.LanguageServerDescription server = launchTypeScript7(lookup, reader,
                new Asking(shown, shown == PullDiagnostics.Shown.WHILE_SETTINGS_FIT ? say : null, true, TsNative.offline(reader, trusted)));
        if (server != null && shown == PullDiagnostics.Shown.NONE && say != null) {
            say.run();
        }
        return server;
    }

    static final String TYPESCRIPT_BINARY = "typescript-language-server";

    static final String ESLINT_BINARY = "vscode-eslint-language-server";

    /** Whether a server binary is there to start: on the PATH, looked for afresh, or the project's own in a trusted project. */
    static boolean serverIsThere(String bin, File dir) {
        return CataloguedServers.onPath.test(bin)
                || (dir != null && CataloguedServers.inProject(dir, bin) && ServerTrust.trusted.test(dir));
    }

    /**
     * The ESLint server's install when this project lints with ESLint and
     * no server for it is there; null otherwise. A project with no ESLint
     * configuration starts no ESLint server ({@link EslintServer}), so it
     * is missing nothing. Disk only.
     */
    static LanguageServerCatalog.Server eslintToInstall(File dir) {
        if (dir == null || !hasEslintConfig(dir) || serverIsThere(ESLINT_BINARY, dir)) {
            return null;
        }
        return LanguageServerCatalog.forBinary(ESLINT_BINARY);
    }

    /**
     * What a TypeScript or JavaScript file's launch would report as
     * missing in this project, or null when something serves it:
     * {@link #launchNpm}'s decision without its launch. With no
     * TypeScript anywhere it is the user's own TypeScript, which brings
     * its server; with a TypeScript 5 or 6 in the project it is
     * typescript-language-server; a TypeScript 7 in the project has its
     * own server and its own notice. Disk only.
     */
    static LanguageServerCatalog.Server typeScriptToInstall(File dir) {
        String bin = TYPESCRIPT_BINARY;
        if (serverIsThere(bin, dir)) {
            return null;
        }
        TsServerPrecheck.Verdict found = TsServerPrecheck.check(dir, null);
        if (found.kind() == TsServerPrecheck.Kind.NO_TSSERVER) {
            return null;
        }
        if (found.kind() == TsServerPrecheck.Kind.NOT_FOUND) {
            return WaitingIntelligence.ownCompiler.test(dir) ? null : LanguageServerHealth.OWN_TYPESCRIPT;
        }
        // a TypeScript 7 serves it already, and says what it leaves out itself
        return WaitingIntelligence.ownCompiler.test(dir) ? null : LanguageServerCatalog.forBinary(bin);
    }

    /**
     * TypeScript 7 where the server looks: start TypeScript's own server
     * ({@link TsNative}), from the project when the project is trusted
     * and from the user's own install, or the app's, when it is not. The decision is
     * {@link TsNative#choose}; this method only gathers its four facts
     * and does what it says.
     */
    private static LanguageServerProvider.LanguageServerDescription nativeTypeScript(
            Lookup lookup, File dir, TsServerPrecheck.Verdict v) {
        File found = TsNative.exe(v.typescriptDir());
        File own = TsNative.reader(tscOnPath.get(), dir);
        boolean trusted = dir != null && ServerTrust.trusted.test(dir);
        TsNative.Choice choice = TsNative.choose(found != null, v.workspace(), trusted, own != null);
        switch (choice) {
            case FOUND, OWN -> {
                File exe = choice == TsNative.Choice.FOUND ? found : own;
                boolean reader = choice == TsNative.Choice.OWN;
                if (reader && found != null && dir != null) {
                    ServerTrust.handsOver(found.getAbsolutePath(), dir);
                }
                LanguageServerProvider.LanguageServerDescription server =
                        launchTypeScript7(lookup, exe, Asking.all(reader, TsNative.offline(exe, trusted)));
                if (missing(server)) {
                    LanguageServerHealth.reportNoCompiler(v.version());
                }
                return server;
            }
            case WAIT_FOR_TRUST -> {
                // the compiler was found through the project, so it is the
                // project's wherever its path leads: said, and waited for
                ServerTrust.waits(found.getAbsolutePath(), dir);
                ServerTrust.tookRefusal();
                return null;
            }
            default -> {
                LanguageServerHealth.reportNoCompiler(v.version());
                return null;
            }
        }
    }

    /** {@link #findTsc}. Swapped by tests: a machine that has a TypeScript is not every machine. */
    static java.util.function.Supplier<File> tscOnPath = LanguageServers::findTsc;

    /** The {@code tsc} launcher on the PATH, looked for afresh: one the user just installed is seen. */
    static File findTsc() {
        for (String pathDir : ToolLocator.augmentedPath().split(File.pathSeparator)) {
            File tsc = ToolLocator.foundIn(new File(pathDir), TsNative.BINARY);
            if (tsc != null) {
                return tsc;
            }
        }
        return null;
    }

    /**
     * True when the command's first word cannot possibly run: a bare
     * unresolved name that is nowhere on the PATH. An ABSOLUTE path is
     * judged by the file itself — v1.218.0: the old bare-name check ran
     * {@code new File(pathDir, absolutePath)} for every PATH entry,
     * which never resolves, so every absolute command was refused —
     * including the project-local {@code .bin/ngserver} the v1.216.0
     * fix resolves. The Angular Language Service could never launch.
     */
    static boolean refusesCommand(String resolvedFirst, String originalFirst) {
        File first = new File(resolvedFirst);
        if (first.isAbsolute()) {
            return !ToolLocator.isProgram(first);
        }
        return resolvedFirst.equals(originalFirst) && !onPath(originalFirst);
    }

    /** A server npm installed in a {@code node_modules/.bin}, as this system starts it, or null. */
    static File inBin(File bin, String name) {
        File found = ToolLocator.foundIn(bin, name);
        return found != null && ToolLocator.isProgram(found) ? found : null;
    }

    private static boolean onPath(String name) {
        for (String dir : ToolLocator.augmentedPath().split(File.pathSeparator)) {
            if (ToolLocator.foundIn(new File(dir), name) != null) {
                return true;
            }
        }
        return false;
    }

    /**
     * The nearest directory at-or-above {@code start} carrying
     * {@code angular.json}, or null. Bounded walk — the v1.223.0 cure
     * applied to the LSP consumer.
     */
    static File angularRootAbove(File start) {
        return rootAbove(start, "angular.json");
    }

    /**
     * The nearest directory at-or-above {@code start} carrying a Deno
     * manifest — the workspace where {@code deno lsp} is the honest
     * TypeScript authority (the Angular rule of v1.349.0, second
     * consumer: two servers must not share a mime, and tsserver's view
     * of Deno code is actively WRONG — {@code Deno} globals and
     * {@code jsr:}/{@code npm:}/{@code https:} specifiers all flag).
     */
    static File denoRootAbove(File start) {
        return rootAbove(start, "deno.json", "deno.jsonc");
    }

    /**
     * Climb from {@code start} looking for a marker file, BOUNDED both
     * ways: at most 8 levels, and never past the first {@code .git}
     * directory — the repo boundary. Markers are checked before the
     * boundary in the same directory, so a marker AT the repo root
     * still wins; a marker ABOVE the repo (a stray ~/deno.json — a
     * real pattern, deno's own config discovery reads ancestors) must
     * never flip another project's server authority.
     */
    public static File rootAbove(File start, String... markers) {
        File cursor = start;
        for (int up = 0; cursor != null && up < 8; up++, cursor = cursor.getParentFile()) {
            for (String marker : markers) {
                if (new File(cursor, marker).isFile()) {
                    return cursor;
                }
            }
            if (new File(cursor, ".git").exists()) {
                return null; // repo boundary: anything above belongs to someone else
            }
        }
        return null;
    }

    /** Diagnostics for the ALS chain at FINE (-J-Dorg.nmox.studio.editor.level=FINE → messages.log). */
    private static void ngProbe(String msg) {
        LOG.fine(() -> "AngularServer " + msg);
    }

    private static File projectDir(Lookup lookup) {
        Project project = lookup.lookup(Project.class);
        return project == null ? null : FileUtil.toFile(project.getProjectDirectory());
    }

    /*
     * Multi-mime providers below are SINGLETONS registered through
     * static factory methods, not classes — ledger 83's one hard
     * requirement, learned from the platform source (RELEASE300
     * LSPBindings.buildBindings; re-verified byte-identical in
     * RELEASE310, see docs/engineering/release310-dossier.md): a started server is filed under
     * every mime a MultiMimeLanguageServerProvider declares, but the
     * map is keyed by provider INSTANCE. A class-level registration
     * puts one .instance file in EACH mime folder and the layer
     * instantiates each file separately, so the second mime's lookup
     * presents a DIFFERENT instance, the keyed reuse misses, and a
     * second copy of the server starts — the exact duplicate the
     * v1.356.0 walk measured (two deno lsp for one workspace). A
     * method registration makes every mime folder's .instance resolve
     * through the same factory to the same object, and the platform's
     * own dedup does the rest.
     */

    /**
     * TypeScript AND JavaScript via one shared typescript-language-server
     * — except in Angular and Deno workspaces, where this provider
     * starts nothing at all and the workspace's own authority serves
     * the mimes ({@code ngserver} / {@code deno lsp}).
     *
     * <p>The yield is WHOLE-WORKSPACE by design (ledger 81 + ledger 83):
     * a multi-mime provider's started server is registered under every
     * declared mime, so if this started for .js inside an Angular
     * workspace it would silently rebind tsserver to text/typescript
     * beside ngserver — and the platform's rename refactoring collects
     * edit sets from EVERY server bound to the mime (decompiled,
     * {@code RenameRefactoringPlugin.lambda$prepare$6}: the capability
     * predicate is {@code iconst_1; ireturn} — always true,
     * renameProvider never consulted), which applied a class-property
     * rename twice: {@code headingheading}, proven live twice. Angular
     * workspaces get their .js tsserver from the single-mime
     * {@link AngularJavaScriptTsServer} instead; between the two of
     * them exactly one returns non-null for any (workspace, mime).
     */
    public static final class TypeScriptServer
            implements MultiMimeLanguageServerProvider {
        static final Set<String> MIMES =
                Set.of("text/typescript", "text/javascript");

        @Override
        public Set<String> getMimeTypes() {
            return MIMES;
        }

        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            boolean angular = angularRootAbove(projectDir(lookup)) != null;
            ngProbe("tsserver start: projectDir=" + projectDir(lookup)
                    + " angular=" + angular);
            if (angular) {
                return null; // ngserver owns .ts; AngularJavaScriptTsServer owns .js
            }
            if (denoRootAbove(projectDir(lookup)) != null) {
                return null; // deno lsp owns both mimes here (DenoServer)
            }
            return launchNpm(lookup, "typescript-language-server", "--stdio");
        }
    }

    private static final TypeScriptServer TYPESCRIPT_SERVER = new TypeScriptServer();

    @MimeRegistrations({
        @MimeRegistration(mimeType = "text/typescript", service = LanguageServerProvider.class),
        @MimeRegistration(mimeType = "text/javascript", service = LanguageServerProvider.class)
    })
    public static LanguageServerProvider typeScriptServer() {
        return TYPESCRIPT_SERVER;
    }

    /**
     * The Deno language server — {@code deno lsp} from the user's own
     * deno on PATH, only in workspaces carrying deno.json/deno.jsonc.
     * It understands what tsserver cannot: the {@code Deno} global,
     * {@code jsr:}/{@code npm:}/{@code https:} import specifiers, and
     * the workspace's own compilerOptions from deno.json. tsserver
     * yields the mimes here ({@link TypeScriptServer}); registration
     * order between the two providers doesn't matter because exactly
     * one of them returns non-null for any given workspace.
     *
     * <p>No trust gate: like the global tsserver, the binary is the
     * USER'S tool, and deno.json is inert configuration — nothing in
     * the workspace executes on file-open (imports are fetched for
     * type information, never run).
     */
    public static final class DenoServer
            implements MultiMimeLanguageServerProvider {
        static final Set<String> MIMES =
                Set.of("text/typescript", "text/javascript");

        @Override
        public Set<String> getMimeTypes() {
            return MIMES;
        }

        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            if (denoRootAbove(projectDir(lookup)) == null) {
                return null;
            }
            return reported(launch(lookup, List.of("deno", "lsp"),
                    new org.json.JSONObject().put("enable", true)), "deno");
        }
    }

    private static final DenoServer DENO_SERVER = new DenoServer();

    @MimeRegistrations({
        @MimeRegistration(mimeType = "text/typescript", service = LanguageServerProvider.class),
        @MimeRegistration(mimeType = "text/javascript", service = LanguageServerProvider.class)
    })
    public static LanguageServerProvider denoServer() {
        return DENO_SERVER;
    }

    /**
     * JavaScript inside ANGULAR workspaces rides its own
     * typescript-language-server — ngserver serves .ts and templates,
     * not .js, and {@link TypeScriptServer} deliberately starts nothing
     * in Angular workspaces (its multi-mime registration would rebind
     * tsserver to text/typescript beside ngserver — see its javadoc).
     * Single-mime ON PURPOSE: this class exists precisely because the
     * two mimes have different authorities here, so it must never grow
     * a second registration. Deno workspaces still take the mime away
     * ({@link DenoServer} serves .js there), hence the deno yield.
     */
    @MimeRegistration(mimeType = "text/javascript", service = LanguageServerProvider.class)
    public static final class AngularJavaScriptTsServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            if (angularRootAbove(projectDir(lookup)) == null) {
                return null; // plain workspace: TypeScriptServer serves .js
            }
            if (denoRootAbove(projectDir(lookup)) != null) {
                return null; // deno lsp owns JavaScript here (DenoServer)
            }
            return launchNpm(lookup, "typescript-language-server", "--stdio");
        }
    }

    /**
     * eslint via {@code vscode-eslint-language-server}.
     *
     * <p>Until v1.213.0 the honest matrix for a fresh React/TypeScript
     * project was lopsided: TYPE errors arrived automatically, because
     * {@link TypeScriptServer} is registered on both JS and TS mimes and
     * the LSP client starts it on file-open — but ESLINT findings, the
     * ones a JS developer actually stares at all day, existed only if you
     * mounted the PURITY rack device and pressed its button. Lint was the
     * one diagnostic gated behind learning a metaphor.
     *
     * <p>This runs eslint the way every other editor does. The premise
     * that makes it safe was decompiled rather than assumed: the
     * platform's {@code LSPBindings} collects providers with
     * {@code MimeLookup.getLookup(mime).lookupAll(...)} — a Collection —
     * so a second server on a mime joins the first rather than replacing
     * it. tsserver keeps reporting types; eslint adds rules.
     *
     * <p>The rack lane is untouched and still useful: PURITY lints the
     * whole project on demand and feeds the Action Items window, where
     * the LSP reports the file you have open. Two answers to two
     * different questions.
     *
     * <p>Absent eslint means no diagnostics, not an error — the same
     * honest degradation every other entry here has (see
     * {@code LanguageServerCatalog}, which surfaces the install hint).
     */
    public static final class EslintServer
            implements MultiMimeLanguageServerProvider {
        static final Set<String> MIMES =
                Set.of("text/javascript", "text/typescript");

        @Override
        public Set<String> getMimeTypes() {
            return MIMES;
        }

        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            File dir = projectDir(lookup);
            // v1.234.0 (arc review): no project means no trust anchor and
            // no config gate — but eslint resolves its config by walking
            // UP from the linted FILE, and an eslint config is executable
            // JavaScript. A lone .js opened out of an untrusted checkout
            // would hand that repo's config to the global server: the
            // v1.216.0 payload law with both gates skipped. No project,
            // no server — a file that belongs to no workspace has no
            // workspace that opted in.
            if (dir == null) {
                return null;
            }
            // v1.216.0 (arc review): launchNpm's trust gate covers the
            // server BINARY, but this server's payload is the
            // workspace itself — it resolves the eslint LIBRARY from
            // the project's node_modules and evaluates the project's
            // eslint.config.js / .eslintrc.js, which are plain
            // executable JavaScript. A trusted global binary running
            // an untrusted repo's config is still the v1.102.0 RCE on
            // file-open. Same silent gate, same honest degradation:
            // untrusted workspaces get no lint diagnostics.
            // No eslint config, no server: every JS/TS project would
            // otherwise pay a node process for a linter it never
            // adopted (the global binary ships in the same package as
            // the JSON/HTML/CSS servers, so having it installed does
            // not mean wanting eslint everywhere). Asked first (3.5.13):
            // a project with no configuration has nothing waiting for
            // trust, and one WITH a configuration is now among the
            // waiters, so a grant starts its linter for the files
            // already open, like every other server's.
            if (!hasEslintConfig(dir)) {
                return null;
            }
            if (ServerTrust.refuses("vscode-eslint-language-server", dir)) {
                ServerTrust.tookRefusal(); // spoken; nothing here goes on to report it missing
                return null;
            }
            return launchNpm(lookup, "vscode-eslint-language-server", "--stdio");
        }
    }

    private static final EslintServer ESLINT_SERVER = new EslintServer();

    @MimeRegistrations({
        @MimeRegistration(mimeType = "text/javascript", service = LanguageServerProvider.class),
        @MimeRegistration(mimeType = "text/typescript", service = LanguageServerProvider.class)
    })
    public static LanguageServerProvider eslintServer() {
        return ESLINT_SERVER;
    }

    /**
     * stylelint via {@code stylelint-lsp} — the eslint story (v1.213.0),
     * told for stylesheets (v1.232.0, the Senior CSS3 pass).
     *
     * <p>The platform's own CSS grammar predates CSS Color 4 and flags
     * valid modern syntax ({@code color-mix()}, space-separated values)
     * as warnings — and tech-debt ledger 71 records, with decompiled
     * evidence, that those false positives cannot be silenced from
     * outside the platform module. stylelint is the linter that DOES
     * understand modern CSS (nesting, {@code @container},
     * {@code oklch()}), so a project that adopts it gets correct,
     * current diagnostics beside the legacy parser's noise — the same
     * two-linters-one-truth arrangement every modern editor ships.
     *
     * <p>Same laws as {@link EslintServer}: the server joins the css
     * family's other providers rather than replacing them (LSPBindings
     * collects ALL providers per mime); a stylelint config is executable
     * JavaScript and the library resolves from the project's
     * node_modules, so untrusted workspaces get no diagnostics (the
     * v1.216.0 payload law — gating only the binary is not a gate); and
     * no config means no server, because a stylesheet without stylelint
     * hasn't opted into stylelint's opinions.
     *
     * <p>text/x-sass (the indented dialect, v2.20.0) is DELIBERATELY
     * not in this set: stylelint parses indented files only when the
     * project configures a customSyntax for them, so binding the
     * server to the mime unconditionally would lint most .sass files
     * with a parser that cannot read them.
     */
    public static final class StylelintServer
            implements MultiMimeLanguageServerProvider {
        static final Set<String> MIMES = Set.of(
                "text/css", "text/scss", "text/less",
                "text/x-scss", "text/x-less");

        @Override
        public Set<String> getMimeTypes() {
            return MIMES;
        }

        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            File dir = projectDir(lookup);
            // no project, no server (v1.234.0 review): stylelint resolves
            // its config by walking up from the linted FILE, and the
            // config is executable JS — see EslintServer for the full
            // reasoning; this class replicated its shape and its hole.
            if (dir == null) {
                return null;
            }
            if (!hasStylelintConfig(dir)) {
                return null;
            }
            if (ServerTrust.refuses("stylelint-lsp", dir)) {
                ServerTrust.tookRefusal(); // spoken; a grant starts it (3.5.13)
                return null;
            }
            return launchNpm(lookup, "stylelint-lsp", "--stdio");
        }
    }

    private static final StylelintServer STYLELINT_SERVER = new StylelintServer();

    @MimeRegistrations({
        @MimeRegistration(mimeType = "text/css", service = LanguageServerProvider.class),
        @MimeRegistration(mimeType = "text/scss", service = LanguageServerProvider.class),
        @MimeRegistration(mimeType = "text/less", service = LanguageServerProvider.class),
        @MimeRegistration(mimeType = "text/x-scss", service = LanguageServerProvider.class),
        @MimeRegistration(mimeType = "text/x-less", service = LanguageServerProvider.class)
    })
    public static LanguageServerProvider stylelintServer() {
        return STYLELINT_SERVER;
    }

    /** Any of stylelint's config spellings. */
    static boolean hasStylelintConfig(File dir) {
        for (String name : new String[]{
            ".stylelintrc", ".stylelintrc.json", ".stylelintrc.yml",
            ".stylelintrc.yaml", ".stylelintrc.js", ".stylelintrc.cjs",
            ".stylelintrc.mjs", "stylelint.config.js",
            "stylelint.config.cjs", "stylelint.config.mjs"}) {
            if (new File(dir, name).isFile()) {
                return true;
            }
        }
        // package.json can carry a "stylelint" options key; the raw-scan
        // tradeoff is the same as hasEslintConfig's — a false positive
        // (e.g. a stylelint devDependency) starts a server that idles
        File pkg = new File(dir, "package.json");
        try {
            return pkg.isFile() && org.nmox.studio.core.util.BoundedReads.read(pkg.toPath())
                    .contains("\"stylelint\"");
        } catch (IOException ex) {
            return false;
        }
    }

    /** Any of eslint's config spellings, current (flat) or legacy. */
    static boolean hasEslintConfig(File dir) {
        for (String name : new String[]{
            "eslint.config.js", "eslint.config.mjs", "eslint.config.cjs",
            "eslint.config.ts", ".eslintrc.js", ".eslintrc.cjs",
            ".eslintrc.json", ".eslintrc.yml", ".eslintrc.yaml", ".eslintrc"}) {
            if (new File(dir, name).isFile()) {
                return true;
            }
        }
        // package.json can carry an "eslintConfig" object; a raw scan is
        // enough here — a false positive just starts a server that then
        // idles, while parsing JSON on every file-open would cost more.
        File pkg = new File(dir, "package.json");
        try {
            return pkg.isFile() && org.nmox.studio.core.util.BoundedReads.read(pkg.toPath())
                    .contains("\"eslintConfig\"");
        } catch (IOException ex) {
            return false;
        }
    }

    /**
     * The Angular Language Service — template intelligence, not just
     * TypeScript intelligence.
     *
     * <p>This is the one that makes an Angular IDE an Angular IDE:
     * completion for component members inside a binding, type checking
     * of the TEMPLATE against the component class, and go-to-definition
     * from <code>{{ user.name }}</code> to the property that backs it.
     * Without it the IDE sees an Angular template as anonymous HTML.
     *
     * <h2>Why this can't use {@link #launchNpm}</h2>
     * {@code ngserver} is unlike every other server here: it refuses to
     * start at all without being told where to find TypeScript and the
     * Angular compiler. Run bare it does not even print {@code --help} —
     * it throws {@code Failed to resolve 'typescript/lib/tsserverlibrary'
     * ... from []}. So the probe locations are mandatory, and they must
     * point at the PROJECT's own {@code node_modules}: an Angular
     * workspace pins its own Angular and TypeScript versions, and the
     * language service must match the compiler the project builds with.
     *
     * <h2>The TypeScript 7 trap (verified against the real binary)</h2>
     * {@code @angular/language-server} needs
     * {@code typescript/lib/tsserverlibrary.js}. TypeScript 7 — the
     * native rewrite, and what a bare {@code npm install typescript}
     * installs today — no longer ships that file, so the server cannot
     * start against it. TypeScript 5.9 works. Rather than let the client
     * crash-loop an unstartable process on every file open, we check for
     * the file and decline with an honest catalog message.
     *
     * <p>Registered on {@code text/typescript} only, and only actually
     * started inside an Angular workspace ({@code angular.json}) — every
     * other TypeScript project would otherwise pay for a server it has
     * no use for. It sits ALONGSIDE typescript-language-server and
     * eslint on that mime (the platform's {@code lookupAll} collection),
     * so this adds template intelligence rather than replacing anything.
     */
    public static final class AngularServer
            implements MultiMimeLanguageServerProvider {
        static final Set<String> MIMES =
                Set.of("text/typescript", "text/x-ng-template");

        @Override
        public Set<String> getMimeTypes() {
            return MIMES;
        }

        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            // Angular's src/index.html is a STATIC-kind manifest, so the
            // file's OWNER project is often src/ rather than the
            // workspace (the v1.223.0 class, found again here by probe:
            // dir=.../ngdemo/src declined on src/angular.json) — locate
            // the real root by walking up for angular.json itself
            File dir = angularRootAbove(projectDir(lookup));
            ngProbe("startServer angular root=" + dir);
            if (dir == null) {
                ngProbe("decline: no angular.json above the owner project");
                return null; // not an Angular workspace: nothing to do, quietly
            }
            // v1.216.0 (arc review): the probe locations make ngserver
            // require() the project's OWN typescript and @angular packages
            // — repo-committed JavaScript executed on file-open, the
            // v1.102.0 RCE class with the payload one level down from the
            // binary. Same silent gate as launchNpm; there is no safe
            // global fallback because the probe dirs ARE the point.
            if (ServerTrust.refuses("ngserver", dir)) {
                ServerTrust.tookRefusal(); // spoken; nothing here goes on to report it missing
                ngProbe("decline: workspace not trusted");
                return null;
            }
            File modules = angularProbeDir(dir);
            if (modules == null) {
                ngProbe("decline: no probe dir (no typescript install)");
                return null; // no install yet — npm install first, then reopen
            }
            if (!new File(modules, "typescript/lib/tsserverlibrary.js").isFile()) {
                // TypeScript 7+ (or no TypeScript): ngserver would throw on
                // startup and the client would keep retrying. Say so once
                // through the same channel every missing server uses.
                return without("ngserver");
            }
            // The catalog installs @angular/language-server INTO the
            // project (-D — it must match the workspace's Angular), so the
            // binary usually lives in the probe dir's own .bin, never on
            // PATH. Resolve it there first; the trust gate above already
            // covers running it. Bare "ngserver" stays as the fallback for
            // a deliberate global install. (v1.216.0: without this, the
            // catalog's own documented install produced a server the IDE
            // could never find.)
            File local = inBin(new File(modules, ".bin"), "ngserver");
            String bin = local != null ? local.getAbsolutePath() : "ngserver";
            ngProbe("launching bin=" + bin);
            return reported(launch(lookup, List.of(bin, "--stdio",
                    "--tsProbeLocations", modules.getAbsolutePath(),
                    "--ngProbeLocations", modules.getAbsolutePath())), "ngserver");
        }
    }

    private static final AngularServer ANGULAR_SERVER = new AngularServer();

    @MimeRegistrations({
        @MimeRegistration(mimeType = "text/typescript", service = LanguageServerProvider.class),
        // v1.217.0: templates too — ngserver's whole point is the HTML
        // half. The dedicated template mime keeps this off every plain
        // HTML file; the same trust gate covers the same payload.
        @MimeRegistration(mimeType = "text/x-ng-template", service = LanguageServerProvider.class)
    })
    public static LanguageServerProvider angularServer() {
        return ANGULAR_SERVER;
    }

    /**
     * The {@code node_modules} an Angular workspace's language service
     * should probe: the Angular project's own, which in a monorepo is
     * the Node subproject's rather than the repo root's.
     *
     * <p>Chosen by probing for the FILE the service must load, not for a
     * bare directory (v1.216.0): npm/yarn workspaces hoist — the nested
     * {@code node_modules} exists but holds only {@code .bin} links while
     * typescript lives at the root. A directory test picked the empty
     * nested dir and declined a perfectly good install.
     */
    static File angularProbeDir(File projectDir) {
        File nested = new File(
                org.nmox.studio.rack.devices.ProjectInspector.kindDir(projectDir,
                        org.nmox.studio.rack.devices.ProjectInspector.ProjectKind.NODE),
                "node_modules");
        File root = new File(projectDir, "node_modules");
        for (File candidate : new File[]{nested, root}) {
            if (new File(candidate, "typescript/lib/tsserverlibrary.js").isFile()) {
                return candidate;
            }
        }
        // Neither carries a usable TypeScript: return an existing dir so
        // the TS-7 check upstream reports the honest catalog message, or
        // null when there is no install at all.
        if (nested.isDirectory()) {
            return nested;
        }
        return root.isDirectory() ? root : null;
    }

    /** Python via pyright. */
    @MimeRegistration(mimeType = "text/x-python", service = LanguageServerProvider.class)
    public static final class PythonServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return provide(lookup, List.of("pyright-langserver", "--stdio"));
        }
    }

    /** Go via gopls. */
    @MimeRegistration(mimeType = "text/x-go", service = LanguageServerProvider.class)
    public static final class GoServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return provide(lookup, List.of("gopls"));
        }
    }

    /**
     * Rust via rust-analyzer — with the rustup-proxy honesty check.
     *
     * <p>rustup installs a PROXY named {@code rust-analyzer} on PATH
     * that exists and executes even when the component was never
     * added, then dies instantly with "Unknown binary ... in official
     * toolchain" on stderr (which launch() discards). The binary being
     * present proves nothing: without this probe a Rust developer
     * opens main.rs, gets zero intelligence, and — worse — never sees
     * the missing-server notification, because reportMissing only
     * fires when the launch fails outright. Only a {@code --version}
     * that EXITS ZERO proves the server is real; a broken proxy now
     * routes to the same one-click notification as a missing binary
     * (the catalog's {@code rustup component add rust-analyzer} is
     * already runnable — it just never had a chance to fire).
     */
    @MimeRegistration(mimeType = "text/x-rust", service = LanguageServerProvider.class)
    public static final class RustServer implements LanguageServerProvider {

        private static volatile Boolean analyzerAnswers;

        /** How a version is asked for; a seam so a test runs nothing. */
        static volatile java.util.function.Predicate<List<String>> versionProbe = RustServer::versionExitsZero;

        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            Boolean answers = analyzerAnswers;
            if (answers == null || !answers) {
                answers = ServerHello.asked("rust-analyzer", RustServer::analyzerAnswers);
            }
            if (answers == null || !answers) {
                return reported(null, "rust-analyzer");
            }
            return provide(lookup, List.of("rust-analyzer"));
        }

        /**
         * SUCCESS is cached for the session (the LSP client calls this
         * per file); FAILURE is re-probed every time — a broken proxy
         * or missing binary answers in milliseconds, and re-probing is
         * what lets the one-click install self-heal WITHOUT a restart:
         * caching the failure made the "reopen the file to start it"
         * message a lie (found live on this box's own broken proxy).
         */
        static boolean analyzerAnswers() {
            Boolean cached = analyzerAnswers;
            if (cached != null && cached) {
                return true;
            }
            boolean now = versionProbe.test(List.of("rust-analyzer", "--version"));
            if (now) {
                analyzerAnswers = true;
            }
            return now;
        }

        static boolean versionExitsZero(List<String> command) {
            try {
                List<String> resolved = ToolLocator.resolveCommand(command);
                return org.nmox.studio.core.process.ProcessSupport
                        .runBounded(resolved, null, java.time.Duration.ofSeconds(4))
                        .exitCode() == 0;
            } catch (Exception missingOrWedged) {
                return false;
            }
        }

        static void resetProbeForTest() {
            analyzerAnswers = null;
            versionProbe = RustServer::versionExitsZero;
        }
    }

    /** Elixir via elixir-ls (brew wrapper or language_server.sh on PATH). */
    @MimeRegistration(mimeType = "text/x-elixir", service = LanguageServerProvider.class)
    public static final class ElixirServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return reported(launchFirst(lookup,
                    List.of("elixir-ls"),
                    List.of("language_server.sh")), "elixir-ls");
        }
    }

    /** C and C++ via clangd (ships with Xcode CLT and every LLVM install). */
    public static final class ClangdServer
            implements MultiMimeLanguageServerProvider {
        static final Set<String> MIMES = Set.of("text/x-c", "text/x-cpp");

        @Override
        public Set<String> getMimeTypes() {
            return MIMES;
        }

        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return provide(lookup, List.of("clangd", "--background-index"));
        }
    }

    private static final ClangdServer CLANGD_SERVER = new ClangdServer();

    @MimeRegistrations({
        @MimeRegistration(mimeType = "text/x-c", service = LanguageServerProvider.class),
        @MimeRegistration(mimeType = "text/x-cpp", service = LanguageServerProvider.class)
    })
    public static LanguageServerProvider clangdServer() {
        return CLANGD_SERVER;
    }

    /** Java via Eclipse JDT Language Server. */
    @MimeRegistration(mimeType = "text/x-java", service = LanguageServerProvider.class)
    public static final class JavaServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return provide(lookup, List.of("jdtls"));
        }
    }

    /** C# via csharp-ls, falling back to OmniSharp. */
    @MimeRegistration(mimeType = "text/x-csharp", service = LanguageServerProvider.class)
    public static final class CSharpServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return reported(launchFirst(lookup,
                    List.of("csharp-ls"),
                    List.of("OmniSharp", "-lsp")), "csharp-ls");
        }
    }

    /** F# via fsautocomplete (dotnet tool install -g fsautocomplete). */
    @MimeRegistration(mimeType = "text/x-fsharp", service = LanguageServerProvider.class)
    public static final class FSharpServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return provide(lookup, List.of("fsautocomplete"));
        }
    }

    /** PHP via intelephense (project-local first), falling back to phpactor. */
    @MimeRegistration(mimeType = "text/x-php5", service = LanguageServerProvider.class)
    public static final class PhpServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            LanguageServerDescription server = launchNpm(lookup, "intelephense", "--stdio");
            if (server != null || ServerHello.isLater()) {
                return server;
            }
            server = launch(lookup, List.of("phpactor", "language-server"));
            // a refusal's answer is taken here: left on the thread it would be read
            // by whichever launch came next and hide a server that is really missing
            ServerTrust.tookRefusal();
            return server;
        }
    }

    /** Ruby via ruby-lsp, falling back to solargraph. */
    @MimeRegistration(mimeType = "text/x-ruby", service = LanguageServerProvider.class)
    public static final class RubyServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return reported(launchFirst(lookup,
                    List.of("ruby-lsp"),
                    List.of("solargraph", "stdio")), "ruby-lsp");
        }
    }

    /** Dart via the SDK's built-in language server. */
    @MimeRegistration(mimeType = "text/x-dart", service = LanguageServerProvider.class)
    public static final class DartServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return provide(lookup, List.of("dart", "language-server", "--protocol=lsp"));
        }
    }

    /** Scala via Metals (coursier install metals). */
    @MimeRegistration(mimeType = "text/x-scala", service = LanguageServerProvider.class)
    public static final class ScalaServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return provide(lookup, List.of("metals"));
        }
    }

    /** Kotlin via kotlin-language-server. */
    @MimeRegistration(mimeType = "text/x-kotlin", service = LanguageServerProvider.class)
    public static final class KotlinServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return provide(lookup, List.of("kotlin-language-server"));
        }
    }

    /** Swift via sourcekit-lsp (ships with the Swift toolchain and Xcode). */
    @MimeRegistration(mimeType = "text/x-swift", service = LanguageServerProvider.class)
    public static final class SwiftServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return provide(lookup, List.of("sourcekit-lsp"));
        }
    }

    /** Haskell via haskell-language-server (ghcup install hls). */
    @MimeRegistration(mimeType = "text/x-haskell", service = LanguageServerProvider.class)
    public static final class HaskellServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return provide(lookup, List.of("haskell-language-server-wrapper", "--lsp"));
        }
    }

    /** Zig via zls. */
    @MimeRegistration(mimeType = "text/x-zig", service = LanguageServerProvider.class)
    public static final class ZigServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return provide(lookup, List.of("zls"));
        }
    }

    /** Gleam via the compiler's built-in language server. */
    @MimeRegistration(mimeType = "text/x-gleam", service = LanguageServerProvider.class)
    public static final class GleamServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return provide(lookup, List.of("gleam", "lsp"));
        }
    }

    /** Nim via nimlangserver (the official language server). */
    @MimeRegistration(mimeType = "text/x-nim", service = LanguageServerProvider.class)
    public static final class NimServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return provide(lookup, List.of("nimlangserver"));
        }
    }

    /**
     * Cairo via scarb's own bundled server ({@code scarb cairo-language-server}).
     *
     * <p>Added v2.184.0. The LSP catalog has listed Cairo since v1.134.0 —
     * whose changelog says "scarb serves the LSP" — and the Language Servers
     * panel rendered a row with status for it, but no provider anywhere
     * launched the binary, so a user who installed scarb got no intelligence
     * and the panel's own health report could never fire for it. 41 of the
     * catalog's 43 entries had a provider; these were the two that did not.
     *
     * <p>Honest limit: the launch is written in the shape every other entry
     * uses and has NOT been verified against a real scarb install. A missing
     * or failing server degrades the way all of them do — {@link #provide}
     * reports the install hint once per session and the editor keeps its
     * grammar, outline and completion.
     */
    @MimeRegistration(mimeType = "text/x-cairo", service = LanguageServerProvider.class)
    public static final class CairoServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return provide(lookup, List.of("scarb", "cairo-language-server"));
        }
    }

    /**
     * Move via move-analyzer (the Sui toolchain's language server).
     *
     * <p>Added v2.184.0, with the same history and the same honest limit as
     * {@link CairoServer}: claimed by v1.137.0, catalogued, and never
     * launched.
     */
    @MimeRegistration(mimeType = "text/x-move", service = LanguageServerProvider.class)
    public static final class MoveServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return provide(lookup, List.of("move-analyzer"));
        }
    }

    /** D via serve-d. */
    @MimeRegistration(mimeType = "text/x-d", service = LanguageServerProvider.class)
    public static final class DServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return provide(lookup, List.of("serve-d"));
        }
    }

    /** Elm via elm-language-server (npm: @elm-tooling/elm-language-server). */
    @MimeRegistration(mimeType = "text/x-elm", service = LanguageServerProvider.class)
    public static final class ElmServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return launchNpm(lookup, "elm-language-server", "--stdio");
        }
    }

    /** ReScript via the editor-support server shipped in rescript-vscode. */
    @MimeRegistration(mimeType = "text/x-rescript", service = LanguageServerProvider.class)
    public static final class ReScriptServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return launchNpm(lookup, "rescript-language-server", "--stdio");
        }
    }

    /** PureScript via purescript-language-server. */
    @MimeRegistration(mimeType = "text/x-purescript", service = LanguageServerProvider.class)
    public static final class PureScriptServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return launchNpm(lookup, "purescript-language-server", "--stdio");
        }
    }

    /** Racket via racket-langserver (launched through racket -l). */
    @MimeRegistration(mimeType = "text/x-racket", service = LanguageServerProvider.class)
    public static final class RacketServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            // (collection-path …) raises when the collection is not installed, and loads nothing
            if (Hosted.absent("racket-langserver",
                    List.of("racket", "-e", "(collection-path \"racket-langserver\")"))) {
                return reported(null, "racket");
            }
            return provide(lookup, List.of("racket", "-l", "racket-langserver"));
        }
    }

    /** V via v-analyzer (the official V language server). */
    @MimeRegistration(mimeType = "text/x-vlang", service = LanguageServerProvider.class)
    public static final class VServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return provide(lookup, List.of("v-analyzer"));
        }
    }

    /** Fortran via fortls (the fortran-language-server). */
    @MimeRegistration(mimeType = "text/x-fortran", service = LanguageServerProvider.class)
    public static final class FortranServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return provide(lookup, List.of("fortls"));
        }
    }

    /** Ada via the AdaCore ada_language_server (ships with GNAT/Alire). */
    @MimeRegistration(mimeType = "text/x-ada", service = LanguageServerProvider.class)
    public static final class AdaServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return provide(lookup, List.of("ada_language_server"));
        }
    }

    /** Odin via ols. */
    @MimeRegistration(mimeType = "text/x-odin", service = LanguageServerProvider.class)
    public static final class OdinServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return provide(lookup, List.of("ols"));
        }
    }

    /** Janet via janet-lsp (jpm install janet-lsp). */
    @MimeRegistration(mimeType = "text/x-janet", service = LanguageServerProvider.class)
    public static final class JanetServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return provide(lookup, List.of("janet-lsp"));
        }
    }

    /** Erlang via erlang_ls. */
    @MimeRegistration(mimeType = "text/x-erlang", service = LanguageServerProvider.class)
    public static final class ErlangServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return provide(lookup, List.of("erlang_ls", "--transport", "stdio"));
        }
    }

    /** Clojure via clojure-lsp. */
    @MimeRegistration(mimeType = "text/x-clojure", service = LanguageServerProvider.class)
    public static final class ClojureServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return provide(lookup, List.of("clojure-lsp"));
        }
    }

    /** Common Lisp via cl-lsp, when someone has gone to the trouble. */
    @MimeRegistration(mimeType = "text/x-lisp", service = LanguageServerProvider.class)
    public static final class LispServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return provide(lookup, List.of("cl-lsp"));
        }
    }

    /** Lua via lua-language-server. */
    @MimeRegistration(mimeType = "text/x-lua", service = LanguageServerProvider.class)
    public static final class LuaServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return provide(lookup, List.of("lua-language-server"));
        }
    }

    /** OCaml via ocamllsp (opam install ocaml-lsp-server). */
    @MimeRegistration(mimeType = "text/x-ocaml", service = LanguageServerProvider.class)
    public static final class OCamlServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return provide(lookup, List.of("ocamllsp"));
        }
    }

    /** Crystal via crystalline. */
    @MimeRegistration(mimeType = "text/x-crystal", service = LanguageServerProvider.class)
    public static final class CrystalServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return provide(lookup, List.of("crystalline"));
        }
    }

    /** Julia via LanguageServer.jl, falling back fast if it isn't installed. */
    @MimeRegistration(mimeType = "text/x-julia", service = LanguageServerProvider.class)
    public static final class JuliaServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            // find_package looks the package up without loading it: loading takes seconds
            if (Hosted.absent("LanguageServer.jl", List.of("julia", "--startup-file=no", "--history-file=no",
                    "-e", "exit(Base.find_package(\"LanguageServer\") === nothing ? 1 : 0)"))) {
                return reported(null, "julia");
            }
            return provide(lookup, List.of("julia", "--startup-file=no", "--history-file=no",
                    "-e", "using LanguageServer; runserver()"));
        }
    }

    /** R via the languageserver package. */
    @MimeRegistration(mimeType = "text/x-r", service = LanguageServerProvider.class)
    public static final class RServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            // non-interactive R halts with status 1 when library() fails
            if (Hosted.absent("languageserver", List.of("R", "--no-echo", "-e", "library(languageserver)"))) {
                return reported(null, "R");
            }
            return provide(lookup, List.of("R", "--no-echo", "-e", "languageserver::run()"));
        }
    }

    /** Perl via PLS, falling back to Perl::LanguageServer. */
    @MimeRegistration(mimeType = "text/x-perl", service = LanguageServerProvider.class)
    public static final class PerlServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            // -M loads the module and -e 1 does nothing: exit 2 when it cannot be located
            if (Hosted.absent("Perl::LanguageServer", List.of("perl", "-MPerl::LanguageServer", "-e", "1"))) {
                return reported(ServerHello.isLater() ? null : launchFirst(lookup, List.of("pls")), "pls");
            }
            return reported(launchFirst(lookup,
                    List.of("pls"),
                    List.of("perl", "-MPerl::LanguageServer", "-e", "Perl::LanguageServer::run")), "pls");
        }
    }

    /** Groovy via groovy-language-server, when installed. */
    @MimeRegistration(mimeType = "text/x-groovy", service = LanguageServerProvider.class)
    public static final class GroovyServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return provide(lookup, List.of("groovy-language-server"));
        }
    }

    /** Shell scripts via bash-language-server. */
    @MimeRegistration(mimeType = "text/sh", service = LanguageServerProvider.class)
    public static final class ShellServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return launchNpm(lookup, "bash-language-server", "start");
        }
    }

    /** JSON via vscode-json-language-server (vscode-langservers-extracted). */
    @MimeRegistration(mimeType = "text/x-json", service = LanguageServerProvider.class)
    public static final class JsonServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return launchNpm(lookup, "vscode-json-language-server", "--stdio");
        }
    }

    /** HTML via vscode-html-language-server (vscode-langservers-extracted). */
    @MimeRegistration(mimeType = "text/html", service = LanguageServerProvider.class)
    public static final class HtmlServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return launchNpm(lookup, "vscode-html-language-server", "--stdio");
        }
    }

    /**
     * CSS/SCSS/Less via vscode-css-language-server
     * (vscode-langservers-extracted) — one shared server for the family
     * (ledger 83; the night review found this one still class-registered
     * after the v2.19.0 conversion, running up to three copies).
     *
     * <p>Registered on the x- spellings only, NOT text/scss+text/less:
     * the css-prep platform mimes carry the platform's own stylesheet
     * intelligence, and doubling it was never this entry's job —
     * observed and kept as-is; {@link StylelintServer} is the provider
     * that deliberately spans all five.
     */
    public static final class CssServer
            implements MultiMimeLanguageServerProvider {
        static final Set<String> MIMES =
                Set.of("text/css", "text/x-scss", "text/x-less");

        @Override
        public Set<String> getMimeTypes() {
            return MIMES;
        }

        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return launchNpm(lookup, "vscode-css-language-server", "--stdio");
        }
    }

    private static final CssServer CSS_SERVER = new CssServer();

    @MimeRegistrations({
        @MimeRegistration(mimeType = "text/css", service = LanguageServerProvider.class),
        @MimeRegistration(mimeType = "text/x-scss", service = LanguageServerProvider.class),
        @MimeRegistration(mimeType = "text/x-less", service = LanguageServerProvider.class)
    })
    public static LanguageServerProvider cssServer() {
        return CSS_SERVER;
    }

    // ---- the config layer -------------------------------------------------

    /** YAML via yaml-language-server: CI files, compose, k8s manifests. */
    @MimeRegistration(mimeType = "text/x-yaml", service = LanguageServerProvider.class)
    public static final class YamlServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return launchNpm(lookup, "yaml-language-server", "--stdio");
        }
    }

    /** TOML via taplo (cargo/brew install taplo-cli). */
    @MimeRegistration(mimeType = "text/x-toml", service = LanguageServerProvider.class)
    public static final class TomlServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return provide(lookup, List.of("taplo", "lsp", "stdio"));
        }
    }

    /** Dockerfile via dockerfile-language-server-nodejs. */
    @MimeRegistration(mimeType = "text/x-dockerfile", service = LanguageServerProvider.class)
    public static final class DockerfileServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return launchNpm(lookup, "docker-langserver", "--stdio");
        }
    }

    /** GraphQL via graphql-language-service-cli. */
    @MimeRegistration(mimeType = "text/x-graphql", service = LanguageServerProvider.class)
    public static final class GraphqlServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return launchNpm(lookup, "graphql-lsp", "server", "-m", "stream");
        }
    }

    /**
     * Vue single-file components via {@code @vue/language-server}, the
     * 2.x line — a VERSION CEILING with the same shape as the Angular
     * Language Service's TypeScript-5 rule, written here so it cannot
     * be re-derived wrong:
     *
     * <p><b>3.x cannot serve a generic LSP client.</b> Proven headlessly
     * against 3.3.10: whatever the initializationOptions, the server
     * answers every didOpen with a {@code tsserver/request} custom
     * request — it expects the CLIENT to host tsserver with
     * {@code @vue/typescript-plugin} and bridge those frames (the
     * VS Code arrangement). No generic client can, so it publishes
     * ZERO diagnostics, forever. 2.2.12 with
     * {@code vue.hybridMode:false} + {@code typescript.tsdk} answered
     * the same probe with the real type error AND the template typo.
     *
     * <p>The options ride {@link InitOptionsInjector} (the deno seam)
     * because the platform client cannot set initializationOptions;
     * the tsdk must be the PROJECT's own TypeScript so the language
     * service matches the compiler the project builds with (the
     * ngserver law). No install, or a local 3.x — decline with the
     * honest catalog message instead of spawning a silent server.
     */
    @MimeRegistration(mimeType = "text/x-vue", service = LanguageServerProvider.class)
    public static final class VueServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            File dir = projectDir(lookup);
            if (dir == null) {
                return null;
            }
            // the tsdk and the local server are repo-committed code
            // executed on file-open — the v1.102.0 RCE class; same
            // gate as launchNpm, spoken once per project (3.5.6)
            if (ServerTrust.refuses("vue-language-server", dir)) {
                ServerTrust.tookRefusal(); // spoken; nothing here goes on to report it missing
                return null;
            }
            File tsdk = vueTsdk(dir);
            if (tsdk == null) {
                // no project TypeScript the server can load: it would boot
                // and idle; say how to get the working pair instead. A
                // project that names no TypeScript is offered 5 by name; one
                // that names its own is never handed another (3.10.0)
                LanguageServerCatalog.Server catalogued = LanguageServerCatalog.forBinary("vue-language-server");
                LanguageServerHealth.reportMissing("vue-language-server",
                        LanguageServerCatalog.declaresTypeScript(dir) ? catalogued
                                : LanguageServerCatalog.withTypeScript5(catalogued));
                return null;
            }
            File local = inBin(new File(dir, "node_modules/.bin"), "vue-language-server");
            if (local != null && vueServerMajor(dir) >= 3) {
                // the project pinned the un-bridgeable line; an honest
                // report beats a server that spawns and stays silent
                return without("vue-language-server");
            }
            String bin = local != null ? local.getAbsolutePath()
                    : "vue-language-server";
            org.json.JSONObject options = new org.json.JSONObject()
                    .put("typescript", new org.json.JSONObject()
                            .put("tsdk", tsdk.getAbsolutePath()))
                    .put("vue", new org.json.JSONObject()
                            .put("hybridMode", false));
            return reported(launch(lookup, List.of(bin, "--stdio"), options),
                    "vue-language-server");
        }
    }

    /**
     * The project's own {@code typescript/lib} — what Vue's language
     * server calls the tsdk. Probes for {@code typescript.js}, the file
     * the 2.x server actually loads (NOT tsserverlibrary.js — that is
     * ngserver's requirement, and TypeScript 7 dropped it while keeping
     * typescript.js). Monorepos: the Node subproject's install wins
     * over the repo root's, mirroring {@link #angularProbeDir}.
     */
    static File vueTsdk(File projectDir) {
        File nested = new File(
                org.nmox.studio.rack.devices.ProjectInspector.kindDir(projectDir,
                        org.nmox.studio.rack.devices.ProjectInspector.ProjectKind.NODE),
                "node_modules/typescript/lib");
        File root = new File(projectDir, "node_modules/typescript/lib");
        for (File candidate : new File[]{nested, root}) {
            if (new File(candidate, "typescript.js").isFile()) {
                return candidate;
            }
        }
        return null;
    }

    /**
     * Major version of the project-local {@code @vue/language-server},
     * or -1 when unreadable. Reads the package's own package.json — the
     * only cheap truth about which line the project pinned.
     */
    static int vueServerMajor(File projectDir) {
        File pkg = new File(projectDir,
                "node_modules/@vue/language-server/package.json");
        try {
            String version = new org.json.JSONObject(
                    org.nmox.studio.core.util.BoundedReads.read(pkg.toPath()))
                    .optString("version", "");
            int dot = version.indexOf('.');
            return dot > 0 ? Integer.parseInt(version.substring(0, dot)) : -1;
        } catch (IOException | RuntimeException unreadable) {
            return -1;
        }
    }

    /** Svelte components via svelte-language-server. */
    @MimeRegistration(mimeType = "text/x-svelte", service = LanguageServerProvider.class)
    public static final class SvelteServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return launchNpm(lookup, "svelteserver", "--stdio");
        }
    }

    /** Astro components via @astrojs/language-server. */
    @MimeRegistration(mimeType = "text/x-astro", service = LanguageServerProvider.class)
    public static final class AstroServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return launchNpm(lookup, "astro-ls", "--stdio");
        }
    }

    /** Prisma schemas via @prisma/language-server. */
    @MimeRegistration(mimeType = "text/x-prisma", service = LanguageServerProvider.class)
    public static final class PrismaServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return launchNpm(lookup, "prisma-language-server", "--stdio");
        }
    }

    /** Solidity via @nomicfoundation/solidity-language-server. */
    @MimeRegistration(mimeType = "text/x-solidity", service = LanguageServerProvider.class)
    public static final class SolidityServer implements LanguageServerProvider {
        @Override
        public LanguageServerDescription startServer(Lookup lookup) {
            return launchNpm(lookup, "nomicfoundation-solidity-language-server", "--stdio");
        }
    }

}
