package org.nmox.studio.rack.service;

import java.io.File;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * A project on {@code \\server\share}. The JDK's {@code File} has one more
 * folder above the share, {@code \\server}, and its {@code Path} throws when
 * asked for that one: until 3.23.4 a yes to such a project ended there.
 */
@EnabledOnOs(value = OS.WINDOWS, disabledReason = "LAW_DOES_NOT_APPLY: only Windows writes a share as a folder")
class NetworkFolderTest {

    @Test
    @DisplayName("the folders above a project on a share are looked at, up to the share and not beyond")
    void theFoldersAbove(@TempDir Path tmp) throws Exception {
        String local = tmp.toRealPath().toString();
        File share = new File("\\\\localhost\\" + local.charAt(0) + "$" + local.substring(2) + "\\shop");
        // only an administrator reaches the disk by that name; the build's runner is one
        assumeTrue(System.getenv("CI") != null || share.mkdirs(), "this machine does not share its disk as " + share);
        assertThat(share.mkdirs() || share.isDirectory()).as("made " + share).isTrue();
        assertThat(FoldersAbove.of(share, share)).noneMatch(above -> above.folder().getPath().equals("\\\\localhost"));
    }

    @Test
    @DisplayName("a project trusted on a server that is away has no place, and asking throws nothing")
    void aServerThatIsAway() {
        // a name Windows cannot resolve: reserved for that by RFC 2606
        assertThat(WorkspaceTrust.place(new File("\\\\server.invalid\\share\\shop"))).isNull();
    }
}
