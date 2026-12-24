package org.nmox.studio.tools.vscode;

import org.nmox.studio.core.spi.LaunchConfigurations;
import org.openide.util.lookup.ServiceProvider;

/**
 * F5's way to the aimed project's {@code .vscode/launch.json}: the list
 * Debug ▸ Start Debugging… shows, through that row's own door ({@link
 * StartDebuggingAction#DOOR}), so a configuration started from F5 is
 * read, refused, trust-gated and started exactly as one started from the
 * menu. With nothing to list, the caller's own meaning of the key runs
 * instead of the menu row's sentence.
 */
@ServiceProvider(service = LaunchConfigurations.class)
public final class VsCodeLaunchConfigurations implements LaunchConfigurations {

    @Override
    public void offerOr(Runnable otherwise) {
        StartDebuggingAction.DOOR.pressOr(otherwise);
    }
}
