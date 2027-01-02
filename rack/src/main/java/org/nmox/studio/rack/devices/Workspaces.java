package org.nmox.studio.rack.devices;

import org.nmox.studio.core.util.Trees;
import java.io.File;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The packages of a JS workspace monorepo: the union of package.json's
 * {@code "workspaces"} globs (array form or {@code {"packages":[...]}})
 * and pnpm-workspace.yaml's {@code packages:} list, resolved to the
 * directories that actually carry a package.json. Pure and bounded — a
 * deliberate glob SUBSET ({@link WorkspaceGlob}; {@code **} walks at most
 * {@value #MAX_DEPTH} levels, and what an exclusion ({@code !...}) names is
 * no package, wherever in the list it stands) because the rack steers lanes,
 * it does not re-implement npm. node_modules is never entered; the result is
 * capped at {@value #MAX_PACKAGES} packages.
 */
public final class Workspaces {

    static final int MAX_PACKAGES = 64;
    static final int MAX_DEPTH = 3;

    private Workspaces() {
    }

    /**
     * Package display name → directory, insertion-ordered by manifest
     * declaration. Empty when the project declares no workspaces. The
     * name is the package.json {@code "name"} when present, the
     * directory name otherwise.
     */
    public static LinkedHashMap<String, File> packages(File root) {
        return packages(root, MAX_PACKAGES);
    }

    /**
     * {@link #packages(File)} with a caller's own ceiling: the editor's
     * route jump reads a whole monorepo's manifests once per click (3.3),
     * where WAYPOINT's knob wants a list a person can dial. A map exactly
     * {@code max} long may have stopped short.
     */
    public static LinkedHashMap<String, File> packages(File root, int max) {
        LinkedHashMap<String, File> found = new LinkedHashMap<>();
        if (root == null || !root.isDirectory()) {
            return found;
        }
        List<WorkspaceGlob> not = excluded(root);
        for (WorkspaceGlob glob : declared(root)) {
            for (File dir : glob.folders(root)) {
                if (!inside(root, dir) || not.stream().anyMatch(no -> no.names(pathFrom(root, dir)))) {
                    continue;   // reached through a link that leaves the repository, or left out by name
                }
                if (found.size() >= max) {
                    return found;
                }
                String name = packageName(dir);
                if (name != null && !found.containsValue(dir)) {
                    // two packages may collide on name; the dir disambiguates
                    String key = found.containsKey(name)
                            ? name + " (" + dir.getName() + ")" : name;
                    found.put(key, dir);
                }
            }
        }
        return found;
    }

    /** Whether this folder says that it holds packages. Reads one or two small files. */
    public static boolean isOne(File root) {
        return root != null && !declared(root).isEmpty();
    }

    /**
     * The repository that names {@code dir} as one of its packages, or null.
     * Its packages are installed there, once for all of them, and its lock
     * file says with what: a package has neither beside it.
     */
    public static File around(File dir) {
        File own = dir.toPath().toAbsolutePath().normalize().toFile();
        File folder = own.getParentFile();
        for (int up = 0; folder != null && up <= MAX_DEPTH; up++, folder = folder.getParentFile()) {
            List<WorkspaceGlob> globs = declared(folder);
            if (!globs.isEmpty()) {
                File root = folder;
                return new File(own, "package.json").isFile() && inside(root, own)
                        && globs.stream().anyMatch(glob -> names(root, glob, own))
                        && excluded(root).stream().noneMatch(no -> no.names(pathFrom(root, own))) ? root : null;
            }
        }
        return null;
    }

    /** What {@link WorkspaceGlob#folders} would find, asked about one folder and without looking at the others. */
    private static boolean names(File root, WorkspaceGlob glob, File dir) {
        List<String> path = pathFrom(root, dir);
        if (!glob.names(path)) {
            return false;
        }
        int deep = glob.anyDepthFrom();
        File at = dir;
        for (int i = path.size(); deep >= 0 && i >= Math.max(1, deep); i--, at = at.getParentFile()) {
            if (Trees.isLink(at.toPath()) || org.nmox.studio.core.util.HeavyDirs.isHeavy(at.getName())) {
                return false;
            }
        }
        return true;
    }

    /** The names on the way from the repository's folder to one in it. */
    static List<String> pathFrom(File root, File dir) {
        List<String> names = new java.util.ArrayList<>();
        root.toPath().toAbsolutePath().normalize().relativize(dir.toPath().toAbsolutePath().normalize())
                .forEach(name -> names.add(name.toString()));
        names.removeIf(String::isEmpty); // its own folder is no step
        return names;
    }

    /** A glob that cannot climb out of the root: relative, and no {@code ..} segment. */
    static boolean staysInside(String glob) {
        if (glob.startsWith("/") || glob.startsWith("\\") || (glob.length() > 1 && glob.charAt(1) == ':')) {
            return false;
        }
        for (String part : glob.split("[/\\\\]")) {
            if (part.equals("..")) {
                return false;
            }
        }
        return true;
    }

    /** Whether {@code dir} resolves inside the root: a link out of the repository is not a package of it. */
    private static boolean inside(File root, File dir) {
        try {
            String relative = root.getAbsoluteFile().toPath()
                    .relativize(dir.getAbsoluteFile().toPath()).toString();
            // the one home judges the RESOLVED path (ledger 111)
            return org.nmox.studio.core.util.Containment.resolve(root, relative) != null;
        } catch (IllegalArgumentException ex) {
            return false;   // another drive: not inside
        }
    }

    /** The patterns that name packages, in file order; one that leads out of the repository is dropped (3.3 review). */
    private static List<WorkspaceGlob> declared(File root) {
        return declaredGlobs(root).stream().filter(g -> !g.startsWith("!")).flatMap(g -> WorkspaceGlob.of(g).stream()).toList();
    }

    /** The patterns that say what is no package of it. */
    private static List<WorkspaceGlob> excluded(File root) {
        return declaredGlobs(root).stream().filter(g -> g.startsWith("!")).flatMap(g -> WorkspaceGlob.of(g.substring(1)).stream()).toList();
    }

    /** The raw globs both manifest dialects declare, in file order. */
    private static List<String> declaredGlobs(File root) {
        java.util.List<String> globs = new java.util.ArrayList<>();
        File pkg = new File(root, "package.json");
        if (pkg.isFile()) {
            try {
                JSONObject o = new JSONObject(
                        org.nmox.studio.core.util.BoundedReads.read(pkg.toPath()));
                Object ws = o.opt("workspaces");
                JSONArray arr = ws instanceof JSONArray a ? a
                        : ws instanceof JSONObject wo ? wo.optJSONArray("packages") : null;
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) {
                        globs.add(arr.optString(i, ""));
                    }
                }
            } catch (IOException | org.json.JSONException ex) {
                // unreadable manifest = no npm workspaces; pnpm may still declare
            }
        }
        File pnpm = new File(root, "pnpm-workspace.yaml");
        if (pnpm.isFile()) {
            try {
                boolean inPackages = false;
                // this one always had a ceiling of its own; it goes through the
                // shared reader so the file has one way of reading a clone's text
                for (String raw : org.nmox.studio.core.util.BoundedReads
                        .readLines(pnpm.toPath(), 64 * 1024)) {
                    String line = raw.strip();
                    if (line.startsWith("packages:")) {
                        inPackages = true;
                        continue;
                    }
                    if (inPackages) {
                        if (line.startsWith("- ")) {
                            String g = line.substring(2).strip();
                            if ((g.startsWith("\"") && g.endsWith("\"") && g.length() > 1)
                                    || (g.startsWith("'") && g.endsWith("'") && g.length() > 1)) {
                                g = g.substring(1, g.length() - 1);
                            }
                            globs.add(g);
                        } else if (!line.isEmpty() && !line.startsWith("#")) {
                            inPackages = false; // next top-level key
                        }
                    }
                }
            } catch (IOException ex) {
                // unreadable = undeclared
            }
        }
        globs.removeIf(g -> g.isBlank());
        globs.replaceAll(g -> g.replaceAll("^(?:\\./+)+|/+$", "")); // "./apps/*" and "apps/web/" are the same folders
        globs.removeIf(String::isBlank);
        return globs;
    }

    /** The package's declared name, or the dir name; null = not a package. */
    private static String packageName(File dir) {
        File pkg = new File(dir, "package.json");
        if (!pkg.isFile()) {
            return null;
        }
        try {
            String name = new JSONObject(org.nmox.studio.core.util.BoundedReads
                    .read(pkg.toPath())).optString("name", "");
            return name.isBlank() ? dir.getName() : name;
        } catch (IOException | org.json.JSONException ex) {
            return dir.getName();
        }
    }
}
