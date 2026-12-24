package org.nmox.studio.dbstudio.engine;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Arrays;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link JdbcCore#driverTransactionOpen}: how Apply learns that someone
 * typed {@code BEGIN} into a console, which JDBC's own
 * {@code getAutoCommit()} does not show.
 *
 * <p>The two drivers are asked by method NAME, so a driver release that
 * renames one would turn the question into a silent "no" and Apply would
 * go back to committing a typed transaction along with its own. The first
 * two tests read the names off the jars this build ships, so that release
 * fails here instead. The rest hold the decision against connections
 * shaped like each driver's.
 */
public class DriverTransactionStateTest {

    /** pgJDBC's shape: the state the server reported with its last answer. */
    public interface PgShaped extends Connection {
        Object getTransactionState();
    }

    /** MariaDB Connector/J's shape: a context that holds the protocol's status bits. */
    public interface MariaShaped extends Connection {
        Object getContext();
    }

    /** What {@code getContext()} hands back there. */
    public record Context(int getServerStatus) {
    }

    static Connection pgShaped(Connection real, String state) {
        return shaped(real, PgShaped.class, "getTransactionState", new Object() {
            @Override
            public String toString() {
                return state;
            }
        });
    }

    static Connection mariaShaped(Connection real, int serverStatus) {
        return shaped(real, MariaShaped.class, "getContext", new Context(serverStatus));
    }

    /** The same with a status that moves, as the driver's does with every answer. */
    static Connection mariaShaped(Connection real, java.util.function.IntSupplier serverStatus) {
        return (Connection) Proxy.newProxyInstance(DriverTransactionStateTest.class.getClassLoader(),
                new Class<?>[]{MariaShaped.class}, (proxy, method, args) -> method.getName().equals("getContext")
                        ? new Context(serverStatus.getAsInt()) : JdbcApplyTest.invoke(real, method, args));
    }

    private static Connection shaped(Connection real, Class<? extends Connection> shape, String extra, Object answer) {
        return (Connection) Proxy.newProxyInstance(DriverTransactionStateTest.class.getClassLoader(),
                new Class<?>[]{shape}, (proxy, method, args) ->
                        method.getName().equals(extra) ? answer : JdbcApplyTest.invoke(real, method, args));
    }

    /** MariaDB Connector/J's shape where an abort needs it: a client that keeps its socket in a private field. */
    public interface MariaClient extends Connection {
        Object getClient();
    }

    private static class Client {
        @SuppressWarnings("unused") // read by reflection, as in the driver
        private final java.net.Socket socket;

        Client(java.net.Socket socket) {
            this.socket = socket;
        }
    }

    /** One whose {@code abort} does what it is told, over that socket. */
    static Connection mariaClient(java.net.Socket socket, java.util.concurrent.Callable<?> abort) {
        Client replica = new Client(socket) {
            // a subclass: the field is looked for in its superclass too
        };
        return (Connection) Proxy.newProxyInstance(DriverTransactionStateTest.class.getClassLoader(),
                new Class<?>[]{MariaClient.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getClient" -> replica;
                    case "abort" -> {
                        abort.call();
                        yield null;
                    }
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    @Test
    @DisplayName("the shipped MariaDB Connector/J still keeps its socket where an abort looks for it")
    void theShippedMariaDbDriverHasTheSocket() throws Exception {
        Method client = Class.forName("org.mariadb.jdbc.Connection").getMethod("getClient");
        Class<?> standard = Class.forName("org.mariadb.jdbc.client.impl.StandardClient");

        assertThat(client.getReturnType()).isAssignableFrom(standard);
        assertThat(standard.getDeclaredField("socket").getType()).isEqualTo(java.net.Socket.class);
    }

    @Test
    @DisplayName("and so does the shipped pgJDBC, whose socket is asked for by name too")
    void theShippedPostgresDriverHasTheSocket() throws Exception {
        assertThat(Class.forName("org.postgresql.jdbc.PgConnection").getMethod("getQueryExecutor").getReturnType())
                .isAssignableFrom(Class.forName("org.postgresql.core.v3.QueryExecutorImpl"));
        java.lang.reflect.Field stream = Class.forName("org.postgresql.core.QueryExecutorBase").getDeclaredField("pgStream");
        assertThat(stream.getType().getMethod("getSocket").getReturnType()).isEqualTo(java.net.Socket.class);
    }

    /** pgJDBC's shape where an abort needs it: an executor that keeps the stream, which hands out its socket. */
    public interface PgClient extends Connection {
        Object getQueryExecutor();
    }

    /** That stream. */
    public record PgStream(java.net.Socket getSocket) {
    }

    @Test
    @DisplayName("an abort finds the socket of a pgJDBC-shaped connection, and none where there is none")
    void theSocketOfAPostgresConnectionIsFound(@TempDir Path dir) throws Exception {
        try (java.net.Socket line = new java.net.Socket();
             Connection real = DriverManager.getConnection("jdbc:sqlite:" + dir.resolve("socket.db"))) {
            Object executor = new Object() {
                @SuppressWarnings("unused") // read by reflection, as in the driver
                private final PgStream pgStream = new PgStream(line);
            };
            assertThat(JdbcCore.driverSocket(shaped(real, PgClient.class, "getQueryExecutor", executor))).isSameAs(line);
            assertThat(JdbcCore.driverSocket(shaped(real, PgClient.class, "getQueryExecutor", new Object()))).isNull();
            assertThat(JdbcCore.driverSocket(real)).isNull();
        }
    }

    @Test
    @DisplayName("the shipped pgJDBC still answers getTransactionState() with an IDLE that means outside a transaction")
    void theShippedPostgresDriverHasTheName() throws Exception {
        Method state = Class.forName("org.postgresql.jdbc.PgConnection").getMethod("getTransactionState");

        assertThat(state.getReturnType().isEnum()).isTrue();
        assertThat(Arrays.stream(state.getReturnType().getEnumConstants()).map(Object::toString))
                .containsExactlyInAnyOrder("IDLE", "OPEN", "FAILED");
    }

    @Test
    @DisplayName("the shipped MariaDB Connector/J still answers getContext().getServerStatus(), and bit 1 is still in-transaction")
    void theShippedMariaDbDriverHasTheNames() throws Exception {
        Method context = Class.forName("org.mariadb.jdbc.Connection").getMethod("getContext");
        Method status = context.getReturnType().getMethod("getServerStatus");

        assertThat(status.getReturnType()).isEqualTo(int.class);
        assertThat(Class.forName("org.mariadb.jdbc.util.constants.ServerStatus").getField("IN_TRANSACTION").getInt(null))
                .isEqualTo(JdbcCore.SERVER_STATUS_IN_TRANSACTION);
    }

    @Test
    @DisplayName("a pgJDBC-shaped connection is inside a transaction whenever its state is not IDLE, a failed one included")
    void postgresStateIsRead(@TempDir Path dir) throws SQLException {
        try (Connection real = DriverManager.getConnection("jdbc:sqlite:" + dir.resolve("state.db"))) {
            assertThat(JdbcCore.driverTransactionOpen(pgShaped(real, "IDLE"))).isEqualTo(Answer.NO);
            assertThat(JdbcCore.driverTransactionOpen(pgShaped(real, "OPEN"))).isEqualTo(Answer.YES);
            assertThat(JdbcCore.driverTransactionOpen(pgShaped(real, "FAILED"))).isEqualTo(Answer.YES);
        }
    }

    @Test
    @DisplayName("FAILED is a state of its own: inside a transaction, and one the server will answer a COMMIT for by rolling it back")
    void aFailedTransactionIsToldFromAnOpenOne(@TempDir Path dir) throws SQLException {
        try (Connection real = DriverManager.getConnection("jdbc:sqlite:" + dir.resolve("state.db"))) {
            assertThat(JdbcCore.driverTransactionFailed(pgShaped(real, "FAILED"))).isEqualTo(Answer.YES);
            assertThat(JdbcCore.driverTransactionFailed(pgShaped(real, "OPEN"))).isEqualTo(Answer.NO);
            assertThat(JdbcCore.driverTransactionFailed(pgShaped(real, "IDLE"))).isEqualTo(Answer.NO);
            assertThat(JdbcCore.driverTransactionFailed(real)).as("a driver with no such state does not say NO")
                    .isEqualTo(Answer.UNKNOWN);
            assertThat(JdbcApply.Probe.POSTGRES.transactionFailed(pgShaped(real, "FAILED"))).isEqualTo(Answer.YES);
            assertThat(JdbcApply.Probe.POSTGRES.transactionFailed(pgShaped(real, "OPEN"))).isEqualTo(Answer.NO);
        }
    }

    @Test
    @DisplayName("a MariaDB-shaped connection is inside a transaction when the status carries bit 1, whatever else it carries")
    void mariaDbStatusBitIsRead(@TempDir Path dir) throws SQLException {
        try (Connection real = DriverManager.getConnection("jdbc:sqlite:" + dir.resolve("state.db"))) {
            assertThat(JdbcCore.driverTransactionOpen(mariaShaped(real, 2))).as("autocommit, idle").isEqualTo(Answer.NO);
            assertThat(JdbcCore.driverTransactionOpen(mariaShaped(real, 3))).as("autocommit, in a transaction")
                    .isEqualTo(Answer.YES);
            assertThat(JdbcCore.driverTransactionOpen(mariaShaped(real, 1))).isEqualTo(Answer.YES);
            assertThat(JdbcCore.driverTransactionOpen(mariaShaped(real, 512 | 2))).as("NO_BACKSLASH_ESCAPES is not it")
                    .isEqualTo(Answer.NO);
        }
    }

    @Test
    @DisplayName("a driver that says neither is not known to be inside a transaction, and is not known to be outside one: the question has no two-valued form")
    void aSilentDriverIsNotKnown(@TempDir Path dir) throws Exception {
        try (Connection real = DriverManager.getConnection("jdbc:sqlite:" + dir.resolve("state.db"))) {
            assertThat(JdbcCore.driverTransactionOpen(real)).isEqualTo(Answer.UNKNOWN);
            assertThat(JdbcCore.driverTransactionOpen(real).no()).as("UNKNOWN is not NO").isFalse();
        }
        // a boolean form read a silent driver as "not in a transaction", and
        // Apply committed a person's open work: there is none to call
        assertThat(Arrays.stream(JdbcCore.class.getDeclaredMethods())
                .filter(m -> !m.isSynthetic())
                .filter(m -> m.getReturnType() == boolean.class || m.getReturnType() == Boolean.class)
                .map(Method::getName))
                .noneMatch(name -> name.toLowerCase(java.util.Locale.ROOT).contains("transaction"));
    }

    @Test
    @DisplayName("the answer has three values: a driver that says 'outside a transaction' is how Apply learns its own was ended, and a silent driver says nothing")
    void outsideATransactionIsAnAnswerOfItsOwn(@TempDir Path dir) throws SQLException {
        try (Connection real = DriverManager.getConnection("jdbc:sqlite:" + dir.resolve("state.db"))) {
            assertThat(JdbcCore.driverTransactionOpen(pgShaped(real, "IDLE"))).isEqualTo(Answer.NO);
            assertThat(JdbcCore.driverTransactionOpen(pgShaped(real, "OPEN"))).isEqualTo(Answer.YES);
            assertThat(JdbcCore.driverTransactionOpen(pgShaped(real, "FAILED"))).isEqualTo(Answer.YES);
            assertThat(JdbcCore.driverTransactionOpen(mariaShaped(real, 2))).isEqualTo(Answer.NO);
            assertThat(JdbcCore.driverTransactionOpen(mariaShaped(real, 3))).isEqualTo(Answer.YES);
            assertThat(JdbcCore.driverTransactionOpen(real))
                    .as("neither driver: not NO, which would read as 'your transaction is gone'")
                    .isEqualTo(Answer.UNKNOWN);

            // and each engine's probe passes it on
            assertThat(JdbcApply.Probe.POSTGRES.transactionOpen(pgShaped(real, "IDLE"))).isEqualTo(Answer.NO);
            assertThat(JdbcApply.Probe.MYSQL_FAMILY.transactionOpen(mariaShaped(real, 2))).isEqualTo(Answer.NO);
            assertThat(JdbcApply.Probe.MYSQL_FAMILY.transactionOpen(real))
                    .as("no driver bit and a server with no answer (SQLite)").isEqualTo(Answer.UNKNOWN);
            assertThat(JdbcApply.Probe.NONE.transactionOpen(real)).isEqualTo(Answer.UNKNOWN);
        }
    }
}
