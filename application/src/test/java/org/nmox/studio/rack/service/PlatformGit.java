package org.nmox.studio.rack.service;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.eclipse.jgit.lib.Config;
import org.eclipse.jgit.storage.file.FileBasedConfig;
import org.eclipse.jgit.util.FS;
import org.eclipse.jgit.util.SystemReader;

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

    /** The computer's clock and names, and settings files of the test's own. */
    static final class NobodysSettings extends SystemReader {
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
