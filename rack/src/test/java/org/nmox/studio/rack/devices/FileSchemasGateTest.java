package org.nmox.studio.rack.devices;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.core.spi.device.DeviceCategory;
import org.nmox.studio.core.spi.device.DeviceFace;
import org.nmox.studio.core.spi.device.PortSpec;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The two schemas of {@code docs/schemas} say what the readers do: an editor
 * that follows one underlines what the shelf would remark on or refuse, and
 * nothing else.
 */
class FileSchemasGateTest {

    private static final Path DOCS = Path.of("..", "docs");
    /** What {@link #wrong} understands. A schema that uses another word would be held by nothing. */
    private static final Set<String> WORDS = Set.of("$schema", "$id", "title", "description", "type", "properties", "patternProperties",
            "required", "additionalProperties", "pattern", "enum", "minLength", "items", "minItems", "minimum", "maximum",
            "minProperties", "maxProperties", "propertyNames");

    private static JSONObject schema(String name) throws Exception {
        return new JSONObject(Files.readString(DOCS.resolve("schemas/" + name + ".schema.json")));
    }

    @Test
    @DisplayName("the schema of a device names the keys and the words the reader knows, no more and no fewer")
    void sameKeys() throws Exception {
        JSONObject device = schema("device");
        assertThat(keys(device)).containsExactlyInAnyOrderElementsOf(DeviceNotes.DEVICE);
        assertThat(keys(part(device, "ports"))).containsExactlyInAnyOrderElementsOf(DeviceNotes.PORT);
        assertThat(keys(part(device, "knobs"))).containsExactlyInAnyOrderElementsOf(DeviceNotes.KNOB);
        assertThat(keys(part(device, "buttons"))).containsExactlyInAnyOrderElementsOf(DeviceNotes.BUTTON);
        assertThat(keys(device.getJSONObject("properties").getJSONObject("lcd"))).containsExactlyInAnyOrderElementsOf(DeviceNotes.LCD);
        assertThat(words(device, "category")).containsExactlyInAnyOrderElementsOf(names(DeviceCategory.values()));
        assertThat(words(part(device, "ports"), "direction")).containsExactlyInAnyOrderElementsOf(names(PortSpec.Direction.values()));
        assertThat(words(part(device, "ports"), "signal")).containsExactlyInAnyOrderElementsOf(names(PortSpec.Signal.values()));
        assertThat(words(part(device, "buttons"), "role")).containsExactlyInAnyOrderElementsOf(names(DeviceFace.ButtonRole.values()));
        assertThat(device.getJSONObject("properties").getJSONObject("units").getInt("maximum")).isEqualTo(DeviceFile.MAX_UNITS);
    }

    @Test
    @DisplayName("every example file and the starter pass their schema")
    void examplesPass() throws Exception {
        List<Path> devices = new ArrayList<>(json("../examples/devices.d"));
        devices.addAll(json("../examples/community/devices.d"));
        for (Path file : devices) {
            assertThat(wrong(schema("device"), new JSONObject(Files.readString(file)), "")).as(file.toString()).isEmpty();
        }
        assertThat(wrong(schema("device"), new JSONObject(StarterDevice.text(2)), "")).as("the starter").isEmpty();
        List<Path> templates = json("../examples/community/templates.d");
        assertThat(templates).hasSizeGreaterThanOrEqualTo(2);
        for (Path file : templates) {
            assertThat(wrong(schema("template"), new JSONObject(Files.readString(file)), "")).as(file.toString()).isEmpty();
        }
    }

    @Test
    @DisplayName("what the shelf refuses or remarks on, the schema turns away too")
    void mistakesDoNotPass() throws Exception {
        String whole = StarterDevice.text(1);
        for (String[] change : new String[][]{{"\"emit\"", "\"emits\""}, {"\"accent\"", "\"color\""}, {"\"QUERY\"", "\"ASK\""},
                {"\"git\", \"log\"", "\"git\", \"log | head\""}, {"com.example.my-device", "mine"}, {"#4FC3F7", "blue"}, {"\\nPatch", " Patch"}}) {
            assertThat(whole).contains(change[0]);
            String broken = whole.replace(change[0], change[1]);
            DeviceFile.Result read = DeviceFile.read(broken);
            assertThat(read.problem() != null || !read.notes().isEmpty()).as("the reader says something of " + change[1]).isTrue();
            assertThat(wrong(schema("device"), new JSONObject(broken), "")).as(change[1]).isNotEmpty();
        }
        for (String path : new String[]{"/etc/x", "~/x", "../x", "a/../x", "a\\b", "C:/x", ".git/config", "a/.GIT/hooks/x"}) {
            assertThat(org.nmox.studio.rack.projectstudio.UserTemplates.pathProblem(path)).as(path).isNotNull();
            assertThat(wrong(schema("template"), new JSONObject().put("name", "n").put("files", new JSONObject().put(path, "")), ""))
                    .as(path).isNotEmpty();
        }
    }

    private static List<Path> json(String folder) throws Exception {
        try (Stream<Path> files = Files.list(Path.of(folder))) {
            return files.filter(f -> f.toString().endsWith(".json")).sorted().toList();
        }
    }

    private static Set<String> keys(JSONObject schema) {
        return schema.getJSONObject("properties").keySet();
    }

    private static JSONObject part(JSONObject schema, String list) {
        return schema.getJSONObject("properties").getJSONObject(list).getJSONObject("items");
    }

    private static List<String> words(JSONObject schema, String key) {
        return schema.getJSONObject("properties").getJSONObject(key).getJSONArray("enum").toList().stream().map(String::valueOf).toList();
    }

    private static List<String> names(Enum<?>[] values) {
        return Arrays.stream(values).map(Enum::name).toList();
    }

    /** What of {@code value} the schema does not allow. */
    private static List<String> wrong(JSONObject schema, Object value, String at) {
        assertThat(WORDS).as("words of a schema this test understands").containsAll(schema.keySet());
        List<String> wrong = new ArrayList<>();
        String type = schema.optString("type");
        boolean fits = switch (type) {
            case "object" -> value instanceof JSONObject;
            case "array" -> value instanceof JSONArray;
            case "string" -> value instanceof String;
            case "integer" -> value instanceof Integer;
            default -> throw new AssertionError("no type at " + at);
        };
        if (!fits) {
            return List.of(at + " is not of type " + type);
        }
        if (value instanceof String s) {
            if (s.length() < schema.optInt("minLength") || schema.has("pattern") && !java.util.regex.Pattern.compile(schema.getString("pattern")).matcher(s).find()
                    || schema.has("enum") && !schema.getJSONArray("enum").toList().contains(s)) {
                wrong.add(at + ": " + s);
            }
        } else if (value instanceof Integer n) {
            if (n < schema.optInt("minimum", n) || n > schema.optInt("maximum", n)) {
                wrong.add(at + ": " + n);
            }
        } else if (value instanceof JSONArray a) {
            if (a.length() < schema.optInt("minItems")) {
                wrong.add(at + " has too few");
            }
            for (int i = 0; i < a.length(); i++) {
                wrong.addAll(wrong(schema.getJSONObject("items"), a.get(i), at + "[" + i + "]"));
            }
        } else if (value instanceof JSONObject o) {
            members(schema, o, at, wrong);
        }
        return wrong;
    }

    private static void members(JSONObject schema, JSONObject o, String at, List<String> wrong) {
        for (Object need : schema.optJSONArray("required", new JSONArray())) {
            if (!o.has(need.toString())) {
                wrong.add(at + " lacks " + need);
            }
        }
        if (o.length() < schema.optInt("minProperties") || o.length() > schema.optInt("maxProperties", Integer.MAX_VALUE)) {
            wrong.add(at + " has " + o.length());
        }
        JSONObject known = schema.optJSONObject("properties", new JSONObject());
        for (String key : o.keySet()) {
            String here = at + "/" + key;
            if (schema.has("propertyNames") && !java.util.regex.Pattern.compile(schema.getJSONObject("propertyNames").getString("pattern")).matcher(key).find()) {
                wrong.add(here + " is no name");
            }
            if (known.has(key)) {
                wrong.addAll(wrong(known.getJSONObject(key), o.get(key), here));
            } else if (schema.optJSONObject("patternProperties", new JSONObject()).keySet().stream()
                    .noneMatch(p -> java.util.regex.Pattern.compile(p).matcher(key).find())) {
                if (schema.get("additionalProperties") instanceof JSONObject any) {
                    wrong.addAll(wrong(any, o.get(key), here));
                } else {
                    wrong.add(here + " is not known");
                }
            }
        }
    }
}
