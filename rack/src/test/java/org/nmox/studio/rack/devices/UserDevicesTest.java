package org.nmox.studio.rack.devices;

import java.io.File;
import java.nio.file.Files;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.core.spi.device.DeviceExtension;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The drop-in half: what the shelf gets from {@code ~/.nmox/devices.d}.
 * The family law under test is skip-with-note — one bad file must never
 * cost the user their other devices, or the built-in fleet.
 */
class UserDevicesTest {

    private static final String USAGE =
            "GO runs the command and lights FAIL when the exit code is not zero.\\n"
            + "Patch DONE onward to chain another device after this one.";

    @AfterEach
    void reset() {
        UserDevices.dirOverride = null;
        UserDevices.invalidate();
    }

    private static String device(String id, String title) {
        return "{\"id\":\"" + id + "\",\"title\":\"" + title + "\",\"tagline\":\"t\","
                + "\"category\":\"AUTOMATE\",\"usage\":\"" + USAGE + "\","
                + "\"buttons\":[{\"label\":\"GO\",\"role\":\"GO\",\"command\":[\"npm\"]}]}";
    }

    private void aim(File dir) {
        UserDevices.dirOverride = dir;
        UserDevices.invalidate();
    }

    @Test
    @DisplayName("a well-formed file becomes a device on the shelf")
    void loadsDevice(@TempDir File dir) throws Exception {
        Files.writeString(new File(dir, "hello.json").toPath(),
                device("com.example.hello", "HELLO"));
        aim(dir);

        List<DeviceExtension> all = UserDevices.all();
        assertThat(all).hasSize(1);
        assertThat(all.get(0).descriptor().title()).isEqualTo("HELLO");
    }

    @Test
    @DisplayName("a file of another name that has the starter's id keeps it: the next starter takes a number that is free")
    void starterTakesAFreeId(@TempDir File dir) throws Exception {
        aim(dir);
        File first = StarterDevice.write();
        Files.move(first.toPath(), new File(dir, "release-notes.JSON").toPath());
        assertThat(StarterDevice.write()).hasName("my-device-2.json");
        UserDevices.invalidate();
        assertThat(UserDevices.all()).extracting(d -> d.descriptor().id())
                .containsExactlyInAnyOrder("com.example.my-device", "com.example.my-device-2");
        assertThat(DeviceCatalog.fileOf("com.example.my-device")).contains("release-notes.JSON");
    }

    @Test
    @DisplayName("a file that could not be read is tried again, though neither its time nor its size changed")
    void readableAgain(@TempDir File dir) throws Exception {
        File file = new File(dir, "a.json");
        Files.writeString(file.toPath(), device("com.example.a", "A"));
        aim(dir);
        UserDevices.reader = path -> {
            throw new java.nio.file.AccessDeniedException(path.toString());
        };
        try {
            assertThat(UserDevices.remarks()).singleElement().satisfies(r -> assertThat(r.reason()).contains("unreadable"));
        } finally {
            UserDevices.reader = org.nmox.studio.core.util.BoundedReads::readOwn;
        }
        UserDevices.lookAgain();
        assertThat(UserDevices.all()).hasSize(1);
        assertThat(UserDevices.remarks()).isEmpty();
    }

    @Test
    @DisplayName("what is wrong with a file is in the log once, however often the shelf looks")
    void loggedOnce(@TempDir File dir) throws Exception {
        Files.writeString(new File(dir, "a.json").toPath(), device("com.example.twice", "A"));
        Files.writeString(new File(dir, "b.json").toPath(), device("com.example.twice", "B"));
        aim(dir);
        List<String> lines = new java.util.ArrayList<>();
        java.util.logging.Handler listens = new java.util.logging.Handler() {
            @Override
            public void publish(java.util.logging.LogRecord record) {
                lines.add(new java.util.logging.SimpleFormatter().formatMessage(record));
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        java.util.logging.Logger log = java.util.logging.Logger.getLogger(DeviceCatalog.class.getName());
        log.addHandler(listens);
        try {
            for (int i = 0; i < 5; i++) {
                assertThat(DeviceCatalog.shelf().remarks()).anySatisfy(r -> assertThat(r.reason()).contains("com.example.twice"));
            }
        } finally {
            log.removeHandler(listens);
        }
        assertThat(lines).filteredOn(l -> l.contains("com.example.twice")).hasSize(1);
    }

    @Test
    @DisplayName("one malformed file is skipped; its neighbours still load")
    void skipsWithNote(@TempDir File dir) throws Exception {
        Files.writeString(new File(dir, "a-good.json").toPath(),
                device("com.example.good", "GOOD"));
        Files.writeString(new File(dir, "b-broken.json").toPath(), "{oops");
        Files.writeString(new File(dir, "c-lawless.json").toPath(),
                "{\"id\":\"com.example.lawless\",\"title\":\"L\",\"tagline\":\"t\","
                + "\"category\":\"AUTOMATE\",\"usage\":\"short\",\"buttons\":[]}");
        Files.writeString(new File(dir, "d-good.json").toPath(),
                device("com.example.also", "ALSO"));
        aim(dir);

        assertThat(UserDevices.all())
                .extracting(e -> e.descriptor().title())
                .containsExactly("GOOD", "ALSO");
    }

    @Test
    @DisplayName("devices load in filename order, and non-JSON is ignored")
    void filenameOrder(@TempDir File dir) throws Exception {
        Files.writeString(new File(dir, "2-second.json").toPath(),
                device("com.example.second", "SECOND"));
        Files.writeString(new File(dir, "1-first.json").toPath(),
                device("com.example.first", "FIRST"));
        Files.writeString(new File(dir, "notes.txt").toPath(), "not a device");
        aim(dir);

        assertThat(UserDevices.all())
                .extracting(e -> e.descriptor().title())
                .containsExactly("FIRST", "SECOND");
    }

    @Test
    @DisplayName("the real drop-in directory is ~/.nmox/devices.d")
    void realPath() {
        // Every other test aims dirOverride somewhere temporary, which would
        // happily mask a typo in the ONE path users are told to create. The
        // documented location is part of the contract, so assert it.
        UserDevices.dirOverride = null;
        assertThat(UserDevices.dropInDir().getPath())
                .isEqualTo(new File(System.getProperty("user.home"),
                        ".nmox/devices.d").getPath());
    }

    @Test
    @DisplayName("a missing directory is simply no devices, never an error")
    void missingDirectory(@TempDir File dir) {
        aim(new File(dir, "does-not-exist"));
        assertThat(UserDevices.all()).isEmpty();
    }

    @Test
    @DisplayName("an edited file is picked up once the signature changes")
    void reloadsOnChange(@TempDir File dir) throws Exception {
        File f = new File(dir, "one.json");
        Files.writeString(f.toPath(), device("com.example.one", "BEFORE"));
        aim(dir);
        assertThat(UserDevices.all().get(0).descriptor().title()).isEqualTo("BEFORE");

        Files.writeString(f.toPath(), device("com.example.one", "AFTER"));
        UserDevices.invalidate();
        assertThat(UserDevices.all().get(0).descriptor().title()).isEqualTo("AFTER");
    }

    @Test
    @DisplayName("what was refused and what was not read is told of by file, and a mended file takes its remark away")
    void remarks(@TempDir File dir) throws Exception {
        java.nio.file.Path broken = new File(dir, "a-broken.json").toPath();
        Files.writeString(broken, device("com.example.a", "A").replace("\"command\":[\"npm\"]", "\"command\":[\"npm\",\"{{target}}\"]"));
        Files.writeString(new File(dir, "b-typo.json").toPath(), device("com.example.b", "B").replace("\"tagline\"", "\"color\":\"#4FC3F7\",\"tagline\""));
        Files.writeString(new File(dir, "c-taken.json").toPath(), device("com.example.b", "AGAIN"));
        Files.writeString(new File(dir, "d-wide.json").toPath(), device("com.example.d", "D").replace("\"tagline\"",
                "\"units\":1,\"lcd\":{\"label\":\"S\",\"widthPx\":900},\"tagline\""));
        aim(dir);
        DeviceCatalog.Shelf shelf = DeviceCatalog.shelf();
        assertThat(shelf.entries()).extracting(DeviceCatalog.Entry::id).contains("com.example.b").doesNotContain("com.example.a", "com.example.d");
        List<UserDevices.Remark> remarks = ofFiles(shelf);
        assertThat(remarks).extracting(UserDevices.Remark::name).containsExactly("a-broken.json", "b-typo.json", "d-wide.json", "c-taken.json");
        assertThat(remarks).extracting(UserDevices.Remark::refused).containsExactly(true, false, true, true);
        assertThat(remarks.get(0).reason()).contains("{{target}}, which no knob declares");
        assertThat(remarks.get(3).reason()).contains("already registered");
        assertThat(remarks).allSatisfy(r -> assertThat(r.file()).isEqualTo(new File(dir, r.name())));
        Files.writeString(broken, device("com.example.a", "A"));
        UserDevices.invalidate();
        assertThat(DeviceCatalog.shelf().remarks()).extracting(UserDevices.Remark::name).doesNotContain("a-broken.json");
    }

    /** Without what the plugins of the test class path are refused for. */
    private static List<UserDevices.Remark> ofFiles(DeviceCatalog.Shelf shelf) {
        return shelf.remarks().stream().filter(r -> r.file() != null).toList();
    }

    @Test
    @DisplayName("New Device writes one that is on the shelf as it is, with nothing to remark, and never over another")
    void starter(@TempDir File dir) throws Exception {
        aim(new File(dir, "not/there/yet"));
        File first = StarterDevice.write();
        Files.writeString(first.toPath(), Files.readString(first.toPath()).replace("MY DEVICE", "MINE"));
        File second = StarterDevice.write();
        assertThat(second.getName()).isEqualTo("my-device-2.json");
        DeviceCatalog.Shelf shelf = DeviceCatalog.shelf();
        assertThat(ofFiles(shelf)).isEmpty();
        assertThat(shelf.entries()).extracting(DeviceCatalog.Entry::title).contains("MINE", "MY DEVICE 2");
        assertThat(DeviceCatalog.byId("com.example.my-device").orElseThrow().create().getPorts()).as("both its jacks").hasSizeGreaterThanOrEqualTo(2);
    }
}
