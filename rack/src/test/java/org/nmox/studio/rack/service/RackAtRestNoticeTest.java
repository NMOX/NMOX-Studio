package org.nmox.studio.rack.service;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.rack.model.Rack;
import org.nmox.studio.rack.model.RackIO;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A folder whose own rack arrived at rest gets a notice whose click is the
 * trust question (3.15.0).
 *
 * <p>3.14.0 said it on the status line only. In a repository the git
 * chip's notice asks at the same moment; a folder that is not a repository
 * had a sentence that could not be clicked and was gone in fifteen
 * seconds.
 */
class RackAtRestNoticeTest {

    private static final String RUNNING_CLOCK =
            "{\"version\":1,\"devices\":["
            + "{\"type\":\"tempo\",\"state\":{\"rate\":\"0\",\"running\":\"true\"}}],\"cables\":[]}";

    @TempDir
    Path tmp;

    private final List<File> shown = new CopyOnWriteArrayList<>();
    private final List<Integer> counted = new CopyOnWriteArrayList<>();
    private final List<List<String>> named = new CopyOnWriteArrayList<>();
    private final List<Runnable> clicks = new CopyOnWriteArrayList<>();
    private final List<File> asked = new ArrayList<>();
    private final List<File> lookedIn = new ArrayList<>();
    private List<String> intelligence = List.of();

    private Locale localeBefore;
    private Predicate<File> trustedBefore;
    private Predicate<File> gitBefore;
    private Function<File, List<String>> alsoBefore;
    private Predicate<File> homeBefore;
    private RackTrustNotice.Notice noticeBefore;

    private final RackTrustNotice.Notice recorder = (folder, off, waiting, click) -> {
        shown.add(folder);
        counted.add(off);
        named.add(waiting);
        clicks.add(click);
    };

    @BeforeEach
    void freshSession() {
        localeBefore = Locale.getDefault();
        Locale.setDefault(Locale.ENGLISH);
        TrustNotices.forgetForTest();
        trustedBefore = RackService.trusted;
        gitBefore = RackTrustNotice.gitNoticeCovers;
        alsoBefore = RackTrustNotice.alsoWaiting;
        noticeBefore = RackService.atRestNotice;
        homeBefore = RackTrustNotice.ownHome;
        RackTrustNotice.gitNoticeCovers = folder -> false;
        RackTrustNotice.alsoWaiting = folder -> {
            lookedIn.add(folder);
            return intelligence;
        };
    }

    @AfterEach
    void restore() {
        Locale.setDefault(localeBefore);
        RackService.trusted = trustedBefore;
        RackTrustNotice.gitNoticeCovers = gitBefore;
        RackTrustNotice.alsoWaiting = alsoBefore;
        RackTrustNotice.ownHome = homeBefore;
        RackService.atRestNotice = noticeBefore;
        System.clearProperty("nmox.shots.dir");
        TrustNotices.forgetForTest();
    }

    private boolean announce(File folder, int off) {
        return RackTrustNotice.announce(folder, off, f -> false, recorder, asked::add);
    }

    @Test
    @DisplayName("a rack that arrived at rest is announced once per folder, and the click asks about that folder")
    void announcedOnceAndTheClickAsks() throws Exception {
        File folder = Files.createDirectory(tmp.resolve("download")).toFile();

        assertThat(announce(folder, 2)).isTrue();
        assertThat(shown).containsExactly(folder);
        assertThat(counted).containsExactly(2);
        assertThat(asked).as("nothing is asked until the notice is clicked").isEmpty();

        clicks.get(0).run();
        assertThat(asked).containsExactly(folder);

        assertThat(announce(folder, 2)).as("the same folder again this session: a pull, a second aim").isFalse();
        assertThat(shown).hasSize(1);
        assertThat(lookedIn).as("the folder is read only for a notice that will be shown").hasSize(1);
    }

    @Test
    @DisplayName("nothing is announced where nothing arrived at rest, where the folder is trusted by now, or in a documentation run")
    void quietWhereNothingWaits() throws Exception {
        File folder = Files.createDirectory(tmp.resolve("download")).toFile();

        assertThat(announce(folder, 0)).as("no switch was left off").isFalse();
        assertThat(RackTrustNotice.announce(folder, 1, f -> true, recorder, asked::add))
                .as("granted between the mount and the lane").isFalse();
        assertThat(RackTrustNotice.announce(null, 1, f -> false, recorder, asked::add)).isFalse();

        System.setProperty("nmox.shots.dir", "a picture shows the product, not this machine's trust store");
        assertThat(announce(folder, 1)).isFalse();
        assertThat(shown).isEmpty();
        System.clearProperty("nmox.shots.dir");

        assertThat(announce(folder, 1)).as("none of the refusals used the folder's one notice up").isTrue();
    }

    @Test
    @DisplayName("where git's notice covers the folder this one is not shown, and does not use the folder's notice up")
    void gitsNoticeIsTheFoldersOne() throws Exception {
        File repo = Files.createDirectory(tmp.resolve("clone")).toFile();
        RackTrustNotice.gitNoticeCovers = folder -> true;

        assertThat(announce(repo, 3)).isFalse();
        assertThat(shown).isEmpty();
        assertThat(TrustNotices.firstFor(repo)).as("git's notice can still be the first for this folder").isTrue();
    }

    @Test
    @DisplayName("the home folder is never offered for trust: a yes there would cover every clone beneath it")
    void homeIsNeverOffered() throws Exception {
        File home = Files.createDirectory(tmp.resolve("home")).toFile();
        File below = Files.createDirectory(home.toPath().resolve("download")).toFile();
        RackTrustNotice.ownHome = folder -> folder.equals(home);

        assertThat(announce(home, 2)).isFalse();
        assertThat(shown).isEmpty();
        assertThat(announce(below, 2)).as("a folder beneath home is an ordinary folder").isTrue();

        assertThat(homeBefore.test(new File(System.getProperty("user.home")))).as("production reads the real home").isTrue();
        assertThat(homeBefore.test(below)).isFalse();
    }

    @Test
    @DisplayName("git's notice covers a repository that waits, and no other folder: read from the disk and the trust store")
    void whatGitCovers() throws Exception {
        RackTrustNotice.gitNoticeCovers = gitBefore;
        WorkspaceTrust.clearForTest();
        File plain = Files.createDirectory(tmp.resolve("plain")).toFile();
        File repo = Files.createDirectory(tmp.resolve("repo")).toFile();
        Files.createDirectory(repo.toPath().resolve(".git"));
        File trustedRepo = Files.createDirectory(tmp.resolve("mine")).toFile();
        Files.createDirectory(trustedRepo.toPath().resolve(".git"));
        WorkspaceTrust.trust(trustedRepo);
        try {
            assertThat(RackTrustNotice.gitNoticeCovers.test(plain)).as("no repository: git says nothing here").isFalse();
            assertThat(RackTrustNotice.gitNoticeCovers.test(repo)).as("a repository nobody trusted").isTrue();
            assertThat(RackTrustNotice.gitNoticeCovers.test(trustedRepo)).as("git may run: it announces nothing").isFalse();
        } finally {
            WorkspaceTrust.clearForTest();
        }
    }

    @Test
    @DisplayName("the notice names the folder, counts the switches, and lists the code intelligence that waits with them")
    void theWords() throws Exception {
        File folder = new File(tmp.toFile(), "shared-drive");

        String[] alone = RackTrustNotice.noticeText(folder, 2, List.of());
        assertThat(alone[0]).isEqualTo(Bundle.RackTrustNotice_title()).contains("rack").contains("trusted");
        assertThat(alone[1]).isEqualTo(Bundle.RackTrustNotice_detail("shared-drive", "2"))
                .contains("shared-drive").contains("(2)").doesNotContain("hover");

        String[] both = RackTrustNotice.noticeText(folder, 1, List.of("TypeScript / JavaScript", "Rust"));
        assertThat(both[1]).contains("shared-drive").contains("(1)").contains("TypeScript / JavaScript, Rust")
                .contains("hover");

        File loud = new File(tmp.toFile(), "<html><img src=x>\nsecond line");
        assertThat(RackTrustNotice.noticeText(loud, 1, List.of())[1])
                .as("a folder's name reaches the notice as one line").doesNotContain("\n");
    }

    @Test
    @DisplayName("the languages named are the ones the editor reports for the folder")
    void theNoticeNamesWhatElseWaits() throws Exception {
        File folder = Files.createDirectory(tmp.resolve("typed")).toFile();
        intelligence = List.of("TypeScript / JavaScript");

        assertThat(announce(folder, 1)).isTrue();
        assertThat(named).containsExactly(List.of("TypeScript / JavaScript"));
        assertThat(lookedIn).containsExactly(folder);
    }

    @Test
    @DisplayName("mounting an untrusted folder's saved rack shows the notice for that folder with the count the status line gives")
    void theMountAnnounces() throws Exception {
        Path proj = Files.createDirectory(tmp.resolve("clone"));
        Files.writeString(proj.resolve(RackIO.DEFAULT_FILENAME), RUNNING_CLOCK, StandardCharsets.UTF_8);
        RackService.trusted = dir -> false;
        RackService.atRestNotice = recorder;
        RackService service = new RackService();
        Rack rack = service.getRack();
        try {
            rack.setProjectDir(proj.toFile());
            service.awaitPatchIdle();

            assertThat(shown).containsExactly(proj.toFile().getAbsoluteFile());
            assertThat(counted).containsExactly(1);
        } finally {
            rack.shutdown();
        }
    }

    @Test
    @DisplayName("a trusted folder's rack mounts as saved and announces nothing")
    void aTrustedMountIsQuiet() throws Exception {
        Path proj = Files.createDirectory(tmp.resolve("mine"));
        Files.writeString(proj.resolve(RackIO.DEFAULT_FILENAME), RUNNING_CLOCK, StandardCharsets.UTF_8);
        RackService.trusted = dir -> true;
        RackService.atRestNotice = recorder;
        RackService service = new RackService();
        Rack rack = service.getRack();
        try {
            rack.setProjectDir(proj.toFile());
            service.awaitPatchIdle();

            assertThat(shown).isEmpty();
        } finally {
            rack.shutdown();
        }
    }

    @Test
    @DisplayName("a grant through the notice reaches the rack: the probes that waited are asked again")
    void aGrantWakesTheRack() throws Exception {
        String src = org.nmox.studio.rack.GateSources.stripComments(Files.readString(
                Path.of("src/main/java/org/nmox/studio/rack/service/RackService.java"),
                StandardCharsets.UTF_8).replace("\r\n", "\n"));
        int ask = src.indexOf("private static void askTrust(File folder) {");
        assertThat(src.substring(ask, src.indexOf("\n    }\n", ask)))
                .as("the click asks the question every other door asks: a yes fires the grant listeners")
                .contains("WorkspaceTrust.requestTrust(folder);");
        assertThat(src).contains("WorkspaceTrust.addGrantListener(this::onTrustGranted);");
        int granted = src.indexOf("private void onTrustGranted(File granted) {");
        assertThat(src.substring(granted, src.indexOf("\n    }\n", granted))).contains("rack.reannounceProject();");
        int say = src.indexOf("private static void sayArrivedAtRest(File patch, int off) {");
        assertThat(src.substring(say, src.indexOf("\n    }\n", say)))
                .as("decided off the event thread: it reads the disk")
                .contains("PATCH_RP.post(() -> RackTrustNotice.announce(folder, off, trusted, atRestNotice, RackService::askTrust));");
    }
}
