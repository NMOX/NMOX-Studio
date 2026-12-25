package org.nmox.studio.rack.service;

import java.io.File;
import org.nmox.studio.core.util.GitFacts;

/**
 * Whose repository a folder uses when it is not its own (3.17.0): a
 * submodule's is kept in the project around it, a linked worktree's in the
 * main repository. Their {@code .git} says where, and it is read here
 * without starting git, because this is asked BEFORE anybody trusted
 * anything.
 *
 * <p>It chooses only the QUESTION: which folders the person is shown, and
 * so which ones a yes covers. Whether a tool starts is decided afterwards
 * by what git itself names ({@link GitWhere}). Until the 3.17.0 review the
 * question was about the opened folder alone, and a person who answered yes
 * was then told to open and trust another one, for a submodule the hidden
 * {@code .git/modules} folder.
 *
 * <p><b>A stranger's {@code .git} file cannot put a folder of the person's
 * into the question.</b> The repository is named only where it lies in a
 * git repository AROUND the folder (which is asked about in any case), or
 * where it knows the worktree itself: git keeps a file in the main
 * repository that points back, and only who can write there can make one.
 */
final class KeptElsewhere {

    /** How far up nested repositories are followed. */
    private static final int DEEPEST = 16;

    private KeptElsewhere() {
    }

    /**
     * What to ask, for a working tree whose repository is kept somewhere
     * nobody trusted.
     *
     * @param ask the folder the question is about; null when no question
     *        would help, because the repository is not one this folder can
     *        speak for
     * @param with the main repository the same yes covers, or null
     * @param kept where the repository is kept, for the sentence
     */
    record Question(File ask, File with, File kept) {
    }

    /** Where a working tree's git files are: {@code own} and, for a linked worktree, the {@code common} ones. Real paths. */
    private record Place(File own, File common) {

        boolean inside(File folder) {
            return own.toPath().startsWith(folder.toPath()) && common.toPath().startsWith(folder.toPath());
        }
    }

    /**
     * The question for {@code top}, or null when its repository is its own,
     * is trusted already, or cannot be read (git will say).
     *
     * @param top the working tree's top folder, a real path
     * @param trusted whether a real path is inside a trusted folder
     */
    static Question question(File top, java.util.function.Predicate<File> trusted) {
        Place place = place(top);
        if (place == null || place.inside(top) || (trusted.test(place.own()) && trusted.test(place.common()))) {
            return null;
        }
        File around = around(top, place);
        if (around != null) {
            return new Question(around, null, around); // a submodule: the project around it holds both
        }
        File main = mainRepository(top, place);
        if (main != null) {
            return askable(top, main);
        }
        // a submodule in a linked worktree: its files are in the worktree's part of the main repository
        File outer = above(top);
        Place outerPlace = outer == null ? null : place(outer);
        if (outerPlace != null && place.own().toPath().startsWith(outerPlace.own().toPath())) {
            File outerMain = mainRepository(outer, outerPlace);
            if (outerMain != null) {
                return askable(outer, outerMain);
            }
        }
        return new Question(null, null, holder(trusted.test(place.common()) || place.common().toPath().startsWith(top.toPath())
                ? place.own() : place.common()));
    }

    /** The two folders together, unless one of them is never offered. */
    private static Question askable(File tree, File main) {
        return WorkspaceTrust.neverOffered(main) || WorkspaceTrust.neverOffered(tree)
                ? new Question(null, null, main) : new Question(tree, main, main);
    }

    /** The outermost repository around {@code top} that may be asked about and holds its git files; null for none. */
    private static File around(File top, Place place) {
        File found = null;
        File outer = above(top);
        for (int i = 0; i < DEEPEST && outer != null; i++, outer = above(outer)) {
            if (place.inside(outer) && !WorkspaceTrust.neverOffered(outer)) {
                found = outer;
            }
        }
        return found;
    }

    private static File above(File top) {
        return top.getParentFile() == null ? null : GitFacts.repoRoot(top.getParentFile());
    }

    /**
     * The main repository of the linked worktree {@code top}, where that
     * repository says so itself: {@code <main>/worktrees/<name>/gitdir}
     * names this worktree's {@code .git}. Null otherwise.
     */
    private static File mainRepository(File top, Place place) {
        File entry = place.own().getParentFile();
        if (entry == null || !entry.getName().equals("worktrees") || !place.common().equals(entry.getParentFile())) {
            return null;
        }
        File back = named(place.own(), GitFacts.firstLineOf(new File(place.own(), "gitdir")));
        File tree = back == null || back.getParentFile() == null ? null : GitWhere.real(back.getParentFile());
        return top.equals(tree) ? holder(place.common()) : null;
    }

    /**
     * The folder a person knows a repository by: the one that holds the
     * outermost {@code .git} on the way to it, so that nobody is ever shown
     * a path inside one; the repository's own folder when there is none (a
     * bare repository).
     */
    static File holder(File gitFolder) {
        File holder = gitFolder;
        for (File f = gitFolder; f != null; f = f.getParentFile()) {
            if (f.getName().equalsIgnoreCase(".git") && f.getParentFile() != null) {
                holder = f.getParentFile();
            }
        }
        return holder;
    }

    private static Place place(File top) {
        File entry = new File(top, ".git");
        File own;
        if (entry.isDirectory()) {
            own = GitWhere.real(entry);
        } else {
            String line = GitFacts.firstLineOf(entry);
            File target = line == null || !line.startsWith("gitdir:") ? null
                    : named(top, line.substring("gitdir:".length()).trim());
            own = target == null ? null : GitWhere.real(target);
        }
        if (own == null || !own.isDirectory()) {
            return null;
        }
        File target = named(own, GitFacts.firstLineOf(new File(own, "commondir")));
        File common = target == null ? own : GitWhere.real(target);
        return common == null ? null : new Place(own, common);
    }

    /** The file a line names, relative to {@code base} where it is relative; null for no line. */
    private static File named(File base, String line) {
        if (line == null || line.isEmpty()) {
            return null;
        }
        File file = new File(line);
        return file.isAbsolute() ? file : new File(base, line);
    }
}
