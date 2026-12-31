package org.nmox.studio.application;

import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;

/** Never run: asks, follows no project and holds nothing that does. {@link AskedInLedgerTest} leaves it out. */
final class AskedInBystander {

    void asks() {
        DialogDisplayer.getDefault().notify(new NotifyDescriptor.Confirmation("?"));
    }
}
