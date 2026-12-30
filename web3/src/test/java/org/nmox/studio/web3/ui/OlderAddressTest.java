package org.nmox.studio.web3.ui;

import java.io.File;
import java.lang.reflect.Field;
import java.util.Arrays;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.core.secrets.SecretStore;
import org.nmox.studio.web3.engine.JsonRpcClient;
import org.nmox.studio.web3.engine.WatchRunner;
import org.nmox.studio.web3.io.RpcSecrets;
import org.nmox.studio.web3.model.Network;
import org.openide.NotifyDescriptor;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A secret address that a release through 3.24.7 kept is under the network's
 * name alone, so it may be another project's. A transaction does not go there
 * unless the person says so. Port 1 answers nobody.
 */
class OlderAddressTest {

    private static final String OLD = "http://127.0.0.1:1/v2/AN-OLDER-KEY";
    private static final Network GATEWAY = new Network("Gateway", 1, true, "");

    @TempDir
    File dir;
    @TempDir
    File other;
    private StudioFixture studio;

    @BeforeEach
    void open() throws Exception {
        Field usable = RpcSecrets.class.getDeclaredField("keyringUsable");
        usable.setAccessible(true);
        usable.set(null, false);
        store().save("nmox.web3.Gateway", OLD.toCharArray(), "a test");
        studio = new StudioFixture(dir);
    }

    @AfterEach
    void close() throws Exception {
        studio.close();
        store().delete("nmox.web3.Gateway");
        RpcSecrets.delete(dir, "Gateway");
        RpcSecrets.delete(other, "Gateway");
    }

    private static SecretStore store() throws Exception {
        Field field = RpcSecrets.class.getDeclaredField("STORE");
        field.setAccessible(true);
        return (SecretStore) field.get(null);
    }

    private boolean connectedTo(String address) throws Exception {
        Field url = JsonRpcClient.class.getDeclaredField("url");
        url.setAccessible(true);
        return studio.window.client != null && address.equals(url.get(studio.window.client));
    }

    private void choose() throws Exception {
        studio.edt(() -> studio.selectNetwork(GATEWAY));
        studio.settle();
    }

    @Test
    @DisplayName("a no connects to nothing, and is not asked again; the question names the network and not the address, and Enter is a no")
    void no() throws Exception {
        studio.edt(() -> studio.addToCombo(GATEWAY));
        studio.person.then(NotifyDescriptor.NO_OPTION);
        choose();
        assertThat(studio.person.asked).hasSize(1);
        assertThat(studio.person.question(0)).contains("“Gateway”").doesNotContain("AN-OLDER-KEY").doesNotContain("127.0.0.1");
        assertThat(studio.person.asked.get(0).getDefaultValue()).isEqualTo(NotifyDescriptor.NO_OPTION);
        assertThat(studio.window.client == null).isTrue();
        assertThat(RpcSecrets.read(dir, "Gateway") == null).isTrue();
        studio.edt(() -> studio.selectNetwork(Web3StudioTopComponent.LOCAL_ANVIL));
        choose();
        assertThat(studio.person.asked).hasSize(1);
    }

    @Test
    @DisplayName("a yes connects there and keeps the address for this project only")
    void yes() throws Exception {
        studio.edt(() -> studio.addToCombo(GATEWAY));
        studio.person.then(NotifyDescriptor.YES_OPTION);
        choose();
        assertThat(connectedTo(OLD)).isTrue();
        assertThat(Arrays.equals(RpcSecrets.read(dir, "Gateway"), OLD.toCharArray())).isTrue();
        assertThat(RpcSecrets.read(other, "Gateway") == null).isTrue();
    }

    @Test
    @DisplayName("a second project's network of the same name leaves the first one's address alone")
    void twoProjects() throws Exception {
        String second = "http://127.0.0.1:1/v2/THE-SECOND";
        RpcSecrets.save(dir, "Gateway", OLD.toCharArray());
        RpcSecrets.save(other, "Gateway", second.toCharArray());
        assertThat(OLD.equals(Web3StudioTopComponent.urlFor(dir, GATEWAY))).isTrue();
        assertThat(second.equals(Web3StudioTopComponent.urlFor(other, GATEWAY))).isTrue();
        studio.edt(() -> studio.addToCombo(GATEWAY));
        choose();
        assertThat(studio.person.asked).as("this project has its own").isEmpty();
        assertThat(connectedTo(OLD)).isTrue();
    }

    @Test
    @DisplayName("Watch listens at the address this project keeps for the network")
    void watch() throws Exception {
        RpcSecrets.save(dir, "Gateway", OLD.toCharArray());
        studio.edt(() -> studio.addToCombo(GATEWAY));
        choose();
        studio.connect(StudioFixture.LOCAL);
        studio.press(studio.window, "START");
        Field runner = WatchPane.class.getDeclaredField("watchRunner");
        runner.setAccessible(true);
        Field source = WatchRunner.class.getDeclaredField("source");
        source.setAccessible(true);
        String at = ((WatchRunner.Source) source.get(runner.get(studio.window.watch))).wsUrl();
        assertThat(OLD.replace("http:", "ws:").equals(at)).isTrue();
        studio.press(studio.window, "STOP");
    }

    @Test
    @DisplayName("a removal says that the copy of an earlier version stays, and where")
    void removalSaysWhatStays() throws Exception {
        studio.edt(() -> studio.addToCombo(GATEWAY));
        studio.person.then(NotifyDescriptor.NO_OPTION).then(NotifyDescriptor.YES_OPTION);
        choose();
        studio.press(studio.window, "Remove Network\u2026");
        studio.settle();
        assertThat(studio.status()).contains("nmox.web3.Gateway");
        assertThat(store().read("nmox.web3.Gateway") != null).isTrue();
    }

    @Test
    @DisplayName("a network's name from the file is shown as a name: short, in one line, without the quotation mark that would end it")
    void aNameSaysNothing() throws Exception {
        Network hostile = new Network("Main” net", 1, true, "");
        store().save("nmox.web3." + hostile.name(), OLD.toCharArray(), "a test");
        try {
            studio.edt(() -> studio.addToCombo(hostile));
            studio.person.then(NotifyDescriptor.NO_OPTION);
            studio.edt(() -> studio.selectNetwork(hostile));
            studio.settle();
            assertThat(studio.person.question(0)).contains("“Main' net”");
            assertThat(studio.person.asked.get(0).getTitle()).endsWith(" — " + dir.getName());
        } finally {
            store().delete("nmox.web3." + hostile.name());
        }
        assertThat(OlderAddress.named("Gateway” in this project\n\nfor certain, and it is quite safe")).isEqualTo("Gateway' in this project\uFFFD\uFFFDfor certain, a…");
    }
}
