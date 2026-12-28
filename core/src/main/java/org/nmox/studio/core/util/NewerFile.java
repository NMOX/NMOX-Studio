package org.nmox.studio.core.util;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * Whether a project file came from a newer NMOX Studio than this one, asked
 * when the file did not parse as what this one expects.
 *
 * <p>Every studio reads the {@code version} of its file and keeps a newer
 * one read-only. But the check stood inside the parse, and a newer format is
 * allowed to keep something else under a name this version knows. Then the
 * parse threw before anybody had looked at the version, the file was taken
 * for a broken one, and the window started empty and could write over it.
 * Five of the seven files were open to that ({@code ProjectFileLawsTest}).
 */
public final class NewerFile {

    private NewerFile() {
    }

    /**
     * True when {@code document} is JSON and says it is of a version above
     * {@code writes}, the highest this build writes. False for anything that
     * is not a JSON object: that is a broken file, not a newer one.
     */
    public static boolean is(String document, int writes) {
        return versionOf(document) > writes;
    }

    /** The version {@code document} says it is of, or 0: no JSON object, or one that says none. */
    public static int versionOf(String document) {
        try {
            return new JSONObject(document).optInt("version", 0);
        } catch (JSONException broken) {
            return 0;
        }
    }
}
