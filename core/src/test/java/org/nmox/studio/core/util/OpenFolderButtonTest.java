package org.nmox.studio.core.util;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.event.ActionEvent;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.AbstractAction;
import javax.swing.JButton;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class OpenFolderButtonTest {

    @Test
    @DisplayName("It carries the action's name, runs it, and is there only while there is no project")
    void theButton() {
        AtomicInteger opened = new AtomicInteger();
        JButton button = OpenFolderButton.of(new AbstractAction("Open &Folder…") {
            @Override
            public void actionPerformed(ActionEvent e) {
                opened.incrementAndGet();
            }
        });
        assertThat(button.isVisible()).isFalse();
        OpenFolderButton.show(button, true);
        assertThat(button.isVisible()).isTrue();
        assertThat(button.getText()).isEqualTo("Open Folder…");
        button.doClick();
        assertThat(opened).hasValue(1);
        OpenFolderButton.show(button, false);
        assertThat(button.isVisible()).isFalse();
    }

    @Test
    @DisplayName("Without the action there is no button, not an empty one")
    void withoutTheAction() {
        JButton button = OpenFolderButton.of(null);
        assertThat(button.getAccessibleContext().getAccessibleName()).isNotEmpty();
        OpenFolderButton.show(button, true);
        assertThat(button.isVisible()).isFalse();
    }
}
