package org.nmox.studio.ui.update;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.security.CodeSigner;
import java.security.cert.Certificate;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.regex.Pattern;
import org.w3c.dom.Element;

/**
 * Whether a module file is one the release published: every file in it is
 * signed by the release's own certificate, and it is the module, at the
 * version, that the catalog promised. The second half keeps an older module,
 * which the release did sign once, from being offered as a new one.
 */
final class ReleaseSignature {

    /** What the signature itself is made of; it cannot sign itself, and nothing of it is installed. */
    private static final Pattern SIGNATURE_FILE = Pattern.compile("META-INF/(MANIFEST\\.MF|[^/]+\\.(SF|RSA|DSA|EC))", Pattern.CASE_INSENSITIVE);
    private static final String ABOUT = "Info/info.xml";
    private static final int ABOUT_LIMIT = 4 * 1024 * 1024;

    private ReleaseSignature() {
    }

    /** The file is not the release's. The message is for the log. */
    static final class NotTheRelease extends Exception {

        private static final long serialVersionUID = 1L;

        NotTheRelease(String why) {
            super(why);
        }

        NotTheRelease(String why, Throwable cause) {
            super(why, cause);
        }
    }

    static void check(Path nbm, Promise promise, Set<Certificate> release) throws NotTheRelease {
        Element about = null;
        try (JarFile jar = new JarFile(nbm.toFile(), true)) {
            Set<String> seen = new HashSet<>();
            for (JarEntry entry : Collections.list(jar.entries())) {
                // two of one name: which of them a reader gets is the reader's choice
                if (!seen.add(entry.getName())) {
                    throw new NotTheRelease("it holds " + entry.getName() + " twice");
                }
            }
            for (JarEntry entry : Collections.list(jar.entries())) {
                String name = entry.getName();
                if (entry.isDirectory() || SIGNATURE_FILE.matcher(name).matches()) {
                    continue;
                }
                byte[] start;
                try (InputStream in = jar.getInputStream(entry)) {
                    // signers are known only once an entry was read to its end
                    start = in.readNBytes(name.equals(ABOUT) ? ABOUT_LIMIT : 0);
                    in.transferTo(java.io.OutputStream.nullOutputStream());
                }
                if (!signedBy(entry.getCodeSigners(), release)) {
                    throw new NotTheRelease(name + (entry.getCodeSigners() == null ? " is not signed" : " is signed by somebody else"));
                }
                if (name.equals(ABOUT)) {
                    about = UpdateCatalog.parse(start).getDocumentElement();
                }
            }
        } catch (IOException | SecurityException broken) {
            throw new NotTheRelease("it cannot be read, or was changed after it was signed", broken);
        }
        if (about == null) {
            throw new NotTheRelease("it does not say which module it is");
        }
        Promise found;
        try {
            found = UpdateCatalog.promise(about);
        } catch (IOException unsaid) {
            throw new NotTheRelease("it does not say which module it is", unsaid);
        }
        if (!found.equals(promise)) {
            throw new NotTheRelease("it is " + found.fragment() + ", and the list said " + promise.fragment());
        }
    }

    private static boolean signedBy(CodeSigner[] signers, Set<Certificate> release) {
        if (signers != null) {
            for (CodeSigner signer : signers) {
                // the signer's own certificate, never one it brought along above it
                if (release.contains(signer.getSignerCertPath().getCertificates().get(0))) {
                    return true;
                }
            }
        }
        return false;
    }
}
