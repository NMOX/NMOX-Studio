package org.nmox.studio.rack.devices;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.rack.engine.KvasirClient;
import org.nmox.studio.rack.engine.KvasirClient.FailureContext;
import org.nmox.studio.rack.engine.KvasirLocal;
import org.nmox.studio.rack.engine.KvasirLocalFixture;
import org.nmox.studio.rack.engine.KvasirProvider;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The KVASIR device with the user's own model server picked: EXPLAIN
 * passes the key gate with no key (the one provider that needs none),
 * stops at a setup gate while no server is named, still stops at consent,
 * and shows a failed send as the sentence the user can act on. Nothing
 * here opens a socket.
 */
class KvasirDeviceLocalTest {

    /** Records what was posted and replays a chat-completions answer (or throws). */
    private static final class Spy implements KvasirClient.Transport {

        final List<String> urls = new ArrayList<>();
        final List<String> bodies = new ArrayList<>();
        final List<String> keys = new ArrayList<>();
        IOException toThrow;
        Runnable whileAnswering = () -> { };
        String answer = "The port is taken. Stop the other server.";

        @Override
        public String post(String url, String jsonBody, char[] apiKey) throws IOException {
            urls.add(url);
            bodies.add(jsonBody);
            keys.add(apiKey == null ? null : new String(apiKey));
            whileAnswering.run();
            if (toThrow != null) {
                throw toThrow;
            }
            return new JSONObject().put("choices", new JSONArray().put(new JSONObject().put("message",
                    new JSONObject().put("role", "assistant").put("content", answer)))).toString();
        }
    }

    @BeforeEach
    @AfterEach
    void reset() {
        KvasirLocalFixture.forgetEverything();
    }

    private static KvasirDevice wired(Spy spy, char[] key) {
        KvasirProvider.remember(KvasirProvider.LOCAL);
        KvasirDevice device = new KvasirDevice();
        device.client = new KvasirClient(spy, () -> KvasirProvider.LOCAL);
        device.failureSource = () -> Optional.of(
                new FailureContext("VERITAS", "npm test", 1, List.of("FAIL"), "app", 100));
        device.keySource = () -> key == null ? null : key.clone();
        return device;
    }

    @Test
    @DisplayName("NO KEY IS NOT A REFUSAL: with a server named and no key, EXPLAIN posts to it, keyless, and shows the answer")
    void aKeylessConsultGoesThrough() {
        assertThat(KvasirLocal.save("http://localhost:11434/v1", "qwen2.5-coder:7b", "")).isEmpty();
        Spy spy = new Spy();
        String status = wired(spy, null).consult(true);

        assertThat(status).contains("The port is taken.");
        assertThat(spy.urls).containsExactly("http://localhost:11434/v1/chat/completions");
        assertThat(spy.keys).as("no key was handed to the transport").containsExactly((String) null);
        assertThat(new JSONObject(spy.bodies.get(0)).getString("model")).isEqualTo("qwen2.5-coder:7b");
        assertThat(wired(new Spy(), new char[0]).consult(true)).contains("The port is taken.");
    }

    @Test
    @DisplayName("SETUP GATE: no server named means no post, and the LCD says to press KEY… to name one")
    void noServerNoPost() {
        Spy spy = new Spy();
        String status = wired(spy, null).consult(true);
        assertThat(status).isEqualTo(KvasirDevice.NO_SERVER).contains("NO MODEL SERVER SET");
        assertThat(spy.urls).isEmpty();

        assertThat(wired(spy, "sk-has-a-key".toCharArray()).consult(true))
                .as("a key does not make up for a missing address").isEqualTo(KvasirDevice.NO_SERVER);
        assertThat(spy.urls).isEmpty();
    }

    @Test
    @DisplayName("SETUP GATE: a stored address edited into plain http to another machine posts nothing")
    void aLeakingStoredAddressPostsNothing() {
        assertThat(KvasirLocal.save("http://localhost:11434/v1", "llama3.2", "")).isEmpty();
        KvasirLocalFixture.storeRawAddress("http://models.example.com/v1");
        Spy spy = new Spy();
        assertThat(wired(spy, "sk-SECRET".toCharArray()).consult(true)).isEqualTo(KvasirDevice.ADDRESS_REFUSED);
        assertThat(spy.urls).isEmpty();
    }

    @Test
    @DisplayName("THE LCD SAYS THE TRUE SHORT REASON, and VIEW holds the whole sentence: no server, a refused address and a missing model name are three different lines")
    void theLcdSaysWhichThingIsMissing() {
        Spy spy = new Spy();
        KvasirDevice none = wired(spy, null);
        assertThat(none.consult(true)).isEqualTo("NO MODEL SERVER SET — PRESS KEY… TO NAME ONE");
        assertThat(none.lastRefusalForTest()).isEqualTo(KvasirLocal.notReady().orElseThrow());

        assertThat(KvasirLocal.save("http://localhost:11434/v1", "llama3.2", "")).isEmpty();
        KvasirLocalFixture.storeRawAddress("http://models.example.com/v1");
        KvasirDevice refused = wired(spy, null);
        assertThat(refused.consult(true))
                .as("a server IS set; saying none is was untrue").isEqualTo("MODEL SERVER ADDRESS REFUSED — VIEW SAYS WHY");
        assertThat(refused.lastRefusalForTest()).contains("models.example.com")
                .isEqualTo(KvasirLocal.notReady().orElseThrow());

        KvasirLocalFixture.storeRawAddress("http://localhost:11434/v1");
        KvasirLocalFixture.blankTheModelName();
        KvasirDevice unnamed = wired(spy, null);
        assertThat(unnamed.consult(true)).isEqualTo("NO MODEL NAMED — PRESS KEY… TO NAME ONE");
        assertThat(unnamed.lastRefusalForTest()).isEqualTo(KvasirLocal.notReady().orElseThrow());
        assertThat(spy.urls).as("none of the three posted anything").isEmpty();

        assertThat(KvasirLocal.save("http://localhost:11434/v1", "llama3.2", "")).isEmpty();
        assertThat(unnamed.consult(true)).contains("The port is taken.");
        assertThat(unnamed.lastRefusalForTest()).as("an answer ends the refusal").isNull();
    }

    @Test
    @DisplayName("a stored key no header can carry: its own LCD line, the sentence for VIEW, nothing posted, and the key in neither")
    void anUnsendableKeyHasItsOwnLine() {
        assertThat(KvasirLocal.save("http://localhost:11434/v1", "llama3.2", "")).isEmpty();
        Spy spy = new Spy();
        KvasirDevice device = wired(spy, "sk-SECRET\u200BKEY".toCharArray());
        String status = device.consult(true);
        assertThat(status).isEqualTo("THE STORED KEY CANNOT BE SENT — PRESS KEY… TO RETYPE IT");
        assertThat(device.lastRefusalForTest()).isEqualTo(KvasirLocal.keyUnsendable()).doesNotContain("sk-SECRET");
        assertThat(spy.urls).isEmpty();
    }

    @Test
    @DisplayName("a failure longer than the LCD is kept whole for VIEW")
    void aFailureIsKeptWholeForView() {
        assertThat(KvasirLocal.save("http://localhost:11434/v1", "llama3.2", "")).isEmpty();
        Spy spy = new Spy();
        String sentence = "The server at localhost:11434 answered 404 (not found) when asked for the model llama3.2. "
                + "Check the model name, and that the address ends where the API of the server begins, usually /v1.";
        spy.toThrow = new IOException(sentence);
        KvasirDevice device = wired(spy, null);
        assertThat(device.consult(true).replace('\n', ' ')).isEqualTo(sentence);
        assertThat(device.lastRefusalForTest()).isEqualTo(sentence);
    }

    @Test
    @DisplayName("an answer from a server that is no longer the one stored says so on the LCD, and the full text carries both")
    void anAnswerFromTheFormerServerSaysSo() {
        assertThat(KvasirLocal.save("https://gateway.example.com/v1", "corp-model", "")).isEmpty();
        Spy spy = new Spy();
        // the address is changed while the model is answering
        spy.whileAnswering = () ->
                assertThat(KvasirLocal.save("http://localhost:11434/v1", "llama3.2", "")).isEmpty();
        KvasirDevice device = wired(spy, null);
        String status = device.consult(true);

        String note = "This answer came from the server at gateway.example.com:443, the address in force when "
                + "the question was asked. The address has been changed since.";
        assertThat(spy.urls).containsExactly("https://gateway.example.com/v1/chat/completions");
        assertThat(status.replace('\n', ' ')).isEqualTo(note);
        var convo = device.lastConversationForTest();
        var history = convo.history();
        assertThat(history.get(history.size() - 1).text())
                .as("the model's turn is the model's words and nothing else")
                .isEqualTo("The port is taken. Stop the other server.");
        assertThat(convo.noteUnder(history.size() - 1))
                .as("VIEW opens the conversation, and shows the note under the answer").isEqualTo(note);
        assertThat(convo.outgoing("and then?"))
                .as("a follow-up does not send the note back as something the model said")
                .noneMatch(turn -> turn.text().contains("This answer came from"));
    }

    @Test
    @DisplayName("THE LCD IS PLAIN, NOTHING ELSE IS: a markdown answer shows on the faceplate without its marks, and the conversation VIEW opens keeps it as the model wrote it")
    void onlyTheLcdLosesTheMarkdown() {
        assertThat(KvasirLocal.save("http://localhost:11434/v1", "llama3.2", "")).isEmpty();
        Spy spy = new Spy();
        spy.answer = "**Diagnosis:** The `/health` endpoint and the test disagree. It returns 503.\n\n"
                + "**Fix:**\n- Change `expect(200)` in `health_check.test.js`.";
        KvasirDevice device = wired(spy, null);
        String lcd = device.consult(true);

        assertThat(lcd).isEqualTo("Diagnosis: The /health endpoint and the test disagree.\n"
                + "Fix: Change expect(200) in health_check.test.js.");
        var history = device.lastConversationForTest().history();
        assertThat(history.get(history.size() - 1).text())
                .as("the conversation VIEW opens, which History and Copy read too").isEqualTo(spy.answer);
    }

    @Test
    @DisplayName("a hosted key of nothing but spaces is NO KEY on the LCD, and nothing is posted")
    void aKeyOfSpacesIsNoKey() {
        Spy spy = new Spy();
        KvasirDevice device = wired(spy, "   ".toCharArray());
        device.client = new KvasirClient(spy, () -> KvasirProvider.ANTHROPIC);

        assertThat(device.consult(true)).isEqualTo("NO API KEY \u2014 PRESS KEY\u2026 TO SET ONE");
        assertThat(spy.urls).isEmpty();
    }

    // ---- the cable path: one reading, checked and then sent -----------------

    /** A device on the cable path whose failure tape runs {@code inTheWindow} the first time it is read (the grace wait's place). */
    private static KvasirDevice cabled(Spy spy, char[] key, Runnable inTheWindow) {
        KvasirDevice device = wired(spy, key);
        device.autoRetryDelayMs = 0;
        java.util.concurrent.atomic.AtomicBoolean first = new java.util.concurrent.atomic.AtomicBoolean(true);
        var tape = device.failureSource;
        device.failureSource = () -> {
            if (first.getAndSet(false)) {
                inTheWindow.run();
            }
            return tape.get();
        };
        return device;
    }

    /** What the verdict LCD shows once the paint thread has caught up. */
    private static String lcd(KvasirDevice device) {
        String[] shown = new String[1];
        try {
            javax.swing.SwingUtilities.invokeAndWait(() -> shown[0] = device.verdictText());
        } catch (InterruptedException | java.lang.reflect.InvocationTargetException e) {
            throw new AssertionError(e);
        }
        return shown[0];
    }

    @Test
    @DisplayName("THE CABLE PATH, the control: consent checked, nothing changed, the auto-explain posts to the server it was checked against")
    void anAutoExplainPostsToTheServerItWasCheckedFor() {
        assertThat(KvasirLocal.save("http://localhost:11434/v1", "llama3.2", "")).isEmpty();
        Spy spy = new Spy();
        KvasirDevice device = cabled(spy, null, () -> { });
        device.consentCheck = () -> KvasirLocal.url().contains("localhost"); // a yes about this machine only

        assertThat(device.autoConsultNow()).isEqualTo("The port is taken. Stop the other server.");
        assertThat(spy.urls).containsExactly("http://localhost:11434/v1/chat/completions");
    }

    @Test
    @DisplayName("AN AUTO-EXPLAIN NEVER FOLLOWS A MOVED ADDRESS: changed between the consent check and the send, nothing is posted anywhere and the LCD says why")
    void anAutoExplainNeverFollowsAMovedAddress() {
        // measured 2026-12-23: consent held for this machine; the address was
        // changed to a gateway during the cable path's grace wait; the failure
        // was posted to the gateway, whose consent had never been checked
        assertThat(KvasirLocal.save("http://localhost:11434/v1", "llama3.2", "")).isEmpty();
        Spy spy = new Spy();
        KvasirDevice device = cabled(spy, null,
                () -> assertThat(KvasirLocal.save("https://gateway.example.com/v1", "corp-model", "")).isEmpty());
        device.consentCheck = () -> KvasirLocal.url().contains("localhost");

        assertThat(device.autoConsultNow()).as("no explanation").isNull();
        assertThat(spy.urls).as("posted nowhere: not to the new server, not to the old one").isEmpty();
        assertThat(lcd(device)).isEqualTo(KvasirDevice.AUTO_SETTINGS_MOVED);
    }

    @Test
    @DisplayName("EACH SETTING ALONE: the address moved and the model names kept, or one model name changed and the address kept, and the auto-explain is skipped")
    void eachSettingAloneSkipsTheAutoExplain() {
        // the test above moves the address AND the model, so a check that
        // forgot the address still passed it (mutant P05, 2026-12-23): the
        // address is the part the consent is about, so it is held alone here
        List<Runnable> moves = List.of(
                () -> assertThat(KvasirLocal.save("https://gateway.example.com/v1", "llama3.2", "big")).isEmpty(),
                () -> assertThat(KvasirLocal.save("http://localhost:11434/v1", "another", "big")).isEmpty(),
                () -> assertThat(KvasirLocal.save("http://localhost:11434/v1", "llama3.2", "bigger")).isEmpty());
        for (Runnable move : moves) {
            assertThat(KvasirLocal.save("http://localhost:11434/v1", "llama3.2", "big")).isEmpty();
            Spy spy = new Spy();
            KvasirDevice device = cabled(spy, null, move);
            device.consentCheck = () -> true;

            assertThat(device.autoConsultNow()).as("move %d", moves.indexOf(move)).isNull();
            assertThat(spy.urls).as("move %d", moves.indexOf(move)).isEmpty();
            assertThat(lcd(device)).isEqualTo(KvasirDevice.AUTO_SETTINGS_MOVED);
        }
    }

    @Test
    @DisplayName("AN AUTO-EXPLAIN NEVER FOLLOWS A SWITCHED PROVIDER: switched between the consent check and the send, no key goes anywhere")
    void anAutoExplainNeverFollowsASwitchedProvider() {
        // the second measured variant: the provider switched to a hosted
        // vendor in the window, and the failure went there with that vendor's key
        assertThat(KvasirLocal.save("http://localhost:11434/v1", "llama3.2", "")).isEmpty();
        Spy spy = new Spy();
        KvasirDevice device = cabled(spy, "sk-for-the-vendor".toCharArray(),
                () -> KvasirProvider.remember(KvasirProvider.OPENAI));
        // the device asks whichever provider is in force, as the shipped one does
        device.client = new KvasirClient(spy, KvasirProvider::configured);
        device.consentCheck = () -> KvasirProvider.configured() == KvasirProvider.LOCAL;

        assertThat(device.autoConsultNow()).isNull();
        assertThat(spy.urls).isEmpty();
        assertThat(spy.keys).isEmpty();
        assertThat(lcd(device)).isEqualTo(KvasirDevice.AUTO_SETTINGS_MOVED);
    }

    @Test
    @DisplayName("THE CONSENT IS CHECKED AGAINST THE SAME READING THAT IS SENT: a change that lands during the check itself cannot split the two")
    void theConsentCheckReadsThePin() {
        assertThat(KvasirLocal.save("http://localhost:11434/v1", "llama3.2", "")).isEmpty();
        Spy spy = new Spy();
        KvasirDevice device = cabled(spy, null, () -> { });
        device.consentCheck = () -> {
            // the address moves while the consent is being looked up...
            assertThat(KvasirLocal.save("https://gateway.example.com/v1", "corp-model", "")).isEmpty();
            // ...and the lookup still answers about the server this ask was opened for
            return KvasirLocal.url().contains("localhost");
        };

        assertThat(device.autoConsultNow()).isNull();
        assertThat(spy.urls).isEmpty();
        assertThat(lcd(device))
                .as("checked for this machine (so not 'needs consent'), then dropped because the address moved")
                .isEqualTo(KvasirDevice.AUTO_SETTINGS_MOVED);
    }

    // ---- stop, and the key lane ---------------------------------------------

    /** A transport that waits, as a model that is still loading does, until it is stopped. */
    private static final class Waiting implements KvasirClient.Transport {

        final java.util.concurrent.atomic.AtomicInteger posts = new java.util.concurrent.atomic.AtomicInteger();
        final java.util.concurrent.atomic.AtomicInteger stops = new java.util.concurrent.atomic.AtomicInteger();
        final java.util.concurrent.CountDownLatch entered = new java.util.concurrent.CountDownLatch(1);
        final java.util.concurrent.CountDownLatch stopped = new java.util.concurrent.CountDownLatch(1);

        @Override
        public String post(String url, String jsonBody, char[] apiKey) throws IOException {
            posts.incrementAndGet();
            entered.countDown();
            try {
                if (!stopped.await(30, java.util.concurrent.TimeUnit.SECONDS)) {
                    throw new IOException("the test never stopped this ask");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            throw new IOException("Stopped. The connection to localhost:11434 was closed.");
        }

        @Override
        public void stop() {
            stops.incrementAndGet();
            stopped.countDown();
        }
    }

    private static KvasirDevice wired(Waiting transport) {
        KvasirProvider.remember(KvasirProvider.LOCAL);
        KvasirDevice device = new KvasirDevice();
        device.client = new KvasirClient(transport, () -> KvasirProvider.LOCAL);
        device.failureSource = () -> Optional.of(
                new FailureContext("VERITAS", "npm test", 1, List.of("FAIL"), "app", 100));
        device.keySource = () -> null;
        device.consentCheck = () -> true;
        return device;
    }

    private static String lcdWhen(KvasirDevice device, java.util.function.Predicate<String> wanted) throws Exception {
        String[] shown = new String[1];
        for (int i = 0; i < 200; i++) {
            javax.swing.SwingUtilities.invokeAndWait(() -> shown[0] = device.verdictText());
            if (wanted.test(shown[0])) {
                return shown[0];
            }
            Thread.sleep(50);
        }
        return shown[0];
    }

    @Test
    @DisplayName("A SECOND PRESS OF EXPLAIN STOPS THE ASK: it does not start another, the transport is told to stop, the LCD says so, and the lane is free for the next press")
    void aSecondPressOfExplainStopsTheAsk() throws Exception {
        assertThat(KvasirLocal.save("http://localhost:11434/v1", "llama3.2", "")).isEmpty();
        Waiting transport = new Waiting();
        KvasirDevice device = wired(transport);

        javax.swing.SwingUtilities.invokeAndWait(device::pressExplain);
        assertThat(transport.entered.await(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        assertThat(lcdWhen(device, text -> text.contains("CONSULTING")))
                .as("while it waits, the LCD says how to stop").contains("EXPLAIN AGAIN TO STOP");
        assertThat(transport.stops.get()).isZero();

        javax.swing.SwingUtilities.invokeAndWait(device::pressExplain);

        assertThat(transport.stops.get()).as("the second press stopped the running ask").isEqualTo(1);
        assertThat(lcdWhen(device, text -> text.contains("Stopped.")).replace('\n', ' '))
                .contains("Stopped. The connection to localhost:11434 was closed.");
        assertThat(transport.posts.get()).as("and did not start a second one").isEqualTo(1);

        // the lane is free: the next press is a new ask. The LCD says
        // "Stopped." a moment before the ask is over, and a press in that
        // moment is one more stop
        for (int i = 0; i < 200 && device.askRunningForTest(); i++) {
            Thread.sleep(50);
        }
        assertThat(device.askRunningForTest()).as("the ask is over").isFalse();
        javax.swing.SwingUtilities.invokeAndWait(device::pressExplain);
        for (int i = 0; i < 200 && transport.posts.get() < 2; i++) {
            Thread.sleep(50);
        }
        assertThat(transport.posts.get()).isEqualTo(2);
    }

    @Test
    @DisplayName("THE KEY SAVE NEVER WAITS BEHIND AN ASK: a key stored while a model is still answering is stored at once, for the server it was typed for")
    void aKeySaveDoesNotWaitBehindARunningAsk() throws Exception {
        org.nmox.studio.rack.service.KvasirKeysFixture.inMemoryOnly(); // never the OS keychain
        assertThat(KvasirLocal.save("http://localhost:11434/v1", "llama3.2", "")).isEmpty();
        Waiting transport = new Waiting();
        KvasirDevice device = wired(transport);
        try {
            javax.swing.SwingUtilities.invokeAndWait(device::pressExplain);
            assertThat(transport.entered.await(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();

            // typed for the gateway and OK pressed; the stored address is another server by now
            var saving = device.storeKey(KvasirProvider.LOCAL, "sk-typed-now".toCharArray(), false,
                    "https://gateway.example.com:443");
            assertThat(saving.waitFinished(10_000)).as("stored while the ask is still running").isTrue();
            assertThat(transport.stops.get()).as("the ask is still waiting").isZero();
            // booleans, never the key itself: a failing comparison prints its actual value
            assertThat(org.nmox.studio.rack.service.KvasirKeysFixture.holds(
                    org.nmox.studio.rack.service.KvasirKeys.readLocalFor("https://gateway.example.com:443"),
                    "sk-typed-now")).isTrue();
            assertThat(org.nmox.studio.rack.service.KvasirKeys.readLocalFor("http://localhost:11434") == null)
                    .as("the server stored when the save ran is not the one the key was typed for").isTrue();
        } finally {
            device.stopNow();
            org.nmox.studio.rack.service.KvasirKeys.delete(KvasirProvider.LOCAL);
        }
    }

    @Test
    @DisplayName("THE KEY… FIELD IS ONE FIELD FOR FOUR PROVIDERS: picking another provider clears what was typed and the forget tick; an unsendable key says why and holds OK")
    void theKeyFieldDoesNotFollowTheProvider() throws Exception {
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            KvasirProvider.remember(KvasirProvider.ANTHROPIC);
            KvasirDevice.KeyForm form = new KvasirDevice.KeyForm();
            int[] told = {0};
            form.onValidity = () -> told[0]++;
            assertThat(form.chosen()).isEqualTo(KvasirProvider.ANTHROPIC);
            form.field.setText("sk-ant-typed-for-claude");
            form.forget.setSelected(true);

            form.provider.setSelectedIndex(KvasirProvider.OPENAI.ordinal());

            assertThat(form.field.getPassword())
                    .as("a key typed for Claude is not offered to ChatGPT").isEmpty();
            assertThat(form.forget.isSelected()).isFalse();
            assertThat(form.valid()).isTrue();

            form.field.setText("sk-SECRET\u200BKEY");
            assertThat(form.valid()).as("OK waits").isFalse();
            assertThat(form.keyCheck.getText()).isEqualTo(KvasirLocal.keyUnsendable()).doesNotContain("sk-SECRET");
            assertThat(form.keyCheck.getAccessibleContext().getAccessibleName()).isEqualTo("API key check");
            form.field.setText("sk-fine");
            assertThat(form.valid()).isTrue();
            assertThat(form.keyCheck.getText()).isEmpty();
            assertThat(told[0]).as("the dialog was told each time").isGreaterThanOrEqualTo(3);

            // the own-model provider with no model named: OK waits for that too
            form.provider.setSelectedIndex(KvasirProvider.LOCAL.ordinal());
            assertThat(form.field.getPassword().length).as("the key field is never filled in for the person").isZero();
            assertThat(form.valid()).isFalse();
        });
    }

    @Test
    @DisplayName("CONSENT GATE: a server on this machine is still asked about; no consent, no post")
    void consentStillGates() {
        assertThat(KvasirLocal.save("http://localhost:11434/v1", "llama3.2", "")).isEmpty();
        Spy spy = new Spy();
        assertThat(wired(spy, null).consult(false)).contains("NEEDS YOUR OK");
        assertThat(spy.urls).isEmpty();
    }

    @Test
    @DisplayName("a stored key rides to the transport as the key, and only there")
    void aStoredKeyIsHandedOver() {
        assertThat(KvasirLocal.save("https://gateway.example.com/v1", "m", "")).isEmpty();
        Spy spy = new Spy();
        wired(spy, "sk-gw".toCharArray()).consult(true);
        assertThat(spy.keys).containsExactly("sk-gw");
        assertThat(spy.urls.get(0)).doesNotContain("sk-gw");
        assertThat(spy.bodies.get(0)).doesNotContain("sk-gw");
    }

    @Test
    @DisplayName("a failed send shows ITS sentence on the LCD, wrapped to the LCD's width, not the one-line OFFLINE")
    void aFailureShowsItsSentence() {
        assertThat(KvasirLocal.save("http://localhost:11434/v1", "llama3.2", "")).isEmpty();
        Spy spy = new Spy();
        spy.toThrow = new IOException("Nothing is listening at localhost:11434. Is your model server running?");
        String status = wired(spy, null).consult(true);

        assertThat(status).doesNotContain("OFFLINE");
        assertThat(status.replace('\n', ' '))
                .isEqualTo("Nothing is listening at localhost:11434. Is your model server running?");
        assertThat(status.split("\n")).allSatisfy(line ->
                assertThat(line.length()).isLessThanOrEqualTo(KvasirDevice.LCD_COLUMNS));
        assertThat(status.split("\n").length).isGreaterThan(1);
    }

    @Test
    @DisplayName("wrapForLcd breaks at spaces only, keeps every word, and leaves a word longer than the line whole")
    void wrapForLcd() {
        assertThat(KvasirDevice.wrapForLcd("short")).isEqualTo("short");
        assertThat(KvasirDevice.wrapForLcd("  two   words  ")).isEqualTo("two words");
        String longWord = "x".repeat(KvasirDevice.LCD_COLUMNS + 10);
        assertThat(KvasirDevice.wrapForLcd("a " + longWord + " b")).isEqualTo("a\n" + longWord + "\nb");
        String exact = "a".repeat(27) + " " + "b".repeat(28);
        assertThat(exact.length()).isEqualTo(KvasirDevice.LCD_COLUMNS);
        assertThat(KvasirDevice.wrapForLcd(exact)).as("a line of exactly the width is one line").isEqualTo(exact);
        assertThat(KvasirDevice.wrapForLcd(exact + "c")).isEqualTo("a".repeat(27) + "\n" + "b".repeat(28) + "c");
    }

    @Test
    @DisplayName("the KEY… dialog asks for the own-model key as optional, and the hosted prompts are unchanged")
    void keyPrompt() {
        assertThat(KvasirDevice.keyPrompt(KvasirProvider.LOCAL)).isEqualTo(
                "API key for your own model server, only if it asks for one (stored in the OS keychain):");
        assertThat(KvasirDevice.keyPrompt(KvasirProvider.ANTHROPIC)).contains("Claude").contains("keychain");
        assertThat(KvasirDevice.depthNames(KvasirProvider.Depth.FAST)).endsWith("your own");
    }
}
