package org.nmox.studio.dbstudio.ui;

import org.nmox.studio.dbstudio.engine.TlsMode;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.nmox.studio.dbstudio.model.DbEngine;
import org.openide.util.NbBundle.Messages;

/** What a connection does about TLS, said in the connection dialog and on the tree (ledger 142). */
@Messages({
    "# Markup only, nothing to translate. {0} - one of the next five",
    "TlsWords_small=<html><small>{0}</small></html>",
    "# The connection dialog, under the password, and the tooltip on the tree. <br> starts a new line",
    "TlsWords_none=TLS: off. The connection is in the clear.",
    "TlsWords_noneMongo=TLS: off. The connection is in the clear,<br>and DB Studio cannot turn TLS on for MongoDB.",
    "TlsWords_ifOffered=TLS: only if the server offers it, and its certificate is not checked.<br>If it offers none, or refuses the encrypted login, the connection is in the clear.",
    "# MySQL and MariaDB. \"Nobody vouches for\": no authority this computer knows has signed it",
    "TlsWords_proven=TLS: on, or there is no connection. A certificate nobody vouches for is accepted<br>if the server proves that it knows your password. Your login is sent before that.",
    "TlsWords_verified=TLS: on, and the server\u2019s certificate is checked.<br>If either is not possible, there is no connection.",
    "# In grey behind a connection's name on the tree. {0} - the database, such as PostgreSQL, {1} - one of the next five",
    "TlsWords_badge={0} \u00b7 {1}",
    "TlsWords_badgeNone=no TLS",
    "TlsWords_badgeIfOffered=TLS if the server offers it",
    "TlsWords_badgeProven=TLS, proof by certificate or password",
    "TlsWords_badgeVerified=TLS",
    "TlsWords_badgeServices=made by NetBeans, not checked by DB Studio",
    "# The tooltip of a connection of the Services window",
    "TlsWords_services=NetBeans made this connection, from its address in the Services window.<br>DB Studio\u2019s own checks do not cover it: not the TLS mode, and not options in the address.<br>Whether it uses TLS is up to that address and its driver."
})
final class TlsWords {

    private TlsWords() {
    }

    /** The whole sentence for one of DB Studio's own connections, as the inside of an HTML text; null for a file. */
    static String sentence(ConnectionSpec spec) {
        return switch (TlsMode.of(spec)) {
            case NO_NETWORK -> null;
            case NONE -> spec.engine() == DbEngine.MONGODB ? Bundle.TlsWords_noneMongo() : Bundle.TlsWords_none();
            case IF_OFFERED -> Bundle.TlsWords_ifOffered();
            case PROVEN -> Bundle.TlsWords_proven();
            case VERIFIED -> Bundle.TlsWords_verified();
        };
    }

    /** The database and, in two or three words, the mode. */
    static String badge(ConnectionSpec spec) {
        String database = spec.engine().displayName();
        return switch (TlsMode.of(spec)) {
            case NO_NETWORK -> database;
            case NONE -> Bundle.TlsWords_badge(database, Bundle.TlsWords_badgeNone());
            case IF_OFFERED -> Bundle.TlsWords_badge(database, Bundle.TlsWords_badgeIfOffered());
            case PROVEN -> Bundle.TlsWords_badge(database, Bundle.TlsWords_badgeProven());
            case VERIFIED -> Bundle.TlsWords_badge(database, Bundle.TlsWords_badgeVerified());
        };
    }
}
