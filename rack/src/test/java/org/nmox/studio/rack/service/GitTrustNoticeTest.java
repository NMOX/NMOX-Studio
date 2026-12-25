package org.nmox.studio.rack.service;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A repository nobody has trusted says so once when it is opened, and the
 * notice's click is the trust question for THAT repository (3.5.10).
 *
 * <p>3.5.7 left the question in the git chip's menu. A person opening their
 * own repository saw a branch with no count and nothing asking them
 * anything.
 */
class GitTrustNoticeTest {

    @TempDir
    Path dir;

    private final List<File> shown = new ArrayList<>();
    private final List<Runnable> clicks = new ArrayList<>();
    private final List<File> asked = new ArrayList<>();
    /** What the notice was told waits besides git, one entry per notice shown. */
    private final List<List<String>> named = new ArrayList<>();
    /** The folders the editor's answer was asked about, in order. */
    private final List<File> lookedIn = new ArrayList<>();
    private List<String> intelligence = List.of();

    @BeforeEach
    void freshSession() {
        TrustNotices.forgetForTest();
        GitChip.trusted = folder -> false;
        // nothing starts until the repository the folder is part of is trusted, and that folder may be asked about
        GitChip.verdictOf = folder -> new WorkspaceTrust.Start(WorkspaceTrust.StartAnswer.ASK,
                org.nmox.studio.core.util.GitFacts.repoRoot(folder), WorkspaceTrust.Git.NOT_ASKED, "", true);
        GitStatusLine.alsoWaiting = (root, aimed) -> {
            lookedIn.add(root);
            lookedIn.add(aimed);
            return intelligence;
        };
    }

    @AfterEach
    void theRealQuestionAgain() {
        GitChip.resetTrusted();
        GitChip.resetVerdictOf();
        GitStatusLine.alsoWaiting = TrustWaiters::all;
        System.clearProperty("nmox.shots.dir");
    }

    private File repo(String name) throws Exception {
        Path gitDir = dir.resolve(name).resolve(".git");
        Files.createDirectories(gitDir);
        Files.writeString(gitDir.resolve("HEAD"), "ref: refs/heads/main\n", StandardCharsets.UTF_8);
        return dir.resolve(name).toFile();
    }

    private boolean announce(GitChip chip) {
        return GitStatusLine.announceWaiting(chip, (root, waiting, click) -> {
            shown.add(root);
            named.add(waiting);
            clicks.add(click);
        }, asked::add);
    }

    @Test
    @DisplayName("the one notice names the code intelligence that waits with git, asked of the root and the aimed project")
    void theNoticeNamesWhatElseWaits() throws Exception {
        File repo = repo("typed");
        File app = new File(repo, "packages/app");
        Files.createDirectories(app.toPath());
        intelligence = List.of("TypeScript / JavaScript", "ESLint (JS / TS)");
        GitChip chip = new GitChip();
        chip.aim(app);

        assertThat(announce(chip)).isTrue();
        assertThat(named).containsExactly(List.of("TypeScript / JavaScript", "ESLint (JS / TS)"));
        assertThat(lookedIn).as("the repository, and the project aimed inside it").containsExactly(repo, app);

        assertThat(announce(chip)).as("once per folder: the second aim shows nothing").isFalse();
        assertThat(lookedIn).as("and reads nothing: the folder is looked in only for a notice that will be shown")
                .hasSize(2);
    }

    @Test
    @DisplayName("the notice says git alone when nothing else waits, and git with the languages by name when they do")
    void theWordsFollowWhatWaits() throws Exception {
        File repo = repo("worded");

        String[] alone = GitStatusLine.noticeText(repo, List.of());
        assertThat(alone[0]).isEqualTo(Bundle.GitStatusLine_trustNoticeTitle());
        assertThat(alone[1]).isEqualTo(Bundle.GitStatusLine_trustNoticeDetail("worded"));

        String[] both = GitStatusLine.noticeText(repo, List.of("TypeScript / JavaScript", "Rust"));
        assertThat(both[0]).isEqualTo(Bundle.GitStatusLine_trustNoticeTitleBoth())
                .contains("Git").contains("code intelligence");
        assertThat(both[1]).contains("worded").contains("TypeScript / JavaScript, Rust")
                .contains("hover").contains("change count");
    }

    @Test
    @DisplayName("with no editor to ask, nothing else is named: the lookup has no provider in this module")
    void withoutAnEditorNothingElseIsNamed() throws Exception {
        assertThat(TrustWaiters.all(repo("bare"), null)).isEmpty();
    }

    @Test
    @DisplayName("an untrusted repository is announced once, by its root, and the click asks about that root")
    void announcedOnce() throws Exception {
        File repo = repo("mine");
        File inside = new File(repo, "src");
        Files.createDirectories(inside.toPath());
        GitChip chip = new GitChip();
        chip.aim(inside); // aimed below the root: the config that matters is the repository's

        assertThat(announce(chip)).isTrue();
        assertThat(shown).containsExactly(repo);
        assertThat(asked).as("nothing is asked until the notice is clicked").isEmpty();

        clicks.get(0).run();
        assertThat(asked).containsExactly(repo);

        assertThat(announce(chip)).as("the same repository again, this session").isFalse();
        assertThat(shown).hasSize(1);
    }

    @Test
    @DisplayName("the click asks about the repository the notice named, not the one aimed by then")
    void theClickKeepsItsRepository() throws Exception {
        File first = repo("first");
        File second = repo("second");
        GitChip chip = new GitChip();
        chip.aim(first);
        announce(chip);
        chip.aim(second);
        announce(chip);

        clicks.get(0).run();
        assertThat(asked).containsExactly(first);
    }

    @Test
    @DisplayName("nothing is announced for a trusted repository, for a folder that is not one, or in a documentation run")
    void quietWhereNothingWaits() throws Exception {
        File trusted = repo("trusted");
        GitChip.trusted = folder -> true;
        GitChip chip = new GitChip();
        chip.aim(trusted);
        assertThat(announce(chip)).isFalse();

        GitChip.trusted = folder -> false;
        File plain = dir.resolve("plain").toFile();
        Files.createDirectories(plain.toPath());
        chip.aim(plain);
        assertThat(announce(chip)).isFalse();

        System.setProperty("nmox.shots.dir", "a picture shows the product, not this machine's trust store");
        chip.aim(repo("pictured"));
        assertThat(announce(chip)).isFalse();
        assertThat(shown).isEmpty();
        System.clearProperty("nmox.shots.dir");
        assertThat(announce(chip)).as("the documentation run did not use the folder's one notice up").isTrue();
    }

    @Test
    @DisplayName("the notice is about the folder git waits for, and there is none where that is the home folder: nobody is asked to trust it")
    void noNoticeOffersTheHomeFolder() throws Exception {
        File notes = repo("notes");
        File elsewhere = dir.resolve("the-repository").toFile();
        GitChip chip = new GitChip();
        chip.aim(notes);

        GitChip.verdictOf = folder -> new WorkspaceTrust.Start(WorkspaceTrust.StartAnswer.NEVER, elsewhere, WorkspaceTrust.Git.NOT_ASKED, "", false);
        assertThat(announce(chip)).as("git waits for a folder nobody is offered").isFalse();
        assertThat(chip.folderToAsk()).isNull();
        assertThat(chip.neverAsked()).isEqualTo(elsewhere);

        GitChip.verdictOf = folder -> new WorkspaceTrust.Start(WorkspaceTrust.StartAnswer.ASK, elsewhere, WorkspaceTrust.Git.NOT_ASKED, "", false);
        assertThat(announce(chip)).isTrue();
        assertThat(shown).as("the folder whose configuration git would read, not the one aimed").containsExactly(elsewhere);
        clicks.get(0).run();
        assertThat(asked).containsExactly(elsewhere);
        assertThat(chip.neverAsked()).isNull();
    }

    @Test
    @DisplayName("wiring: an aim that changed announces before the count, and the chip hears a grant only while it is in the status bar")
    void wiring() throws Exception {
        // comments stripped (3.5.13): each line below could be commented out and
        // still be found in the file, and a review named four mutants that lived so
        String src = org.nmox.studio.rack.GateSources.stripComments(Files.readString(
                Path.of("src/main/java/org/nmox/studio/rack/service/GitStatusLine.java"),
                StandardCharsets.UTF_8).replace("\r\n", "\n"));
        int onAim = src.indexOf("private void onAim() {");
        String body = src.substring(onAim, src.indexOf("\n        }\n", onAim));
        int announce = body.indexOf("announceWaiting(chip, NOTICE, GitStrip::askTrust);");
        assertThat(announce).as("the aim announces").isPositive();
        assertThat(body.indexOf("if (changed) {")).as("only when the aim changed").isBetween(0, announce);

        int add = src.indexOf("public void addNotify() {");
        assertThat(src.substring(add, src.indexOf("\n        }\n", add)))
                .contains("WorkspaceTrust.addGrantListener(onGrant);");
        int remove = src.indexOf("public void removeNotify() {");
        assertThat(src.substring(remove, src.indexOf("\n        }\n", remove)))
                .as("added and removed with the component: a status bar rebuilt does not leave a listener behind")
                .contains("WorkspaceTrust.removeGrantListener(onGrant);");

        assertThat(src).as("the folder's name reaches the notice as one line of ordinary characters")
                .contains("org.nmox.studio.core.util.PlainText.visible(root.getName()), 80)");
        int notice = src.indexOf("static boolean announceWaiting(");
        assertThat(src.substring(notice, src.indexOf("\n    }\n", notice)))
                .as("the notice and its click are about the folder that may be asked about")
                .contains("File folder = chip.folderToAsk();")
                .contains("out.show(folder, intelligence, () -> ask.accept(folder));");
        int grant = src.indexOf("onGrant = dir -> RP.post(() -> {");
        assertThat(grant).as("a grant is acted on").isPositive();
        assertThat(src.substring(grant, src.indexOf("});", grant)))
                .as("it takes the count the chip was waiting for").contains("refreshCount();");
        int ask = src.indexOf("private void askTrust() {");
        assertThat(src.substring(ask, src.indexOf("\n        }\n", ask)))
                .as("the menu's row only asks: the count is the grant listener's, once (it ran git status twice)")
                .contains("File folder = chip.folderToAsk();").contains("WorkspaceTrust.requestTrustHere(folder);")
                .doesNotContain("requestTrust(root)").doesNotContain("refreshCount");
    }
}
