package org.nmox.studio.rack.blockstudio;

import java.io.File;

/** Block Studio's file for {@code application}'s tests: the load its window uses is this package's own. */
public final class BlocksFile {

    /** What a load found; {@code json} is null where the window shows no workspace. */
    public record Read(boolean readOnly, boolean said, String json) {
    }

    private BlocksFile() {
    }

    public static Read read(File dir) {
        BlockIO.Loaded l = BlockIO.loadForStudio(dir);
        return new Read(l.lockedReason() != null, l.lockedReason() != null || l.note() != null,
                l.workspace() == null ? null : l.workspace().toJson().toString(2));
    }
}
