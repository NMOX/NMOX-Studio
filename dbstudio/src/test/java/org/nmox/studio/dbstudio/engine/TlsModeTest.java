package org.nmox.studio.dbstudio.engine;

import com.mongodb.ConnectionString;
import com.mongodb.MongoClientSettings;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsParameters;
import com.sun.net.httpserver.HttpsServer;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.cert.X509Certificate;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509ExtendedTrustManager;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.nmox.studio.core.util.Threads;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.nmox.studio.dbstudio.model.DbEngine;
import org.postgresql.jdbc.SslMode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/**
 * What {@link TlsMode} says of each engine is what the bundled driver does
 * with the address DB Studio gives it (ledger 142). PostgreSQL, MySQL and
 * MariaDB are measured against servers of the test's own that speak the
 * first packets of the protocol, and CouchDB against an HTTPS server; no
 * real server is needed to see which way the driver goes. All of them show
 * one certificate, which nobody vouches for and which is made out to
 * another name.
 */
class TlsModeTest {

    private static final int SSL_REQUEST = 80877103;
    private static final int STARTUP = 196608; // protocol 3.0
    private static final char[] PASSWORD = "changeit".toCharArray();

    @TempDir
    static Path keys;

    private static SSLContext selfSigned;
    private static byte[] certificate;

    /** Made here by this JDK's keytool, as {@code RedirectOverTlsTest} does. Nobody trusts it. */
    @BeforeAll
    static void aCertificateNobodyTrusts() throws Exception {
        Path store = keys.resolve("test.p12");
        boolean windows = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("win");
        Process made = new ProcessBuilder(
                Path.of(System.getProperty("java.home"), "bin", windows ? "keytool.exe" : "keytool").toString(),
                "-genkeypair", "-alias", "test", "-keyalg", "EC", "-groupname", "secp256r1", "-validity", "2",
                "-dname", "CN=somebody.else.example", "-storetype", "PKCS12", "-keystore", store.toString(),
                "-storepass", new String(PASSWORD), "-keypass", new String(PASSWORD))
                .redirectErrorStream(true).redirectOutput(keys.resolve("keytool.log").toFile()).start();
        assertThat(made.waitFor(60, TimeUnit.SECONDS)).as("keytool finished").isTrue();
        assertThat(made.exitValue()).as("keytool: %s", Files.readString(keys.resolve("keytool.log"))).isZero();
        KeyStore ks = KeyStore.getInstance("PKCS12");
        try (InputStream in = Files.newInputStream(store)) {
            ks.load(in, PASSWORD);
        }
        KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        kmf.init(ks, PASSWORD);
        certificate = ks.getCertificate("test").getEncoded();
        selfSigned = SSLContext.getInstance("TLS");
        selfSigned.init(kmf.getKeyManagers(), null, null);
    }

    private static ConnectionSpec spec(DbEngine engine, int port, boolean secure) {
        return new ConnectionSpec("id", "t", engine, "127.0.0.1", port, "db", "somebody", "x.sqlite", secure);
    }

    @Test
    @DisplayName("each engine's address carries the mode that is said, read back by the driver itself")
    void whatIsSaidIsWhatTheDriverReads() throws Exception {
        for (boolean box : new boolean[]{false, true}) {
            for (DbEngine engine : new DbEngine[]{DbEngine.MYSQL, DbEngine.MARIADB}) {
                ConnectionSpec spec = spec(engine, 3306, box);
                assertThat(org.mariadb.jdbc.Configuration.parse(DbClient.connectionUrl(spec)).sslMode())
                        .isEqualTo(TlsMode.of(spec) == TlsMode.PROVEN
                                ? org.mariadb.jdbc.export.SslMode.VERIFY_FULL : org.mariadb.jdbc.export.SslMode.DISABLE);
                assertThat(TlsMode.of(spec)).isEqualTo(box ? TlsMode.PROVEN : TlsMode.NONE);
            }
            ConnectionSpec couch = spec(DbEngine.COUCHDB, 5984, box);
            assertThat(TlsMode.of(couch)).isEqualTo(box ? TlsMode.VERIFIED : TlsMode.NONE);
            assertThat(new CouchBackend(couch, null).baseUrl()).startsWith(box ? "https://" : "http://");

            ConnectionSpec postgres = spec(DbEngine.POSTGRES, 5432, box);
            assertThat(TlsMode.of(postgres)).isEqualTo(TlsMode.IF_OFFERED);
            assertThat(SslMode.of(org.postgresql.Driver.parseURL(DbClient.connectionUrl(postgres), new Properties())))
                    .isEqualTo(SslMode.PREFER);

            assertThat(TlsMode.of(spec(DbEngine.MONGODB, 27017, box))).isEqualTo(TlsMode.NONE);
            assertThat(TlsMode.of(spec(DbEngine.SQLITE, -1, box))).isEqualTo(TlsMode.NO_NETWORK);
        }
        assertThat(MongoClientSettings.builder()
                .applyConnectionString(new ConnectionString(MongoBackend.connectionString("u", PASSWORD, "h", 27017)))
                .build().getSslSettings().isEnabled()).isFalse();
    }

    @Test
    @DisplayName("PostgreSQL asks for TLS first, and logs in in the clear where the server says it has none")
    void inTheClearWhereNoneIsOffered() throws Exception {
        try (FakePostgres server = new FakePostgres(false)) {
            SQLException end = connect(server);
            assertThat(end.getSQLState()).isEqualTo("28P01");
            assertThat(server.heard).containsExactly("asks for TLS", "logs in, clear: somebody");
        }
    }

    @Test
    @DisplayName("PostgreSQL takes a certificate nobody vouches for, and after a refused encrypted login tries once more in the clear")
    void anyCertificateAndBackToTheClear() throws Exception {
        try (FakePostgres server = new FakePostgres(true)) {
            SQLException end = connect(server);
            assertThat(server.heard).containsExactly("asks for TLS", "logs in, encrypted: somebody", "logs in, clear: somebody");
            assertThat(end.getSQLState()).as("the first refusal is the one that is shown").isEqualTo("28000");
        }
    }

    @ParameterizedTest
    @EnumSource(value = DbEngine.class, names = {"MYSQL", "MARIADB"})
    @DisplayName("MySQL and MariaDB send the login to a server whose certificate nobody vouches for, and only then refuse it")
    void theLoginIsSentFirst(DbEngine engine) throws Exception {
        try (FakeMariaDb server = new FakeMariaDb(false)) {
            assertThat(connect(engine, server)).as("refused").isNotNull();
            assertThat(server.heard).containsExactly("asks for TLS", "logs in: somebody, the answer to the password is right");
        }
    }

    @Test
    @DisplayName("MariaDB's connection is made with that certificate where the server proves that it knows the password")
    void theProofOfThePasswordIsEnough() throws Exception {
        try (FakeMariaDb server = new FakeMariaDb(true)) {
            connect(DbEngine.MARIADB, server);
            assertThat(server.heard).startsWith("asks for TLS", "logs in: somebody, the answer to the password is right")
                    .hasSizeGreaterThan(2);
            assertThat(server.heard.get(2)).as("the driver took the connection and works on it").startsWith("command");
        }
    }

    /** What {@code test()} says, with the box ticked. */
    private static String connect(DbEngine engine, FakeMariaDb server) {
        ConnectionSpec spec = spec(engine, server.socket.getLocalPort(), true);
        assertThat(TlsMode.of(spec)).isEqualTo(TlsMode.PROVEN);
        return new DbClient(spec, PASSWORD).test();
    }

    @Test
    @DisplayName("CouchDB sends neither a request nor the password to a server whose certificate nobody vouches for")
    void couchChecksFirst() throws Exception {
        List<String> heard = new CopyOnWriteArrayList<>();
        AtomicInteger dialled = new AtomicInteger();
        HttpsServer server = HttpsServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setHttpsConfigurator(new HttpsConfigurator(selfSigned) {
            @Override
            public void configure(HttpsParameters parameters) {
                dialled.incrementAndGet();
                super.configure(parameters);
            }
        });
        server.createContext("/", exchange -> {
            heard.add(exchange.getRequestURI() + " " + exchange.getRequestHeaders().get("Authorization"));
            byte[] welcome = "{\"couchdb\":\"Welcome\",\"version\":\"3.4\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, welcome.length);
            exchange.getResponseBody().write(welcome);
            exchange.close();
        });
        server.start();
        try {
            ConnectionSpec spec = spec(DbEngine.COUCHDB, server.getAddress().getPort(), true);
            assertThat(TlsMode.of(spec)).isEqualTo(TlsMode.VERIFIED);
            assertThat(new CouchBackend(spec, PASSWORD).test()).as("refused").isNotNull();
            assertThat(dialled.get()).as("the server was reached").isPositive();
            assertThat(heard).isEmpty();

            HttpRequest request = HttpRequest.newBuilder(URI.create("https://localhost:" + server.getAddress().getPort()))
                    .header("Authorization", "Basic x").build();
            try (HttpClient trusting = HttpClient.newBuilder().sslContext(trustingAnybody()).build()) {
                trusting.send(request, HttpResponse.BodyHandlers.discarding());
            }
            assertThat(heard).as("the control: a client that checks nothing is heard").containsExactly("/ [Basic x]");
        } finally {
            server.stop(0);
        }
    }

    private static SQLException connect(FakePostgres server) throws Exception {
        Class.forName(DbEngine.POSTGRES.driverClass());
        Properties login = new Properties();
        login.setProperty("user", "somebody");
        login.setProperty("password", "x");
        return catchThrowableOfType(SQLException.class, () -> DriverManager.getConnection(
                DbClient.connectionUrl(spec(DbEngine.POSTGRES, server.port(), false)), login).close());
    }

    /** A context that takes any certificate, and any name on it. For the control alone. */
    private static SSLContext trustingAnybody() throws Exception {
        SSLContext any = SSLContext.getInstance("TLS");
        any.init(null, new TrustManager[]{new X509ExtendedTrustManager() {
            @Override
            public void checkClientTrusted(X509Certificate[] chain, String type, Socket socket) {
            }

            @Override
            public void checkServerTrusted(X509Certificate[] chain, String type, Socket socket) {
            }

            @Override
            public void checkClientTrusted(X509Certificate[] chain, String type, SSLEngine engine) {
            }

            @Override
            public void checkServerTrusted(X509Certificate[] chain, String type, SSLEngine engine) {
            }

            @Override
            public void checkClientTrusted(X509Certificate[] chain, String type) {
            }

            @Override
            public void checkServerTrusted(X509Certificate[] chain, String type) {
            }

            @Override
            public X509Certificate[] getAcceptedIssuers() {
                return new X509Certificate[0];
            }
        }}, null);
        return any;
    }

    /**
     * The first packets of a MariaDB server: a greeting, TLS, the login and
     * an OK. One that knows the password proves it as MariaDB 11.4 does,
     * with a hash over the password's own, the seed and its certificate.
     */
    private static final class FakeMariaDb implements AutoCloseable {

        private static final byte[] SEED = "abcdefghijklmnopqrst".getBytes(StandardCharsets.US_ASCII);
        /** Protocol 4.1, a database in the login, TLS, transactions, 4.1 passwords, a plugin's name, a length before the answer, OK for EOF. */
        private static final int CAPABILITIES = 1 | 8 | 512 | 2048 | 8192 | 32768 | (1 << 19) | (1 << 21) | (1 << 24);

        final List<String> heard = new CopyOnWriteArrayList<>();
        final ServerSocket socket = new ServerSocket(0, 5, InetAddress.getLoopbackAddress());
        private final boolean knowsThePassword;

        FakeMariaDb(boolean knowsThePassword) throws IOException {
            this.knowsThePassword = knowsThePassword;
            Threads.daemon(this::serve, "fake-mariadb").start();
        }

        private void serve() {
            while (!socket.isClosed()) {
                try (Socket client = socket.accept()) {
                    client.setSoTimeout(10_000);
                    talk(client);
                } catch (IOException | GeneralSecurityException ended) {
                    // the driver hung up, or the test closed the server
                }
            }
        }

        private void talk(Socket client) throws IOException, GeneralSecurityException {
            ByteArrayOutputStream greeting = new ByteArrayOutputStream();
            greeting.write(10);
            greeting.writeBytes("11.4.2-MariaDB\0".getBytes(StandardCharsets.US_ASCII));
            greeting.writeBytes(new byte[]{1, 0, 0, 0});
            greeting.write(SEED, 0, 8);
            greeting.writeBytes(new byte[]{0, (byte) CAPABILITIES, (byte) (CAPABILITIES >> 8), 45, 2, 0,
                (byte) (CAPABILITIES >> 16), (byte) (CAPABILITIES >> 24), 21});
            greeting.writeBytes(new byte[10]);
            greeting.write(SEED, 8, 12);
            greeting.writeBytes("\0mysql_native_password\0".getBytes(StandardCharsets.US_ASCII));
            send(client.getOutputStream(), 0, greeting.toByteArray());
            read(client.getInputStream());
            heard.add("asks for TLS");
            try (SSLSocket tls = (SSLSocket) selfSigned.getSocketFactory().createSocket(client, null, 0, true)) {
                tls.setUseClientMode(false);
                byte[] login = read(tls.getInputStream());
                int end = 32;
                while (login[end] != 0) {
                    end++;
                }
                boolean right = Arrays.equals(Arrays.copyOfRange(login, end + 2, end + 22), answer());
                heard.add("logs in: " + new String(login, 32, end - 32, StandardCharsets.UTF_8)
                        + ", the answer to the password is " + (right ? "right" : "wrong"));
                ByteArrayOutputStream ok = new ByteArrayOutputStream();
                ok.writeBytes(new byte[]{0, 0, 0, 2, 0, 0, 0});
                if (knowsThePassword) {
                    MessageDigest all = MessageDigest.getInstance("SHA-256");
                    all.update(sha1(sha1(password())));
                    all.update(SEED);
                    all.update(MessageDigest.getInstance("SHA-256").digest(certificate));
                    byte[] proof = HexFormat.of().withUpperCase().formatHex(all.digest()).getBytes(StandardCharsets.US_ASCII);
                    ok.write(proof.length + 1);
                    ok.write(1);
                    ok.writeBytes(proof);
                }
                send(tls.getOutputStream(), 3, ok.toByteArray());
                byte[] next = read(tls.getInputStream());
                heard.add("command " + next[0]);
            }
        }

        private static byte[] password() {
            return new String(PASSWORD).getBytes(StandardCharsets.UTF_8);
        }

        /** What mysql_native_password answers to the seed. */
        private static byte[] answer() throws GeneralSecurityException {
            byte[] once = sha1(password());
            MessageDigest d = MessageDigest.getInstance("SHA-1");
            d.update(SEED);
            d.update(sha1(once));
            byte[] out = d.digest();
            for (int i = 0; i < out.length; i++) {
                out[i] ^= once[i];
            }
            return out;
        }

        private static byte[] sha1(byte[] in) throws GeneralSecurityException {
            return MessageDigest.getInstance("SHA-1").digest(in);
        }

        private static byte[] read(InputStream in) throws IOException {
            byte[] head = in.readNBytes(4);
            if (head.length < 4) {
                throw new EOFException("hung up");
            }
            return in.readNBytes((head[0] & 255) | (head[1] & 255) << 8 | (head[2] & 255) << 16);
        }

        private static void send(OutputStream out, int number, byte[] body) throws IOException {
            byte[] all = new byte[body.length + 4];
            all[0] = (byte) body.length;
            all[1] = (byte) (body.length >> 8);
            all[3] = (byte) number;
            System.arraycopy(body, 0, all, 4, body.length);
            out.write(all);
            out.flush();
        }

        @Override
        public void close() throws IOException {
            socket.close();
        }
    }

    /**
     * The first packets of a PostgreSQL server: the answer to "do you have
     * TLS", and a refusal of every login, 28000 where it came encrypted and
     * 28P01 where it came in the clear.
     */
    private static final class FakePostgres implements AutoCloseable {

        final List<String> heard = new CopyOnWriteArrayList<>();
        private final ServerSocket socket = new ServerSocket(0, 5, InetAddress.getLoopbackAddress());
        private final boolean offersTls;

        FakePostgres(boolean offersTls) throws IOException {
            this.offersTls = offersTls;
            Threads.daemon(this::serve, "fake-postgres").start();
        }

        int port() {
            return socket.getLocalPort();
        }

        private void serve() {
            while (!socket.isClosed()) {
                try (Socket client = socket.accept()) {
                    client.setSoTimeout(10_000);
                    talk(client, false);
                } catch (IOException ended) {
                    // the driver hung up, or the test closed the server
                }
            }
        }

        private void talk(Socket client, boolean encrypted) throws IOException {
            DataInputStream in = new DataInputStream(client.getInputStream());
            DataOutputStream out = new DataOutputStream(client.getOutputStream());
            int length = in.readInt();
            int code = in.readInt();
            if (code == SSL_REQUEST) {
                heard.add("asks for TLS");
                out.write(offersTls ? 'S' : 'N');
                out.flush();
                if (offersTls) {
                    try (SSLSocket tls = (SSLSocket) selfSigned.getSocketFactory().createSocket(client, null, port(), true)) {
                        tls.setUseClientMode(false);
                        talk(tls, true);
                    }
                } else {
                    talk(client, false);
                }
                return;
            }
            assertThat(code).as("a login").isEqualTo(STARTUP);
            String[] words = new String(in.readNBytes(length - 8), StandardCharsets.UTF_8).split("\0");
            heard.add("logs in, " + (encrypted ? "encrypted: " : "clear: ") + words[List.of(words).indexOf("user") + 1]);
            byte[] refusal = ("SFATAL\0VFATAL\0C" + (encrypted ? "28000" : "28P01") + "\0Mno\0\0").getBytes(StandardCharsets.UTF_8);
            out.write('E');
            out.writeInt(refusal.length + 4);
            out.write(refusal);
            out.flush();
        }

        @Override
        public void close() throws IOException {
            socket.close();
        }
    }
}
