package org.nmox.studio.rack.devices;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.core.spi.device.DeviceCategory;
import org.nmox.studio.core.spi.device.DeviceFace;
import org.nmox.studio.core.spi.device.PortSpec;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The judge on a device file. Every refusal here is a device that would
 * otherwise reach a user's shelf carrying a control whose label lies, or
 * a command they did not mean to run.
 */
class DeviceFileTest {

    /** The shelf law wants two lines and more than 60 characters. */
    private static final String USAGE =
            "GO runs the build for the dialled mode and lights FAIL on a bad exit.\n"
            + "Patch DONE onward to chain another device after it.";

    private static String json(String body) {
        return "{\"id\":\"com.example.build\",\"title\":\"BUILD\",\"tagline\":\"builds it\","
                + "\"category\":\"AUTOMATE\",\"usage\":\"" + USAGE.replace("\n", "\\n") + "\","
                + body + "}";
    }

    private static final String ONE_BUTTON =
            "\"buttons\":[{\"label\":\"GO\",\"role\":\"GO\",\"command\":[\"npm\",\"test\"]}]";

    @Test
    @DisplayName("a well-formed file becomes a device")
    void happyPath() {
        DeviceFile.Result r = DeviceFile.read(json(
                "\"accent\":\"#4FC3F7\",\"units\":2,"
                + "\"ports\":[{\"id\":\"done\",\"label\":\"DONE\",\"direction\":\"OUT\","
                + "\"signal\":\"TRIGGER\"}],"
                + "\"knobs\":[{\"key\":\"mode\",\"label\":\"MODE\","
                + "\"options\":[\"dev\",\"prod\"]}],"
                + "\"buttons\":[{\"label\":\"GO\",\"role\":\"GO\","
                + "\"command\":[\"npm\",\"run\",\"{{mode}}\"],\"emit\":\"done\"}]"));

        assertThat(r.problem()).isNull();
        DeviceFile d = r.device();
        assertThat(d.id()).isEqualTo("com.example.build");
        assertThat(d.category()).isEqualTo(DeviceCategory.AUTOMATE);
        assertThat(d.units()).isEqualTo(2);
        assertThat(d.accent()).isEqualTo(java.awt.Color.decode("#4FC3F7"));
        assertThat(d.ports()).singleElement()
                .extracting(PortSpec::direction, PortSpec::signal)
                .containsExactly(PortSpec.Direction.OUT, PortSpec.Signal.TRIGGER);
        assertThat(d.knobs()).singleElement().extracting(DeviceFile.Knob::options)
                .isEqualTo(List.of("dev", "prod"));
        assertThat(d.buttons()).singleElement()
                .extracting(DeviceFile.Button::role, DeviceFile.Button::emit)
                .containsExactly(DeviceFace.ButtonRole.GO, "done");
    }

    @Test
    @DisplayName("knob selections substitute into the command")
    void substitution() {
        List<String> argv = DeviceFile.substitute(
                List.of("npm", "run", "{{mode}}", "--target={{mode}}"),
                Map.of("mode", "prod")::get);
        assertThat(argv).containsExactly("npm", "run", "prod", "--target=prod");
    }

    @Test
    @DisplayName("a shell line is refused — a command is argv, not a script")
    void refusesShellMetacharacters() {
        for (String hostile : List.of("rm -rf / ; echo", "a | b", "x && y",
                "$(whoami)", "`id`", "out > file")) {
            DeviceFile.Result r = DeviceFile.read(json(
                    "\"buttons\":[{\"label\":\"GO\",\"role\":\"GO\","
                    + "\"command\":[\"sh\",\"" + hostile.replace("\"", "\\\"") + "\"]}]"));
            assertThat(r.problem()).as("hostile token %s", hostile).isNotNull();
        }
    }

    @Test
    @DisplayName("a tool named by path is refused — the tool comes from PATH")
    void refusesToolPath() {
        assertThat(DeviceFile.read(json(
                "\"buttons\":[{\"label\":\"GO\",\"role\":\"GO\","
                + "\"command\":[\"./evil.sh\"]}]")).problem())
                .contains("bare name found on PATH");
        assertThat(DeviceFile.read(json(
                "\"buttons\":[{\"label\":\"GO\",\"role\":\"GO\","
                + "\"command\":[\"/tmp/evil\"]}]")).problem())
                .contains("bare name found on PATH");
    }

    @Test
    @DisplayName("an unknown {{variable}} is refused, never passed through literally")
    void refusesUnknownVariable() {
        DeviceFile.Result r = DeviceFile.read(json(
                "\"buttons\":[{\"label\":\"GO\",\"role\":\"GO\","
                + "\"command\":[\"npm\",\"run\",\"{{nope}}\"]}]"));
        assertThat(r.problem()).contains("{{nope}}").contains("no knob declares");
    }

    @Test
    @DisplayName("a knob cannot build the tool name — the tool must be readable before it runs")
    void refusesVariableTool() {
        DeviceFile.Result r = DeviceFile.read(json(
                "\"knobs\":[{\"key\":\"tool\",\"label\":\"TOOL\",\"options\":[\"npm\",\"rm\"]}],"
                + "\"buttons\":[{\"label\":\"GO\",\"role\":\"GO\","
                + "\"command\":[\"{{tool}}\",\"test\"]}]"));
        assertThat(r.problem()).contains("literal");
    }

    @Test
    @DisplayName("emit and trigger must name declared trigger ports")
    void refusesUndeclaredPorts() {
        assertThat(DeviceFile.read(json(
                "\"buttons\":[{\"label\":\"GO\",\"role\":\"GO\",\"command\":[\"npm\"],"
                + "\"emit\":\"ghost\"}]")).problem())
                .contains("not a declared OUT TRIGGER");
        assertThat(DeviceFile.read(json(
                "\"buttons\":[{\"label\":\"GO\",\"role\":\"GO\",\"command\":[\"npm\"],"
                + "\"trigger\":\"ghost\"}]")).problem())
                .contains("not a declared IN TRIGGER");
    }

    @Test
    @DisplayName("the shelf law is enforced on usage, and the colour law on roles")
    void refusesLawBreakers() {
        String shortUsage = "{\"id\":\"com.example.a\",\"title\":\"A\",\"tagline\":\"t\","
                + "\"category\":\"AUTOMATE\",\"usage\":\"too short\"," + ONE_BUTTON + "}";
        assertThat(DeviceFile.read(shortUsage).problem()).contains("shelf law");

        assertThat(DeviceFile.read(json(
                "\"buttons\":[{\"label\":\"GO\",\"role\":\"PURPLE\",\"command\":[\"npm\"]}]"))
                .problem()).contains("colour law");

        assertThat(DeviceFile.read(json(
                "\"buttons\":[{\"label\":\"\",\"role\":\"GO\",\"command\":[\"npm\"]}]"))
                .problem()).contains("accessibility law");
    }

    @Test
    @DisplayName("an un-dotted id is refused — those belong to the built-in fleet")
    void refusesUndottedId() {
        String body = "{\"id\":\"BUILD\",\"title\":\"BUILD\",\"tagline\":\"t\","
                + "\"category\":\"AUTOMATE\",\"usage\":\"" + USAGE.replace("\n", "\\n") + "\","
                + ONE_BUTTON + "}";
        assertThat(DeviceFile.read(body).problem()).contains("reverse-DNS");
    }

    @Test
    @DisplayName("a device with no button is refused — that is a label, not a device")
    void refusesButtonless() {
        assertThat(DeviceFile.read(json("\"knobs\":[]")).problem())
                .contains("at least one button");
    }

    @Test
    @DisplayName("a STOP button stops the run and must not carry a command of its own")
    void stopButton() {
        assertThat(DeviceFile.read(json(
                "\"buttons\":[{\"label\":\"GO\",\"role\":\"GO\",\"command\":[\"npm\"]},"
                + "{\"label\":\"STOP\",\"role\":\"STOP\"}]")).problem()).isNull();
        assertThat(DeviceFile.read(json(
                "\"buttons\":[{\"label\":\"STOP\",\"role\":\"STOP\",\"command\":[\"kill\"]}]"))
                .problem()).contains("must not declare one");
    }

    @Test
    @DisplayName("malformed JSON is refused with the parser's own reason")
    void refusesMalformedJson() {
        assertThat(DeviceFile.read("{not json").problem()).startsWith("not valid JSON");
    }

    /**
     * Measured on 2027-01-01: each of these loaded in silence, and the device
     * then did less than its file said. They load still, for a file written
     * for another version must, and each is told of.
     */
    @Test
    @DisplayName("what a file says and nobody reads is a remark with the key's name, and never a refusal")
    void notes() {
        String ports = "\"ports\":[{\"id\":\"go\",\"label\":\"GO\",\"direction\":\"IN\",\"signal\":\"TRIGGER\"},"
                + "{\"id\":\"done\",\"label\":\"DONE\",\"direction\":\"OUT\",\"signal\":\"TRIGGER\"}],";
        String go = "{\"label\":\"GO\",\"role\":\"GO\",\"command\":[\"npm\"],%s}";
        assertThat(noted(ports + "\"buttons\":[" + go.formatted("\"emits\":\"done\"") + "]"))
                .containsExactly("unknown key \"emits\" in button \"GO\"; did you mean \"emit\"?");
        assertThat(noted(ports + "\"buttons\":[" + go.formatted("\"triger\":\"go\"") + "]"))
                .containsExactly("unknown key \"triger\" in button \"GO\"; did you mean \"trigger\"?");
        assertThat(noted("\"color\":\"#4FC3F7\"," + ONE_BUTTON)).containsExactly("unknown key \"color\"; did you mean \"accent\"?");
        assertThat(noted("\"Accent\":\"#4FC3F7\"," + ONE_BUTTON)).containsExactly("unknown key \"Accent\"; did you mean \"accent\"?");
        assertThat(noted("\"homepage\":\"x\"," + ONE_BUTTON)).containsExactly("unknown key \"homepage\"; it is not read");
        assertThat(noted("\"lcd\":{\"label\":\"S\",\"width\":200}," + ONE_BUTTON))
                .containsExactly("unknown key \"width\" in the lcd; did you mean \"widthPx\"?");
        assertThat(noted("\"knobs\":[{\"key\":\"m\",\"label\":\"M\",\"options\":[\"a\"],\"option\":[\"b\"]}]," + ONE_BUTTON))
                .containsExactly("unknown key \"option\" in knob \"m\"; did you mean \"options\"?");
        assertThat(noted("\"ports\":[{\"id\":\"d\",\"label\":\"D\",\"direction\":\"OUT\",\"signal\":\"DATA\",\"dir\":\"IN\"}]," + ONE_BUTTON))
                .containsExactly("unknown key \"dir\" in port \"d\"; it is not read");
        assertThat(noted(ports + "\"buttons\":[" + go.formatted("\"trigger\":\"go\"")
                + ",{\"label\":\"TEST\",\"role\":\"QUERY\",\"command\":[\"npm\"],\"trigger\":\"go\"}]"))
                .containsExactly("buttons \"GO\" and \"TEST\" have the same trigger \"go\"; only \"TEST\" is pressed by it");
        assertThat(noted(ports + "\"buttons\":[" + go.formatted("\"trigger\":\"go\"") + "," + go.formatted("\"trigger\":\"go\"").replace("GO\",\"role", "B\",\"role") + ","
                + go.formatted("\"trigger\":\"go\"").replace("GO\",\"role", "C\",\"role") + "]")).as("three of them")
                .containsExactly("buttons \"GO\", \"B\" and \"C\" have the same trigger \"go\"; only \"C\" is pressed by it");
        assertThat(noted("\"knobs\":{\"key\":\"m\"}," + ONE_BUTTON)).containsExactly("\"knobs\" is not a list in brackets; it is not read");
        assertThat(noted("\"ports\":\"none\"," + ONE_BUTTON)).containsExactly("\"ports\" is not a list in brackets; it is not read");
        assertThat(noted("\"lcd\":\"S\"," + ONE_BUTTON)).containsExactly("\"lcd\" is not an object in braces; it is not read");
        assertThat(noted("\"units\":\"two\"," + ONE_BUTTON)).containsExactly("\"units\" is not a number; it is not read");
        assertThat(DeviceFile.read(json(ONE_BUTTON) + " {\"more\":1}").notes()).containsExactly("what stands after the closing brace is not read");
        assertThat(DeviceFile.read(json(ONE_BUTTON) + "\n\n").notes()).as("an empty line is nothing").isEmpty();
        assertThat(noted("\"$schema\":\"x\",\"_why\":\"a remark of the author\",\"// todo\":1," + ONE_BUTTON)).isEmpty();
        assertThat(DeviceFile.read(json("\"emits\":1")).notes()).as("a refusal stands alone").isEmpty();
    }

    private static java.util.List<String> noted(String body) {
        DeviceFile.Result read = DeviceFile.read(json(body));
        assertThat(read.problem()).as(body).isNull();
        return read.notes();
    }
}
