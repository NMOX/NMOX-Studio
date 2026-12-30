package org.nmox.studio.apiclient.ui;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A dialog that is closed answers with an option of its own, and one that
 * could not be shown with null. Both are a no. So an answer is compared with
 * the YES and never with the no: "not the No button" would make closing the
 * window send a secret, or delete an environment. Two mutants that did
 * exactly that got past 1,012 tests (the review of 3.24.7).
 */
class ClosingIsNoGateTest {

    private static final Pattern THE_NO = Pattern.compile(
            "[!=]=\\s*(?:org\\.openide\\.)?(?:NotifyDescriptor|DialogDescriptor|JOptionPane)\\s*\\.(?:NO|CANCEL|CLOSED)_OPTION"
                    + "|\\b(?:dont|no|cancel|keep)\\.equals\\(");

    private static List<String> comparedWithTheNo(String source) {
        return source.lines().filter(line -> THE_NO.matcher(line).find()).map(String::strip).toList();
    }

    @Test
    @DisplayName("every dialog of API Studio asks whether the yes was pressed, never whether the no was not")
    void theYesIsAskedFor() throws IOException {
        List<String> found = new ArrayList<>();
        int dialogs = 0;
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                String source = Files.readString(file);
                dialogs += source.split("\\.notify\\(", -1).length - 1;
                comparedWithTheNo(source).forEach(line -> found.add(file.getFileName() + ": " + line));
            }
        }
        assertThat(dialogs).as("the scan reads the dialogs at all").isGreaterThan(5);
        assertThat(found).isEmpty();
    }

    @Test
    @DisplayName("the scan sees the two shapes it was written for")
    void theScanSees() {
        assertThat(comparedWithTheNo("if (answer != NotifyDescriptor.NO_OPTION) {")).hasSize(1);
        assertThat(comparedWithTheNo("return !dont.equals(DialogDisplayer.getDefault().notify(d))")).hasSize(1);
        assertThat(comparedWithTheNo("if (answer != org.openide.NotifyDescriptor.YES_OPTION) {")).isEmpty();
    }
}
