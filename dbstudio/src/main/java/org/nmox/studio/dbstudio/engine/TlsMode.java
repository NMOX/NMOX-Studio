package org.nmox.studio.dbstudio.engine;

import org.nmox.studio.dbstudio.model.ConnectionSpec;

/**
 * What DB Studio's own connection does about TLS, as the drivers this build
 * ships carry it out (ledger 142). It describes and decides nothing:
 * {@link DbClient#connectionUrl}, {@link MongoBackend} and
 * {@link CouchBackend} make the connection, and {@code TlsModeTest} holds
 * each answer here against what they and the drivers do.
 *
 * <p>A connection of the Services window has none of these. NetBeans makes
 * it, from an address DB Studio does not look into.
 */
public enum TlsMode {

    /** A file on this computer. */
    NO_NETWORK,
    /** In the clear, whatever the server offers. */
    NONE,
    /**
     * pgJDBC's own default, {@code sslmode=prefer}, which no URL of ours
     * changes: TLS where the server says it has it, with any certificate; in
     * the clear where it says it has none, and once more in the clear after
     * a server refused the encrypted login (SQLSTATE 28000).
     */
    IF_OFFERED,
    /**
     * Connector/J's {@code sslMode=verify-full} without a certificate named
     * for it: encrypted or no connection, and the certificate is not the last
     * word. One that an authority vouches for has to carry the server's name
     * (read in the driver's classes). One that nobody vouches for does not end the handshake: the driver sends
     * the login, and takes the connection if the server then proves, with a
     * hash over that certificate, that it knows the password. MariaDB 11.4
     * does. Measured with 4.0.0 and a certificate made out to another name:
     * the user name and the answer to the password were sent to it, for MySQL
     * and MariaDB, and with the proof the driver went on to its first command.
     */
    PROVEN,
    /** Encrypted with a server whose certificate was checked before anything was sent, or no connection. */
    VERIFIED;

    public static TlsMode of(ConnectionSpec spec) {
        return switch (spec.engine()) {
            case SQLITE -> NO_NETWORK;
            case POSTGRES -> IF_OFFERED;
            case MONGODB -> NONE;
            case MYSQL, MARIADB -> spec.secure() ? PROVEN : NONE;
            case COUCHDB -> spec.secure() ? VERIFIED : NONE;
        };
    }
}
