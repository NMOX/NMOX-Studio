package org.nmox.studio.web3.ui;

import java.awt.Component;
import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.JCheckBox;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.web3.io.RpcSecrets;
import org.nmox.studio.web3.io.Web3WorkspaceIO;
import org.nmox.studio.web3.model.Network;
import org.openide.NotifyDescriptor;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A network is added and removed with its address where it belongs: one that
 * holds a key is in the keychain and never in the file a team shares. The
 * keychain here is the product's own store in memory.
 */
class NetworksWindowTest {

    /** Port 1 answers nobody, so no probe reaches anything. */
    private static final String ADDRESS = "http://127.0.0.1:1/v2/A-KEY-IN-THE-ADDRESS";

    @TempDir
    File dir;
    private StudioFixture studio;

    @BeforeEach
    void open() throws Exception {
        Field usable = RpcSecrets.class.getDeclaredField("keyringUsable");
        usable.setAccessible(true);
        usable.set(null, false);
        RpcSecrets.delete(dir, "Gateway");
        studio = new StudioFixture(dir);
    }

    @AfterEach
    void close() throws Exception {
        studio.close();
        RpcSecrets.delete(dir, "Gateway");
    }

    private void add(String name, String chain, boolean secret) throws Exception {
        studio.person.then(form(c -> {
            StudioFixture.input(c, "Network name").setText(name);
            StudioFixture.input(c, "RPC URL").setText(ADDRESS);
            StudioFixture.input(c, "Chain id").setText(chain);
            StudioFixture.all(c, JCheckBox.class).get(0).setSelected(secret);
        }));
        studio.press(studio.window, "Add Network\u2026");
        studio.settle();
        StudioFixture.flushSaves();
    }

    private static java.util.function.Function<NotifyDescriptor, Object> form(Consumer<Component> filled) {
        return asked -> {
            filled.accept((Component) asked.getMessage());
            return NotifyDescriptor.OK_OPTION;
        };
    }

    private void remove(Object answer) throws Exception {
        studio.person.then(answer);
        studio.press(studio.window, "Remove Network\u2026");
        studio.settle();
        StudioFixture.flushSaves();
    }

    private String file() throws Exception {
        return Files.readString(dir.toPath().resolve(Web3WorkspaceIO.FILENAME));
    }

    private boolean kept() {
        char[] read = RpcSecrets.read(dir, "Gateway");
        return read != null && Arrays.equals(read, ADDRESS.toCharArray());
    }

    @Test
    @DisplayName("an address that holds a key goes to the keychain and not to the file; removing the network, after a yes, takes it from both")
    void aSecretNetwork() throws Exception {
        add("Gateway", "11155111", true);
        assertThat(file()).contains("Gateway").doesNotContain("A-KEY-IN-THE-ADDRESS").doesNotContain("127.0.0.1:1");
        assertThat(kept()).isTrue();
        assertThat(studio.window.selectedNetwork().name()).isEqualTo("Gateway");

        remove(NotifyDescriptor.NO_OPTION);
        assertThat(file()).contains("Gateway");
        assertThat(kept()).isTrue();
        assertThat(studio.person.question(1)).contains("Gateway").containsIgnoringCase("keychain").doesNotContain("A-KEY");
        assertThat(studio.person.asked.get(1).getDefaultValue()).as("Enter is a no").isEqualTo(NotifyDescriptor.NO_OPTION);

        remove(NotifyDescriptor.YES_OPTION);
        assertThat(file()).doesNotContain("Gateway");
        assertThat(RpcSecrets.read(dir, "Gateway") == null).as("the key went with it").isTrue();
        assertThat(studio.window.selectedNetwork()).isEqualTo(Web3StudioTopComponent.LOCAL_ANVIL);
    }

    @Test
    @DisplayName("a network whose address is a secret is connected to only once that address is kept, never at an older one of its name")
    void probedAtWhatWasTyped() throws Exception {
        RpcSecrets.save(dir, "Gateway", "http://127.0.0.1:1/OLDER".toCharArray());
        studio.person.then(form(c -> {
            StudioFixture.input(c, "Network name").setText("Gateway");
            StudioFixture.input(c, "RPC URL").setText(ADDRESS);
            StudioFixture.input(c, "Chain id").setText("1");
            StudioFixture.all(c, JCheckBox.class).get(0).setSelected(true);
        }));
        Runnable go = studio.holdLane();
        studio.press(studio.window, "Add Network\u2026");
        assertThat(studio.window.selectedNetwork()).as("its address is not kept yet")
                .isEqualTo(Web3StudioTopComponent.LOCAL_ANVIL);
        go.run();
        studio.settle();
        assertThat(studio.window.selectedNetwork().name()).isEqualTo("Gateway");
        assertThat(kept()).isTrue();
        Field url = org.nmox.studio.web3.engine.JsonRpcClient.class.getDeclaredField("url");
        url.setAccessible(true);
        assertThat(ADDRESS.equals(url.get(studio.window.client))).as("connected to what was typed").isTrue();
    }

    @Test
    @DisplayName("an address with nothing secret stays in the file, and its removal says nothing of a keychain")
    void aPlainNetwork() throws Exception {
        add("Gateway", "1", false);
        assertThat(Web3WorkspaceIO.load(dir).networks()).containsExactly(new Network("Gateway", 1, false, ADDRESS));
        assertThat(RpcSecrets.read(dir, "Gateway") == null).isTrue();
        remove(NotifyDescriptor.YES_OPTION);
        assertThat(studio.person.question(1)).doesNotContainIgnoringCase("keychain");
        assertThat(Web3WorkspaceIO.load(dir).networks()).isEqualTo(List.of());
    }

    @Test
    @DisplayName("the built-in chain is not removed, and a name in use, in any case, is not taken twice")
    void refusals() throws Exception {
        studio.press(studio.window, "Remove Network\u2026");
        assertThat(studio.person.asked).isEmpty();
        assertThat(studio.status()).isNotEmpty();
        assertThat(studio.window.selectedNetwork()).isEqualTo(Web3StudioTopComponent.LOCAL_ANVIL);

        add("Gateway", "1", false);
        studio.person.then(form(c -> {
            StudioFixture.input(c, "Network name").setText("GATEWAY");
            StudioFixture.input(c, "Chain id").setText("1");
        })).then(NotifyDescriptor.OK_OPTION).then(NotifyDescriptor.CANCEL_OPTION);
        studio.press(studio.window, "Add Network\u2026");
        assertThat(studio.person.question(2)).contains("already exists");
        StudioFixture.flushSaves();
        assertThat(Web3WorkspaceIO.load(dir).networks()).hasSize(1);
    }
}
