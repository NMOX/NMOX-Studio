package org.nmox.studio.rack.devices;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.nmox.studio.core.util.Collate;
import org.nmox.studio.core.util.HeavyDirs;
import org.nmox.studio.core.util.Trees;

/**
 * One pattern of a repository's list of packages: {@code apps/web},
 * {@code packages/*}, {@code pack*}{@code /web}, {@code packages/**},
 * {@code packages/{web,api}}. It comes from a clone, so what it may cost is
 * bounded: a segment is matched in one pass, and a search looks at no more
 * than {@value #MAX_FOLDERS} folders.
 */
record WorkspaceGlob(List<String> segments) {

    private static final int MAX_FOLDERS = 4000;
    /** What the braces of one pattern may make of it. */
    private static final int MAX_SPELLINGS = 64;

    /** The pattern, once for each spelling its braces name. None for one that leads out of the repository. */
    static List<WorkspaceGlob> of(String glob) {
        List<WorkspaceGlob> found = new ArrayList<>();
        for (String spelling : spellings(glob)) {
            List<String> segments = Arrays.stream(spelling.split("/")).filter(s -> !s.isEmpty() && !s.equals(".")).toList();
            if (Workspaces.staysInside(spelling) && !segments.isEmpty()) {
                found.add(new WorkspaceGlob(segments));
            }
        }
        return found;
    }

    private static List<String> spellings(String glob) {
        List<String> open = new ArrayList<>(List.of(glob));
        List<String> done = new ArrayList<>();
        while (!open.isEmpty() && open.size() + done.size() <= MAX_SPELLINGS) {
            String next = open.remove(0);
            int close = next.indexOf('}');
            int from = close < 0 ? -1 : next.lastIndexOf('{', close);
            if (from < 0) {
                done.add(next);
                continue;
            }
            for (String one : next.substring(from + 1, close).split(",", -1)) {
                open.add(next.substring(0, from) + one + next.substring(close + 1));
            }
        }
        return done;
    }

    /** Whether it names that folder, written from the repository's own. */
    boolean names(List<String> folder) {
        // one row for each segment of the pattern: what of the folder it can have used up
        boolean[] used = new boolean[folder.size() + 1];
        used[0] = true;
        for (String segment : segments) {
            boolean[] next = new boolean[used.length];
            for (int i = 0; i < used.length; i++) {
                if (segment.equals("**")) {
                    next[i] = used[i] || i > 0 && next[i - 1];
                } else {
                    next[i] = i > 0 && used[i - 1] && matches(segment, folder.get(i - 1));
                }
            }
            used = next;
        }
        return used[folder.size()];
    }

    /** {@code *} is any run of characters, {@code ?} is one. Only the last star is ever taken back. */
    static boolean matches(String pattern, String name) {
        int p = 0;
        int n = 0;
        int star = -1;
        int from = 0;
        while (n < name.length()) {
            if (p < pattern.length() && pattern.charAt(p) == '*') {
                star = p++;
                from = n;
            } else if (p < pattern.length() && (pattern.charAt(p) == '?' || pattern.charAt(p) == name.charAt(n))) {
                p++;
                n++;
            } else if (star >= 0) {
                p = star + 1;
                n = ++from;
            } else {
                return false;
            }
        }
        while (p < pattern.length() && pattern.charAt(p) == '*') {
            p++;
        }
        return p == pattern.length();
    }

    /** From which segment on it goes any number of folders down, or -1. */
    int anyDepthFrom() {
        return segments.indexOf("**");
    }

    /** The folders it names. Below {@code **} nothing is entered through a link and no folder that a tool fills. */
    List<File> folders(File root) {
        List<File> found = new ArrayList<>();
        int[] left = {MAX_FOLDERS};
        int deep = anyDepthFrom();
        List<File> at = List.of(root);
        for (String segment : deep < 0 ? segments : segments.subList(0, deep)) {
            List<File> next = new ArrayList<>();
            for (File folder : at) {
                if (segment.indexOf('*') < 0 && segment.indexOf('?') < 0) {
                    next.add(new File(folder, segment));
                    continue;
                }
                for (File child : children(folder, left)) {
                    if (!child.getName().equals("node_modules") && matches(segment, child.getName())) {
                        next.add(child);
                    }
                }
            }
            at = next;
        }
        if (deep < 0) {
            return at;
        }
        for (File folder : at) {
            if (folder == root || !Trees.isLink(folder.toPath())) { // the project itself may be opened through one
                walk(folder, Workspaces.MAX_DEPTH, left, found);
            }
        }
        found.removeIf(folder -> !names(Workspaces.pathFrom(root, folder)));
        return found;
    }

    private static void walk(File dir, int depth, int[] left, List<File> out) {
        if (depth < 0 || HeavyDirs.isHeavy(dir.getName())) {
            return;
        }
        if (new File(dir, "package.json").isFile()) {
            out.add(dir);
        }
        for (File child : children(dir, left)) {
            if (!Trees.isLink(child.toPath())) { // its target may be anywhere (3.3 review)
                walk(child, depth - 1, left, out);
            }
        }
    }

    private static List<File> children(File folder, int[] left) {
        File[] children = left[0] <= 0 ? null : folder.listFiles(File::isDirectory);
        if (children == null) {
            return List.of();
        }
        left[0] -= children.length;
        Arrays.sort(children, Collate.stableBy(File::getName));
        return Arrays.asList(children);
    }
}
