package org.nmox.studio.apiclient.api;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Does a variable's NAME say it holds a credential?
 *
 * <p>An environment lives in the committable {@code .nmoxapi.json}, so an
 * imported {@code api_key} or {@code authToken} left as a plain variable
 * is a secret on its way into git. A variable once had no keychain slot,
 * and the import could only NAME such a variable in its report. Since
 * secret variables it does more: a name this test flags is imported
 * AS a secret ({@link ImportMerge}), its value in the keychain and only
 * its name in the file. The same test finds the plain variables an older
 * workspace still holds ({@link SecretVariables#plainCredentials}).
 *
 * <p>The name is cut into words at {@code _}, {@code -}, {@code .},
 * spaces, digits and camelCase humps, and matched word by word, so
 * {@code author} and {@code tokenizer} are not credentials while
 * {@code OAuthToken}, {@code X-API-Key} and {@code client_secret} are.
 *
 * <p>A word that names run together ({@code authtoken}, {@code dbpassword},
 * {@code secretkey}, {@code apitoken}) is cut once more, but only where
 * EVERY piece is a word this class knows ({@link #PARTS}): a review found
 * thirteen such names importing as plain text. That rule is what keeps
 * {@code passenger}, {@code compass}, {@code keyboard}, {@code monkey} and
 * {@code tokenizer} plain: each leaves a piece that is no word here.
 *
 * <p><b>The cost of leaning wide.</b> A false negative is a key in a
 * committed file, so the list leans wide, and a false positive has a
 * price that is stated here so nobody is surprised by it: the variable is
 * masked, its value leaves the file, and each teammate has to set their
 * own before a request that names it will send. {@code auth_url},
 * {@code pass_count}, {@code cookie_banner} and {@code first_pass} are
 * flagged and are not credentials; the Secret tick is one click to undo.
 * {@code key} alone is never enough ({@code primary_key}, {@code public_key}
 * and {@code sort_key} stay plain), and neither is {@code session} without
 * {@code id}.
 */
public final class CredentialNames {

    private static final Set<String> WORDS = Set.of(
            "token", "tokens", "secret", "secrets", "password", "passwords",
            "passwd", "pwd", "pass", "passphrase", "apikey", "apikeys", "auth",
            "authorization", "bearer", "credential", "credentials", "jwt",
            "cookie", "cookies");
    /** Two-word credentials: the second word alone ({@code key}) is not one. */
    private static final Set<String> BEFORE_KEY = Set.of(
            "api", "private", "secret", "access", "signing", "subscription", "app", "application",
            "client", "consumer", "encryption", "master", "auth", "license", "hmac", "ssh", "shared",
            "account", "service", "deploy", "session", "storage", "webhook");
    /**
     * What a run-together word may be cut into. Every piece has to be one
     * of these for the cut to count.
     */
    private static final Set<String> PARTS = Set.of(
            "token", "tokens", "secret", "secrets", "password", "passwords", "passwd", "pwd", "pass",
            "key", "keys", "id", "api", "auth", "oauth", "access", "refresh", "client", "db", "database",
            "user", "admin", "root", "bearer", "basic", "session", "private", "signing", "master",
            "service", "account", "app", "jwt", "csrf", "xsrf", "cookie", "subscription", "consumer");
    /** A run-together word longer than this is not searched for pieces. */
    private static final int MAX_GLUED = 40;

    private CredentialNames() {
    }

    public static boolean looksLikeCredential(String name) {
        List<String> words = new ArrayList<>();
        for (String word : words(name)) {
            List<String> pieces = pieces(word);
            if (pieces == null) {
                words.add(word);
            } else {
                words.addAll(pieces);
            }
        }
        for (int i = 0; i < words.size(); i++) {
            String w = words.get(i);
            if (WORDS.contains(w)) {
                return true;
            }
            if (("key".equals(w) || "keys".equals(w)) && i > 0
                    && BEFORE_KEY.contains(words.get(i - 1))) {
                return true;
            }
            if ("id".equals(w) && i > 0 && "session".equals(words.get(i - 1))) {
                return true;
            }
        }
        return false;
    }

    /**
     * A run-together word as the known words it is made of
     * ({@code accesstoken}: access, token), or null when it is not made of
     * them entirely. The longest known word is tried first at each place.
     */
    static List<String> pieces(String word) {
        if (word.length() > MAX_GLUED || PARTS.contains(word) || WORDS.contains(word)) {
            return null;
        }
        List<String> out = new ArrayList<>();
        return cut(word, 0, out) && out.size() > 1 ? out : null;
    }

    private static boolean cut(String word, int from, List<String> out) {
        if (from == word.length()) {
            return true;
        }
        for (int end = word.length(); end > from; end--) {
            String piece = word.substring(from, end);
            if (PARTS.contains(piece)) {
                out.add(piece);
                if (cut(word, end, out)) {
                    return true;
                }
                out.remove(out.size() - 1);
            }
        }
        return false;
    }

    /** The name's words, lower-cased: separators, digits and camelCase humps all cut. */
    static List<String> words(String name) {
        List<String> out = new ArrayList<>();
        if (name == null) {
            return out;
        }
        StringBuilder word = new StringBuilder();
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (!Character.isLetter(c)) {
                flush(word, out);
                continue;
            }
            if (word.length() > 0 && Character.isUpperCase(c)) {
                char prev = name.charAt(i - 1);
                boolean nextIsLower = i + 1 < name.length() && Character.isLowerCase(name.charAt(i + 1));
                // fooBar cuts before B; APIKey cuts before K (the last capital of a run
                // that a lower-case letter follows starts the next word)
                if (Character.isLowerCase(prev) || (Character.isUpperCase(prev) && nextIsLower)) {
                    flush(word, out);
                }
            }
            word.append(c);
        }
        flush(word, out);
        return out;
    }

    private static void flush(StringBuilder word, List<String> out) {
        if (word.length() > 0) {
            out.add(word.toString().toLowerCase(Locale.ROOT));
            word.setLength(0);
        }
    }
}
