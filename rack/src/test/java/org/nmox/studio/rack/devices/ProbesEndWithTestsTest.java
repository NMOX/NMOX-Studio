package org.nmox.studio.rack.devices;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.rack.model.Rack;
import org.nmox.studio.rack.service.WorkspaceTrust;

import static org.assertj.core.api.Assertions.assertThat;

/** What {@link ProbesEndWithTests} promises every test of this module. */
class ProbesEndWithTestsTest {

    @TempDir
    Path project;

    @Test
    @DisplayName("mounting a device in a test asks no package registry, though the folder is trusted")
    void noRegistryIsAsked() throws Exception {
        Files.writeString(project.resolve("package.json"), "{\"dependencies\":{\"astro\":\"^7.4.0\"}}");
        assertThat(WorkspaceTrust.mayStart(project.toFile())).as("the fixture: a trusted folder").isTrue();
        assertThat(CommandProbe.mayRun(project.toFile(), java.util.List.of("npm", "view", "astro", "version"))).isFalse();
        Rack rack = new Rack();
        try {
            rack.setProjectDir(project.toFile());
            rack.addDevice(new AstroDevice());
        } finally {
            rack.shutdown();
        }
    }

    @Test
    @DisplayName("a probe that runs is waited for, to the answer it gives the device")
    void aRunningProbeIsWaitedFor() throws Exception {
        CommandProbe.trusted = folder -> true;
        AtomicInteger code = new AtomicInteger(Integer.MIN_VALUE);
        CommandProbe.run(project.toFile(), java.util.List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-version"), line -> { }, code::set);

        ProbesEndWithTests.awaitProbes();

        assertThat(code).as("it has answered").hasValue(0);
        assertThat(ProbesEndWithTests.underWay()).isEmpty();
    }
}
