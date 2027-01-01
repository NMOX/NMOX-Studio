package org.nmox.studio.rack.service;

import java.io.File;
import org.json.JSONObject;
import org.nmox.studio.rack.model.RackIO;
import org.openide.util.NbBundle;

/**
 * Why a file the person chose did not become a rack, in their language. The
 * words of {@link RackIO} and of the parser are English and go to the log.
 */
@NbBundle.Messages({
    "# {0} - the file's name; {1} - its size in KiB; {2} - the limit in MiB",
    "WhyNoRack_tooLarge={0} is {1} KiB, over the {2} MiB limit.",
    "# {0} - the file's name",
    "WhyNoRack_conflicted={0} has unresolved merge conflicts.",
    "# {0} - the file's name",
    "WhyNoRack_unreadable={0} could not be read.",
    "# {0} - the file's name; {1} - the name it was kept under",
    "WhyNoRack_corrupt={0} is not valid JSON. Your file was kept as {1}.",
    "# {0} - the file's name",
    "WhyNoRack_corruptUnkept={0} is not valid JSON and no copy of it could be kept.",
    "# {0} - the file's name",
    "WhyNoRack_newer={0} was saved by a newer NMOX Studio, and this version cannot read it.",
    "WhyNoRack_notARack=This is not a rack that NMOX Studio can read."
})
public final class WhyNoRack {

    private WhyNoRack() {
    }

    /** What {@link RackIO#readDocument} refused the file for. */
    public static String refused(File file, Exception refusal) {
        String name = file.getName();
        java.util.logging.Logger.getLogger(WhyNoRack.class.getName()).info(() -> "no rack from " + name + ": " + refusal);
        return switch (refusal) {
            case RackIO.PatchTooLargeException tooLarge ->
                Bundle.WhyNoRack_tooLarge(name, tooLarge.kib(), RackIO.PatchTooLargeException.capMib());
            case RackIO.PatchConflictedException conflicted -> Bundle.WhyNoRack_conflicted(name);
            case RackIO.PatchNewerException newer -> Bundle.WhyNoRack_newer(name);
            case RackIO.PatchUnreadableException unreadable -> Bundle.WhyNoRack_unreadable(name);
            case RackIO.CorruptPatchException corrupt -> corrupt.backupName() == null
                ? Bundle.WhyNoRack_corruptUnkept(name) : Bundle.WhyNoRack_corrupt(name, corrupt.backupName());
            default -> Bundle.WhyNoRack_unreadable(name);
        };
    }

    /** The file is JSON, and its shape is no rack's: a newer version's, or something else altogether. */
    public static String notARack(File file, JSONObject doc, RuntimeException shape) {
        return RackIO.formatOf(doc) > RackIO.FORMAT
                ? refused(file, new RackIO.PatchNewerException("format " + RackIO.formatOf(doc), shape)) : notARack(shape);
    }

    /** The same where there is no file to name, or its version was asked before. */
    public static String notARack(RuntimeException shape) {
        java.util.logging.Logger.getLogger(WhyNoRack.class.getName()).info(() -> "not a rack: " + shape);
        return Bundle.WhyNoRack_notARack();
    }
}
