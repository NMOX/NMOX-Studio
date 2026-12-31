package org.nmox.studio.dbstudio.io;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.nmox.studio.core.util.PersonalState;
import org.nmox.studio.dbstudio.model.ConnectionSpec;

/**
 * Connections a person confirmed and the project's file does not hold yet,
 * kept in that person's own state so that they outlive the app (ledger 170).
 * A connection is kept before the save that carries it and leaves in the
 * same task as the write that landed, so it is in one of the two files at
 * any moment. It holds what {@code .nmoxdb.json} would: never a password.
 *
 * <p>Every method but {@link #read} runs on the save lane, which carries one
 * task at a time: a change here is a read and a write.
 */
public final class UnsavedConnections {

    /** This list's file beside the console history's. */
    static final String STUDIO = "dbstudio-unsaved";

    private static final Logger LOG = Logger.getLogger(UnsavedConnections.class.getName());

    private UnsavedConnections() {
    }

    /** What is kept for {@code dir}, oldest first. Disk work: never on the event thread. */
    public static List<ConnectionSpec> read(File dir) {
        return DbWorkspaceIO.fromJson(PersonalState.read(dir, STUDIO));
    }

    /** Keeps {@code spec}, in place of an older one with its id. */
    public static void keep(File dir, ConnectionSpec spec) {
        List<ConnectionSpec> kept = read(dir);
        kept.removeIf(k -> k.id().equals(spec.id()));
        kept.add(spec);
        write(dir, kept);
    }

    /** The project's file holds these now. One edited since then is another one, and stays. */
    public static void landed(File dir, List<ConnectionSpec> specs) {
        List<ConnectionSpec> kept = read(dir);
        if (kept.removeAll(specs)) {
            write(dir, kept);
        }
    }

    /** The person removed the connection with this id. */
    public static void removed(File dir, String id) {
        List<ConnectionSpec> kept = read(dir);
        if (kept.removeIf(k -> k.id().equals(id))) {
            write(dir, kept);
        }
    }

    private static void write(File dir, List<ConnectionSpec> kept) {
        try {
            if (kept.isEmpty()) {
                PersonalState.delete(dir, STUDIO);
            } else {
                PersonalState.write(dir, STUDIO, DbWorkspaceIO.toJson(kept));
            }
        } catch (IOException ex) {
            // the window still holds it, and the refused save has been said
            LOG.log(Level.WARNING, "DB Studio could not keep the unsaved connections of " + dir, ex);
        }
    }
}
