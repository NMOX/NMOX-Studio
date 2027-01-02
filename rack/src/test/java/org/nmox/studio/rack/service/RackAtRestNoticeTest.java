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
import org.nmox.studio.core.trust.TrustRule;
import org.nmox.studio.rack.model.Rack;
import org.nmox.studio.rack.model.RackIO;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A folder whose own rack arrived at rest gets a notice whose click is the
 * trust question (3.17.0).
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
    private final List<File> withdrawn = new CopyOnWriteArrayList<>();
    private final List<Boolean> lookedOnEdt = new CopyOnWriteArrayList<>();
    private final List<File> asked = new ArrayList<>();
    private final List<File> lookedIn = new ArrayList<>();
    private List<String> intelligence = List.of();

    private Locale localeBefore;
    private Predicate<File> trustedBefore;
    private Predicate<File> gitBefore;
    private Function<File, List<String>> alsoBefore;
    private Predicate<File> homeBefore;
    private RackTrustNotice.Notice noticeBefore;
    private String userHomeBefore;

    private final RackTrustNotice.Notice recorder = (folder, off, waiting, click) -> {
        shown.add(folder);
        counted.add(off);
        named.add(waiting);
        clicks.add(click);
        return () -> withdrawn.add(folder);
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
        homeBefore = RackTrustNotice.ownFolder;
        userHomeBefore = System.getProperty("user.home");
        RackTrustNotice.forgetForTest();
        RackTrustNotice.gitNoticeCovers = folder -> false;
        RackTrustNotice.alsoWaiting = folder -> {
            lookedIn.add(folder);
            lookedOnEdt.add(java.awt.EventQueue.isDispatchThread());
            return intelligence;
        };
    }

    @AfterEach
    void restore() {
        Locale.setDefault(localeBefore);
        RackService.trusted = trustedBefore;
        RackTrustNotice.gitNoticeCovers = gitBefore;
        RackTrustNotice.alsoWaiting = alsoBefore;
        RackTrustNotice.ownFolder = homeBefore;
        RackService.atRestNotice = noticeBefore;
        System.clearProperty("nmox.shots.dir");
        System.setProperty("user.home", userHomeBefore);
        TrustNotices.forgetForTest();
        RackTrustNotice.forgetForTest();
        WorkspaceTrust.clearForTest();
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
    @DisplayName("the home folder and the default workspace are never offered for trust: a yes there would cover every clone and every new project beneath")
    void theOwnFoldersAreNeverOffered() throws Exception {
        File home = Files.createDirectory(tmp.resolve("home")).toFile();
        File workspace = Files.createDirectory(home.toPath().resolve("NMOX")).toFile();
        File below = Files.createDirectory(home.toPath().resolve("download")).toFile();
        File project = Files.createDirectory(workspace.toPath().resolve("app")).toFile();
        System.setProperty("user.home", home.getPath());   // production's own rule, over a home of this test's

        assertThat(announce(home, 2)).isFalse();
        assertThat(announce(workspace, 2)).isFalse();
        assertThat(shown).isEmpty();
        assertThat(announce(below, 2)).as("a folder beneath home is an ordinary folder").isTrue();
        assertThat(announce(project, 2)).as("and so is a project made in the default workspace").isTrue();
        assertThat(announce(tmp.toFile(), 2)).as("the folder above home is nobody's to grant: a yes there covers home")
                .isFalse();
    }

    @Test
    @DisplayName("git's notice covers a repository that waits, and no other folder: read from the disk and the trust store")
    void whatGitCovers() throws Exception {
        RackTrustNotice.gitNoticeCovers = gitBefore;
        WorkspaceTrust.clearForTest();
        String homeWas = System.getProperty("user.home");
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

            // a home folder kept in git: the chip finds home's .git from a folder beneath it. The
            // question there is about the folder itself, never about home, so git's notice has a
            // folder to offer and is the one shown; at home itself nothing is offered by either
            File homeRepo = Files.createDirectory(tmp.resolve("home")).toFile();
            Files.createDirectory(homeRepo.toPath().resolve(".git"));
            Files.writeString(homeRepo.toPath().resolve(".git/HEAD"), "ref: refs/heads/main\n");
            System.setProperty("user.home", homeRepo.getPath());
            WorkspaceTrust.forgetGitAnswers();
            File download = Files.createDirectory(homeRepo.toPath().resolve("download")).toFile();
            assertThat(WorkspaceTrust.start(homeRepo, true).answer())
                    .as("the fixture: nobody is asked about home").isEqualTo(TrustRule.StartAnswer.NEVER);
            assertThat(RackTrustNotice.gitNoticeCovers.test(homeRepo)).isFalse();
            assertThat(RackTrustNotice.gitNoticeCovers.test(download)).isTrue();
            GitChip chip = new GitChip();
            chip.aim(download);
            assertThat(chip.folderToAsk()).as("and what git's notice offers is that folder, not home").isEqualTo(download);
        } finally {
            System.setProperty("user.home", homeWas);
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

        assertThat(RackTrustNotice.noticeText(folder, 0, List.of())[1]).contains("shared-drive").contains("cables").doesNotContain("(0)");
        assertThat(RackTrustNotice.noticeText(folder, 0, List.of("Rust"))[1]).contains("cables").contains("hover").contains("for Rust,");

        File loud = new File(tmp.toFile(), "<html><img src=x>\nsecond line");
        assertThat(RackTrustNotice.noticeText(loud, 1, List.of())[1])
                .as("a folder's name reaches the notice as one line").doesNotContain("\n");
    }

    @Test
    @DisplayName("a folder named like markup paints as its own characters in every language: neither string of the notice begins with it")
    void aFolderNamedLikeMarkupIsNotRendered() throws Exception {
        File loud = new File(tmp.toFile(), "<html><img src=x onerror=y>");
        List<String> languages = new ArrayList<>(List.of(""));
        try (var bundles = Files.list(Path.of("src/main/resources/org/nmox/studio/rack/service"))) {
            bundles.map(p -> p.getFileName().toString())
                    .filter(n -> n.startsWith("Bundle_") && n.endsWith(".properties"))
                    .forEach(n -> languages.add(n.substring("Bundle_".length(), n.length() - ".properties".length())));
        }
        assertThat(languages).as("every shipped language").hasSizeGreaterThanOrEqualTo(15);
        for (String language : languages) {
            Locale.setDefault(language.isEmpty() ? Locale.ENGLISH : Locale.forLanguageTag(language));
            for (List<String> waiting : List.of(List.<String>of(), List.of("<html>Rust"))) {
                assertThat(RackTrustNotice.noticeText(loud, 0, waiting)[1]).as("the cables' sentence (" + language + ")")
                        .contains("<html><img src=x onerror=y>").doesNotStartWith("<").doesNotContain("{");
                for (String text : RackTrustNotice.noticeText(loud, 1, waiting)) {
                    assertThat(javax.swing.plaf.basic.BasicHTML.isHTMLString(text))
                            .as("Swing would render this as markup (" + language + "): " + text).isFalse();
                    assertThat(text).as(language).doesNotStartWith("<");
                }
                assertThat(RackTrustNotice.noticeText(loud, 1, waiting)[1])
                        .as("the name is there, as characters (" + language + ")").contains("<html><img src=x onerror=y>");
            }
        }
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
            javax.swing.SwingUtilities.invokeAndWait(() -> rack.setProjectDir(proj.toFile())); // as an aim arrives
            service.awaitPatchIdle();

            assertThat(shown).containsExactly(proj.toFile().getAbsoluteFile());
            assertThat(counted).containsExactly(1);
            assertThat(lookedOnEdt).as("deciding the notice reads the disk: never on the event thread")
                    .containsExactly(false);
        } finally {
            rack.shutdown();
        }
    }

    @Test
    @DisplayName("a rack whose cables alone wait has the notice too, once for an aim (ledger 147)")
    void theCablesAnnounce() throws Exception {
        Path proj = Files.createDirectory(tmp.resolve("download"));
        Files.writeString(proj.resolve(RackIO.DEFAULT_FILENAME), "{\"version\":1,\"devices\":[{\"type\":\"tempo\",\"state\":{}},"
                + "{\"type\":\"http\",\"state\":{}}],"
                + "\"cables\":[{\"fromDevice\":0,\"fromPort\":\"tick\",\"toDevice\":1,\"toPort\":\"send\"}]}", StandardCharsets.UTF_8);
        WorkspaceTrust.clearForTest();
        RackService.trusted = dir -> false;
        RackService.atRestNotice = recorder;
        RackService service = new RackService();
        Rack rack = service.getRack();
        try {
            javax.swing.SwingUtilities.invokeAndWait(() -> rack.setProjectDir(proj.toFile()));
            service.awaitPatchIdle();

            assertThat(shown).containsExactly(proj.toFile().getAbsoluteFile());
            assertThat(counted).as("no switch was left off").containsExactly(0);
        } finally {
            rack.shutdown();
        }
    }

    @Test
    @DisplayName("the notice a mount shows is wired to the question: its click asks production's own question about the folder it named")
    void theMountsNoticeAsksTheQuestion() throws Exception {
        Path proj = Files.createDirectory(tmp.resolve("clone"));
        Files.writeString(proj.resolve(RackIO.DEFAULT_FILENAME), RUNNING_CLOCK, StandardCharsets.UTF_8);
        WorkspaceTrust.clearForTest();
        RackService.atRestNotice = recorder;
        List<File> questioned = new CopyOnWriteArrayList<>();
        WorkspaceTrust.question = folder -> {
            questioned.add(folder);
            return false;
        };
        RackService service = new RackService();
        Rack rack = service.getRack();
        try {
            rack.setProjectDir(proj.toFile());
            service.awaitPatchIdle();
            assertThat(clicks).as("the fixture: the mount showed its notice").hasSize(1);
            assertThat(questioned).as("nothing is asked until it is clicked").isEmpty();

            clicks.get(0).run();

            assertThat(questioned).as("RackService hands the notice a click that reaches WorkspaceTrust.requestTrust")
                    .containsExactly(proj.toFile().getAbsoluteFile());
        } finally {
            WorkspaceTrust.resetQuestion();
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

    /** Counts how often the rack tells its devices about the project. */
    private static final class Listens extends org.nmox.studio.rack.model.RackDevice {

        final java.util.concurrent.atomic.AtomicInteger told = new java.util.concurrent.atomic.AtomicInteger();

        Listens() {
            super("test-listens", "LISTENS", "TEST", java.awt.Color.GRAY, 1);
        }

        @Override
        public void projectChanged(File dir) {
            told.incrementAndGet();
        }
    }

    @Test
    @DisplayName("a grant, through any door: the notice is withdrawn, the rack's probes are asked again, and the status line says the switches are still off")
    void aGrantIsHeard() throws Exception {
        Path proj = Files.createDirectory(tmp.resolve("clone"));
        Files.writeString(proj.resolve(RackIO.DEFAULT_FILENAME), RUNNING_CLOCK, StandardCharsets.UTF_8);
        WorkspaceTrust.clearForTest();
        RackService.atRestNotice = recorder;
        RackService service = new RackService();
        Rack rack = service.getRack();
        try {
            rack.setProjectDir(proj.toFile());
            service.awaitPatchIdle();
            assertThat(shown).as("the fixture: the store's own answer left this rack at rest")
                    .containsExactly(proj.toFile().getAbsoluteFile());
            Listens listens = new Listens();
            rack.addDevice(listens);
            int before = listens.told.get();
            List<String> said = new java.util.concurrent.CopyOnWriteArrayList<>();
            Heard.into(said); // not read off the status line: that is one line for the whole JVM

            WorkspaceTrust.trust(proj.toFile());   // what a yes at the dialog does, whichever door raised it
            service.awaitPatchIdle();              // the disk is read on the patch lane, the rest is the event thread's

            assertThat(withdrawn).as("the notice asked a question that has been answered")
                    .containsExactly(proj.toFile().getAbsoluteFile());
            assertThat(listens.told.get()).as("the probes that waited are asked again").isGreaterThan(before);
            assertThat(said).as("a yes does not start what arrived off, and says so")
                    .contains(Bundle.RackService_trustedStillOff("1"));
        } finally {
            Heard.stop();
            rack.shutdown();
        }
    }

    @Test
    @DisplayName("a grant for another folder withdraws nothing, and one for a folder above withdraws what it covers")
    void onlyACoveringGrantWithdraws() throws Exception {
        File parent = Files.createDirectory(tmp.resolve("work")).toFile();
        File folder = Files.createDirectory(parent.toPath().resolve("clone-other")).toFile();
        File sibling = Files.createDirectory(parent.toPath().resolve("clone")).toFile();   // a name the folder's begins with
        assertThat(announce(folder, 1)).isTrue();

        RackTrustNotice.granted(sibling);
        RackTrustNotice.granted(new File(folder, "inside"));
        assertThat(withdrawn).isEmpty();

        RackTrustNotice.granted(parent);
        assertThat(withdrawn).containsExactly(folder);
        RackTrustNotice.granted(parent);
        assertThat(withdrawn).as("once").hasSize(1);
    }
}
