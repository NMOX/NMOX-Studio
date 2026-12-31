package org.nmox.studio.core.trust;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The trust store's own answers: what a stored yes covers by name, what is
 * never stored, and what an older version's yes for the home folder is
 * worth now (nothing, and the person is told).
 *
 * <p>Every test JVM has a preference store of its own (3.17.0,
 * {@code TestPreferencesGateTest}), so nothing here can reach the
 * developer's. The test that used to plant a sentinel in the real store to
 * prove the store was left alone is gone with its reason.
 */
class TrustRuleTest {

    @TempDir
    Path tempDir;

    private String homeBefore;
    private Path home;

    @BeforeEach
    void aHomeOfOurOwnAndNobodyTrusted() throws Exception {
        homeBefore = System.getProperty("user.home");
        home = Files.createDirectory(tempDir.resolve("home"));
        System.setProperty("user.home", home.toString());
        TrustRule.clearForTest();
    }

    @AfterEach
    void restore() {
        TrustRule.clearForTest();
        System.setProperty("user.home", homeBefore);
    }

    @Test
    @DisplayName("a stored yes covers the folder and what is inside it, and is told to whoever was waiting")
    void aYesCoversTheFolderAndWhatIsInside() throws Exception {
        File workspace = Files.createDirectories(home.resolve("code/app")).toFile();
        File inside = new File(workspace, "subproject");
        List<File> told = new CopyOnWriteArrayList<>();
        java.util.function.Consumer<File> listener = told::add;
        TrustRule.addGrantListener(listener);
        try {
            assertThat(TrustRule.isTrusted(workspace)).isFalse();
            assertThat(TrustRule.isTrusted(inside)).isFalse();

            assertThat(TrustRule.trust(workspace)).isTrue();

            assertThat(TrustRule.isTrusted(workspace)).isTrue();
            assertThat(TrustRule.isTrusted(inside)).isTrue();
            assertThat(TrustRule.isTrusted(new File(workspace.getPath() + File.separator)))
                    .as("a trailing separator is the same name").isTrue();
            assertThat(told).containsExactly(workspace);
            assertThat(TrustRule.isTrusted(null)).isFalse();
            assertThat(TrustRule.trust(null)).isFalse();
        } finally {
            TrustRule.removeGrantListener(listener);
        }
    }

    @Test
    @DisplayName("a sibling whose name begins the same is not covered")
    void trustHonoursPathBoundary() throws Exception {
        File foo = Files.createDirectories(home.resolve("code/foo")).toFile();
        File foobar = new File(foo.getParentFile(), "foobar");
        TrustRule.trust(foo);

        assertThat(TrustRule.isTrusted(foo)).isTrue();
        assertThat(TrustRule.isTrusted(new File(foo, "sub"))).isTrue();
        assertThat(TrustRule.isTrusted(foobar)).isFalse();
    }

    @Test
    @DisplayName("p2: App/../other begins with the trusted name and is not inside it; neither the store nor a start is fooled")
    void dotDotLeadsOutOfATrustedName() throws Exception {
        File app = Files.createDirectories(home.resolve("Code/App")).toFile();
        File other = Files.createDirectories(home.resolve("Code/other")).toFile();
        TrustRule.trust(app);
        File dotdot = new File(app, "../other");

        assertThat(TrustRule.isTrusted(dotdot)).isFalse();
        assertThat(TrustRule.isTrusted(other)).isFalse();
        assertThat(TrustRule.mayStart(dotdot)).isFalse();
        assertThat(TrustRule.start(dotdot, true).answer()).isEqualTo(TrustRule.StartAnswer.ASK);
        assertThat(TrustRule.isTrusted(new File(app, "src/../lib"))).as("and one that stays inside is inside").isTrue();
    }

    @Test
    @DisplayName("a link beside a trusted folder that leads to it is that folder; one that leads elsewhere is not trusted")
    void aLinkIsTrustedByWhereItLeads() throws Exception {
        Path real = Files.createDirectories(home.resolve("code/real"));
        Path link = GitFixtures.link(home.resolve("code/link"), real);

        TrustRule.trust(real.toFile());

        assertThat(TrustRule.isTrusted(real.toFile())).isTrue();
        assertThat(TrustRule.isTrusted(link.toFile()))
                .as("the same folder by another name").isTrue();
        Path other = GitFixtures.link(home.resolve("code/other"), Files.createDirectories(home.resolve("code/else")));
        assertThat(TrustRule.isTrusted(other.toFile())).isFalse();
    }

    @Test
    @DisplayName("no yes is stored for the home folder, the default workspace or a folder above home, whoever asks and however it is spelled")
    void trustRefusesTheFoldersNobodyIsAskedAbout() throws Exception {
        Path workspace = Files.createDirectories(home.resolve("NMOX"));
        Path clone = Files.createDirectories(home.resolve("Downloads/clone"));
        List<File> told = new CopyOnWriteArrayList<>();
        java.util.function.Consumer<File> listener = told::add;
        TrustRule.addGrantListener(listener);
        try {
            assertThat(TrustRule.trust(home.toFile())).isFalse();
            assertThat(TrustRule.trust(workspace.toFile())).isFalse();
            assertThat(TrustRule.trust(tempDir.toFile())).as("above home").isFalse();
            assertThat(TrustRule.trust(new File(home.toFile(), "Downloads/.."))).as("home, the long way").isFalse();

            assertThat(told).isEmpty();
            assertThat(TrustRule.isTrusted(clone.toFile())).isFalse();
            assertThat(TrustRule.isTrusted(home.toFile())).isFalse();
        } finally {
            TrustRule.removeGrantListener(listener);
        }
    }

    @Test
    @DisplayName("the default workspace is known by its name before it exists: the disk has nothing to compare yet")
    void theWorkspaceBeforeItExists() {
        File theLongWay = new File(home.toFile(), "code/../NMOX");

        assertThat(theLongWay).doesNotExist();
        assertThat(TrustRule.neverOffered(theLongWay)).isTrue();
        assertThat(TrustRule.trust(theLongWay)).isFalse();
    }

    @Test
    @DisplayName("p1: home in another letter case is home, where the disk says the two names are one folder")
    void homeInAnotherLetterCase() {
        File other = new File(home.getParent().toFile(), "HOME");
        assumeTrue(other.isDirectory(), "this file system tells letter cases apart");

        assertThat(TrustRule.neverOffered(other)).isTrue();
        assertThat(TrustRule.trust(other)).isFalse();
    }

    @Test
    @DisplayName("the folders nobody is asked to trust: home, the default workspace, anything above home; nothing when home cannot be believed")
    void whatIsNeverOffered() throws Exception {
        String h = home.toString();
        Files.createDirectories(home.resolve("NMOX/project"));
        Files.createDirectories(home.resolve("code"));
        Files.createDirectories(tempDir.resolve("homework"));
        assertThat(TrustRule.neverOffered(home.toFile(), h)).isTrue();
        assertThat(TrustRule.neverOffered(home.resolve("NMOX").toFile(), h)).isTrue();
        assertThat(TrustRule.neverOffered(tempDir.toFile(), h)).as("above home").isTrue();
        assertThat(TrustRule.neverOffered(home.getRoot().toFile(), h)).as("the root").isTrue();
        assertThat(TrustRule.neverOffered(home.resolve("NMOX/project").toFile(), h)).isFalse();
        assertThat(TrustRule.neverOffered(home.resolve("code").toFile(), h)).isFalse();
        assertThat(TrustRule.neverOffered(tempDir.resolve("homework").toFile(), h))
                .as("a sibling whose name begins the same").isFalse();
        assertThat(TrustRule.neverOffered(home.toRealPath().toFile(), h)).as("home by its real path").isTrue();
        assertThat(TrustRule.neverOffered(new File(h + File.separator), h)).as("a trailing separator").isTrue();
        assertThat(TrustRule.neverOffered(new File(home.toFile(), "code/.."), h)).as("the long way round").isTrue();
        assertThat(TrustRule.neverOffered(home.resolve("missing").toFile(), h)).as("a folder that is not there is none of them").isFalse();
        for (String unusable : new String[] {null, "", "?", "relative/home"}) {
            assertThat(TrustRule.neverOffered(home.toFile(), unusable)).as("home is " + unusable).isFalse();
            assertThat(TrustRule.neverOffered(new File("/"), unusable)).isFalse();
            assertThat(TrustRule.isOwnFolder(home.toFile(), unusable)).isFalse();
        }
        assertThat(TrustRule.neverOffered(null, h)).isFalse();
        assertThat(TrustRule.isOwnFolder(null, h)).isFalse();
        // the person's own two, exactly: not what is above, not what is beneath
        assertThat(TrustRule.isOwnFolder(home.toFile(), h)).isTrue();
        assertThat(TrustRule.isOwnFolder(home.resolve("NMOX").toFile(), h)).isTrue();
        assertThat(TrustRule.isOwnFolder(tempDir.toFile(), h)).isFalse();
        assertThat(TrustRule.isOwnFolder(home.resolve("NMOX/project").toFile(), h)).isFalse();
    }

    @Test
    @DisplayName("on the event thread the same answers come back, through the short wait and then from what was seen")
    void neverOfferedOnTheEventThread() throws Exception {
        Path link = GitFixtures.link(tempDir.resolve("homelink"), home);
        Path plain = Files.createDirectories(home.resolve("code"));
        boolean[] seen = new boolean[4];

        javax.swing.SwingUtilities.invokeAndWait(() -> {
            seen[0] = TrustRule.neverOffered(link.toFile());
            seen[1] = TrustRule.neverOffered(link.toFile());
            seen[2] = TrustRule.neverOffered(plain.toFile());
            seen[3] = TrustRule.neverOffered(home.toFile());
        });

        assertThat(seen).containsExactly(true, true, false, true);
    }

    // ---- an older version's yes for the home folder ----

    @Test
    @DisplayName("p6: a yes an older version stored for the default workspace or home covers nothing now, and stays in the store")
    void anOldYesOnTheWorkspaceCoversNothing() throws Exception {
        Path workspace = Files.createDirectories(home.resolve("NMOX"));
        Path clone = GitFixtures.repository(workspace.resolve("someone-elses-clone"));

        TrustRule.storeAsAnOlderVersionDid(workspace.toFile());

        assertThat(TrustRule.isTrusted(clone.toFile())).isFalse();
        assertThat(TrustRule.isTrusted(workspace.toFile())).isFalse();
        assertThat(TrustRule.mayStart(clone.toFile())).isFalse();
        assertThat(TrustRule.gitMayRun(clone.toFile())).isFalse();
        assertThat(TrustRule.trustedRoot(clone.toRealPath().toFile())).isNull();
        assertThat(TrustRule.start(clone.toFile(), true))
                .isEqualTo(new TrustRule.Start(TrustRule.StartAnswer.ASK, clone.toFile(),
                        TrustRule.Git.NOT_ASKED, "", false));
        assertThat(TrustRule.setAside()).containsExactly(workspace.toFile());

        TrustRule.storeAsAnOlderVersionDid(home.toFile());

        assertThat(TrustRule.isTrusted(clone.toFile())).isFalse();
        assertThat(TrustRule.mayStart(clone.toFile())).isFalse();
        assertThat(TrustRule.setAside()).containsExactlyInAnyOrder(workspace.toFile(), home.toFile());

        // and a yes for the clone itself, given now, counts as any other
        assertThat(TrustRule.trust(clone.toFile())).isTrue();
        assertThat(TrustRule.mayStart(clone.toFile())).isTrue();
        assertThat(TrustRule.setAside()).as("an ordinary yes is not set aside")
                .containsExactlyInAnyOrder(workspace.toFile(), home.toFile());
    }

    /** On Windows a question mark is enough, which is what a JVM that finds no home calls it. */
    @Test
    @DisplayName("a name no folder can have is compared and never thrown out of: equal to itself only, trusted by nothing, and no harm to what is stored beside it")
    void aNameNoFolderCanHave(@TempDir Path dir) {
        java.io.File never = new java.io.File(dir.toFile(), "a\0b");
        java.io.File other = new java.io.File(dir.toFile(), "a\0c");
        assertThat(OwnFolders.written(never)).isEqualTo(OwnFolders.written(never)).isNotEqualTo(OwnFolders.written(other));
        assertThat(OwnFolders.written(never).startsWith(OwnFolders.written(dir.toFile()))).isFalse();
        assertThat(OwnFolders.isOneOf(never, java.util.List.of(dir.toFile(), other), "test")).isFalse();
        assertThat(OwnFolders.isOneOf(dir.toFile(), java.util.List.of(never, dir.toFile()), "test")).isTrue();
        assertThat(TrustRule.place(never)).isNull();
        assertThat(TrustRule.isTrusted(never)).isFalse();
    }

    @Test
    @DisplayName("what follows a withdrawal may throw: the yes is gone all the same, at once")
    void aHookThatThrows(@TempDir Path dir) throws Exception {
        File app = Files.createDirectory(dir.resolve("app")).toFile();
        TrustRule.trust(app);
        assertThat(TrustRule.isTrusted(app)).as("asked, and so remembered for two seconds").isTrue();
        TrustRule.whenForgotten(() -> {
            throw new IllegalStateException("a listener's own fault");
        });
        try {
            assertThat(TrustRule.withdraw(TrustRule.trustedFolders())).isTrue();
            assertThat(TrustRule.isTrusted(app)).isFalse();
        } finally {
            TrustRule.whenForgotten(() -> { });
        }
    }

    @Test
    @DisplayName("a yes is taken back however its folder is spelled in the store, and under whatever key")
    void takenBackByWhatIsStored(@TempDir Path dir) throws Exception {
        File app = Files.createDirectory(dir.resolve("app")).toFile().getCanonicalFile();
        TrustStore.remember(app.getPath() + File.separator);
        java.util.prefs.Preferences.userRoot().node(TrustStore.NODE).node("trusted-test").put("by-hand", app.getPath());
        TrustRule.forgetGitAnswers();
        assertThat(TrustRule.isTrusted(app)).isTrue();

        assertThat(TrustRule.withdraw(TrustRule.trustedFolders())).isTrue();

        assertThat(TrustRule.isTrusted(app)).isFalse();
        assertThat(TrustStore.storedForTest()).as("what the next start reads").isEmpty();
    }
}
