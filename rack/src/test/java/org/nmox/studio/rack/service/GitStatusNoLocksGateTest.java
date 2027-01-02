package org.nmox.studio.rack.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 3.4, "when something goes wrong": {@code git status} refreshes the index
 * and so takes {@code .git/index.lock}. The chip polls it on a five-second
 * leash that SIGKILLs a slow git, and a killed git leaves the lock on disk —
 * the user's next {@code git add} failed with "File exists" (measured). With
 * {@code --no-optional-locks} git takes no lock it does not need, so a
 * status the IDE runs in the background can never strand one. Every
 * {@code git status} argv in the product carries the flag.
 */
class GitStatusNoLocksGateTest {

    /** An argv literal naming git and then (possibly several tokens later) status. */
    private static final Pattern STATUS_ARGV = Pattern.compile(
            "\"git\"((?:\\s*,\\s*\"[^\"]*\"){0,3})\\s*,\\s*\"status\"");

    /** A status spelled through {@code GitFacts.own}, which carries the flag (and switches fsmonitor off). */
    private static final Pattern OWN_STATUS = Pattern.compile("GitFacts\\s*\\.\\s*own\\(\\s*\"status\"");

    /** A git argv written out in source: {@code "git"} and then an option or a verb as the next literal. */
    private static final Pattern GIT_ARGV = Pattern.compile("\"git\"\\s*,\\s*\"(?:-[^\"]*|[a-z][a-z-]*)\"");

    /**
     * The files that may spell a git argv themselves, and why (3.17.0).
     * Everywhere else git is {@code GitFacts.own(...)}: measured, a status,
     * an add, a diff or a commit in a repository whose index records a
     * clone beneath it starts git INSIDE the clone, under the clone's own
     * configuration, and ran the program it named as core.fsmonitor.
     */
    private static final java.util.Map<String, String> SPELLS_ITS_OWN_GIT = java.util.Map.of(
            "GitFacts.java", "own() itself",
            "GitWhere.java", "rev-parse, the question asked before any other git: measured to start nothing a repository names",
            "ProjectTemplates.java", "the wizard's init, add and commit in the folder it has just created empty",
            "GitSetup.java", "git config --global in the neutral folder: the person's own configuration file",
            "StarterDevice.java", "the text of a file for the person to change: its git log runs as a device of theirs, after the folder's yes, and log never asks core.fsmonitor");

    @Test
    @DisplayName("Gate: every git status the product spawns carries --no-optional-locks")
    void everyStatusSpawnTakesNoLock() throws IOException {
        List<String> offenders = new ArrayList<>();
        int seen = 0;
        for (Path f : mainSources()) {
            String src = Files.readString(f);
            Matcher m = STATUS_ARGV.matcher(src);
            while (m.find()) {
                seen++;
                if (!m.group(1).contains("\"--no-optional-locks\"")) {
                    offenders.add(f.getFileName() + ": " + m.group());
                }
            }
            Matcher own = OWN_STATUS.matcher(src);
            while (own.find()) {
                seen++;
            }
        }
        assertThat(seen).as("the population is real: the chip, the guard, GIT, PREFLIGHT, the wizard")
                .isGreaterThanOrEqualTo(6);
        assertThat(offenders).as("git status without --no-optional-locks can strand index.lock")
                .isEmpty();
        assertThat(org.nmox.studio.core.util.GitFacts.own("status"))
                .as("and the spelling the others use carries it").contains("--no-optional-locks");
    }

    @Test
    @DisplayName("Gate: a git argv is GitFacts.own's everywhere but in the files named with their reason")
    void everyGitIsTheIdesOwn() throws IOException {
        java.util.Set<String> spelling = new java.util.TreeSet<>();
        for (Path f : mainSources()) {
            if (GIT_ARGV.matcher(org.nmox.studio.rack.GateSources.stripComments(
                    Files.readString(f).replace("\r\n", "\n"))).find()) {
                spelling.add(f.getFileName().toString());
            }
        }
        assertThat(spelling).as("a git argv written out: use GitFacts.own(...), which switches core.fsmonitor off, "
                + "or name the file here with the measurement that says it does not need to")
                .isEqualTo(new java.util.TreeSet<>(SPELLS_ITS_OWN_GIT.keySet()));
    }

    private static List<Path> mainSources() throws IOException {
        Path root = Path.of("..").toAbsolutePath().normalize();
        List<Path> sources = new ArrayList<>();
        try (Stream<Path> modules = Files.list(root)) {
            for (Path module : modules.filter(Files::isDirectory).toList()) {
                Path main = module.resolve("src/main/java");
                if (!Files.isDirectory(main)) {
                    continue;
                }
                try (Stream<Path> files = Files.walk(main)) {
                    sources.addAll(files.filter(p -> p.toString().endsWith(".java")).toList());
                }
            }
        }
        assertThat(sources).as("the product's sources were found").hasSizeGreaterThan(500);
        return sources;
    }
}
