package org.nmox.studio.ui.irc;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dialog;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.prefs.Preferences;
import javax.swing.JPasswordField;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.netbeans.api.keyring.Keyring;
import org.netbeans.spi.keyring.KeyringProvider;
import org.nmox.studio.core.secrets.NoKeychain;
import org.nmox.studio.ui.irc.engine.IrcConfig;
import org.nmox.studio.ui.irc.engine.IrcSecrets;
import org.openide.DialogDescriptor;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.util.Lookup;
import org.openide.util.NbPreferences;
import org.openide.util.RequestProcessor;
import org.openide.util.lookup.Lookups;
import org.openide.util.lookup.ProxyLookup;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Edit a network and press OK. The password field is blank when none is kept,
 * and also when the keychain did not say: blank then meant "delete it", so a
 * person who changed the port lost the password (found by the review of
 * 3.24.27). No value here is a real one.
 */
class NetworkPasswordLeftAloneTest {

    private static final Map<String, String> HELD = new ConcurrentHashMap<>();
    private static volatile boolean opened;

    private static final class Keychain implements KeyringProvider {
        @Override public boolean enabled() { return true; }
        @Override public char[] read(String key) { return opened && HELD.containsKey(key) ? HELD.get(key).toCharArray() : null; }
        @Override public void save(String key, char[] value, String description) { HELD.put(key, new String(value)); }
        @Override public void delete(String key) { HELD.remove(key); }
    }

    private static final String NAME = "left-alone";
    private static final String KEY = "nmox.irc." + NAME;
    private final Preferences node = NbPreferences.root().node("test/irc-left-alone");
    private final IrcConfig config = new IrcConfig(node);
    private Field provider;
    private Object was;
    private Field chosen;
    private boolean foundNone;

    @BeforeEach
    void ours() throws Exception {
        Keyring.read("nmox.test.settle");
        provider = Keyring.class.getDeclaredField("PROVIDER");
        provider.setAccessible(true);
        was = provider.get(null);
        provider.set(null, new Keychain());
        chosen = NoKeychain.class.getDeclaredField("chosen");
        chosen.setAccessible(true);
        foundNone = chosen.getBoolean(null); // so it is in a test JVM: the platform's own are not on its class path
        chosen.setBoolean(null, false);
        Field usable = IrcSecrets.class.getDeclaredField("keyringUsable");
        usable.setAccessible(true);
        usable.set(null, true);
        HELD.clear();
        opened = true;
        IrcSecrets.save(NAME, "kept");
        assertThat(HELD).containsEntry(KEY, "kept");
    }

    @AfterEach
    void back() throws Exception {
        opened = true;
        IrcSecrets.save(NAME, "kept"); // ends the note of a removal
        Keyring.read("nmox.test.settle");
        provider.set(null, was);
        chosen.setBoolean(null, foundNone);
        node.removeNode();
    }

    @Test
    @DisplayName("a password the keychain did not show is left alone by an edit of something else")
    void notShown() throws Exception {
        opened = false;
        edit(field -> assertThat(field.getPassword()).isEmpty());
        opened = true;
        assertThat(IrcSecrets.read(NAME)).isEqualTo("kept");
    }

    @Test
    @DisplayName("a password that was shown as kept and is emptied is deleted, one that is typed is saved")
    void emptiedOrTyped() throws Exception {
        edit(field -> field.setText("typed"));
        assertThat(IrcSecrets.read(NAME)).isEqualTo("typed");
        edit(field -> {
            assertThat(field.getPassword()).isNotEmpty();
            field.setText("");
        });
        assertThat(IrcSecrets.read(NAME)).isEmpty();
        assertThat(HELD).isEmpty();
    }

    private void edit(Consumer<JPasswordField> does) throws Exception {
        IrcConfig.Network net = new IrcConfig.Network(NAME, "irc.example.org", 6697, true, "me", "me", List.of());
        config.save(net);
        Field lane = NetworkEditorDialog.class.getDeclaredField("SECRETS_RP");
        lane.setAccessible(true);
        RequestProcessor secrets = (RequestProcessor) lane.get(null);
        DialogDisplayer presses = new DialogDisplayer() {
            @Override public Object notify(NotifyDescriptor d) {
                try {
                    secrets.post(() -> { }).waitFinished();
                    SwingUtilities.invokeAndWait(() -> does.accept(password((Container) d.getMessage())));
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
                return NotifyDescriptor.OK_OPTION;
            }

            @Override public Dialog createDialog(DialogDescriptor d) {
                throw new UnsupportedOperationException();
            }
        };
        Lookup now = Lookup.getDefault();
        Lookups.executeWith(new ProxyLookup(Lookups.singleton(presses), now), () -> NetworkEditorDialog.show(config, net));
        secrets.post(() -> { }).waitFinished();
    }

    private static JPasswordField password(Container in) {
        for (Component c : in.getComponents()) {
            if (c instanceof JPasswordField f) {
                return f;
            }
        }
        throw new AssertionError("the form has no password field");
    }
}
