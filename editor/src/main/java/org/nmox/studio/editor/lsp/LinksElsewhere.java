package org.nmox.studio.editor.lsp;

import java.io.File;
import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Locale;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import org.nmox.studio.core.util.GitFacts;

/**
 * Whether a link among a project's files leads to another computer, on
 * Windows, where opening it signs in there as the person.
 *
 * <p>For TypeScript 7's server. It opens no path that NAMES another machine,
 * and it follows a link that leads to one, in a source file's place as in a
 * tsconfig's. Measured on Windows with {@code scripts/probes/servers-that-ask}
 * (3.24.25). It is no program of Node's, so {@code no-shares.cjs} cannot keep
 * it from that, and it has no setting for it. Such a link is rare: git makes
 * one only for a person who may make links. So the folder is looked through
 * before the server starts there without trust, and only one with such a
 * link, or one too large to look through, waits.
 *
 * <p>The links are read and never followed. One that arrives while the server runs,
 * or that lies further off, is not seen (ledger 176). Reads the disk: not on the event thread.
 */
final class LinksElsewhere {

    private static final Logger LOG = Logger.getLogger(LinksElsewhere.class.getName());

    /** How many files and folders are looked at. Swapped by tests. */
    static int most = 200_000;

    /** How long a "no" stands while the editors go on asking: a folder with a link keeps it, and trust is heard of at once. */
    private static final long NO_MILLIS = 60_000;

    /** What a link says. Swapped by tests: Java writes the two slashes as one where that is the same place. */
    interface Target {
        String of(Path link) throws IOException;
    }

    static Target target = link -> Files.readSymbolicLink(link).toString();

    private LinksElsewhere() {
    }

    /**
     * Whether this server is not to be started for {@code project} now:
     * either it waits for trust, and that is said, or the folder is still
     * being looked through beside the window, and the editors come back.
     */
    static boolean holdsBack(String command, File project) {
        if (!ServerTrust.followsLinks(command, project)) {
            return false;
        }
        Boolean stays = ServerHello.asked(question(project), () -> !mayLead(project), NO_MILLIS);
        if (Boolean.FALSE.equals(stays)) {
            ServerTrust.waits(command, project, true);
        }
        return !Boolean.TRUE.equals(stays);
    }

    /** It is there. For the next start the folder is looked through again, since a pull can bring a link. */
    static void started(File project) {
        ServerHello.forget(question(project));
    }

    private static String question(File project) {
        return "links in " + project;
    }

    static boolean mayLead(File project) {
        try {
            Path top = top(project);
            return look(top, machine(top.toString()));
        } catch (IOException | RuntimeException gone) {
            LOG.info(project + " could not be looked through: " + gone);
            return true;
        }
    }

    /**
     * Where the look begins. The whole repository, where the project is a
     * folder in one: a file may import from beside it. An unpacked archive is
     * no repository and may hold more than the project, so there it is the
     * folder above, unless that is one of the person's own: their home, or
     * one that holds it. By its real name, for the walk enters no link, and
     * the person may have opened the project by one of their own.
     */
    private static Path top(File project) throws IOException {
        Path real = project.toPath().toRealPath();
        Path home = Path.of(System.getProperty("user.home", "")).toAbsolutePath();
        home = Files.exists(home) ? home.toRealPath() : home;
        File repository = GitFacts.repositoryAround(real.toFile());
        Path whole = repository != null ? repository.toPath() : real.getParent();
        return whole == null || home.startsWith(whole) ? real : whole;
    }

    /** @param own the machine the project itself lies on, when it lies on a share: its files are read there anyway */
    static boolean look(Path top, String own) {
        int[] visited = {0};
        String[] why = {null};
        try {
            Files.walkFileTree(top, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                    // a junction: Windows lets it lead to no other machine, and pnpm makes circles of them
                    return attrs.isOther() ? FileVisitResult.SKIP_SUBTREE : count();
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                    if (attrs.isSymbolicLink() && leadsElsewhere(file, own)) {
                        why[0] = "the link " + file + " leads to another computer";
                        return FileVisitResult.TERMINATE;
                    }
                    return count();
                }

                @Override
                public FileVisitResult visitFileFailed(Path file, IOException unreadable) {
                    return count(); // what we may not read the server may not either: it runs as the same person
                }

                private FileVisitResult count() {
                    if (++visited[0] <= most) {
                        return FileVisitResult.CONTINUE;
                    }
                    why[0] = top + " holds more than " + most + " files, too many to look through";
                    return FileVisitResult.TERMINATE;
                }
            });
        } catch (IOException | RuntimeException unfinished) {
            why[0] = top + " could not be looked through: " + unfinished;
        }
        if (why[0] != null) {
            LOG.info(why[0]);
        }
        return why[0] != null;
    }

    private static boolean leadsElsewhere(Path link, String own) {
        try {
            String machine = machine(target.of(link));
            return machine != null && ("?".equals(machine) || !machine.equals(own));
        } catch (IOException | RuntimeException unread) {
            return true; // what it says is not known
        }
    }

    /** Names of the system's own that lead to other machines. Java takes the {@code \??\} from before one, and a link to it reads like a folder's. */
    private static final Pattern SYSTEM = Pattern.compile("\\\\?(global(root|\\?\\?)?|unc|mup|device|lanmanredirector|webdavredirector)\\\\.*",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    /** What a path of this machine looks like that is written in full. */
    private static final Pattern FULL = Pattern.compile("([a-z]:|volume\\{).*", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    /** The machine a path names, in lower case, or "?" when it leads through the system to one it does not name; null when it stays here. */
    static String machine(String path) {
        String p = path.replace('/', '\\');
        if (p.startsWith("\\??\\") || p.startsWith("\\\\?\\") || p.startsWith("\\\\.\\")) {
            p = p.substring(4);
            if (!p.regionMatches(true, 0, "UNC\\", 0, 4)) {
                return FULL.matcher(p).matches() ? null : "?";
            }
            p = "\\\\" + p.substring(4);
        }
        if (!p.startsWith("\\\\")) {
            return SYSTEM.matcher(p).matches() ? "?" : null;
        }
        int end = p.indexOf('\\', 2);
        return p.substring(2, end < 0 ? p.length() : end).toLowerCase(Locale.ROOT);
    }
}
