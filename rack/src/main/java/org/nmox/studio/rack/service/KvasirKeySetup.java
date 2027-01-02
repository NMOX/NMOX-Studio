package org.nmox.studio.rack.service;

import java.awt.BorderLayout;
import java.util.Arrays;
import java.util.Optional;
import java.util.function.BiConsumer;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import org.nmox.studio.core.util.PlainText;
import org.nmox.studio.rack.engine.KvasirClient;
import org.nmox.studio.rack.engine.KvasirLocal;
import org.nmox.studio.rack.engine.KvasirProvider;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.util.NbBundle;
import org.openide.util.RequestProcessor;

/**
 * Where KVASIR is given its key: one form, and every door that needs it opens
 * it. Until 3.24.31 only the rack device had it, so a person who asked from
 * the editor typed a question, was told that there is no key, and had to
 * mount a device to give one (and to type the question again).
 *
 * <p>{@link #whenReady} is asked before a question is, {@link #offer} says
 * what is missing with the button that mends it. A key is read and written
 * on a lane of this class, never on the paint thread: a keychain may wait for
 * its owner.
 */
@NbBundle.Messages({
    "KvasirKeySetup_title=KVASIR — AI and API key",
    "KvasirKeySetup_provider=AI provider",
    "KvasirKeySetup_key=API key",
    "KvasirKeySetup_check=API key check",
    "KvasirKeySetup_forget=Forget the stored key for this provider",
    "KvasirKeySetup_which=Which AI answers KVASIR, wherever you ask it:",
    "KvasirKeySetup_blankKeeps=Leave the key blank to keep the one already stored. No key is ever stored as plain text.",
    "# {0} - the company", "# {1} - its product",
    "KvasirKeySetup_keyFor={0} API key for {1}:",
    "KvasirKeySetup_keyForOwn=API key for your own model server, only if it asks for one:",
    "# {0} - the AI that answers, as its vendor names it",
    "KvasirKeySetup_noKey=KVASIR has no API key for {0} yet. Give it one, or choose another AI or a model on your own computer.",
    "KvasirKeySetup_setUp=Set Up KVASIR…",
    "KvasirKeySetup_notNow=Not Now"
})
public final class KvasirKeySetup {

    /** One thread, so two saves land in the order they were pressed. */
    static final RequestProcessor LANE = new RequestProcessor("nmox-kvasir-keys", 1);

    /** The newest save, so an ask pressed right after OK waits for the key it is about to need. */
    private static volatile RequestProcessor.Task newestSave;

    /** The question that waits to hear whether KVASIR has a key; a second press replaces it. */
    private static final java.util.concurrent.atomic.AtomicReference<Runnable> WAITING = new java.util.concurrent.atomic.AtomicReference<>();

    /** How long an ask waits for a key save in flight (a keychain unlock prompt) before going without. */
    static final long SAVE_WAIT_MS = 15_000;

    /** How a question is put. Package-private for the test that answers it. */
    static java.util.function.Function<NotifyDescriptor, Object> dialogs = question -> DialogDisplayer.getDefault().notify(question);

    private KvasirKeySetup() {
    }

    /** Waits, off the paint thread, for the key that is being stored. */
    public static void awaitSave() {
        RequestProcessor.Task saving = newestSave;
        if (saving == null || saving.isFinished()) {
            return;
        }
        try {
            saving.waitFinished(SAVE_WAIT_MS);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Runs {@code ask} on the paint thread once KVASIR has what it needs: at
     * once where it has, and after the form where it had not and the person
     * filled it in. Not at all after "Not Now".
     */
    public static void whenReady(Runnable ask) {
        if (WAITING.getAndSet(ask) != null) {
            return; // a keychain that waits for its owner is asked once, and the newest question is the one put
        }
        LANE.post(() -> {
            Optional<String> missing;
            try {
                missing = missing();
            } catch (RuntimeException | Error broken) {
                WAITING.set(null);
                throw broken;
            }
            SwingUtilities.invokeLater(() -> {
                Runnable newest = WAITING.getAndSet(null);
                if (missing.isEmpty()) {
                    newest.run();
                } else {
                    offer(missing.get(), () -> whenReady(newest));
                }
            });
        });
    }

    /** What keeps KVASIR from answering, in words for a person; empty where nothing does. Waits for the keychain. */
    static Optional<String> missing() {
        KvasirProvider provider = KvasirProvider.configured();
        char[] key = KvasirKeys.read();
        try {
            if (provider.needsKey() && KvasirClient.noKey(key)) {
                return Optional.of(Bundle.KvasirKeySetup_noKey(provider.label()));
            }
            return new KvasirClient().setupRefusal(key);
        } finally {
            if (key != null) {
                Arrays.fill(key, '\0');
            }
        }
    }

    /** Paint thread: says what is missing beside the button that opens the form; {@code then} runs when it was filled in. */
    public static void offer(String why, Runnable then) {
        Object setUp = Bundle.KvasirKeySetup_setUp();
        Object notNow = Bundle.KvasirKeySetup_notNow();
        String said = KvasirProvider.configured().noKey().equals(why) ? Bundle.KvasirKeySetup_noKey(KvasirProvider.configured().label()) : why;
        NotifyDescriptor question = new NotifyDescriptor(org.nmox.studio.core.util.PlainDialogs.plain(said, Bundle.KvasirKeySetup_title()),
                Bundle.KvasirKeySetup_title(), NotifyDescriptor.DEFAULT_OPTION, NotifyDescriptor.INFORMATION_MESSAGE,
                new Object[]{setUp, notNow}, setUp);
        if (setUp.equals(dialogs.apply(question))) {
            open(KvasirProvider.configured(), (provider, has) -> then.run());
        }
    }

    /**
     * Paint thread: the form. On OK the provider is remembered, the key goes
     * to the keychain on the lane, and {@code stored} is told on the paint
     * thread which provider it was and whether it has a key now. A blank key
     * keeps the one already stored, so that changing the provider asks for no
     * retyping; the checkbox is the explicit way to forget one.
     */
    public static void open(KvasirProvider shown, BiConsumer<KvasirProvider, Boolean> stored) {
        open(shown, null, stored);
    }

    /**
     * As {@link #open(KvasirProvider, BiConsumer)}, from a page that has the
     * own-model fields itself: the form goes on from what was typed there. A
     * key is kept for the server on screen, and with the stored address in the
     * form that was not the server the person had just named.
     */
    public static void open(KvasirProvider shown, KvasirLocalPanel page, BiConsumer<KvasirProvider, Boolean> stored) {
        KeyForm form = new KeyForm(shown);
        if (page != null) {
            form.local.continueFrom(page);
        }
        NotifyDescriptor nd = new NotifyDescriptor(form.panel, Bundle.KvasirKeySetup_title(),
                NotifyDescriptor.OK_CANCEL_OPTION, NotifyDescriptor.PLAIN_MESSAGE, null, null);
        // OK is offered only for something that can be saved: while the
        // own-model provider is picked and its address or model name is
        // refused, or the key typed is one no header can carry, the form
        // says why and the button waits
        form.onValidity = () -> nd.setValid(form.valid());
        nd.setValid(form.valid());
        if (dialogs.apply(nd) != NotifyDescriptor.OK_OPTION) {
            form.field.setText("");
            return;
        }
        accept(form, stored);
    }

    /** OK was pressed. */
    static void accept(KeyForm form, BiConsumer<KvasirProvider, Boolean> stored) {
        KvasirProvider chosen = form.chosen();
        char[] entered = form.field.getPassword();
        form.field.setText("");
        boolean drop = form.forget.isSelected();
        // the server the key was typed for is the one on screen at this
        // press. It is captured here, because the save runs later on its
        // own lane and the stored address may have been changed by then
        String keyServer = chosen == KvasirProvider.LOCAL ? form.local.typedScope() : "";
        // the address is saved BEFORE the provider is remembered and before
        // the key is: a key is bound to the server it is saved for, and a
        // provider nothing can reach must not become the one in force
        if (chosen == KvasirProvider.LOCAL && !form.local.save()) {
            Arrays.fill(entered, '\0');
            stored.accept(chosen, false);
            return;
        }
        KvasirProvider.remember(chosen);
        store(chosen, entered, drop, keyServer, has -> stored.accept(chosen, has));
    }

    /**
     * Stores (or forgets) a key on the lane. The array is wiped here.
     * {@code keyServer} is the own-model server the key was typed for,
     * captured when OK was pressed. {@code then} is told on the paint thread
     * whether there is a key now.
     */
    public static RequestProcessor.Task store(KvasirProvider chosen, char[] entered, boolean drop, String keyServer,
            java.util.function.Consumer<Boolean> then) {
        RequestProcessor.Task task = LANE.post(() -> {
            try {
                if (drop) {
                    KvasirKeys.delete(chosen);
                } else if (entered.length > 0 && chosen == KvasirProvider.LOCAL) {
                    KvasirKeys.saveLocalFor(keyServer, entered);
                } else if (entered.length > 0) {
                    KvasirKeys.save(chosen, entered);
                }
            } finally {
                Arrays.fill(entered, '\0');
            }
            boolean has = KvasirKeys.hasKey(chosen);
            SwingUtilities.invokeLater(() -> then.accept(has));
        });
        newestSave = task;
        return task;
    }

    /** The key field's caption; its sinks guard it with PlainText.plain (the markup-render law). */
    static String keyPrompt(KvasirProvider p) {
        return p == KvasirProvider.LOCAL ? Bundle.KvasirKeySetup_keyForOwn() : Bundle.KvasirKeySetup_keyFor(p.vendor(), p.product());
    }

    /**
     * The KEY… dialog's controls, built apart from the showing of them so a
     * test can type, pick and read what a person would.
     */
    static final class KeyForm {

        final KvasirProvider[] providers = KvasirProvider.values();
        final javax.swing.JComboBox<String> provider;
        final javax.swing.JPasswordField field;
        final javax.swing.JCheckBox forget;
        final KvasirLocalPanel local;
        /** Says why a typed key cannot be used, as it is typed; never the key. */
        final JTextArea keyCheck;
        final javax.swing.JPanel panel;
        /** Told whenever {@link #valid()} may have changed. */
        Runnable onValidity = () -> { };

        KeyForm(KvasirProvider shown) {
            String[] labels = new String[providers.length];
            for (int i = 0; i < providers.length; i++) {
                labels[i] = providers[i].label();
            }
            provider = new javax.swing.JComboBox<>(labels);
            provider.setSelectedIndex(shown.ordinal());
            provider.getAccessibleContext().setAccessibleName(Bundle.KvasirKeySetup_provider());
            field = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new javax.swing.JPasswordField(28));
            field.getAccessibleContext().setAccessibleName(Bundle.KvasirKeySetup_key());
            forget = new javax.swing.JCheckBox(Bundle.KvasirKeySetup_forget());
            javax.swing.JLabel keyLabel = new javax.swing.JLabel(PlainText.plain(keyPrompt(chosen())));
            // the own-model provider's address and model names: one panel,
            // the same one Options shows, in force only while that provider
            // is the one picked above it
            local = new KvasirLocalPanel();
            local.setTypedKey(field::getPassword);
            keyCheck = org.nmox.studio.core.util.PlainDialogs.plain("", Bundle.KvasirKeySetup_check());

            javax.swing.JPanel keys = new javax.swing.JPanel(new java.awt.GridLayout(0, 1, 0, 6));
            keys.add(new javax.swing.JLabel(Bundle.KvasirKeySetup_which()));
            keys.add(provider);
            keys.add(keyLabel);
            keys.add(field);
            keys.add(keyCheck);
            keys.add(forget);
            keys.add(new javax.swing.JLabel(
                    Bundle.KvasirKeySetup_blankKeeps()));
            panel = new javax.swing.JPanel(new BorderLayout(0, 12));
            panel.add(keys, BorderLayout.PAGE_START);
            panel.add(local, BorderLayout.CENTER);

            local.setOnChange(this::settle);
            field.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
                @Override
                public void insertUpdate(javax.swing.event.DocumentEvent e) {
                    settle();
                }

                @Override
                public void removeUpdate(javax.swing.event.DocumentEvent e) {
                    settle();
                }

                @Override
                public void changedUpdate(javax.swing.event.DocumentEvent e) {
                    settle();
                }
            });
            provider.addActionListener(e -> {
                keyLabel.setText(PlainText.plain(keyPrompt(chosen())));
                // one field serves four providers. Whatever was typed in it
                // was typed for the provider shown at the time, and so was
                // the "forget" tick: neither follows the choice to another
                // provider (a Claude key typed, then ChatGPT picked, then
                // OK, used to store the Claude key as the ChatGPT key)
                field.setText("");
                forget.setSelected(false);
                local.setActive(chosen() == KvasirProvider.LOCAL);
                settle();
            });
            local.setActive(chosen() == KvasirProvider.LOCAL);
            settle();
        }

        KvasirProvider chosen() {
            return providers[provider.getSelectedIndex()];
        }

        /** Whether OK may be pressed: the own-model fields are lawful if in force, and the key can be sent. */
        boolean valid() {
            char[] typed = field.getPassword();
            try {
                return (chosen() != KvasirProvider.LOCAL || local.refusal().isEmpty())
                        && KvasirLocal.keyRefusal(typed).isEmpty();
            } finally {
                Arrays.fill(typed, '\0');
            }
        }

        private void settle() {
            char[] typed = field.getPassword();
            keyCheck.setText(KvasirLocal.keyRefusal(typed).orElse(""));
            Arrays.fill(typed, '\0');
            onValidity.run();
        }
    }
}
