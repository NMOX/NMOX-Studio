package org.nmox.studio.rack.devices;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * What a device file says and nobody reads. A key that is not known is no
 * reason to refuse the file, for files of an older or a newer version must
 * load; but {@code emits} for {@code emit} loads too, and its cable carries
 * nothing. Each of these is a remark beside the device.
 */
final class DeviceNotes {

    static final List<String> DEVICE = List.of("$schema", "id", "title", "tagline", "usage", "category", "accent", "units",
            "ports", "knobs", "buttons", "lcd");
    static final List<String> PORT = List.of("id", "label", "direction", "signal");
    static final List<String> KNOB = List.of("key", "label", "options");
    static final List<String> BUTTON = List.of("label", "role", "command", "emit", "emitOk", "emitFail", "trigger");
    static final List<String> LCD = List.of("label", "widthPx");

    /** Words other people's formats have for the same thing. */
    private static final Map<String, String> MEANT = Map.of("color", "accent", "colour", "accent", "name", "title",
            "description", "tagline", "cmd", "command", "args", "command", "height", "units", "width", "widthPx", "values", "options");

    private DeviceNotes() {
    }

    /** @param rest what stood after the object's closing brace */
    static List<String> of(JSONObject device, String rest) {
        List<String> notes = new ArrayList<>();
        unknown(device, DEVICE, "", notes);
        each(device, "ports", PORT, "id", "port", notes);
        each(device, "knobs", KNOB, "key", "knob", notes);
        each(device, "buttons", BUTTON, "label", "button", notes);
        if (device.has("lcd") && device.optJSONObject("lcd") == null) {
            notes.add("\"lcd\" is not an object in braces; it is not read");
        }
        if (device.has("units") && !(device.opt("units") instanceof Number)) {
            notes.add("\"units\" is not a number; it is not read");
        }
        if (device.optJSONObject("lcd") != null) {
            unknown(device.optJSONObject("lcd"), LCD, " in the lcd", notes);
        }
        pressedByTheSame(device.optJSONArray("buttons"), notes);
        if (!rest.isBlank()) {
            notes.add("what stands after the closing brace is not read");
        }
        return List.copyOf(notes);
    }

    private static void each(JSONObject device, String list, List<String> known, String name, String what, List<String> notes) {
        JSONArray all = device.optJSONArray(list);
        if (all == null && device.has(list)) {
            notes.add("\"" + list + "\" is not a list in brackets; it is not read");
        }
        for (int i = 0; all != null && i < all.length(); i++) {
            JSONObject one = all.optJSONObject(i);
            if (one != null) {
                unknown(one, known, " in " + what + " \"" + one.optString(name) + "\"", notes);
            }
        }
    }

    private static void unknown(JSONObject in, List<String> known, String where, List<String> notes) {
        for (String key : in.keySet().stream().sorted().toList()) {
            if (known.contains(key) || key.startsWith("_") || key.startsWith("//")) { // the author's own remarks
                continue;
            }
            String meant = meant(key, known);
            notes.add("unknown key \"" + key + "\"" + where + (meant == null ? "; it is not read" : "; did you mean \"" + meant + "\"?"));
        }
    }

    /** The known key it is nearest to, or null where none is near. */
    private static String meant(String key, List<String> known) {
        String word = key.toLowerCase(Locale.ROOT);
        String other = MEANT.get(word);
        if (other != null && known.contains(other)) {
            return other;
        }
        int room = word.length() < 4 ? 1 : 2;
        return word.length() > 40 ? null : known.stream().filter(k -> !k.startsWith("$"))
                .filter(k -> apart(word, k.toLowerCase(Locale.ROOT)) <= room)
                .min(Comparator.comparingInt(k -> apart(word, k.toLowerCase(Locale.ROOT)))).orElse(null);
    }

    /** How many letters have to be put in, taken out or changed to make one of the other. */
    private static int apart(String a, String b) {
        int[] row = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            row[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            int corner = row[0];
            row[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int change = corner + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1);
                corner = row[j];
                row[j] = Math.min(change, Math.min(row[j], row[j - 1]) + 1);
            }
        }
        return row[b.length()];
    }

    /** A jack presses one button: with two on it, the last one is taken and no other is ever pressed. */
    private static void pressedByTheSame(JSONArray buttons, List<String> notes) {
        Map<String, List<String>> by = new java.util.TreeMap<>();
        for (int i = 0; buttons != null && i < buttons.length(); i++) {
            JSONObject button = buttons.optJSONObject(i);
            String trigger = button == null ? "" : button.optString("trigger").trim();
            if (trigger.isEmpty()) {
                continue;
            }
            by.computeIfAbsent(trigger, t -> new ArrayList<>()).add("\"" + button.optString("label") + "\"");
        }
        by.forEach((trigger, labels) -> {
            if (labels.size() > 1) {
                notes.add("buttons " + String.join(", ", labels.subList(0, labels.size() - 1)) + " and " + labels.getLast() + " have the same trigger \""
                        + trigger + "\"; only " + labels.getLast() + " is pressed by it");
            }
        });
    }
}
