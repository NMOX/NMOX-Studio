package org.nmox.studio.ui.update;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.cert.Certificate;
import java.util.Set;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/** The product's own check of an update, run on the catalog and the modules a release is about to publish. */
public final class AcceptsItsUpdates {

    private AcceptsItsUpdates() {
    }

    public static void main(String[] args) throws Exception {
        Path site = Path.of(args[0]);
        byte[] read = UpdateCatalog.throughTheCheck(Files.readAllBytes(site.resolve("updates.xml")),
                URI.create("https://github.com/NMOX/NMOX-Studio/releases/latest/download/updates.xml"));
        Set<Certificate> release = ReleaseUpdates.certificates(new NmoxTrustedCerts().getKeyStore());
        NodeList modules = UpdateCatalog.parse(read).getElementsByTagName("module");
        int accepted = 0;
        for (int i = 0; i < modules.getLength(); i++) {
            Element module = (Element) modules.item(i);
            Promise promise = UpdateCatalog.promise(module);
            String address = module.getAttribute("distribution");
            address = address.substring(0, address.indexOf('#'));
            Path nbm = site.resolve(address.substring(address.lastIndexOf('/') + 1));
            try {
                ReleaseSignature.check(nbm, promise, release);
                accepted++;
                System.out.println("accepted " + promise.fragment());
            } catch (ReleaseSignature.NotTheRelease no) {
                System.out.println("REFUSED " + promise.fragment() + ": " + no.getMessage());
            }
        }
        System.out.println("accepted " + accepted + " of " + modules.getLength());
        System.exit(accepted == 11 && modules.getLength() == 11 ? 0 : 1);
    }
}
