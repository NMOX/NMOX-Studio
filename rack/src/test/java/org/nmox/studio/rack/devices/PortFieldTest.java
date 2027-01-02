package org.nmox.studio.rack.devices;

import java.util.List;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.rack.engine.PortScanner.PortInfo;
import org.nmox.studio.rack.engine.PortScanner.Sweep;

import static org.assertj.core.api.Assertions.assertThat;

class PortFieldTest {

    private static final Sweep LOOK = new Sweep(List.of(new PortInfo(3000, 11, "node"),
            new PortInfo(5173, 12, "deno"), new PortInfo(5173, 13, "ruby")), null);

    private static Object selected(PortField field, int column) {
        int row = field.table.getSelectedRow();
        return row < 0 ? null : field.table.getValueAt(row, column);
    }

    @Test
    @DisplayName("opened for a port, its row is selected when the look comes back")
    void theWantedPort() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            PortField field = new PortField(null, 5173, sweep -> {
            });
            field.fill(new Sweep(List.of(), null));
            assertThat(selected(field, 0)).isNull();
            field.fill(LOOK);
            assertThat(selected(field, 0)).isEqualTo(5173);
            assertThat(selected(field, 2)).as("the first of the two that hold it").isEqualTo(12L);
        });
    }

    @Test
    @DisplayName("the row a person chose stays chosen through the next look: KILL asks about the selected one")
    void theChosenRow() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            PortField field = new PortField(null, 3000, sweep -> {
            });
            field.fill(LOOK);
            field.table.setRowSelectionInterval(2, 2);
            field.fill(LOOK);
            assertThat(selected(field, 2)).isEqualTo(13L);
            field.fill(new Sweep(List.of(new PortInfo(5173, 12, "deno")), null));
            assertThat(selected(field, 0)).as("it is gone, and nothing else takes its place").isNull();
        });
    }
}
