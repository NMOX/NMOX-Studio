package org.nmox.studio.rack.devices;

import java.util.EnumMap;
import java.util.Map;
import org.nmox.studio.rack.model.RackDevice;

/**
 * The devices whose tool takes nothing from the folders ABOVE the one it
 * starts in, so that nobody is asked about those before it starts (3.23.0).
 *
 * <p>Like {@link OwnFolderStarts} this is a list with reasons and not a
 * default: every other device, every one added from now on and every
 * drop-in starts a tool that may look upward, and asks. {@code
 * FoldersAboveTest} derives its population from {@link DeviceType}.
 */
public final class TakesNothingFromAbove {

    private static final Map<DeviceType, String> REASONS = new EnumMap<>(DeviceType.class);

    static {
        REASONS.put(DeviceType.GIT,
                "git reads the repository's settings, and which repository that is has been asked about by then"
                + " (WorkspaceTrust.start). What a hook of the trusted repository starts is the hook's: an npx in"
                + " one looks upward like any other, and is written in the ledger.");
        REASONS.put(DeviceType.SSH,
                "measured for OwnFolderStarts: ssh takes nothing even from the folder it starts in.");
    }

    private TakesNothingFromAbove() {
    }

    public static boolean allows(RackDevice device) {
        if (device instanceof ExtensionDevice) {
            return false; // a stranger's device, whatever it calls itself
        }
        DeviceType type = DeviceType.byId(device.getTypeId());
        return type != null && REASONS.containsKey(type);
    }

    /** The list, for the test: each type with its reason. */
    public static Map<DeviceType, String> reasons() {
        return java.util.Collections.unmodifiableMap(REASONS);
    }
}
