package org.nmox.studio.apiclient.ui;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * API Studio's window as text, for the tests that hold how it is wired: the
 * window and every class that was taken out of it (3.24, package D4), joined.
 * "Exactly one place sends" is a claim about all of them, so a test that read
 * one file would stop seeing the others.
 *
 * <p>The window comes last. Where it keeps a one-line door to a method that
 * moved, the first declaration found is then the method and not the door.
 */
public final class WindowSource {

    private static final Path UI = Path.of("src/main/java/org/nmox/studio/apiclient/ui");
    private static final String WINDOW = "ApiClientTopComponent";

    /** The classes the window was split into, in reading order. */
    private static final List<String> PARTS = List.of(
            "WorkspaceFile",
            "SecretEdits",
            "ImportExport",
            "QuestionPane",
            "SendPath",
            "CollectionRunner",
            "ResponsePane",
            "ExplainResponse",
            "AuthTab",
            "RequestCopies",
            "HistoryPane",
            "Environments",
            "CollectionsPane",
            "ServingOffers",
            "RequestBar");

    private WindowSource() {
    }

    /** All of it, with {@code \n} line ends whatever the checkout has. */
    public static String read() throws IOException {
        try (Stream<Path> files = Files.list(UI)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                String name = file.getFileName().toString().replace(".java", "");
                if (text(name).contains("private final ApiClientTopComponent window;")) {
                    assertThat(PARTS).as("a class that works on the window is read with it").contains(name);
                }
            }
        }
        StringBuilder all = new StringBuilder();
        for (String part : PARTS) {
            all.append(text(part)).append('\n');
        }
        return all.append(text(WINDOW)).toString();
    }

    private static String text(String name) throws IOException {
        return Files.readString(UI.resolve(name + ".java"), StandardCharsets.UTF_8).replace("\r\n", "\n");
    }
}
