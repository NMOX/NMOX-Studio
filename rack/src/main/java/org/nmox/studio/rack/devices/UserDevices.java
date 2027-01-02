package org.nmox.studio.rack.devices;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.nmox.studio.core.spi.device.DeviceExtension;

/**
 * The rack's drop-in sibling: every {@code *.json} in
 * {@code ~/.nmox/devices.d/} becomes a device on the shelf.
 *
 * <p>The seventh and last of the named drop-in seams (learn-catalog.d,
 * templates.d, presets.d, api-library.d, dockerize.d, doctor.d — and now
 * devices.d), and the one that changes what the product IS: until
 * v2.0.0 the fleet was fixed unless you wrote a NetBeans module.
 *
 * <p>Family laws, all deliberate:
 * <ul>
 *   <li><b>Lazy.</b> Nothing is read at boot; the first shelf or patch
 *       load pays, behind a name+mtime+size signature cache.</li>
 *   <li><b>Skip with a note.</b> One malformed file never blocks the
 *       others or the built-ins — it is logged by name with its reason
 *       and left out.</li>
 *   <li><b>Never the product's own trust.</b> A user device runs
 *       nothing that a built-in would not: the host gates every spawn on
 *       workspace trust, and {@link DeviceFile} refuses shell lines,
 *       tool paths, and unknown variables before that.</li>
 * </ul>
 */
public final class UserDevices {

    private static final Logger LOG = Logger.getLogger(UserDevices.class.getName());

    /**
     * Re-stat no more often than this. {@code DeviceCatalog.all()} is
     * called for every letter typed over the shelf and for every device id
     * in a patch file, so an unconditional directory stat there would be a
     * syscall in a loop;
     * a second of staleness on a hand-edited file is invisible.
     */
    private static final long RESTAT_MS = 1000;

    /** How a file is read; a test takes the right to read one away, which no system does the same way. */
    interface Reader {

        String read(java.nio.file.Path file) throws IOException;
    }

    static volatile Reader reader = file -> org.nmox.studio.core.util.BoundedReads.readOwn(file);

    /** The next question looks at the folder, however short ago the last look was. What was read stands until then. */
    static void lookAgain() {
        KEPT.updateAndGet(s -> new Shelf(s.signature(), s.devices(), s.remarks(), 0));
    }

    /** Swappable so tests never depend on the developer's real home. */
    static File dirOverride;

    /**
     * Something a person should know about a device that is not on the shelf,
     * or is there and does not do all its file says.
     *
     * @param file the file it is about, null for a plugin's device
     * @param name what to call it
     * @param refused whether the device is missing for that reason
     */
    public record Remark(File file, String name, String reason, boolean refused) {

        /** A reason quotes the file, and one word of a file may be as long as the file. */
        private static final int MOST = 400;

        public Remark {
            if (reason.length() > MOST) {
                reason = reason.substring(0, reason.offsetByCodePoints(0, MOST / 2)) + "\u2026";
            }
        }
    }

    /** The devices as last read and what is to be said of their files, from which files, and when the folder was last looked at. */
    private record Shelf(String signature, List<DeviceExtension> devices, List<Remark> remarks, long lastStat) {
    }

    private static final Shelf NOT_READ = new Shelf(null, List.of(), List.of(), 0);

    /**
     * Exchanged whole, and without a lock: to see whether a face fits, one is
     * built, which is Swing components, and making one takes AWT's tree lock.
     */
    private static final java.util.concurrent.atomic.AtomicReference<Shelf> KEPT =
            new java.util.concurrent.atomic.AtomicReference<>(NOT_READ);

    private UserDevices() {
    }

    /** Where device files live: {@code ~/.nmox/devices.d}. */
    public static File dropInDir() {
        return dirOverride != null ? dirOverride
                : new File(System.getProperty("user.home"), ".nmox/devices.d");
    }

    /** Forgets the cache — for tests, and for a deliberate reload. */
    public static void invalidate() {
        KEPT.set(NOT_READ);
    }

    /**
     * Every well-formed user device, in filename order. Malformed files
     * are skipped with a logged note naming the file and the reason. Two who
     * find the folder changed at the same moment both read it.
     */
    public static List<DeviceExtension> all() {
        return shelf().devices();
    }

    /** What is to be said of the files, as of the same reading. */
    static List<Remark> remarks() {
        return shelf().remarks();
    }

    /** As of the last reading, without a look at the disk: for the event thread. */
    static List<DeviceExtension> lastRead() {
        return KEPT.get().devices();
    }

    private static final java.util.Set<String> LOGGED = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** Whether the log has not had this yet. The shelf looks every second, and a reason is said once. */
    static boolean firstTime(String what) {
        if (LOGGED.size() > 1000) {
            LOGGED.clear();
        }
        return LOGGED.add(what);
    }

    private static Shelf shelf() {
        long now = System.currentTimeMillis();
        Shelf kept = KEPT.get();
        if (kept.signature() != null && now - kept.lastStat() < RESTAT_MS) {
            return kept;
        }
        File dir = dropInDir();
        File[] files = dir.listFiles(f -> f.isFile()
                && f.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".json"));
        if (files == null) {
            files = new File[0];
        }
        Arrays.sort(files, Comparator.comparing(File::getName));

        StringBuilder sig = new StringBuilder();
        for (File f : files) {
            sig.append(f.getName()).append(':').append(f.lastModified())
                    .append(':').append(f.length()).append('\n');
        }
        String nowSig = sig.toString();
        if (nowSig.equals(kept.signature())) {
            Shelf same = new Shelf(nowSig, kept.devices(), kept.remarks(), now);
            KEPT.compareAndSet(kept, same);
            return same;
        }

        List<DeviceExtension> found = new ArrayList<>();
        List<Remark> remarks = new ArrayList<>();
        for (File f : files) {
            String json;
            try {
                json = reader.read(f.toPath());
            } catch (IOException | RuntimeException ex) {
                remarks.add(refused(f, "unreadable (" + ex + ")"));
                nowSig += "again"; // what kept it from being read may change, and neither its time nor its size
                continue;
            }
            DeviceFile.Result result = DeviceFile.read(json);
            if (!result.ok()) {
                remarks.add(refused(f, result.problem()));
                continue;
            }
            Fitted fitted = fitted(result.device());
            if (fitted.device() == null) {
                remarks.add(refused(f, fitted.problem()));
                continue;
            }
            found.add(new JsonDeviceExtension(fitted.device(), f));
            result.notes().forEach(note -> remarks.add(new Remark(f, f.getName(), note, false)));
        }
        Shelf read = new Shelf(nowSig, List.copyOf(found), List.copyOf(remarks), now);
        KEPT.set(read);
        return read;
    }

    private static Remark refused(File file, String reason) {
        if (firstTime(file + reason)) {
            LOG.log(Level.WARNING, "device file {0} skipped: {1}", new Object[]{file.getName(), reason});
        }
        return new Remark(file, file.getName(), reason, true);
    }

    private record Fitted(DeviceFile device, String problem) {
    }

    /**
     * The fit law, enforced at LOAD: builds the face for real (a
     * throwaway device, never attached) so a file whose controls
     * overflow the plate is skipped HERE with its reason — not thrown
     * as an exception at the user's first click, which is where the
     * v2.0.0 walk found it landing. When the file does not declare
     * "units", the smallest height that fits wins: an author should
     * not need to know the widgets' pixel metrics, and the tutorial's
     * own knob-carrying example could not mount at the silent 1U
     * default. A DECLARED height that is too small still refuses —
     * the file said something the plate cannot honor.
     */
    private static Fitted fitted(DeviceFile device) {
        String problem = fitProblem(device);
        if (problem == null) {
            return new Fitted(device, null);
        }
        if (!device.unitsDeclared()) {
            for (int u = device.units() + 1; u <= DeviceFile.MAX_UNITS; u++) {
                DeviceFile taller = device.withUnits(u);
                if (fitProblem(taller) == null) {
                    return new Fitted(taller, null);
                }
            }
        }
        return new Fitted(null, problem);
    }

    /**
     * The load path's fit judgement, shared by every source of JSON
     * devices (drop-ins, the bundled gallery, tests): what the shelf
     * would make of this parsed device — the fitted (possibly
     * auto-sized) device, or null when it can never mount.
     */
    static DeviceFile fit(DeviceFile device) {
        Fitted fitted = fitted(device);
        if (fitted.device() == null) {
            LOG.log(Level.WARNING, "device {0} skipped: {1}", new Object[]{device.id(), fitted.problem()});
        }
        return fitted.device();
    }

    /** Builds the real face once, discarded; the thrown message is the verdict. */
    private static String fitProblem(DeviceFile device) {
        ExtensionDevice probe = null;
        try {
            probe = new ExtensionDevice(new JsonDeviceExtension(device));
            return null;
        } catch (RuntimeException ex) {
            return ex.getMessage();
        } finally {
            // cleanup stays OUT of the judgment: a dispose failure must
            // not masquerade as a fit refusal for a good device
            if (probe != null) {
                try {
                    probe.dispose();
                } catch (RuntimeException ignore) {
                }
            }
        }
    }
}
