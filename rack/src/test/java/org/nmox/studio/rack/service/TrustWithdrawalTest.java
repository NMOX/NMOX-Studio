package org.nmox.studio.rack.service;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.core.process.StartedIn;
import org.nmox.studio.core.trust.TrustRule;
import org.nmox.studio.core.trust.TrustRule.Above;
import org.nmox.studio.core.trust.TrustRuleFixtures;

import static org.assertj.core.api.Assertions.assertThat;

/** A yes taken back (3.24.0): out of the store, what it let run is over, and the next start asks. */
class TrustWithdrawalTest {

    @TempDir
    Path tmp;

    private final List<Process> started = new ArrayList<>();
    private final List<String> order = new ArrayList<>();
    private Runnable realStop;
    private java.util.function.Supplier<File> realAim;
    private File aimed;

    @BeforeEach
    void seams() {
        WorkspaceTrust.clearForTest();
        realStop = TrustWithdrawal.stopRack;
        realAim = TrustWithdrawal.aim;
        TrustWithdrawal.stopRack = () -> order.add("rack stopped");
        TrustWithdrawal.aim = () -> aimed;
    }

    @AfterEach
    void theRealOnes() {
        TrustWithdrawal.stopRack = realStop;
        TrustWithdrawal.aim = realAim;
        started.forEach(Process::destroyForcibly);
        WorkspaceTrust.clearForTest();
    }

    private File folder(String name) throws Exception {
        return Files.createDirectories(tmp.resolve(name)).toRealPath().toFile();
    }

    private Process running(File dir) throws Exception {
        Process p = StartedIn.start(dir, new ProcessBuilder(
                File.separatorChar == '\\' ? List.of("ping", "-n", "60", "127.0.0.1") : List.of("sleep", "60"))
                .redirectOutput(ProcessBuilder.Redirect.DISCARD));
        started.add(p);
        return p;
    }

    @Test
    @DisplayName("the folder leaves the list and the store, so that neither this session nor the next trusts it, and what lies in it goes with it")
    void outOfTheStore() throws Exception {
        File a = folder("a");
        File b = folder("b");
        File inside = folder("a/packages/app");
        WorkspaceTrust.trust(a);
        WorkspaceTrust.trust(b);
        assertThat(WorkspaceTrust.trustedFolders()).containsExactly(a, b);
        assertThat(WorkspaceTrust.isTrusted(inside)).isTrue();

        assertThat(TrustWithdrawal.withdrawNow(List.of(a)))
                .isEqualTo("Folders whose trust was taken back: 1. Programs stopped there: 0.");

        assertThat(WorkspaceTrust.trustedFolders()).containsExactly(b);
        assertThat(WorkspaceTrust.isTrusted(a)).isFalse();
        assertThat(WorkspaceTrust.isTrusted(inside)).isFalse();
        assertThat(WorkspaceTrust.isTrusted(b)).isTrue();
        assertThat(WorkspaceTrust.startHere(a, true).answer()).as("the next start asks")
                .isEqualTo(TrustRule.StartAnswer.ASK);
        assertThat(TrustRuleFixtures.stored()).as("what the next start of the app will read").containsExactly(b.getPath());
    }

    @Test
    @DisplayName("what runs in the folder is ended, wherever in it; what runs beside it, and where another yes still covers it, is not")
    void whatItLetRunIsOver() throws Exception {
        File a = folder("a");
        File sub = folder("a/sub");
        File own = folder("a/own");
        File beside = folder("a-beside");
        WorkspaceTrust.trust(a);
        WorkspaceTrust.trust(own);
        WorkspaceTrust.trust(beside);
        Process inA = running(a);
        Process inSub = running(sub);
        Process inOwn = running(own);
        Process inBeside = running(beside);
        aimed = sub;

        assertThat(TrustWithdrawal.withdrawNow(List.of(a)))
                .isEqualTo("Folders whose trust was taken back: 1. Programs stopped there: 2.");

        assertThat(inA.isAlive()).isFalse();
        assertThat(inSub.isAlive()).isFalse();
        assertThat(inOwn.isAlive()).as("trusted for itself").isTrue();
        assertThat(inBeside.isAlive()).isTrue();
        assertThat(order).as("the rack works in the folder").containsExactly("rack stopped");
    }

    @Test
    @DisplayName("a start that was allowed before and happens after does not run, with a sentence that says why; a new yes ends that, and a folder nobody trusted is not judged here")
    void aStartThatCameLate() throws Exception {
        File a = folder("a");
        File sub = folder("a/sub");
        WorkspaceTrust.trust(a);
        assertThat(StartedIn.refusal(sub)).isNull();
        TrustWithdrawal.withdrawNow(List.of(a));

        assertThat(org.assertj.core.api.Assertions.catchThrowable(() -> running(sub)))
                .isInstanceOf(StartedIn.TakenBack.class)
                .hasMessage("Nothing was started in " + sub.getPath() + ": its trust was taken back. Start it again to be asked again.");
        List<String> lines = new ArrayList<>();
        List<Integer> codes = new ArrayList<>();
        org.nmox.studio.rack.engine.CommandExecutor.run("Run", a, java.util.Map.of(), List.of("no-such-tool"), lines::add, codes::add);
        assertThat(lines).singleElement().asString().startsWith("Nothing was started in " + a.getPath());
        assertThat(codes).containsExactly(-1);
        assertThat(StartedIn.refusal(folder("never-asked-about"))).isNull();

        WorkspaceTrust.trust(sub);
        assertThat(running(sub).isAlive()).isTrue();
        assertThat(StartedIn.refusal(a)).as("the yes was for the folder in it").isNotNull();
    }

    @Test
    @DisplayName("one that is forked at the very moment is ended: the fence is asked again once it is on the list")
    void aStartAtTheVeryMoment() throws Exception {
        File a = folder("a");
        WorkspaceTrust.trust(a);
        ProcessBuilder slow = new ProcessBuilder(File.separatorChar == '\\' ? List.of("ping", "-n", "60", "127.0.0.1") : List.of("sleep", "60"))
                .redirectOutput(ProcessBuilder.Redirect.DISCARD);
        java.util.concurrent.atomic.AtomicInteger asked = new java.util.concurrent.atomic.AtomicInteger();
        List<Process> seen = new ArrayList<>();
        StartedIn.fence(f -> {
            if (asked.incrementAndGet() == 1) {
                return null; // it was trusted when it was asked about
            }
            seen.addAll(StartedIn.running(a::equals));
            return "taken back";
        });
        try {
            assertThat(org.assertj.core.api.Assertions.catchThrowable(() -> StartedIn.start(a, slow))).hasMessage("taken back");
        } finally {
            StartedIn.fence(TrustWithdrawal::refusal);
        }
        assertThat(seen).hasSize(1);
        assertThat(seen.get(0).waitFor(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
    }

    @Test
    @DisplayName("the second OK does not wait for the first one's programs, and a step that fails keeps no other from being taken")
    void trustGoesAtOnce() throws Exception {
        File a = folder("a");
        File b = folder("b");
        WorkspaceTrust.trust(a);
        WorkspaceTrust.trust(b);
        Process inA = running(a);
        aimed = a;
        java.util.concurrent.CountDownLatch held = new java.util.concurrent.CountDownLatch(1);
        TrustWithdrawal.stopRack = () -> {
            try {
                held.await(20, java.util.concurrent.TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            throw new IllegalStateException("the rack's own");
        };
        TrustWithdrawal.withdraw(List.of(a));
        TrustWithdrawal.withdraw(List.of(b));
        long until = System.nanoTime() + 10_000_000_000L;
        while (!WorkspaceTrust.trustedFolders().isEmpty() && System.nanoTime() < until) {
            Thread.sleep(10);
        }
        assertThat(WorkspaceTrust.trustedFolders()).isEmpty();
        assertThat(inA.isAlive()).as("the first is still at it").isTrue();
        assertThat(StartedIn.refusal(b)).as("nothing starts in the second meanwhile, though its programs are not looked at yet")
                .contains("its trust was taken back");
        held.countDown();
        assertThat(inA.waitFor(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
    }

    @Test
    @DisplayName("a folder inside another trusted one keeps its trust and what it runs, and the rack is left alone")
    void stillCovered() throws Exception {
        File a = folder("a");
        File sub = folder("a/sub");
        WorkspaceTrust.trust(a);
        WorkspaceTrust.trust(sub);
        Process inSub = running(sub);
        aimed = sub;

        TrustWithdrawal.withdrawNow(List.of(sub));

        assertThat(WorkspaceTrust.trustedFolders()).containsExactly(a);
        assertThat(WorkspaceTrust.isTrusted(sub)).isTrue();
        assertThat(inSub.isAlive()).isTrue();
        assertThat(order).isEmpty();
    }

    @Test
    @DisplayName("whoever listens is told once everything is over, with the folders; one that throws does not keep the rest from hearing")
    void listenersHearAfterwards() throws Exception {
        File a = folder("a");
        WorkspaceTrust.trust(a);
        Process inA = running(a);
        List<Object> heard = new ArrayList<>();
        Consumer<Collection<File>> bad = f -> {
            throw new IllegalStateException("a listener's own");
        };
        Consumer<Collection<File>> good = f -> {
            heard.addAll(f);
            heard.add(inA.isAlive());
            heard.add(WorkspaceTrust.isTrusted(a));
        };
        TrustWithdrawal.addListener(bad);
        TrustWithdrawal.addListener(good);
        try {
            TrustWithdrawal.withdrawNow(List.of(a));
        } finally {
            TrustWithdrawal.removeListenerForTest(bad);
            TrustWithdrawal.removeListenerForTest(good);
        }
        assertThat(heard).containsExactly(a, false, false);
    }

    @Test
    @DisplayName("a cable or a clock does not raise the question after it, in the folder or in one inside it; a press does, and a new yes ends that")
    void aRelayedStartDoesNotAsk() throws Exception {
        File a = folder("a");
        File sub = folder("a/sub");
        WorkspaceTrust.trust(a);
        TrustWithdrawal.withdrawNow(List.of(a));
        List<File> asked = new ArrayList<>();
        java.util.function.Predicate<File> question = asked::add;

        for (File f : List.of(a, sub)) {
            TrustAnswers.asRelayed(() -> assertThat(TrustAnswers.ask(f, question)).isFalse());
        }
        assertThat(asked).isEmpty();
        assertThat(TrustAnswers.ask(sub, question)).as("a press").isTrue();
        assertThat(asked).containsExactly(sub);

        WorkspaceTrust.trust(a);
        TrustWithdrawal.withdrawNow(List.of(a));
        assertThat(TrustAnswers.keptSafe(sub)).isTrue();
        WorkspaceTrust.trust(folder("elsewhere"));
        assertThat(TrustAnswers.keptSafe(sub)).isFalse();
    }

    @Test
    @DisplayName("what was allowed above the folder goes with it, unless another trusted folder lies there too")
    void whatWasAllowedAbove() throws Exception {
        File shared = folder("shared");
        File alone = folder("alone");
        File one = folder("shared/one");
        File two = folder("shared/two");
        File three = folder("alone/three");
        for (File f : List.of(one, two, three)) {
            WorkspaceTrust.trust(f);
        }
        Files.writeString(shared.toPath().resolve(".npmrc"), "x");
        Files.writeString(alone.toPath().resolve(".npmrc"), "x");
        WorkspaceTrust.allowAbove(one, List.of(new Above(shared, List.of(".npmrc"))));
        WorkspaceTrust.allowAbove(three, List.of(new Above(alone, List.of(".npmrc"))));
        TrustRuleFixtures.awaitWake();

        TrustWithdrawal.withdrawNow(List.of(one, three));

        assertThat(WorkspaceTrust.allowedAbove(shared)).as("two is trusted and lies there").isTrue();
        assertThat(WorkspaceTrust.allowedAbove(alone)).isFalse();
        TrustRuleFixtures.readAboveAgain();
        assertThat(WorkspaceTrust.allowedAbove(shared)).isTrue();
        assertThat(WorkspaceTrust.allowedAbove(alone)).as("nor in the next session").isFalse();
    }

    @Test
    @DisplayName("a yes an older version stored for the home folder is not on the list: nothing goes by it")
    void anUnusedYesIsNotListed() {
        File home = new File(System.getProperty("user.home"));
        TrustRuleFixtures.asAnOlderVersionStored(home);
        assertThat(WorkspaceTrust.setAside()).contains(home);
        assertThat(WorkspaceTrust.trustedFolders()).isEmpty();
    }

    @Test
    @DisplayName("a folder that was deleted is gone; one that is there is not")
    void gone() throws Exception {
        assertThat(TrustWithdrawal.isGone(folder("here"))).isFalse();
        assertThat(TrustWithdrawal.isGone(tmp.resolve("deleted/project").toFile())).isTrue();
    }

    @Test
    @EnabledOnOs(value = {OS.MAC, OS.LINUX}, disabledReason = "COVERED_BY(TrustWithdrawalTest#outOfReachOnWindows): a drive or a share there")
    @DisplayName("a folder on a disk that is not connected is out of reach, not gone")
    void outOfReach() {
        for (String away : List.of("/Volumes/No Such Disk 7/project", "/Volumes/No Such Disk 7", "/mnt/none-7/project",
                "/media/nobody-7/Disk/project", "/run/media/nobody-7/Disk/project", "/net/none-7/project")) {
            assertThat(TrustWithdrawal.isGone(new File(away))).as(away).isFalse();
        }
    }

    @Test
    @EnabledOnOs(value = OS.WINDOWS, disabledReason = "COVERED_BY(TrustWithdrawalTest#outOfReach): a mount elsewhere")
    @DisplayName("on Windows a drive or a share that is away is out of reach, not gone")
    void outOfReachOnWindows() {
        for (String away : List.of("Q:\\project", "\\\\no-such-server-7\\share\\project")) {
            assertThat(TrustWithdrawal.isGone(new File(away))).as(away).isFalse();
        }
    }
}
