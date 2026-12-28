package org.nmox.studio.core.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** A newer version's file is told from a broken one by its version alone. */
class NewerFileTest {

    @Test
    @DisplayName("only a JSON object that says a higher version is a newer file")
    void newer() {
        assertThat(NewerFile.is("{\"version\": 2, \"nodes\": \"elsewhere\"}", 1)).isTrue();
        assertThat(NewerFile.is("{\"version\": 1}", 1)).isFalse();
        assertThat(NewerFile.is("{}", 1)).as("no version is an old file").isFalse();
        assertThat(NewerFile.is("{\"version\": \"many\"}", 1)).isFalse();
        assertThat(NewerFile.is("{\"version\": 2", 1)).as("broken, whatever it says").isFalse();
        assertThat(NewerFile.is("[2]", 1)).isFalse();
        assertThat(NewerFile.is("", 1)).isFalse();
        assertThat(NewerFile.versionOf("{\"version\": 7, \"columns\": \"elsewhere\"}")).isEqualTo(7);
        assertThat(NewerFile.versionOf("no")).isZero();
    }
}
