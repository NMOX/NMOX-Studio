package org.nmox.studio.rack.devices;

import java.awt.Color;
import java.awt.EventQueue;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.rack.JavaChild;
import org.nmox.studio.rack.model.Port;
import org.nmox.studio.rack.model.Rack;
import org.nmox.studio.rack.model.RackDevice;
import org.nmox.studio.rack.model.Signal;
import org.nmox.studio.rack.model.SignalType;
import org.nmox.studio.rack.ui.controls.LcdDisplay;
import org.nmox.studio.rack.ui.controls.Led;

import static org.assertj.core.api.Assertions.assertThat;

/** A line of a program's error stream is red on MONITOR when it comes over a cable, too (ledger 183). */
class MonitorOverACableTest {

    @TempDir
    Path projectDir;

    /** Writes one line on each stream. */
    public static final class Both {

        public static void main(String[] args) {
            System.out.println("all is well");
            System.err.println("something broke");
        }
    }

    private static final class Talker extends CommandDevice {

        private final CountDownLatch finished = new CountDownLatch(1);

        Talker() {
            super("talker", "TALKER", "TEST DEVICE", new Color(20, 20, 20), 1);
        }

        @Override
        protected List<String> buildCommand() {
            return JavaChild.command(Both.class);
        }

        private void inSteps(java.io.File dir) {
            launchSequence(List.of(new Step(buildCommand(), dir)));
        }

        @Override
        protected void onFinished(int code) {
            finished.countDown();
        }
    }

    private static final class Ear extends RackDevice {

        private final List<Signal> heard = new CopyOnWriteArrayList<>();

        Ear() {
            super("ear", "EAR", "TEST DEVICE", new Color(20, 20, 20), 1);
            addInPort("in", "IN", SignalType.DATA);
        }

        @Override
        public void receive(Port in, Signal signal) {
            heard.add(signal);
        }
    }

    private static <T> T field(Object of, String name, Class<T> type) throws Exception {
        Field f = of.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return type.cast(f.get(of));
    }

    /** Each line on the glass with its colour; null is the glass's own. */
    private static List<String> glass(ConsoleDevice monitor) throws Exception {
        LcdDisplay screen = field(monitor, "screen", LcdDisplay.class);
        List<String> lines = new ArrayList<>();
        Iterable<?> buffer = field(screen, "buffer", Iterable.class);
        synchronized (buffer) {
            for (Object entry : buffer) {
                var text = entry.getClass().getDeclaredMethod("text");
                var color = entry.getClass().getDeclaredMethod("color");
                text.setAccessible(true);
                color.setAccessible(true);
                lines.add(text.invoke(entry) + " " + (color.invoke(entry) == null ? "plain" : "red"));
            }
        }
        return lines;
    }

    @org.junit.jupiter.params.ParameterizedTest(name = "in steps: {0}")
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    @DisplayName("a cable carries which stream a line came from, from a device's run to whoever is patched in")
    void theCableSaysWhich(boolean inSteps) throws Exception {
        Files.writeString(projectDir.resolve("package.json"), "{}");
        Rack rack = new Rack();
        rack.setProjectDir(projectDir.toFile());
        try {
            Talker talker = new Talker();
            Ear ear = new Ear();
            rack.addDevice(talker);
            rack.addDevice(ear);
            assertThat(rack.connect(talker.getPort("out"), ear.getPort("in"))).isNotNull();
            if (inSteps) {
                talker.inSteps(projectDir.toFile());
            } else {
                talker.primaryAction();
            }
            assertThat(talker.finished.await(20, TimeUnit.SECONDS)).isTrue();
            rack.awaitRouterIdle();
            assertThat(ear.heard).contains(Signal.data("all is well"), Signal.line("something broke", true));
        } finally {
            rack.shutdown();
        }
    }

    @Test
    @DisplayName("a program that could not be started is an error line")
    void notStarted() {
        List<String> said = new CopyOnWriteArrayList<>();
        CountDownLatch over = new CountDownLatch(1);
        org.nmox.studio.rack.engine.CommandExecutor.run("none", projectDir.toFile(), java.util.Map.of(),
                List.of("nmox-no-such-program"), (org.nmox.studio.rack.engine.CommandExecutor.Lines) (line, err) -> said.add(err + " " + line),
                code -> over.countDown());
        assertThat(over.getCount()).as("said before run returns").isZero();
        assertThat(said).singleElement().asString().startsWith("true ").containsIgnoringCase("nmox-no-such-program");
    }

    @Test
    @DisplayName("the REPL says it too")
    void theRepl() throws Exception {
        Rack rack = new Rack();
        rack.setProjectDir(projectDir.toFile());
        try {
            ReplDevice repl = new ReplDevice();
            Ear ear = new Ear();
            rack.addDevice(repl);
            rack.addDevice(ear);
            assertThat(rack.connect(repl.getPort("out"), ear.getPort("in"))).isNotNull();
            var emitLine = ReplDevice.class.getDeclaredMethod("emitLine", String.class, boolean.class);
            emitLine.setAccessible(true);
            emitLine.invoke(repl, "42", false);
            emitLine.invoke(repl, "NameError", true);
            rack.awaitRouterIdle();
            assertThat(ear.heard).containsExactly(Signal.data("42"), Signal.line("NameError", true));
        } finally {
            rack.shutdown();
        }
    }

    @Test
    @DisplayName("over the cable an error line is red and lights ERR; any other is neither")
    void redAndLit() throws Exception {
        ConsoleDevice monitor = new ConsoleDevice();
        Led err = field(monitor, "errLed", Led.class);
        monitor.receive(monitor.getPort("in"), Signal.line("all is well", false));
        EventQueue.invokeAndWait(() -> { });
        assertThat(err.isOn()).isFalse();
        // looked at in the same event: the lamp goes out by itself
        boolean[] lit = new boolean[1];
        EventQueue.invokeAndWait(() -> {
            monitor.receive(monitor.getPort("in"), Signal.line("something broke", true));
            lit[0] = err.isOn();
        });
        assertThat(lit[0]).as("the ERR lamp").isTrue();
        assertThat(glass(monitor)).containsExactly("all is well plain", "something broke red");
    }
}
