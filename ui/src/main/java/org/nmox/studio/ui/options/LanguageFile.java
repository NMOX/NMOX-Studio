package org.nmox.studio.ui.options;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.nmox.studio.core.util.AtomicFiles;
import org.nmox.studio.core.util.UiLocale;
import org.openide.modules.OnStart;
import org.openide.util.BaseUtilities;

/**
 * The chosen language on disk: {@link UiLocale}'s block in the per-user
 * launcher conf, written for the launcher that will read it.
 *
 * <p>On Windows that block repeats the install's options (see
 * {@link UiLocale}), so an install whose options changed leaves an old copy
 * behind. Each start there writes the block again when it differs. That
 * cannot help somebody whose IDE no longer starts; the installer does the
 * same to their file ({@code packaging/windows/nmox-studio.iss}).
 */
@OnStart
public final class LanguageFile implements Runnable {

    private static final Logger LOG = Logger.getLogger(LanguageFile.class.getName());

    @Override
    public void run() {
        Path conf = userConf();
        if (conf == null) {
            return;
        }
        try {
            mend(conf, installedFor(BaseUtilities.isWindows()));
        } catch (IOException e) {
            LOG.log(Level.WARNING, "the language in the launcher conf was not checked", e);
        }
    }

    /** The per-user launcher conf, or null when there is no userdir (tests, odd boots). */
    static Path userConf() {
        String userdir = System.getProperty("netbeans.user");
        return userdir == null || userdir.isBlank() ? null : UiLocale.userConf(Path.of(userdir));
    }

    /** The install's own conf, beside the platform's folder; null when nothing says where that is. */
    static Path installedConf() {
        String platform = System.getProperty("netbeans.home");
        return platform == null || platform.isBlank() ? null : Path.of(platform).resolveSibling("etc").resolve("nmoxstudio.conf");
    }

    /** The code the conf pins now, "" for none; read off the event thread by the caller. */
    static String read(Path conf) {
        if (conf == null || !Files.isRegularFile(conf)) {
            return "";
        }
        try {
            return UiLocale.current(Files.readString(conf, StandardCharsets.UTF_8)).orElse("");
        } catch (IOException e) {
            LOG.log(Level.WARNING, "the launcher conf cannot be read: " + conf, e);
            return "";
        }
    }

    /**
     * The conf whose options the block must repeat: the install's on Windows,
     * null where a shell reads the file and expands the line itself.
     */
    static Path installedFor(boolean windows) throws IOException {
        if (!windows) {
            return null;
        }
        Path installed = installedConf();
        if (installed == null) {
            throw new IOException("nothing says where the install's conf is");
        }
        return installed;
    }

    /** {@link #write(Path, String, Path)} for the launcher of this system. */
    static void write(Path conf, String code) throws IOException {
        write(conf, code, installedFor(BaseUtilities.isWindows()));
    }

    /** Writes the code into the conf, preserving every other line. */
    static void write(Path conf, String code, Path installed) throws IOException {
        String existing = Files.isRegularFile(conf) ? Files.readString(conf, StandardCharsets.UTF_8) : "";
        String next;
        try {
            // only the system default can do without the install's options, and says so itself
            next = installed == null ? UiLocale.apply(existing, code)
                    : UiLocale.applyWhole(existing, code,
                            Files.isRegularFile(installed) ? Files.readString(installed, StandardCharsets.UTF_8) : "");
        } catch (IllegalArgumentException e) {
            throw new IOException(e.getMessage() + ": " + installed, e);
        }
        if (!next.equals(existing)) {
            Files.createDirectories(conf.getParent());
            AtomicFiles.writeString(conf, next);
        }
    }

    /** Writes the block again as it would be written today, where there is one and it repeats the install's options. */
    static void mend(Path conf, Path installed) throws IOException {
        if (installed != null && Files.isRegularFile(conf)
                && UiLocale.hasBlock(Files.readString(conf, StandardCharsets.UTF_8))) {
            write(conf, read(conf), installed);
        }
    }
}
