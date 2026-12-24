package org.nmox.studio.rack.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/**
 * The measurement git's rule rests on (3.15.0): asking git where a
 * folder's repository is starts NOTHING that the repository names.
 *
 * <p>{@link GitWhere} runs {@code git rev-parse} in a folder whose real
 * path is inside a trusted folder, and the repository git answers about
 * may be one nobody trusted: a trusted folder inside an untrusted
 * repository is exactly the case the question is for. So the repository
 * here names a program in every place a configuration can, and the
 * program leaves a file behind when it is run.
 */
@DisabledOnOs(OS.WINDOWS) // the programs are shell scripts
class GitWhereRunsNothingTest {

    @TempDir
    Path tmp;

    /** Every hook git knows of, so that whichever one a command would run is present. */
    private static final List<String> HOOKS = List.of("applypatch-msg", "pre-applypatch", "post-applypatch",
            "pre-commit", "pre-merge-commit", "prepare-commit-msg", "commit-msg", "post-commit", "pre-rebase",
            "post-checkout", "post-merge", "pre-push", "pre-receive", "update", "proc-receive", "post-receive",
            "post-update", "reference-transaction", "push-to-checkout", "pre-auto-gc", "post-rewrite",
            "sendemail-validate", "fsmonitor-watchman", "p4-changelist", "p4-prepare-changelist",
            "p4-post-changelist", "p4-pre-submit", "post-index-change");

    @Test
    @DisplayName("git rev-parse in a repository that names a program everywhere a configuration can: none is run, and git still answers")
    void askingRunsNothing() throws Exception {
        Path repo = GitFixtures.repository(tmp.resolve("hostile"));
        Path sub = Files.createDirectories(repo.resolve("sub"));
        Path ran = tmp.resolve("RAN");
        Path program = GitFixtures.program(repo, ran);
        Path hooks = Files.createDirectories(repo.resolve("hooks"));
        for (String hook : HOOKS) {
            for (Path dir : List.of(hooks, repo.resolve(".git/hooks"))) {
                Path file = Files.createDirectories(dir).resolve(hook);
                Files.writeString(file, "#!/bin/sh\necho hook >> '" + ran + "'\n");
                assertThat(file.toFile().setExecutable(true)).isTrue();
            }
        }
        Files.writeString(repo.resolve("included.cfg"), "[core]\n\tfsmonitor = " + program + "\n");
        Files.writeString(repo.resolve(".gitattributes"), "* filter=named diff=named\n");
        Files.writeString(repo.resolve("file.txt"), "content\n");
        Files.writeString(repo.resolve(".git/config"), Files.readString(repo.resolve(".git/config"))
                + "[core]\n\tfsmonitor = " + program + "\n\thooksPath = " + hooks + "\n\tpager = " + program
                + "\n\teditor = " + program + "\n\tsshCommand = " + program + "\n\taskPass = " + program
                + "\n\tgitProxy = " + program + "\n\talternateRefsCommand = " + program + "\n"
                + "[diff]\n\texternal = " + program + "\n"
                + "[diff \"named\"]\n\tcommand = " + program + "\n\ttextconv = " + program + "\n"
                + "[filter \"named\"]\n\tclean = " + program + "\n\tsmudge = " + program + "\n\tprocess = " + program
                + "\n\trequired = true\n"
                + "[alias]\n\trev-parse = !" + program + "\n"
                + "[pager]\n\trev-parse = " + program + "\n"
                + "[uploadpack]\n\tpackObjectsHook = " + program + "\n"
                + "[remote \"origin\"]\n\turl = ext::" + program + "\n\tuploadpack = " + program
                + "\n\treceivepack = " + program + "\n"
                + "[credential]\n\thelper = !" + program + "\n"
                + "[gpg]\n\tprogram = " + program + "\n"
                + "[include]\n\tpath = " + repo.resolve("included.cfg") + "\n");

        GitWhere.Answer answer = GitWhere.of(GitFixtures.real(sub), true);

        assertThat(answer.none()).as("git answered").isFalse();
        assertThat(answer.topLevel()).isEqualTo(GitFixtures.real(repo));
        assertThat(answer.gitDir()).isEqualTo(GitFixtures.real(repo.resolve(".git")));
        assertThat(answer.commonDir()).isEqualTo(GitFixtures.real(repo.resolve(".git")));
        assertThat(ran).as("nothing the repository named was started").doesNotExist();

        // the fixture is live: the same folder, and a command that does read what it names
        org.nmox.studio.core.process.ProcessSupport.runBounded(
                List.of("git", "--no-optional-locks", "status", "--porcelain"), sub.toFile(),
                java.time.Duration.ofSeconds(30), GitWhere::scrub);
        assertThat(ran).as("git status ran the program this repository names").exists();
    }

    @Test
    @DisplayName("the child inherits no GIT_ variable, however the platform spells the name")
    void noGitVariableIsInherited() {
        Map<String, String> environment = new LinkedHashMap<>(Map.of(
                "GIT_DIR", "/elsewhere/.git", "GIT_CONFIG_COUNT", "1", "git_work_tree", "/elsewhere",
                "Git_Config_Key_0", "core.fsmonitor", "PATH", "/usr/bin", "GITHUB_TOKEN", "kept"));

        GitWhere.scrub(environment);

        assertThat(environment).containsOnlyKeys("PATH", "GITHUB_TOKEN", "GIT_TERMINAL_PROMPT", "GIT_OPTIONAL_LOCKS");
        assertThat(environment.get("GITHUB_TOKEN")).as("GITHUB_ is not GIT_").isEqualTo("kept");
    }

    @Test
    @DisplayName("no repository, a path with a line break, and a folder inside a git directory all answer NONE")
    void whatIsNotAnAnswer() throws Exception {
        Path plain = Files.createDirectories(tmp.resolve("plain"));
        assertThat(GitWhere.of(GitFixtures.real(plain), true).none()).isTrue();

        Path repo = GitFixtures.repository(tmp.resolve("repo"));
        assertThat(GitWhere.of(GitFixtures.real(repo.resolve(".git")), true).none())
                .as("no working tree to work in").isTrue();

        Path odd = GitFixtures.repository(tmp.resolve("two\nlines"));
        assertThat(GitWhere.of(GitFixtures.real(odd), true).none())
                .as("a path that cannot be read back from git's lines is not believed").isTrue();
    }

    @Test
    @DisplayName("an answer is remembered until it is forgotten, and a fresh look asks again")
    void rememberedUntilForgotten() throws Exception {
        Path folder = Files.createDirectories(tmp.resolve("later"));
        assertThat(GitWhere.of(GitFixtures.real(folder), false).none()).isTrue();

        GitFixtures.repository(folder);
        assertThat(GitWhere.of(GitFixtures.real(folder), false).none()).as("remembered").isTrue();
        assertThat(GitWhere.of(GitFixtures.real(folder), true).none()).as("a person pressed").isFalse();

        GitWhere.forget();
        Files.walk(folder.resolve(".git")).sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        assertThat(GitWhere.of(GitFixtures.real(folder), false).none()).as("forgotten, so asked").isTrue();
    }
}
