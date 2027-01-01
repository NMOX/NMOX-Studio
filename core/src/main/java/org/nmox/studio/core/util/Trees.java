package org.nmox.studio.core.util;

import java.io.File;
import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileSystemException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.DosFileAttributeView;
import java.util.ArrayList;
import java.util.List;

/**
 * A folder with all that is IN it, and nothing that is only linked from it.
 *
 * <p>Java's own walk stops at a symbolic link and goes through a junction,
 * the link to a folder that Windows lets everybody make: {@code isSymbolicLink}
 * is false for one and {@code isDirectory} true, without following links too.
 * {@code npm install ../mylib} makes one, and so does every npm workspace.
 * Until 3.24.26 discarding an experiment on Windows therefore emptied the
 * folder {@code node_modules/mylib} leads to, and a deploy uploaded it
 * (measured on Windows, JDK 25). Every walk of the product asks here, and
 * {@code TreeWalkGateTest} finds one that does not.
 */
public final class Trees {

    private Trees() {
    }

    /** Whether this entry leads to a place that is not under its folder: a symbolic link, or a junction. */
    public static boolean isLink(Path entry) {
        try {
            return isLink(entry, Files.readAttributes(entry, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS));
        } catch (IOException | SecurityException unreadable) {
            return false; // nothing is there, or nothing can be told; what follows it fails by itself
        }
    }

    /** @param own the entry's own attributes, read without following a link */
    public static boolean isLink(Path entry, BasicFileAttributes own) {
        if (own.isSymbolicLink()) {
            return true;
        }
        // "other" is a junction, and also a socket, or a folder that OneDrive keeps: only the first is somewhere else
        if (!own.isOther() || File.separatorChar != '\\') {
            return false;
        }
        Path folder = entry.toAbsolutePath().getParent();
        if (folder == null) {
            return false;
        }
        try {
            return !entry.toRealPath().equals(folder.toRealPath().resolve(entry.getFileName()));
        } catch (IOException | SecurityException leadsNowhere) {
            return true;
        }
    }

    /** What a walk is told about: every entry once, a folder before what is in it, a link as one entry. */
    @FunctionalInterface
    public interface Visit {
        FileVisitResult entry(Path entry, BasicFileAttributes own, boolean link) throws IOException;
    }

    /**
     * Walks {@code root}. A link in it is told of and not gone through; the
     * root itself is gone through whatever it is, for it is what was asked for.
     *
     * @param depth   how many levels down, as {@link Files#walk} counts them
     * @param lenient whether a folder that cannot be read is passed over; else the walk ends with its reason
     */
    public static void walk(Path root, int depth, boolean lenient, Visit visit) throws IOException {
        if (isLink(root)) { // Java's walk would stop at it; what is in it keeps the name it was asked for by
            Path real = root.toRealPath();
            walk(real, depth, lenient, (entry, own, link) ->
                    visit.entry(entry.equals(real) ? root : root.resolve(real.relativize(entry)), own, link));
            return;
        }
        Files.walkFileTree(root, java.util.Set.of(), depth, new SimpleFileVisitor<>() {
            private FileVisitResult tell(Path entry, BasicFileAttributes own) throws IOException {
                boolean link = !entry.equals(root) && isLink(entry, own);
                FileVisitResult then = visit.entry(entry, own, link);
                return link && then == FileVisitResult.CONTINUE && own.isDirectory() ? FileVisitResult.SKIP_SUBTREE : then;
            }

            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes own) throws IOException {
                return tell(dir, own);
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes own) throws IOException {
                FileVisitResult then = tell(file, own);
                return then == FileVisitResult.SKIP_SUBTREE ? FileVisitResult.CONTINUE : then;
            }

            @Override
            public FileVisitResult visitFileFailed(Path file, IOException why) throws IOException {
                // a junction whose folder is gone or closed to us cannot be opened, and is still an entry
                if (!file.equals(root) && isLink(file)) {
                    return visitFile(file, Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS));
                }
                if (lenient) {
                    return FileVisitResult.CONTINUE;
                }
                throw why;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path dir, IOException why) throws IOException {
                if (why != null && !lenient) {
                    throw why;
                }
                return FileVisitResult.CONTINUE;
            }
        });
    }

    /** Deletes the folder and what is in it. Of a link only the link goes, also where the root is one. */
    public static void delete(Path root) throws IOException {
        if (!Files.exists(root, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        for (Path entry : isLink(root) ? List.of(root) : insideOut(root, false)) {
            deleteOne(entry);
        }
    }

    /** One file, one empty folder or one link. Windows refuses to delete what is read-only, and git's objects all are. */
    public static void deleteOne(Path entry) throws IOException {
        try {
            Files.deleteIfExists(entry);
        } catch (AccessDeniedException refused) {
            DosFileAttributeView dos = Files.getFileAttributeView(entry, DosFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
            if (dos == null || File.separatorChar != '\\' || !dos.readAttributes().isReadOnly()) {
                throw refused;
            }
            dos.setReadOnly(false);
            Files.deleteIfExists(entry);
        }
    }

    /** What is in the folder and the folder, each entry after everything in it: the order to delete them in. */
    public static List<Path> insideOut(Path root, boolean lenient) throws IOException {
        List<Path> entries = new ArrayList<>();
        walk(root, Integer.MAX_VALUE, lenient, (entry, own, link) -> {
            entries.add(entry);
            return FileVisitResult.CONTINUE;
        });
        java.util.Collections.reverse(entries);
        return entries;
    }

    /** The bytes of the files in it. What cannot be read counts nothing. */
    public static long size(Path root) {
        long[] total = {0};
        try {
            walk(root, Integer.MAX_VALUE, true, (entry, own, link) -> {
                if (!link && !own.isDirectory()) {
                    total[0] += own.size();
                }
                return FileVisitResult.CONTINUE;
            });
        } catch (IOException partial) {
            // a half-walked size is still a useful size
        }
        return total[0];
    }

    /**
     * Copies the folder. A symbolic link stays one: npm puts its tools into
     * {@code node_modules/.bin} as links, and a copy of the FILE there looks
     * for its own parts in the wrong folder. One that names a place inside
     * {@code from} by its whole path names the same place in the copy. Where
     * no link can be made, and for a junction, what it leads to is copied.
     */
    public static void copy(Path from, Path to) throws IOException {
        copy(from, to, Files::createSymbolicLink, File.separatorChar == '\\');
    }

    /** How a symbolic link is made. */
    interface Linker {
        void link(Path at, Path target) throws IOException;
    }

    /** @param notAllTheRight whether an account may be refused a link here, and gets the contents instead */
    static void copy(Path from, Path to, Linker linker, boolean notAllTheRight) throws IOException {
        List<Link> links = new ArrayList<>();
        copy(from, to, links, List.of(from.toRealPath()));
        Places places = new Places(from.toAbsolutePath().normalize(), from.toRealPath(), to.toAbsolutePath().normalize());
        while (!links.isEmpty()) {
            // last, and those first whose target is there: Windows makes a link to a folder of another kind than one to a file
            List<Link> now = links.stream().filter(l -> Files.exists(l.dest().resolveSibling(places.inTheCopy(l.target())))).toList();
            if (now.isEmpty()) {
                now = List.copyOf(links); // to nowhere
            }
            links.removeAll(now);
            for (Link link : now) {
                try {
                    linker.link(link.dest(), places.inTheCopy(link.target()));
                } catch (FileSystemException | UnsupportedOperationException notAllowed) {
                    if (!notAllTheRight) {
                        throw notAllowed instanceof IOException io ? io : new IOException(notAllowed);
                    }
                    copyTarget(link.link(), link.dest(), links, link.open());
                }
            }
        }
    }

    /** A symbolic link that is to be made in the copy, and the folders that were being copied when it was met. */
    private record Link(Path link, Path target, Path dest, List<Path> open) {
    }

    /** The folder that is copied, by both its names, and where it goes. */
    private record Places(Path named, Path real, Path to) {

        Path inTheCopy(Path target) {
            if (!target.isAbsolute()) {
                return target;
            }
            Path whole = target.normalize();
            return whole.startsWith(named) ? to.resolve(named.relativize(whole))
                    : whole.startsWith(real) ? to.resolve(real.relativize(whole)) : target;
        }
    }

    /** @param open the folders being copied right now: a link back to one of them is a ring, and ends here */
    private static void copy(Path from, Path to, List<Link> links, List<Path> open) throws IOException {
        walk(from, Integer.MAX_VALUE, false, (entry, own, link) -> {
            Path dest = to.resolve(from.relativize(entry));
            if (own.isSymbolicLink()) {
                links.add(new Link(entry, Files.readSymbolicLink(entry), dest, open));
            } else if (link) {
                copyTarget(entry, dest, links, open);
            } else if (own.isDirectory()) {
                Files.createDirectories(dest);
            } else if (!own.isOther() || File.separatorChar == '\\') { // a socket or a pipe is no file to copy
                Files.copy(entry, dest, StandardCopyOption.COPY_ATTRIBUTES);
            }
            return FileVisitResult.CONTINUE;
        });
    }

    private static void copyTarget(Path link, Path dest, List<Link> links, List<Path> open) throws IOException {
        Path target;
        try {
            target = link.toRealPath();
        } catch (IOException leadsNowhere) {
            return;
        }
        if (!Files.isDirectory(target)) {
            Files.copy(target, dest, StandardCopyOption.COPY_ATTRIBUTES);
        } else if (open.stream().noneMatch(o -> o.startsWith(target))) {
            List<Path> deeper = new ArrayList<>(open);
            deeper.add(target);
            copy(target, dest, links, deeper);
        }
    }
}
