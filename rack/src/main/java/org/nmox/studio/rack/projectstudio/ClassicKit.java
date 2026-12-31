package org.nmox.studio.rack.projectstudio;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.json.JSONObject;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * The Classic Kit: extends an existing codebase with the classic web
 * stack — jQuery, MooTools, Prototype, Backbone (+Underscore),
 * Knockout — delivered either <em>vendored</em> (pinned minified builds
 * bundled with the IDE, copied into {@code vendor/} and script-tag
 * wired into index.html) or via <em>npm</em> (package.json
 * dependencies); plus never-clobber generators for the era's build
 * tooling: webpack.config.js, Gruntfile.js, gulpfile.js, bower.json.
 *
 * <p>Standards Kit shape: pure builders and planners so every claim is
 * testable, I/O at the edges, existing files never overwritten — a
 * generator whose target exists writes a {@code .suggested} sibling
 * instead. The bundled libraries live in {@code vendor/} next to this
 * class with their provenance in NOTICE-vendor.md. The wizard in the
 * File menu drives {@link #write}.</p>
 */
public final class ClassicKit {

    private ClassicKit() {
    }

    /** How a selected library reaches the project. */
    public enum Mode {
        /** Copy the bundled pinned build into vendor/ and wire a script tag. */
        VENDORED,
        /** Record the dependency in package.json (npm fetches it later). */
        NPM
    }

    /** What the wizard collected: library ids, delivery mode, generator ids. */
    public record Options(Set<String> libraries, Mode mode, Set<String> generators) {

        public Options {
            // LinkedHashSet copies: immutable to callers, but Set.copyOf would
            // scramble iteration order and with it the generated-file order
            libraries = java.util.Collections.unmodifiableSet(
                    new java.util.LinkedHashSet<>(libraries));
            generators = java.util.Collections.unmodifiableSet(
                    new java.util.LinkedHashSet<>(generators));
        }
    }

    /** One touched (or skipped) file, for the wizard's report. */
    public record Outcome(String path, String status, boolean changed) {
    }

    /**
     * One classic library the kit can deliver. {@code npmName == null}
     * means vendored-only (Prototype and MooTools have no canonical npm
     * package; {@link #npmNote} says so wherever npm is refused).
     * {@code scriptTag} is a compile-time literal, never assembled from
     * parts at runtime — markup construction from variables is exactly
     * what find-sec-bugs' XML-injection detector exists to catch, so
     * the catalog simply doesn't do it.
     */
    public record Lib(String id, String display, String version,
            String vendorFile, String scriptTag, String npmName, String npmRange) {

        public boolean npmCapable() {
            return npmName != null;
        }

        /** Checkbox-ready text: "jQuery 3.8.0". */
        public String label() {
            return display + " " + version;
        }
    }

    /** The honest reason Prototype's npm delivery stays grey. */
    public static final String PROTOTYPE_NPM_NOTE
            = "Prototype ships vendored only — no canonical npm package";

    /**
     * The same reason for whichever library npm cannot deliver, in the
     * one wording ({@link #PROTOTYPE_NPM_NOTE} is this for Prototype);
     * null for a library npm can deliver.
     */
    public static String npmNote(Lib lib) {
        return lib.npmCapable() ? null
                : lib.display() + " ships vendored only — no canonical npm package";
    }

    private static final Lib JQUERY = new Lib("jquery", "jQuery", "3.8.0",
            "jquery-3.8.0.min.js",
            "<script src=\"vendor/jquery-3.8.0.min.js\"></script>",
            "jquery", "^3.8.0");
    private static final Lib ALPINE = new Lib("alpine", "Alpine.js", "3.17.5",
            "alpinejs-3.17.5.min.js",
            "<script defer src=\"vendor/alpinejs-3.17.5.min.js\"></script>",
            "alpinejs", "^3.17.5");
    private static final Lib HTMX = new Lib("htmx", "htmx", "2.0.11",
            "htmx-2.0.11.min.js",
            "<script src=\"vendor/htmx-2.0.11.min.js\"></script>",
            "htmx.org", "^2.0.11");
    /**
     * Vendored only. Until 2026-11-13 npm mode wrote
     * {@code "mootools": "^1.6.0"}, a range the registry cannot resolve
     * ({@code npm install}: ETARGET, exit 1): the newest {@code mootools}
     * on npm is 1.5.2, described as "MooTools 1.5.2 Server library"
     * (mootools-node), not the browser file this kit vendors, and no
     * {@code mootools-core} package exists. {@code ClassicKitTest} holds
     * every range npm mode still writes to a dated registry check.
     */
    private static final Lib MOOTOOLS = new Lib("mootools", "MooTools Core (compat)", "1.6.0",
            "mootools-core-1.6.0-compat.min.js",
            "<script src=\"vendor/mootools-core-1.6.0-compat.min.js\"></script>",
            null, null);
    private static final Lib PROTOTYPE = new Lib("prototype", "Prototype", "1.7.3",
            "prototype-1.7.3.js",
            "<script src=\"vendor/prototype-1.7.3.js\"></script>",
            null, null);
    private static final Lib BACKBONE = new Lib("backbone", "Backbone", "1.6.1",
            "backbone-1.6.1.min.js",
            "<script src=\"vendor/backbone-1.6.1.min.js\"></script>",
            "backbone", "^1.6.1");
    private static final Lib KNOCKOUT = new Lib("knockout", "Knockout", "3.5.3",
            "knockout-3.5.3.js",
            "<script src=\"vendor/knockout-3.5.3.js\"></script>",
            "knockout", "^3.5.3");

    /** Not selectable on its own: Backbone's hard dependency, wired first. */
    private static final Lib UNDERSCORE = new Lib("underscore", "Underscore", "1.13.8",
            "underscore-1.13.8.min.js",
            "<script src=\"vendor/underscore-1.13.8.min.js\"></script>",
            "underscore", "^1.13.8");

    /** The selectable catalog, dialog order. */
    public static List<Lib> libraries() {
        return List.of(JQUERY, MOOTOOLS, PROTOTYPE, BACKBONE, KNOCKOUT, ALPINE, HTMX);
    }

    /** Backbone's silent companion, for labels and tests. */
    public static Lib underscore() {
        return UNDERSCORE;
    }

    /** The generator ids the wizard offers, report order. */
    public static List<String> generatorIds() {
        return List.of("webpack", "grunt", "gulp", "bower");
    }

    // ---- planning (pure) ----

    /**
     * The libraries that will actually be delivered, in catalog order,
     * with Underscore slotted in front of Backbone — Backbone is
     * useless without it, and the script tag order matters.
     */
    static List<Lib> deliveryList(Options opts) {
        List<Lib> out = new ArrayList<>();
        for (Lib lib : libraries()) {
            if (!opts.libraries().contains(lib.id())) {
                continue;
            }
            if ("backbone".equals(lib.id())) {
                out.add(UNDERSCORE);
            }
            out.add(lib);
        }
        return out;
    }

    /** False when the wizard's OK would do nothing at all. */
    public static boolean hasWork(Options opts) {
        return !opts.libraries().isEmpty() || !opts.generators().isEmpty();
    }

    /**
     * The wizard's honesty gate: human-readable problems with this plan,
     * empty when it is sound. The dialog shows these and stops — the
     * write path repeats the same refusals per-file for API callers.
     */
    public static List<String> validate(Options opts, File projectDir) {
        List<String> warnings = new ArrayList<>();
        if (!hasWork(opts)) {
            warnings.add("Nothing selected — pick at least one library or generator.");
        }
        if (opts.mode() == Mode.NPM && !opts.libraries().isEmpty()
                && !new File(projectDir, "package.json").isFile()) {
            warnings.add("No package.json here — npm delivery has nowhere to record "
                    + "dependencies; use Vendored.");
        }
        if (opts.mode() == Mode.NPM) {
            for (Lib lib : libraries()) {
                if (!lib.npmCapable() && opts.libraries().contains(lib.id())) {
                    warnings.add(npmNote(lib) + " — it will be skipped.");
                }
            }
        }
        return warnings;
    }

    // ---- the write path (I/O at the edges) ----

    /**
     * Applies the plan to the project: library delivery first (vendored
     * copy + script wiring, or package.json dependencies), then the
     * selected generators. Existing files are never overwritten.
     * Returns what happened, file by file.
     */
    public static List<Outcome> write(File projectDir, Options opts) throws IOException {
        List<Outcome> outcomes = new ArrayList<>();
        List<Lib> delivery = deliveryList(opts);
        List<Lib> delivered = List.of();
        if (!delivery.isEmpty()) {
            if (opts.mode() == Mode.VENDORED) {
                delivered = vendorLibraries(projectDir, delivery, outcomes);
            } else {
                npmLibraries(projectDir, delivery, outcomes);
            }
        }
        if (opts.generators().contains("webpack")) {
            String entry = detectEntry(projectDir);
            outcomes.add(writeGenerated(projectDir, "webpack.config.js",
                    webpackConfig(entry != null ? entry : "./src/index.js", entry != null)));
        }
        if (opts.generators().contains("grunt")) {
            outcomes.add(writeGenerated(projectDir, "Gruntfile.js",
                    gruntfile(detectJsDir(projectDir))));
        }
        if (opts.generators().contains("gulp")) {
            outcomes.add(writeGenerated(projectDir, "gulpfile.js",
                    gulpfile(detectJsDir(projectDir))));
        }
        if (opts.generators().contains("bower")) {
            // bower.json records the libraries only when they arrive as files
            // (vendored); npm-delivered deps belong to package.json alone, and
            // a version that the page had before is not the one we would write
            outcomes.add(writeGenerated(projectDir, "bower.json",
                    bowerJson(projectDir.getName(), delivered)));
        }
        return outcomes;
    }

    // ---- vendored delivery ----

    /** Writes the files the page does not have yet, and says which libraries are here in our version. */
    private static List<Lib> vendorLibraries(File projectDir, List<Lib> delivery,
            List<Outcome> outcomes) throws IOException {
        File index = new File(projectDir, "index.html");
        String page = index.isFile() ? KitFiles.rewrite(index, text -> text).before() : "";
        List<Lib> delivered = new ArrayList<>();
        for (Lib lib : delivery) {
            String rel = "vendor/" + lib.vendorFile();
            PageScripts.Tag loaded = loadedBy(page, lib, there(projectDir));
            if (loaded != null && !loaded.path().equals(rel)) {
                outcomes.add(new Outcome(loaded.src(), "index.html loads this " + lib.display() + " already, untouched", false));
                continue;
            }
            delivered.add(lib);
            File target = new File(projectDir, rel);
            if (target.exists()) {
                outcomes.add(new Outcome(rel, "already exists, untouched", false));
                continue;
            }
            Files.createDirectories(target.getParentFile().toPath());
            Files.write(target.toPath(), vendorBytes(lib.vendorFile()));
            outcomes.add(new Outcome(rel, "written", true));
        }
        outcomes.add(wireIndex(projectDir, delivery));
        return delivered;
    }

    /**
     * The bundled pinned build, byte for byte — provenance and SHA-256
     * in NOTICE-vendor.md beside the files.
     */
    static byte[] vendorBytes(String file) throws IOException {
        try (InputStream in = ClassicKit.class.getResourceAsStream("vendor/" + file)) {
            if (in == null) {
                throw new IOException("Bundled library missing from the IDE: " + file);
            }
            return in.readAllBytes();
        }
    }

    private static Outcome wireIndex(File projectDir, List<Lib> delivery) throws IOException {
        File index = new File(projectDir, "index.html");
        if (!index.isFile()) {
            Files.writeString(index.toPath(), skeleton(projectDir.getName(), delivery),
                    StandardCharsets.UTF_8);
            return new Outcome("index.html", "written — page skeleton with the script tags", true);
        }
        KitFiles.Rewrite page = KitFiles.rewrite(index, text -> wireScripts(text, delivery, there(projectDir)));
        List<String> missing = delivery.stream().filter(lib -> loadedBy(page.after(), lib, there(projectDir)) == null)
                .map(Lib::display).toList();
        String status = missing.isEmpty() ? page.changed() ? "wired" : "already wired"
                : !HtmlWiring.hasHeadClose(page.after()) ? "skipped — no </head> to wire into"
                : (page.changed() ? "wired, but not " : "not wired: ") + String.join(", ", missing)
                + " (the page loads Underscore with defer or async; put the script tag of Backbone behind it, the same way)";
        return new Outcome("index.html", status + page.note(), page.changed());
    }

    /** Whether what a page asks for can be there: a file beside it is looked for, any other address is believed. */
    private static Predicate<PageScripts.Tag> there(File projectDir) {
        return tag -> !tag.beside() || new File(projectDir, tag.path()).isFile();
    }

    /**
     * The tag by which the page loads this library, in whatever version and
     * from wherever, or null. Such a page keeps what it has: a second jQuery
     * behind the first drops every plugin the first one had. A build that is
     * named after something else is not seen.
     */
    static PageScripts.Tag loadedBy(String html, Lib lib, Predicate<PageScripts.Tag> there) {
        String stem = lib.vendorFile().substring(0, lib.vendorFile().indexOf('-' + lib.version()));
        Pattern file = Pattern.compile("(?i)" + stem.replace("alpinejs", "alpine(?:js)?")
                + "(?:-(?:v?\\d[\\d.]{0,20}?|latest|umd|min|compat|nocompat))*(?:\\.(?:slim|umd|debug|min))*\\.js");
        // cdn.example/npm/alpinejs@3.x.x/dist/cdn.min.js and unpkg.com/htmx.org@2.0.4 name it in the address alone
        Pattern address = Pattern.compile("(?i).*/" + Pattern.quote(lib.npmName() == null ? stem : lib.npmName())
                + "@[^/]{1,40}(?:/dist/cdn(?:\\.min)?\\.js)?");
        return PageScripts.of(html).stream()
                .filter(tag -> file.matcher(tag.file()).matches() || address.matcher(tag.path()).matches())
                .filter(there).findFirst().orElse(null);
    }

    /**
     * Script tags for every delivered library the page does not already
     * load, inserted before {@code </head>} via the shared
     * {@link HtmlWiring} seam. Delivery order is preserved, so
     * Underscore's tag lands ahead of Backbone's. Where the page has
     * Underscore further down, Backbone goes behind it; where that one waits
     * until the page is read, Backbone is left out. Running it twice
     * changes nothing. The tags themselves are catalog literals — no
     * markup is assembled from variables here.
     */
    static String wireScripts(String html, List<Lib> delivery, Predicate<PageScripts.Tag> there) {
        StringBuilder add = new StringBuilder();
        String page = html;
        for (Lib lib : delivery) {
            if (loadedBy(html, lib, there) != null) {
                continue;
            }
            PageScripts.Tag needed = lib == BACKBONE ? loadedBy(html, UNDERSCORE, there) : null;
            if (needed != null && needed.later()) {
                continue;
            }
            if (needed != null && HtmlWiring.isBehindHead(html, needed.start())) {
                page = page.substring(0, needed.end()) + "\n  " + lib.scriptTag() + page.substring(needed.end());
            } else {
                add.append("  ").append(lib.scriptTag()).append('\n');
            }
        }
        return HtmlWiring.insertBeforeHeadClose(page, add.toString());
    }

    /**
     * The page created when the project has no index.html: an old-school
     * skeleton — header/content divs, scripts loaded from plain tags in
     * the head, no modules, no app shell. The markup is one constant;
     * dynamic data enters only through explicit escaped substitution
     * (the anti-injection idiom, proven by the hostile-title test).
     */
    private static final String SKELETON_TEMPLATE = """
            <!DOCTYPE html>
            <html lang="en">
            <head>
              <meta charset="utf-8">
              <title>__TITLE__</title>
            __SCRIPTS__</head>
            <body>
              <div id="header">
                <h1>__TITLE__</h1>
              </div>
              <div id="content">
                <p>Generated by NMOX Studio's Classic Kit.</p>
              </div>
            </body>
            </html>
            """;

    static String skeleton(String title, List<Lib> delivery) {
        StringBuilder scripts = new StringBuilder();
        for (Lib lib : delivery) {
            scripts.append("  ").append(lib.scriptTag()).append('\n');
        }
        return SKELETON_TEMPLATE
                .replace("__TITLE__", PwaKit.escapeHtml(title))
                .replace("__SCRIPTS__", scripts);
    }

    // ---- npm delivery ----

    private static void npmLibraries(File projectDir, List<Lib> delivery,
            List<Outcome> outcomes) throws IOException {
        File pkg = new File(projectDir, "package.json");
        if (!pkg.isFile()) {
            outcomes.add(new Outcome("package.json",
                    "skipped (no package.json — use Vendored)", false));
            return;
        }
        JSONObject json;
        try {
            json = new JSONObject(Files.readString(pkg.toPath(), StandardCharsets.UTF_8));
        } catch (RuntimeException bad) {
            throw new IOException("Malformed package.json: " + bad.getMessage(), bad);
        }
        JSONObject deps = json.optJSONObject("dependencies");
        JSONObject devDeps = json.optJSONObject("devDependencies");
        boolean changed = false;
        for (Lib lib : delivery) {
            if (!lib.npmCapable()) {
                outcomes.add(new Outcome("package.json",
                        lib.display() + ": " + npmNote(lib), false));
                continue;
            }
            if ((deps != null && deps.has(lib.npmName()))
                    || (devDeps != null && devDeps.has(lib.npmName()))) {
                outcomes.add(new Outcome("package.json",
                        lib.npmName() + " already a dependency, untouched", false));
                continue;
            }
            if (deps == null) {
                deps = new JSONObject();
                json.put("dependencies", deps);
            }
            deps.put(lib.npmName(), lib.npmRange());
            changed = true;
            outcomes.add(new Outcome("package.json",
                    lib.npmName() + " " + lib.npmRange() + " added to dependencies", true));
        }
        if (changed) {
            // the package.json editor's idiom: org.json round-trip, two-space
            // indent — fields the kit doesn't know about survive untouched
            Files.writeString(pkg.toPath(), json.toString(2) + "\n", StandardCharsets.UTF_8);
        }
    }

    // ---- generators (pure builders) ----

    /**
     * The project's real entry point, checked at the era's conventional
     * spots in order — or null when none exists (the config then says
     * so in a comment instead of pretending).
     */
    static String detectEntry(File projectDir) {
        for (String candidate : new String[]{
            "src/index.js", "js/app.js", "js/main.js", "index.js"}) {
            if (new File(projectDir, candidate).isFile()) {
                return "./" + candidate;
            }
        }
        return null;
    }

    /** The project's actual script directory: js/, then src/, else js. */
    static String detectJsDir(File projectDir) {
        for (String candidate : new String[]{"js", "src"}) {
            if (new File(projectDir, candidate).isDirectory()) {
                return candidate;
            }
        }
        return "js";
    }

    /**
     * webpack.config.js, written to be read: detected entry (or an
     * honest comment when detection found nothing), one bundle in
     * dist/, mode from the CLI, dev server hosting the project root.
     */
    static String webpackConfig(String entry, boolean detected) {
        String entryComment = detected
                ? "// Entry: found in this project."
                : "// Entry: no conventional entry file found — adjust this to your real one.";
        return """
                // webpack.config.js — generated by NMOX Studio's Classic Kit. Edit freely.
                const path = require('path');

                module.exports = (env, argv) => ({
                  %s
                  entry: '%s',

                  // One bundle: dist/bundle.js — point your script tag there.
                  output: {
                    path: path.resolve(__dirname, 'dist'),
                    filename: 'bundle.js',
                  },

                  // `webpack --mode production` minifies; development keeps builds
                  // fast and debuggable. No flag defaults to development.
                  mode: argv && argv.mode ? argv.mode : 'development',

                  // `webpack serve` hosts the project root, so the plain
                  // index.html keeps working while the bundle rebuilds on save.
                  devServer: {
                    static: { directory: __dirname },
                  },
                });
                """.formatted(entryComment, entry);
    }

    /**
     * Gruntfile.js: uglify the project's script directory into dist/,
     * watch to re-run on save, build/default task aliases.
     */
    /**
     * The Gruntfile the kit would write for this project (v2.162.0) — the
     * docs forge stages a classic site with the kit's own file so DYNAMO's
     * TASK knob parses a real one. Reads the project's js directory only.
     */
    public static String gruntfileFor(File projectDir) {
        return gruntfile(detectJsDir(projectDir));
    }

    static String gruntfile(String jsDir) {
        return """
                // Gruntfile.js — generated by NMOX Studio's Classic Kit. Edit freely.
                // Task dependencies: npm i -D grunt grunt-contrib-uglify grunt-contrib-watch
                module.exports = function (grunt) {
                  grunt.initConfig({
                    // Minify every script in %1$s/ into dist/, one .min.js each.
                    uglify: {
                      build: {
                        files: [{
                          expand: true,
                          cwd: '%1$s',
                          src: ['**/*.js', '!**/*.min.js'],
                          dest: 'dist',
                          ext: '.min.js',
                        }],
                      },
                    },

                    // Rebuild on save.
                    watch: {
                      scripts: {
                        files: ['%1$s/**/*.js'],
                        tasks: ['uglify'],
                      },
                    },
                  });

                  grunt.loadNpmTasks('grunt-contrib-uglify');
                  grunt.loadNpmTasks('grunt-contrib-watch');

                  grunt.registerTask('build', ['uglify']);
                  grunt.registerTask('default', ['build']);
                };
                """.formatted(jsDir);
    }

    /**
     * gulpfile.js in gulp 4 style — named exports, series for the watch
     * loop — same build shape as the Gruntfile.
     */
    static String gulpfile(String jsDir) {
        return """
                // gulpfile.js — generated by NMOX Studio's Classic Kit. Edit freely.
                // Task dependencies: npm i -D gulp gulp-uglify
                const { src, dest, watch, series } = require('gulp');
                const uglify = require('gulp-uglify');

                // Minify every script in %1$s/ into dist/.
                function build() {
                  return src('%1$s/**/*.js')
                    .pipe(uglify())
                    .pipe(dest('dist'));
                }

                exports.build = build;

                // Rebuild on save.
                exports.watch = function () {
                  watch('%1$s/**/*.js', series(build));
                };

                exports.default = build;
                """.formatted(jsDir);
    }

    /**
     * bower.json: name from the project folder, dependencies recording
     * whatever libraries this run delivers vendored — so bower-era
     * projects keep an honest ledger of what they load.
     */
    static String bowerJson(String name, List<Lib> vendored) {
        JSONObject bower = new JSONObject();
        bower.put("name", name);
        bower.put("private", true);
        JSONObject deps = new JSONObject();
        for (Lib lib : vendored) {
            deps.put(lib.id(), "^" + lib.version());
        }
        bower.put("dependencies", deps);
        return bower.toString(2) + "\n";
    }

    /**
     * The never-clobber write (the Standards Kit rule, extended for
     * config files people edit): fresh target → written; existing and
     * byte-identical → untouched; existing and different → a
     * {@code .suggested} sibling carries the proposal — unless a
     * suggestion already sits there, which is never overwritten either.
     */
    private static Outcome writeGenerated(File dir, String name, String content)
            throws IOException {
        KitFiles.Write w = KitFiles.writeNeverClobber(dir, name, content);
        return new Outcome(w.path(), w.status(), w.changed());
    }
}
