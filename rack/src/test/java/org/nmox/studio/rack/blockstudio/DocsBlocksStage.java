package org.nmox.studio.rack.blockstudio;

import java.io.File;
import java.io.IOException;

/** Block Studio's scene, for the test of the store beside the other scenes. */
public final class DocsBlocksStage {

    private DocsBlocksStage() {
    }

    public static File in(File home) throws IOException {
        return new DocsBlocks().stage(home, "{\"en\":{\"page\":{\"order\":\"Order\",\"heading\":\"Shop\"}}}", "en");
    }
}
