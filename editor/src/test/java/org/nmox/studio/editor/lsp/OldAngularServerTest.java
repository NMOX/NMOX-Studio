package org.nmox.studio.editor.lsp;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** An Angular server behind the project's Angular is said once, with what makes it newer (ledger 140). */
class OldAngularServerTest {

    @TempDir
    Path work;

    private Path modules(String name, String server, String core) throws Exception {
        Path modules = work.resolve(name).resolve("node_modules");
        for (String[] of : new String[][]{{"language-server", server}, {"core", core}}) {
            if (of[1] != null) {
                Files.writeString(Files.createDirectories(modules.resolve("@angular").resolve(of[0])).resolve("package.json"),
                        "{\"version\":\"" + of[1] + "\"}");
            }
        }
        return modules;
    }

    @Test
    @DisplayName("a server of an older major version is said once for a project, and no other")
    void saidOnce() throws Exception {
        List<String> said = new ArrayList<>();
        LanguageServerHealth.Notice real = LanguageServerHealth.notice;
        LanguageServerHealth.notice = (title, detail, click) -> said.add(detail);
        try {
            for (String[] fine : new String[][]{{"22.1.0", "22.4.1"}, {"22.0.0", "21.2.0"}, {null, "22.0.0"}, {"18.1.2", null},
                {"<html>1", "22.0.0"}, {"next", "22.0.0"}}) {
                LanguageServerHealth.reportOldAngular(modules("fine", fine[0], fine[1]).toFile());
                assertThat(said).as(fine[0] + " with " + fine[1]).isEmpty();
                org.nmox.studio.core.util.Trees.delete(work.resolve("fine"));
            }
            Path old = modules("old", "18.1.2", "22.0.0-rc.1");
            LanguageServerHealth.reportOldAngular(old.toFile());
            LanguageServerHealth.reportOldAngular(old.toFile());
            assertThat(said).singleElement().asString().contains("Angular 22.0.0-rc.1", "version 18.1.2", "update Node",
                    "@angular/language-server");
            LanguageServerHealth.reportOldAngular(modules("other", "9.0.0", "10.0.0").toFile());
            assertThat(said).as("another project, and ten is more than nine").hasSize(2);
        } finally {
            LanguageServerHealth.notice = real;
        }
    }
}
