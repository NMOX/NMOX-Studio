package org.nmox.studio.apiclient.api;

import java.io.File;
import java.util.List;
import org.nmox.studio.apiclient.api.SecretVariables.Op;

/**
 * What a test says when it means "this edit happened and its file was
 * written": the keychain's two halves, {@link SecretVariables#store} and
 * {@link SecretVariables#finish}, with nothing between them. The tests of
 * what happens BETWEEN them call the halves themselves.
 */
public final class StoredSecrets {

    private StoredSecrets() {
    }

    /** An edit whose file write succeeded. */
    public static void written(File dir, String environmentId, List<Op> ops) {
        SecretVariables.finish(SecretVariables.store(dir, environmentId, ops));
    }

    /** What the keychain holds in a slot, whatever the ledger says: {@code ""} for nothing. */
    public static String slot(File dir, String environmentId, String name) {
        return ApiSecrets.readVariable(SecretVariables.slot(dir, environmentId, name));
    }

    /** Puts a value in a slot behind the ledger's back: what an older variable of that name left there. */
    public static void orphan(File dir, String environmentId, String name, String value) {
        ApiSecrets.saveVariable(SecretVariables.slot(dir, environmentId, name), value);
    }

    /** The names this machine has a value for: as they are filed, which for a short plain name is the name. */
    public static java.util.Set<String> defined(File dir, String environmentId) {
        return SecretLedger.keys(dir, environmentId);
    }

    /** The ledger's half of "the same value was stored again" (or of a first one): nothing it knows is lost. */
    static void define(File dir, String environmentId, String name) {
        SecretLedger.record(dir, environmentId, List.of(), java.util.Map.of(), List.of(), List.of(name));
    }

    /** The ledger's half of renames made in one edit. */
    static void renamed(File dir, String environmentId, java.util.Map<String, String> fromTo) {
        SecretLedger.record(dir, environmentId, List.of(), fromTo, List.of(), List.of());
    }

    /** Takes over the ledger's one notice, "title | text"; null puts the real one back. */
    public static void ledgerNotices(java.util.function.Consumer<String> to) {
        SecretLedger.notice = to == null ? SecretLedger::tell : (title, text) -> to.accept(title + " | " + text);
    }

    /** What closing the IDE does to a ledger that could not be written: what was only in memory is gone. */
    public static void forgetUnwritten() {
        SecretLedger.forgetUnwritten();
    }

    /** The hosts this machine has sent the secret to. */
    public static List<String> hosts(File dir, String environmentId, String name) {
        return SecretLedger.hosts(dir, environmentId, name);
    }

    /** As if the user had said yes to this host before, for the secret in any place of a request. */
    public static void allow(File dir, String environmentId, String name, String host) {
        SecretLedger.allow(dir, environmentId, name, host, java.util.EnumSet.allOf(SecretLedger.Place.class));
    }

    /** As if the user had said yes to this host before, for the secret in these places only. */
    public static void allow(File dir, String environmentId, String name, String host,
            SecretLedger.Place first, SecretLedger.Place... more) {
        SecretLedger.allow(dir, environmentId, name, host, java.util.EnumSet.of(first, more));
    }

    /** The places the secret has been sent in at this origin: empty when it has not been there. */
    public static java.util.Set<SecretLedger.Place> places(File dir, String environmentId, String name, String host) {
        return SecretLedger.places(dir, environmentId, name).getOrDefault(host, java.util.Set.of());
    }
}
