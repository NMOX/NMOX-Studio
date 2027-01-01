package org.nmox.studio.rack;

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
import java.util.function.Function;
import javax.swing.JButton;
import javax.swing.JList;
import javax.swing.SwingUtilities;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.rack.devices.DeviceCatalog;
import org.nmox.studio.rack.gallery.RackGallery;
import org.nmox.studio.rack.model.Rack;
import org.nmox.studio.rack.model.RackDevice;
import org.nmox.studio.rack.model.RackIO;
import org.nmox.studio.rack.projectstudio.RackPresets;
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
 * The rack window replaces the rack it was asked about (3.24.13). Every
 * question runs the event thread, and another project opened under one brings
 * its own devices into the same rack: the yes was given for the devices that
 * were there. Over the product's rack, which reads each project's own patch.
 */
class RackAnswersTest {

    @TempDir Path tmp;
    private final Rack rack = RackService.getDefault().getRack();
    private File before;
    private Path shop;
    private Path blog;
    private RackTopComponent window;
    private final Person person = new Person();
    private final AskedOfThePerson events = new AskedOfThePerson(person);

    @BeforeEach
    void twoProjects() throws Exception {
        Toolkit.getDefaultToolkit().getSystemEventQueue().push(events);
        before = rack.getProjectDir();
        shop = project("shop", "console");
        blog = project("blog", "http");
        rack.setProjectDir(shop.toFile());
        settle();
        SwingUtilities.invokeAndWait(() -> {
            window = new RackTopComponent();
            window.componentOpened();
        });
        assertThat(types()).as("the fixture: the shop's own rack").containsExactly("console");
    }

    @AfterEach
    void close() throws Exception {
        SwingUtilities.invokeAndWait(window::componentClosed);
        settle();
        // an export opens what it wrote; an editor left open is another class's "current file"
        // (the window system of a test keeps a closed window as the active one, so another becomes that first)
        SwingUtilities.invokeAndWait(() -> {
            org.openide.windows.TopComponent plain = new org.openide.windows.TopComponent();
            plain.open();
            plain.requestActive();
            List.copyOf(org.openide.windows.TopComponent.getRegistry().getOpened())
                    .forEach(org.openide.windows.TopComponent::close);
        });
        rack.setProjectDir(before);
        settle();
        SwingUtilities.invokeAndWait(events::leave);
    }

    private Path project(String name, String type) throws Exception {
        Path dir = Files.createDirectory(tmp.resolve(name));
        Files.writeString(dir.resolve(RackIO.DEFAULT_FILENAME), patch(type));
        return dir;
    }

    private static String patch(String type) {
        return "{\"version\":1,\"devices\":[{\"type\":\"" + type + "\",\"state\":{}}],\"cables\":[]}";
    }

    /** Something a yes would throw away, so that the question is asked. */
    private void unsavedDevice() throws Exception {
        edt(() -> rack.addDevice(DeviceCatalog.byId("sonar").orElseThrow().create()));
    }

    private void toTheBlog() {
        rack.setProjectDir(blog.toFile());
        pump();
    }

    private void theBlogsRackStands() throws Exception {
        settle();
        assertThat(types()).as("the blog's own rack").containsExactly("http");
        assertThat(person.told).containsExactly(Bundle.RackTopComponent_notReplaced());
    }

    // ---- "replace the rack?" ----------------------------------------------

    @Test
    @DisplayName("Load Patch: a yes for the shop's rack leaves the blog's alone, and that is said")
    void loadPatch() throws Exception {
        unsavedDevice();
        person.under(1, this::toTheBlog);

        edt(() -> button(Bundle.RackTopComponent_loadPatch()).doClick());

        theBlogsRackStands();
    }

    @Test
    @DisplayName("Load Patch: the project changes while the file is being read")
    void loadPatchDuringTheRead() throws Exception {
        CountDownLatch go = holdLane();
        edt(() -> button(Bundle.RackTopComponent_loadPatch()).doClick());
        rack.setProjectDir(blog.toFile());
        go.countDown();

        theBlogsRackStands();
        assertThat(person.asked).as("nothing was unsaved, so nothing was asked").isEmpty();
    }

    @Test
    @DisplayName("a preset: a yes for the shop's rack leaves the blog's alone")
    void preset() throws Exception {
        unsavedDevice();
        person.under(1, this::toTheBlog);

        edt(() -> call("mountPreset", new Class<?>[]{RackPresets.class}, RackPresets.values()[0]));

        theBlogsRackStands();
    }

    @Test
    @DisplayName("a shared rack: the project changes under the second question, the one about replacing")
    void sharedRack() throws Exception {
        unsavedDevice();
        person.under(2, this::toTheBlog);

        edt(() -> call("mountShared", new Class<?>[]{JSONObject.class, File.class},
                new JSONObject(patch("tempo")), shop.toFile()));

        theBlogsRackStands();
        assertThat(person.asked).hasSize(2);
    }

    @Test
    @DisplayName("the gallery: the project changes under \u201creplace the rack?\u201d for one of the product's own racks")
    void gallery() throws Exception {
        unsavedDevice();
        person.under(2, this::toTheBlog);

        edt(window::showGallery);

        theBlogsRackStands();
        assertThat(person.asked).hasSize(2);
    }

    // ---- an import --------------------------------------------------------

    @Test
    @DisplayName("Import: the project changes under the chooser: the file is not offered to the blog")
    void importUnderTheChooser() throws Exception {
        File shared = Files.writeString(tmp.resolve("shared.json"), patch("tempo")).toFile();
        window.chosenForTest = () -> {
            toTheBlog();
            return shared;
        };

        edt(() -> call("importRack", new Class<?>[0]));
        settle();

        assertThat(types()).containsExactly("http");
        assertThat(person.asked).as("no list of what comes with it").isEmpty();
        assertThat(person.told).containsExactly(Bundle.RackTopComponent_importAimMoved());
    }

    @Test
    @DisplayName("the gallery's Import: the project changes under the gallery: no chooser for a project nobody chose it in")
    void importFromTheGallery() throws Exception {
        List<String> chooser = new ArrayList<>();
        window.chosenForTest = () -> {
            chooser.add("opened");
            return null;
        };
        person.galleryOption = 2;
        person.under(1, this::toTheBlog);

        edt(window::showGallery);
        settle();

        assertThat(chooser).isEmpty();
        assertThat(person.told).containsExactly(Bundle.RackTopComponent_galleryAimMoved());
    }

    // ---- what was saved ---------------------------------------------------

    @Test
    @DisplayName("a device added while Save Patch is writing is unsaved work, and is asked about")
    void addedDuringTheSave() throws Exception {
        CountDownLatch go = holdLane();
        edt(() -> button(Bundle.RackTopComponent_savePatch()).doClick());
        unsavedDevice();
        go.countDown();
        settle();
        person.answers = false;

        edt(() -> button(Bundle.RackTopComponent_loadPatch()).doClick());
        settle();

        assertThat(person.asked).hasSize(1);
        assertThat(types()).containsExactly("console", "sonar");
    }

    @Test
    @DisplayName("the shop's save lands after the blog was opened: the blog's unsaved work is still asked about")
    void savedInAnotherProject() throws Exception {
        edt(() -> {
            button(Bundle.RackTopComponent_savePatch()).doClick();
            lane().post(() -> { }).waitFinished(); // written, and what follows from it waits for this event
            rack.setProjectDir(blog.toFile());
            rack.addDevice(DeviceCatalog.byId("sonar").orElseThrow().create());
        });
        settle();
        person.answers = false;

        edt(() -> button(Bundle.RackTopComponent_loadPatch()).doClick());
        settle();

        assertThat(person.asked).hasSize(1);
        assertThat(types()).containsExactly("http", "sonar");
    }

    private static List<String> typesIn(Path project) throws Exception {
        List<String> types = new ArrayList<>();
        new JSONObject(Files.readString(project.resolve(RackIO.DEFAULT_FILENAME))).getJSONArray("devices")
                .forEach(d -> types.add(((JSONObject) d).getString("type")));
        return types;
    }

    @Test
    @DisplayName("Save Patch pressed just before another project is opened saves the rack in the project it is of")
    void savedAndLeft() throws Exception {
        String blogBefore = Files.readString(blog.resolve(RackIO.DEFAULT_FILENAME));
        unsavedDevice();
        CountDownLatch go = holdLane();
        edt(() -> button(Bundle.RackTopComponent_savePatch()).doClick());
        rack.setProjectDir(blog.toFile());
        go.countDown();
        settle();

        assertThat(person.told).isEmpty();
        assertThat(typesIn(shop)).containsExactly("console", "sonar");
        assertThat(Files.readString(blog.resolve(RackIO.DEFAULT_FILENAME))).isEqualTo(blogBefore);
        assertThat(types()).containsExactly("http");

        // and the blog is saved as ever
        unsavedDevice();
        edt(() -> button(Bundle.RackTopComponent_savePatch()).doClick());
        settle();
        assertThat(person.told).isEmpty();
        assertThat(typesIn(blog)).containsExactly("http", "sonar");
    }

    @Test
    @DisplayName("the file of the project just left was changed by a pull: it is not written over, and the next project is not locked for it")
    void savedAndLeftAndPulled() throws Exception {
        unsavedDevice();
        CountDownLatch go = holdLane();
        edt(() -> button(Bundle.RackTopComponent_savePatch()).doClick());
        rack.setProjectDir(blog.toFile());
        String pulled = patch("tempo") + "\n\n";
        Files.writeString(shop.resolve(RackIO.DEFAULT_FILENAME), pulled);
        go.countDown();
        settle();

        assertThat(person.told).hasSize(1);
        assertThat(Files.readString(shop.resolve(RackIO.DEFAULT_FILENAME))).isEqualTo(pulled);

        unsavedDevice();
        edt(() -> button(Bundle.RackTopComponent_savePatch()).doClick());
        settle();
        assertThat(person.told).as("the blog has no part in it").hasSize(1);
        assertThat(typesIn(blog)).containsExactly("http", "sonar");
    }

    @Test
    @DisplayName("a late save that is refused in the project just left does not take away why the next one's file is not written over")
    void refusedBehindALock() throws Exception {
        String newer = patch("http").replace("\"version\":1", "\"version\":" + (RackIO.FORMAT + 1));
        Files.writeString(blog.resolve(RackIO.DEFAULT_FILENAME), newer);
        unsavedDevice();
        CountDownLatch go = holdLane();
        edt(() -> button(Bundle.RackTopComponent_savePatch()).doClick());
        rack.setProjectDir(blog.toFile());
        Files.writeString(shop.resolve(RackIO.DEFAULT_FILENAME), patch("tempo") + "\n\n");
        go.countDown();
        settle();

        edt(() -> button(Bundle.RackTopComponent_savePatch()).doClick());
        settle();
        assertThat(person.told).hasSize(2);
        assertThat(Files.readString(blog.resolve(RackIO.DEFAULT_FILENAME))).as("written by a newer NMOX Studio").isEqualTo(newer);
    }

    private void save() throws Exception {
        edt(() -> button(Bundle.RackTopComponent_savePatch()).doClick());
    }

    @Test
    @DisplayName("two saves on their way when the project changes, and a third project after it: the last word of the first is in its file")
    void savedTwiceAndLeft() throws Exception {
        Path docs = project("docs", "tempo");
        unsavedDevice();
        CountDownLatch go = holdLane();
        save();
        edt(() -> rack.addDevice(DeviceCatalog.byId("tempo").orElseThrow().create()));
        save();
        rack.setProjectDir(blog.toFile());
        rack.setProjectDir(docs.toFile());
        go.countDown();
        settle();
        assertThat(person.told).as("nobody else changed the file").isEmpty();
        assertThat(typesIn(shop)).containsExactly("console", "sonar", "tempo");
        assertThat(typesIn(blog)).containsExactly("http");
        assertThat(typesIn(docs)).containsExactly("tempo");
    }

    @Test
    @DisplayName("the rack's file was deleted by a checkout: the rack on screen is the only copy, and a preset asks before it goes")
    void theFileIsGone() throws Exception {
        Files.delete(shop.resolve(RackIO.DEFAULT_FILENAME));
        Method tick = RackService.class.getDeclaredMethod("tickPatchLock");
        tick.setAccessible(true);
        tick.invoke(RackService.getDefault());
        settle();
        assertThat(types()).containsExactly("console");
        person.answers = false;
        edt(() -> call("mountPreset", new Class<?>[]{RackPresets.class}, RackPresets.values()[0]));
        assertThat(person.asked).hasSize(1);
        assertThat(types()).containsExactly("console");

        save(); // and then it is in a file again
        settle();
        edt(() -> call("mountPreset", new Class<?>[]{RackPresets.class}, RackPresets.values()[0]));
        assertThat(person.asked).hasSize(1);
    }

    @Test
    @DisplayName("two projects opened at once, by the platform and by a person: the rack is the one of the project that is open, and can be saved")
    void openedTogether() throws Exception {
        Path docs = project("docs", "tempo");
        Field trusted = RackService.class.getDeclaredField("trusted");
        trusted.setAccessible(true);
        Object was = trusted.get(null);
        java.util.concurrent.atomic.AtomicBoolean once = new java.util.concurrent.atomic.AtomicBoolean();
        java.util.function.Predicate<File> meanwhile = folder -> {
            if (!SwingUtilities.isEventDispatchThread() && once.compareAndSet(false, true)) {
                try {
                    edt(() -> rack.setProjectDir(docs.toFile()));
                } catch (Exception ex) {
                    throw new IllegalStateException(ex);
                }
            }
            return false;
        };
        trusted.set(null, meanwhile);
        try {
            rack.setProjectDir(blog.toFile());
        } finally {
            trusted.set(null, was);
        }
        settle();
        assertThat(once).isTrue();
        assertThat(rack.getProjectDir()).isEqualTo(docs.toFile());
        assertThat(types()).containsExactly("tempo");
        unsavedDevice();
        save();
        settle();
        assertThat(person.told).isEmpty();
        assertThat(typesIn(docs)).containsExactly("tempo", "sonar");
        assertThat(typesIn(blog)).containsExactly("http");
    }

    /** The shop's file on a disk that takes its time: the blog is opened while it is asked. */
    private final class SlowDisk extends File {
        private static final long serialVersionUID = 1L;
        private boolean asked;

        SlowDisk(File f) {
            super(f.getPath());
        }

        @Override
        public long lastModified() {
            if (!asked) {
                asked = true;
                rack.setProjectDir(blog.toFile());
            }
            return super.lastModified();
        }
    }

    @Test
    @DisplayName("the project changes while the disk is asked about the old one's file: the refusal does not take the place of the new one's lock")
    void refusedOverASlowDisk() throws Exception {
        String newer = patch("http").replace("\"version\":1", "\"version\":" + (RackIO.FORMAT + 1));
        Files.writeString(blog.resolve(RackIO.DEFAULT_FILENAME), newer);
        unsavedDevice();
        RackService.ToSave[] now = new RackService.ToSave[1];
        edt(() -> now[0] = RackService.getDefault().toSave());
        Files.writeString(shop.resolve(RackIO.DEFAULT_FILENAME), patch("tempo") + "\n\n"); // a pull
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> RackService.getDefault()
                        .writePatch(new SlowDisk(now[0].target()), now[0].rack(), now[0].read()))
                .isInstanceOf(RackService.PatchWriteRefusedException.class);
        settle();
        unsavedDevice();
        save();
        settle();
        assertThat(person.told).hasSize(1);
        assertThat(Files.readString(blog.resolve(RackIO.DEFAULT_FILENAME))).as("written by a newer NMOX Studio").isEqualTo(newer);
    }

    @Test
    @DisplayName("the rack of the default workspace, saved just before another project is opened, is the person's own when it is opened again")
    void savedInTheDefaultWorkspaceAndLeft() throws Exception {
        String home = System.getProperty("user.home");
        Path own = project("NMOX", "console");
        System.setProperty("user.home", tmp.toString());
        try {
            rack.setProjectDir(own.toFile());
            settle();
            assertThat(rack.isPatchVouched()).as("the control: nobody saved it here").isFalse();
            unsavedDevice();
            CountDownLatch go = holdLane();
            save();
            rack.setProjectDir(blog.toFile());
            go.countDown();
            settle();
            rack.setProjectDir(own.toFile());
            settle();
            assertThat(rack.isPatchVouched()).isTrue();
        } finally {
            System.setProperty("user.home", home);
        }
    }

    @Test
    @DisplayName("Save Patch while another project is being opened on a thread of its own does not give it the rack of the one before")
    void savedWhileOpening() throws Exception {
        String shopBefore = Files.readString(shop.resolve(RackIO.DEFAULT_FILENAME));
        String blogBefore = Files.readString(blog.resolve(RackIO.DEFAULT_FILENAME));
        java.lang.reflect.Field trusted = RackService.class.getDeclaredField("trusted");
        trusted.setAccessible(true);
        Object was = trusted.get(null);
        List<String> pressed = new ArrayList<>();
        java.util.function.Predicate<File> meanwhile = folder -> {
            if (pressed.isEmpty() && !SwingUtilities.isEventDispatchThread()) {
                pressed.add(folder.getName());
                try {
                    edt(() -> button(Bundle.RackTopComponent_savePatch()).doClick());
                } catch (Exception ex) {
                    throw new IllegalStateException(ex);
                }
            }
            return false;
        };
        trusted.set(null, meanwhile);
        CountDownLatch go = holdLane();
        try {
            rack.setProjectDir(blog.toFile()); // as the platform does it: not on the event thread
        } finally {
            go.countDown();
            trusted.set(null, was);
        }
        settle();

        assertThat(pressed).as("the blog was named, and the shop's rack still stood").containsExactly("blog");
        assertThat(Files.readString(blog.resolve(RackIO.DEFAULT_FILENAME))).isEqualTo(blogBefore);
        assertThat(Files.readString(shop.resolve(RackIO.DEFAULT_FILENAME))).isEqualTo(shopBefore);
        assertThat(types()).containsExactly("http");
        assertThat(person.told).containsExactly(Bundle.RackTopComponent_saveWhileOpening());
    }

    @Test
    @DisplayName("another project was opened and nothing in it was changed: nothing is unsaved, so nothing is asked")
    void nothingUnsavedInTheNextProject() throws Exception {
        unsavedDevice(); // the shop's, and gone with it
        rack.setProjectDir(blog.toFile());
        settle();
        person.answers = false;

        edt(() -> call("mountPreset", new Class<?>[]{RackPresets.class}, RackPresets.values()[0]));
        assertThat(person.asked).isEmpty();
        assertThat(types()).as("mounted").isNotEqualTo(List.of("http"));

        unsavedDevice();
        edt(() -> call("mountPreset", new Class<?>[]{RackPresets.class}, RackPresets.values()[0]));
        assertThat(person.asked).as("the control: a change is asked about").hasSize(1);
    }

    @Test
    @DisplayName("where no rack file was ever read, as at a first launch, a device that was added is asked about")
    void unsavedWhereNothingWasRead() throws Exception {
        java.lang.reflect.Field read = RackService.class.getDeclaredField("syncedJson");
        read.setAccessible(true);
        Object was = read.get(RackService.getDefault());
        read.set(RackService.getDefault(), null);
        try {
            unsavedDevice();
            person.answers = false;
            edt(() -> call("mountPreset", new Class<?>[]{RackPresets.class}, RackPresets.values()[0]));
            assertThat(person.asked).hasSize(1);
            assertThat(types()).containsExactly("console", "sonar");
        } finally {
            read.set(RackService.getDefault(), was);
        }
    }

    // ---- the CI pipeline ----------------------------------------------------

    private void export() throws Exception {
        edt(() -> button(Bundle.RackTopComponent_exportCi()).doClick());
        settle();
    }

    @Test
    @DisplayName("Export CI: a pipeline the person has worked on is not written over without a yes")
    void exportOverSomebodysWork() throws Exception {
        Path pipeline = shop.resolve(".github/workflows/nmox-rack.yml");
        export();
        String ours = Files.readString(pipeline);
        export();
        assertThat(person.asked).as("the same text again is nothing to ask about").isEmpty();

        Files.writeString(pipeline, "mine\n");
        person.answers = false;
        export();
        assertThat(person.asked).hasSize(1);
        assertThat(pipeline).hasContent("mine\n");

        person.answers = true;
        export();
        assertThat(Files.readString(pipeline)).isEqualTo(ours);
    }

    @Test
    @DisplayName("Export CI: the yes is for the shop's file, and for what stood in it")
    void exportUnderAChange() throws Exception {
        Path pipeline = shop.resolve(".github/workflows/nmox-rack.yml");
        Files.createDirectories(pipeline.getParent());
        Files.writeString(pipeline, "mine\n");
        person.under(1, () -> {
            toTheBlog();
            try {
                Files.writeString(pipeline, "mine, and more\n");
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            person.answers = false; // to the next one
        });

        export();

        assertThat(person.asked).as("asked again: another text stands there").hasSize(2);
        assertThat(pipeline).hasContent("mine, and more\n");
        assertThat(blog.resolve(".github")).doesNotExist();
    }

    @Test
    @DisplayName("the control: with no change under the question, each does what was asked")
    void nothingUnderTheQuestion() throws Exception {
        unsavedDevice();
        edt(() -> button(Bundle.RackTopComponent_loadPatch()).doClick());
        settle();
        assertThat(types()).containsExactly("console");

        window.chosenForTest = () -> tmp.resolve("shared.json").toFile();
        Files.writeString(tmp.resolve("shared.json"), patch("tempo"));
        edt(() -> call("importRack", new Class<?>[0]));
        settle();
        assertThat(types()).containsExactly("tempo");

        edt(window::showGallery);
        settle();
        assertThat(types()).isNotEmpty().isNotEqualTo(List.of("tempo"));
        assertThat(person.told).isEmpty();
    }

    // ---- the window -------------------------------------------------------

    private List<String> types() throws Exception {
        List<String> out = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> rack.getDevices().stream().map(RackDevice::getTypeId).forEach(out::add));
        return out;
    }

    private JButton button(String text) {
        return all(window, JButton.class).stream().filter(b -> text.equals(b.getText())).findFirst().orElseThrow();
    }

    private static <T> List<T> all(Component root, Class<T> type) {
        List<T> out = new ArrayList<>();
        if (type.isInstance(root)) {
            out.add(type.cast(root));
        }
        if (root instanceof Container c) {
            for (Component child : c.getComponents()) {
                out.addAll(all(child, type));
            }
        }
        return out;
    }

    private void call(String method, Class<?>[] types, Object... args) {
        try {
            Method m = RackTopComponent.class.getDeclaredMethod(method, types);
            m.setAccessible(true);
            m.invoke(window, args);
        } catch (InvocationTargetException e) {
            throw new IllegalStateException(e.getCause());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---- threads ----------------------------------------------------------

    /** What any event asks is asked of the person: a gesture's, and what a worker posts after it. */
    private static final class AskedOfThePerson extends EventQueue {

        private final Person person;

        AskedOfThePerson(Person person) {
            this.person = person;
        }

        @Override
        protected void dispatchEvent(java.awt.AWTEvent event) {
            Lookups.executeWith(new ProxyLookup(Lookups.fixed(person), Lookup.getDefault()),
                    () -> super.dispatchEvent(event));
        }

        void leave() {
            pop();
        }
    }

    private static void edt(Runnable gesture) throws Exception {
        SwingUtilities.invokeAndWait(gesture);
    }

    private static void pump() {
        SecondaryLoop loop = Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
        EventQueue.invokeLater(loop::exit);
        loop.enter();
    }

    private static RequestProcessor lane() {
        try {
            Field f = RackTopComponent.class.getDeclaredField("SAVE_RP");
            f.setAccessible(true);
            return (RequestProcessor) f.get(null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static CountDownLatch holdLane() {
        CountDownLatch go = new CountDownLatch(1);
        lane().post(() -> {
            try {
                assertThat(go.await(20, TimeUnit.SECONDS)).isTrue();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        return go;
    }

    private static void settle() throws Exception {
        for (int i = 0; i < 3; i++) {
            lane().post(() -> { }).waitFinished();
            org.nmox.studio.rack.service.Heard.patchesAreRead();
            SwingUtilities.invokeAndWait(() -> { });
        }
    }

    /** Says yes to every question, after what happens under it; keeps what it was only told. */
    private static final class Person extends DialogDisplayer {

        final List<String> asked = new ArrayList<>();
        final List<String> told = new ArrayList<>();
        boolean answers = true;
        /** The gallery's buttons: 0 mounts, 2 imports a file. */
        int galleryOption;
        private int at;
        private Runnable meanwhile = () -> { };

        void under(int question, Runnable happens) {
            at = question;
            meanwhile = happens;
        }

        @Override
        public Object notify(NotifyDescriptor question) {
            if (question instanceof NotifyDescriptor.Message) {
                told.add(text(question.getMessage()));
                return NotifyDescriptor.OK_OPTION;
            }
            asked.add(question.getTitle());
            boolean yes = answers;
            Function<NotifyDescriptor, Object> answer = q -> yes ? NotifyDescriptor.YES_OPTION : NotifyDescriptor.NO_OPTION;
            if (question instanceof DialogDescriptor gallery) {
                chooseOneOfOurs((Component) gallery.getMessage());
                answer = q -> q.getOptions()[galleryOption];
            } else if (question.getOptions() != null && question.getOptions().length == 2
                    && question.getOptions()[0] instanceof String) {
                answer = q -> q.getOptions()[0]; // Mount
            }
            if (asked.size() == at) {
                meanwhile.run();
            }
            return answer.apply(question);
        }

        private static String text(Object message) {
            return message instanceof Component c ? String.join("", all(c, javax.swing.text.JTextComponent.class).stream()
                    .map(javax.swing.text.JTextComponent::getText).toList()) : String.valueOf(message);
        }

        /** The shelf is listed off the event thread: it is waited for, and a preset is selected. */
        private static void chooseOneOfOurs(Component gallery) {
            JList<?> shelf = all(gallery, JList.class).get(0);
            long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
            while (shelf.getModel().getSize() == 0 && System.nanoTime() < until) {
                pump();
                Thread.onSpinWait();
            }
            for (int i = 0; i < shelf.getModel().getSize(); i++) {
                if (((RackGallery.Entry) shelf.getModel().getElementAt(i)).source() == RackGallery.Source.PRESET) {
                    shelf.setSelectedIndex(i);
                    return;
                }
            }
            throw new IllegalStateException("the gallery lists no preset");
        }

        @Override
        public java.awt.Dialog createDialog(DialogDescriptor descriptor) {
            throw new UnsupportedOperationException();
        }
    }
}
