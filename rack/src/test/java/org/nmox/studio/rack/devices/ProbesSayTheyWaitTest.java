package org.nmox.studio.rack.devices;

import java.awt.Component;
import java.awt.Container;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.rack.model.Rack;
import org.nmox.studio.rack.model.RackDevice;
import org.nmox.studio.rack.ui.controls.LcdDisplay;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Refusals speak: a probe that waits for Workspace Trust is read on the
 * faceplate, not only in an exit code (3.14.0).
 *
 * <p>Before, a version read-out said "checking…" and the git device said
 * "NO REPO". With the probe gated, the first would have said "checking…"
 * for ever and the second would have denied a repository that is there.
 */
class ProbesSayTheyWaitTest {

    @TempDir
    Path tmp;

    private Predicate<File> trustedBefore;
    private Predicate<File> gitTrustedBefore;

    @BeforeEach
    void keep() {
        trustedBefore = CommandProbe.trusted;
        gitTrustedBefore = CommandProbe.gitTrusted;
    }

    @AfterEach
    void restore() {
        CommandProbe.trusted = trustedBefore;
        CommandProbe.gitTrusted = gitTrustedBefore;
    }

    private static void lcds(Component c, List<String> into) {
        if (c instanceof LcdDisplay lcd) {
            into.add(lcd.getText());
        }
        if (c instanceof Container box) {
            for (Component child : box.getComponents()) {
                lcds(child, into);
            }
        }
    }

    /** Every LCD's text, once the probes' threads and the EDT have settled on {@code wanted} or the time is up. */
    private static List<String> faceplate(RackDevice device, String wanted) throws Exception {
        List<String> texts = new ArrayList<>();
        long until = System.currentTimeMillis() + 20_000;
        do {
            texts.clear();
            java.awt.EventQueue.invokeAndWait(() -> lcds(device, texts));
            if (texts.stream().anyMatch(t -> t.contains(wanted))) {
                break;
            }
            Thread.sleep(50);
        } while (System.currentTimeMillis() < until);
        return texts;
    }

    private Path viteProject() throws Exception {
        Path dir = Files.createDirectory(tmp.resolve("clone"));
        Files.writeString(dir.resolve("package.json"),
                "{\"name\":\"clone\",\"devDependencies\":{\"vite\":\"^7.0.0\"}}");
        return dir;
    }

    @Test
    @DisplayName("a version read-out in a folder nobody trusted says it waits for trust, not that it is checking")
    void aVersionReadOutSaysItWaits() throws Exception {
        Path dir = viteProject();
        CommandProbe.trusted = d -> false;
        Rack rack = new Rack();
        rack.setProjectDir(dir.toFile());
        ViteDevice vite = new ViteDevice();
        try {
            rack.addDevice(vite);

            assertThat(faceplate(vite, CommandProbe.WAITS_FOR_TRUST))
                    .anySatisfy(text -> assertThat(text).startsWith("vite 7.0.0").endsWith(CommandProbe.WAITS_FOR_TRUST))
                    .noneSatisfy(text -> assertThat(text).contains("checking"));
        } finally {
            rack.shutdown();
        }
    }

    private Path rustProject(String crate) throws Exception {
        Path dir = Files.createDirectory(tmp.resolve("chain-" + crate));
        Files.writeString(dir.resolve("Cargo.toml"),
                "[package]\nname = \"clone\"\nversion = \"0.1.0\"\n\n[dependencies]\n" + crate + " = \"1\"\n");
        Files.writeString(dir.resolve("Cargo.lock"),
                "version = 3\n\n[[package]]\nname = \"" + crate + "\"\nversion = \"1.2.3\"\n");
        return dir;
    }

    @Test
    @DisplayName("ANCHOR and STELLAR say they wait too, and say it first: a bare ? read as 'could not find out'")
    void theChainDevicesSayTheyWait() throws Exception {
        CommandProbe.trusted = d -> false;
        Object[][] cases = {{"anchor-lang", new AnchorDevice()}, {"soroban-sdk", new StellarDevice()}};
        for (Object[] c : cases) {
            String crate = (String) c[0];
            RackDevice device = (RackDevice) c[1];
            Rack rack = new Rack();
            rack.setProjectDir(rustProject(crate).toFile());
            try {
                rack.addDevice(device);

                assertThat(faceplate(device, CommandProbe.WAITS_FOR_TRUST)).as(crate)
                        .contains(CommandProbe.WAITS_FOR_TRUST + " \u00b7 " + crate + " 1.2.3")
                        .noneSatisfy(text -> assertThat(text).contains("?"));
            } finally {
                rack.shutdown();
            }
        }
    }

    @Test
    @DisplayName("ANCHOR keeps its ? where nothing waits: a probe that ran and found nothing is not waiting for trust")
    void aProbeThatRanDoesNotSayItWaits() throws Exception {
        CommandProbe.trusted = d -> true;
        Rack rack = new Rack();
        // no Cargo.lock entry: the version cluster stays dark and no probe is owed
        rack.setProjectDir(Files.createDirectory(tmp.resolve("empty")).toFile());
        AnchorDevice anchor = new AnchorDevice();
        try {
            rack.addDevice(anchor);

            assertThat(faceplate(anchor, "anchor-lang ? \u2192 ?")).contains("anchor-lang ? \u2192 ?");
        } finally {
            rack.shutdown();
        }
    }

    @Test
    @DisplayName("the git device in a repository nobody trusted says it waits, not that there is no repository")
    void theGitDeviceSaysItWaits() throws Exception {
        org.nmox.studio.rack.service.WorkspaceTrust.clearForTest(); // nobody trusted this folder
        Path dir = Files.createDirectory(tmp.resolve("repo"));
        Files.createDirectory(dir.resolve(".git"));
        CommandProbe.gitTrusted = d -> false;
        Rack rack = new Rack();
        rack.setProjectDir(dir.toFile());
        GitDevice git = new GitDevice();
        try {
            rack.addDevice(git);

            assertThat(faceplate(git, "WAITS FOR TRUST")).contains("WAITS FOR TRUST").doesNotContain("NO REPO");
        } finally {
            rack.shutdown();
        }
    }

    @Test
    @DisplayName("when the grant arrives and the project is announced again, the probe that waited runs")
    void theProbeRunsOnceTrusted() throws Exception {
        org.nmox.studio.rack.service.WorkspaceTrust.clearForTest(); // nobody trusted this folder
        Path dir = Files.createDirectory(tmp.resolve("repo"));
        Files.createDirectory(dir.resolve(".git"));
        CommandProbe.gitTrusted = d -> false;
        Rack rack = new Rack();
        rack.setProjectDir(dir.toFile());
        GitDevice git = new GitDevice();
        try {
            rack.addDevice(git);
            assertThat(faceplate(git, "WAITS FOR TRUST")).contains("WAITS FOR TRUST");

            org.nmox.studio.rack.service.WorkspaceTrust.trust(dir.toFile());
            CommandProbe.gitTrusted = d -> true;
            rack.reannounceProject();

            // git answers now: this folder's .git is empty, so its answer is that there is no repository
            assertThat(faceplate(git, "NO REPO")).contains("NO REPO").doesNotContain("WAITS FOR TRUST");
        } finally {
            rack.shutdown();
        }
    }
}
