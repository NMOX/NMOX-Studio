package org.nmox.studio.apiclient.ui;

import java.io.File;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.swing.JPasswordField;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.api.ApiSecrets;
import org.nmox.studio.apiclient.api.MemoryKeyring;
import org.nmox.studio.apiclient.api.RecordingKeyring;
import org.nmox.studio.apiclient.api.WorkspaceIO;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;
import org.nmox.studio.core.util.SaveLane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.field;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.first;

/**
 * What happens to a saved token while the keychain is still being asked for
 * it (it can be slow, and macOS can put a prompt in front of it).
 *
 * <p>A request was marked as looked up BEFORE the read. Selecting one
 * starts two look-ups, so the second took the mark for an answer, "no
 * token", and about one load in a hundred and thirty showed an empty Auth
 * field over a token that was in the keychain. A save in that moment
 * deleted the token: a save pushes the token of every looked-up request,
 * and an empty one is a delete.
 */
class TokenLookupTest {

    private static final String OWN = "THIS-FOLDERS-OWN-778899";

    @TempDir
    Path personal;
    @TempDir
    File dir;

    private SecretWindowFixture fx;
    private final CountDownLatch asked = new CountDownLatch(1);
    private final CountDownLatch answer = new CountDownLatch(1);

    @BeforeEach
    void isolate() throws Exception {
        fx = new SecretWindowFixture(personal);
        RecordingKeyring.reset();
        MemoryKeyring.restore(true);
    }

    @AfterEach
    void restore() {
        answer.countDown();
        RecordingKeyring.beforeRead = null;
        RecordingKeyring.reset();
        MemoryKeyring.force();
        fx.close();
    }

    private String savedTokenBehindASlowKeychain() throws Exception {
        fx.workspaceOnDisk(dir, "/pets");
        Workspace w = WorkspaceIO.load(dir);
        Request r = w.collections.get(0).requests.get(0);
        r.url = "{{base_url}}/pets";
        r.headers.clear();
        r.authType = AuthType.BEARER;
        WorkspaceIO.save(dir, w);
        ApiSecrets.saveToken(dir, r.id, OWN);
        RecordingKeyring.settle();
        RecordingKeyring.beforeRead = key -> {
            asked.countDown();
            try {
                answer.await(30, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        };
        return r.id;
    }

    private static String shown(ApiClientTopComponent window) throws Exception {
        return new String(((JPasswordField) field(window, "authField")).getPassword());
    }

    @Test
    @DisplayName("a save while the keychain is still being asked does not delete the token, and the field shows it once the answer is there")
    void aSaveDuringTheLookUpDeletesNothing() throws Exception {
        String id = savedTokenBehindASlowKeychain();
        ApiClientTopComponent window = fx.loaded(dir);
        assertThat(asked.await(10, TimeUnit.SECONDS)).as("the look-up is under way").isTrue();

        fx.onEdt(window, () -> {
            try {
                first(window).name = "Renamed meanwhile";
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        fx.save(window);
        answer.countDown();

        fx.await("the token in the field", () -> shown(window).equals(OWN));
        assertThat(ApiSecrets.readToken(dir, id)).isEqualTo(OWN);
        assertThat(RecordingKeyring.calls()).extracting(RecordingKeyring.Call::kind).doesNotContain("delete");
    }

    @Test
    @DisplayName("a second look-up waits for the first one's answer: it never reports a token that is there as none")
    void aSecondLookUpWaits() throws Exception {
        savedTokenBehindASlowKeychain();
        ApiClientTopComponent window = fx.loaded(dir);
        assertThat(asked.await(10, TimeUnit.SECONDS)).isTrue();
        Request r = first(window);
        Method lookUp = ApiClientTopComponent.class.getDeclaredMethod("hydrateAuthNow", Request.class, File.class);
        lookUp.setAccessible(true);

        CompletableFuture<Object> second = CompletableFuture.supplyAsync(() -> {
            try {
                return lookUp.invoke(window, r, dir);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        });
        Thread.sleep(200);
        assertThat(second.isDone()).as("answered before the keychain did").isFalse();
        answer.countDown();

        assertThat(second.get(10, TimeUnit.SECONDS)).isEqualTo(OWN);
        assertThat(RecordingKeyring.calls().stream().filter(c -> c.kind().equals("read")).count())
                .as("asked once").isEqualTo(1);
    }

    @Test
    @DisplayName("a token typed while the keychain is still being asked is kept: the late answer does not replace it")
    void typedMeanwhileWins() throws Exception {
        String id = savedTokenBehindASlowKeychain();
        ApiClientTopComponent window = fx.loaded(dir);
        assertThat(asked.await(10, TimeUnit.SECONDS)).isTrue();

        fx.onEdt(window, () -> {
            try {
                ((JPasswordField) field(window, "authField")).setText("typed-meanwhile-1234");
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        answer.countDown();
        fx.save(window);

        assertThat(first(window).authToken).isEqualTo("typed-meanwhile-1234");
        assertThat(shown(window)).isEqualTo("typed-meanwhile-1234");
        assertThat(ApiSecrets.readToken(dir, id)).isEqualTo("typed-meanwhile-1234");
    }

    @Test
    @DisplayName("a save that lands while an older release's token is being copied leaves the copy there")
    void aSaveDuringTheAdoption() throws Exception {
        String id = savedTokenBehindASlowKeychain();
        RecordingKeyring.beforeRead = null;
        ApiSecrets.deleteToken(dir, id);
        ApiSecrets.save(id, "LEGACY-TOKEN-55120");
        ApiClientTopComponent window = fx.loaded(dir);
        fx.await("the look-up", () -> ((java.util.Set<?>) field(window, "hydratedAuth")).contains(first(window)));
        fx.settle(window);
        java.util.concurrent.atomic.AtomicBoolean saved = new java.util.concurrent.atomic.AtomicBoolean();
        SaveLane lane = (SaveLane) field(null, "SAVES");
        RecordingKeyring.beforeRead = key -> {
            if (key.equals("nmox.api." + id) && saved.compareAndSet(false, true)) {
                // the older token is being read for the copy. The debounce fires now, while the request still
                // has no token, and the save lane is slow enough that its push lands after the copy
                lane.save(() -> {
                    try {
                        Thread.sleep(300);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                });
                javax.swing.SwingUtilities.invokeLater(() -> {
                    try {
                        SecretWindowFixture.call(window, "save");
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                });
            }
        };

        fx.send(window);
        fx.settle(window);
        RecordingKeyring.beforeRead = null;

        assertThat(saved).as("the save landed in the middle").isTrue();
        assertThat(fx.seen).containsExactly("/pets | null | Bearer LEGACY-TOKEN-55120");
        assertThat(ApiSecrets.readToken(dir, id)).as("still there after the save").isEqualTo("LEGACY-TOKEN-55120");
        assertThat(ApiSecrets.read(id)).isEqualTo("LEGACY-TOKEN-55120");
    }

    @Test
    @DisplayName("a reload while the keychain is still being asked: the reloaded request is looked up itself, and a save deletes nothing")
    void aReloadDuringTheLookUp() throws Exception {
        String id = savedTokenBehindASlowKeychain();
        ApiClientTopComponent window = fx.loaded(dir);
        assertThat(asked.await(10, TimeUnit.SECONDS)).isTrue();
        Request before = first(window);
        String home = System.getProperty("user.home");
        System.setProperty("user.home", dir.getAbsolutePath());
        try {
            fx.onEdt(window, () -> {
                try {
                    SecretWindowFixture.call(window, "loadWorkspace");
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
            fx.settle(window);
        } finally {
            System.setProperty("user.home", home);
        }
        Request after = first(window);
        assertThat(after).as("the same id, another object").isNotSameAs(before);
        assertThat(List.of(before.id, after.id)).containsOnly(id);

        answer.countDown();
        fx.await("the token in the field", () -> shown(window).equals(OWN));
        fx.save(window);

        assertThat(after.authToken).isEqualTo(OWN);
        assertThat(ApiSecrets.readToken(dir, id)).isEqualTo(OWN);
    }
}
