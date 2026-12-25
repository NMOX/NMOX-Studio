package org.nmox.studio.rack.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.rack.model.Rack;
import org.nmox.studio.rack.service.WorkspaceTrust.StartAnswer;

/**
 * One rule for "is this trusted", by where the folder really is (3.17.0).
 * Tools went by the real path while the cables, the notice and MAESTRO went
 * by the name, so a project opened through a link was trusted for every
 * tool while its cables carried nothing, and the notice that said so led to
 * a question already answered.
 */
@DisabledOnOs(value = OS.WINDOWS, disabledReason = "makes symbolic links")
class TrustThroughAnotherNameTest {

    private static final String RACK = "{\"version\":1,\"devices\":["
            + "{\"type\":\"tempo\",\"state\":{\"rate\":\"0\",\"running\":\"true\"}},"
            + "{\"type\":\"http\",\"state\":{\"method\":\"0\",\"url\":\"http://127.0.0.1:9/never\"}}],"
            + "\"cables\":[{\"fromDevice\":0,\"fromPort\":\"tick\",\"toDevice\":1,\"toPort\":\"send\"}]}";

    @TempDir
    Path tmp;

    private String homeBefore;
    private Path home;
    private final List<String> asked = new CopyOnWriteArrayList<>();
    private final List<String> said = new CopyOnWriteArrayList<>();

    @BeforeEach
    void aHomeOfOurOwn() throws Exception {
        homeBefore = System.getProperty("user.home");
        home = Files.createDirectory(tmp.toRealPath().resolve("home"));
        System.setProperty("user.home", home.toString());
        WorkspaceTrust.clearForTest();
        TrustNotices.forgetForTest();
        SpokenRefusal.heard = said::add;
        WorkspaceTrust.question = folder -> {
            asked.add(home.relativize(folder.toPath()).toString());
            return WorkspaceTrust.trust(folder);
        };
    }

    @AfterEach
    void restore() {
        SpokenRefusal.resetHeard();
        WorkspaceTrust.resetQuestion();
        WorkspaceTrust.clearForTest();
        System.setProperty("user.home", homeBefore);
    }

    private Path project(String path) throws Exception {
        Path app = Files.createDirectories(home.resolve(path));
        Files.writeString(app.resolve(".nmoxrack.json"), RACK);
        return app;
    }

    /** Opens the folder through the product's own door and answers yes to whatever is asked, once. */
    private void opensAndCarries(File open, int questions) throws Exception {
        RackService service = new RackService();
        Rack rack = service.getRack();
        try {
            service.openProject(open);
            service.awaitPatchIdle();
            java.awt.EventQueue.invokeAndWait(() -> {
            });
            if (questions > 0) {
                assertThat(rack.cablesCarry()).as("nobody has said yes yet").isFalse();
            }

            assertThat(WorkspaceTrust.requestTrust(rack.getProjectDir())).isTrue();

            assertThat(asked).hasSize(questions);
            assertThat(WorkspaceTrust.start(rack.getProjectDir(), true).answer()).isEqualTo(StartAnswer.STARTS);
            assertThat(WorkspaceTrust.isTrusted(rack.getProjectDir())).isTrue();
            assertThat(rack.cablesCarry()).as("the tools start, so the cables carry").isTrue();
            assertThat(WorkspaceTrust.requestTrust(rack.getProjectDir())).isTrue();
            assertThat(asked).as("and nothing more is asked").hasSize(questions);
            assertThat(said).as("no refusal").noneMatch(line -> line.startsWith("Nothing was started"));
        } finally {
            rack.shutdown();
        }
    }

    @Test
    @DisplayName("an ordinary project: one yes, and the cables carry")
    void ordinary() throws Exception {
        opensAndCarries(project("plain/app").toFile(), 1);
    }

    @Test
    @DisplayName("part of a repository opened through a link: one yes to the repository, and the cables carry")
    void partOfARepositoryThroughALink() throws Exception {
        Path mono = GitFixtures.repository(home.resolve("disk/mono"));
        project("disk/mono/packages/app");
        Files.createSymbolicLink(home.resolve("code"), home.resolve("disk"));

        opensAndCarries(home.resolve("code/mono/packages/app").toFile(), 1);

        assertThat(asked).containsExactly(home.relativize(mono).toString());
    }

    @Test
    @DisplayName("already trusted by its other name: nothing is asked, and the cables carry")
    void alreadyTrustedByItsOtherName() throws Exception {
        Path app = project("disk/app");
        Files.createSymbolicLink(home.resolve("code"), home.resolve("disk"));
        WorkspaceTrust.trust(app.toFile());

        opensAndCarries(home.resolve("code/app").toFile(), 0);
    }

    @Test
    @DisplayName("a yes an earlier version stored under a link's name counts for the folder it leads to, by either name")
    void anOldYesUnderALinksName() throws Exception {
        Path app = project("disk/app");
        Files.createSymbolicLink(home.resolve("code"), home.resolve("disk"));
        WorkspaceTrust.storeAsAnOlderVersionDid(home.resolve("code/app").toFile());

        assertThat(WorkspaceTrust.isTrusted(app.toFile())).isTrue();
        opensAndCarries(home.resolve("code/app").toFile(), 0);
    }

    @Test
    @DisplayName("a trusted link pointed somewhere else: the answer kept for the cables is gone in a few seconds, and a tool's own question has none")
    void aLinkPointedElsewhere() throws Exception {
        Path app = project("app");
        Path stranger = project("downloads/clone");
        Path link = Files.createSymbolicLink(home.resolve("current"), app);
        WorkspaceTrust.trust(app.toFile());
        assertThat(WorkspaceTrust.isTrusted(link.toFile())).isTrue();

        Files.delete(link);
        Files.createSymbolicLink(link, stranger);

        assertThat(WorkspaceTrust.start(link.toFile(), true).answer()).isEqualTo(StartAnswer.ASK);
        long until = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(6);
        while (WorkspaceTrust.isTrusted(link.toFile()) && System.nanoTime() < until) {
            Thread.sleep(100);
        }
        assertThat(WorkspaceTrust.isTrusted(link.toFile())).isFalse();
    }

    @Test
    @DisplayName("another letter case, on a disk that does not tell them apart: the same folder")
    void letterCase() throws Exception {
        Path app = project("Code/App");
        assumeTrue(Files.exists(home.resolve("code/app")), "this disk tells letter cases apart");
        WorkspaceTrust.trust(app.toFile());

        opensAndCarries(home.resolve("code/app").toFile(), 0);
    }

    @Test
    @DisplayName("part of a repository in another letter case: one yes, and the cables carry")
    void letterCaseOfPartOfARepository() throws Exception {
        GitFixtures.repository(home.resolve("Mono"));
        project("Mono/packages/app");
        assumeTrue(Files.exists(home.resolve("mono")), "this disk tells letter cases apart");

        opensAndCarries(home.resolve("mono/packages/app").toFile(), 1);
    }

    @Test
    @DisplayName("the notice that a rack waits for trust is not shown for a folder trusted by its other name")
    void noNoticeForAnAnsweredQuestion() throws Exception {
        Path app = project("disk/app");
        Files.createSymbolicLink(home.resolve("code"), home.resolve("disk"));
        WorkspaceTrust.trust(app.toFile());
        AtomicInteger shown = new AtomicInteger();

        RackTrustNotice.announce(home.resolve("code/app").toFile(), 2, WorkspaceTrust::isTrusted, (a, b, c, click) -> {
            shown.incrementAndGet();
            return () -> {
            };
        }, folder -> {
        });

        assertThat(shown).hasValue(0);
    }

    @Test
    @DisplayName("a link inside a trusted project that leads out of it is not trusted by its name, for anyone")
    void aLinkThatLeadsOut() throws Exception {
        Path app = project("app");
        Path elsewhere = project("elsewhere");
        WorkspaceTrust.trust(app.toFile());
        File link = Files.createSymbolicLink(app.resolve("vendor"), elsewhere).toFile();

        assertThat(WorkspaceTrust.isTrusted(link)).isFalse();
        assertThat(WorkspaceTrust.isTrusted(new File(link, "not/made/yet"))).isFalse();
        assertThat(WorkspaceTrust.start(link, true).answer()).isEqualTo(StartAnswer.ASK);
        assertThat(WorkspaceTrust.start(new File(link, "not/made/yet"), true).answer()).isEqualTo(StartAnswer.ASK);
        Rack rack = new Rack();
        rack.setProjectDir(link);
        try {
            assertThat(rack.cablesCarry()).isFalse();
        } finally {
            rack.shutdown();
        }
        assertThat(WorkspaceTrust.isTrusted(app.resolve("not/made/yet").toFile()))
                .as("a folder that is not there yet, really inside the trusted one").isTrue();
    }

    @Test
    @DisplayName("a link that leads nowhere: nothing starts, nothing is asked, and the sentence says so")
    void aLinkThatLeadsNowhere() throws Exception {
        Path app = project("app");
        WorkspaceTrust.trust(app.toFile());
        File link = Files.createSymbolicLink(app.resolve("gone"), home.resolve("nowhere")).toFile();

        assertThat(WorkspaceTrust.isTrusted(link)).isFalse();
        assertThat(WorkspaceTrust.start(link, true).answer()).isEqualTo(StartAnswer.GONE);
        assertThat(WorkspaceTrust.requestTrust(link)).isFalse();
        assertThat(WorkspaceTrust.trust(link)).isFalse();

        assertThat(asked).isEmpty();
        assertThat(said).singleElement().asString().contains(link.getPath()).contains("leads nowhere");
    }

    @Test
    @DisplayName("a yes given through a link stays with the folder it was given for when the link is pointed elsewhere")
    void aYesDoesNotFollowTheLink() throws Exception {
        Path one = project("disk/one");
        Path two = project("disk/two");
        Path link = Files.createSymbolicLink(home.resolve("current"), one);
        assertThat(WorkspaceTrust.requestTrust(link.toFile())).isTrue();
        assertThat(WorkspaceTrust.isTrusted(link.toFile())).isTrue();

        Files.createSymbolicLink(home.resolve("next"), two);
        Files.move(home.resolve("next"), link, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        WorkspaceTrust.forgetGitAnswers(); // the rack was aimed again

        assertThat(WorkspaceTrust.isTrusted(link.toFile())).isFalse();
        assertThat(WorkspaceTrust.start(link.toFile(), true).answer()).isEqualTo(StartAnswer.ASK);
        assertThat(WorkspaceTrust.isTrusted(one.toFile())).isTrue();
    }

    @Test
    @DisplayName("an answer about trust is not gone by once a yes is stored, on the event thread either")
    void aYesIsSeenAtOnce() throws Exception {
        File app = project("app").toFile();
        boolean[] seen = new boolean[2];
        java.awt.EventQueue.invokeAndWait(() -> seen[0] = WorkspaceTrust.isTrusted(app));
        WorkspaceTrust.trust(app);
        java.awt.EventQueue.invokeAndWait(() -> seen[1] = WorkspaceTrust.isTrusted(app));

        assertThat(seen).containsExactly(false, true);
    }
}
