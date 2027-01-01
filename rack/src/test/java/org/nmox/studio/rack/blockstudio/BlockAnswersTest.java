package org.nmox.studio.rack.blockstudio;

import java.awt.Component;
import java.awt.Container;
import java.awt.EventQueue;
import java.awt.SecondaryLoop;
import java.awt.Toolkit;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.swing.SwingUtilities;
import javax.swing.text.JTextComponent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.rack.service.Heard;
import org.nmox.studio.rack.service.RackService;
import org.openide.DialogDescriptor;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.util.Lookup;
import org.openide.util.RequestProcessor;
import org.openide.util.lookup.Lookups;
import org.openide.util.lookup.ProxyLookup;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Block Studio acts on the components it was asked about (3.24.13). A
 * question runs the event thread, so another project can be opened under it;
 * and while the new project's file was being read, the window already named
 * the new folder and still held the old canvas: Save wrote one project's
 * component into the other's {@code src/components}.
 */
class BlockAnswersTest {

    @TempDir Path tmp;
    private Path shop;
    private Path blog;
    private File before;
    private BlockStudioTopComponent studio;
    private final List<String> refused = new java.util.concurrent.CopyOnWriteArrayList<>();
    private final Person person = new Person();

    @BeforeAll
    static void noRealPreferences() {
        BlockActiveMemory.useMemoryStoreForTests();
    }

    @BeforeEach
    void twoProjects() throws Exception {
        before = RackService.getDefault().getRack().getProjectDir();
        shop = project("shop", "shop-cart", "shop-list");
        blog = project("blog", "blog-post", "blog-list");
        aim(shop);
        SwingUtilities.invokeAndWait(() -> studio = new BlockStudioTopComponent());
        studio.openBrowser = false;
        SwingUtilities.invokeAndWait(studio::componentOpened);
        SwingUtilities.invokeAndWait(studio::componentShowing);
        settle();
        assertThat(tags()).containsExactly("shop-cart", "shop-list");
        Heard.into(refused);
    }

    @AfterEach
    void close() throws Exception {
        Heard.stop();
        SwingUtilities.invokeAndWait(studio::componentClosed);
        settle();
        RackService.getDefault().getRack().setProjectDir(before);
    }

    private Path project(String name, String... tags) throws Exception {
        Path dir = Files.createDirectory(tmp.resolve(name));
        BlockWorkspace ws = new BlockWorkspace();
        ws.activeDoc().root().setParam("tag", tags[0]);
        for (int i = 1; i < tags.length; i++) {
            ws.add().root().setParam("tag", tags[i]);
        }
        ws.setActive(0);
        Files.writeString(dir.resolve(BlockIO.WORKSPACE_FILE), ws.toJson().toString(2) + "\n");
        return dir;
    }

    private static void aim(Path dir) {
        RackService.getDefault().getRack().setProjectDir(dir.toFile());
    }

    // ---- while the new project's file is being read ----------------------

    @Test
    @DisplayName("Save and Save All while the other project is being read write nothing into it, and say so")
    void aSaveDuringTheLoad() throws Exception {
        Runnable go = holdLane();
        aim(blog);
        SwingUtilities.invokeAndWait(() -> { });

        edt(() -> assertThat(((BlockCanvas) field("canvas")).doc())
                .as("no edit goes into components that are saved nowhere any more").isNull());
        edt(() -> call("saveComponent"));
        edt(studio::saveAllComponents);
        go.run();
        settle();

        assertThat(blog.resolve("src")).as("the shop's components are not the blog's").doesNotExist();
        assertThat(shop.resolve("src")).doesNotExist();
        assertThat(refused).hasSize(2).containsOnly(
                Bundle.BlockStudioTopComponent_stillReading(BlockIO.WORKSPACE_FILE));
        assertThat(tags()).containsExactly("blog-post", "blog-list");

        edt(() -> call("saveComponent"));
        settle();
        assertThat(blog.resolve("src/components/blog-post.js")).as("the control: read, it is saved").exists();
    }

    @Test
    @DisplayName("a save while the same project's pulled file is being read is refused too: it would write the components from before the pull")
    void aSaveDuringAReload() throws Exception {
        Runnable go = holdLane();
        edt(() -> studio.readAgainOverPendingEdits(shop.toFile()));

        edt(() -> call("saveComponent"));
        edt(studio::saveAllComponents);
        go.run();
        settle();

        assertThat(shop.resolve("src")).doesNotExist();
        assertThat(refused).hasSize(2).containsOnly(Bundle.BlockStudioTopComponent_stillReading(BlockIO.WORKSPACE_FILE));
    }

    @Test
    @DisplayName("two project changes in a row: the first one's components are never on screen under the second one's name")
    void theNewestLoadWins() throws Exception {
        Path docs = project("docs", "docs-page");
        Runnable go = holdLane();
        aim(blog);
        SwingUtilities.invokeAndWait(() -> { });
        CountDownLatch blogIsRead = new CountDownLatch(1);
        CountDownLatch docsMayRead = new CountDownLatch(1);
        lane().post(() -> {
            blogIsRead.countDown();
            await(docsMayRead);
        });
        aim(docs);
        SwingUtilities.invokeAndWait(() -> { });
        go.run();
        await(blogIsRead);

        edt(() -> call("saveComponent"));
        docsMayRead.countDown();
        settle();

        assertThat(docs.resolve("src")).as("the blog's component is not the docs'").doesNotExist();
        assertThat(refused).containsExactly(Bundle.BlockStudioTopComponent_stillReading(BlockIO.WORKSPACE_FILE));
        assertThat(tags()).containsExactly("docs-page");
    }

    @Test
    @DisplayName("an edit made while a pulled file is being read is not kept, and that is said")
    void anEditDuringAReload() throws Exception {
        Runnable go = holdLane();
        edt(() -> reload(Bundle.BlockStudioTopComponent_reloaded(BlockIO.WORKSPACE_FILE)));
        person.typed = "shop-basket";
        edt(this::editRoot);
        edt(() -> {
            // the edit's own save comes due while the file is still being read
            ((javax.swing.Timer) field("saver")).stop();
            studio.persist();
        });
        go.run();
        settle();

        assertThat(tags()).containsExactly("shop-cart", "shop-list");
        assertThat(refused).isEmpty();
        String[] status = new String[1];
        edt(() -> status[0] = studio.statusText());
        assertThat(status[0]).isEqualTo(Bundle.BlockStudioTopComponent_externalEditWins(BlockIO.WORKSPACE_FILE));
    }

    // ---- under a question ------------------------------------------------

    @Test
    @DisplayName("Delete, answered after another project was opened, deletes nothing there and says so")
    void deleteUnderAChange() throws Exception {
        person.meanwhile = () -> openAndLoad(blog);

        edt(() -> call("removeComponent"));
        settle();

        assertThat(person.asked).hasSize(1);
        assertThat(tags()).containsExactly("blog-post", "blog-list");
        assertThat(refused).containsExactly(Bundle.BlockStudioTopComponent_left());
        assertThat(components(shop)).contains("shop-cart").contains("shop-list");
    }

    @Test
    @DisplayName("Delete, answered while the other project is still being read, deletes nothing and says so")
    void deleteUnderAnUnfinishedLoad() throws Exception {
        Runnable go = holdLane();
        person.meanwhile = () -> {
            aim(blog);
            pump();
        };

        edt(() -> call("removeComponent"));
        go.run();
        settle();

        assertThat(tags()).containsExactly("blog-post", "blog-list");
        assertThat(refused).containsExactly(Bundle.BlockStudioTopComponent_left());
    }

    @Test
    @DisplayName("the parameters of a piece, confirmed after another project was opened, change nothing and say so")
    void parametersUnderAChange() throws Exception {
        String shopBefore = components(shop);
        String blogBefore = components(blog);
        person.typed = "typed-tag";
        person.meanwhile = () -> openAndLoad(blog);

        edt(this::editRoot);
        settle();

        assertThat(tags()).containsExactly("blog-post", "blog-list");
        assertThat(refused).containsExactly(Bundle.BlockStudioTopComponent_left());
        assertThat(components(shop)).isEqualTo(shopBefore);
        assertThat(components(blog)).isEqualTo(blogBefore);
    }

    @Test
    @DisplayName("an edit made right before the window is closed is in the file when it has closed, and nothing is written later")
    void closedRightAfterAnEdit() throws Exception {
        person.typed = "shop-basket";
        edt(this::editRoot);

        String[] onDisk = new String[1];
        boolean[] waiting = new boolean[1];
        edt(() -> {
            studio.componentClosed();
            try {
                onDisk[0] = components(shop);
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
            waiting[0] = ((javax.swing.Timer) field("saver")).isRunning();
        });

        assertThat(onDisk[0]).contains("shop-basket");
        assertThat(waiting[0]).as("a save still waiting after the window is gone").isFalse();
        assertThat(refused).isEmpty();
    }

    @Test
    @DisplayName("Open Component, chosen after another project was opened, replaces nothing there and says so")
    void openUnderAChange() throws Exception {
        Path file = componentNamed("blog-post");
        String blogBefore = components(blog);
        BlockDoc[] onCanvas = new BlockDoc[1];
        choose(file);
        person.meanwhile = () -> {
            openAndLoad(blog);
            onCanvas[0] = studio.currentDoc();
        };

        edt(() -> call("openComponent"));
        settle();

        edt(() -> assertThat(studio.currentDoc()).as("the blog's own blog-post").isSameAs(onCanvas[0]));
        assertThat(refused).containsExactly(Bundle.BlockStudioTopComponent_left());
        assertThat(components(blog)).isEqualTo(blogBefore);
    }

    @Test
    @DisplayName("the project changes while the chosen file is being read: it goes nowhere, and that is said")
    void openReadUnderAChange() throws Exception {
        choose(componentNamed("blog-post"));
        String blogBefore = components(blog);
        Runnable go = holdLane();

        edt(() -> call("openComponent"));
        aim(blog);
        SwingUtilities.invokeAndWait(() -> { });
        go.run();
        settle();

        assertThat(refused).containsExactly(Bundle.BlockStudioTopComponent_left());
        assertThat(components(blog)).isEqualTo(blogBefore);
    }

    @Test
    @DisplayName("the control: with no change under the question, all three do what was asked")
    void nothingUnderTheQuestion() throws Exception {
        person.typed = "shop-basket";
        edt(this::editRoot);
        settle();
        assertThat(tags()).containsExactly("shop-basket", "shop-list");

        choose(componentNamed("shop-card"));
        edt(() -> call("openComponent"));
        settle();
        assertThat(tags()).containsExactly("shop-basket", "shop-list", "shop-card");

        edt(() -> call("removeComponent"));
        settle();
        assertThat(tags()).containsExactly("shop-basket", "shop-list");
        assertThat(refused).isEmpty();
    }

    // ---- what the disk refused, and where a component goes (3.24.23) ------

    @Test
    @DisplayName("an edit the disk refused is there when the window was closed and opened, and is written when the disk takes it")
    @org.junit.jupiter.api.condition.DisabledOnOs(value = org.junit.jupiter.api.condition.OS.WINDOWS,
            disabledReason = "LAW_DOES_NOT_APPLY: a folder on Windows has no write bit that Java can take away")
    void aRefusedEditAndTheNextLook() throws Exception {
        assertThat(shop.toFile().setWritable(false)).isTrue();
        try {
            person.typed = "shop-basket";
            edt(this::editRoot);
            savesNow();
            assertThat(refused).as("the control: the refusal was said").hasSize(1);
            closedAndOpened();
            assertThat(tags()).containsExactly("shop-basket", "shop-list");
            assertThat(components(shop)).doesNotContain("shop-basket");
        } finally {
            shop.toFile().setWritable(true);
        }
        closedAndOpened();
        assertThat(tags()).containsExactly("shop-basket", "shop-list");
        assertThat(components(shop)).contains("shop-basket");

        // and from here on the file is read again as ever
        Files.writeString(shop.resolve(BlockIO.WORKSPACE_FILE), components(blog));
        closedAndOpened();
        assertThat(tags()).containsExactly("blog-post", "blog-list");
    }

    @Test
    @DisplayName("an edit the disk refused is tried once more when another project is opened, and does not go along")
    @org.junit.jupiter.api.condition.DisabledOnOs(value = org.junit.jupiter.api.condition.OS.WINDOWS,
            disabledReason = "LAW_DOES_NOT_APPLY: a folder on Windows has no write bit that Java can take away")
    void aRefusedEditAndAnotherProject() throws Exception {
        String blogBefore = components(blog);
        assertThat(shop.toFile().setWritable(false)).isTrue();
        try {
            person.typed = "shop-basket";
            edt(this::editRoot);
            savesNow();
        } finally {
            shop.toFile().setWritable(true);
        }
        aim(blog);
        settle();
        assertThat(tags()).containsExactly("blog-post", "blog-list");
        assertThat(components(blog)).isEqualTo(blogBefore);
        assertThat(components(shop)).contains("shop-basket");
    }

    @Test
    @DisplayName("a pull that lands over a refused edit wins, as over any other, and that is said")
    @org.junit.jupiter.api.condition.DisabledOnOs(value = org.junit.jupiter.api.condition.OS.WINDOWS,
            disabledReason = "LAW_DOES_NOT_APPLY: a folder on Windows has no write bit that Java can take away")
    void aRefusedEditAndAPull() throws Exception {
        assertThat(shop.toFile().setWritable(false)).isTrue();
        try {
            person.typed = "shop-basket";
            edt(this::editRoot);
            savesNow();
        } finally {
            shop.toFile().setWritable(true);
        }
        refused.clear();
        String pulled = components(blog);
        Files.writeString(shop.resolve(BlockIO.WORKSPACE_FILE), pulled);
        closedAndOpened();
        assertThat(tags()).containsExactly("blog-post", "blog-list");
        assertThat(components(shop)).isEqualTo(pulled);
        assertThat(refused).as("said where it is read with the window closed")
                .containsExactly(Bundle.BlockStudioTopComponent_editNotSavedChanged("shop", BlockIO.WORKSPACE_FILE));
    }

    private void closedAndOpened() throws Exception {
        edt(studio::componentClosed);
        settle();
        edt(studio::componentOpened);
        edt(studio::componentShowing);
        settle();
    }

    @Test
    @DisplayName("an edit the disk refuses while the file is read again behind it stays on the canvas")
    @org.junit.jupiter.api.condition.DisabledOnOs(value = org.junit.jupiter.api.condition.OS.WINDOWS,
            disabledReason = "LAW_DOES_NOT_APPLY: a folder on Windows has no write bit that Java can take away")
    void aRefusedEditInFrontOfARead() throws Exception {
        assertThat(shop.toFile().setWritable(false)).isTrue();
        try {
            person.typed = "shop-basket";
            edt(() -> {
                editRoot();
                reload("read again"); // the edit is still waiting, so the save goes first and the read right behind it
            });
            settle();
            assertThat(refused).hasSize(1);
            assertThat(tags()).containsExactly("shop-basket", "shop-list");
        } finally {
            shop.toFile().setWritable(true);
        }
    }

    @Test
    @DisplayName("a pull seen, or a project change announced, just before the window is closed: nothing watches after it")
    void nothingWatchesAfterTheWindow() throws Exception {
        Files.writeString(shop.resolve(BlockIO.WORKSPACE_FILE), components(blog) + "\n\n");
        File f = BlockIO.workspaceFile(shop.toFile());
        Runnable go = holdLane();
        studio.onWorkspaceFileChanged(f.lastModified(), f.length()); // the watcher's own call
        edt(studio::componentClosed);
        go.run();
        settle();
        assertThat(field("pulse")).isNull();

        edt(studio::componentOpened);
        edt(studio::componentShowing);
        settle();
        assertThat(field("pulse")).as("the control: an open window is watched").isNotNull();
        edt(() -> {
            aim(blog); // the listener posts the load
            studio.componentClosed();
        });
        settle();
        assertThat(field("pulse")).isNull();
    }

    @Test
    @DisplayName("an edit made while a pulled file is read, and the window closed: the lost edit is said where it is read")
    void anEditDuringAReloadThenClosed() throws Exception {
        Runnable go = holdLane();
        edt(() -> reload("pulled"));
        person.typed = "shop-basket";
        edt(this::editRoot);
        java.util.concurrent.CompletableFuture<Void> lane = java.util.concurrent.CompletableFuture.runAsync(() -> {
            while (!(boolean) field("closed")) {
                Thread.onSpinWait(); // the window is being closed, and waits for the lane
            }
            go.run();
        });
        edt(studio::componentClosed);
        lane.get(30, java.util.concurrent.TimeUnit.SECONDS);
        settle();
        assertThat(components(shop)).doesNotContain("shop-basket");
        assertThat(refused).containsExactly(Bundle.BlockStudioTopComponent_editNotSavedChanged("shop", BlockIO.WORKSPACE_FILE));
    }

    @Test
    @DisplayName("a component that went through a link out of the project: the folder it really went to is said")
    void savedThroughALink() throws Exception {
        edt(() -> call("saveComponent"));
        settle();
        edt(() -> assertThat(studio.statusText()).as("the control").isEqualTo(Bundle.BlockStudioTopComponent_savedComponent("shop-cart")));

        Path shared = Files.createDirectories(tmp.resolve("shared").resolve("components"));
        Files.createDirectories(blog.resolve("src"));
        try {
            Files.createSymbolicLink(blog.resolve("src").resolve("components"), shared);
        } catch (java.io.IOException | UnsupportedOperationException noLinks) {
            org.junit.jupiter.api.Assumptions.abort("this computer's user may not make links");
        }
        aim(blog);
        settle();
        edt(() -> call("saveComponent"));
        settle();
        assertThat(shared.resolve("blog-post.js")).exists();
        edt(studio::saveAllComponents);
        settle();
        Path real = shared.toRealPath();
        edt(() -> assertThat(studio.statusText()).contains(Bundle.BlockStudioTopComponent_linkedSuffix(real).strip()));
        edt(() -> call("saveComponent"));
        settle();
        edt(() -> {
            try {
                assertThat(studio.statusText()).isEqualTo(Bundle.BlockStudioTopComponent_savedThroughLink("blog-post", shared.toRealPath()));
            } catch (java.io.IOException ex) {
                throw new java.io.UncheckedIOException(ex);
            }
        });
    }

    @Test
    @DisplayName("Open Component does not read a file without end")
    void aFileWithoutEnd() throws Exception {
        Path big = tmp.resolve("big.js");
        try (java.io.RandomAccessFile f = new java.io.RandomAccessFile(big.toFile(), "rw")) {
            f.setLength(org.nmox.studio.core.util.BoundedReads.DEFAULT_MAX_BYTES + 1);
        }
        choose(big);
        edt(() -> call("openComponent"));
        settle();
        assertThat(tags()).containsExactly("shop-cart", "shop-list");
        edt(() -> assertThat(studio.statusText()).contains("big.js").contains("MiB"));
    }

    // ---- what the review of 3.24.13 tried ----

    /** One TEXT-taking piece in the first component of each project, ids as Block Studio hands them out. */
    private void onePieceEach() throws Exception {
        for (Path p : List.of(shop, blog)) {
            BlockWorkspace ws = BlockWorkspace.fromJson(new org.json.JSONObject(components(p)));
            BlockDoc d = ws.components().get(0);
            Block b = d.create(BlockKind.ELEMENT);
            b.setParam("tag", p == shop ? "nav" : "article");
            assertThat(d.insert(d.root(), b, 0)).isTrue();
            Block c = d.create(BlockKind.ELEMENT);
            c.setParam("tag", p == shop ? "p" : "h1");
            assertThat(d.insert(d.root(), c, 1)).isTrue();
            Files.writeString(p.resolve(BlockIO.WORKSPACE_FILE), ws.toJson().toString(2) + "\n");
        }
        edt(() -> reload(null));
        settle();
    }

    private void mouse(int id, int y) {
        BlockCanvas c = (BlockCanvas) field("canvas");
        c.dispatchEvent(new java.awt.event.MouseEvent(c, id, System.currentTimeMillis(),
                java.awt.event.InputEvent.BUTTON1_DOWN_MASK, 30, y, 1, false, java.awt.event.MouseEvent.BUTTON1));
    }

    private void grabTheFirstPieceAndDragItDown() {
        List<BlockLayout.Row> rows = new BlockLayout(studio.currentDoc()).rows();
        mouse(java.awt.event.MouseEvent.MOUSE_PRESSED, rows.get(1).y() + 2);
        mouse(java.awt.event.MouseEvent.MOUSE_DRAGGED, rows.get(2).y() + rows.get(2).h() + 2);
    }

    /** A pull that brings a component: the file says something else than the canvas, so the pieces are read anew. */
    private void pullOneMoreComponent() throws Exception {
        BlockWorkspace ws = BlockWorkspace.fromJson(new org.json.JSONObject(components(shop)));
        ws.add().root().setParam("tag", "shop-pulled");
        Files.writeString(shop.resolve(BlockIO.WORKSPACE_FILE), ws.toJson().toString(2) + "\n");
    }

    private void savesNow() throws Exception {
        edt(() -> {
            ((javax.swing.Timer) field("saver")).stop();
            studio.persist();
        });
        settle();
    }

    @Test
    @DisplayName("a piece held by the mouse over a project change: letting go takes nothing out of the other project")
    void aDragOverAProjectChange() throws Exception {
        onePieceEach();
        String blogBefore = components(blog);
        edt(this::grabTheFirstPieceAndDragItDown);
        edt(() -> openAndLoad(blog));
        settle();
        edt(() -> mouse(java.awt.event.MouseEvent.MOUSE_RELEASED, 0));
        savesNow();
        assertThat(components(blog)).as("said: " + refused).isEqualTo(blogBefore);
    }

    @Test
    @DisplayName("a piece held by the mouse while the same project's file is pulled")
    void aDragOverAPull() throws Exception {
        onePieceEach();
        edt(this::grabTheFirstPieceAndDragItDown);
        pullOneMoreComponent();
        edt(() -> reload("pulled"));
        settle();
        edt(() -> mouse(java.awt.event.MouseEvent.MOUSE_RELEASED, 0));
        savesNow();
        assertThat(components(shop)).as("the piece is somewhere; said: " + refused).contains("\"nav\"");
    }

    @Test
    @DisplayName("a piece let go while the other project is being read")
    void aDragLetGoDuringTheLoad() throws Exception {
        onePieceEach();
        edt(this::grabTheFirstPieceAndDragItDown);
        Runnable go = holdLane();
        aim(blog);
        SwingUtilities.invokeAndWait(() -> { });
        try {
            edt(() -> mouse(java.awt.event.MouseEvent.MOUSE_RELEASED, 0));
        } finally {
            go.run();
            settle();
        }
    }

    @Test
    @DisplayName("the add menu left open over a pull: nothing is added, nothing is asked, and it is said")
    void theAddMenuOverAPull() throws Exception {
        Block parent = studio.currentDoc().root();
        pullOneMoreComponent();
        edt(() -> reload("pulled"));
        settle();
        person.typed = "typed-element";
        edt(() -> ((BlockCanvas) field("canvas")).insertKind(BlockKind.ELEMENT, parent, 0));
        savesNow();
        assertThat(person.asked).as("nothing is asked about a piece that is not there").isEmpty();
        assertThat(refused).as("and it is said").hasSize(1);
        assertThat(components(shop)).doesNotContain("typed-element");
    }

    @Test
    @DisplayName("the file read again with the same bytes under the parameters: the answer still counts")
    void sameBytesUnderTheParameters() throws Exception {
        person.typed = "shop-basket";
        person.meanwhile = this::touchedAndReadAgain;
        edt(this::editRoot);
        settle();
        assertThat(refused).isEmpty();
        assertThat(tags()).contains("shop-basket");
    }

    @Test
    @DisplayName("the file read again with the same bytes under Delete: the answer still counts")
    void sameBytesUnderDelete() throws Exception {
        person.meanwhile = this::touchedAndReadAgain;
        edt(() -> call("removeComponent"));
        settle();
        assertThat(refused).isEmpty();
        assertThat(tags()).containsExactly("shop-list");
    }

    private void touchedAndReadAgain() {
        File f = BlockIO.workspaceFile(shop.toFile());
        assertThat(f.setLastModified(1_700_000_000_000L)).isTrue();
        studio.onWorkspaceFileChanged(f.lastModified(), f.length());
        SecondaryLoop loop = Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
        lane().post(() -> EventQueue.invokeLater(() -> lane().post(() -> EventQueue.invokeLater(loop::exit))));
        loop.enter();
    }

    private String status() throws Exception {
        String[] s = new String[1];
        edt(() -> s[0] = studio.statusText());
        return s[0];
    }

    @Test
    @DisplayName("an edit waiting to be saved, the file pulled, another project opened: the lost edit is said")
    void anEditRefusedAfterTheSwitch() throws Exception {
        person.typed = "shop-basket";
        edt(this::editRoot);
        Files.writeString(shop.resolve(BlockIO.WORKSPACE_FILE), components(shop) + "\n\n");
        aim(blog);
        settle();
        assertThat(components(shop)).as("the control: it was not saved").doesNotContain("shop-basket");
        assertThat(refused).as("status line of the window: " + status()).isNotEmpty();
    }

    @Test
    @DisplayName("an edit waiting to be saved, the disk refuses it, another project opened: the lost edit is said")
    @org.junit.jupiter.api.condition.DisabledOnOs(value = org.junit.jupiter.api.condition.OS.WINDOWS,
            disabledReason = "LAW_DOES_NOT_APPLY: a folder on Windows has no write bit that Java can take away")
    void anEditTheDiskRefusesAtTheSwitch() throws Exception {
        person.typed = "shop-basket";
        edt(this::editRoot);
        assertThat(shop.toFile().setWritable(false)).isTrue();
        try {
            aim(blog);
            settle();
            assertThat(components(shop)).as("the control: it was not saved").doesNotContain("shop-basket");
            assertThat(refused).as("status line of the window: " + status()).isNotEmpty();
        } finally {
            shop.toFile().setWritable(true);
        }
    }

    @Test
    @DisplayName("an edit made while the pulled file is read, then another project: the lost edit is said")
    void anEditDuringAReloadThenASwitch() throws Exception {
        Runnable go = holdLane();
        edt(() -> reload("pulled"));
        person.typed = "shop-basket";
        edt(this::editRoot);
        aim(blog);
        SwingUtilities.invokeAndWait(() -> { });
        go.run();
        settle();
        assertThat(components(shop)).as("the control: it was not saved").doesNotContain("shop-basket");
        assertThat(refused).as("status line of the window: " + status()).isNotEmpty();
    }

    @Test
    @DisplayName("control: two edits and saves, an undo, closed and opened, a folder with no file")
    void ordinaryUse() throws Exception {
        person.typed = "shop-one";
        edt(this::editRoot);
        savesNow();
        person.typed = "shop-two";
        edt(this::editRoot);
        savesNow();
        assertThat(components(shop)).contains("shop-two");
        edt(() -> { studio.componentClosed(); studio.componentOpened(); studio.componentShowing(); });
        settle();
        edt(() -> call("saveComponent"));
        settle();
        assertThat(shop.resolve("src/components/shop-two.js")).exists();
        edt(() -> call("removeComponent"));
        savesNow();
        assertThat(components(shop)).doesNotContain("shop-two");
        Path fresh = Files.createDirectory(tmp.resolve("fresh"));
        aim(fresh);
        settle();
        person.typed = "fresh-one";
        edt(this::editRoot);
        savesNow();
        edt(() -> call("saveComponent"));
        settle();
        assertThat(components(fresh)).contains("fresh-one");
        assertThat(fresh.resolve("src/components/fresh-one.js")).exists();
        assertThat(refused).isEmpty();
    }

    // ---- the window ------------------------------------------------------

    /** The chooser, which needs a screen, answers with {@code file} after what happens meanwhile. */
    private void choose(Path file) {
        studio.chosenForTest = () -> {
            person.meanwhile.run();
            return file.toFile();
        };
    }

    /** A file Block Studio made, somewhere else. */
    private Path componentNamed(String tag) throws Exception {
        BlockWorkspace other = new BlockWorkspace();
        other.activeDoc().root().setParam("tag", tag);
        return Files.writeString(tmp.resolve(tag + ".js"), BlockCodegen.generate(other.activeDoc()).code());
    }

    private void editRoot() {
        try {
            Method m = BlockStudioTopComponent.class.getDeclaredMethod("editParamsDialog", Block.class);
            m.setAccessible(true);
            m.invoke(studio, studio.currentDoc().root());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** What the watch over the file does when somebody else changed it. */
    private void reload(String note) {
        try {
            Method m = BlockStudioTopComponent.class.getDeclaredMethod("loadForAim", String.class);
            m.setAccessible(true);
            m.invoke(studio, note);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private Object field(String name) {
        try {
            Field f = BlockStudioTopComponent.class.getDeclaredField(name);
            f.setAccessible(true);
            return f.get(studio);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private void call(String method) {
        try {
            Method m = BlockStudioTopComponent.class.getDeclaredMethod(method);
            m.setAccessible(true);
            m.invoke(studio);
        } catch (InvocationTargetException e) {
            throw new IllegalStateException(e.getCause());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private List<String> tags() throws Exception {
        List<String> out = new ArrayList<>();
        edt(() -> out.addAll(studio.currentWorkspace().tags()));
        return out;
    }

    private static String components(Path project) throws Exception {
        return Files.readString(project.resolve(BlockIO.WORKSPACE_FILE));
    }

    // ---- threads ---------------------------------------------------------

    private void edt(Runnable gesture) throws Exception {
        SwingUtilities.invokeAndWait(() -> Lookups.executeWith(
                new ProxyLookup(Lookups.fixed(person), Lookup.getDefault()), gesture));
    }

    /** EDT, under a question: the other events run until now. */
    private static void pump() {
        SecondaryLoop loop = Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
        EventQueue.invokeLater(loop::exit);
        loop.enter();
    }

    /** EDT, under a question: another project is opened, read and shown. */
    private static void openAndLoad(Path dir) {
        aim(dir);
        pump();
        SecondaryLoop loop = Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
        lane().post(() -> EventQueue.invokeLater(loop::exit));
        loop.enter();
    }

    private static RequestProcessor lane() {
        try {
            Field f = BlockStudioTopComponent.class.getDeclaredField("RP");
            f.setAccessible(true);
            return (RequestProcessor) f.get(null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Runnable holdLane() {
        CountDownLatch go = new CountDownLatch(1);
        lane().post(() -> await(go));
        return go::countDown;
    }

    private static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(20, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void settle() throws Exception {
        for (int i = 0; i < 4; i++) {
            BlockStudioTopComponent.drainIoLane();
            SwingUtilities.invokeAndWait(() -> { });
        }
    }

    /** A person who fills in what is asked and says yes, after {@link #meanwhile}. */
    private static final class Person extends DialogDisplayer {

        final List<String> asked = new ArrayList<>();
        Runnable meanwhile = () -> { };
        String typed = "typed";

        @Override
        public Object notify(NotifyDescriptor question) {
            asked.add(question.getTitle());
            meanwhile.run();
            if (question instanceof DialogDescriptor form) {
                fields((Component) form.getMessage()).get(0).setText(typed);
            }
            return NotifyDescriptor.OK_OPTION;
        }

        private static List<JTextComponent> fields(Component root) {
            List<JTextComponent> out = new ArrayList<>();
            if (root instanceof JTextComponent text) {
                out.add(text);
            } else if (root instanceof Container c) {
                for (Component child : c.getComponents()) {
                    out.addAll(fields(child));
                }
            }
            return out;
        }

        @Override
        public java.awt.Dialog createDialog(DialogDescriptor descriptor) {
            throw new UnsupportedOperationException();
        }
    }
}
