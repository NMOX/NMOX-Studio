package org.nmox.studio.rack.devices;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;
import javax.swing.SwingUtilities;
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
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * The device's own faults end in the device's own words.
 *
 * <p>Measured by the third review (2026-12-23): a key store that threw on
 * a press of EXPLAIN left the LCD on "CONSULTING KVASIR… / EXPLAIN AGAIN
 * TO STOP" for good, with the LED off; the same key store threw out of the
 * cable path onto the signal router's thread; a StackOverflowError while
 * the answer was read left the same stuck line; and a runtime fault after
 * the server had answered read "OFFLINE — COULD NOT REACH KVASIR", which
 * was untrue. Every end of an ask now sets a verdict, the verdict says
 * which side of the send the fault was on, and VIEW has the sentence.
 *
 * <p>Nothing here opens a socket, and no fault's own message is shown:
 * it can quote what it was given.
 */
class KvasirDeviceFaultTest {

    private static final String PLANTED = "sk-NOT-TO-BE-SHOWN";

    /** Answers, or throws what it is told to. */
    private static final class Spy implements KvasirClient.Transport {

        final AtomicInteger posts = new AtomicInteger();
        volatile RuntimeException boom;
        volatile Error error;

        @Override
        public String post(String url, String jsonBody, char[] apiKey) throws IOException {
            posts.incrementAndGet();
            if (boom != null) {
                throw boom;
            }
            if (error != null) {
                throw error;
            }
            return new JSONObject().put("choices", new JSONArray().put(new JSONObject().put("message",
                    new JSONObject().put("role", "assistant").put("content", "The port is taken.")))).toString();
        }
    }

    @BeforeEach
    @AfterEach
    void reset() {
        KvasirLocalFixture.forgetEverything();
    }

    private static KvasirDevice wired(Spy spy) {
        KvasirProvider.remember(KvasirProvider.LOCAL);
        assertThat(KvasirLocal.save("http://localhost:11434/v1", "llama3.2", "")).isEmpty();
        KvasirDevice device = new KvasirDevice();
        device.client = new KvasirClient(spy, () -> KvasirProvider.LOCAL);
        device.failureSource = () -> Optional.of(
                new FailureContext("VERITAS", "npm test", 1, List.of("FAIL"), "app", 100));
        device.keySource = () -> null;
        device.consentCheck = () -> true;
        device.autoRetryDelayMs = 0;
        return device;
    }

    /** The LCD once it shows what is wanted (bounded: ten seconds), else what it showed last. */
    private static String lcdWhen(KvasirDevice device, Predicate<String> wanted) throws Exception {
        String[] shown = new String[1];
        for (int i = 0; i < 200; i++) {
            SwingUtilities.invokeAndWait(() -> shown[0] = device.verdictText());
            if (wanted.test(shown[0])) {
                return shown[0];
            }
            Thread.sleep(50);
        }
        return shown[0];
    }

    /** The LCD once the ask is over: the LED is off, so the next press is an ask and not a stop. */
    private static String settled(KvasirDevice device) throws Exception {
        return lcdWhen(device, text -> !device.askRunningForTest() && !text.contains("CONSULTING"));
    }

    /** Everything logged while it is attached, as text: messages, parameters, and what was thrown. */
    private static final class Heard extends java.util.logging.Handler implements AutoCloseable {

        final List<String> said = new java.util.concurrent.CopyOnWriteArrayList<>();

        Heard() {
            java.util.logging.Logger.getLogger("").addHandler(this);
        }

        @Override
        public void publish(java.util.logging.LogRecord record) {
            said.add(String.valueOf(record.getMessage()));
            if (record.getParameters() != null) {
                for (Object parameter : record.getParameters()) {
                    said.add(String.valueOf(parameter));
                }
            }
            for (Throwable t = record.getThrown(); t != null; t = t.getCause()) {
                said.add(String.valueOf(t));
            }
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
            java.util.logging.Logger.getLogger("").removeHandler(this);
        }
    }

    private static void press(KvasirDevice device) throws Exception {
        SwingUtilities.invokeAndWait(device::pressExplain);
    }

    @Test
    @DisplayName("THE BUTTON, A KEY STORE THAT THROWS: the LCD leaves CONSULTING for the fault's own line, VIEW has the sentence that nothing was sent, nothing was posted, and the next press asks")
    void aKeyStoreThatThrowsOnAPressIsSaid() throws Exception {
        Spy spy = new Spy();
        KvasirDevice device = wired(spy);
        device.keySource = () -> {
            throw new IllegalStateException("keychain fell over: " + PLANTED);
        };

        try (Heard heard = new Heard()) {
            press(device);

            assertThat(settled(device)).isEqualTo(KvasirDevice.FAULT_UNSENT)
                    .contains("NOTHING WAS SENT").doesNotContain(PLANTED);
            assertThat(device.lastRefusalForTest()).isEqualTo(KvasirClient.FAULT_BEFORE_SEND);
            assertThat(spy.posts.get()).isZero();
            assertThat(heard.said).as("the fault was logged by its type").anyMatch(
                    line -> line.contains("IllegalStateException"));
            assertThat(heard.said).as("the fault's own message reached no log: it can quote a key")
                    .noneMatch(line -> line.contains(PLANTED));
        }

        device.keySource = () -> null;
        press(device);
        assertThat(lcdWhen(device, text -> text.contains("The port is taken."))).contains("The port is taken.");
        assertThat(spy.posts.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("THE CABLE, A KEY STORE THAT THROWS: nothing is thrown at the signal router; the LCD says the fault and that nothing was sent")
    void theCablePathSaysAFaultInsteadOfThrowing() throws Exception {
        Spy spy = new Spy();
        KvasirDevice device = wired(spy);
        device.keySource = () -> {
            throw new IllegalStateException("keychain fell over: " + PLANTED);
        };

        assertThatCode(device::autoConsultNow).doesNotThrowAnyException();

        assertThat(settled(device)).isEqualTo(KvasirDevice.FAULT_UNSENT);
        assertThat(device.lastRefusalForTest()).isEqualTo(KvasirClient.FAULT_BEFORE_SEND);
        assertThat(spy.posts.get()).isZero();
    }

    @Test
    @DisplayName("THE CABLE, A CONSENT STORE THAT THROWS: the check runs on the signal router's thread, and its fault is a line on the LCD too")
    void aConsentCheckThatThrowsOnTheCableIsSaid() throws Exception {
        Spy spy = new Spy();
        KvasirDevice device = wired(spy);
        device.consentCheck = () -> {
            throw new IllegalStateException("preferences fell over");
        };

        assertThatCode(device::autoConsultNow).doesNotThrowAnyException();

        assertThat(settled(device)).isEqualTo(KvasirDevice.FAULT_UNSENT);
        assertThat(spy.posts.get()).isZero();
    }

    @Test
    @DisplayName("A RUNTIME FAULT AFTER THE SERVER WAS ASKED IS NOT 'OFFLINE': consult hands back the fault's own line, VIEW says the answer could not be read, and the fault's message is in neither")
    void aRuntimeFaultAfterTheSendIsNotOffline() throws Exception {
        Spy spy = new Spy();
        spy.boom = new StringIndexOutOfBoundsException("begin 7, end 3, length 48: " + PLANTED);
        KvasirDevice device = wired(spy);

        String status = device.consult(true);

        assertThat(status).isEqualTo(KvasirDevice.FAULT_SENT)
                .contains("THE ANSWER COULD NOT BE READ").doesNotContain("OFFLINE").doesNotContain(PLANTED);
        assertThat(device.lastRefusalForTest()).isEqualTo(KvasirClient.FAULT_AFTER_SEND);
        assertThat(spy.posts.get()).isEqualTo(1);
        assertThat(settled(device)).isEqualTo(KvasirDevice.FAULT_SENT);
    }

    @Test
    @DisplayName("A STACK OVERFLOW WHILE ANSWERING: consult returns a line instead of throwing, the button's LCD leaves CONSULTING, and the press after it asks again")
    void aStackOverflowWhileAnsweringIsSaid() throws Exception {
        Spy spy = new Spy();
        spy.error = new StackOverflowError();
        KvasirDevice device = wired(spy);

        assertThat(device.consult(true)).isEqualTo(KvasirDevice.FAULT_SENT);

        press(device);
        assertThat(lcdWhen(device, text -> spy.posts.get() == 2 && !text.contains("CONSULTING")))
                .isEqualTo(KvasirDevice.FAULT_SENT);

        spy.error = null;
        assertThat(settled(device)).isEqualTo(KvasirDevice.FAULT_SENT);
        press(device);
        assertThat(lcdWhen(device, text -> text.contains("The port is taken."))).contains("The port is taken.");
        assertThat(spy.posts.get()).isEqualTo(3);
    }

    @Test
    @DisplayName("AN ERROR NO ASK MAY SWALLOW STILL ENDS THE ASK ON THE LCD: it is thrown on, and the lane's finally replaces CONSULTING all the same")
    void anErrorThatIsThrownOnStillEndsTheAsk() throws Exception {
        Spy spy = new Spy();
        KvasirDevice device = wired(spy);
        device.keySource = () -> {
            throw new InternalError("a virtual machine error, thrown by a test");
        };

        press(device);

        assertThat(settled(device)).as("the LCD does not stay on CONSULTING").isEqualTo(KvasirDevice.FAULT_UNSENT);
        assertThat(device.lastRefusalForTest()).as("VIEW has the sentence all the same")
                .isEqualTo(KvasirClient.FAULT_BEFORE_SEND);
        assertThat(spy.posts.get()).isZero();
    }

    @Test
    @DisplayName("WHICH LINE FOR WHICH CASE: the two fault lines differ, neither is the OFFLINE line, and each fits the LCD")
    void theTwoLinesAreTheirOwn() {
        assertThat(KvasirDevice.FAULT_UNSENT).isNotEqualTo(KvasirDevice.FAULT_SENT);
        for (String line : new String[] {KvasirDevice.FAULT_UNSENT, KvasirDevice.FAULT_SENT}) {
            assertThat(line).doesNotContain("OFFLINE").contains("A FAULT IN THIS APP");
            for (String row : line.split("\n")) {
                assertThat(row.length()).as(row).isLessThanOrEqualTo(KvasirDevice.LCD_COLUMNS);
            }
        }
    }
}
