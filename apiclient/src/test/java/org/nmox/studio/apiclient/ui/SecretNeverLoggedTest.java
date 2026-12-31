package org.nmox.studio.apiclient.ui;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import javax.swing.text.JTextComponent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.api.SecretVariables.Op;
import org.nmox.studio.apiclient.api.StoredSecrets;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Request;

import static org.assertj.core.api.Assertions.assertThat;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.MARKER;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.everythingUnder;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.field;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.first;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.strip;

/**
 * W-I, the half about where a value turns up: with EVERY logger open to
 * the finest level, a session of sends that work and sends the JDK itself
 * refuses (its exceptions quote the header value and the URL they refuse)
 * puts no secret in a log record, the strip, the response pane, a file, or
 * what Explain hands over.
 */
class SecretNeverLoggedTest {

    private static final String TOKEN = "typed-token-CCCC";
    /** No assertion prints the whole text: a failure here must not be the leak. */
    private static final List<String> PLANTED =
            List.of(MARKER, "line-one-AAAA", "line-two-BBBB", "SPACE-DDDD", "CARET-EEEE", TOKEN);

    @TempDir
    Path personal;
    @TempDir
    File dir;

    private SecretWindowFixture fx;
    private final List<String> records = Collections.synchronizedList(new ArrayList<>());
    private final Logger root = Logger.getLogger("");
    private final List<Logger> opened = List.of(root, Logger.getLogger("org.nmox"),
            Logger.getLogger("jdk.httpclient.HttpClient"));
    private final List<Level> were = new ArrayList<>();
    private final Handler handler = new Handler() {
        @Override
        public void publish(LogRecord record) {
            if (String.valueOf(record.getLoggerName()).startsWith("com.sun.net.httpserver")) {
                return; // the test's own server, which logs what it receives
            }
            StringBuilder all = new StringBuilder(record.getLoggerName() + " :: " + record.getMessage());
            if (record.getParameters() != null) {
                for (Object p : record.getParameters()) {
                    all.append(' ').append(p);
                }
            }
            for (Throwable t = record.getThrown(); t != null; t = t.getCause()) {
                all.append(' ').append(t);
            }
            records.add(all.toString());
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    };

    @BeforeEach
    void isolate() throws Exception {
        fx = new SecretWindowFixture(personal);
        handler.setLevel(Level.ALL);
        root.addHandler(handler);
        for (Logger logger : opened) {
            were.add(logger.getLevel());
            logger.setLevel(Level.ALL);
        }
    }

    @AfterEach
    void restore() {
        for (int i = 0; i < opened.size(); i++) {
            opened.get(i).setLevel(were.get(i));
        }
        root.removeHandler(handler);
        fx.close();
    }

    private void nothingPlantedIn(String where, String text) {
        for (int i = 0; i < PLANTED.size(); i++) {
            assertThat(text.contains(PLANTED.get(i))).as("planted value %d in %s", i, where).isFalse();
        }
    }

    private void nothingShows(ApiClientTopComponent window, String after) throws Exception {
        nothingPlantedIn("the strip after " + after, strip(window));
        nothingPlantedIn("the response pane after " + after, ((JTextComponent) field(window, "responseBody")).getText());
        nothingPlantedIn("a file after " + after, everythingUnder(dir.toPath()) + everythingUnder(personal));
    }

    @Test
    @DisplayName("W-I: every logger at its finest, sends that work and sends the JDK refuses with a message quoting the value: no secret in a record, the strip, the pane, a file, or what Explain hands over")
    void noSecretIsLoggedOrShown() throws Exception {
        Environment onDisk = fx.workspaceOnDisk(dir, "/pets");
        StoredSecrets.written(dir, onDisk.id, List.of(Op.save("api_key", MARKER)));
        StoredSecrets.allow(dir, onDisk.id, "api_key", fx.host());
        ApiClientTopComponent window = fx.loaded(dir);
        Request r = first(window);
        fx.send(window);
        assertThat(fx.seen).as("the send that works").hasSize(1);
        nothingShows(window, "a send that worked");

        fx.onEdt(window, () -> r.url = "{{base_url}}/pets");
        StoredSecrets.written(dir, onDisk.id, List.of(Op.save("api_key", "line-one-AAAA\nline-two-BBBB")));
        fx.send(window);
        assertThat(fx.seen).as("a header value the JDK refuses").hasSize(1);
        nothingShows(window, "an illegal header value");

        fx.onEdt(window, () -> {
            r.headers.clear();
            r.url = "{{base_url}}/p/{{api_key}}";
        });
        StoredSecrets.written(dir, onDisk.id, List.of(Op.save("api_key", "has space SPACE-DDDD")));
        fx.send(window);
        nothingShows(window, "a path a URL cannot carry");

        fx.onEdt(window, () -> r.url = "{{base_url}}/login?password={{api_key}}");
        StoredSecrets.written(dir, onDisk.id, List.of(Op.save("api_key", "p%ss^CARET-EEEE")));
        fx.send(window);
        assertThat(fx.seen).as("neither was sent").hasSize(1);
        nothingShows(window, "a query a URL cannot carry");

        fx.onEdt(window, () -> {
            r.url = "{{base_url}}/pets";
            r.authType = AuthType.BEARER;
            r.authToken = TOKEN;
        });
        fx.save(window);
        fx.send(window);
        assertThat(fx.seen).as("the Auth tab's token").hasSize(2);
        nothingShows(window, "a saved token");

        fx.explainAnswer = ExplainResponse.ExplainChoice.WITHOUT;
        fx.explain(window);
        nothingPlantedIn("what Explain hands over", fx.explained.toString());

        Logger.getLogger("org.nmox.probe").finest("the handler hears the finest level");
        List<String> heard = List.of(records.toArray(new String[0])); // the window's own lanes still log
        assertThat(heard).as("the handler was listening").anyMatch(line -> line.contains("the handler hears"));
        nothingPlantedIn("a log record", String.join("\n", heard));
    }
}
