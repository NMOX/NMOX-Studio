package org.nmox.studio.ui.options;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The chosen language, written for the launcher that will read it. */
class LanguageFileTest {

    @TempDir
    Path tmp;

    private Path installed(String options) throws IOException {
        return Files.writeString(tmp.resolve("installed.conf"), "default_options=\"" + options + "\"\n");
    }

    @Test
    @DisplayName("a shell gets the line it expands, the Windows launcher the options themselves")
    void eachLauncherItsOwnLine() throws IOException {
        Path conf = tmp.resolve("ud/etc/nmoxstudio.conf");
        LanguageFile.write(conf, "fr", null);
        assertThat(conf).content().contains("default_options=\"${default_options} --locale fr\"");
        LanguageFile.write(conf, "fr", installed("--branding nmoxstudio"));
        assertThat(conf).content().contains("default_options=\"--branding nmoxstudio --locale fr\"").doesNotContain("${");
        assertThat(LanguageFile.read(conf)).isEqualTo("fr");
    }

    @Test
    @DisplayName("a start mends what an earlier release wrote and follows the install, and else leaves the file alone")
    void aStartMends() throws IOException {
        Path conf = tmp.resolve("nmoxstudio.conf");
        LanguageFile.mend(conf, installed("--one"));
        assertThat(conf).as("no language was chosen").doesNotExist();
        LanguageFile.write(conf, "de", null);
        LanguageFile.mend(conf, installed("--one"));
        assertThat(conf).content().contains("default_options=\"--one --locale de\"");
        FileTime long1 = FileTime.fromMillis(1_000_000);
        Files.setLastModifiedTime(conf, long1);
        LanguageFile.mend(conf, installed("--one"));
        assertThat(Files.getLastModifiedTime(conf)).as("nothing to write").isEqualTo(long1);
        LanguageFile.mend(conf, installed("--one --two"));
        assertThat(conf).content().contains("default_options=\"--one --two --locale de\"");
    }

    @Test
    @DisplayName("an install that cannot be read is a refusal, and the file keeps what it had")
    void anUnreadableInstallRefuses() throws IOException {
        Path conf = Files.writeString(tmp.resolve("nmoxstudio.conf"), "# mine\n");
        assertThatThrownBy(() -> LanguageFile.write(conf, "fr", tmp.resolve("gone.conf"))).isInstanceOf(IOException.class);
        assertThatThrownBy(() -> LanguageFile.write(conf, "fr", installed(""))).isInstanceOf(IOException.class).hasMessageContaining("default_options");
        assertThat(conf).hasContent("# mine\n");
        LanguageFile.write(conf, "", tmp.resolve("gone.conf"));
        assertThat(conf).as("the system default needs no install").hasContent("# mine\n");
    }

    @Test
    @DisplayName("the platform runs it at each start, and on Windows it finds the install's conf beside the platform")
    void itRunsAtTheStart() throws IOException {
        try (java.io.InputStream starts = LanguageFile.class.getResourceAsStream(
                "/META-INF/namedservices/Modules/Start/java.lang.Runnable")) {
            assertThat(new String(starts.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)).contains(LanguageFile.class.getName());
        }
        String before = System.getProperty("netbeans.home");
        try {
            System.setProperty("netbeans.home", tmp.resolve("app/platform").toString());
            assertThat(LanguageFile.installedFor(true)).isEqualTo(tmp.resolve("app/etc/nmoxstudio.conf"));
            assertThat(LanguageFile.installedFor(false)).as("a shell expands the line").isNull();
            System.clearProperty("netbeans.home");
            assertThatThrownBy(() -> LanguageFile.installedFor(true)).isInstanceOf(IOException.class);
        } finally {
            if (before == null) {
                System.clearProperty("netbeans.home");
            } else {
                System.setProperty("netbeans.home", before);
            }
        }
    }
}
