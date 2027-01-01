package org.nmox.studio.editor.lsp;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.nmox.studio.core.process.ProcessSupport;
import org.openide.modules.InstalledFileLocator;
import org.openide.util.BaseUtilities;

/**
 * A language server in a folder nobody has trusted is given no way to the
 * network.
 *
 * <p>The servers that start there run nothing of the project's
 * ({@link ServerTrust}). They read its files, and a file can name an address:
 * the schema of a JSON, YAML or TOML file, a module in a {@code go.mod}. The
 * server asked for it as soon as the file was opened, so a cloned repository
 * told an address of its author's choosing that it was open, and from where,
 * and could have any address asked that this machine reaches. Measured with
 * {@code scripts/probes/servers-that-ask}, on Linux and Windows.
 *
 * <p>Each of those servers has a setting of its own or none, and one of them
 * lets the project's file set it back. What all of them obey is the proxy
 * their environment names, so they are given one where nothing listens. Go
 * goes past a proxy for the machine's own addresses, and is told itself to
 * fetch nothing. Both are held by the same probe, which starts each server
 * once as the person's shell would and once like this.
 *
 * <p>On Windows a path can name another machine too, and reading a file
 * there makes Windows sign in to it as the person. No setting of a server's
 * is about that. Eight of the ten are run by Node, which loads a file before
 * it starts them ({@code no-shares.cjs}): it refuses such paths to the
 * functions that read files, and a link that leads to one. TypeScript 7's
 * is a program of its own: it opens no such path itself, and a folder with
 * such a link waits for trust ({@link LinksElsewhere}). What is left is in
 * the ledger (176).
 *
 * <p>A file in no project has no folder to trust, and its server is kept in
 * for good. In a project the server makes way when the folder is trusted
 * ({@link StandIns}), and another starts with the way out.
 */
final class NoWayOut {

    /** Port 9 is "discard", which no system has served for decades; an answer from it would be no proxy's. */
    static final String NOWHERE = "http://127.0.0.1:9";

    /** The file Node loads first. Swapped by tests, which have no installation. */
    static Supplier<File> guard = () -> InstalledFileLocator.getDefault()
            .locate("lsp/no-shares.cjs", "org.nmox.NMOX.Studio.editor", false);

    private final File dir;
    private final boolean keptIn;

    private NoWayOut(File dir, boolean keptIn) {
        this.dir = dir;
        this.keptIn = keptIn;
    }

    /** What holds for a server that is about to start for {@code dir}, asked once; null for a file in no project. */
    static NoWayOut in(String command, File dir) {
        return new NoWayOut(dir, dir == null || !ServerTrust.mayAsk(command, dir));
    }

    /** Ends a server that was started with a way out for a folder that has lost its trust meanwhile. */
    boolean endsWhatIsTooFree(String command, Process process) {
        boolean tooFree = !keptIn && !ServerTrust.mayAsk(command, dir);
        if (tooFree) {
            ProcessSupport.killTree(process);
        }
        return tooFree;
    }

    /**
     * Changes the environment of a server that is about to start; nothing in a folder with trust.
     *
     * @throws IOException when the way out cannot be closed; the server is then not started
     */
    void close(Map<String, String> environment) throws IOException {
        if (keptIn) {
            close(environment, BaseUtilities.isWindows());
            if (dir != null) {
                // a project on a share keeps its own machine; cmd.exe, which starts
                // npm's programs, takes no such folder as the current one
                ProcessSupport.setVariable(environment, "NMOX_PROJECT_FOLDER", dir.getPath());
            }
        }
    }

    /** The server that was started this way makes room for one that may ask, once the folder is trusted. */
    void untilTrusted(String command, Process process) {
        if (keptIn && dir != null) {
            ServerTrust.startsAgainWhenTrusted(command, dir, process);
        }
    }

    /** Part of what a greeting is remembered by: one that was kept in is not the answer for one that is not. */
    @Override
    public String toString() {
        return keptIn ? " kept in" : "";
    }

    static void close(Map<String, String> environment, boolean windows) throws IOException {
        // programs differ in which spelling they read, and on Windows the two are one
        for (String name : List.of("HTTP_PROXY", "HTTPS_PROXY", "ALL_PROXY")) {
            ProcessSupport.setVariable(environment, name, NOWHERE);
            ProcessSupport.setVariable(environment, name.toLowerCase(java.util.Locale.ROOT), NOWHERE);
        }
        // what the person excepts from their own proxy is no exception from this one
        ProcessSupport.setVariable(environment, "NO_PROXY", "");
        ProcessSupport.setVariable(environment, "no_proxy", "");
        // a module or a toolchain that is not on this machine yet; GOPRIVATE's modules go past GOPROXY
        ProcessSupport.setVariable(environment, "GOPROXY", "off");
        ProcessSupport.setVariable(environment, "GONOPROXY", "none");
        ProcessSupport.setVariable(environment, "GOTOOLCHAIN", "local");
        if (windows) {
            File file = guard.get();
            if (file == null) {
                throw new IOException("no-shares.cjs is missing from this installation");
            }
            String own = environment.entrySet().stream().filter(e -> e.getKey().equalsIgnoreCase("NODE_OPTIONS"))
                    .map(Map.Entry::getValue).findFirst().orElse("");
            // in quotes a backslash would be an escape
            ProcessSupport.setVariable(environment, "NODE_OPTIONS",
                    (own + " --require \"" + file.getPath().replace('\\', '/') + "\"").strip());
            // the shell server's helper is no program of Node's, and follows a source line by itself
            ProcessSupport.setVariable(environment, "SHELLCHECK_PATH", "");
        }
    }
}
