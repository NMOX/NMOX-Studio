package org.nmox.studio.rack;

import java.io.File;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.nmox.studio.rack.service.WorkspaceTrust;

/**
 * Every test of this module starts with ONE stored grant: the machine's
 * temporary folder, in the test store (3.15.0).
 *
 * <p>Why it exists. A test JVM has no screen, and with no screen the
 * Workspace Trust question answers yes, so that a headless product run is
 * not refused everything. In tests that made every folder trusted without
 * anybody saying so: a test that meant "this repository is trusted" passed
 * with its grant deleted. This module's tests therefore run with
 * {@code nmox.trust.headless.keepsSafe} (rack/pom.xml), under which the
 * question answers NO, and a folder is trusted when the store says so and
 * at no other time.
 *
 * <p>Most of the module's tests are not about trust: they run a device or
 * a cable in a {@code @TempDir} and mean "a project the person works in".
 * This grant says that for them, through the production store and the
 * production check, before each test's own {@code @BeforeEach}. A test
 * that is about trust starts with {@code WorkspaceTrust.clearForTest()},
 * which removes it, and grants what it means to
 * ({@code TrustTestsStartUntrustedTest} holds that for the classes that
 * assert a launch).
 */
public final class TrustedTempFolders implements BeforeEachCallback {

    /** The folder every {@code @TempDir} is made beneath. */
    public static File root() {
        return new File(System.getProperty("java.io.tmpdir"));
    }

    @Override
    public void beforeEach(ExtensionContext context) {
        WorkspaceTrust.clearForTest();
        WorkspaceTrust.trust(root());
    }
}
