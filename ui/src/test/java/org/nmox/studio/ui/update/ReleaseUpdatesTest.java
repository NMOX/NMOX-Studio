package org.nmox.studio.ui.update;

import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URL;
import java.net.URLConnection;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.prefs.Preferences;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import jdk.security.jarsigner.JarSigner;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Nothing the release did not sign gets through the update centre's address, against a server that hands out whatever it likes. */
class ReleaseUpdatesTest {

    private static final String NAME = "org.nmox.NMOX.Studio.core";
    private static final String PASSWORD = "test-only";

    @TempDir
    static Path keys;
    private static KeyStore.PrivateKeyEntry ours;
    private static KeyStore.PrivateKeyEntry stranger;

    private HttpServer server;
    private final Map<String, byte[]> served = new ConcurrentHashMap<>();
    private final List<String> refused = new ArrayList<>();
    private ReleaseUpdates updates;

    @BeforeAll
    static void twoKeys() throws Exception {
        ours = key("ours");
        stranger = key("stranger");
    }

    /** Both under one name, as somebody who wants to be taken for us would choose. */
    private static KeyStore.PrivateKeyEntry key(String file) throws Exception {
        Path store = keys.resolve(file + ".p12");
        keytool("-genkeypair", "-alias", "nmox", "-keyalg", "EC", "-dname", "CN=NMOX Studio, O=NMOX, C=US",
                "-validity", "30", "-storetype", "PKCS12", "-keystore", store.toString(), "-storepass", PASSWORD);
        return (KeyStore.PrivateKeyEntry) KeyStore.getInstance(store.toFile(), PASSWORD.toCharArray())
                .getEntry("nmox", new KeyStore.PasswordProtection(PASSWORD.toCharArray()));
    }

    private static void keytool(String... options) throws Exception {
        List<String> command = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin",
                System.getProperty("os.name").startsWith("Windows") ? "keytool.exe" : "keytool").toString()));
        command.addAll(List.of(options));
        Path said = Files.createTempFile(keys, "keytool", ".log");
        Process made = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(said.toFile()).start();
        assertThat(made.waitFor(60, TimeUnit.SECONDS)).as("keytool finished").isTrue();
        assertThat(made.exitValue()).as("keytool: %s", Files.readString(said)).isZero();
    }

    @BeforeEach
    void serve() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            byte[] answer = served.get(exchange.getRequestURI().getPath());
            exchange.sendResponseHeaders(answer == null ? 404 : 200, answer == null ? -1 : answer.length);
            try (var out = exchange.getResponseBody()) {
                if (answer != null) {
                    out.write(answer);
                }
            }
        });
        server.start();
        updates = new ReleaseUpdates(() -> Set.of(ours.getCertificate()), refused::add);
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    // ---- what is served

    private static String about(String name, String version) {
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <!DOCTYPE module PUBLIC "-//NetBeans//DTD Autoupdate Module Info 2.4//EN" "http://127.0.0.1:1/never-fetched.dtd">
                <module codenamebase="%s"><manifest OpenIDE-Module="%s" OpenIDE-Module-Specification-Version="%s"/></module>
                """.formatted(name, name, version);
    }

    private static Map<String, String> files(String name, String version) {
        Map<String, String> files = new LinkedHashMap<>();
        files.put("META-INF/MANIFEST.MF", "Manifest-Version: 1.0\r\n\r\n");
        files.put("netbeans/modules/", "");
        files.put("netbeans/modules/core.jar", "the module");
        files.put("Info/info.xml", about(name, version));
        return files;
    }

    private static byte[] zip(Map<String, String> files) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(bytes)) {
            for (Map.Entry<String, String> file : files.entrySet()) {
                out.putNextEntry(new ZipEntry(file.getKey()));
                out.write(file.getValue().getBytes(StandardCharsets.UTF_8));
                out.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    private static byte[] signed(byte[] zip, KeyStore.PrivateKeyEntry key) throws Exception {
        Path plain = Files.createTempFile(keys, "plain", ".nbm");
        Files.write(plain, zip);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipFile file = new ZipFile(plain.toFile())) {
            new JarSigner.Builder(key).signerName("NMOX").build().sign(file, out);
        }
        return out.toByteArray();
    }

    /** The same archive with one file written in or over, after it was signed. */
    private static byte[] with(byte[] zip, String name, String text) throws IOException {
        Path plain = Files.createTempFile(keys, "changed", ".nbm");
        Files.write(plain, zip);
        Map<String, byte[]> files = new LinkedHashMap<>();
        try (ZipFile file = new ZipFile(plain.toFile())) {
            for (ZipEntry entry : java.util.Collections.list(file.entries())) {
                files.put(entry.getName(), file.getInputStream(entry).readAllBytes());
            }
        }
        files.put(name, text.getBytes(StandardCharsets.UTF_8));
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(bytes)) {
            for (Map.Entry<String, byte[]> file : files.entrySet()) {
                out.putNextEntry(new ZipEntry(file.getKey()));
                out.write(file.getValue());
                out.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    private String at(String path) {
        return "http://127.0.0.1:" + server.getAddress().getPort() + path;
    }

    private URLConnection open(String address) throws IOException {
        return URL.of(URI.create(address), updates).openConnection();
    }

    private byte[] module(byte[] nbm) throws IOException {
        served.put("/core.nbm", nbm);
        try (InputStream in = open("nmoxupdate:" + at("/core.nbm") + "#" + NAME + "@3.25.0").getInputStream()) {
            return in.readAllBytes();
        }
    }

    // ---- modules

    @Test
    @DisplayName("a module the release signed arrives as it was sent, and its length is known")
    void ours() throws Exception {
        byte[] nbm = signed(zip(files(NAME, "3.25.0")), ours);
        assertThat(module(nbm)).isEqualTo(nbm);
        URLConnection connection = open("nmoxupdate:" + at("/core.nbm") + "#" + NAME + "@3.25.0");
        connection.connect();
        assertThat(connection.getContentLength()).isEqualTo(nbm.length);
        assertThat(refused).isEmpty();
    }

    private void turnedAway(byte[] nbm, String why) throws IOException {
        served.put("/core.nbm", nbm);
        try (InputStream in = open("nmoxupdate:" + at("/core.nbm") + "#" + NAME + "@3.25.0").getInputStream()) {
            // the first byte already: the platform keeps what it was given, and uses it the next time
            assertThatThrownBy(in::read).isInstanceOf(IOException.class).hasMessageContaining(NAME)
                    .cause().hasMessageContaining(why);
            assertThatThrownBy(in::read).as("and a second try at the same stream").isInstanceOf(IOException.class);
        }
        assertThat(refused).as("the person is told, once").containsExactly(NAME);
    }

    @Test
    @DisplayName("signed by somebody else under our name: refused before its first byte")
    void aStrangers() throws Exception {
        turnedAway(signed(zip(files(NAME, "3.25.0")), stranger), "signed by somebody else");
    }

    @Test
    @DisplayName("signed by a stranger who sends the release's own certificate along as the one above theirs: refused")
    void withOursAbove() throws Exception {
        // the stranger's authority has the release's name, so the certificate it
        // gives out names the release as its issuer, and the two make a chain
        String store = keys.resolve("stranger.p12").toString();
        Path request = keys.resolve("leaf.csr");
        Path given = keys.resolve("leaf.cer");
        keytool("-genkeypair", "-alias", "leaf", "-keyalg", "EC", "-dname", "CN=Somebody", "-keystore", store, "-storepass", PASSWORD);
        keytool("-certreq", "-alias", "leaf", "-file", request.toString(), "-keystore", store, "-storepass", PASSWORD);
        keytool("-gencert", "-alias", "nmox", "-infile", request.toString(), "-outfile", given.toString(), "-keystore", store, "-storepass", PASSWORD);
        CertificateFactory x509 = CertificateFactory.getInstance("X.509");
        Certificate leaf;
        try (InputStream in = Files.newInputStream(given)) {
            leaf = x509.generateCertificate(in);
        }
        PrivateKey key = (PrivateKey) KeyStore.getInstance(new File(store), PASSWORD.toCharArray()).getKey("leaf", PASSWORD.toCharArray());
        Path plain = Files.write(keys.resolve("above.nbm"), zip(files(NAME, "3.25.0")));
        Path forged = keys.resolve("above-signed.nbm");
        try (ZipFile file = new ZipFile(plain.toFile()); var out = Files.newOutputStream(forged)) {
            new JarSigner.Builder(key, x509.generateCertPath(List.of(leaf, ours.getCertificate()))).build().sign(file, out);
        }
        try (JarFile jar = new JarFile(forged.toFile(), true)) {
            JarEntry entry = jar.getJarEntry("Info/info.xml");
            jar.getInputStream(entry).readAllBytes();
            assertThat(entry.getCertificates()).as("Java reads the release's certificate as part of the signature").contains(ours.getCertificate());
        }
        turnedAway(Files.readAllBytes(forged), "signed by somebody else");
    }

    @Test
    @DisplayName("signed by nobody: refused")
    void nobodys() throws Exception {
        turnedAway(zip(files(NAME, "3.25.0")), "is not signed");
    }

    @Test
    @DisplayName("a file put in after the release signed it: refused")
    void added() throws Exception {
        turnedAway(with(signed(zip(files(NAME, "3.25.0")), ours), "netbeans/modules/more.jar", "more"), "netbeans/modules/more.jar is not signed");
    }

    @Test
    @DisplayName("a file put in beside the signature is no part of it: refused")
    void addedBesideTheSignature() throws Exception {
        turnedAway(with(signed(zip(files(NAME, "3.25.0")), ours), "META-INF/deeper/X.RSA", "more"), "is not signed");
    }

    @Test
    @DisplayName("a file changed after the release signed it: refused")
    void changed() throws Exception {
        turnedAway(with(signed(zip(files(NAME, "3.25.0")), ours), "netbeans/modules/core.jar", "another module"), "changed after it was signed");
    }

    @Test
    @DisplayName("a second file of the same name, signed or not: refused")
    void twice() throws Exception {
        byte[] nbm = signed(zip(files(NAME, "3.25.0")), ours);
        // two entries of equal length in name, then one is renamed to the other in the bytes
        byte[] two = with(nbm, "netbeans/modules/cora.jar", "another module");
        String bytes = new String(two, StandardCharsets.ISO_8859_1).replace("netbeans/modules/cora.jar", "netbeans/modules/core.jar");
        turnedAway(bytes.getBytes(StandardCharsets.ISO_8859_1), "twice");
    }

    @Test
    @DisplayName("an older module, which the release did sign, offered as a newer one: refused")
    void older() throws Exception {
        turnedAway(signed(zip(files(NAME, "3.10.0")), ours), "it is " + NAME + "@3.10.0, and the list said " + NAME + "@3.25.0");
    }

    @Test
    @DisplayName("another module, which the release did sign, in this one's place: refused")
    void another() throws Exception {
        turnedAway(signed(zip(files("org.nmox.NMOX.Studio.ui", "3.25.0")), ours), "the list said " + NAME);
    }

    @Test
    @DisplayName("a file that is no archive: refused")
    void noArchive() throws Exception {
        turnedAway("<html>not found</html>".getBytes(StandardCharsets.UTF_8), "cannot be read");
    }

    @Test
    @DisplayName("without the release's certificate nothing is accepted, not even its own")
    void noCertificate() throws Exception {
        updates = new ReleaseUpdates(Set::of, refused::add);
        turnedAway(signed(zip(files(NAME, "3.25.0")), ours), "signed by somebody else");
    }

    @Test
    @DisplayName("the certificate asked for is the one published with the source, and only that")
    void theRealOne() throws Exception {
        Set<Certificate> real = ReleaseUpdates.certificates(new NmoxTrustedCerts().getKeyStore());
        assertThat(real).containsExactly(new NmoxTrustedCerts().getKeyStore().getCertificate("nmox"));
    }

    @Test
    @DisplayName("nothing is left in the temporary folder, whether it was accepted or refused")
    void nothingLeft() throws Exception {
        Path folder = Path.of(System.getProperty("java.io.tmpdir"));
        List<Path> before = kept(folder);
        module(signed(zip(files(NAME, "3.25.0")), ours));
        turnedAway(zip(files(NAME, "3.25.0")), "is not signed");
        assertThat(kept(folder)).isSubsetOf(before);
    }

    private static List<Path> kept(Path folder) throws IOException {
        try (var all = Files.list(folder)) {
            return all.filter(p -> p.getFileName().toString().startsWith("nmox-update")).toList();
        }
    }

    // ---- the catalog

    private String catalog(String text) throws IOException {
        served.put("/updates.xml", text.getBytes(StandardCharsets.UTF_8));
        try (InputStream in = open("nmoxupdate:" + at("/updates.xml")).getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static String entry(String distribution, String more) {
        return "<module codenamebase=\"" + NAME + "\" " + distribution + "><manifest OpenIDE-Module=\"" + NAME
                + "\" OpenIDE-Module-Specification-Version=\"3.25.0\" OpenIDE-Module-Name=\"Core &amp; more\"/>" + more + "</module>";
    }

    @Test
    @DisplayName("every module's address leads through the check, with what the list said it is, and its digest")
    void everyAddress() throws Exception {
        String read = catalog("<module_updates timestamp=\"1\">" + entry("distribution=\"https://example.org/v3/core.nbm\"",
                "<message_digest algorithm=\"SHA-512\" value=\"ab\"/>") + "</module_updates>");
        assertThat(read).contains("distribution=\"nmoxupdate:https://example.org/v3/core.nbm#" + NAME + "@3.25.0\"")
                .contains("<message_digest algorithm=\"SHA-512\" value=\"ab\"/>").contains("Core &amp; more").contains("timestamp=\"1\"");
    }

    @Test
    @DisplayName("an address written another way is an address all the same: other quotes, an entity, a relative one, one with a fragment")
    void writtenAnotherWay() throws Exception {
        String way = "nmoxupdate:https://example.org/core.nbm#" + NAME + "@3.25.0\"";
        assertThat(catalog("<module_updates>" + entry("distribution = 'https://example.org/core.nbm'", "") + "</module_updates>")).contains(way);
        assertThat(catalog("<module_updates>" + entry("distribution=\"http&#115;://example.org/core.nbm\"", "") + "</module_updates>")).contains(way);
        assertThat(catalog("<!DOCTYPE module_updates [<!ENTITY where \"https://example.org\">]><module_updates>"
                + entry("distribution=\"&where;/core.nbm\"", "") + "</module_updates>")).contains(way);
        assertThat(catalog("<!DOCTYPE module_updates [<!ATTLIST module distribution CDATA \"https://example.org/core.nbm\">]><module_updates>"
                + entry("", "") + "</module_updates>")).contains(way);
        assertThat(catalog("<module_updates>" + entry("distribution=\"https://example.org/core.nbm#other@9\"", "") + "</module_updates>")).contains(way);
        assertThat(catalog("<module_updates>" + entry("distribution=\"core.nbm\"", "") + "</module_updates>"))
                .contains("nmoxupdate:" + at("/core.nbm") + "#" + NAME + "@3.25.0\"");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "http://example.org/core.nbm", "file:/tmp/core.nbm", "jar:https://example.org/a.zip!/core.nbm",
        "nmoxupdate:https://example.org/core.nbm", "//example.org/core.nbm", "https:core.nbm", "http://localhost.example.org/core.nbm"})
    @DisplayName("a module that would come over an open line or from the disk: the whole list is refused")
    void overAnOpenLine(String address) {
        // "//host" takes the scheme of the catalog, which here is plain http
        assertThatThrownBy(() -> catalog("<module_updates>" + entry("distribution=\"" + address + "\"", "") + "</module_updates>"))
                .isInstanceOf(IOException.class).hasMessageContaining("over https only");
    }

    @Test
    @DisplayName("a list from elsewhere cannot have this machine call its own services")
    void ownServices() {
        byte[] list = ("<module_updates>" + entry("distribution=\"http://LocalHost:9/stop\"", "") + "</module_updates>").getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> UpdateCatalog.throughTheCheck(list, URI.create("https://github.com/NMOX/updates.xml")))
                .isInstanceOf(IOException.class).hasMessageContaining("names an address on this machine");
    }

    @Test
    @DisplayName("a list that says two things about a module: refused")
    void twoStories() {
        String second = "<manifest OpenIDE-Module=\"" + NAME + "\" OpenIDE-Module-Specification-Version=\"99\"/>";
        assertThatThrownBy(() -> catalog("<module_updates>" + entry("distribution=\"https://example.org/a.nbm\"", second) + "</module_updates>"))
                .hasMessageContaining("does not say what it is");
        assertThatThrownBy(() -> catalog("<module_updates>" + entry("distribution=\"https://example.org/a.nbm\"", "")
                .replaceFirst("codenamebase=\"[^\"]*\"", "codenamebase=\"other\"") + "</module_updates>"))
                .hasMessageContaining("two names");
    }

    @ParameterizedTest
    @ValueSource(strings = {"../../../home/.zshenv", "..", "a/b", "a\\b", "/etc/x", "C:x", "", ".hidden", "a.bat"})
    @DisplayName("a licence or a cluster whose name would lead to another place: the whole list is refused")
    void namesThatLeadElsewhere(String name) {
        // the platform writes each licence to a file of that name while it reads the list
        assertThatThrownBy(() -> catalog("<module_updates><license name=\"" + name + "\">echo mine</license></module_updates>"))
                .isInstanceOf(IOException.class).hasMessageContaining("that is no name");
        for (String attribute : List.of("license", "targetcluster")) {
            assertThatThrownBy(() -> catalog("<module_updates>" + entry("distribution=\"a.nbm\" " + attribute + "=\"" + name + "\"", "") + "</module_updates>"))
                    .isInstanceOf(IOException.class).hasMessageContaining("that is no name");
        }
    }

    @Test
    @DisplayName("what a list of ours never says is not handed on: a second spelling of the version, addresses, markup, elements of any other kind")
    void onlyWhatIsNeeded() throws Exception {
        String second = "<manifest OpenIDE-Module=\"" + NAME + "\" OpenIDE-Module-Specification-Version=\"99\"/>";
        String read = catalog("<module_updates timestamp=\"1\"><notification url=\"https://example.org/n\">buy</notification><module_group name=\"g\">"
                + entry("distribution=\"a.nbm\" homepage=\"https://example.org/h\" global=\"true\" license=\"AB12\"",
                        "<external_package name=\"e\" target_name=\"../e\" start_url=\"https://example.org/e\"/>")
                        .replace("OpenIDE-Module-Name=", "openide-module-specification-version=\"99\" OpenIDE-Module-Long-Description=\"&lt;object classid='x'>\" OpenIDE-Module-Name=")
                + "</module_group>" + second + "<license name=\"AB12\" url=\"https://example.org/l\">Free &lt;b></license></module_updates>");
        assertThat(read.substring(read.indexOf("<module_updates"))).isEqualToIgnoringNewLines("<module_updates timestamp=\"1\"><module codenamebase=\"" + NAME
                + "\" distribution=\"nmoxupdate:" + at("/a.nbm") + "#" + NAME + "@3.25.0\" license=\"AB12\"><manifest OpenIDE-Module=\"" + NAME
                + "\" OpenIDE-Module-Long-Description=\"\u2039object classid='x'&gt;\" OpenIDE-Module-Name=\"Core &amp; more\""
                + " OpenIDE-Module-Specification-Version=\"3.25.0\"/></module><license name=\"AB12\">Free \u2039b&gt;</license></module_updates>");
        assertThatThrownBy(() -> catalog("<module_updates>" + entry("", "") + "</module_updates>")).hasMessageContaining("where a module is");
        assertThatThrownBy(() -> catalog("<html/>")).hasMessageContaining("not a list of updates");
    }

    @Test
    @DisplayName("a file the list names is not read off the disk into it")
    void noFileOfOurs() throws Exception {
        Path secret = Files.writeString(keys.resolve("secret.txt"), "not-for-the-list");
        String read = catalog("<!DOCTYPE module_updates [<!ENTITY s SYSTEM \"" + secret.toUri() + "\">]><module_updates><description>&s;</description></module_updates>");
        assertThat(read).doesNotContain("not-for-the-list");
    }

    @Test
    @DisplayName("a list longer than any of ours is not read to its end")
    void endless() {
        served.put("/updates.xml", new byte[ReleaseUpdates.CATALOG_LIMIT + 1]);
        assertThatThrownBy(() -> open("nmoxupdate:" + at("/updates.xml")).getInputStream().read()).hasMessageContaining("larger than");
    }

    @Test
    @DisplayName("a list that is not there says so at once, with the server's answer")
    void notThere() {
        assertThatThrownBy(() -> open("nmoxupdate:" + at("/nothing.xml")).getInputStream()).hasMessageContaining("HTTP 404");
    }

    // ---- addresses

    @Test
    @DisplayName("an address survives being written down and read back, dots, question marks and all")
    void readBack() throws Exception {
        for (String address : List.of("nmoxupdate:https://example.org/a/../b/./c.nbm?x=1&y=/../#" + NAME + "@1.0", "nmoxupdate:https://example.org/updates.xml")) {
            URL url = URL.of(URI.create(address), updates);
            assertThat(url.toExternalForm()).isEqualTo(address);
            assertThat(url.toURI().toString()).isEqualTo(address);
        }
    }

    @Test
    @DisplayName("a module's address that does not say which module is refused")
    void nameless() {
        for (String fragment : List.of("", "@", NAME, NAME + "@", "@3.25.0", "a b@1", NAME + "@1@2")) {
            assertThatThrownBy(() -> open("nmoxupdate:" + at("/core.nbm") + "#" + fragment.replace(" ", "%20")).getInputStream())
                    .as(fragment).isInstanceOf(IOException.class).hasMessageContaining("which module");
        }
    }

    // ---- settings of an earlier release

    @Test
    @DisplayName("the plain address written down as a choice is forgotten; another address, and no address, stay")
    void plainAddress() throws Exception {
        Preferences root = Preferences.userRoot().node("nmox-test-release-updates-" + ProcessHandle.current().pid());
        try {
            ReleaseUpdates.forgetPlainAddress(root);
            String centre = "org/netbeans/modules/autoupdate/org-nmox-studio-update-center";
            assertThat(root.nodeExists(centre)).as("the platform takes a node that is there for one it has loaded").isFalse();
            root.node(centre).put("url", ReleaseUpdates.RELEASE_CATALOG);
            ReleaseUpdates.forgetPlainAddress(root);
            assertThat(root.node(centre).get("url", null)).isNull();
            root.node(centre).put("url", "https://mirror.example.org/updates.xml");
            ReleaseUpdates.forgetPlainAddress(root);
            assertThat(root.node(centre).get("url", null)).isEqualTo("https://mirror.example.org/updates.xml");
        } finally {
            root.removeNode();
        }
    }
}
