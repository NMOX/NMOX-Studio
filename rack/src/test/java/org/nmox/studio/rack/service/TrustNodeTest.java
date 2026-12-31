package org.nmox.studio.rack.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.prefs.Preferences;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The grants lie where every released version wrote them. Up to 3.24.14 the
 * store asked for the node of its own package, so this package's node is
 * what is on people's machines.
 */
class TrustNodeTest {

    @Test
    @DisplayName("what a released version wrote is under the node the store reads")
    void theOldPlace() throws Exception {
        Preferences asReleased = Preferences.userNodeForPackage(WorkspaceTrust.class);
        asReleased.node("trust-node-test").put("written", "by the old call");
        try {
            assertThat(Preferences.userRoot().node(WorkspaceTrust.NODE).node("trust-node-test").get("written", null))
                    .isEqualTo("by the old call");
            assertThat(asReleased.absolutePath()).isEqualTo("/org/nmox/studio/rack/service");
        } finally {
            asReleased.node("trust-node-test").removeNode();
        }
    }
}
