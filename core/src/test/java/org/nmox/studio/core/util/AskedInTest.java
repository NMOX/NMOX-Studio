package org.nmox.studio.core.util;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AskedInTest {

    private final List<String> said = new ArrayList<>();

    private void say() {
        said.add("left");
    }

    @Test
    @DisplayName("a project is its folder: another File for the same path was not left, another path was, and it is said once")
    void aProjectIsItsFolder() {
        AskedIn<File> asked = AskedIn.project(new File("one"));

        assertThat(asked.left(new File("one"), this::say)).isFalse();
        assertThat(said).isEmpty();
        assertThat(asked.left(new File("two"), this::say)).isTrue();
        assertThat(said).containsExactly("left");
    }

    @Test
    @DisplayName("no project then and a project now is a change, and no project both times is none")
    void noProjectIsAnAnswerToo() {
        assertThat(AskedIn.project(null).left(null, this::say)).isFalse();
        assertThat(AskedIn.project(null).left(new File("one"), this::say)).isTrue();
        assertThat(AskedIn.project(new File("one")).left(null, this::say)).isTrue();
        assertThat(said).hasSize(2);
    }

    @Test
    @DisplayName("a reading is the object that was read: an equal one, read again, is another reading")
    void aReadingIsTheObject() {
        List<String> first = new ArrayList<>(List.of("row"));
        List<String> again = new ArrayList<>(List.of("row"));

        assertThat(AskedIn.reading(first).left(first, this::say)).isFalse();
        assertThat(AskedIn.reading(first).left(again, this::say)).isTrue();
        assertThat(said).hasSize(1);
    }

    @Test
    @DisplayName("a numbered reading goes by the number, also above the small numbers the JVM keeps one object for")
    void aNumberedReadingIsItsNumber() {
        int large = 100_000;
        AskedIn<Integer> asked = AskedIn.readingNumber(large);

        assertThat(asked.left(Integer.parseInt("100000"), this::say)).isFalse();
        assertThat(asked.left(large + 1, this::say)).isTrue();
        assertThat(said).hasSize(1);
    }
}
