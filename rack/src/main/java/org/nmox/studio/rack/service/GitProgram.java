package org.nmox.studio.rack.service;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.nmox.studio.core.process.ToolLocator;

/**
 * Which git the IDE asks where a repository is, or none (3.17.0).
 *
 * <p>{@code /usr/bin/git} is on every Mac and is not git: it starts the one
 * in Apple's developer tools, and where those are not installed it opens
 * the system's "install the developer tools" window. The question is asked
 * on every press of every button, so on such a Mac each npm script a person
 * started would have opened that window. It is looked for by its file, with
 * no process: the placeholder itself does the same look
 * ({@code DEVELOPER_DIR}, then the folder {@code xcode-select} chose, then
 * the two places the tools are installed to).
 *
 * <p>It is looked for each time, which costs a few file reads and starts
 * nothing. "There is none" is not remembered: without git a tool starts
 * with no question about its repository, and a git installed while the IDE
 * runs is one the tool may start from then on.
 */
final class GitProgram {

    private static final Path CHOSEN = Path.of("/var/db/xcode_select_link");

    private static final List<Path> INSTALLED = List.of(
            Path.of("/Applications/Xcode.app/Contents/Developer"), Path.of("/Library/Developer/CommandLineTools"));

    private GitProgram() {
    }

    /** The git to start, or null when there is none that would answer. Reads the disk. */
    static File find() {
        return ToolLocator.look("git", answers(org.openide.util.Utilities.isMac(),
                System.getenv("DEVELOPER_DIR"), CHOSEN, INSTALLED));
    }

    /** Whether a git of this name would answer: any does, but for Apple's placeholder with nothing behind it. */
    static java.util.function.Predicate<File> answers(boolean mac, String variable, Path chosen, List<Path> installed) {
        return file -> !mac || !isPlaceholder(file) || developerToolsHaveGit(variable, chosen, installed);
    }

    static boolean isPlaceholder(File file) {
        return file.getPath().equals("/usr/bin/git");
    }

    /**
     * Whether Apple's placeholder would find a git to start: in the folder
     * the variable names, else in the one that was chosen, else in either
     * of the two the tools are installed to.
     */
    static boolean developerToolsHaveGit(String variable, Path chosen, List<Path> installed) {
        if (variable != null && !variable.isBlank()) {
            return hasGit(Path.of(variable));
        }
        if (Files.exists(chosen, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            return hasGit(chosen);
        }
        return installed.stream().anyMatch(GitProgram::hasGit);
    }

    private static boolean hasGit(Path developer) {
        return Files.isExecutable(developer.resolve("usr/bin/git"));
    }
}
