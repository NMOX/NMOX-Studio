package org.nmox.studio.application;

import static org.nmox.studio.core.process.ProcessSupport.runBounded;

import java.awt.Desktop;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Function;

/**
 * Never run: each method starts a process, or opens something, in a
 * spelling the source census could not count (3.15.0 review, finding 7).
 * {@code SpawnSiteTrustLedgerTest.theCensusSeesEverySpelling} reads this
 * class as compiled and expects every one of them counted.
 */
final class SpawnSpellings {

    private SpawnSpellings() {
    }

    static Process aRuntimeInAVariable(String[] cmd) throws IOException {
        Runtime rt = Runtime.getRuntime();
        return rt.exec(cmd);
    }

    /** A named static import, and two bare calls: two sites, not one import. */
    static void aStaticImportCalledTwice(List<String> cmd) throws IOException {
        runBounded(cmd, null, Duration.ofSeconds(1));
        runBounded(cmd, null, Duration.ofSeconds(2));
    }

    static Callable<Process> aMethodReference(ProcessBuilder builder) {
        return builder::start;
    }

    static Function<List<String>, ProcessBuilder> aConstructorReference() {
        return ProcessBuilder::new;
    }

    static Function<List<String>, ProcessBuilder> aReferenceToACorePrimitive() {
        return org.nmox.studio.core.process.ProcessSupport::builder;
    }

    static Object aClassLiteralForReflection() throws ReflectiveOperationException {
        return ProcessBuilder.class.getConstructor(List.class);
    }

    static Object aNameForReflection() throws ReflectiveOperationException {
        return Class.forName("java.lang.ProcessBuilder");
    }

    static Object thePlatformsBuilderByName() throws ReflectiveOperationException {
        return Class.forName("org.netbeans.api.extexecution.base.ProcessBuilder");
    }

    static void aFileHandedToTheDesktop(File file) throws IOException {
        Desktop.getDesktop().open(file);
    }

    static void anAddressHandedToTheDesktop(URI address) throws IOException {
        Desktop desktop = Desktop.getDesktop();
        desktop.browse(address);
    }

    static Process aPlainConstructor(List<String> cmd) throws IOException {
        return new java.lang.ProcessBuilder(cmd).start();
    }
}
