package org.nmox.studio.apiclient.api;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.apiclient.api.SecretVariables.Resolved;
import org.nmox.studio.apiclient.model.ApiModel.Request;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The forms of a secret the search takes out, one test per form, each on a
 * text that holds that form and no other; and the forms it does NOT take
 * out, written down as what they are.
 *
 * <p>A third review left two mutants alive here: the {@code \xHH} escape
 * could be deleted, and so could the url-safe base64 without padding,
 * because the key the tests used encodes the same in both alphabets. The
 * key below does not: its base64 holds {@code +} and {@code /} and ends in
 * padding, so its four spellings are four different strings and each is
 * found only by its own needle.
 *
 * <p>The same review listed what an echo can do that no search follows
 * ({@link #whatIsNotRecognised}). Nothing in the product says the search is
 * complete: the default sends no body, and the preview's lead tells the
 * reader what was taken out and what to look for.
 */
class SecretRedactionFormsTest {

    /** Its base64 is {@code a2V5Pj4+Pz8/fnh5ejEyMw==}: a plus, a slash and two pads. */
    private static final String KEY = "key>>>???~xyz123";
    private static final byte[] BYTES = KEY.getBytes(StandardCharsets.UTF_8);
    private static final String STANDARD = Base64.getEncoder().encodeToString(BYTES);
    private static final String STANDARD_BARE = Base64.getEncoder().withoutPadding().encodeToString(BYTES);
    private static final String URL_SAFE = Base64.getUrlEncoder().encodeToString(BYTES);
    private static final String URL_SAFE_BARE = Base64.getUrlEncoder().withoutPadding().encodeToString(BYTES);

    private static final SecretRedaction REDACTION =
            new Resolved(Map.of(), List.of(), Map.of("k", KEY)).redaction(new Request());

    private static String clean(String text) {
        return REDACTION.text(text);
    }

    @Test
    @DisplayName("the fixture: the key's four base64 spellings are four different strings, none inside another but the bare ones in the padded")
    void theKeyTellsTheFourEncodingsApart() {
        assertThat(STANDARD).isEqualTo("a2V5Pj4+Pz8/fnh5ejEyMw==").contains("+").contains("/").endsWith("==");
        assertThat(URL_SAFE).contains("-").contains("_").endsWith("==").isNotEqualTo(STANDARD);
        assertThat(STANDARD_BARE).doesNotContain("=").isNotEqualTo(URL_SAFE_BARE);
        assertThat(List.of(STANDARD, STANDARD_BARE, URL_SAFE, URL_SAFE_BARE)).doesNotHaveDuplicates();
    }

    @Test
    @DisplayName("standard base64, padded: taken out whole, with no padding left behind")
    void standardBase64Padded() {
        assertThat(clean("v=" + STANDARD + ";")).isEqualTo("v={{k}};");
    }

    @Test
    @DisplayName("standard base64 without padding, followed by something that is not a pad: taken out")
    void standardBase64Bare() {
        assertThat(clean("v=" + STANDARD_BARE + ";")).isEqualTo("v={{k}};");
    }

    @Test
    @DisplayName("url-safe base64, padded: taken out whole")
    void urlSafeBase64Padded() {
        assertThat(clean("v=" + URL_SAFE + ";")).isEqualTo("v={{k}};");
    }

    @Test
    @DisplayName("M20: url-safe base64 WITHOUT padding (what a JWT segment is): taken out, by its own needle")
    void urlSafeBase64Bare() {
        assertThat(clean("v=" + URL_SAFE_BARE + ";")).isEqualTo("v={{k}};");
        assertThat(clean("eyJhbGciOiJIUzI1NiJ9." + URL_SAFE_BARE + ".sig")).isEqualTo("eyJhbGciOiJIUzI1NiJ9.{{k}}.sig");
    }

    @Test
    @DisplayName("M19: \\xHH, the escape JavaScript and Python print: each character alone written that way is still the key")
    void backslashXEscapes() {
        for (int i = 0; i < KEY.length(); i++) {
            String escaped = KEY.substring(0, i) + String.format("\\x%02x", (int) KEY.charAt(i)) + KEY.substring(i + 1);
            assertThat(clean("got '" + escaped + "'")).as("character %s", i).isEqualTo("got '{{k}}'");
        }
        StringBuilder all = new StringBuilder();
        KEY.chars().forEach(c -> all.append(String.format("\\x%02X", c)));
        assertThat(clean("got '" + all + "'")).as("every character, upper-case hex").isEqualTo("got '{{k}}'");
        assertThat(clean("got '\\x6b\\x65\\x79 and no more'")).as("three of its characters are not the key")
                .isEqualTo("got '\\x6b\\x65\\x79 and no more'");
    }

    @Test
    @DisplayName("another letter case: a server that upper-cases or lower-cases what it echoes still has the key taken out")
    void anotherLetterCase() {
        assertThat(clean("seen " + KEY.toUpperCase(Locale.ROOT) + ".")).isEqualTo("seen {{k}}.");
        assertThat(clean("seen KEY>>>???~XYZ123.")).isEqualTo("seen {{k}}.");
        assertThat(clean("seen Key>>>???~xYz123.")).isEqualTo("seen {{k}}.");
        // and the other case of a letter that arrives escaped
        assertThat(clean("seen %4bey%3E%3E%3E%3F%3F%3F~xyz123.")).as("%4b is K").isEqualTo("seen {{k}}.");
        assertThat(clean("seen \\u004Bey>>>???~xyz123.")).isEqualTo("seen {{k}}.");
        Resolved upper = new Resolved(Map.of(), List.of(), Map.of("k", "ABCDEF-123456-SECRET"));
        assertThat(upper.redaction(new Request()).text("x-seen-abcdef-123456-secret: 1"))
                .as("the review's header, as a value").isEqualTo("x-seen-{{k}}: 1");
    }

    @Test
    @DisplayName("hex of the key's bytes, in either case: taken out")
    void hexOfTheBytes() {
        String hex = HexFormat.of().formatHex(BYTES);
        assertThat(clean("x-hex-" + hex + ": 1")).isEqualTo("x-hex-{{k}}: 1");
        assertThat(clean("digest input " + hex.toUpperCase(Locale.ROOT) + " end")).isEqualTo("digest input {{k}} end");
        assertThat(clean("digest input " + hex.substring(0, hex.length() - 2) + " end"))
                .as("all but its last byte is not it").contains(hex.substring(0, 10));
    }

    @Test
    @DisplayName("what is NOT recognised, measured so nobody claims otherwise: each of these comes back from text() with the key still readable in it")
    void whatIsNotRecognised() {
        String reversed = new StringBuilder(KEY).reverse().toString();
        String twice = java.net.URLEncoder.encode(java.net.URLEncoder.encode(KEY, StandardCharsets.UTF_8),
                StandardCharsets.UTF_8);
        String bearer64 = Base64.getEncoder().encodeToString(("Bearer " + KEY).getBytes(StandardCharsets.UTF_8));
        String colon64 = Base64.getEncoder().encodeToString((":" + KEY).getBytes(StandardCharsets.UTF_8));
        String wrapped = STANDARD.substring(0, 12) + "\r\n" + STANDARD.substring(12);
        StringBuilder octal = new StringBuilder();
        KEY.chars().forEach(c -> octal.append('\\').append(Integer.toOctalString(c)));
        String masked = "************" + KEY.substring(KEY.length() - 4);
        String cut = KEY.substring(0, KEY.length() - 3) + "...";
        String split = KEY.substring(0, 6) + "\u200B" + KEY.substring(6);
        String quotedPrintable = KEY.replace(">", "=3E").replace("?", "=3F");
        for (String form : List.of(reversed, twice, bearer64, colon64, wrapped, octal.toString(), masked, cut, split,
                quotedPrintable)) {
            assertThat(clean("echo: " + form)).as(form).isEqualTo("echo: " + form);
        }
        // which is why the default sends no body, and why the preview's lead says this
        assertThat(org.nmox.studio.apiclient.api.SecretRedaction.MIN_LENGTH).isEqualTo(8);
    }
}
