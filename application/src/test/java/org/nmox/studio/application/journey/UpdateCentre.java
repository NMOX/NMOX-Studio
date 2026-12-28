package org.nmox.studio.application.journey;

import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import java.util.stream.Stream;
import java.util.zip.ZipFile;
import javax.tools.ToolProvider;
import jdk.security.jarsigner.JarSigner;

/**
 * An update centre on this machine that somebody else has got hold of: its
 * catalog is in order, every checksum in it is right, and what it hands out
 * is not the release's. Each of its modules writes a file when its code runs,
 * so whether it ran is read off the disk and not asked of the app.
 */
final class UpdateCentre implements AutoCloseable {

    /** One module on offer. */
    record Offer(String name, String title, Path mark, byte[] nbm) {

        String codeName() {
            return "org.nmox.NMOX.Studio." + name;
        }
    }

    private final Path work;
    private final HttpServer server;
    private final Map<String, byte[]> served = new ConcurrentHashMap<>();
    private final CountDownLatch released = new CountDownLatch(1);
    private volatile String held;
    private final List<String> asked = Collections.synchronizedList(new ArrayList<>());

    UpdateCentre(Path work) throws IOException {
        this.work = Files.createDirectories(work);
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            asked.add(path);
            byte[] answer = served.get(path);
            exchange.sendResponseHeaders(answer == null ? 404 : 200, answer == null ? -1 : answer.length);
            try (OutputStream out = exchange.getResponseBody()) {
                if (answer != null) {
                    if (path.equals(held)) {
                        released.await(60, TimeUnit.SECONDS);
                    }
                    out.write(answer);
                }
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            }
        });
        server.start();
    }

    /** That module's file begins to arrive and stops there, until {@link #release}. */
    void hold(Offer offer) {
        held = "/" + offer.name() + ".nbm";
    }

    void release() {
        released.countDown();
    }

    /** Where its own things are: not something the app kept. */
    Path folder() {
        return work;
    }

    int port() {
        return server.getAddress().getPort();
    }

    /** Whether that module's file was fetched: a refusal before the download would prove another thing. */
    boolean fetched(Offer offer) {
        return asked.contains("/" + offer.name() + ".nbm");
    }

    /**
     * A module that writes {@code mark} when it is loaded, signed with a key made here, or by nobody.
     * @param app the assembled app: its platform is what the module is compiled against
     */
    Offer offer(Path app, String name, String title, boolean signed) throws Exception {
        Path mark = work.resolve(name + ".ran");
        Path source = Files.createDirectories(work.resolve(name).resolve("src/probe/" + name)).resolve("Ran.java");
        Files.writeString(source, """
                package probe.%s;
                public final class Ran extends org.openide.modules.ModuleInstall {
                    @Override public void restored() {
                        try {
                            java.nio.file.Files.writeString(java.nio.file.Path.of("%s"), "ran");
                        } catch (java.io.IOException ex) {
                            throw new java.io.UncheckedIOException(ex);
                        }
                    }
                }
                """.formatted(name, mark.toString().replace("\\", "\\\\")));
        Path classes = Files.createDirectories(work.resolve(name).resolve("classes"));
        List<String> jars;
        try (Stream<Path> lib = Files.list(app.resolve("platform/lib"))) {
            jars = lib.map(Path::toString).filter(j -> j.endsWith(".jar")).toList();
        }
        int compiled = ToolProvider.getSystemJavaCompiler().run(null, null, null, "--release", "21", "-proc:none", "-nowarn",
                "-cp", String.join(java.io.File.pathSeparator, jars), "-d", classes.toString(), source.toString());
        if (compiled != 0) {
            throw new Failed("the module " + name + " did not compile");
        }
        String codeName = "org.nmox.NMOX.Studio." + name;
        String file = codeName.replace('.', '-');
        Manifest manifest = new Manifest();
        Attributes main = manifest.getMainAttributes();
        main.put(Attributes.Name.MANIFEST_VERSION, "1.0");
        main.putValue("OpenIDE-Module", codeName);
        main.putValue("OpenIDE-Module-Name", title);
        main.putValue("OpenIDE-Module-Specification-Version", "99.0");
        main.putValue("OpenIDE-Module-Install", "probe/" + name + "/Ran.class");
        main.putValue("OpenIDE-Module-Module-Dependencies", "org.openide.modules > 7.0");
        byte[] jar = zip(manifest, Map.of("probe/" + name + "/Ran.class",
                Files.readAllBytes(classes.resolve("probe/" + name + "/Ran.class"))));
        String about = """
                <manifest OpenIDE-Module="%s" OpenIDE-Module-Name="%s" OpenIDE-Module-Specification-Version="99.0" \
                OpenIDE-Module-Display-Category="NMOX Studio" OpenIDE-Module-Short-Description="A module nobody released" \
                OpenIDE-Module-Module-Dependencies="org.openide.modules &gt; 7.0"/>""".formatted(codeName, title);
        Manifest plain = new Manifest();
        plain.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        byte[] nbm = zip(plain, Map.of(
                "netbeans/modules/" + file + ".jar", jar,
                "netbeans/config/Modules/" + file + ".xml", """
                <?xml version="1.0" encoding="UTF-8"?>
                <!DOCTYPE module PUBLIC "-//NetBeans//DTD Module Status 1.0//EN" "http://www.netbeans.org/dtds/module-status-1_0.dtd">
                <module name="%s">
                    <param name="autoload">false</param><param name="eager">false</param>
                    <param name="enabled">true</param><param name="jar">modules/%s.jar</param><param name="reloadable">false</param>
                </module>
                """.formatted(codeName, file).getBytes(StandardCharsets.UTF_8),
                "Info/info.xml", """
                <?xml version="1.0" encoding="UTF-8"?>
                <!DOCTYPE module PUBLIC "-//NetBeans//DTD Autoupdate Module Info 2.4//EN" "http://www.netbeans.org/dtds/autoupdate-info-2_4.dtd">
                <module codenamebase="%s" distribution="" downloadsize="0" license="%s" needsrestart="false" releasedate="2026/12/28">
                %s<license name="%s">The licence of %s.</license></module>
                """.formatted(codeName, name, about, name, name).getBytes(StandardCharsets.UTF_8)));
        if (signed) {
            nbm = signed(nbm, name);
        }
        served.put("/" + name + ".nbm", nbm);
        return new Offer(name, title, mark, nbm);
    }

    /** The catalog of these, with the checksum of each as it is served. */
    void publish(List<Offer> offers) throws Exception {
        StringBuilder xml = new StringBuilder("""
                <?xml version="1.0" encoding="UTF-8" ?>
                <!DOCTYPE module_updates PUBLIC "-//NetBeans//DTD Autoupdate Catalog 2.8//EN" "http://www.netbeans.org/dtds/autoupdate-catalog-2_8.dtd">
                <module_updates timestamp="00/00/00/28/12/2026">
                """);
        for (Offer offer : offers) {
            xml.append("""
                    <module codenamebase="%s" distribution="http://127.0.0.1:%d/%s.nbm" downloadsize="%d" license="%s" needsrestart="false" releasedate="2026/12/28">
                    <manifest OpenIDE-Module="%s" OpenIDE-Module-Name="%s" OpenIDE-Module-Specification-Version="99.0" \
                    OpenIDE-Module-Display-Category="NMOX Studio" OpenIDE-Module-Short-Description="A module nobody released" \
                    OpenIDE-Module-Module-Dependencies="org.openide.modules &gt; 7.0"/>
                    <message_digest algorithm="SHA-512" value="%s"/>
                    </module>
                    """.formatted(offer.codeName(), port(), offer.name(), offer.nbm().length, offer.name(), offer.codeName(), offer.title(),
                    HexFormat.of().formatHex(MessageDigest.getInstance("SHA-512").digest(offer.nbm()))));
        }
        for (Offer offer : offers) {
            xml.append("<license name=\"%s\">The licence of %s.</license>\n".formatted(offer.name(), offer.name()));
        }
        xml.append("</module_updates>\n");
        served.put("/updates.xml", xml.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] zip(Manifest manifest, Map<String, byte[]> entries) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (JarOutputStream out = new JarOutputStream(bytes, manifest)) {
            for (Map.Entry<String, byte[]> entry : new java.util.TreeMap<>(entries).entrySet()) {
                out.putNextEntry(new JarEntry(entry.getKey()));
                out.write(entry.getValue());
                out.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    /** With a key of its own, under the release's own alias and name: what a look at the name alone would let through. */
    private byte[] signed(byte[] nbm, String name) throws Exception {
        Path store = work.resolve(name + ".p12");
        String password = "journey-only";
        Process keytool = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "keytool").toString(), "-genkeypair",
                "-keystore", store.toString(), "-storetype", "PKCS12", "-storepass", password, "-alias", "nmox", "-keyalg", "RSA",
                "-keysize", "2048", "-validity", "30", "-dname", "CN=NMOX Studio, O=NMOX, C=US").redirectErrorStream(true).start();
        String said = new String(keytool.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        if (keytool.waitFor() != 0) {
            throw new Failed("no key could be made: " + said);
        }
        KeyStore keys = KeyStore.getInstance(store.toFile(), password.toCharArray());
        KeyStore.PrivateKeyEntry key = (KeyStore.PrivateKeyEntry) keys.getEntry("nmox", new KeyStore.PasswordProtection(password.toCharArray()));
        Path unsigned = work.resolve(name + "-unsigned.nbm");
        Files.write(unsigned, nbm);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipFile zip = new ZipFile(unsigned.toFile())) {
            new JarSigner.Builder(key).signerName("NMOX").build().sign(zip, out);
        }
        return out.toByteArray();
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
