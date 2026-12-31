package org.nmox.studio.rack.service;

import org.eclipse.jgit.api.errors.AbortedByHookException;

/**
 * Stops a git command as a hook that refuses would, because the person did
 * not say yes to the hook (ledger 166).
 *
 * <p>JGit's own exception and not one of ours, because the git window knows
 * it: it shows the message and ends the command. An exception it does not
 * know becomes "an unexpected error" with a stack trace. The window prints
 * either the message or the exception itself, so both are the sentence.
 */
final class HookRefused extends AbortedByHookException {

    private static final long serialVersionUID = 1L;

    private final String sentence;

    HookRefused(String sentence, String hook) {
        super(sentence, hook, 1);
        this.sentence = sentence;
    }

    @Override
    public String getMessage() {
        return sentence;
    }

    @Override
    public String toString() {
        return sentence;
    }
}
