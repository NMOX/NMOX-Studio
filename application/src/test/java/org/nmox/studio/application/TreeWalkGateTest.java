package org.nmox.studio.application;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Folders are walked in one place, {@code core.util.Trees}, because Java's
 * own walk goes through a junction, the link every Windows account can make
 * and npm makes for {@code npm install ../mylib}. Discarding an experiment
 * there emptied the linked folder, and a deploy uploaded it (3.24.26).
 */
class TreeWalkGateTest {

    /** Who walks by itself, how often, and what it does about a junction. */
    private static final Map<String, Integer> WALKS = Map.of(
            "org.nmox.studio.core.util.Trees", 1,
            // looks for links, by "other" as well, and ends at the first that leads to another computer
            "org.nmox.studio.editor.lsp.LinksElsewhere", 1);

    /** Who asks for a symbolic link alone, how often, and why a junction is no answer there. */
    private static final Map<String, Integer> ASKS = Map.of(
            "org.nmox.studio.core.util.Trees", 2,
            "org.nmox.studio.editor.lsp.LinksElsewhere", 1,
            // one file each, and a junction leads to a folder
            "org.nmox.studio.core.util.AtomicFiles", 1,
            "org.nmox.studio.rack.sharing.MyRacks", 1,
            "org.nmox.studio.rack.devices.BlackboxDevice", 1,
            // a link to nothing on the way of a path; what is there is compared by its real path
            "org.nmox.studio.core.util.Containment", 1,
            // one letter of a stamp, beside the file's own identity
            "org.nmox.studio.core.trust.GitWhere", 1,
            // git itself takes a junction for a folder
            "org.nmox.studio.tools.npm.WebProjectSharability", 2,
            // which word the log uses, after Trees said that it is a link
            "org.nmox.studio.infra.ops.remote.ProjectBundle", 1);

    private static ClassCensus census() throws Exception {
        List<String> modules = new ArrayList<>();
        Matcher m = Pattern.compile("<module>\\s*([^<\\s]+)\\s*</module>").matcher(Files.readString(Path.of("..", "pom.xml")));
        while (m.find()) {
            modules.add(m.group(1));
        }
        assertThat(modules).contains("core", "editor", "rack", "infra", "web3");
        return ClassCensus.ofModules(Path.of(".."), modules);
    }

    @Test
    @DisplayName("a folder is walked by Trees, or the walker is listed with what it does about a junction")
    void oneWalk() throws Exception {
        Map<String, Integer> found = census().count(site -> site.ref().owner().equals("java/nio/file/Files")
                && Set.of("walk", "walkFileTree", "find").contains(site.ref().name()));
        assertThat(found).as("use core.util.Trees: Files.walk goes through a junction on Windows").isEqualTo(new TreeMap<>(WALKS));
    }

    @Test
    @DisplayName("whether an entry is a link is asked of Trees.isLink, or the asker is listed with its reason")
    void oneQuestion() throws Exception {
        Map<String, Integer> found = census().count(site -> site.ref().name().equals("isSymbolicLink"));
        assertThat(found).as("use core.util.Trees.isLink: isSymbolicLink is false for a junction").isEqualTo(new TreeMap<>(ASKS));
    }
}
