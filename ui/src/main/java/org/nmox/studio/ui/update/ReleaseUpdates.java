package org.nmox.studio.ui.update;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.cert.Certificate;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;
import org.openide.util.URLStreamHandlerRegistration;

/**
 * The address the product's own update centre is read through:
 * {@code nmoxupdate:https://…}. It fetches what the address after the colon
 * names and hands on only what the release published.
 *
 * <p>Why the check sits in the download. The platform's update centre has a
 * flag, {@code trusted}, and ours carried it: with it a module whose checksum
 * agrees with the catalog is installed and its signature is never looked at
 * ({@code InstallSupportImpl.verifyNbm}, RELEASE310), so whoever could replace
 * the release's files could install anything, and no question was asked.
 * Without the flag the platform looks, and then ASKS, with a Continue button;
 * and its command line ({@code --modules --install}, {@code --update-all})
 * installs and runs a stranger's module without asking (measured 2026-12-28).
 * The download is the one place all of those pass through.
 *
 * <p>Two kinds of address. One without a fragment is the catalog: it is read as
 * XML, every {@code distribution} in it is turned into an address of the second
 * kind, and it is written out again. One with a fragment is a module, and the
 * fragment says which module and version the catalog promised. NOTHING of a
 * module reaches the platform before all of it was checked: the platform keeps
 * what it was given when a download breaks off, and uses that file the next
 * time without fetching it again.
 */
@URLStreamHandlerRegistration(protocol = ReleaseUpdates.PROTOCOL)
public final class ReleaseUpdates extends URLStreamHandler {

    static final String PROTOCOL = "nmoxupdate";
    /** The catalog is some 40 kB, the largest module some 10 MB. */
    static final int CATALOG_LIMIT = 8 * 1024 * 1024;
    static final long MODULE_LIMIT = 512L * 1024 * 1024;
    private static final int CONNECT_MS = 20_000;
    private static final int READ_MS = 30_000;
    private static final Logger LOG = Logger.getLogger(ReleaseUpdates.class.getName());

    private final Supplier<Set<Certificate>> release;
    private final Consumer<String> refused;

    public ReleaseUpdates() {
        this(() -> certificates(new NmoxTrustedCerts().getKeyStore()), RefusedUpdate::tell);
    }

    /** @param refused is told the name of a module that was turned away */
    ReleaseUpdates(Supplier<Set<Certificate>> release, Consumer<String> refused) {
        this.release = release;
        this.refused = refused;
    }

    static Set<Certificate> certificates(KeyStore store) {
        Set<Certificate> found = new HashSet<>();
        try {
            for (String alias : Collections.list(store.aliases())) {
                found.add(store.getCertificate(alias));
            }
        } catch (KeyStoreException broken) {
            LOG.log(Level.WARNING, "the release's certificate cannot be read; no update will be accepted", broken);
        }
        return found;
    }

    static final String RELEASE_CATALOG = "https://github.com/NMOX/NMOX-Studio/releases/latest/download/updates.xml";
    private static final String CENTRE = "org/netbeans/modules/autoupdate/org-nmox-studio-update-center";

    /**
     * Somebody who changed the centre's address in the Plugins window and
     * changed it back has the plain one written down as their own choice, and
     * that would go on being used, round this class. Any other address is
     * theirs and stays.
     */
    public static void forgetPlainAddress(Preferences root) {
        try {
            if (root.nodeExists(CENTRE) && RELEASE_CATALOG.equals(root.node(CENTRE).get("url", null))) {
                root.node(CENTRE).remove("url");
            }
        } catch (BackingStoreException unreadable) {
            LOG.log(Level.WARNING, "the update centre's settings cannot be read", unreadable);
        }
    }

    /** What follows the colon is kept as it stands: the default would tidy the address inside it. */
    @Override
    protected void parseURL(URL u, String spec, int start, int limit) {
        int hash = spec.indexOf('#', start);
        String address = spec.substring(start, hash < 0 ? limit : hash);
        setURL(u, PROTOCOL, "", -1, null, null, address, null, hash < 0 ? null : spec.substring(hash + 1));
    }

    @Override
    protected URLConnection openConnection(URL url) throws IOException {
        URI address = address(url.getPath());
        return new Connection(url, address, url.getRef() == null ? null : Promise.read(url.getRef()));
    }

    /** Over TLS, or from this machine: a catalog read over plain http is whatever the network says it is. */
    static URI address(String text) throws IOException {
        URI address;
        try {
            address = new URI(text);
        } catch (URISyntaxException malformed) {
            throw new IOException("not an address: " + text, malformed);
        }
        if (address.getHost() == null || !("https".equalsIgnoreCase(address.getScheme()) || plainlyHere(address))) {
            throw new IOException("updates are fetched over https only, not from " + text);
        }
        return address;
    }

    /** Whether it names this machine, and over plain http. */
    static boolean plainlyHere(URI address) {
        String host = String.valueOf(address.getHost()).toLowerCase(Locale.ROOT);
        return "http".equalsIgnoreCase(address.getScheme())
                && (host.equals("127.0.0.1") || host.equals("localhost") || host.equals("[::1]"));
    }

    /** The connection the platform sees: it connects at once, and does the work when it is first read. */
    private final class Connection extends URLConnection {

        private final URI address;
        private final Promise promise;
        private HttpURLConnection upstream;

        Connection(URL url, URI address, Promise promise) {
            super(url);
            this.address = address;
            this.promise = promise;
        }

        @Override
        public void connect() throws IOException {
            if (connected) {
                return;
            }
            upstream = (HttpURLConnection) address.toURL().openConnection();
            upstream.setConnectTimeout(CONNECT_MS);
            upstream.setReadTimeout(READ_MS);
            upstream.setUseCaches(false);
            int status = upstream.getResponseCode();
            if (status != HttpURLConnection.HTTP_OK) {
                upstream.disconnect();
                throw new IOException("HTTP " + status + " from " + address);
            }
            connected = true;
        }

        @Override
        public long getContentLengthLong() {
            return connected && promise != null ? upstream.getContentLengthLong() : -1;
        }

        @Override
        public int getContentLength() {
            long length = getContentLengthLong();
            return length > Integer.MAX_VALUE ? -1 : (int) length;
        }

        @Override
        public InputStream getInputStream() throws IOException {
            connect();
            return new OnFirstRead(() -> promise == null ? catalog() : module());
        }

        private InputStream catalog() throws IOException {
            byte[] read;
            try (InputStream in = upstream.getInputStream()) {
                read = in.readNBytes(CATALOG_LIMIT + 1);
            }
            if (read.length > CATALOG_LIMIT) {
                throw new IOException("the list of updates is larger than " + CATALOG_LIMIT + " bytes");
            }
            return new ByteArrayInputStream(UpdateCatalog.throughTheCheck(read, address));
        }

        private InputStream module() throws IOException {
            Path kept = Files.createTempFile("nmox-update", ".nbm");
            boolean handedOn = false;
            try {
                try (InputStream in = upstream.getInputStream(); var out = Files.newOutputStream(kept)) {
                    byte[] some = new byte[64 * 1024];
                    long total = 0;
                    for (int n = in.read(some); n >= 0; n = in.read(some)) {
                        total += n;
                        if (total > MODULE_LIMIT) {
                            throw new IOException(promise.codeName() + " is larger than " + MODULE_LIMIT + " bytes");
                        }
                        out.write(some, 0, n);
                    }
                }
                try {
                    ReleaseSignature.check(kept, promise, release.get());
                } catch (ReleaseSignature.NotTheRelease no) {
                    LOG.log(Level.WARNING, "An update was refused: {0} from {1}: {2}",
                            new Object[]{promise.codeName(), address, no.getMessage()});
                    refused.accept(promise.codeName());
                    throw new IOException(RefusedUpdate.sentence(promise.codeName()), no);
                }
                InputStream checked = Files.newInputStream(kept, StandardOpenOption.DELETE_ON_CLOSE);
                handedOn = true;
                return checked;
            } finally {
                if (!handedOn) {
                    Files.deleteIfExists(kept);
                }
            }
        }
    }

    private interface Opening {
        InputStream open() throws IOException;
    }

    /** The platform waits 30 seconds for a stream and as long as it takes for what is in it. */
    private static final class OnFirstRead extends InputStream {

        private final Opening opening;
        private InputStream open;
        private IOException failed;

        OnFirstRead(Opening opening) {
            this.opening = opening;
        }

        private InputStream open() throws IOException {
            if (failed != null) {
                throw failed;
            }
            if (open == null) {
                try {
                    open = opening.open();
                } catch (IOException no) {
                    failed = no;
                    throw no;
                }
            }
            return open;
        }

        @Override
        public int read() throws IOException {
            return open().read();
        }

        @Override
        public int read(byte[] into, int from, int count) throws IOException {
            return open().read(into, from, count);
        }

        @Override
        public void close() throws IOException {
            if (open != null) {
                open.close();
            }
        }
    }
}
