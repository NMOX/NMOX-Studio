package org.nmox.studio.rack.devices;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.json.JSONArray;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every device the docs show a reader must be a device the product
 * accepts.
 *
 * <p>A format's documentation is the first thing anyone copies, and a
 * worked example that no longer parses teaches the wrong syntax
 * confidently. So the examples are not prose here: they are fixtures the
 * build reads out of the Markdown and feeds to the real parser.
 *
 * <p>Only whole devices are checked, and the discriminator is
 * {@code "buttons"} rather than {@code "id"} — the reference also shows
 * port and knob fragments, which carry ids of their own. The tutorial
 * additionally shows a deliberately-refused command to demonstrate the
 * shell-line rule, and a gate that demanded it parse would be arguing
 * with the lesson.
 */
class DeviceFileDocsTest {

    private static List<String> deviceExamples(String markdown) {
        List<String> blocks = new ArrayList<>();
        int i = 0;
        while (true) {
            int open = markdown.indexOf("```json", i);
            if (open < 0) {
                return blocks;
            }
            int start = markdown.indexOf('\n', open) + 1;
            int close = markdown.indexOf("```", start);
            if (close < 0) {
                return blocks;
            }
            String block = markdown.substring(start, close).trim();
            if (block.startsWith("{") && block.contains("\"buttons\"")) {
                blocks.add(block);
            }
            i = close + 3;
        }
    }

    private static void checkAll(String doc) throws Exception {
        String markdown = Files.readString(Path.of("..", "docs", doc));
        List<String> examples = deviceExamples(markdown);
        assertThat(examples).as("%s should show at least one whole device", doc).isNotEmpty();
        for (String example : examples) {
            DeviceFile.Result r = DeviceFile.read(example);
            assertThat(r.problem())
                    .as("example in %s must parse:%n%s", doc, example)
                    .isNull();
            assertThat(r.notes()).as("example in %s says nothing that is not read:%n%s", doc, example).isEmpty();
            assertThat(jacksNamedAndMissing(r.device())).as("jacks the usage of this example in %s speaks of:%n%s", doc, example).isEmpty();
            // Parsing is not enough: the v2.0.0 walk followed the
            // tutorial verbatim and its example threw at the first
            // mount because the face did not fit its default height.
            // A worked example must MOUNT — build it through the same
            // load path the shelf uses (which auto-sizes units).
            assertThat(UserDevices.fit(r.device()))
                    .as("example in %s must build a mountable face:%n%s", doc, example)
                    .isNotNull();
        }
    }

    @Test
    @DisplayName("every device in the reference parses")
    void reference() throws Exception {
        checkAll("device-files.md");
    }

    @Test
    @DisplayName("every device in the tutorial parses")
    void tutorial() throws Exception {
        checkAll("tutorials/your-own-device.md");
    }

    @Test
    @DisplayName("the tutorial's refused example really is refused")
    void refusedExampleIsRefused() throws Exception {
        // The lesson only lands if the product agrees with it: the piped
        // command the tutorial says will be skipped must actually be.
        String markdown = Files.readString(
                Path.of("..", "docs", "tutorials", "your-own-device.md"));
        assertThat(markdown).contains("git ls-files | wc -l");

        DeviceFile.Result r = DeviceFile.read("{\"id\":\"com.example.counter\","
                + "\"title\":\"COUNTER\",\"tagline\":\"t\",\"category\":\"OBSERVE\","
                + "\"usage\":\"COUNT lists the project's files of the dialled KIND.\\n"
                + "Patch OUT into MONITOR to read the list, or DONE onward to chain.\","
                + "\"buttons\":[{\"label\":\"COUNT\",\"role\":\"QUERY\","
                + "\"command\":[\"sh\",\"-c\",\"git ls-files | wc -l\"]}]}");
        assertThat(r.problem()).contains("argv, never a shell line");
    }

    /** A word in capitals after "Patch", or before "onward" or "into", is a jack, and a reader looks for it on the back. Another device's is written with its name: GIT's DONE. */
    private static final Pattern JACK = Pattern.compile("\\b[Pp]atch ([A-Z][A-Z0-9]+)\\b(?!')|(?<!'s )\\b([A-Z][A-Z0-9]+) (?:onward|into)\\b");

    static List<String> jacksNamedAndMissing(DeviceFile device) {
        List<String> labels = device.ports().stream().map(org.nmox.studio.core.spi.device.PortSpec::label).toList();
        return JACK.matcher(device.usage()).results().map(m -> m.group(1) == null ? m.group(2) : m.group(1))
                .filter(jack -> !labels.contains(jack)).toList();
    }

    @Test
    @DisplayName("a usage that says \"Patch DONE\" on a device without a DONE is found")
    void aMissingJackIsFound() {
        DeviceFile without = DeviceFile.read(WHOLE).device();
        assertThat(jacksNamedAndMissing(without)).containsExactly("DONE");
        DeviceFile with = DeviceFile.read(WHOLE.replace("\"buttons\"",
                "\"ports\":[{\"id\":\"done\",\"label\":\"DONE\",\"direction\":\"OUT\",\"signal\":\"TRIGGER\"}],\"buttons\"")).device();
        assertThat(jacksNamedAndMissing(with)).isEmpty();
    }

    private static final String WHOLE = "{\"id\":\"com.example.counter\",\"title\":\"COUNTER\",\"tagline\":\"t\",\"category\":\"OBSERVE\","
            + "\"usage\":\"COUNT lists the files of this project on the display.\\nPatch DONE onward to start the next device.\","
            + "\"buttons\":[{\"label\":\"COUNT\",\"role\":\"QUERY\",\"command\":[\"git\",\"ls-files\"]}]}";

    private static String port(String id, String label, String direction, String signal) {
        return "{\"id\":\"" + id + "\",\"label\":\"" + label + "\",\"direction\":\"" + direction + "\",\"signal\":\"" + signal + "\"}";
    }

    private static String command(String... words) {
        return WHOLE.replace("[\"git\",\"ls-files\"]", new JSONArray(List.of(words)).toString());
    }

    private static String ports(String... ports) {
        return WHOLE.replace("\"buttons\"", "\"ports\":[" + String.join(",", ports) + "],\"buttons\"");
    }

    /** What each row of the page's table of refusals is, as files that the row speaks of. The key is how the row begins. */
    private static Map<String, List<String>> refusals() {
        Map<String, List<String>> rows = new LinkedHashMap<>();
        rows.put("`\"command\": [\"sh\"", Stream.of("a | b", "a;b", "a&b", "a>b", "a<b", "`a`", "$(a)", "a\nb", "http://localhost:3000/?a=1&b=2")
                .map(word -> command("sh", word)).toList());
        rows.put("`\"command\": [\"./deploy.sh\"]`", List.of(command("./deploy.sh"), command("/usr/local/bin/x")));
        rows.put("`\"command\": [\"{{tool}}\"", List.of(command("{{tool}}", "x").replace("\"buttons\"",
                "\"knobs\":[{\"key\":\"tool\",\"label\":\"TOOL\",\"options\":[\"git\",\"npm\"]}],\"buttons\"")));
        rows.put("`{{nope}}`", List.of(command("git", "{{nope}}")));
        rows.put("`\"emit\": \"ghost\"`", List.of(WHOLE.replace("\"role\"", "\"emit\":\"ghost\",\"role\""),
                WHOLE.replace("\"role\"", "\"trigger\":\"ghost\",\"role\"")));
        rows.put("A one-line or short `usage`", List.of(WHOLE.replace("\\n", " "), WHOLE.replaceAll("\"usage\":\"[^\"]*\"", "\"usage\":\"a\\\\nb\"")));
        rows.put("An un-dotted `id`", List.of(WHOLE.replace("com.example.counter", "counter")));
        rows.put("An IN jack `start`", List.of(ports(port("start", "START", "IN", "TRIGGER")), ports(port("serve", "SERVE", "IN", "TRIGGER"))));
        rows.put("More than eight jacks", List.of(ports(IntStream.range(0, 9).mapToObj(n -> port("p" + n, "P" + n, "OUT", "TRIGGER")).toArray(String[]::new))));
        rows.put("A `GATE` out", List.of(ports(port("up", "READY", "OUT", "GATE"))));
        rows.put("No button", List.of(WHOLE.replaceAll("\"buttons\":\\[.*\\]\\}$", "\"buttons\":[]}"), WHOLE.replace("\"QUERY\"", "\"STOP\"")));
        return rows;
    }

    /** As the shelf judges: the file first, then the plate, then the laws every plugin's device answers to as well. */
    private static String whyNot(String file) {
        DeviceFile.Result read = DeviceFile.read(file);
        if (read.problem() != null) {
            return read.problem();
        }
        DeviceFile fitted = UserDevices.fit(read.device());
        return fitted == null ? "does not fit" : DeviceCatalog.validate(new JsonDeviceExtension(fitted).descriptor(), new HashSet<>());
    }

    @Test
    @DisplayName("each row of the page's table of refusals is refused, and the table has no row nobody tried")
    void theTableOfRefusals() throws Exception {
        assertThat(whyNot(WHOLE)).as("what the cases are made from").isNull();
        String page = Files.readString(Path.of("..", "docs", "device-files.md"));
        List<String> table = page.substring(page.indexOf("| Refused | Reason |")).lines().skip(2).takeWhile(l -> l.startsWith("|")).toList();
        Map<String, List<String>> cases = refusals();
        assertThat(table).hasSameSizeAs(cases.keySet());
        int row = 0;
        for (Map.Entry<String, List<String>> said : cases.entrySet()) {
            assertThat(table.get(row++)).startsWith("| " + said.getKey());
            for (String file : said.getValue()) {
                assertThat(whyNot(file)).as("%s:%n%s", said.getKey(), file).isNotNull();
            }
        }
    }
}
