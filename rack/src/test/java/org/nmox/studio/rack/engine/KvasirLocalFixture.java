package org.nmox.studio.rack.engine;

/**
 * A hand on KVASIR's own-model settings for the tests of OTHER packages
 * (the consent, the keys, the panel, the device): the reset hooks are
 * package-private on purpose, and this is the one door a test outside the
 * engine package uses instead of reaching into the preferences node by
 * key name.
 */
public final class KvasirLocalFixture {

    private KvasirLocalFixture() {
    }

    /** Forgets the provider choice, every pinned model and every own-model setting. */
    public static void forgetEverything() {
        KvasirProvider.resetForTest();
    }

    /** Blanks the FAST model name the way a hand-edited preferences file would: no law is asked. */
    public static void blankTheModelName() {
        KvasirLocal.storeRawForTest(KvasirProvider.LOCAL.modelPref(KvasirProvider.Depth.FAST), "");
    }

    /** Stores the key's binding as a build from before the scheme was part of it left it: a bare host:port. */
    public static void storeRawKeyBinding(String value) {
        KvasirLocal.bindKeyTo(""); // a file has no key bound for the session only
        KvasirLocal.storeRawForTest(KvasirLocal.KEY_HOST_PREF, value);
    }

    /** Stores a raw address the way a hand-edited preferences file would: no law is asked. */
    public static void storeRawAddress(String value) {
        KvasirLocal.storeRawForTest(KvasirLocal.URL_PREF, value);
    }
}
