package org.nmox.studio.application;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * "No telemetry" is on the front page, so it is a law (3.14.0).
 *
 * <p>Two halves. The product's own sources name no analytics or
 * crash-reporting service: every file under every module's
 * {@code src/main} is read, so a service added next year is found without
 * anybody remembering this test. And the NetBeans Platform's own
 * usage-statistics module ({@code uihandler}), whose jar ships in the
 * cluster, is not turned on: the boot check every pull request and every
 * release runs refuses a boot whose module list contains it. That check is
 * a line of {@code scripts/boot-smoke-test.sh}; what is held here is that
 * the line is there and that its pattern matches what the platform prints.
 */
class NoTelemetryGateTest {

    private static final Path ROOT = Path.of("..");

    /** Hosts and package roots of the services a desktop app usually reports to. */
    private static final List<String> SERVICES = List.of(
            "sentry.io", "io.sentry", "google-analytics.com", "googletagmanager.com", "analytics.google.com",
            "segment.io", "segment.com/v1", "api.mixpanel.com", "com.mixpanel", "posthog.com", "com.posthog",
            "api.amplitude.com", "com.amplitude", "bugsnag.com", "com.bugsnag", "rollbar.com", "com.rollbar",
            "app.datadoghq.com", "browser-intake-datadoghq", "newrelic.com", "com.newrelic", "appcenter.ms",
            "plausible.io", "matomo.org", "matomo.cloud");
    // The bare word "telemetry" is not in the list: the Ops Hub's own gauges of
    // a server's load are a class of that name, and they report to its window.

    private static List<Path> mainSources() throws IOException {
        List<Path> files = new ArrayList<>();
        try (Stream<Path> modules = Files.list(ROOT)) {
            for (Path module : modules.filter(Files::isDirectory).toList()) {
                Path main = module.resolve("src").resolve("main");
                if (!Files.isDirectory(main)) {
                    continue;
                }
                try (Stream<Path> walk = Files.walk(main)) {
                    walk.filter(Files::isRegularFile).filter(NoTelemetryGateTest::isText).forEach(files::add);
                }
            }
        }
        return files;
    }

    private static boolean isText(Path p) {
        String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
        return n.endsWith(".java") || n.endsWith(".xml") || n.endsWith(".properties") || n.endsWith(".html")
                || n.endsWith(".js") || n.endsWith(".mjs") || n.endsWith(".css") || n.endsWith(".conf");
    }

    /**
     * Vendored code that is not ours and is not ours to rewrite: the
     * debug adapter is Microsoft's, and it NAMES telemetry in its own
     * sources (it is started with telemetry switched off by its host, and
     * it reports to nobody from here).
     */
    private static boolean vendored(Path p) {
        String s = p.toString().replace('\\', '/');
        return s.contains("/release/jsdebug/") || s.contains("/grammars/") || s.contains("/learn/");
    }

    @Test
    @DisplayName("the census is real: thousands of the product's own files are read")
    void theCensusIsReal() throws IOException {
        assertThat(mainSources().stream().filter(p -> !vendored(p)).count())
                .as("files under */src/main that this gate reads").isGreaterThan(1500);
    }

    @Test
    @DisplayName("no file of the product's own names an analytics or crash-reporting service")
    void noServiceIsNamed() throws IOException {
        List<String> found = new ArrayList<>();
        for (Path file : mainSources()) {
            if (vendored(file)) {
                continue;
            }
            String text = Files.readString(file, StandardCharsets.ISO_8859_1).toLowerCase(Locale.ROOT);
            for (String service : SERVICES) {
                int at = text.indexOf(service);
                if (at >= 0) {
                    found.add(ROOT.relativize(file) + " names " + service + ": "
                            + text.substring(Math.max(0, at - 40), Math.min(text.length(), at + 60)).replace('\n', ' '));
                }
            }
        }
        assertThat(found)
                .as("docs/faq.md says nothing reports usage. A file that names one of these services either "
                        + "makes that false or needs its reason written here")
                .isEmpty();
    }

    private static Pattern bootCheck() throws IOException {
        String script = Files.readString(ROOT.resolve("scripts").resolve("boot-smoke-test.sh"), StandardCharsets.UTF_8);
        Matcher m = Pattern.compile("if grep -qE '([^']+)' \"\\$LOG\"; then\\s*\\n\\s*fail_with_log \"[^\"]*uihandler[^\"]*\"")
                .matcher(script);
        assertThat(m.find())
                .as("boot-smoke-test.sh fails a boot whose turned-on modules include the platform's uihandler")
                .isTrue();
        // the script's pattern is POSIX; the one class it uses is spelled differently in Java
        return Pattern.compile(m.group(1).replace("[[:space:]]", "\\s"), Pattern.MULTILINE);
    }

    @Test
    @DisplayName("the boot check finds the usage-statistics module in the platform's own list, and nothing else")
    void theBootCheckMatchesThePlatformsList() throws IOException {
        Pattern check = bootCheck();
        String off = "INFO [org.netbeans.core.startup.NbEvents]: Turning on modules:\n"
                + "\torg.openide.util.lookup [8.67 31-f8ac]\n"
                + "\torg.netbeans.modules.autoupdate.ui [1.79 31-f8ac]\n"
                + "\torg.netbeans.modules.editor.lib [4.40 31-f8ac]\n";
        assertThat(check.matcher(off).find()).as("a boot without it passes").isFalse();
        assertThat(check.matcher(off + "\torg.netbeans.modules.uihandler [2.67 31-f8ac]\n").find())
                .as("the module that gathers usage statistics").isTrue();
        assertThat(check.matcher(off + "\torg.netbeans.lib.uihandler [1.83 31-f8ac]\n").find())
                .as("its library half").isTrue();
        assertThat(check.matcher("WARNING: org.netbeans.modules.uihandler was not found\n").find())
                .as("a mention that is not the turned-on list").isFalse();
    }
}
