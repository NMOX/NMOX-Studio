package org.nmox.studio.apiclient.ui;

import java.awt.Component;
import java.awt.Container;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.stream.Stream;
import javax.swing.JTextArea;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.nmox.studio.apiclient.api.HttpLibrary;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Collection;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.openide.NotifyDescriptor;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Import&hellip; and Export after the chooser has closed: each kind of file goes
 * through its own reader into the window, a file that is something else is
 * told and changes nothing, and an export carries no credential.
 */
class ImportFromAFileWindowTest {

    @TempDir Path personal;
    @TempDir File dir;
    @TempDir Path chosen;
    private SecretWindowFixture fx;
    private ApiClientTopComponent window;

    @BeforeEach
    void open() throws Exception {
        fx = new SecretWindowFixture(personal);
        fx.workspaceOnDisk(dir, "/pets");
        window = fx.loaded(dir);
    }

    @AfterEach
    void close() {
        fx.close();
    }

    private static Arguments of(String kind, BiConsumer<ImportExport, File> door, String text, String collection,
            String url) {
        return Arguments.of(kind, door, text, collection, url);
    }

    static Stream<Arguments> kinds() {
        return Stream.of(
                of(".http", ImportExport::importHttpFrom, "### Mine\nGET https://one.example/x\n",
                        "chosen.file", "https://one.example/x"),
                of("OpenAPI", ImportExport::importOpenApiFrom, """
                        {"openapi":"3.0.3","info":{"title":"Shop"},"servers":[{"url":"https://two.example"}],
                         "paths":{"/pets":{"get":{"summary":"List"}}}}""", "Shop", "{{baseUrl}}/pets"),
                of("Postman", ImportExport::importPostmanFrom, """
                        {"info":{"name":"Sent","schema":"https://schema.getpostman.com/json/collection/v2.1.0/collection.json"},
                         "item":[{"name":"A","request":{"method":"GET","url":"https://three.example/x"}}]}""",
                        "Sent", "https://three.example/x"),
                of("Insomnia", ImportExport::importInsomniaFrom, """
                        {"_type":"export","__export_format":4,"resources":[
                         {"_type":"workspace","_id":"wrk_1","name":"Slept"},
                         {"_type":"request","_id":"r","parentId":"wrk_1","name":"A","method":"GET",
                          "url":"https://four.example/x"}]}""", "Slept", "https://four.example/x"),
                of("HAR", ImportExport::importHarFrom, """
                        {"log":{"version":"1.2","entries":[{"request":{"method":"GET",
                         "url":"https://five.example/x","headers":[],"queryString":[]}}]}}""",
                        "chosen.file", "https://five.example/x"));
    }

    private File file(String text) throws Exception {
        return Files.writeString(chosen.resolve("chosen.file"), text, StandardCharsets.UTF_8).toFile();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("kinds")
    @DisplayName("each kind of file becomes a collection beside the ones that are there, its first request is shown, and it is saved")
    void eachKindLands(String kind, BiConsumer<ImportExport, File> door, String text, String collection, String url)
            throws Exception {
        File file = file(text);
        new Person().does(() -> door.accept(window.importExport, file));
        fx.save(window);

        assertThat(window.workspace.collections).extracting(c -> c.name).containsExactly("Pets", collection);
        Request first = window.workspace.collections.get(1).requests.get(0);
        assertThat(first.url).isEqualTo(url);
        assertThat(window.current).as("what the editor shows").isSameAs(first);
        assertThat(Files.readString(SecretWindowFixture.file(dir), StandardCharsets.UTF_8)).contains(collection);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("kinds")
    @DisplayName("a file that is none of its kind, and one that is gone, are told in a message, and nothing is changed")
    void anotherFileIsTold(String kind, BiConsumer<ImportExport, File> door, String text, String collection, String url)
            throws Exception {
        File other = file("# nothing to be found here\n");
        Person person = new Person().reads();
        person.does(() -> door.accept(window.importExport, other));
        assertThat(person.read.get(0)).isNotBlank();

        File gone = chosen.resolve("gone.file").toFile();
        Person again = new Person().reads();
        again.does(() -> door.accept(window.importExport, gone));
        assertThat(again.read.get(0)).contains("gone.file");
        assertThat(window.workspace.collections).extracting(c -> c.name).containsExactly("Pets");
    }

    @Test
    @DisplayName("a Postman environment becomes an environment, not a collection")
    void anEnvironment() throws Exception {
        File file = file("""
                {"name":"Staging","values":[{"key":"host","value":"https://staging.example","enabled":true}]}""");
        new Person().does(() -> window.importExport.importPostmanEnvFrom(file));
        fx.settle(window);
        assertThat(window.workspace.collections).hasSize(1);
        assertThat(window.workspace.active().name).isEqualTo("Staging");
        assertThat(window.workspace.active().variables).containsEntry("host", "https://staging.example");
    }

    /** Pastes the text into the curl form and presses OK. */
    private static Object pastes(NotifyDescriptor form, String text) {
        area((Container) form.getMessage()).setText(text);
        return NotifyDescriptor.OK_OPTION;
    }

    private static JTextArea area(Container in) {
        for (Component c : in.getComponents()) {
            if (c instanceof JTextArea area) {
                return area;
            }
            JTextArea inner = c instanceof Container more ? area(more) : null;
            if (inner != null) {
                return inner;
            }
        }
        return null;
    }

    @Test
    @DisplayName("a pasted curl command joins the selected collection; without any collection it makes one; other text is told")
    void curl() throws Exception {
        var menu = window.importExport.importMenu(List.of());
        String item = Bundle.ApiClientTopComponent_importCurlItem();
        new Person().then(d -> pastes(d, "curl -X POST https://api.example/things -d a=1"))
                .does(() -> Person.press(menu, item));
        assertThat(window.workspace.collections.get(0).requests).hasSize(2);
        Request made = window.workspace.collections.get(0).requests.get(1);
        assertThat(made.method + " " + made.url).isEqualTo("POST https://api.example/things");
        assertThat(window.current).isSameAs(made);

        Person person = new Person().then(d -> pastes(d, "wget https://api.example")).reads();
        person.does(() -> Person.press(menu, item));
        assertThat(person.read.get(1)).contains("curl");
        assertThat(window.workspace.collections.get(0).requests).hasSize(2);

        fx.onEdt(window, () -> {
            window.workspace.collections.clear();
            window.collections.rebuildTree();
        });
        new Person().then(d -> pastes(d, "curl https://api.example/first")).does(() -> Person.press(menu, item));
        assertThat(window.workspace.collections).hasSize(1);
        assertThat(window.workspace.collections.get(0).requests).extracting(r -> r.url)
                .containsExactly("https://api.example/first");
        fx.save(window);
    }

    @Test
    @DisplayName("a file of the person's own library is an item of the menu, and is imported as any .http file is")
    void theLibrary() throws Exception {
        File file = file("### Mine\nGET https://one.example/x\n");
        var menu = window.importExport.importMenu(List.of(new HttpLibrary.Entry("<html>billing", file)));
        var item = Person.item(menu, "billing");
        assertThat(item.getText()).as("a file's name is not markup").doesNotStartWith("<html>");
        new Person().does(() -> item.doClick(0));
        assertThat(window.workspace.collections).extracting(c -> c.name).containsExactly("Pets", "chosen.file");
        fx.save(window);
    }

    @Test
    @DisplayName("an export writes the requests and leaves the token out; the name gets its ending; a folder that is gone is told")
    void export() throws Exception {
        Collection pets = window.workspace.collections.get(0);
        fx.onEdt(window, () -> {
            pets.requests.get(0).authType = AuthType.BEARER;
            pets.requests.get(0).authToken = SecretWindowFixture.MARKER;
        });
        new Person().does(() -> window.importExport.exportTo(pets, chosen.resolve("pets").toFile()));
        String written = Files.readString(chosen.resolve("pets.http"), StandardCharsets.UTF_8);
        assertThat(written).contains("/pets?key={{api_key}}");
        assertThat(written.contains(SecretWindowFixture.MARKER)).as("the token is in the file").isFalse();
        assertThat(window.statusLabel.getText()).contains("pets.http");

        Person person = new Person().reads();
        person.does(() -> window.importExport.exportTo(pets, chosen.resolve("no/such/pets.rest").toFile()));
        assertThat(person.read.get(0)).contains("pets.rest");
    }

    @Test
    @DisplayName("with no request to write, Export says so and asks for no file")
    void nothingToExport() throws Exception {
        fx.onEdt(window, () -> window.workspace.collections.get(0).requests.clear());
        var menu = window.importExport.importMenu(List.of());
        // a chooser cannot open here: one that is asked for throws
        new Person().does(() -> Person.press(menu, Bundle.ApiClientTopComponent_exportHttpItem()));
        assertThat(window.statusLabel.getText()).isEqualTo(Bundle.ApiClientTopComponent_nothingToExport());
    }
}
