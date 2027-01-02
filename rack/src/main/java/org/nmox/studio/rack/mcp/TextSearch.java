package org.nmox.studio.rack.mcp;

import java.io.File;
import java.nio.file.FileVisitResult;
import org.nmox.studio.core.util.Trees;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * A bounded, read-only text search over the aimed project (v2.79.0) —
 * the Agent Port's {@code search_text}: a case-insensitive LITERAL (an
 * agent that wants regex has its own grep; a literal never surprises),
 * over at most {@link #MAX_FILES} text files under {@link #MAX_FILE_BYTES}
 * each, skipping the same heavy directories the symbol index skips and
 * anything with a NUL in its first bytes, at most {@link #MAX_HITS}
 * hits with each line clipped to {@link #MAX_LINE} characters. Every
 * cap is REPORTED ({@code truncated}, {@code filesScanned}) so a partial
 * answer never reads as a complete one. Pure: the walk is the only I/O.
 */
final class TextSearch {

    static final int MAX_FILES = 2_000;
    static final int MAX_FILE_BYTES = 256 * 1024;
    static final int MAX_HITS = 50;
    static final int MAX_LINE = 200;
    static final int MAX_DEPTH = 32;
    /** One home since ledger 110, plus {@code vendor}: an agent asking
     *  the Agent Port where a string lives wants the project's own code,
     *  and a vendored dependency would bury it under the 50-hit cap. */
    static final Set<String> SKIP_DIRS =
            org.nmox.studio.core.util.HeavyDirs.plus("vendor");

    /**
     * Files that hold secrets by design: never searched, never listed
     * (v2.84.0). A star stands for any characters, and a name counts in
     * whatever case it is written. The user guide prints this list, and
     * {@code AgentPortDocsTest} holds the two together. Since 3.24.28 it
     * names what agents and their tools write too: {@code .mcp.json} is
     * where this very port's token is pasted.
     */
    static final List<String> SECRET_NAMES = List.of(
            ".env", ".env.*", "*.env", ".envrc", ".envrc.*", ".dev.vars", ".dev.vars.*",
            ".mcp.json", ".mcp.json.*", "mcp.json", "mcp_config.json", ".claude.json", "claude_desktop_config.json",
            ".npmrc", ".yarnrc", ".yarnrc.yml", ".pypirc", "auth.json",
            ".netrc", "_netrc", ".git-credentials", ".htpasswd", ".pgpass", "pgpass.conf", ".my.cnf",
            ".dockercfg", "kubeconfig", ".vault-token",
            "secrets.json", "secrets.yaml", "secrets.yml", "secrets.toml",
            "credentials", "credentials.json", "credentials.yaml", "credentials.yml", "credentials.toml",
            "application_default_credentials.json", "client_secret*.json", "local.settings.json",
            "service-account*.json", "service_account*.json", "serviceaccount*.json", "*firebase-adminsdk*.json",
            "*.tfvars", "*.tfvars.json", "*.tfstate", "*.tfstate.*", ".terraformrc",
            "id_rsa", "id_dsa", "id_ecdsa", "id_ecdsa_sk", "id_ed25519", "id_ed25519_sk",
            "*.pem", "*.key", "*.p8", "*.p12", "*.pfx", "*.jks", "*.keystore", "*.ppk");

    private static final List<java.util.regex.Pattern> SECRET = SECRET_NAMES.stream()
            .map(name -> java.util.regex.Pattern.compile(java.util.Arrays.stream(name.split("\\*", -1))
                    .map(part -> part.isEmpty() ? "" : java.util.regex.Pattern.quote(part))
                    .collect(java.util.stream.Collectors.joining(".*")), java.util.regex.Pattern.DOTALL))
            .toList();

    private TextSearch() {
    }

    /**
     * Whether a file is one the product never reads on an agent's behalf:
     * the .env family (the editor's own env law — an agent may learn a
     * KEY's name through the IDE, never its value), package-manager rc
     * files that carry auth tokens, an agent's own configuration, the
     * variables and state of Terraform, and private keys / certificates. A
     * search that could return {@code API_KEY=…} is a disclosure, so the
     * answer is total: not searched, not counted, not completable.
     */
    static boolean isSecretBearing(String fileName) {
        String n = fileName.toLowerCase(Locale.ROOT);
        return SECRET.stream().anyMatch(name -> name.matcher(n).matches());
    }

    /** The same for a path somebody wrote: as it is written, and as what it leads to. */
    static boolean isSecretBearing(File root, String path) {
        try {
            Path asked = root.toPath().resolve(path.replace('\\', '/')).normalize();
            if (asked.getFileName() != null && isSecretBearing(asked.getFileName().toString())) {
                return true;
            }
            Path real = Files.exists(asked) ? asked.toRealPath() : asked;
            return real.getFileName() != null && isSecretBearing(real.getFileName().toString());
        } catch (IOException | java.nio.file.InvalidPathException unreadable) {
            return false; // nobody can read it, the index included
        }
    }

    /** One hit: file relative to the root, 1-based line, the clipped line text. */
    record Hit(String file, int line, String text) {
    }

    /**
     * The answer: hits, how many files were read, whether the answer may be
     * missing matches. {@code truncated} reports EITHER cause — the hit cap
     * bit, or the walk stopped short of the project ({@link #MAX_FILES} or an
     * unreadable subtree) so files past it were never opened. The two are
     * deliberately one flag because a reader can only act on one question:
     * is this everything? They are NOT one variable, which is the bug
     * v2.184.0 fixed — the walk's floor was raised before the per-file loop
     * and the loop's own {@code break} then ended the search after ONE file,
     * so every project over the cap answered {@code filesScanned: 1}.
     */
    record Answer(List<Hit> hits, int filesScanned, boolean truncated) {
    }

    static Answer search(Path root, String query, int limit) {
        if (root == null || query == null || query.isBlank() || limit <= 0) {
            return new Answer(List.of(), 0, false);
        }
        String needle = query.toLowerCase(Locale.ROOT);
        int cap = Math.min(limit, MAX_HITS);
        List<Path> files = new ArrayList<>();
        // a capped walk is a FLOOR on the project, not a reason to stop
        // reading the files it did list (McpCompletions' shape, v2.85.0)
        boolean walkCapped = collect(root, files);
        List<Hit> hits = new ArrayList<>();
        int scanned = 0;
        boolean hitCap = false;
        for (Path file : files) {
            String text = readText(file);
            if (text == null) {
                continue;
            }
            scanned++;
            String[] lines = text.split("\\r?\\n", -1);
            for (int i = 0; i < lines.length; i++) {
                if (lines[i].toLowerCase(Locale.ROOT).contains(needle)) {
                    // the hit cap is EXACT: it bites only when a (cap+1)th
                    // match exists — a file with exactly cap matches is complete
                    if (hits.size() >= cap) {
                        hitCap = true;
                        break;
                    }
                    hits.add(new Hit(root.relativize(file).toString().replace(java.io.File.separatorChar, '/'),
                            i + 1, clip(lines[i].strip())));
                }
            }
            if (hitCap) {
                break;
            }
        }
        return new Answer(List.copyOf(hits), scanned, hitCap || walkCapped);
    }

    /** The project's files relative to root, forward-slashed, the same walk and caps search uses (v2.84.0). */
    static List<String> relativeFiles(Path root) {
        return relativeFilesBounded(root).files();
    }

    /** The file list and whether the walk's cap cut it short (v2.85.0): a capped list is a floor, not a total. */
    record Listing(List<String> files, boolean truncated) {
    }

    static Listing relativeFilesBounded(Path root) {
        List<Path> files = new java.util.ArrayList<>();
        boolean truncated = collect(root, files);
        List<String> rel = new java.util.ArrayList<>(files.size());
        for (Path f : files) {
            rel.add(root.relativize(f).toString().replace(java.io.File.separatorChar, '/'));
        }
        return new Listing(rel, truncated);
    }

    /** Files under root in walk order; true when the file cap stopped the walk. */
    private static boolean collect(Path root, List<Path> into) {
        boolean[] capped = {false};
        try {
            Trees.walk(root, MAX_DEPTH, false, (p, own, link) -> {
                if (!p.equals(root) && SKIP_DIRS.contains(p.getFileName().toString())) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                if (own.isDirectory() || isSecretBearing(p.getFileName().toString()) || link && !staysInside(root, p)) {
                    return FileVisitResult.CONTINUE;
                }
                if (into.size() >= MAX_FILES) {
                    capped[0] = true;
                    return FileVisitResult.TERMINATE;
                }
                into.add(p);
                return FileVisitResult.CONTINUE;
            });
        } catch (IOException | java.io.UncheckedIOException e) {
            // an unreadable subtree ends the walk where it stands
            return true;
        }
        return capped[0];
    }

    /** Whether a link is another name for a file the walk would have listed itself. */
    private static boolean staysInside(Path root, Path link) {
        try {
            Path real = link.toRealPath();
            Path project = root.toRealPath();
            if (!Files.isRegularFile(real) || !real.startsWith(project) || isSecretBearing(real.getFileName().toString())) {
                return false;
            }
            for (Path part : project.relativize(real)) {
                if (SKIP_DIRS.contains(part.toString())) {
                    return false; // .git/config may name a token
                }
            }
            return true;
        } catch (IOException leadsNowhere) {
            return false;
        }
    }

    /** The file's text, or null when it is over the cap or binary. */
    private static String readText(Path file) {
        try {
            if (Files.size(file) > MAX_FILE_BYTES) {
                return null;
            }
            byte[] bytes = Files.readAllBytes(file);
            int probe = Math.min(bytes.length, 8_192);
            for (int i = 0; i < probe; i++) {
                if (bytes[i] == 0) {
                    return null;
                }
            }
            return new String(bytes, StandardCharsets.UTF_8);
        } catch (IOException e) {
            return null;
        }
    }

    private static String clip(String line) {
        if (line.length() <= MAX_LINE) {
            return line;
        }
        int end = line.offsetByCodePoints(0, Math.min(line.codePointCount(0, line.length()), MAX_LINE));
        return line.substring(0, end) + "\u2026";
    }

    /** The structured object — the single source of truth Texts renders. */
    static JSONObject toJson(String query, Answer a) {
        JSONArray hits = new JSONArray();
        for (Hit h : a.hits()) {
            hits.put(new JSONObject().put("file", h.file()).put("line", h.line()).put("text", h.text()));
        }
        return new JSONObject()
                .put("query", query == null ? "" : query.strip())
                .put("matches", hits)
                .put("filesScanned", a.filesScanned())
                .put("truncated", a.truncated());
    }
}
