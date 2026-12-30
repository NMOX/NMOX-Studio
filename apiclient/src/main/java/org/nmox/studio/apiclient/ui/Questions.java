package org.nmox.studio.apiclient.ui;

import org.nmox.studio.apiclient.api.FormFiles;
import org.nmox.studio.apiclient.api.KeptValues;
import org.nmox.studio.apiclient.api.OAuth;

/**
 * What a send may ask a person before anything goes out. {@link SendPath}
 * decides that a question is due and what it is about; whoever implements
 * this only puts it. Every question is put on the event thread while the
 * send waits, and an answer that is not {@code SEND} sends nothing.
 */
interface Questions {

    /** May these secrets go to this host? */
    SecretHosts.Answer host(SecretHosts.Ask ask);

    /** May these files go to this address? */
    SecretHosts.Answer files(FormFiles.Ask ask);

    /** May values kept from another server's answer go to this one? */
    SecretHosts.Answer kept(KeptValues.Ask ask);

    /** May the browser be opened for this sign-in? */
    SecretHosts.Answer signIn(OAuth.Ask ask);

    /** Send lane, after a yes to {@link #signIn}: opens the address. False when there is no browser. */
    boolean openBrowser(String url);
}
