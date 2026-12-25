package org.nmox.studio.rack.service;

import java.io.File;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.nmox.studio.core.process.ProcessSupport;
import org.nmox.studio.core.util.PlainText;

/**
 * Where git itself says a folder's repository is (3.17.0).
 *
 * <p>The IDE used to work this out for itself, by walking up from the
 * folder and looking for {@code .git}, and three times git disagreed with
 * the walk: a folder dressed as a bare repository whose {@code HEAD} is a
 * dangling link, an aimed folder that is a link into a repository
 * elsewhere, a {@code .git} file that points away. Each time git read a
 * configuration the walk had not found, and ran the program it named. So
 * the walk is gone and git is asked:
 * {@code git rev-parse --absolute-git-dir --git-common-dir --show-toplevel}.
 *
 * <p><b>Asking is a process, in that folder.</b> It is started only by
 * {@link WorkspaceTrust#start}, and only once the folder's real path is
 * inside a folder the person trusted. Measured with git 2.54.0 before
 * this was relied on, and held by {@code GitWhereRunsNothingTest}: in a
 * repository whose configuration names a program as {@code core.fsmonitor},
 * {@code core.hooksPath} (every hook present), {@code core.pager},
 * {@code core.editor}, {@code core.sshCommand}, {@code diff.external}, a
 * clean and smudge filter with a matching {@code .gitattributes}, an alias
 * called {@code rev-parse}, {@code uploadpack} and {@code receivepack}, a
 * {@code credential.helper}, and an {@code include.path} into the folder,
 * this command started none of them. ({@code git status} in the same
 * folder started the first.)
 *
 * <p><b>It is asked under the same ceiling every tool will run under</b>
 * ({@code ProcessSupport.startIn}): git does not look above the folder
 * the person trusted, so the answer is the one a tool's own git will get.
 *
 * <p><b>Six answers, kept apart.</b> The first cuts read every failure as
 * "no repository", and a trusted repository git refused to open (an owner
 * git does not accept, a format it does not know) then read as a folder
 * waiting for trust, with a question whose yes changed nothing; 3.14 had
 * let git print its own remedy. {@link Kind}.
 *
 * <p>The child inherits no {@code GIT_*} variable and no {@code .env}: a
 * {@code GIT_DIR} this process happened to carry would answer for every
 * folder. An answer git GAVE is remembered per real folder for the session
 * and forgotten when the rack is aimed again or a grant changes
 * ({@link #forget}); a person's own press asks afresh, except that a press
 * which was told "still checking" is owed the answer that arrives behind it
 * ({@link #of(File, File, Long)}). A git that did not answer in time is
 * asked again by every look: its silence is not an answer.
 *
 * <p><b>No process where there is nothing to find.</b> With no {@code .git}
 * and no {@code HEAD} between the folder and the ceiling git finds no
 * repository there, so it is not started to say so; and where there is no
 * git that would answer ({@link GitProgram}) none is started either.
 */
final class GitWhere {

    /** What came of asking. */
    enum Kind {
        /** Git found no repository at the folder or between it and the ceiling. */
        NONE,
        /** Git named the repository it would use. */
        LOCATED,
        /** Git found something and would not use it; {@link Answer#said} is its first line. */
        REFUSED,
        /** There is no git to ask, or it could not be started. */
        NO_GIT,
        /** Git did not answer within {@link #TIMEOUT}. Never remembered. */
        SILENT,
        /** Git answered in a shape this cannot read (a path with a line break in it). */
        UNREADABLE
    }

    /**
     * @param gitDir where the repository's own files are, for {@link Kind#LOCATED}
     * @param commonDir where the files a worktree shares are; the same folder unless this is a linked worktree
     * @param topLevel the working tree's top folder; null where the repository has none (a bare one)
     * @param said git's first line, for {@link Kind#REFUSED}; else empty
     */
    record Answer(Kind kind, File gitDir, File commonDir, File topLevel, String said) {

        static Answer of(Kind kind) {
            return new Answer(kind, null, null, null, "");
        }

        /** The folders git would read from, whichever of the three there are. */
        List<File> parts() {
            return topLevel != null ? List.of(topLevel, commonDir, gitDir) : List.of(commonDir, gitDir);
        }
    }

    /** rev-parse reads a few small files; a wedged mount is not waited out. */
    private static final Duration TIMEOUT = Duration.ofSeconds(8);

    private static final Map<String, Remembered> ANSWERS = new ConcurrentHashMap<>();

    /** Folders asked about at a time: one whose disk does not answer holds up nobody else's. */
    static final int LANES = 4;

    private static final org.openide.util.RequestProcessor ASK =
            new org.openide.util.RequestProcessor("rack-git-where", LANES);

    private GitWhere() {
    }

    /**
     * Git's answer for {@code real}, a folder's real path that the caller
     * has found to be inside a trusted folder.
     *
     * @param ceiling the folder git does not look above: the parent of the trusted folder
     * @param fresh ask git again even where an answer is remembered: a
     *        person pressed, and a repository may have been made since
     */
    static Answer of(File real, File ceiling, boolean fresh) {
        return of(real, ceiling, fresh ? (Long) System.nanoTime() : null);
    }

    /**
     * {@link #of(File, File, boolean)}, where the press says how old an
     * answer it takes: one asked for at {@code since} or later, by the
     * clock of {@link System#nanoTime}. A press that was told "still
     * checking" is owed the answer that arrived behind it. Without this
     * every press threw that answer away and asked again, and where git
     * takes longer than a press waits, the person was told to press again
     * without end. Whatever the age, the answer is gone by only while
     * {@link #inSight} says the same as when it was given.
     *
     * @param since null for a look, which takes any remembered answer git gave
     */
    static Answer of(File real, File ceiling, Long since) {
        String key = real.getPath() + '\n' + ceiling.getPath();
        String seen = inSight(real, ceiling);
        Remembered known = ANSWERS.get(key);
        if (known != null && known.inSight().equals(seen)
                && (since == null ? remembers(known.answer().kind()) : known.asked() - since >= 0)) {
            return known.answer();
        }
        if (!anythingInSight(real, ceiling)) {
            return Answer.of(Kind.NONE);
        }
        long forgotten = FORGOTTEN.get();
        long asked = System.nanoTime();
        Answer answer = ask.ask(real, ceiling);
        String now = inSight(real, ceiling);
        if (!now.equals(seen)) {
            // a repository was made, or pointed elsewhere, while git was asked
            asked = System.nanoTime();
            answer = ask.ask(real, ceiling);
        }
        if (forgotten == FORGOTTEN.get()) {
            ANSWERS.put(key, new Remembered(answer, now, asked));
        }
        return answer;
    }

    /** An answer, what was in sight when git gave it, and when it was asked. */
    private record Remembered(Answer answer, String inSight, long asked) {
    }

    /** Moves with {@link #forget}: an answer asked for before it is not kept after it. */
    private static final java.util.concurrent.atomic.AtomicLong FORGOTTEN = new java.util.concurrent.atomic.AtomicLong();

    /**
     * The {@code .git} entries between the folder and the ceiling, as a
     * line that changes when one appears, goes or is rewritten. An answer
     * is remembered only for as long as this stays the same: the first cut
     * remembered "no repository" for the session, and a repository made in
     * a terminal afterwards ({@code git init}) was never seen by whoever
     * asked from the event thread.
     */
    static String inSight(File real, File ceiling) {
        StringBuilder line = new StringBuilder();
        for (File d = real; d != null && !d.equals(ceiling); d = d.getParentFile()) {
            // a folder dressed as a bare repository has no .git entry: its HEAD is the tell
            line.append(mark(d, ".git")).append('/').append(mark(d, "HEAD")).append(';');
        }
        return line.toString();
    }

    /**
     * What is there under the name, the entry itself and what it leads to:
     * git accepts a {@code HEAD} that is a link leading nowhere, and to a
     * look that follows links it is not there.
     */
    private static String mark(File folder, String name) {
        java.nio.file.Path entry = folder.toPath().resolve(name);
        try {
            java.nio.file.attribute.BasicFileAttributes own = java.nio.file.Files.readAttributes(entry,
                    java.nio.file.attribute.BasicFileAttributes.class, java.nio.file.LinkOption.NOFOLLOW_LINKS);
            return (own.isDirectory() ? "d" : own.isSymbolicLink() ? "l" : "f")
                    + own.lastModifiedTime().toMillis() + ',' + entry.toFile().lastModified();
        } catch (java.nio.file.NoSuchFileException absent) {
            return ABSENT;
        } catch (IOException | SecurityException ex) {
            return "?"; // cannot be told: git is asked
        }
    }

    private static final String ABSENT = "-";

    /**
     * Whether git could find a repository from {@code real} at all: a
     * {@code .git} or a {@code HEAD} in the folder or one above it, up to
     * the ceiling. The ceiling reaches git as one entry of a list, and a
     * folder with the list's separator in its path ({@code :}) breaks it;
     * git then looks above, so there this looks all the way up too.
     */
    static boolean anythingInSight(File real, File ceiling) {
        for (File d = real; d != null && !(d.equals(ceiling) && ceilingHolds(ceiling)); d = d.getParentFile()) {
            if (!mark(d, ".git").equals(ABSENT) || !mark(d, "HEAD").equals(ABSENT)) {
                return true;
            }
        }
        return false;
    }

    /** Whether git can be kept from looking above {@code ceiling}: see {@link #anythingInSight}. */
    static boolean ceilingHolds(File ceiling) {
        return ceiling.getPath().indexOf(File.pathSeparatorChar) < 0;
    }

    /** Whether an answer of this kind is one git gave, and so worth keeping. */
    static boolean remembers(Kind kind) {
        return kind == Kind.NONE || kind == Kind.LOCATED || kind == Kind.REFUSED;
    }

    /** Runs {@code work} off the event thread: the lane a verdict asked for there is worked out on. */
    static org.openide.util.RequestProcessor.Task later(Runnable work) {
        return ASK.post(work);
    }

    /** Forgets every answer: the rack was aimed again, or a grant changed. */
    static void forget() {
        FORGOTTEN.incrementAndGet();
        ANSWERS.clear();
    }

    /** The command. Fixed: nothing of the folder's is in it. */
    static final List<String> COMMAND =
            List.of("git", "rev-parse", "--absolute-git-dir", "--git-common-dir", "--show-toplevel");

    /** How git is asked. Tests replace it to stand in for a git that is missing or silent. */
    interface Asker {
        Answer ask(File real, File ceiling);
    }

    static volatile Asker ask = GitWhere::askGit;

    /** Puts the real git back. */
    static void resetAsk() {
        ask = GitWhere::askGit;
    }

    /** What git prints, in English under {@code LC_ALL=C}, when there is no repository to be found. */
    private static final String NOT_A_REPOSITORY = "fatal: not a git repository";

    private static Answer askGit(File real, File ceiling) {
        return askGit(real, ceiling, environment -> {
        });
    }

    /** {@link #COMMAND} with the git that will answer, or null when there is none. */
    private static List<String> command() {
        File git = GitProgram.find();
        if (git == null) {
            return null;
        }
        List<String> command = new java.util.ArrayList<>(COMMAND);
        command.set(0, git.getPath());
        return command;
    }

    /** @param more added to the child's environment last: a test's stand-in for a repository git will not open */
    static Answer askGit(File real, File ceiling, java.util.function.Consumer<Map<String, String>> more) {
        List<String> command = command();
        if (command == null) {
            return Answer.of(Kind.NO_GIT);
        }
        return askGit(command, real, ceiling, more);
    }

    /** @param command {@link #COMMAND}; a test names a git that is not there */
    static Answer askGit(List<String> command, File real, File ceiling,
            java.util.function.Consumer<Map<String, String>> more) {
        ProcessSupport.BoundedResult r;
        try {
            r = ProcessSupport.runBounded(command, real, TIMEOUT, environment -> {
                scrub(environment, ceiling);
                more.accept(environment);
            });
        } catch (IOException ex) {
            // "there is no git" lets a tool start, so it has to be so: the folder may have gone,
            // or this thread been interrupted, and neither says anything about git
            return Answer.of(startsAnywhere(command.get(0)) ? Kind.SILENT : Kind.NO_GIT);
        }
        return read(real, r.timedOut(), r.exitCode(), r.stdout(), r.stderr());
    }

    /** Whether {@code git} can be started at all: asked its version, in the neutral folder. */
    private static boolean startsAnywhere(String git) {
        if (Thread.currentThread().isInterrupted()) {
            return true; // not found out: git is not called missing for that
        }
        try {
            ProcessSupport.runBounded(List.of(git, "--version"), null, TIMEOUT);
            return true;
        } catch (IOException ex) {
            return Thread.currentThread().isInterrupted();
        }
    }

    /** What git's exit, output and complaint mean. */
    static Answer read(File real, boolean timedOut, int exitCode, String stdout, String stderr) {
        if (timedOut) {
            return Answer.of(Kind.SILENT);
        }
        String[] lines = stdout.isEmpty() ? new String[0] : stdout.split("\n");
        if (exitCode != 0) {
            String first = firstLine(stderr);
            if (first.startsWith(NOT_A_REPOSITORY)) {
                return Answer.of(Kind.NONE);
            }
            if (lines.length == 2) {
                // a bare repository, or the inside of a git directory: git
                // named its two folders and then said there is no working tree
                return located(real, lines[0], lines[1], null);
            }
            return new Answer(Kind.REFUSED, null, null, null, first);
        }
        if (lines.length != 3) {
            return Answer.of(Kind.UNREADABLE); // a path with a line break in it: not read, so not believed
        }
        return located(real, lines[0], lines[1], lines[2]);
    }

    private static Answer located(File real, String gitDirLine, String commonLine, String topLine) {
        File gitDir = real(new File(clean(gitDirLine)));
        File common = new File(clean(commonLine));
        File commonDir = real(common.isAbsolute() ? common : new File(real, common.getPath()));
        File topLevel = topLine == null ? null : real(new File(clean(topLine)));
        if (gitDir == null || commonDir == null || (topLine != null && topLevel == null)) {
            return Answer.of(Kind.UNREADABLE);
        }
        return new Answer(Kind.LOCATED, gitDir, commonDir, topLevel, "");
    }

    /** Git's first line, as one line of ordinary characters and no longer than a read-out holds. */
    private static String firstLine(String stderr) {
        String first = stderr.strip();
        int end = first.indexOf('\n');
        return PlainText.oneLine(end < 0 ? first : first.substring(0, end), 200);
    }

    private static String clean(String line) {
        return line.endsWith("\r") ? line.substring(0, line.length() - 1) : line;
    }

    /**
     * The child's git variables: none of this process's, whatever the
     * platform's spelling of the name, then the ceiling and the settings
     * every child of the IDE carries, said here outright because this
     * answer must not depend on what else was in the environment.
     */
    static void scrub(Map<String, String> environment, File ceiling) {
        environment.keySet().removeIf(name -> {
            String n = name.toUpperCase(Locale.ROOT);
            return n.startsWith("GIT_") || n.equals("LANGUAGE") || n.startsWith("LC_");
        });
        environment.put("LC_ALL", "C"); // the one sentence read from git is read in English
        environment.put("GIT_TERMINAL_PROMPT", "0");
        environment.put("GIT_OPTIONAL_LOCKS", "0");
        environment.put("GIT_CEILING_DIRECTORIES", ceiling.getPath());
        environment.put("GIT_CONFIG_COUNT", "1");
        environment.put("GIT_CONFIG_KEY_0", "core.fsmonitor");
        environment.put("GIT_CONFIG_VALUE_0", "false");
    }

    /** The folder's real path, links followed; null when it cannot be read. */
    static File real(File folder) {
        try {
            return folder.toPath().toRealPath().toFile();
        } catch (IOException | java.nio.file.InvalidPathException | SecurityException ex) {
            return null;
        }
    }
}
