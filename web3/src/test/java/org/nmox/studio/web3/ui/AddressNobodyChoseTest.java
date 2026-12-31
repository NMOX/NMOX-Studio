package org.nmox.studio.web3.ui;

import com.sun.net.httpserver.HttpServer;
import java.io.File;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.core.spi.TrustGate;
import org.nmox.studio.web3.io.Web3WorkspaceIO;
import org.nmox.studio.web3.model.Network;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A project's file names networks, and showing the project is not a reason to
 * call them: the address is its author's, who would learn that the project was
 * opened, and from where. What counts is whether the address was asked, so the
 * address here is a server that counts.
 */
class AddressNobodyChoseTest {

    /** Port 1 answers nobody. */
    private static final Network OWN = new Network("Sepolia", 11155111, false, "http://127.0.0.1:1/own");

    @TempDir
    Path root;
    private File ours;
    private File theirs;
    private HttpServer server;
    private final AtomicInteger asked = new AtomicInteger();
    private volatile boolean trusted;
    private StudioFixture studio;

    @BeforeEach
    void open() throws Exception {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        server.createContext("/", exchange -> {
            asked.incrementAndGet();
            exchange.getRequestBody().readAllBytes();
            byte[] answer = "{\"jsonrpc\":\"2.0\",\"id\":1,\"result\":\"0x1\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, answer.length);
            exchange.getResponseBody().write(answer);
            exchange.close();
        });
        server.start();
        ours = Files.createDirectory(root.resolve("ours")).toFile();
        theirs = Files.createDirectory(root.resolve("theirs")).toFile();
        names(ours, OWN);
        studio = new StudioFixture(ours);
        studio.provide(new TrustGate() {
            @Override
            public boolean requestTrust(File dir) {
                throw new AssertionError("showing a project asks nothing");
            }

            @Override
            public boolean mayStart(File folder) {
                return trusted;
            }
        });
    }

    @AfterEach
    void close() throws Exception {
        studio.close();
        server.stop(0);
    }

    private Network at(String name) {
        return new Network(name, 11155111, false, "http://127.0.0.1:" + server.getAddress().getPort() + "/theirs");
    }

    private static void names(File dir, Network network) throws Exception {
        Web3WorkspaceIO.save(dir, new Web3WorkspaceIO.Workspace(List.of(network), List.of(), List.of()));
    }

    private void show(File dir) throws Exception {
        studio.aim.at = dir;
        studio.bind(dir);
    }

    @Test
    @DisplayName("a project's network called like the built-in one is not taken for it, trusted or not")
    void theBuiltInName() throws Exception {
        names(theirs, at(Web3StudioTopComponent.LOCAL_ANVIL.name()));
        for (boolean yes : new boolean[]{false, true}) {
            trusted = yes;
            show(theirs);
            assertThat(asked).as("trusted: " + yes).hasValue(0);
            assertThat(studio.window.selectedNetwork()).isEqualTo(Web3StudioTopComponent.LOCAL_ANVIL);
        }
    }

    @Test
    @DisplayName("a network called like the one last used, at another address, is called only once the folder is trusted")
    void theSameNameElsewhere() throws Exception {
        names(theirs, at("Sepolia"));
        studio.edt(() -> studio.selectNetwork(OWN));
        show(theirs);
        assertThat(asked).hasValue(0);
        assertThat(studio.window.selectedNetwork()).isEqualTo(Web3StudioTopComponent.LOCAL_ANVIL);

        show(ours);
        studio.edt(() -> studio.selectNetwork(OWN));
        trusted = true;
        show(theirs);
        assertThat(studio.window.selectedNetwork()).isEqualTo(at("Sepolia"));
        assertThat(asked.get()).as("the server hears a call").isPositive();
    }

    @Test
    @DisplayName("an address that a pull changed under the network in use is not called in a folder without trust")
    void thePulledAddress() throws Exception {
        studio.edt(() -> studio.selectNetwork(OWN));
        names(ours, at("Sepolia"));
        show(ours);
        assertThat(asked).hasValue(0);
    }

    @Test
    @DisplayName("the same network at the same address stays selected, and one a person picks is called, trust or not")
    void whatAPersonChose() throws Exception {
        names(theirs, OWN);
        studio.edt(() -> studio.selectNetwork(OWN));
        show(theirs);
        assertThat(studio.window.selectedNetwork()).isEqualTo(OWN);

        names(theirs, at("Sepolia"));
        show(theirs);
        assertThat(asked).hasValue(0);
        studio.edt(() -> studio.selectNetwork(at("Sepolia")));
        studio.settle();
        assertThat(asked.get()).isPositive();
    }
}
