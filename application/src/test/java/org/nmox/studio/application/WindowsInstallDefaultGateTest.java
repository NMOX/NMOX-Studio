package org.nmox.studio.application;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The Windows install a person gets by default is the one the checks make
 * (3.15.0).
 *
 * <p>Every workflow that runs the setup passes {@code /CURRENTUSER}: the
 * per-user install under {@code %LOCALAPPDATA%\Programs} is the only one a
 * runner has ever made, booted, updated and removed. The setup's own default
 * was the other one. With {@code PrivilegesRequired} unset Inno Setup means
 * {@code admin}, so the first dialog recommended "Install for all users",
 * and an unsigned setup then raised an "unknown publisher" elevation prompt
 * on top of SmartScreen, on a path nobody had run. A default nobody tests is
 * the path most people take.
 *
 * <p>Held here: the script asks for the lowest privileges and still offers
 * the choice; it writes nowhere that only an administrator can write except
 * through the roots Inno switches by install mode; and no workflow installs
 * the setup silently without saying which mode, so the tested mode cannot
 * drift away from the default without this failing.
 */
class WindowsInstallDefaultGateTest {

    private static final Path ROOT = Path.of("..").toAbsolutePath().normalize();
    private static final Path ISS = ROOT.resolve("packaging/windows/nmox-studio.iss");

    /** The script without its comments: a line whose first non-blank character is a semicolon. */
    private static String script() throws IOException {
        StringBuilder sb = new StringBuilder();
        for (String line : Files.readAllLines(ISS, StandardCharsets.UTF_8)) {
            if (!line.stripLeading().startsWith(";")) {
                sb.append(line).append('\n');
            }
        }
        return sb.toString();
    }

    @Test
    @DisplayName("the setup installs for the person running it unless they choose otherwise")
    void perUserIsTheDefault() throws IOException {
        String iss = script();
        assertThat(iss).as("unset means admin: the dialog would recommend all users and elevate")
                .contains("\nPrivilegesRequired=lowest\n");
        assertThat(iss).as("a shared machine can still be installed for everyone, by choice")
                .contains("\nPrivilegesRequiredOverridesAllowed=dialog\n");
        assertThat(iss).as("the folder follows the mode: {autopf} is the user's Programs folder per-user")
                .contains("\nDefaultDirName={autopf}\\NMOX Studio\n");
    }

    @Test
    @DisplayName("nothing in the setup needs an administrator in a per-user install")
    void perUserInstallWritesOnlyWhereTheUserMay() throws IOException {
        String iss = script();
        assertThat(iss).as("fixed machine-wide folders fail without elevation; the auto constants switch by mode")
                .doesNotContain("{commonpf").doesNotContain("{pf}").doesNotContain("{pf32}").doesNotContain("{pf64}")
                .doesNotContain("{commondesktop}").doesNotContain("{commonprograms}").doesNotContain("{sys}")
                .doesNotContain("{win}");
        // The one machine-wide registry root the script names is the system
        // PATH. Its Check function must refuse outside an all-users install,
        // or a per-user install would fail on a key it may not write.
        // an entry runs over several lines, each but the last ending in a backslash
        String entries = iss.replaceAll("\\\\\\r?\\n\\s*", " ");
        Matcher m = Pattern.compile("(?m)^Root: HKLM;[^\\n]*").matcher(entries);
        int machineWide = 0;
        while (m.find()) {
            machineWide++;
            Matcher check = Pattern.compile("Check: (\\w+)").matcher(m.group());
            assertThat(check.find()).as("an HKLM write carries a Check: %s", m.group()).isTrue();
            Matcher body = Pattern.compile("function " + check.group(1) + "\\(\\): Boolean;\\s*begin(.*?)end;",
                    Pattern.DOTALL).matcher(iss);
            assertThat(body.find()).as("the function %s is in [Code]", check.group(1)).isTrue();
            assertThat(body.group(1)).as("%s lets the HKLM write happen only in an all-users install", check.group(1))
                    .containsPattern("Result := IsAdminInstallMode and ");
        }
        assertThat(machineWide).as("HKLM entries in [Registry] (the census must not go blind)").isEqualTo(1);
    }

    /** The one step allowed to install without naming a mode: it is the proof of the default. */
    private static final String DEFAULT_STEP = "The default install is for this user";

    @Test
    @DisplayName("every silent install on a runner names its mode, except the one step that proves the default")
    void theTestedModeIsTheDefaultMode() throws IOException {
        Pattern silent = Pattern.compile("'/VERYSILENT'");
        int installs = 0;
        List<String> unnamed = new ArrayList<>();
        try (Stream<Path> files = Files.list(ROOT.resolve(".github/workflows"))) {
            for (Path wf : files.filter(p -> p.toString().endsWith(".yml")).sorted().toList()) {
                String step = "";
                for (String line : Files.readString(wf, StandardCharsets.UTF_8).replace("\r\n", "\n").split("\n")) {
                    if (line.startsWith("      - name: ")) {
                        step = line.substring("      - name: ".length()).strip();
                    }
                    // the uninstaller takes the same flags and has no mode to name
                    if (!silent.matcher(line).find() || line.contains("unins000.exe")) {
                        continue;
                    }
                    installs++;
                    assertThat(line).as("%s: no check installs for all users", wf.getFileName()).doesNotContain("/ALLUSERS");
                    if (!line.contains("'/CURRENTUSER'")) {
                        unnamed.add(wf.getFileName() + " / " + step);
                    }
                }
            }
        }
        assertThat(installs).as("silent installs found in the workflows (the census must not go blind)")
                .isGreaterThanOrEqualTo(7);
        assertThat(unnamed).as("installs that name no mode: only the step that proves the default may")
                .containsExactly("windows-installer-check.yml / " + DEFAULT_STEP);
    }

    @Test
    @DisplayName("the default is measured on a runner: no mode named, and it must land in the user's own folder")
    void theDefaultIsMeasuredOnARunner() throws IOException {
        String wf = Files.readString(ROOT.resolve(".github/workflows/windows-installer-check.yml"),
                StandardCharsets.UTF_8).replace("\r\n", "\n");
        int at = wf.indexOf("      - name: " + DEFAULT_STEP + "\n");
        assertThat(at).as("the step named \"%s\"", DEFAULT_STEP).isNotNegative();
        int end = wf.indexOf("\n      - name: ", at + 1);
        String step = wf.substring(at, end < 0 ? wf.length() : end);
        assertThat(wf.substring(0, at))
                .as("no install precedes the default's own, or UsePreviousPrivileges answers for it")
                .doesNotContain("'/VERYSILENT'");
        assertThat(step).as("the launcher is looked for under this user's Programs folder")
                .contains("$app = \"$env:LOCALAPPDATA\\Programs\\NMOX Studio\"")
                .contains("if (-not (Test-Path \"$app\\bin\\nmoxstudio64.exe\")) { throw");
        assertThat(step).as("and refused in the machine-wide ones")
                .contains("\"$env:ProgramFiles\\NMOX Studio\"")
                .contains("if (Test-Path $wide) { throw");
        assertThat(step).as("it cleans up, so the steps after it start from nothing")
                .contains("unins000.exe");
    }
}
