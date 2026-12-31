package org.nmox.studio.editor.debug.dap;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.regex.Pattern;

import org.json.JSONObject;

/**
 * A file's name on Windows as a debugger knows it. The platform's client
 * makes the name from the file's address and leaves the address's slash in
 * front: {@code /C:/work/app.js}. Node's debugger reads that. Python's
 * says "Breakpoint in file that does not exist", Go's "could not find file",
 * and Chrome's maps no page to it, so on Windows a breakpoint in any of the
 * three was never reached (3.24.18, measured on a runner).
 *
 * <p>The place is a request's {@code arguments.source.path}. On another
 * system {@code /C:/work} is a folder like any, so nothing is changed there.
 */
public final class PlatformPaths {

    private static final Pattern SLASH_BEFORE_DRIVE = Pattern.compile("/[A-Za-z]:/.*", Pattern.DOTALL);

    private PlatformPaths() {
    }

    /** {@code path} as Windows writes it, where the platform wrote it as an address. */
    static String own(String path) {
        return SLASH_BEFORE_DRIVE.matcher(path).matches() ? path.substring(1).replace('/', '\\') : path;
    }

    /** Puts the file's own name into a request of the platform's, in place. */
    static JSONObject own(JSONObject request, boolean windows) {
        JSONObject arguments = windows ? request.optJSONObject("arguments") : null;
        JSONObject source = arguments == null ? null : arguments.optJSONObject("source");
        if (source != null && source.opt("path") instanceof String path) {
            source.put("path", own(path));
        }
        return request;
    }

    /**
     * What the platform writes to an adapter it speaks to directly, with
     * the names made right on the way. On another system, the stream itself.
     */
    public static OutputStream toAdapter(OutputStream adapter, boolean windows) {
        return windows ? new Renaming(adapter) : adapter;
    }

    /** Holds what is written until a message is whole, and passes that on. */
    private static final class Renaming extends OutputStream {
        private final OutputStream adapter;
        private final ByteArrayOutputStream held = new ByteArrayOutputStream();

        Renaming(OutputStream adapter) {
            this.adapter = adapter;
        }

        @Override
        public synchronized void write(int b) {
            held.write(b);
        }

        @Override
        public synchronized void write(byte[] bytes, int from, int length) {
            held.write(bytes, from, length);
        }

        /** The client flushes behind each message; what is not whole yet stays held. */
        @Override
        public synchronized void flush() throws IOException {
            byte[] all = held.toByteArray();
            ByteArrayInputStream in = new ByteArrayInputStream(all);
            int passed = 0;
            for (int whole = DapFrames.wholeLength(all, passed); whole > 0; whole = DapFrames.wholeLength(all, passed)) {
                String json = DapFrames.read(in);
                DapFrames.write(adapter, own(new JSONObject(json), true).toString());
                passed += whole;
            }
            held.reset();
            held.write(all, passed, all.length - passed);
        }

        @Override
        public void close() throws IOException {
            adapter.close();
        }
    }
}
