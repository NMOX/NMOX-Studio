package org.nmox.studio.rack.devices;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.SwingUtilities;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.rack.engine.KvasirClient;
import org.nmox.studio.rack.engine.KvasirClient.FailureContext;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The consent question shows one failure and says that only this is sent.
 * Until 3.24.13 the recorder was read again after the yes.
 */
class KvasirSendsWhatWasShownTest {

    @Test
    @DisplayName("another command fails under the consent question: what is sent is what the question showed")
    void sendsWhatWasShown() throws Exception {
        List<String> sent = new CopyOnWriteArrayList<>();
        KvasirDevice device = new KvasirDevice();
        device.client = new KvasirClient((url, body, key) -> {
            sent.add(body);
            return new JSONObject().put("content", new JSONArray().put(
                    new JSONObject().put("type", "text").put("text", "Because."))).toString();
        });
        device.keySource = () -> "sk-test".toCharArray();
        AtomicReference<FailureContext> last = new AtomicReference<>(
                new FailureContext("VERITAS", "npm test shown", 1, List.of("FAIL"), "shop", 100));
        device.failureSource = () -> Optional.of(last.get());
        // asked just before the question; headless, requestConsent(shown) answers yes by itself
        device.consentCheck = () -> {
            last.set(new FailureContext("DEPLOY", "deploy --customer blog-never-shown", 1, List.of("x"), "blog", 100));
            return false;
        };

        SwingUtilities.invokeAndWait(device::pressExplain);
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (device.askRunningForTest() && System.nanoTime() < until) {
            SwingUtilities.invokeAndWait(() -> { });
        }

        assertThat(sent).hasSize(1);
        assertThat(sent.get(0)).contains("npm test shown").doesNotContain("blog-never-shown");
    }
}
