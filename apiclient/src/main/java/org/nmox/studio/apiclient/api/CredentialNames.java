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
 * {@code OAuthToken}, {@code X-API-Key} and {@code client_secret} are. A
 * false positive costs a masked row the user can untick ({@code auth_url}
 * is one); a false negative costs a leaked key, so the list leans wide.
 */
public final class CredentialNames {

    private static final Set<String> WORDS = Set.of(
            "token", "tokens", "secret", "secrets", "password", "passwords",
            "passwd", "pwd", "passphrase", "apikey", "apikeys", "auth",
            "authorization", "bearer", "credential", "credentials", "jwt");
    /** Two-word credentials: the second word alone ({@code key}) is not one. */
    private static final Set<String> BEFORE_KEY = Set.of("api", "private", "secret", "access");

    private CredentialNames() {
    }

    public static boolean looksLikeCredential(String name) {
        List<String> words = words(name);
        for (int i = 0; i < words.size(); i++) {
            String w = words.get(i);
            if (WORDS.contains(w)) {
                return true;
            }
            if (("key".equals(w) || "keys".equals(w)) && i > 0
                    && BEFORE_KEY.contains(words.get(i - 1))) {
                return true;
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
