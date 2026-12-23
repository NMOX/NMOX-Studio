package org.nmox.studio.rack.model;

import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.json.JSONObject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link RackShare#rested}: a folder's own patch with what it would START
 * set off, and nothing else changed (3.14.0). The decision of which switch
 * starts something is {@link RackShare#startsByItself}'s; what is held here
 * is that this door uses it, counts what it changed, and leaves the rest of
 * the file alone, header and home paths included.
 */
class RackShareRestedTest {

    /** tempo declares {@code running}; widget declares nothing; a plugin's keys are unknown. */
    private static final Function<String, Set<String>> DECLARED = type -> switch (type) {
        case "tempo" -> Set.of("running");
        case "widget" -> Set.of();
        default -> null;
    };

    private static JSONObject patch(String devices) {
        return new JSONObject("{\"version\":1,\"shared\":{\"name\":\"kept\"},\"devices\":[" + devices + "],\"cables\":[]}");
    }

    private static JSONObject state(JSONObject patch, int i) {
        return patch.getJSONArray("devices").getJSONObject(i).getJSONObject("state");
    }

    @Test
    @DisplayName("a switch that starts something, saved on, is set off and counted")
    void aSelfStartingSwitchIsSetOff() {
        JSONObject in = patch("{\"type\":\"tempo\",\"state\":{\"running\":\"true\",\"rate\":\"2\"}}");

        RackShare.Rested out = RackShare.rested(in, DECLARED);

        assertThat(state(out.patch(), 0).getString("running")).isEqualTo("false");
        assertThat(state(out.patch(), 0).getString("rate")).as("a setting is not a start").isEqualTo("2");
        assertThat(out.switchedOff()).isEqualTo(1);
    }

    @Test
    @DisplayName("a switch that is a setting stays on: only what starts something is in question")
    void aSettingStaysOn() {
        JSONObject in = patch("{\"type\":\"widget\",\"state\":{\"verbose\":\"true\"}}");

        RackShare.Rested out = RackShare.rested(in, DECLARED);

        assertThat(state(out.patch(), 0).getString("verbose")).isEqualTo("true");
        assertThat(out.switchedOff()).isZero();
    }

    @Test
    @DisplayName("a device nobody can answer for: every switch that reads on is set off")
    void anUnknownDeviceIsAnsweredConservatively() {
        JSONObject in = patch("{\"type\":\"somebodys-plugin\",\"state\":{\"armed\":\"TRUE\",\"label\":\"true story\"}}");

        RackShare.Rested out = RackShare.rested(in, DECLARED);

        assertThat(state(out.patch(), 0).getString("armed")).isEqualTo("false");
        assertThat(state(out.patch(), 0).getString("label")).as("not a switch's value").isEqualTo("true story");
        assertThat(out.switchedOff()).isEqualTo(1);
    }

    @Test
    @DisplayName("every device is read, and the count is the sum")
    void everyDeviceIsRead() {
        JSONObject in = patch("{\"type\":\"tempo\",\"state\":{\"running\":\"true\"}},"
                + "{\"type\":\"widget\"},"
                + "{\"type\":\"tempo\",\"state\":{\"running\":\"false\"}},"
                + "{\"type\":\"tempo\",\"state\":{\"running\":\"true\"}}");

        RackShare.Rested out = RackShare.rested(in, DECLARED);

        assertThat(out.switchedOff()).isEqualTo(2);
        assertThat(state(out.patch(), 3).getString("running")).isEqualTo("false");
    }

    @Test
    @DisplayName("the file's own document is not modified, and nothing but the switches differs")
    void theInputIsLeftAlone() {
        JSONObject in = patch("{\"type\":\"tempo\",\"state\":{\"running\":\"true\",\"path\":\"~/logs/app.log\"}}");
        String before = in.toString();

        RackShare.Rested out = RackShare.rested(in, DECLARED);

        assertThat(in.toString()).as("the caller's document").isEqualTo(before);
        assertThat(out.patch().getJSONObject("shared").getString("name"))
                .as("this file is the folder's own: its header stays").isEqualTo("kept");
        assertThat(state(out.patch(), 0).getString("path"))
                .as("no home rewrite: nothing arrived from another machine").isEqualTo("~/logs/app.log");
        Map<String, Object> expected = new JSONObject(before).toMap();
        Map<String, Object> got = out.patch().toMap();
        assertThat(got.keySet()).isEqualTo(expected.keySet());
    }

    @Test
    @DisplayName("a rack with nothing on comes back equal, with a count of zero")
    void nothingOnNothingChanged() {
        JSONObject in = patch("{\"type\":\"tempo\",\"state\":{\"running\":\"false\"}}");

        RackShare.Rested out = RackShare.rested(in, DECLARED);

        assertThat(out.patch().toString()).isEqualTo(in.toString());
        assertThat(out.switchedOff()).isZero();
    }

    @Test
    @DisplayName("by this install's own declarations, TEMPO's clock is one of them")
    void theInstalledDeclarationsAreAsked() {
        JSONObject in = patch("{\"type\":\"tempo\",\"state\":{\"running\":\"true\"}}");

        assertThat(RackShare.rested(in).switchedOff()).isEqualTo(1);
    }
}
