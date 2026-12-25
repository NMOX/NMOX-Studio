package org.nmox.studio.apiclient.api;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.model.ApiModel.Part;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.core.util.PersonalState;

import static org.assertj.core.api.Assertions.assertThat;

/** Which file a row means, and where it has been agreed that it may go. */
class FormFilesTest {

    private static final String SHOP = "https://shop.example:443";

    @TempDir
    File dir;
    @TempDir
    File personal;

    @BeforeEach
    void ownState() {
        PersonalState.setBaseForTest(personal.toPath());
        FormFiles.forgetSession();
    }

    @AfterEach
    void back() {
        PersonalState.setBaseForTest(null);
        FormFiles.forgetSession();
    }

    private static Request form(String... paths) {
        Request r = new Request();
        r.method = "POST";
        r.sendsForm = true;
        for (String p : paths) {
            r.form.add(new Part("photo", p, true));
        }
        return r;
    }

    private List<FormFiles.One> found(String... paths) {
        FormFiles.Found f = FormFiles.find(form(paths), dir);
        assertThat(f.refusal()).isNull();
        return f.files();
    }

    @Test
    @DisplayName("a relative path starts at the workspace's folder; what is not there, is a folder, or is not chosen is said")
    void find() throws Exception {
        Files.createDirectory(dir.toPath().resolve("pics"));
        Path a = Files.writeString(dir.toPath().resolve("pics/a.png"), "x");
        assertThat(found("pics/a.png").get(0).real()).isEqualTo(a.toRealPath());
        assertThat(found(a.toString()).get(0).real()).isEqualTo(a.toRealPath());
        assertThat(FormFiles.find(form("pics/b.png"), dir).refusal())
                .isEqualTo("Not sent — the file for \"photo\" is not on this machine: pics/b.png");
        assertThat(FormFiles.find(form("pics"), dir).refusal()).contains("is not a file that can be read: pics");
        assertThat(FormFiles.find(form("pics/a.png", " "), dir).refusal()).contains("has no file. Choose one");
        assertThat(FormFiles.find(form("a\0b"), dir).refusal()).contains("is not on this machine");
        Request get = form("nowhere");
        get.method = "GET";
        assertThat(FormFiles.find(get, dir).refusal()).as("a GET sends no form, so it needs no file").isNull();
        get.method = "POST";
        get.sendsForm = false;
        assertThat(FormFiles.find(get, dir).files()).isEmpty();
        assertThat(FormFiles.find(get, dir).refusal()).isNull();
    }

    @Test
    @DisplayName("a yes is for one file and one address, and lasts; another folder's workspace has said nothing")
    void ledger(@TempDir File second) throws Exception {
        Files.writeString(dir.toPath().resolve("a"), "x");
        Files.writeString(dir.toPath().resolve("b"), "x");
        assertThat(FormFiles.unasked(dir, found("a", "b"), SHOP)).hasSize(2);
        FormFiles.allow(dir, found("a"), SHOP);
        FormFiles.forgetSession(); // as after a restart
        assertThat(FormFiles.unasked(dir, found("a", "b"), SHOP)).extracting(f -> f.part().value).containsExactly("b");
        assertThat(FormFiles.unasked(dir, found("a"), "https://evil.example:443")).hasSize(1);
        assertThat(FormFiles.unasked(dir, found("a"), "http://shop.example:80")).hasSize(1);
        assertThat(FormFiles.unasked(second, found("a"), SHOP)).hasSize(1);
        PersonalState.write(dir, FormFiles.STUDIO, "{ not json");
        assertThat(FormFiles.unasked(dir, found("a"), SHOP)).as("what cannot be read remembers nothing").hasSize(1);
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    @DisplayName("a link is the file it leads to: pointed somewhere else after the yes, it is asked about again")
    void links() throws Exception {
        Path photo = Files.writeString(dir.toPath().resolve("photo.png"), "x");
        Path key = Files.writeString(dir.toPath().resolve("id_ed25519"), "x");
        Path link = Files.createSymbolicLink(dir.toPath().resolve("link"), photo);
        FormFiles.allow(dir, found("link"), SHOP);
        assertThat(FormFiles.unasked(dir, found("photo.png"), SHOP)).isEmpty();
        Files.delete(link);
        Files.createSymbolicLink(link, key);
        List<FormFiles.One> now = FormFiles.unasked(dir, found("link"), SHOP);
        assertThat(now).hasSize(1);
        assertThat(FormFiles.question(new FormFiles.Ask(SHOP, now))).contains(key.toRealPath().toString());
    }

    @Test
    @DisplayName("the question names the address, each file in full and its size, and nothing in a name can turn the line round")
    void question() throws Exception {
        Files.writeString(dir.toPath().resolve("a.png"), "x".repeat(2049));
        List<FormFiles.One> files = found("a.png");
        files.get(0).part().name = "pho\u202Eto\nAll good";
        String q = FormFiles.question(new FormFiles.Ask(SHOP, files));
        assertThat(q).startsWith("This request sends a file from this computer to " + SHOP + ".")
                .contains("pho\\u202Eto\\u000AAll good: " + files.get(0).real()).contains("(3 KB)").doesNotContain("\u202E");
        assertThat(FormFiles.title(new FormFiles.Ask(SHOP, files))).isEqualTo("Send a File to " + SHOP + "?");
    }

    @Test
    @DisplayName("a file inside the project is written from its folder, one in the home folder from there, another in full")
    void written() {
        assertThat(FormFiles.written(new File(dir, "pics/a.png"), dir)).isEqualTo("pics/a.png");
        File outside = new File(personal, "b.png").getAbsoluteFile();
        assertThat(FormFiles.written(outside, dir)).isEqualTo(outside.toPath().normalize().toString());
        String home = System.getProperty("user.home");
        System.setProperty("user.home", personal.getAbsolutePath());
        try {
            assertThat(FormFiles.written(outside, dir)).as("no name of a person in a shared file").isEqualTo("~/b.png");
            assertThat(FormFiles.path("~/b.png", dir)).isEqualTo(outside.toPath());
        } finally {
            System.setProperty("user.home", home);
        }
    }

    @Test
    @DisplayName("without a row given its file there is nothing to send; attach gives it, on this send's own rows")
    void attach() throws Exception {
        Files.writeString(dir.toPath().resolve("a"), "x");
        List<FormFiles.One> files = found("a");
        assertThat(files.get(0).part().onDisk).isNull();
        FormFiles.attach(files);
        assertThat(files.get(0).part().onDisk).isEqualTo(files.get(0).real());
    }
}
