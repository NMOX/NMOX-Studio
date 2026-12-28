package org.nmox.studio.ui.update;

import java.io.IOException;

/** Which module the catalog said an address leads to, and at what version: the fragment of a module's address. */
record Promise(String codeName, String version) {

    private static final String SHAPE = "[A-Za-z0-9_.]+";

    Promise {
        if (codeName == null || version == null || !codeName.matches(SHAPE) || !version.matches(SHAPE)) {
            throw new IllegalArgumentException("not a module and a version: " + codeName + " " + version);
        }
    }

    String fragment() {
        return codeName + "@" + version;
    }

    static Promise read(String fragment) throws IOException {
        int at = fragment.indexOf('@');
        try {
            return new Promise(fragment.substring(0, Math.max(at, 0)), fragment.substring(at + 1));
        } catch (IllegalArgumentException malformed) {
            throw new IOException("the address does not say which module it leads to", malformed);
        }
    }
}
