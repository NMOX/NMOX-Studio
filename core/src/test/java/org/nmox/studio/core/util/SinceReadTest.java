package org.nmox.studio.core.util;

import java.io.File;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** What a reading can have missed is what was not on the disk when it began, and nothing else. */
class SinceReadTest {

    private final File shop = new File("shop");

    @Test
    @DisplayName("an entry written before the reading began is not given back; one written since, or not yet, is")
    void missed() {
        SinceRead<String> since = new SinceRead<>(50);
        since.add(shop, "before").written();
        long began = SinceRead.begins();
        since.add(shop, "during").written();
        since.add(shop, "not yet");
        since.add(new File("other"), "another project's");
        assertThat(since.missed(shop, began)).containsExactly("during", "not yet");
        assertThat(since.missed(shop, began)).as("once").isEmpty();
    }

    @Test
    @DisplayName("a cleared history stays cleared, and no more is held than a history has")
    void forgotten() {
        SinceRead<String> since = new SinceRead<>(2);
        since.add(shop, "a");
        since.forget(shop);
        assertThat(since.missed(shop, 0)).isEmpty();
        since.add(shop, "b");
        since.add(shop, "c");
        since.add(shop, "d");
        assertThat(since.missed(shop, 0)).containsExactly("c", "d");
    }
}
