package org.nmox.studio.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Contract Studio asks for no wallet's private key and signs nothing: a send
 * goes to an account the node itself holds. The README and the site have said
 * so since the studio was made, and nothing held it (3.24.9, found while
 * listing the promises in {@code promises.txt}).
 *
 * <p>It reads the module's own code, without its comments, for the names such
 * a feature could not do without: the key, the phrase it comes from, and the
 * call that hands a node a transaction signed elsewhere.
 */
class NoPrivateKeyGateTest {

    private static final Path MODULE = Path.of("..", "web3", "src", "main", "java");
    private static final Pattern KEY = Pattern.compile(
            "(?i)private[ _-]?key|mnemonic|seed[ _-]?phrase|key[ _-]?store|sendRawTransaction|signTransaction|personal_\\w+");

    static List<String> namesOfKeys(String source) {
        String code = source.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)(^|\\s)//.*$", "");
        List<String> found = new ArrayList<>();
        Matcher m = KEY.matcher(code);
        while (m.find()) {
            found.add(m.group());
        }
        return found;
    }

    @Test
    @DisplayName("no code of Contract Studio names a private key, a seed phrase or a signed transaction")
    void contractStudioHoldsNoKey() throws IOException {
        List<String> problems = new ArrayList<>();
        int read = 0;
        try (Stream<Path> files = Files.walk(MODULE)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                read++;
                namesOfKeys(Files.readString(file, StandardCharsets.UTF_8)).forEach(n -> problems.add(file.getFileName() + ": " + n));
            }
        }
        assertThat(read).as("the module was read").isGreaterThan(20);
        assertThat(problems).isEmpty();
    }

    @Test
    @DisplayName("the reading sees a key field and passes over a comment that says there is none")
    void theReadingWorks() {
        assertThat(namesOfKeys("JPasswordField privateKey = field(\"Private key\"); // never\n")).hasSize(2);
        assertThat(namesOfKeys("/** There is no private-key field here. */\n    // no private key\nint a;")).isEmpty();
    }
}
