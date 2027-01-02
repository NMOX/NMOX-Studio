package org.nmox.studio.rack.projectstudio;

import java.awt.EventQueue;
import java.awt.event.ActionListener;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.swing.Icon;
import javax.swing.JComponent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openide.awt.Notification;
import org.openide.awt.NotificationDisplayer;
import org.openide.util.Lookup;
import org.openide.util.lookup.Lookups;
import org.openide.util.lookup.ProxyLookup;

import static org.assertj.core.api.Assertions.assertThat;

/** What comes after Create: the file to change, and one line about it. */
class FirstEditTest {

    @Test
    @DisplayName("the file is the one the walkthrough names; a person's own template, and a file that is gone, name none")
    void of(@TempDir Path work) throws Exception {
        File dir = work.resolve("my-page").toFile();
        ProjectTemplates.VANILLA.generate(dir, "my-page");
        File page = new File(dir, "index.html");
        assertThat(FirstEdit.of(ProjectTemplates.VANILLA, dir)).isEqualTo(page);
        assertThat(FirstEdit.of(new Object(), dir)).isNull();
        Files.delete(page.toPath());
        assertThat(FirstEdit.of(ProjectTemplates.VANILLA, dir)).isNull();
        assertThat(FirstEdit.open(page)).as("a file that is gone is not open, and nothing is thrown").isFalse();
    }

    @Test
    @DisplayName("the line names the project and the file as it lies in it")
    void say(@TempDir Path work) throws Exception {
        List<String> said = new ArrayList<>();
        NotificationDisplayer balloons = new NotificationDisplayer() {
            @Override
            public Notification notify(String title, Icon icon, String detail, ActionListener clicked, Priority priority) {
                said.add(title + " / " + detail);
                return null;
            }

            @Override
            public Notification notify(String title, Icon icon, JComponent balloon, JComponent popup, Priority priority) {
                throw new UnsupportedOperationException();
            }
        };
        File dir = work.resolve("shop").toFile();
        File file = new File(new File(dir, "src"), "App.jsx");
        EventQueue.invokeAndWait(() -> Lookups.executeWith(new ProxyLookup(Lookups.singleton(balloons), Lookup.getDefault()),
                () -> FirstEdit.say(file, dir)));
        assertThat(said).singleElement().asString().startsWith("shop was created / ").contains("F6")
                .contains("src" + File.separator + "App.jsx").doesNotContain(work.toString());
    }
}
