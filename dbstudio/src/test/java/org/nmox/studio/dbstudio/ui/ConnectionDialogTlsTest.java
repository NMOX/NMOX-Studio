package org.nmox.studio.dbstudio.ui;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.nmox.studio.dbstudio.model.DbEngine;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The connection dialog's <i>Use TLS</i> box reaches MySQL and MariaDB
 * (3.9.0) beside CouchDB (v1.122.0), says what it means for each, and
 * stays out of the way for the engines that carry their own TLS story.
 * Headless Swing: the panel is built, never shown.
 */
class ConnectionDialogTlsTest {

    private static ConnectionSpec spec(DbEngine engine, boolean secure) {
        return new ConnectionSpec("id", "t", engine, "db.example", engine.defaultPort(),
                "appdb", "u", "", secure);
    }

    @Test
    @DisplayName("the box shows for CouchDB, MySQL and MariaDB and hides for PostgreSQL, SQLite and MongoDB")
    void visibilityFollowsOffersTls() {
        ConnectionDialog d = new ConnectionDialog(null);
        for (DbEngine e : DbEngine.values()) {
            d.selectEngine(e);
            assertThat(d.tlsBox().isVisible()).as("Use TLS shown for %s", e).isEqualTo(e.offersTls());
        }
        assertThat(DbEngine.MYSQL.offersTls()).isTrue();
        assertThat(DbEngine.MARIADB.offersTls()).isTrue();
        assertThat(DbEngine.COUCHDB.offersTls()).isTrue();
        assertThat(DbEngine.POSTGRES.offersTls()).isFalse();
        assertThat(DbEngine.SQLITE.offersTls()).isFalse();
        assertThat(DbEngine.MONGODB.offersTls()).isFalse();
    }

    @Test
    @DisplayName("the box says https for CouchDB, and for MySQL/MariaDB it promises no certificate check")
    void labelNamesWhatTheFlagDoes() {
        ConnectionDialog d = new ConnectionDialog(null);
        d.selectEngine(DbEngine.COUCHDB);
        assertThat(d.tlsBox().getText()).isEqualTo(Bundle.ConnectionDialog_useTls()).contains("https");
        assertThat(d.tlsBox().getToolTipText()).isEqualTo(Bundle.ConnectionDialog_tlsTooltip());
        d.selectEngine(DbEngine.MARIADB);
        assertThat(d.tlsBox().getText()).isEqualTo(Bundle.ConnectionDialog_useTlsSql()).doesNotContain("https");
        assertThat(d.tlsBox().getToolTipText()).isEqualTo(Bundle.ConnectionDialog_tlsSqlTooltip()).doesNotContain("certificate");
        assertThat(d.tlsBox().getText()).doesNotContain("certificate");
    }

    @Test
    @DisplayName("a ticked box reaches the spec for MySQL/MariaDB and is dropped for an engine that has no use for it")
    void specCarriesTheFlagOnlyWhereItMeansSomething() {
        ConnectionDialog d = new ConnectionDialog(spec(DbEngine.MYSQL, true));
        assertThat(d.tlsBox().isSelected()).as("an existing secure spec arrives ticked").isTrue();
        assertThat(d.specForTest().secure()).isTrue();
        d.selectEngine(DbEngine.POSTGRES);
        assertThat(d.specForTest().secure()).as("PostgreSQL ignores the flag, so the spec never carries it").isFalse();
        d.selectEngine(DbEngine.MARIADB);
        assertThat(d.specForTest().secure()).isTrue();
        d.tlsBox().setSelected(false);
        assertThat(d.specForTest().secure()).isFalse();
    }

    @Test
    @DisplayName("the dialog says what the connection does about TLS, for each engine and as the box is ticked")
    void theModeIsSaid() {
        ConnectionDialog d = new ConnectionDialog(null);
        d.selectEngine(DbEngine.POSTGRES);
        assertThat(d.tlsLine()).contains(Bundle.TlsWords_ifOffered())
                .contains("only if the server offers it").contains("not checked").contains("in the clear");
        d.selectEngine(DbEngine.MONGODB);
        assertThat(d.tlsLine()).contains(Bundle.TlsWords_noneMongo()).contains("in the clear").contains("MongoDB");
        d.selectEngine(DbEngine.MYSQL);
        assertThat(d.tlsLine()).contains(Bundle.TlsWords_none());
        d.tlsBox().setSelected(true);
        assertThat(d.tlsLine()).as("the box was ticked").contains(Bundle.TlsWords_proven())
                .contains("nobody vouches for is accepted").contains("sent before that").doesNotContain(Bundle.TlsWords_verified());
        d.selectEngine(DbEngine.COUCHDB);
        assertThat(d.tlsLine()).contains(Bundle.TlsWords_verified()).contains("certificate is checked");
        d.selectEngine(DbEngine.POSTGRES);
        assertThat(d.tlsLine()).as("a tick left from another engine changes nothing here").contains(Bundle.TlsWords_ifOffered());

        assertThat(new ConnectionDialog(spec(DbEngine.MARIADB, true)).tlsLine()).contains(Bundle.TlsWords_proven());
    }
}
