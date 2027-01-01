package org.nmox.studio.rack.service;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Path;
import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.TimeZone;
import org.eclipse.jgit.errors.ConfigInvalidException;
import org.eclipse.jgit.lib.Config;
import org.eclipse.jgit.lib.StoredConfig;
import org.eclipse.jgit.storage.file.FileBasedConfig;
import org.eclipse.jgit.util.FS;
import org.eclipse.jgit.util.SystemReader;
import org.eclipse.jgit.util.time.MonotonicClock;

/**
 * Stands in front of JGit's way to the computer, so that {@link HookGate}
 * is asked before a hook is looked for (ledger 166).
 *
 * <p>Everything is handed on to the reader that was there before. The one
 * thing added is an empty layer beneath the person's git settings
 * ({@link Layer}). JGit asks each layer whether its file has changed
 * whenever a repository is asked for its settings, and it asks the
 * repository right before it looks for a hook, on the thread that will run
 * it ({@code FS.findHook}, measured with 7.6).
 *
 * <p><b>Why not simply in {@link #getUserConfig}.</b> With {@code GIT_SSH}
 * set, the platform puts a reader of its own in front of this one while it
 * pushes, and that one does not hand {@code getUserConfig} on. It does open
 * the person's settings through {@link #openUserConfig}, so the layer is
 * there too.
 *
 * <p><b>Why a layer beneath and not the settings themselves.</b> Those may
 * be two files (JGit's {@code UserConfigFile} reads the one in
 * {@code ~/.config} as well) and are written to. They stay the object the
 * former reader makes.
 */
final class HookReader extends SystemReader {

    private final SystemReader former;

    private HookReader(SystemReader former) {
        this.former = former;
    }

    /** Puts one in front of the reader that is there, unless one stands behind it already. */
    static void stand() {
        SystemReader now = SystemReader.getInstance();
        if (!standsBehind(now)) {
            SystemReader.setInstance(new HookReader(now));
        }
    }

    /** Whether the settings {@code reader} opens have the layer, whoever else is in front. Opening reads no file. */
    static boolean standsBehind(SystemReader reader) {
        for (Config at = reader.openUserConfig(null, FS.DETECTED); at != null; at = at.getBaseConfig()) {
            if (at instanceof Layer) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether this one stands in front of the reader that the platform puts
     * there for as long as a transfer takes ({@code GIT_SSH}). When the
     * transfer ends the platform puts back what was there before it, and
     * this one is gone.
     */
    static boolean standsOnATransfer() {
        return SystemReader.getInstance() instanceof HookReader ours
                && ours.former.getClass().getName().equals(TRANSFER);
    }

    /** The reader the platform puts there. {@code GitHooksPlatformTest} drives a real one. */
    private static final String TRANSFER = "org.netbeans.libs.git.jgit.commands.TransportCommand$DelegatingSystemReader";

    /** Settings without a file and without a value. */
    private static final class Layer extends FileBasedConfig {

        Layer(Config beneath, FS fs) {
            super(beneath, null, fs);
        }

        @Override
        public boolean isOutdated() {
            HookGate.beforeSettings();
            return false;
        }

        @Override
        public void load() {
            // there is no file
        }

        @Override
        public void save() {
            // nobody is handed this one to write to
        }

        @Override
        public String toString() {
            return "Layer";
        }
    }

    @Override
    public FileBasedConfig openUserConfig(Config parent, FS fs) {
        return former.openUserConfig(new Layer(parent, fs), fs);
    }

    /**
     * The person's settings, over the layer. The former reader's are looked
     * at too: a repository that was opened before this reader stood here goes
     * on reading those, and a change to the file would pass it by.
     */
    @Override
    public StoredConfig getUserConfig() throws ConfigInvalidException, IOException {
        former.getUserConfig();
        return super.getUserConfig();
    }

    @Override
    public StoredConfig getSystemConfig() throws ConfigInvalidException, IOException {
        return former.getSystemConfig();
    }

    @Override
    public StoredConfig getJGitConfig() throws ConfigInvalidException, IOException {
        return former.getJGitConfig();
    }

    @Override
    public FileBasedConfig openSystemConfig(Config parent, FS fs) {
        return former.openSystemConfig(parent, fs);
    }

    @Override
    public FileBasedConfig openJGitConfig(Config parent, FS fs) {
        return former.openJGitConfig(parent, fs);
    }

    @Override
    public String getHostname() {
        return former.getHostname();
    }

    @Override
    public String getenv(String variable) {
        return former.getenv(variable);
    }

    @Override
    public String getProperty(String key) {
        return former.getProperty(key);
    }

    @Override
    public Path getXdgConfigDirectory(FS fs) {
        return former.getXdgConfigDirectory(fs);
    }

    @Override
    public Path getXdgCacheDirectory(FS fs) {
        return former.getXdgCacheDirectory(fs);
    }

    @Override
    @SuppressWarnings("deprecation") // abstract in the class this extends
    public long getCurrentTime() {
        return former.getCurrentTime();
    }

    @Override
    public Instant now() {
        return former.now();
    }

    @Override
    public LocalDateTime civilNow() {
        return former.civilNow();
    }

    @Override
    public MonotonicClock getClock() {
        return former.getClock();
    }

    @Override
    @SuppressWarnings("deprecation") // abstract in the class this extends
    public int getTimezone(long when) {
        return former.getTimezone(when);
    }

    @Override
    public ZoneOffset getTimeZoneAt(Instant when) {
        return former.getTimeZoneAt(when);
    }

    @Override
    public TimeZone getTimeZone() {
        return former.getTimeZone();
    }

    @Override
    public ZoneId getTimeZoneId() {
        return former.getTimeZoneId();
    }

    @Override
    public Locale getLocale() {
        return former.getLocale();
    }

    @Override
    public Charset getDefaultCharset() {
        return former.getDefaultCharset();
    }

    @Override
    public SimpleDateFormat getSimpleDateFormat(String pattern) {
        return former.getSimpleDateFormat(pattern);
    }

    @Override
    public SimpleDateFormat getSimpleDateFormat(String pattern, Locale locale) {
        return former.getSimpleDateFormat(pattern, locale);
    }

    @Override
    public DateFormat getDateTimeInstance(int dateStyle, int timeStyle) {
        return former.getDateTimeInstance(dateStyle, timeStyle);
    }
}
