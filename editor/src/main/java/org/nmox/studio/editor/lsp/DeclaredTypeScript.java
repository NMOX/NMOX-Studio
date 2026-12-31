package org.nmox.studio.editor.lsp;

import java.io.File;
import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONException;
import org.json.JSONObject;
import org.nmox.studio.core.util.BoundedReads;
import org.nmox.studio.rack.devices.ProjectInspector;

/**
 * The TypeScript a project asks for and does not have yet (ledger 151): a
 * clone opened before its {@code npm install}. The person's own TypeScript 7
 * or the app's checks its files until then, with version 7's errors, and
 * nothing said that these were not the project's own.
 */
final class DeclaredTypeScript {

    /** More than any range a person writes; a git address may be longer, and is cut. */
    private static final int SHOWN = 40;

    private static final Pattern MAJOR = Pattern.compile("\\d{1,4}");

    private DeclaredTypeScript() {
    }

    /**
     * Says which TypeScript checks this project's files, once for each
     * project, when it asks for another one. Called when no TypeScript is
     * installed for it, with the server that has started or null; gives
     * that server back.
     */
    static <T> T explained(File dir, File reader, T started) {
        if (started != null && dir != null) {
            String asked = in(dir);
            String serving = TsNative.versionOf(reader);
            if (asked != null && excludes(asked, Math.max(7, major(serving)))) {
                LanguageServerHealth.reportNotInstalledYet(dir, asked, serving,
                        ProjectInspector.nodePackageManager(dir) + " install");
            }
        }
        return started;
    }

    /** What the project's own package.json asks for, as written there, or null. */
    static String in(File dir) {
        File manifest = new File(dir, "package.json");
        if (!manifest.isFile()) {
            return null;
        }
        try {
            JSONObject json = new JSONObject(BoundedReads.read(manifest.toPath()));
            for (String group : new String[] {"devDependencies", "dependencies"}) {
                JSONObject names = json.optJSONObject(group);
                String asked = names == null ? "" : names.optString("typescript", "").replaceAll("\\s+", " ").strip();
                if (!asked.isEmpty()) {
                    return asked.length() > SHOWN ? asked.substring(0, SHOWN) + "\u2026" : asked;
                }
            }
        } catch (IOException | JSONException unreadable) {
            // then it asks for nothing that can be read, and nothing is said of it
        }
        return null;
    }

    /** The first number in it, or -1: a compiler whose version cannot be read is a 7, the first without a tsserver. */
    private static int major(String version) {
        Matcher number = MAJOR.matcher(version);
        return number.find() ? Integer.parseInt(number.group()) : -1;
    }

    /**
     * Whether this range surely has no version with that major number. What
     * names no version ({@code latest}, {@code catalog:}, a git address) may
     * mean any, and nothing is said of it: a notice that is wrong is worse
     * than none.
     */
    static boolean excludes(String asked, int major) {
        String range = asked.startsWith("npm:typescript@") ? asked.substring("npm:typescript@".length()) : asked;
        if (!RANGE.matcher(range).matches()) {
            return false;
        }
        for (String either : range.split("\\|\\|", -1)) {
            Matcher part = PART.matcher(either.replace(" - ", " <="));
            boolean fits = true;
            while (part.find()) {
                String sign = part.group(1);
                int number = Integer.parseInt(part.group(2));
                boolean whole = part.group(3).matches("[.0xX*]*");
                fits &= switch (sign) {
                    case ">", ">=" -> major >= number;
                    case "<" -> whole ? major < number : major <= number;
                    case "<=" -> major <= number;
                    default -> major == number || either.contains(" - ") && part.start() == 0 && major >= number;
                };
            }
            if (fits) {
                return false;
            }
        }
        return true;
    }

    /** Numbers, signs and spaces: a range that can be read here. */
    private static final Pattern RANGE = Pattern.compile("[\\s\\d.xX*^~<>=|v-]+|[\\s^~<>=v]*\\d+(\\.\\d+)*[-+][\\w.+-]+");

    /** A sign, the major number, and what follows it. */
    private static final Pattern PART = Pattern.compile("(?<![\\w.])\\s*([<>]=?|)[\\s=^~v]*(\\d{1,4})([\\w.*+-]*)");
}
