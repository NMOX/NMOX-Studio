package org.nmox.studio.rack.service;

import java.util.List;
import org.eclipse.jgit.util.QuotedString;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/** A setting and the line JGit makes of it (ledger 187). */
class FilterProgramsTest {

    private static final String LFS = "git-lfs smudge -- %f";

    @ParameterizedTest
    @ValueSource(strings = {"a.bin", "a b.bin", "it's.bin", "wow!.bin", "!'!''.bin", "$(x);`y`\"z\".bin", "two\nlines.bin", "100%fine.bin", "ünï.bin"})
    @DisplayName("the line JGit makes of a setting is known by it, whatever the file is called")
    void everyPath(String path) {
        String quoted = QuotedString.BOURNE.quote(path);
        assertThat(FilterPrograms.makes(LFS, "git-lfs smudge -- " + quoted)).isTrue();
        assertThat(FilterPrograms.makes("x %f --as %f y", "x " + quoted + " --as " + quoted + " y")).isTrue();
        assertThat(FilterPrograms.makes("git-lfs clean -- %f", "git-lfs smudge -- " + quoted)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"git-lfs smudge -- x; evil", "git-lfs smudge -- 'x'; evil", "git-lfs smudge -- 'x';evil 'y'", "git-lfs smudge -- '' evil ''",
        "git-lfs smudge -- 'x'\\'evil", "git-lfs smudge -- 'x'\\';evil;'y'", "git-lfs smudge -- %f", "git-lfs smudge -- ", "evil git-lfs smudge -- 'x'", "git-lfs smudge -- 'x", "git-lfs smudge -- 'x!'",
        "git-lfs smudge -- 'x'\n evil"})
    @DisplayName("a line that only begins like the person's own is not theirs")
    void aLineThatOnlyLooksLikeIt(String line) {
        assertThat(FilterPrograms.makes(LFS, line)).isFalse();
    }

    @Test
    @DisplayName("without a file in it a setting is the line, to the letter, and two places take the same file")
    void toTheLetter() {
        assertThat(FilterPrograms.makes("tr a-z A-Z", "tr a-z A-Z")).isTrue();
        assertThat(FilterPrograms.makes("tr a-z A-Z", "tr a-z A-Z ")).isFalse();
        assertThat(FilterPrograms.makes("tr .-z", "tr a-z")).as("no pattern").isFalse();
        assertThat(FilterPrograms.makes("git.lfs (%f", "git.lfs ('x'")).isTrue();
        assertThat(FilterPrograms.makes("git.lfs %f", "git-lfs 'x'")).as("no pattern either").isFalse();
        assertThat(FilterPrograms.makes("%f a.b", "'x' a-b")).isFalse();
        assertThat(FilterPrograms.makes("x %f %f", "x 'a' 'b'")).isFalse();
        assertThat(FilterPrograms.make(List.of("a", LFS), "git-lfs smudge -- 'x'")).isTrue();
        assertThat(FilterPrograms.make(List.of(), "x")).isFalse();
    }

    @Test
    @Timeout(20)
    @DisplayName("a path as long as a disk allows is compared at once")
    void aLongPath() {
        String path = "a'!".repeat(200_000);
        assertThat(FilterPrograms.makes(LFS, "git-lfs smudge -- " + QuotedString.BOURNE.quote(path))).isTrue();
        assertThat(FilterPrograms.makes(LFS, "git-lfs smudge -- " + QuotedString.BOURNE.quote(path) + "'")).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"sh -c \"cat %f\"", "sh -c 'cat %f'", "x `cat %f`", "x \\%f", "x \"a\\\"%f\"", "x '\\'\"%f\""})
    @DisplayName("where %f stands inside quotes the shell reads what is in the path, and no line is known by it")
    void insideQuotes(String setting) {
        assertThat(FilterPrograms.makes(setting, setting.replace("%f", "'; evil; '"))).isFalse();
    }

    @Test
    @DisplayName("quotes that are closed before %f change nothing")
    void closedQuotes() {
        assertThat(FilterPrograms.makes("\"/a b/lfs\" 'it''s' \\\" %f", "\"/a b/lfs\" 'it''s' \\\" 'x'")).isTrue();
    }
}
