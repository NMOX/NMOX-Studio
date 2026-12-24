package org.nmox.studio.rack.service;

import java.io.File;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.nmox.studio.core.process.ProcessSupport;

/**
 * Where git itself says a folder's repository is (3.15.0).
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
 * {@link WorkspaceTrust#gitVerdict}, and only once the folder's real path
 * is inside a folder the person trusted. Measured with git 2.54.0 before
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
 * <p>The child inherits no {@code GIT_*} variable and no {@code .env}: a
 * {@code GIT_DIR} this process happened to carry would answer for every
 * folder. An answer is remembered per real folder for the session and
 * forgotten when the rack is aimed again or a grant changes
 * ({@link #forget}); a person's own press asks afresh.
 */
final class GitWhere {

    /** The three folders git would work from; all null when git finds no repository to work in. */
    record Answer(File gitDir, File commonDir, File topLevel) {

        boolean none() {
            return gitDir == null;
        }
    }

    static final Answer NONE = new Answer(null, null, null);

    /** rev-parse reads a few small files; a wedged mount is not waited out. */
    private static final Duration TIMEOUT = Duration.ofSeconds(8);

    private static final Map<String, Answer> ANSWERS = new ConcurrentHashMap<>();

    private static final org.openide.util.RequestProcessor ASK =
            new org.openide.util.RequestProcessor("rack-git-where", 1);

    private GitWhere() {
    }

    /**
     * Git's answer for {@code real}, a folder's real path that the caller
     * has found to be inside a trusted folder.
     *
     * @param fresh ask git again even where an answer is remembered: a
     *        person pressed, and a repository may have been made since
     */
    static Answer of(File real, boolean fresh) {
        String key = real.getPath();
        if (!fresh) {
            Answer known = ANSWERS.get(key);
            if (known != null) {
                return known;
            }
        }
        Answer answer = ask(real);
        if (answer == null) {
            return NONE; // git could not be asked (not installed, timed out): nothing is remembered
        }
        ANSWERS.put(key, answer);
        return answer;
    }

    /** Runs {@code work} off the event thread: the lane a verdict asked for there is worked out on. */
    static void later(Runnable work) {
        ASK.post(work);
    }

    /** Forgets every answer: the rack was aimed again, or a grant changed. */
    static void forget() {
        ANSWERS.clear();
    }

    /** The command. Fixed: nothing of the folder's is in it. */
    static final List<String> COMMAND =
            List.of("git", "rev-parse", "--absolute-git-dir", "--git-common-dir", "--show-toplevel");

    /** Asks git. Null when git could not be asked at all. */
    private static Answer ask(File real) {
        ProcessSupport.BoundedResult r;
        try {
            r = ProcessSupport.runBounded(COMMAND, real, TIMEOUT, GitWhere::scrub);
        } catch (IOException ex) {
            return null;
        }
        if (r.timedOut()) {
            return null;
        }
        if (r.exitCode() != 0) {
            // no repository; or a bare one, or the inside of a git directory,
            // where there is no working tree for the IDE's commands to work in
            return NONE;
        }
        String[] lines = r.stdout().split("\n");
        if (lines.length != 3) {
            return NONE; // a path with a line break in it: not read, so not believed
        }
        File gitDir = real(new File(clean(lines[0])));
        File common = new File(clean(lines[1]));
        File commonDir = real(common.isAbsolute() ? common : new File(real, common.getPath()));
        File topLevel = real(new File(clean(lines[2])));
        if (gitDir == null || commonDir == null || topLevel == null) {
            return NONE;
        }
        return new Answer(gitDir, commonDir, topLevel);
    }

    private static String clean(String line) {
        return line.endsWith("\r") ? line.substring(0, line.length() - 1) : line;
    }

    /** No {@code GIT_*} of this process's reaches the child, whatever the platform's spelling of the name. */
    static void scrub(Map<String, String> environment) {
        environment.keySet().removeIf(name -> name.toUpperCase(Locale.ROOT).startsWith("GIT_"));
        environment.put("GIT_TERMINAL_PROMPT", "0");
        environment.put("GIT_OPTIONAL_LOCKS", "0");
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
