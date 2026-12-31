package org.nmox.studio.dbstudio.engine;

import com.mongodb.ConnectionString;
import com.mongodb.MongoClientSettings;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.core.util.Threads;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.nmox.studio.dbstudio.model.DbEngine;
import org.postgresql.jdbc.SslMode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/**
 * What {@link TlsMode} says of each engine is what the bundled driver does
 * with the address DB Studio gives it (ledger 142). PostgreSQL is measured
 * against a server of the test's own that speaks the first packets of the
 * protocol; no real server is needed to see which way the driver goes.
 */
class TlsModeTest {

    private static final int SSL_REQUEST = 80877103;
    private static final int STARTUP = 196608; // protocol 3.0
    private static final char[] PASSWORD = "changeit".toCharArray();

    @TempDir
    static Path keys;

    private static SSLContext selfSigned;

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
                        .isEqualTo(TlsMode.of(spec) == TlsMode.VERIFIED
                                ? org.mariadb.jdbc.export.SslMode.VERIFY_FULL : org.mariadb.jdbc.export.SslMode.DISABLE);
                assertThat(TlsMode.of(spec)).isEqualTo(box ? TlsMode.VERIFIED : TlsMode.NONE);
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

    private static SQLException connect(FakePostgres server) throws Exception {
        Class.forName(DbEngine.POSTGRES.driverClass());
        Properties login = new Properties();
        login.setProperty("user", "somebody");
        login.setProperty("password", "x");
        return catchThrowableOfType(SQLException.class, () -> DriverManager.getConnection(
                DbClient.connectionUrl(spec(DbEngine.POSTGRES, server.port(), false)), login).close());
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
