package org.nmox.studio.application;

import java.io.File;
import org.nmox.studio.core.spi.ProjectAim;
import org.nmox.studio.core.util.AskedIn;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.awt.NotificationDisplayer;

/**
 * Never run: a window that follows the project, a part of it and a class
 * that does not follow it, each asking questions with the comparison and
 * without. {@link AskedInLedgerTest} reads them as compiled and expects the
 * ones without named.
 */
final class AskedInFixture {

    private File shown;

    void follow(ProjectAim aim) {
        aim.addListener(() -> shown = aim.projectDir());
    }

    private boolean leftSince(File asked) {
        return AskedIn.project(asked).left(shown, () -> { });
    }

    private static boolean yes() {
        return DialogDisplayer.getDefault().notify(new NotifyDescriptor.Confirmation("?")) == NotifyDescriptor.YES_OPTION;
    }

    void guarded() {
        File asked = shown;
        if (!yes() || leftSince(asked)) {
            return;
        }
        shown.delete();
    }

    /** The answer is taken as it comes. */
    void unguarded() {
        if (yes()) {
            shown.delete();
        }
    }

    /** Compares before it asks, which says nothing about the time the question was up. */
    void comparedTooEarly() {
        File asked = shown;
        if (leftSince(asked) || !yes()) {
            return;
        }
        shown.delete();
    }

    void balloonGuarded() {
        File asked = shown;
        NotificationDisplayer.getDefault().notify("t", null, "d", e -> {
            if (!leftSince(asked)) {
                shown.delete();
            }
        });
    }

    void balloonUnguarded() {
        NotificationDisplayer.getDefault().notify("t", null, "d", e -> shown.delete());
    }

    /** A window of its own instead of the platform's question, and a class that is one. */
    void ownWindow() {
        new OwnWindow().setVisible(true);
        new javax.swing.JDialog().setVisible(true);
    }

    static final class OwnWindow extends javax.swing.JDialog {
    }

    /** Holds the window, so it asks for it. */
    static final class Part {

        private final AskedInFixture window;

        Part(AskedInFixture window) {
            this.window = window;
        }

        void asksForItsWindow() {
            if (yes()) {
                window.shown.delete();
            }
        }
    }
}
