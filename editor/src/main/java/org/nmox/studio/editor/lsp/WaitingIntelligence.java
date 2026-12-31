package org.nmox.studio.editor.lsp;

import java.io.File;
import java.io.IOException;
import java.nio.file.FileVisitOption;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import org.nmox.studio.core.util.HeavyDirs;
import org.nmox.studio.rack.service.TrustWaiters;
import org.openide.util.lookup.ServiceProvider;

/**
 * The code intelligence that waits for Workspace Trust in a folder, by the
 * names the Language Servers window gives it, for the folder's one trust
 * notice ({@link TrustWaiters}).
 *
 * <p>The notice is shown when a folder is opened, before any file is, so
 * this cannot wait for a server to be refused: it reads the folder. It
 * looks at which kinds of file are there, a bounded look, and for each kind
 * it asks the question the launch site will ask when such a file is opened
 * ({@link ServerTrust#runsHere}, and for TypeScript the same four facts
 * {@code LanguageServers.launchNpm} gathers). It starts nothing and runs
 * nothing: every answer is a directory listing, a file's existence, or a
 * capped read of a manifest.
 *
 * <p>It names a language only where the answer is certain. The table of
 * always-waiting kinds holds servers that run the project's code whatever
 * the project holds and whose provider asks about trust before anything
 * else; a language with a server that only reads (Python, YAML) never
 * waits and is never named, except the two that wait on Windows
 * ({@link #ON_WINDOWS}), and a language missing from the table is not
 * named either. The notice says so in general words when nothing is named,
 * so an unnamed language is a shorter notice and not a false one.
 * {@code WaitingIntelligenceTest} holds each row against the trust ledger.
 */
@ServiceProvider(service = TrustWaiters.class)
public final class WaitingIntelligence implements TrustWaiters {

    /** How deep the look goes: a monorepo's {@code packages/app/src} is four folders down. */
    static final int MAX_DEPTH = 4;

    /** How many files and folders the look visits before it stops with what it has. */
    static final int MAX_ENTRIES = 4000;

    /** A file kind's extension, and the server its provider asks about first: all of them run project code. */
    static final Map<String, String> ALWAYS = Map.ofEntries(
            Map.entry("rs", "rust-analyzer"),
            Map.entry("java", "jdtls"),
            Map.entry("kt", "kotlin-language-server"),
            Map.entry("swift", "sourcekit-lsp"),
            Map.entry("cs", "csharp-ls"),
            Map.entry("fs", "fsautocomplete"),
            Map.entry("rb", "ruby-lsp"),
            Map.entry("ex", "elixir-ls"),
            Map.entry("exs", "elixir-ls"),
            Map.entry("scala", "metals"),
            Map.entry("dart", "dart"),
            Map.entry("hs", "haskell-language-server-wrapper"),
            Map.entry("zig", "zls"),
            Map.entry("vue", "vue-language-server"),
            Map.entry("svelte", "svelteserver"),
            Map.entry("sol", "nomicfoundation-solidity-language-server"),
            Map.entry("c", "clangd"), Map.entry("h", "clangd"), Map.entry("cpp", "clangd"), Map.entry("cc", "clangd"),
            Map.entry("cxx", "clangd"), Map.entry("hpp", "clangd"),
            Map.entry("adb", "ada_language_server"), Map.entry("ads", "ada_language_server"),
            Map.entry("f90", "fortls"), Map.entry("f95", "fortls"), Map.entry("f03", "fortls"), Map.entry("f08", "fortls"),
            Map.entry("move", "move-analyzer"), Map.entry("odin", "ols"), Map.entry("v", "v-analyzer"));

    /** Readers that a file can make sign in to another computer, which is a thing of Windows: they wait there and nowhere else. */
    static final Map<String, String> ON_WINDOWS = Map.of("go", "gopls", "toml", "taplo");

    /**
     * Servers whose provider looks for the binary before it asks about
     * trust: without the binary the file's server is reported missing, not
     * waiting, so the language is named only when the binary is on the PATH.
     */
    static final Set<String> FOUND_FIRST = Set.of("rust-analyzer");

    static final Set<String> TYPESCRIPT = Set.of("ts", "tsx", "mts", "cts");
    static final Set<String> JAVASCRIPT = Set.of("js", "jsx", "mjs", "cjs");
    static final Set<String> STYLES = Set.of("css", "scss", "less");

    /** Whether there is a TypeScript 7 that is no project's (the user's own, or the app's), which serves a project that is not trusted. Swapped by tests. */
    static Predicate<File> ownCompiler = dir -> TsNative.reader(LanguageServers.tscOnPath.get(), dir) != null;

    /** Whether a binary is on the PATH: a stat, never a run. Swapped by tests. */
    static Predicate<String> onPath = LanguageServerCatalog::isInstalled;

    @Override
    public List<String> waitingIn(File folder) {
        return names(folder);
    }

    /** The languages whose code intelligence waits for trust in {@code folder}; empty for a trusted one. */
    static List<String> names(File folder) {
        List<String> names = new ArrayList<>();
        for (String binary : binaries(folder)) {
            LanguageServerCatalog.Server server = LanguageServerCatalog.forBinary(binary);
            String name = server == null ? binary : server.language();
            if (!names.contains(name)) {
                names.add(name);
            }
        }
        return names;
    }

    /** The servers that would be refused for the files in {@code folder}, in a fixed order: the web stack first. */
    static List<String> binaries(File folder) {
        if (folder == null || !folder.isDirectory() || ServerTrust.trusted.test(folder)) {
            return List.of();
        }
        Set<String> kinds = kinds(folder);
        Set<String> waiting = new LinkedHashSet<>();
        boolean typescript = !Collections.disjoint(kinds, TYPESCRIPT);
        boolean javascript = !Collections.disjoint(kinds, JAVASCRIPT);
        if (typescript || javascript) {
            // who serves these two kinds is decided per workspace: LanguageServers'
            // TypeScriptServer, DenoServer, AngularServer and AngularJavaScriptTsServer
            boolean angular = LanguageServers.angularRootAbove(folder) != null;
            boolean deno = LanguageServers.denoRootAbove(folder) != null;
            if (!deno && (!angular || javascript) && typeScriptWaits(folder)) {
                waiting.add("typescript-language-server");
            }
            if (deno) {
                waiting.add("deno");
            }
            if (angular && typescript) {
                waiting.add("ngserver");
            }
            if (LanguageServers.hasEslintConfig(folder)) {
                waiting.add("vscode-eslint-language-server");
            }
        }
        if (!Collections.disjoint(kinds, STYLES) && LanguageServers.hasStylelintConfig(folder)) {
            waiting.add("stylelint-lsp");
        }
        for (String kind : new java.util.TreeSet<>(kinds)) {
            String binary = ALWAYS.get(kind);
            if (binary != null && (!FOUND_FIRST.contains(binary) || onPath.test(binary))) {
                waiting.add(binary);
            }
            String reader = ON_WINDOWS.get(kind);
            if (reader != null && ServerTrust.opensOtherMachines(reader)) {
                waiting.add(reader);
            }
        }
        return new ArrayList<>(waiting);
    }

    /**
     * Whether a TypeScript or JavaScript file's server would wait here:
     * {@code LanguageServers.launchNpm}'s decision without its launch. A
     * workspace with a TypeScript of its own that has a tsserver waits,
     * because the server loads it, unless that server is not installed and
     * a TypeScript 7 serves in its place. One whose TypeScript is 7 waits only
     * when the user has no compiler of their own to serve it with
     * ({@link TsNative#choose}). A workspace with no TypeScript does not
     * wait: the user's own serves it.
     */
    static boolean typeScriptWaits(File dir) {
        TsServerPrecheck.Verdict found = TsServerPrecheck.check(dir, null);
        if (found.workspace() && found.kind() == TsServerPrecheck.Kind.NO_TSSERVER) {
            return TsNative.choose(TsNative.exe(found.typescriptDir()) != null, true, false, ownCompiler.test(dir))
                    == TsNative.Choice.WAIT_FOR_TRUST;
        }
        // with no server for the project's own TypeScript there is nothing trust would
        // start, and a TypeScript 7 of the user's or the app's serves already
        return ServerTrust.runsHere(LanguageServers.TYPESCRIPT_BINARY, dir)
                && (onPath.test(LanguageServers.TYPESCRIPT_BINARY) || !ownCompiler.test(dir));
    }

    /**
     * The extensions, among the ones this class asks about, of the files in
     * {@code folder}: a look {@link #MAX_DEPTH} folders deep that visits at
     * most {@link #MAX_ENTRIES} entries, follows no link, and skips what
     * every walk skips ({@link HeavyDirs}) and every folder whose name
     * begins with a dot. A folder it cannot read contributes nothing.
     */
    static Set<String> kinds(File folder) {
        return look(folder, MAX_ENTRIES).kinds();
    }

    /** What one look found, and how many files and folders it visited to find it. */
    record Look(Set<String> kinds, int visited) {
    }

    /**
     * {@link #kinds(File)} with the count of entries it may visit said by
     * the caller, and what it cost: a test's way to see both bounds. The
     * count is of files AND folders, because a tree of empty folders costs
     * a listing each and holds no file to stop at.
     */
    static Look look(File folder, int maxEntries) {
        Set<String> asked = new HashSet<>(ALWAYS.keySet());
        asked.addAll(ON_WINDOWS.keySet());
        asked.addAll(TYPESCRIPT);
        asked.addAll(JAVASCRIPT);
        asked.addAll(STYLES);
        Set<String> found = new HashSet<>();
        int[] visited = {0};
        Path root = folder.toPath();
        try {
            Files.walkFileTree(root, EnumSet.noneOf(FileVisitOption.class), MAX_DEPTH, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                    if (++visited[0] > maxEntries) {
                        return FileVisitResult.TERMINATE;
                    }
                    String name = dir.getFileName() == null ? "" : dir.getFileName().toString();
                    return !dir.equals(root) && (name.startsWith(".") || HeavyDirs.isHeavy(name))
                            ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                    if (++visited[0] > maxEntries) {
                        return FileVisitResult.TERMINATE;
                    }
                    String name = file.getFileName().toString();
                    int dot = name.lastIndexOf('.');
                    if (dot > 0 && attrs.isRegularFile()) {
                        String extension = name.substring(dot + 1).toLowerCase(Locale.ROOT);
                        if (asked.contains(extension)) {
                            found.add(extension);
                        }
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path file, IOException unreadable) {
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException | RuntimeException unreadable) {
            // what was found before the walk stopped is still true
        }
        return new Look(found, visited[0]);
    }
}
