package org.nmox.studio.dbstudio.ui;

import java.awt.Color;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import org.nmox.studio.core.util.AskedIn;
import org.nmox.studio.core.util.PlainText;
import org.nmox.studio.dbstudio.engine.Passwords;
import org.nmox.studio.dbstudio.io.DbWorkspaceIO;
import org.nmox.studio.dbstudio.io.UnsavedConnections;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.openide.util.NbBundle.Messages;

import static org.nmox.studio.dbstudio.ui.DbStudioTopComponent.FAIL_RED;
import static org.nmox.studio.dbstudio.ui.DbStudioTopComponent.RP;

/**
 * What a dialog confirmed and the file does not say yet: connections added
 * or edited, and connections removed, whose save has not landed. A refused
 * save loses neither the connection nor its password, and a removed
 * connection's password goes only when the file no longer names it.
 */
@Messages({
    "DbStudioTopComponent_askedElsewhere=Nothing was changed — the question was about another project",
    "DbStudioTopComponent_savedInItsOwn={0} was saved in {1}, the project it was made for",
    "DbStudioTopComponent_connectionWaiting={0} is not saved in {1} yet — it is kept here and written as soon as the file can be; its password stays in the keychain",
    // {0} the connections' names, {1} the project's file
    "DbStudioTopComponent_earlierChange=Your earlier change to {0}, which could not be saved then, now replaces what {1} says",
    // {0} the entry's name in the system's keychain
    "DbStudioTopComponent_olderStays=The password saved by an earlier version stays in the keychain as {0}, since another project may use it"
})
final class PendingConnections {

    private final DbStudioTopComponent window;

    PendingConnections(DbStudioTopComponent window) {
        this.window = window;
    }

    /** A connection confirmed in a dialog, and the workspace directory it was confirmed for. */
    record HeldConnection(File dir, ConnectionSpec spec) {
    }

    /**
     * Connections confirmed in a dialog whose save has not landed yet (3.4).
     * A save that finds somebody else's bytes on disk writes nothing and the
     * workspace is read again — and before this list, the read replaced the
     * connection the user had just confirmed while its password stayed in
     * the keychain under an id no file named. It is held here instead,
     * written onto the version on disk, and leaves only when a write that
     * carries it lands. EDT-confined. {@link UnsavedConnections} keeps a
     * copy that outlives the app.
     */
    final List<HeldConnection> heldConnections = new ArrayList<>();
    /** Held connections already said as waiting — said once, not once per reload. */
    private final java.util.Set<HeldConnection> heldSaid = new java.util.HashSet<>();
    /** Those of an earlier start: the file may have moved on since, so replacing its connection is said. */
    private final java.util.Set<HeldConnection> fromBefore = new java.util.HashSet<>();
    /** The names whose connection in the file one of those has just replaced. */
    private final List<String> replaced = new ArrayList<>();

    /** EDT: {@code spec} was just confirmed; it is held until a write carries it. */
    void holdUntilSaved(ConnectionSpec spec) {
        hold(window.boundDir(), spec);
    }

    /**
     * EDT: {@code spec} was confirmed for {@code dir}, and the window reads another project by now:
     * a dialog does not stop a project change. It is held for its own project and written into that
     * one's file, or stays held until the project is read again; either is said.
     */
    void holdForTheOneThatWasLeft(File dir, ConnectionSpec spec) {
        HeldConnection held = hold(dir, spec);
        DbStudioTopComponent.SAVES.save(() -> {
            boolean written = writeWhereItBelongs(held);
            javax.swing.SwingUtilities.invokeLater(() -> {
                if (written) {
                    heldConnectionsLanded(List.of(held));
                    window.status(Bundle.DbStudioTopComponent_savedInItsOwn(spec.name(), dir.getName()), Color.GRAY);
                } else if (heldConnections.contains(held) && heldSaid.add(held)) {
                    sayHeldWaiting(List.of(spec.name()));
                }
            });
        });
    }

    /**
     * Save lane: puts one held connection into the file of a project the window does not show, so
     * that it does not live in memory only, and answers whether it did. A file that could not be read, that is not there whole,
     * that still carries an older release's history, or that changed since it was read, is left
     * alone: the connection stays held for the next time its project is read.
     */
    private boolean writeWhereItBelongs(HeldConnection held) {
        File file = new File(held.dir(), DbWorkspaceIO.FILENAME);
        org.nmox.studio.dbstudio.io.ExternalEdits seen = new org.nmox.studio.dbstudio.io.ExternalEdits();
        seen.recordOwn(org.nmox.studio.dbstudio.io.ExternalEdits.Stamp.of(file)); // before the read
        DbWorkspaceIO.LoadOutcome outcome = DbWorkspaceIO.loadWorkspaceGuarded(held.dir());
        if (outcome.readOnly() || outcome.backup() != null || !outcome.workspace().history().isEmpty()) {
            return false;
        }
        List<ConnectionSpec> all = new ArrayList<>(outcome.workspace().connections());
        all.removeIf(s -> s.id().equals(held.spec().id()));
        all.add(held.spec());
        String json = DbWorkspaceIO.toJson(new DbWorkspaceIO.Workspace(all, List.of(), outcome.workspace().saved()));
        if (seen.beforeWrite(file, org.nmox.studio.core.util.BoundedReads.DEFAULT_MAX_BYTES)
                != org.nmox.studio.core.util.SelfWriteTracker.OnDisk.OURS) {
            return false;
        }
        try {
            org.nmox.studio.core.util.AtomicFiles.writeString(file.toPath(), json);
        } catch (java.io.IOException stillHeld) {
            return false;
        }
        landed(held.dir(), List.of(held));
        return true;
    }

    private HeldConnection hold(File dir, ConnectionSpec spec) {
        HeldConnection held = new HeldConnection(dir, spec);
        heldConnections.removeIf(h -> h.dir().equals(dir) && h.spec().id().equals(spec.id()));
        heldConnections.add(held);
        DbStudioTopComponent.SAVES.save(() -> UnsavedConnections.keep(dir, spec));
        return held;
    }

    /**
     * EDT, before the workspace of {@code dir} is applied: what an earlier window could not write
     * is held again, unless this one holds or has removed a connection of that id.
     */
    void takeUp(File dir, List<ConnectionSpec> kept) {
        for (ConnectionSpec spec : kept) {
            if (java.util.stream.Stream.concat(heldConnections.stream(), removalsPending.stream())
                    .noneMatch(h -> h.dir().equals(dir) && h.spec().id().equals(spec.id()))) {
                HeldConnection held = new HeldConnection(dir, spec);
                heldConnections.add(held);
                fromBefore.add(held);
            }
        }
    }

    /** EDT: the person removed {@code spec}; it is held no longer, here or for the next start. */
    void letGo(File dir, ConnectionSpec spec) {
        heldConnections.removeIf(h -> h.dir().equals(dir) && h.spec().id().equals(spec.id()));
        DbStudioTopComponent.SAVES.save(() -> UnsavedConnections.removed(dir, spec.id()));
    }

    /** EDT: what the next write of {@code dir} carries. */
    List<HeldConnection> heldFor(File dir) {
        return heldConnections.stream().filter(h -> h.dir().equals(dir)).toList();
    }

    /** Save lane, in the task of the write that carried {@code held}. */
    static void landed(File dir, List<HeldConnection> held) {
        UnsavedConnections.landed(dir, held.stream().map(HeldConnection::spec).toList());
    }

    /** EDT. True, and said, when the window reads another project than the one a question was asked for. */
    boolean leftSince(File asked) {
        return AskedIn.project(asked).left(window.boundDir(),
                () -> window.status(Bundle.DbStudioTopComponent_askedElsewhere(), FAIL_RED));
    }

    /**
     * EDT, inside {@link DbStudioTopComponent#applyReloadedWorkspace}: every connection held for
     * {@code dir} goes onto the freshly read list when the file may be
     * written — a new one added, an edited one replacing its older self —
     * and a write carries them. On a read-only file — or for another
     * project's workspace — they stay held, and the names not said before
     * are returned to be said, with the promise that the password stays too.
     */
    List<String> writeHeldConnectionsOnto(File dir, boolean readOnly) {
        List<String> waiting = new ArrayList<>();
        for (HeldConnection held : heldConnections) {
            if (!readOnly && held.dir().equals(dir)) {
                ConnectionSpec spec = held.spec();
                if (fromBefore.remove(held) && window.specs.stream().anyMatch(s -> s.id().equals(spec.id()) && !s.equals(spec))) {
                    replaced.add(spec.name());
                }
                window.specs.removeIf(s -> s.id().equals(spec.id()));
                window.specs.add(spec);
            } else if (heldSaid.add(held)) {
                waiting.add(held.spec().name());
            }
        }
        return waiting;
    }

    /** EDT: the held connections a read could not take, said — last, so the status line keeps it. */
    void sayHeldWaiting(List<String> waiting) {
        if (!replaced.isEmpty()) {
            String said = Bundle.DbStudioTopComponent_earlierChange(String.join(", ", replaced), DbWorkspaceIO.FILENAME);
            replaced.clear();
            window.status(said, Color.GRAY);
            window.notice(said, null, false);
        }
        if (waiting.isEmpty()) {
            return;
        }
        String said = Bundle.DbStudioTopComponent_connectionWaiting(
                String.join(", ", waiting), DbWorkspaceIO.FILENAME);
        window.status(said, Color.GRAY);
        window.notice(said, null, false);
    }

    /**
     * Connections removed whose save has not landed yet: their keychain
     * passwords are deleted only once a write without them lands, or a read
     * shows the file no longer names them. EDT-confined.
     */
    final List<HeldConnection> removalsPending = new ArrayList<>();

    /**
     * EDT, inside {@link DbStudioTopComponent#applyReloadedWorkspace}: a removal whose save was
     * refused is settled by what the file says. Named again, the connection
     * is back and keeps its password — the refusal already said the change
     * was not written; not named, nothing needs the password and it goes.
     * A read-only file settles nothing: it may be a stand-in.
     */
    void settleRemovals(File dir, boolean readOnly) {
        if (readOnly) {
            return;
        }
        for (HeldConnection removal : new ArrayList<>(removalsPending)) {
            if (!removal.dir().equals(dir)) {
                continue;
            }
            removalsPending.remove(removal);
            String id = removal.spec().id();
            if (window.specs.stream().noneMatch(s -> s.id().equals(id))) {
                deletePassword(dir, id);
            }
        }
    }

    /** Off the event thread: the keyring may block. One that an older release kept stays, and that is said. */
    private void deletePassword(File dir, String id) {
        RP.post(() -> {
            String stays = Passwords.delete(dir, id);
            if (stays != null) {
                javax.swing.SwingUtilities.invokeLater(() ->
                        window.status(Bundle.DbStudioTopComponent_olderStays(PlainText.oneLine(stays, 80)), Color.GRAY));
            }
        });
    }

    /** Save lane → EDT: a write without these connections landed; their passwords go now. */
    void removalsLanded(List<HeldConnection> removed) {
        removalsPending.removeAll(removed);
        for (HeldConnection removal : removed) {
            String id = removal.spec().id();
            deletePassword(removal.dir(), id);
        }
    }

    /** Save lane → EDT: a write of {@code dir} carrying these connections landed. */
    void heldConnectionsLanded(List<HeldConnection> carried) {
        heldConnections.removeAll(carried);
        heldSaid.removeAll(carried);
    }
}
