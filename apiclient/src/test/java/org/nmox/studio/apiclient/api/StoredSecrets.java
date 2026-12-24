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

    /** Moves {@link SecretVariables#reconcile}'s clock; null puts the real one back. */
    public static void clock(java.util.function.LongSupplier clock) {
        SecretVariables.clock = clock == null ? System::currentTimeMillis : clock;
    }
}
