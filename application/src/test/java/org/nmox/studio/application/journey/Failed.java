package org.nmox.studio.application.journey;

/** A journey that did not come out as it should, in one sentence. */
final class Failed extends RuntimeException {

    private static final long serialVersionUID = 1L;

    Failed(String why) {
        super(why);
    }
}
