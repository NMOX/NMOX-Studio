package org.nmox.studio.apiclient.ui;

import java.awt.Dialog;
import java.awt.EventQueue;
import java.awt.SecondaryLoop;
import java.awt.Toolkit;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.Function;
import javax.swing.SwingUtilities;
import org.openide.DialogDescriptor;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.util.Lookup;
import org.openide.util.lookup.Lookups;
import org.openide.util.lookup.ProxyLookup;

import static org.assertj.core.api.Assertions.assertThat;

/** Whoever sits before the window: answers its dialogs, in order. One that nobody expected fails the test. */
final class Person extends DialogDisplayer {

    private final Deque<Function<NotifyDescriptor, Object>> answers = new ArrayDeque<>();
    /** What each dialog said: a message's words, or the title of a form. */
    final List<String> read = new ArrayList<>();

    Person then(Function<NotifyDescriptor, Object> answer) {
        answers.add(answer);
        return this;
    }

    /** Reads a message and closes it. */
    Person reads() {
        return then(d -> {
            assertThat(d).isInstanceOf(NotifyDescriptor.Message.class);
            return NotifyDescriptor.OK_OPTION;
        });
    }

    /** Types into the one line that is asked for, and presses OK. */
    Person types(String text) {
        return then(d -> {
            ((NotifyDescriptor.InputLine) d).setInputText(text);
            return NotifyDescriptor.OK_OPTION;
        });
    }

    /**
     * Makes the gesture on the event thread, and stays until what it began on
     * a worker has been handed back there: a message that a worker's end puts
     * up is answered here too.
     */
    void does(Runnable gesture) throws Exception {
        Throwable[] thrown = new Throwable[1];
        SwingUtilities.invokeAndWait(() -> Lookups.executeWith(
                new ProxyLookup(Lookups.singleton(this), Lookup.getDefault()), () -> {
                    try {
                        gesture.run();
                        SecretWindowFixture.awaitReaders();
                        SecondaryLoop rest = Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
                        EventQueue.invokeLater(rest::exit);
                        rest.enter();
                    } catch (RuntimeException | AssertionError e) {
                        thrown[0] = e;
                    }
                }));
        if (thrown[0] != null) {
            throw new AssertionError(thrown[0]);
        }
        assertThat(answers).as("dialogs that never came").isEmpty();
    }

    @Override
    public Object notify(NotifyDescriptor d) {
        read.add(d instanceof NotifyDescriptor.Message ? words(d.getMessage()) : d.getTitle());
        assertThat(answers).as("a dialog nobody expected: %s", read).isNotEmpty();
        return answers.poll().apply(d);
    }

    private static String words(Object message) {
        if (message instanceof javax.swing.text.JTextComponent text) {
            return text.getText();
        }
        if (message instanceof javax.swing.JLabel label) {
            return label.getText();
        }
        if (message instanceof java.awt.Container container) {
            StringBuilder all = new StringBuilder();
            for (java.awt.Component inner : container.getComponents()) {
                all.append(words(inner));
            }
            return all.toString();
        }
        return message instanceof java.awt.Component ? "" : String.valueOf(message);
    }

    @Override
    public Dialog createDialog(DialogDescriptor descriptor) {
        throw new AssertionError("not expected");
    }

    /** Presses the item of a menu that carries these words. */
    static void press(javax.swing.JPopupMenu menu, String words) {
        item(menu, words).doClick(0);
    }

    static javax.swing.JMenuItem item(javax.swing.JPopupMenu menu, String words) {
        for (java.awt.Component c : menu.getComponents()) {
            if (c instanceof javax.swing.JMenuItem item && item.getText().contains(words)) {
                return item;
            }
        }
        throw new AssertionError("no such item: " + words);
    }
}
