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
    @DisplayName("a link is the file it leads to: pointed somewhere else after the yes, it is asked about again")
    void links() throws Exception {
        Path photo = Files.writeString(dir.toPath().resolve("photo.png"), "x");
        Path key = Files.writeString(dir.toPath().resolve("id_ed25519"), "x");
        Path link = org.nmox.studio.apiclient.Links.link(dir.toPath().resolve("link"), photo);
        FormFiles.allow(dir, found("link"), SHOP);
        assertThat(FormFiles.unasked(dir, found("photo.png"), SHOP)).isEmpty();
        Files.delete(link);
        org.nmox.studio.apiclient.Links.link(link, key);
        List<FormFiles.One> now = FormFiles.unasked(dir, found("link"), SHOP);
        assertThat(now).hasSize(1);
        assertThat(FormFiles.question(new FormFiles.Ask(SHOP, now))).contains(key.toRealPath().toString());
    }

    @Test
    @DisplayName("the question names the address, each file in full and its size, and nothing in a name can turn the line round")
    void question() throws Exception {
        Files.writeString(dir.toPath().resolve("a.png"), "x".repeat(2049));
        Request named = form("a.png");
        named.form.get(0).name = "pho\u202Eto\nAll good";
        List<FormFiles.One> files = FormFiles.find(named, dir).files();
        String q = FormFiles.question(new FormFiles.Ask(SHOP, files));
        assertThat(q).startsWith("This request sends a file from this computer to " + SHOP + ".")
                .contains("\"pho\\u202Eto\\u000AAll good\": " + files.get(0).real()).contains("(3 KB)").doesNotContain("\u202E");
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
    @DisplayName("attach looks again: the size of now, or a refusal when the path leads elsewhere or nowhere")
    void attach() throws Exception {
        Path a = Files.writeString(dir.toPath().resolve("a"), "x");
        Path b = Files.writeString(dir.toPath().resolve("b"), "other");
        Request r = form("a");
        List<FormFiles.One> agreed = FormFiles.find(r, dir).files();
        assertThat(r.form.get(0).onDisk).as("found is not agreed").isNull();
        Files.writeString(a, "four");
        assertThat(FormFiles.attach(r, dir, agreed)).isNull();
        assertThat(r.form.get(0).onDisk).isEqualTo(a.toRealPath());
        assertThat(r.form.get(0).bytes).isEqualTo(4);

        Request second = form("a");
        agreed = FormFiles.find(second, dir).files();
        second.form.get(0).value = "b"; // stands for a link put there meanwhile, on every system
        assertThat(FormFiles.attach(second, dir, agreed)).isEqualTo(
                "Not sent — the path for \"photo\" leads to another file than a moment ago: b. Press Send again.");
        Files.delete(b);
        assertThat(FormFiles.attach(second, dir, agreed)).contains("is not on this machine");
        assertThat(second.form.get(0).onDisk).isNull();
    }

    @Test
    @DisplayName("a file in a row without a name is said, not left out; an empty row and one switched off are nothing")
    void noName() {
        Request r = form("a.png");
        r.form.get(0).name = " ";
        assertThat(FormFiles.find(r, dir).refusal())
                .isEqualTo("Not sent — a file in the form has no name for the server: a.png. Give its row one on the Body tab.");
        r.form.get(0).enabled = false;
        assertThat(FormFiles.find(r, dir).refusal()).isNull();
        r.form.get(0).enabled = true;
        r.form.get(0).value = "";
        assertThat(FormFiles.find(r, dir).refusal()).isNull();
    }

    @Test
    @DisplayName("a refusal spells out what a teammate's text would do to the line, and does not grow with it")
    void aRefusalIsPlain() {
        Request r = form("no\nsuch\u202Efile" + "x".repeat(5_000));
        r.form.get(0).name = "a\u200Bb\u2800c\u00A0d";
        assertThat(FormFiles.find(r, dir).refusal()).contains("a\\u200Bb\\u2800c\\u00A0d").contains("no\\u000Asuch\\u202Efile")
                .hasSizeLessThan(500);
    }

    @Test
    @DisplayName("a file that is there and may not be read is not \"not on this machine\"")
    void whatIsThere() throws Exception {
        Path loop = dir.toPath().resolve("loop");
        org.nmox.studio.apiclient.Links.link(loop, loop);
        assertThat(FormFiles.find(form("loop"), dir).refusal()).contains("is not a file that can be read: loop");
        Files.writeString(dir.toPath().resolve("scan.pdf"), "x");
        assertThat(FormFiles.find(form("scan.pdf "), dir).refusal()).contains("is not on this machine");
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "LAW_DOES_NOT_APPLY: no name there can end in a space")
    @DisplayName("a name that ends in a space is its own file")
    void aNameThatEndsInASpace() throws Exception {
        Files.writeString(dir.toPath().resolve("scan.pdf"), "x");
        Path spaced = Files.writeString(dir.toPath().resolve("scan.pdf "), "y");
        assertThat(found("scan.pdf ").get(0).real()).isEqualTo(spaced.toRealPath());
    }

    @Test
    @DisplayName("a path on another computer is refused before it is looked up, unless the project or the home folder is there")
    void anotherHost() {
        String share = "\\\\evil\\share\\";
        assertThat(FormFiles.onAnotherHost(share, "C:\\", "C:\\")).isTrue();
        assertThat(FormFiles.onAnotherHost("\\\\?\\C:\\", "C:\\", "C:\\")).isTrue();
        assertThat(FormFiles.onAnotherHost(share, "\\\\EVIL\\share\\", "C:\\")).isFalse();
        assertThat(FormFiles.onAnotherHost(share, "C:\\", share)).isFalse();
        assertThat(FormFiles.onAnotherHost("D:\\", "C:\\", "C:\\")).isFalse();
        assertThat(FormFiles.onAnotherHost("/", "", "/")).isFalse();
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledOnOs(value = OS.WINDOWS, disabledReason = "LAW_DOES_NOT_APPLY: only Windows opens a share by a path")
    @DisplayName("on Windows a share is refused in words, however it is spelled")
    void aShareOnWindows() {
        for (String path : List.of("\\\\nmox-no-such-host\\s\\a.png", "//nmox-no-such-host/s/a.png")) {
            assertThat(FormFiles.find(form(path), dir).refusal()).contains("is on another computer");
        }
    }

    @Test
    @DisplayName("the question lists files from outside the project first")
    void outsideFirst() throws Exception {
        Files.writeString(dir.toPath().resolve("a"), "x");
        Path key = Files.writeString(personal.toPath().resolve("key"), "x");
        assertThat(FormFiles.unasked(dir, found("a", key.toString(), "a"), SHOP)).extracting(f -> f.part().value)
                .containsExactly(key.toString(), "a", "a");
    }

    @Test
    @DisplayName("a folder named ~ in the project is not the home folder")
    void aFolderNamedTilde() {
        assertThat(FormFiles.written(new File(dir, "~/k.txt"), dir)).isEqualTo("./~/k.txt");
        assertThat(FormFiles.path("./~/k.txt", dir).normalize()).isEqualTo(new File(dir, "~/k.txt").toPath());
    }

    @Test
    @DisplayName("a file that is the whole body goes by the request's name: found, asked about, refused and swapped like a row's")
    void wholeBody() throws Exception {
        Files.writeString(dir.toPath().resolve("a.png"), "x");
        Request r = new Request();
        r.name = "Avatar";
        r.method = "PUT";
        FormBody.useFile(r, "a.png");
        List<FormFiles.One> files = FormFiles.find(r, dir).files();
        assertThat(FormFiles.question(new FormFiles.Ask(SHOP, files))).contains("\"Avatar\": " + files.get(0).real());
        assertThat(FormFiles.unasked(dir, files, SHOP)).hasSize(1);
        FormFiles.allow(dir, found("a.png"), SHOP);
        assertThat(FormFiles.unasked(dir, files, SHOP)).as("the same file to the same address, however it goes").isEmpty();
        assertThat(FormFiles.attach(r, dir, files)).isNull();
        assertThat(r.bodyFile.onDisk).isEqualTo(files.get(0).real());
        r.bodyFile.value = "b.png";
        assertThat(FormFiles.find(r, dir).refusal())
                .isEqualTo("Not sent — the file for \"Avatar\" is not on this machine: b.png");
        Files.writeString(dir.toPath().resolve("b.png"), "x");
        assertThat(FormFiles.attach(r, dir, files)).contains("leads to another file than a moment ago");
        r.bodyFile.value = " ";
        assertThat(FormFiles.find(r, dir).refusal())
                .isEqualTo("Not sent — the body is a file, and none is chosen. Choose one on the Body tab.");
        r.method = "GET";
        assertThat(FormFiles.find(r, dir).refusal()).as("no file is chosen, so none stays behind").isNull();
        assertThat(FormFiles.find(r, dir).files()).isEmpty();
        r.bodyFile.value = "b.png";
        assertThat(FormFiles.find(r, dir).refusal()).startsWith("Not sent — the body is a file, and a request with GET goes out without one.");
        r.sendsFile = false;
        assertThat(FormFiles.find(r, dir).refusal()).isNull();
    }
}
