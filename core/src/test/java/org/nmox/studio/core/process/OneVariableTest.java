package org.nmox.studio.core.process;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Windows takes Path and PATH for one variable; Java's map of a new process's environment does not (3.24.1). */
class OneVariableTest {

    /** What is started: it says every spelling of the PATH it was given, and what each holds. */
    public static final class Says {

        public static void main(String[] args) {
            System.getenv().forEach((name, value) -> {
                if (name.equalsIgnoreCase("PATH")) {
                    System.out.println(value);
                }
            });
        }
    }

    private static List<String> says() {
        return List.of(new File(System.getProperty("java.home"), "bin/java").getPath(), "-cp",
                new File(java.net.URI.create(Says.class.getProtectionDomain().getCodeSource().getLocation().toString())).getPath(),
                Says.class.getName());
    }

    @Test
    @DisplayName("a variable takes the place of the one that is there, whatever its letters, on Windows; elsewhere those are two")
    void takesItsPlace() {
        Map<String, String> windows = new TreeMap<>(Map.of("Path", "old", "Pathext", ".EXE"));
        ProcessSupport.setVariable(windows, "PATH", "new", true);
        assertThat(windows).containsExactlyInAnyOrderEntriesOf(Map.of("PATH", "new", "Pathext", ".EXE"));
        Map<String, String> unix = new TreeMap<>(Map.of("Path", "old"));
        ProcessSupport.setVariable(unix, "PATH", "new", false);
        assertThat(unix).containsExactlyInAnyOrderEntriesOf(Map.of("Path", "old", "PATH", "new"));
    }

    @Test
    @DisplayName("a tool the IDE starts is given one PATH, the IDE's own")
    void oneIsGiven() throws Exception {
        Process p = ProcessSupport.builder(says()).redirectErrorStream(true).start();
        List<String> said = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).lines().toList();
        assertThat(said).containsExactly(ToolLocator.augmentedPath());
        assertThat(p.waitFor()).isZero();
    }
}
