package org.nmox.studio.rack.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import org.eclipse.jgit.api.errors.FilterFailedException;
import org.eclipse.jgit.attributes.FilterCommand;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.util.FS;
import org.nmox.studio.core.process.ProcessSupport;

/**
 * What JGit is handed when it was told that a filter is here
 * ({@link FilterRegistry}): one that lets the content through as it is, and
 * one that runs the program, which JGit does not do any more then.
 */
final class FilterPasses extends FilterCommand {

    /** JGit's word for the end. */
    private static final int END = -1;

    private final Repository repository;
    private final String line;

    private FilterPasses(Repository repository, String line, InputStream in, OutputStream out) {
        super(in, out);
        this.repository = repository;
        this.line = line;
    }

    static FilterCommand unchanged(InputStream in, OutputStream out) {
        return new FilterPasses(null, null, in, out);
    }

    /** Only after {@link FilterGate} said so. */
    static FilterCommand through(Repository repository, String line, InputStream in, OutputStream out) {
        return new FilterPasses(repository, line, in, out);
    }

    @Override
    public int run() throws IOException {
        try (InputStream from = in; OutputStream to = out) {
            if (line == null) {
                from.transferTo(to);
            } else {
                start(from, to);
            }
        }
        return END;
    }

    /** In the folder and with the variables that {@code DirCacheCheckout} and {@code WorkingTreeIterator} give one, and with their exception when it fails. */
    private void start(InputStream from, OutputStream to) throws IOException {
        FS system = repository.getFS();
        ProcessBuilder program = system.runInShell(line, new String[0]);
        ProcessSupport.startIn(program, repository.getWorkTree());
        program.environment().put(Constants.GIT_DIR_KEY, repository.getDirectory().getAbsolutePath());
        program.environment().put(Constants.GIT_COMMON_DIR_KEY, repository.getCommonDirectory().getAbsolutePath());
        FS.ExecutionResult ended;
        try {
            ended = system.execute(program, from);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IOException(new FilterFailedException(ex, line, ""));
        } catch (IOException ex) {
            throw new IOException(new FilterFailedException(ex, line, ""));
        }
        if (ended.getRc() != 0) {
            throw new IOException(new FilterFailedException(ended.getRc(), line, "",
                    ended.getStdout().toByteArray(MOST_SAID), ended.getStderr().toString(MOST_SAID)));
        }
        ended.getStdout().writeTo(to, null);
    }

    /** How much of what a failed program wrote goes into the exception, as JGit has it. */
    private static final int MOST_SAID = 10 * 1024;
}
