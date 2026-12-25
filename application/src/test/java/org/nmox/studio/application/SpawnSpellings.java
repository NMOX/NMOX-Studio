package org.nmox.studio.application;

import static org.nmox.studio.core.process.ProcessSupport.runBounded;

import java.awt.Desktop;
import java.io.File;
import java.io.IOException;
import java.lang.invoke.MethodHandles.Lookup;
import java.lang.invoke.MethodType;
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

    static List<Process> aPipeline(List<ProcessBuilder> builders) throws IOException {
        return ProcessBuilder.startPipeline(builders);
    }

    static Object theRuntimesClassLiteral() {
        return Runtime.class;
    }

    static Object theJdksInterpreter() {
        return jdk.jshell.JShell.create();
    }

    static Object aMethodInvokedOnARuntime(Object runtime, String[] cmd) throws ReflectiveOperationException {
        return runtime.getClass().getMethod("exec", String[].class).invoke(runtime, (Object) cmd);
    }

    static Object aHandleFoundVirtual(Lookup in, Class<?> type) throws ReflectiveOperationException {
        return in.findVirtual(type, "exec", MethodType.methodType(Process.class, String[].class));
    }

    static Object aHandleFoundStatic(Lookup in, Class<?> type) throws ReflectiveOperationException {
        return in.findStatic(type, "getRuntime", MethodType.methodType(type));
    }

    static Object aHandleFoundForAConstructor(Lookup in, Class<?> type) throws ReflectiveOperationException {
        return in.findConstructor(type, MethodType.methodType(void.class, List.class));
    }

    static Object aHandleFoundSpecial(Lookup in, Class<?> type) throws ReflectiveOperationException {
        return in.findSpecial(type, "start", MethodType.methodType(Process.class), type);
    }

    static Object aHandleBound(Lookup in, Object builder) throws ReflectiveOperationException {
        return in.bind(builder, "start", MethodType.methodType(Process.class));
    }

    static Object aHandleFromAMethod(Lookup in, java.lang.reflect.Method method) throws ReflectiveOperationException {
        return in.unreflect(method);
    }

    static Object aHandleFromASpecialMethod(Lookup in, java.lang.reflect.Method method) throws ReflectiveOperationException {
        return in.unreflectSpecial(method, method.getDeclaringClass());
    }

    static Object aHandleFromAConstructor(Lookup in, java.lang.reflect.Constructor<?> maker) throws ReflectiveOperationException {
        return in.unreflectConstructor(maker);
    }

    static Object aServiceFromTheClassPath() {
        return java.util.ServiceLoader.load(Runnable.class);
    }

    static Object aServiceFromThePlatform() {
        return java.util.ServiceLoader.loadInstalled(Runnable.class);
    }

    static void aLibraryByPath(File library) {
        System.load(library.getPath());
    }

    static void aLibraryByName() {
        System.loadLibrary("x");
    }

    static void aLibraryByPathThroughTheRuntime(File library) {
        Runtime.getRuntime().load(library.getPath());
    }

    static void aLibraryByNameThroughTheRuntime() {
        Runtime.getRuntime().loadLibrary("x");
    }

    static void aFileToEdit(File file) throws IOException {
        Desktop.getDesktop().edit(file);
    }

    static void aFileToPrint(File file) throws IOException {
        Desktop.getDesktop().print(file);
    }

    static void aLetterToWrite(URI to) throws IOException {
        Desktop.getDesktop().mail(to);
    }

    static void aFileShownInItsFolder(File file) {
        Desktop.getDesktop().browseFileDirectory(file);
    }

    static Object theDesktopsClassLiteral() {
        return Desktop.class;
    }

    /** One name for each entry of the ledger's MAKER_NAMES, matched by that entry alone. */
    static List<String> namesForReflection() {
        return List.of("java.lang.ProcessBuilder", "java.lang.Runtime",
                "org.netbeans.modules.nativeexecution.api.ExecutionEnvironment",
                "org.netbeans.api.extexecution.ExecutionService", "java.awt.Desktop",
                "org.openide.execution.NbProcessDescriptor", "com.pty4j.PtyProcess", "com.sun.jna.Native",
                "jdk.jshell.JShell", "org.openide.awt.HtmlBrowser$URLDisplayer", "javafx.application.HostServices");
    }

    /** The runtime's other methods start nothing. */
    static void notAProcess() {
        Runtime.getRuntime().addShutdownHook(new Thread());
    }
}
