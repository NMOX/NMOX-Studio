package org.nmox.studio.rack.devices;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.nmox.studio.core.spi.device.DeviceDescriptor;
import org.nmox.studio.core.spi.device.DeviceExtension;
import org.nmox.studio.core.spi.device.PortSpec;
import org.nmox.studio.rack.model.RackDevice;
import org.openide.util.Lookup;

/**
 * The one registry every device lookup routes through — the palette,
 * patch persistence, Quick Search, the how-to card, and CI export all
 * ask this class, never the enum directly. The built-in fleet comes
 * from {@link DeviceType}; installed {@link DeviceExtension} providers
 * merge in behind the same interface, validated first — a law-breaking
 * descriptor is skipped with a logged note naming the offender, never
 * allowed to break the shelf (the learn-catalog.d idiom).
 */
public final class DeviceCatalog {

    private static final Logger LOG = Logger.getLogger(DeviceCatalog.class.getName());

    /** Jacks the back panel holds per direction before they paint off-plate. */
    static final int MAX_PORTS_PER_SIDE = 8;

    /** Everything a consumer may know about a rackable device kind. */
    public interface Entry {

        String id();

        String title();

        String description();

        Color accent();

        DeviceType.PaletteCategory category();

        /** The How-to-use card: what it does plus a patch recipe. */
        String usage();

        /**
         * Extra words search should match — synonyms and tool names the
         * title and description don't happen to contain ("coverage" for
         * VERITAS, "postgres" for NEPTUNE). Search-only: never painted
         * on a faceplate or a shelf row. Extensions default to none.
         */
        default String keywords() {
            return "";
        }

        /** True when the device's primary action exports as a CI step. */
        boolean ciStep();

        /** True for the built-in fleet; false for installed extensions. */
        boolean builtIn();

        RackDevice create();
    }

    private DeviceCatalog() {
    }

    /** Every registered device kind: built-ins in shelf order, then extensions. */
    public static List<Entry> all() {
        return shelf().entries();
    }

    /**
     * The devices, and what a person should be told of those that are not
     * among them. The remarks are of their own reading of the folder: one
     * that was written in between is told of at the next look.
     */
    public record Shelf(List<Entry> entries, List<UserDevices.Remark> remarks) {
    }

    /** {@link #all} with its remarks: the shelf shows both. */
    public static Shelf shelf() {
        List<Entry> entries = new ArrayList<>();
        List<UserDevices.Remark> remarks = new ArrayList<>(UserDevices.remarks());
        Set<String> ids = new HashSet<>();
        for (DeviceType t : DeviceType.values()) {
            entries.add(new EnumEntry(t));
            ids.add(t.getId());
        }
        // The bundled gallery first (it ships installed and active, and
        // must win an id collision with a user's stale copy of itself),
        // then installed plugins, then the user's own device files: all
        // three arrive as DeviceExtension and face the same validate()
        // below, so a JSON device is a citizen, not a second class.
        List<DeviceExtension> extensions = new ArrayList<>(BundledDevices.all());
        extensions.addAll(Lookup.getDefault().lookupAll(DeviceExtension.class));
        extensions.addAll(UserDevices.all());
        for (DeviceExtension ext : extensions) {
            DeviceDescriptor d;
            try {
                d = ext.descriptor();
            } catch (RuntimeException ex) {
                if (UserDevices.firstTime(ext.getClass().getName() + ex)) {
                    LOG.log(Level.WARNING, "device extension " + ext.getClass().getName()
                            + " skipped: descriptor() failed", ex);
                }
                remarks.add(refused(ext, "descriptor() failed: " + ex));
                continue;
            }
            String problem = validate(d, ids);
            if (problem != null) {
                if (UserDevices.firstTime(ext.getClass().getName() + d.id() + problem)) {
                    LOG.log(Level.WARNING, "device extension {0} skipped: {1}",
                            new Object[]{ext.getClass().getName(), problem});
                }
                remarks.add(refused(ext, problem));
                continue;
            }
            ids.add(d.id());
            entries.add(new ExtensionEntry(ext, d));
        }
        return new Shelf(entries, remarks);
    }

    /** Whether every install has the device: one of the fleet, or of the gallery in the jar. */
    public static boolean comesWithTheProduct(String id) {
        return !id.contains(".") || BundledDevices.all().stream().anyMatch(d -> d.descriptor().id().equals(id));
    }

    /** The name of the person's own file the device was read from, if it was; as of the last reading, for the event thread asks. */
    public static java.util.Optional<String> fileOf(String id) {
        return UserDevices.lastRead().stream().filter(d -> d.descriptor().id().equals(id)).map(d -> ((JsonDeviceExtension) d).source())
                .filter(java.util.Objects::nonNull).map(java.io.File::getName).findFirst();
    }

    private static UserDevices.Remark refused(DeviceExtension ext, String problem) {
        java.io.File file = ext instanceof JsonDeviceExtension json ? json.source() : null;
        return new UserDevices.Remark(file, file == null ? ext.getClass().getSimpleName() : file.getName(), problem, true);
    }

    /**
     * Type ids a saved patch may still carry from a device that was
     * renamed: the ORACLE device became KVASIR in v2.95.0 (the Oracle
     * trademark collision), and a {@code .nmoxrack.json} written before
     * that must load as the same device, not as a MissingDevice — the
     * next save writes the current id.
     */
    static final java.util.Map<String, String> LEGACY_IDS = java.util.Map.of("oracle", "kvasir");

    /** Resolves a patch-file type id; empty for a kind not installed here. */
    public static Optional<Entry> byId(String id) {
        String resolved = LEGACY_IDS.getOrDefault(id, id);
        for (Entry e : all()) {
            if (e.id().equals(resolved)) {
                return Optional.of(e);
            }
        }
        return Optional.empty();
    }

    /**
     * The laws a descriptor must obey before its device reaches the
     * shelf — the same ones DeviceContractTest pins on every built-in.
     * Returns the problem, or null when the descriptor is sound.
     */
    static String validate(DeviceDescriptor d, Set<String> takenIds) {
        if (d == null) {
            return "descriptor() returned null";
        }
        if (d.id() == null || d.id().isBlank()) {
            return "blank id";
        }
        if (!d.id().contains(".")) {
            return "id \"" + d.id() + "\" must be reverse-DNS namespaced "
                    + "(contain a dot) — un-dotted ids belong to the built-in fleet";
        }
        if (takenIds.contains(d.id())) {
            return "id \"" + d.id() + "\" is already registered";
        }
        if (d.title() == null || d.title().isBlank()) {
            return "blank title";
        }
        if (d.category() == null) {
            return "null category";
        }
        if (d.usage() == null || d.usage().isBlank()
                || !d.usage().contains("\n") || d.usage().length() <= 60) {
            return "usage must be at least two lines and more than 60 characters "
                    + "(what it does, then a patch recipe — the shelf law)";
        }
        Set<String> portKeys = new HashSet<>();
        Set<String> inIds = new HashSet<>();
        int ins = 0;
        int outs = 0;
        for (PortSpec p : d.ports()) {
            if (p == null || p.id() == null || p.id().isBlank()
                    || p.label() == null || p.label().isBlank()
                    || p.direction() == null || p.signal() == null) {
                return "every port needs a non-blank id and label, a direction, and a signal";
            }
            if (!portKeys.add(p.direction() + ":" + p.id())) {
                return "duplicate port id \"" + p.id() + "\"";
            }
            if (p.direction() == PortSpec.Direction.IN) {
                inIds.add(p.id());
                ins++;
            } else {
                outs++;
            }
            if (p.direction() == PortSpec.Direction.OUT && p.signal() == PortSpec.Signal.GATE
                    && !List.of("RUNNING", "SERVING", "ENABLE").contains(p.label())) {
                return "GATE out \"" + p.id() + "\" must be labeled RUNNING, SERVING, "
                        + "or ENABLE (gate outputs speak one vocabulary)";
            }
        }
        // jacks auto-position at EAR+52+n*82 across the 920px back panel, so
        // beyond ~11 per side they paint off-plate and fail the contract law
        // (#2, jacks inside the panel). Cap with margin — no real device
        // needs this many, and a huge port count is a design smell anyway.
        if (ins > MAX_PORTS_PER_SIDE || outs > MAX_PORTS_PER_SIDE) {
            return "at most " + MAX_PORTS_PER_SIDE + " ports per side — more jacks than the "
                    + "back panel can hold without painting off-plate";
        }
        if ((inIds.contains("serve") || inIds.contains("start")) && !inIds.contains("stop")) {
            return "a device you can start by cable needs a \"stop\" IN "
                    + "(the transport law)";
        }
        return null;
    }

    private record EnumEntry(DeviceType type) implements Entry {

        @Override
        public String id() {
            return type.getId();
        }

        @Override
        public String title() {
            return type.getTitle();
        }

        @Override
        public String description() {
            return type.getDescription();
        }

        @Override
        public Color accent() {
            return type.getAccent();
        }

        @Override
        public DeviceType.PaletteCategory category() {
            return type.getPaletteCategory();
        }

        @Override
        public String usage() {
            return type.getUsage();
        }

        @Override
        public String keywords() {
            return DeviceVocabulary.forId(type.getId());
        }

        @Override
        public boolean ciStep() {
            return type.isCiStep();
        }

        @Override
        public boolean builtIn() {
            return true;
        }

        @Override
        public RackDevice create() {
            return type.create();
        }

        /** Parameterized tests display entries by id. */
        @Override
        public String toString() {
            return type.getId();
        }
    }

    private record ExtensionEntry(DeviceExtension extension, DeviceDescriptor d)
            implements Entry {

        @Override
        public String id() {
            return d.id();
        }

        @Override
        public String title() {
            return d.title();
        }

        @Override
        public String description() {
            return d.tagline() == null ? "" : d.tagline();
        }

        @Override
        public Color accent() {
            return d.accent() == null ? new Color(120, 150, 170) : d.accent();
        }

        @Override
        public DeviceType.PaletteCategory category() {
            // the SPI's categories are the shelf's categories by name
            return DeviceType.PaletteCategory.valueOf(d.category().name());
        }

        @Override
        public String usage() {
            return d.usage();
        }

        /** Extensions never export as CI steps (deliberate v1 scope). */
        @Override
        public boolean ciStep() {
            return false;
        }

        @Override
        public boolean builtIn() {
            return false;
        }

        @Override
        public RackDevice create() {
            // A user device may have been edited since this entry was
            // listed (the palette keeps entries across repaints), so a
            // JSON device mounts from the file's CURRENT contents, not
            // the parse captured at listing time — the v2.0.0 walk's
            // stale-mount finding. A deleted file falls back to the
            // captured parse; the next shelf refresh drops the entry.
            if (extension instanceof JsonDeviceExtension) {
                for (DeviceExtension fresh : UserDevices.all()) {
                    if (fresh instanceof JsonDeviceExtension
                            && fresh.descriptor().id().equals(d.id())) {
                        return new ExtensionDevice(fresh);
                    }
                }
            }
            return new ExtensionDevice(extension);
        }

        @Override
        public String toString() {
            return d.id();
        }
    }
}
