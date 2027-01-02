package org.nmox.studio.application;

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
 * "Aim" is this house's word for the project the IDE works on, and nobody
 * who opens a window for the first time knows it. Until 3.24.29 some thirty
 * sentences asked a person to aim something; they say "open" now. The word
 * may stand where it is the name of a flag, or where a cable aims a device.
 */
class SaysOpenNotAimGateTest {

    private static final Pattern MESSAGE = Pattern.compile("\"([A-Za-z0-9]+[_.][A-Za-z0-9_.]+)=([^\"]*)\"");
    private static final Pattern AIM = Pattern.compile("(?i)\\b(re-)?aim(s|ed|ing)?\\b");
    private static final List<String> ALLOWED = List.of(
            "AimOption_description", "AimOption_notADirectory", // the command line's --aim
            "RackPresets_e2eLoopDescription"); // REPORT aims the SCOPE device by cable

    static List<String> aims(String source) {
        List<String> found = new ArrayList<>();
        Matcher m = MESSAGE.matcher(source);
        while (m.find()) {
            if (AIM.matcher(m.group(2)).find()) {
                found.add(m.group(1));
            }
        }
        return found;
    }

    @Test
    @DisplayName("no sentence of a window asks a person to aim something")
    void nobodyIsAskedToAim() throws Exception {
        List<String> found = new ArrayList<>();
        int read = 0;
        for (String module : List.of("core", "editor", "tools", "rack", "infra", "apiclient", "dbstudio", "web3", "project", "ui")) {
            try (Stream<Path> files = Files.walk(Path.of("..", module, "src/main/java"))) {
                for (Path p : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                    read++;
                    found.addAll(aims(Files.readString(p)));
                }
            }
        }
        assertThat(read).isGreaterThan(500);
        assertThat(found).containsExactlyInAnyOrderElementsOf(ALLOWED);
    }

    @Test
    @DisplayName("it sees the sentences that stood there, and not a word that only begins like it")
    void itSees() {
        assertThat(aims("\"Tests_aimProject=Aim a project to list its tests.\", \"OpsHub_noProject=No project is aimed\""))
                .containsExactly("Tests_aimProject", "OpsHub_noProject");
        assertThat(aims("\"Legal_note=This claims nothing and aimless words pass\"")).isEmpty();
    }
}
