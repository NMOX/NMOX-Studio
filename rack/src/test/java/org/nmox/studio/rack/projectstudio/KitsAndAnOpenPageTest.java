package org.nmox.studio.rack.projectstudio;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.Callable;
import javax.swing.text.Document;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.openide.cookies.EditorCookie;
import org.openide.filesystems.FileUtil;
import org.openide.loaders.DataObject;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The four kits put a line into the project's page. With the page open in an
 * editor they wrote the file beneath it: what the person had typed and not
 * saved was then in a race with the kit's line, and one of the two was lost
 * (ledger 36).
 */
class KitsAndAnOpenPageTest {

    private static final String PAGE = "<!DOCTYPE html>\n<html>\n<head>\n<title>x</title>\n</head>\n<body>\n<main>hello</main>\n</body>\n</html>\n";

    @TempDir
    Path tmp;
    private File project;
    private Path page;
    private EditorCookie editor;

    @BeforeEach
    void aProjectWithAPage() throws Exception {
        project = tmp.toRealPath().toFile();
        page = Files.writeString(project.toPath().resolve("index.html"), PAGE);
    }

    @AfterEach
    void close() {
        if (editor != null) {
            editor.close();
        }
    }

    private Document open() throws Exception {
        editor = DataObject.find(FileUtil.toFileObject(page.toFile())).getLookup().lookup(EditorCookie.class);
        return editor.openDocument();
    }

    private static String textOf(Document document) throws Exception {
        return document.getText(0, document.getLength());
    }

    /** Runs a kit as its window does, and hands back what it says about the page. */
    private String says(String kit) throws Exception {
        Callable<String> run = switch (kit) {
            case "classic" -> () -> ClassicKit.write(project, new ClassicKit.Options(Set.of("jquery"),
                    ClassicKit.Mode.VENDORED, Set.of())).stream().filter(o -> o.path().equals("index.html")).findFirst().orElseThrow().status();
            case "pwa" -> () -> PwaKit.write(project, new PwaKit.Options("App", "App", "#112233", "#ffffff", "A", null,
                    PwaKit.Strategy.APP_SHELL, false, true, true, true)).stream().filter(o -> o.path().equals("index.html")).findFirst().orElseThrow().status();
            case "a11y" -> () -> A11yKit.write(project, new A11yKit.Options(false, false, true)).stream()
                    .filter(o -> o.path().equals("index.html")).findFirst().orElseThrow().note();
            default -> () -> I18nKit.write(project, new I18nKit.Options(false, false, false, true)).stream()
                    .filter(o -> o.path().equals("index.html")).findFirst().orElseThrow().note();
        };
        return run.call();
    }

    private static String mark(String kit) {
        return switch (kit) {
            case "classic" -> "jquery";
            case "pwa" -> "rel=\"manifest\"";
            case "a11y" -> "a11y.css";
            default -> "i18n.js";
        };
    }

    @ParameterizedTest
    @ValueSource(strings = {"classic", "pwa", "a11y", "i18n"})
    @DisplayName("what was typed and not saved stays, the kit's line stands beside it, and the file waits for the person's own save")
    void typedTextStays(String kit) throws Exception {
        Document document = open();
        document.insertString(textOf(document).indexOf("hello"), "typed ", null);

        String said = says(kit);

        assertThat(textOf(document)).contains("typed hello").contains(mark(kit));
        assertThat(Files.readString(page)).as("nobody saved it").isEqualTo(PAGE);
        assertThat(editor.isModified()).isTrue();
        assertThat(said).contains("not saved yet");
        editor.saveDocument();
        assertThat(Files.readString(page)).contains("typed hello").contains(mark(kit));
    }

    @ParameterizedTest
    @ValueSource(strings = {"classic", "pwa", "a11y", "i18n"})
    @DisplayName("an open page with nothing typed is changed in its editor and saved")
    void anOpenPageIsSaved(String kit) throws Exception {
        Document document = open();

        assertThat(says(kit)).doesNotContain("not saved yet");

        assertThat(textOf(document)).contains(mark(kit));
        assertThat(editor.isModified()).isFalse();
        assertThat(Files.readString(page)).isEqualTo(textOf(document));
    }

    @ParameterizedTest
    @ValueSource(strings = {"classic", "pwa", "a11y", "i18n"})
    @DisplayName("a page that is not open is written as before, and a second run changes nothing")
    void aClosedPage(String kit) throws Exception {
        says(kit);
        String once = Files.readString(page, StandardCharsets.UTF_8);
        assertThat(once).contains(mark(kit)).contains("hello");
        says(kit);
        assertThat(Files.readString(page, StandardCharsets.UTF_8)).isEqualTo(once);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("a page with Windows line ends keeps them, open or not")
    void windowsLineEnds(boolean inAnEditor) throws Exception {
        Files.writeString(page, PAGE.replace("\n", "\r\n"));
        if (inAnEditor) {
            open();
        }
        says("i18n");
        assertThat(Files.readString(page)).contains("i18n.js");
        assertThat(Files.readString(page).replace("\r\n", "")).as("no line feed by itself").doesNotContain("\n");
    }
}
