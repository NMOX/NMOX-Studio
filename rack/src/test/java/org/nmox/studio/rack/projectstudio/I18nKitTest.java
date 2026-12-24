package org.nmox.studio.rack.projectstudio;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.json.JSONObject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The I18n Kit's laws: idempotent wiring, never-clobber, honest
 * refusals — and the kit-specific ones: both catalogs parse as real
 * JSON with IDENTICAL key sets (a sample pair that already disagrees
 * would teach catalog drift on day one), and the helper keeps the
 * document's {@code lang} truthful.
 */
class I18nKitTest {

    @Test
    @DisplayName("wire(): the script tag lands once — run twice, nothing doubles")
    void wireIsIdempotent() {
        String page = "<html><head><title>x</title></head><body></body></html>";
        String once = I18nKit.wire(page);
        assertThat(once).contains("i18n.js");
        assertThat(I18nKit.wire(once)).isEqualTo(once);
    }

    @Test
    @DisplayName("no </head> means no script tag — never a guess")
    void refusesHeadlessPage() {
        String fragment = "<div>not a full page</div>";
        assertThat(I18nKit.wire(fragment)).isEqualTo(fragment);
    }

    @Test
    @DisplayName("the sample catalogs are real JSON with identical key sets")
    void catalogsAgree() {
        JSONObject en = new JSONObject(I18nKit.enCatalog("demo"));
        JSONObject es = new JSONObject(I18nKit.esCatalog("demo"));
        assertThat(es.keySet()).isEqualTo(en.keySet());
        assertThat(en.keySet()).isNotEmpty();
    }

    @Test
    @DisplayName("the helper keeps <html lang> truthful and never blanks a missing key")
    void helperClaims() {
        String js = I18nKit.helper();
        assertThat(js).contains("document.documentElement.lang = tag");
        assertThat(js)
                .as("a right-to-left catalog must mirror the page, not only its words")
                .contains("document.documentElement.dir =")
                .contains("['ar', 'he', 'fa', 'ur'].includes(tag) ? 'rtl' : 'ltr'");
        assertThat(js)
                .as("a missing key must surface, never vanish")
                .contains("I18N.messages[key] ?? key");
    }

    /**
     * The helper set {@code textContent} and nothing else, so a page it
     * translated kept every {@code alt} and {@code aria-label} in the
     * language it was written in: the words a screen reader says were the
     * ones no catalog could reach. An attribute is keyed by its own name,
     * and the helper sets it with the same lookup, so a missing key shows
     * there as it does in text.
     */
    @Test
    @DisplayName("the helper translates the attributes a person reads or hears, each by its own name")
    void helperTranslatesAttributes() {
        String js = I18nKit.helper();
        assertThat(js).contains("attributes: ['alt', 'aria-label', 'title', 'placeholder'],");
        assertThat(js)
                .as("each named attribute is selected by data-i18n-<name> and set from the catalog")
                .contains("for (const name of I18N.attributes) {")
                .contains("document.querySelectorAll(`[data-i18n-${name}]`)")
                .contains("el.setAttribute(name, t(el.getAttribute(`data-i18n-${name}`)));");
        assertThat(I18nKit.notes("demo"))
                .as("the notes show the attribute form, or nobody finds it")
                .contains("data-i18n-alt=\"hero.alt\"");
    }

    /**
     * Two calls to {@code setLocale} can be on the wire at once: the first
     * load and a click, or two quick clicks. The helper applied whichever
     * catalog arrived last, so a slow answer to the older call put back the
     * language the visitor had just left. The newest call wins. The helper
     * is run for real when node is on this machine, with a {@code fetch}
     * whose answers the test releases in the wrong order; its shape is held
     * everywhere, because a machine without node must not pass by default.
     */
    @Test
    @DisplayName("the newest setLocale wins, however late an older catalog arrives")
    void newestLocaleWins(@TempDir Path work) throws IOException {
        String js = I18nKit.helper();
        String body = js.substring(js.indexOf("async function setLocale(tag) {"), js.indexOf("function t(key)"));
        assertThat(body).as("the call takes its number before it waits for anything")
                .containsSubsequence("const mine = ++I18N.asked;", "await ");
        long waits = body.lines().filter(l -> l.contains("await ")).count();
        long checks = body.lines().filter(l -> l.strip().equals("if (mine !== I18N.asked) return;")).count();
        assertThat(waits).as("places setLocale waits for the network").isEqualTo(2);
        assertThat(checks).as("after each wait, a call that is no longer the newest stops").isEqualTo(waits);
        for (String after : new String[] {"await fetch(", "await res.json()"}) {
            String rest = body.substring(body.indexOf(after));
            assertThat(rest.indexOf("if (mine !== I18N.asked) return;"))
                    .as("the check after %s comes before anything is written", after)
                    .isBetween(0, rest.indexOf("I18N.messages = "));
        }

        org.junit.jupiter.api.Assumptions.assumeTrue(nodePresent(), "node not installed: the shape above is all that ran");
        // a page for the helper to run in: fetch answers when the test says so
        String page = """
                const answer = {};
                const said = [];
                globalThis.fetch = (url) => new Promise((resolve) => {
                  answer[url] = () => resolve({ ok: true, json: async () => ({ greeting: url }) });
                });
                globalThis.navigator = { language: 'en-US' };
                const html = { lang: '', dir: '' };
                globalThis.document = { documentElement: html, querySelectorAll: () => [] };
                """;
        String walk = """
                (async () => {
                  // the first load asked for en; a click asks for ar, then another for fr
                  const ar = setLocale('ar');
                  const fr = setLocale('fr');
                  answer['locales/fr.json']();
                  await fr;
                  said.push(I18N.locale);
                  answer['locales/ar.json']();
                  await ar;
                  said.push(I18N.locale);
                  answer['locales/en.json']();
                  await new Promise((r) => setTimeout(r, 20));
                  said.push(I18N.locale);
                  console.log(JSON.stringify({ said, lang: html.lang, dir: html.dir, greeting: t('greeting') }));
                })();
                """;
        Path script = work.resolve("overlap.js");
        Files.writeString(script, page + js + walk);
        org.nmox.studio.core.process.ProcessSupport.BoundedResult ran =
                org.nmox.studio.core.process.ProcessSupport.runBounded(
                        List.of("node", script.toString()), work.toFile(), java.time.Duration.ofSeconds(30));
        assertThat(ran.ok()).as("node ran the helper: %s", ran.stderr()).isTrue();
        JSONObject end = new JSONObject(ran.stdout().strip());
        assertThat(end.getJSONArray("said").toList())
                .as("the language after each late answer: the last one asked for, every time")
                .containsExactly("fr", "fr", "fr");
        assertThat(end.getString("lang")).as("the document's language").isEqualTo("fr");
        assertThat(end.getString("dir")).as("the direction an older right-to-left answer must not leave behind")
                .isEqualTo("ltr");
        assertThat(end.getString("greeting")).as("the catalog in use").isEqualTo("locales/fr.json");
    }

    private static boolean nodePresent() {
        try {
            return org.nmox.studio.core.process.ProcessSupport.runBounded(
                    List.of("node", "--version"), null, java.time.Duration.ofSeconds(10)).ok();
        } catch (IOException ex) {
            return false;
        }
    }

    @Test
    @DisplayName("never-clobber: existing files are untouched; wiring reports honestly")
    void neverClobber(@TempDir Path work) throws IOException {
        File dir = work.toFile();
        Files.writeString(new File(dir, "i18n.js").toPath(), "MINE");
        Files.writeString(new File(dir, "index.html").toPath(),
                "<html><head></head><body></body></html>");
        List<I18nKit.Outcome> first = I18nKit.write(dir,
                new I18nKit.Options(true, true, true, true));
        assertThat(Files.readString(new File(dir, "i18n.js").toPath()))
                .isEqualTo("MINE");
        assertThat(first).filteredOn(o -> o.path().equals("i18n.js"))
                .allMatch(o -> !o.written());
        // second run: everything refuses, index byte-identical
        String wired = Files.readString(new File(dir, "index.html").toPath());
        List<I18nKit.Outcome> second = I18nKit.write(dir,
                new I18nKit.Options(true, true, true, true));
        assertThat(second).allMatch(o -> !o.written());
        assertThat(Files.readString(new File(dir, "index.html").toPath()))
                .isEqualTo(wired);
    }

    @Test
    @DisplayName("no index.html is an honest outcome, not a stack trace")
    void missingIndexIsHonest(@TempDir Path work) throws IOException {
        List<I18nKit.Outcome> out = I18nKit.write(work.toFile(),
                new I18nKit.Options(false, false, false, true));
        assertThat(out).hasSize(1);
        assertThat(out.get(0).written()).isFalse();
        assertThat(out.get(0).note()).contains("no index.html found");
    }

    @org.junit.jupiter.api.Test
    @org.junit.jupiter.api.DisplayName("a project name with a quote or backslash still produces valid JSON")
    void hostileNameStaysValidJson() {
        String hostile = "Ac\"me \\ & Co";
        JSONObject en = new JSONObject(I18nKit.enCatalog(hostile));
        JSONObject es = new JSONObject(I18nKit.esCatalog(hostile));
        assertThat(en.getString("app.title")).isEqualTo(hostile);
        assertThat(es.getString("app.title")).isEqualTo(hostile);
    }
}
