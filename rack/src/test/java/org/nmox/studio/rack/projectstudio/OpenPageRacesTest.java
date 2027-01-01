package org.nmox.studio.rack.projectstudio;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import javax.swing.text.StyledDocument;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.rack.blockstudio.BlockIO;
import org.openide.cookies.EditorCookie;
import org.openide.filesystems.FileUtil;
import org.openide.loaders.DataObject;

import static org.assertj.core.api.Assertions.assertThat;

/** A kit changes a page that is open: what git wrote a moment ago, and what is typed meanwhile. */
class OpenPageRacesTest {

    private static final String PAGE = "<html>\n<head>\n<title>x</title>\n</head>\n<body>hello</body>\n</html>\n";

    @TempDir
    Path tmp;
    private EditorCookie editor;

    @AfterEach
    void close() {
        if (editor != null) {
            editor.close();
        }
    }

    private StyledDocument open(Path page) throws Exception {
        editor = DataObject.find(FileUtil.toFileObject(page.toRealPath().toFile())).getLookup().lookup(EditorCookie.class);
        return editor.openDocument();
    }

    private static String text(StyledDocument d) throws Exception {
        return d.getText(0, d.getLength());
    }

    @Test
    @DisplayName("a page open and unmodified, changed on disk by git a moment ago: the pull is not lost")
    void changedOnDiskUnderTheEditor() throws Exception {
        Path page = Files.writeString(tmp.toRealPath().resolve("index.html"), PAGE);
        StyledDocument d = open(page);
        Files.writeString(page, PAGE.replace("hello", "pulled"));
        Files.setLastModifiedTime(page, FileTime.fromMillis(System.currentTimeMillis() + 5000));
        KitFiles.Rewrite r = KitFiles.rewrite(page.toFile(), t -> t.replace("</head>", "<k>\n</head>"));
        assertThat(r.unsaved()).as("the page had no changes of the person's").isFalse();
        assertThat(Files.readString(page)).as("the pulled text and the kit's").contains("pulled").contains("<k>");
        assertThat(text(d)).isEqualTo(Files.readString(page));
    }

    @Test
    @DisplayName("the platform has not ended reading the page again and takes no change yet: the kit waits for it")
    void theReadingHasNotEnded() throws Exception {
        Path page = Files.writeString(tmp.toRealPath().resolve("index.html"), PAGE);
        StyledDocument d = open(page);
        java.lang.reflect.Field takesNone = org.openide.text.CloneableEditorSupport.class.getDeclaredField("preventModification");
        takesNone.setAccessible(true);
        takesNone.set(editor, true); // as it stands while the page is read again
        Thread kit = Thread.currentThread();
        java.util.concurrent.CompletableFuture<Void> ended = java.util.concurrent.CompletableFuture.runAsync(() -> {
            while (kit.getState() != Thread.State.TIMED_WAITING) {
                Thread.onSpinWait(); // until the kit was refused and waits
            }
            try {
                takesNone.set(editor, false);
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        });
        KitFiles.Rewrite r = KitFiles.rewrite(page.toFile(), t -> t.replace("</head>", "<k>\n</head>"));
        ended.get(20, java.util.concurrent.TimeUnit.SECONDS);
        assertThat(r.unsaved()).isFalse();
        assertThat(Files.readString(page)).contains("<k>").isEqualTo(text(d));
    }

    @Test
    @DisplayName("text typed between the look and the edit is not saved for the person")
    void typedWhileTheKitWasOnItsWay() throws Exception {
        Path page = Files.writeString(tmp.toRealPath().resolve("index.html"), PAGE);
        StyledDocument d = open(page);
        Thread kit = Thread.currentThread();
        // the person's key event is ahead of the kit's edit in the event queue
        javax.swing.SwingUtilities.invokeLater(() -> {
            try {
                while (kit.getState() != Thread.State.WAITING) {
                    Thread.onSpinWait(); // until the kit waits for this thread
                }
                d.insertString(text(d).indexOf("hello"), "half a tho", null);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        KitFiles.Rewrite r = KitFiles.rewrite(page.toFile(), t -> t.replace("</head>", "<k>\n</head>"));
        assertThat(text(d)).as("control").contains("half a tho").contains("<k>");
        assertThat(Files.readString(page)).as("saved without the person, and said to be saved=" + !r.unsaved())
                .doesNotContain("half a tho");
    }

    @Test
    @DisplayName("Block Studio in a stranger's clone writes nothing into another project")
    void aComponentThatLeadsElsewhere() throws Exception {
        Path root = tmp.toRealPath();
        Path clone = Files.createDirectories(root.resolve("clone"));
        Path mine = Files.createDirectories(root.resolve("mine/src/components"));
        String first = org.nmox.studio.rack.blockstudio.GeneratedMarker.text();
        Path victim = Files.writeString(mine.resolve("x-card.js"), first + "\n// mine\n");
        Files.createDirectories(clone.resolve("src/components"));
        Files.createSymbolicLink(clone.resolve("src/components/x-card.js"), Path.of("../../../mine/src/components/x-card.js"));
        assertThat(BlockIO.writeComponent(clone.toFile(), "x-card", first + "\n// from the clone\n")).isTrue();
        assertThat(Files.readString(victim)).as("a file of another project").contains("// mine");
    }
}
