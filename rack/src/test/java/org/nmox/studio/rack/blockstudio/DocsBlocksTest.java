package org.nmox.studio.rack.blockstudio;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import org.json.JSONObject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.core.util.DocsFixtures;

import static org.assertj.core.api.Assertions.assertThat;

/** Block Studio's picture shows a component that is whole, in the words of the language being painted. */
class DocsBlocksTest {

    private static final Path FIXTURES = Path.of("../docs/i18n/forge-fixtures.json");

    @Test
    @DisplayName("in every language the component is valid, has a state and an event, and its code says the shop's words")
    void theComponentIsWhole(@TempDir File home) throws Exception {
        // the scene takes the fixtures' text, as the forge's script hands over the file's name
        String fixtures = Files.readString(FIXTURES);
        for (String lang : new JSONObject(fixtures).keySet()) {
            if (lang.startsWith("_")) {
                continue;
            }
            String order = DocsFixtures.text(fixtures, lang, "page", "order");
            BlockDoc doc = DocsBlocks.component(order, DocsFixtures.text(fixtures, lang, "page", "heading"));
            assertThat(BlockCodegen.validate(doc)).as(lang).isEmpty();
            assertThat(doc.preorder()).extracting(Block::kind)
                    .contains(BlockKind.STATE, BlockKind.ON_EVENT, BlockKind.SET_STATE, BlockKind.DISPATCH);
            assertThat(BlockCodegen.generate(doc).code()).as(lang)
                    .contains("customElements.define('order-button'").contains(order + ": ${this.#bags}");
        }
    }

    @Test
    @DisplayName("the studio's own reader finds it, in the folder of a real project")
    void stagedInTheShop(@TempDir File home) throws Exception {
        File dir = new DocsBlocks().stage(home, Files.readString(FIXTURES), "en");
        assertThat(dir).isEqualTo(DocsFixtures.projectDir(home));
        assertThat(new File(dir, "package.json")).as("the tree beside it names its manifest").isFile();
        assertThat(BlockIO.load(dir).activeDoc().root().param("tag")).isEqualTo("order-button");
    }
}
