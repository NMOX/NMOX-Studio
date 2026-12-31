package org.nmox.studio.core.trust;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Whatever waits for Workspace Trust hears of a grant, through any door
 * (3.5.10): the git chip's count and the language servers used to learn of
 * it only from the door they had opened themselves.
 */
class TrustGrantListenersTest {

    @BeforeEach
    void scratchStore() {
        TrustRule.clearForTest(); // never the developer's own grants (ledger 69)
    }

    @Test
    @DisplayName("a grant is told to every listener, with the folder that was trusted, after it is trusted")
    void aGrantIsHeard(@TempDir Path dir) {
        File folder = dir.toFile();
        List<String> heard = new ArrayList<>();
        Consumer<File> first = f -> heard.add("first " + f.getName() + " " + TrustRule.isTrusted(f));
        Consumer<File> second = f -> heard.add("second " + f.getName());
        TrustRule.addGrantListener(first);
        TrustRule.addGrantListener(second);
        try {
            TrustRule.trust(folder);
            assertThat(heard).containsExactly("first " + folder.getName() + " true", "second " + folder.getName());
        } finally {
            TrustRule.removeGrantListener(first);
            TrustRule.removeGrantListener(second);
        }
    }

    @Test
    @DisplayName("a listener that was removed hears nothing, and one that throws does not silence the next")
    void removedAndThrowing(@TempDir Path dir) {
        List<String> heard = new ArrayList<>();
        Consumer<File> gone = f -> heard.add("gone");
        Consumer<File> throwing = f -> {
            throw new IllegalStateException("a listener's own failure");
        };
        Consumer<File> after = f -> heard.add("after");
        TrustRule.addGrantListener(gone);
        TrustRule.addGrantListener(throwing);
        TrustRule.addGrantListener(after);
        TrustRule.removeGrantListener(gone);
        try {
            TrustRule.trust(dir.toFile());
            assertThat(heard).containsExactly("after");
            assertThat(TrustRule.isTrusted(dir.toFile())).as("and the grant itself stands").isTrue();
        } finally {
            TrustRule.removeGrantListener(throwing);
            TrustRule.removeGrantListener(after);
        }
    }

    @Test
    @DisplayName("nothing is told for no folder")
    void nullIsNotAGrant() {
        List<String> heard = new ArrayList<>();
        Consumer<File> listener = f -> heard.add("heard");
        TrustRule.addGrantListener(listener);
        try {
            TrustRule.trust(null);
            assertThat(heard).isEmpty();
        } finally {
            TrustRule.removeGrantListener(listener);
        }
    }
}
