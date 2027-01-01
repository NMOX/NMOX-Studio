package org.nmox.studio.rack.service;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import org.eclipse.jgit.lib.Config;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;

/**
 * The filter programs that git's settings name ({@code filter.<name>.clean}
 * and {@code .smudge}; ledgers 187 and 188).
 *
 * <p><b>Nobody's is left out</b>, the person's own neither. A program that
 * the person named, Git LFS for most, works in the repository and may start
 * what it finds there: Git LFS starts what {@code .git/config} names, and
 * {@code python3 -m x} loads an {@code x.py} that lies beside the files.
 *
 * <p><b>A setting is not the line.</b> JGit puts the file's path, quoted, in
 * the place of {@code %f}. A yes is for a setting, so {@link #makes} accepts
 * a path quoted as JGit quotes it and nothing else, or one setting could pass
 * for another that was said yes to. Where {@code %f} stands inside quotes of
 * the setting's own, the shell reads what is in the path, and no line is
 * known by it.
 */
final class FilterPrograms {

    private static final Logger LOG = Logger.getLogger(FilterPrograms.class.getName());

    private static final List<String> KINDS = List.of("clean", "smudge");

    /** What JGit's {@code QuotedString.BOURNE} makes of a path: each ' and each ! stands outside the quotes, after a backslash. */
    private static final String QUOTED_PATH = "('[^'!]*+(?:'\\\\['!]'[^'!]*+)*+')";

    /**
     * What the settings name for a repository, the person's own among it.
     *
     * @param commands as the settings hold them
     * @param merging whether a merge has begun there that will be a commit of its own
     */
    record Named(List<String> commands, boolean merging) {

        static final Named UNKNOWN = new Named(List.of(), false);
    }

    /** What the settings of a repository name. A test puts one of its own here. */
    static volatile Function<File, Named> look = FilterPrograms::read;

    private FilterPrograms() {
    }

    static void resetForTest() {
        look = FilterPrograms::read;
    }

    /** Whether {@code setting} makes {@code line}, for whatever file. */
    static boolean makes(String setting, String line) {
        if (!setting.contains("%f")) {
            return setting.equals(line);
        }
        if (insideQuotes(setting)) {
            return false;
        }
        StringBuilder pattern = new StringBuilder();
        int from = 0;
        for (int at = setting.indexOf("%f"); at >= 0; from = at + 2, at = setting.indexOf("%f", from)) {
            pattern.append(Pattern.quote(setting.substring(from, at))).append(from == 0 ? QUOTED_PATH : "\\1");
        }
        return Pattern.matches(pattern.append(Pattern.quote(setting.substring(from))).toString(), line);
    }

    /** Whether a {@code %f} of {@code setting} stands inside quotes or behind a backslash. */
    private static boolean insideQuotes(String setting) {
        char open = 0;
        for (int i = 0; i < setting.length(); i++) {
            char c = setting.charAt(i);
            if (c == '%' && open != 0 && setting.startsWith("%f", i)) {
                return true;
            } else if (c == '\\' && open != '\'') {
                if (setting.startsWith("%f", ++i)) {
                    return true;
                }
            } else if (open == 0 && (c == '"' || c == '\'' || c == '`')) {
                open = c;
            } else if (c == open) {
                open = 0;
            }
        }
        return false;
    }

    /** Whether one of {@code settings} makes {@code line}. */
    static boolean make(List<String> settings, String line) {
        return settings.stream().anyMatch(setting -> makes(setting, line));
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
