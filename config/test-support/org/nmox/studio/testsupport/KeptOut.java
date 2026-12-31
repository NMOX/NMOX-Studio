package org.nmox.studio.testsupport;

import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.nio.file.attribute.UserPrincipal;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.opentest4j.TestAbortedException;

/**
 * A file or a folder this account is kept out of, on every system, until
 * {@link #close} (3.24.16, ledger 163). For a test of what the product does
 * when it may not read or write something of the person's.
 *
 * <p>macOS and Linux take the permission away. Windows has none to take
 * away: {@code File.setWritable(false)} on a folder answers {@code false}
 * there and nothing changes, so a test that did that ran nowhere on
 * Windows. It has a list of who may do what, and a refusal at its head
 * counts before everything that is allowed, for an administrator too.
 *
 * <p>Each way is tried before the test begins. A fixture that keeps nobody
 * out would make a green test out of nothing: it fails on Windows. On macOS
 * and Linux the test is given up, because that is what running as root is.
 *
 * <p>Compiled into every module's tests, like {@link NothingLeftOpen}. The
 * temporary folder can be deleted once this is closed.
 */
public final class KeptOut implements AutoCloseable {

    private final Map<Path, Object> before = new LinkedHashMap<>();

    private KeptOut() {
    }

    /** The file cannot be read, or the folder not listed. What the system says about it from outside (its size, its time) can be. */
    public static KeptOut ofReading(Path what) throws IOException {
        return new KeptOut().closed(what, "---------", EnumSet.of(AclEntryPermission.READ_DATA), () -> read(what));
    }

    /** Nothing new can be made in the folder. What is in it can be read. */
    public static KeptOut ofWriting(Path folder) throws IOException {
        return new KeptOut().closed(folder, "r-x------",
                EnumSet.of(AclEntryPermission.WRITE_DATA, AclEntryPermission.APPEND_DATA), // of a folder: a new file, a new folder
                () -> Files.delete(Files.createTempFile(folder, "kept-out", null)));
    }

    /**
     * Nothing can be said about {@code file}, not even whether it is there.
     * On Windows that takes both: a folder that cannot be listed hides
     * nothing from somebody who asks for a file in it by name, and a file
     * that says nothing of itself is still told of by its folder.
     */
    public static KeptOut ofLooking(Path file) throws IOException {
        KeptOut out = new KeptOut();
        if (acl(file) != null) {
            out.close(file, null, EnumSet.of(AclEntryPermission.READ_DATA, AclEntryPermission.READ_ATTRIBUTES));
        }
        try {
            return out.closed(file.getParent(), "---------", EnumSet.of(AclEntryPermission.READ_DATA),
                    () -> Files.readAttributes(file, java.nio.file.attribute.BasicFileAttributes.class));
        } catch (IOException | RuntimeException | Error notDone) {
            out.close(); // nobody else holds the first refusal
            throw notDone;
        }
    }

    private interface Try {
        void it() throws IOException;
    }

    private KeptOut closed(Path what, String posix, Set<AclEntryPermission> refused, Try attempt) throws IOException {
        close(what, posix, refused);
        try {
            attempt.it();
        } catch (AccessDeniedException keptOut) {
            return this;
        } catch (IOException | RuntimeException other) {
            close();
            throw other;
        }
        close();
        if (acl(what) == null) {
            throw new TestAbortedException("running as somebody no permission keeps out (root): " + what);
        }
        throw new AssertionError("Windows was told to keep this account out of " + what + " and did not. A program that Git Bash "
                + "starts for an administrator may list every folder, as a backup does: start the tests from PowerShell or cmd.");
    }

    private void close(Path what, String posix, Set<AclEntryPermission> refused) throws IOException {
        AclFileAttributeView acl = acl(what);
        if (acl == null) {
            before.put(what, Files.getPosixFilePermissions(what));
            Files.setPosixFilePermissions(what, PosixFilePermissions.fromString(posix));
            return;
        }
        List<AclEntry> was = acl.getAcl();
        before.put(what, was);
        UserPrincipal me = what.getFileSystem().getUserPrincipalLookupService().lookupPrincipalByName(System.getProperty("user.name"));
        List<AclEntry> now = new ArrayList<>(was);
        now.add(0, AclEntry.newBuilder().setType(AclEntryType.DENY).setPrincipal(me).setPermissions(refused).build());
        acl.setAcl(now);
    }

    /** The list of who may do what, or null where the system keeps permissions instead. */
    private static AclFileAttributeView acl(Path of) {
        return of.getFileSystem().supportedFileAttributeViews().contains("posix") ? null
                : Files.getFileAttributeView(of, AclFileAttributeView.class);
    }

    private static void read(Path what) throws IOException {
        if (Files.isDirectory(what)) {
            try (DirectoryStream<Path> list = Files.newDirectoryStream(what)) {
                list.iterator().hasNext();
            }
        } else {
            Files.newInputStream(what).close();
        }
    }

    /** Lets everybody in again who was let in before, the outermost folder first. */
    @Override
    @SuppressWarnings("unchecked")
    public void close() throws IOException {
        List<Path> outermostFirst = new ArrayList<>(before.keySet());
        java.util.Collections.reverse(outermostFirst);
        IOException failed = null;
        for (Path what : outermostFirst) {
            Object was = before.remove(what);
            AclFileAttributeView acl = acl(what);
            try {
                if (acl == null) {
                    Files.setPosixFilePermissions(what, (Set<PosixFilePermission>) was);
                } else {
                    acl.setAcl((List<AclEntry>) was);
                }
            } catch (IOException one) { // the others are let in all the same
                failed = one;
            }
        }
        if (failed != null) {
            throw failed;
        }
    }
}
