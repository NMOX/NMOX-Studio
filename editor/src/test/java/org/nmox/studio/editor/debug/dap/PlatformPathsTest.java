package org.nmox.studio.editor.debug.dap;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Arrays;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** What the platform calls a file on Windows, and what a debugger has to be told. */
class PlatformPathsTest {

    private static JSONObject breakpointIn(String path) {
        return new JSONObject().put("type", "request").put("seq", 3).put("command", "setBreakpoints").put("arguments", new JSONObject()
                .put("source", new JSONObject().put("path", path)).put("breakpoints", new JSONArray().put(new JSONObject().put("line", 4))));
    }

    private static String path(JSONObject request) {
        return request.getJSONObject("arguments").getJSONObject("source").getString("path");
    }

    @Test
    @DisplayName("a drive behind a slash is written as Windows writes it, and no other name is touched")
    void onlyADriveBehindASlash() {
        assertThat(PlatformPaths.own("/C:/work/my site/app.py")).isEqualTo("C:\\work\\my site\\app.py");
        assertThat(PlatformPaths.own("/d:/x/café.go")).isEqualTo("d:\\x\\café.go");
        for (String other : new String[] {"C:\\work\\app.py", "C:/work/app.py", "/work/app.py", "/C:", "//server/share/app.py", "\\\\server\\share\\app.py", ""}) {
            assertThat(PlatformPaths.own(other)).isEqualTo(other);
        }
    }

    @Test
    @DisplayName("on another system /C:/work is a folder like any, and the stream is the adapter's own")
    void nothingOnAnotherSystem() {
        assertThat(path(PlatformPaths.own(breakpointIn("/C:/work/app.py"), false))).isEqualTo("/C:/work/app.py");
        OutputStream adapter = new ByteArrayOutputStream();
        assertThat(PlatformPaths.toAdapter(adapter, false)).isSameAs(adapter);
    }

    @Test
    @DisplayName("requests without a source, or with one that is no file's, go through as they are")
    void withoutASource() {
        assertThat(PlatformPaths.own(new JSONObject("{\"command\":\"threads\"}"), true).toString()).isEqualTo("{\"command\":\"threads\"}");
        assertThat(PlatformPaths.own(new JSONObject("{\"arguments\":{\"source\":{\"sourceReference\":7}}}"), true).toString())
                .isEqualTo("{\"arguments\":{\"source\":{\"sourceReference\":7}}}");
    }

    @Test
    @DisplayName("the adapter reads whole messages in order, however they were written: in one piece, by the byte, two behind one flush")
    void messagesArriveWhole() throws IOException {
        ByteArrayOutputStream first = new ByteArrayOutputStream();
        DapFrames.write(first, breakpointIn("/C:/work/café.py").toString());
        ByteArrayOutputStream second = new ByteArrayOutputStream();
        DapFrames.write(second, "{\"command\":\"configurationDone\"}");
        byte[] one = first.toByteArray();
        byte[] two = second.toByteArray();

        ByteArrayOutputStream got = new ByteArrayOutputStream();
        OutputStream out = PlatformPaths.toAdapter(got, true);
        out.write(one, 0, 20);
        out.flush();
        assertThat(got.size()).as("nothing of a message that is not whole").isZero();
        for (byte b : Arrays.copyOfRange(one, 20, one.length)) {
            out.write(b);
        }
        out.write(two);
        out.write(two, 0, two.length - 1);
        out.flush();

        ByteArrayInputStream read = new ByteArrayInputStream(got.toByteArray());
        assertThat(path(new JSONObject(DapFrames.read(read)))).isEqualTo("C:\\work\\café.py");
        assertThat(new JSONObject(DapFrames.read(read)).getString("command")).isEqualTo("configurationDone");
        assertThat(DapFrames.read(read)).as("the third is not whole yet").isNull();
        got.reset();
        out.write(two, two.length - 1, 1);
        out.flush();
        assertThat(got.toByteArray()).as("and now it is").isEqualTo(two);
    }
}
