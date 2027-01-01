package org.nmox.studio.rack.service;

import java.io.File;
import java.io.IOException;
import java.lang.classfile.ClassFile;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.reflect.AccessFlag;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.eclipse.jgit.lib.Config;
import org.eclipse.jgit.storage.file.FileBasedConfig;
import org.eclipse.jgit.util.FS;
import org.eclipse.jgit.util.SystemReader;
import org.openide.util.RequestProcessor;

import static org.assertj.core.api.Assertions.assertThat;

/** The git window's own classes out of the packaged app, and a JGit that reads nobody's settings. */
final class PlatformGit {

    static final Path MODULES = Path.of("target", "nmoxstudio", "ide", "modules");

    /** Stands for null among the arguments of {@link #call}. */
    static final Object NONE = new Object();

    private PlatformGit() {
    }

    /** The packaged modules; JGit is on the class path. */
    static URLClassLoader modules() throws IOException {
        List<URL> jars = new ArrayList<>();
        for (String jar : List.of("org-netbeans-libs-git.jar", "org-netbeans-modules-git.jar",
                "org-netbeans-modules-versioning-util.jar")) {
            assertThat(MODULES.resolve(jar)).exists();
            jars.add(MODULES.resolve(jar).toUri().toURL());
        }
        return new URLClassLoader(jars.toArray(URL[]::new), PlatformGit.class.getClassLoader());
    }

    /** A hook that writes its name into {@code ran}. */
    static Path hook(Path folder, String name, Path ran) throws IOException {
        Path hook = Files.createDirectories(folder).resolve(name);
        Files.writeString(hook, "#!/bin/sh\necho " + name + " >> '" + ran + "'\n");
        if (hook.getFileSystem().supportedFileAttributeViews().contains("posix")) {
            Files.setPosixFilePermissions(hook, PosixFilePermissions.fromString("rwxr-xr-x"));
        }
        return hook;
    }

    static List<String> lines(Path file) throws IOException {
        return Files.exists(file) ? Files.readAllLines(file) : List.of();
    }

    /** One method of the client that the git window's actions call. */
    static Object call(ClassLoader platform, Path folder, String method, Object... arguments) throws Exception {
        Class<?> repository = platform.loadClass("org.netbeans.libs.git.GitRepository");
        Object client = repository.getMethod("createClient")
                .invoke(repository.getMethod("getInstance", File.class).invoke(null, folder.toFile()));
        Object monitor = platform.loadClass("org.netbeans.libs.git.progress.ProgressMonitor$DefaultProgressMonitor")
                .getConstructor().newInstance();
        List<Object> all = new ArrayList<>(List.of(arguments));
        all.replaceAll(argument -> argument == NONE ? null : argument);
        all.add(monitor);
        try {
            return Arrays.stream(client.getClass().getMethods())
                    .filter(m -> m.getName().equals(method) && m.getParameterCount() == all.size()).findFirst().orElseThrow()
                    .invoke(client, all.toArray());
        } finally {
            client.getClass().getMethod("release").invoke(client);
        }
    }

    /**
     * Runs {@code work} as the git window runs a command in {@code folder}: a
     * {@code GitProgressSupport} as one task on a thread of the platform's
     * own. Its class is made here, because the module exports none.
     */
    static void asACommand(ClassLoader platform, Path folder, Work work) throws Exception {
        ClassDesc support = ClassDesc.of(GitCommand.COMMAND);
        ClassDesc made = ClassDesc.of("made.Command");
        byte[] type = ClassFile.of().build(made, c -> c.withSuperclass(support)
                .withFlags(AccessFlag.PUBLIC)
                .withField("work", ClassDesc.of("java.lang.Runnable"), ClassFile.ACC_PUBLIC)
                .withMethodBody("<init>", ConstantDescs.MTD_void, ClassFile.ACC_PUBLIC,
                        b -> b.aload(0).invokespecial(support, "<init>", ConstantDescs.MTD_void).return_())
                .withMethodBody("perform", ConstantDescs.MTD_void, ClassFile.ACC_PROTECTED, b -> b.return_())
                .withMethodBody("run", ConstantDescs.MTD_void, ClassFile.ACC_PUBLIC,
                        b -> b.aload(0).getfield(made, "work", ClassDesc.of("java.lang.Runnable"))
                                .invokeinterface(ClassDesc.of("java.lang.Runnable"), "run", ConstantDescs.MTD_void).return_()));
        Class<?> command = new ClassLoader(platform) {
            Class<?> make() {
                return defineClass("made.Command", type, 0, type.length);
            }
        }.make();
        Object one = command.getConstructor().newInstance();
        AtomicReference<Throwable> thrown = new AtomicReference<>();
        command.getField("work").set(one, (Runnable) () -> {
            try {
                work.run();
            } catch (InvocationTargetException ex) {
                thrown.set(ex.getCause());
            } catch (Throwable ex) {
                thrown.set(ex);
            }
        });
        Field root = platform.loadClass(GitCommand.COMMAND).getDeclaredField("repositoryRoot");
        root.setAccessible(true);
        root.set(one, folder.toFile());
        RequestProcessor thread = new RequestProcessor("Git - " + folder, 1, true);
        assertThat(thread.post((Runnable) one).waitFinished(60_000)).as("the command ended").isTrue();
        if (thrown.get() instanceof Exception ex) {
            throw ex;
        } else if (thrown.get() != null) {
            throw new AssertionError(thrown.get());
        }
    }

    /** What a command does. */
    interface Work {
        void run() throws Exception;
    }

    /** The computer's clock and names, and settings files of the test's own. */
    static class NobodysSettings extends SystemReader {
        private final SystemReader real;
        private final Path folder;

        NobodysSettings(SystemReader real, Path folder) {
            this.real = real;
            this.folder = folder;
        }

        private FileBasedConfig own(Config parent, FS fs, String name) {
            return new FileBasedConfig(parent, folder.resolve(name).toFile(), fs);
        }

        @Override
        public String getHostname() {
            return "nobody";
        }

        @Override
        public String getenv(String variable) {
            return variable.startsWith("GIT_") || variable.startsWith("XDG_") ? null : real.getenv(variable);
        }

        @Override
        public String getProperty(String key) {
            return key.equals("user.home") ? folder.toString() : real.getProperty(key);
        }

        @Override
        public FileBasedConfig openUserConfig(Config parent, FS fs) {
            return own(parent, fs, "user");
        }

        @Override
        public FileBasedConfig openSystemConfig(Config parent, FS fs) {
            return own(parent, fs, "system");
        }

        @Override
        public FileBasedConfig openJGitConfig(Config parent, FS fs) {
            return own(parent, fs, "jgit");
        }

        @Override
        public long getCurrentTime() {
            return real.getCurrentTime();
        }

        @Override
        public int getTimezone(long when) {
            return 0;
        }
    }
}
