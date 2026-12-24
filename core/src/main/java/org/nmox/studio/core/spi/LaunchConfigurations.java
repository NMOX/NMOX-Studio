package org.nmox.studio.core.spi;

import org.openide.util.Lookup;

/**
 * The aimed project's launch configurations, for a caller that must not
 * depend on the module that reads them: F5, which lives with the keymap
 * in the ui module, while {@code .vscode/launch.json} is read by tools.
 * Same shape as {@link ProjectAim} and {@link DebugLauncher}: a soft
 * dependency, and a null {@link #find()} means the reader is absent and
 * the caller goes on without it.
 *
 * <p>A repository that carries a {@code launch.json} has said what
 * "start debugging" means for it. F5 used to start the platform's Debug
 * Project whatever the repository said, which debugs the manifest's main
 * file, and for a project whose program is a dev server there is no such
 * file and nothing started.
 *
 * <p>The implementation only reads the file and shows a list. What the
 * chosen row starts goes through the door it always went through
 * ({@link DebugLauncher}), with its Workspace Trust question before
 * anything is run.
 */
public interface LaunchConfigurations {

    /**
     * Shows the aimed project's launch configurations in a list and starts
     * the one chosen. When there is nothing to list (no project is aimed,
     * the project has no {@code launch.json}, or the file holds no
     * configuration that can be started) nothing is shown and {@code
     * otherwise} is run instead, on the event thread.
     *
     * <p>Called on the event thread; returns at once. The file is read
     * off it.
     *
     * @param otherwise what the caller does for a project with no
     *                  configurations; never null
     */
    void offerOr(Runnable otherwise);

    /** The reader's implementation, or null when its module is absent. */
    static LaunchConfigurations find() {
        return Lookup.getDefault().lookup(LaunchConfigurations.class);
    }
}
