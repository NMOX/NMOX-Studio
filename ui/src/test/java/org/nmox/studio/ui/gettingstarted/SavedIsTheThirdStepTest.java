package org.nmox.studio.ui.gettingstarted;

import java.io.File;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.core.spi.LiveServings;
import org.nmox.studio.core.spi.ProjectAim;
import org.openide.filesystems.FileUtil;
import org.openide.util.Lookup;
import org.openide.util.lookup.Lookups;
import org.openide.util.lookup.ProxyLookup;

import static org.assertj.core.api.Assertions.assertThat;

/** "Change something and save": done when a file of the open project was saved while a server of it is live, and by nothing else. */
class SavedIsTheThirdStepTest {

    @TempDir
    Path work;

    private Path project;
    private boolean live = true;
    private Path served;

    @BeforeEach
    void untouched() throws Exception {
        GettingStartedSignals.prefs().clear();
        project = Files.createDirectories(work.resolve("shop"));
        served = project;
    }

    @Test
    @DisplayName("a page saved while its server is live is the third step, once")
    void saved() throws Exception {
        assertThat(save("shop/index.html")).isTrue();
        assertThat(GettingStartedSignals.stored()).containsExactly("change");
        assertThat(save("shop/index.html")).as("nothing is painted again for the next save").isFalse();
    }

    @Test
    @DisplayName("not without a server, not in another folder, not what a tool writes, not a picture")
    void notThese() throws Exception {
        for (String other : List.of("elsewhere/index.html", "shop-old/index.html", "shop/node_modules/a/index.js", "shop/.vite/deps/a.js",
                "shop/dist/index.html", "shop/logo.png")) {
            assertThat(save(other)).as(other).isFalse();
        }
        served = work.resolve("shop-old");
        assertThat(save("shop/index.html")).as("the server of another project").isFalse();
        served = project;
        live = false;
        assertThat(save("shop/index.html")).as("nobody sees the change").isFalse();
        assertThat(GettingStartedSignals.stored()).isEmpty();
    }

    @Test
    @DisplayName("who had seen a server go live before 3.24.29 does not begin again")
    void oldTick() {
        GettingStartedSignals.prefs().putBoolean("gettingstarted.done.serve", true);
        assertThat(GettingStartedSignals.stored()).containsExactly("change");
    }

    private boolean save(String name) throws Exception {
        Path file = work.resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, "x");
        boolean[] ticked = {false};
        Lookups.executeWith(new ProxyLookup(Lookups.fixed(answers(ProjectAim.class, "projectDir", project.toFile()),
                answers(LiveServings.class, "snapshot", live ? List.of(new LiveServings.Serving("run", "RUN", "http://127.0.0.1:8000/",
                        LiveServings.Kind.WEB, served.toFile())) : List.of())), Lookup.getDefault()),
                () -> ticked[0] = GettingStartedSignals.saved(FileUtil.toFileObject(FileUtil.normalizeFile(new File(file.toString())))));
        return ticked[0];
    }

    private static <T> T answers(Class<T> seam, String method, Object answer) {
        return seam.cast(Proxy.newProxyInstance(seam.getClassLoader(), new Class<?>[]{seam}, (self, asked, with) -> switch (asked.getName()) {
            case "hashCode" -> System.identityHashCode(self);
            case "equals" -> self == with[0];
            case "toString" -> seam.getSimpleName();
            default -> asked.getName().equals(method) ? answer : null;
        }));
    }
}
