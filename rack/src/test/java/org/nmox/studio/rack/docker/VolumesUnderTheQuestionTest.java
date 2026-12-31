package org.nmox.studio.rack.docker;

import java.awt.Component;
import java.awt.Container;
import java.awt.EventQueue;
import java.awt.SecondaryLoop;
import java.awt.Toolkit;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import javax.swing.JButton;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.nmox.studio.core.docker.DockerClient;
import org.openide.DialogDescriptor;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.util.Lookup;
import org.openide.util.lookup.Lookups;
import org.openide.util.lookup.ProxyLookup;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The refresh that comes every fifteen seconds runs under "Remove selected
 * volume(s)?" and empties the table: Yes removed nothing and said nothing.
 * The control is the same press with no refresh.
 */
class VolumesUnderTheQuestionTest {

    @TempDir Path tmp;

    private void volumes(String... names) throws IOException {
        StringBuilder sb = new StringBuilder();
        for (String n : names) {
            sb.append("{\"Name\":\"").append(n).append("\",\"Driver\":\"local\"}\n");
        }
        Files.writeString(tmp.resolve("volumes"), sb);
    }

    @ParameterizedTest(name = "a refresh under the question: {0}")
    @ValueSource(booleans = {false, true})
    void removeTheSelected(boolean refresh) throws Exception {
        volumes("aa", "bb", "cc");
        // a stand-in for the docker program: lists the file above, writes down what it is told to remove
        boolean windows = java.io.File.separatorChar == '\\';
        Path docker = Files.writeString(tmp.resolve(windows ? "docker.cmd" : "docker"), windows
                ? "@echo off\r\n"
                + "if \"%~1 %~2\"==\"volume ls\" type \"" + tmp.resolve("volumes") + "\"\r\n"
                + "if \"%~1 %~2\"==\"volume rm\" echo %*>> \"" + tmp.resolve("removed") + "\"\r\n"
                : "#!/bin/sh\n"
                + "if [ \"$1 $2\" = \"volume ls\" ]; then cat '" + tmp + "/volumes'; fi\n"
                + "if [ \"$1 $2\" = \"volume rm\" ]; then echo \"$*\" >> '" + tmp + "/removed'; fi\n");
        assertThat(windows || docker.toFile().setExecutable(true)).isTrue();
        Constructor<DockerClient> made = DockerClient.class.getDeclaredConstructor(String.class);
        made.setAccessible(true);
        DockerClient client = made.newInstance(docker.toString());
        DockerPanelTopComponent[] panel = new DockerPanelTopComponent[1];
        List<String> asked = new ArrayList<>();
        List<String> told = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            panel[0] = new DockerPanelTopComponent();
            set(panel[0], client);
            refreshVolumes(panel[0]);
            pumpUntilRows(panel[0], 3);
        });
        DialogDisplayer person = new DialogDisplayer() {
            @Override
            public Object notify(NotifyDescriptor d) {
                if (d instanceof NotifyDescriptor.Message) {
                    told.add("told");
                    return NotifyDescriptor.OK_OPTION;
                }
                asked.add("asked");
                if (refresh) {
                    try {
                        volumes("a0", "aa", "bb", "cc");
                    } catch (IOException e) {
                        throw new java.io.UncheckedIOException(e);
                    }
                    refreshVolumes(panel[0]); // what the 15 s timer does
                    pumpUntilRows(panel[0], 4);
                }
                return NotifyDescriptor.YES_OPTION;
            }

            @Override
            public java.awt.Dialog createDialog(DialogDescriptor d) {
                throw new UnsupportedOperationException();
            }
        };
        String[] before = new String[1];
        String[] after = new String[1];
        SwingUtilities.invokeAndWait(() -> Lookups.executeWith(
                new ProxyLookup(Lookups.singleton(person), Lookup.getDefault()), () -> {
            JTable table = (JTable) get(panel[0], "volumesTable");
            table.setRowSelectionInterval(1, 1);
            Container[] at = {table.getParent()};
            while (all(at[0], JButton.class).stream().noneMatch(b -> Bundle.DockerPanelTopComponent_remove().equals(b.getText()))) {
                at[0] = at[0].getParent();
            }
            before[0] = panel[0].statusText();
            all(at[0], JButton.class).stream().filter(b -> Bundle.DockerPanelTopComponent_remove().equals(b.getText()))
                    .findFirst().orElseThrow().doClick();
        }));
        SwingUtilities.invokeAndWait(() -> after[0] = panel[0].statusText());
        Path removed = tmp.resolve("removed");
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while ((!Files.exists(removed) || Files.size(removed) == 0) && System.nanoTime() < until) {
            Thread.onSpinWait();
        }
        assertThat(asked).hasSize(1);
        assertThat(Files.exists(removed) ? Files.readString(removed).strip() : "nothing, and said: "
                + (told.isEmpty() && before[0].equals(after[0]) ? "nothing" : after[0]))
                .as("the volume that was selected when it was asked").isEqualTo("volume rm bb");
    }

    private static void pumpUntilRows(DockerPanelTopComponent panel, int rows) {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (((JTable) get(panel, "volumesTable")).getRowCount() != rows && System.nanoTime() < until) {
            pump();
        }
    }

    private static void refreshVolumes(DockerPanelTopComponent panel) {
        try {
            Method m = DockerPanelTopComponent.class.getDeclaredMethod("refreshVolumesNetworks");
            m.setAccessible(true);
            m.invoke(panel);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void set(DockerPanelTopComponent panel, DockerClient docker) {
        try {
            Field f = DockerPanelTopComponent.class.getDeclaredField("client");
            f.setAccessible(true);
            f.set(panel, docker);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Object get(DockerPanelTopComponent panel, String name) {
        try {
            Field f = DockerPanelTopComponent.class.getDeclaredField(name);
            f.setAccessible(true);
            return f.get(panel);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void pump() {
        SecondaryLoop loop = Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
        EventQueue.invokeLater(loop::exit);
        loop.enter();
    }

    private static <T> List<T> all(Component root, Class<T> type) {
        List<T> out = new ArrayList<>();
        if (type.isInstance(root)) {
            out.add(type.cast(root));
        }
        if (root instanceof Container c) {
            for (Component child : c.getComponents()) {
                out.addAll(all(child, type));
            }
        }
        return out;
    }
}
