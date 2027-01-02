package org.nmox.studio.rack.service;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.rack.engine.AskKvasirEngine;
import org.nmox.studio.rack.engine.KvasirClient;
import org.nmox.studio.rack.engine.KvasirConversation;
import org.nmox.studio.rack.engine.KvasirLocal;
import org.nmox.studio.rack.engine.KvasirProvider;
import org.openide.NotifyDescriptor;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * KVASIR is asked for its key before a person types a question, one press
 * from the place where it is given, and a question that was typed all the
 * same is still there (3.24.31).
 */
class KvasirKeySetupTest {

    private final List<NotifyDescriptor> shown = new ArrayList<>();
    private Function<NotifyDescriptor, Object> dialogsBefore;
    private Function<String, String> envBefore;
    private KvasirProvider providerBefore;
    private boolean keyringBefore;

    @BeforeEach
    void nothingStored() {
        dialogsBefore = KvasirKeySetup.dialogs;
        envBefore = KvasirKeys.env;
        keyringBefore = KvasirKeys.keyringUsable;
        providerBefore = KvasirProvider.configured();
        KvasirKeys.keyringUsable = false; // never the OS keychain
        KvasirKeys.env = name -> null; // never this machine's own keys
        KvasirProvider.remember(KvasirProvider.ANTHROPIC);
        KvasirKeys.delete(KvasirProvider.ANTHROPIC);
    }

    @AfterEach
    void putBack() {
        KvasirKeys.delete(KvasirProvider.ANTHROPIC);
        KvasirKeySetup.dialogs = dialogsBefore;
        KvasirKeys.env = envBefore;
        KvasirKeys.keyringUsable = keyringBefore;
        KvasirProvider.remember(providerBefore);
    }

    /** The question's answer, and the key typed into the form that follows. */
    private void answer(boolean setUp, String key) {
        KvasirKeySetup.dialogs = question -> {
            shown.add(question);
            if (question.getMessage() instanceof JPanel form) {
                field(form).setText(key);
                return NotifyDescriptor.OK_OPTION;
            }
            return question.getOptions()[setUp ? 0 : 1];
        };
    }

    private static javax.swing.JPasswordField field(java.awt.Container in) {
        for (java.awt.Component c : in.getComponents()) {
            if (c instanceof javax.swing.JPasswordField field) {
                return field;
            }
            if (c instanceof java.awt.Container inner && field(inner) != null) {
                return field(inner);
            }
        }
        return null;
    }

    /** Runs what was asked for to its end, on both threads. */
    private static void settle() throws Exception {
        for (int i = 0; i < 4; i++) {
            CountDownLatch through = new CountDownLatch(1);
            KvasirKeySetup.LANE.post(through::countDown);
            assertThat(through.await(20, TimeUnit.SECONDS)).isTrue();
            SwingUtilities.invokeAndWait(() -> { });
        }
    }

    @Test
    @DisplayName("without a key the question is not asked; one press opens the form, and the key given there asks it")
    void theKeyBeforeTheQuestion() throws Exception {
        answer(true, "sk-ant-given");
        CountDownLatch asked = new CountDownLatch(1);
        List<Integer> dialogsSeen = new ArrayList<>();
        KvasirKeySetup.whenReady(() -> {
            dialogsSeen.add(shown.size());
            asked.countDown();
        });
        assertThat(asked.await(20, TimeUnit.SECONDS)).isTrue();
        assertThat(dialogsSeen).as("the question and the form came first").containsExactly(2);
        assertThat(String.valueOf(((javax.swing.text.JTextComponent) shown.get(0).getMessage()).getText()))
                .isEqualTo(Bundle.KvasirKeySetup_noKey(KvasirProvider.ANTHROPIC.label()));
        assertThat(KvasirKeysFixture.holds(KvasirKeys.read(KvasirProvider.ANTHROPIC), "sk-ant-given")).isTrue();

        KvasirKeySetup.whenReady(() -> dialogsSeen.add(shown.size()));
        settle();
        assertThat(dialogsSeen).as("with a key nothing is in the way").containsExactly(2, 2);
    }

    @Test
    @DisplayName("pressed twice while the keychain waits for its owner, the newest question is put, and once")
    void pressedTwice() throws Exception {
        answer(false, "never");
        List<String> ran = new java.util.concurrent.CopyOnWriteArrayList<>();
        CountDownLatch keychain = new CountDownLatch(1);
        KvasirKeySetup.LANE.post(() -> {
            try {
                keychain.await(20, TimeUnit.SECONDS);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            }
        });
        KvasirKeySetup.whenReady(() -> ran.add("first"));
        KvasirKeySetup.whenReady(() -> ran.add("second"));
        keychain.countDown();
        settle();
        assertThat(shown).as("one dialog for two presses").hasSize(1);

        KvasirKeys.save(KvasirProvider.ANTHROPIC, "sk-ant-given".toCharArray());
        CountDownLatch again = new CountDownLatch(1);
        KvasirKeySetup.LANE.post(() -> {
            try {
                again.await(20, TimeUnit.SECONDS);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            }
        });
        KvasirKeySetup.whenReady(() -> ran.add("third"));
        KvasirKeySetup.whenReady(() -> ran.add("fourth"));
        again.countDown();
        settle();
        assertThat(ran).containsExactly("fourth");
    }

    @Test
    @DisplayName("Not Now asks nothing, stores nothing and opens no form")
    void notNow() throws Exception {
        answer(false, "never");
        List<String> ran = new ArrayList<>();
        KvasirKeySetup.whenReady(() -> ran.add("asked"));
        settle();
        assertThat(ran).isEmpty();
        assertThat(shown).hasSize(1);
        assertThat(KvasirKeys.hasKey(KvasirProvider.ANTHROPIC)).isFalse();
    }

    @Test
    @DisplayName("a key of spaces is no key: the form closed with it leads back to the question, never to a silent nothing")
    void stillNoKey() throws Exception {
        int[] times = {0};
        KvasirKeySetup.dialogs = question -> {
            shown.add(question);
            return question.getMessage() instanceof JPanel ? NotifyDescriptor.OK_OPTION : question.getOptions()[times[0]++ == 0 ? 0 : 1];
        };
        List<String> ran = new ArrayList<>();
        KvasirKeySetup.whenReady(() -> ran.add("asked"));
        settle();
        assertThat(ran).isEmpty();
        assertThat(shown).as("asked, form, asked again").hasSize(3);
    }

    @Test
    @DisplayName("a question typed in the conversation window goes back into its field when there turns out to be no key")
    void theTypedQuestionSurvives() throws Exception {
        java.util.concurrent.CompletableFuture<String> offered = new java.util.concurrent.CompletableFuture<>();
        AskKvasirDialog[] window = new AskKvasirDialog[1];
        SwingUtilities.invokeAndWait(() -> {
            window[0] = new AskKvasirDialog(new KvasirConversation(new KvasirClient.CodeQuestion("a.js", "text/javascript", "let a", "")),
                    new AskKvasirEngine(new KvasirClient(), () -> null, c -> true));
            window[0].offerSetup = offered::complete;
            window[0].send("why does this loop end?");
        });
        assertThat(offered.get(10, java.util.concurrent.TimeUnit.SECONDS)).isEqualTo(KvasirProvider.configured().noKey());
        SwingUtilities.invokeAndWait(() -> { });
        assertThat(window[0].typed()).isEqualTo("why does this loop end?");
        assertThat(window[0].acceptsInput()).isTrue();
    }

    @Test
    @DisplayName("THE KEY… FIELD IS ONE FIELD FOR FOUR PROVIDERS: picking another provider clears what was typed and the forget tick; an unsendable key says why and holds OK")
    void theKeyFieldDoesNotFollowTheProvider() throws Exception {
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            KvasirProvider.remember(KvasirProvider.ANTHROPIC);
            KvasirKeySetup.KeyForm form = new KvasirKeySetup.KeyForm(KvasirProvider.ANTHROPIC);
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
            assertThat(form.keyCheck.getAccessibleContext().getAccessibleName()).isEqualTo(Bundle.KvasirKeySetup_check());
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
    @DisplayName("the KEY… dialog asks for the own-model key as optional, and a hosted one by its vendor and product")
    void keyPrompt() {
        assertThat(KvasirKeySetup.keyPrompt(KvasirProvider.LOCAL)).isEqualTo(
                "API key for your own model server, only if it asks for one:");
        assertThat(KvasirKeySetup.keyPrompt(KvasirProvider.ANTHROPIC)).contains("Claude").contains("Anthropic");
    }
}
