package org.nmox.studio.rack.devices;

import java.io.File;
import java.util.List;
import org.nmox.studio.rack.devices.ProjectInspector.ProjectKind;

/**
 * What starts a project whose tools have no word for "run" (ledger 160):
 * Python's first file and PHP's public folder. One table for the two that
 * ask, IGNITION on the rack and the toolbar's Run, so they start the same
 * thing. They differ only where nothing is there: IGNITION starts the
 * customary name and the tool's own error says it is missing, the toolbar
 * says what it looked for.
 */
public final class RunEntry {

    /** A Python project's first file, the one that wins first. */
    private static final List<String> PYTHON = List.of("main.py", "app.py", "src/main.py");

    private RunEntry() {
    }

    /** Whether {@code dir} holds something for this kind's command to start; true for a kind that is not in the table. */
    public static boolean isThere(File dir, ProjectKind kind) {
        return switch (kind) {
            case PYTHON -> PYTHON.stream().anyMatch(name -> new File(dir, name).isFile());
            case PHP -> new File(dir, "public").isDirectory() || new File(dir, "index.php").isFile();
            default -> true;
        };
    }

    /**
     * The first of the three files that is there, else the first by custom.
     * {@code -u}, because python keeps what it prints to a pipe until its
     * buffer is full: a server's address would come when it ends (v1.37.0).
     */
    public static List<String> python(File dir) {
        return List.of("python3", "-u", PYTHON.stream().filter(name -> new File(dir, name).isFile())
                .findFirst().orElse(PYTHON.get(0)));
    }

    /**
     * PHP's own server. The composer-era layout serves the public/ docroot;
     * a bare tree serves from the project root.
     *
     * @param port a free one, which the caller looked for
     */
    public static List<String> php(File dir, int port) {
        String address = "127.0.0.1:" + port;
        return new File(dir, "public").isDirectory()
                ? List.of("php", "-S", address, "-t", "public")
                : List.of("php", "-S", address);
    }
}
