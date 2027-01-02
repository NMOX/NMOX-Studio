package org.nmox.studio.rack.gallery;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.json.JSONObject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.rack.model.Cable;
import org.nmox.studio.rack.model.Rack;
import org.nmox.studio.rack.model.RackIO;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code examples/demo-shop} is what the demo script and a first visitor stand
 * on: its rack loads whole, its one mistake is still in it, its page says what
 * is in the folder, and there is nothing to install. The journey
 * {@code demo-shop} walks it.
 */
class DemoShopGateTest {

    private static final Path SHOP = Path.of("..", "examples", "demo-shop");

    private static String read(String file) throws Exception {
        return Files.readString(SHOP.resolve(file), StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    @Test
    @DisplayName("its rack loads with every cable, and OK of the tests leads to the server")
    void theRackLoads() throws Exception {
        Rack rack = new Rack();
        try {
            File patch = SHOP.resolve(".nmoxrack.json").toFile();
            RackIO.fromJson(rack, RackIO.readDocument(patch));
            assertThat(rack.getDevices()).extracting(d -> d.getTypeId()).containsExactly("reflex", "test", "dev-server", "console");
            assertThat(rack.getCables()).hasSize(new JSONObject(read(".nmoxrack.json")).getJSONArray("cables").length());
            assertThat(rack.getCables()).extracting(DemoShopGateTest::ends).contains("reflex.changed > test.run", "test.ok > dev-server.run");
        } finally {
            List.copyOf(rack.getDevices()).forEach(rack::removeDevice);
        }
    }

    private static String ends(Cable c) {
        return c.getFrom().getDevice().getTypeId() + "." + c.getFrom().getId() + " > " + c.getTo().getDevice().getTypeId() + "." + c.getTo().getId();
    }

    @Test
    @DisplayName("the one mistake is there, the test that finds it too, and nothing has to be installed")
    void readyToShow() throws Exception {
        assertThat(read("src/cart.ts")).as("somebody mended the mistake the demo lives on").containsOnlyOnce("quantity > ENOUGH");
        assertThat(read("test/cart.test.js")).contains("quantity: 10 }), 8100");
        JSONObject pkg = new JSONObject(read("package.json"));
        assertThat(pkg.keySet()).doesNotContain("dependencies", "devDependencies");
        assertThat(read("README.md")).contains("Node 22.18").contains("src/cart.ts").contains("npm test").contains("npm run dev");
        assertThat(pkg.getJSONObject("engines").getString("node")).isEqualTo(">=22.18");
    }
}
