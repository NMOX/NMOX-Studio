package org.nmox.studio.rack.service;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import org.eclipse.jgit.lib.Config;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.eclipse.jgit.util.SystemReader;

/**
 * The filter programs that git's settings name ({@code filter.<name>.clean}
 * and {@code .smudge}), and whose they are (ledger 187).
 *
 * <p><b>Whose.</b> What the person's own settings name is their own program:
 * Git LFS is the common one. JGit hands over the line it is about to start
 * and not where it was named, so the line is compared with what the person's
 * settings would make of it. A repository that names the very same line gets
 * the person's own program and nothing else. Everything that is not in the
 * person's settings is taken to be the repository's.
 *
 * <p><b>A setting is not the line.</b> JGit puts the file's path, quoted, in
 * the place of {@code %f}. {@link #makes} accepts a path quoted as JGit
 * quotes it and nothing else, or a repository could name
 * {@code git-lfs smudge -- x; something} and pass for the person's
 * {@code git-lfs smudge -- %f}.
 */
final class FilterPrograms {

    private static final Logger LOG = Logger.getLogger(FilterPrograms.class.getName());

    private static final List<String> KINDS = List.of("clean", "smudge");

    /** What JGit's {@code QuotedString.BOURNE} makes of a path: each ' and each ! stands outside the quotes, after a backslash. */
    private static final String QUOTED_PATH = "('[^'!]*+(?:'\\\\['!]'[^'!]*+)*+')";

    /**
     * What a repository's settings name, and the person's among it.
     *
     * @param commands as the settings hold them
     * @param merging whether a merge has begun there that will be a commit of its own
     */
    record Named(List<String> commands, boolean merging) {

        static final Named UNKNOWN = new Named(List.of(), false);
    }

    /** What the settings of a repository name. A test puts one of its own here. */
    static volatile Function<File, Named> look = FilterPrograms::read;

    /** What the person's own settings name, and the computer's. A test says it here. */
    static volatile Supplier<List<String>> own = FilterPrograms::readOwn;

    private FilterPrograms() {
    }

    static void resetForTest() {
        look = FilterPrograms::read;
        own = FilterPrograms::readOwn;
    }

    /** Whether {@code setting} makes {@code line}, for whatever file. */
    static boolean makes(String setting, String line) {
        if (!setting.contains("%f")) {
            return setting.equals(line);
        }
        StringBuilder pattern = new StringBuilder();
        int from = 0;
        for (int at = setting.indexOf("%f"); at >= 0; from = at + 2, at = setting.indexOf("%f", from)) {
            pattern.append(Pattern.quote(setting.substring(from, at))).append(from == 0 ? QUOTED_PATH : "\\1");
        }
        return Pattern.matches(pattern.append(Pattern.quote(setting.substring(from))).toString(), line);
    }

    /** Whether one of {@code settings} makes {@code line}. */
    static boolean make(List<String> settings, String line) {
        return settings.stream().anyMatch(setting -> makes(setting, line));
    }

    /** Nothing when they cannot be read: then it is asked. */
    private static List<String> readOwn() {
        try {
            return in(SystemReader.getInstance().getUserConfig());
        } catch (java.io.IOException | org.eclipse.jgit.errors.ConfigInvalidException | RuntimeException | LinkageError ex) {
            LOG.log(Level.INFO, "which filters the person's own git settings name could not be read", ex);
            return List.of();
        }
    }

    /** Read as JGit reads them: with what they include, and for a linked worktree the main one's. */
    static Named read(File repository) {
        try (Repository opened = new FileRepositoryBuilder().setWorkTree(repository).build()) {
            return new Named(in(opened.getConfig()), opened.readMergeHeads() != null);
        } catch (java.io.IOException | RuntimeException | LinkageError ex) {
            LOG.log(Level.INFO, "which filters the settings of " + repository + " name could not be read", ex);
            return Named.UNKNOWN;
        }
    }

    private static List<String> in(Config settings) {
        List<String> commands = new ArrayList<>();
        for (String filter : settings.getSubsections("filter")) {
            for (String kind : KINDS) {
                String command = settings.getString("filter", filter, kind);
                if (command != null && !command.isBlank() && !commands.contains(command)) {
                    commands.add(command);
                }
            }
        }
        return List.copyOf(commands);
    }
}
