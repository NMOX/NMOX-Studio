package org.nmox.studio.rack.devices;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntConsumer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.core.spi.device.DeviceFace;
import org.nmox.studio.core.spi.device.DeviceLogic;
import org.nmox.studio.core.spi.device.DeviceServices;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What a device read from a file does when its buttons are pressed: which jack
 * pulses after which end, and what a press does to the command that runs.
 */
class DeviceFileRunsTest {

    /** A host that starts nothing and writes down what it was asked for. */
    private static final class Host {

        final List<List<String>> started = new ArrayList<>();
        final List<IntConsumer> ends = new ArrayList<>();
        final List<String> pulses = new ArrayList<>();
        final Map<String, Runnable> buttons = new HashMap<>();
        final Map<String, Boolean> lamps = new HashMap<>();
        String screen = "";
        boolean refuses;
        int last = -1;
        DeviceLogic logic;

        Host(String json) {
            DeviceFile.Result read = DeviceFile.read(json);
            assertThat(read.problem()).isNull();
            DeviceFace face = of(DeviceFace.class, (name, args) -> switch (name) {
                case "button" -> of(DeviceFace.ButtonHandle.class, (n, a) -> n.equals("onPress") ? buttons.put((String) args[0], (Runnable) a[0]) : null);
                case "led" -> of(DeviceFace.LedHandle.class, (n, a) -> n.equals("setOn") ? lamps.put((String) args[0], (Boolean) a[0]) : null);
                case "lcd" -> of(DeviceFace.LcdHandle.class, (n, a) -> {
                    screen = n.equals("setText") ? (String) a[0] : screen;
                    return screen;
                });
                case "knob" -> of(DeviceFace.KnobHandle.class, (n, a) -> ((String[]) args[2])[0]);
                default -> throw new AssertionError(name);
            });
            DeviceServices services = of(DeviceServices.class, (name, args) -> {
                switch (name) {
                    case "exec" -> {
                        IntConsumer end = (IntConsumer) args[2];
                        if (refuses) {
                            end.accept(-1);
                            return null;
                        }
                        started.add((List<String>) args[0]);
                        ends.add(end);
                        last = ends.size() - 1;
                    }
                    case "emitTrigger" -> pulses.add(args[0] + " " + args[1]);
                    case "isRunning" -> {
                        return last >= 0;
                    }
                    default -> { }
                }
                return null;
            });
            logic = new JsonDeviceExtension(read.device()).build(face, services);
        }

        void end(int run, int code) {
            if (run == last) {
                last = -1;
            }
            ends.get(run).accept(code);
        }
    }

    private interface Answer {

        Object to(String method, Object[] args);
    }

    private static <T> T of(Class<T> type, Answer answer) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, args) -> {
            Object given = answer.to(method.getName(), args);
            return method.getReturnType() == void.class ? null : given;
        }));
    }

    private static String text(String emits) {
        return """
                {"id":"com.example.runs","title":"RUNS","tagline":"t","category":"AUTOMATE",
                 "usage":"UP changes something and takes its time, and STATUS looks at it.\\nPatch DONE onward to start the next one when it has ended.",
                 "knobs":[{"key":"env","label":"ENV","options":["test"]}],
                 "ports":[{"id":"up","label":"UP","direction":"IN","signal":"TRIGGER"},
                   {"id":"look","label":"LOOK","direction":"IN","signal":"TRIGGER"},
                   {"id":"done","label":"DONE","direction":"OUT","signal":"TRIGGER"},
                   {"id":"bad","label":"BAD","direction":"OUT","signal":"TRIGGER"}],
                 "buttons":[{"label":"UP","role":"MUTATE","command":["tool","{{ env }}"],"trigger":"up",%s},
                   {"label":"STATUS","role":"QUERY","command":["tool","status"],"trigger":"look"},
                   {"label":"LIST","role":"QUERY","command":["tool","list"]}]}
                """.formatted(emits);
    }

    @Test
    @DisplayName("emit pulses after every end, emitOk only when it worked, emitFail only when it failed")
    void pulses() {
        for (String[] row : new String[][]{{"\"emit\":\"done\"", "done true", "done false"}, {"\"emitOk\":\"done\"", "done true", ""},
            {"\"emitFail\":\"bad\"", "", "bad false"}, {"\"emitOk\":\"done\",\"emitFail\":\"bad\"", "done true", "bad false"}}) {
            for (int code : new int[]{0, 1}) {
                Host host = new Host(text(row[0]));
                host.logic.onTrigger("up", true);
                host.end(0, code);
                assertThat(String.join(",", host.pulses)).as(row[0] + " after " + code).isEqualTo(row[code + 1]);
            }
        }
        for (String when : new String[]{"emit", "emitOk", "emitFail"}) {
            assertThat(DeviceFile.read(text("\"" + when + "\":\"ghost\"")).problem()).as(when).contains("emits \"ghost\"");
        }
    }

    @Test
    @DisplayName("a button that only looks does not end a command that changes something, by hand or by cable; another that changes does")
    void looking() {
        Host host = new Host(text("\"emitOk\":\"done\""));
        host.buttons.get("UP").run();
        host.buttons.get("STATUS").run();
        host.logic.onTrigger("look", true);
        assertThat(host.started).as("only what was pressed first").containsExactly(List.of("tool", "test"));
        assertThat(host.screen).contains("UP").contains("STILL RUNS");
        host.end(0, 0);
        host.buttons.get("STATUS").run();
        host.buttons.get("LIST").run();
        assertThat(host.started).as("one look may replace another").hasSize(3);
        host.buttons.get("UP").run();
        assertThat(host.started).as("and a change replaces a look").hasSize(4);
        host.buttons.get("UP").run();
        assertThat(host.started).hasSize(5);
    }

    @Test
    @DisplayName("the end of a run that was replaced says nothing for the one that runs")
    void replaced() {
        Host host = new Host(text("\"emit\":\"done\""));
        host.buttons.get("UP").run();
        host.buttons.get("UP").run();
        host.end(0, 143);
        assertThat(host.pulses).isEmpty();
        assertThat(host.lamps).containsEntry("RUN", true).containsEntry("FAIL", false);
        host.end(1, 0);
        assertThat(host.pulses).containsExactly("done true");
        assertThat(host.lamps).containsEntry("RUN", false);
    }

    @Test
    @DisplayName("a start that is refused leaves the one that runs its place")
    void refused() {
        Host host = new Host(text("\"emitOk\":\"done\""));
        host.buttons.get("UP").run();
        host.refuses = true;
        host.buttons.get("UP").run();
        host.refuses = false;
        assertThat(host.lamps).containsEntry("RUN", true);
        host.buttons.get("STATUS").run();
        assertThat(host.started).as("UP still runs").hasSize(1);
        host.end(0, 0);
        assertThat(host.pulses).containsExactly("done true");
    }

    @Test
    @DisplayName("no device we hand out calls a jack a promise of success and pulses it after a failure")
    void ours() throws Exception {
        for (String folder : new String[]{"../examples/devices.d", "../examples/community/devices.d"}) {
            try (java.util.stream.Stream<Path> files = Files.list(Path.of(folder))) {
                for (Path file : files.filter(f -> f.toString().endsWith(".json")).toList()) {
                    for (DeviceFile.Button button : DeviceFile.read(Files.readString(file)).device().buttons()) {
                        // CHRONICLE's DONE says that the log was read, and promises nothing of how
                        if (!file.endsWith("chronicle.json")) {
                            assertThat(button.emit()).as(file + ", " + button.label() + ": emitOk, or a reason here").isNull();
                        }
                    }
                }
            }
        }
    }
}
