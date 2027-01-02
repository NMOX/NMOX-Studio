package org.nmox.studio.core.process;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.openide.util.BaseUtilities;

/**
 * How to get a tool that is missing, on the system this runs on (3.24.29).
 *
 * <p>Until then Environment Doctor and some ten other places said {@code brew
 * install …} on Windows and Linux too. The table is a file beside this class,
 * {@code install-hints.txt}, and the only place that says it, apart from the
 * learning spaces, whose line is a command the product runs.
 */
public final class InstallHints {

    /** The systems of the table, in the order of its columns. */
    public static final List<String> SYSTEMS = List.of("mac", "linux", "windows");

    private static final Map<String, List<String>> TABLE = read();

    private InstallHints() {
    }

    /** The command or the page for {@code tool} on this system, or "" when the table does not know it. */
    public static String of(String tool) {
        return of(tool, system());
    }

    /** The same for another of {@link #SYSTEMS}. */
    public static String of(String tool, String system) {
        List<String> row = TABLE.get(broughtBy(tool));
        return row == null ? "" : row.get(SYSTEMS.indexOf(system));
    }

    /**
     * The tool a person installs to get {@code tool}: Node for npm. The name
     * itself where nothing else brings it.
     */
    public static String broughtBy(String tool) {
        List<String> row = TABLE.get(tool);
        return row != null && row.get(0).startsWith("= ") ? row.get(0).substring(2) : tool;
    }

    /** Whether that hint is a page to read, and no command to run. */
    public static boolean isPage(String hint) {
        return hint.startsWith("see ");
    }

    /** The command alone: a hint may end in a remark, which only a shell of Unix leaves out. */
    public static String withoutRemark(String hint) {
        return hint.replaceFirst("\\s+# .*$", "");
    }

    /** Every tool the table names. */
    public static Set<String> tools() {
        return TABLE.keySet();
    }

    /** What this system is called in the table, as in the learning catalog. */
    public static String system() {
        return BaseUtilities.isWindows() ? "windows" : BaseUtilities.isMac() ? "mac" : "linux";
    }

    private static Map<String, List<String>> read() {
        Map<String, List<String>> rows = new LinkedHashMap<>();
        try (InputStream in = InstallHints.class.getResourceAsStream("install-hints.txt")) {
            for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().toList()) {
                if (!line.isBlank() && !line.startsWith("#")) {
                    List<String> cells = List.of(line.split("\t"));
                    rows.put(cells.get(0), cells.subList(1, cells.size()));
                }
            }
        } catch (IOException | RuntimeException unreadable) {
            throw new IllegalStateException("install-hints.txt", unreadable);
        }
        return java.util.Collections.unmodifiableMap(rows);
    }
}
