package org.nmox.studio.tools.npm;

import java.io.File;

/**
 * A wall deserves a door (v2.73.0): when a run is refused because the
 * project's dependencies are not installed, or a setup install was
 * stopped, the balloon's click starts the install itself — through
 * {@link NpmService#install}, which asks Workspace Trust before it spawns
 * and joins the ■ like every other run. Pure text here; the notify call
 * is the one Swing touch.
 */
final class InstallDoor {

    private InstallDoor() {
    }

    static String title(File projectDir) {
        return projectDir.getName() + " " + org.openide.util.NbBundle.getMessage(InstallDoor.class, "InstallDoor_title");
    }

    static String detail(File projectDir) {
        return org.openide.util.NbBundle.getMessage(InstallDoor.class, "InstallDoor_detail");
    }

    /**
     * Where the packages of that folder are installed: a package of a
     * workspace has them in the workspace, and an install in the package alone
     * leaves the next one of them without its own.
     */
    static File where(File projectDir) {
        File whole = org.nmox.studio.rack.devices.Workspaces.around(projectDir);
        // the home folder is never trusted, so an install there could only be refused
        return whole == null || org.nmox.studio.rack.service.WorkspaceTrust.neverOffered(whole) ? projectDir : whole;
    }

    /** The balloon; the click installs on the NPM lane (trust-gated inside, ■-registered, progress-barred). */
    static void offer(File refused) {
        File projectDir = where(refused);
        Balloons.replace("install:" + projectDir.getAbsolutePath(),
                org.openide.awt.NotificationDisplayer.getDefault().notify(title(projectDir),
                javax.swing.UIManager.getIcon("OptionPane.informationIcon"), detail(projectDir), e -> {
                    NpmService npm = NpmService.getDefault();
                    org.openide.util.RequestProcessor.getDefault().post(() ->
                            npm.install(projectDir, npm.detectPackageManager(projectDir)));
                }));
    }
}
