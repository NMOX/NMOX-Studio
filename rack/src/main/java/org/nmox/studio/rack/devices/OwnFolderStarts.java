package org.nmox.studio.rack.devices;

import java.util.EnumMap;
import java.util.Map;
import org.nmox.studio.rack.model.RackDevice;

/**
 * The devices that may start their process in the person's home folder
 * itself, or in the default workspace itself, with nobody asked (3.17.0).
 *
 * <p>Those two folders are never asked about: a yes would be stored as a
 * grant, and a grant there covers every clone beneath it. So a device
 * started in one of them either needs no answer or does not start. It
 * needs none only when its process takes NOTHING from the folder it starts
 * in: no manifest, no configuration found by looking around, no rc file,
 * and no walk into the folders beneath, which is where clones are.
 *
 * <p>This is a list and not a default, because the default was measured
 * wrong: PREFLIGHT, which had inherited "starts unasked", planned
 * {@code bun test} for the default workspace on the strength of a
 * {@code bunfig.toml} in a folder beneath it and ran that folder's test
 * file. A device is here by name, with what was measured; every other
 * device, and every device added from now on, says
 * {@link RackDevice#OPEN_A_PROJECT} there, or asks about the folder beneath
 * that holds what it would run. {@code OwnFolderStartsLedgerTest} derives
 * its population from {@link DeviceType}.
 *
 * <p>Not here, each for a reason measured or read: everything that runs a
 * project's manifest; PREFLIGHT; the REPL ({@code irb} read the folder's
 * {@code .irbrc}); TUNNEL, VITALS, BENCH and a static DEVSERVER
 * ({@code npx} ran the folder's own {@code node_modules/.bin}); GIT, which
 * has its own rule; ANVIL and ANCHOR, which were not measured.
 */
public final class OwnFolderStarts {

    private static final Map<DeviceType, String> MEASURED = new EnumMap<>(DeviceType.class);

    static {
        MEASURED.put(DeviceType.SSH,
                "ssh -o BatchMode=yes -o ConnectTimeout=10 -- <host> <command>, OpenSSH 10.5p1, started in a folder"
                + " holding config, ssh_config, .ssh/config, .ssh/ssh_config, .sshrc and .ssh/rc, each naming a"
                + " program as ProxyCommand, LocalCommand and KnownHostsCommand, and an executable called ssh:"
                + " none ran (with -F ./config the ProxyCommand did). ssh reads ~/.ssh and /etc/ssh, not the"
                + " folder it is started in. The host is the one word that can be an option: one that begins"
                + " with a dash is refused and -- stands before it (measured without: -oProxyCommand=… as the"
                + " host ran its command here). The folder's .env is not read for a start in an own folder,"
                + " and neither are the rack's variables unless this copy saved the rack"
                + " (RackDevice.execDecided). What remains is the host and the command themselves, which a"
                + " rack file can carry: a press runs them on THAT host.");
    }

    private OwnFolderStarts() {
    }

    /** Whether {@code device} may start in one of the two own folders unasked. A drop-in device never may. */
    public static boolean allows(RackDevice device) {
        if (device instanceof ExtensionDevice) {
            return false; // a stranger's device, whatever it calls itself
        }
        DeviceType type = DeviceType.byId(device.getTypeId());
        return type != null && MEASURED.containsKey(type);
    }

    /** The list, for the ledger test: each type with what was measured. */
    public static Map<DeviceType, String> measured() {
        return java.util.Collections.unmodifiableMap(MEASURED);
    }
}
