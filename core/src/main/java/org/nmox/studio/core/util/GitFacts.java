package org.nmox.studio.core.util;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * The git facts a status chip can learn WITHOUT spawning a process:
 * repository membership and the current branch are plain file reads
 * (.git discovery, HEAD parsing), so they are safe on any aim event —
 * the v1.38.0 boot law stays intact because nothing here forks. The one
 * fact that genuinely needs the git binary (the dirty count) is kept as
 * a pure parser over output someone ELSE obtained; the caller owns the
 * decision of when a process is allowed to run.
 *
 * <p>Every reader returns null on unreadable or unrecognized state:
 * a chip built on these facts hides rather than lies.
 */
public final class GitFacts {

    private GitFacts() {
    }

    /**
     * Nearest ancestor (including {@code dir} itself) that contains a
     * {@code .git} entry — a directory in a normal checkout, a FILE in
     * worktrees and submodules (it holds a {@code gitdir:} pointer, and
     * either shape marks the working-tree root). Null when no ancestor
     * qualifies.
     */
    public static File repoRoot(File dir) {
        for (File d = dir; d != null; d = d.getParentFile()) {
            File dotGit = new File(d, ".git");
            if (dotGit.isDirectory() || dotGit.isFile()) {
                return d;
            }
        }
        return null;
    }

    /**
     * Nearest folder from {@code dir} upward that git would take for a
     * repository: one with a {@code .git} ({@link #repoRoot}), or one that
     * IS a repository's own directory, as a bare one is. For the question
     * whose settings a git started here would go by; {@link #repoRoot} is
     * for the working tree, which a bare repository has none of.
     *
     * <p>The second kind is a folder with a {@code HEAD} beside
     * {@code objects} and {@code refs}, or beside a {@code commondir} that
     * says where those are: git's own test. It needs no {@code .git}, so an
     * unpacked archive can look like a folder of files and still name the
     * programs git runs. Measured (3.24.3): {@code sui}, which drops the
     * ceiling the IDE sets for git, ran the program such a folder above a
     * trusted project named.
     */
    public static File repositoryAround(File dir) {
        for (File d = dir; d != null; d = d.getParentFile()) {
            File dotGit = new File(d, ".git");
            if (dotGit.isDirectory() || dotGit.isFile() || isRepositoryItself(d)) {
                return d;
            }
        }
        return null;
    }

    private static boolean isRepositoryItself(File dir) {
        if (!new File(dir, "commondir").isFile()
                && !(new File(dir, "objects").isDirectory() && new File(dir, "refs").isDirectory())) {
            return false;
        }
        try {
            // HEAD may be a link that leads nowhere: git reads where it points, not what is there
            return java.nio.file.Files.exists(dir.toPath().resolve("HEAD"), java.nio.file.LinkOption.NOFOLLOW_LINKS);
        } catch (java.nio.file.InvalidPathException noFolder) {
            return false; // \\server, above a share, is a File and no Path: the walk upward goes past it
        }
    }

    /**
     * A git command line as the IDE issues one on its own account: the
     * status lamp, the chip's count, a ship check, the step that stages
     * before a commit (3.17.0).
     *
     * <p>{@code -c core.fsmonitor=false}: git hands this setting on to the
     * git it starts inside a nested repository, and a status asked in a
     * repository that holds another one starts exactly that. Measured with
     * git 2.54.0: a repository whose index records a clone beneath it (what
     * {@code git add -A} leaves behind), {@code git status} in it, and the
     * program the CLONE's configuration named as its {@code core.fsmonitor}
     * ran; with this flag it did not, and the lines git printed were the
     * same ones. {@code --ignore-submodules} was measured beside it and
     * left out: {@code all} stops telling of a nested repository that has
     * moved to another commit, {@code dirty} of one with uncommitted work.
     *
     * <p>{@code --no-optional-locks}: an asking git does not write the index.
     */
    public static java.util.List<String> own(String... verbAndArguments) {
        java.util.List<String> argv = new java.util.ArrayList<>(
                java.util.List.of("git", "--no-optional-locks", "-c", "core.fsmonitor=false"));
        argv.addAll(java.util.List.of(verbAndArguments));
        return java.util.List.copyOf(argv);
    }

    /**
     * The checked-out branch name from {@code .git/HEAD}, no process:
     * {@code ref: refs/heads/<name>} yields the name (which may itself
     * contain slashes — {@code feature/x}), a bare commit sha (detached
     * HEAD) yields its first 7 characters, and anything unreadable or
     * unrecognized yields null.
     */
    public static String branch(File repoRoot) {
        if (repoRoot == null) {
            return null;
        }
        File gitDir = resolveGitDir(new File(repoRoot, ".git"));
        if (gitDir == null) {
            return null;
        }
        String head = readFirstLine(new File(gitDir, "HEAD"));
        if (head == null) {
            return null;
        }
        String refPrefix = "ref: refs/heads/";
        if (head.startsWith(refPrefix)) {
            String name = head.substring(refPrefix.length()).trim();
            return name.isEmpty() ? null : name;
        }
        if (isCommitSha(head)) {
            return head.substring(0, 7);
        }
        return null;
    }

    /**
     * True when HEAD names a branch ({@code ref: refs/heads/…}), false for a
     * detached HEAD or anything unreadable: {@link #branch} answers a short
     * sha for a detached HEAD, which is a fine ref for a link and no branch
     * to propose (3.2.0, New Pull Request).
     */
    public static boolean onBranch(File repoRoot) {
        if (repoRoot == null) {
            return false;
        }
        File gitDir = resolveGitDir(new File(repoRoot, ".git"));
        String head = gitDir == null ? null : readFirstLine(new File(gitDir, "HEAD"));
        return head != null && head.startsWith("ref: refs/heads/") && head.length() > "ref: refs/heads/".length();
    }

    /**
     * A token that changes whenever the commit HEAD points at changes, no
     * process (3.2.0, line blame's cache key): HEAD's own line, and for a
     * symbolic HEAD the loose ref it names — read from the git dir, then
     * from the common dir of a linked worktree — plus the size and time of
     * {@code packed-refs}, where a ref lives once git packs it. A commit,
     * a checkout, a reset or a pull moves one of those. Null outside a
     * repository or on unreadable state.
     *
     * <p>A ref path is confined to {@code refs/} with no {@code ..} segment:
     * a crafted HEAD must not turn this into a first-line reader of any file.
     */
    public static String headStamp(File repoRoot) {
        if (repoRoot == null) {
            return null;
        }
        File gitDir = resolveGitDir(new File(repoRoot, ".git"));
        if (gitDir == null) {
            return null;
        }
        String head = readFirstLine(new File(gitDir, "HEAD"));
        if (head == null) {
            return null;
        }
        File common = gitDir;
        String commondir = readFirstLine(new File(gitDir, "commondir"));
        if (commondir != null) {
            File c = new File(commondir);
            File resolved = insideGitDir(c.isAbsolute() ? c : new File(gitDir, commondir));
            if (resolved != null) {
                common = resolved;
            }
        }
        StringBuilder stamp = new StringBuilder(head);
        String refPrefix = "ref: ";
        if (head.startsWith(refPrefix)) {
            String ref = head.substring(refPrefix.length()).trim();
            if (ref.startsWith("refs/") && !ref.contains("..") && !ref.contains("\\")) {
                String value = readFirstLine(new File(gitDir, ref));
                if (value == null && common != gitDir) {
                    value = readFirstLine(new File(common, ref));
                }
                stamp.append('|').append(value);
            }
        }
        File packed = new File(common, "packed-refs");
        stamp.append('|').append(packed.length()).append(':').append(packed.lastModified());
        return stamp.toString();
    }

    /**
     * The ordinary changed paths in {@code git status --porcelain=v2
     * --branch} output: changed ({@code 1 }), renamed ({@code 2 }) and
     * untracked ({@code ? }) entries count, the {@code # branch.*} header
     * lines never do (3.2.0, the chip's one spawn also answers
     * ahead/behind). Unmerged ({@code u }) entries are NOT ordinary changes
     * and are counted by {@link #conflictCountV2} instead: counted here, a
     * conflicted merge read {@code ⎇ main ±2} like two edits (3.4).
     */
    public static int changeCountV2(String porcelainV2) {
        if (porcelainV2 == null) {
            return 0;
        }
        int n = 0;
        for (String line : porcelainV2.split("\n")) {
            if (!line.isBlank() && !line.startsWith("#") && !line.startsWith("u ")) {
                n++;
            }
        }
        return n;
    }

    /** The unmerged paths ({@code u } entries) in porcelain v2 output: git's conflicts. */
    public static int conflictCountV2(String porcelainV2) {
        if (porcelainV2 == null) {
            return 0;
        }
        int n = 0;
        for (String line : porcelainV2.split("\n")) {
            if (line.startsWith("u ")) {
                n++;
            }
        }
        return n;
    }

    /** A git operation that stopped half-way and is waiting for the user. */
    public enum Operation {
        MERGE, REBASE, CHERRY_PICK, REVERT,
        /** {@code git am} stopped on a patch ({@code rebase-apply/applying}). */
        APPLYING_PATCHES,
        /** {@code git bisect} is running ({@code BISECT_LOG}). */
        BISECT
    }

    /**
     * An operation in progress and, for a rebase, the branch being rebased
     * (HEAD is detached while a rebase runs, so {@link #branch} answers a
     * bare sha); null when git did not record one.
     */
    public record InProgress(Operation operation, String rebasedBranch) {
    }

    /**
     * The operation git is in the middle of, read from the git dir with no
     * process (3.4): {@code rebase-merge/} or {@code rebase-apply/} (a
     * rebase; {@code rebase-apply/applying} is {@code git am}, not a
     * rebase), {@code MERGE_HEAD}, {@code CHERRY_PICK_HEAD},
     * {@code REVERT_HEAD}. A worktree's own git dir holds these, which is
     * the dir the {@code gitdir:} pointer names. Null when none is in
     * progress or the repository cannot be read.
     */
    public static InProgress inProgress(File repoRoot) {
        if (repoRoot == null) {
            return null;
        }
        File gitDir = resolveGitDir(new File(repoRoot, ".git"));
        if (gitDir == null) {
            return null;
        }
        for (String dir : new String[] {"rebase-merge", "rebase-apply"}) {
            File state = new File(gitDir, dir);
            if (state.isDirectory() && !new File(state, "applying").exists()) {
                return new InProgress(Operation.REBASE,
                        branchName(readFirstLine(new File(state, "head-name"))));
            }
        }
        if (Files.isRegularFile(new File(gitDir, "MERGE_HEAD").toPath())) {
            return new InProgress(Operation.MERGE, null);
        }
        if (Files.isRegularFile(new File(gitDir, "CHERRY_PICK_HEAD").toPath())) {
            return new InProgress(Operation.CHERRY_PICK, null);
        }
        if (Files.isRegularFile(new File(gitDir, "REVERT_HEAD").toPath())) {
            return new InProgress(Operation.REVERT, null);
        }
        // the rest of what stops half-way (the 3.4 review: the checkout
        // guard said it refused ANY stopped operation and let these through)
        if (new File(new File(gitDir, "rebase-apply"), "applying").exists()) {
            return new InProgress(Operation.APPLYING_PATCHES, null);
        }
        File sequencer = new File(gitDir, "sequencer");
        if (sequencer.isDirectory()) {
            // a multi-commit cherry-pick or revert keeps its plan here after
            // the current commit's HEAD file is gone; the plan's first word
            // says which
            String next = readFirstLine(new File(sequencer, "todo"));
            return new InProgress(next != null && next.startsWith("revert")
                    ? Operation.REVERT : Operation.CHERRY_PICK, null);
        }
        if (Files.isRegularFile(new File(gitDir, "BISECT_LOG").toPath())) {
            return new InProgress(Operation.BISECT, null);
        }
        return null;
    }

    /** {@code refs/heads/feature} → {@code feature}; anything else (a detached rebase writes "detached HEAD") → null. */
    private static String branchName(String headName) {
        String prefix = "refs/heads/";
        if (headName == null || !headName.startsWith(prefix) || headName.length() == prefix.length()) {
            return null;
        }
        return headName.substring(prefix.length());
    }

    /**
     * {@code [ahead, behind]} from the {@code # branch.ab +A -B} header of
     * {@code git status --porcelain=v2 --branch}, or null when the branch
     * has no upstream (git prints no such line then) or the line is
     * malformed — the chip then says nothing rather than a false 0.
     */
    public static int[] aheadBehind(String porcelainV2) {
        if (porcelainV2 == null) {
            return null;
        }
        for (String line : porcelainV2.split("\n")) {
            if (line.startsWith("# branch.ab ")) {
                String[] parts = line.substring("# branch.ab ".length()).trim().split(" ");
                if (parts.length != 2 || !parts[0].startsWith("+") || !parts[1].startsWith("-")) {
                    return null;
                }
                try {
                    return new int[] {Integer.parseInt(parts[0].substring(1)), Integer.parseInt(parts[1].substring(1))};
                } catch (NumberFormatException bad) {
                    return null;
                }
            }
        }
        return null;
    }

    /**
     * Lines of {@code git status --porcelain} output = changed paths;
     * blank lines don't count (the trailing newline must not inflate a
     * clean tree into a dirty one).
     */
    public static int changeCount(String porcelain) {
        if (porcelain == null || porcelain.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (String line : porcelain.split("\n", -1)) {
            if (!line.isBlank()) {
                count++;
            }
        }
        return count;
    }

    /**
     * Worktrees and submodules park their real git dir elsewhere and
     * leave a one-line {@code gitdir: <path>} file behind; follow it
     * (relative paths resolve against the pointer file's directory).
     */
    private static File resolveGitDir(File dotGit) {
        if (dotGit.isDirectory()) {
            return dotGit;
        }
        if (!dotGit.isFile()) {
            return null;
        }
        String line = readFirstLine(dotGit);
        String pointerPrefix = "gitdir:";
        if (line == null || !line.startsWith(pointerPrefix)) {
            return null;
        }
        String path = line.substring(pointerPrefix.length()).trim();
        if (path.isEmpty()) {
            return null;
        }
        File target = new File(path);
        if (!target.isAbsolute()) {
            target = new File(dotGit.getParentFile(), path);
        }
        if (!target.isDirectory()) {
            return null;
        }
        // Confinement (ledger 43): a legitimate `gitdir:` pointer always lands
        // inside a real .git directory — a linked worktree points into
        // <main>/.git/worktrees/<name>, a submodule into
        // <super>/.git/modules/<name>. A crafted .git FILE could otherwise
        // aim this at any directory (/etc, ~/.ssh) and turn the branch chip
        // into a narrow "does this dir's HEAD start with ref: refs/heads/"
        // kvasir. Canonicalize (killing ../ and symlink games), then require
        // a ".git" element on the resolved path; anything else is not a git
        // dir and is refused.
        File canonical;
        try {
            canonical = target.getCanonicalFile();
        } catch (IOException unresolved) {
            return null;
        }
        for (File p = canonical; p != null; p = p.getParentFile()) {
            if (".git".equals(p.getName())) {
                return canonical;
            }
        }
        return null;
    }

    /** Bytes read from a git config — a real one is hundreds; the cap keeps a crafted one cheap. */
    static final int CONFIG_CAP = 64 * 1024;

    /**
     * The {@code origin} remote's URL from the repo's config, no process:
     * the gitdir resolved the way {@link #branch} resolves it, then the
     * COMMON dir when this is a linked worktree ({@code commondir} — a
     * worktree's own gitdir carries no config), then a bounded read of
     * {@code config} parsed by {@link GitLink#originUrl}. Null when any
     * step is unreadable — the caller refuses rather than guesses.
     */
    public static String originUrl(File repoRoot) {
        if (repoRoot == null) {
            return null;
        }
        File gitDir = resolveGitDir(new File(repoRoot, ".git"));
        if (gitDir == null) {
            return null;
        }
        File common = gitDir;
        String commondir = readFirstLine(new File(gitDir, "commondir"));
        if (commondir != null) {
            File c = new File(commondir);
            common = insideGitDir(c.isAbsolute() ? c : new File(gitDir, commondir));
            if (common == null) {
                return null; // a commondir pointer aimed outside any .git dir is the ledger-43 shape again
            }
        }
        File config = new File(common, "config");
        try (java.io.InputStream in = Files.newInputStream(config.toPath())) {
            byte[] prefix = in.readNBytes(CONFIG_CAP);
            return GitLink.originUrl(new String(prefix, StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException ex) {
            return null;
        }
    }

    /** Bytes read from HEAD / a gitdir pointer — a real one is tens of bytes. */
    static final int FIRST_LINE_CAP = 4_096;

    /**
     * The first line of one of git's own small files (a {@code .git}
     * pointer, a {@code commondir}), or null: a regular file only, and no
     * more of it than {@link #FIRST_LINE_CAP}.
     */
    public static String firstLineOf(File file) {
        return readFirstLine(file);
    }

    private static String readFirstLine(File file) {
        // a FIFO (or a device) planted in a hostile .git would block the open
        // forever on the lane that asked (3.2.0 review): regular files only
        if (!Files.isRegularFile(file.toPath())) {
            return null;
        }
        try (java.io.InputStream in = Files.newInputStream(file.toPath())) {
            // bounded prefix, never a full slurp: this class already treats
            // a crafted .git FILE as adversarial (the gitdir confinement) —
            // a deliberately huge one must cost 4 KB, not its whole size
            // (ledger 59)
            byte[] prefix = in.readNBytes(FIRST_LINE_CAP);
            String content = new String(prefix, StandardCharsets.UTF_8);
            int nl = content.indexOf('\n');
            if (nl < 0 && prefix.length == FIRST_LINE_CAP) {
                // the cap filled without a line break: the true first line is
                // longer than any honest HEAD/gitdir pointer — reporting a
                // truncated prefix as the line would show a corrupted branch
                // name on the chip; hiding beats lying
                return null;
            }
            String line = (nl >= 0 ? content.substring(0, nl) : content).trim();
            return line.isEmpty() ? null : line;
        } catch (IOException | RuntimeException ex) {
            return null; // unreadable state: the caller hides rather than lies
        }
    }

    /** The canonical directory when it lies inside a {@code .git} dir (ledger 43's confinement, for the commondir hop); else null. */
    private static File insideGitDir(File dir) {
        File canonical;
        try {
            canonical = dir.getCanonicalFile();
        } catch (IOException unresolved) {
            return null;
        }
        if (!canonical.isDirectory()) {
            return null;
        }
        for (File p = canonical; p != null; p = p.getParentFile()) {
            if (".git".equals(p.getName())) {
                return canonical;
            }
        }
        return null;
    }

    private static boolean isCommitSha(String s) {
        // 40 = SHA-1, 64 = the SHA-256 object format git also supports
        if (s.length() != 40 && s.length() != 64) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean hex = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f');
            if (!hex) {
                return false;
            }
        }
        return true;
    }
}
