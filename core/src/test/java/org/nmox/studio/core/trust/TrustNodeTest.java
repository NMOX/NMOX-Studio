package org.nmox.studio.core.trust;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The grants a released version wrote are read by the class where it is
 * now. Up to 3.24.14 the store asked for the node of its own package, which
 * was the rack's, so that name is what is on people's machines. Asked for by
 * the class, the node would have moved with it, and every folder would have
 * been asked about again.
 *
 * <p>The old store is written here by hand, name by name as the old code had
 * it, and read by a {@link TrustRule} that starts after that, in a class
 * loader of its own: the one of this JVM has read its store already.
 */
class TrustNodeTest {

    /** Written out, and not taken from the class under test. */
    private static final String RELEASED = "org/nmox/studio/rack/service";

    @TempDir
    Path tmp;

    private Path root;
    private String homeBefore;

    @BeforeEach
    void aHomeOfOurOwn() throws Exception {
        assertThat(Preferences.userRoot().getClass().getName())
                .as("the tests' own store: a person's grants are never written here").contains("Memory");
        homeBefore = System.getProperty("user.home");
        root = tmp.toRealPath();
        System.setProperty("user.home", Files.createDirectory(root.resolve("home")).toString());
        emptied();
    }

    @AfterEach
    void restore() throws Exception {
        System.setProperty("user.home", homeBefore);
        emptied();
    }

    private static void emptied() throws BackingStoreException {
        Preferences node = Preferences.userRoot().node(RELEASED);
        node.remove("trusted_workspaces");
        node.node("trusted").clear();
        node.node("above").clear();
    }

    /** The rule as the next start of the app has it: the same classes, loaded anew. */
    private static final class NextStart extends ClassLoader {

        NextStart() {
            super(TrustNodeTest.class.getClassLoader());
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (!name.startsWith("org.nmox.studio.core.trust.")) {
                return super.loadClass(name, resolve);
            }
            synchronized (getClassLoadingLock(name)) {
                Class<?> loaded = findLoadedClass(name);
                if (loaded != null) {
                    return loaded;
                }
                try (InputStream in = getResourceAsStream(name.replace('.', '/') + ".class")) {
                    byte[] bytes = in.readAllBytes();
                    return defineClass(name, bytes, 0, bytes.length);
                } catch (IOException ex) {
                    throw new ClassNotFoundException(name, ex);
                }
            }
        }

        Object call(String method, File... folder) throws Exception {
            Class<?> rule = loadClass("org.nmox.studio.core.trust.TrustRule");
            assertThat(rule).isNotSameAs(TrustRule.class);
            return folder.length == 0 ? rule.getMethod(method).invoke(null)
                    : rule.getMethod(method, File.class).invoke(null, folder[0]);
        }
    }

    private Path folder(String name) throws IOException {
        return Files.createDirectories(root.resolve(name));
    }

    @Test
    @DisplayName("a store a released version wrote, written here by hand: every yes in it counts, and one that is not in it does not")
    void whatAReleasedVersionWrote() throws Exception {
        Path app = folder("code/app");
        Path fromTheFirstVersions = folder("code/old");
        Path other = folder("code/other");
        Path outer = folder("unpacked");
        Files.createFile(outer.resolve("package.json"));
        Preferences released = Preferences.userRoot().node(RELEASED);
        released.node("trusted").put("0123456789abcdef01234567", app.toString());
        released.node("above").put("89abcdef0123456789abcdef", "package.json||" + outer);
        released.put("trusted_workspaces", fromTheFirstVersions + File.pathSeparator + "  ");

        NextStart next = new NextStart();
        assertThat(next.call("isTrusted", app.toFile())).isEqualTo(true);
        assertThat(next.call("isTrusted", fromTheFirstVersions.toFile())).as("the joined value of the first versions").isEqualTo(true);
        assertThat(next.call("isTrusted", other.toFile())).isEqualTo(false);
        assertThat(next.call("allowedAbove", outer.toFile())).as("the yes to files above a folder").isEqualTo(true);
        assertThat((List<?>) next.call("trustedFolders")).as("the list in the window").asList()
                .containsExactlyInAnyOrder(fromTheFirstVersions.toFile(), app.toFile());
        assertThat(released.get("trusted_workspaces", null)).as("moved to entries of its own").isNull();
        assertThat(released.node("trusted").keys()).hasSize(2);
    }

    @Test
    @DisplayName("a yes given now is written where a released version reads it, under the key it would have used")
    void aReleasedVersionReadsIt() throws Exception {
        Path app = folder("code/app");
        assertThat(new NextStart().call("trust", app.toFile())).isEqualTo(true);

        Preferences trusted = Preferences.userRoot().node(RELEASED).node("trusted");
        assertThat(trusted.keys()).containsExactly(TrustStore.keyFor(app.toString()));
        assertThat(trusted.get(TrustStore.keyFor(app.toString()), null)).isEqualTo(app.toString());
        assertThat(TrustStore.keyFor("/w/app")).as("worked out with shasum, not with this code").isEqualTo("ece9371bedcbc1139e32f73c");
        assertThat(new NextStart().call("isTrusted", app.toFile())).as("and so does the next start").isEqualTo(true);
    }
}
