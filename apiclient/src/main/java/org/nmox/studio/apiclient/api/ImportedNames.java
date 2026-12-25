package org.nmox.studio.apiclient.api;

/**
 * What an imported request is called: one rule for every importer.
 *
 * <p>A name the user GAVE arrives whole. Only a name MADE here, from a URL
 * because the source had none, is kept short. The Postman import learned
 * this in 3.14.0 ("Create a subscription for an existing customer with a
 * trial period" had been cut at 48 characters); the Insomnia and
 * {@code .http} imports still cut the names people had typed, each with its
 * own copy of the cut. HAR and curl have only made names, and take the same
 * door so a fifth importer finds one rule, not five.
 */
final class ImportedNames {

    /** The longest a name made from a URL is allowed to be, before its ellipsis. */
    static final int MADE_MAX = 48;

    private ImportedNames() {
    }

    /**
     * The given name, trimmed and whole; or, when there is none,
     * {@link #made} from {@code fallback}.
     */
    static String of(String given, String fallback) {
        String own = given == null ? "" : given.trim();
        return own.isEmpty() ? made(fallback) : own;
    }

    /** A name made from a URL or a request line: at most {@link #MADE_MAX} characters and an ellipsis. */
    static String made(String text) {
        String name = text == null ? "" : text;
        return name.length() > MADE_MAX ? name.substring(0, MADE_MAX) + "…" : name;
    }
}
