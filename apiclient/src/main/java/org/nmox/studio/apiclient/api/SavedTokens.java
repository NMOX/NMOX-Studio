package org.nmox.studio.apiclient.api;

import java.io.File;
import java.util.List;

/**
 * The one way a request's Auth-tab token gets into, or out of, this
 * workspace folder's keychain slot, together with what the ledger remembers
 * about it. The two belong to one another: an approval is for a value
 * ({@link SecretLedger}), so a value may not be replaced while the old one's
 * approvals stand.
 *
 * <p>A review replaced a throwaway token by a real one and had the real one
 * sent, unasked, to where the throwaway had been; and it had a keychain
 * that answered nothing ONCE turned into a deleted token, because a save
 * pushed what the look-up had found. So a token is stored when it is
 * another value than the one there, and removed only by {@link #clear},
 * which a caller may call for one reason: the person emptied the field or
 * deleted the request.
 *
 * <p>Off the EDT, every method (the keychain may put a prompt in front).
 */
public final class SavedTokens {

    private static final Object LOCK = new Object();

    private SavedTokens() {
    }

    /** What became of a token that was to be stored. */
    public enum Result {
        /** The slot holds it: just stored, or it was this very value already. */
        SAVED,
        /** The keychain did not keep it: it is in the window only. */
        NOT_KEPT,
        /**
         * The ledger cannot be written, and what is on disk still says where
         * the value before this one may go. The slot keeps the value before.
         */
        NOT_RECORDED
    }

    /**
     * The person typed this token, or it arrived in the file or an import.
     * The same value again is not a replacement: nothing it has earned is
     * lost.
     *
     * @param home the origin the request resolved to then, or null
     */
    public static Result store(File dir, String requestId, String token, String home) {
        synchronized (LOCK) {
            if (!token.equals(ApiSecrets.readToken(dir, requestId))) {
                // Forgotten first, the home last: whichever of the two
                // values a crash or a refusing keychain leaves in the slot,
                // the ledger then says nothing about it, and it is asked
                // about. Neither gets the other's approvals or its home.
                if (!SecretLedger.forgetToken(dir, requestId)) {
                    return Result.NOT_RECORDED;
                }
                ApiSecrets.saveToken(dir, requestId, token);
                if (!token.equals(ApiSecrets.readToken(dir, requestId))) {
                    return Result.NOT_KEPT;
                }
                SecretLedger.tokenStored(dir, requestId, home);
                return Result.SAVED;
            }
            SecretLedger.settle(dir, List.of(requestId));
            return Result.SAVED;
        }
    }

    /** The person emptied the Auth field of these requests, or deleted them. */
    public static void clear(File dir, List<String> requestIds) {
        synchronized (LOCK) {
            for (String id : requestIds) {
                ApiSecrets.deleteToken(dir, id);
            }
            SecretLedger.clearTokens(dir, requestIds);
        }
    }

    /**
     * A request was duplicated with its token: the same value under a
     * second id, so where it has been and where it was typed for go with it.
     * The copy is not asked about where the original already goes, and IS
     * asked when it is re-aimed.
     */
    public static void copy(File dir, String fromRequestId, String toRequestId, String token) {
        synchronized (LOCK) {
            if (token.equals(ApiSecrets.readToken(dir, fromRequestId))) {
                SecretLedger.copyToken(dir, fromRequestId, toRequestId);
            }
            ApiSecrets.saveToken(dir, toRequestId, token);
            if (ApiSecrets.holdsToken(dir, toRequestId)) {
                SecretLedger.settle(dir, List.of(toRequestId));
            }
        }
    }
}
