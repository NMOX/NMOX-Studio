package org.nmox.studio.editor.debug.dap;

import java.util.function.Consumer;
import org.json.JSONObject;

/**
 * Whether the adapter started what it was asked to, and why not.
 *
 * <p>The platform's client drops a refused launch without a word. And
 * js-debug's server does not answer one that failed: it prints why and hangs
 * up (measured with 1.151.0 and a browser that ended at once). So a link that
 * goes with the launch still open is a refusal, unless the client had asked
 * for the end itself.
 */
final class StartAnswer {

    private volatile Consumer<String> refused = why -> { };

    /** From the client's launch or attach to its answer; asking for the end takes it back. */
    private volatile boolean open;

    /**
     * {@code refused} hears the adapter's own sentence, or an empty one when
     * it hung up: what it printed is then all there is
     * ({@link JsDebugServer#lastError}).
     */
    void onRefused(Consumer<String> refused) {
        this.refused = refused;
    }

    /** The client asks the launcher for something. */
    void asked(String command) {
        switch (command) {
            case "launch", "attach" -> open = true;
            case "disconnect", "terminate" -> open = false;
            default -> { }
        }
    }

    /** The launcher answers something. */
    void answered(JSONObject response) {
        String command = response.optString("command");
        if (!"launch".equals(command) && !"attach".equals(command)) {
            return;
        }
        open = false;
        if (!response.optBoolean("success", true)) {
            refused.accept(why(response));
        }
    }

    /** The launcher's link is gone; {@code over} when the session had ended before that. */
    void hungUp(boolean over) {
        if (open && !over) {
            open = false;
            refused.accept("");
        }
    }

    private static String why(JSONObject response) {
        JSONObject body = response.optJSONObject("body");
        JSONObject error = body == null ? null : body.optJSONObject("error");
        String said = error == null ? "" : error.optString("format");
        return said.isBlank() ? response.optString("message") : said;
    }
}
