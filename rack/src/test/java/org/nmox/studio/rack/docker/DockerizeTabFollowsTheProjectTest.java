package org.nmox.studio.rack.docker;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.rack.service.RackService;
import org.openide.DialogDescriptor;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.util.Lookup;
import org.openide.util.lookup.Lookups;
import org.openide.util.lookup.ProxyLookup;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Write Files writes what is previewed, into the project it was previewed
 * for. The previews used to be made once, at the first show, and written
 * into whichever project was open by then.
 */
class DockerizeTabFollowsTheProjectTest {

    @TempDir Path root;
    private Path node;
    private Path go;
    private File before;
    private DockerPanelTopComponent window;
    private DockerizeTab tab;
    private final List<String> asked = new ArrayList<>();
    private final List<String> texts = new ArrayList<>();
    private int presses = 1;
    private Runnable justBefore = () -> { };

    static String text(Object m) {
        if (m instanceof javax.swing.text.JTextComponent t) { return t.getText(); }
        if (m instanceof javax.swing.JLabel l) { return l.getText(); }
        if (m instanceof java.awt.Container c) {
            StringBuilder sb = new StringBuilder();
            for (java.awt.Component k : c.getComponents()) { sb.append(text(k)); }
            return sb.toString();
        }
        return String.valueOf(m);
    }

    private void regenerate() {
        try {
            var m = DockerizeTab.class.getDeclaredMethod("regenerateDockerize");
            m.setAccessible(true);
            m.invoke(tab);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** What a stray Enter answers. */
    private Object stray;
    private Runnable whileAsked = () -> { };
    private Object answer = NotifyDescriptor.YES_OPTION;

    @BeforeEach
    void twoProjects() throws Exception {
        node = Files.createDirectories(root.resolve("shop-node"));
        Files.writeString(node.resolve("package.json"), "{\"name\":\"shop\",\"scripts\":{\"start\":\"node server.js\"}}");
        go = Files.createDirectories(root.resolve("shop-go"));
        Files.writeString(go.resolve("go.mod"), "module shop\n\ngo 1.22\n");
        before = RackService.getDefault().getRack().getProjectDir();
        open(node);
        SwingUtilities.invokeAndWait(() -> {
            window = new DockerPanelTopComponent();
            tab = window.dockerize;
            tab.showing();
        });
        await("the first preview", () -> preview().contains("shop-node"));
    }

    @AfterEach
    void asItWas() throws Exception {
        SwingUtilities.invokeAndWait(() -> tab.hidden());
        RackService.getDefault().getRack().setProjectDir(before);
    }

    private static void open(Path project) {
        RackService.getDefault().getRack().setProjectDir(project.toFile());
    }

    /** What the tab says it is showing: the project's name and the Dockerfile. */
    private String preview() {
        return tab.dockerizeInfo.getText() + "\n" + tab.dockerfilePreview.getText();
    }

    private static void await(String what, BooleanSupplier done) throws Exception {
        long limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        boolean[] is = {false};
        while (!is[0]) {
            assertThat(System.nanoTime()).as(what).isLessThan(limit);
            lane();
            SwingUtilities.invokeAndWait(() -> is[0] = done.getAsBoolean());
        }
    }

    /** Everything the tab has handed to its lane so far is done. */
    private static void lane() {
        DockerizeTab.DOCKERIZE_RP.post(() -> { }).waitFinished();
    }

    /** Presses Write Files under this test's dialogs, and waits until it has written or refused. */
    private void write() throws Exception {
        DialogDisplayer dialogs = new DialogDisplayer() {
            @Override
            public Object notify(NotifyDescriptor question) {
                asked.add(question.getTitle());
                texts.add(text(question.getMessage()));
                stray = question.getDefaultValue();
                whileAsked.run();
                return answer;
            }

            @Override
            public java.awt.Dialog createDialog(DialogDescriptor descriptor) {
                throw new UnsupportedOperationException();
            }
        };
        SwingUtilities.invokeAndWait(() -> Lookups.executeWith(
                new ProxyLookup(Lookups.fixed(dialogs), Lookup.getDefault()), () -> {
                    justBefore.run();
                    for (int i = 0; i < presses; i++) {
                        tab.writeDockerizeFiles();
                    }
                    events(8); // look, ask, write, say
                }));
    }

    /** EDT: what the lane and the event thread hand each other, {@code turns} times over, as under an open dialog. */
    private static void events(int turns) {
        for (int i = 0; i < turns; i++) {
            lane();
            var events = java.awt.Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
            SwingUtilities.invokeLater(events::exit);
            events.enter();
        }
    }

    /** A link; the build's Windows machine makes them, and a person's without the right to is told so. */
    private static void link(Path link, Path target) {
        try {
            Files.createSymbolicLink(link, target);
        } catch (UnsupportedOperationException | java.io.IOException noLinks) {
            org.junit.jupiter.api.Assumptions.abort("no symbolic links here: " + noLinks);
        }
    }

    private String said() throws Exception {
        String[] text = new String[1];
        SwingUtilities.invokeAndWait(() -> text[0] = window.statusText());
        return text[0];
    }

    private static List<String> names(Path project) throws Exception {
        try (var files = Files.list(project)) {
            return files.map(p -> p.getFileName().toString()).sorted().toList();
        }
    }

    @Test
    @DisplayName("Write Files writes the previewed files, asks before it replaces one, and No replaces none")
    void theOrdinaryWrite() throws Exception {
        write();
        assertThat(asked).isEmpty();
        assertThat(node.resolve("Dockerfile")).content().isEqualTo(tab.dockerfilePreview.getText()).contains("FROM node");
        assertThat(said()).contains("shop-node");

        Files.writeString(node.resolve("Dockerfile"), "FROM mine\n");
        answer = NotifyDescriptor.NO_OPTION;
        write();
        assertThat(asked).hasSize(1);
        assertThat(stray).isEqualTo(NotifyDescriptor.NO_OPTION);
        assertThat(node.resolve("Dockerfile")).content().isEqualTo("FROM mine\n");

        answer = NotifyDescriptor.YES_OPTION;
        write();
        assertThat(node.resolve("Dockerfile")).content().contains("FROM node");
    }

    @Test
    @DisplayName("another project opened while the window shows: the preview becomes that project's")
    void thePreviewFollows() throws Exception {
        open(go);
        await("the other project's preview", () -> preview().contains("shop-go") && preview().contains("FROM golang"));
        write();
        assertThat(go.resolve("Dockerfile")).content().contains("FROM golang").doesNotContain("FROM node");
        assertThat(names(node)).containsExactly("package.json");
    }

    @Test
    @DisplayName("another project opened while the window is hidden: the preview is made again when it shows")
    void thePreviewFollowsWhenItShows() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            open(go); // heard, but by the time it is acted on the window is hidden
            tab.hidden();
        });
        lane();
        SwingUtilities.invokeAndWait(() -> { });
        assertThat(preview()).as("a hidden window reads no project").contains("shop-node");
        SwingUtilities.invokeAndWait(() -> tab.showing());
        await("the other project's preview", () -> preview().contains("shop-go"));
    }

    @Test
    @DisplayName("Write Files pressed before the preview has followed writes nothing, and says so")
    void aPreviewOfTheProjectThatWasLeft() throws Exception {
        SwingUtilities.invokeAndWait(() -> tab.hidden()); // nothing follows: the preview stays the old one
        open(go);
        write();
        assertThat(names(go)).as("the other project's folder").containsExactly("go.mod");
        assertThat(names(node)).containsExactly("package.json");
        assertThat(said()).isEqualTo(Bundle.DockerPanelTopComponent_otherProject());
    }

    @Test
    @DisplayName("another project opened while the question is open: yes replaces nothing in either")
    void aProjectOpenedUnderTheQuestion() throws Exception {
        Files.writeString(node.resolve("Dockerfile"), "FROM mine\n");
        Files.writeString(go.resolve("Dockerfile"), "FROM theirs\n");
        whileAsked = () -> open(go);
        write();
        assertThat(asked).hasSize(1);
        assertThat(node.resolve("Dockerfile")).content().isEqualTo("FROM mine\n");
        assertThat(go.resolve("Dockerfile")).content().isEqualTo("FROM theirs\n");
        assertThat(names(go)).containsExactly("Dockerfile", "go.mod");
        assertThat(said()).isEqualTo(Bundle.DockerPanelTopComponent_otherProject());
    }

    @Test
    @DisplayName("a file that appears while the question is open was not asked about, and is not replaced")
    void aFileThatWasNotAskedAbout() throws Exception {
        Files.writeString(node.resolve("Dockerfile"), "FROM mine\n");
        whileAsked = () -> {
            try {
                Files.writeString(node.resolve(".dockerignore"), "mine\n", StandardCharsets.UTF_8);
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        };
        write();
        assertThat(node.resolve(".dockerignore")).content().isEqualTo("mine\n");
    }

    @Test
    @org.junit.jupiter.api.condition.DisabledOnOs(value = org.junit.jupiter.api.condition.OS.WINDOWS,
            disabledReason = "LAW_DOES_NOT_APPLY: no file there has POSIX permissions")
    @DisplayName("a file made for the project has the rights any new file has, for docker copies them into the image")
    void aNewFileCanBeRead() throws Exception {
        write();
        Path plain = Files.writeString(node.resolve("plain.txt"), "x");
        assertThat(Files.getPosixFilePermissions(node.resolve("Dockerfile")))
                .isEqualTo(Files.getPosixFilePermissions(plain));
    }

    @Test
    @DisplayName("a double click on Write Files writes the files and reports no failure")
    void doubleClick() throws Exception {
        presses = 2;
        write();
        assertThat(node.resolve("Dockerfile")).exists();
        assertThat(texts).noneMatch(t -> t.contains("Could not write"));
    }

    @Test
    @DisplayName("Write Files before the first preview is there does not say another project was opened")
    void beforeTheFirstPreview() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            tab.hidden();
            window = new DockerPanelTopComponent();
            tab = window.dockerize;
        });
        justBefore = () -> tab.showing();
        write();
        assertThat(said()).isNotEqualTo(Bundle.DockerPanelTopComponent_otherProject());
        assertThat(node.resolve("Dockerfile")).content().contains("FROM node");
    }

    @Test
    @DisplayName("what is written after a yes is what the tab shows while it asks")
    void theShownPreviewIsWritten() throws Exception {
        Files.writeString(node.resolve("Dockerfile"), "FROM mine\n");
        // the project changes from Node to Go; Regenerate, then Write Files at once
        Files.delete(node.resolve("package.json"));
        Files.writeString(node.resolve("go.mod"), "module shop\n\ngo 1.22\n");
        String[] shown = new String[1];
        whileAsked = () -> shown[0] = tab.dockerfilePreview.getText();
        justBefore = this::regenerate;
        write();
        assertThat(node.resolve("Dockerfile")).content().isEqualTo(shown[0]);
    }

    @Test
    @DisplayName("a write that stops half-way says which file was already replaced")
    void halfWritten() throws Exception {
        Files.writeString(node.resolve("Dockerfile"), "FROM mine\n");
        whileAsked = () -> {
            try {
                Files.writeString(node.resolve(".dockerignore"), "mine\n");
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            whileAsked = () -> { };
        };
        write();
        String last = texts.get(texts.size() - 1);
        assertThat(node.resolve("Dockerfile")).content().contains("FROM node");
        assertThat(last.replace(node.toString(), "").replace(".dockerignore", "")).contains("Dockerfile");
    }

    @Test
    @org.junit.jupiter.api.condition.DisabledOnOs(value = org.junit.jupiter.api.condition.OS.WINDOWS,
            disabledReason = "COVERED_BY(DockerizeTabFollowsTheProjectTest#theReason): the folder is closed with a permission of macOS and Linux")
    @DisplayName("a folder that cannot be written: nothing changes, and the message says why, not the name of a temp file")
    void readOnlyFolder() throws Exception {
        Files.writeString(node.resolve("Dockerfile"), "FROM mine\n");
        var rights = Files.getPosixFilePermissions(node);
        Files.setPosixFilePermissions(node, java.nio.file.attribute.PosixFilePermissions.fromString("r-xr-xr-x"));
        try {
            write();
        } finally {
            Files.setPosixFilePermissions(node, rights);
        }
        assertThat(node.resolve("Dockerfile")).content().isEqualTo("FROM mine\n");
        assertThat(texts.get(texts.size() - 1)).doesNotContain(".nmox-save-");
    }

    @Test
    @DisplayName("links: one that leads out is refused, one that leads nowhere outside makes nothing there")
    void links() throws Exception {
        Path outside = Files.createDirectories(root.resolve("outside"));
        Path theirs = Files.writeString(outside.resolve("Dockerfile"), "FROM outside\n");
        link(node.resolve("Dockerfile"), theirs);
        write();
        assertThat(theirs).content().isEqualTo("FROM outside\n");
        Files.delete(node.resolve("Dockerfile"));
        link(node.resolve("Dockerfile"), outside.resolve("absent"));
        write();
        assertThat(outside.resolve("absent")).doesNotExist();
    }

    @Test
    @DisplayName(".dockerignore is a link to .gitignore: the question names .gitignore")
    void aLinkInside() throws Exception {
        Files.writeString(node.resolve(".gitignore"), "mine\n");
        link(node.resolve(".dockerignore"), Path.of(".gitignore"));
        write();
        assertThat(texts.get(0).contains(".gitignore") || Files.readString(node.resolve(".gitignore")).equals("mine\n"))
                .as(".gitignore was named in the question, or was left alone").isTrue();
    }

    @Test
    @DisplayName("nobody is asked about the files of a project that was left before the press")
    void noQuestionForTheProjectThatWasLeft() throws Exception {
        Files.writeString(node.resolve("Dockerfile"), "FROM mine\n");
        SwingUtilities.invokeAndWait(() -> tab.hidden()); // nothing follows: the preview stays the old one
        open(go);
        write();
        assertThat(asked).isEmpty();
    }

    @Test
    @DisplayName("a press while the question is open asks no second one")
    void aPressUnderTheQuestion() throws Exception {
        Files.writeString(node.resolve("Dockerfile"), "FROM mine\n");
        whileAsked = () -> {
            whileAsked = () -> { };
            tab.writeDockerizeFiles();
            events(4);
        };
        write();
        assertThat(asked).hasSize(1);
        assertThat(node.resolve("Dockerfile")).content().contains("FROM node");
    }

    @Test
    @DisplayName("a preview that changes under the question is asked about again, and the one on show is written")
    void anotherPreviewUnderTheQuestion() throws Exception {
        Files.writeString(node.resolve("Dockerfile"), "FROM mine\n");
        whileAsked = () -> {
            whileAsked = () -> { };
            try {
                Files.delete(node.resolve("package.json"));
                Files.writeString(node.resolve("go.mod"), "module shop\n\ngo 1.22\n");
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            regenerate();
            events(4);
        };
        write();
        assertThat(asked).hasSize(2);
        assertThat(node.resolve("Dockerfile")).content().isEqualTo(tab.dockerfilePreview.getText()).contains("FROM golang");
    }

    @Test
    @DisplayName("the reason names the file of the project, and never the temporary one a system's message is about")
    void theReason() {
        String temporary = "/shop/.nmox-save-Dockerfile.7.tmp";
        assertThat(DockerizeTab.reason("Dockerfile", new java.nio.file.AccessDeniedException(temporary)))
                .isEqualTo(Bundle.DockerPanelTopComponent_noRights("Dockerfile"));
        assertThat(DockerizeTab.reason("Dockerfile", new java.nio.file.FileAlreadyExistsException("/shop/Dockerfile")))
                .isEqualTo(Bundle.DockerPanelTopComponent_madeMeanwhile("Dockerfile"));
        assertThat(DockerizeTab.reason("Dockerfile", new java.nio.file.FileSystemException(temporary, null, "No space left on device")))
                .isEqualTo("Dockerfile: No space left on device");
        assertThat(DockerizeTab.reason("Dockerfile", new java.io.IOException("Refusing")))
                .isEqualTo("Dockerfile: Refusing");
    }

    @Test
    @DisplayName("Run Container reads the project on the lane, and runs nothing when another project is open by then")
    void runContainer() throws Exception {
        List<String> ran = new java.util.concurrent.CopyOnWriteArrayList<>();
        tab.container = words -> ran.add(String.join(" ", words));
        java.util.concurrent.CountDownLatch disk = new java.util.concurrent.CountDownLatch(1);
        DockerizeTab.DOCKERIZE_RP.post(() -> await(disk));
        SwingUtilities.invokeAndWait(() -> pressRun(window));
        assertThat(ran).as("the press came back before the disk answered").isEmpty();
        disk.countDown();
        await("the container", () -> !ran.isEmpty());
        assertThat(ran).singleElement().asString().startsWith("run -d --name shop-node-dev -p ").endsWith(" shop-node");

        java.util.concurrent.CountDownLatch again = new java.util.concurrent.CountDownLatch(1);
        DockerizeTab.DOCKERIZE_RP.post(() -> await(again));
        SwingUtilities.invokeAndWait(() -> pressRun(window));
        open(go);
        again.countDown();
        lane();
        SwingUtilities.invokeAndWait(() -> { }); // the verdict,
        SwingUtilities.invokeAndWait(() -> { }); // and the window's line, which is written one event later
        assertThat(ran).hasSize(1);
        assertThat(text(window)).contains(Bundle.DockerPanelTopComponent_noContainer());
    }

    private static void await(java.util.concurrent.CountDownLatch latch) {
        try {
            assertThat(latch.await(20, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException ex) {
            throw new AssertionError(ex);
        }
    }

    private static void pressRun(java.awt.Container in) {
        for (java.awt.Component c : in.getComponents()) {
            if (c instanceof javax.swing.JButton b && Bundle.DockerPanelTopComponent_runContainer().equals(b.getText())) {
                b.doClick(0);
            } else if (c instanceof java.awt.Container inner) {
                pressRun(inner);
            }
        }
    }
}
