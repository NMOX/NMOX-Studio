package org.nmox.studio.core.docker;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Against a real daemon when one is reachable (CI's ubuntu and Windows
 * machines have one); skips cleanly everywhere else. Read-only: lists and df,
 * no mutations.
 */
class DockerIntegrationTest {

    @BeforeAll
    static void requireDaemon() throws Exception {
        String v = DockerClient.getDefault().engineVersion().get();
        // GitHub's Windows machines have a daemon that did not answer yet in
        // four builds of ten, so whether this ran was the weather (ledger 177)
        boolean itWillCome = System.getenv("CI") != null && System.getProperty("os.name").startsWith("Windows");
        long until = System.nanoTime() + java.time.Duration.ofSeconds(90).toNanos();
        while (v == null && itWillCome && System.nanoTime() < until) {
            Thread.sleep(1000);
            v = DockerClient.getDefault().engineVersion().get();
        }
        assumeTrue(v != null, "docker daemon not reachable; integration skipped");
    }

    @Test
    @DisplayName("Real listings parse end to end")
    void realListingsParse() throws Exception {
        // empty lists are fine; what must hold is: no exception, no nulls
        assertThat(DockerClient.getDefault().containers().get()).isNotNull();
        assertThat(DockerClient.getDefault().images().get()).isNotNull();
        assertThat(DockerClient.getDefault().volumes().get()).isNotNull();
        assertThat(DockerClient.getDefault().networks().get()).isNotNull();
        assertThat(DockerClient.getDefault().systemDf().get()).isNotEmpty();
    }
}
