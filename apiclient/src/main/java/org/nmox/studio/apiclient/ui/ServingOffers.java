package org.nmox.studio.apiclient.ui;

import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.openide.util.NbBundle.Messages;

import static org.nmox.studio.apiclient.ui.ApiClientTopComponent.RP;
import static org.nmox.studio.apiclient.ui.ApiClientTopComponent.balloon;

/**
 * Offers a request's environment the address of a server that has just
 * started here. An address is offered once, and only a click takes it.
 */
@Messages({
    "ApiClientTopComponent_offerCreateEnvironment=Click to create environment \"{0}\" with '{{'{1}'}}' set",
    "ApiClientTopComponent_offerSetVariable=Click to set '{{'{0}'}}' in \"{1}\"",
    "ApiClientTopComponent_serverRunning=A server is running at {0}"
})
final class ServingOffers {

    private final ApiClientTopComponent window;

    ServingOffers(ApiClientTopComponent window) {
        this.window = window;
    }

    /** Rack servings → the {{baseUrl}} offer; null when the rack is absent. */
    org.nmox.studio.apiclient.api.ServingBridge servingBridge;
    /** One offer per (url + project) per session — recorded at offer time. */
    private final java.util.Set<String> offeredBaseUrls = new java.util.HashSet<>();

    /** A fresh registry snapshot, taken off the EDT — offers re-evaluate. */
    void pokeServingBridge() {
        org.nmox.studio.apiclient.api.ServingBridge bridge = servingBridge;
        if (bridge == null) {
            return;
        }
        RP.post(bridge::refresh);
    }

    // ---- the {{baseUrl}} offer ----

    /** EDT, with a fresh registry snapshot: at most one balloon per (url+project). */
    void onServings(java.util.List<org.nmox.studio.core.spi.LiveServings.Serving> servings) {
        org.nmox.studio.apiclient.api.BaseUrlOffer.Offer offer =
                org.nmox.studio.apiclient.api.BaseUrlOffer.shouldOffer(
                        servings, window.projectDirOrNull(), window.workspace, offeredBaseUrls);
        if (offer == null) {
            return;
        }
        java.io.File asked = window.projectDirOrNull();
        offeredBaseUrls.add(offer.guardKey()); // offered is offered, accepted or not
        String detail = offer.createEnvironment()
                ? Bundle.ApiClientTopComponent_offerCreateEnvironment(offer.envName(), offer.key())
                : Bundle.ApiClientTopComponent_offerSetVariable(offer.key(), offer.envName());
        balloon(Bundle.ApiClientTopComponent_serverRunning(offer.url()), detail, true,
                e -> {
                    // a balloon outlives a project change
                    if (!org.nmox.studio.core.util.AskedIn.project(asked).left(window.boundDir(), () -> {
                        offeredBaseUrls.remove(offer.guardKey());
                        window.verdict(Bundle.ApiClientTopComponent_askedElsewhere(), ApiClientTopComponent.FAIL_RED);
                    })) {
                        applyOffer(offer);
                    }
                });
    }

    /** EDT, on balloon click: writes through the model and the normal save path. */
    private void applyOffer(org.nmox.studio.apiclient.api.BaseUrlOffer.Offer offer) {
        if (offer.createEnvironment()) {
            if (!window.workspace.environments.isEmpty()) {
                return; // environments appeared since the offer — don't second-guess them
            }
            Environment fresh = new Environment();
            fresh.name = offer.envName();
            fresh.variables.put(offer.key(), offer.url());
            window.workspace.environments.add(fresh);
            window.workspace.activeEnvironment = fresh.name;
            window.envs.rebuildEnvironments();
        } else {
            Environment env = null;
            for (Environment candidate : window.workspace.environments) {
                if (candidate.name.equals(offer.envName())) {
                    env = candidate;
                }
            }
            if (env == null || org.nmox.studio.apiclient.api.BaseUrlOffer.hasBaseUrl(env)) {
                return; // renamed or set by hand since the offer — never clobber
            }
            env.variables.put(offer.key(), offer.url());
        }
        window.touch();
    }
}
