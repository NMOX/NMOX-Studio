package org.nmox.studio.core.secrets;

import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * What a credential looks like in a log, a command line or a header, taken
 * out before anybody else reads it: a problem report is pasted into a public
 * issue, and what KVASIR is told goes to a service. So a doubt is a secret:
 * a shape that sometimes takes a harmless word is right here, and one that
 * lets a key through is not.
 *
 * <p>The patterns run one after the other over 64 KB of text that anything
 * may have written into. Each starts at a word it knows and reads on in one
 * direction or within a bound, so none can read a long run of one character
 * again from each of them ({@code aHostileLogIsReadInTime}). They run on the
 * whole text: a key lies across lines, and a value may stand on the next one.
 *
 * <p>What cannot be told: a password in a sentence, and one with a space in
 * it and no quotes around it. The person reads the report before it goes.
 */
public final class SecretShapes {

    /** Between a name and its value: a quote that may be escaped, and one of the signs that languages write. */
    private static final String IS = "\\\\{0,3}[\"']?\\]?\\s{0,20}(?:=>|[=:]|%3[AaDd])\\s{0,20}";
    /** Up to the end of the quotes or brackets, escaped quotes included; a missing end is the end of the line. */
    private static final String QUOTED = "\\\\{1,3}\"[^\"\\n]*+\"?|\"(?:[^\"\\\\\\n]|\\\\.)*+\"?|'(?:[^'\\\\\\n]|\\\\.)*+'?"
            + "|\\{[^}\\n]*+\\}?|\\[[^\\]\\n]*+\\]?";
    /** A token is a word of its own; the letters of a percent escape before it are not part of it. */
    private static final String WORD = "(?:(?<![A-Za-z0-9])|(?<=%[0-9A-Fa-f]{2}))";

    private static final List<Pattern> ALL = Stream.of(
            // a private key, also one whose first lines were before the part of the log that was read
            "\\A(?:[A-Za-z0-9+/= \\t]*+\\r?\\n)*+-----END [A-Z ]{0,40}PRIVATE KEY-----",
            "-----BEGIN [A-Z ]{0,40}PRIVATE KEY-----(?s:.*?)(?:-----END [A-Z ]{0,40}PRIVATE KEY-----|\\z)",
            // headers that are nothing but a credential, whatever the scheme: to the end of the list or the line
            "(?i)(?:authorization|cookie)\\\\{0,3}[\"']?\\s{0,20}(?:=>|[=:])\\s{0,20}(?:\\[[^\\]]{0,4000}+\\]?|[^\\n]*+)",
            "(?i)bearer\\s{1,20}[A-Z0-9._~+/=-]{8,}",
            "(?<![A-Za-z])(?:[Bb]asic|BASIC)\\s{1,20}(?=[A-Za-z0-9/+][a-z/+]{0,400}[A-Z0-9=])[A-Za-z0-9+/=]{8,}",
            // a token known by how it starts
            WORD + "(?:sk-[A-Za-z0-9_-]{16,}|[sr]k_(?:live|test)_[A-Za-z0-9]{8,}|whsec_[A-Za-z0-9+/=]{8,}"
            + "|gh[pousr]_[A-Za-z0-9]{8,}|github_pat_[A-Za-z0-9_]{8,}|gl(?:pat|rt|dt|cbt|ptt|ft|soat|imt|agent)-[A-Za-z0-9_-]{8,}"
            + "|xox[a-z]-[A-Za-z0-9-]{8,}|A[KS]IA[A-Z0-9]{16}|AIza[A-Za-z0-9_-]{20,}|npm_[A-Za-z0-9]{20,}"
            + "|do[a-z]_v1_[A-Za-z0-9]{8,}|hf_[A-Za-z0-9]{16,}|eyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9._-]+"
            + "|hv[sbr]\\.[A-Za-z0-9_-]{16,}|ya29\\.[A-Za-z0-9._-]{8,}|GOCSPX-[A-Za-z0-9_-]{8,}|pypi-[A-Za-z0-9_-]{16,}"
            + "|SG\\.[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}|dckr_pat_[A-Za-z0-9_-]{8,})",
            // an address that is the key: web hooks, and the RPC nodes' /v3/<key>
            "(?i)(?:hooks\\.slack\\.com/services|discord(?:app)?\\.com/api/webhooks)/[^\\s\"']++",
            "(?<=/v[0-9]/)(?=[A-Za-z_-]{0,60}[0-9])[A-Za-z0-9_-]{20,}",
            "(?i)(?<=[?&;])(?:key|sig)=[^\\s&\"']++",
            // the private key of a chain account. A transaction's number has the same shape and goes too
            "0x[0-9a-fA-F]{64}(?![0-9a-fA-F])",
            // name = value and "name": "value", whatever stands before the name (DB_PASSWORD, client_secret)
            "(?i)(?:(?:api|access|private|auth|account|signing|encryption|master|shared|functions)[_-]?key"
            + "|(?<!unexpected )token|secret(?:[_-]?key)?(?:_base)?|passw(?:or)?d|passphrase|pwd|mnemonic|credentials?"
            + "|(?<=[_-])pass)" + IS + "(?:" + QUOTED + "|(?<==\\s{0,20})\\S+|\\S{4,})",
            "(?i)(?:signature|(?<![a-z])_?auth)" + IS + "(?:\\\\{0,3}[\"'])?[A-Z0-9+/=_%-]{12,}",
            "(?i)<(?:password|passphrase|token|secret|api-?key|private-?key)>[^<\\n]*+",
            // --password value, -u name:password, mysql -ppassword
            "(?i)(?<![\\w-])-[\\w-]{0,40}(?:api-?key|private-?key|token|secrets?+|passw(?:or)?d|passphrase|mnemonic)"
            + "(?!-(?:dir|file|path|limit))[\\w-]{0,40}[ \\t]{1,20}(?:\"[^\"\\n]*+\"?|'[^'\\n]*+'?|[^\\s-]\\S{3,})",
            "(?<=\\s)(?:-u|--user)[ \\t]{1,20}[\"']?[^\\s:\"']{1,100}:[^\\s\"']++",
            "(?<![\\w-])(?:mysql|mariadb)(?:dump|admin)?(?=[ \\t])[^\\n]{0,200}?[ \\t]-p[^\\s]++",
            "jdbc:oracle:[a-z]{1,10}:[^\\s/@]{1,100}/[^\\s@]{1,200}@")
            .map(Pattern::compile).toList();

    /**
     * Who signs in where: {@code scheme://name:password@host}, up to the last
     * {@code @} before the path. The second form is a password with a slash in
     * it; digits and a slash after the colon are a port and a path.
     */
    private static final List<Pattern> USER_INFO = Stream.of(
            "://[^\\s/\"]*@",
            "://[^\\s/:@\"]{1,100}:(?![0-9]{1,5}/)[^\\s\"@]{1,200}@")
            .map(Pattern::compile).toList();

    private SecretShapes() {
    }

    /** The text with every shape above taken out of it. */
    public static String takenOut(String text) {
        return takenOut(text, false);
    }

    /**
     * The same for lines that were printed one after the other, read as the
     * one text they are, because a key lies across lines. As many come back
     * as went in: of a key over five lines the first says so and four are empty.
     */
    public static List<String> takenOut(List<String> lines) {
        String text = lines.stream().map(line -> line.replace('\n', ' ')).collect(java.util.stream.Collectors.joining("\n"));
        return lines.isEmpty() ? List.of() : List.of(takenOut(text, true).split("\n", -1));
    }

    private static String takenOut(String text, boolean keepsLines) {
        String out = text;
        for (Pattern secret : ALL) {
            out = keepsLines
                    ? secret.matcher(out).replaceAll(m -> "[redacted]" + "\n".repeat((int) m.group().chars().filter(c -> c == '\n').count()))
                    : secret.matcher(out).replaceAll("[redacted]");
        }
        for (Pattern who : USER_INFO) {
            out = who.matcher(out).replaceAll("://[redacted]@");
        }
        return out;
    }
}
