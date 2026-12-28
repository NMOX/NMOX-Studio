package org.nmox.studio.rack.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.rack.service.GitWhere.Kind;

/**
 * The measurement the start decision rests on (3.17.0): asking git where a
 * folder's repository is starts NOTHING that the repository names; and
 * what git's exit, output and complaint are read as, each outcome kept
 * apart from the others.
 *
 * <p>{@link GitWhere} runs {@code git rev-parse} in a folder whose real
 * path is inside a trusted folder, and the repository git answers about
 * may be one nobody trusted: a trusted folder whose {@code .git} points
 * elsewhere is exactly the case the question is for. So the repository
 * here names a program in every place a configuration can, and the
 * program leaves a file behind when it is run.
 */
class GitWhereRunsNothingTest {

    @TempDir
    Path tmp;

    @AfterEach
    void forget() {
        GitWhere.resetAsk();
        GitWhere.forget();
    }

    /** Every hook git knows of, so that whichever one a command would run is present. */
    private static final List<String> HOOKS = List.of("applypatch-msg", "pre-applypatch", "post-applypatch",
            "pre-commit", "pre-merge-commit", "prepare-commit-msg", "commit-msg", "post-commit", "pre-rebase",
            "post-checkout", "post-merge", "pre-push", "pre-receive", "update", "proc-receive", "post-receive",
            "post-update", "reference-transaction", "push-to-checkout", "pre-auto-gc", "post-rewrite",
            "sendemail-validate", "fsmonitor-watchman", "p4-changelist", "p4-prepare-changelist",
            "p4-post-changelist", "p4-pre-submit", "post-index-change");

    private static GitWhere.Answer where(Path folder) throws Exception {
        File real = GitFixtures.real(folder);
        return GitWhere.of(real, real.getParentFile(), true);
    }

    @Test
    @DisplayName("git rev-parse in a repository that names a program everywhere a configuration can: none is run, and git still answers")
    void askingRunsNothing() throws Exception {
        Path repo = GitFixtures.repository(tmp.resolve("hostile"));
        Path sub = Files.createDirectories(repo.resolve("sub"));
        Path ran = tmp.resolve("RAN");
        String program = GitFixtures.program(repo, ran);
        Path hooks = Files.createDirectories(repo.resolve("hooks"));
        for (String hook : HOOKS) {
            for (Path dir : List.of(hooks, repo.resolve(".git/hooks"))) {
                Path file = Files.createDirectories(dir).resolve(hook);
                Files.writeString(file, "#!/bin/sh\necho hook >> '" + GitFixtures.slashed(ran) + "'\n");
                assertThat(file.toFile().setExecutable(true)).isTrue();
            }
        }
        Files.writeString(repo.resolve("included.cfg"), "[core]\n\tfsmonitor = " + program + "\n");
        Files.writeString(repo.resolve(".gitattributes"), "* filter=named diff=named\n");
        Files.writeString(repo.resolve("file.txt"), "content\n");
        Files.writeString(repo.resolve(".git/config"), Files.readString(repo.resolve(".git/config"))
                + "[core]\n\tfsmonitor = " + program + "\n\thooksPath = " + GitFixtures.slashed(hooks) + "\n\tpager = " + program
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
                + "[include]\n\tpath = " + GitFixtures.slashed(repo.resolve("included.cfg")) + "\n");

        File realSub = GitFixtures.real(sub);
        GitWhere.Answer answer = GitWhere.of(realSub, GitFixtures.real(repo).getParentFile(), true);

        assertThat(answer.kind()).as("git answered").isEqualTo(Kind.LOCATED);
        assertThat(answer.topLevel()).isEqualTo(GitFixtures.real(repo));
        assertThat(answer.gitDir()).isEqualTo(GitFixtures.real(repo.resolve(".git")));
        assertThat(answer.commonDir()).isEqualTo(GitFixtures.real(repo.resolve(".git")));
        assertThat(answer.parts()).containsExactly(answer.topLevel(), answer.commonDir(), answer.gitDir());
        assertThat(ran).as("nothing the repository named was started").doesNotExist();

        // the fixture is live: the same folder, and a command that does read what it names
        org.nmox.studio.core.process.ProcessSupport.runBounded(
                List.of("git", "--no-optional-locks", "status", "--porcelain"), sub.toFile(),
                java.time.Duration.ofSeconds(30), environment -> {
                    environment.keySet().removeIf(name -> name.startsWith("GIT_"));
                });
        assertThat(ran).as("git status ran the program this repository names").exists();
    }

    @Test
    @DisplayName("the child's git variables are these and no others, however the platform spells an inherited name; and it answers in English")
    void noGitVariableIsInherited() {
        Map<String, String> environment = new LinkedHashMap<>(Map.of(
                "GIT_DIR", "/elsewhere/.git", "GIT_CONFIG_COUNT", "7", "git_work_tree", "/elsewhere",
                "Git_Config_Key_0", "core.pager", "PATH", "/usr/bin", "GITHUB_TOKEN", "kept",
                "LC_MESSAGES", "de_DE.UTF-8", "LANGUAGE", "de", "LANG", "de_DE.UTF-8"));

        File ceiling = new File("/the/ceiling");
        GitWhere.scrub(environment, ceiling);

        assertThat(environment).containsOnly(
                Map.entry("PATH", "/usr/bin"), Map.entry("GITHUB_TOKEN", "kept"), Map.entry("LANG", "de_DE.UTF-8"),
                Map.entry("LC_ALL", "C"), Map.entry("GIT_TERMINAL_PROMPT", "0"), Map.entry("GIT_OPTIONAL_LOCKS", "0"),
                Map.entry("GIT_CEILING_DIRECTORIES", ceiling.getPath()), Map.entry("GIT_CONFIG_COUNT", "1"),
                Map.entry("GIT_CONFIG_KEY_0", "core.fsmonitor"), Map.entry("GIT_CONFIG_VALUE_0", "false"));
    }

    @Test
    @DisplayName("the command is fixed: nothing of the folder's is in it")
    void theCommandIsFixed() {
        assertThat(GitWhere.COMMAND).containsExactly(
                "git", "rev-parse", "--absolute-git-dir", "--git-common-dir", "--show-toplevel");
    }

    // ---- the outcomes, each kept apart ----

    @Test
    @DisplayName("no repository is NONE; a repository above the ceiling is not found; the inside of a git directory is LOCATED with no work tree")
    void noneAndLocated() throws Exception {
        Path plain = Files.createDirectories(tmp.resolve("plain"));
        assertThat(where(plain)).isEqualTo(GitWhere.Answer.of(Kind.NONE));

        Path repo = GitFixtures.repository(tmp.resolve("repo"));
        Path sub = Files.createDirectories(repo.resolve("sub"));
        assertThat(where(sub).kind()).as("the ceiling is the repository's own folder: git does not look there").isEqualTo(Kind.NONE);
        assertThat(GitWhere.of(GitFixtures.real(sub), GitFixtures.real(repo).getParentFile(), true).kind())
                .isEqualTo(Kind.LOCATED);

        GitWhere.Answer inside = where(repo.resolve(".git"));
        assertThat(inside.kind()).isEqualTo(Kind.LOCATED);
        assertThat(inside.topLevel()).as("no working tree").isNull();
        assertThat(inside.parts()).containsExactly(GitFixtures.real(repo.resolve(".git")), GitFixtures.real(repo.resolve(".git")));
    }

    @Test
    @DisplayName("a repository git will not open is REFUSED, with git's first line; it is not NONE")
    void refused() throws Exception {
        Path repo = GitFixtures.repository(tmp.resolve("repo"));
        GitFixtures.git(repo, "config", "core.repositoryformatversion", "99");

        assertThat(where(repo)).isEqualTo(new GitWhere.Answer(Kind.REFUSED, null, null, null,
                "fatal: Expected git repo version <= 1, found 99"));
    }

    @Test
    @DisplayName("what git's exit, output and complaint are read as: every branch alone")
    void reading() throws Exception {
        File real = GitFixtures.real(tmp);
        String dir = real.getPath();

        assertThat(GitWhere.read(real, true, -1, "", "").kind()).as("no answer in time").isEqualTo(Kind.SILENT);
        assertThat(GitWhere.read(real, true, 0, dir + "\n" + dir + "\n" + dir + "\n", "").kind())
                .as("a timeout is a timeout whatever was printed before it").isEqualTo(Kind.SILENT);
        assertThat(GitWhere.read(real, false, 128, "",
                "fatal: not a git repository (or any of the parent directories): .git\n").kind()).isEqualTo(Kind.NONE);
        assertThat(GitWhere.read(real, false, 128, "", "fatal: detected dubious ownership in repository at '/x'\n"
                + "To add an exception for this directory, call:\n\n\tgit config --global --add safe.directory /x\n"))
                .isEqualTo(new GitWhere.Answer(Kind.REFUSED, null, null, null,
                        "fatal: detected dubious ownership in repository at '/x'"));
        assertThat(GitWhere.read(real, false, 128, "", "").said()).as("it said nothing").isEmpty();
        assertThat(GitWhere.read(real, false, 128, "", "").kind()).isEqualTo(Kind.REFUSED);
        assertThat(GitWhere.read(real, false, 128, "", "x".repeat(900)).said()).as("bounded: 200 characters and the mark that it was cut")
                .hasSize(201).endsWith("\u2026");
        assertThat(GitWhere.read(real, false, 128, "", "fatal: \u001b[31mred\u0007\n").said())
                .as("one line of ordinary characters").doesNotContain("\u001b").doesNotContain("\u0007");

        GitWhere.Answer bare = GitWhere.read(real, false, 128, dir + "\n.\n",
                "fatal: this operation must be run in a work tree\n");
        assertThat(bare.kind()).isEqualTo(Kind.LOCATED);
        assertThat(bare.topLevel()).isNull();
        assertThat(bare.commonDir()).as("a relative common directory is read from the folder").isEqualTo(real);

        assertThat(GitWhere.read(real, false, 0, dir + "\n" + dir + "\n" + dir + "\n", ""))
                .isEqualTo(new GitWhere.Answer(Kind.LOCATED, real, real, real, ""));
        assertThat(GitWhere.read(real, false, 0, dir + "\r\n" + dir + "\r\n" + dir + "\r\n", "").kind())
                .as("Windows line ends").isEqualTo(Kind.LOCATED);
        assertThat(GitWhere.read(real, false, 0, dir + "\n" + dir + "\n", "").kind())
                .as("two lines and no complaint: not an answer").isEqualTo(Kind.UNREADABLE);
        assertThat(GitWhere.read(real, false, 0, dir + "\n" + dir + "\n" + dir + "\nmore\n", "").kind())
                .as("M34: four lines, a path with a line break in it: not read, so not believed").isEqualTo(Kind.UNREADABLE);
        assertThat(GitWhere.read(real, false, 0, "", "").kind()).isEqualTo(Kind.UNREADABLE);
        assertThat(GitWhere.read(real, false, 0, dir + "/gone\n" + dir + "\n" + dir + "\n", "").kind())
                .as("a folder git named that is not there").isEqualTo(Kind.UNREADABLE);
        assertThat(GitWhere.read(real, false, 0, dir + "\n" + dir + "/gone\n" + dir + "\n", "").kind()).isEqualTo(Kind.UNREADABLE);
        assertThat(GitWhere.read(real, false, 0, dir + "\n" + dir + "\n" + dir + "/gone\n", "").kind()).isEqualTo(Kind.UNREADABLE);
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "LAW_DOES_NOT_APPLY: no name there can hold a line break")
    @DisplayName("a real path with a line break in it is UNREADABLE, from git itself")
    void aPathWithALineBreak() throws Exception {
        Path odd = GitFixtures.repository(tmp.resolve("two\nlines"));

        assertThat(where(odd).kind()).isEqualTo(Kind.UNREADABLE);
    }

    @Test
    @DisplayName("git that cannot be started at all is NO_GIT")
    void noGit() throws Exception {
        File real = GitFixtures.real(tmp);

        GitWhere.Answer answer = GitWhere.askGit(
                List.of(tmp.resolve("no-such-git").toString(), "rev-parse"), real, real, environment -> {
                });

        assertThat(answer).isEqualTo(GitWhere.Answer.of(Kind.NO_GIT));
    }

    @Test
    @DisplayName("only an answer git gave is remembered: NONE, LOCATED, REFUSED; not silence, not a missing git, not a shape that could not be read")
    void whatIsRemembered() {
        assertThat(GitWhere.remembers(Kind.NONE)).isTrue();
        assertThat(GitWhere.remembers(Kind.LOCATED)).isTrue();
        assertThat(GitWhere.remembers(Kind.REFUSED)).isTrue();
        assertThat(GitWhere.remembers(Kind.SILENT)).isFalse();
        assertThat(GitWhere.remembers(Kind.NO_GIT)).isFalse();
        assertThat(GitWhere.remembers(Kind.UNREADABLE)).isFalse();
    }

    @Test
    @DisplayName("an answer is remembered while what is in sight stays the same, a fresh look asks again, and forgetting forgets")
    void rememberedUntilForgotten() throws Exception {
        File real = GitFixtures.real(Files.createDirectories(tmp.resolve("above/later")));
        Files.createDirectory(tmp.resolve("above/.git")); // something to find: with nothing in sight git is not asked
        File ceiling = real.getParentFile().getParentFile();
        java.util.concurrent.atomic.AtomicInteger asked = new java.util.concurrent.atomic.AtomicInteger();
        GitWhere.ask = (folder, above) -> {
            asked.incrementAndGet();
            return GitWhere.Answer.of(Kind.NONE);
        };

        GitWhere.of(real, ceiling, false);
        GitWhere.of(real, ceiling, false);
        assertThat(asked).as("remembered").hasValue(1);

        GitWhere.of(real, ceiling, true);
        assertThat(asked).as("a person pressed").hasValue(2);

        GitWhere.of(real, ceiling.getParentFile(), false);
        assertThat(asked).as("another ceiling is another question").hasValue(3);

        Files.createDirectory(real.toPath().resolve(".git"));
        GitWhere.of(real, ceiling, false);
        assertThat(asked).as("a .git entry appeared").hasValue(4);
        GitWhere.of(real, ceiling, false);
        assertThat(asked).hasValue(4);

        GitWhere.forget();
        GitWhere.of(real, ceiling, false);
        assertThat(asked).as("forgotten, so asked").hasValue(5);
    }

    @Test
    @DisplayName("what is in sight: a .git folder, a .git file, none, and a HEAD of the folder's own each read differently; nothing above the ceiling counts")
    void inSight() throws Exception {
        File real = GitFixtures.real(Files.createDirectories(tmp.resolve("a/b")));
        File ceiling = real.getParentFile().getParentFile();
        String nothing = GitWhere.inSight(real, ceiling);

        Files.createDirectory(ceiling.toPath().resolve(".git"));
        assertThat(GitWhere.inSight(real, ceiling)).as("at the ceiling: not in sight").isEqualTo(nothing);

        Files.createDirectory(real.getParentFile().toPath().resolve(".git"));
        String aFolderAbove = GitWhere.inSight(real, ceiling);
        assertThat(aFolderAbove).isNotEqualTo(nothing);

        Files.writeString(real.toPath().resolve(".git"), "gitdir: /x\n");
        String aFile = GitWhere.inSight(real, ceiling);
        assertThat(aFile).isNotEqualTo(aFolderAbove);

        Files.delete(real.toPath().resolve(".git"));
        Files.writeString(real.toPath().resolve("HEAD"), "ref: refs/heads/main\n");
        assertThat(GitWhere.inSight(real, ceiling)).as("a folder dressed as a git directory").isNotEqualTo(aFolderAbove);
    }
}
